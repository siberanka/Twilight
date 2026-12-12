package com.siberanka.twilight.network;
import org.cloudburstmc.nbt.NbtMap;
import org.cloudburstmc.nbt.NbtType;
import org.junit.jupiter.api.Test;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;
class HorseArmorSlotsTest {
    @Test void limitsCatalogAndSkipsInvalidIdentifiers(@org.junit.jupiter.api.io.TempDir java.nio.file.Path dir) throws Exception {
        var path = dir.resolve("pack.zip");
        var json = new StringBuilder("{\"items\":{\"minecraft:horsearmoriron\":[{\"bedrock_identifier\":\"Bad Id!\"}");
        for (int i = 0; i < 257; i++) {
            json.append(",{\"bedrock_identifier\":\"twilight:item_").append(i).append("\"}");
        }
        json.append("]}}");
        try (var zip = new java.util.zip.ZipOutputStream(java.nio.file.Files.newOutputStream(path))) {
            zip.putNextEntry(new java.util.zip.ZipEntry("twilight/geyser_item_mappings.json"));
            zip.write(json.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8));
            zip.closeEntry();
        }
        var result = HorseArmorSlots.read(path, java.util.logging.Logger.getAnonymousLogger());
        assertEquals(256, result.size());
        assertTrue(result.contains("twilight:item_255"));
        assertFalse(result.contains("twilight:item_256"));
        assertFalse(result.contains("Bad Id!"));
    }
    @Test void handlesActualGeyser1318NestedMountSlot() {
        NbtMap slot = NbtMap.builder().putCompound("slotItem", NbtMap.builder()
                .putString("Name", "minecraft:horsearmoriron").putShort("Aux", (short)32767).build()).build();
        NbtMap armor = NbtMap.builder().putList("acceptedItems", NbtType.COMPOUND, List.of(slot))
                .putInt("slotNumber", 1).build();
        NbtMap original = NbtMap.builder().putList("slots", NbtType.COMPOUND, List.of(armor)).build();
        NbtMap result = HorseArmorSlots.rewrite(original, Set.of("twilight:reinforced"));
        NbtMap mapped = result.getList("slots", NbtType.COMPOUND).getFirst();
        var accepted = mapped.getList("acceptedItems", NbtType.COMPOUND);
        assertEquals(2, accepted.size());
        assertEquals("twilight:reinforced", accepted.get(1).getCompound("slotItem").getString("Name"));
        assertEquals(32767, accepted.get(1).getCompound("slotItem").getShort("Aux"));
        assertEquals(original.getList("slots", NbtType.COMPOUND).getFirst(), armor);
        assertSame(result, HorseArmorSlots.rewrite(result, Set.of("twilight:reinforced")));
    }

    @Test void extendsArmorWithoutTouchingSaddle() {
        NbtMap armor = NbtMap.builder().putList("acceptedItems", NbtType.STRING, List.of("minecraft:horsearmorleather")).build();
        NbtMap saddle = NbtMap.builder().putList("acceptedItems", NbtType.STRING, List.of("minecraft:saddle")).build();
        NbtMap original = NbtMap.builder().putCompound("armor", armor).putCompound("saddle", saddle).build();
        NbtMap result = HorseArmorSlots.rewrite(original, Set.of("twilight:reinforced"));
        assertEquals(List.of("minecraft:horsearmorleather", "twilight:reinforced"), result.getCompound("armor").get("acceptedItems"));
        assertEquals(saddle, result.getCompound("saddle"));
        assertSame(result, HorseArmorSlots.rewrite(result, Set.of("twilight:reinforced")));
    }

    @Test void aNestedEntryWithoutANameDoesNotDisableValidArmourSlots() {
        NbtMap placeholder = NbtMap.builder().putCompound("slotItem", NbtMap.EMPTY).build();
        NbtMap horse = NbtMap.builder().putCompound("slotItem",
                NbtMap.builder().putString("Name", "minecraft:horsearmoriron").build()).build();
        NbtMap input = NbtMap.builder().putList("acceptedItems", NbtType.COMPOUND, List.of(placeholder, horse)).build();
        assertEquals(3, HorseArmorSlots.rewrite(input, Set.of("twilight:reinforced"))
                .getList("acceptedItems", NbtType.COMPOUND).size());
    }
}
