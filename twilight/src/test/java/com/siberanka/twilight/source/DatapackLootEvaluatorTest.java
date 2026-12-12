/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.source;

import com.google.gson.*;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
import static com.siberanka.twilight.source.DatapackLootEvaluator.*;

class DatapackLootEvaluatorTest {
    private static final String ORIGIN = "root pools[0].entries[0]";
    private static final String FOOD = "minecraft:food";
    private static final String EQUIP = "minecraft:equippable";

    private static class MemoryLoader implements Loader {
        final Map<String, String> tables = new HashMap<>();
        final Map<String, String> modifiers = new HashMap<>();
        final Map<String, Integer> tableCalls = new HashMap<>();
        final Map<String, Integer> modifierCalls = new HashMap<>();
        public Optional<JsonElement> lootTable(String id) {
            tableCalls.merge(id, 1, Integer::sum);
            return Optional.ofNullable(tables.get(id)).map(JsonParser::parseString);
        }
        public Optional<JsonElement> itemModifier(String id) {
            modifierCalls.merge(id, 1, Integer::sum);
            return Optional.ofNullable(modifiers.get(id)).map(JsonParser::parseString);
        }
    }

    private static JsonElement json(String text) { return JsonParser.parseString(text); }
    private static Decision value(String text) { return new Decision(Kind.VALUE, json(text)); }
    private static Observation observation(String model, Map<String, Decision> components, String origin) {
        return new Observation("minecraft:cookie", model, components, origin);
    }
    private static String table(String entry) { return "{\"pools\":[{\"entries\":[" + entry + "]}]}"; }
    private static String item(String functions) {
        return "{\"type\":\"item\",\"name\":\"cookie\",\"functions\":[" + functions + "]}";
    }
    private static String set(String components) {
        return "{\"function\":\"set_components\",\"components\":" + components + "}";
    }
    private static String ref(String id) { return "{\"type\":\"loot_table\",\"value\":\"" + id + "\"}"; }
    private static Map<String, Decision> ambiguous() {
        return Map.of(EQUIP, new Decision(Kind.AMBIGUOUS, null), FOOD, new Decision(Kind.AMBIGUOUS, null),
                "minecraft:consumable", new Decision(Kind.AMBIGUOUS, null),
                "minecraft:use_effects", new Decision(Kind.AMBIGUOUS, null),
                "minecraft:enchantment_glint_override", new Decision(Kind.AMBIGUOUS, null),
                "minecraft:max_stack_size", new Decision(Kind.AMBIGUOUS, null));
    }

    @Test void functionOrder() {
        String entry = item(set("{\"item_model\":\"demo:food\",\"food\":{\"nutrition\":3,\"saturation\":1}}"));
        String pool = set("{\"food\":{\"nutrition\":5,\"saturation\":1}}");
        String input = "{\"pools\":[{\"entries\":[" + entry + "],\"functions\":[" + pool + "]}]}";
        DatapackLootEvaluator evaluator = new DatapackLootEvaluator(new MemoryLoader());
        assertEquals(List.of(observation("demo:food", Map.of(FOOD, value("{\"nutrition\":5,\"saturation\":1}")), ORIGIN)),
                evaluator.evaluate(json(input), "root"));
        input = input.substring(0, input.length() - 1) + ",\"functions\":["
                + set("{\"food\":{\"nutrition\":7,\"saturation\":1}}") + "]}";
        assertEquals(List.of(observation("demo:food", Map.of(FOOD, value("{\"nutrition\":7,\"saturation\":1}")), ORIGIN)),
                evaluator.evaluate(json(input), "root"));
        assertEquals(List.of(), evaluator.notices());
    }

    @Test void conditionalFork() {
        String first = set("{\"item_model\":\"demo:food\",\"food\":{\"nutrition\":3,\"saturation\":1}}");
        String second = "{\"function\":\"set_components\",\"components\":{\"food\":{\"nutrition\":5,\"saturation\":1}},"
                + "\"conditions\":[{\"condition\":\"minecraft:random_chance\",\"chance\":0.5}]}";
        DatapackLootEvaluator evaluator = new DatapackLootEvaluator(new MemoryLoader());
        assertEquals(List.of(observation("demo:food", Map.of(FOOD, value("{\"nutrition\":3,\"saturation\":1}")), ORIGIN),
                observation("demo:food", Map.of(FOOD, value("{\"nutrition\":5,\"saturation\":1}")), ORIGIN)),
                evaluator.evaluate(json(table(item(first + "," + second))), "root"));
        assertEquals(List.of(), evaluator.notices());
    }

    @Test void removalAndAbsence() {
        String model = set("{\"item_model\":\"demo:food\",\"!minecraft:food\":{}}");
        String input = "{\"pools\":[{\"entries\":[" + item(model) + ","
                + item(set("{\"item_model\":\"demo:food\"}")) + "]}]}";
        DatapackLootEvaluator evaluator = new DatapackLootEvaluator(new MemoryLoader());
        assertEquals(List.of(observation("demo:food", Map.of(FOOD, new Decision(Kind.REMOVE, null)), ORIGIN),
                observation("demo:food", Map.of(), "root pools[0].entries[1]")), evaluator.evaluate(json(input), "root"));
        assertEquals(List.of(), evaluator.notices());
    }

    @Test void namedAndInlineTables() {
        MemoryLoader loader = new MemoryLoader();
        String base = table(item(set("{\"item_model\":\"demo:base\"}")));
        loader.tables.put("demo:base", base);
        String suffix = ",\"functions\":[" + set("{\"item_model\":\"demo:outer\"}") + "]}";
        String named = "{\"type\":\"loot_table\",\"value\":\"demo:base\"" + suffix;
        String inline = "{\"type\":\"loot_table\",\"value\":" + base + suffix;
        DatapackLootEvaluator evaluator = new DatapackLootEvaluator(loader);
        assertEquals(List.of(observation("demo:outer", Map.of(), ORIGIN + " > demo:base pools[0].entries[0]")),
                evaluator.evaluate(json(table(named)), "root"));
        assertEquals(List.of(observation("demo:outer", Map.of(), ORIGIN + " > inline pools[0].entries[0]")),
                evaluator.evaluate(json(table(inline)), "root"));
        assertEquals(Map.of("demo:base", 1), loader.tableCalls);
        assertEquals(List.of(), evaluator.notices());
    }

    @Test void cyclesAndMissingTables() {
        MemoryLoader loader = new MemoryLoader();
        loader.tables.put("demo:a", table(ref("demo:b")));
        loader.tables.put("demo:b", table(ref("demo:a")));
        DatapackLootEvaluator evaluator = new DatapackLootEvaluator(loader);
        assertEquals(List.of(), evaluator.evaluate(json(table(ref("demo:a"))), "root"));
        assertEquals(List.of(new Notice("cycle", "demo:a")), evaluator.notices());
        assertEquals(List.of(), evaluator.evaluate(json(table(ref("demo:none"))), "root"));
        assertEquals(List.of(new Notice("cycle", "demo:a"), new Notice("missing", "demo:none")), evaluator.notices());
        assertEquals(Map.of("demo:a", 1, "demo:b", 1, "demo:none", 1), loader.tableCalls);
    }

    @Test void modifierSequenceCycleAndCache() {
        MemoryLoader loader = new MemoryLoader();
        loader.tables.put("demo:base", table(item("\"demo:mod\",\"demo:loop\"")));
        loader.modifiers.put("demo:mod", "{\"function\":\"sequence\",\"functions\":["
                + set("{\"item_model\":\"demo:hat\"}") + "," + set("{\"equippable\":{\"slot\":\"head\"}}") + "]}");
        loader.modifiers.put("demo:loop", "\"demo:loop\"");
        DatapackLootEvaluator evaluator = new DatapackLootEvaluator(loader);
        List<Observation> expected = List.of(observation("demo:hat", Map.of(EQUIP, value("{\"slot\":\"head\"}")),
                ORIGIN + " > demo:base pools[0].entries[0]"));
        JsonElement input = json(table(ref("demo:base")));
        assertEquals(expected, evaluator.evaluate(input, "root"));
        assertEquals(expected, evaluator.evaluate(input, "root"));
        assertEquals(List.of(new Notice("cycle", "demo:loop")), evaluator.notices());
        assertEquals(Map.of("demo:base", 1), loader.tableCalls);
        assertEquals(Map.of("demo:mod", 1, "demo:loop", 1), loader.modifierCalls);
    }

    @Test void unsupportedAndIgnoredFunctions() {
        String initial = set("{\"item_model\":\"demo:food\",\"food\":{\"nutrition\":3}}");
        DatapackLootEvaluator evaluator = new DatapackLootEvaluator(new MemoryLoader());
        assertEquals(List.of(observation("demo:food", ambiguous(), ORIGIN)), evaluator.evaluate(json(table(item(initial
                + ",{\"function\":\"minecraft:copy_components\"}"))), "root"));
        assertEquals(List.of(), evaluator.evaluate(json(table(item(initial + ",{\"function\":\"minecraft:set_item\"}"))), "root"));
        assertEquals(List.of(observation("demo:food", Map.of(FOOD, value("{\"nutrition\":3}")), ORIGIN)),
                evaluator.evaluate(json(table(item(initial + ",{\"function\":\"minecraft:set_count\"}"))), "root"));
        assertEquals(List.of(new Notice("unsupported", "minecraft:copy_components"),
                new Notice("unsupported", "minecraft:set_item")), evaluator.notices());
    }

    @Test void branchLimit() {
        String[] keys = {"equippable", "food", "consumable", "use_effects", "enchantment_glint_override", "max_stack_size", "item_model"};
        List<String> functions = new ArrayList<>();
        for (String key : keys) {
            String component = key.equals("item_model") ? "\"demo:other\"" : "{}";
            functions.add("{\"function\":\"set_components\",\"components\":{\"" + key + "\":" + component
                    + "},\"conditions\":[{\"condition\":\"random_chance\",\"chance\":0.5}]}");
        }
        DatapackLootEvaluator evaluator = new DatapackLootEvaluator(new MemoryLoader());
        assertEquals(List.of(observation(null, ambiguous(), ORIGIN), observation("demo:other", ambiguous(), ORIGIN)),
                evaluator.evaluate(json(table(item(String.join(",", functions)))), "root"));
        assertEquals(List.of(new Notice("work", ORIGIN)), evaluator.notices());
    }

    @Test void depthLimit() {
        String nested = table(item(""));
        for (int i = 0; i < 65; i++) nested = table("{\"type\":\"loot_table\",\"value\":" + nested + "}");
        DatapackLootEvaluator evaluator = new DatapackLootEvaluator(new MemoryLoader());
        assertEquals(List.of(), evaluator.evaluate(json(nested), "root"));
        // Each inline table advances the depth by three; entry 22 reaches depth 65.
        assertEquals(List.of(new Notice("depth", "root" + " pools[0].entries[0] > inline".repeat(21)
                + " pools[0].entries[0]")), evaluator.notices());
    }

    @Test void deterministicAndIsolatedValues() {
        JsonElement input = json(table(item(set("{\"item_model\":\"demo:food\",\"food\":{\"nutrition\":3}}"))));
        JsonElement original = input.deepCopy();
        DatapackLootEvaluator evaluator = new DatapackLootEvaluator(new MemoryLoader());
        List<Observation> expected = List.of(observation("demo:food", Map.of(FOOD, value("{\"nutrition\":3}")), ORIGIN));
        List<Observation> first = evaluator.evaluate(input, "root");
        assertEquals(expected, first);
        first.get(0).components().get(FOOD).value().getAsJsonObject().addProperty("nutrition", 99);
        assertEquals(value("{\"nutrition\":3}"), first.get(0).components().get(FOOD));
        assertEquals(expected, evaluator.evaluate(input, "root"));
        assertEquals(original, input);
        assertEquals(List.of(), evaluator.notices());
    }
}
