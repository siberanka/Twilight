/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.text;

import com.google.gson.JsonParser;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.format.TextColor;
import org.junit.jupiter.api.Test;

import java.io.InputStreamReader;
import java.io.Reader;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.function.Function;

import static org.junit.jupiter.api.Assertions.*;

/** Checks the positions of overlapping glyphs in a composed action bar. */
class ComposedActionBarLayoutTest {
    @Test
    void composedLineUsesEightLayersAndPreservesPositions() throws Exception {
        TextLayoutTable table;
        try (Reader reader = new InputStreamReader(Objects.requireNonNull(
                getClass().getResourceAsStream("/text/composed-actionbar-table.json")), StandardCharsets.UTF_8)) {
            table = TextLayoutTable.fromJson(JsonParser.parseReader(reader).getAsJsonObject());
        }
        Component fifth = shadowless(Component.text("\uB00B\uF800\uB00F\uF800\uB00E\uF800\uB00C\uF806")
                .font(Key.key("nameplates:default")).color(TextColor.color(0xF0F0F0)));
        Component eighth = shadowless(Component.text("\uF832").font(Key.key("nameplates:default"))
                .color(TextColor.color(0xF0F0F0)));
        Component input = Component.score("nameplates", "actionbar")
                .append(Component.text("\uF842\uF83A\uB04B").font(Key.key("nameplates:default")))
                .append(Component.text(" ").font(Key.key("minecraft:default")))
                .append(Component.text("%vault_eco_balance%").font(Key.key("nameplates:shift_2")))
                .append(Component.text("\uF814\uF812\uF802\uF843\uF83F\uF834").font(Key.key("nameplates:default")))
                .append(fifth)
                .append(Component.text("\uE770\uF80B\uF808\uF804").font(Key.key("minecraft:magic"))
                        .color(TextColor.color(0xE0D91E)))
                .append(Component.text("\uE741\uF809\uF807\uE742\uF809\uF807\uF823\uE971\uF823\uF801\uF82A\uF829\uF825")
                        .font(Key.key("minecraft:magic")).color(TextColor.color(0xFFFFFF))
                        .append(Component.text(" ").font(Key.key("minecraft:default"))))
                .append(eighth)
                .append(Component.text("\uF843\uF83F\uF835").font(Key.key("nameplates:default")));

        List<TextLayout.Segment> segments = segments(input);
        int count = table.layerCount(TextLayoutTable.ACTIONBAR_LAYERS);
        assertEquals(8, count);
        assertTrue(table.layers(TextLayoutTable.ACTIONBAR_LAYERS));
        LayeredTextLayout.Result result = LayeredTextLayout.layout(table, segments, TextLayout.Mode.CENTERED, 2, true, count);
        assertNotNull(result);
        assertTrue(result.count() <= 8);
        assertNull(LayeredTextLayout.layout(table, segments, TextLayout.Mode.CENTERED, 2, true, 6));

        // Width 309 centers at -154; the following positions include each glyph's preceding advances.
        assertPosition(table, result, "minecraft:magic", 0xE770, -66);
        assertPosition(table, result, "minecraft:magic", 0xE741, -13);
        assertPosition(table, result, "minecraft:magic", 0xE742, -13);
        assertPosition(table, result, "minecraft:magic", 0xE971, -10);
        assertPosition(table, result, "nameplates:default", 0xB04B, -95);
        assertPosition(table, result, "nameplates:default", 0xB00B, -68);
        assertPosition(table, result, "nameplates:default", 0xB00F, -67);
        assertPosition(table, result, "nameplates:default", 0xB00E, -63);
        assertPosition(table, result, "nameplates:default", 0xB00C, -61);
    }

    @Test
    void magicLineAloneKeepsItsPositions() throws Exception {
        TextLayoutTable table;
        try (Reader reader = new InputStreamReader(Objects.requireNonNull(
                getClass().getResourceAsStream("/text/composed-actionbar-table.json")), StandardCharsets.UTF_8)) {
            table = TextLayoutTable.fromJson(JsonParser.parseReader(reader).getAsJsonObject());
        }
        Component input = Component.text()
                .append(Component.text("\uE770\uF80B\uF808\uF804").font(Key.key("minecraft:magic"))
                        .color(TextColor.color(0xE0D91E)))
                .append(Component.text("\uE741\uF809\uF807\uE742\uF809\uF807\uF823\uE971\uF823\uF801\uF82A\uF829\uF825")
                        .font(Key.key("minecraft:magic")).color(TextColor.color(0xFFFFFF))
                        .append(Component.text(" ").font(Key.key("minecraft:default"))))
                .build();
        LayeredTextLayout.Result result = LayeredTextLayout.layout(table, segments(input), TextLayout.Mode.CENTERED,
                2, true, table.layerCount(TextLayoutTable.ACTIONBAR_LAYERS));
        assertNotNull(result);
        // Width 132 gives origin -66; the other glyphs start 53, 53 and 56 units later.
        assertPosition(table, result, "minecraft:magic", 0xE770, -66);
        assertPosition(table, result, "minecraft:magic", 0xE741, -13);
        assertPosition(table, result, "minecraft:magic", 0xE742, -13);
        assertPosition(table, result, "minecraft:magic", 0xE971, -10);
    }

    private static List<TextLayout.Segment> segments(Component input) throws Exception {
        Class<?> adapter = Class.forName("com.siberanka.twilight.integration.text.AdventureTextLayout");
        Class<?> adventure = Class.forName("com.siberanka.twilight.integration.text.AdventureTextLayout$Adventure");
        Method of = adventure.getDeclaredMethod("of", Object.class);
        of.setAccessible(true);
        Method method = adapter.getDeclaredMethod("segments", adventure, Object.class, Function.class, boolean.class);
        method.setAccessible(true);
        @SuppressWarnings("unchecked")
        List<TextLayout.Segment> result = (List<TextLayout.Segment>) method.invoke(null, of.invoke(null, input), input, null, false);
        return result;
    }

    private static Component shadowless(Component component) throws Exception {
        try {
            Class<?> shadow = Class.forName("net.kyori.adventure.text.format.ShadowColor");
            Object color = shadow.getMethod("shadowColor", int.class).invoke(null, 0);
            return (Component) Component.class.getMethod("shadowColor", shadow).invoke(component, color);
        } catch (ClassNotFoundException | NoSuchMethodException missing) {
            return component;
        }
    }

    private static void assertPosition(TextLayoutTable table, LayeredTextLayout.Result result, String font,
                                       int glyph, double expected) {
        int target = table.lookup(font, glyph).bedrock();
        List<Double> positions = new ArrayList<>();
        for (List<LayeredTextLayout.Run> layer : result.layers()) {
            double pen = 0;
            List<Double> found = new ArrayList<>();
            for (LayeredTextLayout.Run run : layer) {
                for (int cp : run.text().codePoints().toArray()) {
                    if (table.isSpacer(cp)) {
                        pen += cp - table.spacer(table.minimumSpacer()) + table.minimumSpacer();
                    } else if (cp == ' ') {
                        pen += 4;
                    } else {
                        TextLayoutTable.Entry entry = table.fonts().values().stream().flatMap(entries -> entries.values().stream())
                                .filter(value -> value.visible() && (value.bedrock() == cp || value.wide() == cp))
                                .findFirst().orElse(null);
                        if (entry == null) {
                            pen += table.textAdvance(cp);
                        } else {
                            if (entry.bedrock() == target) found.add(pen + 1);
                            pen += entry.width() + 1 + (entry.wide() == cp ? 1 : 0);
                        }
                    }
                }
            }
            for (double value : found) positions.add(value - pen / 2);
        }
        assertEquals(1, positions.size(), "glyph count " + Integer.toHexString(glyph));
        double actual = positions.getFirst();
        assertTrue(actual == expected || actual == expected + 1, "glyph " + Integer.toHexString(glyph) + ": " + actual);
    }
}
