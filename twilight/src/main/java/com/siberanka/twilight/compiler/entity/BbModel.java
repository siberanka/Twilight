/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.compiler.entity;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;

import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * The parts of a Blockbench project ({@code .bbmodel}) that ModelEngine and BetterModel models use: the outliner
 * (old nested objects and the 5.0 style with a separate {@code groups} list), cubes, textures (embedded base64) and
 * animations. Read-only; anything the converter cannot express is recorded in {@link #unsupported} instead of throwing.
 */
public final class BbModel {
    public record Texture(int index, String name, int uvWidth, int uvHeight, byte[] png) {}

    public record Face(double[] uv, int texture, int rotation) {}

    public static final class Cube {
        public String uuid, name;
        public double[] from = new double[3], to = new double[3], origin = new double[3], rotation = new double[3];
        public double inflate;
        public boolean boxUv, mirrorUv, export = true, hidden;
        public double[] uvOffset = new double[2];
        public final Map<String, Face> faces = new LinkedHashMap<>();
        /** The group that holds it (null: model root). */
        public Group parent;
    }

    public static final class Group {
        public String uuid, name;
        public double[] origin = new double[3], rotation = new double[3];
        public boolean export = true, mirrorUv, visible = true;
        public final List<Group> groups = new ArrayList<>();
        public final List<Cube> cubes = new ArrayList<>();
        public Group parent;
    }

    /** One keyframe of one channel; {@code values} are null when any component is an expression. */
    public record Keyframe(String channel, double time, double[] values, String interpolation,
                           double[] bezierLeftTime, double[] bezierLeftValue, double[] bezierRightTime, double[] bezierRightValue) {}

    public static final class Animation {
        public String name, loop = "once";
        public double length;
        /** Group key (uuid, or name for old files) -> channel -> keyframes sorted by time. */
        public final Map<String, Map<String, List<Keyframe>>> channels = new LinkedHashMap<>();
        public boolean expressions;
        /** Group key -> the animator's own name (old files key animators by uuid and name the bone inside). */
        public final Map<String, String> names = new LinkedHashMap<>();
    }

    public String name = "model";
    public int resolutionWidth = 16, resolutionHeight = 16;
    public final List<Texture> textures = new ArrayList<>();
    public final List<Group> roots = new ArrayList<>();
    /** Cubes outside every group. */
    public final List<Cube> rootCubes = new ArrayList<>();
    public final List<Animation> animations = new ArrayList<>();
    public final Map<String, Group> groupsByUuid = new LinkedHashMap<>();
    public final Map<String, Group> groupsByName = new LinkedHashMap<>();
    /** What was read but cannot be converted (mesh elements, ...): reasons, in order of appearance. */
    public final List<String> unsupported = new ArrayList<>();
    /** Whether an element defines an inverse kinematics chain. */
    public boolean inverseKinematics;
    public boolean boxUvDefault;

    /**
     * Blockbench's eye icon (cube and group "visibility"). BetterModel starts those bones hidden; ModelEngine ignores it (verified on a
     * Java client: a bear's honeycomb and fish bones, hidden in the .bbmodel, show), so for ModelEngine every bone and cube counts.
     */
    public void honorVisibility(boolean honor) {
        List<Group> stack = new ArrayList<>(roots);
        List<Cube> cubes = new ArrayList<>(rootCubes);
        while (!stack.isEmpty()) {
            Group g = stack.remove(stack.size() - 1);
            if (!honor) g.visible = true;
            cubes.addAll(g.cubes);
            stack.addAll(g.groups);
        }
        if (honor) for (Cube c : cubes) if (c.hidden) c.export = false;
    }

    public static BbModel parse(byte[] bytes) {
        JsonObject root = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject();
        BbModel model = new BbModel();
        model.name = str(root, "name", "model");
        JsonObject meta = root.has("meta") && root.get("meta").isJsonObject() ? root.getAsJsonObject("meta") : new JsonObject();
        model.boxUvDefault = meta.has("box_uv") && meta.get("box_uv").getAsBoolean();
        if (root.has("resolution") && root.get("resolution").isJsonObject()) {
            model.resolutionWidth = Math.max(1, (int) num(root.getAsJsonObject("resolution"), "width", 16));
            model.resolutionHeight = Math.max(1, (int) num(root.getAsJsonObject("resolution"), "height", 16));
        }
        int index = 0;
        for (JsonElement entry : array(root, "textures")) {
            JsonObject t = entry.getAsJsonObject();
            String source = str(t, "source", "");
            byte[] png = null;
            int comma = source.indexOf("base64,");
            if (source.startsWith("data:") && comma > 0) {
                try {
                    png = Base64.getMimeDecoder().decode(source.substring(comma + 7));
                } catch (IllegalArgumentException ignored) {
                    png = null;
                }
            }
            model.textures.add(new Texture(index++, str(t, "name", "texture"),
                    (int) num(t, "uv_width", model.resolutionWidth), (int) num(t, "uv_height", model.resolutionHeight), png));
        }
        Map<String, Cube> cubes = new LinkedHashMap<>();
        for (JsonElement entry : array(root, "elements")) {
            JsonObject e = entry.getAsJsonObject();
            String type = str(e, "type", "cube");
            if (!type.equals("cube")) {
                if (type.equals("mesh")) model.unsupported.add("mesh-element");
                if (type.equals("null_object") && !str(e, "ik_target", "").isBlank()) model.inverseKinematics = true;
                continue;
            }
            Cube cube = new Cube();
            cube.uuid = str(e, "uuid", "c" + cubes.size());
            cube.name = str(e, "name", "cube");
            cube.from = vec(e, "from", 3, 0);
            cube.to = vec(e, "to", 3, 0);
            cube.origin = vec(e, "origin", 3, 0);
            cube.rotation = vec(e, "rotation", 3, 0);
            cube.inflate = num(e, "inflate", 0);
            cube.boxUv = e.has("box_uv") ? e.get("box_uv").getAsBoolean() : model.boxUvDefault;
            cube.mirrorUv = e.has("mirror_uv") && e.get("mirror_uv").getAsBoolean();
            cube.uvOffset = vec(e, "uv_offset", 2, 0);
            cube.export = !e.has("export") || e.get("export").getAsBoolean();
            cube.hidden = e.has("visibility") && !e.get("visibility").getAsBoolean();
            if (e.has("faces") && e.get("faces").isJsonObject()) {
                for (Map.Entry<String, JsonElement> face : e.getAsJsonObject("faces").entrySet()) {
                    JsonObject f = face.getValue().getAsJsonObject();
                    int texture = -1;
                    if (f.has("texture") && f.get("texture").isJsonPrimitive() && f.get("texture").getAsJsonPrimitive().isNumber()) {
                        texture = f.get("texture").getAsInt();
                    }
                    cube.faces.put(face.getKey().toLowerCase(Locale.ROOT), new Face(vec(f, "uv", 4, 0), texture, (int) num(f, "rotation", 0)));
                }
            }
            cubes.put(cube.uuid, cube);
        }
        Map<String, JsonObject> details = new LinkedHashMap<>();
        for (JsonElement entry : array(root, "groups")) {
            if (entry.isJsonObject() && entry.getAsJsonObject().has("uuid")) details.put(entry.getAsJsonObject().get("uuid").getAsString(), entry.getAsJsonObject());
        }
        for (JsonElement node : array(root, "outliner")) {
            if (node.isJsonPrimitive()) {
                Cube cube = cubes.get(node.getAsString());
                if (cube != null) model.rootCubes.add(cube);
            } else if (node.isJsonObject()) {
                Group group = model.group(node.getAsJsonObject(), details, cubes, null, 0);
                if (group != null) model.roots.add(group);
            }
        }
        for (JsonElement entry : array(root, "animations")) {
            if (entry.isJsonObject()) model.animations.add(animation(entry.getAsJsonObject(), legacyKeyframes(str(meta, "format_version", ""))));
        }
        return model;
    }

    private Group group(JsonObject node, Map<String, JsonObject> details, Map<String, Cube> cubes, Group parent, int depth) {
        if (depth > 64) {
            unsupported.add("outliner-too-deep");
            return null;
        }
        String uuid = str(node, "uuid", null);
        if (uuid != null && groupsByUuid.containsKey(uuid)) {
            unsupported.add("reused-outliner-group");
            return null;
        }
        JsonObject source = node;
        if (uuid != null && details.containsKey(uuid)) {
            source = new JsonObject();
            for (Map.Entry<String, JsonElement> e : details.get(uuid).entrySet()) source.add(e.getKey(), e.getValue());
            for (Map.Entry<String, JsonElement> e : node.entrySet()) if (!source.has(e.getKey()) || e.getKey().equals("children")) source.add(e.getKey(), e.getValue());
        }
        // Locators and null objects have no geometry.
        if (!source.has("children") && !source.has("origin") && !source.has("name")) return null;
        Group group = new Group();
        group.uuid = uuid == null ? "g" + groupsByUuid.size() : uuid;
        if (uuid == null) {
            while (groupsByUuid.containsKey(group.uuid) || details.containsKey(group.uuid)) group.uuid += "_";
        }
        group.name = str(source, "name", "bone");
        group.origin = vec(source, "origin", 3, 0);
        group.rotation = vec(source, "rotation", 3, 0);
        group.export = !source.has("export") || source.get("export").getAsBoolean();
        group.visible = !source.has("visibility") || source.get("visibility").getAsBoolean();
        group.mirrorUv = source.has("mirror_uv") && source.get("mirror_uv").getAsBoolean();
        group.parent = parent;
        groupsByUuid.put(group.uuid, group);
        groupsByName.putIfAbsent(group.name, group);
        for (JsonElement child : array(source, "children")) {
            if (child.isJsonPrimitive()) {
                Cube cube = cubes.get(child.getAsString());
                if (cube != null) {
                    cube.parent = group;
                    group.cubes.add(cube);
                }
            } else if (child.isJsonObject()) {
                Group sub = group(child.getAsJsonObject(), details, cubes, group, depth + 1);
                if (sub != null) group.groups.add(sub);
            }
        }
        return group;
    }

    /**
     * Blockbench 5 changed the sign of animation keyframes: files up to 4.x store rotation as (-x, -y, z) and position as (-x, y, z)
     * of what 5.x stores. Everything here uses the 5.x signs. ModelEngine and BetterModel tell the two apart by the major version too.
     */
    static boolean legacyKeyframes(String formatVersion) {
        try {
            return Integer.parseInt(formatVersion.split("\\.", 2)[0].trim()) < 5;
        } catch (NumberFormatException unknown) {
            return true;
        }
    }

    private static double[] upgrade(String channel, double[] v, boolean legacy) {
        if (!legacy || channel.equals("scale")) return v;
        return new double[]{-v[0], channel.equals("rotation") ? -v[1] : v[1], v[2]};
    }

    private static Animation animation(JsonObject a, boolean legacy) {
        Animation animation = new Animation();
        animation.name = str(a, "name", "animation");
        animation.loop = str(a, "loop", "once").toLowerCase(Locale.ROOT);
        animation.length = num(a, "length", 0);
        if (a.has("animators") && a.get("animators").isJsonObject()) {
            for (Map.Entry<String, JsonElement> animator : a.getAsJsonObject("animators").entrySet()) {
                JsonObject body = animator.getValue().getAsJsonObject();
                if (!str(body, "type", "bone").equals("bone")) continue;
                Map<String, List<Keyframe>> channels = new LinkedHashMap<>();
                for (JsonElement kf : array(body, "keyframes")) {
                    JsonObject k = kf.getAsJsonObject();
                    String channel = str(k, "channel", "");
                    if (!channel.equals("rotation") && !channel.equals("position") && !channel.equals("scale")) continue;
                    JsonArray points = array(k, "data_points");
                    if (points.isEmpty()) continue;
                    JsonObject p = points.get(0).getAsJsonObject();
                    double[] values = new double[3];
                    boolean numeric = true;
                    String[] keys = {"x", "y", "z"};
                    for (int i = 0; i < 3; i++) {
                        String text = p.has(keys[i]) ? p.get(keys[i]).getAsString().trim() : "";
                        if (text.isEmpty()) continue;
                        try {
                            values[i] = Double.parseDouble(text);
                        } catch (NumberFormatException expression) {
                            numeric = false;
                        }
                    }
                    if (!numeric) animation.expressions = true;
                    channels.computeIfAbsent(channel, c -> new ArrayList<>()).add(new Keyframe(channel, num(k, "time", 0),
                            numeric ? upgrade(channel, values, legacy) : null, str(k, "interpolation", "linear").toLowerCase(Locale.ROOT),
                            vec(k, "bezier_left_time", 3, -0.1), upgrade(channel, vec(k, "bezier_left_value", 3, 0), legacy),
                            vec(k, "bezier_right_time", 3, 0.1), upgrade(channel, vec(k, "bezier_right_value", 3, 0), legacy)));
                }
                channels.values().forEach(list -> list.sort(java.util.Comparator.comparingDouble(Keyframe::time)));
                if (!channels.isEmpty()) {
                    String key = animator.getKey();
                    animation.channels.put(key, channels);
                    String named = str(body, "name", null);
                    if (named != null) animation.names.put(key, named);
                }
            }
        }
        return animation;
    }

    private static JsonArray array(JsonObject o, String key) {
        return o.has(key) && o.get(key).isJsonArray() ? o.getAsJsonArray(key) : new JsonArray();
    }

    private static String str(JsonObject o, String key, String fallback) {
        return o.has(key) && o.get(key).isJsonPrimitive() ? o.get(key).getAsString() : fallback;
    }

    private static double num(JsonObject o, String key, double fallback) {
        if (!o.has(key) || !o.get(key).isJsonPrimitive()) return fallback;
        try {
            return o.get(key).getAsDouble();
        } catch (NumberFormatException bad) {
            return fallback;
        }
    }

    private static double[] vec(JsonObject o, String key, int size, double fallback) {
        double[] out = new double[size];
        java.util.Arrays.fill(out, fallback);
        if (o.has(key) && o.get(key).isJsonArray()) {
            JsonArray list = o.getAsJsonArray(key);
            for (int i = 0; i < size && i < list.size(); i++) {
                try {
                    out[i] = list.get(i).getAsDouble();
                } catch (RuntimeException ignored) {
                    out[i] = fallback;
                }
            }
        }
        return out;
    }
}
