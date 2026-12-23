/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.compiler.entity;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.util.HashSet;
import java.util.Optional;
import java.util.Set;

/**
 * The Bedrock rules an entity model must meet, found in the W6 P0 spike. A model that breaks one is shown in display
 * mode instead (the converter reports the reason once); nothing here fails a build.
 */
public final class EntityModelValidator {
    public static final int MAX_TEXTURE_SIDE = 4096;
    public static final int MAX_CUBES = 6000;
    public static final int MAX_BONES = 1500;
    public static final int MAX_GEOMETRY_BYTES = 6 * 1024 * 1024;

    private EntityModelValidator() {}

    /** @return the reason the model cannot be an entity model, or empty when it is valid */
    public static Optional<String> validate(JsonObject entity, JsonObject geometry, int textureWidth, int textureHeight,
                                            int cubes, int geometryBytes, PropertyPlanner.Plan plan) {
        if (textureWidth < 1 || textureHeight < 1 || textureWidth > MAX_TEXTURE_SIDE || textureHeight > MAX_TEXTURE_SIDE) {
            return Optional.of("texture-too-large");
        }
        if (cubes > MAX_CUBES) return Optional.of("geometry-too-large");
        if (geometryBytes > MAX_GEOMETRY_BYTES) return Optional.of("geometry-too-large");
        if (!plan.fits()) return Optional.of("property-budget");
        for (PropertyPlanner.Property p : plan.properties()) {
            if (p.type().equals("int") && (p.min() < 0 || p.max() > (1 << PropertyPlanner.BITS))) return Optional.of("property-range");
        }
        JsonObject description = entity.getAsJsonObject("minecraft:client_entity").getAsJsonObject("description");
        if (!description.has("animations") || description.getAsJsonObject("animations").size() == 0) return Optional.of("empty-animations");
        JsonObject scripts = description.has("scripts") ? description.getAsJsonObject("scripts") : null;
        if (scripts == null || !scripts.has("animate") || scripts.getAsJsonArray("animate").isEmpty()) return Optional.of("empty-animate");
        if (!description.has("render_controllers") || description.getAsJsonArray("render_controllers").isEmpty()) return Optional.of("empty-render-controllers");
        JsonObject animations = description.getAsJsonObject("animations");
        for (JsonElement entry : scripts.getAsJsonArray("animate")) {
            String key = entry.isJsonPrimitive() ? entry.getAsString() : entry.getAsJsonObject().keySet().iterator().next();
            if (!animations.has(key)) return Optional.of("animate-without-animation");
        }
        JsonArray bones = geometry.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject().getAsJsonArray("bones");
        if (bones.isEmpty()) return Optional.of("no-bones");
        // Geometry includes one additional model-turning bone.
        if (bones.size() > MAX_BONES + 1) return Optional.of("geometry-too-large");
        Set<String> names = new HashSet<>();
        for (JsonElement b : bones) {
            if (!names.add(b.getAsJsonObject().get("name").getAsString())) return Optional.of("duplicate-bone-name");
        }
        return Optional.empty();
    }
}
