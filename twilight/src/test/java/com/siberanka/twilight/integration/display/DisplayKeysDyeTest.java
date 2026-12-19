/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.display;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DisplayKeysDyeTest {
    @Test
    void dyeKeysRoundTripAndValidate() {
        String key = DisplayKeys.dyed("model=a:b", 0xFF0000);
        assertEquals("model=a:b|dye=ff0000", key);
        assertTrue(DisplayKeys.valid(key));
        assertEquals(0xFF0000, DisplayKeys.dye(key));
        assertEquals("model=a:b", DisplayKeys.undyed(key));
        assertEquals(-1, DisplayKeys.dye("model=a:b"));
        assertEquals("model=a:b", DisplayKeys.undyed("model=a:b"));
        assertFalse(DisplayKeys.valid("model=a:b|dye=FF0000"));
        assertFalse(DisplayKeys.valid("model=a:b|dye=0ff0000"));
        assertFalse(DisplayKeys.valid("model=a:b|cmd=1|dye=ff0000"));
        assertTrue(DisplayKeys.validModelVariant("a:b|dye=00ff00"));
        assertFalse(DisplayKeys.validModelVariant("a:b|cmd=1|dye=ff0000"));
        assertFalse(DisplayKeys.validModelVariant("a:b|str=x|dye=ff0000"));
    }
}
