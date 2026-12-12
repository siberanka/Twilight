package com.siberanka.twilight.integration.mob;

import java.util.*;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import com.siberanka.twilight.integration.mob.MobSkinCatalog.*;

class MobSkinCatalogTest {
    @Test void conditionalSkinsNeverLeakToOverworldAndRoundTrip(){
        var uuid=UUID.fromString("12345678-0000-0000-0000-000000000000");
        var catalog=new MobSkinCatalog(Map.of("minecraft:skeleton",new Mob("minecraft:skeleton",List.of(
                new Rule(null,Set.of("demo:frozen"),null,List.of(new Choice(3,3),new Choice(4,2))),
                new Rule(null,Set.of("minecraft:the_end","demo:frozen"),null,List.of(new Choice(2,1))))),
                "minecraft:cow",new Mob("minecraft:cow",List.of(
                        new Rule("demo:end",Set.of(),null,List.of(new Choice(99,1)))))));
        var restored=MobSkinCatalog.parse(catalog.toJson());
        var skeleton=restored.mobs().get("minecraft:skeleton");
        assertEquals(0,skeleton.select(uuid,null,"minecraft:plains",Set.of()));
        assertEquals(2,skeleton.select(uuid,null,"minecraft:the_end",Set.of()));
        assertTrue(Set.of(3,4).contains(skeleton.select(uuid,null,"demo:frozen",Set.of())));
        assertEquals(skeleton.select(uuid,null,"demo:frozen",Set.of()),skeleton.select(uuid,null,"demo:frozen",Set.of()));
        var cow=restored.mobs().get("minecraft:cow");
        assertEquals(0,cow.select(uuid,"minecraft:temperate","minecraft:the_end",Set.of()));
        assertEquals(99,cow.select(uuid,"demo:end","minecraft:plains",Set.of()));
    }
    @Test void tagRulesRequireActualEntityTag(){
        var rule=new Rule(null,Set.of(),"*demo.custom*",List.of(new Choice(8,1)));
        var mob=new Mob("minecraft:zombie",List.of(rule));UUID uuid=new UUID(1,2);
        assertEquals(0,mob.select(uuid,null,"minecraft:plains",Set.of()));
        assertEquals(8,mob.select(uuid,null,"minecraft:plains",Set.of("demo.custom.variant")));
    }

    @Test void invalidBiomeConditionsCannotBecomeAnUnconditionalSkin() {
        var mob = new Mob("minecraft:skeleton", List.of(
                new Rule(null, Set.of("incomplete"), null, List.of(new Choice(9, 1))),
                new Rule(null, Set.of("demo:frozen"), null, List.of(new Choice(2, 1)))));
        var restored = MobSkinCatalog.parse(new MobSkinCatalog(Map.of(
                "minecraft:skeleton", mob,
                "other:skeleton", mob)).toJson());
        UUID uuid = new UUID(8, 4);
        assertEquals(List.of("minecraft:skeleton"), restored.channels("minecraft:skeleton"));
        assertTrue(restored.channels("other:skeleton").isEmpty());
        assertEquals(0, restored.mobs().get("minecraft:skeleton").select(uuid, null, "minecraft:plains", Set.of()));
        assertEquals(2, restored.mobs().get("minecraft:skeleton").select(uuid, null, "demo:frozen", Set.of()));
    }
}
