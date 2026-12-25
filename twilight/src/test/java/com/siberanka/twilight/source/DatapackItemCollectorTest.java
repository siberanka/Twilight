package com.siberanka.twilight.source;

import com.google.gson.JsonParser;
import com.siberanka.twilight.config.TwilightConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class DatapackItemCollectorTest {
    @TempDir Path root;
    private void write(String path, String content) throws Exception {
        Path file = root.resolve(path);
        Files.createDirectories(file.getParent());
        Files.writeString(file, content);
    }
    private void writeStaticAnalysisFixture() throws Exception {
        write("assets/demo/items/wand.json", "{}");
        write("assets/demo/items/card.json", "{}");
        write("data/demo/function/main.mcfunction", "function demo:give {m:\"demo:wand\"}");
        write("data/demo/function/give.mcfunction", "$give @s stick[item_model=\"$(m)\"]");
        write("data/demo/function/show.mcfunction", "summon item_display ~ ~ ~ {item:{id:\"minecraft:paper\",count:1,components:{\"minecraft:item_model\":\"demo:card\"}}}");
    }
    @Test void staticAnalysisFindsMacroAndStructureItems() throws Exception {
        writeStaticAnalysisFixture();
        TwilightConfig config = new TwilightConfig(false,true,false,false,40,100,10_000_000,1000,
                false,true,List.of(),"auto",false,false,3);
        try (ResourceIndex index = ResourceIndex.build(List.of(new ContentSource("fixture",
                ContentSource.Kind.DATAPACK,root,100)),config)) {
            var result = DatapackItemCollector.collect(index, true, 48);
            assertTrue(result.items().stream().anyMatch(i -> i.baseItem().equals("minecraft:stick")
                    && i.itemModel().orElse("").equals("demo:wand")));
            assertTrue(result.items().stream().anyMatch(i -> i.baseItem().equals("minecraft:paper")
                    && i.itemModel().orElse("").equals("demo:card")));
            assertTrue(result.displayModels().contains("model=demo:card"));
            assertFalse(result.displayModels().contains("model=demo:wand"));
            assertTrue(result.notices().stream().anyMatch(n -> n.startsWith("datapack static analysis: functions=3")));
        }
    }
    @Test void readsAModelWithoutANamespaceAsMinecraft() throws Exception {
        write("assets/minecraft/items/cloud.json", "{}");
        write("data/demo/loot_table/chest.json", """
                {"pools":[{"rolls":1,"entries":[{"type":"minecraft:item","name":"minecraft:potion","functions":[
                {"function":"minecraft:set_components","components":{"minecraft:item_model":"cloud"}}]},
                {"type":"minecraft:item","name":"minecraft:stick","functions":[
                {"function":"minecraft:set_components","components":{"minecraft:item_model":"potion"}}]}]}]}
                """);
        TwilightConfig config = new TwilightConfig(false,true,false,false,40,100,10_000_000,1000,
                false,true,List.of(),"auto",false,false,3);
        try (ResourceIndex index = ResourceIndex.build(List.of(new ContentSource("fixture",
                ContentSource.Kind.DATAPACK,root,100)),config)) {
            var result = DatapackItemCollector.collect(index, false, 48);
            assertEquals(List.of("minecraft:cloud"), result.items().stream().map(i -> i.itemModel().orElse("")).toList());
        }
    }
    @Test void staticAnalysisOffKeepsOldResult() throws Exception {
        writeStaticAnalysisFixture();
        TwilightConfig config = new TwilightConfig(false,true,false,false,40,100,10_000_000,1000,
                false,true,List.of(),"auto",false,false,3);
        try (ResourceIndex index = ResourceIndex.build(List.of(new ContentSource("fixture",
                ContentSource.Kind.DATAPACK,root,100)),config)) {
            var oldResult = DatapackItemCollector.collect(index);
            var disabledResult = DatapackItemCollector.collect(index, false, 48);
            assertEquals(oldResult, disabledResult);
            assertFalse(oldResult.items().stream().anyMatch(i -> i.itemModel().orElse("").equals("demo:wand")));
            assertFalse(disabledResult.items().stream().anyMatch(i -> i.itemModel().orElse("").equals("demo:wand")));
        }
    }
    @Test void readsVillagerTradeStacksAndGivenModifier() throws Exception {
        write("data/demo/villager_trade/smith/blade.json", """
                {"wants":{"id":"minecraft:emerald","count":4},
                 "gives":{"id":"minecraft:iron_sword","components":{"minecraft:item_model":"demo:blade"}},
                 "max_uses":4}""");
        write("data/demo/villager_trade/smith/shield.json", """
                {"wants":{"id":"minecraft:emerald","count":8},"gives":{"id":"minecraft:shield"},
                 "given_item_modifier":"demo:tower"}""");
        for (String model : List.of("blade", "tower_shield"))
            write("assets/demo/items/" + model + ".json", "{\"model\":{\"type\":\"minecraft:model\",\"model\":\"demo:item/" + model + "\"}}");
        write("data/demo/item_modifier/tower.json", """
                {"function":"minecraft:set_components","components":{"minecraft:item_model":"demo:tower_shield"}}""");
        TwilightConfig config = new TwilightConfig(false,true,false,false,40,100,10_000_000,1000,
                false,true,List.of(),"auto",false,false,3);
        try (ResourceIndex index = ResourceIndex.build(List.of(new ContentSource("fixture",
                ContentSource.Kind.DATAPACK,root,100)),config)) {
            var result = DatapackItemCollector.collect(index);
            assertTrue(result.items().stream().anyMatch(i -> i.baseItem().equals("minecraft:iron_sword")
                    && i.itemModel().orElse("").equals("demo:blade")));
            assertTrue(result.items().stream().anyMatch(i -> i.baseItem().equals("minecraft:shield")
                    && i.itemModel().orElse("").equals("demo:tower_shield")));
            assertFalse(result.items().stream().anyMatch(i -> i.baseItem().equals("minecraft:emerald")));
        }
    }
    @Test void capsCollectedHeadTextures() throws Exception {
        StringBuilder input = new StringBuilder();
        for (int i = 0; i < 8193; i++) {
            input.append("textures.minecraft.net/texture/").append(String.format("%064x", i)).append('\n');
        }
        write("data/demo/function/heads.mcfunction", input.toString());
        TwilightConfig config = new TwilightConfig(false,true,false,false,40,100,10_000_000,1000,
                false,true,List.of(),"auto",false,false,3);
        try (ResourceIndex index = ResourceIndex.build(List.of(new ContentSource("fixture",
                ContentSource.Kind.DATAPACK, root, 100)), config)) {
            assertEquals(8192, DatapackItemCollector.collect(index).heads().size());
        }
    }
    @Test void discoversMacroBlockCarrierAndSkipsAppleDouble() throws Exception {
        write("assets/demo/items/light.json", "{}");
        write("data/demo/loot_table/light.json", """
                {"pools":[{"entries":[{"type":"item","name":"glow_item_frame","functions":[
                {"function":"set_components","components":{"item_model":"demo:light","entity_data":{
                "data":{"demo:block":{"model":"demo:light","block":"pearlescent_froglight","loot_table":"demo:light"}}}}}]}]}]}
                """);
        write("data/demo/function/place.mcfunction",
                "$summon minecraft:item_display ~ ~ ~ {item:{id:\"minecraft:stone\",components:{\"minecraft:item_model\":\"$(model)\"}}}");
        write("data/demo/function/use.mcfunction", "data modify storage demo:tmp block set from entity @s Item.components.\"minecraft:custom_data\".\"demo:block\"\n"
                + "function demo:place with storage demo:tmp block");
        write("data/demo/loot_table/._light.json", "not JSON");
        TwilightConfig config = new TwilightConfig(false,true,false,false,40,100,10_000_000,1000,
                false,true,List.of(),"auto",false,false,3);
        try (ResourceIndex index = ResourceIndex.build(List.of(new ContentSource("fixture",
                ContentSource.Kind.DATAPACK,root,100)),config)) {
            var result = DatapackItemCollector.collect(index);
            assertEquals(2, result.items().size());
            assertEquals(1,result.macroBlockMappings());
            assertTrue(result.items().stream().anyMatch(i -> i.baseItem().equals("minecraft:stone")
                    && i.itemModel().orElse("").equals("demo:light")));
            assertEquals(Set.of("model=demo:light"),result.displayModels());
            assertTrue(result.notices().isEmpty(),result.notices().toString());
        }
    }

    private void writeUnlinkedBlockFixture() throws Exception {
        write("assets/demo/items/light.json", "{}");
        write("data/demo/loot_table/light.json", """
                {"pools":[{"entries":[{"type":"item","name":"glow_item_frame","functions":[
                {"function":"set_components","components":{"item_model":"demo:light","entity_data":{
                "data":{"demo:block":{"model":"demo:light","block":"pearlescent_froglight","loot_table":"demo:light"}}}}}]}]}]}
                """);
        write("data/demo/function/place.mcfunction",
                "$summon minecraft:item_display ~ ~ ~ {item:{id:\"minecraft:stone\",components:{\"minecraft:item_model\":\"$(model)\"}}}");
    }

    private DatapackItemCollector.Result collectFixture(boolean staticAnalysis) throws Exception {
        TwilightConfig config = new TwilightConfig(false,true,false,false,40,100,10_000_000,1000,
                false,true,List.of(),"auto",false,false,3);
        try (ResourceIndex index = ResourceIndex.build(List.of(new ContentSource("fixture",
                ContentSource.Kind.DATAPACK,root,100)),config)) {
            return DatapackItemCollector.collect(index, staticAnalysis, 48);
        }
    }

    private void assertUnlinkedBlock() throws Exception {
        var result = collectFixture(false);
        assertEquals(Set.of("minecraft:glow_item_frame|demo:light"), result.items().stream()
                .map(i -> i.baseItem() + "|" + i.itemModel().orElse("")).collect(java.util.stream.Collectors.toSet()));
        assertEquals(Set.of(), result.displayModels());
        assertEquals(0, result.macroBlockMappings());
        assertEquals(List.of("datapack discovery: ambiguous minecraft:stone|demo:light"), result.notices());
    }

    @Test void unlinkedBlockCarrier() throws Exception {
        writeUnlinkedBlockFixture();
        assertUnlinkedBlock();
    }

    @Test void wrongFunctionDoesNotLinkBlockCarrier() throws Exception {
        writeUnlinkedBlockFixture();
        write("data/demo/function/use.mcfunction", "data get entity @s Item.components.\"demo:block\"\n"
                + "function demo:other with storage demo:tmp block");
        assertUnlinkedBlock();
    }

    @Test void longerKeyDoesNotLinkBlockCarrier() throws Exception {
        writeUnlinkedBlockFixture();
        write("data/demo/function/use.mcfunction", "data get entity @s Item.components.\"demo:blocks\"\n"
                + "function demo:place with storage demo:tmp block");
        assertUnlinkedBlock();
    }

    @Test void staticAnalysisRequiresActualItemModelComponent() throws Exception {
        write("assets/demo/items/crop.json", "{}");
        write("data/demo/function/show.mcfunction", "summon item_display ~ ~ ~ {item:{id:\"minecraft:barrier\",components:{\"minecraft:item_name\":{text:\"Crop\"},\"minecraft:item_model\":\"demo:crop\"}}}");
        var display = collectFixture(true);
        assertEquals(Set.of("minecraft:barrier|demo:crop"), display.items().stream()
                .map(i -> i.baseItem() + "|" + i.itemModel().orElse("")).collect(java.util.stream.Collectors.toSet()));
        assertEquals(Set.of("model=demo:crop"), display.displayModels());
        assertEquals(0, display.macroBlockMappings());
        assertTrue(display.notices().stream().noneMatch(n -> n.startsWith("datapack discovery:")));
        write("data/demo/function/show.mcfunction", "give @s minecraft:stick[minecraft:item_name={text:'x'},minecraft:item_model='demo:crop']");
        var give = collectFixture(true);
        assertEquals(Set.of("minecraft:stick|demo:crop"), give.items().stream()
                .map(i -> i.baseItem() + "|" + i.itemModel().orElse("")).collect(java.util.stream.Collectors.toSet()));
        assertEquals(Set.of(), give.displayModels());
        assertEquals(0, give.macroBlockMappings());
        assertTrue(give.notices().stream().noneMatch(n -> n.startsWith("datapack discovery:")));
        write("data/demo/function/show.mcfunction", "give @s minecraft:stick[minecraft:custom_data={item_model:'demo:crop'}]");
        var nested = collectFixture(true);
        assertEquals(Set.of(), nested.items().stream()
                .map(i -> i.baseItem() + "|" + i.itemModel().orElse("")).collect(java.util.stream.Collectors.toSet()));
        assertEquals(Set.of(), nested.displayModels());
        assertEquals(0, nested.macroBlockMappings());
        assertTrue(nested.notices().stream().noneMatch(n -> n.startsWith("datapack discovery:")));
    }

    @Test void storageFlowInSameFunctionIsProven() throws Exception {
        write("assets/demo/items/pot.json", "{}");
        write("data/demo/function/setup.mcfunction", "data modify storage demo:tmp args set value {model:\"demo:pot\"}\n"
                + "function demo:place with storage demo:tmp args");
        write("data/demo/function/place.mcfunction", "$summon item_display ~ ~ ~ {item:{id:\"minecraft:barrier\",components:{\"minecraft:item_model\":\"$(model)\"}}}");
        var result = collectFixture(true);
        assertEquals(Set.of("minecraft:barrier|demo:pot"), result.items().stream()
                .map(i -> i.baseItem() + "|" + i.itemModel().orElse("")).collect(java.util.stream.Collectors.toSet()));
        assertEquals(Set.of("model=demo:pot"), result.displayModels());
        assertEquals(0, result.macroBlockMappings());
        assertTrue(result.referencedModels().contains("demo:pot"));
        assertTrue(result.notices().stream().noneMatch(n -> n.startsWith("datapack discovery: ambiguous function demo:place")));
    }

    @Test void storageWrittenInUnrelatedFunctionStaysAmbiguous() throws Exception {
        write("assets/demo/items/pot.json", "{}");
        write("data/demo/function/a.mcfunction", "data modify storage demo:tmp args set value {model:\"demo:pot\"}");
        write("data/demo/function/b.mcfunction", "function demo:place with storage demo:tmp args");
        write("data/demo/function/place.mcfunction", "$summon item_display ~ ~ ~ {item:{id:\"minecraft:barrier\",components:{\"minecraft:item_model\":\"$(model)\"}}}");
        var result = collectFixture(true);
        assertEquals(List.of(), result.items());
        assertEquals(Set.of(), result.displayModels());
        assertTrue(result.referencedModels().contains("demo:pot"));
        assertEquals(List.of("datapack discovery: ambiguous function demo:place:1 item"), result.notices().stream()
                .filter(n -> n.startsWith("datapack discovery: ambiguous function demo:place:")).toList());
    }

    @Test void staticAnalysisFindsSummonedDisplayMutation() throws Exception {
        write("assets/demo/items/full.json", "{}");
        write("data/demo/function/spawn.mcfunction", "execute summon item_display run function demo:mutate");
        write("data/demo/function/mutate.mcfunction", "item replace entity @s contents with minecraft:barrier\n"
                + "data modify entity @s item.components.\"minecraft:item_model\" set value \"demo:full\"");
        var result = collectFixture(true);
        assertEquals(Set.of("minecraft:barrier|demo:full"), result.items().stream()
                .map(i -> i.baseItem() + "|" + i.itemModel().orElse("")).collect(java.util.stream.Collectors.toSet()));
        assertEquals(Set.of("model=demo:full"), result.displayModels());
    }

    @Test void ambiguousExamplesAreCapped() throws Exception {
        write("data/demo/function/place.mcfunction", "$summon item_display ~ ~ ~ {item:{id:\"minecraft:stone\",components:{\"minecraft:item_model\":\"$(model)\"}}}");
        List<String> expected = new ArrayList<>();
        for (int i = 0; i <= 100; i++) {
            String model = String.format(Locale.ROOT, "demo:m%03d", i);
            write("data/demo/loot_table/m" + i + ".json", "{\"demo:block\":{\"model\":\"" + model
                    + "\",\"block\":\"minecraft:stone\",\"loot_table\":\"demo:loot\"}}");
            if (i < 100) expected.add("datapack discovery: ambiguous minecraft:stone|" + model);
        }
        expected.add("datapack discovery: ambiguous total=101");
        var result = collectFixture(false);
        assertEquals(Set.of(), result.items().stream()
                .map(i -> i.baseItem() + "|" + i.itemModel().orElse("")).collect(java.util.stream.Collectors.toSet()));
        assertEquals(Set.of(), result.displayModels());
        assertEquals(0, result.macroBlockMappings());
        assertEquals(expected, result.notices());
    }

    @Test void discoversModernLootAndLiteralDisplaysWithoutRuntimeItems() throws Exception {
        write("assets/demo/items/wings.json", "{}");
        write("assets/demo/items/bone.json", "{}");
        write("data/demo/loot_table/wings.json", """
                {"pools":[{"entries":[{"type":"minecraft:item","name":"minecraft:elytra","modifier":[
                  {"type":"minecraft:set_components","components":{"minecraft:item_model":"demo:wings",
                  "minecraft:equippable":{"slot":"chest","asset_id":"demo:wings"}}}]}]}]}
                """);
        write("data/demo/function/spawn.mcfunction",
                "summon item_display ~ ~ ~ {item:{id:\"stick\",count:1,components:{item_model:\"demo:bone\"}}}\n"
                + "# summon item_display ~ ~ ~ {item:{id:\"stone\",components:{item_model:\"demo:bone\"}}}\n");
        TwilightConfig config = new TwilightConfig(false,true,false,false,40,100,10_000_000,1000,
                false,true,List.of(),"auto",false,false,3);
        try (ResourceIndex index = ResourceIndex.build(List.of(new ContentSource("fixture",
                ContentSource.Kind.DATAPACK,root,100)),config)) {
            var result = DatapackItemCollector.collect(index);
            assertEquals(2, result.items().size());
            var wings = result.items().stream().filter(i -> i.baseItem().equals("minecraft:elytra")).findFirst().orElseThrow();
            assertEquals("demo:wings", wings.equipment().orElseThrow().assetId().orElseThrow());
            assertEquals(Set.of("model=demo:bone"), result.displayModels());
        }
    }

    private DatapackItemCollector.Result collectLootFixture() throws Exception {
        TwilightConfig config = new TwilightConfig(false,true,false,false,40,100,10_000_000,1000,
                false,true,List.of(),"auto",false,false,3);
        try (ResourceIndex index = ResourceIndex.build(List.of(new ContentSource("fixture",
                ContentSource.Kind.DATAPACK,root,100)),config)) {
            return DatapackItemCollector.collect(index);
        }
    }

    private Set<String> itemKeys(DatapackItemCollector.Result result) {
        return result.items().stream().map(i -> i.baseItem() + "|" + i.itemModel().orElse(""))
                .collect(java.util.stream.Collectors.toSet());
    }

    private void writeFoodLoot(String conditions) throws Exception {
        write("assets/demo/items/food.json", "{}");
        write("data/demo/loot_table/food.json", """
                {"pools":[{"entries":[{"type":"item","name":"cookie","functions":[
                {"function":"set_components","components":{"item_model":"demo:food",
                "food":{"nutrition":3,"saturation":1}}}]}],"functions":[
                {"function":"set_components",%s"components":{"food":{"nutrition":5,"saturation":1}}}]}]}
                """.formatted(conditions));
    }

    @Test void namedLootAppliesReferenceFunctions() throws Exception {
        write("assets/demo/items/base.json", "{}");
        write("assets/demo/items/outer.json", "{}");
        write("data/demo/loot_table/base.json", """
                {"pools":[{"entries":[{"type":"item","name":"cookie","functions":[
                {"function":"set_components","components":{"item_model":"demo:base"}}]}]}]}
                """);
        write("data/demo/loot_table/outer.json", """
                {"pools":[{"entries":[{"type":"minecraft:loot_table","value":"demo:base","functions":[
                {"function":"set_components","components":{"item_model":"demo:outer"}}]}]}]}
                """);
        var result = collectLootFixture();
        assertEquals(Set.of("minecraft:cookie|demo:base", "minecraft:cookie|demo:outer"), itemKeys(result));
        assertEquals(Map.of(), result.components());
    }

    @Test void poolFunctionOverridesEntryFood() throws Exception {
        writeFoodLoot("");
        var result = collectLootFixture();
        assertEquals(Set.of("minecraft:cookie|demo:food"), itemKeys(result));
        assertEquals(Map.of("minecraft:cookie|demo:food", Map.of("minecraft:food",
                new DatapackLootEvaluator.Decision(DatapackLootEvaluator.Kind.VALUE,
                        JsonParser.parseString("{\"nutrition\":5,\"saturation\":1}")))), result.components());
        assertEquals(List.of(), result.notices());
    }

    @Test void conditionalPoolFoodIsAmbiguous() throws Exception {
        writeFoodLoot("\"conditions\":[{\"condition\":\"minecraft:random_chance\",\"chance\":0.5}],");
        var result = collectLootFixture();
        assertEquals(Set.of("minecraft:cookie|demo:food"), itemKeys(result));
        assertEquals(Map.of(), result.components());
        assertEquals(List.of("datapack discovery: ambiguous minecraft:cookie|demo:food minecraft:food"), result.notices());
    }

    @Test void removalRequiresAgreementAcrossLootFiles() throws Exception {
        write("assets/demo/items/food.json", "{}");
        String removal = """
                {"pools":[{"entries":[{"type":"item","name":"cookie","functions":[
                {"function":"set_components","components":{"item_model":"demo:food","!minecraft:food":{}}}]}]}]}
                """;
        write("data/demo/loot_table/one.json", removal);
        write("data/demo/loot_table/two.json", removal);
        var agreed = collectLootFixture();
        assertEquals(Set.of("minecraft:cookie|demo:food"), itemKeys(agreed));
        assertEquals(Map.of("minecraft:cookie|demo:food", Map.of("minecraft:food",
                new DatapackLootEvaluator.Decision(DatapackLootEvaluator.Kind.REMOVE, null))), agreed.components());
        assertEquals(List.of(), agreed.notices());
        write("data/demo/loot_table/two.json", """
                {"pools":[{"entries":[{"type":"item","name":"cookie","functions":[
                {"function":"set_components","components":{"item_model":"demo:food"}}]}]}]}
                """);
        var mixed = collectLootFixture();
        assertEquals(Set.of("minecraft:cookie|demo:food"), itemKeys(mixed));
        assertEquals(Map.of(), mixed.components());
        assertEquals(List.of("datapack discovery: ambiguous minecraft:cookie|demo:food minecraft:food"), mixed.notices());
    }

    @Test void foreignObservationWithholdsComponents() throws Exception {
        writeFoodLoot("");
        write("data/demo/function/give.mcfunction", "give @s minecraft:cookie[minecraft:item_model=\"demo:food\"]");
        var result = collectLootFixture();
        assertEquals(Set.of("minecraft:cookie|demo:food"), itemKeys(result));
        assertEquals(Map.of(), result.components());
        assertEquals(List.of("datapack discovery: ambiguous minecraft:cookie|demo:food components"), result.notices());
    }

    @Test void equipmentStaysOnItsModelBranch() throws Exception {
        write("assets/demo/items/a.json", "{}");
        write("assets/demo/items/b.json", "{}");
        write("data/demo/loot_table/wings.json", """
                {"pools":[{"entries":[{"type":"item","name":"elytra","functions":[
                {"function":"set_components","components":{"item_model":"demo:a"}},
                {"function":"set_components","conditions":[{"condition":"minecraft:random_chance","chance":0.5}],
                "components":{"item_model":"demo:b","equippable":{"slot":"chest"}}}]}]}]}
                """);
        var result = collectLootFixture();
        assertEquals(Set.of("minecraft:elytra|demo:a", "minecraft:elytra|demo:b"), itemKeys(result));
        var byModel = result.items().stream().collect(java.util.stream.Collectors.toMap(
                i -> i.itemModel().orElseThrow(), CustomItemDescriptor::equipment));
        assertEquals(Map.of("demo:a", Optional.empty(), "demo:b",
                Optional.of(new CustomItemDescriptor.Equipment("chest", Optional.empty()))), byModel);
    }

    @Test void missingAndOversizeLootReferencesAreReported() throws Exception {
        write("assets/demo/items/food.json", "{}");
        write("data/demo/loot_table/outer.json", """
                {"pools":[{"entries":[{"type":"loot_table","value":"demo:none"},
                {"type":"loot_table","value":"demo:large"}]}]}
                """);
        write("data/demo/loot_table/large.json", " ".repeat(2 * 1024 * 1024 + 1) + """
                {"pools":[{"entries":[{"type":"item","name":"cookie","functions":[
                {"function":"set_components","components":{"item_model":"demo:food"}}]}]}]}
                """);
        var result = collectLootFixture();
        assertEquals(Set.of(), itemKeys(result));
        assertEquals(Map.of(), result.components());
        assertTrue(result.notices().contains("datapack discovery: missing demo:none"));
        assertTrue(result.notices().contains("datapack discovery: invalid demo:large"));
    }

    @Test void componentResultsAreIsolated() throws Exception {
        writeFoodLoot("");
        var result = collectLootFixture();
        var components = result.components();
        var food = components.get("minecraft:cookie|demo:food");
        var decision = food.get("minecraft:food");
        assertThrows(UnsupportedOperationException.class, () -> components.put("other", Map.of()));
        assertThrows(UnsupportedOperationException.class, () -> food.put("other", decision));
        decision.value().getAsJsonObject().addProperty("nutrition", 99);
        assertEquals(JsonParser.parseString("{\"nutrition\":5,\"saturation\":1}"), decision.value());
    }

    @Test void resolvesSharedItemModifiersAndReportsOnlyPresentDisplayModels() throws Exception {
        write("assets/demo/items/icon.json", "{}");
        write("data/demo/item_modifier/icon.json", """
                [{"function":"set_components","components":{"item_model":"demo:icon"}}]
                """);
        write("data/demo/loot_table/icons.json", """
                {"pools":[{"entries":[{"type":"item","name":"paper","functions":["demo:icon"]},
                {"type":"item","name":"stick","functions":[{"function":"reference","name":"demo:icon"}]}]}]}
                """);
        write("data/demo/function/show.mcfunction",
                "summon item_display ~ ~ ~ {item:{id:'stick',components:{item_model:'demo:missing'}}}");
        TwilightConfig config = new TwilightConfig(false,true,false,false,40,100,10_000_000,1000,
                false,true,List.of(),"auto",false,false,3);
        try (ResourceIndex index = ResourceIndex.build(List.of(new ContentSource("fixture",
                ContentSource.Kind.DATAPACK, root, 100)), config)) {
            var result = DatapackItemCollector.collect(index);
            assertEquals(List.of("minecraft:paper", "minecraft:stick"),
                    result.items().stream().map(CustomItemDescriptor::baseItem).toList());
            assertEquals(Set.of(), result.displayModels());
        }
    }
}
