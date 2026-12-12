/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.datapack;

import java.util.Map;

/** Classifies datapack paths by registry and resource identifier. */
public final class DatapackPaths {
    /** Format in which renamed registries use singular folder names. */
    public static final int SINGULAR_FORMAT = 45;

    private static final Map<String, String> RENAMES = Map.ofEntries(
            Map.entry("functions", "function"),
            Map.entry("structures", "structure"),
            Map.entry("advancements", "advancement"),
            Map.entry("recipes", "recipe"),
            Map.entry("loot_tables", "loot_table"),
            Map.entry("predicates", "predicate"),
            Map.entry("item_modifiers", "item_modifier"),
            Map.entry("tags/functions", "tags/function"),
            Map.entry("tags/items", "tags/item"),
            Map.entry("tags/blocks", "tags/block"),
            Map.entry("tags/entity_types", "tags/entity_type"),
            Map.entry("tags/fluids", "tags/fluid"),
            Map.entry("tags/game_events", "tags/game_event"));

    private DatapackPaths() {
    }

    /** A resource's namespace, normalized registry, identifier and extension. */
    public record Entry(String namespace, String registry, String id, String extension) {
    }

    /** Returns the resource described by a valid path, or null when it is ignored. */
    public static Entry classify(String path, int dataPackFormat) {
        if (path == null) {
            return null;
        }
        String[] segments = path.split("/", -1);
        if (segments.length < 4 || !segments[0].equals("data")
                || !segments[1].matches("[a-z0-9_.-]+")) {
            return null;
        }
        for (int i = 2; i < segments.length; i++) {
            if (!segments[i].matches("[a-z0-9_.-]+") || segments[i].startsWith("._")
                    || segments[i].equals(".") || segments[i].equals("..")) {
                return null;
            }
        }
        int end = 3;
        if (segments[2].equals("worldgen") || segments[2].equals("tags")) {
            end++;
            if (segments[2].equals("tags") && segments.length > 3 && segments[3].equals("worldgen")) {
                end++;
            }
        }
        if (end >= segments.length) {
            return null;
        }
        String registry = String.join("/", java.util.Arrays.copyOfRange(segments, 2, end));
        String renamed = RENAMES.get(registry);
        if (renamed != null) {
            if (dataPackFormat >= SINGULAR_FORMAT) {
                return null;
            }
            registry = renamed;
        } else if (dataPackFormat > 0 && dataPackFormat < SINGULAR_FORMAT && RENAMES.containsValue(registry)) {
            return null;
        }
        String extension = registry.equals("function") ? "mcfunction" : registry.equals("structure") ? "nbt" : "json";
        String file = String.join("/", java.util.Arrays.copyOfRange(segments, end, segments.length));
        String suffix = "." + extension;
        if (!file.endsWith(suffix) || file.endsWith("/" + suffix) || file.equals(suffix)) {
            return null;
        }
        String id = segments[1] + ":" + file.substring(0, file.length() - suffix.length());
        return new Entry(segments[1], registry, id, extension);
    }
}
