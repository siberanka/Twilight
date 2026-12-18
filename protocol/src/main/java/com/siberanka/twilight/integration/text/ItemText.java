/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.text;

import com.siberanka.twilight.text.TextLayoutTable;
import org.cloudburstmc.nbt.NbtList;
import org.cloudburstmc.nbt.NbtMap;
import org.cloudburstmc.nbt.NbtType;
import org.geysermc.mcprotocollib.protocol.data.game.item.ItemStack;
import org.geysermc.mcprotocollib.protocol.data.game.item.component.DataComponentType;
import org.geysermc.mcprotocollib.protocol.data.game.item.component.DataComponentTypes;
import org.geysermc.mcprotocollib.protocol.data.game.item.component.DataComponents;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;

final class ItemText {
    private ItemText() {}

    @SuppressWarnings({"rawtypes", "unchecked"})
    static ItemStack aliased(TextLayoutTable table, ItemStack stack) {
        if (stack == null) return null;
        try {
            DataComponents patch = stack.getDataComponentsPatch();
            if (patch == null) return stack;
            DataComponents copy = new DataComponents(new LinkedHashMap<>(patch.getDataComponents()));
            boolean changed = false;
            for (DataComponentType type : List.of(DataComponentTypes.CUSTOM_NAME, DataComponentTypes.ITEM_NAME)) {
                Object value = patch.get(type);
                if (value == null) continue;
                Object replacement = AdventureTextLayout.substitute(table, value);
                if (replacement != value) {
                    copy.put(type, replacement);
                    changed = true;
                }
            }
            List<?> lore = patch.get(DataComponentTypes.LORE);
            if (lore != null) {
                List<Object> replacement = new ArrayList<>(lore.size());
                boolean loreChanged = false;
                for (Object line : lore) {
                    Object rewritten = AdventureTextLayout.substitute(table, line);
                    replacement.add(rewritten);
                    loreChanged |= rewritten != line;
                }
                if (loreChanged) {
                    copy.put((DataComponentType) DataComponentTypes.LORE, replacement);
                    changed = true;
                }
            }
            return changed ? new ItemStack(stack.getId(), stack.getAmount(), copy) : stack;
        } catch (ReflectiveOperationException | RuntimeException exception) {
            return stack;
        }
    }

    static NbtMap rewriteTag(NbtMap tag, ItemTextMap map) {
        if (tag == null || !(tag.get("display") instanceof NbtMap display)) return tag;
        var builder = display.toBuilder();
        boolean changed = false;
        if (display.get("Name") instanceof String name) {
            String replacement = map.aliased(name);
            if (replacement != null) {
                builder.putString("Name", replacement);
                changed = true;
            }
        }
        if (display.get("Lore") instanceof NbtList<?> lore && lore.getType() == NbtType.STRING) {
            List<String> lines = new ArrayList<>(lore.size());
            boolean loreChanged = false;
            for (Object value : lore) {
                String line = (String) value;
                String replacement = map.aliased(line);
                lines.add(replacement == null ? line : replacement);
                loreChanged |= replacement != null;
            }
            if (loreChanged) {
                builder.putList("Lore", NbtType.STRING, lines);
                changed = true;
            }
        }
        return changed ? tag.toBuilder().putCompound("display", builder.build()).build() : tag;
    }
}
