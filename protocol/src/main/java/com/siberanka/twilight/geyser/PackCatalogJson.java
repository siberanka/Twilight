/* Copyright (c) 2026 siberanka. Twilight License, see LICENSE. */
package com.siberanka.twilight.geyser;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.google.gson.stream.JsonReader;
import java.io.IOException;
import java.io.StringReader;
import java.nio.charset.StandardCharsets;
import java.util.zip.ZipFile;

/** Reads a pack-local JSON catalog with a limit on actual expanded bytes. */
public final class PackCatalogJson {
    private static final int MAX_DEPTH = 64;

    private PackCatalogJson() {}

    public static JsonObject read(ZipFile zip, String path, int maxBytes) throws IOException {
        var entry = zip.getEntry(path);
        if (entry == null) return null;
        if (entry.getSize() > maxBytes) throw new IOException("Pack catalog exceeds the size limit: " + path);
        try (var input = zip.getInputStream(entry)) {
            byte[] bytes = input.readNBytes(maxBytes + 1);
            if (bytes.length > maxBytes) throw new IOException("Pack catalog exceeds the size limit: " + path);
            String json = new String(bytes, StandardCharsets.UTF_8);
            validateDepth(json);
            return JsonParser.parseString(json).getAsJsonObject();
        } catch (RuntimeException malformed) {
            throw new IOException("Invalid pack catalog: " + path, malformed);
        }
    }

    private static void validateDepth(String json) throws IOException {
        try (JsonReader reader = new JsonReader(new StringReader(json))) {
            int depth = 0;
            while (true) {
                switch (reader.peek()) {
                    case BEGIN_ARRAY, BEGIN_OBJECT -> {
                        if (++depth > MAX_DEPTH) throw new IOException("Pack catalog exceeds the JSON nesting limit");
                        if (reader.peek() == com.google.gson.stream.JsonToken.BEGIN_ARRAY) reader.beginArray();
                        else reader.beginObject();
                    }
                    case END_ARRAY -> { reader.endArray(); depth--; }
                    case END_OBJECT -> { reader.endObject(); depth--; }
                    case NAME -> reader.nextName();
                    case END_DOCUMENT -> { return; }
                    default -> reader.skipValue();
                }
            }
        }
    }
}
