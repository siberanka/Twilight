/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.datapack;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Map;
import java.util.Set;
import org.junit.jupiter.api.Test;

class NbtItemsTest {
    @Test
    void longNestedPathsAreBounded() {
        String key = "k".repeat(2000);
        Nbt nested = new Nbt.CompoundTag(Map.of());
        for (int i = 0; i < 600; i++) {
            nested = new Nbt.CompoundTag(Map.of(key, nested));
        }
        Nbt root = new Nbt.CompoundTag(Map.of("nested", nested, "Items", new Nbt.ListTag(List.of(
                new Nbt.CompoundTag(Map.of("id", new Nbt.StringTag("stone")))))));
        var items = NbtItems.find(root);
        var problems = NbtItems.problems(root);
        assertEquals(1, items.size());
        assertEquals("Items[0]", items.get(0).path());
        assertTrue(items.stream().allMatch(item -> item.path().length() <= 1024));
        assertEquals(1, problems.size());
        assertTrue(problems.get(0).endsWith(": depth limit"));
        assertTrue(problems.get(0).length() - ": depth limit".length() <= 1024);
    }

    @Test
    void itemDisplay() {
        var items = NbtItems.find(SnbtParser.parse("{item:{id:\"stick\",components:{\"minecraft:item_model\":\"a:b\"}}}"));
        assertEquals(1, items.size());
        assertEquals("item", items.get(0).path());
        assertEquals("minecraft:stick", items.get(0).item().id());
        assertEquals(new Nbt.StringTag("a:b"), items.get(0).item().components().get("minecraft:item_model"));
        assertEquals(-1, items.get(0).item().end());
        assertEquals(1, NbtItems.find(SnbtParser.parse("{item:{id:\"minecraft:stick\"}}")).size());
    }

    @Test
    void legacyArmorStand() {
        var items = NbtItems.find(SnbtParser.parse("{HandItems:[{id:\"minecraft:bow\",Count:1b,tag:{CustomModelData:5}},{}],ArmorItems:[{},{},{},{id:\"minecraft:carved_pumpkin\",Count:1b}]}"));
        assertEquals(List.of("HandItems[0]", "ArmorItems[3]"), items.stream().map(NbtItems.Found::path).toList());
        assertEquals(new Nbt.IntTag(5), items.get(0).item().legacyTag().values().get("CustomModelData"));
    }

    @Test
    void modernEquipment() {
        var items = NbtItems.find(SnbtParser.parse("{equipment:{mainhand:{id:\"minecraft:trident\",count:1},head:{id:\"minecraft:diamond_helmet\",count:1,components:{\"!minecraft:trim\":{}}}}}"));
        assertEquals(List.of("equipment.mainhand", "equipment.head"), items.stream().map(NbtItems.Found::path).toList());
        assertEquals(Set.of("minecraft:trim"), items.get(1).item().removedComponents());
    }

    @Test
    void chestAndShulker() {
        var items = NbtItems.find(SnbtParser.parse("{Items:[{Slot:0b,id:\"minecraft:shulker_box\",count:1,components:{\"minecraft:container\":[{slot:0,item:{id:\"minecraft:apple\",count:2}}]}}]}"));
        assertEquals(List.of("Items[0]", "Items[0].components.minecraft:container[0].item"), items.stream().map(NbtItems.Found::path).toList());
        assertEquals("minecraft:apple", items.get(1).item().id());
    }

    @Test
    void passengersAreEntities() {
        var items = NbtItems.find(SnbtParser.parse("{Passengers:[{id:\"minecraft:item_display\",item:{id:\"minecraft:stick\",count:1}}]}"));
        assertEquals(1, items.size());
        assertEquals("Passengers[0].item", items.get(0).path());
    }

    @Test
    void bundleAndCrossbow() {
        var items = NbtItems.find(SnbtParser.parse("{Items:[{id:\"bundle\",components:{\"minecraft:bundle_contents\":[{id:\"apple\"},{id:\"stick\"}]}},{id:\"crossbow\",components:{\"minecraft:charged_projectiles\":[{id:\"arrow\"}]}}]}"));
        assertEquals(List.of("Items[0]", "Items[0].components.minecraft:bundle_contents[0]", "Items[0].components.minecraft:bundle_contents[1]", "Items[1]", "Items[1].components.minecraft:charged_projectiles[0]"), items.stream().map(NbtItems.Found::path).toList());
    }

    @Test
    void missingIdIsProblem() {
        Nbt root = SnbtParser.parse("{Item:{Slot:1b}}");
        assertTrue(NbtItems.find(root).isEmpty());
        assertEquals(List.of("Item: missing id"), NbtItems.problems(root));
    }

    @Test
    void equipmentLootTableIsNotAnItem() {
        Nbt root = SnbtParser.parse("{equipment:{loot_table:\"example:loot\",slot_drop_chances:{head:0.5f}}}");
        assertTrue(NbtItems.find(root).isEmpty());
        assertTrue(NbtItems.problems(root).isEmpty());
    }

    @Test
    void equipmentSlotIsAnItem() {
        Nbt root = SnbtParser.parse("{equipment:{mainhand:{id:\"minecraft:stick\"}}}");
        var items = NbtItems.find(root);
        assertEquals(1, items.size());
        assertEquals("minecraft:stick", items.get(0).item().id());
        assertEquals("equipment.mainhand", items.get(0).path());
        assertTrue(NbtItems.problems(root).isEmpty());
    }

    @Test
    void partialItemIsProblem() {
        Nbt root = SnbtParser.parse("{Item:{components:{}}}");
        assertTrue(NbtItems.find(root).isEmpty());
        assertEquals(List.of("Item: partial item"), NbtItems.problems(root));
    }

    @Test
    void emptyItemIsIgnored() {
        Nbt root = SnbtParser.parse("{Item:{}}");
        assertTrue(NbtItems.find(root).isEmpty());
        assertTrue(NbtItems.problems(root).isEmpty());
    }

    @Test
    void unknownItemContentsStillMissId() {
        Nbt root = SnbtParser.parse("{Item:{other:1}}");
        assertTrue(NbtItems.find(root).isEmpty());
        assertEquals(List.of("Item: missing id"), NbtItems.problems(root));
    }

    @Test
    void itemLimit() {
        StringBuilder text = new StringBuilder("{Items:[");
        for (int i = 0; i < 10001; i++) {
            if (i > 0) {
                text.append(',');
            }
            text.append("{id:\"stone\"}");
        }
        text.append("]}");
        Nbt root = SnbtParser.parse(text.toString());
        assertEquals(10000, NbtItems.find(root).size());
        assertEquals(List.of("Items[10000]: item limit"), NbtItems.problems(root));
    }
}
