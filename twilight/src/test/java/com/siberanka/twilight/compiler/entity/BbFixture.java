/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.compiler.entity;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.util.Base64;

/** Synthetic Blockbench projects for the converter tests (no third-party models). */
final class BbFixture {
    private final JsonObject root = new JsonObject();
    private final JsonArray elements = new JsonArray(), outliner = new JsonArray(), textures = new JsonArray(), animations = new JsonArray();
    private int counter;

    BbFixture(int resolution) {
        root.add("meta", JsonParser.parseString("{\"format_version\":\"4.10\",\"model_format\":\"free\",\"box_uv\":false}"));
        root.addProperty("name", "fixture");
        root.add("resolution", JsonParser.parseString("{\"width\":" + resolution + ",\"height\":" + resolution + "}"));
        root.add("elements", elements);
        root.add("outliner", outliner);
        root.add("textures", textures);
        root.add("animations", animations);
    }

    static byte[] png(int width, int height) {
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < height; y++) for (int x = 0; x < width; x++) image.setRGB(x, y, 0xff000000 | (x * 7 << 16) | (y * 5 << 8) | 0x40);
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try {
            ImageIO.write(image, "png", out);
        } catch (java.io.IOException impossible) {
            throw new IllegalStateException(impossible);
        }
        return out.toByteArray();
    }

    BbFixture texture(int width, int height, int uvSize) {
        JsonObject t = new JsonObject();
        t.addProperty("name", "tex" + textures.size());
        t.addProperty("uv_width", uvSize);
        t.addProperty("uv_height", uvSize);
        t.addProperty("source", "data:image/png;base64," + Base64.getEncoder().encodeToString(png(width, height)));
        textures.add(t);
        return this;
    }

    /** A cube; {@code extra} is spliced into the element object (rotation, inflate, box_uv, ...). */
    String cube(double[] from, double[] to, int texture, String extra) {
        String uuid = "cube-" + counter++;
        StringBuilder faces = new StringBuilder();
        String[] names = {"north", "east", "south", "west", "up", "down"};
        for (int i = 0; i < names.length; i++) {
            faces.append(i == 0 ? "" : ",").append('"').append(names[i]).append("\":{\"uv\":[").append(i * 2).append(',').append(i)
                    .append(',').append(i * 2 + 2).append(',').append(i + 3).append("],\"texture\":").append(texture).append('}');
        }
        String json = "{\"name\":\"cube\",\"type\":\"cube\",\"uuid\":\"" + uuid + "\",\"from\":" + java.util.Arrays.toString(from)
                + ",\"to\":" + java.util.Arrays.toString(to) + ",\"origin\":[0,0,0],\"faces\":{" + faces + "}"
                + (extra.isEmpty() ? "" : "," + extra) + "}";
        elements.add(JsonParser.parseString(json));
        return uuid;
    }

    /** Adds an old-style nested group (as JSON text) to the outliner root. */
    BbFixture group(String json) {
        outliner.add(JsonParser.parseString(json));
        return this;
    }

    BbFixture rootCube(String uuid) {
        outliner.add(uuid);
        return this;
    }

    BbFixture animation(String json) {
        animations.add(JsonParser.parseString(json));
        return this;
    }

    JsonObject json() {
        return root;
    }

    byte[] bytes() {
        return new Gson().toJson(root).getBytes(StandardCharsets.UTF_8);
    }

    static String keyframe(String channel, double time, String x, String y, String z, String interpolation) {
        return "{\"channel\":\"" + channel + "\",\"time\":" + time + ",\"interpolation\":\"" + interpolation
                + "\",\"data_points\":[{\"x\":\"" + x + "\",\"y\":\"" + y + "\",\"z\":\"" + z + "\"}]}";
    }

    /** An animation with one animator keyed by the group uuid. */
    static String animation(String name, String loop, double length, String groupUuid, String... keyframes) {
        return "{\"name\":\"" + name + "\",\"loop\":\"" + loop + "\",\"length\":" + length + ",\"animators\":{\"" + groupUuid
                + "\":{\"name\":\"x\",\"type\":\"bone\",\"keyframes\":[" + String.join(",", keyframes) + "]}}}";
    }

    static String group(String uuid, String name, double[] origin, String children) {
        return "{\"uuid\":\"" + uuid + "\",\"name\":\"" + name + "\",\"origin\":" + java.util.Arrays.toString(origin)
                + ",\"rotation\":[0,0,0],\"children\":[" + children + "]}";
    }

    static String quoted(String uuid) {
        return '"' + uuid + '"';
    }
}
