/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.text;

import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class RgbPaletteTest {
    @Test
    void paletteConstants() {
        assertEquals(28, RgbPalette.TINT_CODES.length);
        assertEquals(28, new String(RgbPalette.TINT_CODES).chars().distinct().count());
        assertEquals(0xFFFFFF, RgbPalette.TINT_RGB[15]);
        assertEquals(64, RgbPalette.BASES.length);
        java.util.Set<Integer> seen = new java.util.HashSet<>();
        for (int tint : RgbPalette.TINT_RGB) seen.add(tint);
        for (int base : RgbPalette.BASES) {
            assertTrue(seen.add(base), "duplicate " + Integer.toHexString(base));
            for (int shift : new int[]{0, 8, 16}) assertEquals(0, (base >> shift & 255) % 17);
        }
    }

    @Test
    void basesFillTheLargestGapsFirst() {
        // Each base is at least as far from all earlier colours as every later base (farthest-point order).
        double previous = Double.POSITIVE_INFINITY;
        for (int index = 0; index < RgbPalette.BASES.length; index++) {
            double gap = Double.POSITIVE_INFINITY;
            for (int tint : RgbPalette.TINT_RGB) gap = Math.min(gap, distance(RgbPalette.BASES[index], tint));
            for (int earlier = 0; earlier < index; earlier++) {
                gap = Math.min(gap, distance(RgbPalette.BASES[index], RgbPalette.BASES[earlier]));
            }
            assertTrue(gap <= previous + 1e-9, "base " + index);
            previous = gap;
        }
    }

    @Test
    void multipliesChannelsWithRounding() {
        assertEquals(0xAA0000, RgbPalette.combine(0xFF0000, 0xAAAAAA));
        assertEquals(0x55FF55, RgbPalette.combine(0xFFFFFF, 0x55FF55));
        assertEquals(0x404040, RgbPalette.combine(0x808080, 0x808080));
    }

    @Test
    void selectsExactAndNearestColours() {
        assertEquals(new RgbPalette.Choice(-1, 12), RgbPalette.nearest(0xFF5555, 64));
        assertEquals(new RgbPalette.Choice(-1, 0), RgbPalette.nearest(0x000000, 0));
        assertEquals(new RgbPalette.Choice(-1, 15), RgbPalette.nearest(0xFFFFFF, 64));
        assertEquals(new RgbPalette.Choice(-1, 16), RgbPalette.nearest(0xDDD605, 0));
        // A base colour itself is matched exactly, and the choice still carries the closest colour code.
        int base = RgbPalette.BASES[3];
        RgbPalette.Choice exact = RgbPalette.nearest(base, 64);
        assertEquals(3, exact.base());
        assertEquals(base, exact.rgb(RgbPalette.BASES));
        assertEquals(RgbPalette.nearest(base, 0).tint(), exact.tint());
        // Without bases only colour codes are used.
        assertEquals(-1, RgbPalette.nearest(base, 0).base());
        assertTrue(RgbPalette.nearest(base, 3).base() < 3);
        assertEquals(0xFF5555, new RgbPalette.Choice(-1, 12).rgb(RgbPalette.BASES));
        assertEquals(RgbPalette.BASES[5], new RgbPalette.Choice(5, 0).rgb(RgbPalette.BASES));
    }

    @Test
    void additionalBasesNeverIncreaseDistanceAndCacheMatches() {
        Random random = new Random(42);
        for (int i = 0; i < 2000; i++) {
            int rgb = random.nextInt(1 << 24);
            RgbPalette.Choice expanded = RgbPalette.nearest(rgb, 64);
            RgbPalette.Choice some = RgbPalette.nearest(rgb, 12);
            RgbPalette.Choice nativeChoice = RgbPalette.nearest(rgb, 0);
            assertTrue(distance(rgb, expanded.rgb(RgbPalette.BASES)) <= distance(rgb, some.rgb(RgbPalette.BASES)) + 1e-9);
            assertTrue(distance(rgb, some.rgb(RgbPalette.BASES))
                    <= distance(rgb, nativeChoice.rgb(RgbPalette.BASES)) + 1e-9);
            assertEquals(nativeChoice.tint(), expanded.tint());
            assertEquals(expanded, RgbPalette.cached(rgb, 64));
            assertEquals(nativeChoice, RgbPalette.cached(rgb, 0));
        }
    }

    private static double distance(int first, int second) {
        double[] a = lab(first);
        double[] b = lab(second);
        double dl = a[0] - b[0];
        double da = a[1] - b[1];
        double db = a[2] - b[2];
        return dl * dl + da * da + db * db;
    }

    private static double[] lab(int rgb) {
        double r = linear((rgb >>> 16) & 255);
        double g = linear((rgb >>> 8) & 255);
        double b = linear(rgb & 255);
        double x = component((0.4124564 * r + 0.3575761 * g + 0.1804375 * b) / 0.95047);
        double y = component(0.2126729 * r + 0.7151522 * g + 0.0721750 * b);
        double z = component((0.0193339 * r + 0.1191920 * g + 0.9503041 * b) / 1.08883);
        return new double[]{116 * y - 16, 500 * (x - y), 200 * (y - z)};
    }

    private static double linear(int channel) {
        double value = channel / 255.0;
        return value <= 0.04045 ? value / 12.92 : Math.pow((value + 0.055) / 1.055, 2.4);
    }

    private static double component(double value) {
        double delta = 6.0 / 29.0;
        return value > delta * delta * delta ? Math.cbrt(value)
                : value / (3 * delta * delta) + 4.0 / 29.0;
    }
}
