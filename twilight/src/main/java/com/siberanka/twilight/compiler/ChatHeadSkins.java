/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.compiler;

import com.siberanka.twilight.geyser.HeadTextures;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.UUID;
import java.util.function.Function;

final class ChatHeadSkins implements Function<String, BufferedImage> {
    private static final String[] DEFAULT_SKINS = {
            "entity/player/slim/alex", "entity/player/slim/ari", "entity/player/slim/efe",
            "entity/player/slim/kai", "entity/player/slim/makena", "entity/player/slim/noor",
            "entity/player/slim/steve", "entity/player/slim/sunny", "entity/player/slim/zuri",
            "entity/player/wide/alex", "entity/player/wide/ari", "entity/player/wide/efe",
            "entity/player/wide/kai", "entity/player/wide/makena", "entity/player/wide/noor",
            "entity/player/wide/steve", "entity/player/wide/sunny", "entity/player/wide/zuri"
    };
    private final SkinCache skins;
    private final Map<String, String> known;
    private final Map<String, String> names;
    private final ProfileLookup lookup;
    private final VanillaAssetCache vanilla;

    /** @param names the names as they are written, by head: Java picks the default skin of an offline name by it */
    ChatHeadSkins(SkinCache skins, Map<String, String> known, Map<String, String> names, ProfileLookup lookup,
                  VanillaAssetCache vanilla) {
        this.skins = skins;
        this.known = known;
        this.names = names;
        this.lookup = lookup;
        this.vanilla = vanilla;
    }

    @Override
    public BufferedImage apply(String head) {
        try {
            if (head == null) return null;
            if (head.startsWith("t/") && HeadTextures.valid(head.substring(2))) {
                byte[] bytes = skins.skin(head.substring(2)).orElse(null);
                return bytes == null ? null : PngImages.read(bytes);
            }
            UUID uuid;
            if (head.matches("u/[0-9a-f]{32}")) {
                String id = head.substring(2);
                uuid = UUID.fromString(id.substring(0, 8) + "-" + id.substring(8, 12) + "-" +
                        id.substring(12, 16) + "-" + id.substring(16, 20) + "-" + id.substring(20));
            } else if (head.matches("n/[a-z0-9_]{3,16}")) {
                uuid = offlineId(names.getOrDefault(head, head.substring(2)));
            } else {
                return null;
            }
            String hash = known.get(head);
            if (hash == null && lookup != null) hash = lookup.hash(head);
            if (hash != null) {
                byte[] bytes = skins.skin(hash).orElse(null);
                if (bytes != null) {
                    BufferedImage image = PngImages.read(bytes);
                    if (image != null) return image;
                }
            }
            if (vanilla == null) return null;
            byte[] bytes = vanilla.readTexture("assets/minecraft/textures/" + defaultSkin(uuid) + ".png").orElse(null);
            return bytes == null ? null : PngImages.read(bytes);
        } catch (IOException | RuntimeException failure) {
            return null;
        }
    }

    static UUID offlineId(String name) {
        return UUID.nameUUIDFromBytes(("OfflinePlayer:" + name).getBytes(StandardCharsets.UTF_8));
    }

    static int defaultSkinIndex(UUID uuid) {
        return Math.floorMod(uuid.hashCode(), 18);
    }

    static String defaultSkin(UUID uuid) {
        return DEFAULT_SKINS[defaultSkinIndex(uuid)];
    }
}
