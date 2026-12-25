/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.text;

import org.cloudburstmc.math.vector.Vector3f;
import org.cloudburstmc.protocol.bedrock.data.debugshape.DebugShape;
import org.cloudburstmc.protocol.bedrock.data.debugshape.DebugText;

import java.awt.Color;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Text displays of one Bedrock session that need more than one label: Geyser draws a text display as one
 * text shape, whose pen only moves right, so images that touch (a nameplate made of tiles) get a gap and
 * text drawn back over an image cannot be placed. Every further layer becomes a shape of its own at the
 * same place (see {@link com.siberanka.twilight.text.LayeredTextLayout}).
 *
 * <p>Labels in one plane flicker through each other. Java moves a display that faces the viewer by its translation's
 * depth in the viewer's direction; Bedrock's shapes only take a position in the world, so the direction is applied
 * here and shapes are sent again once the viewer sees them from another side. Java turns a whole display around its
 * lower edge, Bedrock every shape around its own centre: seen from below or above, a label with its centre at another
 * height would lie in another plane, so it is moved back into Java's.
 */
final class TextDisplayLayers {
    /** One layer above the display's own text. */
    record Layer(String text, int shift) {}

    private static final int LIMIT = 4096;
    /** Shape ids of further layers: Geyser numbers entities from 1, so these bits are free. */
    private static final int ID_SHIFT = 40;
    /** Blocks per Java text unit at scale 1. */
    private static final float UNIT = 0.025f;
    /** Blocks between two layers of one display: less than the 0.01 plugins leave between two displays. */
    private static final float LAYER_DEPTH = 0.002f;
    /** Cosine of the turn after which a shape is placed again. */
    private static final float TURNED = 0.95f;
    /** The same for a shape whose centre is above or below the others' (about two degrees). */
    private static final float TURNED_RAISED = 0.9993f;
    /** Blocks by which Geyser raises a shape's centre for each of its lines. */
    private static final float LINE = 0.1414f;

    /** The unit vector from a shape to the viewer, or null when its entity is unknown. */
    private final Function<DebugShape, Vector3f> direction;
    /** A shape whose place depends on the viewer: Geyser's place and the direction it was sent with. */
    private record Placed(DebugShape shape, Vector3f position, Vector3f direction, float turned) {}

    private final Map<Long, Placed> placed = new LinkedHashMap<>() {
        @Override protected boolean removeEldestEntry(Map.Entry<Long, Placed> eldest) { return size() > LIMIT; }
    };
    private final Map<Long, Float> depths = new LinkedHashMap<>() {
        @Override protected boolean removeEldestEntry(Map.Entry<Long, Float> eldest) { return size() > LIMIT; }
    };

    TextDisplayLayers(Function<DebugShape, Vector3f> direction) {
        this.direction = direction;
    }

    private final Map<Long, List<Layer>> layers = new LinkedHashMap<>() {
        @Override protected boolean removeEldestEntry(Map.Entry<Long, List<Layer>> eldest) { return size() > LIMIT; }
    };
    private final Map<Long, Integer> shown = new HashMap<>();
    private final Map<Long, Float> rises = new LinkedHashMap<>() {
        @Override protected boolean removeEldestEntry(Map.Entry<Long, Float> eldest) { return size() > LIMIT; }
    };

    /** The entity every label was last attached to. */
    private final Map<Long, Long> attached = new LinkedHashMap<>() {
        @Override protected boolean removeEldestEntry(Map.Entry<Long, Long> eldest) { return size() > LIMIT; }
    };

    /** Records the layers above the own text of an entity's display; empty when its text needs none. */
    synchronized void set(long entity, List<Layer> above) {
        if (above.isEmpty()) layers.remove(entity);
        else layers.put(entity, List.copyOf(above));
    }

    /** Records how much higher Java draws a display on its vehicle than Geyser does, in blocks. */
    synchronized void rise(long entity, float blocks) {
        if (blocks == 0) rises.remove(entity);
        else rises.put(entity, blocks);
    }

    /** Records how far Java moves a display towards the viewer, in blocks. */
    synchronized void depth(long entity, float blocks) {
        if (blocks == 0) depths.remove(entity);
        else depths.put(entity, blocks);
    }

    /** Geyser's shapes that the viewer now sees from another side; to be sent through {@link #expand} again. */
    synchronized List<DebugShape> turned() {
        if (placed.isEmpty()) return List.of();
        List<DebugShape> out = new ArrayList<>();
        for (var entries = placed.values().iterator(); entries.hasNext(); ) {
            Placed last = entries.next();
            Vector3f sent = last.shape().getPosition();
            last.shape().setPosition(last.position());
            Vector3f now = direction.apply(last.shape());
            if (now == null) entries.remove();
            else if (now.dot(last.direction()) < last.turned()) out.add(last.shape());
            else last.shape().setPosition(sent);
        }
        return out;
    }

    /** The shapes to send instead of Geyser's, or the same list when nothing changes. */
    synchronized List<DebugShape> expand(List<DebugShape> shapes) {
        List<DebugShape> out = null;
        for (int index = 0; index < shapes.size(); index++) {
            DebugShape shape = shapes.get(index);
            Long vehicle = shape.getAttachedToEntityId();
            Vector3f given = shape.getPosition();
            Vector3f towards = null;
            if (!(shape instanceof DebugText) || given == null) {
                placed.remove(shape.getId());
            } else {
                Float depth = depths.get(shape.getId());
                towards = depth == null && !layers.containsKey(shape.getId()) ? null : direction.apply(shape);
                // Geyser makes a new shape per packet
                Float rise = vehicle == null || vehicle == shape.getId() ? null : rises.get(shape.getId());
                if (rise != null) shape.setPosition(shape.getPosition().add(0, rise, 0));
                if (towards == null) {
                    placed.remove(shape.getId());
                } else {
                    float raised = raised((DebugText) shape);
                    placed.put(shape.getId(), new Placed(shape, given, towards,
                            raised != 0 || shifted(shape.getId()) ? TURNED_RAISED : TURNED));
                    float forward = (depth == null ? 0 : depth) - towards.getY() * raised;
                    if (forward != 0) shape.setPosition(shape.getPosition().add(towards.mul(forward)));
                }
            }
            List<DebugShape> old = reattached(shape);
            List<DebugShape> extra = extra(shape, towards);
            if ((!old.isEmpty() || !extra.isEmpty()) && out == null) out = new ArrayList<>(shapes.subList(0, index));
            if (out != null) {
                out.addAll(old);
                out.add(shape);
                out.addAll(extra);
            }
        }
        return out == null ? shapes : out;
    }

    /**
     * Removals of a label (and its layers) that now belongs to another entity: a client that has drawn it keeps it
     * about 0.2 blocks too high on the new one, however often it is sent again, but places a new label right.
     */
    private List<DebugShape> reattached(DebugShape shape) {
        long id = shape.getId();
        Long now = shape instanceof DebugText ? shape.getAttachedToEntityId() : null;
        Long before = now == null ? attached.remove(id) : attached.put(id, now);
        if (now == null || before == null || before.equals(now)) return List.of();
        List<DebugShape> out = new ArrayList<>();
        out.add(new DebugShape(id));
        for (int index = 0; index < shown.getOrDefault(id, 0); index++) out.add(new DebugShape(layerId(id, index)));
        return out;
    }

    /** How much higher the centre of a label with several lines is than that of one with a single line. */
    private static float raised(DebugText shape) {
        String text = shape.getText();
        if (text == null || text.indexOf('\n') < 0) return 0;
        float scale = shape.getScale() == null ? 1 : shape.getScale();
        return text.chars().filter(character -> character == '\n').count() * LINE * scale;
    }

    private boolean shifted(long id) {
        return layers.getOrDefault(id, List.of()).stream().anyMatch(layer -> layer.shift() != 0);
    }

    private List<DebugShape> extra(DebugShape shape, Vector3f towards) {
        long id = shape.getId();
        List<Layer> above = shape instanceof DebugText ? layers.getOrDefault(id, List.of()) : List.of();
        int before = shown.getOrDefault(id, 0);
        if (above.isEmpty() && before == 0) return List.of();
        List<DebugShape> out = new ArrayList<>();
        for (int index = 0; index < above.size(); index++) out.add(copy((DebugText) shape, above.get(index), index, towards));
        for (int index = above.size(); index < before; index++) out.add(new DebugShape(layerId(id, index)));
        if (above.isEmpty()) shown.remove(id);
        else shown.put(id, above.size());
        return out;
    }

    static long layerId(long id, int index) {
        return id + ((long) (index + 1) << ID_SHIFT);
    }

    private static DebugText copy(DebugText base, Layer layer, int index, Vector3f towards) {
        DebugText text = new DebugText();
        text.setId(layerId(base.getId(), index));
        text.setDimension(base.getDimension());
        float scale = base.getScale() == null ? 1 : base.getScale();
        Vector3f position = base.getPosition();
        float lower = layer.shift() * UNIT * scale;
        if (position != null && lower != 0) position = position.sub(0, lower, 0);
        if (position != null && towards != null) {
            position = position.add(towards.mul(LAYER_DEPTH * (index + 1) + towards.getY() * lower));
        }
        text.setPosition(position);
        text.setScale(base.getScale());
        text.setRotation(base.getRotation());
        text.setTotalTimeLeft(base.getTotalTimeLeft());
        // The layer carries its own colour codes; only the opacity is the display's.
        Color colour = base.getColor();
        text.setColor(colour == null || colour.getAlpha() == 255 ? null : new Color(255, 255, 255, colour.getAlpha()));
        text.setAttachedToEntityId(base.getAttachedToEntityId());
        text.setMaximumRenderDistance(base.getMaximumRenderDistance());
        text.setText(layer.text());
        text.setUseRotation(base.isUseRotation());
        text.setBackgroundColor(new Color(0, 0, 0, 0));
        text.setDepthTest(base.isDepthTest());
        try {
            text.setShowBackface(base.isShowBackface());
            text.setShowTextBackface(base.isShowTextBackface());
            text.setLineGapHeight(base.getLineGapHeight());
        } catch (LinkageError older) {
            // Properties newer than this Geyser's protocol library.
        }
        return text;
    }
}
