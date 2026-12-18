/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.compiler;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.siberanka.twilight.text.LayerEncoding;
import com.siberanka.twilight.text.TextLayoutTable;

final class ScoreboardUi {
    /** Builds the scoreboard overrides with the default sidebar width. */
    static JsonObject build(String mode) {
        return build(mode, false);
    }

    /** Builds the scoreboard overrides for the selected sidebar width. */
    static JsonObject build(String mode, boolean javaWidth) {
        if (!"hidden".equals(mode) && !"java".equals(mode) && !javaWidth) return null;
        JsonObject root = new JsonObject();
        root.addProperty("namespace", "scoreboard");
        if ("hidden".equals(mode) || "java".equals(mode)) {
            JsonObject score = new JsonObject();
            if ("hidden".equals(mode)) {
                score.addProperty("visible", false);
            } else {
                JsonArray bindings = new JsonArray();
                JsonObject collection = new JsonObject();
                collection.addProperty("binding_name", "#player_score_sidebar");
                collection.addProperty("binding_type", "collection");
                collection.addProperty("binding_collection_name", "scoreboard_scores");
                bindings.add(collection);
                JsonObject objective = new JsonObject();
                objective.addProperty("binding_name", "#objective_sidebar_name");
                objective.addProperty("binding_type", "global");
                bindings.add(objective);
                JsonObject visible = new JsonObject();
                visible.addProperty("binding_type", "view");
                visible.addProperty("source_property_name", "(not (" + prefixIs(TextLayoutTable.SCOREBOARD_NUMBERS_HIDDEN)
                        + " or " + prefixIs(LayerEncoding.CLIENT_PREFIX + TextLayoutTable.SCOREBOARD_NUMBERS_HIDDEN) + "))");
                visible.addProperty("target_property_name", "#visible");
                bindings.add(visible);
                score.add("bindings", bindings);
            }
            root.add("scoreboard_sidebar_score", score);
        }
        if (javaWidth) {
            JsonObject width = JsonParser.parseString("""
                    {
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
            width.entrySet().forEach(entry -> root.add(entry.getKey(), entry.getValue()));
        }
        return root;
    }

    private static String prefixIs(String prefix) {
        return "(('%." + LayerEncoding.bytes(prefix) + "s' * #objective_sidebar_name) = '" + prefix + "')";
    }
}
