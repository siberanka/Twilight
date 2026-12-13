/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.compiler;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.siberanka.twilight.config.TwilightConfig;
import com.siberanka.twilight.source.ContentSource;
import com.siberanka.twilight.source.CustomItemDescriptor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.OptionalDouble;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class BedrockPackCompilerDatapackTest {
    @TempDir Path root;
    private String baseItem = "minecraft:cookie";
    private Set<BedrockPackCompiler.ExperimentalFeature> extraFeatures = Set.of();

    private CustomItemDescriptor liveUse() {
        var use = new CustomItemDescriptor.Use(OptionalDouble.of(1000000), Optional.of("none"), OptionalInt.of(4),
                OptionalDouble.of(2.4), true, true, true);
        return new CustomItemDescriptor("test", baseItem, Optional.of("demo:food"), OptionalInt.empty(), "Food",
                Optional.empty(), Optional.of(use));
    }

    @Test void writesLiveUseComponents() throws Exception {
        var result = compile("live-use", "", "", false, false, List.of(liveUse()), false);
        assertEquals(json("{\"minecraft:consumable\":{\"consume_seconds\":1000000,\"animation\":\"none\"},"
                + "\"minecraft:food\":{\"nutrition\":4,\"saturation\":2.4,\"can_always_eat\":true}}"),
                definition(result).getAsJsonObject("components"));
    }

    @Test void emptyUseLeavesMappingBytesUnchanged() throws Exception {
        var old = new CustomItemDescriptor("test", baseItem, Optional.of("demo:food"), OptionalInt.empty(), "Food");
        var empty = new CustomItemDescriptor("test", baseItem, Optional.of("demo:food"), OptionalInt.empty(), "Food",
                Optional.empty(), Optional.empty());
        var first = compile("old-constructor", "", "", false, false, List.of(old), false);
        var second = compile("empty-use", "", "", false, false, List.of(empty), false);
        assertArrayEquals(Files.readAllBytes(mapping(first)), Files.readAllBytes(mapping(second)));
    }

    @Test void liveItemReplacesAmbiguousDatapackDecisions() throws Exception {
        // A provider item and a datapack item share the selector: the datapack's components may not describe the
        // provider's item, so they are dropped as before and the live item's own components are written.
        var result = compile("live-use-decision", "\"minecraft:food\":{\"nutrition\":3,\"saturation\":1},"
                + "\"!minecraft:consumable\":{}", "", false, true, List.of(liveUse()), true);
        assertEquals(json("{\"minecraft:consumable\":{\"consume_seconds\":1000000,\"animation\":\"none\"},"
                + "\"minecraft:food\":{\"nutrition\":4,\"saturation\":2.4,\"can_always_eat\":true}}"),
                definition(result).getAsJsonObject("components"));
        assertTrue(notices(result).contains("datapack discovery: ambiguous minecraft:cookie|demo:food live item"));
    }

    private static final String VALUES = """
            "minecraft:food":{"nutrition":5,"saturation":1.5,"can_always_eat":true},
            "minecraft:consumable":{"consume_seconds":2,"animation":"drink"},
            "minecraft:use_effects":{"speed_multiplier":0.5,"can_sprint":true},
            "minecraft:enchantment_glint_override":true,"minecraft:max_stack_size":16
            """;

    @Test void writesValidValuesAfterPoolOverridesEntry() throws Exception {
        var result = compile("valid", "\"minecraft:food\":{\"nutrition\":3,\"saturation\":1}", VALUES, false, true, List.of(), true);
        assertEquals(json("""
                {"minecraft:food":{"nutrition":5,"saturation":1.5,"can_always_eat":true},
                 "minecraft:consumable":{"consume_seconds":2.0,"animation":"drink"},
                 "minecraft:use_effects":{"speed_multiplier":0.5},
                 "minecraft:enchantment_glint_override":true,"minecraft:max_stack_size":16}
                """), definition(result).getAsJsonObject("components"));
    }

    @Test void writesDefaultsAndRemoval() throws Exception {
        var result = compile("defaults", "\"minecraft:consumable\":{},\"!minecraft:food\":{}", "", false, true, List.of(), true);
        assertEquals(json("{\"minecraft:consumable\":{\"consume_seconds\":1.6,\"animation\":\"eat\"},\"!minecraft:food\":{}}"),
                definition(result).getAsJsonObject("components"));
    }

    @Test void skipsUnsupportedValuesWithNotices() throws Exception {
        checkRejected("animation", "\"minecraft:consumable\":{\"animation\":\"toot_horn\"}", "unsupported", "minecraft:consumable");
        checkRejected("seconds", "\"minecraft:consumable\":{\"consume_seconds\":0}", "unsupported", "minecraft:consumable");
        checkRejected("saturation", "\"minecraft:food\":{\"nutrition\":3,\"saturation\":-1}", "unsupported", "minecraft:food");
        checkRejected("stack", "\"minecraft:max_stack_size\":100", "unsupported", "minecraft:max_stack_size");
    }

    @Test void skipsInvalidValuesWithNotices() throws Exception {
        checkRejected("fraction", "\"minecraft:food\":{\"nutrition\":2.5,\"saturation\":1}", "invalid", "minecraft:food");
        checkRejected("missing", "\"minecraft:food\":{\"nutrition\":3}", "invalid", "minecraft:food");
        checkRejected("glint", "\"minecraft:enchantment_glint_override\":\"yes\"", "invalid", "minecraft:enchantment_glint_override");
    }

    @Test void skipsConditionalDisagreement() throws Exception {
        var result = compile("conditional", "", "\"minecraft:food\":{\"nutrition\":5,\"saturation\":1}", true, true, List.of(), true);
        assertFalse(definition(result).has("components"));
        assertTrue(notices(result).contains("datapack discovery: ambiguous minecraft:cookie|demo:food minecraft:food"), notices(result).toString());
    }

    @Test void skipsComponentsForLiveItemConflict() throws Exception {
        var item = new CustomItemDescriptor("test", "minecraft:cookie", Optional.of("demo:food"), OptionalInt.empty(), "Food");
        var result = compile("live", "\"minecraft:food\":{\"nutrition\":3,\"saturation\":1}", "", false, true, List.of(item), true);
        assertFalse(definition(result).has("components"));
        assertTrue(notices(result).contains("datapack discovery: ambiguous minecraft:cookie|demo:food live item"), notices(result).toString());
    }

    @Test void discoveryOffLeavesMappingBytesUnchanged() throws Exception {
        var item = new CustomItemDescriptor("test", "minecraft:cookie", Optional.of("demo:food"), OptionalInt.empty(), "Food");
        var withLoot = compile("off-loot", "\"minecraft:food\":{\"nutrition\":3,\"saturation\":1}", VALUES, false, false, List.of(item), true);
        var withoutLoot = compile("off-empty", "", "", false, false, List.of(item), false);
        byte[] first = Files.readAllBytes(mapping(withLoot));
        assertArrayEquals(first, Files.readAllBytes(mapping(withoutLoot)));
        assertFalse(definition(withLoot).has("components"));
    }

    @Test void horseArmourStackSizeConflictKeepsCompilerValue() throws Exception {
        baseItem = "minecraft:iron_horse_armor";
        extraFeatures = Set.of(BedrockPackCompiler.ExperimentalFeature.HORSE_ARMOR_SLOTS);
        var result = compile("horse-16", "\"minecraft:max_stack_size\":16", "", false, true, List.of(), true);
        assertEquals(1, definition(result).getAsJsonObject("components").get("minecraft:max_stack_size").getAsInt());
        assertTrue(notices(result).contains("datapack discovery: ambiguous minecraft:iron_horse_armor|demo:food minecraft:max_stack_size"),
                notices(result).toString());
    }

    @Test void horseArmourEqualStackSizeHasNoNotice() throws Exception {
        baseItem = "minecraft:iron_horse_armor";
        extraFeatures = Set.of(BedrockPackCompiler.ExperimentalFeature.HORSE_ARMOR_SLOTS);
        var result = compile("horse-1", "\"minecraft:max_stack_size\":1", "", false, true, List.of(), true);
        assertEquals(json("{\"minecraft:max_stack_size\":1}"), definition(result).getAsJsonObject("components"));
        assertTrue(notices(result).stream().noneMatch(notice -> notice.contains("max_stack_size")), notices(result).toString());
    }

    @Test void horseArmourStackSizeRemovalConflictKeepsCompilerValue() throws Exception {
        baseItem = "minecraft:iron_horse_armor";
        extraFeatures = Set.of(BedrockPackCompiler.ExperimentalFeature.HORSE_ARMOR_SLOTS);
        var result = compile("horse-remove", "\"!minecraft:max_stack_size\":{}", "", false, true, List.of(), true);
        assertEquals(json("{\"minecraft:max_stack_size\":1}"), definition(result).getAsJsonObject("components"));
        assertTrue(notices(result).contains("datapack discovery: ambiguous minecraft:iron_horse_armor|demo:food minecraft:max_stack_size"),
                notices(result).toString());
    }

    @Test void horseArmourWithoutSlotSwitchTakesDatapackStackSize() throws Exception {
        baseItem = "minecraft:iron_horse_armor";
        var result = compile("horse-plain", "\"minecraft:max_stack_size\":16", "", false, true, List.of(), true);
        assertEquals(json("{\"minecraft:max_stack_size\":16}"), definition(result).getAsJsonObject("components"));
    }

    private static List<String> notices(BuildResult result) throws Exception {
        List<String> notices = new java.util.ArrayList<>();
        for (var notice : com.google.gson.JsonParser.parseString(Files.readString(result.outputDirectory()
                .resolve("build-report.json"))).getAsJsonObject().getAsJsonArray("notices")) notices.add(notice.getAsString());
        return notices;
    }

    private void checkRejected(String label, String component, String reason, String name) throws Exception {
        var result = compile(label, component, "", false, true, List.of(), true);
        assertFalse(definition(result).has("components"));
        assertTrue(notices(result).contains("datapack discovery: " + reason + " minecraft:cookie|demo:food " + name), notices(result).toString());
    }

    private BuildResult compile(String label, String entry, String pool, boolean conditional, boolean discovery,
                                List<CustomItemDescriptor> items, boolean lootPresent) throws Exception {
        Path base = root.resolve(label);
        Path resources = base.resolve("resources");
        Path definitions = resources.resolve("assets/demo/items");
        Path models = resources.resolve("assets/demo/models/item");
        Path textures = resources.resolve("assets/demo/textures/item");
        Path datapack = base.resolve("datapack");
        Path loot = datapack.resolve("data/demo/loot_table");
        for (Path directory : List.of(definitions, models, textures, loot)) Files.createDirectories(directory);
        Files.writeString(definitions.resolve("food.json"), "{\"model\":{\"type\":\"minecraft:model\",\"model\":\"demo:item/food\"}}");
        Files.writeString(models.resolve("food.json"), "{\"parent\":\"minecraft:item/generated\",\"textures\":{\"layer0\":\"demo:item/food\"}}");
        var sprite = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        sprite.setRGB(8, 8, 0xff335577);
        ImageIO.write(sprite, "png", textures.resolve("food.png").toFile());
        if (lootPresent) {
            String entryComponents = "\"minecraft:item_model\":\"demo:food\"" + (entry.isEmpty() ? "" : "," + entry);
            String poolFunction = pool.isEmpty() ? "" : ",\"functions\":[{\"function\":\"minecraft:set_components\",\"components\":{" + pool + "}"
                    + (conditional ? ",\"conditions\":[{\"condition\":\"minecraft:random_chance\",\"chance\":0.5}]" : "") + "}]";
            Files.writeString(loot.resolve("food.json"), "{\"pools\":[{\"rolls\":1,\"entries\":[{\"type\":\"minecraft:item\",\"name\":\"" + baseItem + "\",\"functions\":[{\"function\":\"minecraft:set_components\",\"components\":{" + entryComponents + "}}]}]" + poolFunction + "}]}");
        }
        TwilightConfig config = new TwilightConfig(false, true, false, false, 1, 1, 64 * 1024 * 1024L,
                20_000, false, false, List.of(), "", false, false, 0);
        var compiler = new BedrockPackCompiler(base.resolve("output"), config);
        var features = new java.util.HashSet<>(extraFeatures);
        if (discovery) features.add(BedrockPackCompiler.ExperimentalFeature.DATAPACK_DISCOVERY);
        if (!features.isEmpty()) compiler.withExperimentalFeatures(features);
        var result = compiler.build(List.of(new ContentSource("resources", ContentSource.Kind.RESOURCE_PACK, resources, 0),
                new ContentSource("datapack", ContentSource.Kind.DATAPACK, datapack, 1)), items);
        assertTrue(result.problems().isEmpty(), result.problems().toString());
        return result;
    }

    private Path mapping(BuildResult result) {
        return result.outputDirectory().resolve("custom_mappings/geyser_item_mappings.json");
    }

    private JsonObject definition(BuildResult result) throws Exception {
        var definitions = json(Files.readString(mapping(result))).getAsJsonObject("items").getAsJsonArray(baseItem);
        assertNotNull(definitions);
        for (var element : definitions) {
            JsonObject definition = element.getAsJsonObject();
            if (definition.has("model") && "demo:food".equals(definition.get("model").getAsString())) return definition;
        }
        fail("Missing cookie definition for demo:food");
        return null;
    }

    private JsonObject json(String text) {
        return JsonParser.parseString(text).getAsJsonObject();
    }
}
