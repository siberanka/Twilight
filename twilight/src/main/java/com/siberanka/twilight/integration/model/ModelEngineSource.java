/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.model;

import org.bukkit.Bukkit;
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
    private final Plugin engine = Bukkit.getPluginManager().getPlugin("ModelEngine");
    private Method modeledEntity;

    public ModelEngineSource() {
        if (engine == null) return;
        try {
            Class<?> api = Class.forName("com.ticxo.modelengine.api.ModelEngineAPI", false, engine.getClass().getClassLoader());
            modeledEntity = api.getMethod("getModeledEntity", Entity.class);
        } catch (ReflectiveOperationException | LinkageError unavailable) {
            modeledEntity = null;
        }
    }

    @Override public String provider() { return "modelengine"; }

    @Override public boolean available() { return engine != null && modeledEntity != null && engine.isEnabled(); }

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
        if (modeled == null || Reflect.bool(Reflect.call(modeled, "isDestroyed"))) return null;
        // The hitbox and bone entities of a model answer with the same modeled entity: only the base entity itself is swapped.
        if (!(Reflect.call(Reflect.call(modeled, "getBase"), "getOriginal") instanceof Entity base) || !base.getUniqueId().equals(entity.getUniqueId())) return null;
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
            }
        }
        List<String> playing = resolveAnimations(model, blueprint);
        float body = Reflect.number(Reflect.call(modeled, "getYBodyRot"), 0f), head = Reflect.number(Reflect.call(modeled, "getYHeadRot"), body);
        float pitch = Reflect.number(Reflect.call(modeled, "getXHeadRot"), 0f);
        float scale = 1f;
        if (Reflect.call(model, "getScale") != null) scale = Reflect.number(Reflect.call(Reflect.call(model, "getScale"), "x"), 1f);
        var box = entity.getBoundingBox();
        float width = (float) box.getWidthX(), height = (float) box.getHeight();
        Object main = Reflect.call(blueprint, "getMainHitbox");
        if (main != null) {
            float hitboxScale = Reflect.number(Reflect.call(Reflect.call(model, "getHitboxScale"), "x"), 1f);
            width = Reflect.number(Reflect.call(main, "getWidth"), width / Math.max(scale, 0.01f)) * hitboxScale;
            height = Reflect.number(Reflect.call(main, "getHeight"), height / Math.max(scale, 0.01f)) * hitboxScale;
        }
        UUID carrier = null;
        int carrierId = -1;
        Object hitbox = Reflect.call(Reflect.call(model, "getModelRenderer"), "getHitbox");
        if (hitbox != null && Reflect.call(hitbox, "getHitboxUuid") instanceof UUID uuid) {
            carrier = uuid;
            carrierId = (int) Reflect.number(Reflect.call(hitbox, "getHitboxId"), -1);
        }
        java.util.Set<Integer> boneIds = new java.util.HashSet<>();
        Object pivot = Reflect.call(Reflect.call(model, "getModelRenderer"), "getPivot");
        if (Reflect.call(pivot, "getPassengers") instanceof java.util.Collection<?> riders) {
            for (Object id : riders) if (id instanceof Integer i) boneIds.add(i);
        }
        return new Snapshot(name.toLowerCase(Locale.ROOT), scale, width, height, visible, tint,
                Reflect.bool(Reflect.call(model, "isMarkedHurt")), List.copyOf(playing), ModelFrames.wrap(head - body), pitch, body,
                carrier, carrierId, java.util.Set.copyOf(boneIds), unsupported);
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
            Object modeled = modeledEntity.invoke(null, entity);
            if (!(Reflect.call(modeled, "getModels") instanceof Map<?, ?> models)) return;
            for (Object model : models.values()) Reflect.call(Reflect.call(model, "getModelRenderer"), "pushFullUpdate", viewer);
        } catch (ReflectiveOperationException | RuntimeException ignored) {
            // The model went away meanwhile.
        }
    }

    @Override public void listen(Plugin owner, Consumer<Entity> added, Consumer<Entity> removed) {
        if (!available()) return;
        Listener marker = new Listener() {};
        register(owner, marker, "com.ticxo.modelengine.api.events.AddModelEvent", added);
        register(owner, marker, "com.ticxo.modelengine.api.events.RemoveModelEvent", removed);
    }

    @SuppressWarnings("unchecked")
    private void register(Plugin owner, Listener marker, String eventName, Consumer<Entity> consumer) {
        try {
            Class<? extends Event> type = (Class<? extends Event>) Class.forName(eventName, false, engine.getClass().getClassLoader());
            Bukkit.getPluginManager().registerEvent(type, marker, EventPriority.MONITOR, (listener, event) -> {
                if (!type.isInstance(event)) return;
                Object base = Reflect.call(Reflect.call(event, "getTarget"), "getBase");
                if (Reflect.call(base, "getOriginal") instanceof Entity entity) consumer.accept(entity);
            }, owner, true);
        } catch (ReflectiveOperationException | LinkageError missing) {
            owner.getLogger().warning("ModelEngine event " + eventName + " is unavailable; models are found by scanning only.");
        }
    }

    private record Snapshot(String key, float scale, float width, float height, Map<String, Boolean> visible, Map<String, Integer> tint,
                            boolean hurt, List<String> animations, float headYaw, float headPitch, float bodyYaw,
                            UUID carrierUuid, int carrierId, java.util.Set<Integer> boneIds, String unsupported) implements ModelSnapshot {
        @Override public String provider() { return "modelengine"; }
        @Override public float hitboxWidth() { return width; }
        @Override public float hitboxHeight() { return height; }
        @Override public Boolean visible(String boneId) { return visible.get(boneId.toLowerCase(Locale.ROOT)); }
        @Override public int tint(String boneId) { return tint.getOrDefault(boneId.toLowerCase(Locale.ROOT), -1); }
    }
}
