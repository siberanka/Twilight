/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.text;

import com.siberanka.twilight.text.RgbPalette;
import com.siberanka.twilight.text.TextLayout;
import com.siberanka.twilight.text.TextLayoutTable;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import net.kyori.adventure.text.format.NamedTextColor;
import net.kyori.adventure.text.format.TextColor;
import net.kyori.adventure.text.format.TextDecoration;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class RgbTextTest {
    private static final TextLayoutTable PLAIN = new TextLayoutTable(Map.of(), 0xf800, 32);
    private static final TextLayoutTable BANK = PLAIN.withRgbBank(new int[]{'A', 'B', 'a', 'b', ' '},
            new int[][]{{0xe100, 0xe101, 0xe102, 0xe103, 0xe104},
                    {0xe110, 0xe111, 0xe112, 0xe113, 0xe114}});
    private static final TextColor CYAN = TextColor.color(0x00ffff);

    /** The content the transform must produce for bank letters: pre-coloured glyphs need no colour code. */
    private static String expected(int rgb, String letters, String format) {
        var choice = RgbPalette.cached(rgb, BANK.rgbBaseCount());
        var plain = RgbPalette.cached(rgb, 0);
        StringBuilder out = new StringBuilder();
        if (choice.base() < 0) {
            out.append('\u00a7').append(plain.code()).append(format).append(letters);
            return out.toString();
        }
        letters.codePoints().forEach(cp -> out.appendCodePoint(BANK.rgbGlyph(choice.base(), cp)));
        return out.toString();
    }

    private static Component apply(Component value, TextLayoutTable table, int budget) throws Exception {
        return (Component) RgbText.apply(AdventureTextLayout.Adventure.of(value), value, table, budget);
    }

    @Test
    void noBankKeepsIdentity() throws Exception {
        Component text = Component.text("AB", CYAN);
        assertSame(text, apply(text, PLAIN, 4096));
        assertSame(text, AdventureTextLayout.layout(PLAIN, text, TextLayout.Mode.LEFT));
    }

    @Test
    void legacyKeepsIdentity() throws Exception {
        Component text = Component.text("AB", NamedTextColor.RED);
        assertSame(text, apply(text, BANK, 4096));
    }

    @Test
    void bankGlyphsAndNativeRestore() throws Exception {
        TextComponent result = (TextComponent) apply(Component.text("AB", CYAN), BANK, 4096);
        assertEquals(expected(0x00ffff, "AB", ""), result.content());
    }

    @Test
    void gradientTransformsChildrenWithoutMarkers() throws Exception {
        Component value = Component.text().append(Component.text("A", CYAN))
                .append(Component.text("B", TextColor.color(0xff0000))).build();
        Component result = apply(value, BANK, 4096);
        for (Component child : result.children()) {
            String content = ((TextComponent) child).content();
            assertTrue(content.startsWith("\u00a7"));
            assertFalse(content.contains("\u00a7r"));
            assertFalse(content.contains("\u00a7k"));
        }
    }

    @Test
    void codesOnlyNeverUsesPreColouredLetters() throws Exception {
        Component value = Component.text("AB", CYAN);
        String content = ((TextComponent) RgbText.apply(AdventureTextLayout.Adventure.of(value), value, BANK, 4096, false))
                .content();
        assertEquals("\u00a7" + RgbPalette.cached(0x00ffff, 0).code() + "AB", content);
        // Layout with codes only keeps the letters as well.
        Component laidOut = (Component) AdventureTextLayout.layout(BANK, value, TextLayout.Mode.CENTERED, null, false,
                AdventureTextLayout.RGB_BUDGET, false);
        assertFalse(text(laidOut).chars().anyMatch(c -> c >= 0xe000 && c <= 0xf8ff), text(laidOut));
    }

    private static String text(Component component) {
        StringBuilder out = new StringBuilder();
        if (component instanceof TextComponent text) out.append(text.content());
        component.children().forEach(child -> out.append(text(child)));
        return out.toString();
    }

    @Test
    void customFontKeepsIdentity() throws Exception {
        Component value = Component.text("AB", CYAN).font(Key.key("test:icons"));
        assertSame(value, apply(value, BANK, 4096));
    }

    @Test
    void existingCodesKeepIdentity() throws Exception {
        Component value = Component.text("\u00a7cAB", CYAN);
        assertSame(value, apply(value, BANK, 4096));
    }

    @Test
    void boldFollowsEveryColourCode() throws Exception {
        Component value = Component.text("AB", CYAN).decorate(TextDecoration.BOLD);
        // Bold text never uses pre-coloured letters: the closest colour code, then bold again.
        char code = RgbPalette.cached(0x00ffff, 0).code();
        assertEquals("\u00a7" + code + "\u00a7lAB", ((TextComponent) apply(value, BANK, 4096)).content());
    }

    @Test
    void missingGlyphUsesNativeColour() throws Exception {
        assertEquals("\u00a7b\u011e", ((TextComponent) apply(Component.text("\u011e", CYAN), BANK, 4096)).content());
    }

    @Test
    void childrenInheritColour() throws Exception {
        Component value = Component.text().color(CYAN).append(Component.text("AB")).build();
        Component result = apply(value, BANK, 4096);
        assertEquals(expected(0x00ffff, "AB", ""), ((TextComponent) result.children().getFirst()).content());
    }

    @Test
    void budgetKeepsWholeTree() throws Exception {
        Component value = Component.text().append(Component.text("AB", CYAN)).append(Component.text("x")).build();
        assertSame(value, apply(value, BANK, 4));
        assertSame(value, apply(value, BANK, 0));
    }

    @Test
    void centeredSpacersMatchWhite() throws Exception {
        TextLayoutTable table = new TextLayoutTable(Map.of(TextLayoutTable.DEFAULT_FONT,
                Map.of((int) 'A', new TextLayoutTable.Entry(0xf700, -1, 1, 4, 6))), 0xf800, 32)
                .withRgbBank(new int[]{'A', 'B', 'a', 'b', ' '},
                        new int[][]{{0xe100, 0xe101, 0xe102, 0xe103, 0xe104},
                                {0xe110, 0xe111, 0xe112, 0xe113, 0xe114}});
        Component hex = (Component) AdventureTextLayout.layout(table, Component.text("AB", CYAN), TextLayout.Mode.CENTERED);
        Component white = (Component) AdventureTextLayout.layout(table, Component.text("AB", NamedTextColor.WHITE), TextLayout.Mode.CENTERED);
        assertEquals(spacers(hex, table), spacers(white, table));
    }

    private static String spacers(Component component, TextLayoutTable table) {
        StringBuilder result = new StringBuilder();
        if (component instanceof TextComponent text) {
            text.content().codePoints().filter(table::isSpacer).forEach(result::appendCodePoint);
        }
        for (Component child : component.children()) result.append(spacers(child, table));
        return result.toString();
    }
}
