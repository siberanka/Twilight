/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.datapack;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class FunctionTagsTest {
    @Test
    void simpleAndNested() {
        FunctionTags.Result result = FunctionTags.resolve(Map.of(
                "demo:a", "{\"values\":[\"demo:f1\",\"#demo:b\",\"demo:f1\"]}",
                "demo:b", "{\"values\":[\"f2\"]}"), Set.of("demo:f1", "minecraft:f2"));
        assertEquals(Map.of("demo:a", List.of("demo:f1", "minecraft:f2"),
                "demo:b", List.of("minecraft:f2")), result.tags());
        assertEquals(List.of(), result.problems());
    }

    @Test
    void optionalEntries() {
        FunctionTags.Result result = FunctionTags.resolve(Map.of("demo:a",
                "{\"values\":[{\"id\":\"demo:gone\",\"required\":false},\"demo:f1\"]}"), Set.of("demo:f1"));
        assertEquals(Map.of("demo:a", List.of("demo:f1")), result.tags());
        assertEquals(List.of(), result.problems());
    }

    @Test
    void missingRequiredFails() {
        FunctionTags.Result result = FunctionTags.resolve(Map.of("demo:a", "{\"values\":[\"demo:gone\"]}"), Set.of());
        assertEquals(Map.of(), result.tags());
        assertEquals(List.of("demo:a: missing demo:gone"), result.problems());
    }

    @Test
    void cycleFails() {
        FunctionTags.Result result = FunctionTags.resolve(Map.of("demo:a", "{\"values\":[\"#demo:b\"]}",
                "demo:b", "{\"values\":[\"#demo:a\"]}"), Set.of());
        assertEquals(Map.of(), result.tags());
        assertTrue(result.problems().containsAll(List.of("demo:a: cycle", "demo:b: cycle")));
    }

    @Test
    void invalidJsonAndEntries() {
        FunctionTags.Result result = FunctionTags.resolve(Map.of("demo:a", "not json",
                "demo:b", "{\"values\":[1]}", "demo:c", "{\"values\":[\"Bad:Id\"]}"), Set.of());
        assertEquals(Map.of(), result.tags());
        assertEquals(List.of("demo:a: invalid", "demo:b: invalid", "demo:c: invalid"), result.problems());
    }

    @Test
    void limit() {
        Map<String, String> files = new HashMap<>();
        for (int index = 0; index < 4097; index++) {
            files.put("demo:t" + index, "{\"values\":[]}");
        }
        FunctionTags.Result result = FunctionTags.resolve(files, Set.of());
        assertEquals(4096, result.tags().size());
        assertEquals(List.of("tag limit"), result.problems());
    }
}
