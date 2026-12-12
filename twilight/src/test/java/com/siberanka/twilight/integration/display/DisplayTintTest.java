package com.siberanka.twilight.integration.display;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DisplayTintTest {
    @Test void noColourAndWhiteMeanNoOverlay() {
        assertEquals(0, DisplayTint.encode(-1));
        assertEquals(0, DisplayTint.encode(0xFFFFFF));
    }

    @Test void colourIsPackedAsSixBitsEachWithTheOverlayStrength() {
        int packed = DisplayTint.encode(0xFF8000) - 1;
        assertEquals(63, (packed >> 12) & 63);
        assertEquals(32, (packed >> 6) & 63);
        assertEquals(0, packed & 63);
        assertEquals(32, DisplayTint.ALPHA);
    }

    @Test void blackIsATintToo() {
        assertEquals(1, DisplayTint.encode(0x000000));
    }

    @Test void everyColourStaysInTheProperty() {
        for (int rgb = 0; rgb < 0xFFFFFF; rgb += 4099) {
            int packed = DisplayTint.encode(rgb);
            assertTrue(packed >= 1 && packed <= DisplayTint.MAX);
        }
    }
}
