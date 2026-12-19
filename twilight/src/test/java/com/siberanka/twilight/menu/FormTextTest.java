/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.menu;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FormTextTest {
    @Test
    void mainButtonsHaveActionOrder() {
        var buttons = FormText.mainButtons();
        assertEquals(9, buttons.size());
        assertTrue(buttons.get(0).startsWith("Status\n"));
        assertEquals("Sources\nChoose which plugins are read", buttons.get(8));
    }

    @Test
    void sourceButtonsShowInstallationStatus() {
        assertEquals("ItemsAdder\nauto", FormText.sourceButton("ItemsAdder", "auto", true));
        assertEquals("Nexo\noff, not installed", FormText.sourceButton("Nexo", "off", false));
    }
}
