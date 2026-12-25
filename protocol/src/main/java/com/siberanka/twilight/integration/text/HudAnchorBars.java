/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.text;

import com.siberanka.twilight.text.LayerEncoding;
import com.siberanka.twilight.text.TextLayout;
import com.siberanka.twilight.text.TextLayoutTable;
import org.geysermc.mcprotocollib.protocol.data.game.BossBarAction;
import org.geysermc.mcprotocollib.protocol.data.game.BossBarColor;
import org.geysermc.mcprotocollib.protocol.data.game.BossBarDivision;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundBossEventPacket;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.SortedSet;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.ToIntFunction;

/** Tracks the extra boss bars belonging to one session. */
final class HudAnchorBars {
    private final Map<UUID, Map<Integer, Object>> bars = new ConcurrentHashMap<>();
    private final Map<UUID, Boolean> synthetic = new ConcurrentHashMap<>();

    static UUID barId(UUID javaBar, int anchor) {
        return UUID.nameUUIDFromBytes(("twilight-hud:" + javaBar + ":" + anchor).getBytes(StandardCharsets.UTF_8));
    }

    boolean synthetic(UUID uuid) {
        return synthetic.containsKey(uuid);
    }

    static SortedSet<Integer> anchors(TextLayoutTable table, Object title) throws ReflectiveOperationException {
        SortedSet<Integer> ids = new TreeSet<>();
        if (table.hudScreen().isEmpty()) return ids;
        for (TextLayout.Segment segment : AdventureTextLayout.titleSegments(title)) {
            String text = segment.text();
            if (text == null) continue;
            for (int offset = 0; offset < text.length();) {
                int cp = text.codePointAt(offset);
                offset += Character.charCount(cp);
                if (cp == '§' && offset < text.length()) {
                    offset += Character.charCount(text.codePointAt(offset));
                    continue;
                }
                int id = table.hudAnchor(segment.font(), cp);
                if (id >= 0 && table.hudScreen().containsKey(id) && LayerEncoding.hudAnchor(id) != null) ids.add(id);
            }
        }
        return ids;
    }

    /** Layers one anchor may use; a bar key is anchor * LAYERS + layer. */
    static final int LAYERS = LayerEncoding.HUD_LAYERS;
    /** Key of an anchored glyph no bar is left for. */
    static final int DROPPED = -1;
    /** Boss bars Bedrock shows at once (Java's own bars included); later ones are not drawn. */
    static final int MAX_BARS = 8;

    /**
     * Bar key of every anchored glyph (by visible glyph index). Bedrock cannot move its pen back, so glyphs
     * Java draws over each other (bar fills over frames, rows under rows) go to separate layers, each its own
     * bar: a glyph takes the first layer of its anchor whose glyphs it does not overlap. Later layers draw on top.
     */
    static Map<Integer, Integer> layers(List<TextLayout.Glyph> glyphs, java.util.Set<Integer> anchors) {
        return layers(glyphs, anchors, MAX_BARS);
    }

    /**
     * As {@link #layers(List, java.util.Set)} with at most {@code budget} bars. A frame without its fill would show an
     * empty bar, so anchors are shown as completely as possible: those with one layer come first, then the others in
     * the order of their glyphs, each with as many layers as are left (its first glyphs) but not with only one. Glyphs
     * without a layer are {@link #DROPPED}.
     */
    static Map<Integer, Integer> layers(List<TextLayout.Glyph> glyphs, java.util.Set<Integer> anchors, int budget) {
        Map<Integer, Integer> keys = new java.util.HashMap<>();
        Map<Integer, List<List<double[]>>> spans = new java.util.LinkedHashMap<>();
        for (TextLayout.Glyph glyph : glyphs) {
            if (!anchors.contains(glyph.anchor())) continue;
            List<List<double[]>> layers = spans.computeIfAbsent(glyph.anchor(), ignored -> new ArrayList<>());
            int layer = 0;
            for (; layer < layers.size(); layer++) {
                boolean overlaps = false;
                for (double[] span : layers.get(layer)) {
                    if (glyph.start() < span[1] && span[0] < glyph.end()) { overlaps = true; break; }
                }
                if (!overlaps) break;
            }
            if (layer >= LAYERS) {
                // Out of layers: left out (drawn beside the glyphs it covers, it would mislead more than miss).
                keys.put(glyph.index(), DROPPED);
                continue;
            }
            if (layer == layers.size()) layers.add(new ArrayList<>());
            layers.get(layer).add(new double[]{glyph.start(), glyph.end()});
            keys.put(glyph.index(), glyph.anchor() * LAYERS + layer);
        }
        Map<Integer, Integer> shown = new java.util.HashMap<>();
        int left = Math.max(1, budget);
        for (Map.Entry<Integer, List<List<double[]>>> anchor : spans.entrySet()) {
            if (anchor.getValue().size() == 1 && left > 0) {
                shown.put(anchor.getKey(), 1);
                left--;
            }
        }
        for (Map.Entry<Integer, List<List<double[]>>> anchor : spans.entrySet()) {
            int needed = anchor.getValue().size();
            if (needed == 1 || left == 0 || left == 1 && !shown.isEmpty()) continue;
            int given = Math.min(needed, left);
            shown.put(anchor.getKey(), given);
            left -= given;
        }
        keys.replaceAll((index, key) -> key != DROPPED && key % LAYERS >= shown.getOrDefault(key / LAYERS, 0) ? DROPPED : key);
        return keys;
    }

    /**
     * The Java bar's own name ({@code anchored}: it already starts with an anchor marker and shows one
     * anchor's layer itself) and the packets for the extra bars.
     */
    record Split(Object rest, List<ClientboundBossEventPacket> packets, boolean anchored, Object javaRest) {
        Split(Object rest, List<ClientboundBossEventPacket> packets) { this(rest, packets, false, null); }
    }

    synchronized Split title(ClientboundBossEventPacket packet, Object title, TextLayoutTable table,
                             Function<String, String> translations, ToIntFunction<Object> bedrockLength)
            throws ReflectiveOperationException {
        return title(packet, title, table, translations, bedrockLength, 0);
    }

    /** {@code otherBars}: the session's other Java bars, which take Bedrock bar slots too. */
    synchronized Split title(ClientboundBossEventPacket packet, Object title, TextLayoutTable table,
                             Function<String, String> translations, ToIntFunction<Object> bedrockLength,
                             int otherBars) throws ReflectiveOperationException {
        UUID javaBar = packet.getUuid();
        SortedSet<Integer> ids = anchors(table, title);
        Map<Integer, Object> previous = bars.getOrDefault(javaBar, Map.of());
        Map<Integer, Object> next = new TreeMap<>();
        List<ClientboundBossEventPacket> updates = new ArrayList<>();
        List<TextLayout.Glyph> glyphs = TextLayout.glyphs(table,
                AdventureTextLayout.layoutSegments(table, title, translations, false));
        Object left = ids.isEmpty() ? null : AdventureTextLayout.layout(table, title, TextLayout.Mode.CENTERED,
                translations, false, TextLayout.Align.CENTER,
                (TextLayout.GlyphFilter) (index, font, codePoint) -> !ids.contains(table.hudAnchor(font, codePoint)));
        // Nothing left for the Java bar itself to show: it carries one layer and saves a Bedrock bar.
        boolean ownLayer = left != null && blank(table, left);
        int taken = otherBars + 1;
        for (Map.Entry<UUID, Map<Integer, Object>> other : bars.entrySet()) {
            if (!other.getKey().equals(javaBar)) taken += other.getValue().size();
        }
        Map<Integer, Integer> keyOfGlyph = layers(glyphs, ids, MAX_BARS - taken + (ownLayer ? 1 : 0));
        Map<Integer, Object> rendered = new TreeMap<>();
        for (int id : new TreeSet<>(keyOfGlyph.values())) {
            if (id == DROPPED) continue;
            int key = id;
            Object component = AdventureTextLayout.prepend(AdventureTextLayout.layout(table, title,
                    TextLayout.Mode.CENTERED, translations, false, TextLayout.Align.CENTER,
                    (TextLayout.GlyphFilter) (index, font, codePoint) -> keyOfGlyph.getOrDefault(index, -1) == key),
                    LayerEncoding.hudAnchor(id / LAYERS, id % LAYERS));
            if (bedrockLength.applyAsInt(component) <= LayerEncoding.BOSS_CHARACTERS) rendered.put(id, component);
        }
        Object own = ownLayer && !rendered.isEmpty() ? rendered.remove(rendered.keySet().iterator().next()) : null;
        for (Map.Entry<Integer, Object> entry : rendered.entrySet()) {
            int id = entry.getKey();
            Object component = entry.getValue();
            next.put(id, component);
            UUID uuid = barId(javaBar, id);
            if (!previous.containsKey(id)) {
                updates.add(add(packet, uuid, component));
            } else if (!component.equals(previous.get(id))) {
                updates.add(TextSurfaces.with(packet.withUuid(uuid).withAction(BossBarAction.UPDATE_TITLE), "Title", component));
            }
        }
        Object rest = own != null ? own : left;
        List<ClientboundBossEventPacket> packets = new ArrayList<>();
        for (int id : new TreeSet<>(previous.keySet())) {
            if (!next.containsKey(id)) packets.add(new ClientboundBossEventPacket(barId(javaBar, id)));
        }
        packets.addAll(updates);
        for (int id : previous.keySet()) {
            if (!next.containsKey(id)) synthetic.remove(barId(javaBar, id));
        }
        for (int id : next.keySet()) synthetic.put(barId(javaBar, id), true);
        if (next.isEmpty()) bars.remove(javaBar);
        else bars.put(javaBar, next);
        // What the Java bar keeps, still as Java text (anchored glyphs become moves), for the usual boss bar layout.
        Object javaRest = own != null || ids.isEmpty() ? null : AdventureTextLayout.withoutGlyphs(table, title, translations,
                (font, codePoint) -> ids.contains(table.hudAnchor(font, codePoint)));
        return new Split(rest, packets, own != null, javaRest);
    }

    /** Whether a laid-out name shows nothing on Bedrock: formatting codes, white space and spacers only. */
    static boolean blank(TextLayoutTable table, Object component) throws ReflectiveOperationException {
        java.util.Set<Integer> spacers = new java.util.HashSet<>();
        for (int advance = table.minimumSpacer(); advance <= table.maximumSpacer(); advance++) spacers.add(table.spacer(advance));
        for (TextLayout.Segment segment : AdventureTextLayout.titleSegments(component)) {
            String text = segment.text();
            if (text == null) continue;
            int[] codePoints = text.codePoints().toArray();
            for (int index = 0; index < codePoints.length; index++) {
                int codePoint = codePoints[index];
                if (codePoint == '\u00a7' && index + 1 < codePoints.length) { index++; continue; }
                if (!Character.isWhitespace(codePoint) && !spacers.contains(codePoint)) return false;
            }
        }
        return true;
    }

    private static ClientboundBossEventPacket add(ClientboundBossEventPacket template, UUID uuid, Object component)
            throws ReflectiveOperationException {
        ClientboundBossEventPacket add = template.withUuid(uuid).withAction(BossBarAction.ADD).withHealth(0f)
                .withColor(BossBarColor.WHITE).withDivision(BossBarDivision.NONE)
                .withDarkenSky(false).withPlayEndMusic(false).withShowFog(false);
        return TextSurfaces.with(add, "Title", component);
    }

    /**
     * Packets that send every extra bar again after another Java bar ({@code added}) appears. Bedrock lists bars
     * in the order they came and draws only the first eight, each in its own row: sent again, the extra bars
     * (which draw no row of their own) follow the new bar, so it keeps its place and is never the one cut off.
     */
    synchronized List<ClientboundBossEventPacket> moveBehind(UUID added, ClientboundBossEventPacket template)
            throws ReflectiveOperationException {
        List<ClientboundBossEventPacket> packets = new ArrayList<>();
        if (bars.containsKey(added)) return packets;
        List<ClientboundBossEventPacket> adds = new ArrayList<>();
        for (Map.Entry<UUID, Map<Integer, Object>> bar : bars.entrySet()) {
            for (Map.Entry<Integer, Object> layer : bar.getValue().entrySet()) {
                UUID uuid = barId(bar.getKey(), layer.getKey());
                packets.add(new ClientboundBossEventPacket(uuid));
                adds.add(add(template, uuid, layer.getValue()));
            }
        }
        packets.addAll(adds);
        return packets;
    }

    synchronized List<ClientboundBossEventPacket> remove(UUID javaBar) {
        Map<Integer, Object> previous = bars.remove(javaBar);
        List<ClientboundBossEventPacket> packets = new ArrayList<>();
        if (previous == null) return packets;
        for (int id : new TreeSet<>(previous.keySet())) {
            UUID uuid = barId(javaBar, id);
            synthetic.remove(uuid);
            packets.add(new ClientboundBossEventPacket(uuid));
        }
        return packets;
    }
}
