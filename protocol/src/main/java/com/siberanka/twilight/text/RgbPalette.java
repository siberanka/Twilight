/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.text;

import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Matches Java text colours to what Bedrock can show: the 28 colour codes on normal letters, plus letters stored
 * pre-coloured in the pack (Bedrock draws resource-pack glyphs in their own colours and never tints them).
 * Exact legacy colours never change.
 */
public final class RgbPalette {
    /** Bedrock colour codes in matching priority order. */
    public static final char[] TINT_CODES = "0123456789abcdefghijmnpqstuv".toCharArray();
    /** Colours corresponding to {@link #TINT_CODES}. */
    public static final int[] TINT_RGB = {
            0x000000, 0x0000AA, 0x00AA00, 0x00AAAA, 0xAA0000, 0xAA00AA, 0xFFAA00, 0xAAAAAA,
            0x555555, 0x5555FF, 0x55FF55, 0x55FFFF, 0xFF5555, 0xFF55FF, 0xFFFF55, 0xFFFFFF,
            0xDDD605, 0xE3D4D1, 0xCECACA, 0x443A3B, 0x971607, 0xB4684D, 0xDEB12D, 0x47A036,
            0x2CBAA8, 0x21497B, 0x9A5CC6, 0xEB7114
    };
    /** Number of Java legacy colours at the start of the tint table. */
    public static final int LEGACY_COUNT = 16;
    /**
     * Colours of the pre-coloured letters, most useful first: each is the sRGB colour farthest (CIE Lab) from the
     * colour codes and the earlier entries, so a pack that has room for only the first few still covers the
     * largest gaps.
     */
    public static final int[] BASES = new int[64];
    private static final double[][] TINT_LAB = new double[28][];
    private static final double[][] BASE_LAB = new double[BASES.length][];
    private static final Map<Long, Choice> CACHE = new LinkedHashMap<>(128, 0.75f, true) {
        @Override
        protected boolean removeEldestEntry(Map.Entry<Long, Choice> eldest) {
            return size() > 4096;
        }
    };

    static {
        for (int tint = 0; tint < TINT_RGB.length; tint++) TINT_LAB[tint] = lab(TINT_RGB[tint]);
        // Candidates: a 16-level sRGB grid (0, 17, ..., 255 per channel).
        int[] candidates = new int[16 * 16 * 16];
        double[][] candidateLab = new double[candidates.length][];
        double[] gap = new double[candidates.length];
        for (int i = 0; i < candidates.length; i++) {
            candidates[i] = (i >> 8) * 17 << 16 | (i >> 4 & 15) * 17 << 8 | (i & 15) * 17;
            candidateLab[i] = lab(candidates[i]);
            gap[i] = Double.POSITIVE_INFINITY;
            for (double[] tint : TINT_LAB) gap[i] = Math.min(gap[i], distance(candidateLab[i], tint));
        }
        for (int base = 0; base < BASES.length; base++) {
            int best = 0;
            for (int i = 1; i < candidates.length; i++) if (gap[i] > gap[best]) best = i;
            BASES[base] = candidates[best];
            BASE_LAB[base] = candidateLab[best];
            for (int i = 0; i < candidates.length; i++) gap[i] = Math.min(gap[i], distance(candidateLab[i], candidateLab[best]));
        }
    }

    private RgbPalette() {}

    /**
     * A colour choice: {@code base} -1 is a normal letter with colour code {@code TINT_CODES[tint]}; otherwise the
     * letter pre-coloured in {@code BASES[base]}. {@code tint} is always the closest colour code, which letters
     * without a pre-coloured copy use.
     */
    public record Choice(int base, int tint) {
        /** Returns the Bedrock colour code of the closest colour code. */
        public char code() {
            return TINT_CODES[tint];
        }

        /** Returns the colour shown. */
        public int rgb(int[] bases) {
            return base == -1 ? TINT_RGB[tint] : bases[base];
        }
    }

    /** Multiplies two RGB colours with rounding. */
    public static int combine(int base, int tint) {
        int red = (((base >> 16 & 255) * (tint >> 16 & 255)) + 127) / 255;
        int green = (((base >> 8 & 255) * (tint >> 8 & 255)) + 127) / 255;
        int blue = (((base & 255) * (tint & 255)) + 127) / 255;
        return red << 16 | green << 8 | blue;
    }

    /** Finds the closest colour among the colour codes and the first {@code baseCount} bases; ties keep the earlier. */
    public static Choice nearest(int rgb, int baseCount) {
        if (baseCount < 0 || baseCount > BASES.length || (rgb & 0xFF000000) != 0) {
            throw new IllegalArgumentException("Invalid RGB colour or base count");
        }
        for (int tint = 0; tint < LEGACY_COUNT; tint++) {
            if (rgb == TINT_RGB[tint]) {
                return new Choice(-1, tint);
            }
        }
        double[] target = lab(rgb);
        int tint = 0;
        double best = Double.POSITIVE_INFINITY;
        for (int i = 0; i < TINT_LAB.length; i++) {
            double distance = distance(target, TINT_LAB[i]);
            if (distance < best) {
                best = distance;
                tint = i;
            }
        }
        int base = -1;
        for (int i = 0; i < baseCount; i++) {
            double distance = distance(target, BASE_LAB[i]);
            if (distance < best) {
                best = distance;
                base = i;
            }
        }
        return new Choice(base, tint);
    }

    /** Finds a colour using a bounded, synchronized least-recently-used cache. */
    public static synchronized Choice cached(int rgb, int baseCount) {
        if (baseCount < 0 || baseCount > BASES.length || (rgb & 0xFF000000) != 0) {
            throw new IllegalArgumentException("Invalid RGB colour or base count");
        }
        long key = (long) baseCount << 24 | rgb;
        Choice choice = CACHE.get(key);
        if (choice == null) {
            choice = nearest(rgb, baseCount);
            CACHE.put(key, choice);
        }
        return choice;
    }

    private static double distance(double[] a, double[] b) {
        double dl = a[0] - b[0];
        double da = a[1] - b[1];
        double db = a[2] - b[2];
        return dl * dl + da * da + db * db;
    }

    private static double[] lab(int rgb) {
        double r = linear(rgb >> 16 & 255);
        double g = linear(rgb >> 8 & 255);
        double b = linear(rgb & 255);
        double x = labComponent((0.4124564 * r + 0.3575761 * g + 0.1804375 * b) / 0.95047);
        double y = labComponent(0.2126729 * r + 0.7151522 * g + 0.0721750 * b);
        double z = labComponent((0.0193339 * r + 0.1191920 * g + 0.9503041 * b) / 1.08883);
        return new double[]{116 * y - 16, 500 * (x - y), 200 * (y - z)};
    }

    private static double linear(int channel) {
        double c = channel / 255.0;
        return c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
    }

    private static double labComponent(double value) {
        double delta = 6.0 / 29.0;
        return value > delta * delta * delta ? Math.cbrt(value)
                : value / (3 * delta * delta) + 4.0 / 29.0;
    }
}
