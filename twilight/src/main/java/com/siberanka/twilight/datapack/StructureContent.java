/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.datapack;

import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/** Extracts content from a structure template. */
public final class StructureContent {
    private StructureContent() {
    }

    /** A block name and its properties. */
    public record BlockState(String name, Map<String, String> properties) {
        public BlockState {
            properties = Collections.unmodifiableMap(new TreeMap<>(properties));
        }
    }

    /** Extracted content and diagnostics. */
    public record Result(int dataVersion, List<NbtItems.Found> items, List<BlockState> states,
            List<String> entityTypes, List<String> problems) {
        public Result {
            items = List.copyOf(items);
            states = List.copyOf(states);
            entityTypes = List.copyOf(entityTypes);
            problems = List.copyOf(problems);
        }
    }

    /** Reads a parsed structure template. */
    public static Result read(Nbt root) {
        List<NbtItems.Found> items = new ArrayList<>();
        LinkedHashSet<BlockState> states = new LinkedHashSet<>();
        LinkedHashSet<String> entities = new LinkedHashSet<>();
        List<String> problems = new ArrayList<>();
        if (!(root instanceof Nbt.CompoundTag compound)) {
            return new Result(-1, items, List.of(), List.of(), List.of("not a compound"));
        }
        Map<String, Nbt> values = compound.values();
        int version = values.get("DataVersion") instanceof Nbt.IntTag v ? v.value() : -1;
        int paletteSize = 0;
        if (values.get("palette") instanceof Nbt.ListTag palette) {
            paletteSize = palette.values().size();
            readPalette(palette, states, problems);
        } else if (values.get("palettes") instanceof Nbt.ListTag palettes) {
            if (!palettes.values().isEmpty() && palettes.values().get(0) instanceof Nbt.ListTag first) {
                paletteSize = first.values().size();
            }
            for (Nbt variant : palettes.values()) {
                if (variant instanceof Nbt.ListTag palette) {
                    readPalette(palette, states, problems);
                }
            }
        } else if (!values.containsKey("palette") && !values.containsKey("palettes")) {
            problems.add("no palette");
        }
        if (values.get("blocks") instanceof Nbt.ListTag blocks) {
            for (int i = 0; i < Math.min(blocks.values().size(), 1000000); i++) {
                if (blocks.values().get(i) instanceof Nbt.CompoundTag block) {
                    if (!(block.values().get("state") instanceof Nbt.IntTag state)
                            || state.value() < 0 || state.value() >= paletteSize) {
                        problems.add("blocks[" + i + "]: bad state");
                    }
                    if (block.values().get("nbt") instanceof Nbt.CompoundTag nbt) {
                        collect(nbt, "blocks[" + i + "].nbt.", items, problems);
                    }
                }
            }
            if (blocks.values().size() > 1000000) {
                problems.add("structure limit");
            }
        }
        if (values.get("entities") instanceof Nbt.ListTag list) {
            for (int i = 0; i < Math.min(list.values().size(), 100000); i++) {
                if (list.values().get(i) instanceof Nbt.CompoundTag entity
                        && entity.values().get("nbt") instanceof Nbt.CompoundTag nbt) {
                    collect(nbt, "entities[" + i + "].nbt.", items, problems);
                    if (nbt.values().get("id") instanceof Nbt.StringTag id) {
                        entities.add(qualify(id.value()));
                    }
                }
            }
            if (list.values().size() > 100000 && !problems.contains("structure limit")) {
                problems.add("structure limit");
            }
        }
        return new Result(version, items, new ArrayList<>(states), new ArrayList<>(entities), problems);
    }

    private static void readPalette(Nbt.ListTag palette, LinkedHashSet<BlockState> states, List<String> problems) {
        for (int i = 0; i < palette.values().size(); i++) {
            if (!(palette.values().get(i) instanceof Nbt.CompoundTag entry)) {
                problems.add("palette[" + i + "]: no name");
                continue;
            }
            Nbt nameTag = entry.values().containsKey("Name") ? entry.values().get("Name") : entry.values().get("id");
            if (!(nameTag instanceof Nbt.StringTag name)) {
                problems.add("palette[" + i + "]: no name");
                continue;
            }
            Map<String, String> properties = new TreeMap<>();
            Nbt propertiesTag = entry.values().containsKey("Properties")
                    ? entry.values().get("Properties") : entry.values().get("properties");
            if (propertiesTag instanceof Nbt.CompoundTag tags) {
                for (Map.Entry<String, Nbt> property : tags.values().entrySet()) {
                    if (property.getValue() instanceof Nbt.StringTag value) {
                        properties.put(property.getKey(), value.value());
                    } else {
                        problems.add("palette[" + i + "]: bad property " + property.getKey());
                    }
                }
            }
            states.add(new BlockState(qualify(name.value()), properties));
        }
    }

    private static void collect(Nbt nbt, String prefix, List<NbtItems.Found> items, List<String> problems) {
        for (NbtItems.Found found : NbtItems.find(nbt)) {
            items.add(new NbtItems.Found(prefix + found.path(), found.item()));
        }
        for (String problem : NbtItems.problems(nbt)) {
            problems.add(prefix + problem);
        }
    }

    private static String qualify(String name) {
        return name.contains(":") ? name : "minecraft:" + name;
    }
}
