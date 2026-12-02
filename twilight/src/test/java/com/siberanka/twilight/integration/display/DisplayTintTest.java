package com.siberanka.twilight.integration.display;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DisplayTintTest {
    @Test void noColourAndWhiteMeanNoOverlay() {
        assertEquals(0, DisplayTint.encode(-1));
        assertEquals(0, DisplayTint.encode(0xFFFFFF));
    }

    @Test void colourIsPackedAsSixBitsEachWithTheOverlayStrength() {
        int packed = DisplayTint.encode(0xFF8000);
        assertEquals(63, (packed >> 18) & 63);
        assertEquals(32, (packed >> 12) & 63);
        assertEquals(0, (packed >> 6) & 63);
        assertEquals(DisplayTint.ALPHA, packed & 63);
    }

    @Test void blackIsATintToo() {
        assertEquals(DisplayTint.ALPHA, DisplayTint.encode(0x000000));
    }

    @Test void everyColourStaysInTheProperty() {
        for (int rgb = 0; rgb < 0xFFFFFF; rgb += 4099) {
            int packed = DisplayTint.encode(rgb);
            assertTrue(packed >= 0 && packed <= DisplayTint.MAX);
        }
    }
}
