/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;

class MinecraftVersionTest {
    @Test
    void readsReleaseIdsOfOldAndNewVersionStrings() {
        assertEquals("1.21.4", TwilightPlugin.minecraftVersion("1.21.4-R0.1-SNAPSHOT"));
        assertEquals("1.21.11", TwilightPlugin.minecraftVersion("1.21.11-R0.1-SNAPSHOT"));
        assertEquals("26.3", TwilightPlugin.minecraftVersion("26.3.build.30-alpha"));
        assertEquals("26.4", TwilightPlugin.minecraftVersion("26.4.build.58-alpha"));
        assertEquals("26.4.1", TwilightPlugin.minecraftVersion("26.4.1.build.3-beta"));
        assertEquals("26.2", TwilightPlugin.minecraftVersion("26.2"));
    }
}
