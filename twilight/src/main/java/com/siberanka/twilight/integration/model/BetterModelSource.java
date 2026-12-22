/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.model;

import org.bukkit.Bukkit;
import org.bukkit.entity.Entity;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * BetterModel (MIT) through its public API, by reflection so that 3.3.x and 3.4.x both work and Twilight links nothing:
 * the entity's tracker registry, the tracker's bones (display ids, visibility, tint, running animation), scale and the
 * entity's head and body angles. Entities carry the model themselves (BetterModel keeps the base entity, hidden by an
 * invisible flag), so the entity is the carrier. Dummy trackers have no entity (handled by the runtime).
 */
public final class BetterModelSource implements ModelSource {
    private static final int NO_TINT = 0xFFFFFF;

    private final Plugin plugin;
    private String apiFailure;
    private Method registryOrNull, platform, eventBus;
    private volatile boolean listening;
    private final List<Runnable> subscriptions = new ArrayList<>();
    private ClassLoader loader;
    /** Trackers announced by the create event; the registry learns them only after the event returns. */
    private final Map<UUID, Object> created = new java.util.concurrent.ConcurrentHashMap<>();
    private final Map<Class<?>, Field> tintFields = new java.util.concurrent.ConcurrentHashMap<>();

    BetterModelSource(Plugin plugin) {
        this.plugin = plugin;
        if (plugin == null) {
            apiFailure = "plugin not installed";
            return;
        }
        try {
            loader = plugin.getClass().getClassLoader();
            Class<?> api = Class.forName("kr.toxicity.model.api.BetterModel", false, loader);
            registryOrNull = api.getMethod("registryOrNull", UUID.class);
            platform = api.getMethod("platform");
            eventBus = api.getMethod("eventBus");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            registryOrNull = null;
            apiFailure = ModelEngineSource.describeApiFailure(unavailable);
        }
    }

    @Override public String provider() { return "bettermodel"; }

    @Override public boolean available() { return plugin != null && registryOrNull != null && plugin.isEnabled(); }

    /** The plugin version (diagnostics). */
    @Override public String version() {
        try {
            return plugin == null || plugin.getDescription() == null ? "-" : plugin.getDescription().getVersion();
        } catch (RuntimeException failure) {
            return "-";
        }
    }

    @Override public String apiStatus() { return apiFailure == null ? "ok" : apiFailure; }

    private Object registry(UUID uuid) {
        try {
            return registryOrNull.invoke(null, uuid);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            return null;
        }
    }

    /** The live trackers of an entity: the registry's, else the one its create event announced. */
    private List<Object> liveTrackers(Entity entity) {
        UUID uuid = entity.getUniqueId();
        Object announced = created.get(uuid);
        List<Object> live = new ArrayList<>();
        Object registry = registry(uuid);
        if (registry != null && !Reflect.bool(Reflect.call(registry, "isClosed")) && Reflect.call(registry, "trackers") instanceof Collection<?> trackers) {
            for (Object t : trackers) if (currentCarrier(t, entity)) live.add(t);
        }
        if (announced != null) {
            if (!currentCarrier(announced, entity) || live.stream().anyMatch(t -> t == announced)) {
                created.remove(uuid, announced);
            } else if (live.isEmpty()) live.add(announced);
        }
        return live;
    }

    static boolean currentCarrier(Object tracker, Entity entity) {
        if (Reflect.bool(Reflect.call(tracker, "isClosed"))) return false;
        Entity carrier = bukkitEntity(Reflect.call(tracker, "sourceEntity"));
        return carrier == null || carrier == entity;
    }

    @Override public ModelSnapshot snapshot(Entity entity) {
        if (!available() || entity == null) return null;
        List<Object> live = liveTrackers(entity);
        if (live.isEmpty()) return null;
        return read(live.get(0), entity, live.size() > 1 ? "multiple-models" : null);
    }

    /** A snapshot of one tracker. */
    ModelSnapshot read(Object tracker, Entity carrier, String unsupported) {
        Object renderer = Reflect.call(tracker, "renderer");
        Object named = Reflect.call(renderer, "name");
        if (!(named instanceof String name)) named = Reflect.call(tracker, "name");
        if (!(named instanceof String key)) return null;
        // Player-skin models (limbs) are displays: the converter has no entity model for them anyway.
        Map<String, Boolean> visible = new HashMap<>();
        Map<String, Integer> tint = new HashMap<>();
        Set<String> running = new LinkedHashSet<>();
        Set<Integer> ids = new HashSet<>();
        for (Object bone : allBones(tracker)) {
            Object display = Reflect.call(bone, "getDisplay");
            if (display != null && Reflect.call(display, "id") instanceof Integer id) ids.add(id);
            Object boneName = Reflect.call(bone, "name");
            String plain = Reflect.call(boneName, "name") instanceof String s ? s.toLowerCase(Locale.ROOT) : null;
            String raw = Reflect.call(boneName, "rawName") instanceof String s ? EntityModelCatalog.boneId(s) : null;
            // BetterModel keeps hidden-at-rest bones out of the model itself; a bone is only ever hidden further at run time.
            Boolean shown = display != null && Reflect.bool(Reflect.call(display, "invisible")) ? Boolean.FALSE : null;
            int color = tintOf(bone);
            for (String id : new String[]{plain, raw}) {
                if (id == null) continue;
                if (shown != null) visible.put(id, shown);
                tint.put(id, color);
            }
            if (Reflect.call(Reflect.call(bone, "runningAnimation"), "name") instanceof String animation) running.add(animation);
        }
        Object scaler = Reflect.call(tracker, "scaler");
        float scale = Reflect.number(Reflect.call(scaler, "scale", tracker), 1f);
        Object source = Reflect.call(tracker, "sourceEntity");
        float carrierYaw = carrier.getLocation().getYaw();
        float pitch = Reflect.number(Reflect.call(source, "pitch"), 0f);
        float body = Reflect.number(Reflect.call(source, "bodyYaw"), carrierYaw);
        // The model turns with BetterModel's own rotation when it has one (its body rotator smooths the entity's yaw).
        Object rotation = Reflect.call(tracker, "rotation");
        if (Reflect.call(rotation, "y") instanceof Number y && Float.isFinite(y.floatValue())) body = y.floatValue();
        float head = Reflect.number(Reflect.call(source, "headYaw"), body);
        var box = carrier.getBoundingBox();
        return new Snapshot(key.toLowerCase(Locale.ROOT), scale, (float) box.getWidthX(), (float) box.getHeight(), visible, tint,
                List.copyOf(running), ModelFrames.wrap(head - body), pitch, body, carrierYaw, carrier.getUniqueId(), carrier.getEntityId(),
                Set.copyOf(ids), unsupported);
    }

    /** Every bone of the tracker, parents and children, once each. */
    private static Collection<Object> allBones(Object tracker) {
        Set<Object> all = java.util.Collections.newSetFromMap(new java.util.IdentityHashMap<>());
        List<Object> ordered = new ArrayList<>();
        if (Reflect.call(tracker, "bones") instanceof Collection<?> roots) {
            for (Object root : roots) {
                if (all.add(root)) ordered.add(root);
                if (Reflect.call(root, "flattenBones") instanceof Collection<?> below) {
                    for (Object b : below) if (all.add(b)) ordered.add(b);
                }
            }
        }
        return ordered;
    }

    /** The bone tint as 0xRRGGBB, -1 for none (BetterModel keeps it in a private field of the bone; absent in a future build means no tint). */
    private int tintOf(Object bone) {
        Field field = tintFields.computeIfAbsent(bone.getClass(), type -> {
            try {
                Field f = type.getDeclaredField("tint");
                f.setAccessible(true);
                return f;
            } catch (ReflectiveOperationException | RuntimeException | LinkageError missing) {
                return null;
            }
        });
        if (field == null) return -1;
        try {
            int rgb = field.getInt(bone) & 0xFFFFFF;
            return rgb == NO_TINT ? -1 : rgb;
        } catch (ReflectiveOperationException | RuntimeException failure) {
            return -1;
        }
    }

    /** What the API says about an entity (diagnostics). */
    public String probe(Entity entity) {
        if (!available()) return "unavailable";
        return "trackers=" + liveTrackers(entity).size();
    }

    @Override public void resend(Entity entity, UUID viewer) {
        if (!available()) return;
        Object registry = registry(entity.getUniqueId());
        if (registry == null) return;
        // BetterModel remembers who sees a tracker: remove the viewer and spawn again, which sends every bone display afresh.
        Object player = player(viewer);
        if (player == null) return;
        Reflect.call(registry, "remove", player);
        Reflect.call(registry, "spawnIfNotSpawned", player);
    }

    /** BetterModel's platform wrapper of a Bukkit player. */
    Object player(UUID uuid) {
        try {
            return Reflect.call(Reflect.call(platform.invoke(null), "adapter"), "player", uuid);
        } catch (ReflectiveOperationException | RuntimeException failure) {
            return null;
        }
    }

    @Override public void listen(Plugin owner, Consumer<Entity> added, Consumer<Entity> removed) {
        if (!available()) return;
        listening = true;
        subscribe(owner, "kr.toxicity.model.api.event.CreateEntityTrackerEvent", true, added);
        subscribe(owner, "kr.toxicity.model.api.event.CloseTrackerEvent", false, removed);

    }

    @Override public void unlisten() {
        listening = false;
        subscriptions.forEach(Runnable::run);
        subscriptions.clear();
        created.clear();
        tintFields.clear();
    }

    /** The Bukkit entity behind BetterModel's entity wrapper ({@code BaseEntity.platform().source()}), or null. */
    static Entity bukkitEntity(Object wrapper) {
        if (Reflect.call(wrapper, "source") instanceof Entity direct) return direct;
        return Reflect.call(Reflect.call(wrapper, "platform"), "source") instanceof Entity entity ? entity : null;
    }

    @SuppressWarnings({"unchecked", "rawtypes"})
    void subscribe(Plugin owner, String eventName, boolean creation, Consumer<Entity> consumer) {
        try {
            Class<?> type = Class.forName(eventName, false, loader);
            Object bus = eventBus.invoke(null);
            Object app = platform.invoke(null);
            // The Bukkit bus takes the plugin itself (the listener goes away with it); the generic one takes the platform.
            Method subscribeMethod = null;
            for (Method m : bus.getClass().getMethods()) {
                if (!m.getName().equals("subscribe") || m.getParameterCount() != 3) continue;
                if (m.getParameterTypes()[0].isInstance(owner)) { subscribeMethod = m; app = owner; break; }
                if (subscribeMethod == null && m.getParameterTypes()[0].isInstance(app)) subscribeMethod = m;
            }
            if (subscribeMethod == null) throw new NoSuchMethodException("subscribe");
            Consumer handler = event -> {
                if (!listening || !available()) return;
                try {
                    Object tracker = Reflect.call(event, "tracker");
                    Object source = Reflect.call(tracker, "sourceEntity");
                    if (!(Reflect.call(source, "uuid") instanceof UUID uuid)) return;
                    if (creation) created.put(uuid, tracker);
                    else created.remove(uuid, tracker);
                    // The wrapper knows its Bukkit entity; a lookup by id is only allowed on the main thread (BetterModel fires these
                    // events from its workers and from Geyser's connection threads, where the lookup is refused).
                    Entity carrier = bukkitEntity(source);
                    if (carrier == null && !EntityModelRuntime.isFolia() && Bukkit.isPrimaryThread()) carrier = Bukkit.getEntity(uuid);
                    if (carrier != null) consumer.accept(carrier);
                } catch (RuntimeException failure) {
                    owner.getLogger().fine("BetterModel event ignored: " + failure);
                }
            };
            Method unregister = subscribeMethod.getReturnType().getMethod("unregister");
            Object subscription = subscribeMethod.invoke(bus, app, type, handler);
            if (subscription != null) subscriptions.add(() -> {
                try {
                    unregister.invoke(subscription);
                } catch (ReflectiveOperationException | RuntimeException failure) {
                    owner.getLogger().fine("Could not unregister BetterModel event: " + failure);
                }
            });
        } catch (ReflectiveOperationException | LinkageError | RuntimeException missing) {
            owner.getLogger().warning("BetterModel event " + eventName.substring(eventName.lastIndexOf('.') + 1) + " is unavailable; models are found by scanning only.");
        }
    }

    private record Snapshot(String key, float scale, float width, float height, Map<String, Boolean> visible, Map<String, Integer> tint,
                            List<String> animations, float headYaw, float headPitch, float bodyYaw, float carrierYaw,
                            UUID carrierUuid, int carrierId, Set<Integer> boneIds, String unsupported) implements ModelSnapshot {
        @Override public String provider() { return "bettermodel"; }
        @Override public float hitboxWidth() { return width; }
        @Override public float hitboxHeight() { return height; }
        @Override public boolean hurt() { return false; }
        @Override public Boolean visible(String boneId) { return visible.get(boneId.toLowerCase(Locale.ROOT)); }
        @Override public int tint(String boneId) { return tint.getOrDefault(boneId.toLowerCase(Locale.ROOT), -1); }
    }
}
