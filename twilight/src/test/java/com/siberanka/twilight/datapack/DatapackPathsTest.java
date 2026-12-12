/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.datapack;

import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;

class DatapackPathsTest {
    @Test
    void modernFunction() {
        assertEquals(new DatapackPaths.Entry("demo", "function", "demo:a/b", "mcfunction"),
                DatapackPaths.classify("data/demo/function/a/b.mcfunction", 48));
    }

    @Test
    void pluralIgnoredWhenModern() {
        assertNull(DatapackPaths.classify("data/demo/functions/a.mcfunction", 48));
    }

    @Test
    void pluralRenamedWhenOld() {
        assertEquals(new DatapackPaths.Entry("demo", "loot_table", "demo:chests/x", "json"),
                DatapackPaths.classify("data/demo/loot_tables/chests/x.json", 41));
        assertNull(DatapackPaths.classify("data/demo/loot_table/x.json", 41));
    }

    @Test
    void unknownFormatAcceptsBoth() {
        assertEquals(new DatapackPaths.Entry("demo", "recipe", "demo:r", "json"),
                DatapackPaths.classify("data/demo/recipes/r.json", 0));
        assertEquals(new DatapackPaths.Entry("demo", "recipe", "demo:r", "json"),
                DatapackPaths.classify("data/demo/recipe/r.json", 0));
    }

    @Test
    void worldgenAndTags() {
        assertEquals(new DatapackPaths.Entry("minecraft", "worldgen/biome", "minecraft:plains", "json"),
                DatapackPaths.classify("data/minecraft/worldgen/biome/plains.json", 48));
        assertEquals(new DatapackPaths.Entry("demo", "tags/worldgen/biome", "demo:hot", "json"),
                DatapackPaths.classify("data/demo/tags/worldgen/biome/hot.json", 48));
        assertEquals(new DatapackPaths.Entry("demo", "tags/item", "demo:swords", "json"),
                DatapackPaths.classify("data/demo/tags/items/swords.json", 41));
        assertNull(DatapackPaths.classify("data/demo/tags/items/swords.json", 48));
    }

    @Test
    void newRegistriesPassThrough() {
        assertEquals(new DatapackPaths.Entry("demo", "painting_variant", "demo:p", "json"),
                DatapackPaths.classify("data/demo/painting_variant/p.json", 48));
        assertEquals(new DatapackPaths.Entry("demo", "dialog", "demo:d", "json"),
                DatapackPaths.classify("data/demo/dialog/d.json", 48));
    }

    @Test
    void structureExtension() {
        assertEquals(new DatapackPaths.Entry("demo", "structure", "demo:house", "nbt"),
                DatapackPaths.classify("data/demo/structure/house.nbt", 48));
        assertNull(DatapackPaths.classify("data/demo/structure/house.json", 48));
        assertNull(DatapackPaths.classify("data/demo/function/a.json", 48));
    }

    @Test
    void rejectsBadNames() {
        assertNull(DatapackPaths.classify("data/Demo/function/a.mcfunction", 48));
        assertNull(DatapackPaths.classify("data/demo/function/A.mcfunction", 48));
        assertNull(DatapackPaths.classify("data/demo/function/._a.mcfunction", 48));
        assertNull(DatapackPaths.classify("data/demo//a.json", 48));
        assertNull(DatapackPaths.classify("assets/demo/models/a.json", 48));
        assertNull(DatapackPaths.classify("data/demo/function.mcfunction", 48));
        assertNull(DatapackPaths.classify("data/demo/tags/a.json", 48));
        assertNull(DatapackPaths.classify("data/demo/function/../a.mcfunction", 48));
        assertNull(DatapackPaths.classify("data/demo/recipe/.json", 48));
    }
}
