/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.display;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class DisplayRuntimeDyeTest {
    @Test void dyedKeysAreLimitedPerModel() {
        Map<String, Integer> counts = new HashMap<>();
        for (int rgb = 0; rgb < 16; rgb++) {
            String key = DisplayKeys.dyed("model=example:hat", rgb);
            assertTrue(DisplayedItems.acceptDye(key, counts));
            DisplayedItems.countDye(key, counts);
        }
        assertEquals("model=example:hat|dye=000010", DisplayKeys.dyed("model=example:hat", 16));
        assertFalse(DisplayedItems.acceptDye("model=example:hat|dye=000010", counts));
        assertTrue(DisplayedItems.acceptDye("model=example:coat|dye=000010", counts));
        assertTrue(DisplayedItems.acceptDye("model=example:hat", counts));
    }

    @Test void selectsOnlyTheExactBakedDye() throws Exception {
        DisplayIndex index = DisplayIndex.parse("""
                {"format":3,"parts":64,"variants":{},"models":{"example:hat":[0,-1],
                 "example:hat|dye=00ab01":[1,-1]},"transforms":[]}
                """);
        assertEquals(1, DisplayDyeVariant.find(index, "example:hat", 0x00ab01).ordinal());
        assertNull(DisplayDyeVariant.find(index, "example:hat", 0x00ab02));
        assertEquals(0, index.models().get("example:hat").ordinal());
    }
}
