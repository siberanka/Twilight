/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.datapack;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.Set;
import org.junit.jupiter.api.Test;

class ItemStackParserTest {
    @Test
    void plainIds() {
        var stack = ItemStackParser.parse("diamond_sword", 0);
        assertEquals("minecraft:diamond_sword", stack.id());
        assertEquals(Map.of(), stack.components());
        assertEquals(Set.of(), stack.removedComponents());
        assertNull(stack.legacyTag());
        assertEquals(13, stack.end());
        assertEquals("mymod:tools/hammer", ItemStackParser.parse("mymod:tools/hammer", 0).id());
        error("Diamond_Sword", 0);
    }

    @Test
    void modernComponents() {
        String text = "diamond_sword[custom_model_data=5,!food,minecraft:item_model=\"demo:blade\"]";
        var stack = ItemStackParser.parse(text, 0);
        assertEquals(List.of("minecraft:custom_model_data", "minecraft:item_model"), List.copyOf(stack.components().keySet()));
        assertEquals(new Nbt.IntTag(5), stack.components().get("minecraft:custom_model_data"));
        assertEquals(new Nbt.StringTag("demo:blade"), stack.components().get("minecraft:item_model"));
        assertEquals(Set.of("minecraft:food"), stack.removedComponents());
        assertEquals(text.length(), stack.end());
        assertThrows(UnsupportedOperationException.class, () -> stack.components().clear());
        assertThrows(UnsupportedOperationException.class, () -> stack.removedComponents().clear());
    }

    @Test
    void componentWhitespace() {
        var stack = ItemStackParser.parse("stone[ custom_name = '{\"text\":\"A\"}' , !lore ]", 0);
        assertEquals(new Nbt.StringTag("{\"text\":\"A\"}"), stack.components().get("minecraft:custom_name"));
        assertEquals(Set.of("minecraft:lore"), stack.removedComponents());
    }

    @Test
    void modernCustomModelDataCompound() {
        var stack = ItemStackParser.parse("paper[custom_model_data={floats:[1.5f],flags:[1b],strings:[\"a\"],colors:[I;16711680]}]", 0);
        var expected = new Nbt.CompoundTag(Map.of(
                "floats", new Nbt.ListTag(List.of(new Nbt.FloatTag(1.5f))),
                "flags", new Nbt.ListTag(List.of(new Nbt.ByteTag((byte) 1))),
                "strings", new Nbt.ListTag(List.of(new Nbt.StringTag("a"))),
                "colors", new Nbt.IntArrayTag(new int[] {16711680})));
        assertEquals(expected, stack.components().get("minecraft:custom_model_data"));
    }

    @Test
    void legacyTag() {
        var stack = ItemStackParser.parse("minecraft:carrot_on_a_stick{CustomModelData:12,display:{Name:'{\"text\":\"X\"}'}}", 0);
        assertTrue(stack.components().isEmpty());
        assertEquals(new Nbt.CompoundTag(Map.of("CustomModelData", new Nbt.IntTag(12),
                "display", new Nbt.CompoundTag(Map.of("Name", new Nbt.StringTag("{\"text\":\"X\"}"))))), stack.legacyTag());
    }

    @Test
    void bothForms() {
        var stack = ItemStackParser.parse("stick[item_model=\"a:b\"]{x:1}", 0);
        assertEquals(new Nbt.StringTag("a:b"), stack.components().get("minecraft:item_model"));
        assertEquals(new Nbt.CompoundTag(Map.of("x", new Nbt.IntTag(1))), stack.legacyTag());
    }

    @Test
    void stopsAtTrailingText() {
        assertEquals(21, ItemStackParser.parse("give @s diamond_sword 3", 8).end());
    }

    @Test
    void errors() {
        error("stick[custom_model_data=1,custom_model_data=2]", 26);
        error("stick[!food,food=1]", 12);
        error("stick[", 6);
        error("stick[a=]", 8);
        error("stick{1}", 7);
    }

    @Test
    void componentLimit() {
        StringBuilder text = new StringBuilder("stick[");
        for (int i = 0; i < 256; i++) {
            if (i > 0) {
                text.append(',');
            }
            text.append('k').append(i).append("=1");
        }
        assertEquals(256, ItemStackParser.parse(text + "]", 0).components().size());
        text.append(",k256=1]");
        assertThrows(SnbtException.class, () -> ItemStackParser.parse(text.toString(), 0));
    }

    @Test
    void randomInputNeverEscapes() {
        Random random = new Random(1942);
        String alphabet = "abc:_/[]{}!=,\"'0123456789 .";
        for (int i = 0; i < 2000; i++) {
            StringBuilder text = new StringBuilder();
            int length = random.nextInt(80);
            for (int j = 0; j < length; j++) {
                text.append(alphabet.charAt(random.nextInt(alphabet.length())));
            }
            try {
                ItemStackParser.parse(text.toString(), 0);
            } catch (SnbtException expected) {
                assertTrue(expected.position() >= 0);
            }
        }
    }

    private static void error(String text, int position) {
        assertEquals(position, assertThrows(SnbtException.class, () -> ItemStackParser.parse(text, 0)).position());
    }
}
