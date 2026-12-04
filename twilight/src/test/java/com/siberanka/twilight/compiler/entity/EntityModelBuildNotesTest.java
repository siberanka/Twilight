/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.compiler.entity;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class EntityModelBuildNotesTest {
    @TempDir Path dir;

    private Path report(String json) throws IOException {
        Path file = dir.resolve("build-report.json");
        Files.writeString(file, json, StandardCharsets.UTF_8);
        return file;
    }

    @Test void listsEveryModelThatStaysInDisplayModeWithItsReason() throws IOException {
        var lines = EntityModelBuildNotes.lines(report("{\"entity_models\":{\"models\":8,\"entity\":7,\"display\":1,"
                + "\"fallbacks\":[\"bettermodel/blue_wizard.bbmodel stays in display mode: expression-keyframes\"]},"
                + "\"notices\":[\"unrelated stays in display mode: misleading\"]}"));
        assertEquals(2, lines.size());
        assertTrue(lines.get(0).contains("8 model(s)") && lines.get(0).contains("7 as Bedrock entity models") && lines.get(0).contains("1 in display mode"));
        assertTrue(lines.get(1).contains("blue_wizard") && lines.get(1).contains("expression-keyframes"));
    }

    @Test void allModelsAsEntitiesNeedOnlyTheSummary() throws IOException {
        var lines = EntityModelBuildNotes.lines(report("{\"entity_models\":{\"models\":2,\"entity\":2,\"display\":0},\"notices\":[]}"));
        assertEquals(1, lines.size());
        assertTrue(lines.get(0).endsWith("0 in display mode."));
    }

    @Test void displayModeBuildsAndBrokenReportsSayNothing() throws IOException {
        assertTrue(EntityModelBuildNotes.lines(report("{\"notices\":[]}")).isEmpty());
        assertTrue(EntityModelBuildNotes.lines(report("not json")).isEmpty());
        assertTrue(EntityModelBuildNotes.lines(dir.resolve("missing.json")).isEmpty());
    }

    @Test void longListsAreCut() throws IOException {
        StringBuilder notices = new StringBuilder();
        for (int i = 0; i < 25; i++) notices.append(i == 0 ? "" : ",").append("\"m").append(i).append(" stays in display mode: mesh-element\"");
        var lines = EntityModelBuildNotes.lines(report("{\"entity_models\":{\"models\":25,\"entity\":0,\"display\":25,\"fallbacks\":[" + notices + "]}}"));
        assertEquals(1 + 10 + 1, lines.size());
        assertTrue(lines.getLast().contains("15 more"));
    }

    @Test void unreadableSourcesCountAsDisplayModels() {
        var sources = new java.util.LinkedHashMap<String, byte[]>();
        sources.put("bettermodel/unreadable.bbmodel", null);
        var result = EntityModels.build("", sources);
        assertEquals(1, result.summary().models());
        assertEquals(1, result.summary().display());
        assertEquals(java.util.Map.of("unreadable", 1), result.summary().reasons());
        assertEquals("bettermodel/unreadable.bbmodel stays in display mode: unreadable", result.summary().fallbacks().getFirst());
    }
}
