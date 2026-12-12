/*
 * Copyright (c) 2026 siberanka.
 * Licensed under the Twilight License (PolyForm Noncommercial 1.0.0 with additional terms); see LICENSE.
 */
package com.siberanka.twilight.compiler;

import com.siberanka.twilight.config.TwilightConfig;
import com.siberanka.twilight.source.ContentSource;
import com.siberanka.twilight.source.CustomItemDescriptor;
import com.siberanka.twilight.source.ResourceIndex;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;

import static org.junit.jupiter.api.Assertions.*;

class ItemCandidateCollectorTest {
    @TempDir Path root;

    private void write(String path, String content) throws Exception {
        Path file = root.resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }

    private ResourceIndex index() throws Exception {
        return ResourceIndex.build(List.of(new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, root, 1)),
                new TwilightConfig(false, true, false, false, 40, 100, 10_000_000, 1000, false, false, List.of(),
                        "auto", false, false, 3));
    }

    @Test void invalidDefinitionDoesNotStopOtherItems() throws Exception {
        write("assets/demo/items/good.json", "{\"model\":{\"type\":\"model\",\"model\":\"demo:item/good\"}}");
        write("assets/demo/items/bad.json", "{\"model\":{\"type\":\"minecraft:bundle/selected_item\"}}");
        try (ResourceIndex index = index()) {
            var collector = new ItemCandidateCollector(index);
            var items = List.of(new CustomItemDescriptor("test", "minecraft:paper", Optional.of("demo:good"), OptionalInt.empty(), "good"),
                    new CustomItemDescriptor("test", "minecraft:stick", Optional.of("demo:bad"), OptionalInt.empty(), "bad"));
            var candidates = collector.collect(items);
            assertEquals(1, candidates.size());
            assertEquals("minecraft:paper", candidates.getFirst().baseItem());
            assertEquals(1, collector.problems().size());
            assertTrue(collector.problems().getFirst().contains("demo:bad"));
        }
    }

    @Test void malformedLegacyFileDoesNotStopOtherFiles() throws Exception {
        write("assets/minecraft/models/item/stick.json", "{");
        write("assets/minecraft/models/item/paper.json", "{\"overrides\":[{\"predicate\":{\"custom_model_data\":1},\"model\":\"demo:item/paper\"}]}");
        try (ResourceIndex index = index()) {
            var collector = new ItemCandidateCollector(index);
            var candidates = collector.collect(List.of());
            assertEquals(1, candidates.size());
            assertEquals("minecraft:paper", candidates.getFirst().baseItem());
            assertEquals(1, collector.problems().size());
            assertTrue(collector.problems().getFirst().contains("stick.json"));
        }
    }

    @Test void malformedOverrideDoesNotStopOtherOverrides() throws Exception {
        write("assets/minecraft/models/item/paper.json", "{\"overrides\":[{\"predicate\":{\"custom_model_data\":\"bad\"},\"model\":\"demo:item/bad\"},{\"predicate\":{\"custom_model_data\":2},\"model\":\"demo:item/good\"}]}");
        try (ResourceIndex index = index()) {
            var collector = new ItemCandidateCollector(index);
            var candidates = collector.collect(List.of());
            assertEquals(1, candidates.size());
            assertEquals(List.of("demo:item/good"), candidates.getFirst().visualModels());
            assertEquals(1, collector.problems().size());
        }
    }
}
