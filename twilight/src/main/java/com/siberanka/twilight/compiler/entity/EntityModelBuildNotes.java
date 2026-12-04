/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.compiler.entity;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * What the administrator reads in the console about entity models after a build: how many models became Bedrock entities and,
 * for each one that stayed in display mode, why (the build report holds the same notices).
 */
public final class EntityModelBuildNotes {
    private static final int MAX_LISTED = 10;

    private EntityModelBuildNotes() {}

    /** The lines for the last build, empty when it built no entity models (display mode) or the report cannot be read. */
    public static List<String> lines(Path buildReport) {
        List<String> lines = new ArrayList<>();
        try {
            JsonObject report = JsonParser.parseString(Files.readString(buildReport, StandardCharsets.UTF_8)).getAsJsonObject();
            if (!report.has("entity_models")) return lines;
            JsonObject models = report.getAsJsonObject("entity_models");
            int entity = models.get("entity").getAsInt(), display = models.get("display").getAsInt();
            lines.add("Entity models: " + models.get("models").getAsInt() + " model(s) in the pack, " + entity
                    + " as Bedrock entity models, " + display + " in display mode"
                    + (display == 0 ? "." : ", for these reasons:"));
            if (display > 0 && report.has("notices")) {
                int listed = 0;
                for (JsonElement notice : report.getAsJsonArray("notices")) {
                    String text = notice.getAsString();
                    if (!text.contains(" stays in display mode: ")) continue;
                    if (++listed > MAX_LISTED) {
                        lines.add("  ... and " + (display - MAX_LISTED) + " more (build-report.json)");
                        break;
                    }
                    lines.add("  " + text);
                }
            }
        } catch (IOException | RuntimeException unreadable) {
            lines.clear();
        }
        return lines;
    }
}
