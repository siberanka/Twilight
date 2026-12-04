/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.model;

import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/** Maps a provider's {@link ModelSnapshot} onto the property layout of a converted model ({@link EntityModelCatalog.Model}). */
public final class ModelFrames {
    /** Tint overlay strength (of 63) of a bone tint and of the damage flash. */
    static final int TINT_ALPHA = 32, HURT_ALPHA = 38;

    private ModelFrames() {}

    /** The frame for a model at rest in the blueprint (default property values, scale 1). */
    public static ModelFrame rest(EntityModelCatalog.Model model) {
        Map<String, Number> values = new LinkedHashMap<>();
        for (var p : model.properties()) values.put(p.name(), p.decimal() ? (Number) (float) p.def() : (Number) (int) p.def());
        return new ModelFrame(values, 1f, 0f, 0f);
    }

    public static ModelFrame map(EntityModelCatalog.Model model, ModelSnapshot s) {
        Map<String, Number> v = new LinkedHashMap<>(rest(model).values());
        // Playing animations: one bit each (24 per int).
        Set<String> playing = new HashSet<>();
        for (String name : s.animations()) playing.add(name.toLowerCase(Locale.ROOT));
        Map<String, Integer> ints = new HashMap<>();
        for (var a : model.animations()) {
            if (a.name() != null && playing.contains(a.name().toLowerCase(Locale.ROOT))) ints.merge(a.property(), 1 << a.bit(), (x, y) -> x | y);
        }
        for (var p : model.properties()) if (p.name().matches("twilight:a\\d+")) v.put(p.name(), ints.getOrDefault(p.name(), 0));
        // Bone visibility: the provider's state, else the blueprint's; a hidden bone hides its subtree.
        int n = model.bones().size();
        boolean[] shown = new boolean[n];
        for (int i = 0; i < n; i++) {
            var b = model.bones().get(i);
            Boolean now = s.visible(b.id());
            boolean own = now != null ? now : b.visible();
            shown[i] = own && (b.parent() < 0 || shown[b.parent()]);
        }
        Map<String, Integer> visible = new HashMap<>();
        Map<Integer, Integer> tints = new HashMap<>();
        Map<Integer, Integer> counts = new HashMap<>();
        for (int i = 0; i < n; i++) {
            var b = model.bones().get(i);
            if (b.bit() < 0) continue;
            String name = "twilight:b" + b.bit() / 24;
            if (shown[i]) visible.merge(name, 1 << (b.bit() % 24), (x, y) -> x | y);
            int tint = s.tint(b.id());
            if (tint >= 0 && tint != 0xFFFFFF) counts.merge(tint, 1, Integer::sum);
            tints.put(i, tint);
        }
        for (var p : model.properties()) if (p.name().matches("twilight:b\\d+")) v.put(p.name(), visible.getOrDefault(p.name(), 0));
        // Tint: one overlay colour per model (the most used bone tint), or the damage flash on every bone.
        int color = -1, alpha = TINT_ALPHA;
        if (s.hurt()) {
            color = 0xFF0000;
            alpha = HURT_ALPHA;
        } else {
            int best = 0;
            for (var e : counts.entrySet()) if (e.getValue() > best) { best = e.getValue(); color = e.getKey(); }
        }
        Map<String, Integer> mask = new HashMap<>();
        if (color >= 0) {
            for (int i = 0; i < n; i++) {
                var b = model.bones().get(i);
                if (b.bit() < 0) continue;
                if (s.hurt() || tints.getOrDefault(i, -1) == color) mask.merge("twilight:t" + b.bit() / 24, 1 << (b.bit() % 24), (x, y) -> x | y);
            }
        }
        for (var p : model.properties()) if (p.name().matches("twilight:t\\d+")) v.put(p.name(), mask.getOrDefault(p.name(), 0));
        v.put("twilight:tint", color < 0 ? 0 : (((color >> 16) & 255) >> 2) << 18 | (((color >> 8) & 255) >> 2) << 12 | ((color & 255) >> 2) << 6 | alpha);
        v.put("twilight:hx", clamp(s.headPitch(), -180, 180));
        v.put("twilight:hy", clamp(s.headYaw(), -180, 180));
        // The model turns with its root bones, by the body yaw minus what the Bedrock actor already turns with (a living carrier
        // rotates on Java and Geyser applies that yaw to the actor; ModelEngine's hitbox entity never rotates).
        if (v.containsKey("twilight:mry")) v.put("twilight:mry", clamp(ModelFrames.wrap(s.bodyYaw() - s.carrierYaw()), -3600, 3600));
        float scale = s.scale() > 0 ? s.scale() : 1f;
        return new ModelFrame(v, scale, s.hitboxWidth(), s.hitboxHeight());
    }

    /** Wraps an angle to -180..180. */
    public static float wrap(float degrees) {
        float d = degrees % 360f;
        if (d > 180f) d -= 360f;
        if (d < -180f) d += 360f;
        return d;
    }

    private static float clamp(float value, float min, float max) {
        return Float.isFinite(value) ? Math.max(min, Math.min(max, value)) : 0f;
    }
}
