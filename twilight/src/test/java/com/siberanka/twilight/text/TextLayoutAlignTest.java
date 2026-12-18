/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.text;

import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

class TextLayoutAlignTest {
    private static final TextLayoutTable TABLE = new TextLayoutTable(Map.of(
            TextLayoutTable.DEFAULT_FONT, Map.of(0xE010, new TextLayoutTable.Entry(0xE010, 0xF010, 0, 8, 9))),
            0xF800, 32);
    private static final String GLYPH = "\uE010";

    private static TextLayout.Result layout(String text, TextLayout.Align align, boolean bold) {
        return TextLayout.layout(TABLE, List.of(new TextLayout.Segment(text, null, bold)), TextLayout.Mode.CENTERED, align);
    }

    /** Leading minus trailing spacer units of every line. */
    private static int[] balance(TextLayout.Result result) {
        String[] lines = (result.texts().getFirst() + result.suffix()).split("\n", -1);
        int[] balance = new int[lines.length];
        for (int line = 0; line < lines.length; line++) {
            int[] points = lines[line].codePoints().toArray();
            int start = 0, end = points.length;
            while (start < end && TABLE.isSpacer(points[start])) balance[line] += units(points[start++]);
            while (end > start && TABLE.isSpacer(points[end - 1])) balance[line] -= units(points[--end]);
        }
        return balance;
    }

    private static int units(int spacer) {
        return spacer - TABLE.spacer(TABLE.minimumSpacer()) + TABLE.minimumSpacer();
    }

    @Test
    void leftAndRightPadTheShorterLineByTheGap() {
        String text = GLYPH + GLYPH + "\n" + GLYPH;
        int[] centre = balance(layout(text, TextLayout.Align.CENTER, false));
        int[] left = balance(layout(text, TextLayout.Align.LEFT, false));
        int[] right = balance(layout(text, TextLayout.Align.RIGHT, false));
        assertEquals(centre[0], left[0]);
        assertEquals(centre[0], right[0]);
        assertEquals(centre[1] - 9, left[1]);
        assertEquals(centre[1] + 9, right[1]);
    }

    @Test
    void centreSingleLinesAndUnknownWidthsAreUnchanged() {
        String text = GLYPH + GLYPH + "\n" + GLYPH;
        var plain = TextLayout.layout(TABLE, List.of(new TextLayout.Segment(text, null)), TextLayout.Mode.CENTERED);
        assertEquals(plain, layout(text, TextLayout.Align.CENTER, false));
        assertEquals(layout(GLYPH, TextLayout.Align.CENTER, false), layout(GLYPH, TextLayout.Align.LEFT, false));
        assertEquals(layout(text, TextLayout.Align.CENTER, true), layout(text, TextLayout.Align.RIGHT, true));
        assertEquals(layout(text + "\n" + GLYPH + GLYPH, TextLayout.Align.CENTER, false).texts().size(), 1);
    }
}
