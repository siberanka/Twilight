/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.compiler.entity;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.nio.charset.StandardCharsets;
import java.util.LinkedHashMap;
import java.util.Map;

/**
 * Bedrock looks up text keys named after an entity's identifier: the hint shown while riding it
 * ({@code action.hint.exit.<identifier>}) and its name. A custom entity has neither in any vanilla language file, so the client
 * would draw the raw key. The pack gets both for every entity model, in {@code texts/en_US.lang} and in every other language
 * file the pack already has (a player whose language the pack does not list falls back to English).
 */
public final class EntityModelLanguage {
    private EntityModelLanguage() {}

    /** Adds the keys of the entity models listed in {@code manifest} to the language files of {@code packFiles}. */
    public static void add(Map<String, byte[]> packFiles, JsonObject manifest) {
        Map<String, String> keys = new LinkedHashMap<>();
        if (manifest.has("models") && manifest.get("models").isJsonArray()) {
            for (JsonElement element : manifest.getAsJsonArray("models")) {
                if (!element.isJsonObject()) continue;
                JsonObject model = element.getAsJsonObject();
                if (!model.has("id") || !model.has("mode") || !"entity".equals(model.get("mode").getAsString())) continue;
                String id = model.get("id").getAsString();
                String name = model.has("name") ? model.get("name").getAsString() : id;
                keys.put("action.hint.exit." + id, "Sneak to dismount");
                keys.put("entity." + id + ".name", name.replace("\n", " ").replace('=', '-'));
            }
        }
        if (keys.isEmpty()) return;
        java.util.Set<String> files = new java.util.TreeSet<>();
        files.add("texts/en_US.lang");
        for (String path : packFiles.keySet()) {
            if (path.startsWith("texts/") && path.endsWith(".lang")) files.add(path);
        }
        for (String path : files) {
            String existing = packFiles.containsKey(path) ? new String(packFiles.get(path), StandardCharsets.UTF_8) : "";
            StringBuilder text = new StringBuilder(existing);
            if (!existing.isEmpty() && !existing.endsWith("\n")) text.append('\n');
            for (Map.Entry<String, String> key : keys.entrySet()) {
                if (existing.startsWith(key.getKey() + "=") || existing.contains("\n" + key.getKey() + "=")) continue;
                text.append(key.getKey()).append('=').append(key.getValue()).append("\t#\n");
            }
            packFiles.put(path, text.toString().getBytes(StandardCharsets.UTF_8));
        }
    }
}
