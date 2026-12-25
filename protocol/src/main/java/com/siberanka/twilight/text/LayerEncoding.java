/*
 * Copyright (c) 2026 siberanka.
 * Licensed under the Twilight License (PolyForm Noncommercial 1.0.0 with additional terms); see LICENSE.
 */
package com.siberanka.twilight.text;

import java.nio.charset.StandardCharsets;
import java.util.AbstractList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.Map;

/**
 * Carries several layers of one Bedrock text in a single string for the labels of the
 * generated UI (chest title, action bar, boss bar names).
 *
 * <p>Bedrock's JSON UI can cut a string by UTF-8 length ({@code '%.Ns' * text}) and remove a
 * prefix ({@code text - prefix}), measured live on 4 October 2026. The sent string is a row of
 * fixed-size blocks, top layer first: the vanilla label shows block 0 and draws last, extra
 * labels show the following blocks below it. The bottom layer (usually the widest background)
 * comes last and needs no filling, which keeps boss bar names within Bedrock's 256 characters.
 * Text that is not layered is block 0 on its own and keeps its vanilla label.
 *
 * <p>Blocks are filled up with zero-width formatting codes ending with a reset, so the next
 * layer starts unformatted and Geyser's legacy-code normalisation (it adds a leading reset)
 * leaves every byte in place.
 */
public final class LayerEncoding {
    /** Number of labels generated for each surface. A plugin line that embeds another plugin's overlapping glyph line
     * (CustomNameplates around Magic's wand GUI) needs 8 labels. */
    public static final Map<String, Integer> LAYERS = Map.of(
            TextLayoutTable.CHEST_LAYERS, 4, TextLayoutTable.ACTIONBAR_LAYERS, 8, TextLayoutTable.BOSS_LAYERS, 4,
            TextLayoutTable.TITLE_LAYERS, 4, TextLayoutTable.SUBTITLE_LAYERS, 4);

    /** Number of labels generated for a surface, defaulting to four. */
    public static int layers(String surface) {
        return LAYERS.getOrDefault(surface, 4);
    }
    /** Block size of each surface in UTF-8 bytes. */
    public static final Map<String, Integer> BLOCK_BYTES = Map.of(
            TextLayoutTable.CHEST_LAYERS, 768, TextLayoutTable.ACTIONBAR_LAYERS, 768, TextLayoutTable.BOSS_LAYERS, 96,
            TextLayoutTable.TITLE_LAYERS, 768, TextLayoutTable.SUBTITLE_LAYERS, 768);
    /**
     * Size of block 0 per surface (the top layer, with the zero-width markers). Boss bars get a larger first
     * block: text drawn over backgrounds (CustomNameplates) is the widest layer, the backgrounds below are short.
     */
    public static final Map<String, Integer> FIRST_BLOCK_BYTES = Map.of(
            TextLayoutTable.CHEST_LAYERS, 768, TextLayoutTable.ACTIONBAR_LAYERS, 768, TextLayoutTable.BOSS_LAYERS, 120,
            TextLayoutTable.TITLE_LAYERS, 768, TextLayoutTable.SUBTITLE_LAYERS, 768);
    /** Bedrock shows at most this many characters of a boss bar name (measured: 256, then an ellipsis). */
    public static final int BOSS_CHARACTERS = 256;
    /** Boss bar block sizes in preference order; each access returns a separate array. */
    public static final List<int[]> BOSS_PROFILES = Collections.unmodifiableList(new AbstractList<>() {
        private final int[][] profiles = {
                {120, 96, 96, 96}, {120, 72, 96, 120}, {120, 96, 72, 120}, {120, 72, 72, 144},
                {96, 96, 96, 120}, {96, 72, 96, 144}, {144, 72, 72, 96}, {168, 48, 48, 96},
                {144, 72, 96, 120}, {144, 96, 96, 144}, {168, 72, 96, 168}, {192, 96, 120, 192}
        };

        @Override public int[] get(int index) {
            return profiles[index].clone();
        }

        @Override public int size() {
            return profiles.length;
        }
    });
    /** Zero-width start of a boss bar name whose bar Java draws transparent (the HUD then hides Bedrock's bar). */
    public static final String HIDDEN_BAR = "\u00a7o\u00a7r";
    /** Marker identifying a fixed HUD position. */
    public static final String HUD_ANCHOR = "\u00a7m\u00a7r\u00a7";

    /** Returns the marker for a HUD position, or null when the id is outside 0 through 15. */
    public static String hudAnchor(int id) {
        if (id < 0 || id > 15) return null;
        return HIDDEN_BAR + HUD_ANCHOR + Character.forDigit(id, 16) + "\u00a7r";
    }

    /** Draw layers of one HUD position: glyphs Java draws over each other go to separate boss bars. */
    public static final int HUD_LAYERS = 8;

    /**
     * Returns the marker for one draw layer of a HUD position (the position's marker, then the layer as a
     * reset-separated digit), or null when either is out of range.
     */
    public static String hudAnchor(int id, int layer) {
        String anchor = hudAnchor(id);
        if (anchor == null || layer < 0 || layer >= HUD_LAYERS) return null;
        return anchor + HUD_ANCHOR + Character.forDigit(layer, 16) + "\u00a7r";
    }
    /**
     * Zero-width start of a boss bar name whose bar the HUD draws with the pack's sprites: the hidden
     * marker (no vanilla bar), an italic reset, then the Java colour and overlay as colour-code digits
     * (protocol order), each after a reset so Geyser's normalisation inserts nothing.
     */
    public static String styledBar(int colour, int overlay) {
        if (overlay < 0 || overlay > 9) throw new IllegalArgumentException("overlay " + overlay);
        return styledBarColour(colour) + RESET + "\u00a7" + overlay + RESET;
    }

    /** Start of {@link #styledBar} shared by every overlay of a colour. */
    public static String styledBarColour(int colour) {
        if (colour < 0 || colour > 9) throw new IllegalArgumentException("colour " + colour);
        return HIDDEN_BAR + ITALIC + RESET + "\u00a7" + colour;
    }

    /**
     * Zero-width start of a layered boss bar name (before any bar marker). Boss names that are not layered
     * can be longer than block 0; the HUD shows them in one label, and the block labels only when this
     * marker is present.
     */
    public static final String LAYERED = "\u00a7k\u00a7r";

    /** Common start of every profile mark. */
    public static final String PROFILED = "\u00a7k\u00a7r";

    /** Geyser starts every converted text with a reset. */
    public static final String CLIENT_PREFIX = "\u00a7r";
    private static final String RESET = "\u00a7r";
    private static final String ITALIC = "\u00a7o";

    private LayerEncoding() {}

    /**
     * @param layers     each layer as Bedrock legacy text (Geyser's conversion without the leading reset), bottom first
     * @param blockBytes block size of the surface
     * @param characters most characters the client shows, including Geyser's prefix
     * @return the string to send without Geyser's leading reset, or null when a layer does not fit its block
     */
    public static String encode(List<String> layers, int blockBytes, int characters) {
        return encode(layers, blockBytes, characters, "");
    }

    /** @param lead zero-width codes before block 0 (counted in it), such as {@link #HIDDEN_BAR} */
    public static String encode(List<String> layers, int blockBytes, int characters, String lead) {
        return encode(layers, blockBytes, blockBytes, characters, lead);
    }

    /**
     * @param firstBytes size of block 0
     * @param blockBytes size of every further block
     */
    public static String encode(List<String> layers, int firstBytes, int blockBytes, int characters, String lead) {
        return encode(layers, firstBytes, blockBytes, characters, lead, LayeredTextLayout.MAX_LAYERS);
    }

    /** Encodes at most the number of layers supported by the pack's surface. */
    public static String encode(List<String> layers, int firstBytes, int blockBytes, int characters, String lead,
                                int maxLayers) {
        return encode(layers, firstBytes, blockBytes, characters, lead, maxLayers, -1);
    }

    /** Encodes layers with an optional four-unit spacer for padding alignment. */
    public static String encode(List<String> layers, int firstBytes, int blockBytes, int characters, String lead,
                                int maxLayers, int spacer) {
        if (layers.isEmpty() || layers.size() > maxLayers) return null;
        int[] sizes = new int[maxLayers];
        Arrays.fill(sizes, blockBytes);
        sizes[0] = firstBytes;
        return encode(layers, sizes, characters, lead, maxLayers, spacer);
    }

    /** Encodes layers using the size of each block in top-first order. */
    public static String encode(List<String> layers, int[] sizes, int characters, String lead, int maxLayers) {
        return encode(layers, sizes, characters, lead, maxLayers, -1);
    }

    /** Encodes individually sized blocks with an optional four-unit spacer. */
    public static String encode(List<String> layers, int[] sizes, int characters, String lead, int maxLayers,
                                int spacer) {
        if (layers.isEmpty() || layers.size() > maxLayers || layers.size() > sizes.length) return null;
        StringBuilder out = new StringBuilder(lead);
        int block = 0;
        for (int index = layers.size() - 1; index >= 0; index--, block++) {
            String layer = layers.get(index);
            // A reset right after the previous block's closing reset would be dropped by Geyser.
            while (layer.startsWith(RESET)) layer = layer.substring(RESET.length());
            int layerStart = out.length();
            out.append(layer);
            int size = sizes[block];
            int used = bytes(CLIENT_PREFIX) + bytes(out.toString()) - blockStart(block, sizes);
            if (index == 0) {
                if (used > size) return null;
                break;
            }
            int remaining = size - used;
            if ((remaining < bytes(RESET) || remaining % 3 != 0) && spacer >= 0) {
                int[] spaces = {-1, -1};
                boolean bold = false;
                for (int offset = 0; offset < layer.length(); offset++) {
                    char character = layer.charAt(offset);
                    if (character == '\u00a7' && offset + 1 < layer.length()) {
                        char code = layer.charAt(++offset);
                        if (code == 'l') bold = true;
                        else if (code == 'r') bold = false;
                    } else if (character == ' ' && !bold) {
                        spaces[1] = spaces[0];
                        spaces[0] = offset;
                    }
                }
                String replacement = new String(Character.toChars(spacer));
                for (int space : spaces) {
                    if (space < 0) break;
                    out.replace(layerStart + space, layerStart + space + 1, replacement);
                    used = bytes(CLIENT_PREFIX) + bytes(out.toString()) - blockStart(block, sizes);
                    remaining = size - used;
                    if (remaining >= bytes(RESET) && remaining % 3 == 0) break;
                }
            }
            if (remaining < bytes(RESET) || remaining % 3 != 0) return null;
            out.append(padding(remaining / 3));
        }
        return CLIENT_PREFIX.length() + out.length() > characters ? null : out.toString();
    }

    /** UTF-8 offset of a block: block 0 has its own size, the others share one. */
    public static int blockStart(int block, int firstBytes, int blockBytes) {
        return block == 0 ? 0 : firstBytes + (block - 1) * blockBytes;
    }

    /** UTF-8 offset of a block with individually sized preceding blocks. */
    public static int blockStart(int block, int[] sizes) {
        int start = 0;
        for (int index = 0; index < block; index++) {
            start += sizes[index];
        }
        return start;
    }

    /** Zero-width marker identifying a boss bar profile. */
    public static String profileMark(int profile) {
        if (profile < 0 || profile >= BOSS_PROFILES.size()) throw new IllegalArgumentException("profile " + profile);
        return profile == 0 ? "" : PROFILED + "\u00a7" + Character.forDigit(profile, 16) + RESET;
    }

    /** Encodes a boss bar with the first profile that fits all layers. */
    public static String encodeBossBar(List<String> layers, int characters, String layeredLead, String barMarker,
                                       int maxLayers) {
        return encodeBossBar(layers, characters, layeredLead, barMarker, maxLayers, -1);
    }

    /** Encodes a boss bar with an optional four-unit spacer. */
    public static String encodeBossBar(List<String> layers, int characters, String layeredLead, String barMarker,
                                       int maxLayers, int spacer) {
        for (int profile = 0; profile < BOSS_PROFILES.size(); profile++) {
            String encoded = encode(layers, BOSS_PROFILES.get(profile), characters,
                    layeredLead + profileMark(profile) + barMarker, maxLayers, spacer);
            if (encoded != null) return encoded;
        }
        return null;
    }

    /**
     * Zero-width codes of exactly {@code bytes} UTF-8 bytes (an odd number of codes) that begin and end with italic,
     * so that neither Geyser's leading reset before them nor a reset after them is ever doubled (Geyser drops a
     * reset that follows a reset).
     */
    public static String filler(int bytes) {
        if (bytes < 3 || bytes % 6 != 3) throw new IllegalArgumentException("filler of " + bytes + " bytes");
        return ITALIC + (RESET + ITALIC).repeat((bytes / 3 - 1) / 2);
    }

    /**
     * The same legacy text with only the formatting codes that change what is drawn: a name coloured letter by
     * letter (a gradient) repeats a colour and a reset for every letter, which fills a boss bar's 256 characters.
     *
     * @param blank characters that draw nothing (spacers); their colour does not matter, their boldness does
     */
    public static String compact(String text, java.util.function.IntPredicate blank) {
        return compact(text, blank, (char) 0);
    }

    /** @param plain the colour code that the surface's text has without any code, or 0 when unknown */
    public static String compact(String text, java.util.function.IntPredicate blank, char plain) {
        StringBuilder out = new StringBuilder(text.length());
        char colour = 0, sentColour = 0;
        String formats = "", sentFormats = "";
        int length;
        for (int index = 0; index < text.length(); index += length) {
            int codePoint = text.codePointAt(index);
            length = Character.charCount(codePoint);
            if (codePoint == '\u00a7' && index + 1 < text.length()) {
                char code = Character.toLowerCase(text.charAt(index + 1));
                length = 2;
                if (code == 'r') {
                    colour = 0;
                    formats = "";
                } else if (code >= 'k' && code <= 'o') {
                    if (formats.indexOf(code) < 0) formats += code;
                } else {
                    colour = code == plain ? 0 : code;
                }
                continue;
            }
            boolean colourless = codePoint == ' ' || codePoint == '\n' || blank.test(codePoint);
            boolean sameFormats = formats.equals(sentFormats);
            if (!sameFormats || colour != sentColour && !colourless) {
                // Geyser puts a reset before every change of a colour or format, so a change without one would lengthen the text later.
                if (sentColour != 0 || !sentFormats.isEmpty()) out.append(RESET);
                if (colour != 0) out.append('\u00a7').append(colour);
                for (int at = 0; at < formats.length(); at++) out.append('\u00a7').append(formats.charAt(at));
                sentColour = colour;
                sentFormats = formats;
            }
            out.appendCodePoint(codePoint);
        }
        return out.toString();
    }

    /** {@code count} zero-width codes ending with a reset, never two resets in a row. */
    static String padding(int count) {
        StringBuilder out = new StringBuilder();
        if (count % 2 == 1) out.append(RESET);
        for (int index = 0; index < count / 2; index++) out.append(ITALIC).append(RESET);
        return out.toString();
    }

    public static int bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8).length;
    }
}
