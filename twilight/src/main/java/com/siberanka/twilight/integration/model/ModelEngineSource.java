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

    @Override public ModelSnapshot snapshot(Entity entity) {
        if (!available()) return null;
        Object modeled;
        try {
            modeled = modeledEntity.invoke(null, entity);
        } catch (ReflectiveOperationException | RuntimeException failure) {
            return null;
        }
        if (modeled == null || Reflect.bool(Reflect.call(modeled, "isDestroyed"))) return null;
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
        List<String> playing = new ArrayList<>();
        Object handler = Reflect.call(model, "getAnimationHandler");
        if (Reflect.call(handler, "getAnimations") instanceof Map<?, ?> animations) {
            for (Object property : animations.values()) {
                if (Reflect.bool(Reflect.call(property, "isEnded"))) continue;
                if (Reflect.call(property, "getName") instanceof String animation) playing.add(animation);
            }
        }
        float body = Reflect.number(Reflect.call(modeled, "getYBodyRot"), 0f), head = Reflect.number(Reflect.call(modeled, "getYHeadRot"), body);
        float pitch = Reflect.number(Reflect.call(modeled, "getXHeadRot"), 0f);
        float scale = 1f;
        if (Reflect.call(model, "getScale") != null) scale = Reflect.number(Reflect.call(Reflect.call(model, "getScale"), "x"), 1f);
        var box = entity.getBoundingBox();
        return new Snapshot(name.toLowerCase(Locale.ROOT), scale, (float) box.getWidthX(), (float) box.getHeight(), visible, tint,
                Reflect.bool(Reflect.call(model, "isMarkedHurt")), List.copyOf(playing), ModelFrames.wrap(head - body), pitch, unsupported);
    }

    /** 0xRRGGBB of a Bukkit colour, -1 for none and for white. */
    private static int color(Object color) {
        if (color == null || !(Reflect.call(color, "asRGB") instanceof Integer rgb)) return -1;
        return rgb == 0xFFFFFF ? -1 : rgb;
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
                            boolean hurt, List<String> animations, float headYaw, float headPitch, String unsupported) implements ModelSnapshot {
        @Override public String provider() { return "modelengine"; }
        @Override public float hitboxWidth() { return width; }
        @Override public float hitboxHeight() { return height; }
        @Override public Boolean visible(String boneId) { return visible.get(boneId.toLowerCase(Locale.ROOT)); }
        @Override public int tint(String boneId) { return tint.getOrDefault(boneId.toLowerCase(Locale.ROOT), -1); }
    }
}
