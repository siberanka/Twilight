/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.compiler.entity;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.siberanka.twilight.compiler.PngImages;

import javax.imageio.ImageIO;
import java.awt.Graphics2D;
import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * Converts one ModelEngine blueprint or BetterModel model ({@code .bbmodel}) into the resources of one Bedrock custom
 * entity: geometry (one atlas texture), animations, one animation controller per once/hold animation, render controllers
 * (base and tinted), the client entity and a manifest entry that tells the runtime the property layout (W6 P0/P1).
 *
 * <p>A model that cannot be an entity (unsupported bone behaviour, limits) comes back as a {@link Result} with
 * {@code entity == false} and one reason: it stays in display mode. Nothing here throws for content problems.
 */
public final class EntityModelConverter {
    static final Gson JSON = new GsonBuilder().disableHtmlEscaping().create();
    private static final String[] FACES = {"north", "east", "south", "west", "up", "down"};

    public record Result(String id, String source, boolean entity, String reason, List<String> notices,
                         Map<String, byte[]> files, JsonObject manifest) {}

    private static final class Node {
        BbModel.Group group;
        String name;
        int parent = -1;
        BoneKind kind = BoneKind.NORMAL;
        List<BbModel.Cube> cubes = new ArrayList<>();
        int visibleBit = -1;
        JsonObject json;
    }

    private EntityModelConverter() {}

    /**
     * Rotated copies of texture regions. Bedrock cannot rotate a face's UV, so a face that Blockbench shows rotated by 90, 180
     * or 270 degrees samples a pre-rotated copy of its region, kept in a strip below the atlas.
     */
    static final class Patches {
        private record Key(int texture, int x, int y, int w, int h, boolean flipX, boolean flipY, int rotation) {}

        private final Map<Integer, BufferedImage> images;
        private final Map<Key, int[]> placed = new LinkedHashMap<>();
        private final int baseHeight;
        private int widthUsed, cursorX, cursorY, rowHeight;
        private static final int SHELF = 1024;

        Patches(Map<Integer, BufferedImage> images, int baseWidth, int baseHeight) {
            this.images = images;
            this.baseHeight = baseHeight;
            this.widthUsed = baseWidth;
        }

        int width() {
            return widthUsed;
        }

        int height() {
            return placed.isEmpty() ? baseHeight : baseHeight + cursorY + rowHeight;
        }

        /** @return {x, y, width, height} of the copy in atlas pixels, or null when the region is empty */
        int[] place(int texture, double[] uv, double sx, double sy, int rotation) {
            double x1 = uv[0] * sx, x2 = uv[2] * sx, y1 = uv[1] * sy, y2 = uv[3] * sy;
            int minX = (int) Math.floor(Math.min(x1, x2)), maxX = (int) Math.ceil(Math.max(x1, x2));
            int minY = (int) Math.floor(Math.min(y1, y2)), maxY = (int) Math.ceil(Math.max(y1, y2));
            int w = maxX - minX, h = maxY - minY;
            if (w <= 0 || h <= 0) return null;
            Key key = new Key(texture, minX, minY, w, h, x2 < x1, y2 < y1, rotation);
            int[] existing = placed.get(key);
            if (existing != null) return existing;
            int pw = rotation == 180 ? w : h, ph = rotation == 180 ? h : w;
            if (cursorX + pw > SHELF) {
                cursorX = 0;
                cursorY += rowHeight;
                rowHeight = 0;
            }
            int[] position = {cursorX, baseHeight + cursorY, pw, ph};
            cursorX += pw;
            rowHeight = Math.max(rowHeight, ph);
            widthUsed = Math.max(widthUsed, cursorX);
            placed.put(key, position);
            return position;
        }

        void draw(BufferedImage atlas) {
            for (Map.Entry<Key, int[]> e : placed.entrySet()) {
                Key k = e.getKey();
                int[] at = e.getValue();
                BufferedImage source = images.get(k.texture());
                for (int j = 0; j < at[3]; j++) {
                    for (int i = 0; i < at[2]; i++) {
                        int fx, fy;
                        switch (k.rotation()) {
                            case 90 -> { fx = j; fy = k.h() - 1 - i; }
                            case 180 -> { fx = k.w() - 1 - i; fy = k.h() - 1 - j; }
                            default -> { fx = k.w() - 1 - j; fy = i; }
                        }
                        int px = k.x() + (k.flipX() ? k.w() - 1 - fx : fx), py = k.y() + (k.flipY() ? k.h() - 1 - fy : fy);
                        px = Math.max(0, Math.min(source.getWidth() - 1, px));
                        py = Math.max(0, Math.min(source.getHeight() - 1, py));
                        atlas.setRGB(at[0] + i, at[1] + j, source.getRGB(px, py));
                    }
                }
            }
        }
    }

    /** @param namespace the backend pack's namespace (part of the id hash, so two backends never share ids) */
    public static Result convert(String namespace, String source, byte[] bbmodel) {
        String hash = hash(namespace + "\n" + source);
        String id = "twilight:m_" + hash;
        List<String> notices = new ArrayList<>();
        BbModel model;
        try {
            model = BbModel.parse(bbmodel);
            model.honorVisibility(!source.startsWith("modelengine/"));
        } catch (RuntimeException | StackOverflowError broken) {
            return fallback(id, source, "parse-error", notices);
        }
        if (!model.unsupported.isEmpty()) return fallback(id, source, model.unsupported.get(0), notices);
        // ModelEngine solves blueprint chains only since R4.2.0, so its runtime source decides whether to convert them.
        if (model.inverseKinematics && source.startsWith("bettermodel/")) return fallback(id, source, "inverse-kinematics", notices);
        try {
            return convertParsed(namespace, source, bbmodel, model, hash, id, notices);
        } catch (NumberFormatException invalidNumber) {
            return fallback(id, source, "invalid-model-number", notices);
        }
    }

    private static Result convertParsed(String namespace, String source, byte[] bbmodel, BbModel model,
                                        String hash, String id, List<String> notices) {
        // Bones in depth-first order; a bone that Blockbench does not export is skipped with its subtree.
        List<Node> nodes = new ArrayList<>();
        Set<String> used = new HashSet<>();
        String turn = unique("twilight_model", used);
        if (!model.rootCubes.isEmpty()) {
            Node root = new Node();
            root.name = unique("twilight_root", used);
            root.cubes.addAll(model.rootCubes);
            nodes.add(root);
        }
        for (BbModel.Group g : model.roots) {
            String reason = walk(g, -1, nodes, used, notices);
            if (reason != null) return fallback(id, source, reason, notices);
        }
        Map<BbModel.Group, Node> byGroup = new HashMap<>();
        for (Node n : nodes) if (n.group != null) byGroup.put(n.group, n);

        // Atlas of the textures the cubes use.
        Set<Integer> usedTextures = new java.util.TreeSet<>();
        int cubeCount = 0;
        for (Node n : nodes) {
            for (BbModel.Cube c : n.cubes) {
                if (!c.export) continue;
                if (++cubeCount > EntityModelValidator.MAX_CUBES) return fallback(id, source, "geometry-too-large", notices);
                for (BbModel.Face f : c.faces.values()) if (f.texture() >= 0 && f.texture() < model.textures.size()) usedTextures.add(f.texture());
            }
        }
        if (cubeCount == 0) return fallback(id, source, "no-geometry", notices);
        if (usedTextures.isEmpty()) return fallback(id, source, "texture-missing", notices);
        Map<Integer, BufferedImage> images = new LinkedHashMap<>();
        Map<Integer, int[]> placement = new HashMap<>();
        int atlasWidth = 0, atlasHeight = 0;
        for (int index : usedTextures) {
            BbModel.Texture t = model.textures.get(index);
            if (t.uvWidth() < 1 || t.uvHeight() < 1) return fallback(id, source, "invalid-model-number", notices);
            BufferedImage image = null;
            try {
                int side = EntityModelValidator.MAX_TEXTURE_SIDE;
                if (t.png() != null) image = PngImages.readBounded(t.png(), side, side - atlasHeight, (long) side * side);
            } catch (PngImages.TooLarge oversized) {
                return fallback(id, source, "texture-too-large", notices);
            } catch (java.io.IOException | RuntimeException ignored) {
                image = null;
            }
            if (image == null) return fallback(id, source, "texture-missing", notices);
            images.put(index, image);
            placement.put(index, new int[]{0, atlasHeight});
            atlasWidth = Math.max(atlasWidth, image.getWidth());
            atlasHeight += image.getHeight();
            if (atlasWidth > EntityModelValidator.MAX_TEXTURE_SIDE || atlasHeight > EntityModelValidator.MAX_TEXTURE_SIDE) {
                return fallback(id, source, "texture-too-large", notices);
            }
        }

        // Geometry. Faces Blockbench rotates get a rotated copy of their texture region below the atlas.
        Patches patches = new Patches(images, atlasWidth, atlasHeight);
        double[] extent = {0, 0};
        for (Node n : nodes) {
            JsonObject bone = new JsonObject();
            bone.addProperty("name", n.name);
            bone.addProperty("parent", n.parent >= 0 ? nodes.get(n.parent).name : turn);
            double[] origin = n.group == null ? new double[3] : n.group.origin;
            bone.add("pivot", vec(-origin[0], origin[1], origin[2]));
            if (n.group != null && (n.group.rotation[0] != 0 || n.group.rotation[1] != 0 || n.group.rotation[2] != 0)) {
                bone.add("rotation", vec(-n.group.rotation[0], -n.group.rotation[1], n.group.rotation[2]));
            }
            JsonArray cubes = new JsonArray();
            boolean mirror = n.group != null && n.group.mirrorUv;
            for (BbModel.Cube c : n.cubes) {
                if (!c.export) continue;
                JsonObject cube = cube(c, mirror, model, images, placement, extent, patches);
                if (cube == null) return fallback(id, source, "face-rotation", notices);
                cubes.add(cube);
            }
            if (!cubes.isEmpty()) {
                bone.add("cubes", cubes);
                n.visibleBit = -2;
            }
            n.json = bone;
        }
        int visible = 0;
        for (Node n : nodes) if (n.visibleBit == -2) n.visibleBit = visible++;
        atlasWidth = Math.max(atlasWidth, patches.width());
        atlasHeight = patches.height();
        if (atlasWidth > EntityModelValidator.MAX_TEXTURE_SIDE || atlasHeight > EntityModelValidator.MAX_TEXTURE_SIDE) {
            return fallback(id, source, "texture-too-large", notices);
        }
        JsonObject geometry = new JsonObject();
        geometry.addProperty("format_version", "1.12.0");
        JsonObject body = new JsonObject();
        JsonObject description = new JsonObject();
        description.addProperty("identifier", "geometry.tw_m_" + hash);
        description.addProperty("texture_width", atlasWidth);
        description.addProperty("texture_height", atlasHeight);
        double height = Math.max(1, Math.ceil(extent[1] / 16 * 1.5 + 1)), width = Math.max(2, Math.ceil(extent[0] / 16 * 3 + 1));
        description.addProperty("visible_bounds_width", width);
        description.addProperty("visible_bounds_height", height);
        description.add("visible_bounds_offset", vec(0, height / 2 - 0.5, 0));
        body.add("description", description);
        JsonArray boneArray = new JsonArray();
        JsonObject turnBone = new JsonObject();
        turnBone.addProperty("name", turn);
        turnBone.add("pivot", vec(0, 0, 0));
        boneArray.add(turnBone);
        nodes.forEach(n -> boneArray.add(n.json));
        body.add("bones", boneArray);
        JsonArray list = new JsonArray();
        list.add(body);
        geometry.add("minecraft:geometry", list);

        // Animations.
        Map<String, String> boneByKey = new LinkedHashMap<>();
        for (Map.Entry<String, BbModel.Group> e : model.groupsByUuid.entrySet()) {
            Node n = byGroup.get(e.getValue());
            if (n != null) boneByKey.put(e.getKey(), n.name);
        }
        List<JsonObject> kept = new ArrayList<>();
        List<BbModel.Animation> keptSource = new ArrayList<>();
        List<String> keptNames = new ArrayList<>();
        JsonArray animationManifest = new JsonArray();
        Set<String> animationNames = new HashSet<>();
        var animationBudget = new AnimationConverter.Budget();
        for (BbModel.Animation a : model.animations) {
            Map<String, String> targets = new LinkedHashMap<>();
            for (String key : a.channels.keySet()) {
                String bone = boneByKey.get(key);
                if (bone == null && a.names.containsKey(key) && model.groupsByName.containsKey(a.names.get(key))) {
                    Node n = byGroup.get(model.groupsByName.get(a.names.get(key)));
                    if (n != null) bone = n.name;
                }
                if (bone != null) targets.put(key, bone);
            }
            try {
                JsonObject converted = AnimationConverter.convert(a, targets, animationBudget);
                kept.add(converted);
                keptSource.add(a);
                keptNames.add(unique(sanitize(a.name), animationNames));
            } catch (AnimationConverter.Unsupported unsupported) {
                notices.add("animation '" + a.name + "': " + unsupported.getMessage());
                return fallback(id, source, unsupported.getMessage(), notices);
            }
        }

        int[] shown = new int[PropertyPlanner.ints(visible)];
        for (int i = 0; i < nodes.size(); i++) {
            Node n = nodes.get(i);
            if (n.visibleBit >= 0 && restVisible(nodes, i)) shown[n.visibleBit / PropertyPlanner.BITS] |= 1 << (n.visibleBit % PropertyPlanner.BITS);
        }
        PropertyPlanner.Plan plan = PropertyPlanner.plan(kept.size(), visible, shown);
        // The Bedrock property layout is part of the identity: a proxy's Geyser registers one definition per id for every backend,
        // so two backends whose blueprints at the same path differ never share an id (and so never a property layout).
        hash = hash(namespace + "\n" + source + "\n" + plan.json() + "\n" + hash(bbmodel));
        id = "twilight:m_" + hash;
        description.addProperty("identifier", "geometry.tw_m_" + hash);
        String stem = "tw_m_" + hash;
        JsonObject animationFile = new JsonObject();
        animationFile.addProperty("format_version", "1.10.0");
        JsonObject animationBodies = new JsonObject();
        JsonObject controllers = new JsonObject();
        JsonObject entityAnimations = new JsonObject();
        JsonArray animate = new JsonArray();
        for (int i = 0; i < kept.size(); i++) {
            String animationId = "animation." + stem + "." + keptNames.get(i);
            animationBodies.add(animationId, kept.get(i));
            String shortName = "a" + i;
            entityAnimations.addProperty(shortName, animationId);
            String loop = keptSource.get(i).loop;
            String condition = bit("twilight:a" + i / PropertyPlanner.BITS, i % PropertyPlanner.BITS);
            if (loop.equals("loop")) {
                JsonObject entry = new JsonObject();
                entry.addProperty(shortName, condition);
                animate.add(entry);
            } else {
                // Once and hold animations restart when their bit rises: a controller plays them while the bit is set.
                String controllerId = "controller.animation." + stem + ".c" + i;
                JsonObject idle = new JsonObject(), play = new JsonObject();
                idle.add("transitions", one("play", condition));
                JsonArray playing = new JsonArray();
                playing.add(shortName);
                play.add("animations", playing);
                play.add("transitions", one("idle", "!(" + condition + ")"));
                JsonObject states = new JsonObject();
                states.add("idle", idle);
                states.add("play", play);
                JsonObject controller = new JsonObject();
                controller.addProperty("initial_state", "idle");
                controller.add("states", states);
                controllers.add(controllerId, controller);
                entityAnimations.addProperty("c" + i, controllerId);
                animate.add("c" + i);
            }
            JsonObject manifestEntry = new JsonObject();
            manifestEntry.addProperty("name", keptSource.get(i).name);
            manifestEntry.addProperty("index", i);
            manifestEntry.addProperty("property", "twilight:a" + i / PropertyPlanner.BITS);
            manifestEntry.addProperty("bit", i % PropertyPlanner.BITS);
            manifestEntry.addProperty("loop", loop);
            manifestEntry.addProperty("length", kept.get(i).get("animation_length").getAsDouble());
            animationManifest.add(manifestEntry);
        }
        // Head bones follow the entity's head. The whole model turns around its origin while root bones retain their pivots for blueprint animations.
        JsonObject head = new JsonObject(), headBones = new JsonObject();
        for (Node n : nodes) {
            if (n.kind != BoneKind.HEAD) continue;
            JsonObject r = new JsonObject();
            r.add("rotation", strings("q.property('twilight:hx')", "q.property('twilight:hy')", "0"));
            headBones.add(n.name, r);
        }
        if (!headBones.isEmpty()) {
            head.addProperty("loop", true);
            head.add("bones", headBones);
            animationBodies.add("animation." + stem + ".head", head);
            entityAnimations.addProperty("head", "animation." + stem + ".head");
            animate.add("head");
        }
        JsonObject manual = new JsonObject(), manualBones = new JsonObject();
        JsonObject m = new JsonObject();
        m.add("rotation", strings("q.property('twilight:mrx')", "q.property('twilight:mry')", "q.property('twilight:mrz')"));
        m.add("position", strings("q.property('twilight:mpx')", "q.property('twilight:mpy')", "q.property('twilight:mpz')"));
        manualBones.add(turn, m);
        manual.addProperty("loop", true);
        manual.add("bones", manualBones);
        animationBodies.add("animation." + stem + ".manual", manual);
        entityAnimations.addProperty("manual", "animation." + stem + ".manual");
        animate.add("manual");
        animationFile.add("animations", animationBodies);

        // Render controllers: bones that are visible and not tinted, and bones that are visible and tinted (overlay).
        JsonObject base = renderController(nodes, false), tinted = renderController(nodes, true);
        JsonObject renderFile = new JsonObject();
        renderFile.addProperty("format_version", "1.8.0");
        JsonObject renderControllers = new JsonObject();
        renderControllers.add("controller.render." + stem, base);
        renderControllers.add("controller.render." + stem + "_tint", tinted);
        renderFile.add("render_controllers", renderControllers);

        JsonObject entity = new JsonObject();
        entity.addProperty("format_version", "1.10.0");
        JsonObject desc = new JsonObject();
        desc.addProperty("identifier", id);
        desc.add("materials", string("default", "entity_alphatest"));
        desc.add("textures", string("default", "textures/twilight/model/m_" + hash));
        desc.add("geometry", string("default", "geometry.tw_m_" + hash));
        desc.add("animations", entityAnimations);
        JsonObject scripts = new JsonObject();
        scripts.add("animate", animate);
        desc.add("scripts", scripts);
        JsonArray rcs = new JsonArray();
        rcs.add("controller.render." + stem);
        rcs.add("controller.render." + stem + "_tint");
        desc.add("render_controllers", rcs);
        JsonObject client = new JsonObject();
        client.add("description", desc);
        entity.add("minecraft:client_entity", client);

        byte[] geometryBytes = JSON.toJson(geometry).getBytes(StandardCharsets.UTF_8);
        var problem = EntityModelValidator.validate(entity, geometry, atlasWidth, atlasHeight, cubeCount, geometryBytes.length, plan);
        if (problem.isPresent()) return fallback(id, source, problem.get(), notices);

        Map<String, byte[]> files = new LinkedHashMap<>();
        files.put("entity/" + stem + ".entity.json", bytes(entity));
        files.put("models/entity/" + stem + ".geo.json", geometryBytes);
        files.put("animations/" + stem + ".animation.json", bytes(animationFile));
        if (controllers.size() > 0) {
            JsonObject controllerFile = new JsonObject();
            controllerFile.addProperty("format_version", "1.10.0");
            controllerFile.add("animation_controllers", controllers);
            files.put("animation_controllers/" + stem + ".ac.json", bytes(controllerFile));
        }
        files.put("render_controllers/" + stem + ".json", bytes(renderFile));
        files.put("textures/twilight/model/m_" + hash + ".png", atlas(images, placement, patches, atlasWidth, atlasHeight));

        JsonObject manifest = new JsonObject();
        manifest.addProperty("id", id);
        manifest.addProperty("source", source);
        manifest.addProperty("name", model.name);
        manifest.addProperty("mode", "entity");
        manifest.add("properties", plan.json());
        manifest.add("animations", animationManifest);
        JsonArray boneManifest = new JsonArray();
        for (int i = 0; i < nodes.size(); i++) {
            Node n = nodes.get(i);
            JsonObject b = new JsonObject();
            b.addProperty("name", n.group == null ? n.name : n.group.name);
            b.addProperty("bone", n.name);
            b.addProperty("parent", n.parent);
            b.addProperty("kind", n.kind.name().toLowerCase(Locale.ROOT));
            b.addProperty("bit", n.visibleBit);
            b.addProperty("visible", restVisible(nodes, i));
            JsonArray below = new JsonArray();
            for (int bit : descendantBits(nodes, i)) below.add(bit);
            b.add("bits", below);
            if (n.kind.handling == BoneKind.Handling.DROP && n.group != null) b.add("pivot", vec(-n.group.origin[0], n.group.origin[1], n.group.origin[2]));
            if (n.kind == BoneKind.HITBOX || n.kind == BoneKind.SHADOW) b.add("size", dropSize(n));
            boneManifest.add(b);
        }
        manifest.add("bones", boneManifest);
        JsonObject stats = new JsonObject();
        stats.addProperty("bones", nodes.size());
        stats.addProperty("visibleBones", visible);
        stats.addProperty("cubes", cubeCount);
        stats.addProperty("animations", kept.size());
        stats.addProperty("textureWidth", atlasWidth);
        stats.addProperty("textureHeight", atlasHeight);
        manifest.add("stats", stats);
        return new Result(id, source, true, null, List.copyOf(notices), files, manifest);
    }

    // ---- bones ----

    /** Whether the blueprint shows the bone at rest: the bone and every ancestor have Blockbench visibility on. */
    private static boolean restVisible(List<Node> nodes, int index) {
        for (int i = index; i >= 0; i = nodes.get(i).parent) {
            Node n = nodes.get(i);
            if (n.group != null && !n.group.visible) return false;
        }
        return true;
    }

    private static String walk(BbModel.Group g, int parent, List<Node> nodes, Set<String> used, List<String> notices) {
        if (!g.export) {
            notices.add("bone '" + g.name + "' is not exported by Blockbench and is skipped");
            return null;
        }
        if (nodes.size() >= EntityModelValidator.MAX_BONES) return "geometry-too-large";
        Node node = new Node();
        node.group = g;
        node.kind = BoneKind.of(g.name);
        if (node.kind.handling == BoneKind.Handling.FALLBACK) return node.kind.reason;
        node.name = unique(sanitize(g.name), used);
        node.parent = parent;
        if (node.kind.handling == BoneKind.Handling.RENDER) node.cubes.addAll(g.cubes);
        else if (!g.cubes.isEmpty()) {
            node.cubes.clear();
            notices.add("bone '" + g.name + "' is a " + node.kind.name().toLowerCase(Locale.ROOT) + " bone: its cubes are not drawn");
        }
        int index = nodes.size();
        nodes.add(node);
        for (BbModel.Group child : g.groups) {
            String reason = walk(child, index, nodes, used, notices);
            if (reason != null) return reason;
        }
        return null;
    }

    private static JsonArray dropSize(Node n) {
        double[] min = {Double.MAX_VALUE, Double.MAX_VALUE, Double.MAX_VALUE}, max = {-Double.MAX_VALUE, -Double.MAX_VALUE, -Double.MAX_VALUE};
        for (BbModel.Cube c : n.group.cubes) {
            for (int i = 0; i < 3; i++) {
                min[i] = Math.min(min[i], Math.min(c.from[i], c.to[i]));
                max[i] = Math.max(max[i], Math.max(c.from[i], c.to[i]));
            }
        }
        JsonArray size = new JsonArray();
        for (int i = 0; i < 3; i++) size.add(n.group.cubes.isEmpty() ? 0 : AnimationConverter.round(max[i] - min[i]));
        return size;
    }

    private static List<Integer> descendantBits(List<Node> nodes, int index) {
        List<Integer> bits = new ArrayList<>();
        for (int i = index; i < nodes.size(); i++) {
            int p = i;
            while (p >= 0 && p != index) p = nodes.get(p).parent;
            if (p == index && nodes.get(i).visibleBit >= 0) bits.add(nodes.get(i).visibleBit);
        }
        return bits;
    }

    // ---- cubes ----

    private static JsonObject cube(BbModel.Cube c, boolean groupMirror, BbModel model, Map<Integer, BufferedImage> images,
                                   Map<Integer, int[]> placement, double[] extent, Patches patches) {
        double[] size = {c.to[0] - c.from[0], c.to[1] - c.from[1], c.to[2] - c.from[2]};
        JsonObject out = new JsonObject();
        out.add("origin", vec(-c.to[0], c.from[1], c.from[2]));
        out.add("size", vec(size[0], size[1], size[2]));
        if (c.inflate != 0) out.addProperty("inflate", AnimationConverter.round(c.inflate));
        if (c.rotation[0] != 0 || c.rotation[1] != 0 || c.rotation[2] != 0) {
            out.add("pivot", vec(-c.origin[0], c.origin[1], c.origin[2]));
            out.add("rotation", vec(-c.rotation[0], -c.rotation[1], c.rotation[2]));
        }
        extent[0] = Math.max(extent[0], Math.max(Math.abs(c.from[0]), Math.max(Math.abs(c.to[0]), Math.max(Math.abs(c.from[2]), Math.abs(c.to[2])))));
        extent[1] = Math.max(extent[1], Math.max(c.from[1], c.to[1]));
        Map<String, double[]> uvs = new LinkedHashMap<>();
        Map<String, Integer> textures = new LinkedHashMap<>();
        Map<String, Integer> rotations = new LinkedHashMap<>();
        if (c.boxUv) {
            boolean mirror = c.mirrorUv || groupMirror;
            double u = c.uvOffset[0], v = c.uvOffset[1], w = Math.abs(size[0]), h = Math.abs(size[1]), d = Math.abs(size[2]);
            Map<String, double[]> box = new LinkedHashMap<>();
            box.put("north", new double[]{u + d, v + d, u + d + w, v + d + h});
            box.put("east", new double[]{u, v + d, u + d, v + d + h});
            box.put("south", new double[]{u + 2 * d + w, v + d, u + 2 * d + 2 * w, v + d + h});
            box.put("west", new double[]{u + d + w, v + d, u + 2 * d + w, v + d + h});
            box.put("up", new double[]{u + d, v, u + d + w, v + d});
            box.put("down", new double[]{u + d + w, v + d, u + d + 2 * w, v});
            int texture = c.faces.values().stream().mapToInt(BbModel.Face::texture).filter(images::containsKey).findFirst().orElse(-1);
            for (String face : FACES) {
                double[] uv = box.get(face).clone();
                if (mirror) {
                    double t = uv[0];
                    uv[0] = uv[2];
                    uv[2] = t;
                }
                String target = mirror && face.equals("east") ? "west" : mirror && face.equals("west") ? "east" : face;
                BbModel.Face source = c.faces.get(face);
                int tex = source != null && images.containsKey(source.texture()) ? source.texture() : texture;
                if (tex < 0) continue;
                uvs.put(target, uv);
                textures.put(target, tex);
            }
        } else {
            for (Map.Entry<String, BbModel.Face> f : c.faces.entrySet()) {
                BbModel.Face face = f.getValue();
                if (face.texture() < 0 || face.texture() >= model.textures.size()) continue;
                if (face.rotation() != 0 && (face.rotation() % 90 != 0 || face.rotation() < 0 || face.rotation() > 270)) return null;
                uvs.put(f.getKey(), face.uv());
                textures.put(f.getKey(), face.texture());
                rotations.put(f.getKey(), face.rotation());
            }
        }
        JsonObject faces = new JsonObject();
        for (String face : FACES) {
            if (!uvs.containsKey(face)) continue;
            int texture = textures.get(face);
            BbModel.Texture t = model.textures.get(texture);
            BufferedImage image = images.get(texture);
            double sx = (double) image.getWidth() / t.uvWidth(), sy = (double) image.getHeight() / t.uvHeight();
            int[] at = placement.get(texture);
            double[] uv = uvs.get(face);
            JsonObject f = new JsonObject();
            // Blockbench's east/west are Bedrock's west/east once x is mirrored.
            String bedrockFace = face.equals("east") ? "west" : face.equals("west") ? "east" : face;
            int rotation = rotations.getOrDefault(face, 0);
            int[] patch = rotation == 0 ? null : patches.place(texture, uv, sx, sy, rotation);
            if (patch != null) {
                f.add("uv", vec2(patch[0], patch[1]));
                f.add("uv_size", vec2(patch[2], patch[3]));
            } else {
                f.add("uv", vec2(at[0] + uv[0] * sx, at[1] + uv[1] * sy));
                f.add("uv_size", vec2((uv[2] - uv[0]) * sx, (uv[3] - uv[1]) * sy));
            }
            faces.add(bedrockFace, f);
        }
        out.add("uv", faces);
        return out;
    }

    // ---- molang and json helpers ----

    static String bit(String property, int bit) {
        if (bit == 0) return "math.mod(q.property('" + property + "'),2)>=1";
        return "math.mod(math.floor(q.property('" + property + "')/" + (1 << bit) + "),2)>=1";
    }

    private static JsonObject renderController(List<Node> nodes, boolean tinted) {
        JsonObject rc = new JsonObject();
        rc.addProperty("geometry", "Geometry.default");
        JsonArray materials = new JsonArray();
        materials.add(string("*", "Material.default"));
        rc.add("materials", materials);
        JsonArray textures = new JsonArray();
        textures.add("Texture.default");
        rc.add("textures", textures);
        JsonArray parts = new JsonArray();
        for (Node n : nodes) {
            if (n.visibleBit < 0) continue;
            String visibility = bit("twilight:b" + n.visibleBit / PropertyPlanner.BITS, n.visibleBit % PropertyPlanner.BITS);
            String mask = bit("twilight:t" + n.visibleBit / PropertyPlanner.BITS, n.visibleBit % PropertyPlanner.BITS);
            parts.add(string(n.name, "(" + visibility + ")&&" + (tinted ? "(" + mask + ")" : "!(" + mask + ")")));
        }
        rc.add("part_visibility", parts);
        if (tinted) {
            String t = "q.property('twilight:tint')";
            // An overlay, not a multiply: tried on Bedrock 1.21.x, `color` with the material entity_alphatest_change_color had no
            // effect on these models (W6 P2c), so a Java multiply tint reads brighter here (documented limit).
            JsonObject overlay = new JsonObject();
            overlay.addProperty("r", "math.mod(math.floor(" + t + "/262144),64)/63");
            overlay.addProperty("g", "math.mod(math.floor(" + t + "/4096),64)/63");
            overlay.addProperty("b", "math.mod(math.floor(" + t + "/64),64)/63");
            overlay.addProperty("a", "math.mod(" + t + ",64)/63");
            rc.add("overlay_color", overlay);
        }
        JsonObject hurt = new JsonObject();
        hurt.addProperty("r", 1);
        hurt.addProperty("g", 0);
        hurt.addProperty("b", 0);
        hurt.addProperty("a", 0.6);
        rc.add("is_hurt_color", hurt);
        return rc;
    }

    private static JsonArray one(String target, String condition) {
        JsonArray list = new JsonArray();
        list.add(string(target, condition));
        return list;
    }

    private static JsonObject string(String key, String value) {
        JsonObject o = new JsonObject();
        o.addProperty(key, value);
        return o;
    }

    private static JsonArray strings(String... values) {
        JsonArray a = new JsonArray();
        for (String v : values) a.add(v);
        return a;
    }

    private static JsonArray vec(double x, double y, double z) {
        JsonArray a = new JsonArray();
        a.add(AnimationConverter.round(x));
        a.add(AnimationConverter.round(y));
        a.add(AnimationConverter.round(z));
        return a;
    }

    private static JsonArray vec2(double x, double y) {
        JsonArray a = new JsonArray();
        a.add(AnimationConverter.round(x));
        a.add(AnimationConverter.round(y));
        return a;
    }

    private static byte[] bytes(JsonObject o) {
        return JSON.toJson(o).getBytes(StandardCharsets.UTF_8);
    }

    private static byte[] atlas(Map<Integer, BufferedImage> images, Map<Integer, int[]> placement, Patches patches, int width, int height) {
        BufferedImage out = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = out.createGraphics();
        for (Map.Entry<Integer, BufferedImage> e : images.entrySet()) g.drawImage(e.getValue(), placement.get(e.getKey())[0], placement.get(e.getKey())[1], null);
        g.dispose();
        patches.draw(out);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try {
            ImageIO.write(out, "png", bytes);
        } catch (java.io.IOException impossible) {
            throw new IllegalStateException(impossible);
        }
        return bytes.toByteArray();
    }

    static String sanitize(String name) {
        String s = name.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_]", "_");
        return s.isEmpty() ? "bone" : s;
    }

    private static String unique(String base, Set<String> used) {
        String name = base;
        for (int i = 2; !used.add(name); i++) name = base + "_" + i;
        return name;
    }

    static String hash(String text) {
        return hash(text.getBytes(StandardCharsets.UTF_8));
    }

    private static String hash(byte[] content) {
        try {
            byte[] digest = MessageDigest.getInstance("SHA-256").digest(content);
            return java.util.HexFormat.of().formatHex(digest, 0, 16);
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    static Result unreadable(String namespace, String source) {
        return fallback("twilight:m_" + hash(namespace + "\n" + source), source, "unreadable", List.of());
    }

    private static Result fallback(String id, String source, String reason, List<String> notices) {
        JsonObject manifest = new JsonObject();
        manifest.addProperty("id", id);
        manifest.addProperty("source", source);
        manifest.addProperty("mode", "display");
        manifest.addProperty("reason", reason);
        return new Result(id, source, false, reason, List.copyOf(notices), Map.of(), manifest);
    }
}
