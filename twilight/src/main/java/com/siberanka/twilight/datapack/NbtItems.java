/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.datapack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** Finds item stacks in an NBT tree. */
public final class NbtItems {
    private static final Set<String> ITEM_KEYS = Set.of("item", "Item", "SaddleItem", "ArmorItem",
            "DecorItem", "RecordItem", "Book");
    private static final Set<String> EQUIPMENT_SLOTS = Set.of("mainhand", "offhand", "head", "chest",
            "legs", "feet", "body", "saddle");
    private static final Set<String> ITEM_LISTS = Set.of("Items", "Inventory", "HandItems", "ArmorItems",
            "EnderItems", "minecraft:bundle_contents", "bundle_contents", "minecraft:charged_projectiles",
            "charged_projectiles");

    private NbtItems() {
    }

    /** An item and its location in the tree. */
    public record Found(String path, ItemStackParser.ItemStack item) {
    }

    /** Finds items in depth-first order. */
    public static List<Found> find(Nbt root) {
        return scan(root).items;
    }

    /** Reports invalid item stacks and traversal limits. */
    public static List<String> problems(Nbt root) {
        return scan(root).problems;
    }

    private static Result scan(Nbt root) {
        Result result = new Result();
        visit(root, "", "", false, false, false, 0, result);
        return result;
    }

    private static void visit(Nbt node, String path, String key, boolean known, boolean passenger,
            boolean equipment, int depth, Result result) {
        if (result.stopped) {
            return;
        }
        if (depth > 512) {
            result.problems.add(path + ": depth limit");
            return;
        }
        if (node instanceof Nbt.CompoundTag compound) {
            Map<String, Nbt> values = compound.values();
            boolean generic = !passenger && values.get("id") instanceof Nbt.StringTag
                    && (values.containsKey("count") || values.containsKey("Count")
                    || values.containsKey("components") || values.containsKey("tag"));
            if ((known && !values.isEmpty()) || generic) {
                if (!(values.get("id") instanceof Nbt.StringTag id)) {
                    boolean partial = values.containsKey("components") || values.containsKey("count")
                            || values.containsKey("Count") || values.containsKey("tag");
                    result.problems.add(path + (partial ? ": partial item" : ": missing id"));
                } else {
                    if (result.items.size() == 10000) {
                        result.problems.add(path + ": item limit");
                        result.stopped = true;
                        return;
                    }
                    Map<String, Nbt> components = new LinkedHashMap<>();
                    Set<String> removed = new LinkedHashSet<>();
                    if (values.get("components") instanceof Nbt.CompoundTag componentTag) {
                        for (Map.Entry<String, Nbt> entry : componentTag.values().entrySet()) {
                            String componentKey = entry.getKey();
                            if (componentKey.startsWith("!")) {
                                removed.add(qualify(componentKey.substring(1)));
                            } else {
                                components.put(qualify(componentKey), entry.getValue());
                            }
                        }
                    }
                    Nbt.CompoundTag legacy = values.get("tag") instanceof Nbt.CompoundTag tag ? tag : null;
                    result.items.add(new Found(path, new ItemStackParser.ItemStack(
                            qualify(id.value()), components, removed, legacy, -1)));
                }
            }
            for (Map.Entry<String, Nbt> entry : values.entrySet()) {
                String childKey = entry.getKey();
                String childPath = child(path, path.isEmpty() ? childKey : "." + childKey);
                boolean item = (equipment && EQUIPMENT_SLOTS.contains(childKey)) || ITEM_KEYS.contains(childKey);
                visit(entry.getValue(), childPath, childKey, item, false, childKey.equals("equipment"),
                        depth + 1, result);
            }
        } else if (node instanceof Nbt.ListTag list) {
            boolean itemList = ITEM_LISTS.contains(key);
            for (int i = 0; i < list.values().size(); i++) {
                visit(list.values().get(i), child(path, "[" + i + "]"), key + "[" + i + "]", itemList,
                        key.equals("Passengers"), false, depth + 1, result);
            }
        }
    }

    private static String child(String path, String segment) {
        String joined = path + segment;
        return joined.length() <= 1024 ? joined : "..." + joined.substring(joined.length() - 1021);
    }

    private static String qualify(String id) {
        return id.indexOf(':') < 0 ? "minecraft:" + id : id;
    }

    private static final class Result {
        private final List<Found> items = new ArrayList<>();
        private final List<String> problems = new ArrayList<>();
        private boolean stopped;
    }
}
