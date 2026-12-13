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

    @Test void craftEngineYieldFiltersTheExtensionsItemsFromEverySource() throws Exception {
        write("assets/default/items/topaz.json", "{\"model\":{\"type\":\"model\",\"model\":\"default:item/topaz\"}}");
        write("assets/default/items/other.json", "{\"model\":{\"type\":\"model\",\"model\":\"default:item/other\"}}");
        var items = List.of(
                new CustomItemDescriptor("CraftEngine", "minecraft:paper", Optional.of("default:topaz"), OptionalInt.empty(), "topaz"),
                new CustomItemDescriptor("CraftEngine", "minecraft:stick", Optional.of("default:other"), OptionalInt.empty(), "other"),
                new CustomItemDescriptor("recipe", "minecraft:paper", Optional.of("default:topaz"), OptionalInt.empty(), "topaz"),
                new CustomItemDescriptor("ItemsAdder", "minecraft:stick", Optional.of("default:other"), OptionalInt.empty(), "other"));
        try (ResourceIndex index = index()) {
            var selected = new com.siberanka.twilight.conflicts.Conflicts.CraftEngineYield(true, true, false, false, false,
                    java.util.Set.of("minecraft:paper|default:topaz"), java.util.Set.of(), java.util.Set.of(), "");
            var collector = new ItemCandidateCollector(index).withCraftEngineYield(selected);
            var candidates = collector.collect(items);
            // CraftEngine's own entry and the same item found as a recipe result both stay with the extension.
            assertEquals(1, candidates.size());
            assertEquals("minecraft:stick", candidates.get(0).baseItem());
            assertEquals(2, collector.yieldedItems());
            var all = new com.siberanka.twilight.conflicts.Conflicts.CraftEngineYield(true, true, false, false, false,
                    java.util.Set.of(), java.util.Set.of(), java.util.Set.of(), "");
            var provider = new ItemCandidateCollector(index).withCraftEngineYield(all);
            // Without the extension's key list only CraftEngine's registry items are left to it.
            var kept = provider.collect(items);
            assertEquals(2, kept.size());
            assertTrue(kept.stream().noneMatch(item -> item.source().equals("CraftEngine")));
            assertEquals(2, provider.yieldedItems());
        }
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
