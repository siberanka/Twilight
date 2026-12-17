/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.text;

import org.junit.jupiter.api.Test;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.title.ClientboundSetActionBarTextPacket;

import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

/** Magic-style action bar glyphs at their Java positions. */
class MagicHotbarLayoutTest {
    private static final String FONT = "minecraft:magic";
    private static final int SPACER_FIRST = 0xF000;
    private static final TextLayoutTable TABLE = table();
    private static final String ONE = "\uE770\uF80B\uF808\uF804\uE741\uF809\uF807"
            + "\uE742\uF809\uF807\uF823\uE900\uF823\uF801\uF82A\uF829\uF825";
    private static final String TWO = "\uE770\uF80B\uF809\uF807\uE741\uF809\uF807"
            + "\uE742\uF809\uF807\uF823\uE900\uF823\uF801"
            + "\uE741\uF809\uF807\uF823\uE901\uF823\uF801\uF82A\uF828\uF822";
    private static final String COOLDOWN = "\uE770\uF80B\uF808\uF804\uE741\uF809\uF807"
            + "\uE742\uF809\uF807\uF823\uE900\uF809\uF801\uE710"
            + "\uF823\uF801\uF82A\uF829\uF825";

    private static TextLayoutTable table() {
        Map<Integer, TextLayoutTable.Entry> glyphs = new HashMap<>();
        glyphs.put(0xF801, TextLayoutTable.Entry.advanceOnly(-1));
        glyphs.put(0xF803, TextLayoutTable.Entry.advanceOnly(-3));
        glyphs.put(0xF804, TextLayoutTable.Entry.advanceOnly(-4));
        glyphs.put(0xF807, TextLayoutTable.Entry.advanceOnly(-7));
        glyphs.put(0xF808, TextLayoutTable.Entry.advanceOnly(-8));
        glyphs.put(0xF809, TextLayoutTable.Entry.advanceOnly(-16));
        glyphs.put(0xF80B, TextLayoutTable.Entry.advanceOnly(-64));
        glyphs.put(0xF821, TextLayoutTable.Entry.advanceOnly(1));
        glyphs.put(0xF822, TextLayoutTable.Entry.advanceOnly(2));
        glyphs.put(0xF823, TextLayoutTable.Entry.advanceOnly(3));
        glyphs.put(0xF825, TextLayoutTable.Entry.advanceOnly(5));
        glyphs.put(0xF828, TextLayoutTable.Entry.advanceOnly(8));
        glyphs.put(0xF829, TextLayoutTable.Entry.advanceOnly(16));
        glyphs.put(0xF82A, TextLayoutTable.Entry.advanceOnly(32));
        glyphs.put(0xE770, new TextLayoutTable.Entry(0xE770, 0xD770, 0, 128, 129));
        glyphs.put(0xE741, new TextLayoutTable.Entry(0xE741, 0xD741, 0, 22, 23));
        glyphs.put(0xE742, new TextLayoutTable.Entry(0xE742, 0xD742, 0, 22, 23));
        glyphs.put(0xE900, new TextLayoutTable.Entry(0xE900, 0xD900, 0, 16, 17));
        glyphs.put(0xE901, new TextLayoutTable.Entry(0xE901, 0xD901, 0, 16, 17));
        for (int index = 2; index < 9; index++) {
            glyphs.put(0xE900 + index, new TextLayoutTable.Entry(0xE900 + index, 0xD900 + index, 0, 16, 17));
        }
        glyphs.put(0xE710, new TextLayoutTable.Entry(0xE710, 0xD710, 0, 16, 17));
        return new TextLayoutTable(Map.of(FONT, glyphs), SPACER_FIRST, 32)
                .withLayers(java.util.Set.of(TextLayoutTable.ACTIONBAR_LAYERS));
    }

    @Test
    void oneSpellAndMana() {
        check("one spell and mana", ONE, -11, -8);
    }

    @Test
    void twoSpellsAndMana() {
        check("two spells and mana", TWO, -22, -19);
    }

    @Test
    void oneSpellManaAndCooldown() {
        check("one spell, mana and cooldown", COOLDOWN, -11, -8);
    }

    @Test
    void spellCountsWithAndWithoutCooldown() {
        // The line has total advance 129, so its origin is -64; slots are 22 units apart.
        int[][] slots = {{-11}, {-22, 0}, {-33, -11, 11},
                {-99, -77, -55, -33, -11, 11, 33, 55, 77}};
        for (int[] expected : slots) {
            for (boolean cooldown : new boolean[]{false, true}) {
                String name = expected.length + " spells, cooldown " + cooldown;
                LayeredTextLayout.Result result = LayeredTextLayout.layout(TABLE,
                        List.of(new TextLayout.Segment(hotbar(expected.length, cooldown), FONT)),
                        TextLayout.Mode.CENTERED, 2, true, TABLE.layerCount(TextLayoutTable.ACTIONBAR_LAYERS));
                assertNotNull(result, name + ": layered result");
                assertTrue(result.count() <= TABLE.layerCount(TextLayoutTable.ACTIONBAR_LAYERS), name + ": layer limit");
                assertPosition(-64, positions(result, 0xE770).getFirst(), name + ": bar");
                List<Double> frames = positions(result, 0xE741);
                assertEquals(expected.length, frames.size(), name + ": frame count");
                frames.sort(Double::compareTo);
                for (int index = 0; index < expected.length; index++) {
                    double frame = frames.get(index);
                    assertPosition(expected[index], frame, name + ": frame " + index);
                    double icon = position(result, 0xE900 + index, name);
                    assertPosition(expected[index] + 3, icon, name + ": icon " + index);
                    assertTrue(Math.abs(icon - frame - 3) <= 1, name + ": icon relative to frame " + index);
                }
                assertPosition(expected[0], position(result, 0xE742, name), name + ": overlay");
                if (cooldown) {
                    assertPosition(expected[0] + 3, position(result, 0xE710, name), name + ": cooldown");
                    assertTrue(layerOf(result, 0xE710) > layerOf(result, 0xE900), name + ": cooldown above icon");
                }
                for (int index = 0; index < expected.length; index++) {
                    assertTrue(layerOf(result, 0xE900 + index) > layerOfFrame(result, frames.get(index)),
                            name + ": icon above frame " + index);
                }
            }
        }
    }

    @Test
    void exactBackgroundAndIconPositionsStayUnchanged() {
        // Existing background-and-icon case: total advance 15, centered origin -7.
        TextLayoutTable table = new TextLayoutTable(Map.of(TextLayoutTable.DEFAULT_FONT, Map.of(
                0xE001, TextLayoutTable.Entry.advanceOnly(-41),
                0xE020, new TextLayoutTable.Entry(0xE020, 0xF020, 0, 40, 41),
                0xE021, new TextLayoutTable.Entry(0xE021, 0xF021, 1, 9, 11))), SPACER_FIRST, 32);
        LayeredTextLayout.Result result = LayeredTextLayout.layout(table,
                List.of(new TextLayout.Segment("\uE020\uE001 \uE021", null)), TextLayout.Mode.CENTERED);
        assertNotNull(result);
        assertEquals(2, result.count());
        assertEquals(-7, position(result, 0xE020, "exact background", table));
        assertEquals(-2, position(result, 0xE021, "exact icon", table));
    }

    private static String hotbar(int count, boolean cooldown) {
        StringBuilder line = new StringBuilder("\uE770");
        line.append("\uF801".repeat(65 + 11 * count));
        for (int index = 0; index < count; index++) {
            line.append("\uE741\uF809\uF807");
            if (index == 0) line.append("\uE742\uF809\uF807");
            line.append('\uF823').appendCodePoint(0xE900 + index);
            if (index == 0 && cooldown) line.append("\uF809\uF801\uE710");
            line.append("\uF823\uF801");
        }
        int remaining = 65 - 11 * count;
        line.append((remaining >= 0 ? "\uF821" : "\uF801").repeat(Math.abs(remaining)));
        return line.toString();
    }

    @Test
    void actionBarPacketUsesLayers() throws Exception {
        Class<?> surfaces = Class.forName("com.siberanka.twilight.integration.text.TextSurfaces");
        Class<?> optionsType = Class.forName("com.siberanka.twilight.integration.text.TextSurfaces$Options");
        Constructor<?> constructor = optionsType.getDeclaredConstructor(Function.class, boolean.class,
                Function.class, int.class, boolean.class, int.class);
        constructor.setAccessible(true);
        AtomicInteger calls = new AtomicInteger();
        Function<List<Object>, Object> layers = values -> {
            calls.incrementAndGet();
            return Component.text("layered");
        };
        Object options = constructor.newInstance(null, false, layers, 2, true, TABLE.layerCount(TextLayoutTable.ACTIONBAR_LAYERS));
        Method rewrite = surfaces.getDeclaredMethod("rewrite", Object.class, TextLayoutTable.class,
                optionsType, TextLayout.Mode.class, String[].class);
        rewrite.setAccessible(true);
        Component message = Component.text(ONE).font(Key.key(FONT));
        ClientboundSetActionBarTextPacket packet = new ClientboundSetActionBarTextPacket(message);
        ClientboundSetActionBarTextPacket rewritten = (ClientboundSetActionBarTextPacket) rewrite.invoke(null,
                packet, TABLE, options, TextLayout.Mode.CENTERED, new String[]{"Text"});
        assertEquals(1, calls.get(), "one spell packet: layer encoder called");
        assertEquals(Component.text("layered"), rewritten.getText(), "one spell packet: encoded output");
    }

    private static void check(String name, String text, int slotX, int iconX) {
        LayeredTextLayout.Result result = LayeredTextLayout.layout(TABLE,
                List.of(new TextLayout.Segment(text, FONT)), TextLayout.Mode.CENTERED, 2, true,
                TABLE.layerCount(TextLayoutTable.ACTIONBAR_LAYERS));
        assertNotNull(result, name + ": layered result");
        assertTrue(result.count() <= TABLE.layerCount(TextLayoutTable.ACTIONBAR_LAYERS), name + ": layer limit");
        List<Double> slots = positions(result, 0xE741);
        slots.sort(Double::compareTo);
        double actualSlot = slots.getFirst();
        double actualIcon = position(result, 0xE900, name);
        assertPosition(slotX, actualSlot, name + ": slot x");
        assertPosition(iconX, actualIcon, name + ": icon x");
        assertTrue(Math.abs(actualIcon - actualSlot - 3) <= 1, name + ": icon relative to slot");
    }

    private static void assertPosition(double expected, double actual, String message) {
        assertTrue(actual == expected || actual == expected + 1, message + ": " + actual);
    }

    private static int layerOf(LayeredTextLayout.Result result, int code) {
        for (int index = 0; index < result.layers().size(); index++) {
            for (LayeredTextLayout.Run run : result.layers().get(index)) {
                if (run.text().codePoints().anyMatch(cp -> cp == code || cp == code - 0x1000)) return index;
            }
        }
        return -1;
    }

    private static int layerOfFrame(LayeredTextLayout.Result result, double frame) {
        for (int index = 0; index < result.layers().size(); index++) {
            LayeredTextLayout.Result one = new LayeredTextLayout.Result(List.of(result.layers().get(index)), List.of(0), List.of(false));
            if (positions(one, 0xE741).contains(frame)) return index;
        }
        return -1;
    }

    private static double position(LayeredTextLayout.Result result, int target, String name) {
        return position(result, target, name, TABLE);
    }

    private static double position(LayeredTextLayout.Result result, int target, String name, TextLayoutTable table) {
        List<Double> found = positions(result, target, table);
        assertEquals(1, found.size(), name + ": glyph count " + Integer.toHexString(target));
        return found.getFirst();
    }

    private static List<Double> positions(LayeredTextLayout.Result result, int target) {
        return positions(result, target, TABLE);
    }

    private static List<Double> positions(LayeredTextLayout.Result result, int target, TextLayoutTable table) {
        List<Double> positions = new ArrayList<>();
        for (List<LayeredTextLayout.Run> layer : result.layers()) {
            double pen = 0;
            List<Double> found = new ArrayList<>();
            for (LayeredTextLayout.Run run : layer) {
                for (int cp : run.text().codePoints().toArray()) {
                    if (table.isSpacer(cp)) {
                        pen += cp - SPACER_FIRST + table.minimumSpacer();
                    } else if (cp == ' ') {
                        pen += 4;
                    } else {
                        TextLayoutTable.Entry entry = table.fonts().values().stream().flatMap(entries -> entries.values().stream())
                                .filter(value -> value.visible() && (value.bedrock() == cp || value.wide() == cp))
                                .findFirst().orElseThrow();
                        if (entry.bedrock() == target) found.add(pen + 1);
                        pen += entry.width() + 1 + (entry.wide() == cp ? 1 : 0);
                    }
                }
            }
            for (double value : found) positions.add(value - pen / 2);
        }
        return positions;
    }
}
