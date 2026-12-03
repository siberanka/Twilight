/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.model;

import org.cloudburstmc.math.vector.Vector3f;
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
import org.geysermc.geyser.api.event.lifecycle.GeyserDefineEntityPropertiesEvent;
import org.geysermc.geyser.api.util.Identifier;

import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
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

    /** A marked entity. */
    private static final class Entry {
        final String scope, modelId, provider, key;
        volatile ModelFrame frame, sent;
        volatile java.util.Set<Integer> bones = java.util.Set.of();
        volatile boolean mount;
        volatile Vector3f seat;

        Entry(String scope, String modelId, String provider, String key, ModelFrame frame) {
            this.scope = scope;
            this.modelId = modelId;
            this.provider = provider;
            this.key = key;
            this.frame = frame;
        }
    }

    private static final class Live {
        final org.geysermc.geyser.entity.type.Entity entity;
        final Entry entry;

        Live(org.geysermc.geyser.entity.type.Entity entity, Entry entry) {
            this.entity = entity;
            this.entry = entry;
        }
    }

    private volatile EntityModelCatalog catalog;
    private final java.util.function.Supplier<EntityModelCatalog> late;
    private final Logger logger;
    private final EventRegistrar registrar;
    private final Map<String, CustomEntityDefinition> definitions = new ConcurrentHashMap<>();
    private final Map<String, Map<String, GeyserEntityProperty<?>>> properties = new ConcurrentHashMap<>();
    private final Scoping scoping;
    private final Map<Key, Entry> marked = new ConcurrentHashMap<>();
    private final Set<Live> live = ConcurrentHashMap.newKeySet();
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
        retainProxyDisplays = listener != null && scoping != DIRECT;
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
        this.catalog = catalog;
        this.logger = logger;
        this.registrar = EventRegistrar.of(owner);
        com.siberanka.twilight.geyser.GeyserEvents.subscribe(registrar, GeyserDefineEntitiesEvent.class, this::define);
        com.siberanka.twilight.geyser.GeyserEvents.subscribe(registrar, GeyserDefineEntityPropertiesEvent.class, this::defineProperties);
        com.siberanka.twilight.geyser.GeyserEvents.subscribe(registrar, ServerSpawnEntityEvent.class, this::swap);
        com.siberanka.twilight.geyser.GeyserEvents.subscribe(registrar,
                org.geysermc.geyser.api.event.bedrock.SessionDisconnectEvent.class,
                event -> dropSession(event.connection()));
    }

    private void define(GeyserDefineEntitiesEvent event) {
        fired = true;
        if (late != null) {
            try {
                catalog = late.get();
            } catch (RuntimeException failure) {
                logger.warning("Entity models: the model pool could not be read (" + failure.getMessage() + "); models stay in display mode.");
            }
        }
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
        logger.info("Entity models: defined " + count + " Bedrock model entities.");
    }

    private void defineProperties(GeyserDefineEntityPropertiesEvent event) {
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
                properties.put(model.id(), handles);
            } catch (RuntimeException failure) {
                definitions.remove(model.id());
                logger.warning("Entity model " + model.id() + " properties were rejected, it stays in display mode: " + failure.getMessage());
            }
        }
    }

    /** Whether Geyser has asked for entity definitions yet (it does once, when it starts). */
    public boolean fired() { return fired; }

    /** The model ids Geyser has definitions and properties for. */
    public Set<String> definedIds() { return Set.copyOf(properties.keySet()); }

    /**
     * Removes the model entities a session still has from a backend it no longer plays on. Geyser keeps a session's entities across
     * a proxy server switch, so the old backend's models would stay in the new world; their records and Bedrock entities go.
     * Returns how many were removed.
     */
    public int reap() {
        int n = 0;
        for (Live l : live) {
            if (!l.entity.isValid()) {
                live.remove(l);
                continue;
            }
            String now = scoping.scope(l.entity.getSession());
            if (now != null && now.equals(l.entry.scope)) continue;
            live.remove(l);
            n++;
            org.geysermc.geyser.session.GeyserSession session = l.entity.getSession();
            session.ensureInEventLoop(() -> {
                try {
                    if (!l.entry.scope.equals(scoping.scope(session))
                            && session.getEntityCache().getEntityByJavaId(l.entity.javaId()) == l.entity) {
                        session.getEntityCache().removeEntity(l.entity);
                    }
                } catch (RuntimeException failure) {
                    logger.log(java.util.logging.Level.WARNING, "A model entity of another server could not be removed", failure);
                }
            });
        }
        return n;
    }

    /** Forgets the Bedrock entities of a session that left (nothing is sent to it any more). */
    public void dropSession(GeyserConnection connection) {
        live.removeIf(l -> l.entity.getSession() == connection || !l.entity.isValid());
    }

    /** Whether Geyser has started with definitions for these models (they cannot be added later). */
    public boolean defined() { return !properties.isEmpty(); }

    /** Whether this model got its Bedrock entity when Geyser started. */
    public boolean has(String modelId) { return properties.containsKey(modelId); }

    public EntityModelCatalog catalog() { return catalog; }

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
        mark(LOCAL, uuid, modelId, provider, key, frame);
    }

    /** A mark that exists already for the same model only takes the new frame (the live entities keep their link to it). */
    public void mark(String scope, UUID uuid, String modelId, String provider, String key, ModelFrame frame) {
        marked.compute(new Key(scope, uuid), (k, old) -> {
            if (old != null && old.modelId.equals(modelId)) {
                old.frame = frame;
                return old;
            }
            if (old != null) unlinkBones(old);
            return new Entry(scope, modelId, provider, key, frame);
        });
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

    public void unmark(String scope, UUID uuid, int javaId) {
        Entry entry = marked.remove(new Key(scope, uuid));
        if (entry == null) return;
        unlinkBones(entry);
        if (javaId < 0) {
            recheckScope(scope);
            return;
        }
        for (GeyserConnection connection : GeyserApi.api().onlineConnections()) {
            if (!scope.equals(scoping.scope(connection))) continue;
            connection.entities().entityByJavaId(javaId).thenAccept(entity -> {
                if (entity == null || !EntityTargets.same(scope, scoping.scope(connection), uuid, entity.uuid())) return;
                if (!(entity instanceof org.geysermc.geyser.entity.type.Entity internal)) return;
                if (!entity.definition().identifier().toString().equals(entry.modelId)) return;
                var original = internal.getJavaDefinition().defaultBedrockDefinition();
                retarget(internal, original, () -> scope.equals(scoping.scope(connection))
                        && !marked.containsKey(new Key(scope, uuid)), () -> {
                    entity.override(GeyserEntityDataTypes.SCALE, null);
                    entity.override(GeyserEntityDataTypes.WIDTH, null);
                    entity.override(GeyserEntityDataTypes.HEIGHT, null);
                    entity.override(GeyserEntityDataTypes.SEAT_OFFSET, null);
                });
                live.removeIf(l -> l.entity == internal);
            });
        }
        recheckScope(scope);
    }

    /** Despawns an entity from its Bedrock viewer and spawns it again with another Bedrock definition (Geyser internal route). */
    private void retarget(org.geysermc.geyser.entity.type.Entity entity, org.geysermc.geyser.entity.BedrockEntityDefinition target,
                          java.util.function.BooleanSupplier stillCurrent, Runnable beforeSpawn) {
        entity.getSession().ensureInEventLoop(() -> {
            try {
                if (!stillCurrent.getAsBoolean() || !entity.isValid()
                        || entity.getSession().getEntityCache().getEntityByJavaId(entity.javaId()) != entity) return;
                entity.despawnEntity();
                entity.bedrockDefinition(target);
                swapProperties(entity, target);
                beforeSpawn.run();
                entity.spawnEntity();
            } catch (RuntimeException failure) {
                logger.log(java.util.logging.Level.WARNING, "Entity model could not be swapped for a viewer", failure);
            }
        });
    }

    private static volatile java.lang.reflect.Field propertyManagerField;

    /**
     * Geyser builds an entity's property manager when it is constructed, from its definition. An entity that changes definition
     * (retarget) needs the new definition's, or its properties cannot be set ("no registered properties").
     */
    private void swapProperties(org.geysermc.geyser.entity.type.Entity entity, org.geysermc.geyser.entity.BedrockEntityDefinition target) {
        try {
            java.lang.reflect.Field field = propertyManagerField;
            if (field == null) {
                field = org.geysermc.geyser.entity.type.Entity.class.getDeclaredField("propertyManager");
                field.setAccessible(true);
                propertyManagerField = field;
            }
            var registered = target.registeredProperties();
            field.set(entity, registered == null || registered.isEmpty() ? null : new org.geysermc.geyser.entity.properties.GeyserEntityPropertyManager(registered));
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            logger.warning("Entity model properties could not be swapped for " + target.identifier() + ": " + failure);
        }
    }

    /** The model is gone together with its entities: drop the mark without respawning anything. */
    @Override
    public void forget(UUID uuid) {
        forget(LOCAL, uuid);
    }

    public void forget(String scope, UUID uuid) {
        Entry entry = marked.remove(new Key(scope, uuid));
        if (entry != null) {
            unlinkBones(entry);
            recheckScope(scope);
        }
    }

    /** Drops every mark of a scope (the backend's state is gone: its last Bedrock viewer left, or it restarted). Live entities are untouched. */
    public int clear(String scope) {
        int n = 0;
        for (var it = marked.entrySet().iterator(); it.hasNext();) {
            if (it.next().getKey().scope().equals(scope)) {
                it.remove();
                n++;
            }
        }
        boneLinks.remove(scope);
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

    public void bones(String scope, UUID uuid, java.util.Set<Integer> ids) {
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

    public void reveal(String scope, UUID uuid) {
        Entry entry = marked.get(new Key(scope, uuid));
        if (entry == null) return;
        for (Live l : live) {
            if (l.entry != entry) continue;
            for (long delay : new long[]{50, 150, 400, 1000}) {
                l.entity.getSession().scheduleInEventLoop(() -> unhideCurrent(l.entity, uuid, entry), delay, TimeUnit.MILLISECONDS);
            }
        }
    }

    /** Seat offset of the model's mount bone for riders (blocks, relative to the entity). */
    public void seat(UUID uuid, Vector3f offset) {
        Entry entry = marked.get(new Key(LOCAL, uuid));
        if (entry != null) entry.seat = offset;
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
        CustomEntityDefinition definition = definitions.get(entry.modelId);
        if (definition == null || !properties.containsKey(entry.modelId) || !scoping.usable(event.connection(), entry.modelId)) return;
        event.definition(definition);
        event.preSpawnConsumer(entity -> {
            ModelFrame frame = entry.frame;
            applyBody(entity, frame, entry);
            applyProperties(entity, entry.modelId, frame.values());
            spawned++;
            if (entity instanceof org.geysermc.geyser.entity.type.Entity internal) {
                Live record = new Live(internal, entry);
                live.add(record);
                // The Java metadata that carries the invisible flag arrives after the spawn: clear it a few times.
                for (long delay : new long[]{50, 150, 400, 1000, 2500}) {
                    internal.getSession().scheduleInEventLoop(() -> {
                        unhideCurrent(internal, event.uuid(), entry);
                    }, delay, TimeUnit.MILLISECONDS);
                }
            }
        });
    }

    private void applyBody(GeyserEntity entity, ModelFrame frame, Entry entry) {
        entity.override(GeyserEntityDataTypes.SCALE, frame.scale());
        if (frame.width() > 0) entity.override(GeyserEntityDataTypes.WIDTH, frame.width());
        if (frame.height() > 0) entity.override(GeyserEntityDataTypes.HEIGHT, frame.height());
        if (entry.seat != null) entity.override(GeyserEntityDataTypes.SEAT_OFFSET, entry.seat);
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    private void applyProperties(GeyserEntity entity, String modelId, Map<String, Number> values) {
        if (values.isEmpty()) return;
        Map<String, GeyserEntityProperty<?>> handles = properties.get(modelId);
        if (handles == null) return;
        entity.updatePropertiesBatched(batch -> {
            for (var e : values.entrySet()) {
                GeyserEntityProperty property = handles.get(e.getKey());
                if (property == null) continue;
                Object value = e.getValue() instanceof Float || e.getValue() instanceof Double ? (Object) e.getValue().floatValue() : (Object) e.getValue().intValue();
                batch.update(property, value);
            }
        }, false);
    }

    /**
     * ModelEngine and BetterModel hide their base entity with the invisible flag, which on Bedrock hides the custom
     * model too. Clears the flag on the session's event loop.
     */
    private void unhideCurrent(org.geysermc.geyser.entity.type.Entity entity, UUID uuid, Entry entry) {
        var session = entity.getSession();
        if (marked.get(new Key(entry.scope, uuid)) == entry && entry.scope.equals(scoping.scope(session))
                && session.getEntityCache().getEntityByJavaId(entity.javaId()) == entity) {
            unhide(entity);
        }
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

    public void update(String scope, int javaId, UUID uuid, ModelFrame frame, boolean full) {
        Entry entry = marked.get(new Key(scope, uuid));
        if (entry == null) return;
        ModelFrame previous = entry.sent;
        entry.frame = frame;
        Map<String, Number> changed = frame.changes(full ? null : previous);
        boolean body = !frame.sameBody(previous);
        entry.sent = frame;
        if (changed.isEmpty() && !body && !full) {
            // Nothing new for the model: no work on the sessions' threads.
            return;
        }
        for (GeyserConnection connection : GeyserApi.api().onlineConnections()) {
            if (!scope.equals(scoping.scope(connection))) continue;
            connection.entities().entityByJavaId(javaId).thenAccept(entity -> {
                if (marked.get(new Key(scope, uuid)) != entry || entity == null
                        || !EntityTargets.same(scope, scoping.scope(connection), uuid, entity.uuid())) return;
                if (!entity.definition().identifier().toString().equals(entry.modelId)) {
                    if (scoping.usable(connection, entry.modelId)) promote(entity, uuid, entry, frame);
                    return;
                }
                if (body) {
                    applyBody(entity, frame, entry);
                    if (entity instanceof org.geysermc.geyser.entity.type.Entity internal) internal.updateBedrockMetadata();
                }
                applyProperties(entity, entry.modelId, changed);
                // Safety net: a model plugin that re-sends its entity data hides the base entity again.
                if (full && entity instanceof org.geysermc.geyser.entity.type.Entity internal) internal.getSession().ensureInEventLoop(() -> unhideCurrent(internal, uuid, entry));
            });
        }
    }

    /**
     * The model was marked after Geyser spawned the entity (restored models, state changes at run time): respawn it for this
     * viewer as the model entity.
     */
    private void promote(GeyserEntity entity, UUID uuid, Entry entry, ModelFrame frame) {
        CustomEntityDefinition definition = definitions.get(entry.modelId);
        if (definition == null || !properties.containsKey(entry.modelId)) return;
        if (!(entity instanceof org.geysermc.geyser.entity.type.Entity internal)) return;
        if (!(definition instanceof org.geysermc.geyser.entity.BedrockEntityDefinition target)) return;
        retarget(internal, target, () -> entry.scope.equals(scoping.scope(internal.getSession()))
                && marked.get(new Key(entry.scope, uuid)) == entry, () -> {
            applyBody(entity, frame, entry);
            applyProperties(entity, entry.modelId, frame.values());
            live.add(new Live(internal, entry));
            for (long delay : new long[]{50, 150, 400, 1000, 2500}) {
                internal.getSession().scheduleInEventLoop(() -> {
                    unhideCurrent(internal, uuid, entry);
                }, delay, TimeUnit.MILLISECONDS);
            }
        });
    }

    public void sessionChanged(GeyserConnection connection) {
        if (connection instanceof org.geysermc.geyser.session.GeyserSession session) displayRecheck.accept(session);
    }

    public String displayScope(GeyserConnection connection) {
        return scoping.scope(connection);
    }

    public boolean suppressesDisplay(GeyserConnection connection, String scope, int javaId) {
        if (scope == null || !scope.equals(scoping.scope(connection))) return false;
        Map<Integer, Entry> links = boneLinks.get(scope);
        Entry entry = links == null ? null : links.get(javaId);
        return entry != null && has(entry.modelId) && scoping.usable(connection, entry.modelId);
    }

    private void recheckScope(String scope) {
        for (var connection : GeyserApi.api().onlineConnections()) {
            if (connection instanceof org.geysermc.geyser.session.GeyserSession session
                    && scope.equals(scoping.scope(session))) {
                session.ensureInEventLoop(() -> {
                    if (scope.equals(scoping.scope(session))) displayRecheck.accept(session);
                });
            }
        }
    }

    public void displayWithheld() { withheldSpawns.incrementAndGet(); }

    public void displayRemoved() { removedDisplays.incrementAndGet(); }

    @Override public int removedDisplays() { return removedDisplays.get(); }

    /** The Bedrock model entities currently alive across sessions (diagnostics). */
    public int liveEntities() {
        live.removeIf(l -> !l.entity.isValid());
        return live.size();
    }

    @Override public void close() {
        GeyserApi.api().eventBus().unregisterAll(registrar);
        marked.clear();
        live.clear();
        boneLinks.clear();
    }
}
