/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.compiler;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.siberanka.twilight.text.LayerEncoding;
import com.siberanka.twilight.text.TextLayoutTable;

final class ScoreboardUi {
    static JsonObject build(String mode) {
        if (!"hidden".equals(mode) && !"java".equals(mode)) return null;
        JsonObject root = new JsonObject();
        root.addProperty("namespace", "scoreboard");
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
        return root;
    }

    private static String prefixIs(String prefix) {
        return "(('%." + LayerEncoding.bytes(prefix) + "s' * #objective_sidebar_name) = '" + prefix + "')";
    }
}
