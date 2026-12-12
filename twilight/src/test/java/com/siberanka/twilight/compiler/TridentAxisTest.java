/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.compiler;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class TridentAxisTest {
    private JsonObject model(String cubes) {
        return JsonParser.parseString("{\"minecraft:geometry\":[{\"bones\":[{\"name\":\"root\",\"cubes\":[" + cubes + "]}]}]}").getAsJsonObject();
    }

    private String cube(int x, int y, int z, int w, int h, int d) {
        return "{\"origin\":[" + x + "," + y + "," + z + "],\"size\":[" + w + "," + h + "," + d + "]}";
    }

    private JsonObject stack(boolean upsideDown) {
        return model(cube(0, 0, 0, 1, 2, 1) + "," + cube(0, 2, 0, 1, 2, 1) + ","
                + cube(0, 4, 0, 1, 2, 1) + "," + cube(-2, upsideDown ? -1 : 6, 0, 5, 1, 1));
    }

    private JsonObject sprite() {
        StringBuilder cubes = new StringBuilder();
        for (int i = 0; i < 16; i++) {
            if (i > 0) cubes.append(',');
            cubes.append(cube(i, i, 0, 1, 1, 1));
        }
        cubes.append(',').append(cube(13, 15, 0, 1, 1, 1));
        cubes.append(',').append(cube(15, 13, 0, 1, 1, 1));
        return model(cubes.toString());
    }

    @Test
    void verticalHead() {
        TridentAxis.Result r = TridentAxis.of(stack(false)).orElseThrow();
        assertEquals(0, r.zDegrees(), 1e-6);
        assertEquals(0, r.xDegrees(), 1e-6);
    }

    @Test
    void invertedHead() {
        TridentAxis.Result r = TridentAxis.of(stack(true)).orElseThrow();
        assertEquals(180, Math.abs(r.zDegrees()), 1e-6);
        assertEquals(0, r.xDegrees(), 1e-6);
    }

    @Test
    void diagonalSprite() {
        TridentAxis.Result r = TridentAxis.of(sprite()).orElseThrow();
        assertEquals(45, r.zDegrees(), 1e-3);
        assertEquals(0, r.xDegrees(), 1e-3);
        assertTrue(r.tip() > 0);
    }

    @Test
    void depthShaft() {
        StringBuilder cubes = new StringBuilder();
        for (int i = 0; i < 6; i++) {
            if (i > 0) cubes.append(',');
            cubes.append(cube(0, 0, i * 2, 1, 1, 2));
        }
        cubes.append(',').append(cube(-2, 0, 12, 5, 1, 1));
        TridentAxis.Result r = TridentAxis.of(model(cubes.toString())).orElseThrow();
        assertEquals(0, r.zDegrees(), 1e-3);
        assertEquals(-90, r.xDegrees(), 1e-3);
    }

    @Test
    void boneZRotationUsesBedrockSign() {
        JsonObject geometry = JsonParser.parseString("""
                {"minecraft:geometry":[{"bones":[{"name":"root","pivot":[0,0,0],"rotation":[0,0,45],"cubes":[
                {"origin":[-0.5,0,-0.5],"size":[1,2,1]},
                {"origin":[-0.5,2,-0.5],"size":[1,2,1]},
                {"origin":[-0.5,4,-0.5],"size":[1,2,1]},
                {"origin":[-2.5,6,-0.5],"size":[5,1,1]}]}]}]}
                """).getAsJsonObject();
        TridentAxis.Result r = TridentAxis.of(geometry).orElseThrow();
        // A right-handed -45 degree Z turn maps +Y to (+sqrt(2)/2,+sqrt(2)/2,0).
        assertEquals(45, r.zDegrees(), 1e-3);
        assertEquals(0, r.xDegrees(), 1e-3);
    }

    @Test
    void boneYRotationUsesBedrockSign() {
        JsonObject geometry = JsonParser.parseString("""
                {"minecraft:geometry":[{"bones":[{"name":"root","pivot":[0,0,0],"rotation":[0,90,0],"cubes":[
                {"origin":[-0.5,-0.5,0],"size":[1,1,2]},
                {"origin":[-0.5,-0.5,2],"size":[1,1,2]},
                {"origin":[-0.5,-0.5,4],"size":[1,1,2]},
                {"origin":[-0.5,-0.5,6],"size":[1,1,2]},
                {"origin":[-0.5,-0.5,8],"size":[1,1,2]},
                {"origin":[-0.5,-0.5,10],"size":[1,1,2]},
                {"origin":[-2.5,-0.5,12],"size":[5,1,1]}]}]}]}
                """).getAsJsonObject();
        TridentAxis.Result r = TridentAxis.of(geometry).orElseThrow();
        // A right-handed +90 degree Y turn maps +Z to (+1,0,0).
        assertEquals(90, r.zDegrees(), 1e-3);
        assertEquals(0, r.xDegrees(), 1e-3);
    }

    @Test
    void rotationDefinition() {
        TridentAxis.Result r = TridentAxis.of(sprite()).orElseThrow();
        double x = 1 / Math.sqrt(2);
        double y = 1 / Math.sqrt(2);
        double z = 0;
        double angleZ = Math.toRadians(r.zDegrees());
        double rotatedX = x * Math.cos(angleZ) - y * Math.sin(angleZ);
        double rotatedY = x * Math.sin(angleZ) + y * Math.cos(angleZ);
        double angleX = Math.toRadians(r.xDegrees());
        assertEquals(0, rotatedX, 1e-6);
        assertEquals(1, rotatedY * Math.cos(angleX) - z * Math.sin(angleX), 1e-6);
        assertEquals(0, rotatedY * Math.sin(angleX) + z * Math.cos(angleX), 1e-6);
    }

    @Test
    void emptyAndCycle() {
        assertTrue(TridentAxis.of(model("")).isEmpty());
        JsonObject cycle = JsonParser.parseString("{\"minecraft:geometry\":[{\"bones\":[{\"name\":\"a\",\"parent\":\"b\"},{\"name\":\"b\",\"parent\":\"a\"}]}]}").getAsJsonObject();
        assertTrue(TridentAxis.of(cycle).isEmpty());
    }

    @Test
    void centredOrigin() {
        JsonObject original = stack(false);
        JsonObject copy = TridentAxis.centred(original, TridentAxis.of(original).orElseThrow());
        var origin = copy.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject().getAsJsonArray("bones").get(0).getAsJsonObject().getAsJsonArray("cubes").get(0).getAsJsonObject().getAsJsonArray("origin");
        // Volumes 2, 2, 2 and 5 give centroid (0.5, 50.5/11, 0.5).
        assertEquals(-0.5, origin.get(0).getAsDouble(), 1e-6);
        assertEquals(-4.590909090909091, origin.get(1).getAsDouble(), 1e-6);
        assertEquals(-0.5, origin.get(2).getAsDouble(), 1e-6);
    }

    @Test
    void antiDiagonalSpriteIsNotLostByTheStartVector() {
        StringBuilder cubes = new StringBuilder();
        for (int i = 0; i < 16; i++) {
            cubes.append("{\"origin\":[").append(i).append(",").append(-i).append(",0],\"size\":[1,1,1]},");
        }
        cubes.append("{\"origin\":[13,-15,0],\"size\":[1,1,1]},{\"origin\":[15,-13,0],\"size\":[1,1,1]}");
        JsonObject geometry = JsonParser.parseString("{\"minecraft:geometry\":[{\"bones\":[{\"name\":\"root\",\"cubes\":["
                + cubes + "]}]}]}").getAsJsonObject();
        TridentAxis.Result result = TridentAxis.of(geometry).orElseThrow();
        // The head is at +x/-y, so the axis (1,-1,0)/sqrt 2 turns onto +Y by 135 degrees about Z.
        assertEquals(135.0, result.zDegrees(), 1e-3);
        assertEquals(0.0, result.xDegrees(), 1e-3);
    }
}
