/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.model;

import com.siberanka.twilight.geyser.ContentGenerations;
import com.siberanka.twilight.geyser.RuntimeContent;
import org.cloudburstmc.protocol.bedrock.data.entity.EntityFlag;
import org.geysermc.geyser.api.GeyserApi;
import org.geysermc.geyser.api.connection.GeyserConnection;
import org.geysermc.geyser.api.entity.custom.CustomEntityDefinition;
import org.geysermc.geyser.api.entity.data.GeyserEntityDataTypes;
import org.geysermc.geyser.api.entity.property.GeyserEntityProperty;
import org.geysermc.geyser.api.entity.type.GeyserEntity;
import org.geysermc.geyser.api.event.EventRegistrar;
import org.geysermc.geyser.api.event.java.ServerSpawnEntityEvent;
import org.geysermc.geyser.api.event.lifecycle.GeyserDefineEntitiesEvent;
import org.geysermc.geyser.api.event.lifecycle.GeyserPostInitializeEvent;
import org.geysermc.geyser.api.event.lifecycle.GeyserDefineEntityPropertiesEvent;
import org.geysermc.geyser.api.util.Identifier;

import org.geysermc.geyser.entity.type.Entity;
import org.geysermc.geyser.session.GeyserSession;

import java.util.HashMap;
import java.util.Objects;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;

/**
 * Entity render mode for ModelEngine and BetterModel models: one Bedrock custom entity per model,
 * animated on the client from a handful of integer and float properties, instead of one display per bone.
 *
 * <p>Geyser side. The pack's {@link EntityModelCatalog} lists the models; they are defined when Geyser starts (a
 * changed set needs a restart, like items). The server marks a Java entity (by UUID) as shown by a model; when Geyser
 * spawns that entity for a Bedrock player it is swapped to the model's entity and gets the frame's properties in
 * its first batch (never {@code immediate}: that makes the entity invisible, see the W6 spike). Later frames send
 * only the properties that changed. A Java-invisible base entity (ModelEngine's normal base) would hide the custom
 * model on Bedrock too, so the invisible flag is cleared for swapped entities (Geyser-internal route, as the display
 * bridge does); every Bedrock viewer of the entity is handled by Geyser's own per-session entity lifecycle.
 */
public final class EntityModelBridge implements AutoCloseable, ModelSink {
    /**
     * Which marks a Bedrock session sees. A Geyser on a backend has one scope for everybody; a Geyser on a proxy has one per
     * backend (the Java entity ids and UUIDs of two backends are unrelated), so a mark belongs to the server it came from.
     */
    public interface Scoping {
        /** The scope of the server this session plays on, or null while unknown (no model is shown then). */
        String scope(GeyserConnection connection);

        /** Whether this session's pack has the model: otherwise its client has no entity of that id and the swap would show nothing. */
        default boolean usable(GeyserConnection connection, String modelId) { return true; }
    }

    /** The scope of a Geyser on the backend itself. */
    public static final String LOCAL = "";
    private static final Scoping DIRECT = connection -> LOCAL;

    private record Key(String scope, UUID uuid) {}

    private record State(ModelFrame frame, Integer javaId, long refresh) {}

    /** Shared across direct replacements of the same mark, including actors that have yet to see the replacement. */
    private static final class Retirement {
        volatile int restoreId = -1;
    }

    private static final class Entry {
        final String scope, modelId, provider;
        final UUID uuid;
        final EntityModelCatalog.Model model;
        final Retirement retirement;
        volatile State state;
        volatile ModelWire.Target target;
        volatile java.util.List<ModelWire.Target> pivots = java.util.List.of();
        volatile Set<Integer> bones = Set.of();

        Entry(String scope, UUID uuid, String modelId, String provider, ModelFrame frame, Retirement retirement,
              EntityModelCatalog.Model model) {
            this.scope = scope;
            this.uuid = uuid;
            this.modelId = modelId;
            this.provider = provider;
            this.retirement = retirement;
            this.model = model;
            this.state = new State(frame, null, 0);
        }

        synchronized boolean setFrame(ModelFrame frame, Integer javaId, boolean full) {
            State previous = state;
            frame = frame.withPreviousOverrides(previous.frame());
            Integer id = javaId == null ? previous.javaId() : javaId;
            if (!full && frame.equals(previous.frame()) && Objects.equals(id, previous.javaId())) return false;
            state = new State(frame, id, previous.refresh() + (full ? 1 : 0));
            return true;
        }
    }

    private static final class Live {
        final Entity entity;
        final Entry entry;
        final ModelReveal reveal = new ModelReveal();
        State sent;

        Live(Entity entity, Entry entry, State sent) {
            this.entity = entity;
            this.entry = entry;
            this.sent = sent;
            reveal.request(System.nanoTime(), true);
        }
    }

    private final class Viewer {
        final Map<Key, Live> actors = new ConcurrentHashMap<>();
        final Set<Key> retrying = new java.util.HashSet<>(); // Session-loop only.
        final ModelSessionWork<Key> work;

        Viewer(GeyserSession session) {
            work = new ModelSessionWork<>(session::executeInEventLoop,
                    task -> session.scheduleInEventLoop(task, 50, TimeUnit.MILLISECONDS),
                    batch -> reconcile(session, this, batch), () -> retryReveals(session, this));
        }

        void remove(Key key, Live actor) {
            if (actors.remove(key, actor)) {
                retrying.remove(key);
                work.discardRestore(key);
            }
        }
    }

    private record Registered(EntityModelCatalog catalog, Map<String, CustomEntityDefinition> definitions,
                              Map<String, Map<String, GeyserEntityProperty<?>>> properties) {}

    private final ContentGenerations<Registered> generations;
    private volatile Registered pending;
    private final java.util.function.Supplier<EntityModelCatalog> late;
    private final Logger logger;
    private final EventRegistrar registrar;
    private final Scoping scoping;
    private final Map<Key, Entry> marked = new ConcurrentHashMap<>();
    private final Map<Key, Entry> ownedEntities = new ConcurrentHashMap<>();
    private final Map<GeyserSession, Viewer> viewers = new ConcurrentHashMap<>();
    private final Set<GeyserSession> disconnected = java.util.Collections.newSetFromMap(new java.util.WeakHashMap<>());
    private volatile boolean closed;
    private final AtomicInteger reaped = new AtomicInteger();
    private long nextLocalReap;
    private final java.util.concurrent.atomic.AtomicInteger removedDisplays = new java.util.concurrent.atomic.AtomicInteger();
    private final java.util.concurrent.atomic.AtomicInteger withheldSpawns = new java.util.concurrent.atomic.AtomicInteger();
    private volatile boolean retainProxyDisplays;
    /** Ids of the bone displays of every marked model: Geyser never creates those entities (see {@link #swap}). */
    private final Map<String, Map<Integer, Entry>> boneLinks = new ConcurrentHashMap<>();
    private final java.util.concurrent.atomic.AtomicInteger cancelled = new java.util.concurrent.atomic.AtomicInteger();
    private volatile boolean fired;
    private volatile int spawned, events, matched;
    /** Reconciles tracked displays after marks or scopes change. */
    private volatile java.util.function.Consumer<org.geysermc.geyser.session.GeyserSession> displayRecheck = session -> { };

    public void onDisplayRecheck(java.util.function.Consumer<org.geysermc.geyser.session.GeyserSession> listener) {
        retainProxyDisplays = listener != null;
        displayRecheck = listener == null ? session -> { } : listener;
    }

    public EntityModelBridge(Object owner, EntityModelCatalog catalog, Logger logger) {
        this(owner, catalog, logger, DIRECT, null);
    }

    /**
     * @param late when not null, read again when Geyser defines its entities (the proxy's pool is known only then); nothing can
     *             be added after that
     */
    public EntityModelBridge(Object owner, EntityModelCatalog catalog, Logger logger, Scoping scoping,
                             java.util.function.Supplier<EntityModelCatalog> late) {
        this.scoping = scoping;
        this.late = late;
        this.generations = new ContentGenerations<>(new Registered(catalog, Map.of(), Map.of()));
        this.logger = logger;
        this.seats = new ModelSeats(this::modelEngineActor, logger);
        this.registrar = EventRegistrar.of(owner);
        com.siberanka.twilight.geyser.GeyserEvents.subscribe(registrar, GeyserDefineEntitiesEvent.class, this::define);
        com.siberanka.twilight.geyser.GeyserEvents.subscribe(registrar, GeyserDefineEntityPropertiesEvent.class, this::defineProperties);
        com.siberanka.twilight.geyser.GeyserEvents.subscribe(registrar, ServerSpawnEntityEvent.class, this::swap);
        com.siberanka.twilight.geyser.GeyserEvents.subscribe(registrar, GeyserPostInitializeEvent.class,
                event -> interactions.install());
        com.siberanka.twilight.geyser.GeyserEvents.subscribe(registrar, GeyserPostInitializeEvent.class, event -> seats.attach());
        com.siberanka.twilight.geyser.GeyserEvents.subscribe(registrar,
                org.geysermc.geyser.api.event.lifecycle.GeyserPostReloadEvent.class, event -> seats.attach());
        seats.attach();
        interactions.install();
        com.siberanka.twilight.geyser.GeyserEvents.subscribe(registrar,
                org.geysermc.geyser.api.event.bedrock.SessionJoinEvent.class, event -> interactions.install());
        com.siberanka.twilight.geyser.GeyserEvents.subscribe(registrar,
                org.geysermc.geyser.api.event.bedrock.SessionInitializeEvent.class,
                event -> generations.pin(event.connection()));
        com.siberanka.twilight.geyser.GeyserEvents.subscribe(registrar,
                org.geysermc.geyser.api.event.bedrock.SessionDisconnectEvent.class,
                event -> dropSession(event.connection()));
    }

    private final ModelInteractions interactions = new ModelInteractions(this::interactionTarget);
    private final ModelSeats seats;

    private boolean modelEngineActor(Entity entity) {
        Viewer viewer = viewers.get(entity.getSession());
        if (viewer == null) return false;
        for (Live live : viewer.actors.values()) {
            if (live.entity == entity && "modelengine".equals(live.entry.provider) && live.entry.retirement.restoreId < 0) return true;
        }
        return false;
    }

    private ModelInteractions.ScopedTarget interactionTarget(GeyserSession session, ModelInteractions.Source source) {
        String scope = scoping.scope(session);
        if (closed || scope == null) {
            interactions.count(ModelInteractions.Outcome.WRONG_SESSION);
            return null;
        }
        var links = boneLinks.get(scope);
        Entry entry = source.bone() ? (links == null ? null : links.get(source.entity().javaId()))
                : marked.get(new Key(scope, source.entity().uuid()));
        if (entry == null && !source.bone()) entry = ownedEntities.get(new Key(scope, source.entity().uuid()));
        if (entry == null || !"modelengine".equals(entry.provider)) {
            interactions.count(source.bone() ? ModelInteractions.Outcome.BONE_NOT_LINKED : ModelInteractions.Outcome.NO_MARK);
            return null;
        }
        if (marked.get(new Key(scope, entry.uuid)) != entry) {
            interactions.count(ModelInteractions.Outcome.STALE);
            return null;
        }
        var route = ModelInteractions.findTarget(scope, source, entry.provider, entry.uuid, entry.state.javaId(),
                entry.bones, entry.target, entry.pivots);
        if (route == null) interactions.count(ModelInteractions.Outcome.STALE);
        return route;
    }

    public boolean ensureInteractions() {
        interactions.install();
        return interactions.installed();
    }

    /** Counts are read only on diagnose. Click accounting uses fixed atomic counters. */
    public synchronized java.util.List<String> interactionReport() {
        var scopes = new java.util.TreeMap<String, int[]>();
        marked.keySet().forEach(key -> scopes.putIfAbsent(key.scope(), new int[2]));
        boneLinks.forEach((scope, links) ->
                scopes.put(scope, new int[]{new java.util.HashSet<>(links.values()).size(), links.size()}));
        var lines = new java.util.ArrayList<String>();
        lines.add(interactions.report());
        lines.addAll(interactions.clickSources());
        if (scopes.isEmpty()) lines.add("  Model bone links: 0 models, 0 bone IDs");
        scopes.forEach((scope, counts) -> lines.add("  Model bone links for " + (scope.isEmpty() ? "local" : scope) + ": "
                + counts[0] + " models, " + counts[1] + " bone IDs"));
        return lines;
    }

    private void define(GeyserDefineEntitiesEvent event) {
        fired = true;
        EntityModelCatalog catalog = generations.active().catalog();
        if (late != null) {
            try {
                catalog = Objects.requireNonNull(late.get());
            } catch (RuntimeException failure) {
                logger.warning("Entity models: the model pool could not be read (" + failure.getMessage() + "); models stay in display mode.");
            }
        }
        Map<String, CustomEntityDefinition> definitions = new HashMap<>();
        int count = 0;
        for (EntityModelCatalog.Model model : catalog.models().values()) {
            try {
                CustomEntityDefinition definition = CustomEntityDefinition.of(model.id());
                event.register(definition);
                definitions.put(model.id(), definition);
                count++;
            } catch (RuntimeException failure) {
                logger.warning("Entity model " + model.id() + " could not be defined: " + failure.getMessage());
            }
        }
        pending = new Registered(catalog, Map.copyOf(definitions), Map.of());
        logger.info("Entity models: defined " + count + " Bedrock model entities.");
    }

    private void defineProperties(GeyserDefineEntityPropertiesEvent event) {
        Registered pass = pending;
        if (pass == null) return;
        Map<String, CustomEntityDefinition> definitions = new HashMap<>(pass.definitions());
        Map<String, Map<String, GeyserEntityProperty<?>>> properties = new HashMap<>();
        EntityModelCatalog catalog = pass.catalog();
        for (EntityModelCatalog.Model model : catalog.models().values()) {
            if (!definitions.containsKey(model.id())) continue;
            Identifier entity = Identifier.of(model.id());
            Map<String, GeyserEntityProperty<?>> handles = new HashMap<>();
            try {
                for (EntityModelCatalog.Prop p : model.properties()) {
                    Identifier name = Identifier.of(p.name());
                    handles.put(p.name(), p.decimal()
                            ? event.registerFloatProperty(entity, name, (float) p.min(), (float) p.max(), (float) p.def())
                            : event.registerIntegerProperty(entity, name, (int) p.min(), (int) p.max(), (int) p.def()));
                }
                properties.put(model.id(), Map.copyOf(handles));
            } catch (RuntimeException failure) {
                definitions.remove(model.id());
                logger.warning("Entity model " + model.id() + " properties were rejected, it stays in display mode: " + failure.getMessage());
            }
        }
        generations.define(new Registered(catalog, Map.copyOf(definitions), Map.copyOf(properties)));
        pending = null;
    }

    /** Reattaches to definitions that survived a Twilight-only reload. */
    public void reuseRegisteredDefinitions() {
        EntityModelCatalog catalog = generations.active().catalog();
        Map<String, CustomEntityDefinition> definitions = new HashMap<>();
        Map<String, Map<String, GeyserEntityProperty<?>>> properties = new HashMap<>();
        for (EntityModelCatalog.Model model : catalog.models().values()) {
            try {
                var definition = CustomEntityDefinition.of(Identifier.of(model.id()));
                if (!(definition instanceof org.geysermc.geyser.entity.BedrockEntityDefinition)
                        || !definition.registered() || definition.vanilla()) continue;
                Map<String, GeyserEntityProperty<?>> handles = ModelPropertyHandles.match(model, definition.properties());
                if (handles == null) continue;
                definitions.put(model.id(), definition);
                properties.put(model.id(), Map.copyOf(handles));
            } catch (RuntimeException | LinkageError ignored) {
                // Geyser has not registered this definition, or exposes a different definition API.
            }
        }
        generations.define(new Registered(catalog, Map.copyOf(definitions), Map.copyOf(properties)));
        generations.commit();
    }

    /** The registration state switched after a successful refresh. */
    public RuntimeContent.Part content() { return generations; }

    /** Whether Geyser has asked for entity definitions yet (it does once, when it starts). */
    public boolean fired() { return fired; }

    /** The model ids Geyser has definitions and properties for. */
    public Set<String> definedIds() { return generations.active().properties().keySet(); }

    /**
     * Removes the model entities a session still has from a backend it no longer plays on. Geyser keeps a session's entities across
     * a proxy server switch, so the old backend's models would stay in the new world; their records and Bedrock entities go.
     * Returns how many were removed.
     */
    public int reap() {
        viewers.forEach((session, viewer) -> {
            if (!viewer.actors.isEmpty() && !session.isClosed()) viewer.work.reap();
        });
        return reaped.getAndSet(0);
    }

    @Override public void flush() {
        long now = System.nanoTime();
        if (nextLocalReap == 0 || now - nextLocalReap >= 0) {
            nextLocalReap = now + TimeUnit.SECONDS.toNanos(1);
            reap();
        }
    }

    /** Forgets the Bedrock entities of a session that left (nothing is sent to it any more). */
    private synchronized void dropSession(GeyserConnection connection) {
        generations.forget(connection);
        if (connection instanceof GeyserSession session) {
            disconnected.add(session);
            Viewer viewer = viewers.remove(session);
            if (viewer != null) {
                viewer.work.close();
                viewer.actors.clear();
            }
        }
    }

    private synchronized Viewer viewer(GeyserSession session) {
        if (closed || session.isClosed() || disconnected.contains(session)) return null;
        return viewers.computeIfAbsent(session, Viewer::new);
    }

    private void forScope(String scope, java.util.function.Consumer<Viewer> action) {
        if (closed) return;
        for (var connection : GeyserApi.api().onlineConnections()) {
            if (connection instanceof GeyserSession session && scope.equals(scoping.scope(session))) {
                Viewer viewer = viewer(session);
                if (viewer != null) action.accept(viewer);
            }
        }
    }

    private void discardFrame(Key key) {
        viewers.values().forEach(viewer -> viewer.work.discardFrame(key));
    }

    /** Whether Geyser has started with definitions for these models (they cannot be added later). */
    public boolean defined() { return !generations.active().properties().isEmpty(); }

    /** Whether this model got its Bedrock entity when Geyser started. */
    public boolean has(String modelId) { return generations.active().properties().containsKey(modelId); }

    /** Whether this session has the model definition. */
    public boolean has(GeyserConnection session, String modelId) { return generations.of(session).properties().containsKey(modelId); }

    public EntityModelCatalog catalog() { return generations.active().catalog(); }

    /** The model as this session's content describes it, or null. */
    public EntityModelCatalog.Model model(GeyserConnection session, String modelId) { return generations.of(session).catalog().byId(modelId); }

    public int spawns() { return spawned; }

    /** Spawn events Geyser reported, and how many of them were marked entities (diagnostics). */
    public String spawnStats() { return events + " spawn events, " + matched + " marked, " + (cancelled.get() + withheldSpawns.get()) + " bone displays not created"; }

    // ---- marking (any thread) ----

    /**
     * Shows this Java entity with the model's entity for Bedrock players. Call before the entity reaches a viewer
     * (the swap happens when Geyser spawns it); a viewer that already sees it keeps the old shape until it respawns.
     */
    @Override
    public void mark(UUID uuid, String modelId, String provider, String key, ModelFrame frame) {
        mark(LOCAL, uuid, modelId, provider, key, frame, null);
    }

    @Override
    public void mark(UUID uuid, String modelId, String provider, String key, ModelFrame frame, ModelWire.Target target) {
        mark(LOCAL, uuid, modelId, provider, key, frame, target);
    }

    @Override
    public void mark(UUID uuid, String modelId, String provider, String key, ModelFrame frame, ModelWire.Target target,
                     java.util.List<ModelWire.Target> pivots) {
        mark(LOCAL, uuid, modelId, provider, key, frame, target, pivots);
    }

    /** A mark that exists already for the same model only takes the new frame (the live entities keep their link to it). */
    public synchronized void mark(String scope, UUID uuid, String modelId, String provider, String key, ModelFrame frame) {
        mark(scope, uuid, modelId, provider, key, frame, null);
    }

    public synchronized void mark(String scope, UUID uuid, String modelId, String provider, String key, ModelFrame frame,
                                  ModelWire.Target target) {
        mark(scope, uuid, modelId, provider, key, frame, target, java.util.List.of());
    }

    public synchronized void mark(String scope, UUID uuid, String modelId, String provider, String key, ModelFrame frame,
                                  ModelWire.Target target, java.util.List<ModelWire.Target> pivots) {
        if (closed) return;
        Key model = new Key(scope, uuid);
        EntityModelCatalog.Model modelRecord = generations.active().catalog().models().get(modelId);
        Entry current = marked.compute(model, (k, old) -> {
            if (old != null && old.modelId.equals(modelId) && old.provider.equals(provider)
                    && Objects.equals(old.model == null ? null : old.model.properties(),
                    modelRecord == null ? null : modelRecord.properties())) {
                old.setFrame(frame, null, false);
                return old;
            }
            if (old != null) {
                unlinkBones(old);
                unlinkOwnedEntities(old);
            }
            return new Entry(scope, uuid, modelId, provider, frame, old == null ? new Retirement() : old.retirement, modelRecord);
        });
        unlinkOwnedEntities(current);
        current.target = target;
        current.pivots = java.util.List.copyOf(pivots);
        if (target != null) ownedEntities.put(new Key(scope, target.uuid()), current);
        for (var pivot : current.pivots) ownedEntities.put(new Key(scope, pivot.uuid()), current);
        if (current.state.javaId() != null) forScope(scope, viewer -> viewer.work.frame(model));
    }

    private void unlinkOwnedEntities(Entry entry) {
        if (entry.target != null) ownedEntities.remove(new Key(entry.scope, entry.target.uuid()), entry);
        for (var pivot : entry.pivots) ownedEntities.remove(new Key(entry.scope, pivot.uuid()), entry);
    }

    private void unlinkBones(Entry entry) {
        Map<Integer, Entry> links = boneLinks.get(entry.scope);
        if (links != null) for (int id : entry.bones) links.remove(id, entry);
    }

    /** Back to the normal translation (display mode): for entities Geyser spawns from now on, and respawned as such for viewers who have it. */
    @Override
    public void unmark(UUID uuid, int javaId) {
        unmark(LOCAL, uuid, javaId);
    }

    public synchronized void unmark(String scope, UUID uuid, int javaId) {
        Key key = new Key(scope, uuid);
        Entry entry = marked.get(key);
        if (entry == null) return;
        entry.retirement.restoreId = javaId;
        discardFrame(key);
        marked.remove(key);
        unlinkBones(entry);
        unlinkOwnedEntities(entry);
        if (javaId >= 0) requestRestore(key);
        recheckScope(scope);
    }

    private void requestRestore(Key key) {
        viewers.values().forEach(viewer -> {
            Live actor = viewer.actors.get(key);
            if (actor != null && actor.entry.retirement.restoreId >= 0) viewer.work.restore(key);
        });
    }

    /** Despawns an entity from its Bedrock viewer and spawns it again with another Bedrock definition (Geyser internal route). */
    private boolean retarget(Entity entity, org.geysermc.geyser.entity.BedrockEntityDefinition target,
                             java.util.function.BooleanSupplier stillCurrent, Runnable beforeSpawn) {
        try {
            if (!stillCurrent.getAsBoolean() || !current(entity) || !swapProperties(entity, target)) return false;
            var remove = new org.cloudburstmc.protocol.bedrock.packet.RemoveEntityPacket();
            remove.setUniqueEntityId(entity.geyserId());
            entity.getSession().sendUpstreamPacket(remove);
            entity.bedrockDefinition(target);
            beforeSpawn.run();
            entity.spawnEntity();
            if (modelEngineActor(entity) && ModelSeats.correct(entity.getVehicle(), entity)) entity.updateBedrockMetadata();
            var vehicle = entity.getVehicle();
            if (vehicle != null) resendLink(vehicle, entity, vehicle.getPassengers().indexOf(entity));
            var passengers = entity.getPassengers();
            for (int seat = 0; seat < passengers.size(); seat++) resendLink(entity, passengers.get(seat), seat);
            return true;
        } catch (RuntimeException failure) {
            logger.log(java.util.logging.Level.WARNING, "Entity model could not be swapped for a viewer", failure);
            return false;
        }
    }

    private static boolean current(Entity entity) {
        return entity.isValid() && entity.getSession().getEntityCache().getEntityByJavaId(entity.javaId()) == entity;
    }

    private static void resendLink(org.geysermc.geyser.entity.type.Entity vehicle,
                                   org.geysermc.geyser.entity.type.Entity passenger, int seat) {
        if (seat < 0 || !vehicle.isValid() || !passenger.isValid()) return;
        var packet = new org.cloudburstmc.protocol.bedrock.packet.SetEntityLinkPacket();
        packet.setEntityLink(EntityTargets.ridingLink(vehicle.geyserId(), passenger.geyserId(), seat));
        vehicle.getSession().sendUpstreamPacket(packet);
    }

    private static volatile java.lang.reflect.Field propertyManagerField;

    /**
     * Geyser builds an entity's property manager when it is constructed, from its definition. An entity that changes definition
     * (retarget) needs the new definition's, or its properties cannot be set ("no registered properties").
     */
    private boolean swapProperties(org.geysermc.geyser.entity.type.Entity entity, org.geysermc.geyser.entity.BedrockEntityDefinition target) {
        try {
            java.lang.reflect.Field field = propertyManagerField;
            if (field == null) {
                field = org.geysermc.geyser.entity.type.Entity.class.getDeclaredField("propertyManager");
                field.setAccessible(true);
                propertyManagerField = field;
            }
            var registered = target.registeredProperties();
            field.set(entity, registered == null || registered.isEmpty() ? null : new org.geysermc.geyser.entity.properties.GeyserEntityPropertyManager(registered));
            return true;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            logger.warning("Entity model properties could not be swapped for " + target.identifier() + ": " + failure);
            return false;
        }
    }

    /** The model is gone together with its entities: drop the mark without respawning anything. */
    @Override
    public void forget(UUID uuid) {
        forget(LOCAL, uuid);
    }

    public synchronized void forget(String scope, UUID uuid) {
        Key key = new Key(scope, uuid);
        discardFrame(key);
        Entry entry = marked.remove(key);
        if (entry != null) {
            unlinkBones(entry);
            unlinkOwnedEntities(entry);
            requestRestore(key);
            recheckScope(scope);
        }
    }

    /** Drops every mark of a scope (the backend's state is gone: its last Bedrock viewer left, or it restarted). Live entities are untouched. */
    public synchronized int clear(String scope) {
        viewers.values().forEach(viewer -> viewer.work.discardFrames(key -> key.scope().equals(scope)));
        int n = 0;
        for (var it = marked.entrySet().iterator(); it.hasNext();) {
            if (it.next().getKey().scope().equals(scope)) {
                it.remove();
                n++;
            }
        }
        boneLinks.remove(scope);
        ownedEntities.keySet().removeIf(key -> scope.equals(key.scope()));
        forScope(scope, viewer -> viewer.work.refresh());
        recheckScope(scope);
        return n;
    }

    public boolean isMarked(UUID uuid) { return marked.containsKey(new Key(LOCAL, uuid)); }
    public int marked() { return marked.size(); }

    /** Marks per scope (diagnostics). */
    public Map<String, Integer> markedByScope() {
        Map<String, Integer> counts = new java.util.TreeMap<>();
        for (Key k : marked.keySet()) counts.merge(k.scope(), 1, Integer::sum);
        return counts;
    }

    /** The Java entity ids of the model's bone displays (they are hidden for sessions that show the model as an entity). */
    @Override
    public void bones(UUID uuid, java.util.Set<Integer> ids) {
        bones(LOCAL, uuid, ids);
    }

    public synchronized void bones(String scope, UUID uuid, java.util.Set<Integer> ids) {
        Entry entry = marked.get(new Key(scope, uuid));
        if (entry == null || entry.bones.equals(ids)) return;
        unlinkBones(entry);
        entry.bones = ids;
        Map<Integer, Entry> links = boneLinks.computeIfAbsent(scope, ignored -> new ConcurrentHashMap<>());
        for (int id : ids) links.put(id, entry);
        recheckScope(scope);
    }

    /**
     * The model plugin sent its entity data again (BetterModel re-creates its trackers on a reload and hides the base entity
     * again): clear the invisible flag of this model's Bedrock entities a few times, as at spawn.
     */
    @Override
    public void reveal(UUID uuid) {
        reveal(LOCAL, uuid);
    }

    public synchronized void reveal(String scope, UUID uuid) {
        Key key = new Key(scope, uuid);
        Entry entry = marked.get(key);
        if (entry == null) return;
        viewers.values().forEach(viewer -> {
            Live actor = viewer.actors.get(key);
            if (actor != null && actor.entry == entry) {
                actor.reveal.request(System.nanoTime(), false);
                viewer.work.frame(key);
            }
        });
    }

    // ---- spawn (Geyser thread) ----

    private void swap(ServerSpawnEntityEvent event) {
        events++;
        String scope = scoping.scope(event.connection());
        if (scope == null) return;
        if (!retainProxyDisplays && suppressesDisplay(event.connection(), scope, event.entityId())) {
            // A bone display of a model shown as one entity: nothing to draw, so Geyser does not even create it (a model has
            // ~25 of them; every one costs the session thread time, and a stalled session thread is what floods the server).
            event.setCancelled(true);
            cancelled.incrementAndGet();
            return;
        }
        Entry entry = marked.get(new Key(scope, event.uuid()));
        if (entry == null) return;
        matched++;
        Registered registered = generations.of(event.connection());
        CustomEntityDefinition definition = registered.definitions().get(entry.modelId);
        if (definition == null || !usable(event.connection(), entry)) return;
        event.definition(definition);
        event.preSpawnConsumer(entity -> {
            State state = entry.state;
            applyBody(entity, state.frame(), entry);
            applyProperties(entity, entry.modelId, state.frame().values());
            spawned++;
            if (entity instanceof Entity internal) {
                Viewer viewer = viewer(internal.getSession());
                if (viewer != null) track(viewer, new Key(scope, event.uuid()), new Live(internal, entry, state), true);
            }
        });
    }

    private synchronized void track(Viewer viewer, Key key, Live actor, boolean spawn) {
        if (closed || viewers.get(actor.entity.getSession()) != viewer) return;
        viewer.actors.put(key, actor);
        Entry desired = marked.get(key);
        if (actor.entry.retirement.restoreId >= 0) viewer.work.restore(key);
        if (desired != null && (spawn || desired != actor.entry || desired.state != actor.sent)) {
            // A mark or frame can change while the entity is being spawned or promoted.
            viewer.work.frame(key);
        }
    }

    private void applyBody(GeyserEntity entity, ModelFrame frame, Entry entry) {
        entity.override(GeyserEntityDataTypes.SCALE, frame.scale());
        if (frame.width() > 0) entity.override(GeyserEntityDataTypes.WIDTH, frame.width());
        if (frame.height() > 0) entity.override(GeyserEntityDataTypes.HEIGHT, frame.height());
    }

    private void applyProperties(GeyserEntity entity, String modelId, Map<String, Number> values) {
        if (values.isEmpty()) return;
        if (!(entity instanceof Entity internal)) return;
        Map<String, GeyserEntityProperty<?>> handles = generations.of(internal.getSession()).properties().get(modelId);
        if (handles == null || handles.isEmpty()) return;
        entity.updatePropertiesBatched(batch -> {
            values.forEach((name, value) -> ModelPropertyHandles.update(batch, handles.get(name), value));
        }, false);
    }

    private static void unhide(org.geysermc.geyser.entity.type.Entity entity) {
        try {
            if (entity.isValid() && entity.getFlag(EntityFlag.INVISIBLE)) {
                entity.setFlag(EntityFlag.INVISIBLE, false);
                entity.updateBedrockMetadata();
            }
        } catch (RuntimeException ignored) {
            // The entity went away between the check and the update.
        }
    }

    // ---- updates (server thread) ----

    /**
     * Sends a new frame to every Bedrock viewer of the entity: the properties that changed, the scale and hitbox when
     * they changed. {@code full} resends everything (a periodic safety net for a viewer that joined between frames).
     */
    @Override
    public void update(int javaId, UUID uuid, ModelFrame frame, boolean full) {
        update(LOCAL, javaId, uuid, frame, full);
    }

    public synchronized void update(String scope, int javaId, UUID uuid, ModelFrame frame, boolean full) {
        Key key = new Key(scope, uuid);
        Entry entry = marked.get(key);
        if (entry != null && entry.setFrame(frame, javaId, full)) forScope(scope, viewer -> viewer.work.frame(key));
    }

    private void reconcile(GeyserSession session, Viewer viewer, ModelSessionWork.Batch<Key> batch) {
        if (session.isClosed()) return;
        String scope = scoping.scope(session);
        if (batch.reap() && !closed) {
            viewer.actors.forEach((key, actor) -> {
                try {
                    if (!current(actor.entity)) viewer.remove(key, actor);
                    else if (!key.scope().equals(scope)) {
                        session.getEntityCache().removeEntity(actor.entity);
                        viewer.remove(key, actor);
                        reaped.incrementAndGet();
                    }
                } catch (RuntimeException failure) {
                    logger.log(java.util.logging.Level.WARNING, "Could not reap a tracked model actor", failure);
                }
            });
        }
        for (Key key : batch.restores()) restore(session, viewer, scope, key);
        if (closed || scope == null) return;
        batch.visitFrames(key -> reconcileKey(session, viewer, scope, key), () -> {
            // Geyser's entity map has a relocated fastutil type in its signature (NoSuchMethodError on every shaded
            // platform jar): walk the marked models and look each entity up by its Java id instead.
            for (Key key : marked.keySet()) reconcileKey(session, viewer, scope, key);
            Entity self = session.getPlayerEntity();
            if (self != null && self.uuid() != null) reconcileFrame(session, viewer, new Key(scope, self.uuid()), self);
        });
        if (!viewer.retrying.isEmpty()) viewer.work.scheduleRetry();
    }

    private void restore(GeyserSession session, Viewer viewer, String scope, Key key) {
        Live actor = viewer.actors.get(key);
        if (actor == null || !key.scope().equals(scope)) return;
        Entity entity = actor.entity;
        if (!current(entity)) {
            viewer.remove(key, actor);
            return;
        }
        Entry desired = marked.get(key);
        int restoreId = actor.entry.retirement.restoreId;
        if (restoreId < 0 || restoreId != entity.javaId()
                || (desired != null && matches(session, entity, desired, desired.state))) return;
        var original = entity.getJavaDefinition().defaultBedrockDefinition();
        if (retarget(entity, original, () -> {
            Entry latest = marked.get(key);
            return key.scope().equals(scoping.scope(session))
                    && (latest == null || !matches(session, entity, latest, latest.state));
        }, () -> restoreBody(entity))) viewer.remove(key, actor);
    }

    private void reconcileKey(GeyserSession session, Viewer viewer, String scope, Key key) {
        if (!key.scope().equals(scope)) return;
        Entry desired = marked.get(key);
        if (desired == null) return;
        State state = desired.state;
        Live actor = viewer.actors.get(key);
        Entity entity = actor == null ? null : actor.entity;
        if (entity == null || !current(entity) || (state.javaId() != null && state.javaId() != entity.javaId())) {
            entity = state.javaId() == null ? null : session.getEntityCache().getEntityByJavaId(state.javaId());
        }
        reconcileFrame(session, viewer, key, entity);
    }

    private void reconcileFrame(GeyserSession session, Viewer viewer, Key key, Entity entity) {
        Entry entry = marked.get(key);
        if (entry == null || entity == null || !key.uuid().equals(entity.uuid())
                || !current(entity) || !key.scope().equals(scoping.scope(session))) return;
        State state = entry.state;
        Live actor = viewer.actors.get(key);
        try {
            if (actor != null && actor.entity == entity && actor.entry == entry) {
                if (state.javaId() != null && state.javaId() != entity.javaId()) return;
                applyFrame(entity, actor, state);
            } else {
                if (!matches(session, entity, entry, state) || !promote(entity, key, entry, state, viewer)) return;
                actor = viewer.actors.get(key);
            }
            if (actor != null && actor.reveal.retry(System.nanoTime(), () -> unhide(entity))) viewer.retrying.add(key);
        } catch (RuntimeException failure) {
            logger.log(java.util.logging.Level.WARNING, "Could not apply a model frame to a viewer", failure);
        }
    }

    private void retryReveals(GeyserSession session, Viewer viewer) {
        if (closed || session.isClosed()) return;
        String scope = scoping.scope(session);
        long now = System.nanoTime();
        viewer.retrying.removeIf(key -> {
            Live actor = viewer.actors.get(key);
            return actor == null || marked.get(key) != actor.entry || !key.scope().equals(scope)
                    || !actor.reveal.retry(now, () -> {
                        if (current(actor.entity)) unhide(actor.entity);
                    });
        });
        if (!viewer.retrying.isEmpty()) viewer.work.scheduleRetry();
    }

    private boolean matches(GeyserSession session, Entity entity, Entry entry, State state) {
        return state.javaId() != null && state.javaId() == entity.javaId() && usable(session, entry);
    }

    private void applyFrame(Entity entity, Live actor, State state) {
        State previous = actor.sent;
        if (previous == state) return;
        ModelFrame frame = state.frame();
        boolean full = previous.refresh() != state.refresh();
        if (!frame.sameBody(previous.frame())) {
            applyBody(entity, frame, actor.entry);
            entity.updateBedrockMetadata();
        }
        applyProperties(entity, actor.entry.modelId, frame.changes(full ? null : previous.frame()));
        if (full) unhide(entity);
        actor.sent = state;
    }

    private boolean promote(Entity entity, Key key, Entry entry, State state, Viewer viewer) {
        if (!(generations.of(entity.getSession()).definitions().get(entry.modelId) instanceof org.geysermc.geyser.entity.BedrockEntityDefinition target)) return false;
        return retarget(entity, target, () -> key.scope().equals(scoping.scope(entity.getSession()))
                && marked.get(key) == entry, () -> {
            restoreBody(entity);
            applyBody(entity, state.frame(), entry);
            applyProperties(entity, entry.modelId, state.frame().values());
            track(viewer, key, new Live(entity, entry, state), false);
        });
    }

    private static void restoreBody(Entity entity) {
        entity.override(GeyserEntityDataTypes.SCALE, null);
        entity.override(GeyserEntityDataTypes.WIDTH, null);
        entity.override(GeyserEntityDataTypes.HEIGHT, null);
    }

    public void sessionChanged(GeyserConnection connection) {
        if (connection instanceof GeyserSession session) {
            Viewer viewer = viewer(session);
            if (viewer != null) viewer.work.refresh();
            displayRecheck.accept(session);
        }
    }

    public String displayScope(GeyserConnection connection) {
        return scoping.scope(connection);
    }

    public boolean suppressesDisplay(GeyserConnection connection, String scope, int javaId) {
        if (scope == null || !scope.equals(scoping.scope(connection))) return false;
        Map<Integer, Entry> links = boneLinks.get(scope);
        Entry entry = links == null ? null : links.get(javaId);
        return entry != null && usable(connection, entry);
    }

    private boolean usable(GeyserConnection connection, Entry entry) {
        Registered registered = generations.of(connection);
        EntityModelCatalog.Model sessionModel = registered.catalog().models().get(entry.modelId);
        return registered.properties().containsKey(entry.modelId) && sessionModel != null && entry.model != null
                && sessionModel.properties().equals(entry.model.properties()) && scoping.usable(connection, entry.modelId);
    }

    private void recheckScope(String scope) {
        for (var connection : GeyserApi.api().onlineConnections()) {
            if (connection instanceof org.geysermc.geyser.session.GeyserSession session
                    && scope.equals(scoping.scope(session))) {
                displayRecheck.accept(session);
            }
        }
    }

    public void displayWithheld() { withheldSpawns.incrementAndGet(); }

    public void displayRemoved() { removedDisplays.incrementAndGet(); }

    @Override public int removedDisplays() { return removedDisplays.get(); }

    /** The Bedrock model entities currently alive across sessions (diagnostics). */
    public int liveEntities() {
        return viewers.values().stream().mapToInt(viewer -> viewer.actors.size()).sum();
    }

    @Override public synchronized void close() {
        if (closed) return;
        closed = true;
        generations.clear();
        interactions.close();
        seats.close();
        GeyserApi.api().eventBus().unregisterAll(registrar);
        viewers.values().forEach(viewer -> viewer.work.discardFrames(key -> true));
        marked.clear();
        viewers.values().forEach(viewer -> {
            // The local runtime unmarks its actors before closing this bridge.
            boolean restore = false;
            for (var tracked : viewer.actors.entrySet()) {
                if (tracked.getValue().entry.retirement.restoreId >= 0) {
                    viewer.work.restore(tracked.getKey());
                    restore = true;
                }
            }
            if (!restore) viewer.work.close();
        });
        viewers.clear();
        boneLinks.clear();
        ownedEntities.clear();
    }
}
