/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.compiler.entity;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;

import java.nio.charset.StandardCharsets;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class EntityAnimationTest {
    private static BbModel.Keyframe key(double time, double x, double y, double z, String interpolation) {
        return new BbModel.Keyframe("rotation", time, new double[]{x, y, z}, interpolation,
                new double[]{-0.1, -0.1, -0.1}, new double[]{0, 0, 0}, new double[]{0.1, 0.1, 0.1}, new double[]{0, 0, 0});
    }

    @Test
    void linearKeyframesBecomePlainVectorsWithBlockbenchAxisSigns() throws Exception {
        JsonObject c = (JsonObject) AnimationConverter.channel("rotation", List.of(key(0, 10, 20, 30, "linear"), key(1, 0, 0, 0, "linear")));
        assertEquals("[-10.0,-20.0,30.0]", c.get("0.0").toString());
        assertEquals("[0.0,0.0,0.0]", c.get("1.0").toString());
        BbModel.Keyframe position = new BbModel.Keyframe("position", 0, new double[]{1, 2, 3}, "linear", new double[3], new double[3], new double[3], new double[3]);
        assertEquals("[-1.0,2.0,3.0]", AnimationConverter.channel("position", List.of(position)).toString(), "single keyframe is a constant vector");
        BbModel.Keyframe scale = new BbModel.Keyframe("scale", 0, new double[]{1, 2, 3}, "linear", new double[3], new double[3], new double[3], new double[3]);
        assertEquals("[1.0,2.0,3.0]", AnimationConverter.channel("scale", List.of(scale)).toString());
    }

    @Test
    void catmullRomUsesBedrocksOwnLerpMode() throws Exception {
        JsonObject c = (JsonObject) AnimationConverter.channel("rotation", List.of(key(0, 0, 0, 0, "catmullrom"), key(0.5, 10, 0, 0, "catmullrom"), key(1, 0, 0, 0, "catmullrom")));
        assertEquals(3, c.size());
        for (var e : c.entrySet()) {
            assertEquals("catmullrom", e.getValue().getAsJsonObject().get("lerp_mode").getAsString());
            assertEquals(3, e.getValue().getAsJsonObject().getAsJsonArray("post").size());
        }
    }

    @Test
    void stepHoldsTheValueUntilJustBeforeTheNextKeyframe() throws Exception {
        JsonObject c = (JsonObject) AnimationConverter.channel("rotation", List.of(key(0, 10, 0, 0, "step"), key(1, 20, 0, 0, "linear")));
        assertEquals(3, c.size());
        assertEquals("[-10.0,0.0,0.0]", c.get("0.999").toString());
        assertEquals("[-20.0,0.0,0.0]", c.get("1.0").toString());
    }

    @Test
    void bezierIsResampledAtFixedSteps() throws Exception {
        BbModel.Keyframe a = new BbModel.Keyframe("rotation", 0, new double[]{0, 0, 0}, "bezier", new double[]{-0.1, -0.1, -0.1}, new double[3],
                new double[]{0.4, 0.4, 0.4}, new double[]{0, 0, 0});
        BbModel.Keyframe b = new BbModel.Keyframe("rotation", 1, new double[]{90, 0, 0}, "bezier", new double[]{-0.4, -0.4, -0.4}, new double[3],
                new double[]{0.1, 0.1, 0.1}, new double[]{0, 0, 0});
        JsonObject c = (JsonObject) AnimationConverter.channel("rotation", List.of(a, b));
        assertEquals(21, c.size(), "one sample per 0.05 s including both ends");
        assertEquals("[0.0,0.0,0.0]", c.get("0.0").toString());
        assertEquals("[-90.0,0.0,0.0]", c.get("1.0").toString());
        double mid = c.getAsJsonArray("0.5").get(0).getAsDouble();
        assertEquals(-45, mid, 1.0, "symmetric handles give the midpoint");
        double early = c.getAsJsonArray("0.2").get(0).getAsDouble();
        assertTrue(early < 0 && early > -45, "monotone ease: " + early);
    }

    @Test
    void unknownInterpolationIsRejected() {
        var e = assertThrows(AnimationConverter.Unsupported.class, () -> AnimationConverter.channel("rotation",
                List.of(key(0, 0, 0, 0, "bounce"), key(1, 1, 1, 1, "linear"))));
        assertEquals("unknown-interpolation:bounce", e.getMessage());
    }

    private static EntityModelConverter.Result model(String... animations) {
        BbFixture f = new BbFixture(16).texture(16, 16, 16);
        String c = f.cube(new double[]{0, 0, 0}, new double[]{2, 2, 2}, 0, "");
        f.group(BbFixture.group("g1", "body", new double[]{0, 0, 0}, BbFixture.quoted(c)));
        for (String a : animations) f.animation(a);
        return EntityModelConverter.convert("", "modelengine/anim.bbmodel", f.bytes());
    }

    private static JsonObject file(EntityModelConverter.Result r, String suffix) {
        return r.files().entrySet().stream().filter(e -> e.getKey().endsWith(suffix)).findFirst()
                .map(e -> JsonParser.parseString(new String(e.getValue(), StandardCharsets.UTF_8)).getAsJsonObject()).orElse(null);
    }

    @Test
    void everyLoopModeBecomesTheRightBedrockLoopAndOncePlaysThroughAController() {
        String kf = BbFixture.keyframe("rotation", 0, "0", "0", "0", "linear") + "," + BbFixture.keyframe("rotation", 1, "10", "0", "0", "linear");
        EntityModelConverter.Result r = model(BbFixture.animation("walk", "loop", 1, "g1", kf), BbFixture.animation("hit", "once", 1, "g1", kf),
                BbFixture.animation("die", "hold", 1, "g1", kf));
        assertTrue(r.entity(), r.reason());
        JsonObject animations = file(r, ".animation.json").getAsJsonObject("animations");
        String stem = r.id().substring("twilight:m_".length());
        assertEquals("true", animations.getAsJsonObject("animation.tw_m_" + stem + ".walk").get("loop").toString());
        assertEquals("false", animations.getAsJsonObject("animation.tw_m_" + stem + ".hit").get("loop").toString());
        assertEquals("\"hold_on_last_frame\"", animations.getAsJsonObject("animation.tw_m_" + stem + ".die").get("loop").toString());
        assertEquals(1.0, animations.getAsJsonObject("animation.tw_m_" + stem + ".walk").get("animation_length").getAsDouble());
        // The looping animation is conditioned on its bit; once and hold go through controllers.
        JsonObject desc = file(r, ".entity.json").getAsJsonObject("minecraft:client_entity").getAsJsonObject("description");
        var animate = desc.getAsJsonObject("scripts").getAsJsonArray("animate");
        assertEquals("math.mod(q.property('twilight:a0'),2)>=1", animate.get(0).getAsJsonObject().get("a0").getAsString());
        assertEquals("c1", animate.get(1).getAsString());
        assertEquals("c2", animate.get(2).getAsString());
        JsonObject controllers = file(r, ".ac.json").getAsJsonObject("animation_controllers");
        assertEquals(2, controllers.size());
        JsonObject hit = controllers.getAsJsonObject("controller.animation.tw_m_" + stem + ".c1");
        assertEquals("idle", hit.get("initial_state").getAsString());
        assertEquals("math.mod(math.floor(q.property('twilight:a0')/2),2)>=1",
                hit.getAsJsonObject("states").getAsJsonObject("idle").getAsJsonArray("transitions").get(0).getAsJsonObject().get("play").getAsString());
        var manifest = r.manifest().getAsJsonArray("animations");
        assertEquals(3, manifest.size());
        assertEquals(2, manifest.get(2).getAsJsonObject().get("bit").getAsInt());
    }

    @Test
    void animationBitsSpillIntoTheNextPropertyAfter24() {
        String kf = BbFixture.keyframe("rotation", 0, "0", "0", "0", "linear") + "," + BbFixture.keyframe("rotation", 1, "10", "0", "0", "linear");
        String[] animations = new String[26];
        for (int i = 0; i < animations.length; i++) animations[i] = BbFixture.animation("a" + i, "loop", 1, "g1", kf);
        EntityModelConverter.Result r = model(animations);
        assertTrue(r.entity(), r.reason());
        var last = r.manifest().getAsJsonArray("animations").get(25).getAsJsonObject();
        assertEquals("twilight:a1", last.get("property").getAsString());
        assertEquals(1, last.get("bit").getAsInt());
        assertEquals(2 + 1 + 1 + PropertyPlanner.FIXED, r.manifest().getAsJsonArray("properties").size());
    }

    @Test
    void expressionKeyframesAndUnknownInterpolationFallBack() {
        String ok = BbFixture.keyframe("rotation", 0, "0", "0", "0", "linear") + "," + BbFixture.keyframe("rotation", 1, "10", "0", "0", "linear");
        String expression = BbFixture.keyframe("rotation", 0, "math.sin(query.anim_time)", "0", "0", "linear") + "," + BbFixture.keyframe("rotation", 1, "1", "0", "0", "linear");
        EntityModelConverter.Result r = model(BbFixture.animation("ok", "loop", 1, "g1", ok), BbFixture.animation("molang", "loop", 1, "g1", expression));
        assertFalse(r.entity());
        assertEquals("expression-keyframes", r.reason());
        assertTrue(r.notices().stream().anyMatch(n -> n.contains("molang") && n.contains("expression-keyframes")));

        String odd = BbFixture.keyframe("rotation", 0, "0", "0", "0", "bounce") + "," + BbFixture.keyframe("rotation", 1, "1", "0", "0", "linear");
        assertEquals("unknown-interpolation:bounce", model(BbFixture.animation("odd", "loop", 1, "g1", odd)).reason());
    }

    @Test
    void blockbench4KeyframesHaveOppositeSignsAndGiveTheSamePose() {
        String now = "{\"meta\":{\"format_version\":\"5.0\"},\"animations\":[" + pose("10", "20", "30", "1", "0.5") + "]}";
        String old = now.replace("5.0", "4.10").replace(pose("10", "20", "30", "1", "0.5"), pose("-10", "-20", "30", "-1", "-0.5"));
        BbModel.Animation current = BbModel.parse(now.getBytes(java.nio.charset.StandardCharsets.UTF_8)).animations.get(0);
        BbModel.Animation legacy = BbModel.parse(old.getBytes(java.nio.charset.StandardCharsets.UTF_8)).animations.get(0);
        var bones = java.util.Map.of("g1", "arm");
        JsonObject expected = assertDoesNotThrow(() -> AnimationConverter.convert(current, bones));
        assertEquals(expected, assertDoesNotThrow(() -> AnimationConverter.convert(legacy, bones)));
        assertEquals("[-1.0,2.0,3.0]", expected.getAsJsonObject("bones").getAsJsonObject("arm").get("position").toString());
        assertTrue(BbModel.legacyKeyframes("4.10") && BbModel.legacyKeyframes("3.6") && BbModel.legacyKeyframes(""));
        assertFalse(BbModel.legacyKeyframes("5.0") || BbModel.legacyKeyframes("10.1"));
    }

    /** A bezier rotation, a single position and a scale; {@code handle} is the x value of the bezier handles. */
    private static String pose(String x, String y, String z, String px, String handle) {
        String handles = ",\"bezier_left_value\":[" + handle + ",0,0],\"bezier_right_value\":[" + handle + ",0,0]}";
        String a = BbFixture.keyframe("rotation", 0, x, y, z, "bezier"), b = BbFixture.keyframe("rotation", 1, "0", "0", "0", "bezier");
        return BbFixture.animation("idle", "loop", 1, "g1", a.substring(0, a.length() - 1) + handles, b.substring(0, b.length() - 1) + handles,
                BbFixture.keyframe("position", 0, px, "2", "3", "linear"), BbFixture.keyframe("scale", 0, "2", "1", "1", "linear"));
    }

    @Test
    void excessiveTimesAndCumulativeSamplesKeepTheModelInDisplayMode() {
        String start = BbFixture.keyframe("rotation", 0, "0", "0", "0", "bezier");
        String tooLate = BbFixture.keyframe("rotation", 100_000, "1", "0", "0", "linear");
        assertEquals("animation-time-limit", model(BbFixture.animation("late", "loop", 1, "g1", start + "," + tooLate)).reason());
        String end = BbFixture.keyframe("rotation", 3500, "1", "0", "0", "linear");
        assertEquals("animation-sample-limit", model(
                BbFixture.animation("first", "loop", 3500, "g1", start + "," + end),
                BbFixture.animation("second", "loop", 3500, "g1", start + "," + end)).reason());
    }

    @Test
    void aModelWithoutAnyAnimationStillGetsNonEmptyAnimationsAndAnimate() {
        EntityModelConverter.Result r = model();
        assertTrue(r.entity(), r.reason());
        JsonObject desc = file(r, ".entity.json").getAsJsonObject("minecraft:client_entity").getAsJsonObject("description");
        assertTrue(desc.getAsJsonObject("animations").size() >= 1, "the manual animator is always there");
        assertEquals("manual", desc.getAsJsonObject("scripts").getAsJsonArray("animate").get(0).getAsString());
        assertNull(file(r, ".ac.json"), "no controller file without once/hold animations");
        assertEquals(2, desc.getAsJsonArray("render_controllers").size());
    }

    @Test
    void renderControllersSplitTintedAndPlainBonesAndTintComesFromOnePropertyWithAlpha() {
        EntityModelConverter.Result r = model();
        JsonObject controllers = file(r, "tw_m_" + r.id().substring(11) + ".json").getAsJsonObject("render_controllers");
        JsonObject base = controllers.entrySet().stream().filter(e -> !e.getKey().endsWith("_tint")).findFirst().orElseThrow().getValue().getAsJsonObject();
        JsonObject tint = controllers.entrySet().stream().filter(e -> e.getKey().endsWith("_tint")).findFirst().orElseThrow().getValue().getAsJsonObject();
        assertTrue(base.getAsJsonArray("part_visibility").get(0).getAsJsonObject().get("body").getAsString().contains("&&!("));
        assertFalse(tint.getAsJsonArray("part_visibility").get(0).getAsJsonObject().get("body").getAsString().contains("&&!("));
        assertTrue(tint.has("overlay_color"));
        assertFalse(base.has("overlay_color"));
        assertTrue(base.has("is_hurt_color") && tint.has("is_hurt_color"));
        assertTrue(tint.getAsJsonObject("overlay_color").get("a").getAsString().contains("q.property('twilight:tint')"));
    }

    @Test
    void validatorRejectsEmptyArraysBadRangesAndOversizedTextures() {
        EntityModelConverter.Result r = model();
        JsonObject entity = file(r, ".entity.json");
        JsonObject geometry = file(r, ".geo.json");
        PropertyPlanner.Plan plan = PropertyPlanner.plan(1, 1);
        assertTrue(EntityModelValidator.validate(entity, geometry, 16, 16, 1, 100, plan).isEmpty());
        JsonObject broken = entity.deepCopy();
        broken.getAsJsonObject("minecraft:client_entity").getAsJsonObject("description").getAsJsonObject("scripts").add("animate", new com.google.gson.JsonArray());
        assertEquals("empty-animate", EntityModelValidator.validate(broken, geometry, 16, 16, 1, 100, plan).orElseThrow());
        broken = entity.deepCopy();
        broken.getAsJsonObject("minecraft:client_entity").getAsJsonObject("description").add("animations", new JsonObject());
        assertEquals("empty-animations", EntityModelValidator.validate(broken, geometry, 16, 16, 1, 100, plan).orElseThrow());
        broken = entity.deepCopy();
        broken.getAsJsonObject("minecraft:client_entity").getAsJsonObject("description").getAsJsonObject("scripts").getAsJsonArray("animate").add("ghost");
        assertEquals("animate-without-animation", EntityModelValidator.validate(broken, geometry, 16, 16, 1, 100, plan).orElseThrow());
        assertEquals("texture-too-large", EntityModelValidator.validate(entity, geometry, 4097, 16, 1, 100, plan).orElseThrow());
        assertEquals("geometry-too-large", EntityModelValidator.validate(entity, geometry, 16, 16, EntityModelValidator.MAX_CUBES + 1, 100, plan).orElseThrow());
        assertEquals("geometry-too-large", EntityModelValidator.validate(entity, geometry, 16, 16, 1, EntityModelValidator.MAX_GEOMETRY_BYTES + 1, plan).orElseThrow());
        assertEquals("property-budget", EntityModelValidator.validate(entity, geometry, 16, 16, 1, 100, PropertyPlanner.plan(24 * 20, 24 * 20)).orElseThrow());
        JsonObject duplicate = geometry.deepCopy();
        var bones = duplicate.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject().getAsJsonArray("bones");
        bones.add(bones.get(0));
        assertEquals("duplicate-bone-name", EntityModelValidator.validate(entity, duplicate, 16, 16, 1, 100, plan).orElseThrow());
    }

    @Test
    void plannerCountsAndPacksTwentyFourBitsPerInteger() {
        PropertyPlanner.Plan small = PropertyPlanner.plan(3, 5);
        assertEquals(1 + 1 + 1 + 1 + 6 + 2 + 1, small.properties().size());
        assertTrue(small.fits());
        PropertyPlanner.Plan edge = PropertyPlanner.plan(24, 24);
        assertEquals(1, edge.animationInts());
        assertEquals(1, edge.boneInts());
        assertEquals(2, PropertyPlanner.plan(25, 24).animationInts());
        // 10 fixed + a + 2b: one animation int and 240 bones (b = 10) is 31 properties, 241 bones (b = 11) is 33
        PropertyPlanner.Plan full = PropertyPlanner.plan(1, 10 * 24);
        assertEquals(31, full.properties().size());
        assertTrue(full.fits());
        assertFalse(PropertyPlanner.plan(1, 10 * 24 + 1).fits());
        assertTrue(PropertyPlanner.plan(25, 10 * 24).fits() && PropertyPlanner.plan(25, 10 * 24).properties().size() == 32);
        // default of the bone mask: all bits of a partial last integer are set
        assertEquals((1 << 5) - 1, PropertyPlanner.plan(1, 29).properties().stream().filter(p -> p.name().equals("twilight:b1")).findFirst().orElseThrow().def());
        assertEquals((1 << 24) - 1, PropertyPlanner.plan(1, 29).properties().stream().filter(p -> p.name().equals("twilight:b0")).findFirst().orElseThrow().max());
    }

    @Test
    void boneBehaviourTableMatchesTheDocumentation() {
        assertEquals(BoneKind.HITBOX, BoneKind.of("Hitbox"));
        assertEquals(BoneKind.SHADOW, BoneKind.of("shadow"));
        assertEquals(BoneKind.MOUNT, BoneKind.of("mount"));
        assertEquals(BoneKind.MOUNT, BoneKind.of("seat_1"));
        assertEquals(BoneKind.NAMETAG, BoneKind.of("tag_name"));
        assertEquals(BoneKind.HEAD, BoneKind.of("h_head"));
        assertEquals(BoneKind.HEAD, BoneKind.of("hi_head"));
        assertEquals(BoneKind.NORMAL, BoneKind.of("head"));
        assertEquals(BoneKind.ITEM, BoneKind.of("ir_sword"));
        assertEquals(BoneKind.PLAYER_LIMB, BoneKind.of("prarm_arm"));
        assertEquals(BoneKind.MOUNT, BoneKind.of("p_seat2"));
        assertEquals(BoneKind.GHOST, BoneKind.of("g_x"));
        assertEquals(BoneKind.SUBHITBOX, BoneKind.of("b_leg"));
        assertEquals(BoneKind.SUBHITBOX, BoneKind.of("ob_leg"));
        assertEquals(BoneKind.SEGMENT, BoneKind.of("seg_arm"));
        assertEquals(BoneKind.Handling.DROP, BoneKind.NAMETAG.handling);
        assertEquals(BoneKind.Handling.FALLBACK, BoneKind.ITEM.handling);
        assertEquals(BoneKind.Handling.RENDER, BoneKind.HEAD.handling);
    }
}
