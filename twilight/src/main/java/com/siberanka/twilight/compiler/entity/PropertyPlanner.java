/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.compiler.entity;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.util.ArrayList;
import java.util.List;

/**
 * Lays out the Bedrock entity properties of one model (W6 P0 limits: at most 32 per entity, integers packed 24 bits at a
 * time because Molang evaluates floats and is exact only up to 2^24).
 *
 * <p>Per model: {@code twilight:a<i>} animation play bits, {@code twilight:b<i>} bone visibility bits (all set by default),
 * {@code twilight:t<i>} bone tint-mask bits, one {@code twilight:tint} (6 bits each of red, green, blue and overlay alpha),
 * six floats {@code twilight:m*} for the manual root animator, {@code twilight:hx}/{@code twilight:hy} (head pitch and yaw relative to the body) and {@code twilight:flags} for the runtime.
 */
public final class PropertyPlanner {
    public static final int MAX_PROPERTIES = 32;
    public static final int BITS = 24;
    public static final int FIXED = 1 + 6 + 2 + 1;

    public record Property(String name, String type, double min, double max, double def) {
        JsonObject json() {
            JsonObject o = new JsonObject();
            o.addProperty("name", name);
            o.addProperty("type", type);
            o.addProperty("min", min);
            o.addProperty("max", max);
            o.addProperty("default", def);
            return o;
        }
    }

    public record Plan(List<Property> properties, int animationInts, int boneInts, boolean fits) {
        public JsonArray json() {
            JsonArray array = new JsonArray();
            properties.forEach(p -> array.add(p.json()));
            return array;
        }
    }

    private PropertyPlanner() {}

    public static int ints(int bits) {
        return (bits + BITS - 1) / BITS;
    }

    /** @param animations animations that get a play bit; @param bones bones that have visible cubes */
    public static Plan plan(int animations, int bones) {
        return plan(animations, bones, null);
    }

    /** @param shown per visibility int, the bits set for bones that are visible at rest (null: every bone) */
    public static Plan plan(int animations, int bones, int[] shown) {
        List<Property> list = new ArrayList<>();
        int a = ints(animations), b = ints(bones);
        for (int i = 0; i < a; i++) list.add(new Property("twilight:a" + i, "int", 0, (1 << BITS) - 1, 0));
        for (int i = 0; i < b; i++) {
            int bits = Math.min(BITS, bones - i * BITS);
            list.add(new Property("twilight:b" + i, "int", 0, (1 << BITS) - 1, shown == null ? (1 << bits) - 1 : shown[i]));
        }
        for (int i = 0; i < b; i++) list.add(new Property("twilight:t" + i, "int", 0, (1 << BITS) - 1, 0));
        list.add(new Property("twilight:tint", "int", 0, (1 << BITS) - 1, 0));
        for (String axis : new String[]{"rx", "ry", "rz"}) list.add(new Property("twilight:m" + axis, "float", -3600, 3600, 0));
        for (String axis : new String[]{"px", "py", "pz"}) list.add(new Property("twilight:m" + axis, "float", -4096, 4096, 0));
        for (String axis : new String[]{"hx", "hy"}) list.add(new Property("twilight:" + axis, "float", -180, 180, 0));
        list.add(new Property("twilight:flags", "int", 0, 65535, 0));
        return new Plan(List.copyOf(list), a, b, list.size() <= MAX_PROPERTIES);
    }
}
