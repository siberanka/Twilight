/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.compiler;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.siberanka.twilight.text.TextLayoutTable;
import org.junit.jupiter.api.Test;

import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class ScoreboardUiTest {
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
