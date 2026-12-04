/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.compiler.entity;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;

/**
 * Batch conversion of the ModelEngine and BetterModel models of one pack build (W6 P1). Models that cannot be entity models
 * stay in display mode and are listed in the manifest with one reason each; the pack gets one resource set per entity model.
 */
public final class EntityModels {
    /** Where the runtime finds the property layout of every model. */
    public static final String MANIFEST = "twilight/entity-models.json";

    public record Summary(int models, int entity, int display, Map<String, Integer> reasons, int bones, int animations,
                          long bytes, List<String> notices, List<String> fallbacks) {
        public String line() {
            return models + " models: " + entity + " as entity models, " + display + " stay in display mode"
                    + (reasons.isEmpty() ? "" : " (" + reasons + ")");
        }
    }

    public record Output(Map<String, byte[]> files, JsonObject manifest, Summary summary) {}

    private EntityModels() {}

    /** @param sources model key (provider and path) to bbmodel bytes, or null for a source that could not be read */
    public static Output build(String namespace, Map<String, byte[]> sources) {
        Map<String, byte[]> files = new LinkedHashMap<>();
        JsonArray models = new JsonArray();
        Map<String, Integer> reasons = new TreeMap<>();
        List<String> notices = new ArrayList<>();
        List<String> fallbacks = new ArrayList<>();
        int entity = 0, display = 0, bones = 0, animations = 0;
        long bytes = 0;
        for (Map.Entry<String, byte[]> source : new TreeMap<>(sources).entrySet()) {
            EntityModelConverter.Result result = source.getValue() == null
                    ? EntityModelConverter.unreadable(namespace, source.getKey())
                    : EntityModelConverter.convert(namespace, source.getKey(), source.getValue());
            models.add(result.manifest());
            if (result.entity()) {
                entity++;
                files.putAll(result.files());
                var stats = result.manifest().getAsJsonObject("stats");
                bones += stats.get("bones").getAsInt();
                animations += stats.get("animations").getAsInt();
                for (byte[] file : result.files().values()) bytes += file.length;
                result.notices().forEach(n -> notices.add(source.getKey() + ": " + n));
            } else {
                display++;
                reasons.merge(result.reason(), 1, Integer::sum);
                String message = source.getKey() + " stays in display mode: " + result.reason();
                fallbacks.add(message);
                notices.add(message);
            }
        }
        JsonObject manifest = new JsonObject();
        manifest.addProperty("version", 1);
        manifest.addProperty("namespace", namespace);
        manifest.add("models", models);
        files.put(MANIFEST, EntityModelConverter.JSON.toJson(manifest).getBytes(StandardCharsets.UTF_8));
        return new Output(files, manifest, new Summary(sources.size(), entity, display, reasons, bones, animations, bytes,
                notices, fallbacks));
    }
}
