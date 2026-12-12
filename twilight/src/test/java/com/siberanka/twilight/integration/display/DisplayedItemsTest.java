/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.display;

import org.junit.jupiter.api.Test;

import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DisplayedItemsTest {
    @Test void frameItemsCountByVisibilityAndSwitch() {
        assertTrue(DisplayedItems.framed(false, false));
        assertTrue(DisplayedItems.framed(false, true));
        assertFalse(DisplayedItems.framed(true, false));
        assertTrue(DisplayedItems.framed(true, true));
    }

    @Test void customKeysWin() {
        List<String> custom = List.of("minecraft:stone|cmd=1");
        assertEquals(custom, DisplayedItems.fallbackKeys(custom, true, true, true, List.of("abc"), "minecraft:stone"));
    }

    @Test void airAndItemModelHaveNoFallback() {
        assertEquals(List.of(), DisplayedItems.fallbackKeys(List.of(), true, false, false, List.of(), "minecraft:air"));
        assertEquals(List.of(), DisplayedItems.fallbackKeys(List.of(), false, true, false, List.of(), "minecraft:stone"));
    }

    @Test void headSkinsTakePrecedenceOverItem() {
        assertEquals(List.of(DisplayKeys.head("abc")), DisplayedItems.fallbackKeys(
                List.of(), false, false, true, List.of("abc", "name:Steve"), "minecraft:player_head"));
    }

    @Test void headWithoutUsableSkinsFallsBackToItem() {
        assertEquals(List.of(DisplayKeys.item("minecraft:player_head")), DisplayedItems.fallbackKeys(
                List.of(), false, false, true, List.of("name:Steve"), "minecraft:player_head"));
    }

    @Test void vanillaItemUsesOwnKey() {
        List<String> result = DisplayedItems.fallbackKeys(List.of(), false, false, false, List.of(), "minecraft:stone");
        assertEquals(List.of("item=minecraft:stone"), result);
        assertEquals(List.of(DisplayKeys.item("minecraft:stone")), result);
    }

    @Test void invalidItemKeyHasNoFallback() {
        assertEquals(List.of(), DisplayedItems.fallbackKeys(List.of(), false, false, false, List.of(), "minecraft:bad key"));
    }
}
