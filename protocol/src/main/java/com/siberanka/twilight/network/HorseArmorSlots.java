/* Copyright (c) 2026 siberanka. Twilight License, see LICENSE. */
package com.siberanka.twilight.network;

import com.google.gson.*;
import com.siberanka.twilight.geyser.PackCatalogJson;
import org.cloudburstmc.nbt.NbtMap;
import org.cloudburstmc.nbt.NbtType;
import org.cloudburstmc.protocol.bedrock.packet.BedrockPacket;
import org.cloudburstmc.protocol.bedrock.packet.UpdateEquipPacket;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.*;
import java.util.logging.Logger;
import java.util.zip.ZipFile;

/** Extends only the horse armor acceptedItems in Geyser's outgoing mount UI; Java still validates equipment. */
public final class HorseArmorSlots {
    private static final int MAX_CUSTOM_ITEMS = 256;
    private static final int MAX_NBT_DEPTH = 16;
    private static final Set<String> VANILLA = Set.of("minecraft:horsearmorleather", "minecraft:horsearmoriron",
        "minecraft:horsearmorgold", "minecraft:horsearmordiamond", "minecraft:copper_horse_armor",
        "minecraft:netherite_horse_armor", "minecraft:leather_horse_armor", "minecraft:iron_horse_armor",
        "minecraft:golden_horse_armor", "minecraft:diamond_horse_armor");
    private HorseArmorSlots() {}
    public static Set<String> read(Path pack, Logger logger) {
        if (!Files.isRegularFile(pack)) return Set.of();
        try (ZipFile zip = new ZipFile(pack.toFile())) {
            JsonObject catalog = PackCatalogJson.read(zip, "twilight/geyser_item_mappings.json", 8 * 1024 * 1024);
            if (catalog == null) return Set.of();
            JsonObject items = catalog.getAsJsonObject("items");
            Set<String> result = new TreeSet<>();
            for (var item : items.entrySet()) {
                if (!VANILLA.contains(item.getKey())) continue;
                for (var mapping : item.getValue().getAsJsonArray()) {
                    JsonElement id = mapping.getAsJsonObject().get("bedrock_identifier");
                    if (id instanceof JsonPrimitive name && name.isString()
                            && name.getAsString().matches("twilight:[a-z0-9_]{1,128}")) {
                        result.add(name.getAsString());
                        if (result.size() == MAX_CUSTOM_ITEMS) return Set.copyOf(result);
                    }
                }
            }
            return Set.copyOf(result);
        } catch (Exception failure) {
            logger.warning("Horse armor mapping unavailable: " + failure.getMessage());
            return Set.of();
        }
    }
    public static void patch(BedrockPacket packet, Set<String> custom) {
        if (custom.isEmpty() || !(packet instanceof UpdateEquipPacket equip)) return;
        NbtMap original = equip.getTag();
        if (original != null) {
            NbtMap updated = rewrite(original, custom);
            if (updated != original) equip.setTag(updated);
        }
    }
    static NbtMap rewrite(NbtMap original, Set<String> custom) {
        if (custom.isEmpty()) return original;
        return rewrite(original, new TreeSet<>(custom), 0);
    }

    private static NbtMap rewrite(NbtMap original, Set<String> custom, int depth) {
        if (depth >= MAX_NBT_DEPTH) return original;
        var builder = original.toBuilder();
        boolean changed = false;
        for (var entry : original.entrySet()) {
            Object value = entry.getValue();
            if (entry.getKey().equals("acceptedItems") && value instanceof List<?> list && !list.isEmpty()) {
                if (list.stream().allMatch(String.class::isInstance) && list.stream().anyMatch(VANILLA::contains)) {
                    Set<String> all = new LinkedHashSet<>();
                    list.forEach(v -> all.add((String)v));
                    if (all.addAll(custom)) {
                        builder.putList(entry.getKey(), NbtType.STRING, new ArrayList<>(all));
                        changed = true;
                    }
                } else if (list.stream().allMatch(NbtMap.class::isInstance)) {
                    List<NbtMap> all = new ArrayList<>();
                    list.forEach(v -> all.add((NbtMap)v));
                    String field = null;
                    NbtMap template = null;
                    for (NbtMap item : all) {
                        for (var part : item.entrySet()) if (VANILLA.contains(part.getValue())) {
                            field = part.getKey(); template = item; break;
                        }
                        if (template != null) break;
                    }
                    // b1318 wraps each item in {slotItem:{Name:..., Aux:32767}}.
                    // Only extend a slot with an actual vanilla horse armor entry.
                    NbtMap nested = all.stream().filter(item -> item.get("slotItem") instanceof NbtMap inner
                            && inner.get("Name") instanceof String name && VANILLA.contains(name)).findFirst().orElse(null);
                    if (nested != null) {
                        NbtMap inner = nested.getCompound("slotItem");
                        Set<String> existing = new HashSet<>();
                        for (NbtMap item : all) {
                            if (item.get("slotItem") instanceof NbtMap slot && slot.get("Name") instanceof String name)
                                existing.add(name);
                        }
                        boolean added = false;
                        for (String id : custom) {
                            if (existing.add(id)) {
                                all.add(nested.toBuilder().putCompound("slotItem",
                                        inner.toBuilder().putString("Name", id).build()).build());
                                added = true;
                            }
                        }
                        if (added) {
                            builder.putList(entry.getKey(), NbtType.COMPOUND, all);
                            changed = true;
                        }
                    } else if (template != null) {
                        Set<Object> existing = new HashSet<>();
                        for (NbtMap item : all) existing.add(item.get(field));
                        boolean added = false;
                        for (String id : custom) {
                            if (existing.add(id)) {
                                all.add(template.toBuilder().putString(field, id).build());
                                added = true;
                            }
                        }
                        if (added) {
                            builder.putList(entry.getKey(), NbtType.COMPOUND, all);
                            changed = true;
                        }
                    }
                }
            } else if (value instanceof NbtMap compound) {
                NbtMap updated = rewrite(compound, custom, depth + 1);
                if (updated != compound) { builder.putCompound(entry.getKey(), updated); changed = true; }
            } else if (value instanceof List<?> list && !list.isEmpty() && list.stream().allMatch(NbtMap.class::isInstance)) {
                List<NbtMap> all = new ArrayList<>();
                boolean childChanged = false;
                for (Object element : list) {
                    NbtMap old = (NbtMap)element, next = rewrite(old, custom, depth + 1);
                    all.add(next); childChanged |= old != next;
                }
                if (childChanged) { builder.putList(entry.getKey(), NbtType.COMPOUND, all); changed = true; }
            }
        }
        return changed ? builder.build() : original;
    }
}
