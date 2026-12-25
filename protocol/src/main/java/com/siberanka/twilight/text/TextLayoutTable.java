/*
 * Copyright (c) 2026 siberanka.
 * Licensed under the Twilight License (PolyForm Noncommercial 1.0.0 with additional terms); see LICENSE.
 */
package com.siberanka.twilight.text;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.TreeMap;

/**
 * Java font metrics and their Bedrock representation, generated with the pack.
 *
 * <p>An entry is either a visible bitmap glyph, drawn on Bedrock by {@code bedrock},
 * or an advance-only character such as a space provider, a negative-height bitmap
 * or an empty TrueType glyph. Bedrock draws a glyph's first inked column one unit
 * after the pen and advances by its inked width plus one; Java draws column zero at
 * the pen. {@link TextLayout} uses these numbers to reproduce Java positions with
 * invisible spacer glyphs.
 */
public final class TextLayoutTable {
    /** Pack path of the serialized table. */
    public static final String PATH = "twilight/text-layout.json";
    /** In a pack without a table: its scoreboard hides the numbers of marked objectives. */
    public static final String NUMBERS_PATH = "twilight/scoreboard-numbers.json";
    /** Marker for objectives whose sidebar numbers are hidden. */
    public static final String SCOREBOARD_NUMBERS_HIDDEN = "\u00a7o\u00a7k\u00a7r";
    /** With Twilight's chest UI, the Bedrock title label starts this many GUI units left of Java's title origin. */
    public static final int ORIGIN = 256;
    public static final String DEFAULT_FONT = "minecraft:default";

    /**
     * @param bedrock Bedrock code point, or -1 for an advance-only character
     * @param wide variant with one invisible trailing column (advance + 1), or -1
     * @param left first inked column in the Bedrock cell (Java draws it at pen + left)
     * @param width inked width on Bedrock
     * @param advance Java advance in GUI units
     */
    public record Entry(int bedrock, int wide, int left, int width, float advance) {
        public static Entry advanceOnly(float advance) { return new Entry(-1, -1, 0, 0, advance); }

        public boolean visible() { return bedrock >= 0; }
    }

    private final Map<String, Map<Integer, Entry>> fonts;
    private final int spacerFirst;
    private final int spacerCount;
    private final int containerOrigin;
    private final Map<Integer, Float> textAdvances;
    private final Map<Integer, Integer> shades;
    private Map<String, Map<Integer, Integer>> hudAnchors = Map.of();
    private Map<Integer, double[]> hudScreen = Map.of();
    private final java.util.Set<String> layerSurfaces;
    private Map<String, Integer> layerCounts = Map.of();
    private Map<String, Integer> nativeFonts = Map.of();
    private java.util.Set<String> hiddenBossBars = java.util.Set.of();
    private java.util.Set<String> styledBossBars = java.util.Set.of();
    private boolean pocketJavaLayout;
    private boolean plainTitles;
    private boolean scoreboardNumbersJava;
    /**
     * UTF-8 size of the plain title block: with {@link #plainTitles} the chest UI shows the first this many bytes of
     * a title in a label at Java's title position and the rest in the labels {@link #ORIGIN} units left of it. A
     * title without custom characters is sent as it is (and shows in the first label, where Bedrock's own text
     * needs no spacers); a laid-out title is sent after this many zero-width bytes.
     */
    public static final int PLAIN_TITLE_BYTES = 192;

    public TextLayoutTable(Map<String, Map<Integer, Entry>> fonts, int spacerFirst, int spacerCount) {
        this(fonts, spacerFirst, spacerCount, ORIGIN);
    }

    public TextLayoutTable(Map<String, Map<Integer, Entry>> fonts, int spacerFirst, int spacerCount,
                           int containerOrigin) {
        this(fonts, spacerFirst, spacerCount, containerOrigin, Map.of());
    }

    /**
     * @param containerOrigin {@link #ORIGIN} when the pack moves the chest title label, otherwise 0
     * @param textAdvances Java advances of ordinary default-font characters (Java's own font sheets),
     *                     used only to centre lines with Java's rounding; empty when unknown
     */
    public TextLayoutTable(Map<String, Map<Integer, Entry>> fonts, int spacerFirst, int spacerCount,
                           int containerOrigin, Map<Integer, Float> textAdvances) {
        this(fonts, spacerFirst, spacerCount, containerOrigin, textAdvances, Map.of());
    }

    /**
     * @param shades Bedrock glyph -> copy darkened like Java's uncoloured container title (Java multiplies
     *               glyph images by the text colour, Bedrock never tints private-use glyphs)
     */
    public TextLayoutTable(Map<String, Map<Integer, Entry>> fonts, int spacerFirst, int spacerCount,
                           int containerOrigin, Map<Integer, Float> textAdvances, Map<Integer, Integer> shades) {
        this(fonts, spacerFirst, spacerCount, containerOrigin, textAdvances, shades, java.util.Set.of());
    }

    /**
     * @param layerSurfaces surfaces whose generated UI shows {@link LayerEncoding} layers
     *                      ({@link #CHEST_LAYERS}, {@link #ACTIONBAR_LAYERS}, {@link #BOSS_LAYERS})
     */
    public TextLayoutTable(Map<String, Map<Integer, Entry>> fonts, int spacerFirst, int spacerCount,
                           int containerOrigin, Map<Integer, Float> textAdvances, Map<Integer, Integer> shades,
                           java.util.Set<String> layerSurfaces) {
        if (containerOrigin != 0 && containerOrigin != ORIGIN) throw new IllegalArgumentException("origin " + containerOrigin);
        Map<String, Map<Integer, Entry>> copy = new TreeMap<>();
        fonts.forEach((font, entries) -> copy.put(font, Collections.unmodifiableMap(new TreeMap<>(entries))));
        this.fonts = Collections.unmodifiableMap(copy);
        this.spacerFirst = spacerFirst;
        this.spacerCount = spacerCount;
        this.containerOrigin = containerOrigin;
        this.textAdvances = Collections.unmodifiableMap(new TreeMap<>(textAdvances));
        this.shades = Collections.unmodifiableMap(new TreeMap<>(shades));
        this.layerSurfaces = java.util.Set.copyOf(layerSurfaces);
    }

    /** Same metrics for a pack whose chest title label does (or does not) start left of Java's origin. */
    public TextLayoutTable withContainerOrigin(int origin) {
        TextLayoutTable copy = new TextLayoutTable(fonts, spacerFirst, spacerCount, origin, textAdvances, shades, layerSurfaces)
                .withNativeFonts(nativeFonts).withHiddenBossBars(hiddenBossBars)
                .withStyledBossBars(styledBossBars).withPocketJavaLayout(pocketJavaLayout).withPlainTitles(plainTitles)
                .withScoreboardNumbersJava(scoreboardNumbersJava);
        copy.layerCounts = layerCounts;
        copy.hudAnchors = hudAnchors;
        copy.hudScreen = hudScreen;
        return copy;
    }

    /** Same metrics for a pack whose chest UI shows titles without custom characters in a label of their own. */
    public TextLayoutTable withPlainTitles(boolean value) {
        TextLayoutTable copy = withNativeFonts(nativeFonts);
        copy.plainTitles = value;
        return copy;
    }

    /** Whether plain chest titles are sent unchanged (see {@link #PLAIN_TITLE_BYTES}). */
    public boolean plainTitles() { return plainTitles && containerOrigin > 0; }

    /**
     * Same metrics for a pack whose chest screens use the Java layout on Bedrock's pocket UI profile too
     * (phones), so titles there are laid out like on desktop instead of only substituting glyphs.
     */
    public TextLayoutTable withPocketJavaLayout(boolean value) {
        TextLayoutTable copy = withNativeFonts(nativeFonts);
        copy.pocketJavaLayout = value;
        return copy;
    }

    /** Whether pocket (phone) chest screens use the Java layout of desktop screens. */
    public boolean pocketJavaLayout() { return pocketJavaLayout; }

    /** Same metrics for a pack whose UI shows layered text on these surfaces. */
    public TextLayoutTable withLayers(java.util.Set<String> surfaces) {
        TextLayoutTable copy = new TextLayoutTable(fonts, spacerFirst, spacerCount, containerOrigin, textAdvances, shades, surfaces)
                .withNativeFonts(nativeFonts).withHiddenBossBars(hiddenBossBars)
                .withStyledBossBars(styledBossBars).withPocketJavaLayout(pocketJavaLayout).withPlainTitles(plainTitles)
                .withScoreboardNumbersJava(scoreboardNumbersJava);
        Map<String, Integer> counts = new TreeMap<>();
        for (String surface : surfaces) {
            if (LayerEncoding.layers(surface) != 4) counts.put(surface, LayerEncoding.layers(surface));
        }
        copy.layerCounts = Map.copyOf(counts);
        copy.hudAnchors = hudAnchors;
        copy.hudScreen = hudScreen;
        return copy;
    }

    /**
     * Same metrics plus named fonts that draw Java's own font sheets at their vanilla size (for example
     * CustomNameplates' vertically shifted text): their characters keep the default advances.
     *
     * @param fonts font -> vertical shift in units (down positive)
     */
    public TextLayoutTable withNativeFonts(Map<String, Integer> fonts) {
        TextLayoutTable copy = new TextLayoutTable(this.fonts, spacerFirst, spacerCount, containerOrigin, textAdvances,
                shades, layerSurfaces);
        copy.nativeFonts = Collections.unmodifiableMap(new TreeMap<>(fonts));
        copy.hiddenBossBars = hiddenBossBars;
        copy.styledBossBars = styledBossBars;
        copy.pocketJavaLayout = pocketJavaLayout;
        copy.plainTitles = plainTitles;
        copy.scoreboardNumbersJava = scoreboardNumbersJava;
        copy.layerCounts = layerCounts;
        copy.hudAnchors = hudAnchors;
        copy.hudScreen = hudScreen;
        return copy;
    }

    /** Returns a copy with glyph anchor identifiers and their screen coordinates. */
    public TextLayoutTable withHudAnchors(Map<String, Map<Integer, Integer>> glyphAnchors, Map<Integer, double[]> screen) {
        TextLayoutTable copy = withNativeFonts(nativeFonts);
        Map<String, Map<Integer, Integer>> anchors = new TreeMap<>();
        glyphAnchors.forEach((font, entries) -> anchors.put(font, Collections.unmodifiableMap(new TreeMap<>(entries))));
        copy.hudAnchors = Collections.unmodifiableMap(anchors);
        Map<Integer, double[]> screens = new TreeMap<>();
        screen.forEach((id, values) -> {
            if (values.length != 5) throw new IllegalArgumentException("HUD screen values must have five elements");
            screens.put(id, values.clone());
        });
        copy.hudScreen = Collections.unmodifiableMap(screens);
        return copy;
    }

    /** Returns the glyph's screen anchor identifier, or -1 when absent. */
    public int hudAnchor(String font, int codePoint) {
        return hudAnchors.getOrDefault(font == null ? DEFAULT_FONT : font, Map.of()).getOrDefault(codePoint, -1);
    }

    /** Returns the screen parameters for each anchor. */
    public Map<Integer, double[]> hudScreen() {
        Map<Integer, double[]> copy = new TreeMap<>();
        hudScreen.forEach((id, values) -> copy.put(id, values.clone()));
        return Collections.unmodifiableMap(copy);
    }

    /** Same metrics plus the boss bar colours the Java packs draw transparent (lower-case Java names). */
    public TextLayoutTable withHiddenBossBars(java.util.Set<String> colours) {
        TextLayoutTable copy = withNativeFonts(nativeFonts);
        copy.hiddenBossBars = java.util.Set.copyOf(colours);
        return copy;
    }

    /** Same metrics with Java scoreboard number visibility enabled or disabled. */
    public TextLayoutTable withScoreboardNumbersJava(boolean value) {
        TextLayoutTable copy = withNativeFonts(nativeFonts);
        copy.scoreboardNumbersJava = value;
        return copy;
    }

    /** Whether objective formats control sidebar number visibility. */
    public boolean scoreboardNumbersJava() { return scoreboardNumbersJava; }

    /** Same metrics plus the boss bar colours the generated HUD draws with the packs' sprites. */
    public TextLayoutTable withStyledBossBars(java.util.Set<String> colours) {
        TextLayoutTable copy = withNativeFonts(nativeFonts);
        copy.styledBossBars = java.util.Set.copyOf(colours);
        return copy;
    }

    /** Whether the generated HUD draws boss bars of this colour (lower-case Java name) with the packs' sprites. */
    public boolean bossBarStyled(String colour) {
        return styledBossBars.contains(colour);
    }

    /** Whether Java draws boss bars of this colour (lower-case Java name) invisibly. */
    public boolean bossBarHidden(String colour) {
        return hiddenBossBars.contains(colour);
    }

    public Map<String, Integer> nativeFonts() { return nativeFonts; }

    /** Java advance of an ordinary character in a font, or NaN when unknown. */
    public float textAdvance(String font, int codePoint) {
        boolean ordinary = font == null || DEFAULT_FONT.equals(font) || nativeFonts.containsKey(font);
        return ordinary ? textAdvance(codePoint) : Float.NaN;
    }

    /** Chest titles of the generated chest UI. */
    public static final String CHEST_LAYERS = "chest";
    /** The action bar of the generated HUD. */
    public static final String ACTIONBAR_LAYERS = "actionbar";
    /** Layered title surface. */
    public static final String TITLE_LAYERS = "title";
    /** Layered subtitle surface. */
    public static final String SUBTITLE_LAYERS = "subtitle";
    /** Boss bar names of the generated HUD. */
    public static final String BOSS_LAYERS = "boss";
    /** Version of the layered UI contract; 2 adds {@link LayerEncoding#LAYERED} boss names. */
    public static final int LAYER_FORMAT = 2;

    /** Whether the pack's UI shows layered text on a surface. */
    public boolean layers(String surface) {
        return layerSurfaces.contains(surface);
    }

    /** Number of labels advertised by the pack, or four for older packs. */
    public int layerCount(String surface) {
        return layerCounts.getOrDefault(surface, 4);
    }

    /** The darkened copy of a Bedrock glyph for uncoloured container titles, or -1. */
    public int shade(int bedrock) {
        Integer copy = shades.get(bedrock);
        return copy == null ? -1 : copy;
    }

    public Map<Integer, Integer> shades() { return shades; }

    /** Java advance of an ordinary default-font character, or NaN when unknown. */
    public float textAdvance(int codePoint) {
        if (codePoint == ' ') return 4;
        Float advance = textAdvances.get(codePoint);
        return advance == null ? Float.NaN : advance;
    }

    /** Units the Bedrock chest title label starts left of Java's title origin. */
    public int containerOrigin() { return containerOrigin; }

    public Entry lookup(String font, int codePoint) {
        Map<Integer, Entry> entries = fonts.get(font == null ? DEFAULT_FONT : font);
        Entry entry = entries == null ? null : entries.get(codePoint);
        // A pack's own glyph wins; otherwise the code point is an offset tag's move.
        if (entry == null && OffsetTags.isMove(codePoint)) return Entry.advanceOnly(OffsetTags.move(codePoint));
        return entry;
    }

    public boolean hasFont(String font) { return fonts.containsKey(font); }
    public Map<String, Map<Integer, Entry>> fonts() { return fonts; }
    /** Smallest spacer advance; a spacer with inked width w advances w + 1. */
    public int minimumSpacer() { return 2; }
    public int maximumSpacer() { return spacerCount + 1; }

    /** Code point of an invisible spacer with exactly this Bedrock advance. */
    public int spacer(int advance) {
        if (advance < minimumSpacer() || advance > maximumSpacer()) throw new IllegalArgumentException("spacer " + advance);
        return spacerFirst + advance - minimumSpacer();
    }

    /** Whether a code point is one of the invisible spacers. */
    public boolean isSpacer(int codePoint) {
        return codePoint >= spacerFirst && codePoint < spacerFirst + spacerCount;
    }

    public int entryCount() { return fonts.values().stream().mapToInt(Map::size).sum(); }

    public JsonObject toJson() {
        JsonObject root = new JsonObject();
        root.addProperty("version", 1);
        root.addProperty("origin", containerOrigin);
        root.addProperty("spacer_first", spacerFirst);
        root.addProperty("spacer_count", spacerCount);
        JsonObject fontsJson = new JsonObject();
        fonts.forEach((font, entries) -> {
            JsonObject entriesJson = new JsonObject();
            entries.forEach((codePoint, entry) -> {
                JsonArray value = new JsonArray();
                if (entry.visible()) {
                    value.add(entry.bedrock());
                    value.add(entry.wide());
                    value.add(entry.left());
                    value.add(entry.width());
                }
                value.add(entry.advance());
                entriesJson.add(Integer.toHexString(codePoint).toUpperCase(java.util.Locale.ROOT), value);
            });
            fontsJson.add(font, entriesJson);
        });
        root.add("fonts", fontsJson);
        if (!textAdvances.isEmpty()) {
            JsonObject text = new JsonObject();
            textAdvances.forEach((codePoint, advance) ->
                    text.addProperty(Integer.toHexString(codePoint).toUpperCase(java.util.Locale.ROOT), advance));
            root.add("text_advances", text);
        }
        if (!hiddenBossBars.isEmpty()) {
            JsonArray hidden = new JsonArray();
            new java.util.TreeSet<>(hiddenBossBars).forEach(hidden::add);
            root.add("hidden_boss_bars", hidden);
        }
        if (scoreboardNumbersJava) root.addProperty("scoreboard_numbers", "java");
        if (!styledBossBars.isEmpty()) {
            JsonArray styled = new JsonArray();
            new java.util.TreeSet<>(styledBossBars).forEach(styled::add);
            root.add("styled_boss_bars", styled);
        }
        if (!nativeFonts.isEmpty()) {
            JsonObject native_ = new JsonObject();
            nativeFonts.forEach(native_::addProperty);
            root.add("native_fonts", native_);
        }
        if (!layerSurfaces.isEmpty()) {
            // Block size per surface: the UI cuts at these sizes, so the runtime must encode with the same.
            JsonObject layers = new JsonObject();
            new java.util.TreeSet<>(layerSurfaces).forEach(surface -> layers.addProperty(surface,
                    LayerEncoding.BLOCK_BYTES.get(surface)));
            root.add("layers", layers);
            JsonObject counts = new JsonObject();
            new java.util.TreeSet<>(layerSurfaces).forEach(surface -> {
                if (layerCounts.containsKey(surface)) counts.addProperty(surface, layerCounts.get(surface));
            });
            if (!counts.isEmpty()) root.add("layer_counts", counts);
            root.addProperty("layer_format", LAYER_FORMAT);
        }
        if (pocketJavaLayout) root.addProperty("pocket_layout", "java");
        if (plainTitles) root.addProperty("plain_titles", PLAIN_TITLE_BYTES);
        if (!shades.isEmpty()) {
            JsonObject shaded = new JsonObject();
            shades.forEach((glyph, copy) ->
                    shaded.addProperty(Integer.toHexString(glyph).toUpperCase(java.util.Locale.ROOT), copy));
            root.add("shades", shaded);
        }
        if (!hudAnchors.isEmpty()) {
            JsonObject anchors = new JsonObject();
            hudAnchors.forEach((font, entries) -> {
                JsonObject values = new JsonObject();
                entries.forEach((codePoint, id) -> values.addProperty(
                        Integer.toHexString(codePoint).toUpperCase(java.util.Locale.ROOT), id));
                anchors.add(font, values);
            });
            root.add("hud_anchors", anchors);
        }
        if (!hudScreen.isEmpty()) {
            JsonObject screen = new JsonObject();
            hudScreen.forEach((id, values) -> {
                JsonArray array = new JsonArray();
                for (double value : values) array.add(value);
                screen.add(Integer.toString(id), array);
            });
            root.add("hud_screen", screen);
        }
        return root;
    }

    public static TextLayoutTable fromJson(JsonObject root) {
        int origin = root.get("origin").getAsInt();
        if (root.get("version").getAsInt() != 1 || (origin != ORIGIN && origin != 0)) {
            throw new IllegalArgumentException("Unsupported text layout table");
        }
        Map<String, Map<Integer, Entry>> fonts = new LinkedHashMap<>();
        for (var font : root.getAsJsonObject("fonts").entrySet()) {
            Map<Integer, Entry> entries = new LinkedHashMap<>();
            for (var entry : font.getValue().getAsJsonObject().entrySet()) {
                JsonArray value = entry.getValue().getAsJsonArray();
                int codePoint = Integer.parseInt(entry.getKey(), 16);
                if (value.size() == 5) {
                    entries.put(codePoint, new Entry(value.get(0).getAsInt(), value.get(1).getAsInt(),
                            value.get(2).getAsInt(), value.get(3).getAsInt(), value.get(4).getAsFloat()));
                } else {
                    entries.put(codePoint, Entry.advanceOnly(value.get(0).getAsFloat()));
                }
            }
            fonts.put(font.getKey(), entries);
        }
        Map<Integer, Float> text = new LinkedHashMap<>();
        if (root.has("text_advances")) {
            for (var entry : root.getAsJsonObject("text_advances").entrySet()) {
                text.put(Integer.parseInt(entry.getKey(), 16), entry.getValue().getAsFloat());
            }
        }
        Map<Integer, Integer> shades = new LinkedHashMap<>();
        if (root.has("shades")) {
            for (var entry : root.getAsJsonObject("shades").entrySet()) {
                shades.put(Integer.parseInt(entry.getKey(), 16), entry.getValue().getAsInt());
            }
        }
        java.util.Set<String> layerSurfaces = new java.util.HashSet<>();
        // A surface keeps layers only when the pack's UI cuts at the block size this runtime encodes.
        if (root.has("layers") && root.get("layers").isJsonObject()) {
            for (var entry : root.getAsJsonObject("layers").entrySet()) {
                Integer block = LayerEncoding.BLOCK_BYTES.get(entry.getKey());
                if (block != null && entry.getValue().getAsInt() == block) layerSurfaces.add(entry.getKey());
            }
            // Boss names carry the layered marker since format 2; an older pack's HUD would cut them.
            int format = root.has("layer_format") ? root.get("layer_format").getAsInt() : 1;
            if (format < LAYER_FORMAT) layerSurfaces.remove(BOSS_LAYERS);
        }
        Map<String, Integer> nativeFonts = new LinkedHashMap<>();
        if (root.has("native_fonts")) {
            for (var entry : root.getAsJsonObject("native_fonts").entrySet()) nativeFonts.put(entry.getKey(), entry.getValue().getAsInt());
        }
        TextLayoutTable result = new TextLayoutTable(fonts, root.get("spacer_first").getAsInt(), root.get("spacer_count").getAsInt(),
                origin, text, shades, layerSurfaces).withNativeFonts(nativeFonts)
                .withHiddenBossBars(colours(root, "hidden_boss_bars")).withStyledBossBars(colours(root, "styled_boss_bars"))
                .withScoreboardNumbersJava(root.has("scoreboard_numbers") && "java".equals(root.get("scoreboard_numbers").getAsString()))
                .withPocketJavaLayout(root.has("pocket_layout") && "java".equals(root.get("pocket_layout").getAsString()))
                .withPlainTitles(root.has("plain_titles") && root.get("plain_titles").getAsInt() == PLAIN_TITLE_BYTES);
        Map<String, Integer> counts = new TreeMap<>();
        if (root.has("layer_counts") && root.get("layer_counts").isJsonObject()) {
            for (var entry : root.getAsJsonObject("layer_counts").entrySet()) {
                int count = entry.getValue().getAsInt();
                // The pack's own UI has this many labels; more than the generator ever writes is a damaged table.
                if (layerSurfaces.contains(entry.getKey()) && count >= 1 && count <= LayerEncoding.layers(entry.getKey()))
                    counts.put(entry.getKey(), count);
            }
        }
        result.layerCounts = Map.copyOf(counts);
        Map<String, Map<Integer, Integer>> hudAnchors = new TreeMap<>();
        if (root.has("hud_anchors")) {
            root.getAsJsonObject("hud_anchors").entrySet().forEach(font -> {
                Map<Integer, Integer> entries = new TreeMap<>();
                font.getValue().getAsJsonObject().entrySet().forEach(entry ->
                        entries.put(Integer.parseInt(entry.getKey(), 16), entry.getValue().getAsInt()));
                hudAnchors.put(font.getKey(), entries);
            });
        }
        Map<Integer, double[]> hudScreen = new TreeMap<>();
        if (root.has("hud_screen")) {
            root.getAsJsonObject("hud_screen").entrySet().forEach(entry -> {
                JsonArray values = entry.getValue().getAsJsonArray();
                if (values.size() != 5) throw new IllegalArgumentException("HUD screen values must have five elements");
                double[] screen = new double[5];
                for (int i = 0; i < screen.length; i++) screen[i] = values.get(i).getAsDouble();
                hudScreen.put(Integer.parseInt(entry.getKey()), screen);
            });
        }
        result = result.withHudAnchors(hudAnchors, hudScreen);
        return result;
    }

    private static java.util.Set<String> colours(JsonObject root, String key) {
        java.util.Set<String> colours = new java.util.HashSet<>();
        if (root.has(key)) root.getAsJsonArray(key).forEach(colour -> colours.add(colour.getAsString()));
        return colours;
    }

}
