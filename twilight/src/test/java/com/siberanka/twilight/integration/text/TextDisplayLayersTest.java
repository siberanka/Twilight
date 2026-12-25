package com.siberanka.twilight.integration.text;

import org.cloudburstmc.math.vector.Vector3f;
import org.cloudburstmc.protocol.bedrock.data.debugshape.DebugShape;
import org.cloudburstmc.protocol.bedrock.data.debugshape.DebugText;
import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class TextDisplayLayersTest {
    private static DebugText display(long id, Long vehicle) {
        DebugText text = new DebugText();
        text.setId(id);
        text.setPosition(Vector3f.from(0, 1.6f, 0));
        text.setScale(1f);
        text.setText("plate");
        text.setAttachedToEntityId(vehicle == null ? (Long) id : vehicle);
        text.setBackgroundColor(new Color(0, 56, 90, 120));
        text.setDepthTest(true);
        return text;
    }

    @Test
    void furtherLayersFollowTheDisplayWithoutABackground() {
        TextDisplayLayers layers = new TextDisplayLayers(shape -> null);
        layers.set(7, List.of(new TextDisplayLayers.Layer("tiles", 0), new TextDisplayLayers.Layer("name", 8)));
        List<DebugShape> sent = layers.expand(List.of(display(7, null), display(8, null)));
        assertEquals(4, sent.size());
        DebugText name = (DebugText) sent.get(2);
        assertEquals("name", name.getText());
        assertEquals(0, name.getBackgroundColor().getAlpha());
        assertEquals(1.4f, name.getPosition().getY(), 1e-4);
        assertEquals(7L, name.getAttachedToEntityId());
        assertTrue(name.isDepthTest());
        assertEquals(120, ((DebugText) sent.getFirst()).getBackgroundColor().getAlpha());
        assertEquals(4, sent.stream().map(DebugShape::getId).distinct().count());
    }

    @Test
    void layersGoWhenTheTextNeedsFewerOrTheDisplayGoes() {
        TextDisplayLayers layers = new TextDisplayLayers(shape -> null);
        layers.set(7, List.of(new TextDisplayLayers.Layer("a", 0), new TextDisplayLayers.Layer("b", 0)));
        layers.expand(List.of(display(7, null)));
        layers.set(7, List.of(new TextDisplayLayers.Layer("c", 0)));
        List<DebugShape> sent = layers.expand(List.of(display(7, null)));
        assertEquals(3, sent.size());
        assertFalse(sent.get(2) instanceof DebugText, "the second layer is removed");
        assertEquals(TextDisplayLayers.layerId(7, 1), sent.get(2).getId());
        List<DebugShape> gone = layers.expand(List.of(new DebugShape(7)));
        assertEquals(List.of(7L, TextDisplayLayers.layerId(7, 0)), gone.stream().map(DebugShape::getId).toList());
        // Hidden and shown again (spectators): the layers come back with the display.
        assertEquals(2, layers.expand(List.of(display(7, null))).size());
    }

    @Test
    void displaysWithoutLayersPassUnchanged() {
        TextDisplayLayers layers = new TextDisplayLayers(shape -> null);
        List<DebugShape> shapes = List.of(display(3, null), new DebugShape(4));
        assertSame(shapes, layers.expand(shapes));
    }

    @Test
    void aDisplayThatChangesItsEntityIsDrawnAnew() {
        TextDisplayLayers layers = new TextDisplayLayers(shape -> null);
        layers.set(7, List.of(new TextDisplayLayers.Layer("a", 0)));
        layers.expand(List.of(display(7, null)));
        List<DebugShape> mounted = layers.expand(List.of(display(8, null), display(7, 2L)));
        long above = TextDisplayLayers.layerId(7, 0);
        assertEquals(List.of(8L, 7L, above, 7L, above), mounted.stream().map(DebugShape::getId).toList());
        assertEquals(List.of(true, false, false, true, true),
                mounted.stream().map(shape -> shape instanceof DebugText).toList(), "removed before it is drawn again");
        assertEquals(2, layers.expand(List.of(display(7, 2L))).size(), "still on the same vehicle");
        assertEquals(4, layers.expand(List.of(display(7, null))).size(), "got off");
        layers.expand(List.of(new DebugShape(7)));
        assertEquals(2, layers.expand(List.of(display(7, 2L))).size(), "a new display");
    }

    @Test
    void onlyADisplayOnAVehicleRises() {
        TextDisplayLayers layers = new TextDisplayLayers(shape -> null);
        layers.rise(7, 0.35f);
        DebugText riding = display(7, 2L), free = display(7, null);
        layers.expand(List.of(riding));
        layers.expand(List.of(free));
        assertEquals(1.95f, riding.getPosition().getY(), 1e-4);
        assertEquals(1.6f, free.getPosition().getY(), 1e-4);
    }

    @Test
    void theMountHeightComesFromGeysersClass() {
        assertTrue(TextDisplayHandler.lowersPassengers(new byte[]{9, 4, 0x3E, 0x4C, (byte) 0xCC, (byte) 0xCD}));
        assertFalse(TextDisplayHandler.lowersPassengers(new byte[]{4, 0x3E, 0x4C, (byte) 0xCC}));
        // Geyser itself is not on the test class path: an unknown Geyser gets neither shapes, rises nor a hidden box.
        assertFalse(GeyserTextDisplays.shapes());
        assertFalse(GeyserTextDisplays.nameTags());
        assertEquals(0f, TextDisplayHandler.mountDrop());
    }

    @Test
    void displaysAreMovedTowardsTheViewerAndFollowTheirPlace() {
        Vector3f[] viewer = {Vector3f.UNIT_X};
        TextDisplayLayers layers = new TextDisplayLayers(shape -> viewer[0]);
        layers.depth(7, 0.5f);
        layers.set(7, List.of(new TextDisplayLayers.Layer("name", 0)));
        List<DebugShape> sent = layers.expand(List.of(display(7, null)));
        Vector3f place = display(7, null).getPosition();
        assertEquals(place.add(0.5f, 0, 0), sent.get(0).getPosition());
        assertEquals(place.getX() + 0.502f, sent.get(1).getPosition().getX(), 1e-5, "a layer is in front of the one below");
        assertEquals(List.of(), layers.turned());
        assertEquals(place.add(0.5f, 0, 0), sent.get(0).getPosition(), "looking changes nothing");
        viewer[0] = Vector3f.UNIT_Z;
        List<DebugShape> again = layers.expand(layers.turned());
        assertEquals(2, again.size());
        assertEquals(place.add(0, 0, 0.5f), again.get(0).getPosition());
        assertEquals(List.of(), layers.turned());
        viewer[0] = null;
        assertEquals(List.of(), layers.turned(), "the entity is gone");
        viewer[0] = Vector3f.UNIT_X;
        assertEquals(List.of(), layers.turned());
    }

    /** Seen from below, labels whose centres differ in height still lie in one plane, a depth apart. */
    @Test
    void labelsOfDifferentHeightsShareJavasPlane() {
        Vector3f viewer = Vector3f.from(0, -3, 4).normalize();
        TextDisplayLayers layers = new TextDisplayLayers(shape -> viewer);
        layers.depth(7, 0.02f);
        layers.set(7, List.of(new TextDisplayLayers.Layer("name", 8)));
        DebugText text = (DebugText) display(7, null);
        Vector3f place = text.getPosition();
        text.setText("one\ntwo\nthree");
        List<DebugShape> sent = layers.expand(List.of(text));
        // Java's plane goes through the place a single line would have.
        Vector3f single = place.sub(0, 2 * 0.1414f * text.getScale(), 0);
        assertEquals(0.02f, sent.get(0).getPosition().sub(single).dot(viewer), 1e-4);
        assertEquals(0.022f, sent.get(1).getPosition().sub(single).dot(viewer), 1e-4);
    }
}
