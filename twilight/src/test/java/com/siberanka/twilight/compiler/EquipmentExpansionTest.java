package com.siberanka.twilight.compiler;
import com.google.gson.*;
import org.junit.jupiter.api.Test;
import java.awt.image.BufferedImage;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class EquipmentExpansionTest {
    @Test void deduplicatesPrivateTexturesWithoutTouchingFontsOrNonstandardReferences() throws Exception {
        Map<String,byte[]> files=new LinkedHashMap<>();
        byte[] png=TextureSet.png(new BufferedImage(16,16,BufferedImage.TYPE_INT_ARGB));
        String first="textures/twilight/equipment/a",second="textures/twilight/equipment/b";
        files.put(first+".png",png);files.put(second+".png",png);files.put("font/glyph_F5.png",png);
        files.put("attachables/x.json", BedrockPackCompiler.jsonBytes(JsonParser.parseString(
                "{\"minecraft:attachable\":{\"description\":{\"textures\":{\"default\":\"" + second + "\"}}}}")));
        var stats=PackTextureOptimizer.optimize(files);
        assertEquals(1,stats.removed());assertEquals(1024,stats.rgbaBefore()-stats.rgbaAfter());
        assertTrue(files.containsKey(first+".png"));assertTrue(files.containsKey("font/glyph_F5.png"));
        assertFalse(files.containsKey(second+".png"));
        assertTrue(new String(files.get("attachables/x.json"),java.nio.charset.StandardCharsets.UTF_8).contains(first));
    }

    @Test void leavesNonTextureAttachableFieldsAndTheirReferencesIntact() throws Exception {
        Map<String, byte[]> files = new LinkedHashMap<>();
        byte[] png = TextureSet.png(new BufferedImage(1, 1, BufferedImage.TYPE_INT_ARGB));
        String canonical = "textures/twilight/a", alias = "textures/twilight/b";
        files.put(canonical + ".png", png);
        files.put(alias + ".png", png);
        files.put("attachables/x.json", BedrockPackCompiler.jsonBytes(JsonParser.parseString("""
                {"minecraft:attachable":{"description":{"textures":{"default":"%1$s"},
                  "scripts":{"initialize":["%1$s"]}}}}
                """.formatted(alias))));

        assertEquals(0, PackTextureOptimizer.optimize(files).removed());
        var description = JsonParser.parseString(new String(files.get("attachables/x.json"),
                java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject()
                .getAsJsonObject("minecraft:attachable").getAsJsonObject("description");
        assertEquals(canonical, description.getAsJsonObject("textures").get("default").getAsString());
        assertEquals(alias, description.getAsJsonObject("scripts").getAsJsonArray("initialize").get(0).getAsString());
        assertTrue(files.containsKey(alias + ".png"));
    }
    @Test void animatedWingsKeepVanillaFallbackAndSeparateSchedules() throws Exception {
        BufferedImage a=new BufferedImage(16,8,BufferedImage.TYPE_INT_ARGB),b=new BufferedImage(16,8,BufferedImage.TYPE_INT_ARGB);
        a.setRGB(0,0,0xffff0000);b.setRGB(0,0,0xff0000ff);
        var plan=new TextureAnimation.Plan(2,new int[]{0,1},List.of(a,b),false,List.of());
        Map<String,byte[]> files=new LinkedHashMap<>();
        var frames=EquipmentAnimation.write(plan,files);
        var attach=EquipmentModels.perPlayerElytraAttachable(List.of("textures/test/a","textures/test/b"));
        EquipmentAnimation.perWearer(attach,List.of("textures/test/a","textures/test/b"),Map.of("textures/test/b",frames),files);
        var desc=attach.getAsJsonObject("minecraft:attachable").getAsJsonObject("description");
        assertEquals(2,desc.getAsJsonArray("render_controllers").size());
        assertTrue(desc.toString().contains("== 2"));
        assertTrue(desc.toString().contains("geometry.elytra"));
        assertTrue(files.containsKey("render_controllers/elytra_2_equipment.json"));
    }
    @Test void importsExplicitWearableGeometryAndAnimation() throws Exception {
        var attach=EquipmentModels.vanillaElytraAttachable("textures/test");
        JsonObject rig=JsonParser.parseString("""
            {"format":1,"geometry":{"format_version":"1.16.0","minecraft:geometry":[
            {"description":{"identifier":"geometry.source","texture_width":64,"texture_height":32},
            "bones":[{"name":"head","pivot":[0,24,0],"cubes":[{"origin":[-4,24,-4],"size":[8,8,8],"uv":[0,0]}]}]}]},
            "animations":{"pulse":{"loop":true,"bones":{"head":{"scale":[1,1,1]}}}}}
            """).getAsJsonObject();
        Map<String,byte[]> files=new LinkedHashMap<>();
        WearableRig.compile(rig,"demo",attach,files);
        assertTrue(files.containsKey("models/entity/wearable_demo.geo.json"));
        assertTrue(files.containsKey("animations/wearable_demo.json"));
        assertTrue(attach.toString().contains("geometry.twilight.wearable_demo"));
    }

    @Test void rejectsUnsupportedWearableControllerSideEffects() {
        var attach = EquipmentModels.vanillaElytraAttachable("textures/test");
        JsonObject rig = JsonParser.parseString("""
            {"format":1,"geometry":{"format_version":"1.16.0","minecraft:geometry":[
            {"description":{"identifier":"geometry.source","texture_width":64,"texture_height":32},
            "bones":[{"name":"head","pivot":[0,24,0],"cubes":[{"origin":[-4,24,-4],"size":[8,8,8],"uv":[0,0]}]}]}]},
            "animations":{"pulse":{"loop":true,"bones":{"head":{"scale":[1,1,1]}}}},
            "controllers":{"wear":{"states":{"default":{"on_entry":["unexpected"],"animations":["pulse"]}}}}}
            """).getAsJsonObject();
        Map<String, byte[]> files = new LinkedHashMap<>();
        assertThrows(java.io.IOException.class, () -> WearableRig.compile(rig, "demo", attach, files));
        assertTrue(files.isEmpty());
    }
}
