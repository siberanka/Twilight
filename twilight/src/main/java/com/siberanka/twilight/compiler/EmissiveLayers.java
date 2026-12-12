/* Copyright (c) 2026 siberanka. Twilight License, see LICENSE. */
package com.siberanka.twilight.compiler;

import com.google.gson.*;
import com.siberanka.twilight.source.ResourceIndex;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.*;
import java.util.List;

/** Encodes static companion pixels in an ordinary held item's emissive texture. */
final class EmissiveLayers {
    /**
     * Alpha of a glowing pixel. Bedrock's entity_emissive_alpha cuts out alpha 0, lights alpha 255 normally and
     * makes the values in between glow, the lower the stronger; 26 kept 95% of the daylight brightness at midnight.
     */
    private static final int GLOW_ALPHA = 26;

    private EmissiveLayers() {}

    static void apply(ResourceIndex resources, VanillaAssetCache vanilla, String safe, TextureSet atlas,
                      Set<String> sprites, JsonObject attachable, Map<String, byte[]> files,
                      List<String> notices) throws IOException {
        Map<String, String> companions = companions(resources, sprites);
        if (companions.isEmpty()) return;
        for (String companion : companions.values()) {
            if (atlas.animation() != null || TextureSet.animatedSprite(resources, companion, vanilla) != null) {
                notices.add(companions.values().iterator().next()
                        + ": emissive glow is not available for animated textures; the item is shown without glow");
                return;
            }
        }
        if ((long) atlas.width() * atlas.height() > TextureAnimation.MAX_PIXELS / 2) {
            throw new IOException("emissive atlas exceeds pixel budget");
        }
        BufferedImage mask = new BufferedImage(atlas.width(), atlas.height(), BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = mask.createGraphics();
        try {
            graphics.setComposite(AlphaComposite.Src);
            for (var entry : companions.entrySet()) {
                TextureSet.Region region = atlas.region(entry.getKey());
                BufferedImage frame = TextureSet.frame(resources, entry.getValue(), vanilla);
                if (Math.abs(frame.getWidth() * (double) region.height() / frame.getHeight() - region.width()) > 1.5) {
                    notices.add(entry.getValue() + ": emissive mask aspect does not match its base texture");
                    continue;
                }
                graphics.drawImage(resize(frame, region.width(), region.height()), region.x(), region.y(), null);
            }
        } finally {
            graphics.dispose();
        }
        JsonObject description = attachable.getAsJsonObject("minecraft:attachable").getAsJsonObject("description");
        JsonArray refs = description.getAsJsonArray("render_controllers");
        int baseIndex = -1;
        String baseName = null;
        String baseCondition = null;
        int count = 0;
        for (int i = 0; i < refs.size(); i++) {
            JsonElement ref = refs.get(i);
            if (ref.isJsonPrimitive()) {
                baseIndex = i;
                baseName = ref.getAsString();
                baseCondition = null;
                count++;
            } else {
                for (var entry : ref.getAsJsonObject().entrySet()) {
                    if (entry.getKey().endsWith("_ot") || entry.getKey().endsWith("_of")) continue;
                    baseIndex = i;
                    baseName = entry.getKey();
                    baseCondition = entry.getValue().getAsString();
                    count++;
                }
            }
        }
        if (count != 1) {
            notices.add(safe + ": emissive glow skipped: unexpected render controllers");
            return;
        }
        boolean glows = false;
        for (int y = 0; y < atlas.height() && !glows; y++) {
            for (int x = 0; x < atlas.width() && !glows; x++) {
                glows = (mask.getRGB(x, y) >>> 24) >= 128;
            }
        }
        if (!glows) return; // no usable companion pixel: the item keeps its ordinary look
        BufferedImage encoded = new BufferedImage(atlas.width(), atlas.height(), BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < atlas.height(); y++) {
            for (int x = 0; x < atlas.width(); x++) {
                int base = atlas.image().getRGB(x, y);
                int glow = mask.getRGB(x, y);
                int pixel = (glow >>> 24) >= 128
                        ? (GLOW_ALPHA << 24) | (glow & 0xffffff)
                        : (((base >>> 24) >= 128 ? 255 : 0) << 24) | (base & 0xffffff);
                encoded.setRGB(x, y, pixel);
            }
        }
        description.getAsJsonObject("materials").addProperty("twilight_emissive", "entity_emissive_alpha");
        description.getAsJsonObject("textures").addProperty("twilight_emissive", store(encoded, files));
        String id = "controller.render.twilight." + safe + "_em";
        JsonObject controller = new JsonObject();
        controller.addProperty("geometry", "Geometry.default");
        JsonObject material = new JsonObject();
        material.addProperty("*", "Material.twilight_emissive");
        JsonArray materials = new JsonArray();
        materials.add(material);
        controller.add("materials", materials);
        JsonArray textures = new JsonArray();
        textures.add("Texture.twilight_emissive");
        controller.add("textures", textures);
        JsonObject definitions = new JsonObject();
        definitions.add(id, controller);
        JsonObject root = new JsonObject();
        root.addProperty("format_version", "1.8.0");
        root.add("render_controllers", definitions);
        files.put("render_controllers/" + safe + "_em.json", BedrockPackCompiler.jsonBytes(root));
        JsonObject base = refs.get(baseIndex).isJsonObject() ? refs.get(baseIndex).getAsJsonObject().deepCopy() : new JsonObject();
        String prefix = baseCondition == null ? "" : "(" + baseCondition + ") && ";
        base.addProperty(baseName, prefix + "variable.is_enchanted");
        refs.set(baseIndex, base);
        JsonObject emissive = new JsonObject();
        emissive.addProperty(id, prefix + "!variable.is_enchanted");
        refs.add(emissive);
    }

    static void unsupported(ResourceIndex resources, Set<String> sprites, String label, List<String> notices) {
        if (!companions(resources, sprites).isEmpty()) {
            notices.add(label + ": emissive (_e) texture found; Bedrock glow is available only for ordinary held items, so it is shown without glow");
        }
    }

    private static Map<String, String> companions(ResourceIndex resources, Set<String> sprites) {
        Map<String, String> result = new LinkedHashMap<>();
        for (String sprite : sprites) {
            if (sprite.startsWith("tint#") || sprite.startsWith("skin#")) continue;
            for (String suffix : List.of("_e", "_emissive")) {
                String candidate = sprite + suffix;
                if (resources.find(JavaModelResolver.texturePath(candidate)).isPresent()) {
                    result.put(sprite, candidate);
                    break;
                }
            }
        }
        return result;
    }

    private static String store(BufferedImage frame, Map<String, byte[]> files) throws IOException {
        byte[] bytes = TextureSet.pngCompact(frame);
        String path = BedrockPackCompiler.animationTexture(bytes);
        files.putIfAbsent(path + ".png", bytes);
        return path;
    }

    private static BufferedImage resize(BufferedImage input, int width, int height) {
        if (input.getWidth() == width && input.getHeight() == height) return input;
        BufferedImage output = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        Graphics2D graphics = output.createGraphics();
        try {
            graphics.setComposite(AlphaComposite.Src);
            graphics.setRenderingHint(RenderingHints.KEY_INTERPOLATION, RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
            graphics.drawImage(input, 0, 0, width, height, null);
        } finally {
            graphics.dispose();
        }
        return output;
    }
}
