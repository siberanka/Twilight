/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.compiler;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.util.Optional;

/** Bedrock vanilla language keys of Java items (vanilla-item-names.json: a key is listed only when its Bedrock en_US text equals the Java en_us name). */
final class VanillaItemNames {
    private static final JsonObject KEYS = load();

    private static JsonObject load() {
        try (var input = VanillaItemNames.class.getResourceAsStream("/vanilla-item-names.json")) {
            if (input == null) return new JsonObject();
            return JsonParser.parseReader(new InputStreamReader(input, StandardCharsets.UTF_8))
                    .getAsJsonObject().getAsJsonObject("keys");
        } catch (Exception invalid) {
            return new JsonObject();
        }
    }

    static Optional<String> key(String javaItemId) {
        var value = KEYS.get(javaItemId);
        return value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()
                ? Optional.of(value.getAsString()) : Optional.empty();
    }

    private VanillaItemNames() {}
}
