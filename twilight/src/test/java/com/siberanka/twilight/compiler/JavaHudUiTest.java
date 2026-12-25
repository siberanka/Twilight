/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.compiler;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.siberanka.twilight.text.LayerEncoding;
import org.junit.jupiter.api.Test;

import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class JavaHudUiTest {
    /** Without a text layout nothing halves Geyser's percent signs, so the label must, as Bedrock's own does. */
    @Test
    void packsWithoutALayoutFormatBossNamesLikeBedrock() {
        String own = JavaHudUi.hudScreen().getAsJsonObject("boss_name_panel").toString();
        String bedrock = JavaHudUi.withBedrockNames(JavaHudUi.hudScreen()).getAsJsonObject("boss_name_panel").toString();
        assertFalse(own.contains("\"localize\":true"));
        assertEquals(2, bedrock.split("\"localize\":true", -1).length);
    }

    @Test
    void bossNamesAreDrawnAboveTheirBar() {
        JsonObject root = JavaHudUi.hudScreen();
        int names = 0;
        for (var change : root.getAsJsonObject("boss_name_panel").getAsJsonArray("modifications")) {
            if (!change.getAsJsonObject().get("operation").getAsString().startsWith("insert")) continue;
            for (var control : change.getAsJsonObject().getAsJsonArray("value")) {
                var label = control.getAsJsonObject().entrySet().iterator().next().getValue().getAsJsonObject();
                assertEquals(JavaHudUi.BOSS_NAME_LAYER, label.get("layer").getAsInt());
                names++;
            }
        }
        assertTrue(names > 1);
    }

    @Test
    void titleFramesLayerLabelsAndPreserveProperties() {
        JsonArray changes = JavaHudUi.hudScreen().getAsJsonObject("hud_title_text").getAsJsonArray("modifications");
        assertEquals(3, changes.size());
        assertEquals("remove", changes.get(0).getAsJsonObject().get("operation").getAsString());
        assertEquals("title_frame", changes.get(0).getAsJsonObject().get("control_name").getAsString());
        assertEquals("remove", changes.get(1).getAsJsonObject().get("operation").getAsString());
        assertEquals("subtitle_frame", changes.get(1).getAsJsonObject().get("control_name").getAsString());
        JsonObject insert = changes.get(2).getAsJsonObject();
        assertEquals("insert_back", insert.get("operation").getAsString());
        JsonArray frames = insert.getAsJsonArray("value");
        assertEquals(2, frames.size());
        JsonArray title = checkTitleFrame(frames.get(0).getAsJsonObject(), "title");
        JsonArray subtitle = checkTitleFrame(frames.get(1).getAsJsonObject(), "subtitle");
        JsonObject top = title.get(1).getAsJsonObject().getAsJsonObject("title");
        assertEquals("extra_large", top.get("font_size").getAsString());
        assertEquals(0, top.getAsJsonArray("offset").get(0).getAsInt());
        assertEquals(6 + JavaHudUi.TITLE_LIFT, top.getAsJsonArray("offset").get(1).getAsDouble());
        assertEquals(31, top.get("layer").getAsInt());
        assertEquals("('%.768s' * #hud_title_text_string)", top.getAsJsonArray("bindings").get(1)
                .getAsJsonObject().get("source_property_name").getAsString());
        assertEquals("(('%.768s' * #hud_title_text_string) = #hud_title_text_string)",
                title.get(0).getAsJsonObject().getAsJsonObject("title_background").getAsJsonArray("bindings")
                        .get(1).getAsJsonObject().get("source_property_name").getAsString());
        JsonObject sub = subtitle.get(1).getAsJsonObject().getAsJsonObject("subtitle");
        assertEquals("large", sub.get("font_size").getAsString());
        assertEquals(1, sub.getAsJsonArray("offset").get(0).getAsInt());
        assertEquals(19 + JavaHudUi.SUBTITLE_LIFT, sub.getAsJsonArray("offset").get(1).getAsDouble());
    }

    private static JsonArray checkTitleFrame(JsonObject wrapper, String name) {
        JsonObject frame = wrapper.getAsJsonObject("twilight_" + name + "_frame");
        assertEquals("panel", frame.get("type").getAsString());
        JsonArray controls = frame.getAsJsonArray("controls");
        assertEquals(3, controls.size());
        // Box and top label are the only siblings, as in Bedrock's frame; lower layers sit in a zero-size panel.
        assertTrue(controls.get(0).getAsJsonObject().has(name + "_background"));
        assertTrue(controls.get(1).getAsJsonObject().has(name));
        JsonObject lower = controls.get(2).getAsJsonObject().getAsJsonObject("twilight_" + name + "_layers");
        assertEquals(-1, lower.get("layer").getAsInt());
        JsonArray layers = lower.getAsJsonArray("controls");
        assertEquals(3, layers.size());
        for (int index = 0; index < 3; index++) {
            assertTrue(layers.get(index).getAsJsonObject().has("twilight_" + name + "_text_layer_" + (3 - index)));
        }
        return controls;
    }

    @Test
    void emptyAnchorsPreserveOutput() {
        assertEquals(JavaHudUi.hudScreen(Set.of(), Set.of()).toString(),
                JavaHudUi.hudScreen(Set.of(), Set.of(), Map.of()).toString());
    }

    @Test
    void anchorPanelsAndVanillaVisibility() {
        JsonObject root = JavaHudUi.hudScreen(Set.of(), Set.of(), Map.of(
                7, new double[]{35, 100, 2, 0.5, 0},
                2, new double[]{10, 25, -1, 1, 0}));
        JsonArray modifications = root.getAsJsonObject("root_panel").getAsJsonArray("modifications");
        assertEquals(1, modifications.size());
        JsonObject modification = modifications.get(0).getAsJsonObject();
        assertEquals("controls", modification.get("array_name").getAsString());
        assertEquals("insert_back", modification.get("operation").getAsString());
        JsonArray grids = modification.getAsJsonArray("value");
        assertEquals(1, grids.size());
        JsonObject grid = grids.get(0).getAsJsonObject().getAsJsonObject("twilight_hud_anchors");
        assertEquals("grid", grid.get("type").getAsString());
        assertEquals("boss_bars", grid.get("collection_name").getAsString());
        assertEquals("hud.twilight_hud_anchor_item", grid.get("grid_item_template").getAsString());
        assertEquals(JavaHudUi.HUD_ITEMS, grid.getAsJsonArray("grid_dimensions").get(1).getAsInt());
        JsonObject item = root.getAsJsonObject("twilight_hud_anchor_item");
        // The grid is as tall as its items: a full-screen grid of such items hangs the Bedrock client.
        assertEquals("0.008%", grid.getAsJsonArray("size").get(1).getAsString());
        assertEquals("12.5%", item.getAsJsonArray("size").get(1).getAsString());
        // All items together: under a tenth of a pixel on a 1080-pixel screen, so parts of one HUD stay aligned.
        assertTrue(JavaHudUi.HUD_ITEM_HEIGHT * JavaHudUi.HUD_ITEMS / 100 * 1080 < 0.1);
        JsonArray labels = item.getAsJsonArray("controls");
        int layers = LayerEncoding.HUD_LAYERS;
        assertEquals(2 * layers, labels.size());
        for (int layer = 0; layer < layers; layer++) {
            checkLabel(labels.get(layer).getAsJsonObject(), 2, layer, "10%", "2500000%", "top_middle", 40 - layers + layer, 1.0);
            checkLabel(labels.get(layers + layer).getAsJsonObject(), 7, layer, "35%", "10000000%", "bottom_middle",
                    40 + 2 * layers + layer, 0.5);
        }
        JsonArray bossChanges = root.getAsJsonObject("boss_name_panel").getAsJsonArray("modifications");
        JsonArray bossControls = bossChanges.get(1).getAsJsonObject().getAsJsonArray("value");
        boolean found = false;
        for (var element : bossControls) {
            JsonObject control = element.getAsJsonObject();
            if (control.has("boss_name")) {
                String bindings = control.getAsJsonObject("boss_name").getAsJsonArray("bindings").toString();
                assertTrue(bindings.contains(LayerEncoding.HIDDEN_BAR + LayerEncoding.HUD_ANCHOR));
                assertTrue(bindings.contains("not"));
                // One prefix test for HUD bars, not one per layered profile.
                assertEquals(2, bindings.split(java.util.regex.Pattern.quote("' * #bossName)"), -1).length - 1, bindings);
                found = true;
            }
        }
        assertTrue(found);
    }

    private static void checkLabel(JsonObject control, int id, int drawLayer, String x, String y, String anchor,
                                   int layer, double alpha) {
        JsonObject label = control.getAsJsonObject("twilight_hud_anchor_" + id + "_" + drawLayer);
        assertFalse(label.has("collection_index"));
        assertEquals("top_left", label.get("anchor_from").getAsString());
        assertEquals(anchor, label.get("anchor_to").getAsString());
        assertEquals(x, label.getAsJsonArray("offset").get(0).getAsString());
        assertEquals(y, label.getAsJsonArray("offset").get(1).getAsString());
        assertEquals(layer, label.get("layer").getAsInt());
        assertEquals(alpha, label.get("alpha").getAsDouble());
        assertFalse(label.get("shadow").getAsBoolean());
        assertFalse(label.get("localize").getAsBoolean());
        assertEquals("#bossName", label.get("text").getAsString());
        JsonArray bindings = label.getAsJsonArray("bindings");
        assertEquals(2, bindings.size());
        assertEquals("(not ((#bossName - '" + LayerEncoding.hudAnchor(id, drawLayer) + "') = #bossName))",
                bindings.get(1).getAsJsonObject().get("source_property_name").getAsString());
    }

    @Test
    void hudAnchorMarkers() {
        assertEquals("\u00a7o\u00a7r\u00a7m\u00a7r\u00a70\u00a7r", LayerEncoding.hudAnchor(0));
        assertEquals("\u00a7o\u00a7r\u00a7m\u00a7r\u00a7f\u00a7r", LayerEncoding.hudAnchor(15));
        assertNull(LayerEncoding.hudAnchor(-1));
        assertNull(LayerEncoding.hudAnchor(16));
        assertEquals(LayerEncoding.hudAnchor(4) + "\u00a7m\u00a7r\u00a73\u00a7r", LayerEncoding.hudAnchor(4, 3));
        assertNull(LayerEncoding.hudAnchor(4, LayerEncoding.HUD_LAYERS));
        assertNull(LayerEncoding.hudAnchor(16, 0));
        // No layer's marker contains another's.
        for (int a = 0; a < 16; a++) for (int l = 0; l < LayerEncoding.HUD_LAYERS; l++)
            for (int b = 0; b < 16; b++) for (int m = 0; m < LayerEncoding.HUD_LAYERS; m++)
                if (a != b || l != m) assertFalse(LayerEncoding.hudAnchor(a, l).contains(LayerEncoding.hudAnchor(b, m)));
    }
}
