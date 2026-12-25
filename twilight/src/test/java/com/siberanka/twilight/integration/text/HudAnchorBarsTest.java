/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.text;

import com.siberanka.twilight.text.LayerEncoding;
import com.siberanka.twilight.text.TextLayoutTable;
import net.kyori.adventure.key.Key;
import net.kyori.adventure.text.Component;
import net.kyori.adventure.text.TextComponent;
import org.geysermc.mcprotocollib.protocol.data.game.BossBarAction;
import org.geysermc.mcprotocollib.protocol.data.game.BossBarColor;
import org.geysermc.mcprotocollib.protocol.data.game.BossBarDivision;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundBossEventPacket;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

/** Packet-level coverage of anchored boss bar titles. */
class HudAnchorBarsTest {
    private static final TextLayoutTable BASE = new TextLayoutTable(Map.of("hud:f", Map.of(
            0xE000, new TextLayoutTable.Entry(0xF100, -1, 0, 8, 9),
            0xE001, new TextLayoutTable.Entry(0xF101, -1, 0, 8, 9),
            0xE002, new TextLayoutTable.Entry(0xF102, -1, 0, 8, 9))), 0xF800, 32);
    private static final Map<String, Map<Integer, Integer>> ANCHORS = Map.of("hud:f", Map.of(0xE000, 2, 0xE001, 4));
    private static final TextLayoutTable TABLE = BASE.withHudAnchors(ANCHORS,
            Map.of(2, new double[]{0, 0, 0, 0, 0}, 4, new double[]{0, 0, 0, 0, 0}));

    @Test
    void splitsUpdatesAndRemovesBars() throws Exception {
        HudAnchorBars bars = new HudAnchorBars();
        UUID id = UUID.fromString("12345678-1234-1234-1234-123456789abc");
        Component title = Component.text("\uE000\uE001\uE002").font(Key.key("hud:f"));
        ClientboundBossEventPacket packet = new ClientboundBossEventPacket(id, title).withAction(BossBarAction.ADD)
                .withHealth(1f).withColor(BossBarColor.WHITE).withDivision(BossBarDivision.NONE);
        HudAnchorBars.Split split = bars.title(packet, title, TABLE, null, value -> plain((Component) value).length());
        assertEquals(2, split.packets().size());
        for (int index = 0; index < 2; index++) {
            int anchor = index == 0 ? 2 : 4;
            ClientboundBossEventPacket synthetic = split.packets().get(index);
            assertEquals(BossBarAction.ADD, synthetic.getAction());
            assertEquals(HudAnchorBars.barId(id, anchor * HudAnchorBars.LAYERS), synthetic.getUuid());
            assertTrue(plain((Component) TextSurfaces.get(synthetic, "Title")).startsWith(LayerEncoding.hudAnchor(anchor)));
            assertTrue(bars.synthetic(synthetic.getUuid()));
        }
        String rest = plain((Component) split.rest());
        assertTrue(rest.contains("\uF102"));
        assertFalse(rest.contains("\uF100"));
        assertFalse(rest.contains("\uF101"));
        assertTrue(bars.title(packet, title, TABLE, null, value -> plain((Component) value).length()).packets().isEmpty());

        Component onlyTwo = Component.text("\uE000\uE002").font(Key.key("hud:f"));
        HudAnchorBars.Split changed = bars.title(packet, onlyTwo, TABLE, null, value -> plain((Component) value).length());
        assertEquals(BossBarAction.REMOVE, changed.packets().getFirst().getAction());
        assertEquals(HudAnchorBars.barId(id, 4 * HudAnchorBars.LAYERS), changed.packets().getFirst().getUuid());
        assertEquals(1, changed.packets().stream().filter(p -> p.getAction() == BossBarAction.REMOVE).count());
        assertFalse(bars.synthetic(HudAnchorBars.barId(id, 4 * HudAnchorBars.LAYERS)));
        var removed = bars.remove(id);
        assertEquals(1, removed.size());
        assertEquals(BossBarAction.REMOVE, removed.getFirst().getAction());
        assertEquals(HudAnchorBars.barId(id, 2 * HudAnchorBars.LAYERS), removed.getFirst().getUuid());
        assertFalse(bars.synthetic(HudAnchorBars.barId(id, 2 * HudAnchorBars.LAYERS)));
    }

    @Test
    void disabledScreenKeepsOriginalPath() throws Exception {
        TextLayoutTable disabled = BASE.withHudAnchors(ANCHORS, Map.of());
        Component title = Component.text("\uE000").font(Key.key("hud:f"));
        var packet = new ClientboundBossEventPacket(UUID.fromString("12345678-1234-1234-1234-123456789abc"), title);
        assertEquals(Set.of(), HudAnchorBars.anchors(disabled, title));
        HudAnchorBars.Split split = new HudAnchorBars().title(packet, title, disabled, null, value -> 0);
        assertNull(split.rest());
        assertTrue(split.packets().isEmpty());
    }

    @Test
    void oversizedTitleRemovesPreviouslySentAnchor() throws Exception {
        HudAnchorBars bars = new HudAnchorBars();
        UUID id = UUID.fromString("12345678-1234-1234-1234-123456789abc");
        Component title = Component.text("\uE000\uE002").font(Key.key("hud:f"));
        var packet = new ClientboundBossEventPacket(id, title);
        bars.title(packet, title, TABLE, null, value -> 0);
        var split = bars.title(packet, title, TABLE, null, value -> LayerEncoding.BOSS_CHARACTERS + 1);
        assertEquals(1, split.packets().size());
        assertEquals(BossBarAction.REMOVE, split.packets().getFirst().getAction());
        assertEquals(HudAnchorBars.barId(id, 2 * HudAnchorBars.LAYERS), split.packets().getFirst().getUuid());
        assertFalse(bars.synthetic(HudAnchorBars.barId(id, 2 * HudAnchorBars.LAYERS)));
    }

    @Test
    void javaBarShowsOneLayerWhenEveryGlyphIsAnchored() throws Exception {
        HudAnchorBars bars = new HudAnchorBars();
        UUID id = UUID.fromString("12345678-1234-1234-1234-123456789abc");
        Component title = Component.text("\uE000\uE001").font(Key.key("hud:f"));
        var packet = new ClientboundBossEventPacket(id, title).withAction(BossBarAction.ADD)
                .withHealth(1f).withColor(BossBarColor.WHITE).withDivision(BossBarDivision.NONE);
        HudAnchorBars.Split split = bars.title(packet, title, TABLE, null, value -> 0);
        assertTrue(split.anchored());
        String own = plain((Component) split.rest());
        assertTrue(own.startsWith(LayerEncoding.hudAnchor(2)));
        assertTrue(own.contains("\uF100"));
        assertFalse(own.contains("\uF101"));
        assertEquals(1, split.packets().size());
        assertEquals(HudAnchorBars.barId(id, 4 * HudAnchorBars.LAYERS), split.packets().getFirst().getUuid());
        assertFalse(bars.synthetic(HudAnchorBars.barId(id, 2 * HudAnchorBars.LAYERS)));

        // Text of its own again: the Java bar shows it and the layer moves to an extra bar.
        Component mixed = Component.text("\uE000\uE001\uE002").font(Key.key("hud:f"));
        HudAnchorBars.Split back = bars.title(packet, mixed, TABLE, null, value -> 0);
        assertFalse(back.anchored());
        assertTrue(plain((Component) back.rest()).contains("\uF102"));
        assertEquals(HudAnchorBars.barId(id, 2 * HudAnchorBars.LAYERS), back.packets().getFirst().getUuid());
        assertEquals(BossBarAction.ADD, back.packets().getFirst().getAction());
    }

    @Test
    void extraBarsMoveBehindANewJavaBar() throws Exception {
        HudAnchorBars bars = new HudAnchorBars();
        UUID id = UUID.fromString("12345678-1234-1234-1234-123456789abc");
        Component title = Component.text("\uE000\uE001\uE002").font(Key.key("hud:f"));
        var packet = new ClientboundBossEventPacket(id, title).withAction(BossBarAction.ADD)
                .withHealth(1f).withColor(BossBarColor.WHITE).withDivision(BossBarDivision.NONE);
        bars.title(packet, title, TABLE, null, value -> 0);
        UUID other = UUID.fromString("87654321-1234-1234-1234-123456789abc");
        var otherAdd = new ClientboundBossEventPacket(other, Component.text("Boss")).withAction(BossBarAction.ADD)
                .withHealth(1f).withColor(BossBarColor.RED).withDivision(BossBarDivision.NONE);
        var moved = bars.moveBehind(other, otherAdd);
        assertEquals(4, moved.size());
        assertEquals(BossBarAction.REMOVE, moved.get(0).getAction());
        assertEquals(BossBarAction.REMOVE, moved.get(1).getAction());
        assertEquals(BossBarAction.ADD, moved.get(2).getAction());
        assertEquals(moved.get(0).getUuid(), moved.get(2).getUuid());
        assertEquals(0f, moved.get(2).getHealth());
        assertTrue(plain((Component) TextSurfaces.get(moved.get(2), "Title")).startsWith(LayerEncoding.hudAnchor(2, 0)));
        assertTrue(bars.synthetic(moved.get(2).getUuid()));
        assertTrue(bars.moveBehind(id, packet).isEmpty());
    }

    @Test
    void plainTextStaysWithTheJavaBar() throws Exception {
        HudAnchorBars bars = new HudAnchorBars();
        UUID id = UUID.fromString("12345678-1234-1234-1234-123456789abc");
        Component title = Component.text("\uE000").font(Key.key("hud:f")).append(Component.text("Wither"));
        var packet = new ClientboundBossEventPacket(id, title).withAction(BossBarAction.ADD)
                .withHealth(1f).withColor(BossBarColor.WHITE).withDivision(BossBarDivision.NONE);
        HudAnchorBars.Split split = bars.title(packet, title, TABLE, null, value -> 0);
        assertFalse(split.anchored());
        assertTrue(plain((Component) split.rest()).contains("Wither"));
        assertEquals(1, split.packets().size());
        String layer = plain((Component) TextSurfaces.get(split.packets().getFirst(), "Title"));
        assertTrue(layer.startsWith(LayerEncoding.hudAnchor(2, 0)));
        assertTrue(layer.contains("\uF100"));
        assertFalse(layer.contains("Wither"));
        // The Java bar keeps Java text for the usual layout: the anchored glyph becomes a move of its advance.
        String javaRest = plain((Component) split.javaRest());
        assertTrue(javaRest.contains("Wither"));
        assertFalse(javaRest.contains("\uE000"));
        assertTrue(javaRest.contains(Character.toString(com.siberanka.twilight.text.OffsetTags.codePoint(9))));
        assertEquals(plain((Component) split.rest()), plain((Component) AdventureTextLayout.layout(TABLE, split.javaRest(),
                com.siberanka.twilight.text.TextLayout.Mode.CENTERED, null, false)));
    }

    @Test
    void otherJavaBarsShrinkTheLayerBudget() {
        var glyphs = new java.util.ArrayList<com.siberanka.twilight.text.TextLayout.Glyph>();
        for (int i = 0; i < 6; i++) glyphs.add(new com.siberanka.twilight.text.TextLayout.Glyph(i, 2, 0, 10));
        glyphs.add(new com.siberanka.twilight.text.TextLayout.Glyph(6, 4, 0, 10));
        glyphs.add(new com.siberanka.twilight.text.TextLayout.Glyph(7, 4, 0, 10));
        Map<Integer, Integer> keys = HudAnchorBars.layers(glyphs, Set.of(2, 4), 4);
        var kept = new java.util.HashSet<>(keys.values());
        kept.remove(HudAnchorBars.DROPPED);
        assertEquals(Set.of(2 * HudAnchorBars.LAYERS, 2 * HudAnchorBars.LAYERS + 1, 2 * HudAnchorBars.LAYERS + 2,
                2 * HudAnchorBars.LAYERS + 3), kept);
        assertEquals(HudAnchorBars.DROPPED, keys.get(6), "a frame without its fill would show an empty bar");
        assertEquals(HudAnchorBars.DROPPED, keys.get(7));
        // An anchor that needs one bar gets it before the others get theirs.
        glyphs.add(new com.siberanka.twilight.text.TextLayout.Glyph(8, 5, 0, 10));
        Map<Integer, Integer> three = HudAnchorBars.layers(glyphs, Set.of(2, 4, 5), 3);
        assertEquals(Set.of(2 * HudAnchorBars.LAYERS, 2 * HudAnchorBars.LAYERS + 1, 5 * HudAnchorBars.LAYERS,
                HudAnchorBars.DROPPED), new java.util.HashSet<>(three.values()));
        Map<Integer, Integer> two = HudAnchorBars.layers(glyphs, Set.of(2, 4, 5), 2);
        assertEquals(Set.of(5 * HudAnchorBars.LAYERS, HudAnchorBars.DROPPED), new java.util.HashSet<>(two.values()));
        // Something is shown even when other bars take every place.
        Map<Integer, Integer> tight = HudAnchorBars.layers(glyphs, Set.of(2, 4), 0);
        assertEquals(Set.of(2 * HudAnchorBars.LAYERS, HudAnchorBars.DROPPED), new java.util.HashSet<>(tight.values()));
    }

    @Test
    void overlappingGlyphsOfOneAnchorGoToSeparateLayers() {
        var glyphs = java.util.List.of(
                new com.siberanka.twilight.text.TextLayout.Glyph(0, 2, 0, 10),
                new com.siberanka.twilight.text.TextLayout.Glyph(1, 2, 2, 6),
                new com.siberanka.twilight.text.TextLayout.Glyph(2, 2, 10, 20),
                new com.siberanka.twilight.text.TextLayout.Glyph(3, 4, 0, 10),
                new com.siberanka.twilight.text.TextLayout.Glyph(4, 7, 0, 10));
        Map<Integer, Integer> keys = HudAnchorBars.layers(glyphs, Set.of(2, 4));
        assertEquals(2 * HudAnchorBars.LAYERS, keys.get(0));
        assertEquals(2 * HudAnchorBars.LAYERS + 1, keys.get(1));
        assertEquals(2 * HudAnchorBars.LAYERS, keys.get(2));
        assertEquals(4 * HudAnchorBars.LAYERS, keys.get(3));
        assertFalse(keys.containsKey(4));
    }

    @Test
    void layersStayWithinTheBarBudget() {
        var glyphs = new java.util.ArrayList<com.siberanka.twilight.text.TextLayout.Glyph>();
        for (int i = 0; i < 40; i++) glyphs.add(new com.siberanka.twilight.text.TextLayout.Glyph(i, 2, 0, 10));
        Map<Integer, Integer> keys = HudAnchorBars.layers(glyphs, Set.of(2));
        assertEquals(40, keys.size());
        for (int key : keys.values()) {
            assertTrue(key == HudAnchorBars.DROPPED || key >= 2 * HudAnchorBars.LAYERS && key < 3 * HudAnchorBars.LAYERS);
        }
        assertEquals(HudAnchorBars.LAYERS, keys.values().stream().filter(key -> key != HudAnchorBars.DROPPED).distinct().count());
        assertEquals(HudAnchorBars.DROPPED, keys.get(39));
    }

    private static String plain(Component component) {
        StringBuilder text = new StringBuilder();
        if (component instanceof TextComponent part) text.append(part.content());
        for (Component child : component.children()) text.append(plain(child));
        return text.toString();
    }
}
