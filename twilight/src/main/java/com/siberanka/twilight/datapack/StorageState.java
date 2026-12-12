/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.datapack;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;

final class StorageState {
    private final Map<String, Map<String, LinkedHashSet<Nbt>>> data = new LinkedHashMap<>();

    boolean write(String storage, String path, Nbt value) {
        if (path.isEmpty() && !(value instanceof Nbt.CompoundTag)) {
            return false;
        }
        return writeAt(storage.contains(":") ? storage : "minecraft:" + storage, path, value, 0);
    }

    private boolean writeAt(String storage, String path, Nbt value, int depth) {
        Map<String, LinkedHashSet<Nbt>> paths = data.computeIfAbsent(storage, ignored -> new LinkedHashMap<>());
        LinkedHashSet<Nbt> values = paths.get(path);
        boolean changed = false;
        if (values == null && paths.size() < 4096) {
            values = new LinkedHashSet<>();
            paths.put(path, values);
        }
        if (values != null && values.size() < 16) {
            changed = values.add(value);
        }
        if (depth < 16 && value instanceof Nbt.CompoundTag compound) {
            for (var entry : compound.values().entrySet()) {
                String child = path.isEmpty() ? entry.getKey() : path + "." + entry.getKey();
                changed |= writeAt(storage, child, entry.getValue(), depth + 1);
            }
        }
        return changed;
    }

    List<Nbt.CompoundTag> arguments(String storage, String path, List<String> keys) {
        Map<String, LinkedHashSet<Nbt>> paths = data.getOrDefault(
                storage.contains(":") ? storage : "minecraft:" + storage, Map.of());
        List<Map<String, Nbt>> combinations = new ArrayList<>();
        combinations.add(new LinkedHashMap<>());
        for (String key : keys) {
            var candidates = paths.get(path.isEmpty() ? key : path + "." + key);
            if (candidates == null || candidates.isEmpty()) {
                return List.of();
            }
            List<Map<String, Nbt>> next = new ArrayList<>();
            for (Map<String, Nbt> combination : combinations) {
                for (Nbt candidate : candidates) {
                    if (next.size() == 64) {
                        break;
                    }
                    Map<String, Nbt> copy = new LinkedHashMap<>(combination);
                    copy.put(key, candidate);
                    next.add(copy);
                }
                if (next.size() == 64) {
                    break;
                }
            }
            combinations = next;
        }
        return combinations.stream().map(Nbt.CompoundTag::new).toList();
    }

    static boolean simplePath(String path) {
        return path.matches("[A-Za-z0-9_]+(\\.[A-Za-z0-9_]+)*");
    }
}
