package com.siberanka.twilight.compiler;
import java.util.*;
import java.nio.file.Path;
import com.google.gson.*;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import static org.junit.jupiter.api.Assertions.*;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.util.concurrent.atomic.AtomicInteger;

class BedrockReferenceTest {
    @TempDir Path cache;

    @Test void retries503ThenReturnsBody() throws Exception {
        AtomicInteger requests = new AtomicInteger();
        List<Long> waits = new ArrayList<>();
        HttpServer server = server(requests, 503, 200);
        try {
            var reference = reference(server, waits);
            assertArrayEquals("body".getBytes(StandardCharsets.UTF_8), reference.read("first.json").orElseThrow());
            assertEquals(2, requests.get());
            assertEquals(List.of(1000L), waits);
            assertFalse(reference.incomplete());
        } finally { server.stop(0); }
    }

    @Test void stopsAfterThreeFailuresAndSuppressesLaterRequests() throws Exception {
        AtomicInteger requests = new AtomicInteger();
        List<Long> waits = new ArrayList<>();
        HttpServer server = server(requests, 503, 503);
        try {
            var reference = reference(server, waits);
            assertTrue(reference.read("first.json").isEmpty());
            assertEquals(3, requests.get());
            assertEquals(List.of(1000L, 3000L), waits);
            assertTrue(reference.incomplete());
            assertTrue(reference.read("second.json").isEmpty());
            assertEquals(3, requests.get());
        } finally { server.stop(0); }
    }

    @Test void missingFileDoesNotRetryOrMarkIncomplete() throws Exception {
        AtomicInteger requests = new AtomicInteger();
        List<Long> waits = new ArrayList<>();
        HttpServer server = server(requests, 404, 404);
        try {
            var reference = reference(server, waits);
            assertTrue(reference.read("missing.json").isEmpty());
            assertEquals(1, requests.get());
            assertTrue(waits.isEmpty());
            assertFalse(reference.incomplete());
        } finally { server.stop(0); }
    }

    @Test void cachedFileAvoidsRequest() throws Exception {
        AtomicInteger requests = new AtomicInteger();
        HttpServer server = server(requests, 503, 503);
        try {
            Path file = cache.resolve(BedrockReference.REVISION).resolve("cached.json");
            Files.createDirectories(file.getParent());
            Files.writeString(file, "cached", StandardCharsets.UTF_8);
            var reference = reference(server, new ArrayList<>());
            assertArrayEquals("cached".getBytes(StandardCharsets.UTF_8), reference.read("cached.json").orElseThrow());
            assertEquals(0, requests.get());
            assertFalse(reference.incomplete());
        } finally { server.stop(0); }
    }

    private BedrockReference reference(HttpServer server, List<Long> waits) {
        URI base = URI.create("http://127.0.0.1:" + server.getAddress().getPort() + "/");
        return new BedrockReference(cache, true, base, waits::add);
    }

    private HttpServer server(AtomicInteger requests, int first, int later) throws Exception {
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/", exchange -> {
            int status = requests.incrementAndGet() == 1 ? first : later;
            byte[] body = "body".getBytes(StandardCharsets.UTF_8);
            exchange.sendResponseHeaders(status, body.length);
            try (var output = exchange.getResponseBody()) { output.write(body); }
        });
        server.start();
        return server;
    }
}

class PlayerWeaponAnimationsTest {
    @Test void offhandOnlyWritesPlayerAssetsWithoutWeaponSelectors(@TempDir Path cache) throws Exception {
        assertPlayerAssets(cache, false);
    }

    @Test void offhandAndWeaponPosesWritePlayerAssetsWithWeaponSelectors(@TempDir Path cache) throws Exception {
        assertPlayerAssets(cache, true);
    }

    private void assertPlayerAssets(Path cache, boolean weaponPoses) throws Exception {
        Map<String, String> sources = Map.of(
                PlayerWeaponAnimations.CONTROLLER, """
                    {"animation_controllers":{"controller.animation.player.root":{"states":{
                      "first_person":{"animations":[{"bow":"query.get_equipped_item_name == 'bow'"}]},
                      "third_person":{"animations":[]}}}}}
                    """,
                PlayerWeaponAnimations.FIRST_PERSON, """
                    {"animations":{
                      "animation.player.first_person.empty_hand":{"bones":{"rightarm":{"position":[1,2,3],"rotation":[4,5,6]}}},
                      "animation.player.first_person.swap_item":{"bones":{"leftarm":{"position":[0,1,0]}}}}}
                    """,
                PlayerWeaponAnimations.RENDER, """
                    {"render_controllers":{"controller.render.player.first_person":{"part_visibility":[
                      {"leftArm":"true"},{"leftSleeve":"true"}]}}}
                    """);
        for (var entry : sources.entrySet()) {
            Path file = cache.resolve(BedrockReference.REVISION).resolve(entry.getKey());
            Files.createDirectories(file.getParent());
            Files.writeString(file, entry.getValue(), StandardCharsets.UTF_8);
        }
        var mappings = JsonParser.parseString("{\"minecraft:bow\":[{\"bedrock_identifier\":\"twilight:bow_x\"}]}").getAsJsonObject();
        var files = new HashMap<String, byte[]>();
        var notices = new ArrayList<String>();
        PlayerWeaponAnimations.write(new BedrockReference(cache, false), mappings, Set.of("twilight:gun_x"), weaponPoses, files, notices);
        assertTrue(notices.isEmpty());
        assertEquals(Set.of(PlayerWeaponAnimations.CONTROLLER, PlayerWeaponAnimations.FIRST_PERSON, PlayerWeaponAnimations.RENDER), files.keySet());
        String controller = new String(files.get(PlayerWeaponAnimations.CONTROLLER), StandardCharsets.UTF_8);
        assertEquals(weaponPoses, controller.contains("twilight:bow_x"));
        for (String path : List.of(PlayerWeaponAnimations.FIRST_PERSON, PlayerWeaponAnimations.RENDER)) {
            String output = new String(files.get(path), StandardCharsets.UTF_8);
            assertTrue(output.contains("twilight:visible_offhand"));
            assertFalse(output.contains("twilight:bow_x"));
        }
    }

    @Test void offhandItemsDoNotUseTheSelectorBudget(@TempDir Path cache) {
        var bow = new JsonObject();
        bow.addProperty("bedrock_identifier", "twilight:bow_0");
        var bows = new JsonArray();
        bows.add(bow);
        var mappings = new JsonObject();
        mappings.add("minecraft:bow", bows);
        var visibleOffhand = new HashSet<String>();
        for (int index = 0; index < 300; index++) {
            visibleOffhand.add("twilight:item_" + index);
        }
        var files = new HashMap<String, byte[]>();
        var notices = new ArrayList<String>();
        var reference = new BedrockReference(cache, false);
        PlayerWeaponAnimations.write(reference, mappings, visibleOffhand, true, files, notices);
        assertTrue(notices.stream().noneMatch(notice -> notice.contains("exceeds 256 item selectors")));
        assertEquals(List.of("Custom weapon player animation patch unavailable: native reference missing"), notices);
    }
    @Test void rewritesVanillaIdentityWithoutChangingOtherNames() {
        var types=Map.of("shield",Set.of("twilight:shield_x"),"bow",Set.of("twilight:bow_x"));
        String expr=PlayerWeaponAnimations.rewrite("query.get_equipped_item_name('off_hand') != 'shield' && query.get_equipped_item_name == 'bow'",types);
        assertTrue(expr.contains("query.get_equipped_item_name('off_hand') != 'shield'"));
        assertFalse(expr.contains("twilight:shield_x"));
        assertTrue(expr.contains("'slot.weapon.mainhand', 'twilight:bow_x'"));
        assertEquals("query.get_equipped_item_name == 'filled_map'",PlayerWeaponAnimations.rewrite("query.get_equipped_item_name == 'filled_map'",types));
    }
    @Test void customCrossbowsNeverEnterVanillaStateMachine() {
        var types=Map.of("crossbow",Set.of("twilight:crossbow_x"));
        String exit="query.get_equipped_item_name != 'crossbow' || (query.item_remaining_use_duration <= 0.0 && !query.item_is_charged)";
        assertEquals(exit,PlayerWeaponAnimations.rewrite(exit,types));
        JsonObject root=JsonParser.parseString("""
            {"animation_controllers":{"controller.animation.player.root":{"states":{
              "first_person":{"animations":[{"first_person_crossbow_equipped":"query.get_equipped_item_name == 'crossbow'"}]},
              "third_person":{"animations":[{"crossbow_controller":"query.get_equipped_item_name == 'crossbow'"}]}}}}}
            """).getAsJsonObject();
        PlayerWeaponAnimations.patch(root,types,Set.of());
        String out=root.toString();
        JsonObject output=JsonParser.parseString(out).getAsJsonObject();
        var first=output.getAsJsonObject("animation_controllers").getAsJsonObject("controller.animation.player.root")
                .getAsJsonObject("states").getAsJsonObject("first_person").getAsJsonArray("animations");
        assertEquals("query.get_equipped_item_name == 'crossbow'",first.get(0).getAsJsonObject().get("first_person_crossbow_equipped").getAsString());
        assertTrue(out.contains("query.is_using_item"));
        assertTrue(out.contains("!query.item_is_charged"));
        assertTrue(out.contains("twilight:crossbow_x"));
        assertTrue(out.contains("crossbow_hold"));
        assertTrue(out.contains("\"crossbow_controller\":\"query.get_equipped_item_name == 'crossbow'\""));
    }
    @Test void firstPersonLeftArmUsesDedicatedTagAndReflectsNativePose() {
        JsonObject root=JsonParser.parseString("""
            {"animations":{
              "animation.player.first_person.empty_hand":{"bones":{"rightarm":{"position":[13.5,-10,12],"rotation":[95,-45,115]}}},
              "animation.player.first_person.swap_item":{"bones":{"leftarm":{"position":[0,-10,0]}}},
              "animation.player.first_person.shield_block":{"bones":{"leftarm":{"position":[0,-10,0]},"rightarm":{"position":[0,-10,0]}}}
            }}
            """).getAsJsonObject();
        PlayerWeaponAnimations.patchFirstPerson(root);
        var bones=root.getAsJsonObject("animations").getAsJsonObject("animation.player.first_person.empty_hand").getAsJsonObject("bones");
        assertTrue(bones.getAsJsonObject("leftarm").toString().contains("twilight:visible_offhand"));
        assertTrue(bones.getAsJsonObject("leftarm").getAsJsonArray("position").get(0).getAsString().contains("-(13.5)"));
        assertEquals(13.5,bones.getAsJsonObject("rightarm").getAsJsonArray("position").get(0).getAsDouble());
    }
    @Test void customOffhandHidesOnlyArmMeshNotTheAttachmentPose() {
        JsonObject root=JsonParser.parseString("""
            {"render_controllers":{"controller.render.player.first_person":{"part_visibility":[
              {"rightArm":"native_right"},{"leftArm":"native_left"},{"leftSleeve":"native_sleeve"}]},
              "controller.render.player.third_person":{"part_visibility":[{"leftArm":true}]}}}
            """).getAsJsonObject();
        PlayerWeaponAnimations.patchRender(root);
        var parts=root.getAsJsonObject("render_controllers").getAsJsonObject("controller.render.player.first_person").getAsJsonArray("part_visibility");
        assertEquals("native_right",parts.get(0).getAsJsonObject().get("rightArm").getAsString());
        assertTrue(parts.get(1).getAsJsonObject().get("leftArm").getAsString().contains("(native_left) && !("));
        assertTrue(parts.get(2).getAsJsonObject().get("leftSleeve").getAsString().contains("twilight:visible_offhand"));
        assertTrue(root.getAsJsonObject("render_controllers").getAsJsonObject("controller.render.player.third_person")
                .getAsJsonArray("part_visibility").get(0).getAsJsonObject().get("leftArm").getAsBoolean());
    }
    @Test void authoredSpearsUseOrdinaryHandFrameWithoutChangingNativeSpears() {
        String nativePredicate="variable.melee_spear_equipped";
        assertEquals(nativePredicate,PlayerWeaponAnimations.rewrite(nativePredicate,Map.of()));
        var types=Map.of("spear",Set.of("twilight:cube_spear","twilight:sprite_spear"),
                "authored_spear",Set.of("twilight:cube_spear"));
        String predicate=PlayerWeaponAnimations.rewrite(nativePredicate,types);
        assertTrue(predicate.contains("variable.melee_spear_equipped ||"));
        assertTrue(predicate.contains("twilight:sprite_spear"));
        assertTrue(predicate.contains("&& !("));
        assertTrue(predicate.substring(predicate.indexOf("&& !(")).contains("twilight:cube_spear"));
        assertFalse(predicate.substring(predicate.indexOf("&& !(")).contains("twilight:sprite_spear"));
        JsonObject root=JsonParser.parseString("""
            {"animation_controllers":{"controller.animation.player.root":{"states":{
              "first_person":{"animations":[{"first_person_melee_spear_controller":"variable.melee_spear_equipped"},{"first_person_attack_controller":"!variable.melee_spear_equipped"}]},
              "third_person":{"animations":[{"third_person_melee_spear_controller":"variable.melee_spear_equipped"},{"brandish_spear":"variable.is_brandishing_spear"}]}}}}}
            """).getAsJsonObject();
        PlayerWeaponAnimations.patch(root,types,Set.of());
        var states=root.getAsJsonObject("animation_controllers").getAsJsonObject("controller.animation.player.root").getAsJsonObject("states");
        var first=states.getAsJsonObject("first_person").getAsJsonArray("animations");
        assertEquals("("+predicate+") || "+PlayerWeaponAnimations.any("mainhand",Set.of("twilight:cube_spear")),first.get(0).getAsJsonObject().get("first_person_melee_spear_controller").getAsString());
        assertTrue(first.get(1).getAsJsonObject().get("first_person_attack_controller").getAsString().contains("&& !("));
        var third=states.getAsJsonObject("third_person").getAsJsonArray("animations");
        assertEquals("("+predicate+") || "+PlayerWeaponAnimations.any("mainhand",Set.of("twilight:cube_spear")),third.get(0).getAsJsonObject().get("third_person_melee_spear_controller").getAsString());
        assertTrue(third.get(1).getAsJsonObject().get("brandish_spear").getAsString().contains("&& !("));
    }
    @Test void nativeSpearStatesKeepDynamicValuesButNoAuthoredIdleOffset() {
        JsonObject root=new JsonObject(), defs=new JsonObject();root.add("animations",defs);
        for(String phase:List.of("hold","use","attack")) {
            defs.add("animation.player.first_person.melee_spear_"+phase,JsonParser.parseString("""
                {"bones":{"rightitem":{"position":["-1.5 + v.native_motion",2,3.5],"rotation":[45,"55 + v.native_turn",-12.5]}}}
                """));
            defs.add("animation.humanoid.melee_spear_"+phase,JsonParser.parseString("""
                {"bones":{"rightitem":{"position":[0,-1.5,-1.5],"rotation":["v.native_jab",0,0]},"rightarm":{"rotation":["v.native_arm",2,3]}}}
                """));
        }
        defs.add("animation.player.melee_spear_attack",defs.get("animation.humanoid.melee_spear_attack").deepCopy());
        String custom=PlayerWeaponAnimations.any("mainhand",Set.of("twilight:cube_spear"));
        PlayerWeaponAnimations.patchNativeSpearFirstPerson(root,custom);
        PlayerWeaponAnimations.patchNativeSpearThirdPerson(root,custom);
        PlayerWeaponAnimations.patchNativeSpearAttack(root,custom);
        var firstHold=defs.getAsJsonObject("animation.player.first_person.melee_spear_hold").getAsJsonObject("bones").getAsJsonObject("rightitem");
        assertTrue(firstHold.getAsJsonArray("position").get(0).getAsString().contains("? (0.0) : (-1.5 + v.native_motion)"));
        var firstUse=defs.getAsJsonObject("animation.player.first_person.melee_spear_use").getAsJsonObject("bones").getAsJsonObject("rightitem");
        assertTrue(firstUse.getAsJsonArray("position").get(0).getAsString().contains("(-1.5 + v.native_motion) - (-1.5)"));
        assertTrue(firstUse.getAsJsonArray("rotation").get(1).getAsString().contains("(55 + v.native_turn) - (55.0)"));
        var thirdHold=defs.getAsJsonObject("animation.humanoid.melee_spear_hold").getAsJsonObject("bones");
        assertTrue(thirdHold.getAsJsonObject("rightarm").getAsJsonArray("rotation").get(0).getAsString().contains("? (0.0) : (v.native_arm)"));
        var thirdUse=defs.getAsJsonObject("animation.humanoid.melee_spear_use").getAsJsonObject("bones");
        assertEquals("v.native_arm",thirdUse.getAsJsonObject("rightarm").getAsJsonArray("rotation").get(0).getAsString());
        assertTrue(thirdUse.getAsJsonObject("rightitem").getAsJsonArray("rotation").get(0).getAsString().contains("v.native_jab"));
    }
    @Test void customShieldDoesNotGeneratePlayerPatches(@TempDir Path cache) {
        var mappings=JsonParser.parseString("{\"minecraft:shield\":[{\"bedrock_identifier\":\"twilight:shield_x\"}]}").getAsJsonObject();
        var files=new HashMap<String,byte[]>();
        var notices=new ArrayList<String>();
        PlayerWeaponAnimations.write(new BedrockReference(cache,false),mappings,Set.of(),true,files,notices);
        assertTrue(files.isEmpty());
        assertTrue(notices.isEmpty());
    }
    @Test void ordinaryOffhandItemsNeverReceiveMapPose() {
        JsonObject root=JsonParser.parseString("""
            {"animation_controllers":{"controller.animation.player.root":{"states":{
             "first_person":{"animations":[]},
             "third_person":{"animations":[{"brandish_spear":"variable.is_brandishing_spear"},
             {"use_item_progress":"variable.use_item_startup_progress > 0"}]}}}}}
            """).getAsJsonObject();
        PlayerWeaponAnimations.patch(root,Map.of("trident",Set.of("twilight:trident_x")),Set.of("twilight:ordinary_x"));
        String out=root.toString();
        assertFalse(out.contains("first_person_map_hold_off_hand"));
        assertFalse(out.contains("twilight:ordinary_x"));
        assertTrue(out.contains("twilight:trident_x"));
        assertFalse(out.contains("twilight:wings_x"));
    }

    @Test void keepsVanillaPlayerControllersWhenSelectorsExceedTheirBudget() {
        var bows = new JsonArray();
        for (int index = 0; index < 257; index++) {
            var mapping = new JsonObject();
            mapping.addProperty("bedrock_identifier", "twilight:bow_" + index);
            bows.add(mapping);
        }
        var mappings = new JsonObject();
        mappings.add("minecraft:bow", bows);
        var files = new HashMap<String, byte[]>();
        var notices = new ArrayList<String>();
        PlayerWeaponAnimations.write(null, mappings, Set.of(), true, files, notices);
        assertTrue(files.isEmpty());
        assertEquals(List.of("Custom weapon player animation patch skipped: exceeds 256 item selectors"), notices);
    }
}
