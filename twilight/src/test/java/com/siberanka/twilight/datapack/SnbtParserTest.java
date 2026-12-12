/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.datapack;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import java.util.List;
import java.util.Map;
import java.util.Random;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class SnbtParserTest {
    @Test
    void numberSuffixes() {
        assertEquals(new Nbt.ByteTag((byte) 1), SnbtParser.parse("1b"));
        assertEquals(new Nbt.ByteTag((byte) 1), SnbtParser.parse("1B"));
        assertEquals(new Nbt.ShortTag((short) 2), SnbtParser.parse("2s"));
        assertEquals(new Nbt.ShortTag((short) 2), SnbtParser.parse("2S"));
        assertEquals(new Nbt.IntTag(3), SnbtParser.parse("3"));
        assertEquals(new Nbt.IntTag(3), SnbtParser.parse("3i"));
        assertEquals(new Nbt.IntTag(3), SnbtParser.parse("3I"));
        assertEquals(new Nbt.LongTag(4), SnbtParser.parse("4L"));
        assertEquals(new Nbt.LongTag(4), SnbtParser.parse("4l"));
        assertEquals(new Nbt.FloatTag(5.0f), SnbtParser.parse("5.0f"));
        assertEquals(new Nbt.FloatTag(5.0f), SnbtParser.parse("5.0F"));
        assertEquals(new Nbt.DoubleTag(6.5), SnbtParser.parse("6.5"));
        assertEquals(new Nbt.DoubleTag(7.0), SnbtParser.parse("7d"));
        assertEquals(new Nbt.DoubleTag(7.0), SnbtParser.parse("7D"));
        assertEquals(new Nbt.DoubleTag(1000.0), SnbtParser.parse("1e3"));
        assertEquals(new Nbt.DoubleTag(0.5), SnbtParser.parse(".5"));
        assertEquals(new Nbt.IntTag(1000), SnbtParser.parse("1_000"));
        assertThrows(SnbtException.class, () -> SnbtParser.parse("1_"));
    }

    @Test
    void unsignedBytes() {
        assertEquals(new Nbt.ByteTag((byte) -1), SnbtParser.parse("255ub"));
        assertThrows(SnbtException.class, () -> SnbtParser.parse("-129b"));
        assertThrows(SnbtException.class, () -> SnbtParser.parse("128b"));
        assertThrows(SnbtException.class, () -> SnbtParser.parse("256ub"));
    }

    @Test
    void hexAndBinary() {
        assertEquals(new Nbt.IntTag(-16), SnbtParser.parse("-0x10"));
        assertEquals(new Nbt.IntTag(5), SnbtParser.parse("0b101"));
        assertEquals(new Nbt.IntTag(27), SnbtParser.parse("0x1b"));
        assertEquals(new Nbt.ShortTag((short) 31), SnbtParser.parse("0x1Fs"));
        assertEquals(new Nbt.ByteTag((byte) -1), SnbtParser.parse("0xFFub"));
        assertEquals(new Nbt.LongTag(27), SnbtParser.parse("0x1bL"));
        assertEquals(new Nbt.ByteTag((byte) 127), SnbtParser.parse("0x7Fsb"));
    }

    @Test
    void booleansAndOperations() {
        assertEquals(new Nbt.ByteTag((byte) 1), SnbtParser.parse("true"));
        assertEquals(new Nbt.ByteTag((byte) 0), SnbtParser.parse("false"));
        assertEquals(new Nbt.ByteTag((byte) 0), SnbtParser.parse("bool(0)"));
        assertEquals(new Nbt.ByteTag((byte) 1), SnbtParser.parse("bool(2b)"));
        assertEquals(new Nbt.IntArrayTag(new int[] {0xf81d4fae, 0x7dec11d0, 0xa76500a0, 0xc91e6bf6}),
                SnbtParser.parse("uuid(\"f81d4fae-7dec-11d0-a765-00a0c91e6bf6\")"));
    }

    @Test
    void escapes() {
        assertEquals(new Nbt.StringTag("\\\"'\n\t\b\f\r ABC☃😀"),
                SnbtParser.parse("\"\\\\\\\"\\'\\n\\t\\b\\f\\r\\s\\x41\\u0042\\U00000043\\N{SNOWMAN}\\U0001F600\""));
        assertEquals(new Nbt.StringTag("a\"b"), SnbtParser.parse("'a\"b'"));
        assertEquals(new Nbt.StringTag("a'b"), SnbtParser.parse("\"a'b\""));
        assertThrows(SnbtException.class, () -> SnbtParser.parse("\"\\q\""));
        assertThrows(SnbtException.class, () -> SnbtParser.parse("\"unclosed"));
        assertThrows(SnbtException.class, () -> SnbtParser.parse("\"\\N{NOT A CHARACTER NAME}\""));
    }

    @Test
    void nestedValuesAndMixedLists() {
        Nbt expected = new Nbt.CompoundTag(Map.of(
                "outer", new Nbt.ListTag(List.of(
                        new Nbt.IntTag(1),
                        new Nbt.StringTag("two"),
                        new Nbt.CompoundTag(Map.of("inner", new Nbt.ByteTag((byte) 1)))))));
        assertEquals(expected, SnbtParser.parseCompound("{outer:[1,'two',{inner:true,},],}"));
        assertEquals(new Nbt.ListTag(List.of()), SnbtParser.parse("[]"));
    }

    @Test
    void typedArrays() {
        assertEquals(new Nbt.ByteArrayTag(new byte[] {1, 1, 2}), SnbtParser.parse("[B; true, 1b, 2,]"));
        assertEquals(new Nbt.IntArrayTag(new int[] {1, -2, 3}), SnbtParser.parse("[I; 1, -2, 3i,]"));
        assertEquals(new Nbt.LongArrayTag(new long[] {1L, 2L, 3000000000L}),
                SnbtParser.parse("[L; 1, 2L, 3000000000,]"));
        assertThrows(SnbtException.class, () -> SnbtParser.parse("[I; 1b]"));
    }

    @Test
    void duplicateKeysKeepFirstPosition() {
        Nbt.CompoundTag compound = (Nbt.CompoundTag) SnbtParser.parse("{a:1,b:2,a:3}");
        assertEquals(List.of("a", "b"), List.copyOf(compound.values().keySet()));
        assertEquals(new Nbt.IntTag(3), compound.values().get("a"));
        assertEquals(new Nbt.IntTag(2), compound.values().get("b"));
    }

    @Test
    void depthLimit() {
        String atLimit = "[".repeat(512) + "0" + "]".repeat(512);
        String overLimit = "[".repeat(513) + "0" + "]".repeat(513);
        assertTrue(SnbtParser.parse(atLimit) instanceof Nbt.ListTag);
        assertThrows(SnbtException.class, () -> SnbtParser.parse(overLimit));
    }

    @Test
    void deeplyNestedBoolIsRejected() {
        String input = "{x:" + "bool(".repeat(100_000) + "1" + ")".repeat(100_000) + "}";
        assertThrows(SnbtException.class, () -> SnbtParser.parse(input));
    }

    @Test
    void oversizedIntegerAndLeadingZeros() {
        SnbtException error = assertThrows(SnbtException.class, () -> SnbtParser.parse("9".repeat(1_000_000)));
        assertEquals("number out of range at 0", error.getMessage());
        assertEquals(new Nbt.IntTag(42), SnbtParser.parse("00000000000000000000042"));
    }

    @Test
    void prefixParsing() {
        SnbtParser.ParseResult result = SnbtParser.parsePrefix("{a:1} rest", 0);
        assertEquals(new Nbt.CompoundTag(Map.of("a", new Nbt.IntTag(1))), result.value());
        assertEquals(5, result.end());
    }

    @Test
    void errorPositions() {
        SnbtException error = assertThrows(SnbtException.class, () -> SnbtParser.parse("{a 1}"));
        assertEquals(3, error.position());
    }

    @Test
    void jsonConversion() {
        JsonObject expected = new JsonObject();
        expected.addProperty("name", "stone");
        expected.addProperty("count", 3);
        JsonArray numbers = new JsonArray();
        numbers.add(1);
        numbers.add(2);
        expected.add("values", numbers);
        Nbt compound = new Nbt.CompoundTag(Map.of(
                "name", new Nbt.StringTag("stone"),
                "count", new Nbt.IntTag(3),
                "values", new Nbt.ListTag(List.of(new Nbt.IntTag(1), new Nbt.IntTag(2)))));
        assertEquals(expected, compound.toJson());
    }

    @Test
    void randomInputNeverEscapes() {
        Random random = new Random(0x5eedL);
        String alphabet = "{}[]:;,\"'\\ abc019.-_xbBsSlLfFdD";
        for (int sample = 0; sample < 2000; sample++) {
            int length = random.nextInt(65);
            StringBuilder input = new StringBuilder(length);
            for (int index = 0; index < length; index++) {
                input.append(alphabet.charAt(random.nextInt(alphabet.length())));
            }
            try {
                SnbtParser.parse(input.toString());
            } catch (SnbtException expected) {
                // Invalid inputs are expected to report a syntax error.
            }
        }
    }
}
