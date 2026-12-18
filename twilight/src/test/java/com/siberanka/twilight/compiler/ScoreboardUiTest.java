/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.compiler;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.siberanka.twilight.text.TextLayoutTable;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScoreboardUiTest {
    @Test
    void defaultWidthKeepsExistingOutput() {
        assertNull(ScoreboardUi.build("shown"));
        for (String mode : new String[]{"shown", "hidden", "java"}) {
            assertEquals(ScoreboardUi.build(mode), ScoreboardUi.build(mode, false));
        }
    }

    @Test
    void javaWidthRebuildsTheEntireSidebar() {
        JsonObject expected = JsonParser.parseString("""
                {
                  "namespace": "scoreboard",
                  "scoreboard_sidebar_player": {"max_size": [1000, 10]},
                  "twilight_sidebar_main": {
                    "type": "image", "texture": "textures/ui/Black", "alpha": "#alpha",
                    "size": ["100%cm + 4px", "100%c"], "anchor_from": "top_middle", "anchor_to": "top_middle",
                    "bindings": [{"binding_name": "#objective_background_opacity", "binding_name_override": "#alpha"}],
                    "controls": [{"title@scoreboard.twilight_sidebar_title": {}}, {"lists@scoreboard.twilight_sidebar_lists": {}}]
                  },
                  "twilight_sidebar_title": {
                    "type": "label", "size": ["default", 10], "max_size": [1000, 10],
                    "text": "#objective_sidebar_name", "bindings": [{"binding_name": "#objective_sidebar_name", "binding_type": "global"}],
                    "anchor_from": "top_middle", "anchor_to": "top_middle", "text_alignment": "center",
                    "locked_alpha": 1.0, "layer": 2, "color": "$objective_title_color", "localize": false
                  },
                  "twilight_sidebar_lists": {
                    "type": "panel", "anchor_from": "top_middle", "anchor_to": "top_middle",
                    "inherit_max_sibling_width": true, "offset": [0, 10], "size": ["100%c", "100%cm"],
                    "controls": [
                      {"players": {"type": "stack_panel", "orientation": "vertical", "anchor_from": "top_left", "anchor_to": "top_left",
                        "size": ["100%cm", "100%c"], "collection_name": "scoreboard_players",
                        "factory": {"name": "player_list_factory", "control_name": "scoreboard.scoreboard_sidebar_player"},
                        "bindings": [{"binding_name": "#scoreboard_sidebar_size", "binding_name_override": "#collection_length", "binding_type": "global"}]}},
                      {"horizontal_padding": {"type": "panel", "size": [10, "100%c"]}},
                      {"scores": {"type": "stack_panel", "orientation": "vertical", "anchor_from": "top_right", "anchor_to": "top_right",
                        "size": ["100%cm", "100%c"], "use_child_anchors": true, "collection_name": "scoreboard_scores",
                        "factory": {"name": "player_score_factory", "control_name": "scoreboard.scoreboard_sidebar_score"},
                        "bindings": [{"binding_name": "#scoreboard_sidebar_size", "binding_name_override": "#collection_length", "binding_type": "global"}]}}
                    ]
                  },
                  "scoreboard_sidebar": {"modifications": [
                    {"array_name": "controls", "operation": "remove", "control_name": "main"},
                    {"array_name": "controls", "operation": "insert_front", "value": [{"main@scoreboard.twilight_sidebar_main": {}}]}
                  ]}
                }
                """).getAsJsonObject();
        assertEquals(expected, ScoreboardUi.build("shown", true));
    }

    @Test
    void javaWidthRetainsJavaScoreVisibility() {
        JsonArray bindings = ScoreboardUi.build("java", true)
                .getAsJsonObject("scoreboard_sidebar_score").getAsJsonArray("bindings");
        assertEquals(3, bindings.size());
        assertEquals("#player_score_sidebar", bindings.get(0).getAsJsonObject().get("binding_name").getAsString());
        assertEquals("#objective_sidebar_name", bindings.get(1).getAsJsonObject().get("binding_name").getAsString());
        assertEquals("#visible", bindings.get(2).getAsJsonObject().get("target_property_name").getAsString());
        assertEquals("(not ((('%.9s' * #objective_sidebar_name) = '\u00a7o\u00a7k\u00a7r') or "
                + "(('%.12s' * #objective_sidebar_name) = '\u00a7r\u00a7o\u00a7k\u00a7r')))",
                bindings.get(2).getAsJsonObject().get("source_property_name").getAsString());
    }

    @Test
    void shownWritesNoFile() {
        assertNull(ScoreboardUi.build("shown"));
        assertNull(ScoreboardUi.build("anything"));
    }

    @Test
    void hiddenHidesTheScoreLabel() {
        JsonObject root = ScoreboardUi.build("hidden");
        assertEquals("scoreboard", root.get("namespace").getAsString());
        assertFalse(root.getAsJsonObject("scoreboard_sidebar_score").get("visible").getAsBoolean());
    }

    @Test
    void javaKeepsTheScoreBindingAndHidesMarkedObjectives() {
        JsonArray bindings = ScoreboardUi.build("java").getAsJsonObject("scoreboard_sidebar_score").getAsJsonArray("bindings");
        assertEquals(3, bindings.size());
        JsonObject score = bindings.get(0).getAsJsonObject();
        assertEquals("#player_score_sidebar", score.get("binding_name").getAsString());
        assertEquals("collection", score.get("binding_type").getAsString());
        assertEquals("scoreboard_scores", score.get("binding_collection_name").getAsString());
        JsonObject objective = bindings.get(1).getAsJsonObject();
        assertEquals("#objective_sidebar_name", objective.get("binding_name").getAsString());
        assertEquals("global", objective.get("binding_type").getAsString());
        JsonObject view = bindings.get(2).getAsJsonObject();
        assertEquals("#visible", view.get("target_property_name").getAsString());
        // The marker is nine UTF-8 bytes (three section signs of two bytes plus three ASCII letters): §o§k§r.
        assertEquals("(not ((('%.9s' * #objective_sidebar_name) = '\u00a7o\u00a7k\u00a7r') or "
                + "(('%.12s' * #objective_sidebar_name) = '\u00a7r\u00a7o\u00a7k\u00a7r')))",
                view.get("source_property_name").getAsString());
    }

    @Test
    void layoutTableCarriesTheJavaModeOnlyWhenOn() {
        TextLayoutTable plain = new TextLayoutTable(Map.of(), 0xE000, 0);
        assertFalse(plain.toJson().has("scoreboard_numbers"));
        TextLayoutTable java = plain.withScoreboardNumbersJava(true);
        assertEquals("java", java.toJson().get("scoreboard_numbers").getAsString());
        assertTrue(TextLayoutTable.fromJson(java.toJson()).scoreboardNumbersJava());
        assertFalse(TextLayoutTable.fromJson(plain.toJson()).scoreboardNumbersJava());
        assertTrue(java.withContainerOrigin(TextLayoutTable.ORIGIN).scoreboardNumbersJava());
    }
}
