/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.datapack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

import java.util.List;
import org.junit.jupiter.api.Test;

class SnbtWriterTest {
    @Test
    void scalars() {
        assertEquals("1b", SnbtWriter.write(new Nbt.ByteTag((byte) 1)));
        assertEquals("1s", SnbtWriter.write(new Nbt.ShortTag((short) 1)));
        assertEquals("1", SnbtWriter.write(new Nbt.IntTag(1)));
        assertEquals("7L", SnbtWriter.write(new Nbt.LongTag(7)));
        assertEquals("1.5f", SnbtWriter.write(new Nbt.FloatTag(1.5f)));
        assertEquals("2.0d", SnbtWriter.write(new Nbt.DoubleTag(2.0)));
        assertThrows(IllegalArgumentException.class, () -> SnbtWriter.write(new Nbt.FloatTag(Float.NaN)));
        assertThrows(IllegalArgumentException.class, () -> SnbtWriter.write(new Nbt.DoubleTag(Double.POSITIVE_INFINITY)));
    }

    @Test
    void strings() {
        assertEquals("'a\"b'", SnbtWriter.write(new Nbt.StringTag("a\"b")));
        assertEquals("\"a'b\"", SnbtWriter.write(new Nbt.StringTag("a'b")));
        assertEquals("\"a\\\"b'c\"", SnbtWriter.write(new Nbt.StringTag("a\"b'c")));
        assertEquals("\"back\\\\slash\"", SnbtWriter.write(new Nbt.StringTag("back\\slash")));
    }

    @Test
    void compoundAndKeys() {
        String text = "{a:1,\"b c\":2b,\"\":[I;1,2]}";
        assertEquals("{a:1,\"b c\":2b,\"\":[I;1,2]}", SnbtWriter.write(SnbtParser.parse(text)));
    }

    @Test
    void roundTrip() {
        for (String text : List.of("1b", "2s", "3", "7L", "1.5f", "2.0d", "\"hello\"",
                "[B;1b,2b]", "[I;1,2]", "{a:[L;1L,2L],b:[1,2]}")) {
            Nbt value = SnbtParser.parse(text);
            assertEquals(value, SnbtParser.parse(SnbtWriter.write(value)));
        }
        assertEquals("[B;]", SnbtWriter.write(new Nbt.ByteArrayTag(new byte[0])));
        assertEquals("[I;]", SnbtWriter.write(new Nbt.IntArrayTag(new int[0])));
        assertEquals("[L;]", SnbtWriter.write(new Nbt.LongArrayTag(new long[0])));
        assertEquals("[]", SnbtWriter.write(new Nbt.ListTag(List.of())));
    }

    @Test
    void exponentsRoundTrip() {
        assertEquals("1.0E-5d", SnbtWriter.write(new Nbt.DoubleTag(1.0E-5)));
        assertEquals("1.0E10f", SnbtWriter.write(new Nbt.FloatTag(1.0E10f)));
        assertEquals(new Nbt.DoubleTag(1.0E-5), SnbtParser.parse(SnbtWriter.write(new Nbt.DoubleTag(1.0E-5))));
        assertEquals(new Nbt.FloatTag(1.0E10f), SnbtParser.parse(SnbtWriter.write(new Nbt.FloatTag(1.0E10f))));
    }

    @Test
    void depthLimit() {
        Nbt value = new Nbt.IntTag(1);
        for (int i = 0; i < 513; i++) {
            value = new Nbt.ListTag(List.of(value));
        }
        Nbt nested = value;
        assertThrows(IllegalArgumentException.class, () -> SnbtWriter.write(nested));
    }
}
