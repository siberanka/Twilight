/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.text;

/** Names for atlas sprites in layout tables. */
public final class SpriteFonts {
    /** Code point used by each synthetic sprite font. */
    public static final int GLYPH = 0xFFFC;

    private SpriteFonts() {}

    /** Returns the synthetic font name, or null for an invalid resource location. */
    public static String font(String atlas, String sprite) {
        String key = key(atlas, sprite);
        return key == null ? null : "twilight:s/" + key.replace(':', '/').replace('|', '/');
    }

    /** Returns the normalized atlas and sprite pair, or null for invalid input. */
    public static String key(String atlas, String sprite) {
        String normalizedAtlas = normalize(atlas == null || atlas.isEmpty() ? "minecraft:blocks" : atlas);
        String normalizedSprite = normalize(sprite);
        return normalizedAtlas == null || normalizedSprite == null ? null : normalizedAtlas + "|" + normalizedSprite;
    }

    private static String normalize(String value) {
        if (value == null || value.isEmpty()) return null;
        int colon = value.indexOf(':');
        String namespace = colon < 0 ? "minecraft" : value.substring(0, colon);
        String path = colon < 0 ? value : value.substring(colon + 1);
        if (!valid(namespace) || !valid(path)) return null;
        return namespace + ":" + path;
    }

    private static boolean valid(String part) {
        return !part.isEmpty() && !part.contains("..") && part.matches("[a-z0-9_./-]+");
    }
}
