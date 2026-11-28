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

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.TimeUnit;
import java.util.logging.Logger;

/**
 * Entity render mode for ModelEngine and BetterModel models (experimental): one Bedrock custom entity per model,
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
public final class EntityModelBridge implements AutoCloseable {
    /** A marked entity. */
    private static final class Entry {
        final String modelId, provider, key;
        volatile ModelFrame frame, sent;
        volatile boolean mount;
        volatile Vector3f seat;

        Entry(String modelId, String provider, String key, ModelFrame frame) {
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

    private final EntityModelCatalog catalog;
    private final Logger logger;
    private final EventRegistrar registrar;
    private final Map<String, CustomEntityDefinition> definitions = new ConcurrentHashMap<>();
    private final Map<String, Map<String, GeyserEntityProperty<?>>> properties = new ConcurrentHashMap<>();
    private final Map<UUID, Entry> marked = new ConcurrentHashMap<>();
    private final Set<Live> live = ConcurrentHashMap.newKeySet();
    private volatile boolean defined;
    private volatile int spawned, events, matched;
    /** Told on a session's thread when a model entity spawned: its bone displays are checked again. */
    private volatile java.util.function.Consumer<org.geysermc.geyser.session.GeyserSession> spawnListener = session -> { };

    public void onSpawn(java.util.function.Consumer<org.geysermc.geyser.session.GeyserSession> listener) {
        spawnListener = listener == null ? session -> { } : listener;
    }

    public EntityModelBridge(Object owner, EntityModelCatalog catalog, Logger logger) {
        this.catalog = catalog;
        this.logger = logger;
        this.registrar = EventRegistrar.of(owner);
        com.siberanka.twilight.geyser.GeyserEvents.subscribe(registrar, GeyserDefineEntitiesEvent.class, this::define);
        com.siberanka.twilight.geyser.GeyserEvents.subscribe(registrar, GeyserDefineEntityPropertiesEvent.class, this::defineProperties);
        com.siberanka.twilight.geyser.GeyserEvents.subscribe(registrar, ServerSpawnEntityEvent.class, this::swap);
    }

    private void define(GeyserDefineEntitiesEvent event) {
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
        defined = count > 0;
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

    /** Whether Geyser has started with definitions for these models (they cannot be added later). */
    public boolean defined() { return defined; }

    /** Whether this model got its Bedrock entity when Geyser started. */
    public boolean has(String modelId) { return properties.containsKey(modelId); }

    public EntityModelCatalog catalog() { return catalog; }

    public int spawns() { return spawned; }

    /** Spawn events Geyser reported, and how many of them were marked entities (diagnostics). */
    public String spawnStats() { return events + " spawn events, " + matched + " marked"; }

    // ---- marking (any thread) ----

    /**
     * Shows this Java entity with the model's entity for Bedrock players. Call before the entity reaches a viewer
     * (the swap happens when Geyser spawns it); a viewer that already sees it keeps the old shape until it respawns.
     */
    public void mark(UUID uuid, String modelId, String provider, String key, ModelFrame frame) {
        marked.put(uuid, new Entry(modelId, provider, key, frame));
    }

    /** Back to the normal translation (display mode): for entities Geyser spawns from now on, and respawned as such for viewers who have it. */
    public void unmark(UUID uuid, int javaId) {
        Entry entry = marked.remove(uuid);
        if (entry == null || javaId < 0) return;
        for (GeyserConnection connection : GeyserApi.api().onlineConnections()) {
            connection.entities().entityByJavaId(javaId).thenAccept(entity -> {
                if (!(entity instanceof org.geysermc.geyser.entity.type.Entity internal)) return;
                if (!entity.definition().identifier().toString().equals(entry.modelId)) return;
                var original = internal.getJavaDefinition().defaultBedrockDefinition();
                retarget(internal, original, () -> {
                    entity.override(GeyserEntityDataTypes.SCALE, null);
                    entity.override(GeyserEntityDataTypes.WIDTH, null);
                    entity.override(GeyserEntityDataTypes.HEIGHT, null);
                    entity.override(GeyserEntityDataTypes.SEAT_OFFSET, null);
                });
                live.removeIf(l -> l.entity == internal);
                internal.getSession().scheduleInEventLoop(() -> spawnListener.accept(internal.getSession()), 100, TimeUnit.MILLISECONDS);
            });
        }
    }

    /** Despawns an entity from its Bedrock viewer and spawns it again with another Bedrock definition (Geyser internal route). */
    private static void retarget(org.geysermc.geyser.entity.type.Entity entity, org.geysermc.geyser.entity.BedrockEntityDefinition target, Runnable beforeSpawn) {
        entity.getSession().ensureInEventLoop(() -> {
            if (!entity.isValid()) return;
            entity.despawnEntity();
            entity.bedrockDefinition(target);
            beforeSpawn.run();
            entity.spawnEntity();
        });
    }

    public boolean isMarked(UUID uuid) { return marked.containsKey(uuid); }
    public int marked() { return marked.size(); }

    /** Seat offset of the model's mount bone for riders (blocks, relative to the entity). */
    public void seat(UUID uuid, Vector3f offset) {
        Entry entry = marked.get(uuid);
        if (entry != null) entry.seat = offset;
    }

    // ---- spawn (Geyser thread) ----

    private void swap(ServerSpawnEntityEvent event) {
        events++;
        Entry entry = marked.get(event.uuid());
        if (entry == null) return;
        matched++;
        CustomEntityDefinition definition = definitions.get(entry.modelId);
        if (definition == null || !properties.containsKey(entry.modelId)) return;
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
                        unhide(internal);
                        spawnListener.accept(internal.getSession());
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
    public void update(int javaId, UUID uuid, ModelFrame frame, boolean full) {
        Entry entry = marked.get(uuid);
        if (entry == null) return;
        ModelFrame previous = entry.sent;
        entry.frame = frame;
        Map<String, Number> changed = frame.changes(full ? null : previous);
        boolean body = !frame.sameBody(previous);
        entry.sent = frame;
        if (changed.isEmpty() && !body && !full) {
            // Nothing new for the model; only keep the base visible.
            if (!live.isEmpty()) guard(javaId);
            return;
        }
        for (GeyserConnection connection : GeyserApi.api().onlineConnections()) {
            connection.entities().entityByJavaId(javaId).thenAccept(entity -> {
                if (entity == null) return;
                if (!entity.definition().identifier().toString().equals(entry.modelId)) {
                    promote(entity, entry, frame);
                    return;
                }
                if (body) {
                    applyBody(entity, frame, entry);
                    if (entity instanceof org.geysermc.geyser.entity.type.Entity internal) internal.updateBedrockMetadata();
                }
                applyProperties(entity, entry.modelId, changed);
                if (entity instanceof org.geysermc.geyser.entity.type.Entity internal) unhide(internal);
            });
        }
    }

    /**
     * The model was marked after Geyser spawned the entity (restored models, state changes at run time): respawn it for this
     * viewer as the model entity.
     */
    private void promote(GeyserEntity entity, Entry entry, ModelFrame frame) {
        CustomEntityDefinition definition = definitions.get(entry.modelId);
        if (definition == null || !properties.containsKey(entry.modelId)) return;
        if (!(entity instanceof org.geysermc.geyser.entity.type.Entity internal)) return;
        if (!(definition instanceof org.geysermc.geyser.entity.BedrockEntityDefinition target)) return;
        retarget(internal, target, () -> {
            applyBody(entity, frame, entry);
            applyProperties(entity, entry.modelId, frame.values());
            live.add(new Live(internal, entry));
            for (long delay : new long[]{50, 150, 400, 1000, 2500}) {
                internal.getSession().scheduleInEventLoop(() -> {
                    unhide(internal);
                    spawnListener.accept(internal.getSession());
                }, delay, TimeUnit.MILLISECONDS);
            }
        });
    }

    private void guard(int javaId) {
        for (GeyserConnection connection : GeyserApi.api().onlineConnections()) {
            connection.entities().entityByJavaId(javaId).thenAccept(entity -> {
                if (entity instanceof org.geysermc.geyser.entity.type.Entity internal && entity.definition().identifier().toString().startsWith("twilight:m_")) unhide(internal);
            });
        }
    }

    // ---- display suppression (Geyser thread) ----

    /**
     * Whether a model bone display (item model {@code modelengine:<blueprint>/<bone>} or any {@code bettermodel:}
     * item) belongs to a model this session sees as an entity: such displays stay hidden, so the model shows once.
     * A display belongs to a model when it sits at the model's position (bone displays are placed at the base).
     */
    public boolean hides(org.geysermc.geyser.session.GeyserSession session, String itemModel, Vector3f position) {
        if (live.isEmpty() || itemModel == null) return false;
        boolean engine = itemModel.startsWith("modelengine:");
        String blueprint = null;
        if (engine) {
            String path = itemModel.substring("modelengine:".length());
            int slash = path.indexOf('/');
            blueprint = (slash < 0 ? path : path.substring(0, slash)).toLowerCase(java.util.Locale.ROOT);
        } else if (!itemModel.startsWith("bettermodel:")) {
            return false;
        }
        List<Live> dead = new ArrayList<>(0);
        boolean hidden = false;
        for (Live l : live) {
            if (!l.entity.isValid()) {
                dead.add(l);
                continue;
            }
            if (l.entity.getSession() != session) continue;
            if (engine != l.entry.provider.equals("modelengine")) continue;
            if (engine && !blueprint.equals(l.entry.key)) continue;
            Vector3f p = l.entity.getPosition();
            float dx = p.getX() - position.getX(), dz = p.getZ() - position.getZ(), dy = p.getY() - position.getY();
            // Bone displays are placed at the base's position (its feet on Java, the eye height on Bedrock).
            if (dx * dx + dz * dz < 4f && dy > -3f && dy < 3f) {
                hidden = true;
                break;
            }
        }
        if (!dead.isEmpty()) live.removeAll(dead);
        return hidden;
    }

    /** The Bedrock model entities currently alive across sessions (diagnostics). */
    public int liveEntities() {
        live.removeIf(l -> !l.entity.isValid());
        return live.size();
    }

    @Override public void close() {
        GeyserApi.api().eventBus().unregisterAll(registrar);
        marked.clear();
        live.clear();
    }
}
