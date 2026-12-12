package com.siberanka.twilight.integration.mob;
import org.cloudburstmc.nbt.NbtMap;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
class SpearComponentsBridgeTest {
    @Test void completesNativeLongUseWithoutReplacingCustomIdentity() {
        var reach=NbtMap.builder().putFloat("min",1f).putFloat("max",6f).build();
        var old=NbtMap.builder().putString("name","twilight:test")
            .putCompound("components",NbtMap.builder()
              .putCompound("minecraft:kinetic_weapon",NbtMap.builder().putCompound("reach",reach).putShort("delay",(short)9).build())
              .putCompound("item_properties",NbtMap.builder().putInt("max_stack_size",1).putString("icon","custom").build())
              .build()).build();
        var patched=SpearComponentsBridge.complete(old,null,"diamond");
        var components=patched.getCompound("components");
        assertEquals("twilight:test",patched.getString("name"));
        assertEquals("custom",components.getCompound("item_properties").getString("icon"));
        assertEquals(72000,components.getCompound("item_properties").getInt("use_duration"));
        assertFalse(components.getCompound("item_properties").getBoolean("can_destroy_in_creative"));
        assertEquals(3600f,components.getCompound("minecraft:use_modifiers").getFloat("use_duration"));
        var kinetic=components.getCompound("minecraft:kinetic_weapon");
        assertEquals(9,kinetic.getShort("delay"));
        assertEquals(reach,kinetic.getCompound("reach"));
        assertEquals(200,kinetic.getCompound("damage_conditions").getShort("max_duration"));
        assertEquals(130,kinetic.getCompound("knockback_conditions").getShort("max_duration"));
        assertEquals(60,kinetic.getCompound("dismount_conditions").getShort("max_duration"));
        assertFalse(old.getCompound("components").containsKey("minecraft:use_modifiers"));
        assertEquals(patched,SpearComponentsBridge.complete(patched,null,"diamond"));
    }
}
