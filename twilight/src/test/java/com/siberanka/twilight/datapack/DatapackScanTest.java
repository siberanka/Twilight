/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.datapack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.junit.jupiter.api.Assertions.assertFalse;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.zip.GZIPOutputStream;
import org.junit.jupiter.api.Test;

class DatapackScanTest {
    @Test
    void summonedDisplayMutationIsProven() {
        Files files = new Files();
        files.put("data/demo/function/spawn.mcfunction", "execute summon item_display run function demo:mutate");
        files.put("data/demo/function/mutate.mcfunction", "item replace entity @s contents with minecraft:barrier\n"
                + "data modify entity @s item.components.\"minecraft:item_model\" set value \"demo:full\"");
        var items = DatapackScan.scan(files, 48).items();
        assertEquals(2, items.size());
        assertEquals("function demo:mutate:2 item", items.get(0).origin());
        assertEquals("minecraft:barrier", items.get(0).appearance().baseItem());
        assertEquals(Optional.of("demo:full"), items.get(0).appearance().itemModel());
        assertTrue(items.get(0).display());
        assertTrue(items.get(0).proven());
        assertEquals("function demo:mutate:1", items.get(1).origin());
        assertEquals("minecraft:barrier", items.get(1).appearance().baseItem());
        assertEquals(Optional.empty(), items.get(1).appearance().itemModel());
        assertFalse(items.get(1).display());
        assertTrue(items.get(1).proven());
    }

    @Test
    void displayAndProvenFlagsFollowCommandContext() {
        Files files = new Files();
        files.put("data/demo/function/a.mcfunction", "summon item_display ~ ~ ~ {item:{id:\"minecraft:paper\",components:{item_model:\"demo:card\"}}}\n"
                + "summon armor_stand ~ ~ ~ {ArmorItems:[{id:\"minecraft:stone\",components:{item_model:\"demo:stone\"}}]}\n"
                + "give @s minecraft:stick[item_model=\"demo:wand\"]");
        var items = DatapackScan.scan(files, 48).items();
        assertEquals(3, items.size());
        assertEquals("function demo:a:1 item", items.get(0).origin());
        assertTrue(items.get(0).display());
        assertTrue(items.get(0).proven());
        assertEquals("function demo:a:2 ArmorItems[0]", items.get(1).origin());
        assertFalse(items.get(1).display());
        assertTrue(items.get(1).proven());
        assertEquals("function demo:a:3", items.get(2).origin());
        assertFalse(items.get(2).display());
        assertTrue(items.get(2).proven());
    }

    @Test
    void structureLimitAndMalformedProblems() throws IOException {
        Files files = new Files();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(bytes))) {
            out.writeByte(10);
            out.writeUTF("");
            for (int i = 0; i < 512; i++) {
                out.writeByte(10);
                out.writeUTF("x");
            }
            for (int i = 0; i < 513; i++) {
                out.writeByte(0);
            }
        }
        files.files.put("data/demo/structure/deep.nbt", bytes.toByteArray());
        files.files.put("data/demo/structure/broken.nbt", new byte[] {10, 0});
        List<String> problems = DatapackScan.scan(files, 48).problems();
        assertTrue(problems.contains("demo:deep: nbt too deep"));
        assertFalse(problems.contains("demo:deep: bad nbt"));
        assertTrue(problems.contains("demo:broken: bad nbt"));
    }
    @Test
    void withSourcesCounted() {
        Files files = new Files();
        files.put("data/demo/function/a.mcfunction", "function demo:m with storage demo:s\nfunction demo:m with entity @s Item\nfunction demo:m with block ~ ~ ~ Items[0]");
        files.put("data/demo/function/m.mcfunction", "$say $(x)");
        DatapackScan.Counters counters = DatapackScan.scan(files, 48).counters();
        assertEquals(1, counters.withStorage());
        assertEquals(1, counters.withEntity());
        assertEquals(1, counters.withBlock());
    }

    @Test
    void problemsTotalUncapped() {
        Files files = new Files();
        for (int i = 0; i < 1200; i++) {
            files.put("data/demo/tags/function/t" + i + ".json", "{");
        }
        DatapackScan.Result result = DatapackScan.scan(files, 48);
        assertEquals(1001, result.problems().size());
        assertEquals(1200, result.counters().problemsTotal());
    }
    private static class Files implements DatapackScan.Source {
        final TreeMap<String, byte[]> files = new TreeMap<>();
        void put(String path, String text) {
            files.put(path, text.getBytes(StandardCharsets.UTF_8));
        }
        public List<String> paths() {
            return new ArrayList<>(files.keySet());
        }
        public long size(String path) {
            return files.get(path).length;
        }
        public byte[] read(String path) {
            return files.get(path);
        }
    }

    @Test
    void functionsMacrosAndTags() {
        Files files = new Files();
        files.put("data/demo/function/main.mcfunction", "function #demo:give {item:\"minecraft:stick[minecraft:item_model=\\\"demo:wand\\\"]\"}");
        files.put("data/demo/tags/function/give.json", "{\"values\":[\"demo:give\"]}");
        files.put("data/demo/function/give.mcfunction", "$give @s $(item)");
        DatapackScan.Result result = DatapackScan.scan(files, 48);
        assertEquals(1, result.items().size());
        assertEquals("function demo:give:1", result.items().get(0).origin());
        assertEquals("minecraft:stick", result.items().get(0).appearance().baseItem());
        assertEquals(Optional.of("demo:wand"), result.items().get(0).appearance().itemModel());
    }

    @Test
    void summonAndSetblockNbt() {
        Files files = new Files();
        files.put("data/demo/function/a.mcfunction", "summon item_display ~ ~ ~ {item:{id:\"minecraft:paper\",count:1,components:{\"minecraft:item_model\":\"demo:card\"}}}\nsetblock ~ ~ ~ chest{Items:[{Slot:0b,id:\"minecraft:apple\",count:1}]}");
        DatapackScan.Result result = DatapackScan.scan(files, 48);
        assertEquals(2, result.items().size());
        assertEquals("function demo:a:1 item", result.items().get(0).origin());
        assertEquals(Optional.of("demo:card"), result.items().get(0).appearance().itemModel());
        assertEquals("function demo:a:2 Items[0]", result.items().get(1).origin());
        assertEquals(Optional.empty(), result.items().get(1).appearance().itemModel());
    }

    @Test
    void structureItems() throws IOException {
        Files files = new Files();
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(new GZIPOutputStream(bytes))) {
            out.writeByte(10);
            out.writeUTF("");
            out.writeByte(9);
            out.writeUTF("palette");
            out.writeByte(10);
            out.writeInt(1);
            out.writeByte(8);
            out.writeUTF("Name");
            out.writeUTF("minecraft:chest");
            out.writeByte(0);
            out.writeByte(9);
            out.writeUTF("blocks");
            out.writeByte(10);
            out.writeInt(1);
            out.writeByte(3);
            out.writeUTF("state");
            out.writeInt(0);
            out.writeByte(9);
            out.writeUTF("pos");
            out.writeByte(3);
            out.writeInt(3);
            out.writeInt(0);
            out.writeInt(0);
            out.writeInt(0);
            out.writeByte(10);
            out.writeUTF("nbt");
            out.writeByte(9);
            out.writeUTF("Items");
            out.writeByte(10);
            out.writeInt(1);
            out.writeByte(1);
            out.writeUTF("Slot");
            out.writeByte(0);
            out.writeByte(8);
            out.writeUTF("id");
            out.writeUTF("minecraft:diamond_sword");
            out.writeByte(3);
            out.writeUTF("count");
            out.writeInt(1);
            out.writeByte(10);
            out.writeUTF("components");
            out.writeByte(8);
            out.writeUTF("minecraft:item_model");
            out.writeUTF("demo:blade");
            out.writeByte(0);
            out.writeByte(0);
            out.writeByte(0);
            out.writeByte(0);
            out.writeByte(0);
        }
        files.files.put("data/demo/structure/room.nbt", bytes.toByteArray());
        DatapackScan.Result result = DatapackScan.scan(files, 48);
        assertEquals(1, result.items().size());
        assertEquals("structure demo:room blocks[0].nbt.Items[0]", result.items().get(0).origin());
        assertEquals(Optional.of("demo:blade"), result.items().get(0).appearance().itemModel());
        assertEquals(List.of(new StructureContent.BlockState("minecraft:chest", Map.of())), result.states());
        assertEquals(1, result.counters().structures());
    }

    @Test
    void oldLayoutIgnoredWhenModern() {
        Files files = new Files();
        files.put("data/demo/functions/a.mcfunction", "give @s stick");
        assertEquals(0, DatapackScan.scan(files, 48).items().size());
        assertEquals(1, DatapackScan.scan(files, 41).items().size());
    }

    @Test
    void budgets() {
        Files files = new Files() {
            @Override
            public long size(String path) {
                return path.endsWith("big.mcfunction") ? 5L * 1024 * 1024 : super.size(path);
            }
        };
        files.put("data/demo/function/big.mcfunction", "");
        for (int i = 0; i < 1200; i++) {
            files.put("data/demo/tags/function/t" + i + ".json", "{");
        }
        List<String> problems = DatapackScan.scan(files, 48).problems();
        assertTrue(problems.contains("data/demo/function/big.mcfunction: too large"));
        assertEquals(1001, problems.size());
        assertEquals("more problems omitted", problems.get(1000));
    }
}
