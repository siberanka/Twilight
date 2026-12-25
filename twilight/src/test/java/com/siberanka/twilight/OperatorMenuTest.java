/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight;

import com.siberanka.twilight.menu.MenuAction;
import com.siberanka.twilight.menu.SourceSettings;
import org.junit.jupiter.api.Test;

import java.util.EnumSet;
import java.util.HashSet;

import static org.junit.jupiter.api.Assertions.*;

class OperatorMenuTest {
    @Test
    void mainSlotsCoverEveryActionExactlyOnce() {
        assertEquals(MenuAction.values().length, OperatorMenu.MAIN_SLOTS.size());
        assertEquals(EnumSet.allOf(MenuAction.class), EnumSet.copyOf(OperatorMenu.MAIN_SLOTS.values()));
        assertEquals(OperatorMenu.MAIN_SLOTS.size(), new HashSet<>(OperatorMenu.MAIN_SLOTS.values()).size());
        assertTrue(OperatorMenu.MAIN_SLOTS.keySet().stream().allMatch(slot -> slot >= 0 && slot < 27));
    }

    @Test
    void sourceSlotsFollowProviderOrder() {
        assertEquals(9, OperatorMenu.SOURCE_START);
        assertEquals(10, OperatorMenu.SOURCE_SLOTS.size());
        for (int slot = 9; slot <= 18; slot++) {
            assertEquals(SourceSettings.PROVIDERS.get(slot - 9),
                    OperatorMenu.SOURCE_SLOTS.get(slot - OperatorMenu.SOURCE_START));
        }
    }
}
