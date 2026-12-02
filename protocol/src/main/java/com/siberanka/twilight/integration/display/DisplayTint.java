/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.display;

/**
 * The tint of a display item as the {@code twilight:tint} property: 6 bits each of red, green, blue and overlay
 * strength, the layout entity-mode models use. Java multiplies the item's texture by its dye colour; the Bedrock
 * render controller can only mix an overlay colour in, so a tint is a half-strength overlay of the dye colour.
 */
final class DisplayTint {
    /** Overlay strength (of 63), the same as the tint of a model bone in entity mode. */
    static final int ALPHA = 32;
    static final int MAX = (1 << 24) - 1;

    private DisplayTint() {}

    /** The property value for a dye colour (0xRRGGBB); 0 (no overlay) for no colour or white, which multiplies by one. */
    static int encode(int rgb) {
        if (rgb < 0 || (rgb & 0xFFFFFF) == 0xFFFFFF) return 0;
        int red = (rgb >> 16) & 255, green = (rgb >> 8) & 255, blue = rgb & 255;
        return (red >> 2) << 18 | (green >> 2) << 12 | (blue >> 2) << 6 | ALPHA;
    }
}
