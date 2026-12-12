package com.siberanka.twilight.compiler;

import com.google.gson.*;
import com.siberanka.twilight.config.TwilightConfig;
import com.siberanka.twilight.integration.mob.MobSkinCatalog;
import com.siberanka.twilight.source.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.file.*;
import java.awt.image.BufferedImage;
import java.util.*;
import static org.junit.jupiter.api.Assertions.*;

class MobVariantCompilerTest {
    @TempDir Path root;
    private void write(Path base,String path,String text)throws Exception{
        Path p=base.resolve(path);Files.createDirectories(p.getParent());Files.writeString(p,text);
    }
    private void png(Path base,String path)throws Exception{
        Path p=base.resolve(path);Files.createDirectories(p.getParent());
        Files.write(p,TextureSet.png(new BufferedImage(16,16,BufferedImage.TYPE_INT_ARGB)));
    }
    @Test void enforcesWearableSourceSizeLimit() throws Exception {
        Path source = root.resolve("pack");
        String path = "assets/demo/twilight/equipment/test/head.json";
        write(source, path, "{}" + " ".repeat(512 * 1024 - 2));
        TwilightConfig config = new TwilightConfig(false,true,false,false,40,100,10_000_000,1000,
                false,true,List.of(),"auto",false,false,3);
        try (var index = ResourceIndex.build(List.of(new ContentSource("fixture", ContentSource.Kind.RESOURCE_PACK,
                source, 100)), config)) {
            var failure = assertThrows(java.io.IOException.class, () -> WearableRig.apply(index, "demo:test", "head",
                    "test", new JsonObject(), new HashMap<>()));
            assertEquals("unsupported wearable format", failure.getMessage());
        }
        write(source, path, "{}" + " ".repeat(512 * 1024 - 1));
        try (var index = ResourceIndex.build(List.of(new ContentSource("fixture", ContentSource.Kind.RESOURCE_PACK,
                source, 100)), config)) {
            var failure = assertThrows(java.io.IOException.class, () -> WearableRig.apply(index, "demo:test", "head",
                    "test", new JsonObject(), new HashMap<>()));
            assertEquals("wearable source exceeds 512 KiB", failure.getMessage());
        }
    }

    @Test void limitsUnsupportedEntityTextureNotices() throws Exception {
        Path source = root.resolve("pack");
        for (int i = 0; i < 105; i++) {
            png(source, "assets/minecraft/textures/entity/unknown/skin" + i + ".png");
        }
        TwilightConfig config = new TwilightConfig(false,true,false,false,40,100,10_000_000,1000,
                false,true,List.of(),"auto",false,false,3);
        Map<String,byte[]> output = new HashMap<>();
        List<String> notices = new ArrayList<>();
        try (var index = ResourceIndex.build(List.of(new ContentSource("fixture", ContentSource.Kind.RESOURCE_PACK,
                source, 100)), config)) {
            var result = new MobTextureCompiler(index, new BedrockReference(root.resolve("reference"), false),
                    null, output, notices).compile();
            assertEquals(105, result.unsupported().size());
            assertEquals(100, notices.stream().filter(n -> n.startsWith(
                    "entity texture: no verified Bedrock UV mapping for ")).count());
            assertTrue(output.isEmpty());
        }
    }

    @Test void rejectsOversizedEntityTextureBeforeDecoding() throws Exception {
        Path source = root.resolve("pack");
        Path texture = source.resolve("assets/minecraft/textures/entity/enderdragon/dragon_fireball.png");
        Files.createDirectories(texture.getParent());
        Files.write(texture, new byte[2 * 1024 * 1024 + 1]);
        TwilightConfig config = new TwilightConfig(false,true,false,false,40,100,10_000_000,1000,
                false,true,List.of(),"auto",false,false,3);
        Map<String,byte[]> output = new HashMap<>();
        List<String> notices = new ArrayList<>();
        try (var index = ResourceIndex.build(List.of(new ContentSource("fixture", ContentSource.Kind.RESOURCE_PACK,
                source, 100)), config)) {
            new MobTextureCompiler(index, new BedrockReference(root.resolve("reference"), false),
                    null, output, notices).compile();
            assertTrue(notices.contains("entity texture enderdragon/dragon_fireball.png: Entity PNG exceeds size limit"));
            assertTrue(output.isEmpty());
        }
    }
    @Test void compilesNativeAndConditionalSkinsWithoutReplacingVanillaOutsideRules()throws Exception{
        Path source=root.resolve("pack"),cache=root.resolve("reference"),ref=cache.resolve(BedrockReference.REVISION);
        write(source,"data/demo/cow_variant/end.json","{\"asset_id\":\"demo:entity/cow/end\",\"baby_asset_id\":\"demo:entity/cow/end_baby\"}");
        png(source,"assets/demo/textures/entity/cow/end.png");png(source,"assets/demo/textures/entity/cow/end_baby.png");
        write(source,"assets/minecraft/optifine/mob/skeleton/skeleton.properties","skins.1=2\nbiomes.1=demo:frozen\n");
        png(source,"assets/minecraft/optifine/mob/skeleton/skeleton2.png");
        for(String mob:List.of("cow","skeleton")){
            String controller=mob.equals("cow")?"cow.v3":"skeleton";
            write(ref,"entity/"+mob+".entity.json","{\"minecraft:client_entity\":{\"description\":{\"identifier\":\"minecraft:"+mob+"\",\"textures\":{\"default\":\"textures/entity/"+mob+"\"},\"render_controllers\":[\"controller.render."+controller+"\"]}}}");
            write(ref,"render_controllers/"+controller+".render_controllers.json","{\"render_controllers\":{\"controller.render."+controller+"\":{\"geometry\":\"Geometry.default\",\"textures\":[\"Texture.default\"]}}}");
        }
        TwilightConfig config=new TwilightConfig(false,true,false,false,40,100,10_000_000,1000,false,true,List.of(),"auto",false,false,3);
        Map<String,byte[]> output=new HashMap<>();List<String> notices=new ArrayList<>();
        try(var index=ResourceIndex.build(List.of(new ContentSource("fixture",ContentSource.Kind.DATAPACK,source,100)),config)){
            var result=new MobVariantCompiler(index,new BedrockReference(cache,false),output,notices).compile();
            assertEquals(2,result.mobs(),notices.toString());
            assertEquals(2,result.skins());
            assertTrue(output.containsKey(MobSkinCatalog.PATH));
            assertTrue(output.containsKey("entity/cow.entity.json"));
            String controller=new String(output.get("render_controllers/twilight_mob_cow.json"),java.nio.charset.StandardCharsets.UTF_8);
            assertTrue(controller.contains("query.is_baby"));assertTrue(controller.contains("Texture.default"));
            assertTrue(controller.contains("twilight:mob_skin"));
        }
    }

    @Test void compilesLayeredVillagerBiomeSkins() throws Exception {
        Path source=root.resolve("pack"),cache=root.resolve("reference"),ref=cache.resolve(BedrockReference.REVISION);
        write(source,"assets/minecraft/optifine/mob/villager/type/plains.properties","skins.1=2\n");
        png(source,"assets/minecraft/optifine/mob/villager/type/plains2.png");
        write(ref,"entity/villager_v2.entity.json","{\"minecraft:client_entity\":{\"description\":{\"identifier\":\"minecraft:villager_v2\",\"textures\":{},\"render_controllers\":[\"controller.render.villager_v3_masked\"]}}}");
        write(ref,"render_controllers/villager_v3.render_controllers.json","{\"render_controllers\":{\"controller.render.villager_v3_masked\":{\"textures\":[\"Texture.default\"]},\"controller.render.villager_v3_level\":{\"textures\":[\"Texture.default\"]}}}");
        TwilightConfig config=new TwilightConfig(false,true,false,false,40,100,10_000_000,1000,false,true,List.of(),"auto",false,false,3);
        Map<String,byte[]> output=new HashMap<>();
        List<String> notices=new ArrayList<>();
        try(var index=ResourceIndex.build(List.of(new ContentSource("fixture",ContentSource.Kind.DATAPACK,source,100)),config)){
            var result=new MobVariantCompiler(index,new BedrockReference(cache,false),output,notices).compile();
            assertEquals(1,result.mobs(),notices.toString());
            assertTrue(output.containsKey("render_controllers/twilight_mob_villager.json"));
            // The first two SHA-256 bytes of the type and source key yield skin id 29303.
            assertTrue(output.containsKey("textures/twilight_mobs/villager_biome_29303_adult.png"));
            JsonObject catalog=JsonParser.parseString(new String(output.get(MobSkinCatalog.PATH),java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
            assertEquals("minecraft:villager_v2",catalog.getAsJsonObject("mobs").getAsJsonObject("minecraft:villager#biome").get("bedrock").getAsString());
            List<String> missingNotices=new ArrayList<>();
            assertDoesNotThrow(() -> new MobVariantCompiler(index,new BedrockReference(root.resolve("missing"),false),new HashMap<>(),missingNotices).compile());
            assertTrue(missingNotices.stream().anyMatch(n -> n.contains("native layered renderer unavailable")));
        }
    }

    @Test void withMissingNativeRendererDoesNotPublishUnreferencedVariantTextures() throws Exception {
        Path source = root.resolve("pack");
        write(source, "data/demo/cow_variant/custom.json", "{\"asset_id\":\"demo:entity/cow/custom\"}");
        png(source, "assets/demo/textures/entity/cow/custom.png");
        TwilightConfig config = new TwilightConfig(false,true,false,false,40,100,10_000_000,1000,
                false,true,List.of(),"auto",false,false,3);
        Map<String,byte[]> output = new HashMap<>();
        List<String> notices = new ArrayList<>();
        try (var index = ResourceIndex.build(List.of(new ContentSource("fixture", ContentSource.Kind.DATAPACK,
                source, 100)), config)) {
            var result = new MobVariantCompiler(index, new BedrockReference(root.resolve("reference"), false),
                    output, notices).compile();
            assertEquals(0, result.mobs());
            assertTrue(output.isEmpty());
            assertTrue(notices.stream().anyMatch(notice -> notice.contains("renderer unavailable")));
        }
    }
}
