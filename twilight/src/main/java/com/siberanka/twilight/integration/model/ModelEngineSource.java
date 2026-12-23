/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.model;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.event.Event;
import org.bukkit.event.EventPriority;
import org.bukkit.event.Listener;
import org.bukkit.plugin.Plugin;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.function.Consumer;

/**
 * ModelEngine R4 through its public API, by reflection (premium: never linked, never copied): the modeled entity,
 * its active model, bone visibility and tints, the animation handler's playing animations and the head rotation.
 */
public final class ModelEngineSource implements ModelSource {
    private final Plugin engine;
    private final Listener marker = new Listener() {};
    private Method getApi;
    private Method getUpdaters;
    private java.lang.reflect.Field uuidLookup;
    private java.lang.reflect.Field ikField;
    private Method modeledEntity;
    private String apiFailure;
    private volatile boolean accessorsChecked;
    private volatile List<String> missingAccessors = List.of();

    ModelEngineSource(Plugin engine) {
        this.engine = engine;
        if (engine == null) {
            apiFailure = "plugin not installed";
            return;
        }
        try {
            ikField = Class.forName("com.ticxo.modelengine.api.model.bone.BoneBehaviorTypes", false,
                    engine.getClass().getClassLoader()).getField("IK");
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            // Older versions have no inverse-kinematics behavior.
        }
        try {
            Class<?> api = Class.forName("com.ticxo.modelengine.api.ModelEngineAPI", false, engine.getClass().getClassLoader());
            modeledEntity = api.getMethod("getModeledEntity", Entity.class);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unavailable) {
            modeledEntity = null;
            apiFailure = describeApiFailure(unavailable);
        }
        if (modeledEntity == null) return;
        try {
            Class<?> api = modeledEntity.getDeclaringClass();
            getApi = api.getMethod("getAPI");
            getUpdaters = api.getMethod("getModelUpdaters");
            var lookup = getUpdaters.getReturnType().getDeclaredField("uuidLookup");
            if (lookup.trySetAccessible()) uuidLookup = lookup;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            // Bukkit-backed models remain discoverable on builds without the R4 location-model index.
        }
    }

    @Override public String provider() { return "modelengine"; }

    @Override public boolean available() { return engine != null && modeledEntity != null && engine.isEnabled(); }

    @Override public String version() {
        try {
            return engine == null || engine.getDescription() == null ? "-" : engine.getDescription().getVersion();
        } catch (RuntimeException failure) {
            return "-";
        }
    }

    @Override public String apiStatus() {
        if (apiFailure != null) return apiFailure;
        List<String> missing = missingAccessors;
        return missing.isEmpty() ? "ok" : "incomplete, missing " + String.join(", ", missing);
    }

    static String describeApiFailure(Throwable t) {
        if (t instanceof ClassNotFoundException) return "class " + t.getMessage() + " not found";
        if (t instanceof NoSuchMethodException) return "method " + t.getMessage() + " not found";
        return t.getClass().getSimpleName() + (t.getMessage() == null ? "" : ": " + t.getMessage());
    }

    static List<String> missingAccessors(Object modeled) {
        List<String> missing = new ArrayList<>();
        checkAccessors(missing, modeled, "ModeledEntity", "getBase", "getModels", "getYBodyRot", "getYHeadRot", "getXHeadRot");
        if (Reflect.call(modeled, "getModels") instanceof Map<?, ?> models && !models.isEmpty()) {
            Object model = models.values().iterator().next();
            checkAccessors(missing, model, "ActiveModel", "getBlueprint", "getBones", "getScale", "getHitboxScale", "getModelRenderer", "getAnimationHandler");
            checkAccessors(missing, Reflect.call(model, "getModelRenderer"), "ModelRenderer", "getRendered");
        }
        return List.copyOf(missing);
    }

    private static void checkAccessors(List<String> missing, Object target, String owner, String... names) {
        if (target == null) return;
        for (String name : names) {
            if (Reflect.find(target.getClass(), name, 0) == null) missing.add(owner + "." + name);
        }
    }

    /** What the API says about an entity (diagnostics). */
    public String probe(Entity entity) {
        if (!available()) return "unavailable";
        try {
            Object modeled = modeledEntity.invoke(null, entity);
            if (modeled == null) return "no modeled entity";
            Object models = Reflect.call(modeled, "getModels");
            return "modeled " + modeled.getClass().getSimpleName() + " models=" + (models instanceof Map<?, ?> m ? m.keySet() : String.valueOf(models));
        } catch (ReflectiveOperationException | RuntimeException failure) {
            return "error " + failure;
        }
    }

    @Override public ModelSnapshot snapshot(Entity entity) {
        if (!available()) return null;
        Object modeled;
        try {
            modeled = modeledEntity.invoke(null, entity);
        } catch (ReflectiveOperationException | RuntimeException failure) {
            return null;
        }
        if (modeled == null) return null;
        // The hitbox and bone entities of a model answer with the same modeled entity: only the base entity itself is swapped.
        if (!(Reflect.call(Reflect.call(modeled, "getBase"), "getOriginal") instanceof Entity base) || !base.getUniqueId().equals(entity.getUniqueId())) return null;
        if (!accessorsChecked && Reflect.call(modeled, "getModels") instanceof Map<?, ?> models && !models.isEmpty()) {
            synchronized (this) {
                if (!accessorsChecked) {
                    missingAccessors = missingAccessors(modeled);
                    accessorsChecked = true;
                }
            }
        }
        return snapshot(modeled, entity.getBoundingBox(), ikType(ikField));
    }

    static ModelSnapshot snapshot(Object modeled, org.bukkit.util.BoundingBox box) {
        return snapshot(modeled, box, null);
    }

    private static Object ikType(java.lang.reflect.Field field) {
        if (field == null) return null;
        try {
            return field.get(null);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            return null;
        }
    }

    static ModelSnapshot snapshot(Object modeled, org.bukkit.util.BoundingBox box, Object ikType) {
        if (Reflect.bool(Reflect.call(modeled, "isDestroyed"))) return null;
        if (!(Reflect.call(modeled, "getModels") instanceof Map<?, ?> models) || models.isEmpty()) return null;
        String unsupported = models.size() > 1 ? "multiple-models" : null;
        Object model = models.values().iterator().next();
        Object blueprint = Reflect.call(model, "getBlueprint");
        if (!(Reflect.call(blueprint, "getName") instanceof String name)) return null;
        Map<String, Boolean> visible = new HashMap<>();
        Map<String, Integer> tint = new HashMap<>();
        int modelTint = color(Reflect.call(model, "getDefaultTint"));
        if (Reflect.call(model, "getBones") instanceof Map<?, ?> bones) {
            for (Object bone : bones.values()) {
                if (!(Reflect.call(bone, "getBoneId") instanceof String id)) continue;
                String key = id.toLowerCase(Locale.ROOT);
                visible.put(key, Reflect.bool(Reflect.call(bone, "isVisible")));
                int own = color(Reflect.call(bone, "getDefaultTint"));
                tint.put(key, own >= 0 ? own : modelTint);
                if (unsupported == null && Reflect.call(bone, "getManualAnimator") != null) unsupported = "manual-animator";
                if (unsupported == null && ikType != null && Reflect.bool(Reflect.call(bone, "hasBoneBehavior", ikType))) unsupported = "inverse-kinematics";
            }
        }
        List<String> playing = resolveAnimations(model, blueprint);
        float body = Reflect.number(Reflect.call(modeled, "getYBodyRot"), 0f), head = Reflect.number(Reflect.call(modeled, "getYHeadRot"), body);
        float pitch = Reflect.number(Reflect.call(modeled, "getXHeadRot"), 0f);
        float scale = 1f;
        if (Reflect.call(model, "getScale") != null) scale = Reflect.number(Reflect.call(Reflect.call(model, "getScale"), "x"), 1f);
        float width = box == null ? 0 : (float) box.getWidthX();
        float height = box == null ? 0 : (float) box.getHeight();
        Object main = Reflect.call(blueprint, "getMainHitbox");
        if (main != null) {
            float hitboxScale = Reflect.number(Reflect.call(Reflect.call(model, "getHitboxScale"), "x"), 1f);
            width = Reflect.number(Reflect.call(main, "getWidth"), width / Math.max(scale, 0.01f)) * hitboxScale;
            height = Reflect.number(Reflect.call(main, "getHeight"), height / Math.max(scale, 0.01f)) * hitboxScale;
        }
        UUID carrier = null;
        int carrierId = -1;
        Object renderer = Reflect.call(model, "getModelRenderer");
        Object hitbox = Reflect.call(renderer, "getHitbox");
        if (hitbox != null && Reflect.call(hitbox, "getHitboxUuid") instanceof UUID uuid) {
            carrier = uuid;
            carrierId = (int) Reflect.number(Reflect.call(hitbox, "getHitboxId"), -1);
        }
        var boneIds = rendererBoneIds(renderer);
        return new Snapshot(name.toLowerCase(Locale.ROOT), scale, width, height, visible, tint,
                Reflect.bool(Reflect.call(model, "isMarkedHurt")), List.copyOf(playing), ModelFrames.wrap(head - body), pitch, body,
                carrier, carrierId, boneIds, pivots(renderer, hitbox), unsupported);
    }

    static List<ModelWire.Target> pivots(Object renderer, Object hitbox) {
        ModelWire.Target display = identity(Reflect.call(renderer, "getPivot"), "getId", "getUuid");
        ModelWire.Target hitboxPivot = identity(hitbox, "getPivotId", "getPivotUuid");
        if (display == null) return hitboxPivot == null ? List.of() : List.of(hitboxPivot);
        if (hitboxPivot == null || display.equals(hitboxPivot)) return List.of(display);
        return List.of(display, hitboxPivot);
    }

    private static ModelWire.Target identity(Object object, String idGetter, String uuidGetter) {
        if (Reflect.call(object, idGetter) instanceof Integer id && id >= 0
                && Reflect.call(object, uuidGetter) instanceof UUID uuid) return new ModelWire.Target(id, uuid);
        return null;
    }

    /** Render data covers actual item-display IDs even when a pivot has not published its passenger list. */
    static java.util.Set<Integer> rendererBoneIds(Object renderer) {
        var ids = new java.util.HashSet<Integer>();
        readDisplays(Reflect.call(renderer, "getRendered"), ids);
        readDisplays(Reflect.call(renderer, "getSpawnQueue"), ids);
        Object pivot = Reflect.call(renderer, "getPivot");
        if (Reflect.call(pivot, "getPassengers") instanceof java.util.Collection<?> riders) {
            for (Object id : riders) if (id instanceof Integer i && i >= 0) ids.add(i);
        }
        return java.util.Set.copyOf(ids);
    }

    private static void readDisplays(Object queue, java.util.Set<Integer> ids) {
        if (!(queue instanceof Map<?, ?> bones)) return;
        for (Object bone : bones.values()) {
            if (!(Reflect.call(bone, "getModel") instanceof Map<?, ?> displays)) continue;
            for (Object display : displays.values()) {
                if (Reflect.call(display, "getId") instanceof Integer id && id >= 0) ids.add(id);
            }
        }
    }

    /**
     * The animations a Bedrock entity should play: every running animation (state-machine layers and manual plays, ended
     * ones not), highest blueprint priority first, and an animation that overrides (ModelEngine's override mode) hides all
     * of lower priority, since Bedrock would blend them instead of replacing them.
     */
    static List<String> resolveAnimations(Object model, Object blueprint) {
        Map<String, Object> running = new java.util.LinkedHashMap<>();
        Object handler = Reflect.call(model, "getAnimationHandler");
        if (Reflect.call(handler, "getAnimations") instanceof Map<?, ?> animations) {
            for (Object property : animations.values()) {
                if (Reflect.bool(Reflect.call(property, "isEnded"))) continue;
                if (Reflect.call(property, "getName") instanceof String animation) running.put(animation, property);
            }
        }
        List<String> order = new ArrayList<>();
        if (Reflect.call(blueprint, "getAnimationDescendingPriority") instanceof java.util.Collection<?> priority) {
            for (Object name : priority) if (name instanceof String n && running.containsKey(n)) order.add(n);
        }
        for (String name : running.keySet()) if (!order.contains(name)) order.add(name);
        List<String> result = new ArrayList<>();
        for (String name : order) {
            result.add(name);
            if (Reflect.bool(Reflect.call(running.get(name), "isOverride"))) break;
        }
        return result;
    }

    /** 0xRRGGBB of a Bukkit colour, -1 for none and for white. */
    private static int color(Object color) {
        if (color == null || !(Reflect.call(color, "asRGB") instanceof Integer rgb)) return -1;
        return rgb == 0xFFFFFF ? -1 : rgb;
    }

    @Override public void resend(Entity entity, UUID viewer) {
        if (!available()) return;
        try {
            resendModel(modeledEntity.invoke(null, entity), viewer);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // The model went away meanwhile.
        }
    }

    private static void resendModel(Object modeled, UUID viewer) {
        if (!(Reflect.call(modeled, "getModels") instanceof Map<?, ?> models)) return;
        for (Object model : models.values()) Reflect.call(Reflect.call(model, "getModelRenderer"), "pushFullUpdate", viewer);
    }

    @Override public void listen(Plugin owner, Consumer<Entity> added, Consumer<Entity> removed) {
        listen(owner, added, removed, model -> {});
    }

    void listen(Plugin owner, Consumer<Entity> added, Consumer<Entity> removed, Consumer<LocationModel> synthetic) {
        if (!available()) return;
        register(owner, marker, "com.ticxo.modelengine.api.events.AddModelEvent", added, synthetic);
        register(owner, marker, "com.ticxo.modelengine.api.events.RemoveModelEvent", removed, model -> {});
    }

    @Override public void unlisten() {
        org.bukkit.event.HandlerList.unregisterAll(marker);
    }

    void models(Consumer<Entity> entities, Consumer<LocationModel> discover) {
        if (uuidLookup == null || !available()) return;
        try {
            Object api = getApi.invoke(null);
            if (api != null && uuidLookup.get(getUpdaters.invoke(api)) instanceof java.util.concurrent.ConcurrentMap<?, ?> models) {
                discoverModels(models, entities, discover, ikField);
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError ignored) {
            // Location-model events provide discovery when the index is unavailable.
        }
    }

    static void discoverModels(java.util.concurrent.ConcurrentMap<?, ?> models, Consumer<Entity> entities,
                               Consumer<LocationModel> discover) {
        discoverModels(models, entities, discover, null);
    }

    private static void discoverModels(java.util.concurrent.ConcurrentMap<?, ?> models, Consumer<Entity> entities,
                                       Consumer<LocationModel> discover, java.lang.reflect.Field ikField) {
        models.forEach((id, modeled) -> {
            Object base = Reflect.call(modeled, "getBase");
            if (!(id instanceof UUID uuid) || base == null) return;
            if (Reflect.call(base, "getOriginal") instanceof Entity entity) entities.accept(entity);
            else discover.accept(new LocationModel(uuid, modeled, base, ikField));
        });
    }

    record LocationModel(UUID id, Object modeled, Object base, java.lang.reflect.Field ikField) {
        LocationModel(UUID id, Object modeled, Object base) {
            this(id, modeled, base, null);
        }

        Location location() {
            return Reflect.call(base, "getLocation") instanceof Location at && at.getWorld() != null ? at.clone() : null;
        }

        ModelSnapshot snapshot() {
            var box = Reflect.call(base, "getBoundingBox");
            return ModelEngineSource.snapshot(modeled, box instanceof org.bukkit.util.BoundingBox bounds ? bounds : null, ikType(ikField));
        }

        void resend(UUID viewer) {
            resendModel(modeled, viewer);
        }
    }

    @SuppressWarnings("unchecked")
    private void register(Plugin owner, Listener marker, String eventName, Consumer<Entity> consumer, Consumer<LocationModel> synthetic) {
        try {
            Class<? extends Event> type = (Class<? extends Event>) Class.forName(eventName, false, engine.getClass().getClassLoader());
            Bukkit.getPluginManager().registerEvent(type, marker, EventPriority.MONITOR, (listener, event) -> {
                if (!type.isInstance(event)) return;
                Object modeled = Reflect.call(event, "getTarget");
                Object base = Reflect.call(modeled, "getBase");
                if (Reflect.call(base, "getOriginal") instanceof Entity entity) consumer.accept(entity);
                else if (Reflect.call(base, "getUUID") instanceof UUID id) synthetic.accept(new LocationModel(id, modeled, base, ikField));
            }, owner, true);
        } catch (ReflectiveOperationException | LinkageError missing) {
            owner.getLogger().warning("ModelEngine event " + eventName + " is unavailable; models are found by scanning only.");
        }
    }

    private record Snapshot(String key, float scale, float width, float height, Map<String, Boolean> visible, Map<String, Integer> tint,
                            boolean hurt, List<String> animations, float headYaw, float headPitch, float bodyYaw,
                            UUID carrierUuid, int carrierId, java.util.Set<Integer> boneIds, List<ModelWire.Target> pivots, String unsupported) implements ModelSnapshot {
        @Override public String provider() { return "modelengine"; }
        @Override public float hitboxWidth() { return width; }
        @Override public float hitboxHeight() { return height; }
        @Override public Boolean visible(String boneId) { return visible.get(boneId.toLowerCase(Locale.ROOT)); }
        @Override public int tint(String boneId) { return tint.getOrDefault(boneId.toLowerCase(Locale.ROOT), -1); }
    }
}
