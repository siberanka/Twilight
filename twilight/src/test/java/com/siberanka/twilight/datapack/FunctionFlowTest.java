/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.datapack;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class FunctionFlowTest {
    private static final String PLACE = "$summon item_display ~ ~ ~ {item:{id:\"minecraft:barrier\",components:{\"minecraft:item_model\":\"$(model)\"}}}";
    private static final String SUMMON = "summon item_display ~ ~ ~ {item:{id:\"minecraft:barrier\",components:{\"minecraft:item_model\":\"demo:pot\"}}}";
    private static final String WRITE = "data modify storage demo:tmp args set value {model:\"demo:pot\"}";
    private static final String CALL = "function demo:place with storage demo:tmp args";
    private static final String MODEL = "data modify entity @s item.components.\"minecraft:item_model\" set value \"demo:full\"";

    @Test
    void sameFunctionStorage() {
        var result = FunctionFlow.analyse(Map.of("demo:setup", WRITE + "\n" + CALL, "demo:place", PLACE), Map.of());
        assertEquals(List.of(new FunctionFlow.Step("demo:place", 1, SUMMON)), result.steps());
        assertEquals(List.of(), result.mutations());
        assertEquals(List.of(), result.problems());
    }

    @Test
    void unknownWriteForgetsStorage() {
        var result = FunctionFlow.analyse(Map.of("demo:setup", WRITE
                + "\ndata modify storage demo:tmp args set from entity @s Item\n" + CALL, "demo:place", PLACE), Map.of());
        assertEquals(List.of(), result.steps());
        assertEquals(List.of("ambiguous demo:setup:3 storage demo:tmp args"), result.problems());
    }

    @Test
    void conditionalWriteForgetsStorage() {
        var result = FunctionFlow.analyse(Map.of("demo:setup",
                "execute if score @s demo matches 1 run " + WRITE + "\n" + CALL, "demo:place", PLACE), Map.of());
        assertEquals(List.of(), result.steps());
        assertEquals(List.of("ambiguous demo:setup:2 storage demo:tmp args"), result.problems());
    }

    @Test
    void conditionalCallForgetsChangedStorage() {
        var result = FunctionFlow.analyse(Map.of("demo:setup", WRITE
                + "\nexecute if score @s demo matches 1 run function demo:change\n" + CALL,
                "demo:change", "data modify storage demo:tmp args set value {model:\"demo:other\"}",
                "demo:place", PLACE), Map.of());
        assertEquals(List.of(), result.steps());
        assertEquals(List.of("ambiguous demo:setup:3 storage demo:tmp args"), result.problems());
    }

    @Test
    void nestedStoragePath() {
        var result = FunctionFlow.analyse(Map.of("demo:setup",
                "data modify storage demo:tmp a set value {args:{model:\"demo:pot\"}}\n"
                + "function demo:place with storage demo:tmp a.args", "demo:place", PLACE), Map.of());
        assertEquals(List.of(new FunctionFlow.Step("demo:place", 1, SUMMON)), result.steps());
        assertEquals(List.of(), result.problems());
    }

    @Test
    void summonedDisplayCarriesItemAcrossCall() {
        var result = FunctionFlow.analyse(Map.of("demo:spawn", "execute summon item_display run function demo:mutate",
                "demo:mutate", "item replace entity @s contents with minecraft:barrier\n" + MODEL), Map.of());
        assertEquals(List.of(new FunctionFlow.Mutation("demo:mutate", 2, "minecraft:barrier", "demo:full")), result.mutations());
        assertEquals(List.of(), result.problems());
    }

    @Test
    void unknownOrOtherExecutorDoesNotProveDisplay() {
        for (String command : List.of("execute as @e[type=item_display] run function demo:mutate",
                "execute summon armor_stand run function demo:mutate")) {
            var result = FunctionFlow.analyse(Map.of("demo:spawn", command,
                    "demo:mutate", "item replace entity @s contents with minecraft:barrier\n" + MODEL), Map.of());
            assertEquals(List.of(), result.mutations());
            assertEquals(List.of(), result.problems());
        }
    }

    @Test
    void summonedDisplayAcceptsWholeItem() {
        var result = FunctionFlow.analyse(Map.of("demo:spawn", "execute summon item_display run function demo:mutate",
                "demo:mutate", "data modify entity @s item set value {id:\"minecraft:stick\",components:{\"minecraft:item_model\":\"demo:wand\"}}"), Map.of());
        assertEquals(List.of(new FunctionFlow.Mutation("demo:mutate", 1, "minecraft:stick", "demo:wand")), result.mutations());
        assertEquals(List.of(), result.problems());
    }

    @Test
    void modelWithoutCarrierIsAmbiguous() {
        var result = FunctionFlow.analyse(Map.of("demo:spawn", "execute summon item_display run function demo:mutate",
                "demo:mutate", MODEL), Map.of());
        assertEquals(List.of(), result.mutations());
        assertEquals(List.of("ambiguous demo:mutate:1 carrier"), result.problems());
    }

    @Test
    void recursionAndCallLimit() {
        var recursive = FunctionFlow.analyse(Map.of("demo:loop", "function demo:loop"), Map.of());
        assertEquals(List.of("depth demo:loop"), recursive.problems());
        var calls = FunctionFlow.analyse(Map.of("demo:root", "function demo:leaf\n".repeat(8192),
                "demo:leaf", "say hi"), Map.of());
        assertEquals(List.of("record demo:root"), calls.problems());
    }

    @Test
    void workLimitStopsWalk() {
        // Five roots with 60,000 commands each cross the 262,144-line budget.
        String lines = "say hi\n".repeat(60000);
        var result = FunctionFlow.analyse(Map.of("demo:a", lines, "demo:b", lines, "demo:c", lines,
                "demo:d", lines, "demo:e", lines), Map.of());
        assertEquals(List.of("work"), result.problems());
    }

    @Test
    void reverseInsertionOrderIsDeterministic() {
        Map<String, String> forward = new LinkedHashMap<>();
        forward.put("demo:setup", WRITE + "\n" + CALL);
        forward.put("demo:place", PLACE);
        Map<String, String> reverse = new LinkedHashMap<>();
        reverse.put("demo:place", PLACE);
        reverse.put("demo:setup", WRITE + "\n" + CALL);
        assertEquals(FunctionFlow.analyse(forward, Map.of()), FunctionFlow.analyse(reverse, Map.of()));
    }
}
