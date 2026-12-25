package com.siberanka.twilight.text;

import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.Arrays;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

/**
 * The layered string survives Geyser's legacy-code normalisation byte for byte, and Bedrock's string
 * expressions ({@code '%.Ns' * t}, {@code t - prefix}) cut it back into the layers.
 */
class LayerEncodingTest {
    @Test
    void titleSurfaceSettings() {
        assertEquals(4, LayerEncoding.layers("title"));
        assertEquals(768, LayerEncoding.BLOCK_BYTES.get("subtitle").intValue());
        TextLayoutTable table = new TextLayoutTable(java.util.Map.of(), 0, 0);
        assertFalse(table.layers("title"));
        assertTrue(table.withLayers(java.util.Set.of("title")).layers("title"));
    }

    @Test
    void paddedBlocksTurnSpacesIntoSpacersToReachWholeCodes() {
        String top = "one two three";
        // The prefix is 3 bytes and the top layer is 13; these sizes leave 7 and 8 bytes.
        for (int size : new int[]{23, 24}) {
            int[] sizes = {size, 20};
            List<String> layers = List.of("bottom", top);
            assertNull(LayerEncoding.encode(layers, sizes, 256, "", 2, -1));
            String encoded = LayerEncoding.encode(layers, sizes, 256, "", 2, 0xF801);
            assertNotNull(encoded);
            String first = byteCut(LayerEncoding.CLIENT_PREFIX + encoded, 0, size);
            assertTrue(first.contains("\uF801"));
            assertTrue(first.endsWith("\u00a7r"));
            assertEquals(size, bytes(first));
            assertNull(LayerEncoding.encode(List.of("bottom", "\u00a7l" + top),
                    new int[]{size + 3, 20}, 256, "", 2, 0xF801));
        }
    }

    @Test
    void widerProfilesFitLongBossBarLayers() {
        List<String> layers = List.of("\ue000".repeat(35), "\ue001".repeat(25),
                "\ue002".repeat(19), "\ue003".repeat(34));
        String encoded = LayerEncoding.encodeBossBar(layers, 256, LayerEncoding.LAYERED, "", 4, -1);
        assertNotNull(encoded);
        int selected = -1;
        for (int profile = 8; profile < LayerEncoding.BOSS_PROFILES.size(); profile++) {
            if (encoded.startsWith(LayerEncoding.LAYERED + LayerEncoding.profileMark(profile))) {
                selected = profile;
                break;
            }
        }
        assertTrue(selected >= 8);
        int[] sizes = LayerEncoding.BOSS_PROFILES.get(selected);
        String sent = LayerEncoding.CLIENT_PREFIX + encoded;
        for (int block = 0; block < layers.size(); block++) {
            assertTrue(byteCut(sent, LayerEncoding.blockStart(block, sizes), sizes[block])
                    .contains(layers.get(layers.size() - 1 - block)));
        }
    }

    @Test
    void profileMarksStayOneCharacterDigits() {
        assertTrue(LayerEncoding.profileMark(10).endsWith("\u00a7a\u00a7r"));
    }

    @Test
    void surfaceLayerLimits() {
        List<String> six = List.of("abc", "def", "ghi", "jkl", "mno", "pqr");
        assertNotNull(LayerEncoding.encode(six, 768, 768, Integer.MAX_VALUE, "",
                LayerEncoding.layers(TextLayoutTable.ACTIONBAR_LAYERS)));
        assertNull(LayerEncoding.encode(six.subList(0, 5), 120, 96, Integer.MAX_VALUE, "",
                LayerEncoding.layers(TextLayoutTable.BOSS_LAYERS)));
    }
    private static final int BLOCK = LayerEncoding.BLOCK_BYTES.get(TextLayoutTable.CHEST_LAYERS);

    @Test
    void blocksSurviveGeyserAndSplitBackIntoLayers() {
        // Bottom first, as LayeredTextLayout returns them; visible characters are a multiple of three bytes.
        List<String> layers = List.of("BG@f@e020@e001@lAbc", "@r@e@lGold@r@b@011f@e021", "@cXY@lZ");
        layers = layers.stream().map(LayerEncodingTest::codes).toList();
        String encoded = LayerEncoding.encode(layers, BLOCK, Integer.MAX_VALUE);
        assertNotNull(encoded);
        String sent = geyser(LayerEncoding.CLIENT_PREFIX + encoded);
        assertEquals(LayerEncoding.CLIENT_PREFIX + encoded, sent, "Geyser's normalisation leaves every byte in place");
        for (int block = 0; block < layers.size(); block++) {
            String text = block(sent, block, BLOCK);
            String expected = layers.get(layers.size() - 1 - block).replaceFirst("^" + RESET, "");
            assertTrue(text.contains(expected), "block " + block + " carries layer " + (layers.size() - 1 - block));
            if (block < layers.size() - 1) assertEquals(BLOCK, bytes(text));
            String tail = text.substring(text.indexOf(expected) + expected.length());
            assertTrue(tail.replace(SECTION + "o", "").replace(RESET, "").isEmpty(), tail);
        }
        assertEquals("", block(sent, layers.size(), BLOCK), "no further block");
    }

    @Test
    void bossBarNamesStayWithinBedrocksCharacterLimit() {
        int block = LayerEncoding.BLOCK_BYTES.get(TextLayoutTable.BOSS_LAYERS);
        String background = codes("@e020").repeat(20);
        String encoded = LayerEncoding.encode(List.of(background, "Abc"), block, LayerEncoding.BOSS_CHARACTERS);
        assertNotNull(encoded);
        assertTrue(encoded.startsWith("Abc"), "top layer first");
        assertTrue(encoded.endsWith(background), "the widest bottom layer comes last, unfilled");
        assertNull(LayerEncoding.encode(List.of(background, "x".repeat(93)), block, LayerEncoding.BOSS_CHARACTERS),
                "the top layer does not fit its block");
        String wide = codes("@e020").repeat(30);
        assertNull(LayerEncoding.encode(List.of(wide, wide, "Abc"), block, 100), "too many characters");
    }

    @Test
    void bossNamesHaveALargerFirstBlockForTextOverBackgrounds() {
        int first = LayerEncoding.FIRST_BLOCK_BYTES.get(TextLayoutTable.BOSS_LAYERS);
        int block = LayerEncoding.BLOCK_BYTES.get(TextLayoutTable.BOSS_LAYERS);
        assertTrue(first > block);
        // CustomNameplates' default boss bar: three backgrounds, three texts over them (measured 5 October 2026).
        String text = "Time: 0:00 PM" + codes("@f81a") + "Your Location: " + codes("@7") + "Unknown world" + codes("@r")
                + " (-104,200,0)" + codes("@f81a") + "Weather: Sunny ";
        String backgrounds = codes("@f70c@f81f@f81c@f711@f801@f70f@f70d").repeat(3);
        List<String> layers = List.of(backgrounds, codes("@f803@f702@f805@f60e@f70e@f808@f700"), codes("@f804@f738@f73a"), text);
        String lead = LayerEncoding.LAYERED + LayerEncoding.HIDDEN_BAR;
        String encoded = LayerEncoding.encode(layers, first, block, LayerEncoding.BOSS_CHARACTERS, lead);
        assertNotNull(encoded, "fits Bedrock's 256 characters");
        assertNull(LayerEncoding.encode(layers, block, block, LayerEncoding.BOSS_CHARACTERS, lead), "did not fit uniform blocks");
        String sent = geyser(LayerEncoding.CLIENT_PREFIX + encoded);
        assertEquals(LayerEncoding.CLIENT_PREFIX + encoded, sent);
        byte[] all = sent.getBytes(StandardCharsets.UTF_8);
        for (int index = 0; index < layers.size(); index++) {
            int start = LayerEncoding.blockStart(index, first, block);
            int size = index == 0 ? first : block;
            String cut = new String(Arrays.copyOfRange(all, start, Math.min(all.length, start + size)), StandardCharsets.UTF_8);
            assertTrue(cut.contains(layers.get(layers.size() - 1 - index)), "block " + index);
        }
    }

    @Test
    void bossProfilesKeepTodaysEncodingWhenItFits() {
        String text = "Time: 0:00 PM" + codes("@f81a") + "Your Location: " + codes("@7") + "Unknown world" + codes("@r")
                + " (-104,200,0)" + codes("@f81a") + "Weather: Sunny ";
        String backgrounds = codes("@f70c@f81f@f81c@f711@f801@f70f@f70d").repeat(3);
        List<String> layers = List.of(backgrounds, codes("@f803@f702@f805@f60e@f70e@f808@f700"),
                codes("@f804@f738@f73a"), text);
        String original = LayerEncoding.encode(layers, 120, 96, 256, LayerEncoding.LAYERED, 4);
        assertNotNull(original);
        assertEquals(original, LayerEncoding.encodeBossBar(layers, 256, LayerEncoding.LAYERED, "", 4));
    }

    @Test
    void bossProfilesFitCustomNameplatesLayerSizes() {
        List<String> layers = List.of("\ue000".repeat(33), "\ue001".repeat(25),
                "\ue002".repeat(16), "\ue003".repeat(28));
        assertNull(LayerEncoding.encode(layers, 120, 96, 256, LayerEncoding.LAYERED, 4));
        String encoded = LayerEncoding.encodeBossBar(layers, 256, LayerEncoding.LAYERED, "", 4);
        assertNotNull(encoded);
        // Block 0 uses 84 + 3 + 6 + 12 = 105 bytes, leaving 15 of 120 for padding.
        assertTrue(encoded.startsWith(LayerEncoding.LAYERED + LayerEncoding.profileMark(1)));
        String sent = LayerEncoding.CLIENT_PREFIX + encoded;
        int[] sizes = LayerEncoding.BOSS_PROFILES.get(1);
        for (int block = 0; block < layers.size(); block++) {
            String cut = byteCut(sent, LayerEncoding.blockStart(block, sizes), sizes[block]);
            assertTrue(cut.contains(layers.get(layers.size() - 1 - block)), "block " + block);
        }
    }

    @Test
    void profileMarksShareOnePrefix() {
        for (int profile = 1; profile < 8; profile++) {
            assertTrue(LayerEncoding.profileMark(profile).startsWith(LayerEncoding.PROFILED));
            assertEquals(12, LayerEncoding.bytes(LayerEncoding.profileMark(profile)));
        }
    }

    @Test
    void profileMarksSurviveGeyser() {
        for (int profile = 1; profile < 8; profile++) {
            String name = LayerEncoding.CLIENT_PREFIX + LayerEncoding.LAYERED + LayerEncoding.profileMark(profile)
                    + LayerEncoding.HIDDEN_BAR + "x";
            assertEquals(name, geyser(name));
        }
    }

    private static String byteCut(String text, int start, int size) {
        byte[] all = text.getBytes(StandardCharsets.UTF_8);
        return new String(Arrays.copyOfRange(all, start, Math.min(all.length, start + size)), StandardCharsets.UTF_8);
    }

    @Test
    void layersThatDoNotFitTheirBlockAreRejected() {
        assertNull(LayerEncoding.encode(List.of("x", codes("@e020").repeat(300)), BLOCK, Integer.MAX_VALUE), "top block too long");
        assertEquals("abc", LayerEncoding.encode(List.of("abc"), BLOCK, Integer.MAX_VALUE), "a single (shifted) layer is sent as it is");
        assertNull(LayerEncoding.encode(List.of("c", "ab"), BLOCK, Integer.MAX_VALUE), "length not a multiple of three");
    }

    private static final String SECTION = "\u00a7";
    private static final String RESET = "\u00a7r";

    /** Test notation: '@x' is a section sign code, '@hhhh' a code point. */
    private static String codes(String notation) {
        StringBuilder out = new StringBuilder();
        for (int index = 0; index < notation.length(); index++) {
            char c = notation.charAt(index);
            if (c != '@') { out.append(c); continue; }
            String hex = notation.substring(index + 1, Math.min(notation.length(), index + 5));
            if (hex.matches("[0-9a-f]{4}") && Integer.parseInt(hex, 16) > 0xff) {
                out.appendCodePoint(Integer.parseInt(hex, 16));
                index += 4;
            } else {
                out.append(SECTION).append(notation.charAt(++index));
            }
        }
        return out.toString();
    }

    @Test
    void styledBossBarMarkersSurviveGeyserAndSelectExactlyOneColourAndOverlay() {
        String hidden = LayerEncoding.CLIENT_PREFIX + LayerEncoding.HIDDEN_BAR;
        String name = codes("@6Gold @lBoss");
        for (int colour = 0; colour < 7; colour++) {
            for (int overlay = 0; overlay < 5; overlay++) {
                String marker = LayerEncoding.styledBar(colour, overlay);
                String sent = geyser(LayerEncoding.CLIENT_PREFIX + marker + name);
                assertEquals(LayerEncoding.CLIENT_PREFIX + marker + name, sent, "Geyser leaves the marker in place");
                assertTrue(sent.startsWith(hidden), "the vanilla bar is hidden");
                for (int other = 0; other < 7; other++) {
                    String prefix = LayerEncoding.CLIENT_PREFIX + LayerEncoding.styledBarColour(other);
                    assertEquals(other == colour, block(sent, 0, bytes(prefix)).equals(prefix), colour + "/" + other);
                }
                for (int other = 0; other < 5; other++) {
                    String prefix = LayerEncoding.CLIENT_PREFIX + LayerEncoding.styledBar(colour, other);
                    assertEquals(other == overlay, block(sent, 0, bytes(prefix)).equals(prefix), overlay + "/" + other);
                }
                // The sprites look for the marker anywhere in the name.
                for (int otherColour = 0; otherColour < 7; otherColour++) {
                    assertEquals(otherColour == colour, sent.contains(LayerEncoding.styledBarColour(otherColour)));
                    for (int other = 0; other < 5; other++) {
                        assertEquals(otherColour == colour && other == overlay, sent.contains(LayerEncoding.styledBar(otherColour, other)));
                    }
                }
            }
        }
        // A hidden bar whose name starts with a colour or a reset never selects a styled colour.
        String hiddenName = geyser(hidden + codes("@6Gold"));
        for (int colour = 0; colour < 7; colour++) {
            String prefix = LayerEncoding.CLIENT_PREFIX + LayerEncoding.styledBarColour(colour);
            assertNotEquals(prefix, block(hiddenName, 0, bytes(prefix)));
            assertFalse(hiddenName.contains(LayerEncoding.styledBarColour(colour)));
            for (int id = 0; id < 16; id++) for (int layer = 0; layer < LayerEncoding.HUD_LAYERS; layer++) {
                assertFalse(LayerEncoding.hudAnchor(id, layer).contains(LayerEncoding.styledBarColour(colour)));
            }
        }
    }

    @Test
    void paddingNeverHasTwoResetsInARow() {
        for (int count = 1; count < 9; count++) {
            String padding = LayerEncoding.padding(count);
            assertEquals(3 * count, bytes(padding));
            assertTrue(padding.endsWith("\u00a7r"));
            assertFalse(padding.contains("\u00a7r\u00a7r"), padding);
        }
    }

    /** Bedrock JSON UI: '%.Ns' * text takes N UTF-8 bytes; text - prefix removes the prefix. */
    private static String block(String text, int layer, int size) {
        byte[] all = text.getBytes(StandardCharsets.UTF_8);
        int start = Math.min(all.length, layer * size);
        int end = Math.min(all.length, start + size);
        return new String(Arrays.copyOfRange(all, start, end), StandardCharsets.UTF_8);
    }

    private static int bytes(String text) {
        return text.getBytes(StandardCharsets.UTF_8).length;
    }

    /** Port of Geyser 2.11.3 MessageTranslator's post-processing of a legacy string (leading reset included). */
    private static String geyser(String legacy) {
        String colors = "0123456789abcdefghijmnpqstuv", decorations = "klo";
        StringBuilder out = new StringBuilder();
        int applied = 0;
        boolean lastReset = false;
        for (int index = 0; index < legacy.length(); index++) {
            char c = legacy.charAt(index);
            if (c != '\u00a7' || index == legacy.length() - 1) {
                out.append(c);
                lastReset = false;
                continue;
            }
            char next = legacy.charAt(++index);
            if (lastReset && next == 'r') continue;
            if (!lastReset && colors.indexOf(next) != -1 && applied != 0) out.append("\u00a7r");
            out.append('\u00a7').append(next);
            lastReset = next == 'r';
            if (next == 'r') applied = 0;
            else if (colors.indexOf(next) != -1) applied = 1 << colors.indexOf(next);
            else if (decorations.indexOf(next) != -1) applied |= 1 << (colors.length() + decorations.indexOf(next));
        }
        String result = out.toString();
        if (result.endsWith("\u00a7")) result = result.substring(0, result.length() - 1);
        if (result.endsWith("\u00a7r")) result = result.substring(0, result.length() - 2);
        return result;
    }

    @Test
    void compactKeepsWhatIsDrawnWithFewerCodes() {
        java.util.function.IntPredicate spacer = codePoint -> codePoint >= 0xF800 && codePoint < 0xF820;
        assertEquals("\u00a76Name", LayerEncoding.compact("\u00a7r\u00a76N\u00a7r\u00a76a\u00a7r\u00a76m\u00a7r\u00a76e", spacer));
        assertEquals("a\u00a76b\u00a7rc", LayerEncoding.compact("a\u00a7r\u00a76b\u00a7rc", spacer), "back to the default colour");
        assertEquals("\u00a76a \uf803b", LayerEncoding.compact("\u00a76a\u00a7r \uf803\u00a7r\u00a76b", spacer), "blanks take any colour");
        assertEquals("\u00a7c\u00a7lab\u00a7r c", LayerEncoding.compact("\u00a7c\u00a7la\u00a7r\u00a7c\u00a7lb\u00a7r c", spacer), "bold widens a blank");
        assertEquals("\u00a7c\u00a7la\u00a7r\u00a7e\u00a7lb", LayerEncoding.compact("\u00a7r\u00a7c\u00a7la\u00a7r\u00a7e\u00a7lb", spacer));
        assertEquals("\u00a76a\u00a7r\u00a7eb", LayerEncoding.compact("\u00a76a\u00a7eb", spacer), "as Geyser writes it");
        assertEquals("a\u00a7cb\u00a7rc", LayerEncoding.compact("\u00a7fa\u00a7cb\u00a7fc", spacer, 'f'), "the surface's own colour");
        assertEquals("", LayerEncoding.compact("\u00a7r\u00a76", spacer));
    }
}
