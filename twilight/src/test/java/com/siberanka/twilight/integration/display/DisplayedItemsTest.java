/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.display;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DisplayedItemsTest {
    @Test void frameItemsCountByVisibilityAndSwitch() {
        assertTrue(DisplayedItems.framed(false, false));
        assertTrue(DisplayedItems.framed(false, true));
        assertFalse(DisplayedItems.framed(true, false));
        assertTrue(DisplayedItems.framed(true, true));
    }
}
