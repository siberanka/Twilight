/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.text;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SpriteFontsTest {
    @Test
    void normalizesDefaultsAndFormatsFont() {
        assertEquals("minecraft:blocks|minecraft:block/stone", SpriteFonts.key(null, "block/stone"));
        assertEquals("minecraft:blocks|minecraft:block/stone", SpriteFonts.key("blocks", "block/stone"));
        assertEquals("twilight:s/minecraft/blocks/minecraft/block/stone", SpriteFonts.font(null, "block/stone"));
    }

    @Test
    void rejectsInvalidLocations() {
        for (String invalid : new String[]{"Upper", "has space", "a..b", ""}) {
            assertNull(SpriteFonts.font("minecraft:blocks", invalid));
            if (!invalid.isEmpty()) {
                assertNull(SpriteFonts.font(invalid, "block/stone"));
            }
        }
        assertNull(SpriteFonts.font(null, null));
        assertNull(SpriteFonts.font(":blocks", "block/stone"));
    }
}
