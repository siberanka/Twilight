/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.datapack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class FunctionGraphTest {
    @Test
    void storageArguments() {
        var result = FunctionGraph.analyse(Map.of("demo:init", "data modify storage demo:s item set value \"minecraft:stick\"",
                "demo:main", "function demo:give with storage demo:s", "demo:give", "$give @s $(item)"), Map.of());
        assertTrue(result.commands().contains(new FunctionGraph.Command("demo:give", 1, "give @s minecraft:stick",
                new Nbt.CompoundTag(Map.of("item", new Nbt.StringTag("minecraft:stick"))), true)));
    }

    @Test
    void storagePathAndOrder() {
        var result = FunctionGraph.analyse(Map.of("demo:a", "function demo:g with storage demo:s cfg",
                "demo:b", "data merge storage demo:s {cfg:{m:\"demo:wand\"}}",
                "demo:g", "$give @s stick[item_model=\"$(m)\"]"), Map.of());
        assertTrue(result.commands().contains(new FunctionGraph.Command("demo:g", 1,
                "give @s stick[item_model=\"demo:wand\"]",
                new Nbt.CompoundTag(Map.of("m", new Nbt.StringTag("demo:wand"))), true)));
    }

    @Test
    void storageWrittenByMacro() {
        var result = FunctionGraph.analyse(Map.of("demo:a", "function demo:set {v:\"apple\"}",
                "demo:set", "$data modify storage demo:s v set value \"$(v)\"",
                "demo:b", "function demo:use with storage demo:s", "demo:use", "$give @s $(v)"), Map.of());
        assertTrue(result.commands().contains(new FunctionGraph.Command("demo:use", 1, "give @s apple",
                new Nbt.CompoundTag(Map.of("v", new Nbt.StringTag("apple"))), true)));
    }

    @Test
    void literalCallDoesNotDeriveFromStorage() {
        var result = FunctionGraph.analyse(Map.of("demo:main", "function demo:a {model:\"x\"}",
                "demo:a", "$say $(model)"), Map.of());
        assertEquals(List.of(new FunctionGraph.Command("demo:a", 1, "say x",
                new Nbt.CompoundTag(Map.of("model", new Nbt.StringTag("x"))), false)),
                result.commands().stream().filter(command -> command.function().equals("demo:a")).toList());
    }

    @Test
    void literalCallInheritsStorageProvenance() {
        var result = FunctionGraph.analyse(Map.of("demo:setup", "data modify storage demo:s args set value {model:\"x\"}\nfunction demo:a with storage demo:s args",
                "demo:a", "$function demo:b {model:\"$(model)\"}",
                "demo:b", "$say $(model)"), Map.of());
        assertEquals(List.of(new FunctionGraph.Command("demo:b", 1, "say x",
                new Nbt.CompoundTag(Map.of("model", new Nbt.StringTag("x"))), true)),
                result.commands().stream().filter(command -> command.function().equals("demo:b")).toList());
    }

    @Test
    void plainLines() {
        var result = FunctionGraph.analyse(Map.of("demo:a", "say hi\ngive @s stone"), Map.of());
        assertEquals(List.of(new FunctionGraph.Command("demo:a", 1, "say hi", null),
                new FunctionGraph.Command("demo:a", 2, "give @s stone", null)), result.commands());
        assertEquals(List.of(), result.problems());
    }

    @Test
    void literalArguments() {
        var result = FunctionGraph.analyse(Map.of("demo:main", "function demo:give {item:\"stick\"}\nfunction demo:give {item:\"apple\"}",
                "demo:give", "$give @s $(item)"), Map.of());
        assertEquals(List.of(new FunctionGraph.Command("demo:give", 1, "give @s stick",
                        new Nbt.CompoundTag(Map.of("item", new Nbt.StringTag("stick")))),
                new FunctionGraph.Command("demo:give", 1, "give @s apple",
                        new Nbt.CompoundTag(Map.of("item", new Nbt.StringTag("apple"))))),
                result.commands().stream().filter(command -> command.function().equals("demo:give")).toList());
    }

    @Test
    void chainedMacros() {
        var result = FunctionGraph.analyse(Map.of("demo:a", "function demo:b {x:\"demo:c\"}",
                "demo:b", "$function $(x) {item:\"diamond\"}", "demo:c", "$give @s $(item)"), Map.of());
        assertTrue(result.commands().contains(new FunctionGraph.Command("demo:c", 1, "give @s diamond",
                new Nbt.CompoundTag(Map.of("item", new Nbt.StringTag("diamond"))))));
    }

    @Test
    void throughTags() {
        var result = FunctionGraph.analyse(Map.of("demo:a", "function #demo:t {item:\"stick\"}",
                "demo:g", "$give @s $(item)"), Map.of("demo:t", List.of("demo:g")));
        assertTrue(result.commands().contains(new FunctionGraph.Command("demo:g", 1, "give @s stick",
                new Nbt.CompoundTag(Map.of("item", new Nbt.StringTag("stick"))))));
    }

    @Test
    void dynamicAndMissing() {
        var result = FunctionGraph.analyse(Map.of("demo:d", "$say $(x)", "demo:a", "function demo:m {y:1}",
                "demo:m", "$say $(x)"), Map.of());
        assertEquals(List.of("demo:m:1: missing macro key", "demo:d: dynamic macro"), result.problems());
    }

    @Test
    void selfRecursionTerminates() {
        var result = FunctionGraph.analyse(Map.of("demo:r", "$function demo:r {n:\"$(n)1\"}",
                "demo:a", "function demo:r {n:\"\"}"), Map.of());
        assertEquals(List.of("demo:r: argument limit"), result.problems());
        assertEquals(64, result.commands().stream().filter(command -> command.function().equals("demo:r")).count());
    }

    @Test
    void deterministic() {
        Map<String, String> files = Map.of("demo:a", "function demo:b {x:\"stone\"}", "demo:b", "$give @s $(x)");
        assertEquals(FunctionGraph.analyse(files, Map.of()), FunctionGraph.analyse(files, Map.of()));
    }
}
