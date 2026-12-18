/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.text;

import com.siberanka.twilight.text.RgbPalette;
import com.siberanka.twilight.text.TextLayoutTable;

import java.util.ArrayList;
import java.util.List;

final class RgbText {
    private RgbText() {}

    static Object apply(AdventureTextLayout.Adventure adventure, Object component, TextLayoutTable table, int budget)
            throws ReflectiveOperationException {
        return apply(adventure, component, table, budget, true);
    }

    /**
     * @param glyphs whether pre-coloured letters may be used; titles and boss bars space Bedrock's own letters
     *               differently from pack glyphs, so there a word mixing both looks uneven and only colour codes
     *               are used
     */
    static Object apply(AdventureTextLayout.Adventure adventure, Object component, TextLayoutTable table, int budget,
                        boolean glyphs) throws ReflectiveOperationException {
        if (table.rgbBaseCount() == 0) return component;
        int[] remaining = {budget, 4096};
        Object result = walk(adventure, component, table, null, null, false, false, remaining, glyphs);
        return remaining[0] < 0 || remaining[1] < 0 ? component : result;
    }

    private static Object walk(AdventureTextLayout.Adventure a, Object component, TextLayoutTable table,
                               Integer inheritedColour, String inheritedFont, boolean inheritedBold,
                               boolean inheritedItalic, int[] remaining, boolean glyphs)
            throws ReflectiveOperationException {
        Object style = a.style().invoke(component);
        Object colour = a.color().invoke(style);
        Integer rgb = colour == null ? inheritedColour
                : Integer.valueOf(((Number) a.colorValue().invoke(colour)).intValue() & 0xffffff);
        String font = a.font(component, inheritedFont);
        boolean bold = a.bold(component, inheritedBold);
        String italicState = ((Enum<?>) a.decoration().invoke(style, a.italicDecoration())).name();
        boolean italic = italicState.equals("NOT_SET") ? inheritedItalic : italicState.equals("TRUE");
        Object result = component;
        if (a.isText(component)) {
            String content = a.content(component);
            if (content != null) {
                String next = content;
                boolean legacy = false;
                if (rgb != null) {
                    for (int i = 0; i < RgbPalette.LEGACY_COUNT; i++) {
                        if (rgb == RgbPalette.TINT_RGB[i]) legacy = true;
                    }
                }
                if (rgb != null && !legacy && (font == null || font.equals(TextLayoutTable.DEFAULT_FONT))
                        && content.indexOf('\u00a7') < 0 && !content.isEmpty()) {
                    int count = content.codePointCount(0, content.length());
                    remaining[1] -= count;
                    if (remaining[1] < 0) return component;
                    // Bedrock neither widens nor re-shadows pack glyphs in bold, so bold text keeps normal letters.
                    RgbPalette.Choice choice = RgbPalette.cached(rgb, bold || !glyphs ? 0 : table.rgbBaseCount());
                    RgbPalette.Choice nativeChoice = RgbPalette.cached(rgb, 0);
                    StringBuilder out = new StringBuilder();
                    char last = 0;
                    for (int offset = 0; offset < content.length();) {
                        int cp = content.codePointAt(offset);
                        offset += Character.charCount(cp);
                        int glyph = choice.base() < 0 ? -1 : table.rgbGlyph(choice.base(), cp);
                        // Bedrock draws pack glyphs in their own colours: a pre-coloured letter needs no code.
                        char needed = glyph >= 0 || cp == ' ' || cp >= 0xe000 && cp <= 0xf8ff ? 0
                                : nativeChoice.code();
                        if (needed != 0 && needed != last) {
                            code(out, needed, bold, italic);
                            last = needed;
                        }
                        out.appendCodePoint(glyph >= 0 ? glyph : cp);
                    }
                    if (last != 0 && last != nativeChoice.code()) code(out, nativeChoice.code(), bold, italic);
                    next = out.toString();
                    if (!next.equals(content)) result = a.withContent(component, next);
                }
                remaining[0] -= next.length();
                if (remaining[0] < 0) return component;
            }
        }
        List<?> children = a.children(component);
        List<Object> changed = null;
        for (int i = 0; i < children.size(); i++) {
            Object child = children.get(i);
            Object next = walk(a, child, table, rgb, font, bold, italic, remaining, glyphs);
            if (remaining[0] < 0 || remaining[1] < 0) return component;
            if (next != child && changed == null) changed = new ArrayList<>(children);
            if (changed != null) changed.set(i, next);
        }
        return changed == null ? result : a.withChildren(result, changed);
    }

    private static void code(StringBuilder out, char code, boolean bold, boolean italic) {
        out.append('\u00a7').append(code);
        if (bold) out.append("\u00a7l");
        if (italic) out.append("\u00a7o");
    }
}
