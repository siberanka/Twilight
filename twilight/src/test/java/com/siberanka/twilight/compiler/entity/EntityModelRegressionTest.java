/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.compiler.entity;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.HashSet;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class EntityModelRegressionTest {
    private static BbFixture fixture() {
        return new BbFixture(16).texture(16, 16, 16);
    }

    private static String cube(BbFixture f) {
        return f.cube(new double[]{0, 0, 0}, new double[]{2, 2, 2}, 0, "");
    }

    private static EntityModelConverter.Result convert(BbFixture f, String source) {
        return EntityModelConverter.convert("", source + "/test.bbmodel", f.bytes());
    }

    private static JsonObject file(EntityModelConverter.Result result, String suffix) {
        return result.files().entrySet().stream().filter(e -> e.getKey().endsWith(suffix)).findFirst()
                .map(e -> JsonParser.parseString(new String(e.getValue(), StandardCharsets.UTF_8)).getAsJsonObject()).orElseThrow();
    }

    private static JsonArray bones(EntityModelConverter.Result result) {
        return file(result, ".geo.json").getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject().getAsJsonArray("bones");
    }

    private static JsonObject bone(EntityModelConverter.Result result, String name) {
        for (var entry : bones(result)) {
            JsonObject bone = entry.getAsJsonObject();
            if (bone.get("name").getAsString().equals(name)) return bone;
        }
        throw new AssertionError("missing bone " + name);
    }

    private static JsonObject animation(EntityModelConverter.Result result, String name) {
        JsonObject animations = file(result, ".animation.json").getAsJsonObject("animations");
        return animations.entrySet().stream().filter(e -> e.getKey().endsWith("." + name)).findFirst().orElseThrow().getValue().getAsJsonObject();
    }

    private static void vector(String expected, com.google.gson.JsonElement actual) {
        assertEquals(JsonParser.parseString(expected), actual);
    }

    @Test
    void rootsKeepTheirTransformsAndManualAnimationUsesOnlyTurningBone() {
        BbFixture f = fixture();
        String loose = cube(f);
        String bodyCube = cube(f);
        String headCube = cube(f);
        f.rootCube(loose);
        String child = BbFixture.group("child", "arm", new double[]{4, 5, 6}, "");
        f.group(BbFixture.group("body", "body", new double[]{1, 2, 3}, BbFixture.quoted(bodyCube) + "," + child)
                .replace("\"rotation\":[0,0,0]", "\"rotation\":[10,20,30]"));
        f.group(BbFixture.group("head", "h_head", new double[]{7, 8, 9}, BbFixture.quoted(headCube)));
        EntityModelConverter.Result r = convert(f, "modelengine");
        assertTrue(r.entity(), r.reason());
        assertEquals(5, bones(r).size());
        int roots = 0;
        for (var b : bones(r)) {
            if (!b.getAsJsonObject().has("parent")) roots++;
        }
        assertEquals(1, roots);
        for (String name : new String[]{"twilight_root", "body", "h_head"}) assertEquals("twilight_model", bone(r, name).get("parent").getAsString());
        assertEquals("body", bone(r, "arm").get("parent").getAsString());
        // Geometry mirrors pivot X and negates rotation X and Y.
        vector("[0,0,0]", bone(r, "twilight_model").get("pivot"));
        vector("[0,0,0]", bone(r, "twilight_root").get("pivot"));
        vector("[-1,2,3]", bone(r, "body").get("pivot"));
        vector("[-10,-20,30]", bone(r, "body").get("rotation"));
        vector("[-4,5,6]", bone(r, "arm").get("pivot"));
        vector("[-10,-20,30]", bone(r, "arm").get("rotation"));
        vector("[-7,8,9]", bone(r, "h_head").get("pivot"));
        assertFalse(bone(r, "h_head").has("rotation"));
        JsonObject manual = animation(r, "manual").getAsJsonObject("bones");
        assertEquals(Set.of("twilight_model"), manual.keySet());
        vector("[\"q.property('twilight:mrx')\",\"q.property('twilight:mry')\",\"q.property('twilight:mrz')\"]", manual.getAsJsonObject("twilight_model").get("rotation"));
        vector("[\"q.property('twilight:mpx')\",\"q.property('twilight:mpy')\",\"q.property('twilight:mpz')\"]", manual.getAsJsonObject("twilight_model").get("position"));
    }

    @Test
    void reservedNamesRemainUniqueAndAnimationTargetsBlueprint() {
        BbFixture f = fixture();
        f.rootCube(cube(f));
        f.group(BbFixture.group("turn", "twilight_model", new double[]{0, 0, 0}, BbFixture.quoted(cube(f))));
        f.group(BbFixture.group("root", "twilight_root", new double[]{0, 0, 0}, BbFixture.quoted(cube(f))));
        f.animation(BbFixture.animation("walk", "loop", 1, "turn", BbFixture.keyframe("rotation", 0, "1", "2", "3", "linear")));
        EntityModelConverter.Result r = convert(f, "modelengine");
        assertTrue(r.entity(), r.reason());
        Set<String> names = new HashSet<>();
        for (var b : bones(r)) assertTrue(names.add(b.getAsJsonObject().get("name").getAsString()));
        assertEquals(Set.of("twilight_model", "twilight_model_2", "twilight_root", "twilight_root_2"), names);
        assertEquals(Set.of("twilight_model_2"), animation(r, "walk").getAsJsonObject("bones").keySet());
        assertEquals(Set.of("twilight_model"), animation(r, "manual").getAsJsonObject("bones").keySet());
    }

    @Test
    void blueprintBoneLimitDoesNotCountTurningBone() {
        BbFixture f = fixture();
        f.group(BbFixture.group("g0", "b0", new double[]{0, 0, 0}, BbFixture.quoted(cube(f))));
        for (int i = 1; i < EntityModelValidator.MAX_BONES; i++) f.group(BbFixture.group("g" + i, "b" + i, new double[]{0, 0, 0}, ""));
        EntityModelConverter.Result edge = convert(f, "modelengine");
        assertTrue(edge.entity(), edge.reason());
        assertEquals(1501, bones(edge).size());
        f.group(BbFixture.group("extra", "extra", new double[]{0, 0, 0}, ""));
        EntityModelConverter.Result over = convert(f, "modelengine");
        assertFalse(over.entity());
        assertEquals("geometry-too-large", over.reason());
    }

    @Test
    void rootBlueprintAnimationsKeepTheirChannelsAndMetadata() {
        BbFixture f = fixture();
        f.group(BbFixture.group("root", "body", new double[]{1, 2, 3}, BbFixture.quoted(cube(f))));
        String rotation = BbFixture.keyframe("rotation", 0, "10", "20", "30", "linear");
        String position = BbFixture.keyframe("position", 0, "1", "2", "3", "linear");
        f.animation(BbFixture.animation("walk", "loop", 2, "root", rotation, position));
        f.animation(BbFixture.animation("idle", "hold", 3, "root", rotation, position));
        EntityModelConverter.Result r = convert(f, "modelengine");
        assertTrue(r.entity(), r.reason());
        for (String name : new String[]{"walk", "idle"}) {
            JsonObject a = animation(r, name);
            assertEquals(Set.of("body"), a.getAsJsonObject("bones").keySet());
            // Version 4 values are already in the emitted coordinate space.
            vector("[10,20,30]", a.getAsJsonObject("bones").getAsJsonObject("body").get("rotation"));
            vector("[1,2,3]", a.getAsJsonObject("bones").getAsJsonObject("body").get("position"));
        }
        assertTrue(animation(r, "walk").get("loop").getAsBoolean());
        assertEquals(2, animation(r, "walk").get("animation_length").getAsDouble());
        assertEquals("hold_on_last_frame", animation(r, "idle").get("loop").getAsString());
        assertEquals(3, animation(r, "idle").get("animation_length").getAsDouble());
        assertEquals(Set.of("twilight_model"), animation(r, "manual").getAsJsonObject("bones").keySet());
    }

    @Test
    void keyframeVersionsAndInterpolationPreserveSignsAndHandles() {
        for (String version : new String[]{"3.6", "4.0", "4.10", "5.0", "missing", "unknown"}) {
            for (String interpolation : new String[]{"linear", "step", "catmullrom", "bezier"}) {
                BbFixture f = fixture();
                if (version.equals("missing")) f.json().getAsJsonObject("meta").remove("format_version");
                else f.json().getAsJsonObject("meta").addProperty("format_version", version);
                f.group(BbFixture.group("g", "body", new double[]{0, 0, 0}, BbFixture.quoted(cube(f))));
                String[] keys = new String[6];
                int index = 0;
                for (String channel : new String[]{"rotation", "position", "scale"}) {
                    for (int t = 0; t <= 1; t++) {
                        String key = BbFixture.keyframe(channel, t, "10", "20", "30", interpolation);
                        keys[index++] = key.substring(0, key.length() - 1) + ",\"bezier_left_value\":[4,8,12],\"bezier_right_value\":[4,8,12]}";
                    }
                }
                f.animation(BbFixture.animation("walk", "loop", 1, "g", keys));
                EntityModelConverter.Result r = convert(f, "modelengine");
                assertTrue(r.entity(), version + " " + interpolation + " " + r.reason());
                JsonObject target = animation(r, "walk").getAsJsonObject("bones").getAsJsonObject("body");
                boolean modern = version.equals("5.0");
                for (String channel : new String[]{"rotation", "position", "scale"}) {
                    JsonObject values = target.getAsJsonObject(channel);
                    var first = values.get("0.0");
                    if (interpolation.equals("catmullrom")) first = first.getAsJsonObject().get("post");
                    String expected = channel.equals("scale") ? "[10,20,30]" : channel.equals("position") ? (modern ? "[-10,20,30]" : "[10,20,30]") : (modern ? "[-10,-20,30]" : "[10,20,30]");
                    vector(expected, first);
                    if (interpolation.equals("step")) vector(expected, values.get("0.999"));
                    if (interpolation.equals("bezier")) {
                        // Equal endpoint values and equal handles contribute three quarters of each handle at the midpoint.
                        String middle = channel.equals("scale") ? "[13,26,39]" : channel.equals("position") ? (modern ? "[-13,26,39]" : "[13,26,39]") : (modern ? "[-13,-26,39]" : "[13,26,39]");
                        vector(middle, values.get("0.5"));
                    }
                }
            }
        }
    }

    @Test
    void inverseKinematicsDependsOnSourceAndElementType() {
        for (String type : new String[]{"null_object", "locator"}) {
            for (boolean target : new boolean[]{false, true}) {
                BbFixture f = fixture();
                f.group(BbFixture.group("g", "body", new double[]{0, 0, 0}, BbFixture.quoted(cube(f))));
                JsonObject element = new JsonObject();
                element.addProperty("type", type);
                if (target) element.addProperty("ik_target", "g");
                f.json().getAsJsonArray("elements").add(element);
                EntityModelConverter.Result better = convert(f, "bettermodel");
                if (type.equals("null_object") && target) {
                    assertFalse(better.entity());
                    assertEquals("inverse-kinematics", better.reason());
                } else {
                    assertTrue(better.entity(), better.reason());
                    assertNotNull(bone(better, "body"));
                }
                EntityModelConverter.Result engine = convert(f, "modelengine");
                assertTrue(engine.entity(), engine.reason());
                assertNotNull(bone(engine, "body"));
            }
        }
    }

    @Test
    void hiddenAndUnexportedGroupsAndEmptyModelsKeepTheirBehavior() {
        BbFixture f = fixture();
        f.group(BbFixture.group("shown", "shown", new double[]{0, 0, 0}, BbFixture.quoted(cube(f))));
        f.group(BbFixture.group("hidden", "hidden", new double[]{0, 0, 0}, BbFixture.quoted(cube(f))).replace("\"children\"", "\"visibility\":false,\"children\""));
        String child = BbFixture.group("child", "discarded_child", new double[]{0, 0, 0}, BbFixture.quoted(cube(f)));
        f.group(BbFixture.group("skip", "discarded", new double[]{0, 0, 0}, child).replace("\"children\"", "\"export\":false,\"children\""));
        for (String source : new String[]{"modelengine", "bettermodel"}) {
            EntityModelConverter.Result r = convert(f, source);
            assertTrue(r.entity(), r.reason());
            assertEquals(3, bones(r).size());
            assertNotNull(bone(r, "hidden"));
            JsonObject hidden = null;
            for (var entry : r.manifest().getAsJsonArray("bones")) {
                if (entry.getAsJsonObject().get("name").getAsString().equals("hidden")) hidden = entry.getAsJsonObject();
            }
            assertNotNull(hidden);
            assertEquals(source.equals("modelengine"), hidden.get("visible").getAsBoolean());
        }
        for (String source : new String[]{"modelengine", "bettermodel"}) {
            EntityModelConverter.Result empty = convert(fixture(), source);
            assertFalse(empty.entity());
            assertEquals("no-geometry", empty.reason());
            BbFixture skipped = fixture();
            skipped.group(BbFixture.group("skip", "skip", new double[]{0, 0, 0}, BbFixture.quoted(cube(skipped))).replace("\"children\"", "\"export\":false,\"children\""));
            assertEquals("no-geometry", convert(skipped, source).reason());
        }
    }
}
