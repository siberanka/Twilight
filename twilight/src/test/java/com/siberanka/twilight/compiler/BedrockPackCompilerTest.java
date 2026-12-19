package com.siberanka.twilight.compiler;

import com.google.gson.JsonArray;
import com.siberanka.twilight.compiler.BedrockPackCompiler.ExperimentalFeature;
import java.util.Set;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.siberanka.twilight.config.TwilightConfig;
import com.siberanka.twilight.source.ContentSource;
import com.siberanka.twilight.source.CustomItemDescriptor;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.Color;
import java.awt.image.BufferedImage;
import java.io.InputStreamReader;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BedrockPackCompilerTest {
    @TempDir Path root;

    @Test
    void playerPatchRequiresWeaponPosesOrVisibleOffhand() {
        assertFalse(BedrockPackCompiler.writesPlayerPatch(false, false, false));
        assertFalse(BedrockPackCompiler.writesPlayerPatch(false, false, true));
        assertFalse(BedrockPackCompiler.writesPlayerPatch(false, true, false));
        assertTrue(BedrockPackCompiler.writesPlayerPatch(false, true, true));
        assertTrue(BedrockPackCompiler.writesPlayerPatch(true, false, false));
    }

    @Test
    void vanillaItemNamesAreWrittenOnlyWhenEnabled() throws Exception {
        Path source = root.resolve("names-pack");
        write(source, "assets/demo/items/gem.json", "{\"model\":{\"type\":\"minecraft:model\",\"model\":\"demo:item/gem\"}}");
        write(source, "assets/demo/models/item/gem.json", cube("demo:item/gem"));
        png(source.resolve("assets/demo/textures/item/gem.png"), Color.CYAN);
        var items = List.of(
                new CustomItemDescriptor("test", "minecraft:paper", Optional.of("demo:gem"), OptionalInt.empty(), "Gem"),
                new CustomItemDescriptor("test", "minecraft:unknown_item", Optional.of("demo:gem"), OptionalInt.empty(), "Gem"));
        var sources = List.of(new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1));
        var on = new BedrockPackCompiler(root.resolve("names-on"), config())
                .withVanillaItemNames(true).build(sources, items);
        var off = new BedrockPackCompiler(root.resolve("names-off"), config()).build(sources, items);
        JsonObject enabled = mappings(on).getAsJsonObject("items");
        JsonObject disabled = mappings(off).getAsJsonObject("items");
        assertEquals("item.paper.name", enabled.getAsJsonArray("minecraft:paper").get(0).getAsJsonObject().get("display_name").getAsString());
        assertFalse(disabled.getAsJsonArray("minecraft:paper").get(0).getAsJsonObject().has("display_name"));
        assertFalse(enabled.getAsJsonArray("minecraft:unknown_item").get(0).getAsJsonObject().has("display_name"));
    }

    @Test
    void vanillaItemNameTableContainsExpectedKeys() {
        assertEquals(Optional.of("item.paper.name"), VanillaItemNames.key("minecraft:paper"));
        assertEquals(Optional.of("tile.wool.black.name"), VanillaItemNames.key("minecraft:black_wool"));
        assertEquals(Optional.of("item.spawn_egg.entity.allay.name"), VanillaItemNames.key("minecraft:allay_spawn_egg"));
        assertTrue(VanillaItemNames.key("minecraft:unknown_item").isEmpty());
    }

    @Test
    void longPackPathsCountsGeyserThreshold() {
        String shortPath = "b".repeat(79);
        String longPath = "a/" + "x".repeat(248);
        List<String> paths = new ArrayList<>(List.of(shortPath, "c".repeat(80), longPath));
        for (int i = 0; i < 30; i++) {
            paths.add("d" + String.format("%02d", i) + "x".repeat(87));
        }
        JsonObject result = BedrockPackCompiler.longPackPaths(paths);
        JsonArray examples = result.getAsJsonArray("examples");
        assertEquals(80, result.get("threshold").getAsInt());
        assertEquals(32, result.get("count").getAsInt());
        assertEquals(25, examples.size());
        assertFalse(examples.toString().contains(shortPath));
        assertEquals(longPath.substring(0, 200) + "...", examples.get(0).getAsString());
        assertEquals(203, examples.get(0).getAsString().length());
        assertTrue(examples.get(0).getAsString().endsWith("..."));
    }

    @Test
    void shortPackHasNoLongPathNotice() throws Exception {
        Path source = root.resolve("short-pack");
        write(source, "assets/demo/items/gem.json", "{\"model\":{\"type\":\"minecraft:model\",\"model\":\"demo:item/gem\"}}");
        write(source, "assets/demo/models/item/gem.json", cube("demo:item/gem"));
        png(source.resolve("assets/demo/textures/item/gem.png"), Color.CYAN);
        var item = new CustomItemDescriptor("test", "minecraft:paper", Optional.of("demo:gem"), OptionalInt.empty(), "Gem");
        var result = new BedrockPackCompiler(root.resolve("short-pack-data"), config())
                .build(List.of(new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1)), List.of(item));
        JsonObject report = JsonParser.parseString(Files.readString(result.outputDirectory().resolve("build-report.json"))).getAsJsonObject();
        assertEquals(0, report.getAsJsonObject("long_pack_paths").get("count").getAsInt());
        assertFalse(report.getAsJsonArray("notices").toString().contains("80 or more characters"));
    }

    @Test
    void longPackPathIsReported() throws Exception {
        Path source = root.resolve("long-pack");
        String name = "long_texture_" + "x".repeat(60);
        write(source, "assets/demo/items/gem.json", "{\"model\":{\"type\":\"minecraft:model\",\"model\":\"demo:item/gem\"}}");
        write(source, "assets/demo/models/item/gem.json", cube("demo:item/" + name));
        png(source.resolve("assets/demo/textures/item/" + name + ".png"), Color.CYAN);
        write(source, "assets/demo/sounds.json", "{\"bell\":{\"sounds\":[\"demo:" + name + "\"]}}");
        ogg(source.resolve("assets/demo/sounds/" + name + ".ogg"), 1);
        var item = new CustomItemDescriptor("test", "minecraft:paper", Optional.of("demo:gem"), OptionalInt.empty(), "Gem");
        var result = new BedrockPackCompiler(root.resolve("long-pack-data"), config())
                .build(List.of(new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1)), List.of(item));
        long count;
        try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            count = zip.stream().filter(entry -> entry.getName().length() >= 80).count();
        }
        assertTrue(count > 0);
        JsonObject report = JsonParser.parseString(Files.readString(result.outputDirectory().resolve("build-report.json"))).getAsJsonObject();
        assertEquals(count, report.getAsJsonObject("long_pack_paths").get("count").getAsLong());
        String notice = count + " pack file paths have 80 or more characters; Geyser warns about them and some Bedrock platforms may not load them (see long_pack_paths in build-report.json)";
        long occurrences = 0;
        for (JsonElement element : report.getAsJsonArray("notices")) {
            if (notice.equals(element.getAsString())) occurrences++;
        }
        assertEquals(1, occurrences);
    }

    @Test
    void reflectedOffhandOnlyChangesFirstPersonLeftTridentUse() {
        JsonObject idleDisplay=JsonParser.parseString("{\"firstperson_righthand\":{\"rotation\":[10,20,30],\"translation\":[1,2,3],\"scale\":[1,1,1]},\"thirdperson_righthand\":{\"rotation\":[5,10,15],\"translation\":[2,3,4],\"scale\":[1,1,1]}}").getAsJsonObject();
        JsonObject useDisplay=JsonParser.parseString("{\"firstperson_righthand\":{\"rotation\":[20,40,60],\"translation\":[4,5,6],\"scale\":[2,2,2]},\"thirdperson_righthand\":{\"rotation\":[15,25,35],\"translation\":[5,6,7],\"scale\":[2,2,2]}}").getAsJsonObject();
        ResolvedJavaModel idle=new ResolvedJavaModel("idle",new JsonArray(),Map.of(),idleDisplay,false,false);
        ResolvedJavaModel use=new ResolvedJavaModel("use",new JsonArray(),Map.of(),useDisplay,false,false);
        JsonObject normal=BedrockPackCompiler.tridentUseAnimations("test",idle,use,false).getAsJsonObject("animations");
        JsonObject reflected=BedrockPackCompiler.tridentUseAnimations("test",idle,use,true).getAsJsonObject("animations");
        for(String suffix:List.of("first_person_left","first_person_right","third_person_right","third_person_left")) {
            String name="animation.twilight.test."+suffix;
            assertNotNull(normal.getAsJsonObject(name));
            assertNotNull(reflected.getAsJsonObject(name));
            if(suffix.equals("first_person_left")) assertNotEquals(normal.getAsJsonObject(name),reflected.getAsJsonObject(name));
            else assertEquals(normal.getAsJsonObject(name),reflected.getAsJsonObject(name));
        }
    }

    @Test
    void materialChangesKeepProviderArmourAndActualWeaponBehaviour() throws Exception {
        Path source=root.resolve("provider-materials");
        write(source,"assets/demo/items/helmet.json","{\"model\":{\"type\":\"minecraft:model\",\"model\":\"demo:item/helmet\"}}");
        write(source,"assets/demo/models/item/helmet.json",
                "{\"parent\":\"minecraft:item/generated\",\"textures\":{\"layer0\":\"demo:armor/test_helmet_icon\"}}");
        png(source.resolve("assets/demo/textures/armor/test_helmet_icon.png"),Color.ORANGE);
        png(source.resolve("assets/demo/textures/armor/test_armor_layer_1.png"),Color.RED);
        png(source.resolve("assets/demo/textures/armor/test_armor_layer_2.png"),Color.GREEN);
        write(source,"assets/demo/items/pole.json","{\"model\":{\"type\":\"minecraft:model\",\"model\":\"demo:item/pole\"}}");
        write(source,"assets/demo/models/item/pole.json",cube("demo:item/pole"));
        png(source.resolve("assets/demo/textures/item/pole.png"),Color.BLUE);
        write(source,"assets/demo/items/shield.json","""
            {"model":{"type":"minecraft:condition","property":"minecraft:using_item",
             "on_false":{"type":"minecraft:model","model":"demo:item/shield"},
             "on_true":{"type":"minecraft:model","model":"demo:item/block"}}}
            """);
        write(source,"assets/demo/models/item/shield.json",cube("demo:item/pole"));
        write(source,"assets/demo/models/item/block.json",cube("demo:item/block"));
        png(source.resolve("assets/demo/textures/item/block.png"),Color.YELLOW);
        List<CustomItemDescriptor> items=new ArrayList<>();
        for(String type:List.of("leather_helmet","diamond_helmet","netherite_helmet","paper"))
            items.add(new CustomItemDescriptor("Oraxen","minecraft:"+type,Optional.of("demo:helmet"),OptionalInt.empty(),"Helmet",
                    Optional.of(new CustomItemDescriptor.Equipment("head",Optional.of("minecraft:leather")))));
        for(String type:List.of("iron_sword","iron_spear","trident"))
            items.add(new CustomItemDescriptor("Oraxen","minecraft:"+type,Optional.of("demo:pole"),OptionalInt.empty(),"Pole"));
        items.add(new CustomItemDescriptor("Oraxen","minecraft:shield",Optional.of("demo:shield"),OptionalInt.empty(),"Shield"));
        var result=new BedrockPackCompiler(root.resolve("provider-materials-data"),config())
                .withExperimentalFeatures(Set.of(ExperimentalFeature.PROVIDER_WEARABLES, ExperimentalFeature.HELD_WEAPONS)).build(
                List.of(new ContentSource("oraxen",ContentSource.Kind.RESOURCE_PACK,source,1)),items);
        assertTrue(result.problems().isEmpty(),result.problems().toString());
        assertEquals(8,result.converted());
        try(ZipFile zip=new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())){
            var mappings=read(zip,"twilight/geyser_item_mappings.json").getAsJsonObject("items");
            String shared=null;
            for(String type:List.of("leather_helmet","diamond_helmet","netherite_helmet","paper")){
                var m=mappings.getAsJsonArray("minecraft:"+type).get(0).getAsJsonObject();
                assertEquals("head",m.getAsJsonObject("components").getAsJsonObject("minecraft:equippable").get("slot").getAsString());
                String safe=m.get("bedrock_identifier").getAsString().substring("twilight:".length());
                var worn=read(zip,"attachables/"+safe+".worn.json").getAsJsonObject("minecraft:attachable").getAsJsonObject("description");
                String texture=worn.getAsJsonObject("textures").get("default").getAsString();
                if(shared==null)shared=texture;else assertEquals(shared,texture,"different materials share the same body texture");
                try(var in=zip.getInputStream(zip.getEntry(texture+".png"))){
                    assertEquals(Color.RED.getRGB(),ImageIO.read(in).getRGB(0,0));
                }
            }
            var spear=mappings.getAsJsonArray("minecraft:iron_spear").get(0).getAsJsonObject();
            var sword=mappings.getAsJsonArray("minecraft:iron_sword").get(0).getAsJsonObject();
            assertTrue(spear.getAsJsonObject("bedrock_options").getAsJsonArray("tags").toString().contains("minecraft:is_spear"));
            assertFalse(sword.getAsJsonObject("bedrock_options").getAsJsonArray("tags").toString().contains("minecraft:is_spear"));
            String spearSafe=spear.get("bedrock_identifier").getAsString().substring("twilight:".length());
            var spearAttach = read(zip,"attachables/"+spearSafe+".json").getAsJsonObject("minecraft:attachable").getAsJsonObject("description");
            var spearAliases = spearAttach.getAsJsonObject("animations");
            assertEquals("controller.animation.spear.held", spearAliases.get("held").getAsString(),
                    "authored spears share native state progression but retain custom grip animations");
            assertEquals("animation.twilight."+spearSafe+".spear_first_delta", spearAliases.get("held_first_person").getAsString());
            assertEquals("animation.twilight."+spearSafe+".spear_third_delta", spearAliases.get("held_third_person").getAsString());
            var spearActive = spearAttach.getAsJsonObject("scripts").getAsJsonArray("animate");
            assertTrue(spearActive.toString().contains("\"held\":\"c.item_slot == 'main_hand'\""));
            assertFalse(spearActive.toString().contains("\"first_person_right\""),"avoid double main-hand grip");
            assertFalse(spearActive.toString().contains("\"third_person_right\""),"avoid double main-hand grip");
            assertTrue(spearActive.toString().contains("\"first_person_left\""));
            assertTrue(spearActive.toString().contains("\"third_person_left\""));
            var spearGeometry=read(zip,"models/entity/geometry."+spearSafe+".geo.json")
                    .getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject().getAsJsonArray("bones");
            assertEquals("spear",spearGeometry.get(0).getAsJsonObject().get("name").getAsString());
            assertEquals("bone_shaft",spearGeometry.get(2).getAsJsonObject().get("name").getAsString());
            assertEquals("bone",spearGeometry.get(2).getAsJsonObject().get("parent").getAsString());
            assertTrue(spearGeometry.get(2).getAsJsonObject().has("cubes"));
            var spearPoses=read(zip,"animations/"+spearSafe+".animation.json").getAsJsonObject("animations");
            for(String view:List.of("first","third")) {
                var idle=spearPoses.getAsJsonObject("animation.twilight."+spearSafe+"."+view+"_person_right").getAsJsonObject("bones");
                var held=spearPoses.getAsJsonObject("animation.twilight."+spearSafe+".spear_"+view+"_delta").getAsJsonObject("bones");
                assertEquals(idle.get("bone"),held.get("bone"),"native state integration must preserve the calibrated grip");
                assertTrue(held.getAsJsonObject("bone_shaft").get("rotation").toString().contains("melee_spear_use_attachable_rotation_z"));
            }
            assertFalse(spearAttach.toString().contains("twilight_spear_aim"));
            var trident=mappings.getAsJsonArray("minecraft:trident").get(0).getAsJsonObject();
            String tridentSafe=trident.get("bedrock_identifier").getAsString().substring("twilight:".length());
            assertTrue(read(zip,"attachables/"+tridentSafe+".json").toString().contains("controller.animation.trident.wield"));
            assertTrue(read(zip,"models/entity/geometry."+tridentSafe+".geo.json").toString().contains("\"name\":\"pole\""));
            var shield=mappings.getAsJsonArray("minecraft:shield").get(0).getAsJsonObject();
            String shieldSafe=shield.get("bedrock_identifier").getAsString().substring("twilight:".length());
            var attach=read(zip,"attachables/"+shieldSafe+".json");
            assertFalse(attach.toString().contains("q.blocking"));
            assertFalse(attach.toString().contains("q.is_blocking"));
            assertFalse(shield.getAsJsonObject("bedrock_options").has("display_handheld"));
            assertNull(zip.getEntry("models/entity/geometry."+shieldSafe+"_state_1.geo.json"));
        }
    }

    @Test
    void modernShieldConversionIgnoresWeaponSwitches() throws Exception {
        Path source=root.resolve("modern-shield-source");
        write(source,"assets/demo/items/shield.json","""
            {"model":{"type":"minecraft:condition","property":"minecraft:using_item",
             "on_false":{"type":"minecraft:model","model":"demo:item/shield"},
             "on_true":{"type":"minecraft:model","model":"demo:item/block"}}}
            """);
        shieldModels(source);
        var item=new CustomItemDescriptor("Oraxen","minecraft:shield",Optional.of("demo:shield"),OptionalInt.empty(),"Shield");
        assertShieldSwitches(source,List.of(item),"modern");
    }

    @Test
    void legacyShieldConversionIgnoresWeaponSwitches() throws Exception {
        Path source=root.resolve("legacy-shield-source");
        write(source,"assets/minecraft/models/item/shield.json","""
            {"overrides":[
              {"predicate":{"custom_model_data":42},"model":"demo:item/shield"},
              {"predicate":{"custom_model_data":42,"blocking":1},"model":"demo:item/block"}]}
            """);
        shieldModels(source);
        assertShieldSwitches(source,List.of(),"legacy");
    }

    private void shieldModels(Path source) throws Exception {
        write(source,"assets/demo/models/item/shield.json",cube("demo:item/shield"));
        write(source,"assets/demo/models/item/block.json",cube("demo:item/block"));
        png(source.resolve("assets/demo/textures/item/shield.png"),Color.BLUE);
        png(source.resolve("assets/demo/textures/item/block.png"),Color.YELLOW);
    }

    private void assertShieldSwitches(Path source,List<CustomItemDescriptor> items,String name) throws Exception {
        var inputs=List.of(new ContentSource("test",ContentSource.Kind.RESOURCE_PACK,source,1));
        var features=List.of(Set.<ExperimentalFeature>of(),Set.of(ExperimentalFeature.HELD_WEAPONS),
                Set.of(ExperimentalFeature.PLAYER_WEAPON_ANIMATIONS));
        JsonObject expectedMapping=null;
        Map<String,byte[]> expectedFiles=null;
        for(int i=0;i<features.size();i++) {
            var result=new BedrockPackCompiler(root.resolve(name+"-shield-data-"+i),config())
                    .withExperimentalFeatures(features.get(i)).build(inputs,items);
            assertTrue(result.problems().isEmpty(),result.problems().toString());
            assertEquals(1,result.converted());
            try(ZipFile zip=new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
                var mapping=read(zip,"twilight/geyser_item_mappings.json").getAsJsonObject("items")
                        .getAsJsonArray("minecraft:shield").get(0).getAsJsonObject();
                assertFalse(mapping.toString().contains("twilight:shield"));
                String safe=mapping.get("bedrock_identifier").getAsString().substring("twilight:".length());
                Map<String,byte[]> files=new LinkedHashMap<>();
                var entries=zip.entries();
                while(entries.hasMoreElements()) {
                    var entry=entries.nextElement();
                    if(entry.getName().contains(safe)) {
                        try(var in=zip.getInputStream(entry)) {
                            files.put(entry.getName(),in.readAllBytes());
                        }
                    }
                    if(entry.getName().endsWith(".json")) {
                        try(var in=zip.getInputStream(entry)) {
                            assertFalse(new String(in.readAllBytes(),StandardCharsets.UTF_8).contains("twilight:shield\""));
                        }
                    }
                }
                assertTrue(files.containsKey("attachables/"+safe+".json"));
                if(expectedMapping==null) {
                    expectedMapping=mapping;
                    expectedFiles=files;
                } else {
                    assertEquals(expectedMapping,mapping);
                    assertEquals(expectedFiles.keySet(),files.keySet());
                    for(String path:expectedFiles.keySet()) assertArrayEquals(expectedFiles.get(path),files.get(path),path);
                }
            }
        }
    }

    @Test
    void yieldedPartialBlockVariantLeavesOtherStates() throws Exception {
        Path source = root.resolve("yield-block-source");
        write(source, "assets/minecraft/blockstates/note_block.json",
                "{\"variants\":{\"instrument=basedrum,note=3\":{\"model\":\"demo:block/ruby\"}}}");
        write(source, "assets/demo/models/block/ruby.json", cube("demo:block/ruby"));
        png(source.resolve("assets/demo/textures/block/ruby.png"), Color.RED);
        var yield = new com.siberanka.twilight.conflicts.Conflicts.CraftEngineYield(true, false, true, false, false,
                Set.of(), Set.of("minecraft:note_block[instrument=basedrum,note=3,powered=false]"), Set.of(), "");
        var result = new BedrockPackCompiler(root.resolve("yield-block-data"), config()).withCraftEngineYield(yield)
                .build(List.of(new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1)), List.of());
        try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            var blocks = read(zip, "twilight/geyser_blocks.json").getAsJsonArray("blocks");
            Set<String> states = new java.util.HashSet<>();
            for (var block : blocks) states.add(block.getAsJsonObject().get("state").getAsString());
            assertFalse(states.contains("minecraft:note_block[instrument=basedrum,note=3,powered=false]"));
            assertTrue(states.contains("minecraft:note_block[instrument=basedrum,note=3,powered=true]"));
        }
        String report = Files.readString(result.outputDirectory().resolve("build-report.json"));
        assertTrue(report.contains("1 block state(s) left to CraftEngine's Geyser extension"));
    }

    @Test
    void yieldedSurfacesOmitSharedFilesAndNoneIsUnchanged() throws Exception {
        Path source = observedStatueSource();
        write(source, "assets/minecraft/font/default.json",
                "{\"providers\":[{\"type\":\"bitmap\",\"file\":\"demo:font/icon.png\",\"height\":8,\"ascent\":7,\"chars\":[\"\\uE120\"]}]}");
        png(source.resolve("assets/demo/textures/font/icon.png"), Color.RED);
        var inputs = List.of(new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1));
        Path data = root.resolve("yield-surfaces-data");
        var first = new BedrockPackCompiler(data, config()).build(inputs, List.of());
        Map<String, byte[]> files = new LinkedHashMap<>();
        try (var paths = Files.walk(first.outputDirectory())) {
            for (Path path : paths.filter(Files::isRegularFile).toList()) {
                files.put(first.outputDirectory().relativize(path).toString(), Files.readAllBytes(path));
            }
        }
        var second = new BedrockPackCompiler(data, config())
                .withCraftEngineYield(com.siberanka.twilight.conflicts.Conflicts.CraftEngineYield.NONE).build(inputs, List.of());
        try (var paths = Files.walk(second.outputDirectory())) {
            var actual = paths.filter(Files::isRegularFile).toList();
            assertEquals(files.size(), actual.size());
            for (Path path : actual) assertArrayEquals(files.get(second.outputDirectory().relativize(path).toString()), Files.readAllBytes(path));
        }
        var yield = new com.siberanka.twilight.conflicts.Conflicts.CraftEngineYield(true, false, false, false, true,
                Set.of(), Set.of(), Set.of(), "");
        var result = new BedrockPackCompiler(root.resolve("yield-surfaces-on"), config().withYieldedSurfaces())
                .withCraftEngineYield(yield).build(inputs, List.of());
        try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            assertNull(zip.getEntry("ui/chest_screen.json"));
            assertNull(zip.getEntry("ui/hud_screen.json"));
            assertNull(zip.getEntry("twilight/text_layout.json"));
            assertFalse(zip.stream().anyMatch(entry -> entry.getName().startsWith("font/glyph_") && entry.getName().endsWith(".png")));
        }
    }

    @Test
    void precompilesPlacedFurnitureModelWithoutInventoryRegistration() throws Exception {
        Path source=root.resolve("placed-furniture-source");
        write(source,"assets/oraxen/items/furniture/chest.json",
                "{\"model\":{\"type\":\"minecraft:model\",\"model\":\"demo:item/chest\"}}");
        write(source,"assets/demo/models/item/chest.json",cube("demo:item/chest"));
        png(source.resolve("assets/demo/textures/item/chest.png"),Color.RED);
        var result=new BedrockPackCompiler(root.resolve("placed-furniture-data"),config())
                .withExperimentalFeatures(Set.of(ExperimentalFeature.PLACED_FURNITURE)).build(
                List.of(new ContentSource("oraxen",ContentSource.Kind.RESOURCE_PACK,source,1)),List.of());
        assertTrue(result.problems().isEmpty(),result.problems().toString());
        try(ZipFile zip=new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            var index=read(zip,"twilight/display-index-v3.json");
            assertTrue(index.getAsJsonObject("models").has("oraxen:furniture/chest"));
        }
    }

    private Path observedStatueSource() throws Exception {
        Path source = root.resolve("observed-statue-source");
        write(source, "assets/demo/items/statue.json", "{\"model\":{\"type\":\"minecraft:model\",\"model\":\"demo:item/statue\"}}");
        write(source, "assets/demo/models/item/statue.json", cube("demo:item/statue"));
        png(source.resolve("assets/demo/textures/item/statue.png"), Color.RED);
        return source;
    }

    @Test
    void observedUnmappedModelGetsDisplayVariant() throws Exception {
        Path source = observedStatueSource();
        var result = new BedrockPackCompiler(root.resolve("observed-on"), config())
                .withExperimentalFeatures(Set.of(ExperimentalFeature.PLACED_FURNITURE))
                .withDisplayedItems(Set.of("model=demo:statue"))
                .build(List.of(new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1)), List.of());
        assertTrue(result.problems().isEmpty(), result.problems().toString());
        try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            assertTrue(read(zip, "twilight/display-index-v3.json").getAsJsonObject("models").has("demo:statue"));
        }
        var report = JsonParser.parseString(Files.readString(result.outputDirectory().resolve("build-report.json"))).getAsJsonObject();
        assertEquals(1, report.get("observed_display_models").getAsInt());
    }

    @Test
    void observedModelWithSwitchOffKeepsOutputIdentical() throws Exception {
        Path source = observedStatueSource();
        Path data = root.resolve("observed-off");
        var input = List.of(new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1));
        var first = new BedrockPackCompiler(data, config()).withDisplayedItems(Set.of()).build(input, List.of());
        Map<String, byte[]> files = new LinkedHashMap<>();
        try (var paths = Files.walk(first.outputDirectory())) {
            for (Path path : paths.filter(Files::isRegularFile).toList()) {
                files.put(first.outputDirectory().relativize(path).toString(), Files.readAllBytes(path));
            }
        }
        var second = new BedrockPackCompiler(data, config()).withDisplayedItems(Set.of("model=demo:statue")).build(input, List.of());
        assertTrue(second.problems().isEmpty(), second.problems().toString());
        try (var paths = Files.walk(second.outputDirectory())) {
            var actual = paths.filter(Files::isRegularFile).toList();
            assertEquals(files.size(), actual.size());
            for (Path path : actual) {
                String name = second.outputDirectory().relativize(path).toString();
                assertNotNull(files.get(name), name);
                assertArrayEquals(files.get(name), Files.readAllBytes(path), name);
            }
        }
        var report = JsonParser.parseString(Files.readString(second.outputDirectory().resolve("build-report.json"))).getAsJsonObject();
        assertFalse(report.has("observed_display_models"));
        try (ZipFile zip = new ZipFile(second.outputDirectory().resolve("pack.zip").toFile())) {
            ZipEntry index = zip.getEntry("twilight/display-index-v3.json");
            if (index != null) {
                var models = read(zip, "twilight/display-index-v3.json").getAsJsonObject("models");
                assertTrue(models == null || !models.has("demo:statue"));
            }
        }
    }

    @Test
    void observedMappedModelUsesCandidateVariant() throws Exception {
        Path source = observedStatueSource();
        var item = new CustomItemDescriptor("test", "minecraft:paper", Optional.of("demo:statue"), OptionalInt.empty(), "Statue");
        var result = new BedrockPackCompiler(root.resolve("observed-mapped"), config())
                .withExperimentalFeatures(Set.of(ExperimentalFeature.PLACED_FURNITURE))
                .withDisplayedItems(Set.of("model=demo:statue"))
                .build(List.of(new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1)), List.of(item));
        assertTrue(result.problems().isEmpty(), result.problems().toString());
        try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            var index = read(zip, "twilight/display-index-v3.json");
            var models = index.getAsJsonObject("models");
            assertTrue(models == null || !models.has("demo:statue"));
        }
        var report = JsonParser.parseString(Files.readString(result.outputDirectory().resolve("build-report.json"))).getAsJsonObject();
        assertEquals(0, report.get("observed_display_models").getAsInt());
        assertEquals(1, report.get("display_variants").getAsInt());
    }

    @Test
    void observedModelWithoutDefinitionIsSkippedSafely() throws Exception {
        Path source = observedStatueSource();
        var result = new BedrockPackCompiler(root.resolve("observed-missing"), config())
                .withExperimentalFeatures(Set.of(ExperimentalFeature.PLACED_FURNITURE))
                .withDisplayedItems(Set.of("model=demo:missing", "model=demo:statue"))
                .build(List.of(new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1)), List.of());
        assertTrue(result.problems().isEmpty(), result.problems().toString());
        var report = JsonParser.parseString(Files.readString(result.outputDirectory().resolve("build-report.json"))).getAsJsonObject();
        assertEquals(1, report.get("observed_display_models").getAsInt());
        try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            var models = read(zip, "twilight/display-index-v3.json").getAsJsonObject("models");
            assertTrue(models.has("demo:statue"));
            assertFalse(models.has("demo:missing"));
        }
    }

    @Test
    void observedVanillaAndMalformedModelsAreIgnored() throws Exception {
        Path source = observedStatueSource();
        var result = new BedrockPackCompiler(root.resolve("observed-invalid"), config())
                .withExperimentalFeatures(Set.of(ExperimentalFeature.PLACED_FURNITURE))
                .withDisplayedItems(Set.of("model=minecraft:stone", "model=Demo:Bad"))
                .build(List.of(new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1)), List.of());
        assertTrue(result.problems().isEmpty(), result.problems().toString());
        var report = JsonParser.parseString(Files.readString(result.outputDirectory().resolve("build-report.json"))).getAsJsonObject();
        assertEquals(0, report.get("observed_display_models").getAsInt());
        assertFalse(report.getAsJsonArray("notices").toString().contains("Demo:Bad"));
        assertFalse(report.getAsJsonArray("notices").toString().contains("minecraft:stone"));
        try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            ZipEntry index = zip.getEntry("twilight/display-index-v3.json");
            if (index != null) {
                var models = read(zip, "twilight/display-index-v3.json").getAsJsonObject("models");
                assertTrue(models == null || !models.has("minecraft:stone"));
                assertTrue(models == null || !models.has("Demo:Bad"));
            }
        }
    }

    @Test
    void providerEquippableHatAndConfiguredAliasArmourSurviveMaterialChanges() throws Exception {
        Path source=root.resolve("provider-explicit-source"), metadata=root.resolve("provider-explicit/items");
        write(metadata,"set.yml","""
            fancy_hat:
              material: PAPER
              Pack:
                generate_model: false
                model: demo:item/hat
              Components:
                equippable:
                  slot: HEAD
            fancy_helmet:
              material: NETHERITE_HELMET
              trim_pattern: oraxen:demo
              Pack:
                custom_model_data: 42
                generate_model: true
                textures:
                  - demo:armor/set_helmet_icon
            """);
        write(source,"assets/demo/items/hat.json","{\"model\":{\"type\":\"minecraft:model\",\"model\":\"demo:item/hat\"}}");
        write(source,"assets/demo/models/item/hat.json",cube("demo:item/hat"));
        png(source.resolve("assets/demo/textures/item/hat.png"),Color.BLUE);
        write(source,"assets/minecraft/models/item/netherite_helmet.json","""
            {"parent":"minecraft:item/generated","overrides":[{"predicate":{"custom_model_data":42},"model":"demo:item/helmet"}]}
            """);
        write(source,"assets/demo/models/item/helmet.json","""
            {"parent":"minecraft:item/generated","textures":{"layer0":"demo:item/renamed"}}
            """);
        png(source.resolve("assets/demo/textures/item/renamed.png"),Color.YELLOW);
        png(source.resolve("assets/demo/textures/armor/set_helmet_icon.png"),Color.YELLOW);
        png(source.resolve("assets/demo/textures/armor/set_armor_layer_1.png"),Color.RED);
        png(source.resolve("assets/demo/textures/armor/set_armor_layer_2.png"),Color.GREEN);
        var result=new BedrockPackCompiler(root.resolve("provider-explicit-data"),config())
                .withExperimentalFeatures(Set.of(ExperimentalFeature.PROVIDER_WEARABLES)).build(
            List.of(new ContentSource("oraxen",ContentSource.Kind.RESOURCE_PACK,source,1),
                    new ContentSource("oraxen",ContentSource.Kind.PROVIDER_DATA,metadata,2)),
            List.of(new CustomItemDescriptor("Oraxen","minecraft:paper",Optional.of("demo:hat"),OptionalInt.empty(),"Hat")));
        assertTrue(result.problems().isEmpty(),result.problems().toString());
        try(ZipFile zip=new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            var mappings=read(zip,"twilight/geyser_item_mappings.json").getAsJsonObject("items");
            var hat=mappings.getAsJsonArray("minecraft:paper").get(0).getAsJsonObject();
            assertEquals("head",hat.getAsJsonObject("components").getAsJsonObject("minecraft:equippable").get("slot").getAsString());
            var armor=mappings.getAsJsonArray("minecraft:netherite_helmet").get(0).getAsJsonObject();
            String safe=armor.get("bedrock_identifier").getAsString().substring("twilight:".length());
            String tex=read(zip,"attachables/"+safe+".worn.json").getAsJsonObject("minecraft:attachable")
                .getAsJsonObject("description").getAsJsonObject("textures").get("default").getAsString();
            try(var in=zip.getInputStream(zip.getEntry(tex+".png"))){assertEquals(Color.RED.getRGB(),ImageIO.read(in).getRGB(0,0));}
        }
    }

    @Test
    void identicalAtlasRegionsSharePixelsButNotIndependentEmissiveMasks() throws Exception {
        Path source=root.resolve("atlas-dedup-source");
        for(String name:List.of("a","b","c"))png(source.resolve("assets/demo/textures/item/"+name+".png"),Color.RED);
        png(source.resolve("assets/demo/textures/item/c_e.png"),Color.WHITE);
        try(var resources=com.siberanka.twilight.source.ResourceIndex.build(
                List.of(new ContentSource("test",ContentSource.Kind.RESOURCE_PACK,source,1)),config())){
            assertEquals(48, TextureSet.atlas(resources, List.of("demo:item/a", "demo:item/b", "demo:item/c")).width());
            TextureSet.DEDUPLICATE.set(true);
            try {
                var atlas = TextureSet.atlas(resources, List.of("demo:item/a", "demo:item/b", "demo:item/c"));
                assertEquals(32, atlas.width());
                assertEquals(atlas.region("demo:item/a"), atlas.region("demo:item/b"));
                assertNotEquals(atlas.region("demo:item/a"), atlas.region("demo:item/c"));
            } finally {
                TextureSet.DEDUPLICATE.remove();
            }
        }
    }

    @Test
    void animatedModelCapPreservesUvAndEmissiveCompanion() throws Exception {
        Path source=root.resolve("mobile-emissive-source");
        write(source,"assets/demo/items/wing.json","{\"model\":{\"type\":\"minecraft:model\",\"model\":\"demo:item/wing\"}}");
        write(source,"assets/demo/models/item/wing.json",cube("demo:item/wing"));
        Path texture=source.resolve("assets/demo/textures/item/wing.png");
        Files.createDirectories(texture.getParent());
        BufferedImage base=new BufferedImage(128,256,BufferedImage.TYPE_INT_ARGB),em=new BufferedImage(128,256,BufferedImage.TYPE_INT_ARGB);
        for(int y=0;y<256;y++)for(int x=0;x<128;x++){
            base.setRGB(x,y,y<128?Color.RED.getRGB():Color.GREEN.getRGB());
            if(x<64)em.setRGB(x,y,y<128?Color.RED.getRGB():Color.GREEN.getRGB());
        }
        ImageIO.write(base,"PNG",texture.toFile());
        ImageIO.write(em,"PNG",source.resolve("assets/demo/textures/item/wing_e.png").toFile());
        for(String name:List.of("wing","wing_e"))write(source,"assets/demo/textures/item/"+name+".png.mcmeta","{\"animation\":{\"frametime\":3}}");
        var result=new BedrockPackCompiler(root.resolve("mobile-emissive-data"),config())
                .withExperimentalFeatures(Set.of(ExperimentalFeature.EMISSIVE_ITEMS)).withMaxAnimatedFrame(64).build(
                List.of(new ContentSource("test",ContentSource.Kind.RESOURCE_PACK,source,1)),
                List.of(new CustomItemDescriptor("test","minecraft:paper",Optional.of("demo:wing"),OptionalInt.empty(),"Wing")));
        assertTrue(result.problems().isEmpty(),result.problems().toString());
        try(ZipFile zip=new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())){
            var m=read(zip,"twilight/geyser_item_mappings.json").getAsJsonObject("items").getAsJsonArray("minecraft:paper").get(0).getAsJsonObject();
            String safe=m.get("bedrock_identifier").getAsString().substring("twilight:".length());
            var geo=read(zip,"models/entity/geometry."+safe+".geo.json").getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject().getAsJsonObject("description");
            assertEquals(64,geo.get("texture_width").getAsInt());
            assertEquals(64,geo.get("texture_height").getAsInt());
            assertNull(zip.getEntry("render_controllers/"+safe+"_em.json"));
            var d=read(zip,"attachables/"+safe+".json").getAsJsonObject("minecraft:attachable").getAsJsonObject("description");
            assertFalse(d.getAsJsonObject("materials").has("twilight_emissive"));
        }
        assertTrue(Files.readString(result.outputDirectory().resolve("build-report.json"))
                .contains("not available for animated textures"));
    }

    @Test
    void emissiveCompanionMakesThoseItemPixelsGlow() throws Exception {
        Path source = root.resolve("emissive-source");
        write(source, "assets/demo/items/glow.json", "{\"model\":{\"type\":\"minecraft:model\",\"model\":\"demo:item/glow\"}}");
        write(source, "assets/demo/models/item/glow.json", cube("demo:item/glow"));
        Path texture = source.resolve("assets/demo/textures/item/glow.png");
        Files.createDirectories(texture.getParent());
        BufferedImage base = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        BufferedImage companion = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                base.setRGB(x, y, 0xffff0000);
                if (x < 4 && y < 4) companion.setRGB(x, y, 0xffffff00);
            }
        }
        base.setRGB(5, 5, 0x64ff0000);
        base.setRGB(6, 5, 0xc8ff0000);
        ImageIO.write(base, "PNG", texture.toFile());
        ImageIO.write(companion, "PNG", source.resolve("assets/demo/textures/item/glow_e.png").toFile());
        var sources = List.of(new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1));
        var items = List.of(new CustomItemDescriptor("test", "minecraft:paper", Optional.of("demo:glow"), OptionalInt.empty(), "Glow"));
        var on = new BedrockPackCompiler(root.resolve("emissive-on"), config())
                .withExperimentalFeatures(Set.of(ExperimentalFeature.EMISSIVE_ITEMS)).build(sources, items);
        var off = new BedrockPackCompiler(root.resolve("emissive-off"), config()).build(sources, items);
        for (var result : List.of(on, off)) {
            try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
                var mapping = read(zip, "twilight/geyser_item_mappings.json").getAsJsonObject("items")
                        .getAsJsonArray("minecraft:paper").get(0).getAsJsonObject();
                String safe = mapping.get("bedrock_identifier").getAsString().substring("twilight:".length());
                var description = read(zip, "attachables/" + safe + ".json")
                        .getAsJsonObject("minecraft:attachable").getAsJsonObject("description");
                if (result == off) {
                    assertNull(zip.getEntry("render_controllers/" + safe + "_em.json"));
                    assertEquals(JsonParser.parseString("[\"controller.render.item_default\"]"), description.get("render_controllers"));
                    continue;
                }
                assertEquals("entity_emissive_alpha", description.getAsJsonObject("materials").get("twilight_emissive").getAsString());
                String path = description.getAsJsonObject("textures").get("twilight_emissive").getAsString();
                try (var input = zip.getInputStream(zip.getEntry(path + ".png"))) {
                    BufferedImage encoded = ImageIO.read(input);
                    for (int y = 0; y < 16; y++) {
                        for (int x = 0; x < 16; x++) {
                            int expected = x < 4 && y < 4 ? 0x1affff00 : 0xffff0000;
                            if (x == 5 && y == 5) expected = 0x00ff0000;
                            assertEquals(expected, encoded.getRGB(x, y));
                        }
                    }
                }
                String id = "controller.render.twilight." + safe + "_em";
                assertEquals(JsonParser.parseString("[{\"controller.render.item_default\":\"variable.is_enchanted\"},{\""
                        + id + "\":\"!variable.is_enchanted\"}]"), description.get("render_controllers"));
                assertEquals(JsonParser.parseString("{\"format_version\":\"1.8.0\",\"render_controllers\":{\"" + id
                        + "\":{\"geometry\":\"Geometry.default\",\"materials\":[{\"*\":\"Material.twilight_emissive\"}],"
                        + "\"textures\":[\"Texture.twilight_emissive\"]}}}"), read(zip, "render_controllers/" + safe + "_em.json"));
            }
        }
    }

    @Test
    void usesAuthoredHeldModelInsteadOfExtrudingGuiSprite() throws Exception {
        Path source = root.resolve("held-context-source");
        write(source, "assets/demo/items/hammer.json", """
                {"model":{"type":"minecraft:select","property":"minecraft:display_context",
                  "cases":[{"when":["firstperson_righthand","firstperson_lefthand","thirdperson_righthand","thirdperson_lefthand"],
                    "model":{"type":"minecraft:model","model":"demo:item/hammer_3d"}}],
                  "fallback":{"type":"minecraft:model","model":"demo:item/hammer_icon"}}}
                """);
        write(source, "assets/demo/models/item/hammer_3d.json", cube("demo:item/hammer_3d"));
        write(source, "assets/demo/models/item/hammer_icon.json",
                "{\"parent\":\"minecraft:item/generated\",\"textures\":{\"layer0\":\"demo:item/hammer_icon\"}}");
        png(source.resolve("assets/demo/textures/item/hammer_3d.png"), Color.ORANGE);
        png(source.resolve("assets/demo/textures/item/hammer_icon.png"), Color.BLUE);
        var result = new BedrockPackCompiler(root.resolve("held-context-data"), config())
                .withExperimentalFeatures(Set.of(ExperimentalFeature.ITEM_DISPLAY_CONTEXTS)).build(
                List.of(new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1)),
                List.of(new CustomItemDescriptor("test", "minecraft:netherite_axe", Optional.of("demo:hammer"),
                        OptionalInt.empty(), "Hammer")));
        assertEquals(1, result.converted());
        assertEquals(1, result.threeDimensional());
        try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            var geometry = zip.stream().filter(e -> e.getName().startsWith("models/entity/geometry.")).findFirst().orElseThrow();
            var cubes = read(zip, geometry.getName()).getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject()
                    .getAsJsonArray("bones").get(0).getAsJsonObject().getAsJsonArray("cubes");
            assertTrue(cubes.get(0).getAsJsonObject().getAsJsonArray("size").get(2).getAsDouble() > 1,
                    "actual authored cube must replace the one-pixel icon extrusion");
            var icon = zip.stream().filter(e -> e.getName().startsWith("textures/twilight/") && e.getName().endsWith("_icon.png"))
                    .findFirst().orElseThrow();
            try (var input = zip.getInputStream(icon)) {
                assertEquals(Color.BLUE.getRGB(), ImageIO.read(input).getRGB(0, 0));
            }
        }
    }

    @Test
    void mobileCapAppliesToTheWholeAtlasAndKeepsBothSpriteRegions() throws Exception {
        Path source = root.resolve("multi-sprite-atlas");
        for (String name : List.of("first", "second")) {
            Path path = source.resolve("assets/demo/textures/" + name + ".png");
            Files.createDirectories(path.getParent());
            var strip = new BufferedImage(48, 96, BufferedImage.TYPE_INT_ARGB);
            strip.setRGB(0, 0, Color.BLUE.getRGB());
            strip.setRGB(0, 48, Color.RED.getRGB());
            ImageIO.write(strip, "PNG", path.toFile());
            write(source, "assets/demo/textures/" + name + ".png.mcmeta", "{\"animation\":{}}");
        }
        TextureSet.MAX_ANIMATED_FRAME.set(64);
        try (var resources = com.siberanka.twilight.source.ResourceIndex.build(
                List.of(new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1)), config())) {
            var atlas = TextureSet.atlas(resources, List.of("demo:first", "demo:second"));
            assertEquals(64, atlas.width());
            assertEquals(32, atlas.height());
            assertEquals(0, atlas.region("demo:first").x());
            assertEquals(32, atlas.region("demo:second").x());
            assertEquals(2, atlas.animation().layers().size());
        } finally {
            TextureSet.MAX_ANIMATED_FRAME.remove();
        }
    }

    @Test
    void chorusMultipartPreservesAllConnectionStatesOnlyWhenEnabled() throws Exception {
        Path source = root.resolve("chorus-multipart");
        write(source, "assets/minecraft/blockstates/chorus_plant.json", """
                {"multipart":[
                  {"apply":{"model":"demo:block/core"}},
                  {"when":{"north":"true"},"apply":{"model":"demo:block/branch"}}]}
                """);
        write(source, "assets/demo/models/block/core.json", cube("demo:block/core"));
        write(source, "assets/demo/models/block/branch.json", cube("demo:block/branch"));
        png(source.resolve("assets/demo/textures/block/core.png"), Color.RED);
        png(source.resolve("assets/demo/textures/block/branch.png"), Color.BLUE);
        var inputs = List.of(new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1));
        var compiler = new BedrockPackCompiler(root.resolve("chorus-build"), config());
        var defaults = compiler.build(inputs, List.of());
        try (ZipFile zip = new ZipFile(defaults.outputDirectory().resolve("pack.zip").toFile())) {
            assertNull(zip.getEntry(CustomBlockCompiler.PATH));
        }
        var enabled = compiler.withExperimentalFeatures(Set.of(ExperimentalFeature.MULTIPART_BLOCKS)).build(inputs, List.of());
        assertTrue(enabled.problems().isEmpty(), enabled.problems().toString());
        try (ZipFile zip = new ZipFile(enabled.outputDirectory().resolve("pack.zip").toFile())) {
            assertEquals(64, read(zip, CustomBlockCompiler.PATH).getAsJsonArray("blocks").size());
        }
    }

    private Path multipartFixture(String name) throws Exception {
        Path source = root.resolve(name);
        JsonArray parts = new JsonArray();
        JsonObject core = new JsonObject();
        core.add("apply", JsonParser.parseString("{\"model\":\"demo:block/core\"}"));
        parts.add(core);
        String[] directions = {"north", "east", "south", "west", "up", "down"};
        for (int i = 0; i < directions.length; i++) {
            JsonObject part = new JsonObject();
            JsonObject when = new JsonObject();
            when.addProperty(directions[i], "true");
            JsonObject apply = new JsonObject();
            apply.addProperty("model", "demo:block/arm" + i);
            part.add("when", when);
            part.add("apply", apply);
            parts.add(part);
            write(source, "assets/demo/models/block/arm" + i + ".json", multipartModel(i + 1, 1));
        }
        JsonObject plant = new JsonObject();
        plant.add("multipart", parts);
        write(source, "assets/minecraft/blockstates/chorus_plant.json", plant.toString());
        write(source, "assets/demo/models/block/core.json", multipartModel(0, 1));
        JsonObject variants = new JsonObject();
        for (int age = 0; age < 6; age++) {
            JsonObject apply = new JsonObject();
            apply.addProperty("model", "demo:block/flower" + age);
            variants.add("age=" + age, apply);
            write(source, "assets/demo/models/block/flower" + age + ".json", multipartModel(age, age + 1));
        }
        JsonObject flower = new JsonObject();
        flower.add("variants", variants);
        write(source, "assets/minecraft/blockstates/chorus_flower.json", flower.toString());
        png(source.resolve("assets/demo/textures/block/part.png"), Color.RED);
        return source;
    }

    private static String multipartModel(int x, int count) {
        JsonObject model = new JsonObject();
        JsonObject textures = new JsonObject();
        textures.addProperty("all", "demo:block/part");
        model.add("textures", textures);
        JsonArray elements = new JsonArray();
        for (int i = 0; i < count; i++) {
            JsonObject element = new JsonObject();
            element.add("from", JsonParser.parseString("[" + x + ",0,0]"));
            element.add("to", JsonParser.parseString("[" + (x + 1) + ",1,1]"));
            element.add("faces", JsonParser.parseString("{\"north\":{\"texture\":\"#all\"}}"));
            elements.add(element);
        }
        model.add("elements", elements);
        return model.toString();
    }

    private static Map<String, JsonObject> multipartBlocks(ZipFile zip) throws Exception {
        Map<String, JsonObject> blocks = new LinkedHashMap<>();
        for (JsonElement item : read(zip, CustomBlockCompiler.PATH).getAsJsonArray("blocks")) {
            JsonObject block = item.getAsJsonObject();
            blocks.put(block.get("state").getAsString(), block);
        }
        return blocks;
    }

    private static JsonArray multipartCubes(ZipFile zip, JsonObject block) throws Exception {
        String id = block.get("geometry").getAsString();
        for (JsonElement item : read(zip, "models/blocks/twilight_blocks.geo.json").getAsJsonArray("minecraft:geometry")) {
            JsonObject geometry = item.getAsJsonObject();
            if (id.equals(geometry.getAsJsonObject("description").get("identifier").getAsString())) {
                return geometry.getAsJsonArray("bones").get(0).getAsJsonObject().getAsJsonArray("cubes");
            }
        }
        throw new AssertionError("missing geometry " + id);
    }

    @Test
    void chorusEveryMaskProducesItsOwnComposite() throws Exception {
        Path source = multipartFixture("chorus-output");
        var input = List.of(new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1));
        var result = new BedrockPackCompiler(root.resolve("chorus-output-build"), config())
                .withExperimentalFeatures(Set.of(ExperimentalFeature.MULTIPART_BLOCKS)).build(input, List.of());
        try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            Map<String, JsonObject> blocks = multipartBlocks(zip);
            Set<String> looks = new java.util.HashSet<>();
            for (int mask = 0; mask < 64; mask++) {
                String state = "minecraft:chorus_plant[down=" + ((mask & 32) != 0)
                        + ",east=" + ((mask & 2) != 0) + ",north=" + ((mask & 1) != 0)
                        + ",south=" + ((mask & 4) != 0) + ",up=" + ((mask & 16) != 0)
                        + ",west=" + ((mask & 8) != 0) + "]";
                JsonObject block = blocks.get(state);
                assertNotNull(block, state);
                JsonArray cubes = multipartCubes(zip, block);
                assertEquals(1 + Integer.bitCount(mask), cubes.size(), state);
                assertTrue(looks.add(cubes.toString()), state);
            }
            for (int age = 0; age < 6; age++) {
                JsonObject block = blocks.get("minecraft:chorus_flower[age=" + age + "]");
                assertNotNull(block);
                assertEquals(age + 1, multipartCubes(zip, block).size());
            }
        }
    }

    @Test
    void oversizedMultipartStateFallsBackAlone() throws Exception {
        Path source = multipartFixture("chorus-oversized");
        Path stateFile = source.resolve("assets/minecraft/blockstates/chorus_plant.json");
        JsonObject state = JsonParser.parseString(Files.readString(stateFile)).getAsJsonObject();
        JsonObject part = new JsonObject();
        part.add("when", JsonParser.parseString("""
                {"north":"true","east":"true","south":"true","west":"true","up":"true","down":"true"}
                """));
        part.add("apply", JsonParser.parseString("{\"model\":\"demo:block/large\"}"));
        state.getAsJsonArray("multipart").add(part);
        write(source, "assets/minecraft/blockstates/chorus_plant.json", state.toString());
        write(source, "assets/demo/models/block/large.json", multipartModel(0, 513));
        var input = List.of(new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1));
        var result = new BedrockPackCompiler(root.resolve("chorus-oversized-build"), config())
                .withExperimentalFeatures(Set.of(ExperimentalFeature.MULTIPART_BLOCKS)).build(input, List.of());
        String largeState = "minecraft:chorus_plant[down=true,east=true,north=true,south=true,up=true,west=true]";
        try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            Map<String, JsonObject> blocks = multipartBlocks(zip);
            assertNull(blocks.get(largeState));
            assertEquals(63, blocks.keySet().stream().filter(s -> s.startsWith("minecraft:chorus_plant[")).count());
        }
        JsonArray notices = JsonParser.parseString(Files.readString(result.outputDirectory().resolve("build-report.json")))
                .getAsJsonObject().getAsJsonArray("notices");
        int matches = 0;
        for (JsonElement notice : notices) {
            String text = notice.getAsString();
            if (text.contains("chorus_plant.json") && text.contains(largeState.substring(largeState.indexOf('[')))) matches++;
        }
        assertEquals(1, matches);
    }

    @Test
    void multipartBuildIsByteIdentical() throws Exception {
        Path source = multipartFixture("chorus-deterministic");
        var input = List.of(new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1));
        var first = new BedrockPackCompiler(root.resolve("chorus-deterministic-one"), config())
                .withExperimentalFeatures(Set.of(ExperimentalFeature.MULTIPART_BLOCKS)).build(input, List.of());
        var second = new BedrockPackCompiler(root.resolve("chorus-deterministic-two"), config())
                .withExperimentalFeatures(Set.of(ExperimentalFeature.MULTIPART_BLOCKS)).build(input, List.of());
        try (ZipFile a = new ZipFile(first.outputDirectory().resolve("pack.zip").toFile());
             ZipFile b = new ZipFile(second.outputDirectory().resolve("pack.zip").toFile())) {
            Set<String> names = new java.util.TreeSet<>();
            Set<String> otherNames = new java.util.TreeSet<>();
            a.stream().filter(entry -> !entry.isDirectory()).forEach(entry -> names.add(entry.getName()));
            b.stream().filter(entry -> !entry.isDirectory()).forEach(entry -> otherNames.add(entry.getName()));
            assertEquals(names, otherNames);
            // Each data directory creates its own random pack UUIDs in manifest.json.
            for (String name : names) {
                if (name.equals("manifest.json")) continue;
                assertArrayEquals(a.getInputStream(a.getEntry(name)).readAllBytes(),
                        b.getInputStream(b.getEntry(name)).readAllBytes(), name);
            }
        }
    }

    @Test
    void unknownMultipartPropertyIsReportedOnceAndDoesNotMatch() throws Exception {
        Path source = multipartFixture("chorus-unknown");
        Path stateFile = source.resolve("assets/minecraft/blockstates/chorus_plant.json");
        JsonObject state = JsonParser.parseString(Files.readString(stateFile)).getAsJsonObject();
        JsonObject part = new JsonObject();
        part.add("when", JsonParser.parseString("{\"AND\":[{\"missing\":\"true\"}]}"));
        part.add("apply", JsonParser.parseString("{\"model\":\"demo:block/core\"}"));
        state.getAsJsonArray("multipart").add(part);
        write(source, "assets/minecraft/blockstates/chorus_plant.json", state.toString());
        assertFalse(MultipartBlockModels.matches(part.get("when"), Map.of("north", "true"), 0));
        var input = List.of(new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1));
        var result = new BedrockPackCompiler(root.resolve("chorus-unknown-build"), config())
                .withExperimentalFeatures(Set.of(ExperimentalFeature.MULTIPART_BLOCKS)).build(input, List.of());
        JsonArray notices = JsonParser.parseString(Files.readString(result.outputDirectory().resolve("build-report.json")))
                .getAsJsonObject().getAsJsonArray("notices");
        int matches = 0;
        for (JsonElement notice : notices) {
            String text = notice.getAsString();
            if (text.contains("chorus_plant.json") && text.contains("unknown multipart condition properties")
                    && text.contains("missing")) matches++;
        }
        assertEquals(1, matches);
    }

    @Test
    void malformedSecondNativeParticleReferenceDoesNotPublishAnIncompletePack() throws Exception {
        Path source = root.resolve("particle-source");
        write(source, "assets/minecraft/particles/dragon_breath.json", "{\"textures\":[\"demo:breath\"]}");
        png(source.resolve("assets/demo/textures/particle/breath.png"), Color.MAGENTA);
        Path cache = root.resolve("particle-reference");
        Path pinned = cache.resolve(BedrockReference.REVISION);
        write(pinned, "particles/dragon_breath_fire.json", """
                {"particle_effect":{"description":{"identifier":"minecraft:dragon_breath_fire","basic_render_parameters":{}},
                 "components":{"minecraft:particle_appearance_billboard":{"uv":{}}}}}
                """);
        write(pinned, "particles/dragon_breath_lingering.json", "{}");
        var files = new LinkedHashMap<String, byte[]>();
        var notices = new ArrayList<String>();
        try (var resources = com.siberanka.twilight.source.ResourceIndex.build(
                List.of(new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1)), config())) {
            assertEquals(0, NativeParticleCompiler.compile(resources, new BedrockReference(cache, false), files, notices));
        }
        assertTrue(files.isEmpty());
        assertEquals(1, notices.size());
    }

    @Test
    void convertsLayeredLegacyAndVolumetricModernVariantsDeterministically() throws Exception {
        Path source = root.resolve("source");
        write(source, "assets/minecraft/models/item/paper.json", """
                {"parent":"minecraft:item/generated","overrides":[
                  {"predicate":{"custom_model_data":7},"model":"demo:item/layered"}
                ]}
                """);
        write(source, "assets/demo/models/item/layered.json", """
                {"parent":"minecraft:item/generated","textures":{"layer0":"demo:item/base","layer1":"demo:item/top"}}
                """);
        png(source.resolve("assets/demo/textures/item/base.png"), Color.RED);
        png(source.resolve("assets/demo/textures/item/top.png"), new Color(0, 0, 255, 128));

        write(source, "assets/demo/items/hammer.json", """
                {"model":{"type":"minecraft:condition","property":"minecraft:damaged",
                  "on_true":{"type":"minecraft:model","model":"demo:item/hammer_damaged"},
                  "on_false":{"type":"minecraft:composite","models":[
                    {"type":"minecraft:model","model":"demo:item/hammer"},
                    {"type":"minecraft:model","model":"demo:item/handle"}]}}}
                """);
        write(source, "assets/demo/models/item/hammer.json", cube("demo:item/hammer"));
        write(source, "assets/demo/models/item/hammer_damaged.json", cube("demo:item/hammer_damaged"));
        write(source, "assets/demo/models/item/handle.json", cube("demo:item/handle"));
        png(source.resolve("assets/demo/textures/item/hammer.png"), Color.ORANGE);
        png(source.resolve("assets/demo/textures/item/hammer_damaged.png"), Color.GRAY);
        png(source.resolve("assets/demo/textures/item/handle.png"), Color.DARK_GRAY);

        ContentSource pack = new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1);
        CustomItemDescriptor live = new CustomItemDescriptor("test", "minecraft:iron_pickaxe",
                Optional.of("demo:hammer"), OptionalInt.empty(), "Hammer");
        Path data = root.resolve("data");
        BedrockPackCompiler compiler = new BedrockPackCompiler(data, config());
        BuildResult first = compiler.build(List.of(pack), List.of(live));
        BuildResult second = compiler.build(List.of(pack), List.of(live));

        assertEquals(3, first.converted());
        assertEquals(2, first.threeDimensional());
        assertEquals(first.packSha256(), second.packSha256());
        try (ZipFile zip = new ZipFile(second.outputDirectory().resolve("pack.zip").toFile())) {
            assertNotNull(zip.getEntry("textures/item_texture.json"));
            JsonObject manifest = read(zip, "manifest.json");
            JsonArray headerVersion = manifest.getAsJsonObject("header").getAsJsonArray("version");
            JsonArray moduleVersion = manifest.getAsJsonArray("modules").get(0).getAsJsonObject()
                    .getAsJsonArray("version");
            assertEquals(headerVersion, moduleVersion);
            assertTrue(headerVersion.get(2).getAsInt() >= 1);
            assertTrue(headerVersion.get(2).getAsInt() <= 65_535,
                    "pack version must remain in the Bedrock client-safe component range");
            long geometries = zip.stream().filter(entry -> entry.getName().startsWith("models/entity/geometry.")).count();
            assertEquals(3, geometries);
            assertTrue(zip.stream().filter(entry -> entry.getName().startsWith("models/entity/geometry."))
                    .map(entry -> {
                        try { return read(zip, entry.getName()); } catch (Exception failure) { throw new RuntimeException(failure); }
                    }).anyMatch(value -> value.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject()
                            .getAsJsonArray("bones").get(0).getAsJsonObject().getAsJsonArray("cubes").size() == 2),
                    "static composite parts must be merged into one Bedrock geometry");
            String geometryName = zip.stream().filter(entry -> entry.getName().startsWith("models/entity/geometry."))
                    .findFirst().orElseThrow().getName();
            JsonObject geometry = read(zip, geometryName);
            JsonArray size = geometry.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject()
                    .getAsJsonArray("bones").get(0).getAsJsonObject().getAsJsonArray("cubes").get(0).getAsJsonObject()
                    .getAsJsonArray("size");
            assertTrue(size.get(2).getAsDouble() > 0, "3D depth must remain volumetric");
        }

        JsonObject mappings = JsonParser.parseString(Files.readString(second.outputDirectory()
                .resolve("custom_mappings/geyser_item_mappings.json"))).getAsJsonObject();
        JsonObject items = mappings.getAsJsonObject("items");
        assertTrue(items.has("minecraft:paper"));
        assertTrue(items.has("minecraft:iron_pickaxe"));
        assertEquals(1, items.getAsJsonArray("minecraft:paper").size());
        assertEquals(2, items.getAsJsonArray("minecraft:iron_pickaxe").size());
        assertFalse(items.has("minecraft:stick"), "unmodified vanilla items must never be emitted");
        for (var definition : items.getAsJsonArray("minecraft:iron_pickaxe")) {
            assertEquals("demo:hammer", definition.getAsJsonObject().get("model").getAsString());
            JsonObject mapping = definition.getAsJsonObject();
            if (mapping.has("priority")) {
                assertEquals(JsonParser.parseString("""
                        {"type":"range_dispatch","property":"damage","threshold":1,"normalize":false}
                        """), mapping.get("predicate"));
            } else {
                assertFalse(mapping.has("predicate"));
            }
        }
    }

    @Test
    void damagedConditionInsideAnotherConditionKeepsBoth() throws Exception {
        Path source = root.resolve("nested-damaged");
        write(source, "assets/demo/items/nested.json", """
                {"model":{"type":"minecraft:condition","property":"minecraft:broken",
                  "on_true":{"type":"minecraft:model","model":"demo:item/a"},
                  "on_false":{"type":"minecraft:condition","property":"minecraft:damaged",
                    "on_true":{"type":"minecraft:model","model":"demo:item/b"},
                    "on_false":{"type":"minecraft:model","model":"demo:item/c"}}}}
                """);
        for (String name : List.of("a", "b", "c")) {
            write(source, "assets/demo/models/item/" + name + ".json", cube("demo:item/" + name));
            png(source.resolve("assets/demo/textures/item/" + name + ".png"), Color.ORANGE);
        }
        ContentSource pack = new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1);
        CustomItemDescriptor item = new CustomItemDescriptor("test", "minecraft:iron_pickaxe",
                Optional.of("demo:nested"), OptionalInt.empty(), "Nested");
        BuildResult result = new BedrockPackCompiler(root.resolve("nested-data"), config())
                .build(List.of(pack), List.of(item));
        JsonArray definitions = mappings(result).getAsJsonObject("items").getAsJsonArray("minecraft:iron_pickaxe");
        assertEquals(3, definitions.size());
        Set<String> identifiers = new java.util.HashSet<>();
        int combined = 0;
        int unbroken = 0;
        for (JsonElement definition : definitions) {
            JsonObject mapping = definition.getAsJsonObject();
            identifiers.add(mapping.get("bedrock_identifier").getAsString());
            assertFalse(mapping.toString().contains("\"property\":\"damaged\""));
            JsonElement predicate = mapping.get("predicate");
            if (predicate.isJsonArray()) {
                assertEquals(JsonParser.parseString("""
                        [{"type":"condition","property":"broken","expected":false},
                         {"type":"range_dispatch","property":"damage","threshold":1,"normalize":false}]
                        """), predicate);
                assertEquals("and", mapping.get("predicate_strategy").getAsString());
                combined++;
            } else if (predicate.equals(JsonParser.parseString("""
                    {"type":"condition","property":"broken","expected":false}
                    """))) {
                unbroken++;
            }
        }
        assertEquals(1, combined);
        assertEquals(1, unbroken);
        assertEquals(3, identifiers.size());
    }

    /**
     * Backends of a proxy network share one Geyser registry. The same Java selector must therefore become the
     * same Bedrock item on every backend, whatever model each backend's pack draws for it.
     */
    @Test
    void sameSelectorIsTheSameBedrockItemOnEveryBackend() throws Exception {
        Path flat = root.resolve("backend-a");
        write(flat, "assets/minecraft/models/item/paper.json", """
                {"parent":"minecraft:item/generated","overrides":[
                  {"predicate":{"custom_model_data":7},"model":"alpha:item/coin"}]}
                """);
        write(flat, "assets/alpha/models/item/coin.json", """
                {"parent":"minecraft:item/generated","textures":{"layer0":"alpha:item/coin"}}
                """);
        png(flat.resolve("assets/alpha/textures/item/coin.png"), Color.YELLOW);
        write(flat, "assets/demo/items/hammer.json", """
                {"model":{"type":"minecraft:model","model":"alpha:item/hammer_flat"}}
                """);
        write(flat, "assets/alpha/models/item/hammer_flat.json", """
                {"parent":"minecraft:item/generated","textures":{"layer0":"alpha:item/coin"}}
                """);

        Path volumetric = root.resolve("backend-b");
        write(volumetric, "assets/minecraft/models/item/paper.json", """
                {"parent":"minecraft:item/generated","overrides":[
                  {"predicate":{"custom_model_data":7},"model":"beta:item/gem"}]}
                """);
        write(volumetric, "assets/beta/models/item/gem.json", cube("beta:item/gem"));
        png(volumetric.resolve("assets/beta/textures/item/gem.png"), Color.CYAN);
        write(volumetric, "assets/demo/items/hammer.json", """
                {"model":{"type":"minecraft:model","model":"beta:item/hammer"}}
                """);
        write(volumetric, "assets/beta/models/item/hammer.json", cube("beta:item/gem"));

        CustomItemDescriptor hammer = new CustomItemDescriptor("test", "minecraft:iron_pickaxe",
                Optional.of("demo:hammer"), OptionalInt.empty(), "Hammer");
        BuildResult a = new BedrockPackCompiler(root.resolve("data-a"), config())
                .build(List.of(new ContentSource("a", ContentSource.Kind.RESOURCE_PACK, flat, 1)), List.of(hammer));
        BuildResult b = new BedrockPackCompiler(root.resolve("data-b"), config())
                .build(List.of(new ContentSource("b", ContentSource.Kind.RESOURCE_PACK, volumetric, 1)), List.of(hammer));
        assertEquals(2, a.converted());
        assertEquals(2, b.converted());
        assertEquals(0, a.threeDimensional());
        assertEquals(2, b.threeDimensional());

        JsonObject itemsA = mappings(a).getAsJsonObject("items");
        JsonObject itemsB = mappings(b).getAsJsonObject("items");
        String coinA = itemsA.getAsJsonArray("minecraft:paper").get(0).getAsJsonObject().get("bedrock_identifier").getAsString();
        String coinB = itemsB.getAsJsonArray("minecraft:paper").get(0).getAsJsonObject().get("bedrock_identifier").getAsString();
        assertEquals(coinA, coinB, "custom model data 7 on paper must be one Bedrock item on every backend");
        assertTrue(coinA.startsWith("twilight:minecraft_paper_7_"), coinA);
        String hammerA = itemsA.getAsJsonArray("minecraft:iron_pickaxe").get(0).getAsJsonObject().get("bedrock_identifier").getAsString();
        String hammerB = itemsB.getAsJsonArray("minecraft:iron_pickaxe").get(0).getAsJsonObject().get("bedrock_identifier").getAsString();
        assertEquals(hammerA, hammerB, "an item model must be one Bedrock item on every backend");
        assertFalse(coinA.equals(hammerA));

        // The pack carries the same mappings for twilight-proxy; each pack draws the item its own way.
        for (BuildResult result : List.of(a, b)) {
            try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
                assertEquals(mappings(result), read(zip, BedrockPackCompiler.PACK_MAPPINGS));
            }
        }
        try (ZipFile zip = new ZipFile(b.outputDirectory().resolve("pack.zip").toFile())) {
            String safe = coinB.substring(coinB.indexOf(':') + 1);
            assertNotNull(zip.getEntry("attachables/" + safe + ".json"), "backend b draws the coin as a 3D model");
        }
    }

    /**
     * A pack for a proxy's Geyser leaves out the item-display entity (a copy of every 3D item that the client
     * builds while loading); every JSON file is written without indentation.
     */
    @Test
    void leavesOutItemDisplayModelsWhenNoDisplayBridgeUsesThemAndMinifiesJson() throws Exception {
        Path source = root.resolve("display-source");
        write(source, "assets/minecraft/models/item/paper.json", """
                {"parent":"minecraft:item/generated","overrides":[
                  {"predicate":{"custom_model_data":5},"model":"demo:item/gem"}]}
                """);
        write(source, "assets/demo/models/item/gem.json", cube("demo:item/gem"));
        png(source.resolve("assets/demo/textures/item/gem.png"), Color.CYAN);
        ContentSource pack = new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1);
        BuildResult withDisplays = new BedrockPackCompiler(root.resolve("data-displays"), config()).build(List.of(pack), List.of());
        BuildResult proxy = new BedrockPackCompiler(root.resolve("data-proxy"), config()).withItemDisplays(false)
                .build(List.of(pack), List.of());
        assertEquals(1, proxy.converted());
        assertEquals(1, proxy.threeDimensional());
        try (ZipFile zip = new ZipFile(withDisplays.outputDirectory().resolve("pack.zip").toFile())) {
            assertNotNull(zip.getEntry("entity/twilight_display.entity.json"));
        }
        try (ZipFile zip = new ZipFile(proxy.outputDirectory().resolve("pack.zip").toFile())) {
            assertNull(zip.getEntry("entity/twilight_display.entity.json"));
            assertNull(zip.getEntry("twilight/display-index-v3.json"));
            assertTrue(zip.stream().noneMatch(entry -> entry.getName().contains("display.")), "no display geometry or animation");
            assertEquals(1, zip.stream().filter(entry -> entry.getName().startsWith("attachables/")).count(), "held items keep their model");
            for (ZipEntry entry : zip.stream().filter(entry -> entry.getName().endsWith(".json")).toList()) {
                String text = new String(zip.getInputStream(entry).readAllBytes(), StandardCharsets.UTF_8);
                if (!entry.getName().equals("manifest.json")) assertFalse(text.contains("\n  "), entry.getName() + " is indented");
                JsonParser.parseString(text);
            }
        }
    }

    /**
     * Displays show every item and block: flat custom items as Java's extrusion, items without custom data with their
     * own model (tinted like Java), block states of block displays rotated as their block state file says; flat ones
     * are marked so that dropped items stay Bedrock's own.
     */
    @Test
    void displaysShowFlatItemsOwnModelsAndBlockStates() throws Exception {
        Path source = root.resolve("own-source");
        write(source, "assets/minecraft/models/item/paper.json", """
                {"parent":"minecraft:item/generated","textures":{"layer0":"minecraft:item/paper"},"overrides":[
                  {"predicate":{"custom_model_data":5},"model":"demo:item/note"}]}
                """);
        write(source, "assets/demo/models/item/note.json", """
                {"parent":"minecraft:item/generated","textures":{"layer0":"demo:item/note"}}
                """);
        png(source.resolve("assets/demo/textures/item/note.png"), Color.ORANGE);
        write(source, "assets/demo/items/wand.json", """
                {"model":{"type":"minecraft:condition","property":"minecraft:using_item",
                  "on_true":{"type":"minecraft:model","model":"demo:item/missing"},
                  "on_false":{"type":"minecraft:model","model":"demo:item/wand","tints":[{"type":"minecraft:constant","value":-65536}]}}}
                """);
        write(source, "assets/demo/models/item/wand.json", """
                {"parent":"minecraft:item/generated","textures":{"layer0":"demo:item/wand"}}
                """);
        png(source.resolve("assets/demo/textures/item/wand.png"), Color.WHITE);
        write(source, "assets/demo/blockstates/lamp.json", """
                {"variants":{"facing=north":{"model":"demo:block/lamp"},"facing=east":{"model":"demo:block/lamp","y":90}}}
                """);
        write(source, "assets/demo/models/block/lamp.json", cube("demo:block/lamp"));
        png(source.resolve("assets/demo/textures/block/lamp.png"), Color.YELLOW);
        ContentSource pack = new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1);
        BuildResult result = new BedrockPackCompiler(root.resolve("data-own"), config())
                .withDisplayedItems(java.util.Set.of("minecraft:paper|cmd=5"))
                .withDisplayedOwnModels(java.util.Set.of("item=demo:wand", "block=demo:lamp[facing=east]", "block=demo:none"))
                .build(List.of(pack), List.of());
        try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            JsonObject index = read(zip, "twilight/display-index-v3.json");
            assertEquals(1, index.getAsJsonObject("variants").size(), index.toString());
            assertTrue(index.getAsJsonObject("vanilla").has("demo:wand"));
            assertTrue(index.getAsJsonObject("blocks").has("block=demo:lamp[facing=east]"));
            JsonArray flat = index.getAsJsonArray("flat");
            assertEquals(2, flat.size(), "the paper note and the wand are flat; the lamp is not");
            int lamp = index.getAsJsonObject("blocks").getAsJsonArray("block=demo:lamp[facing=east]").get(0).getAsInt();
            assertFalse(flat.contains(new com.google.gson.JsonPrimitive(lamp)));
            JsonArray transforms = index.getAsJsonArray("transforms");
            int transform = index.getAsJsonObject("blocks").getAsJsonArray("block=demo:lamp[facing=east]").get(1).getAsInt();
            JsonArray none = transforms.get(transform).getAsJsonArray();
            assertEquals(-8, none.get(0).getAsInt(), "block displays draw from the block's corner, undoing the item half turn");
            assertEquals(8, none.get(2).getAsInt());
            BufferedImage sheet = ImageIO.read(zip.getInputStream(zip.getEntry("textures/twilight/display_sheet0.png")));
            boolean red = false;
            for (int x = 0; x < sheet.getWidth(); x++) red |= sheet.getRGB(x, 0) == 0xFFFF0000;
            assertTrue(red, "the wand's constant tint is baked into its texture");
        }
        JsonObject report = JsonParser.parseString(Files.readString(result.outputDirectory().resolve("build-report.json")))
                .getAsJsonObject();
        assertTrue(report.getAsJsonArray("notices").toString().contains("block=demo:none"), report.toString());
    }

    /**
     * The player heads a server shows go into the pack for Geyser's custom skulls; a head seen in a display gets a
     * display model drawn with its skin (here from the skin cache, without downloads).
     */
    @Test
    void packsPlayerHeadsAndDrawsDisplayedHeadsWithTheirSkin() throws Exception {
        String skin = "4b0b1f7b8a6fa27e5f8fdb4c1d1e44f6a2c1e0d9c3b2a19f8e7d6c5b4a392817";
        Path cache = root.resolve("skins");
        Files.createDirectories(cache);
        BufferedImage image = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(10, 10, 0xFF112233);
        ImageIO.write(image, "PNG", cache.resolve(skin + ".png").toFile());
        Path source = root.resolve("head-source");
        Files.createDirectories(source);
        ContentSource pack = new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1);
        BuildResult result = new BedrockPackCompiler(root.resolve("data-heads"), config())
                .withDisplayedOwnModels(java.util.Set.of("head=" + skin, "head=" + "0".repeat(64)))
                .withPlayerHeads(java.util.Set.of(skin), java.util.Set.of("Notch"), cache, false)
                .withPlayerSkins(new java.util.LinkedHashSet<>(List.of("bbbbbbbbbbbbbbbb", "aaaaaaaaaaaaaaaa")))
                .build(List.of(pack), List.of());
        try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            JsonObject heads = read(zip, com.siberanka.twilight.geyser.CustomSkulls.PATH);
            assertEquals(skin, heads.getAsJsonArray("skins").get(0).getAsString());
            assertEquals("Notch", heads.getAsJsonArray("names").get(0).getAsString());
            JsonObject players = read(zip, com.siberanka.twilight.geyser.CustomSkulls.PLAYERS_PATH);
            assertEquals("bbbbbbbbbbbbbbbb", players.getAsJsonArray("skins").get(0).getAsString(), "most recent first");
            JsonObject index = read(zip, "twilight/display-index-v3.json");
            assertTrue(index.getAsJsonObject("heads").has(skin), index.toString());
            assertEquals(1, index.getAsJsonObject("heads").size(), "a skin that cannot be read gets no model");
        }
    }

    /**
     * Content plugins draw custom blocks through vanilla block states (ItemsAdder's and CraftEngine's note blocks).
     * Every state with a custom model becomes a Bedrock block named after the Java state; full cubes use the unit
     * cube with a texture per face, other shapes a block geometry; vanilla looks and invalid states are left alone,
     * and the item drawn like the block is linked to it (3D icon and drop).
     */
    @Test
    void convertsCustomBlockStatesAndLinksTheirItems() throws Exception {
        Path source = root.resolve("block-source");
        write(source, "assets/minecraft/blockstates/note_block.json", """
                {"variants":{
                  "instrument=harp":{"model":"block/note_block"},
                  "instrument=basedrum,note=3,powered=false":{"model":"demo:block/ruby_ore"},
                  "instrument=basedrum,note=4,powered=false":{"model":"demo:block/ruby_ore","y":90},
                  "instrument=snare,note=1,powered=false":{"model":"demo:block/plant"},
                  "instrument=bogus,note=1,powered=false":{"model":"demo:block/ruby_ore"}}}
                """);
        String cube = """
                {"textures":{"all":"demo:block/ruby_ore"},"elements":[{"from":[0,0,0],"to":[16,16,16],"faces":{
                  "north":{"texture":"#all","cullface":"north"},"south":{"texture":"#all"},"east":{"texture":"#all"},
                  "west":{"texture":"#all"},"up":{"texture":"#all"},"down":{"texture":"#all"}}}]}
                """;
        write(source, "assets/demo/models/block/ruby_ore.json", cube);
        // The item uses its own model file with the same shape and art, as ItemsAdder's do.
        write(source, "assets/demo/models/item/ruby_ore.json", cube.replace(",\"cullface\":\"north\"", ""));
        write(source, "assets/demo/models/block/plant.json", """
                {"textures":{"cross":"demo:block/plant"},"elements":[
                  {"from":[0.8,0,8],"to":[15.2,16,8],"rotation":{"origin":[8,8,8],"axis":"y","angle":45},
                   "faces":{"north":{"texture":"#cross"},"south":{"texture":"#cross"}}}]}
                """);
        write(source, "assets/minecraft/models/item/paper.json", """
                {"parent":"minecraft:item/generated","overrides":[
                  {"predicate":{"custom_model_data":5},"model":"demo:item/ruby_ore"}]}
                """);
        png(source.resolve("assets/demo/textures/block/ruby_ore.png"), Color.RED);
        png(source.resolve("assets/demo/textures/block/plant.png"), new Color(0, 255, 0, 0));
        ContentSource pack = new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1);
        BuildResult result = new BedrockPackCompiler(root.resolve("data-blocks"), config()).build(List.of(pack), List.of());
        try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            JsonObject file = JsonParser.parseString(new String(zip.getInputStream(zip.getEntry("twilight/geyser_blocks.json"))
                    .readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
            java.util.Map<String, JsonObject> blocks = new java.util.LinkedHashMap<>();
            for (var block : file.getAsJsonArray("blocks")) blocks.put(block.getAsJsonObject().get("state").getAsString(), block.getAsJsonObject());
            assertEquals(java.util.Set.of(
                    "minecraft:note_block[instrument=basedrum,note=3,powered=false]",
                    "minecraft:note_block[instrument=basedrum,note=4,powered=false]",
                    "minecraft:note_block[instrument=snare,note=1,powered=false]"), blocks.keySet(),
                    "vanilla looks and states the block does not have stay vanilla");
            JsonObject ruby = blocks.get("minecraft:note_block[instrument=basedrum,note=3,powered=false]");
            assertEquals("minecraft:geometry.full_block", ruby.get("geometry").getAsString());
            assertEquals(6, ruby.getAsJsonObject("materials").size());
            assertEquals("opaque", ruby.getAsJsonObject("materials").getAsJsonObject("up").get("render_method").getAsString());
            assertEquals("[-8,0,-8,16,16,16]", ruby.get("selection").toString().replace(".0", ""));
            assertFalse(ruby.has("rotation"));
            assertEquals("[0,90]", blocks.get("minecraft:note_block[instrument=basedrum,note=4,powered=false]").get("rotation").toString());
            JsonObject plant = blocks.get("minecraft:note_block[instrument=snare,note=1,powered=false]");
            assertTrue(plant.get("geometry").getAsString().startsWith("geometry.twilight_b_"));
            assertEquals("alpha_test", plant.getAsJsonObject("materials").getAsJsonObject("*").get("render_method").getAsString());
            String geometries = new String(zip.getInputStream(zip.getEntry("models/blocks/twilight_blocks.geo.json")).readAllBytes(), StandardCharsets.UTF_8);
            assertTrue(geometries.contains(plant.get("geometry").getAsString()));
            JsonObject terrain = JsonParser.parseString(new String(zip.getInputStream(zip.getEntry("textures/terrain_texture.json"))
                    .readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonObject("texture_data");
            String upKey = ruby.getAsJsonObject("materials").getAsJsonObject("up").get("texture").getAsString();
            assertNotNull(zip.getEntry(terrain.getAsJsonObject(upKey).get("textures").getAsString() + ".png"));
            // Block names depend only on the Java state, so every backend names a state alike.
            assertEquals(CustomBlockCompiler.name("note_block", "minecraft:note_block[instrument=basedrum,note=3,powered=false]"),
                    ruby.get("name").getAsString());
            String paper = mappings(result).getAsJsonObject("items").getAsJsonArray("minecraft:paper").get(0).getAsJsonObject()
                    .get("bedrock_identifier").getAsString();
            assertEquals(ruby.get("name").getAsString(), file.getAsJsonObject("items").get(paper).getAsString());
        }
        BuildResult without = new BedrockPackCompiler(root.resolve("data-noblocks"), config()).withCustomBlocks(false)
                .build(List.of(pack), List.of());
        try (ZipFile zip = new ZipFile(without.outputDirectory().resolve("pack.zip").toFile())) {
            assertNull(zip.getEntry("twilight/geyser_blocks.json"));
        }
        // A content plugin's block light (not in the pack) reaches the block list, only for lit states.
        BuildResult lit = new BedrockPackCompiler(root.resolve("data-lit"), config())
                .withBlockLights(java.util.Map.of("minecraft:note_block[instrument=basedrum,note=4,powered=false]", 8,
                        "minecraft:note_block[instrument=snare,note=1,powered=false]", 99))
                .build(List.of(pack), List.of());
        try (ZipFile zip = new ZipFile(lit.outputDirectory().resolve("pack.zip").toFile())) {
            JsonObject file = JsonParser.parseString(new String(zip.getInputStream(zip.getEntry("twilight/geyser_blocks.json"))
                    .readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
            java.util.Map<String, JsonObject> byState = new java.util.LinkedHashMap<>();
            for (var block : file.getAsJsonArray("blocks")) byState.put(block.getAsJsonObject().get("state").getAsString(), block.getAsJsonObject());
            assertEquals(8, byState.get("minecraft:note_block[instrument=basedrum,note=4,powered=false]").get("light").getAsInt());
            assertEquals(15, byState.get("minecraft:note_block[instrument=snare,note=1,powered=false]").get("light").getAsInt());
            assertFalse(byState.get("minecraft:note_block[instrument=basedrum,note=3,powered=false]").has("light"));
        }
    }

    /**
     * Java's {@code ambientocclusion: false} (inherited through parents) and {@code shade: false} reach Bedrock as
     * {@code ambient_occlusion} and {@code face_dimming} on the block's materials. Models that set neither keep
     * the materials they always had.
     */
    @Test
    void carriesJavasAmbientOcclusionAndShadingToBlockMaterials() throws Exception {
        Path source = root.resolve("shading-source");
        write(source, "assets/minecraft/blockstates/note_block.json", """
                {"variants":{
                  "instrument=basedrum,note=0,powered=false":{"model":"demo:block/plain"},
                  "instrument=basedrum,note=1,powered=false":{"model":"demo:block/flat"},
                  "instrument=basedrum,note=2,powered=false":{"model":"demo:block/unshaded"},
                  "instrument=basedrum,note=3,powered=false":{"model":"demo:block/lamp"},
                  "instrument=basedrum,note=4,powered=false":{"model":"demo:block/plant"},
                  "instrument=basedrum,note=5,powered=false":{"model":"demo:block/plant_unshaded"}}}
                """);
        String faces = "\"faces\":{\"north\":{\"texture\":\"#all\"},\"south\":{\"texture\":\"#all\"},\"east\":{\"texture\":\"#all\"},"
                + "\"west\":{\"texture\":\"#all\"},\"up\":{\"texture\":\"#all\"},\"down\":{\"texture\":\"#all\"}}";
        write(source, "assets/demo/models/block/plain.json", "{\"textures\":{\"all\":\"demo:block/ruby\"},\"elements\":[{\"from\":[0,0,0],"
                + "\"to\":[16,16,16]," + faces + "}]}");
        write(source, "assets/demo/models/block/base.json", "{\"ambientocclusion\":false,\"textures\":{\"all\":\"demo:block/ruby\"},"
                + "\"elements\":[{\"from\":[0,0,0],\"to\":[16,16,16]," + faces + "}]}");
        write(source, "assets/demo/models/block/flat.json", "{\"parent\":\"demo:block/base\"}");
        write(source, "assets/demo/models/block/unshaded.json", "{\"textures\":{\"all\":\"demo:block/ruby\"},\"elements\":[{\"from\":[0,0,0],"
                + "\"to\":[16,16,16],\"shade\":false," + faces + "}]}");
        write(source, "assets/demo/models/block/lamp.json", "{\"textures\":{\"all\":\"demo:block/ruby\"},\"elements\":[{\"from\":[0,0,0],"
                + "\"to\":[16,16,16],\"faces\":{\"north\":{\"texture\":\"#all\",\"shade\":false},\"south\":{\"texture\":\"#all\"},"
                + "\"east\":{\"texture\":\"#all\"},\"west\":{\"texture\":\"#all\"},\"up\":{\"texture\":\"#all\"},\"down\":{\"texture\":\"#all\"}}}]}");
        String cross = "\"faces\":{\"north\":{\"texture\":\"#cross\"},\"south\":{\"texture\":\"#cross\"}}";
        write(source, "assets/demo/models/block/plant.json", "{\"textures\":{\"cross\":\"demo:block/plant\"},\"elements\":["
                + "{\"from\":[0.8,0,8],\"to\":[15.2,16,8],\"rotation\":{\"origin\":[8,8,8],\"axis\":\"y\",\"angle\":45}," + cross + "}]}");
        write(source, "assets/demo/models/block/plant_unshaded.json", "{\"ambientocclusion\":false,\"textures\":{\"cross\":\"demo:block/plant\"},"
                + "\"elements\":[{\"from\":[0.8,0,8],\"to\":[15.2,16,8],\"shade\":false,"
                + "\"rotation\":{\"origin\":[8,8,8],\"axis\":\"y\",\"angle\":45}," + cross + "}]}");
        png(source.resolve("assets/demo/textures/block/ruby.png"), Color.RED);
        png(source.resolve("assets/demo/textures/block/plant.png"), new Color(0, 255, 0, 0));
        ContentSource pack = new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1);
        BuildResult result = new BedrockPackCompiler(root.resolve("data-shading"), config()).build(List.of(pack), List.of());
        try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            JsonObject file = JsonParser.parseString(new String(zip.getInputStream(zip.getEntry("twilight/geyser_blocks.json"))
                    .readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
            Map<String, JsonObject> blocks = new LinkedHashMap<>();
            for (var block : file.getAsJsonArray("blocks")) blocks.put(block.getAsJsonObject().get("state").getAsString(), block.getAsJsonObject());
            assertEquals(6, blocks.size());
            JsonObject plain = blocks.get("minecraft:note_block[instrument=basedrum,note=0,powered=false]").getAsJsonObject("materials");
            for (var material : plain.entrySet()) {
                assertEquals(java.util.Set.of("texture", "render_method"), material.getValue().getAsJsonObject().keySet(),
                        "a model that sets neither keeps the materials it always had");
            }
            JsonObject flat = blocks.get("minecraft:note_block[instrument=basedrum,note=1,powered=false]").getAsJsonObject("materials");
            for (var material : flat.entrySet()) {
                assertFalse(material.getValue().getAsJsonObject().get("ambient_occlusion").getAsBoolean(), "inherited from the parent");
                assertFalse(material.getValue().getAsJsonObject().has("face_dimming"));
            }
            JsonObject unshaded = blocks.get("minecraft:note_block[instrument=basedrum,note=2,powered=false]").getAsJsonObject("materials");
            for (var material : unshaded.entrySet()) {
                assertFalse(material.getValue().getAsJsonObject().get("face_dimming").getAsBoolean());
                assertFalse(material.getValue().getAsJsonObject().has("ambient_occlusion"));
            }
            JsonObject lamp = blocks.get("minecraft:note_block[instrument=basedrum,note=3,powered=false]").getAsJsonObject("materials");
            assertFalse(lamp.getAsJsonObject("north").get("face_dimming").getAsBoolean(), "only the face that opts out");
            assertFalse(lamp.getAsJsonObject("south").has("face_dimming"));
            JsonObject plant = blocks.get("minecraft:note_block[instrument=basedrum,note=4,powered=false]").getAsJsonObject("materials");
            assertEquals(java.util.Set.of("texture", "render_method"), plant.getAsJsonObject("*").keySet());
            JsonObject flatPlant = blocks.get("minecraft:note_block[instrument=basedrum,note=5,powered=false]").getAsJsonObject("materials");
            assertFalse(flatPlant.getAsJsonObject("*").get("ambient_occlusion").getAsBoolean());
            assertFalse(flatPlant.getAsJsonObject("*").get("face_dimming").getAsBoolean());
        }
    }

    /**
     * CraftEngine draws blocks through cactus, sugar cane, sapling and leaf states too ({@code auto_state: cactus}
     * for its copper coil). Those states get their own Bedrock block with Java's collision and outline instead of
     * keeping the vanilla block.
     */
    @Test
    void convertsCactusSugarCaneSaplingAndLeafStates() throws Exception {
        Path source = root.resolve("plant-block-source");
        write(source, "assets/minecraft/blockstates/cactus.json",
                "{\"variants\":{\"age=1\":{\"model\":\"block/custom/coil\"},\"age=16\":{\"model\":\"block/custom/coil\"}}}");
        write(source, "assets/minecraft/blockstates/sugar_cane.json",
                "{\"variants\":{\"age=3\":[{\"model\":\"block/custom/flower\",\"weight\":100}]}}");
        write(source, "assets/minecraft/blockstates/oak_sapling.json", "{\"variants\":{\"stage=1\":{\"model\":\"block/custom/flower\"}}}");
        write(source, "assets/minecraft/blockstates/oak_leaves.json",
                "{\"variants\":{\"distance=1,persistent=true,waterlogged=false\":{\"model\":\"block/custom/coil\"}}}");
        write(source, "assets/minecraft/models/block/custom/coil.json", """
                {"textures":{"all":"minecraft:block/custom/coil"},"elements":[{"from":[0,0,0],"to":[16,16,16],"faces":{
                  "north":{"texture":"#all"},"south":{"texture":"#all"},"east":{"texture":"#all"},
                  "west":{"texture":"#all"},"up":{"texture":"#all"},"down":{"texture":"#all"}}}]}
                """);
        write(source, "assets/minecraft/models/block/custom/flower.json", """
                {"textures":{"cross":"minecraft:block/custom/flower"},"elements":[
                  {"from":[0.8,0,8],"to":[15.2,16,8],"rotation":{"origin":[8,8,8],"axis":"y","angle":45},
                   "faces":{"north":{"texture":"#cross"},"south":{"texture":"#cross"}}}]}
                """);
        png(source.resolve("assets/minecraft/textures/block/custom/coil.png"), Color.RED);
        png(source.resolve("assets/minecraft/textures/block/custom/flower.png"), new Color(0, 255, 0, 0));
        ContentSource pack = new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1);
        BuildResult result = new BedrockPackCompiler(root.resolve("data-plant-blocks"), config()).build(List.of(pack), List.of());
        try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            JsonObject file = JsonParser.parseString(new String(zip.getInputStream(zip.getEntry("twilight/geyser_blocks.json"))
                    .readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
            java.util.Map<String, JsonObject> blocks = new java.util.LinkedHashMap<>();
            for (var block : file.getAsJsonArray("blocks")) blocks.put(block.getAsJsonObject().get("state").getAsString(), block.getAsJsonObject());
            assertEquals(java.util.Set.of("minecraft:cactus[age=1]", "minecraft:sugar_cane[age=3]", "minecraft:oak_sapling[stage=1]",
                    "minecraft:oak_leaves[distance=1,persistent=true,waterlogged=false]"), blocks.keySet(),
                    "a state the block does not have (cactus age 16) stays out");
            JsonObject cactus = blocks.get("minecraft:cactus[age=1]");
            assertEquals("minecraft:geometry.full_block", cactus.get("geometry").getAsString());
            assertEquals("[-7,0,-7,14,16,14]", cactus.get("selection").toString().replace(".0", ""));
            assertEquals("[[-7,0,-7,14,15,14]]", cactus.get("collision").toString().replace(".0", ""));
            JsonObject cane = blocks.get("minecraft:sugar_cane[age=3]");
            assertEquals("[-6,0,-6,12,16,12]", cane.get("selection").toString().replace(".0", ""));
            assertEquals("[]", cane.get("collision").toString());
            JsonObject sapling = blocks.get("minecraft:oak_sapling[stage=1]");
            assertEquals("[-6,0,-6,12,12,12]", sapling.get("selection").toString().replace(".0", ""));
            assertEquals("[]", sapling.get("collision").toString());
            JsonObject leaves = blocks.get("minecraft:oak_leaves[distance=1,persistent=true,waterlogged=false]");
            assertEquals("[[-8,0,-8,16,16,16]]", leaves.get("collision").toString().replace(".0", ""));
        }
    }

    /**
     * Bedrock rejects a block geometry whose parts together span more than 30 pixels on an axis or that is only a
     * zero-size box, and one rejected block hides every custom block of the pack: CraftEngine's 32 pixel tall reed and
     * its empty sugar cane state must not reach Geyser as they are.
     */
    @Test
    void keepsBlockGeometryWithinBedrockLimits() throws Exception {
        Path source = root.resolve("tall-block-source");
        write(source, "assets/minecraft/blockstates/sugar_cane.json",
                "{\"variants\":{\"age=3\":{\"model\":\"block/custom/tall\"},\"age=5\":{\"model\":\"block/custom/nothing\"}}}");
        write(source, "assets/minecraft/models/block/custom/tall.json", """
                {"textures":{"cross":"minecraft:block/custom/tall"},"elements":[
                  {"from":[0,-3,8],"to":[16,29,8],"faces":{"north":{"texture":"#cross"},"south":{"texture":"#cross"}}}]}
                """);
        write(source, "assets/minecraft/models/block/custom/nothing.json", """
                {"textures":{"cross":"minecraft:block/custom/tall"},"elements":[
                  {"from":[0,0,0],"to":[0,0,0],"faces":{"north":{"texture":"#cross"}}}]}
                """);
        png(source.resolve("assets/minecraft/textures/block/custom/tall.png"), new Color(0, 255, 0, 0));
        ContentSource pack = new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1);
        BuildResult result = new BedrockPackCompiler(root.resolve("data-tall-blocks"), config()).build(List.of(pack), List.of());
        try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            JsonObject file = JsonParser.parseString(new String(zip.getInputStream(zip.getEntry("twilight/geyser_blocks.json"))
                    .readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
            assertEquals(1, file.getAsJsonArray("blocks").size(), "the zero-size state stays vanilla");
            JsonObject geometry = JsonParser.parseString(new String(zip.getInputStream(zip.getEntry("models/blocks/twilight_blocks.geo.json"))
                    .readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
            JsonObject cube = geometry.getAsJsonArray("bones").get(0).getAsJsonObject().getAsJsonArray("cubes").get(0).getAsJsonObject();
            assertEquals(-3.0, cube.getAsJsonArray("origin").get(1).getAsDouble());
            assertEquals(30.0, cube.getAsJsonArray("size").get(1).getAsDouble());
        }
    }

    @Test
    void bakesPlainsFoliageColourIntoLeafStates() throws Exception {
        Path source = root.resolve("leaf-tint-source");
        write(source, "assets/minecraft/blockstates/oak_leaves.json",
                "{\"variants\":{\"distance=1,persistent=true,waterlogged=false\":{\"model\":\"block/custom/leaf\"}}}");
        write(source, "assets/minecraft/models/block/custom/leaf.json", """
                {"textures":{"all":"minecraft:block/custom/leaf"},"elements":[{"from":[0,0,0],"to":[16,16,16],"faces":{
                  "north":{"texture":"#all","tintindex":0},"south":{"texture":"#all","tintindex":0},"east":{"texture":"#all","tintindex":0},
                  "west":{"texture":"#all","tintindex":0},"up":{"texture":"#all","tintindex":0},"down":{"texture":"#all","tintindex":0}}}]}
                """);
        png(source.resolve("assets/minecraft/textures/block/custom/leaf.png"), Color.WHITE);
        ContentSource pack = new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1);
        BuildResult result = new BedrockPackCompiler(root.resolve("data-leaf-tint"), config()).build(List.of(pack), List.of());
        try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            JsonObject file = JsonParser.parseString(new String(zip.getInputStream(zip.getEntry("twilight/geyser_blocks.json"))
                    .readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
            JsonObject block = file.getAsJsonArray("blocks").get(0).getAsJsonObject();
            String texture = block.getAsJsonObject("materials").getAsJsonObject("up").get("texture").getAsString();
            JsonObject terrain = JsonParser.parseString(new String(zip.getInputStream(zip.getEntry("textures/terrain_texture.json"))
                    .readAllBytes(), StandardCharsets.UTF_8)).getAsJsonObject();
            String path = terrain.getAsJsonObject("texture_data").getAsJsonObject(texture).get("textures").getAsString();
            java.awt.image.BufferedImage image = javax.imageio.ImageIO.read(zip.getInputStream(zip.getEntry(path + ".png")));
            assertEquals(0x77AB2F, image.getRGB(2, 2) & 0xFFFFFF, "a white leaf texture shows the plains foliage colour");
        }
    }

    @Test
    void expandsPartialBlockStatesInJavaOrder() {
        var domain = CustomBlockCompiler.BLOCKS.get("note_block");
        assertEquals(List.of("instrument=basedrum,note=3,powered=false"),
                CustomBlockCompiler.expand(domain, "powered=false,note=3,instrument=basedrum"));
        assertEquals(23 * 2, CustomBlockCompiler.expand(domain, "note=3").size());
        assertEquals(23 * 25 * 2, CustomBlockCompiler.expand(domain, "").size());
        assertNull(CustomBlockCompiler.expand(domain, "instrument=bogus"));
        assertNull(CustomBlockCompiler.expand(domain, "color=red"));
    }

    private static JsonObject mappings(BuildResult result) throws Exception {
        return JsonParser.parseString(Files.readString(result.outputDirectory()
                .resolve("custom_mappings/geyser_item_mappings.json"))).getAsJsonObject();
    }

    @Test
    void resolvesSpritesThatTextureAtlasesRename() throws Exception {
        // ItemsAdder's generated packs reference atlas sprites such as "ia:2015" that a "single"
        // source renames from the real texture; "directory" sources may rename whole folders.
        // Java resolves both, so must the conversion.
        Path source = root.resolve("atlas-source");
        write(source, "assets/minecraft/models/item/paper.json", """
                {"parent":"minecraft:item/generated","overrides":[
                  {"predicate":{"custom_model_data":1},"model":"demo:item/lettuce"},
                  {"predicate":{"custom_model_data":2},"model":"demo:item/gem"}]}
                """);
        write(source, "assets/demo/models/item/lettuce.json", """
                {"parent":"minecraft:item/generated","textures":{"layer0":"ia:2015"}}
                """);
        // Object-form texture entries (1.21.6+) name their sprite in "sprite".
        write(source, "assets/demo/models/item/gem.json", """
                {"parent":"minecraft:item/generated","textures":{"layer0":{"sprite":"demo:shiny/gem","force_translucent":true}}}
                """);
        write(source, "assets/minecraft/atlases/items.json", """
                {"sources":[{"type":"single","resource":"demo:item/food/lettuce","sprite":"ia:2015"},
                            {"type":"directory","source":"item/gems","prefix":"shiny/"}]}
                """);
        png(source.resolve("assets/demo/textures/item/food/lettuce.png"), Color.GREEN);
        png(source.resolve("assets/demo/textures/item/gems/gem.png"), Color.MAGENTA);

        ContentSource pack = new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1);
        BuildResult result = new BedrockPackCompiler(root.resolve("atlas-data"), config())
                .build(List.of(pack), List.of());
        assertTrue(result.problems().isEmpty(), result.problems().toString());
        assertEquals(2, result.converted());
    }

    @Test
    void facesWithUndefinedTexturesUseJavasMissingTexture() throws Exception {
        // Real packs (GearForge bows, cosmetics icons) leave "#missing" undefined; Java draws its
        // magenta-black texture on those faces and the rest of the model normally.
        Path source = root.resolve("missing-texture-source");
        write(source, "assets/minecraft/models/item/paper.json", """
                {"parent":"minecraft:item/generated","overrides":[{"predicate":{"custom_model_data":3},"model":"demo:item/half"}]}
                """);
        write(source, "assets/demo/models/item/half.json", """
                {"textures":{"all":"demo:item/half"},
                 "elements":[{"from":[4,4,4],"to":[12,12,12],"faces":{
                   "north":{"texture":"#all"},"south":{"texture":"#missing"},"east":{"texture":"#all"},
                   "west":{"texture":"#missing"},"up":{"texture":"#all"},"down":{"texture":"#all"}}}]}
                """);
        png(source.resolve("assets/demo/textures/item/half.png"), Color.CYAN);
        BuildResult result = new BedrockPackCompiler(root.resolve("missing-texture-data"), config())
                .build(List.of(new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1)), List.of());
        assertTrue(result.problems().isEmpty(), result.problems().toString());
        assertEquals(1, result.converted());
        java.awt.image.BufferedImage missing = TextureSet.missingTexture();
        assertEquals(0xFF000000, missing.getRGB(0, 0));
        assertEquals(0xFFF800F8, missing.getRGB(8, 0));
        JsonObject report = JsonParser.parseString(Files.readString(result.outputDirectory().resolve("build-report.json")))
                .getAsJsonObject();
        assertTrue(report.getAsJsonArray("notices").toString().contains("missing texture"), report.toString());
    }

    @Test
    void customSelectorsMayShowPlainVanillaModels() throws Exception {
        // Menu packs map custom model data to vanilla models (a barrier as "closed" button); only the
        // selector is custom. The vanilla model comes from the verified client, as on Java.
        Path source = root.resolve("vanilla-target-source");
        write(source, "assets/minecraft/models/item/paper.json", """
                {"parent":"minecraft:item/generated","overrides":[{"predicate":{"custom_model_data":9},"model":"minecraft:item/barrier"}]}
                """);
        Path data = root.resolve("vanilla-target-data");
        seedClientCache(data, Map.of(
                "assets/minecraft/models/item/barrier.json",
                "{\"parent\":\"minecraft:item/generated\",\"textures\":{\"layer0\":\"minecraft:item/barrier\"}}"
                        .getBytes(StandardCharsets.UTF_8),
                "assets/minecraft/models/item/generated.json", "{}".getBytes(StandardCharsets.UTF_8),
                "assets/minecraft/textures/item/barrier.png", pngBytes(Color.RED)));
        BuildResult result = new BedrockPackCompiler(data, config(), "26.2").build(List.of(
                new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1)), List.of());
        assertTrue(result.problems().isEmpty(), result.problems().toString());
        assertEquals(1, result.converted());
    }

    @Test
    void leavesSpecialRendererItemsToBedrocksNativeRendering() throws Exception {
        // Player-skin heads (emote rigs, head plugins) have neither elements nor layers: Java's special
        // renderer draws the owner's skin, as Geyser does natively. They are noted, not failed.
        Path source = root.resolve("special-source");
        write(source, "assets/minecraft/models/item/player_head.json", """
                {"parent":"minecraft:builtin/entity","overrides":[{"predicate":{"custom_model_data":4},"model":"demo:entity/player/head"}]}
                """);
        write(source, "assets/demo/models/entity/player/head.json", """
                {"parent":"minecraft:builtin/entity","display":{"head":{"scale":[1,1,1]}}}
                """);
        BuildResult result = new BedrockPackCompiler(root.resolve("special-data"), config())
                .build(List.of(new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1)), List.of());
        assertTrue(result.problems().isEmpty(), result.problems().toString());
        assertEquals(0, result.converted());
        JsonObject report = JsonParser.parseString(Files.readString(result.outputDirectory().resolve("build-report.json")))
                .getAsJsonObject();
        assertTrue(report.getAsJsonArray("notices").toString().contains("special renderer"), report.toString());
    }

    @Test
    void marksBiomeMatchingInThePackEvenWithoutCustomBiomes() throws Exception {
        Path source = root.resolve("no-biome-source");
        write(source, "assets/demo/models/item/x.json", "{}");
        Path data = root.resolve("no-biome-data");
        java.awt.image.BufferedImage map = new java.awt.image.BufferedImage(256, 256, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        java.io.ByteArrayOutputStream png = new java.io.ByteArrayOutputStream();
        ImageIO.write(map, "PNG", png);
        seedClientCache(data, Map.of("data/minecraft/worldgen/biome/plains.json", """
                {"temperature":0.8,"downfall":0.4,"has_precipitation":true,"effects":{"water_color":4159204}}
                """.getBytes(StandardCharsets.UTF_8),
                "assets/minecraft/textures/colormap/grass.png", png.toByteArray(),
                "assets/minecraft/textures/colormap/foliage.png", png.toByteArray()));
        BuildResult result = new BedrockPackCompiler(data, config(), "26.2").build(List.of(
                new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1)), List.of());
        try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            // A Geyser on a proxy applies biome matching to packs that carry the slot table: this is the mark.
            assertTrue(com.siberanka.twilight.world.BiomeSlots.fromJson(read(zip, com.siberanka.twilight.world.BiomeSlots.PATH)).isEmpty());
            assertNotNull(zip.getEntry(com.siberanka.twilight.world.BiomeMatcher.PATH));
        }
    }

    @Test
    void writesTheVanillaBiomeAppearanceTableFromTheClient() throws Exception {
        Path source = root.resolve("biome-source");
        write(source, "assets/demo/models/item/x.json", "{}");
        Path data = root.resolve("biome-data");
        java.awt.image.BufferedImage map = new java.awt.image.BufferedImage(256, 256, java.awt.image.BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 256; y++) for (int x = 0; x < 256; x++) map.setRGB(x, y, 0xFF000000 | x << 16 | y << 8);
        java.io.ByteArrayOutputStream png = new java.io.ByteArrayOutputStream();
        ImageIO.write(map, "PNG", png);
        seedClientCache(data, Map.of(
                "data/minecraft/worldgen/biome/plains.json", """
                        {"temperature":0.8,"downfall":0.4,"has_precipitation":true,"effects":{"water_color":4159204}}
                        """.getBytes(StandardCharsets.UTF_8),
                "data/minecraft/worldgen/biome/swamp.json", """
                        {"temperature":0.8,"downfall":0.9,"has_precipitation":true,
                         "effects":{"water_color":6388580,"grass_color_modifier":"swamp","foliage_color":6975545}}
                        """.getBytes(StandardCharsets.UTF_8),
                "assets/minecraft/textures/colormap/grass.png", png.toByteArray(),
                "assets/minecraft/textures/colormap/foliage.png", png.toByteArray()));
        write(source, "data/demo/worldgen/biome/blossom_vale.json", """
                {"temperature":0.7,"downfall":0.8,"has_precipitation":true,
                 "effects":{"grass_color":"#f29ac0","foliage_color":"#e36fa4","water_color":"#5db7ef"},
                 "attributes":{"minecraft:visual/sky_color":"#9cc8ff","minecraft:visual/fog_color":"#ffd8ec"}}
                """);
        // RealisticSeasons registers its seasonal biomes at runtime: they come from the server registry.
        Map<String, Map<String, ?>> registry = Map.of("realisticseasons:plains_winter", Map.of("temperature", 0.05,
                "downfall", 0.4, "effects", Map.of("grass_color", 0xB8D0E1, "foliage_color", 0xB8D0E1)));
        BuildResult result = new BedrockPackCompiler(data, config(), "26.2").withServerBiomes(registry)
                .withNameplatePlugin(true).build(List.of(
                new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1)), List.of());
        try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            var table = com.siberanka.twilight.world.BiomeMatcher.fromJson(read(zip, com.siberanka.twilight.world.BiomeMatcher.PATH));
            assertEquals(java.util.Set.of("minecraft:plains", "minecraft:swamp"), table.vanilla().keySet());
            assertEquals(0x6A7039, table.vanilla().get("minecraft:swamp").grass());
            assertEquals(0x3F76E4, table.vanilla().get("minecraft:plains").water());
            var slots = com.siberanka.twilight.world.BiomeSlots.fromJson(read(zip, com.siberanka.twilight.world.BiomeSlots.PATH));
            assertEquals(List.of(List.of("demo:blossom_vale"), List.of("realisticseasons:plains_winter")),
                    slots.slots().stream().map(com.siberanka.twilight.world.BiomeSlots.Slot::biomes).toList());
            assertEquals(2, slots.slots().get(1).look().precipitation(), "a cold seasonal biome snows");
            JsonObject grass = read(zip, "biomes/taiga_hills.client_biome.json").getAsJsonObject("minecraft:client_biome")
                    .getAsJsonObject("components").getAsJsonObject("minecraft:grass_appearance");
            assertEquals("#f29ac0", grass.get("color").getAsString());
            assertNotNull(zip.getEntry("fogs/twilight_desert_hills.json"));
            JsonObject material = read(zip, "materials/ui3D.material").getAsJsonObject("materials").getAsJsonObject("name_tag");
            assertEquals("One", material.get("blendDst").getAsString(), "CustomNameplates draws its own tag backgrounds");
        }
    }

    @Test
    void mergesResourcePackTranslationsLikeJava() throws Exception {
        Path lower = root.resolve("lang-lower"), upper = root.resolve("lang-upper");
        write(lower, "assets/dnt/lang/en_us.json", """
                {"item.dnt.relic":"Relic","container.inventory":"Inventory"}
                """);
        write(upper, "assets/minecraft/lang/en_us.json", """
                {"container.inventory":" ","container.enderchest":"\u00a7f\ue2ab"}
                """);
        write(upper, "assets/dnt/lang/tr_tr.json", """
                {"item.dnt.relic":"Kalinti"}
                """);
        write(upper, "assets/broken/lang/de_de.json", "{not json");
        BuildResult result = new BedrockPackCompiler(root.resolve("lang-data"), config()).build(List.of(
                new ContentSource("lower", ContentSource.Kind.RESOURCE_PACK, lower, 1),
                new ContentSource("upper", ContentSource.Kind.RESOURCE_PACK, upper, 2)), List.of());
        assertTrue(result.problems().isEmpty(), result.problems().toString());
        try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            JsonObject english = read(zip, "twilight/lang/en_us.json");
            assertEquals(" ", english.get("container.inventory").getAsString(), "the higher pack wins");
            assertEquals("Relic", english.get("item.dnt.relic").getAsString());
            assertEquals("Kalinti", read(zip, "twilight/lang/tr_tr.json").get("item.dnt.relic").getAsString());
            String bedrock = new String(zip.getInputStream(zip.getEntry("texts/en_US.lang")).readAllBytes(), StandardCharsets.UTF_8);
            assertEquals("container.inventory=\u00a7r\t#\n", bedrock, "a blank label stays blank on Bedrock");
            assertNull(zip.getEntry("texts/tr_TR.lang"), "no Bedrock UI key overridden in Turkish");
        }
        JsonObject report = JsonParser.parseString(Files.readString(result.outputDirectory().resolve("build-report.json")))
                .getAsJsonObject();
        assertTrue(report.getAsJsonArray("notices").toString().contains("de_de"), report.toString());
    }

    @Test
    void preservesLargeModelJavaHandTransformWithoutImplicitFitting() throws Exception {
        Path source = root.resolve("wide-model-source");
        write(source, "assets/demo/items/wide.json", """
                {"model":{"type":"minecraft:model","model":"demo:item/wide"}}
                """);
        write(source, "assets/demo/models/item/wide.json", """
                {"textures":{"all":"demo:item/wide"},
                 "display":{"firstperson_righthand":{"rotation":[-163,75,170],
                   "translation":[0.5,4,-2],"scale":[0.5,0.5,0.5]}},
                 "elements":[{"from":[-32,-16,-24],"to":[48,40,32],"faces":{
                   "north":{"texture":"#all"},"south":{"texture":"#all"},
                   "east":{"texture":"#all"},"west":{"texture":"#all"},
                   "up":{"texture":"#all"},"down":{"texture":"#all"}}}]}
                """);
        png(source.resolve("assets/demo/textures/item/wide.png"), Color.MAGENTA);
        CustomItemDescriptor live = new CustomItemDescriptor("test", "minecraft:crossbow",
                Optional.of("demo:wide"), OptionalInt.empty(), "Wide model");

        BuildResult result = new BedrockPackCompiler(root.resolve("wide-model-data"), config()).build(
                List.of(new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1)), List.of(live));

        try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            String animationName = zip.stream()
                    .map(ZipEntry::getName)
                    .filter(name -> name.startsWith("animations/") && name.endsWith(".animation.json"))
                    .findFirst().orElseThrow();
            JsonObject definitions = read(zip, animationName).getAsJsonObject("animations");
            JsonObject firstPerson = definitions.entrySet().stream()
                    .filter(entry -> entry.getKey().endsWith(".first_person_right"))
                    .findFirst().orElseThrow().getValue().getAsJsonObject();
            JsonArray scale = firstPerson.getAsJsonObject("bones").getAsJsonObject("bone")
                    .getAsJsonArray("scale");
            JsonArray position = firstPerson.getAsJsonObject("bones").getAsJsonObject("bone")
                    .getAsJsonArray("position");
            assertEquals(0.5, scale.get(0).getAsDouble(), 1.0e-9);
            assertEquals(0.5, scale.get(1).getAsDouble(), 1.0e-9);
            assertEquals(0.5, scale.get(2).getAsDouble(), 1.0e-9);
            // The authored translation as is (no fitting), only carried into the hand frame.
            double[] offset = firstPersonViewInverse(new double[]{0.5 + 1.5, 4 - 1.5, -2 + 3});
            assertEquals(offset[0], position.get(0).getAsDouble(), 1.0e-9);
            assertEquals(12.5 + offset[1], position.get(1).getAsDouble(), 1.0e-9);
            assertEquals(-offset[2], position.get(2).getAsDouble(), 1.0e-9);
        }
    }

    @Test
    void derivesHandheldPoseFromTheResolvedJavaModelInsteadOfTheBaseItem() throws Exception {
        Path source = root.resolve("model-parent-pose-source");
        write(source, "assets/demo/models/item/axe_up.json", """
                {"parent":"minecraft:item/handheld","textures":{"all":"demo:item/axe_up"},
                 "display":{
                   "firstperson_righthand":{"rotation":[17,-90,0],"translation":[2.6,7,-0.008],"scale":[1.6,1.6,1.6]},
                   "thirdperson_righthand":{"rotation":[0,-90,0],"translation":[0,7,1],"scale":[2.4,2.4,2.4]}},
                 "elements":[{"from":[2,0,7],"to":[14,16,9],"faces":{
                   "north":{"texture":"#all"},"south":{"texture":"#all"},
                   "east":{"texture":"#all"},"west":{"texture":"#all"},
                   "up":{"texture":"#all"},"down":{"texture":"#all"}}}]}
                """);
        write(source, "assets/demo/models/item/generated_box.json", """
                {"parent":"minecraft:item/generated","textures":{"all":"demo:item/generated_box"},
                 "elements":[{"from":[2,0,7],"to":[14,16,9],"faces":{
                   "north":{"texture":"#all"},"south":{"texture":"#all"},
                   "east":{"texture":"#all"},"west":{"texture":"#all"},
                   "up":{"texture":"#all"},"down":{"texture":"#all"}}}]}
                """);
        png(source.resolve("assets/demo/textures/item/axe_up.png"), Color.ORANGE);
        png(source.resolve("assets/demo/textures/item/generated_box.png"), Color.GREEN);
        List<CustomItemDescriptor> live = List.of(
                new CustomItemDescriptor("test", "minecraft:paper", Optional.of("demo:item/axe_up"),
                        OptionalInt.empty(), "Upright axe"),
                new CustomItemDescriptor("test", "minecraft:iron_axe", Optional.of("demo:item/generated_box"),
                        OptionalInt.empty(), "Generated box"));

        BuildResult result = new BedrockPackCompiler(root.resolve("model-parent-pose-data"), config()).build(
                List.of(new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1)), live);
        JsonObject items = JsonParser.parseString(Files.readString(result.outputDirectory()
                .resolve("custom_mappings/geyser_item_mappings.json"))).getAsJsonObject().getAsJsonObject("items");
        JsonObject paper = items.getAsJsonArray("minecraft:paper").get(0).getAsJsonObject();
        JsonObject ironAxe = items.getAsJsonArray("minecraft:iron_axe").get(0).getAsJsonObject();
        assertTrue(paper.getAsJsonObject("bedrock_options").get("display_handheld").getAsBoolean());
        assertFalse(ironAxe.getAsJsonObject("bedrock_options").has("display_handheld"));

        String safe = paper.get("bedrock_identifier").getAsString().substring("twilight:".length());
        try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            JsonObject animations = read(zip, "animations/" + safe + ".animation.json")
                    .getAsJsonObject("animations");
            JsonObject first = animations.getAsJsonObject("animation.twilight." + safe + ".first_person_right")
                    .getAsJsonObject("bones").getAsJsonObject("bone");
            JsonObject third = animations.getAsJsonObject("animation.twilight." + safe + ".third_person_right")
                    .getAsJsonObject("bones").getAsJsonObject("bone");
            // Java's translation is in its view frame; the hand bone sees that frame turned (firstPersonView).
            double[] offset = firstPersonViewInverse(new double[]{2.6 + 1.5, 7 - 1.5, -0.008 + 3});
            JsonArray position = first.getAsJsonArray("position");
            assertEquals(offset[0], position.get(0).getAsDouble(), 1.0e-9);
            assertEquals(12.5 + offset[1], position.get(1).getAsDouble(), 1.0e-9);
            assertEquals(-offset[2], position.get(2).getAsDouble(), 1.0e-9);
            assertVector(first.getAsJsonArray("scale"), 1.6, 1.6, 1.6);
            assertVector(third.getAsJsonArray("position"), 0.0, 13.5, -7.0);
            assertVector(third.getAsJsonArray("scale"), 2.4, 2.4, 2.4);
        }
    }

    @Test
    void thirdPersonYawDoesNotTurnTheModelHeightAxisSideways() throws Exception {
        Path source = root.resolve("third-person-axis-source");
        List<CustomItemDescriptor> items = new java.util.ArrayList<>();
        // Yaw turns the faces around the handle, never the handle itself.
        // Exercise both quarter turns and intermediate angles, including the
        // inherited handheld yaw that previously made an upright tool horizontal.
        for (int yaw : new int[]{-180, -90, -45, 0, 45, 90, 180}) {
            String model = "demo:item/yaw_" + (yaw + 180);
            write(source, "assets/demo/models/item/yaw_" + (yaw + 180) + ".json", """
                    {"textures":{"all":"demo:item/axis"},
                     "display":{"thirdperson_righthand":{"rotation":[0,%d,0]}},
                     "elements":[{"from":[7,0,7],"to":[9,16,9],"faces":{
                       "north":{"texture":"#all"},"south":{"texture":"#all"}}}]}
                    """.formatted(yaw));
            items.add(new CustomItemDescriptor("test", "minecraft:paper", Optional.of(model),
                    OptionalInt.empty(), "Axis test"));
        }
        png(source.resolve("assets/demo/textures/item/axis.png"), Color.ORANGE);
        BuildResult result = new BedrockPackCompiler(root.resolve("third-person-axis-data"), config()).build(
                List.of(new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1)), items);
        assertEquals(items.size(), result.converted());
        try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            for (ZipEntry entry : zip.stream().filter(e -> e.getName().startsWith("animations/")).toList()) {
                JsonObject definitions = read(zip, entry.getName()).getAsJsonObject("animations");
                for (var definition : definitions.entrySet()) {
                    if (!definition.getKey().endsWith(".third_person_right")) continue;
                    JsonArray rotation = definition.getValue().getAsJsonObject().getAsJsonObject("bones")
                            .getAsJsonObject("bone").getAsJsonArray("rotation");
                    double x = Math.toRadians(rotation.get(0).getAsDouble());
                    double y = Math.toRadians(rotation.get(1).getAsDouble());
                    double z = Math.toRadians(rotation.get(2).getAsDouble());
                    // Transform the unit-height vector by the exported Euler
                    // rotation. Hand-space height points along Z at neutral roll.
                    double heightX = Math.cos(z) * Math.sin(y) * Math.sin(x) - Math.sin(z) * Math.cos(x);
                    double heightY = Math.sin(z) * Math.sin(y) * Math.sin(x) + Math.cos(z) * Math.cos(x);
                    double heightZ = Math.cos(y) * Math.sin(x);
                    assertEquals(0, heightX, 1.0e-9, definition.getKey());
                    assertEquals(0, heightY, 1.0e-9, definition.getKey());
                    assertEquals(1, heightZ, 1.0e-9, definition.getKey());
                }
            }
        }
    }

    @Test
    void thirdPersonOrientationMatchesJavaForAsymmetricAndCompoundPoses() throws Exception {
        int[][] poses = {{0, 0, 0}, {0, -90, 55}, {25, -50, 35}, {20, 90, 30}};
        for (int i = 0; i < poses.length; i++) {
            int[] pose = poses[i];
            JsonObject animations = compilePoseAnimations("java_basis_" + i, """
                    {"thirdperson_righthand":{"rotation":[%d,%d,%d]}}
                    """.formatted(pose[0], pose[1], pose[2]));
            JsonArray exported = poseBone(animations, "third_person_right").getAsJsonArray("rotation");
            for (double[] axis : new double[][]{{1, 0, 0}, {0, 1, 0}, {0, 0, 1}}) {
                // Java display applies intrinsic XYZ, after the held-item -90 X frame.
                double[] expected = rotateAxis(axis, 2, pose[2]);
                expected = rotateAxis(expected, 1, pose[1]);
                expected = rotateAxis(expected, 0, pose[0] - 90);
                // Our geometry reflects Z. Bedrock's rendered coordinates reflect
                // X, so the source model enters the bone with X/Z both reversed.
                double[] actual = {-axis[0], axis[1], -axis[2]};
                actual = rotateAxis(actual, 0, -exported.get(0).getAsDouble());
                actual = rotateAxis(actual, 1, -exported.get(1).getAsDouble());
                actual = rotateAxis(actual, 2, exported.get(2).getAsDouble());
                assertArrayEquals(expected, actual, 1.0e-9, "pose " + i);
            }
        }
    }

    @Test
    void mirrorsExplicitLeftHandTransformsLikeTheJavaRenderer() throws Exception {
        JsonObject animations = compilePoseAnimations("explicit_left", """
                {"firstperson_righthand":{"rotation":[17,-32,-21],"translation":[-2,3,4]},
                 "firstperson_lefthand":{"rotation":[17,32,21],"translation":[2,3,4]},
                 "thirdperson_righthand":{"rotation":[17,-32,-21],"translation":[-2,3,4]},
                 "thirdperson_lefthand":{"rotation":[17,32,21],"translation":[2,3,4]}}
                """);
        // Java applies the left-hand X-translation/YZ-rotation sign change
        // even when a pack explicitly supplies a left-hand display context.
        for (String perspective : List.of("first_person", "third_person")) {
            assertEquals(poseBone(animations, perspective + "_right"),
                    poseBone(animations, perspective + "_left"), perspective);
        }
    }

    @Test
    void reflectsLeftHandFirstPersonFrameWithOffhandCosmetics() throws Exception {
        JsonObject animations = compilePoseAnimations("reflected_left", """
                {"firstperson_righthand":{"rotation":[17,-32,-21],"translation":[-2,3,4]},
                 "firstperson_lefthand":{"rotation":[17,32,21],"translation":[2,3,4]},
                 "thirdperson_righthand":{"rotation":[17,-32,-21],"translation":[-2,3,4]},
                 "thirdperson_lefthand":{"rotation":[17,32,21],"translation":[2,3,4]}}
                """, true);
        assertNotEquals(poseBone(animations, "first_person_right"), poseBone(animations, "first_person_left"));
        assertEquals(poseBone(animations, "third_person_right"), poseBone(animations, "third_person_left"));
    }

    @Test
    void firstPersonOrientationMatchesJavaIncludingEulerSingularities() throws Exception {
        int[][] poses = {{0, 0, 0}, {30, 0, 0}, {0, 30, 0}, {0, 0, 30}, {0, -90, 25}, {-90, 0, 0}, {90, 0, 0},
                {25, -50, 35}};
        for (int i = 0; i < poses.length; i++) {
            int[] pose = poses[i];
            JsonObject animations = compilePoseAnimations("first_basis_" + i, """
                    {"firstperson_righthand":{"rotation":[%d,%d,%d]}}
                    """.formatted(pose[0], pose[1], pose[2]));
            JsonArray exported = poseBone(animations, "first_person_right").getAsJsonArray("rotation");
            for (double[] axis : new double[][]{{1, 0, 0}, {0, 1, 0}, {0, 0, 1}}) {
                // Java first person: the display rotation (intrinsic XYZ) straight in the view frame.
                double[] expected = rotateAxis(axis, 2, pose[2]);
                expected = rotateAxis(expected, 1, pose[1]);
                expected = rotateAxis(expected, 0, pose[0]);
                // Bedrock: the bone turns the model with X mirrored (measured), then the hand shows the bone
                // turned by the first person view.
                double[] actual = {-axis[0], axis[1], axis[2]};
                actual = rotateAxis(actual, 0, exported.get(0).getAsDouble());
                actual = rotateAxis(actual, 1, exported.get(1).getAsDouble());
                actual = rotateAxis(actual, 2, exported.get(2).getAsDouble());
                actual[0] = -actual[0];
                actual = firstPersonView(actual);
                assertArrayEquals(expected, actual, 1.0e-9, "pose " + i);
            }
        }
    }

    /** Bedrock's first person hand frame in Java's view frame, as measured (BedrockPackCompiler.FIRST_PERSON_VIEW). */
    private static double[] firstPersonView(double[] v) {
        double[] result = rotateAxis(v, 0, 90);
        result = rotateAxis(result, 2, -135);
        result = rotateAxis(result, 1, -25);
        result = rotateAxis(result, 0, 20);
        return rotateAxis(result, 2, 15);
    }

    private static double[] firstPersonViewInverse(double[] v) {
        double[] result = rotateAxis(v, 2, -15);
        result = rotateAxis(result, 0, -20);
        result = rotateAxis(result, 1, 25);
        result = rotateAxis(result, 2, 135);
        return rotateAxis(result, 0, -90);
    }

    @Test
    void givesChangedFlatWeaponsJavaTransformsAndRuntimeStates() throws Exception {
        Path source = root.resolve("native-flat-source");
        write(source, "assets/minecraft/models/item/bow.json", """
                {"overrides":[
                  {"predicate":{"custom_model_data":100},"model":"demo:item/astral_bow"},
                  {"predicate":{"custom_model_data":100,"pulling":1,"pull":0.0},"model":"demo:item/astral_bow_0"},
                  {"predicate":{"custom_model_data":100,"pulling":1,"pull":0.65},"model":"demo:item/astral_bow_1"},
                  {"predicate":{"custom_model_data":100,"pulling":1,"pull":0.9},"model":"demo:item/astral_bow_2"}]}
                """);
        for (String name : List.of("astral_bow", "astral_bow_0", "astral_bow_1", "astral_bow_2")) {
            write(source, "assets/demo/models/item/" + name + ".json",
                    "{\"parent\":\"minecraft:item/generated\",\"textures\":{\"layer0\":\"demo:item/" + name + "\"}}");
            png(source.resolve("assets/demo/textures/item/" + name + ".png"), Color.CYAN);
        }
        write(source, "assets/minecraft/models/item/fishing_rod.json", """
                {"overrides":[
                  {"predicate":{"custom_model_data":101},"model":"demo:item/astral_rod"},
                  {"predicate":{"custom_model_data":101,"cast":1},"model":"demo:item/astral_rod_cast"}]}
                """);
        for (String name : List.of("astral_rod", "astral_rod_cast")) {
            write(source, "assets/demo/models/item/" + name + ".json",
                    "{\"parent\":\"minecraft:item/handheld_rod\",\"textures\":{\"layer0\":\"demo:item/" + name + "\"}}");
            png(source.resolve("assets/demo/textures/item/" + name + ".png"), Color.BLUE);
        }

        BuildResult result = new BedrockPackCompiler(root.resolve("native-flat-data"), config()).build(List.of(
                new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1)), List.of());

        assertEquals(3, result.converted());
        assertEquals(0, result.threeDimensional());
        try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            assertEquals(6, zip.stream().map(ZipEntry::getName)
                    .filter(name -> name.startsWith("models/entity/geometry.")).count());
            assertEquals(3, zip.stream().map(ZipEntry::getName)
                    .filter(name -> name.startsWith("attachables/")).count());
            String bowAttachable = zip.stream().map(ZipEntry::getName).filter(name -> name.startsWith("attachables/"))
                    .filter(name -> {
                        try { return read(zip, name).toString().contains("twilight_model_index"); }
                        catch (Exception failure) { throw new RuntimeException(failure); }
                    }).findFirst().orElseThrow();
            JsonObject description = read(zip, bowAttachable).getAsJsonObject("minecraft:attachable")
                    .getAsJsonObject("description");
            assertTrue(description.getAsJsonObject("geometry").get("state_3").getAsString()
                    .startsWith("geometry.twilight."));
            assertTrue(description.getAsJsonArray("render_controllers").get(0).getAsString()
                    .startsWith("controller.render.twilight."));
        }
        JsonObject mappings = JsonParser.parseString(Files.readString(result.outputDirectory()
                .resolve("custom_mappings/geyser_item_mappings.json"))).getAsJsonObject().getAsJsonObject("items");
        JsonArray bow = mappings.getAsJsonArray("minecraft:bow");
        assertEquals(1, bow.size());
        assertFalse(bow.get(0).getAsJsonObject().getAsJsonObject("bedrock_options").has("display_handheld"));
        JsonArray rods = mappings.getAsJsonArray("minecraft:fishing_rod");
        assertEquals(2, rods.size());
        assertTrue(rods.asList().stream().map(JsonElement::getAsJsonObject)
                .allMatch(mapping -> mapping.getAsJsonObject("bedrock_options")
                        .get("display_handheld").getAsBoolean()));
        assertTrue(rods.asList().stream().map(JsonElement::getAsJsonObject)
                .anyMatch(mapping -> mapping.has("predicate") && mapping.get("predicate").toString().contains("fishing_rod_cast")));
    }

    @Test
    void keepsOnlyExactSilhouetteBowRecoloursOnVanillaBedrockGeometry() throws Exception {
        Path source = root.resolve("verified-native-bow-source");
        String bowDisplay = """
                "display":{
                  "thirdperson_righthand":{"rotation":[-80,260,-40],"translation":[-1,-2,2.5],"scale":[0.9,0.9,0.9]},
                  "thirdperson_lefthand":{"rotation":[-80,-280,40],"translation":[-1,-2,2.5],"scale":[0.9,0.9,0.9]},
                  "firstperson_righthand":{"rotation":[0,-90,25],"translation":[1.13,3.2,1.13],"scale":[0.68,0.68,0.68]},
                  "firstperson_lefthand":{"rotation":[0,90,-25],"translation":[1.13,3.2,1.13],"scale":[0.68,0.68,0.68]}}
                """;
        write(source, "assets/minecraft/models/item/bow.json", """
                {"parent":"minecraft:item/generated","textures":{"layer0":"minecraft:item/bow"},%s,
                 "overrides":[
                  {"predicate":{"custom_model_data":400},"model":"demo:item/recolour"},
                  {"predicate":{"custom_model_data":400,"pulling":1,"pull":0.0},"model":"demo:item/recolour_0"},
                  {"predicate":{"custom_model_data":400,"pulling":1,"pull":0.65},"model":"demo:item/recolour_1"},
                  {"predicate":{"custom_model_data":400,"pulling":1,"pull":0.9},"model":"demo:item/recolour_2"}]}
                """.formatted(bowDisplay));
        for (String name : List.of("recolour", "recolour_0", "recolour_1", "recolour_2")) {
            write(source, "assets/demo/models/item/" + name + ".json",
                    "{\"parent\":\"minecraft:item/bow\",\"textures\":{\"layer0\":\"demo:item/" + name + "\"}}");
            png(source.resolve("assets/demo/textures/item/" + name + ".png"), Color.MAGENTA);
        }
        write(source, "assets/minecraft/models/item/fishing_rod.json", """
                {"overrides":[
                  {"predicate":{"custom_model_data":401},"model":"demo:item/recolour_rod"},
                  {"predicate":{"custom_model_data":401,"cast":1},"model":"demo:item/recolour_rod_cast"}]}
                """);
        for (String name : List.of("recolour_rod", "recolour_rod_cast")) {
            write(source, "assets/demo/models/item/" + name + ".json",
                    "{\"parent\":\"minecraft:item/handheld_rod\",\"textures\":{\"layer0\":\"demo:item/" + name + "\"}}");
            png(source.resolve("assets/demo/textures/item/" + name + ".png"), Color.BLUE);
        }
        String crossbowDisplay = """
                "display":{
                  "thirdperson_righthand":{"rotation":[-90,0,-60],"translation":[2,0.1,-3],"scale":[0.9,0.9,0.9]},
                  "thirdperson_lefthand":{"rotation":[-90,0,30],"translation":[2,0.1,-3],"scale":[0.9,0.9,0.9]},
                  "firstperson_righthand":{"rotation":[-90,0,-55],"translation":[1.13,3.2,1.13],"scale":[0.68,0.68,0.68]},
                  "firstperson_lefthand":{"rotation":[-90,0,35],"translation":[1.13,3.2,1.13],"scale":[0.68,0.68,0.68]}}
                """;
        write(source, "assets/minecraft/models/item/crossbow.json", """
                {"parent":"minecraft:item/generated","textures":{"layer0":"minecraft:item/crossbow_standby"},%s,
                 "overrides":[
                  {"predicate":{"custom_model_data":402},"model":"demo:item/crossbow"},
                  {"predicate":{"custom_model_data":402,"pulling":1,"pull":0.0},"model":"demo:item/crossbow_pulling_0"},
                  {"predicate":{"custom_model_data":402,"pulling":1,"pull":0.58},"model":"demo:item/crossbow_pulling_1"},
                  {"predicate":{"custom_model_data":402,"pulling":1,"pull":1.0},"model":"demo:item/crossbow_pulling_2"},
                  {"predicate":{"custom_model_data":402,"charged":1},"model":"demo:item/crossbow_arrow"},
                  {"predicate":{"custom_model_data":402,"charged":1,"firework":1},"model":"demo:item/crossbow_firework"}]}
                """.formatted(crossbowDisplay));
        for (String name : List.of("crossbow", "crossbow_pulling_0", "crossbow_pulling_1",
                "crossbow_pulling_2", "crossbow_arrow", "crossbow_firework")) {
            write(source, "assets/demo/models/item/" + name + ".json",
                    "{\"parent\":\"minecraft:item/crossbow\",\"textures\":{\"layer0\":\"demo:item/" + name + "\"}}");
            png(source.resolve("assets/demo/textures/item/" + name + ".png"), Color.GREEN);
        }

        Map<String, byte[]> vanilla = new LinkedHashMap<>();
        vanilla.put("assets/minecraft/models/item/bow.json", ("{\"parent\":\"minecraft:item/generated\"," +
                "\"textures\":{\"layer0\":\"minecraft:item/bow\"}," + bowDisplay + '}').getBytes(StandardCharsets.UTF_8));
        String[] vanillaNames = {"bow", "bow_pulling_0", "bow_pulling_1", "bow_pulling_2"};
        for (int index = 0; index < vanillaNames.length; index++) {
            String name = vanillaNames[index];
            if (index > 0) vanilla.put("assets/minecraft/models/item/" + name + ".json",
                    ("{\"parent\":\"minecraft:item/bow\",\"textures\":{\"layer0\":\"minecraft:item/" + name + "\"}}").getBytes(StandardCharsets.UTF_8));
            vanilla.put("assets/minecraft/textures/item/" + name + ".png", pngBytes(Color.WHITE));
        }
        for (String name : List.of("fishing_rod", "fishing_rod_cast")) {
            vanilla.put("assets/minecraft/models/item/" + name + ".json",
                    ("{\"parent\":\"minecraft:item/handheld_rod\",\"textures\":{\"layer0\":\"minecraft:item/" + name + "\"}}").getBytes(StandardCharsets.UTF_8));
            vanilla.put("assets/minecraft/textures/item/" + name + ".png", pngBytes(Color.WHITE));
        }
        vanilla.put("assets/minecraft/models/item/crossbow.json", ("{\"parent\":\"minecraft:item/generated\"," +
                "\"textures\":{\"layer0\":\"minecraft:item/crossbow_standby\"}," + crossbowDisplay + '}').getBytes(StandardCharsets.UTF_8));
        for (String name : List.of("crossbow_pulling_0", "crossbow_pulling_1", "crossbow_pulling_2",
                "crossbow_arrow", "crossbow_firework")) {
            vanilla.put("assets/minecraft/models/item/" + name + ".json",
                    ("{\"parent\":\"minecraft:item/crossbow\",\"textures\":{\"layer0\":\"minecraft:item/" + name + "\"}}").getBytes(StandardCharsets.UTF_8));
        }
        for (String name : List.of("crossbow_standby", "crossbow_pulling_0", "crossbow_pulling_1",
                "crossbow_pulling_2", "crossbow_arrow", "crossbow_firework")) {
            vanilla.put("assets/minecraft/textures/item/" + name + ".png", pngBytes(Color.WHITE));
        }
        Path data = root.resolve("verified-native-bow-data");
        seedClientCache(data, vanilla);

        BuildResult recolour = new BedrockPackCompiler(data, config(), "26.2").build(List.of(
                new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1)), List.of());
        assertEquals(6, recolour.converted());
        try (ZipFile zip = new ZipFile(recolour.outputDirectory().resolve("pack.zip").toFile())) {
            assertEquals(0, zip.stream().filter(entry -> entry.getName().startsWith("models/entity/geometry.")).count());
            assertEquals(4, zip.stream().filter(entry -> entry.getName().startsWith("attachables/")).count());
            String attachable = zip.stream().map(ZipEntry::getName)
                    .filter(name -> name.startsWith("attachables/"))
                    .filter(name -> {
                        try { return read(zip, name).toString().contains("geometry.bow_pulling_2"); }
                        catch (Exception failure) { throw new RuntimeException(failure); }
                    }).findFirst().orElseThrow();
            assertTrue(read(zip, attachable).toString().contains("geometry.bow_pulling_2"));
            assertEquals(3, zip.stream().map(ZipEntry::getName)
                    .filter(name -> name.startsWith("attachables/"))
                    .filter(name -> {
                        try { return read(zip, name).toString().contains("geometry.crossbow_arrow"); }
                        catch (Exception failure) { throw new RuntimeException(failure); }
                    }).count());
        }

        Path animationMetadata = source.resolve("assets/demo/textures/item/recolour_0.png.mcmeta");
        write(source, "assets/demo/textures/item/recolour_0.png.mcmeta", "{\"animation\":{\"frametime\":2}}");
        Path animatedData = root.resolve("animated-native-bow-data");
        seedClientCache(animatedData, vanilla);
        BuildResult animated = new BedrockPackCompiler(animatedData, config(), "26.2").build(List.of(
                new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1)), List.of());
        try (ZipFile zip = new ZipFile(animated.outputDirectory().resolve("pack.zip").toFile())) {
            assertEquals(4, zip.stream().filter(entry -> entry.getName().startsWith("models/entity/geometry.")).count());
        }
        Files.delete(animationMetadata);

        BufferedImage changed = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) changed.setRGB(x, y, Color.MAGENTA.getRGB());
        changed.setRGB(0, 0, 0);
        ImageIO.write(changed, "PNG", source.resolve("assets/demo/textures/item/recolour_1.png").toFile());
        Path changedData = root.resolve("changed-native-bow-data");
        seedClientCache(changedData, vanilla);
        BuildResult changedShape = new BedrockPackCompiler(changedData, config(), "26.2").build(List.of(
                new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1)), List.of());
        try (ZipFile zip = new ZipFile(changedShape.outputDirectory().resolve("pack.zip").toFile())) {
            assertEquals(4, zip.stream().filter(entry -> entry.getName().startsWith("models/entity/geometry.")).count());
        }
    }

    @Test
    void keepsVolumetricBowPullStagesAsRuntimeJavaGeometryAndTransforms() throws Exception {
        Path source = root.resolve("dynamic-volumetric-source");
        write(source, "assets/minecraft/models/item/bow.json", """
                {"overrides":[
                  {"predicate":{"custom_model_data":200},"model":"demo:item/extraordinarily_long_volumetric_weapon_bow"},
                  {"predicate":{"custom_model_data":200,"pulling":1,"pull":0.0},"model":"demo:item/extraordinarily_long_volumetric_weapon_bow_0"},
                  {"predicate":{"custom_model_data":200,"pulling":1,"pull":0.65},"model":"demo:item/extraordinarily_long_volumetric_weapon_bow_1"},
                  {"predicate":{"custom_model_data":200,"pulling":1,"pull":0.9},"model":"demo:item/extraordinarily_long_volumetric_weapon_bow_2"}]}
                """);
        for (String name : List.of("extraordinarily_long_volumetric_weapon_bow",
                "extraordinarily_long_volumetric_weapon_bow_0",
                "extraordinarily_long_volumetric_weapon_bow_1",
                "extraordinarily_long_volumetric_weapon_bow_2")) {
            write(source, "assets/demo/models/item/" + name + ".json", cube("demo:item/" + name));
            png(source.resolve("assets/demo/textures/item/" + name + ".png"), Color.ORANGE);
        }

        BuildResult result = new BedrockPackCompiler(root.resolve("dynamic-volumetric-data"), config())
                .withExperimentalFeatures(Set.of(ExperimentalFeature.HELD_WEAPONS)).build(List.of(
                new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1)), List.of());

        assertEquals(1, result.converted());
        assertEquals(1, result.threeDimensional());
        try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            assertEquals(4, zip.stream().map(ZipEntry::getName)
                    .filter(name -> name.startsWith("models/entity/geometry.") && name.endsWith(".geo.json")).count());
            var bowMapping = read(zip, "twilight/geyser_item_mappings.json").getAsJsonObject("items")
                    .getAsJsonArray("minecraft:bow").get(0).getAsJsonObject();
            String bowSafe = bowMapping.get("bedrock_identifier").getAsString().substring("twilight:".length());
            // Shared player pose animations are not per-weapon pull stages.
            assertEquals(4, zip.stream().map(ZipEntry::getName)
                    .filter(name -> name.startsWith("animations/" + bowSafe + "_state_")
                            && name.endsWith(".animation.json")).count());
            for (int state = 0; state < 4; state++) {
                String stateSafe = bowSafe + "_state_" + state;
                var poses = read(zip, "animations/" + stateSafe + ".animation.json").getAsJsonObject("animations");
                for (String pose : List.of("first_person_right", "first_person_left", "third_person_right", "third_person_left", "first_person_pull"))
                    assertTrue(poses.has("animation.twilight." + stateSafe + "." + pose), stateSafe + ":" + pose);
            }
            assertTrue(zip.stream().map(ZipEntry::getName).allMatch(name -> name.length() < 80),
                    "Bedrock pack paths must stay below Geyser's cross-platform portability limit");
            String controllerPath = "render_controllers/" + bowSafe + ".render_controllers.json";
            JsonObject controller = read(zip, controllerPath).getAsJsonObject("render_controllers")
                    .entrySet().iterator().next().getValue().getAsJsonObject();
            assertEquals("Array.twilight_geometries[v.twilight_model_index]",
                    controller.get("geometry").getAsString());
            String attachablePath = "attachables/" + bowSafe + ".json";
            JsonObject scripts = read(zip, attachablePath).getAsJsonObject("minecraft:attachable")
                    .getAsJsonObject("description").getAsJsonObject("scripts");
            assertTrue(scripts.getAsJsonArray("pre_animation").get(0).getAsString().contains("twilight_model_index"));
            String scriptText = scripts.toString();
            assertTrue(scriptText.contains("(q.main_hand_item_max_duration - q.main_hand_item_use_duration) / 20.0"));
            assertTrue(scriptText.contains(" >= 0.65 ? 2"));
            assertTrue(scriptText.contains(" >= 0.9 ? 3"));
            assertFalse(scriptText.contains("q.item_in_use_duration"));
            assertTrue(scripts.getAsJsonArray("animate").size() >= 20);
            JsonObject index = read(zip, "twilight/display-index-v3.json");
            assertEquals(1, index.getAsJsonObject("variants").size(),
                    "a weapon with dynamic states must retain its resting display model");
        }
    }

    @Test
    void mapsLegacyCrossbowArrowAndRocketChargeTypesWithoutFlatteningThemTogether() throws Exception {
        Path source = root.resolve("crossbow-charge-source");
        write(source, "assets/minecraft/models/item/crossbow.json", """
                {"overrides":[
                  {"predicate":{"custom_model_data":300},"model":"demo:item/crossbow"},
                  {"predicate":{"custom_model_data":300,"pulling":1,"pull":0.0},"model":"demo:item/crossbow_0"},
                  {"predicate":{"custom_model_data":300,"pulling":1,"pull":0.58},"model":"demo:item/crossbow_1"},
                  {"predicate":{"custom_model_data":300,"pulling":1,"pull":1.0},"model":"demo:item/crossbow_2"},
                  {"predicate":{"custom_model_data":300,"charged":1},"model":"demo:item/crossbow_arrow"},
                  {"predicate":{"custom_model_data":300,"charged":1,"firework":1},"model":"demo:item/crossbow_rocket"}]}
                """);
        for (String name : List.of("crossbow", "crossbow_0", "crossbow_1", "crossbow_2", "crossbow_arrow", "crossbow_rocket")) {
            write(source, "assets/demo/models/item/" + name + ".json",
                    "{\"parent\":\"minecraft:item/generated\",\"textures\":{\"layer0\":\"demo:item/" + name + "\"}}");
            png(source.resolve("assets/demo/textures/item/" + name + ".png"), Color.GRAY);
        }

        BuildResult result = new BedrockPackCompiler(root.resolve("crossbow-charge-data"), config()).build(List.of(
                new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1)), List.of());
        JsonArray mappings = JsonParser.parseString(Files.readString(result.outputDirectory()
                .resolve("custom_mappings/geyser_item_mappings.json"))).getAsJsonObject()
                .getAsJsonObject("items").getAsJsonArray("minecraft:crossbow");

        assertEquals(3, mappings.size());
        assertTrue(mappings.toString().contains("\"value\":\"arrow\""));
        assertTrue(mappings.toString().contains("\"value\":\"rocket\""));
        assertTrue(mappings.asList().stream().map(JsonElement::getAsJsonObject)
                .noneMatch(mapping -> mapping.getAsJsonObject("bedrock_options").has("display_handheld")));
    }

    @Test
    void animatedCrossbowPreservesDepthAndIndependentUseAndTextureStates() throws Exception {
        Path source = root.resolve("animated-crossbow-source");
        write(source,"assets/demo/items/punch.json","""
                {"model":{"type":"condition","property":"using_item","on_false":{"type":"select","property":"charge_type",
                "cases":[{"when":["arrow","rocket"],"model":{"type":"model","model":"demo:item/punch_arrow"}}],
                "fallback":{"type":"model","model":"demo:item/punch"}},
                "on_true":{"type":"range_dispatch","property":"crossbow/pull","fallback":{"type":"model","model":"demo:item/punch_0"},
                "entries":[{"threshold":0.58,"model":{"type":"model","model":"demo:item/punch_1"}},
                {"threshold":1,"model":{"type":"model","model":"demo:item/punch_2"}}]}}}
                """);
        for (String name : List.of("punch","punch_arrow","punch_0","punch_1","punch_2")) {
            write(source,"assets/demo/models/item/"+name+".json",
                    "{\"parent\":\"minecraft:item/generated\",\"textures\":{\"layer0\":\"demo:item/"+name+"\"}}");
            Path texture = source.resolve("assets/demo/textures/item/"+name+".png");
            Files.createDirectories(texture.getParent());
            BufferedImage strip = new BufferedImage(16,32,BufferedImage.TYPE_INT_ARGB);
            strip.setRGB(2,3,Color.RED.getRGB());
            strip.setRGB(12,16+11,Color.BLUE.getRGB());
            ImageIO.write(strip,"PNG",texture.toFile());
            write(source,"assets/demo/textures/item/"+name+".png.mcmeta","{\"animation\":{\"frametime\":2}}");
        }
        var result = new BedrockPackCompiler(root.resolve("animated-crossbow-data"),config())
                .withExperimentalFeatures(Set.of(ExperimentalFeature.HELD_WEAPONS)).build(
                List.of(new ContentSource("test",ContentSource.Kind.RESOURCE_PACK,source,1)),
                List.of(new CustomItemDescriptor("test","minecraft:crossbow",Optional.of("demo:punch"),OptionalInt.empty(),"Punch")));
        assertEquals(3,result.converted());
        assertEquals(3,result.threeDimensional());
        try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            var paths = zip.stream().map(ZipEntry::getName).filter(n -> n.startsWith("models/entity/geometry.")).toList();
            assertEquals(6,paths.size());
            for(String path:paths) {
                var cubes = read(zip,path).getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject()
                        .getAsJsonArray("bones").get(0).getAsJsonObject().getAsJsonArray("cubes");
                assertTrue(cubes.size()>=2,"union must preserve pixels from both frames");
                assertEquals(1.0,cubes.get(0).getAsJsonObject().getAsJsonArray("size").get(2).getAsDouble(),1e-9);
            }
            var dynamic = zip.stream().map(ZipEntry::getName).filter(n -> n.endsWith(".render_controllers.json"))
                    .filter(n -> {try{return read(zip,n).toString().contains("Array.twilight_geometries");}catch(Exception e){throw new RuntimeException(e);}})
                    .findFirst().orElseThrow();
            var json = read(zip,dynamic).toString();
            assertTrue(json.contains("Array.twilight_geometries"));
            assertTrue(json.contains("Array.twilight_frames"));
            String crossbowScripts = read(zip, dynamic.replace("render_controllers/", "attachables/")
                    .replace(".render_controllers.json", ".json"))
                    .getAsJsonObject("minecraft:attachable").getAsJsonObject("description").getAsJsonObject("scripts").toString();
            assertTrue(crossbowScripts.contains("(q.main_hand_item_max_duration - q.main_hand_item_use_duration) / 25.0"));
        }
    }

    @Test
    void strictFailurePreservesLastKnownGoodBuild() throws Exception {
        Path source = root.resolve("strict-source");
        write(source, "assets/minecraft/models/item/stick.json", """
                {"parent":"minecraft:item/handheld","overrides":[
                  {"predicate":{"custom_model_data":1},"model":"demo:item/good"}
                ]}
                """);
        write(source, "assets/demo/models/item/good.json", """
                {"parent":"minecraft:item/generated","textures":{"layer0":"demo:item/good"}}
                """);
        png(source.resolve("assets/demo/textures/item/good.png"), Color.GREEN);
        ContentSource pack = new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1);
        Path data = root.resolve("strict-data");
        BedrockPackCompiler compiler = new BedrockPackCompiler(data, config());
        compiler.build(List.of(pack), List.of());
        Path current = data.resolve("build/current/pack.zip");
        byte[] knownGood = Files.readAllBytes(current);

        write(source, "assets/minecraft/models/item/stick.json", """
                {"parent":"minecraft:item/handheld","overrides":[
                  {"predicate":{"custom_model_data":1},"model":"demo:item/good"},
                  {"predicate":{"custom_model_data":2},"model":"demo:item/broken"}
                ]}
                """);
        // Unreadable content fails strict publication (a model that exists nowhere is Java's missing model instead).
        write(source, "assets/demo/models/item/broken.json", "{not json");
        ConversionException failure = assertThrows(ConversionException.class,
                () -> compiler.build(List.of(pack), List.of()));
        assertEquals(1, failure.problems().size());
        assertArrayEquals(knownGood, Files.readAllBytes(current));
    }

    @Test
    void convertsDefaultBitmapGlyphsIntoBedrockUnicodePages() throws Exception {
        Path source = root.resolve("font-source");
        write(source, "assets/minecraft/font/default.json", """
                {"providers":[{"type":"bitmap","file":"demo:font/icons.png",
                  "height":9,"ascent":8,"chars":[""]}]}
                """);
        Path texture = source.resolve("assets/demo/textures/font/icons.png");
        Files.createDirectories(texture.getParent());
        BufferedImage icons = new BufferedImage(18, 9, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 9; y++) for (int x = 0; x < 18; x++) {
            icons.setRGB(x, y, (x < 9 ? Color.MAGENTA : Color.CYAN).getRGB());
        }
        ImageIO.write(icons, "PNG", texture.toFile());

        ContentSource pack = new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1);
        // Without the title layout no spacer or wide-variant pages accompany the glyph page.
        BuildResult result = new BedrockPackCompiler(root.resolve("font-data"), withoutTextLayout())
                .build(List.of(pack), List.of());

        assertEquals(2, result.glyphs());
        assertEquals(1, result.fontPages());
        try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            var entry = zip.getEntry("font/glyph_E0.png");
            assertNotNull(entry);
            BufferedImage page = ImageIO.read(zip.getInputStream(entry));
            assertEquals(256, page.getWidth());
            assertEquals(256, page.getHeight());
            assertEquals(0, page.getRGB(0, 0));
            assertEquals(Color.MAGENTA.getRGB(), page.getRGB(0, 3));
            assertEquals(Color.CYAN.getRGB(), page.getRGB(16, 3));
        }
    }

    @Test
    void rejectsShrinkingGuiIntoAnEmojiAndPreservesNormalGlyphsInDiagnosticMode() throws Exception {
        Path source = root.resolve("mixed-font-height-source");
        String emoji = Character.toString(0xE000);
        String gui = Character.toString(0xE00F);
        write(source, "assets/minecraft/font/default.json", """
                {"providers":[
                  {"type":"bitmap","file":"demo:font/emoji.png","height":9,"ascent":8,"chars":["%s"]},
                  {"type":"bitmap","file":"demo:font/gui.png","height":1024,"ascent":1023,"chars":["%s"]}
                ]}
                """.formatted(emoji, gui));
        Path emojiTexture = source.resolve("assets/demo/textures/font/emoji.png");
        Files.createDirectories(emojiTexture.getParent());
        BufferedImage emojiImage = new BufferedImage(9, 9, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 9; y++) for (int x = 0; x < 9; x++) {
            emojiImage.setRGB(x, y, Color.MAGENTA.getRGB());
        }
        ImageIO.write(emojiImage, "PNG", emojiTexture.toFile());
        BufferedImage guiImage = new BufferedImage(256, 256, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 256; y++) for (int x = 0; x < 256; x++) {
            guiImage.setRGB(x, y, Color.CYAN.getRGB());
        }
        ImageIO.write(guiImage, "PNG", source.resolve("assets/demo/textures/font/gui.png").toFile());

        // With the text layout the oversized GUI image only loses its picture; strict publication still passes.
        BuildResult strict = new BedrockPackCompiler(root.resolve("mixed-font-strict"), config()).build(
                List.of(new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1)), List.of());
        assertTrue(strict.problems().isEmpty(), strict.problems().toString());
        TwilightConfig diagnostic = new TwilightConfig(false, false, false, false, 40, 100, 10_000_000, 10_000,
                false, false, List.of(), "auto", false, false, 3);
        BuildResult result = new BedrockPackCompiler(root.resolve("mixed-font-height-data"), diagnostic).build(
                List.of(new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1)), List.of());
        assertEquals(1, result.glyphs());
        assertTrue(Files.readString(result.outputDirectory().resolve("build-report.json"))
                .contains("larger than Bedrock's glyph cell"));

        try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            BufferedImage page = ImageIO.read(zip.getInputStream(zip.getEntry("font/glyph_E0.png")));
            assertEquals(256, page.getWidth());
            assertEquals(0, page.getRGB(0, 2));
            assertEquals(Color.MAGENTA.getRGB(), page.getRGB(0, 3));
            assertEquals(Color.MAGENTA.getRGB(), page.getRGB(0, 11));
            assertEquals(0, page.getRGB(0, 12));
            assertEquals(0, page.getRGB(240, 0));
            assertEquals(0, page.getRGB(255, 15));
        }
    }

    @Test
    void doesNotSilentlyDiscardCustomMenuSpacingWithoutTheTextLayout() throws Exception {
        Path source = root.resolve("custom-space-source");
        write(source, "assets/minecraft/font/default.json", """
                {"providers":[{"type":"space","advances":{"\\ue000":-8}}]}
                """);
        ConversionException failure = assertThrows(ConversionException.class,
                () -> new BedrockPackCompiler(root.resolve("custom-space-data"), withoutTextLayout()).build(
                        List.of(new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1)), List.of()));
        assertTrue(failure.problems().stream().anyMatch(p -> p.contains("custom font advances")));
    }

    @Test
    void fallsBackToAValidLowerPackLayerWhenGeneratedFontTextureIsUnreadable() throws Exception {
        Path lower = root.resolve("font-lower");
        Path upper = root.resolve("font-upper");
        png(lower.resolve("assets/demo/textures/font/icon.png"), Color.GREEN);
        write(upper, "assets/minecraft/font/default.json", """
                {"providers":[{"type":"bitmap","file":"demo:font/icon.png",
                  "height":8,"ascent":7,"chars":[""]}]}
                """);
        Path unreadable = upper.resolve("assets/demo/textures/font/icon.png");
        Files.createDirectories(unreadable.getParent());
        Files.write(unreadable, new byte[]{1, 2, 3, 4});

        BuildResult result = new BedrockPackCompiler(root.resolve("font-fallback-data"), config()).build(List.of(
                new ContentSource("lower", ContentSource.Kind.RESOURCE_PACK, lower, 1),
                new ContentSource("upper", ContentSource.Kind.RESOURCE_PACK, upper, 2)
        ), List.of());

        assertEquals(1, result.glyphs());
        assertTrue(result.problems().isEmpty());
    }

    @Test
    void resolvesExplicitVanillaFontReferencesFromVerifiedLocalClientCache() throws Exception {
        Path source = root.resolve("vanilla-font-source");
        write(source, "assets/minecraft/font/default.json", """
                {"providers":[{"type":"bitmap","file":"minecraft:item/yellow_dye.png",
                  "height":8,"ascent":7,"chars":[""]}]}
                """);
        Path data = root.resolve("vanilla-font-data");
        Path cache = data.resolve("cache/vanilla/26.2");
        Files.createDirectories(cache);
        Path client = cache.resolve("client.jar");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(client))) {
            zip.putNextEntry(new ZipEntry("assets/minecraft/textures/item/yellow_dye.png"));
            zip.write(pngBytes(Color.YELLOW));
            zip.closeEntry();
        }
        String checksum = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1")
                .digest(Files.readAllBytes(client)));
        Files.writeString(cache.resolve("client.sha1"), checksum);

        BuildResult result = new BedrockPackCompiler(data, config(), "26.2").build(List.of(
                new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1)
        ), List.of());

        assertEquals(1, result.glyphs());
        assertEquals(1, result.vanillaFallbackTextures());
        assertTrue(result.problems().isEmpty());
    }

    @Test
    void compilesGloballySafePrivateUseGlyphsFromNamedFonts() throws Exception {
        Path source = root.resolve("named-font-source");
        write(source, "assets/demo/font/menu.json", """
                {"providers":[{"type":"bitmap","file":"demo:font/menu.png",
                  "height":8,"ascent":7,"chars":["\uE120"]}]}
                """);
        png(source.resolve("assets/demo/textures/font/menu.png"), Color.BLUE);

        BuildResult result = new BedrockPackCompiler(root.resolve("named-font-data"), config()).build(List.of(
                new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1)
        ), List.of());

        assertEquals(1, result.namedFonts());
        assertEquals(1, result.namedGlyphs());
        assertEquals(1, result.glyphs());
        assertTrue(result.problems().isEmpty());
        try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            assertNotNull(zip.getEntry("font/glyph_E1.png"));
        }
    }

    @Test
    void rejectsNamedFontCodepointCollisionsWithoutTheTextLayout() throws Exception {
        Path source = root.resolve("named-font-conflict");
        write(source, "assets/demo/font/a.json", """
                {"providers":[{"type":"bitmap","file":"demo:font/a.png",
                  "height":8,"ascent":7,"chars":["\uE121"]}]}
                """);
        write(source, "assets/demo/font/b.json", """
                {"providers":[{"type":"bitmap","file":"demo:font/b.png",
                  "height":8,"ascent":7,"chars":["\uE121"]}]}
                """);
        png(source.resolve("assets/demo/textures/font/a.png"), Color.RED);
        png(source.resolve("assets/demo/textures/font/b.png"), Color.GREEN);

        ConversionException failure = assertThrows(ConversionException.class,
                () -> new BedrockPackCompiler(root.resolve("named-font-conflict-data"), withoutTextLayout()).build(List.of(
                        new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1)
                ), List.of()));

        assertTrue(failure.problems().stream().anyMatch(problem ->
                problem.contains("conflict on Bedrock's global codepoint map")));
    }

    @Test
    void keepsIdenticalGlyphFilenamesInDifferentNamespacesDistinct() throws Exception {
        Path source = root.resolve("font-namespace-collision");
        write(source, "assets/minecraft/font/default.json", """
                {"providers":[
                  {"type":"bitmap","file":"first:gui/menu.png","height":16,"ascent":11,"chars":["\uE000"]},
                  {"type":"bitmap","file":"second:gui/menu.png","height":16,"ascent":11,"chars":["\uE001"]}
                ]}
                """);
        png(source.resolve("assets/first/textures/gui/menu.png"), Color.RED);
        png(source.resolve("assets/second/textures/gui/menu.png"), Color.GREEN);
        BuildResult result = new BedrockPackCompiler(root.resolve("font-namespace-output"), config())
                .build(List.of(new ContentSource("fixture", ContentSource.Kind.RESOURCE_PACK, source, 1)), List.of());
        assertEquals(2, result.glyphs());
        try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            BufferedImage page = ImageIO.read(zip.getInputStream(zip.getEntry("font/glyph_E0.png")));
            for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) {
                assertEquals(Color.RED.getRGB(), page.getRGB(x, y));
                assertEquals(Color.GREEN.getRGB(), page.getRGB(16 + x, y));
            }
        }
    }

    @Test
    void preservesMultiRowGlyphSheetsWithoutRegisteringBlankCells() throws Exception {
        Path source = root.resolve("font-grid");
        write(source, "assets/minecraft/font/default.json", """
                {"providers":[{"type":"bitmap","file":"grid:sheet.png","height":16,"ascent":11,
                  "chars":["\uE010\\u0000","\uE020\uE021"]}]}
                """);
        BufferedImage sheet = new BufferedImage(32, 32, BufferedImage.TYPE_INT_ARGB);
        int[] colors = {Color.RED.getRGB(), Color.YELLOW.getRGB(), Color.GREEN.getRGB(), Color.BLUE.getRGB()};
        for (int y = 0; y < 32; y++) for (int x = 0; x < 32; x++) {
            sheet.setRGB(x, y, colors[(y / 16) * 2 + x / 16]);
        }
        Path texture = source.resolve("assets/grid/textures/sheet.png");
        Files.createDirectories(texture.getParent());
        ImageIO.write(sheet, "PNG", texture.toFile());
        BuildResult result = new BedrockPackCompiler(root.resolve("font-grid-output"), config())
                .build(List.of(new ContentSource("fixture", ContentSource.Kind.RESOURCE_PACK, source, 1)), List.of());
        assertEquals(3, result.glyphs());
        try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            assertTrue(zip.getEntry("font/glyph_00.png") == null);
            BufferedImage page = ImageIO.read(zip.getInputStream(zip.getEntry("font/glyph_E0.png")));
            for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) {
                assertEquals(colors[0], page.getRGB(x, 16 + y));
                assertEquals(colors[2], page.getRGB(x, 32 + y));
                assertEquals(colors[3], page.getRGB(16 + x, 32 + y));
                assertEquals(0, page.getRGB(16 + x, 16 + y));
            }
        }
    }

    @Test
    void protectsVanillaFontCellsWithoutOverrideOrTextLayout() throws Exception {
        Path source = root.resolve("vanilla-font-override");
        write(source, "assets/minecraft/font/default.json", """
                {"providers":[{"type":"bitmap","file":"demo:font/letters.png",
                  "height":8,"ascent":7,"chars":["A"]}]}
                """);
        png(source.resolve("assets/demo/textures/font/letters.png"), Color.RED);

        ConversionException failure = assertThrows(ConversionException.class,
                () -> new BedrockPackCompiler(root.resolve("vanilla-font-override-data"), withoutTextLayout()).build(List.of(
                        new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1)
                ), List.of()));

        assertTrue(failure.problems().stream().anyMatch(problem ->
                problem.contains("default font glyphs require vanilla-override")));
    }

    @Test
    void repeatedSoundEntriesKeepJavaWeighting() throws Exception {
        Path lower = root.resolve("repeated-sound-lower");
        Path upper = root.resolve("repeated-sound-upper");
        for (Path source : List.of(lower, upper)) {
            write(source, "assets/demo/sounds.json", """
                    {"hit":{"sounds":["demo:a","demo:b"]}}
                    """);
            ogg(source.resolve("assets/demo/sounds/a.ogg"), 1);
            ogg(source.resolve("assets/demo/sounds/b.ogg"), 2);
        }
        BuildResult result = new BedrockPackCompiler(root.resolve("repeated-sound-data"), config()).build(List.of(
                new ContentSource("lower", ContentSource.Kind.RESOURCE_PACK, lower, 1),
                new ContentSource("upper", ContentSource.Kind.RESOURCE_PACK, upper, 2)), List.of());
        try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            var sounds = read(zip, "sounds/sound_definitions.json").getAsJsonObject("sound_definitions")
                    .getAsJsonObject("demo:hit").getAsJsonArray("sounds");
            assertEquals(4, sounds.size());
            assertEquals("sounds/demo/a", sounds.get(0).getAsJsonObject().get("name").getAsString());
            assertEquals("sounds/demo/b", sounds.get(1).getAsJsonObject().get("name").getAsString());
            assertEquals("sounds/demo/a", sounds.get(2).getAsJsonObject().get("name").getAsString());
            assertEquals("sounds/demo/b", sounds.get(3).getAsJsonObject().get("name").getAsString());
        }
    }

    @Test
    void stateBowIconKeepsReleasedSize() throws Exception {
        Path source = root.resolve("released-bow-icon-source");
        write(source, "assets/minecraft/models/item/bow.json", """
                {"overrides":[
                  {"predicate":{"custom_model_data":200},"model":"demo:item/tall_bow"},
                  {"predicate":{"custom_model_data":200,"pulling":1,"pull":0.0},"model":"demo:item/tall_bow_0"},
                  {"predicate":{"custom_model_data":200,"pulling":1,"pull":0.65},"model":"demo:item/tall_bow_1"},
                  {"predicate":{"custom_model_data":200,"pulling":1,"pull":0.9},"model":"demo:item/tall_bow_2"}]}
                """);
        for (String name : List.of("tall_bow", "tall_bow_0", "tall_bow_1", "tall_bow_2")) {
            write(source, "assets/demo/models/item/" + name + ".json", """
                    {"parent":"minecraft:item/generated","textures":{"layer0":"demo:item/%s"}}
                    """.formatted(name));
            png(source.resolve("assets/demo/textures/item/" + name + ".png"), Color.ORANGE);
        }
        List<ContentSource> sources = List.of(new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1));
        for (boolean heldWeapons : List.of(false, true)) {
            BedrockPackCompiler compiler = new BedrockPackCompiler(root.resolve("released-bow-icon-" + heldWeapons), config());
            if (heldWeapons) {
                compiler.withExperimentalFeatures(Set.of(ExperimentalFeature.HELD_WEAPONS));
            }
            BuildResult result = compiler.build(sources, List.of());
            try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
                var mapping = read(zip, "twilight/geyser_item_mappings.json").getAsJsonObject("items")
                        .getAsJsonArray("minecraft:bow").get(0).getAsJsonObject();
                String safe = mapping.get("bedrock_identifier").getAsString().substring("twilight:".length());
                String scripts = read(zip, "attachables/" + safe + ".json").getAsJsonObject("minecraft:attachable")
                        .getAsJsonObject("description").getAsJsonObject("scripts").toString();
                assertTrue(scripts.contains("(q.main_hand_item_max_duration - q.main_hand_item_use_duration) / 20.0"));
                assertTrue(scripts.contains(" >= 0.65 ? 2"));
                assertTrue(scripts.contains(" >= 0.9 ? 3"));
                assertFalse(scripts.contains("q.item_in_use_duration"));
                BufferedImage icon = ImageIO.read(zip.getInputStream(zip.getEntry("textures/twilight/" + safe + "_icon.png")));
                // The released GUI renderer always creates a 64 by 64 image.
                int expected = heldWeapons ? 16 : 64;
                assertEquals(expected, icon.getWidth());
                assertEquals(expected, icon.getHeight());
            }
        }
    }
    @Test
    void convertsLayeredAndReferencedJavaSoundsToBedrockDefinitions() throws Exception {
        Path lower = root.resolve("sound-lower");
        Path upper = root.resolve("sound-upper");
        write(lower, "assets/demo/sounds.json", """
                {"bell":{"sounds":["bell/one"]}}
                """);
        write(upper, "assets/demo/sounds.json", """
                {"bell":{"sounds":[{"name":"demo:bell/two","volume":0.5,"pitch":1.2,
                                      "weight":3,"stream":true,"attenuation_distance":24}]},
                 "combo":{"sounds":[{"name":"demo:bell","type":"event","volume":0.5}]}}
                """);
        ogg(lower.resolve("assets/minecraft/sounds/bell/one.ogg"), 1);
        ogg(upper.resolve("assets/demo/sounds/bell/two.ogg"), 2);

        BuildResult result = new BedrockPackCompiler(root.resolve("sound-data"), config()).build(List.of(
                new ContentSource("lower", ContentSource.Kind.RESOURCE_PACK, lower, 1),
                new ContentSource("upper", ContentSource.Kind.RESOURCE_PACK, upper, 2)
        ), List.of());

        assertEquals(2, result.soundDefinitions());
        assertEquals(2, result.soundFiles());
        assertTrue(result.problems().isEmpty());
        try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            assertNotNull(zip.getEntry("sounds/minecraft/bell/one.ogg"));
            assertNotNull(zip.getEntry("sounds/demo/bell/two.ogg"));
            JsonObject definitions = read(zip, "sounds/sound_definitions.json").getAsJsonObject("sound_definitions");
            assertEquals(2, definitions.getAsJsonObject("demo:bell").getAsJsonArray("sounds").size());
            JsonObject combo = definitions.getAsJsonObject("demo:combo").getAsJsonArray("sounds")
                    .get(0).getAsJsonObject();
            assertEquals(0.5, combo.get("volume").getAsDouble());
        }
    }

    @Test
    void reportsSoundFilesMissingForJavaTooWithoutBlockingStrictBuilds() throws Exception {
        // A definition whose file exists in no pack is silent for Java players as well (real case: a
        // Survival mob pack); the conversion is faithful, so the report notes it and the build proceeds.
        Path source = root.resolve("sound-missing");
        write(source, "assets/demo/sounds.json", """
                {"missing":{"sounds":["demo:not/present"]}}
                """);

        BuildResult result = new BedrockPackCompiler(root.resolve("sound-missing-data"), config()).build(List.of(
                new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1)
        ), List.of());
        assertTrue(result.problems().isEmpty(), result.problems().toString());
        JsonObject report = JsonParser.parseString(Files.readString(result.outputDirectory().resolve("build-report.json")))
                .getAsJsonObject();
        assertTrue(report.getAsJsonArray("notices").toString().contains("demo:not/present"), report.toString());
    }

    @Test
    void skipsVerifiedVanillaSoundsButAllowsNewMinecraftNamespaceEvents() throws Exception {
        Path source = root.resolve("sound-vanilla-registry");
        String sharedDefinition = "{\"sounds\":[\"minecraft:existing\"]}";
        write(source, "assets/minecraft/sounds.json", """
                {"vanilla.same":%s,"custom.new":{"sounds":["minecraft:custom/new"]}}
                """.formatted(sharedDefinition));

        Path data = root.resolve("sound-vanilla-registry-data");
        Path cache = data.resolve("cache/vanilla/26.2");
        Files.createDirectories(cache);
        byte[] registry = ("{\"vanilla.same\":" + sharedDefinition + '}').getBytes(StandardCharsets.UTF_8);
        Path sounds = cache.resolve("sounds.json");
        Files.write(sounds, registry);
        String checksum = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1")
                .digest(registry));
        Files.writeString(cache.resolve("sounds.sha1"), checksum);
        byte[] soundBytes = new byte[]{'O', 'g', 'g', 'S', 0, 2, 0, 3};
        String soundHash = HexFormat.of().formatHex(MessageDigest.getInstance("SHA-1").digest(soundBytes));
        byte[] indexBytes = ("{\"objects\":{\"minecraft/sounds/custom/new.ogg\":{\"hash\":\"" + soundHash +
                "\",\"size\":" + soundBytes.length + "}}}").getBytes(StandardCharsets.UTF_8);
        Files.write(cache.resolve("asset-index.json"), indexBytes);
        Files.writeString(cache.resolve("asset-index.sha1"), HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-1").digest(indexBytes)));
        Path cachedSound = cache.resolve("objects").resolve(soundHash.substring(0, 2)).resolve(soundHash);
        Files.createDirectories(cachedSound.getParent());
        Files.write(cachedSound, soundBytes);

        BuildResult result = new BedrockPackCompiler(data, config(), "26.2").build(List.of(
                new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1)
        ), List.of());

        assertEquals(1, result.soundDefinitions());
        assertEquals(1, result.soundFiles());
        assertEquals(1, result.vanillaFallbackSounds());
        assertTrue(result.problems().isEmpty());
        try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            JsonObject definitions = read(zip, "sounds/sound_definitions.json").getAsJsonObject("sound_definitions");
            assertTrue(definitions.has("minecraft:custom.new"));
            assertFalse(definitions.has("minecraft:vanilla.same"));
        }
    }

    /** Worn custom armour shows its equipment asset on Bedrock instead of nothing; a held one keeps its icon. */
    @Test
    void longEquipmentNamesKeepPackPathsShort() throws Exception {
        Path source = root.resolve("long-armour");
        String asset = "elder_grove_dryadia:keeper_of_the_grove_nature_gearforge_armorset";
        String name = asset.substring(asset.indexOf(':') + 1);
        write(source, "assets/elder_grove_dryadia/models/item/helmet.json",
                "{\"parent\":\"minecraft:item/generated\",\"textures\":{\"layer0\":\"elder_grove_dryadia:item/helmet\"}}");
        png(source.resolve("assets/elder_grove_dryadia/textures/item/helmet.png"), Color.ORANGE);
        write(source, "assets/elder_grove_dryadia/equipment/" + name + ".json",
                "{\"layers\":{\"humanoid\":[{\"texture\":\"" + asset + "\"}]}}");
        png(source.resolve("assets/elder_grove_dryadia/textures/entity/equipment/humanoid/" + name + ".png"), Color.RED);
        BuildResult result = new BedrockPackCompiler(root.resolve("long-armour-data"), config()).build(
                List.of(new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1)),
                List.of(new CustomItemDescriptor("test", "minecraft:chainmail_helmet",
                        Optional.of("elder_grove_dryadia:item/helmet"), OptionalInt.empty(), "Helmet",
                        Optional.of(new CustomItemDescriptor.Equipment("head", Optional.of(asset))))));
        assertTrue(result.problems().isEmpty(), result.problems().toString());
        try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            assertTrue(zip.stream().anyMatch(e -> e.getName().startsWith("textures/twilight/equipment/")));
            for (ZipEntry entry : zip.stream().toList()) {
                assertTrue(entry.getName().length() < 80, entry.getName());
            }
        }
    }

    /** A pack whose only description of two items is a legacy model override: chainmail chestplate 7301 and flint 5. */
    private Path baseEquipmentPack(String name) throws Exception {
        Path source = root.resolve(name);
        write(source, "assets/minecraft/models/item/chainmail_chestplate.json", """
                {"parent":"minecraft:item/generated","textures":{"layer0":"minecraft:item/chainmail_chestplate"},
                 "overrides":[{"predicate":{"custom_model_data":7301},"model":"demo:item/chain_plate"}]}
                """);
        write(source, "assets/minecraft/models/item/flint.json", """
                {"parent":"minecraft:item/generated","textures":{"layer0":"minecraft:item/flint"},
                 "overrides":[{"predicate":{"custom_model_data":5},"model":"demo:item/spark"}]}
                """);
        for (String model : List.of("chain_plate", "spark")) {
            write(source, "assets/demo/models/item/" + model + ".json",
                    "{\"parent\":\"minecraft:item/generated\",\"textures\":{\"layer0\":\"demo:item/" + model + "\"}}");
            png(source.resolve("assets/demo/textures/item/" + model + ".png"), Color.ORANGE);
        }
        // The base item's own equipment asset, supplied by the pack so the test needs no vanilla assets.
        write(source, "assets/minecraft/equipment/chainmail.json",
                "{\"layers\":{\"humanoid\":[{\"texture\":\"minecraft:chainmail\"}]}}");
        png(source.resolve("assets/minecraft/textures/entity/equipment/humanoid/chainmail.png"), Color.RED);
        return source;
    }

    private static final Map<String, CustomItemDescriptor.Equipment> CHAINMAIL_BASE = Map.of(
            "minecraft:chainmail_chestplate",
            new CustomItemDescriptor.Equipment("chest", Optional.of("minecraft:chainmail")));

    private JsonObject mapping(ZipFile zip, String item) throws Exception {
        return read(zip, "twilight/geyser_item_mappings.json").getAsJsonObject("items")
                .getAsJsonArray(item).get(0).getAsJsonObject();
    }

    @Test
    void legacyPackArmourIsWornAsItsBaseItemFromTheFirstBuild() throws Exception {
        Path source = baseEquipmentPack("base-armour");
        BuildResult result = new BedrockPackCompiler(root.resolve("base-armour-data"), config())
                .withBaseEquipment(CHAINMAIL_BASE)
                .build(List.of(new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1)), List.of());
        assertTrue(result.problems().isEmpty(), result.problems().toString());
        try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            JsonObject plate = mapping(zip, "minecraft:chainmail_chestplate");
            assertEquals("chest", plate.getAsJsonObject("components").getAsJsonObject("minecraft:equippable")
                    .get("slot").getAsString());
            String safe = plate.get("bedrock_identifier").getAsString().substring("twilight:".length());
            assertNotNull(zip.getEntry("attachables/" + safe + ".worn.json"), "the worn attachable is built");
            // A flint override gets nothing from a map that has no flint entry.
            assertFalse(mapping(zip, "minecraft:flint").has("components"));
        }
    }

    @Test
    void legacyPackArmourWithoutBaseEquipmentStaysUnworn() throws Exception {
        Path source = baseEquipmentPack("base-armour-off");
        BuildResult result = new BedrockPackCompiler(root.resolve("base-armour-off-data"), config())
                .build(List.of(new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1)), List.of());
        assertTrue(result.problems().isEmpty(), result.problems().toString());
        try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            JsonObject plate = mapping(zip, "minecraft:chainmail_chestplate");
            assertFalse(plate.has("components"), "no equippable without the base map");
            String safe = plate.get("bedrock_identifier").getAsString().substring("twilight:".length());
            assertNull(zip.getEntry("attachables/" + safe + ".worn.json"));
        }
    }

    @Test
    void liveItemOfTheSameSelectorKeepsItsOwnEmptyEquipment() throws Exception {
        Path source = baseEquipmentPack("base-armour-live");
        // A provider item with the same base item and custom model data 7301 and no equipment: it decides, not the base.
        CustomItemDescriptor live = new CustomItemDescriptor("Oraxen", "minecraft:chainmail_chestplate", Optional.empty(),
                OptionalInt.of(7301), "Plate");
        BuildResult result = new BedrockPackCompiler(root.resolve("base-armour-live-data"), config())
                .withBaseEquipment(CHAINMAIL_BASE)
                .build(List.of(new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1)), List.of(live));
        assertTrue(result.problems().isEmpty(), result.problems().toString());
        try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            JsonObject plate = mapping(zip, "minecraft:chainmail_chestplate");
            assertFalse(plate.has("components"));
            String safe = plate.get("bedrock_identifier").getAsString().substring("twilight:".length());
            assertNull(zip.getEntry("attachables/" + safe + ".worn.json"));
        }
    }

    @Test
    void wornArmourGetsItsEquipmentAsset() throws Exception {
        Path source = root.resolve("armour");
        for (String piece : List.of("helmet", "leggings", "ghost")) {
            write(source, "assets/demo/items/topaz_" + piece + ".json",
                    "{\"model\":{\"type\":\"minecraft:model\",\"model\":\"demo:item/topaz_" + piece + "\"}}");
            write(source, "assets/demo/models/item/topaz_" + piece + ".json",
                    "{\"parent\":\"minecraft:item/generated\",\"textures\":{\"layer0\":\"demo:item/topaz_" + piece + "\"}}");
            png(source.resolve("assets/demo/textures/item/topaz_" + piece + ".png"), Color.ORANGE);
        }
        write(source, "assets/demo/equipment/topaz.json", """
                {"layers":{"humanoid":[{"texture":"demo:topaz"},
                  {"texture":"demo:topaz_overlay","dyeable":{"color_when_undyed":65280}},
                  {"texture":"demo:topaz_dye_only","dyeable":{}}],
                 "humanoid_leggings":[{"texture":"demo:topaz"}]}}
                """);
        png(source.resolve("assets/demo/textures/entity/equipment/humanoid/topaz.png"), Color.RED);
        png(source.resolve("assets/demo/textures/entity/equipment/humanoid/topaz_overlay.png"), new Color(255, 255, 255, 128));
        png(source.resolve("assets/demo/textures/entity/equipment/humanoid/topaz_dye_only.png"), Color.BLUE);
        png(source.resolve("assets/demo/textures/entity/equipment/humanoid_leggings/topaz.png"), Color.YELLOW);
        ContentSource pack = new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1);
        List<CustomItemDescriptor> live = List.of(
                new CustomItemDescriptor("test", "minecraft:chainmail_helmet", Optional.of("demo:topaz_helmet"), OptionalInt.empty(),
                        "Helmet", Optional.of(new CustomItemDescriptor.Equipment("head", Optional.of("demo:topaz")))),
                new CustomItemDescriptor("test", "minecraft:paper", Optional.of("demo:topaz_leggings"), OptionalInt.empty(),
                        "Leggings", Optional.of(new CustomItemDescriptor.Equipment("legs", Optional.of("demo:topaz")))),
                new CustomItemDescriptor("test", "minecraft:paper", Optional.of("demo:topaz_ghost"), OptionalInt.empty(),
                        "Ghost", Optional.of(new CustomItemDescriptor.Equipment("chest", Optional.of("demo:missing")))));
        BuildResult result = new BedrockPackCompiler(root.resolve("data"), config()).build(List.of(pack), live);
        assertTrue(result.problems().isEmpty(), result.problems().toString());
        String notices = JsonParser.parseString(Files.readString(result.outputDirectory().resolve("build-report.json")))
                .getAsJsonObject().get("notices").toString();
        assertTrue(notices.contains("demo:missing"), notices);
        JsonObject items = JsonParser.parseString(Files.readString(result.outputDirectory()
                .resolve("custom_mappings/geyser_item_mappings.json"))).getAsJsonObject().getAsJsonObject("items");
        JsonObject helmet = items.getAsJsonArray("minecraft:chainmail_helmet").get(0).getAsJsonObject();
        assertEquals("head", helmet.getAsJsonObject("components").getAsJsonObject("minecraft:equippable").get("slot").getAsString());
        String helmetId = helmet.get("bedrock_identifier").getAsString();
        String leggingsId = null;
        for (JsonElement mapping : items.getAsJsonArray("minecraft:paper")) {
            if (mapping.getAsJsonObject().get("model").getAsString().equals("demo:topaz_leggings")) {
                leggingsId = mapping.getAsJsonObject().get("bedrock_identifier").getAsString();
                assertEquals("legs", mapping.getAsJsonObject().getAsJsonObject("components")
                        .getAsJsonObject("minecraft:equippable").get("slot").getAsString(), "a provider may make paper wearable");
            }
        }
        assertNotNull(leggingsId);
        try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            JsonObject worn = read(zip, "attachables/" + helmetId.substring(helmetId.indexOf(':') + 1) + ".worn.json")
                    .getAsJsonObject("minecraft:attachable").getAsJsonObject("description");
            assertEquals(helmetId + ".worn", worn.get("identifier").getAsString());
            assertEquals("geometry.humanoid.armor.helmet", worn.getAsJsonObject("geometry").get("default").getAsString());
            assertTrue(worn.getAsJsonObject("item").get(helmetId).getAsString().contains("slot.armor.head"),
                    "only worn in its own slot; held, the item keeps its icon");
            String texture = worn.getAsJsonObject("textures").get("default").getAsString();
            BufferedImage image = ImageIO.read(zip.getInputStream(zip.getEntry(texture + ".png")));
            // Red base, the overlay tinted with its undyed green at half alpha; the dye-only layer is left out.
            Color drawn = new Color(image.getRGB(3, 3), true);
            assertTrue(Math.abs(drawn.getRed() - 127) <= 3 && Math.abs(drawn.getGreen() - 128) <= 3 && drawn.getBlue() == 0
                    && drawn.getAlpha() == 255, drawn.toString());
            JsonObject legs = read(zip, "attachables/" + leggingsId.substring(leggingsId.indexOf(':') + 1) + ".worn.json")
                    .getAsJsonObject("minecraft:attachable").getAsJsonObject("description");
            assertEquals("geometry.humanoid.armor.leggings", legs.getAsJsonObject("geometry").get("default").getAsString());
            BufferedImage leggings = ImageIO.read(zip.getInputStream(zip.getEntry(
                    legs.getAsJsonObject("textures").get("default").getAsString() + ".png")));
            assertEquals(Color.YELLOW.getRGB(), leggings.getRGB(0, 0), "leggings draw the humanoid_leggings layer");
            assertEquals(2, zip.stream().filter(entry -> entry.getName().endsWith(".worn.json")).count());
        }
    }

    @Test
    void convertsOffhandCosmeticsWithAuthoredPoseAndSeparateModernContext() throws Exception {
        Path source=root.resolve("offhand-cosmetics-source");
        write(source,"assets/demo/items/wings.json","""
                {"model":{"type":"minecraft:select","property":"minecraft:display_context","cases":[
                    {"when":"firstperson_lefthand","model":{"type":"minecraft:empty"}},
                    {"when":"thirdperson_lefthand","model":{"type":"minecraft:model","model":"demo:item/wings_back"}}],
                    "fallback":{"type":"minecraft:model","model":"demo:item/wings"}}}
                """);
        write(source,"assets/demo/models/item/wings.json",cube("demo:item/wings"));
        JsonObject back=JsonParser.parseString(cube("demo:item/back")).getAsJsonObject();
        back.add("display",JsonParser.parseString("""
                {"thirdperson_lefthand":{"rotation":[69.25,0,0],"translation":[-5.5,-10.75,11.25],"scale":[1.6,1.6,1.6]},
                 "firstperson_lefthand":{"scale":[0,0,0]}}
                """));
        write(source,"assets/demo/models/item/wings_back.json",back.toString());
        png(source.resolve("assets/demo/textures/item/wings.png"),Color.BLUE);
        Path texture=source.resolve("assets/demo/textures/item/back.png");
        BufferedImage strip=new BufferedImage(16,32,BufferedImage.TYPE_INT_ARGB);
        for(int y=0;y<32;y++)for(int x=0;x<16;x++)strip.setRGB(x,y,y<16?Color.RED.getRGB():Color.GREEN.getRGB());
        ImageIO.write(strip,"PNG",texture.toFile());
        write(source,"assets/demo/textures/item/back.png.mcmeta","{\"animation\":{\"frametime\":3}}");
        var result=new BedrockPackCompiler(root.resolve("offhand-cosmetics-data"),config())
                .withExperimentalFeatures(Set.of(ExperimentalFeature.OFFHAND_COSMETICS, ExperimentalFeature.ITEM_DISPLAY_CONTEXTS)).build(
                List.of(new ContentSource("test",ContentSource.Kind.RESOURCE_PACK,source,1)),
                List.of(new CustomItemDescriptor("test","minecraft:paper",Optional.of("demo:wings"),OptionalInt.empty(),"Wings")));
        assertEquals(1,result.converted(),result.problems().toString());
        try(ZipFile zip=new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            JsonObject mapping=read(zip,"twilight/geyser_item_mappings.json").getAsJsonObject("items")
                    .getAsJsonArray("minecraft:paper").get(0).getAsJsonObject();
            assertTrue(mapping.getAsJsonObject("bedrock_options").get("allow_offhand").getAsBoolean());
            String safe=mapping.get("bedrock_identifier").getAsString().substring("twilight:".length());
            JsonObject d=read(zip,"attachables/"+safe+".json").getAsJsonObject("minecraft:attachable").getAsJsonObject("description");
            assertTrue(d.getAsJsonObject("geometry").has("offhand_third"));
            assertFalse(d.getAsJsonObject("geometry").has("offhand_first"));
            assertTrue(d.getAsJsonArray("render_controllers").toString().contains("context.is_first_person == 1.0"));
            assertTrue(d.getAsJsonArray("render_controllers").toString().contains("context.is_first_person == 0.0"));
            var controller=read(zip,"render_controllers/"+safe+"_ot.json").getAsJsonObject("render_controllers")
                    .getAsJsonObject("controller.render.twilight."+safe+"_ot");
            assertTrue(controller.getAsJsonArray("textures").get(0).getAsString().contains("Array.offhand_frames"));
            var anim=read(zip,"animations/"+safe+"_ot.animation.json").getAsJsonObject("animations")
                    .getAsJsonObject("animation.twilight."+safe+"_ot.third_person_left").getAsJsonObject("bones").getAsJsonObject("bone");
            assertEquals(1.6,anim.getAsJsonArray("scale").get(0).getAsDouble(),1e-9);
        }
    }

    @Test
    void animatesWornEquipmentLayersAndExtrudesAnimatedSword() throws Exception {
        Path source=root.resolve("animated-equipment-source");
        write(source,"assets/demo/items/helmet.json","{\"model\":{\"type\":\"minecraft:model\",\"model\":\"demo:item/helmet\"}}");
        write(source,"assets/demo/models/item/helmet.json","{\"parent\":\"minecraft:item/generated\",\"textures\":{\"layer0\":\"demo:item/helmet\"}}");
        png(source.resolve("assets/demo/textures/item/helmet.png"),Color.ORANGE);
        write(source,"assets/demo/items/sword.json","{\"model\":{\"type\":\"minecraft:model\",\"model\":\"demo:item/sword\"}}");
        write(source,"assets/demo/models/item/sword.json","{\"parent\":\"minecraft:item/handheld\",\"textures\":{\"layer0\":\"demo:item/sword\"}}");
        Path sword=source.resolve("assets/demo/textures/item/sword.png");
        BufferedImage swordStrip=new BufferedImage(16,32,BufferedImage.TYPE_INT_ARGB);
        swordStrip.setRGB(2,3,Color.RED.getRGB());swordStrip.setRGB(9,27,Color.BLUE.getRGB());
        ImageIO.write(swordStrip,"PNG",sword.toFile());
        write(source,"assets/demo/textures/item/sword.png.mcmeta","{\"animation\":{\"frametime\":2}}");
        write(source,"assets/demo/equipment/test.json","{\"layers\":{\"humanoid\":[{\"texture\":\"demo:base\"},{\"texture\":\"demo:overlay\"}]}}");
        Path equipment=source.resolve("assets/demo/textures/entity/equipment/humanoid");
        Files.createDirectories(equipment);
        BufferedImage base=new BufferedImage(16,8,BufferedImage.TYPE_INT_ARGB);
        for(int y=0;y<8;y++)for(int x=0;x<16;x++)base.setRGB(x,y,Color.GREEN.getRGB());
        ImageIO.write(base,"PNG",equipment.resolve("base.png").toFile());
        BufferedImage overlay=new BufferedImage(16,16,BufferedImage.TYPE_INT_ARGB);
        overlay.setRGB(1,1,Color.RED.getRGB());overlay.setRGB(1,9,Color.BLUE.getRGB());
        ImageIO.write(overlay,"PNG",equipment.resolve("overlay.png").toFile());
        write(source,"assets/demo/textures/entity/equipment/humanoid/overlay.png.mcmeta","{\"animation\":{\"width\":16,\"height\":8,\"frametime\":2}}");
        var result=new BedrockPackCompiler(root.resolve("animated-equipment-data"),config())
                .withExperimentalFeatures(Set.of(ExperimentalFeature.ANIMATED_EQUIPMENT, ExperimentalFeature.HELD_WEAPONS)).build(
                List.of(new ContentSource("test",ContentSource.Kind.RESOURCE_PACK,source,1)),
                List.of(new CustomItemDescriptor("test","minecraft:iron_helmet",Optional.of("demo:helmet"),OptionalInt.empty(),"Helmet",
                                Optional.of(new CustomItemDescriptor.Equipment("head",Optional.of("demo:test")))),
                        new CustomItemDescriptor("test","minecraft:netherite_sword",Optional.of("demo:sword"),OptionalInt.empty(),"Sword")));
        assertTrue(result.problems().isEmpty(),result.problems().toString());
        assertTrue(result.threeDimensional()>=1);
        try(ZipFile zip=new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            var path=zip.stream().map(ZipEntry::getName).filter(n->n.endsWith(".worn.json")).findFirst().orElseThrow();
            var desc=read(zip,path).getAsJsonObject("minecraft:attachable").getAsJsonObject("description");
            assertTrue(desc.getAsJsonArray("render_controllers").toString().contains("_equipment"));
            java.util.Set<Integer> colors=new java.util.HashSet<>();
            for(var entry:desc.getAsJsonObject("textures").entrySet()) if(entry.getKey().startsWith("tw_")) {
                var texture=zip.getEntry(entry.getValue().getAsString()+".png");
                assertNotNull(texture);
                try(var input=zip.getInputStream(texture)) {
                    BufferedImage image=ImageIO.read(input);
                    assertEquals(Color.GREEN.getRGB(),image.getRGB(0,0),"transparent overlay must retain the base");
                    colors.add(image.getRGB(1,1));
                }
            }
            assertEquals(java.util.Set.of(Color.RED.getRGB(),Color.BLUE.getRGB()),colors);
        }
    }

    private BuildResult buildWings(String name, boolean override, String[][] elytras) throws Exception {
        return buildWings(name, override, false, elytras);
    }

    private BuildResult buildWings(String name, boolean override, boolean perPlayer, String[][] elytras) throws Exception {
        Path source = root.resolve(name);
        List<CustomItemDescriptor> live = new ArrayList<>();
        for (String[] elytra : elytras) {
            String id = elytra[0], wings = elytra[1], base = elytra[2];
            write(source, "assets/demo/items/" + id + ".json",
                    "{\"model\":{\"type\":\"minecraft:model\",\"model\":\"demo:item/" + id + "\"}}");
            write(source, "assets/demo/models/item/" + id + ".json",
                    "{\"parent\":\"minecraft:item/generated\",\"textures\":{\"layer0\":\"demo:item/" + id + "\"}}");
            png(source.resolve("assets/demo/textures/item/" + id + ".png"), Color.ORANGE);
            write(source, "assets/demo/equipment/" + wings + ".json",
                    "{\"layers\":{\"wings\":[{\"texture\":\"demo:" + wings + "\",\"use_player_texture\":false}]}}");
            png(source.resolve("assets/demo/textures/entity/equipment/wings/" + wings + ".png"),
                    wings.equals("flame") ? Color.RED : Color.BLUE);
            live.add(new CustomItemDescriptor("test", base, Optional.of("demo:" + id), OptionalInt.empty(), id,
                    Optional.of(new CustomItemDescriptor.Equipment("chest", Optional.of("demo:" + wings)))));
        }
        ContentSource pack = new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1);
        return new BedrockPackCompiler(root.resolve("data-" + name), config()).withElytraOverride(override).withElytraPerPlayer(perPlayer)
                .build(List.of(pack), live);
    }

    /**
     * With {@code elytra-per-player} the vanilla elytra's attachable picks one of several wings textures from the
     * wearer's {@code twilight:elytra} property (0 is vanilla), so different custom elytras and a player's own
     * view work; the pack lists the Bedrock items of each wings texture for the runtime.
     */
    @Test
    void perPlayerElytraSelectsWingsByWearerProperty() throws Exception {
        BuildResult result = buildWings("elytra-per-player", false, true, new String[][]{
                {"flame_elytra", "flame", "minecraft:elytra"}, {"ice_elytra", "ice", "minecraft:elytra"},
                {"flame_elytra_2", "flame", "minecraft:elytra"}});
        assertTrue(result.problems().isEmpty(), result.problems().toString());
        try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            JsonObject vanilla = read(zip, "attachables/twilight_vanilla_elytra.json")
                    .getAsJsonObject("minecraft:attachable").getAsJsonObject("description");
            assertEquals("minecraft:elytra", vanilla.get("identifier").getAsString());
            JsonObject textures = vanilla.getAsJsonObject("textures");
            assertEquals("textures/models/armor/elytra", textures.get("default").getAsString(), "vanilla wings stay index 0");
            assertTrue(textures.has("wings1") && textures.has("wings2") && !textures.has("wings3"), textures.toString());
            assertFalse(textures.get("wings1").equals(textures.get("wings2")));
            assertEquals("[\"controller.render.twilight_elytra\"]", vanilla.getAsJsonArray("render_controllers").toString());
            JsonObject controller = read(zip, "render_controllers/twilight_elytra.render_controllers.json")
                    .getAsJsonObject("render_controllers").getAsJsonObject("controller.render.twilight_elytra");
            assertEquals("[\"Texture.default\",\"Texture.wings1\",\"Texture.wings2\"]",
                    controller.getAsJsonObject("arrays").getAsJsonObject("textures").getAsJsonArray("Array.wings").toString());
            assertEquals("Array.wings[query.property('twilight:elytra')]", controller.getAsJsonArray("textures").get(0).getAsString());
            String listing = new String(zip.getInputStream(zip.getEntry(com.siberanka.twilight.geyser.ElytraWings.PATH)).readAllBytes(),
                    StandardCharsets.UTF_8);
            var wings = com.siberanka.twilight.geyser.ElytraWings.parse(listing);
            JsonObject items = JsonParser.parseString(Files.readString(result.outputDirectory()
                    .resolve("custom_mappings/geyser_item_mappings.json"))).getAsJsonObject().getAsJsonObject("items");
            java.util.Map<String, Integer> byModel = new java.util.TreeMap<>();
            for (JsonElement mapping : items.getAsJsonArray("minecraft:elytra")) {
                byModel.put(mapping.getAsJsonObject().get("model").getAsString(),
                        wings.indexOf(mapping.getAsJsonObject().get("bedrock_identifier").getAsString()));
            }
            assertEquals(java.util.Set.of(1, 2), new java.util.TreeSet<>(byModel.values()), byModel.toString());
            assertEquals(byModel.get("demo:flame_elytra"), byModel.get("demo:flame_elytra_2"), "same wings, same index");
            assertEquals(0, wings.indexOf("minecraft:elytra"), "vanilla elytras keep index 0");
        }
        assertTrue(notices(result).contains("twilight:elytra"), notices(result));
        BuildResult off = buildWings("elytra-per-player-off", false, false, new String[][]{{"flame_elytra", "flame", "minecraft:elytra"}});
        try (ZipFile zip = new ZipFile(off.outputDirectory().resolve("pack.zip").toFile())) {
            assertNull(zip.getEntry(com.siberanka.twilight.geyser.ElytraWings.PATH));
            assertNull(zip.getEntry("attachables/twilight_vanilla_elytra.json"));
        }
    }

    private static String notices(BuildResult result) throws Exception {
        return JsonParser.parseString(Files.readString(result.outputDirectory().resolve("build-report.json")))
                .getAsJsonObject().get("notices").toString();
    }

    /**
     * Geyser sends any glider in the chest slot to Bedrock as minecraft:elytra, so the custom item's own worn
     * attachable never applies; the wings are drawn by an attachable for the vanilla identifier.
     */
    @Test
    void customElytraRedrawsBedrocksVanillaElytra() throws Exception {
        BuildResult result = buildWings("elytra-one", true, new String[][]{
                {"flame_elytra", "flame", "minecraft:elytra"}, {"flame_elytra_broken", "flame", "minecraft:elytra"}});
        assertTrue(result.problems().isEmpty(), result.problems().toString());
        try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            JsonObject vanilla = read(zip, "attachables/twilight_vanilla_elytra.json")
                    .getAsJsonObject("minecraft:attachable").getAsJsonObject("description");
            assertEquals("minecraft:elytra", vanilla.get("identifier").getAsString());
            assertFalse(vanilla.has("item"), "the vanilla identifier needs no item condition");
            assertEquals("geometry.elytra", vanilla.getAsJsonObject("geometry").get("default").getAsString());
            assertEquals("elytra", vanilla.getAsJsonObject("materials").get("default").getAsString());
            assertEquals("variable.chest_layer_visible = 0.0;", vanilla.getAsJsonObject("scripts").get("parent_setup").getAsString());
            assertEquals("controller.animation.elytra.default", vanilla.getAsJsonObject("animations").get("default_controller").getAsString());
            String texture = vanilla.getAsJsonObject("textures").get("default").getAsString();
            assertTrue(texture.startsWith("textures/twilight/equipment/"), texture);
            BufferedImage image = ImageIO.read(zip.getInputStream(zip.getEntry(texture + ".png")));
            assertEquals(Color.RED.getRGB(), image.getRGB(0, 0), "the flame wings, not the vanilla texture");
            // Both items keep their own worn attachable (the same wings, one texture file).
            assertEquals(2, zip.stream().filter(entry -> entry.getName().endsWith(".worn.json")).count());
            assertEquals(1, zip.stream().filter(entry -> entry.getName().startsWith("textures/twilight/equipment/")).count());
        }
    }

    /** One vanilla elytra draws one look: elytras with different wings stay vanilla, and the build says so. */
    @Test
    void differentElytraWingsLeaveBedrocksElytraVanilla() throws Exception {
        BuildResult result = buildWings("elytra-two", true, new String[][]{
                {"flame_elytra", "flame", "minecraft:elytra"}, {"frost_elytra", "frost", "minecraft:elytra"}});
        try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            assertNull(zip.getEntry("attachables/twilight_vanilla_elytra.json"));
            assertEquals(2, zip.stream().filter(entry -> entry.getName().endsWith(".worn.json")).count());
        }
        assertTrue(notices(result).contains("2 different wings"), notices(result));
    }

    /** Wings on an item that is no glider are not sent as the vanilla elytra; the setting turns the override off. */
    @Test
    void wingsOfNonGlidersAndDisabledOverrideKeepVanillaElytra() throws Exception {
        BuildResult cosmetic = buildWings("elytra-cosmetic", true, new String[][]{{"cape_wings", "flame", "minecraft:paper"}});
        BuildResult off = buildWings("elytra-off", false, new String[][]{{"flame_elytra", "flame", "minecraft:elytra"}});
        for (BuildResult result : List.of(cosmetic, off)) {
            try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
                assertNull(zip.getEntry("attachables/twilight_vanilla_elytra.json"));
                assertEquals(1, zip.stream().filter(entry -> entry.getName().endsWith(".worn.json")).count());
            }
        }
    }

    /** Folded wings, spread in flight and the sneak, sleep and swim poses come from the vanilla elytra animations. */
    @Test
    void wornElytraAttachableKeepsTheFlightAnimations() throws Exception {
        BuildResult result = buildWings("elytra-flight", false, new String[][]{{"flame_elytra", "flame", "minecraft:elytra"}});
        try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            JsonObject worn = read(zip, zip.stream().map(ZipEntry::getName).filter(name -> name.endsWith(".worn.json")).findFirst().orElseThrow())
                    .getAsJsonObject("minecraft:attachable").getAsJsonObject("description");
            JsonObject animations = worn.getAsJsonObject("animations");
            assertEquals("animation.elytra.gliding", animations.get("gliding").getAsString());
            assertEquals("animation.elytra.default", animations.get("default").getAsString());
            assertEquals("controller.animation.elytra.default", animations.get("default_controller").getAsString());
            assertEquals("default_controller", worn.getAsJsonObject("scripts").getAsJsonArray("animate").get(0).getAsString());
            assertNull(zip.getEntry("attachables/twilight_vanilla_elytra.json"), "the override is opt-in");
        }
    }

    /** ItemsAdder's armour is dyed leather a Java shader draws by colour; Bedrock gets the colour's own layers. */
    @Test
    void itemsAdderArmourIsFoundByItsLeatherColour() throws Exception {
        Path pack = root.resolve("ia-pack"), contents = root.resolve("ia-contents");
        write(pack, "assets/minecraft/models/item/leather_helmet.json", """
                {"parent":"minecraft:item/generated","textures":{"layer0":"minecraft:item/leather_helmet"},"overrides":[
                  {"predicate":{"custom_model_data":33001},"model":"frost:item/helmet"},
                  {"predicate":{"custom_model_data":33002},"model":"frost:item/plain"}]}
                """);
        write(pack, "assets/frost/models/item/helmet.json", "{\"parent\":\"minecraft:item/generated\",\"textures\":{\"layer0\":\"frost:item/helmet\"}}");
        write(pack, "assets/frost/models/item/plain.json", "{\"parent\":\"minecraft:item/generated\",\"textures\":{\"layer0\":\"frost:item/helmet\"}}");
        png(pack.resolve("assets/frost/textures/item/helmet.png"), Color.CYAN);
        png(pack.resolve("assets/minecraft/textures/item/leather_helmet.png"), Color.GRAY);
        write(pack, "assets/minecraft/equipment/leather.json", """
                {"layers":{"humanoid":[{"texture":"minecraft:leather","dyeable":{"color_when_undyed":10511680}}]}}
                """);
        // The shader sheet ItemsAdder puts in place of the leather layer: no armour layout.
        Files.createDirectories(pack.resolve("assets/minecraft/textures/entity/equipment/humanoid"));
        ImageIO.write(new BufferedImage(2048, 64, BufferedImage.TYPE_INT_ARGB), "PNG",
                pack.resolve("assets/minecraft/textures/entity/equipment/humanoid/leather.png").toFile());
        png(pack.resolve("assets/frost/textures/armor/frost_layer_1.png"), Color.BLUE);
        png(pack.resolve("assets/frost/textures/armor/frost_layer_2.png"), Color.GREEN);
        write(contents, "frost/configs/armor.yml", """
                info:
                  namespace: frost
                armors_rendering:
                  frostarmor:
                    color: '#1cb9e9'
                    layer_1: armor/frost_layer_1
                    layer_2: armor/frost_layer_2
                    use_color: false
                """);
        // Tags never construct objects: a file trying it is ignored, as ItemsAdder ignores a file it cannot read.
        write(contents, "evil/configs/armor.yml", """
                armors_rendering:
                  evil: !!javax.script.ScriptEngineManager [!!java.net.URLClassLoader [[!!java.net.URL ["http://127.0.0.1/"]]]]
                """);
        List<CustomItemDescriptor> live = List.of(
                new CustomItemDescriptor("ItemsAdder", "minecraft:leather_helmet", Optional.empty(), OptionalInt.of(33001), "Frost",
                        Optional.of(new CustomItemDescriptor.Equipment("head", Optional.of("minecraft:leather"), OptionalInt.of(0x1cb9e9)))),
                new CustomItemDescriptor("ItemsAdder", "minecraft:leather_helmet", Optional.empty(), OptionalInt.of(33002), "Plain",
                        Optional.of(new CustomItemDescriptor.Equipment("head", Optional.of("minecraft:leather"), OptionalInt.of(0x123456)))));
        BuildResult result = new BedrockPackCompiler(root.resolve("data"), config()).build(List.of(
                new ContentSource("itemsadder", ContentSource.Kind.RESOURCE_PACK, pack, 1),
                new ContentSource("itemsadder", ContentSource.Kind.PROVIDER_DATA, contents, 2)), live);
        JsonObject items = JsonParser.parseString(Files.readString(result.outputDirectory()
                .resolve("custom_mappings/geyser_item_mappings.json"))).getAsJsonObject().getAsJsonObject("items");
        Map<Integer, String> identifiers = new LinkedHashMap<>();
        for (JsonElement mapping : items.getAsJsonArray("minecraft:leather_helmet")) {
            identifiers.put(mapping.getAsJsonObject().get("custom_model_data").getAsInt(),
                    mapping.getAsJsonObject().get("bedrock_identifier").getAsString());
        }
        try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            for (var entry : identifiers.entrySet()) {
                String id = entry.getValue(), name = "attachables/" + id.substring(id.indexOf(':') + 1) + ".worn.json";
                if (entry.getKey() != 33001) {
                    // Without the vanilla client there is no leather layer to fall back to: never the shader sheet.
                    assertNull(zip.getEntry(name));
                    continue;
                }
                JsonObject worn = read(zip, name).getAsJsonObject("minecraft:attachable").getAsJsonObject("description");
                BufferedImage image = ImageIO.read(zip.getInputStream(zip.getEntry(
                        worn.getAsJsonObject("textures").get("default").getAsString() + ".png")));
                assertEquals(Color.BLUE.getRGB(), image.getRGB(0, 0), "the colour's own armour");
            }
        }
    }

    private static String cube(String texture) {
        return """
                {"textures":{"all":"%s"},"display":{"firstperson_righthand":{"rotation":[0,45,0]}},
                 "elements":[{"from":[2,1,3],"to":[14,15,13],"faces":{
                   "north":{"texture":"#all","uv":[0,0,16,16]},"south":{"texture":"#all"},
                   "east":{"texture":"#all"},"west":{"texture":"#all"},
                   "up":{"texture":"#all"},"down":{"texture":"#all"}}}]}
                """.formatted(texture);
    }

    private static void seedClientCache(Path data, Map<String, byte[]> entries) throws Exception {
        Path cache = data.resolve("cache/vanilla/26.2");
        Files.createDirectories(cache);
        Path client = cache.resolve("client.jar");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(client))) {
            for (Map.Entry<String, byte[]> entry : entries.entrySet()) {
                zip.putNextEntry(new ZipEntry(entry.getKey()));
                zip.write(entry.getValue());
                zip.closeEntry();
            }
        }
        Files.writeString(cache.resolve("client.sha1"), HexFormat.of().formatHex(
                MessageDigest.getInstance("SHA-1").digest(Files.readAllBytes(client))));
    }

    private static void write(Path root, String relative, String text) throws Exception {
        Path path = root.resolve(relative);
        Files.createDirectories(path.getParent());
        Files.writeString(path, text, StandardCharsets.UTF_8);
    }

    private static void png(Path path, Color color) throws Exception {
        Files.createDirectories(path.getParent());
        BufferedImage image = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) image.setRGB(x, y, color.getRGB());
        ImageIO.write(image, "PNG", path.toFile());
    }

    private static byte[] pngBytes(Color color) throws Exception {
        BufferedImage image = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 16; y++) for (int x = 0; x < 16; x++) image.setRGB(x, y, color.getRGB());
        ByteArrayOutputStream output = new ByteArrayOutputStream();
        ImageIO.write(image, "PNG", output);
        return output.toByteArray();
    }

    private static void ogg(Path path, int marker) throws Exception {
        Files.createDirectories(path.getParent());
        Files.write(path, new byte[]{'O', 'g', 'g', 'S', 0, 2, 0, (byte) marker});
    }

    private static JsonObject read(ZipFile zip, String name) throws Exception {
        try (var reader = new InputStreamReader(zip.getInputStream(zip.getEntry(name)), StandardCharsets.UTF_8)) {
            return JsonParser.parseReader(reader).getAsJsonObject();
        }
    }

    private static double[] rotateAxis(double[] point, int axis, double degrees) {
        double[] result = point.clone();
        int first = (axis + 1) % 3, second = (axis + 2) % 3;
        double cosine = Math.cos(Math.toRadians(degrees)), sine = Math.sin(Math.toRadians(degrees));
        result[first] = cosine * point[first] - sine * point[second];
        result[second] = sine * point[first] + cosine * point[second];
        return result;
    }

    private JsonObject compilePoseAnimations(String name, String display) throws Exception {
        return compilePoseAnimations(name, display, false);
    }

    private JsonObject compilePoseAnimations(String name, String display, boolean offhand) throws Exception {
        Path source = root.resolve(name + "-source");
        JsonObject model = JsonParser.parseString(cube("demo:item/pose")).getAsJsonObject();
        model.add("display", JsonParser.parseString(display));
        write(source, "assets/demo/models/item/pose.json", model.toString());
        png(source.resolve("assets/demo/textures/item/pose.png"), Color.ORANGE);
        BuildResult result = new BedrockPackCompiler(root.resolve(name + "-data"), config())
                .withExperimentalFeatures(offhand ? Set.of(ExperimentalFeature.OFFHAND_COSMETICS) : Set.of()).build(
                List.of(new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1)),
                List.of(new CustomItemDescriptor("test", "minecraft:paper", Optional.of("demo:item/pose"),
                        OptionalInt.empty(), "Pose test")));
        assertEquals(1, result.converted());
        try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            String safe = read(zip, "twilight/geyser_item_mappings.json").getAsJsonObject("items")
                    .getAsJsonArray("minecraft:paper").get(0).getAsJsonObject()
                    .get("bedrock_identifier").getAsString().substring("twilight:".length());
            String path = "animations/" + safe + ".animation.json";
            return read(zip, path).getAsJsonObject("animations");
        }
    }

    /** Compiles one single-model 3D item on the given vanilla item and returns its animations and attachable. */
    private JsonObject[] compileHeld(String name, String base) throws Exception {
        return compileHeld(name, base, false);
    }

    private JsonObject[] compileHeld(String name, String base, boolean heldWeapons) throws Exception {
        Path source = root.resolve(name + "-source");
        JsonObject model = JsonParser.parseString(cube("demo:item/held")).getAsJsonObject();
        model.add("display", JsonParser.parseString("{\"firstperson_righthand\":{\"rotation\":[0,-90,25],\"translation\":[1,2,3]}}"));
        write(source, "assets/demo/models/item/held.json", model.toString());
        png(source.resolve("assets/demo/textures/item/held.png"), Color.ORANGE);
        BuildResult result = new BedrockPackCompiler(root.resolve(name + "-data"), config())
                .withExperimentalFeatures(heldWeapons ? Set.of(ExperimentalFeature.HELD_WEAPONS) : Set.of()).build(
                List.of(new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1)),
                List.of(new CustomItemDescriptor("test", base, Optional.of("demo:item/held"),
                        OptionalInt.empty(), "Held test")));
        assertEquals(1, result.converted());
        try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            String safe = read(zip, "twilight/geyser_item_mappings.json").getAsJsonObject("items")
                    .getAsJsonArray(base).get(0).getAsJsonObject()
                    .get("bedrock_identifier").getAsString().substring("twilight:".length());
            String animations = "animations/" + safe + ".animation.json";
            String attachable = "attachables/" + safe + ".json";
            return new JsonObject[]{read(zip, animations).getAsJsonObject("animations"),
                    read(zip, attachable).getAsJsonObject("minecraft:attachable").getAsJsonObject("description")};
        }
    }

    private static boolean animates(JsonObject description, String name) {
        for (JsonElement entry : description.getAsJsonObject("scripts").getAsJsonArray("animate")) {
            if (entry.isJsonObject() && entry.getAsJsonObject().has(name)) return true;
        }
        return false;
    }

    /**
     * Java's hand renderer moves a drawn bow or crossbow to the middle of the view; the attachable plays that pose
     * only for those two items, only in first person main hand and while the item is in use.
     */
    @Test
    void drawnBowsAndCrossbowsGetTheirFirstPersonPullPose() throws Exception {
        for (String base : List.of("minecraft:bow", "minecraft:crossbow")) {
            JsonObject[] held = compileHeld("draw-" + base.substring(10), base);
            assertTrue(held[0].keySet().stream().anyMatch(key -> key.endsWith(".first_person_pull")), base);
            assertTrue(animates(held[1], "first_person_pull"), base);
            assertTrue(held[1].getAsJsonObject("animations").has("first_person_pull"), base);
            String pull = held[1].getAsJsonObject("scripts").getAsJsonArray("animate").toString();
            assertTrue(pull.contains(BedrockPackCompiler.DRAW_CONDITION), "pull starts with the use duration, first person, main hand");
            assertTrue(pull.contains("context.item_slot == 'main_hand' && !(" + BedrockPackCompiler.USING + ")"),
                    "the held pose stops while the item is drawn");
            // The pose differs from the held one: the use transform moves it.
            assertNotEquals(poseBone(held[0], "first_person_right").toString(), poseBone(held[0], "first_person_pull").toString());
        }
        for (String base : List.of("minecraft:iron_sword", "minecraft:paper", "minecraft:fishing_rod", "minecraft:trident")) {
            JsonObject[] other = compileHeld("nodraw-" + base.substring(10), base);
            assertTrue(other[0].keySet().stream().noneMatch(key -> key.endsWith(".first_person_pull")), base);
            assertFalse(animates(other[1], "first_person_pull"), base);
            assertFalse(other[1].toString().contains("item_remaining_use_duration"), base);
        }
        assertEquals("bow", BedrockPackCompiler.drawKind("minecraft:bow"));
        assertEquals("crossbow", BedrockPackCompiler.drawKind("minecraft:crossbow"));
        assertNull(BedrockPackCompiler.drawKind("minecraft:shield"));
    }

    @Test
    void chargedCrossbowEndsPullPoseWithHeldWeapons() throws Exception {
        for (String draw : List.of("bow", "crossbow")) {
            JsonObject[] held = compileHeld("charged-" + draw, "minecraft:" + draw, true);
            String pull = held[1].getAsJsonObject("scripts").getAsJsonArray("animate").toString();
            assertEquals(draw.equals("crossbow"), pull.contains(" && !q.item_is_charged"), draw);
        }
    }

    /** With no display transform the draw pose is Java's use transform alone: translation in pixels, turns composed. */
    @Test
    void theDrawPoseComposesJavasUseTransformWithTheDisplayTransform() {
        JsonObject plain = JsonParser.parseString("{\"translation\":[0,0,0],\"rotation\":[0,0,0],\"scale\":[1,1,1]}").getAsJsonObject();
        JsonObject bow = BedrockPackCompiler.drawn(plain, false);
        assertVector(bow.getAsJsonArray("translation"), -0.2785682 * 16, 0.18344387 * 16, 0.15731531 * 16);
        JsonObject crossbow = BedrockPackCompiler.drawn(plain, true);
        assertVector(crossbow.getAsJsonArray("translation"), -0.4785682 * 16, -0.094387 * 16, 0.05731531 * 16);
        // Turning the item by its own display rotation, then the use turn on top: the display rotation is the
        // inner one, so a pure y display turn of +45 cancels the use transform's final -45 about y.
        JsonObject turned = JsonParser.parseString("{\"translation\":[0,0,0],\"rotation\":[0,45,0],\"scale\":[1,1,1]}").getAsJsonObject();
        JsonObject composed = BedrockPackCompiler.drawn(turned, false);
        double[] angles = {composed.getAsJsonArray("rotation").get(0).getAsDouble(),
                composed.getAsJsonArray("rotation").get(1).getAsDouble(), composed.getAsJsonArray("rotation").get(2).getAsDouble()};
        // x, y, z as Java composes them: Rx(-13.935) Ry(35.3) Rz(-9.785) Ry(-45) Ry(45) = Rx Ry Rz
        assertArrayEquals(new double[]{-13.935, 35.3, -9.785}, angles, 1.0e-6);
        assertVector(composed.getAsJsonArray("scale"), 1, 1, 1);
    }

    private static JsonObject poseBone(JsonObject animations, String context) {
        return animations.entrySet().stream().filter(e -> e.getKey().endsWith("." + context))
                .findFirst().orElseThrow().getValue().getAsJsonObject()
                .getAsJsonObject("bones").getAsJsonObject("bone");
    }

    private static void assertVector(JsonArray actual, double x, double y, double z) {
        assertEquals(x, actual.get(0).getAsDouble(), 1.0e-9);
        assertEquals(y, actual.get(1).getAsDouble(), 1.0e-9);
        assertEquals(z, actual.get(2).getAsDouble(), 1.0e-9);
    }

    @Test
    void preservesElementRotationsAndFaceUvInTheReflectedModelFrame() throws Exception {
        Path source = root.resolve("element-rotation-source");
        JsonObject model = JsonParser.parseString(cube("demo:item/rotated")).getAsJsonObject();
        JsonArray elements = new JsonArray();
        for (String axis : List.of("x", "y", "z")) {
            elements.add(JsonParser.parseString("""
                    {"from":[2,3,4],"to":[10,12,14],
                     "rotation":{"origin":[7,6,5],"axis":"%s","angle":45},
                     "faces":{"north":{"texture":"#all","rotation":90}}}
                    """.formatted(axis)));
        }
        elements.add(JsonParser.parseString("""
                {"from":[2,3,4],"to":[10,12,14],
                 "rotation":{"origin":[7,6,5],"x":-90,"y":45,"z":-90},
                 "faces":{"north":{"texture":"#all","rotation":90}}}
                """));
        model.add("elements", elements);
        write(source, "assets/demo/models/item/rotated.json", model.toString());
        png(source.resolve("assets/demo/textures/item/rotated.png"), Color.ORANGE);
        BuildResult result = new BedrockPackCompiler(root.resolve("element-rotation-data"), config()).build(
                List.of(new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1)),
                List.of(new CustomItemDescriptor("test", "minecraft:paper", Optional.of("demo:item/rotated"),
                        OptionalInt.empty(), "Rotated cube")));
        try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            String path = zip.stream().map(ZipEntry::getName).filter(n -> n.startsWith("models/entity/geometry.")).findFirst().orElseThrow();
            JsonArray cubes = read(zip, path).getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject()
                    .getAsJsonArray("bones").get(0).getAsJsonObject().getAsJsonArray("cubes");
            for (int axis = 0; axis < 3; axis++) {
                JsonObject cube = cubes.get(axis).getAsJsonObject();
                assertVector(cube.getAsJsonArray("pivot"), -1, 6, 3);
                // Java corner relative to its authored pivot, then independent
                // Bedrock X/Y angle signs and the model's X/Z reflection.
                double[] corner = {-5, -3, -1};
                double[] actual = {-corner[0], corner[1], -corner[2]};
                JsonArray rotation = cube.getAsJsonArray("rotation");
                actual = rotateAxis(actual, 0, -rotation.get(0).getAsDouble());
                actual = rotateAxis(actual, 1, -rotation.get(1).getAsDouble());
                actual = rotateAxis(actual, 2, rotation.get(2).getAsDouble());
                actual = new double[]{-actual[0], actual[1], -actual[2]};
                assertArrayEquals(rotateAxis(corner, axis, 45), actual, 1.0e-9);
                JsonObject uv = cube.getAsJsonObject("uv").getAsJsonObject("south");
                assertEquals(90, uv.get("uv_rotation").getAsInt());
                assertEquals(6, uv.getAsJsonArray("uv").get(0).getAsInt());
                assertEquals(4, uv.getAsJsonArray("uv").get(1).getAsInt());
                assertEquals(8, uv.getAsJsonArray("uv_size").get(0).getAsInt());
                assertEquals(9, uv.getAsJsonArray("uv_size").get(1).getAsInt());
            }
            JsonArray modern = cubes.get(3).getAsJsonObject().getAsJsonArray("rotation");
            double[] corner = {-5,-3,-1};
            double[] expected = rotateAxis(rotateAxis(rotateAxis(corner,2,-90),1,45),0,-90);
            double[] actual = {-corner[0],corner[1],-corner[2]};
            actual = rotateAxis(actual,0,-modern.get(0).getAsDouble());
            actual = rotateAxis(actual,1,-modern.get(1).getAsDouble());
            actual = rotateAxis(actual,2,modern.get(2).getAsDouble());
            assertArrayEquals(expected,new double[]{-actual[0],actual[1],-actual[2]},1e-8);
        }
    }

    private TwilightConfig withoutTextLayout() {
        return new TwilightConfig(false, true, false, true, 40, 100, 10_000_000, 10_000,
                true, true, List.of(), "auto", false, false, 3, true, false);
    }

    /** A vertical bar of the given height in model pixels, held with an explicit first person display scale. */
    private static String tallBar(String texture, int height, double scale) {
        return """
                {"textures":{"all":"%s"},"display":{"firstperson_righthand":{"rotation":[0,-90,25],"scale":[%s,%s,%s]}},
                 "elements":[{"from":[7,-16,7],"to":[9,%d,9],"faces":{
                   "north":{"texture":"#all"},"south":{"texture":"#all"},
                   "east":{"texture":"#all"},"west":{"texture":"#all"},
                   "up":{"texture":"#all"},"down":{"texture":"#all"}}}]}
                """.formatted(texture, scale, scale, scale, height - 16);
    }

    /** Digest of every model, animation, attachable and render controller file of a built pack. */
    private static String modelDigest(BuildResult result) throws Exception {
        StringBuilder text = new StringBuilder();
        try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            for (String name : zip.stream().map(ZipEntry::getName).sorted().toList()) {
                if (!(name.startsWith("animations/") || name.startsWith("attachables/")
                        || name.startsWith("render_controllers/") || name.startsWith("models/entity/"))) continue;
                byte[] bytes = zip.getInputStream(zip.getEntry(name)).readAllBytes();
                text.append(name).append(':').append(java.util.HexFormat.of().formatHex(
                        java.security.MessageDigest.getInstance("SHA-256").digest(bytes))).append('\n');
            }
        }
        return java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                .digest(text.toString().getBytes(java.nio.charset.StandardCharsets.UTF_8)));
    }

    /** A tall bow and crossbow with states plus a flat item and a small cube: classes the tall correction must not touch. */
    private String untouchedClassesDigest(String name) throws Exception {
        Path source = root.resolve(name + "-source");
        write(source, "assets/minecraft/models/item/bow.json", """
                {"overrides":[
                  {"predicate":{"custom_model_data":200},"model":"demo:item/tall_bow"},
                  {"predicate":{"custom_model_data":200,"pulling":1,"pull":0.0},"model":"demo:item/tall_bow_0"},
                  {"predicate":{"custom_model_data":200,"pulling":1,"pull":0.65},"model":"demo:item/tall_bow_1"},
                  {"predicate":{"custom_model_data":200,"pulling":1,"pull":0.9},"model":"demo:item/tall_bow_2"}]}
                """);
        write(source, "assets/minecraft/models/item/crossbow.json", """
                {"overrides":[
                  {"predicate":{"custom_model_data":300},"model":"demo:item/tall_crossbow"},
                  {"predicate":{"custom_model_data":300,"pulling":1,"pull":0.0},"model":"demo:item/tall_crossbow_0"},
                  {"predicate":{"custom_model_data":300,"pulling":1,"pull":0.58},"model":"demo:item/tall_crossbow_1"},
                  {"predicate":{"custom_model_data":300,"pulling":1,"pull":1.0},"model":"demo:item/tall_crossbow_2"},
                  {"predicate":{"custom_model_data":300,"charged":1},"model":"demo:item/tall_crossbow_arrow"}]}
                """);
        for (String model : List.of("tall_bow", "tall_bow_0", "tall_bow_1", "tall_bow_2", "tall_crossbow",
                "tall_crossbow_0", "tall_crossbow_1", "tall_crossbow_2", "tall_crossbow_arrow")) {
            write(source, "assets/demo/models/item/" + model + ".json", tallBar("demo:item/" + model, 48, 1.0));
            png(source.resolve("assets/demo/textures/item/" + model + ".png"), Color.ORANGE);
        }
        write(source, "assets/demo/models/item/flat.json",
                "{\"parent\":\"minecraft:item/handheld\",\"textures\":{\"layer0\":\"demo:item/flat\"}}");
        png(source.resolve("assets/demo/textures/item/flat.png"), Color.GRAY);
        write(source, "assets/demo/models/item/small.json", cube("demo:item/small").replace("[0,45,0]", "[0,45,0],\"scale\":[0.4,0.4,0.4]"));
        png(source.resolve("assets/demo/textures/item/small.png"), Color.PINK);
        BuildResult result = new BedrockPackCompiler(root.resolve(name + "-data"), config()).build(
                List.of(new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1)),
                List.of(new CustomItemDescriptor("test", "minecraft:iron_sword", Optional.of("demo:item/flat"),
                                OptionalInt.empty(), "Flat"),
                        new CustomItemDescriptor("test", "minecraft:paper", Optional.of("demo:item/small"),
                                OptionalInt.empty(), "Small")));
        return modelDigest(result);
    }

    @Test
    void defaultConfigLeavesWeaponPoseOutputAsReleased() throws Exception {
        Path source = root.resolve("released-poses-source");
        write(source, "assets/minecraft/models/item/bow.json", """
                {"overrides":[
                  {"predicate":{"custom_model_data":200},"model":"demo:item/tall_bow"},
                  {"predicate":{"custom_model_data":200,"pulling":1,"pull":0.0},"model":"demo:item/tall_bow_0"},
                  {"predicate":{"custom_model_data":200,"pulling":1,"pull":0.65},"model":"demo:item/tall_bow_1"},
                  {"predicate":{"custom_model_data":200,"pulling":1,"pull":0.9},"model":"demo:item/tall_bow_2"}]}
                """);
        write(source, "assets/minecraft/models/item/crossbow.json", """
                {"overrides":[
                  {"predicate":{"custom_model_data":300},"model":"demo:item/tall_crossbow"},
                  {"predicate":{"custom_model_data":300,"pulling":1,"pull":0.0},"model":"demo:item/tall_crossbow_0"},
                  {"predicate":{"custom_model_data":300,"pulling":1,"pull":0.58},"model":"demo:item/tall_crossbow_1"},
                  {"predicate":{"custom_model_data":300,"pulling":1,"pull":1.0},"model":"demo:item/tall_crossbow_2"},
                  {"predicate":{"custom_model_data":300,"charged":1},"model":"demo:item/tall_crossbow_arrow"}]}
                """);
        for (String model : List.of("tall_bow", "tall_bow_0", "tall_bow_1", "tall_bow_2", "tall_crossbow",
                "tall_crossbow_0", "tall_crossbow_1", "tall_crossbow_2", "tall_crossbow_arrow")) {
            write(source, "assets/demo/models/item/" + model + ".json", tallBar("demo:item/" + model, 48, 1.0));
            png(source.resolve("assets/demo/textures/item/" + model + ".png"), Color.ORANGE);
        }
        write(source, "assets/demo/models/item/flat.json",
                "{\"parent\":\"minecraft:item/handheld\",\"textures\":{\"layer0\":\"demo:item/flat\"}}");
        png(source.resolve("assets/demo/textures/item/flat.png"), Color.GRAY);
        write(source, "assets/demo/models/item/small.json", cube("demo:item/small").replace("[0,45,0]", "[0,45,0],\"scale\":[0.4,0.4,0.4]"));
        png(source.resolve("assets/demo/textures/item/small.png"), Color.PINK);
        BuildResult result = new BedrockPackCompiler(root.resolve("released-poses-data"), config()).build(
                List.of(new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1)),
                List.of(new CustomItemDescriptor("test", "minecraft:iron_sword", Optional.of("demo:item/flat"),
                                OptionalInt.empty(), "Flat"),
                        new CustomItemDescriptor("test", "minecraft:paper", Optional.of("demo:item/small"),
                                OptionalInt.empty(), "Small")));
        assertTrue(result.problems().isEmpty(), result.problems().toString());
        try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            for (ZipEntry entry : zip.stream().filter(entry -> !entry.isDirectory())
                    .filter(entry -> entry.getName().startsWith("attachables/")
                            || entry.getName().startsWith("animations/")
                            || entry.getName().startsWith("render_controllers/")).toList()) {
                String text;
                try (var input = zip.getInputStream(entry)) {
                    text = new String(input.readAllBytes(), StandardCharsets.UTF_8);
                }
                for (String forbidden : List.of("item_is_charged", "twilight:shield", "twilight:visible_offhand")) {
                    assertFalse(text.contains(forbidden), entry.getName() + ": " + forbidden);
                }
            }
            String mappings = read(zip, "twilight/geyser_item_mappings.json").toString();
            for (String forbidden : List.of("twilight:visible_offhand", "twilight:shield", "allow_offhand")) {
                assertFalse(mappings.contains(forbidden), forbidden);
            }
        }
    }

    @Test
    void bowPullStatesDoNotWaitForRemainingUseDuration() {
        // A drawn bow reads item_remaining_use_duration as 0 in pre_animation, so a gate on it kept the idle model.
        for (boolean expanded : new boolean[]{false, true}) {
            String bow = BedrockPackCompiler.dynamicStateExpression("bow", expanded);
            assertFalse(bow.contains("item_remaining_use_duration"), bow);
            assertTrue(bow.startsWith("(c.item_slot == 'main_hand' && q.is_using_item) ? ("), bow);
            assertTrue(bow.contains("(q.main_hand_item_max_duration - q.main_hand_item_use_duration) / 20.0"), bow);
        }
        String crossbow = BedrockPackCompiler.dynamicStateExpression("crossbow", true);
        assertFalse(crossbow.contains("item_remaining_use_duration"), crossbow);
        assertTrue(crossbow.contains("!q.item_is_charged"), crossbow);
        assertTrue(crossbow.contains("(q.main_hand_item_max_duration - q.main_hand_item_use_duration) / 25.0"), crossbow);
        // The default-config crossbow keeps its released expression.
        assertTrue(BedrockPackCompiler.dynamicStateExpression("crossbow", false).contains("item_remaining_use_duration"));
    }

    @Test
    void leavesBowCrossbowFlatAndSmallModelOutputUnchangedByTheTallCorrection() throws Exception {
        // Recorded with the correction switched off (master a605f27 output) plus the first person draw pose that the fixture's charged crossbow (a static bow-class item) now carries; every other file is byte-identical to that output. The small cube is held at scale 0.4.
        String digest = untouchedClassesDigest("untouched");
        assertEquals("c86611115be4becd0033f95f8033aa72246897b89b4da5dd542de3522422eeb6", digest); // re-recorded for the bow pull gate without item_remaining_use_duration (1.0.6), for W6 P4 (display tint overlay) and W6-H1 (4-part display sheets, linear pose script): only the display entity resources changed, no item, attachable or animation file; re-recorded again for the bow pull progress (elapsed ticks / 20): only the bow-class attachable expression changed; re-recorded for the 18-bit display tint property: only the display render controller Molang changed
        assertEquals(digest, untouchedClassesDigest("untouched-repeat"));
    }

    /** Compiles one held bar and returns the pack's geometry and first person animations of that item. */
    private JsonObject[] compileBar(String name, int height, double scale) throws Exception {
        return compileBar(name, height, scale, false);
    }

    private JsonObject[] compileBar(String name, int height, double scale, boolean offhand) throws Exception {
        Path source = root.resolve(name + "-source");
        write(source, "assets/demo/models/item/bar.json", tallBar("demo:item/bar", height, scale));
        png(source.resolve("assets/demo/textures/item/bar.png"), Color.ORANGE);
        BuildResult result = new BedrockPackCompiler(root.resolve(name + "-data"), config())
                .withExperimentalFeatures(offhand ? Set.of(ExperimentalFeature.OFFHAND_COSMETICS) : Set.of()).build(
                List.of(new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1)),
                List.of(new CustomItemDescriptor("test", "minecraft:iron_axe", Optional.of("demo:item/bar"),
                        OptionalInt.empty(), "Bar")));
        try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            String safe = read(zip, "twilight/geyser_item_mappings.json").getAsJsonObject("items")
                    .getAsJsonArray("minecraft:iron_axe").get(0).getAsJsonObject()
                    .get("bedrock_identifier").getAsString().substring("twilight:".length());
            String geometry = "models/entity/geometry." + safe + ".geo.json";
            String animations = "animations/" + safe + ".animation.json";
            return new JsonObject[]{read(zip, geometry), read(zip, animations).getAsJsonObject("animations")};
        }
    }

    private static JsonObject boneOf(JsonObject geometry, String name) {
        for (JsonElement bone : geometry.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject()
                .getAsJsonArray("bones")) {
            if (bone.getAsJsonObject().get("name").getAsString().equals(name)) return bone.getAsJsonObject();
        }
        return null;
    }

    private static JsonObject animatedBone(JsonObject animations, String context, String bone) {
        return animations.entrySet().stream().filter(e -> e.getKey().endsWith("." + context)).findFirst().orElseThrow()
                .getValue().getAsJsonObject().getAsJsonObject("bones").getAsJsonObject(bone);
    }

    @Test
    void addsTheViewBoneOnlyToTallThreeDimensionalHandhelds() throws Exception {
        for (int height : new int[]{16}) {
            // 16 px at the vanilla tool scale shows 10.7 px, below the minimum height.
            JsonObject[] small = compileBar("short_bar_" + height, height, 0.68);
            assertEquals(null, boneOf(small[0], "bone_view"), "height " + height);
            assertEquals("q.item_slot_to_bone_name(context.item_slot)", boneOf(small[0], "bone").get("binding").getAsString());
            assertEquals(null, animatedBone(small[1], "first_person_right", "bone_view"));
        }
        JsonObject[] tall = compileBar("tall_bar_48", 48, 1.0);
        JsonObject view = boneOf(tall[0], "bone_view");
        assertEquals("q.item_slot_to_bone_name(context.item_slot)", view.get("binding").getAsString());
        assertEquals(false, boneOf(tall[0], "bone").has("binding"));
        assertEquals("bone_view", boneOf(tall[0], "bone").get("parent").getAsString());
        JsonObject right = animatedBone(tall[1], "first_person_right", "bone_view");
        assertEquals(1 + BedrockPackCompiler.TALL_SCALE_GAIN, right.getAsJsonArray("scale").get(0).getAsDouble(), 1.0e-9);
        assertEquals(right, animatedBone(tall[1], "first_person_left", "bone_view"), "both hands share the correction");
        assertEquals(null, animatedBone(tall[1], "third_person_right", "bone_view"));
        assertVector(animatedBone(tall[1], "first_person_right", "bone").getAsJsonArray("scale"), 1, 1, 1);
    }

    @Test
    void mirrorsTallViewBoneForLeftHandWithOffhandCosmetics() throws Exception {
        JsonObject[] tall = compileBar("reflected_tall_bar", 48, 1.0, true);
        JsonObject right = animatedBone(tall[1], "first_person_right", "bone_view");
        JsonObject left = animatedBone(tall[1], "first_person_left", "bone_view");
        assertEquals(right.get("scale"), left.get("scale"), "both hands share the correction scale");
        assertEquals(-right.getAsJsonArray("position").get(0).getAsDouble(),
                left.getAsJsonArray("position").get(0).getAsDouble(), 1e-9);
    }

    @Test
    void growsTheCorrectionBetweenTheMinimumAndFullHeight() throws Exception {
        // A 20 px bar at scale 0.68 tilted 25 degrees shows about 12.9 px: between the minimum and the full height.
        JsonObject[] middle = compileBar("middle_bar", 20, 0.68);
        double extent = 20 * 0.68 * Math.cos(Math.toRadians(25)) + 2 * 0.68 * Math.sin(Math.toRadians(25));
        double t = (extent - BedrockPackCompiler.TALL_MIN_HEIGHT)
                / (BedrockPackCompiler.TALL_FULL_HEIGHT - BedrockPackCompiler.TALL_MIN_HEIGHT);
        assertTrue(t > 0 && t < 1);
        JsonObject view = animatedBone(middle[1], "first_person_right", "bone_view");
        assertEquals(1 + BedrockPackCompiler.TALL_SCALE_GAIN * t, view.getAsJsonArray("scale").get(0).getAsDouble(), 1.0e-9);
        double[] shift = BedrockPackCompiler.viewShift(BedrockPackCompiler.TALL_SIDE_PIXELS * t,
                BedrockPackCompiler.TALL_LIFT_PIXELS * t);
        assertEquals(shift[0], view.getAsJsonArray("position").get(0).getAsDouble(), 1.0e-9);
        assertEquals(shift[1], view.getAsJsonArray("position").get(1).getAsDouble(), 1.0e-9);
        assertEquals(shift[2], view.getAsJsonArray("position").get(2).getAsDouble(), 1.0e-9);
    }

    @Test
    void rollsTheModelAboutJavasViewAxisOnTopOfTheExactOrientation() throws Exception {
        JsonObject[] tall = compileBar("roll_bar", 48, 1.0);
        double[] bone = animatedEuler(tall[1], "bone");
        for (double roll : new double[]{0, 10, -25}) {
            double[] wrapper = BedrockPackCompiler.viewRotation(roll);
            double[] java = {0, 1, 0};
            // Java's display rotation (0, -90, 25) in the view frame, then the roll about the view axis.
            java = rotateAxis(rotateAxis(java, 2, 25), 1, -90);
            double[] expected = rotateAxis(java, 2, roll);
            double[] actual = applyEuler(new double[]{0, 1, 0}, bone);
            actual = applyEuler(actual, wrapper);
            actual[0] = -actual[0];
            assertArrayEquals(expected, firstPersonView(actual), 1.0e-9, "roll " + roll);
        }
    }

    @Test
    void shiftsTheModelRightAndUpInJavasViewFrame() {
        double[] shift = BedrockPackCompiler.viewShift(2, 3);
        // Back through the hand frame mapping (x, y, -z) and the first person view.
        double[] view = firstPersonView(new double[]{shift[0], shift[1], -shift[2]});
        assertArrayEquals(new double[]{2, 3, 0}, view, 1.0e-9);
    }

    private static double[] animatedEuler(JsonObject animations, String bone) {
        JsonArray rotation = animatedBone(animations, "first_person_right", bone).getAsJsonArray("rotation");
        return new double[]{rotation.get(0).getAsDouble(), rotation.get(1).getAsDouble(), rotation.get(2).getAsDouble()};
    }

    /** The bone frame's X mirror, then Bedrock's x, y, z euler turns (the first person orientation test's convention). */
    private static double[] applyEuler(double[] point, double[] euler) {
        double[] result = rotateAxis(point, 0, euler[0]);
        result = rotateAxis(result, 1, euler[1]);
        return rotateAxis(result, 2, euler[2]);
    }

    @Test
    void strictBuildReportsInvalidPackMetadataAsAProblem() throws Exception {
        Path source = root.resolve("valid-source");
        Path invalid = root.resolve("invalid-source");
        write(source, "assets/demo/models/item/valid.json", "{}");
        write(invalid, "pack.mcmeta", "{\"overlays\":{\"entries\":[{\"directory\":\"../x\",\"formats\":1}]}}");
        List<ContentSource> packs = List.of(new ContentSource("valid", ContentSource.Kind.RESOURCE_PACK, source, 1),
                new ContentSource("invalid", ContentSource.Kind.RESOURCE_PACK, invalid, 1));
        ConversionException failure = assertThrows(ConversionException.class,
                () -> new BedrockPackCompiler(root.resolve("strict-data"), config().withStrict(true)).build(packs, List.of()));
        assertTrue(failure.problems().stream().anyMatch(problem -> problem.contains("Skipped source with invalid pack metadata")));
    }

    @Test
    void lenientBuildSkipsInvalidPackMetadataAndNotesIt() throws Exception {
        Path source = root.resolve("valid-source");
        Path invalid = root.resolve("invalid-source");
        write(source, "assets/demo/models/item/valid.json", "{}");
        write(invalid, "pack.mcmeta", "{\"overlays\":{\"entries\":[{\"directory\":\"../x\",\"formats\":1}]}}");
        List<ContentSource> packs = List.of(new ContentSource("valid", ContentSource.Kind.RESOURCE_PACK, source, 1),
                new ContentSource("invalid", ContentSource.Kind.RESOURCE_PACK, invalid, 1));
        BuildResult result = new BedrockPackCompiler(root.resolve("lenient-data"), config().withStrict(false)).build(packs, List.of());
        assertTrue(notices(result).contains("Skipped source with invalid pack metadata"));
    }

    @Test
    void strictBuildReportsUnreadableArchiveAsAProblem() throws Exception {
        Path source = root.resolve("valid-source");
        write(source, "assets/demo/models/item/valid.json", "{}");
        Path broken = root.resolve("broken.zip");
        Files.write(broken, new byte[] {'P', 'K', 3, 4, 20, 0, 0, 0});
        List<ContentSource> packs = List.of(new ContentSource("valid", ContentSource.Kind.RESOURCE_PACK, source, 1),
                new ContentSource("broken", ContentSource.Kind.RESOURCE_PACK, broken, 1));
        ConversionException failure = assertThrows(ConversionException.class,
                () -> new BedrockPackCompiler(root.resolve("strict-zip-data"), config().withStrict(true)).build(packs, List.of()));
        assertTrue(failure.problems().stream().anyMatch(problem -> problem.startsWith("Skipped unreadable source archive broken.zip (broken)")),
                failure.problems().toString());
    }

    @Test
    void lenientBuildSkipsUnreadableArchiveAndConvertsTheRest() throws Exception {
        Path source = root.resolve("valid-source");
        write(source, "assets/demo/items/statue.json", "{\"model\":{\"type\":\"minecraft:model\",\"model\":\"demo:item/statue\"}}");
        write(source, "assets/demo/models/item/statue.json", cube("demo:item/statue"));
        png(source.resolve("assets/demo/textures/item/statue.png"), Color.RED);
        Path broken = root.resolve("broken.zip");
        Files.write(broken, new byte[] {'P', 'K', 3, 4, 20, 0, 0, 0});
        List<ContentSource> packs = List.of(new ContentSource("valid", ContentSource.Kind.RESOURCE_PACK, source, 1),
                new ContentSource("broken", ContentSource.Kind.RESOURCE_PACK, broken, 2));
        var item = new CustomItemDescriptor("test", "minecraft:paper", Optional.of("demo:statue"), OptionalInt.empty(), "Statue");
        BuildResult result = new BedrockPackCompiler(root.resolve("lenient-zip-data"), config().withStrict(false)).build(packs, List.of(item));
        assertTrue(result.problems().isEmpty(), result.problems().toString());
        assertTrue(notices(result).contains("Skipped unreadable source archive broken.zip (broken)"));
        assertEquals(1, result.converted());
    }

    @Test
    void contentReportSkipsUnreadableArchive() throws Exception {
        Path broken = root.resolve("broken.zip");
        Files.write(broken, new byte[] {'P', 'K', 3, 4, 20, 0, 0, 0});
        var report = new com.siberanka.twilight.source.ContentInspector(config())
                .inspect(List.of(new ContentSource("broken", ContentSource.Kind.RESOURCE_PACK, broken, 1)));
        assertEquals(0, report.entries());
    }

    private TwilightConfig config() {
        return new TwilightConfig(false, true, false, true, 40, 100, 10_000_000, 10_000,
                true, true, List.of(), "auto", false, false, 3);
    }

    /**
     * Resolved model textures keep the order they are declared in (parent first, then the child's additions). An
     * immutable Map.copyOf iterates in a per-JVM random order, which reordered block atlases between builds.
     */
    @Test
    void resolvedTexturesKeepDeclarationOrder() throws Exception {
        Path source = root.resolve("order-source");
        String[] names = {"zulu", "alpha", "mike", "kilo", "echo", "tango", "bravo", "x1", "a9", "q"};
        StringBuilder parent = new StringBuilder("{\"textures\":{");
        for (int i = 0; i < 7; i++) parent.append(i == 0 ? "" : ",").append('"').append(names[i]).append("\":\"demo:block/t").append(i).append('"');
        write(source, "assets/demo/models/block/parent.json", parent.append("}}").toString());
        StringBuilder child = new StringBuilder("{\"parent\":\"demo:block/parent\",\"textures\":{");
        for (int i = 7; i < names.length; i++) child.append(i == 7 ? "" : ",").append('"').append(names[i]).append("\":\"demo:block/t").append(i).append('"');
        write(source, "assets/demo/models/block/child.json", child.append("}}").toString());
        ContentSource pack = new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1);
        try (var index = com.siberanka.twilight.source.ResourceIndex.build(List.of(pack), config())) {
            ResolvedJavaModel model = new JavaModelResolver(index).resolve("demo:block/child");
            assertEquals(List.of(names), new ArrayList<>(model.textures().keySet()));
            List<String> values = new ArrayList<>();
            for (int i = 0; i < names.length; i++) values.add("demo:block/t" + i);
            assertEquals(values, new ArrayList<>(model.textures().values()));
        }
    }

    /** A block with several textures gets its atlas in declaration order, so identical inputs give identical packs. */
    @Test
    void multiTextureBlockAtlasFollowsDeclarationOrder() throws Exception {
        Path source = root.resolve("atlas-order-source");
        write(source, "assets/minecraft/blockstates/note_block.json",
                "{\"variants\":{\"instrument=basedrum,note=3,powered=false\":{\"model\":\"demo:block/multi\"}}}");
        String[] names = {"red", "green", "blue", "yellow", "white"};
        Color[] colors = {Color.RED, Color.GREEN, Color.BLUE, Color.YELLOW, Color.WHITE};
        StringBuilder textures = new StringBuilder(), elements = new StringBuilder();
        for (int i = 0; i < names.length; i++) {
            textures.append(i == 0 ? "" : ",").append("\"").append(names[i]).append("\":\"demo:block/").append(names[i]).append("\"");
            elements.append(i == 0 ? "" : ",").append("{\"from\":[").append(i * 3).append(",0,0],\"to\":[").append(i * 3 + 2)
                    .append(",2,2],\"faces\":{\"north\":{\"texture\":\"#").append(names[i]).append("\"}}}");
            png(source.resolve("assets/demo/textures/block/" + names[i] + ".png"), colors[i]);
        }
        write(source, "assets/demo/models/block/multi.json", "{\"textures\":{" + textures + "},\"elements\":[" + elements + "]}");
        ContentSource pack = new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, source, 1);
        BuildResult result = new BedrockPackCompiler(root.resolve("data-atlas-order"), config()).build(List.of(pack), List.of());
        try (ZipFile zip = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            JsonObject terrain = read(zip, "textures/terrain_texture.json").getAsJsonObject("texture_data");
            String key = terrain.keySet().stream().filter(k -> k.startsWith("twilight_b_")).findFirst().orElseThrow();
            String path = terrain.getAsJsonObject(key).get("textures").getAsString();
            BufferedImage atlas = ImageIO.read(zip.getInputStream(zip.getEntry(path + ".png")));
            assertEquals(16 * names.length, atlas.getWidth(), "one cell per distinct texture");
            for (int i = 0; i < names.length; i++) {
                assertEquals(colors[i].getRGB(), atlas.getRGB(16 * i + 8, 8), "cell " + i + " is " + names[i]);
            }
        }
    }
}
