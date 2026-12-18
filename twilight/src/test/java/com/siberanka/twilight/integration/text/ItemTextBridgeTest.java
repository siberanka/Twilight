/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.text;

import com.siberanka.twilight.text.TextLayoutTable;
import org.cloudburstmc.nbt.NbtMap;
import org.cloudburstmc.nbt.NbtType;
import org.geysermc.mcprotocollib.protocol.data.game.item.ItemStack;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ItemTextBridgeTest {
    private final ItemStack original = new ItemStack(1, 1, null);
    private final ItemStack copy = new ItemStack(1, 1, null);

    private static NbtMap tag(String name, List<String> lore) {
        return NbtMap.builder().putCompound("display", NbtMap.builder().putString("Name", name)
                .putList("Lore", NbtType.STRING, lore).build()).build();
    }

    @Test void recordsNameAndLore() {
        ItemTextMap map = new ItemTextMap();
        NbtMap plain = tag("name a", List.of("line a", "line b"));
        NbtMap alias = tag("name \uE001", List.of("line \uE001", "line \uE002"));
        assertTrue(ItemTextBridge.record(map, original, copy, stack -> stack == original ? plain : alias));
        assertEquals("name \uE001", map.aliased("name a"));
        assertEquals("line \uE001", map.aliased("line a"));
        assertEquals("line \uE002", map.aliased("line b"));
        assertEquals(alias, ItemText.rewriteTag(plain, map));
    }

    @Test void skipsMismatchedLore() {
        ItemTextMap map = new ItemTextMap();
        NbtMap plain = tag("same", List.of("a", "b"));
        NbtMap alias = tag("same", List.of("\uE001"));
        assertFalse(ItemTextBridge.record(map, original, copy, stack -> stack == original ? plain : alias));
        assertNull(map.aliased("a"));
        assertEquals(plain, ItemText.rewriteTag(plain, map));
    }

    @Test void unchangedStackDoesNotTranslate() {
        ItemTextMap map = new ItemTextMap();
        assertFalse(ItemTextBridge.record(map, original, original, stack -> { throw new AssertionError(); }));
        assertNull(map.aliased("a"));
    }

    @Test void changingTableClearsMappings() {
        var state = new ItemTextBridge.SessionState();
        TextLayoutTable first = new TextLayoutTable(Map.of(), 0, 0);
        TextLayoutTable second = new TextLayoutTable(Map.of(), 0, 0);
        state.table(first);
        state.map.record("a", "\uE001");
        state.table(first);
        assertEquals("\uE001", state.map.aliased("a"));
        state.table(second);
        assertNull(state.map.aliased("a"));
        NbtMap plain = tag("a", List.of());
        assertEquals(plain, ItemText.rewriteTag(plain, state.map));
    }
}
