/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.text;

import com.siberanka.twilight.text.TextLayoutTable;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import org.cloudburstmc.nbt.NbtMap;
import org.cloudburstmc.nbt.NbtType;
import org.geysermc.mcprotocollib.protocol.data.game.item.ItemStack;
import org.geysermc.mcprotocollib.protocol.data.game.item.component.DataComponentTypes;
import org.geysermc.mcprotocollib.protocol.data.game.item.component.DataComponents;
import org.junit.jupiter.api.Test;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ItemTextTest {
    private static final TextLayoutTable TABLE = new TextLayoutTable(Map.of("test:icons",
            Map.of((int) 'A', new TextLayoutTable.Entry(0xE100, -1, 0, 8, 9))), 0xF800, 32);

    private static Component icon() {
        return Component.text("A").font(Key.key("test:icons"));
    }

    @Test
    void aliasesStackWithoutMutatingComponents() {
        DataComponents patch = new DataComponents(new LinkedHashMap<>());
        patch.put(DataComponentTypes.CUSTOM_NAME, icon());
        patch.put(DataComponentTypes.ITEM_NAME, icon());
        patch.put(DataComponentTypes.LORE, List.of(icon(), Component.text("unchanged")));
        patch.put(DataComponentTypes.CUSTOM_DATA, NbtMap.builder().putInt("other", 3).build());
        ItemStack stack = new ItemStack(7, 2, patch);
        ItemStack result = ItemText.aliased(TABLE, stack);
        assertNotSame(stack, result);
        assertEquals(7, result.getId());
        assertEquals(2, result.getAmount());
        assertEquals("\uE100", ((TextComponent) result.getDataComponentsPatch().get(DataComponentTypes.CUSTOM_NAME)).content());
        assertEquals("\uE100", ((TextComponent) result.getDataComponentsPatch().get(DataComponentTypes.ITEM_NAME)).content());
        assertEquals("\uE100", ((TextComponent) result.getDataComponentsPatch().get(DataComponentTypes.LORE).getFirst()).content());
        assertEquals("A", ((TextComponent) patch.get(DataComponentTypes.CUSTOM_NAME)).content());
        assertEquals(patch.get(DataComponentTypes.CUSTOM_DATA), result.getDataComponentsPatch().get(DataComponentTypes.CUSTOM_DATA));
        assertEquals(List.copyOf(patch.getDataComponents().keySet()), List.copyOf(result.getDataComponentsPatch().getDataComponents().keySet()));
    }

    @Test
    void unchangedAndTranslatableStacksKeepIdentity() {
        DataComponents patch = new DataComponents(new LinkedHashMap<>());
        patch.put(DataComponentTypes.CUSTOM_NAME, Component.translatable("test.key").font(Key.key("test:icons")));
        patch.put(DataComponentTypes.LORE, List.of(Component.text("unchanged")));
        ItemStack stack = new ItemStack(1, 1, patch);
        assertSame(stack, ItemText.aliased(TABLE, stack));
        assertSame(stack.getDataComponentsPatch().get(DataComponentTypes.CUSTOM_NAME), patch.get(DataComponentTypes.CUSTOM_NAME));
        assertNull(ItemText.aliased(TABLE, null));
    }

    @Test
    void rewritesNameAndLore() {
        ItemTextMap map = new ItemTextMap();
        map.record("Name A", "Name \uE100");
        map.record("Lore A", "Lore \uE100");
        NbtMap display = NbtMap.builder().putString("Name", "Name A")
                .putList("Lore", NbtType.STRING, List.of("Lore A", "other")).putInt("extra", 5).build();
        NbtMap tag = NbtMap.builder().putInt("before", 1).putCompound("display", display).putInt("after", 2).build();
        NbtMap result = ItemText.rewriteTag(tag, map);
        assertEquals("Name \uE100", result.getCompound("display").getString("Name"));
        assertEquals(List.of("Lore \uE100", "other"), result.getCompound("display").getList("Lore", NbtType.STRING));
        assertEquals(5, result.getCompound("display").getInt("extra"));
        assertEquals(List.copyOf(tag.keySet()), List.copyOf(result.keySet()));
        assertEquals("Name A", tag.getCompound("display").getString("Name"));
    }

    @Test
    void unknownTagKeepsIdentity() {
        NbtMap tag = NbtMap.builder().putCompound("display", NbtMap.builder().putString("Name", "other")
                .putList("Lore", NbtType.STRING, List.of("unknown")).build()).build();
        assertSame(tag, ItemText.rewriteTag(tag, new ItemTextMap()));
    }

    @Test
    void ambiguityAndEviction() {
        ItemTextMap map = new ItemTextMap();
        map.record("first", "one");
        map.record("first", "two");
        assertNull(map.aliased("first"));
        for (int i = 0; i < 4096; i++) map.record("key" + i, "value" + i);
        assertNull(map.aliased("first"));
        assertEquals("value0", map.aliased("key0"));
        map.record("first", "again");
        assertEquals("again", map.aliased("first"));
        assertNull(map.aliased("key0"));
        map.clear();
        assertNull(map.aliased("first"));
    }

    @Test
    void reversesExactAndCharacters() {
        ItemTextMap map = new ItemTextMap();
        map.record("A!", "\uE100!");
        assertEquals("A!", map.plain("\uE100!"));
        assertEquals("xAyA", map.plain("x\uE100y\uE100"));
        String unrelated = new String("unrelated");
        assertSame(unrelated, map.plain(unrelated));
    }
}
