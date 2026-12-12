/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.datapack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;

import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;

class StructureContentTest {
    @Test
    void newPaletteKeys() {
        var result = StructureContent.read(SnbtParser.parse("{DataVersion:5125,palette:[{id:\"minecraft:deepslate\",properties:{axis:\"y\"}},{id:\"stone\"}]}"));
        assertEquals(5125, result.dataVersion());
        assertEquals(List.of(new StructureContent.BlockState("minecraft:deepslate", Map.of("axis", "y")), new StructureContent.BlockState("minecraft:stone", Map.of())), result.states());
        assertEquals(List.of(), result.problems());
    }

    @Test
    void mixedPaletteKeys() {
        var result = StructureContent.read(SnbtParser.parse("{palettes:[[{Name:\"minecraft:deepslate\",Properties:{axis:\"y\"}}],[{id:\"minecraft:deepslate\",properties:{axis:\"y\"}}]]}"));
        assertEquals(List.of(new StructureContent.BlockState("minecraft:deepslate", Map.of("axis", "y"))), result.states());
        assertEquals(List.of(), result.problems());
    }

    @Test
    void nameWinsOverId() {
        var result = StructureContent.read(SnbtParser.parse("{palette:[{Name:\"minecraft:dirt\",id:\"minecraft:stone\"}]}"));
        assertEquals(List.of(new StructureContent.BlockState("minecraft:dirt", Map.of())), result.states());
        assertEquals(List.of(), result.problems());
    }

    @Test
    void chestWithItems() {
        var result = StructureContent.read(SnbtParser.parse("{palette:[{Name:\"minecraft:chest\",Properties:{facing:\"north\",waterlogged:\"false\"}},{Name:\"air\"}],blocks:[{state:0,pos:[0,0,0],nbt:{id:\"minecraft:chest\",Items:[{Slot:0b,id:\"minecraft:stick\",count:1,components:{\"minecraft:item_model\":\"demo:wand\"}}]}},{state:1,pos:[1,0,0]}]}"));
        assertEquals(List.of("blocks[0].nbt.Items[0]"), result.items().stream().map(NbtItems.Found::path).toList());
        assertEquals(List.of(new StructureContent.BlockState("minecraft:chest", Map.of("facing", "north", "waterlogged", "false")), new StructureContent.BlockState("minecraft:air", Map.of())), result.states());
        assertEquals(List.of(), result.problems());
    }

    @Test
    void entities() {
        var result = StructureContent.read(SnbtParser.parse("{palette:[],entities:[{pos:[0.5d,0d,0.5d],blockPos:[0,0,0],nbt:{id:\"minecraft:item_frame\",Item:{id:\"minecraft:map\",count:1}}},{pos:[1d,0d,1d],blockPos:[1,0,1],nbt:{id:\"item_display\",item:{id:\"minecraft:diamond\",count:1}}}]}"));
        assertEquals(List.of("entities[0].nbt.Item", "entities[1].nbt.item"), result.items().stream().map(NbtItems.Found::path).toList());
        assertEquals(List.of("minecraft:item_frame", "minecraft:item_display"), result.entityTypes());
    }

    @Test
    void palettesVariants() {
        var result = StructureContent.read(SnbtParser.parse("{palettes:[[{Name:\"stone\"}],[{Name:\"stone\"},{Name:\"dirt\"}]]}"));
        assertEquals(List.of(new StructureContent.BlockState("minecraft:stone", Map.of()), new StructureContent.BlockState("minecraft:dirt", Map.of())), result.states());
    }

    @Test
    void problems() {
        assertEquals(List.of("no palette"), StructureContent.read(SnbtParser.parse("{}")).problems());
        assertEquals(List.of("blocks[0]: bad state"), StructureContent.read(SnbtParser.parse("{palette:[{Name:\"stone\"}],blocks:[{state:5}]}")).problems());
        assertEquals(List.of("palette[0]: no name"), StructureContent.read(SnbtParser.parse("{palette:[{}]}")).problems());
        assertEquals(List.of("not a compound"), StructureContent.read(SnbtParser.parse("[]")).problems());
    }

    @Test
    void legacyItems() {
        var result = StructureContent.read(SnbtParser.parse("{palette:[{Name:\"chest\"}],blocks:[{state:0,nbt:{Items:[{Slot:0b,id:\"minecraft:bow\",Count:1b,tag:{CustomModelData:7}}]}}]}"));
        assertEquals(List.of("blocks[0].nbt.Items[0]"), result.items().stream().map(NbtItems.Found::path).toList());
        assertNotNull(result.items().get(0).item().legacyTag());
    }
}
