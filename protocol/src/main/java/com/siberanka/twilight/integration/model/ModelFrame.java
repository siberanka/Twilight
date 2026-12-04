/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.model;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Everything a Bedrock viewer needs to show one model entity: its property values (name -> Integer or Float), scale
 * and hitbox size. Frames are compared and only the difference is sent.
 */
public record ModelFrame(Map<String, Number> values, float scale, float width, float height) {
    public ModelFrame {
        values = Map.copyOf(values);
    }

    /** Keep earlier setters for omitted properties and dimensions without an override. */
    ModelFrame withPreviousOverrides(ModelFrame previous) {
        float nextWidth = width > 0 ? width : previous.width;
        float nextHeight = height > 0 ? height : previous.height;
        if (values.keySet().containsAll(previous.values.keySet())) {
            return nextWidth == width && nextHeight == height ? this : new ModelFrame(values, scale, nextWidth, nextHeight);
        }
        Map<String, Number> merged = new LinkedHashMap<>(previous.values);
        merged.putAll(values);
        return new ModelFrame(merged, scale, nextWidth, nextHeight);
    }

    /** The properties that differ from {@code previous} (all of them when it is null). */
    public Map<String, Number> changes(ModelFrame previous) {
        if (previous == null) return values;
        Map<String, Number> changed = new LinkedHashMap<>();
        for (var e : values.entrySet()) {
            Number before = previous.values.get(e.getKey());
            if (before == null || before.doubleValue() != e.getValue().doubleValue()) changed.put(e.getKey(), e.getValue());
        }
        return changed;
    }

    public boolean sameBody(ModelFrame other) {
        return other != null && scale == other.scale && width == other.width && height == other.height;
    }
}
