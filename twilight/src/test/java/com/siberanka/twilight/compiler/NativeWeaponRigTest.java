package com.siberanka.twilight.compiler;
import com.google.gson.*;
import org.junit.jupiter.api.Test;
import java.util.List;
import java.util.Map;
import static org.junit.jupiter.api.Assertions.*;
class NativeWeaponRigTest {
    @Test void tridentUsesNativePoleAndController() {
        JsonObject geometry = JsonParser.parseString("""
            {"minecraft:geometry":[{"bones":[{"name":"bone","pivot":[0,8,0],"cubes":[{"size":[1,31,1]}]}]}]}
            """).getAsJsonObject();
        NativeWeaponRig.tridentGeometry(geometry);
        var bone = geometry.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject().getAsJsonArray("bones").get(0).getAsJsonObject();
        assertEquals("pole",bone.get("name").getAsString());
        assertEquals(24,bone.getAsJsonArray("pivot").get(1).getAsInt());
        var d = NativeWeaponRig.trident("twilight:test","geometry.test","textures/test").getAsJsonObject("minecraft:attachable").getAsJsonObject("description");
        assertEquals("controller.animation.trident.wield",d.getAsJsonObject("animations").get("wield").getAsString());
        assertTrue(d.getAsJsonObject("animations").has("wield_first_person_riptide"));
    }
    @Test void preservesNativeWeaponCategoriesWithoutInventingBowTags() {
        assertEquals(java.util.List.of("minecraft:is_spear"),NativeWeaponRig.nativeTags("minecraft:netherite_spear"));
        assertEquals(java.util.List.of("minecraft:is_trident"),NativeWeaponRig.nativeTags("minecraft:trident"));
        assertEquals(java.util.List.of("minecraft:is_sword","minecraft:is_tool"),NativeWeaponRig.nativeTags("minecraft:mace"));
        assertEquals(java.util.List.of("minecraft:is_sword","minecraft:is_tool"),NativeWeaponRig.nativeTags("minecraft:iron_sword"));
        assertTrue(NativeWeaponRig.nativeTags("minecraft:bow").isEmpty());
        assertTrue(NativeWeaponRig.nativeTags("minecraft:crossbow").isEmpty());
        assertTrue(NativeWeaponRig.nativeTags("minecraft:paper").isEmpty());
    }

    @Test void identicalTridentMeshesKeepSeparatelyAuthoredIdleAndThrowPoses() {
        var elements = JsonParser.parseString("[{\"from\":[7,0,7],\"to\":[9,16,9]}]").getAsJsonArray();
        var textures = Map.of("pole", "demo:item/pole");
        var held = new ResolvedJavaModel("demo:idle", elements, textures, new JsonObject(), false, false);
        var throwPose = JsonParser.parseString("{\"firstperson_righthand\":{\"rotation\":[0,45,0]}}").getAsJsonObject();
        var throwing = new ResolvedJavaModel("demo:throw", elements, textures, throwPose, false, false);
        assertTrue(NativeWeaponRig.tridentCompatible(List.of(held, held)));
        assertFalse(NativeWeaponRig.tridentCompatible(List.of(held, throwing)));
    }
    @Test void authoredSpearDoesNotApplyTextureMeshIdleOffsets() {
        JsonObject geometry=JsonParser.parseString("""
            {"minecraft:geometry":[{"bones":[{"name":"bone","binding":"q.item_slot_to_bone_name(c.item_slot)","pivot":[0,8,0],"cubes":[]}]}]}
            """).getAsJsonObject();
        NativeWeaponRig.spearGeometry(geometry);
        JsonArray bones=geometry.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject().getAsJsonArray("bones");
        assertEquals("spear",bones.get(0).getAsJsonObject().get("name").getAsString());
        assertTrue(bones.get(0).getAsJsonObject().has("binding"));
        assertEquals("spear",bones.get(1).getAsJsonObject().get("parent").getAsString());
        assertFalse(bones.get(1).getAsJsonObject().has("binding"));
        assertEquals(8,bones.get(0).getAsJsonObject().getAsJsonArray("pivot").get(1).getAsInt());
        JsonObject attach=BedrockPackCompiler.attachable("twilight:test","test","textures/test",false,null);
        JsonObject poses=JsonParser.parseString("{\"animations\":{}}").getAsJsonObject();
        NativeWeaponRig.authoredSpear(attach,poses,"test");
        assertTrue(attach.toString().contains("third_person_right"));
        var d=attach.getAsJsonObject("minecraft:attachable").getAsJsonObject("description");
        assertEquals("controller.animation.spear.held",d.getAsJsonObject("animations").get("held").getAsString());
        assertTrue(attach.toString().contains("held_third_person"));
        assertTrue(poses.toString().contains("spear_hit_sound"));
        assertFalse(poses.toString().contains("-27.0"));
        assertFalse(d.getAsJsonObject("scripts").has("pre_animation"));
        assertFalse(d.getAsJsonObject("scripts").toString().contains("first_person_right"));
        assertTrue(d.getAsJsonObject("scripts").toString().contains("first_person_left"));
        assertEquals("bone_shaft",bones.get(2).getAsJsonObject().get("name").getAsString());
        assertEquals("bone",bones.get(2).getAsJsonObject().get("parent").getAsString());
        assertTrue(bones.get(2).getAsJsonObject().has("cubes"));
        assertFalse(bones.get(1).getAsJsonObject().has("cubes"));
    }
    @Test void authoredNativeHeldPoseKeepsGripAndTwistsOnlyLocalShaft() {
        JsonObject display=JsonParser.parseString("""
            {"firstperson_righthand":{"rotation":[20,30,40],"translation":[2,3,4],"scale":[1,1,1]},
             "thirdperson_righthand":{"rotation":[0,0,30]}}
            """).getAsJsonObject();
        var model=new ResolvedJavaModel("demo:spear",new JsonArray(),java.util.Map.of(),display,true,false);
        var normal=BedrockPackCompiler.animations("test",model,false,null).getAsJsonObject("animations");
        var posed=BedrockPackCompiler.authoredSpearPoses("test",model).getAsJsonObject("animations");
        assertEquals(normal.get("animation.twilight.test.first_person_right"),posed.get("animation.twilight.test.first_person_right"));
        assertEquals(normal.get("animation.twilight.test.first_person_left"),posed.get("animation.twilight.test.first_person_left"));
        for(String view:java.util.List.of("first","third")) {
            var idle=posed.getAsJsonObject("animation.twilight.test."+view+"_person_right").getAsJsonObject("bones");
            var motion=posed.getAsJsonObject("animation.twilight.test.spear_"+view+"_delta").getAsJsonObject("bones");
            assertEquals(idle.get("bone"),motion.get("bone"));
            var shaft=motion.getAsJsonObject("bone_shaft").getAsJsonArray("rotation");
            assertEquals(0,shaft.get(0).getAsInt());assertEquals(0,shaft.get(2).getAsInt());
            assertTrue(shaft.get(1).getAsString().contains("c.owning_entity->v.item_use_normalized"));
            assertTrue(shaft.get(1).getAsString().contains("melee_spear_use_attachable_rotation_z"));
            assertFalse(motion.toString().contains("v.twilight_spear_"));

        }
    }
    @Test void spearUsesNativeHeldAndHitControllers() {
        assertTrue(NativeWeaponRig.spear("minecraft:netherite_spear"));
        assertFalse(NativeWeaponRig.spear("minecraft:trident"));
        var d = NativeWeaponRig.spear("twilight:test","textures/test").getAsJsonObject("minecraft:attachable").getAsJsonObject("description");
        assertEquals("geometry.spear",d.getAsJsonObject("geometry").get("default").getAsString());
        assertEquals("controller.animation.spear.hit",d.getAsJsonObject("animations").get("hit_controller").getAsString());
    }
}
