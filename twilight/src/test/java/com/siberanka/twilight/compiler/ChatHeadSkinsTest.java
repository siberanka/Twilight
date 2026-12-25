/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.compiler;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Base64;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import static org.junit.jupiter.api.Assertions.*;

class ChatHeadSkinsTest {
    @TempDir
    Path directory;

    @Test
    void lookupResolvesNamesThroughProfileServiceAndCaches() throws Exception {
        Path cache = directory.resolve("profiles.txt");
        AtomicInteger calls = new AtomicInteger();
        AtomicLong clock = new AtomicLong(1_000_000);
        String texture = "{\"textures\":{\"SKIN\":{\"url\":\"http://textures.minecraft.net/texture/0123456789abcdef0123456789abcdef\"}}}";
        String value = Base64.getEncoder().encodeToString(texture.getBytes(StandardCharsets.UTF_8));
        ProfileLookup lookup = new ProfileLookup(cache, true, uri -> {
            calls.incrementAndGet();
            String body;
            if (uri.toString().equals("https://api.mojang.com/users/profiles/minecraft/notch")) {
                body = "{\"id\":\"069a79f444e94726a5befca90e38aaf5\",\"name\":\"Notch\"}";
            } else if (uri.toString().equals("https://sessionserver.mojang.com/session/minecraft/profile/069a79f444e94726a5befca90e38aaf5")) {
                body = "{\"properties\":[{\"name\":\"textures\",\"value\":\"" + value + "\"}]}";
            } else {
                throw new AssertionError("Unexpected endpoint: " + uri);
            }
            return body.getBytes(StandardCharsets.UTF_8);
        }, clock::get);
        assertEquals("0123456789abcdef0123456789abcdef", lookup.hash("n/notch"));
        assertEquals(2, calls.get());
        lookup.save();
        assertEquals("n/notch 0123456789abcdef0123456789abcdef 1000000", Files.readString(cache).strip());
        ProfileLookup reloaded = new ProfileLookup(cache, true, uri -> {
            throw new AssertionError("Unexpected fetch");
        }, clock::get);
        assertEquals("0123456789abcdef0123456789abcdef", reloaded.hash("n/notch"));
        clock.addAndGet(8 * 24 * 3600);
        ProfileLookup offline = new ProfileLookup(cache, false, uri -> {
            throw new AssertionError("Unexpected fetch");
        }, clock::get);
        assertNull(offline.hash("n/notch"));
    }

    @Test
    void unknownProfilesAreNegativeCachedAndRequestsAreBounded() {
        AtomicInteger calls = new AtomicInteger();
        ProfileLookup lookup = new ProfileLookup(directory.resolve("profiles.txt"), true, uri -> {
            calls.incrementAndGet();
            return null;
        }, () -> 1_000_000);
        assertNull(lookup.hash("n/nobody"));
        assertNull(lookup.hash("n/nobody"));
        assertEquals(1, calls.get());
        for (int index = 0; index < 40; index++) {
            assertNull(lookup.hash("n/name" + index));
        }
        assertEquals(32, calls.get());
    }

    @Test
    void downloadOffNeverFetches() {
        ProfileLookup lookup = new ProfileLookup(directory.resolve("profiles.txt"), false, uri -> {
            throw new AssertionError("Unexpected fetch");
        }, () -> 1_000_000);
        assertNull(lookup.hash("n/notch"));
    }

    @Test
    void cachedSkinIsDecodedForTextureAndKnownProfile() throws Exception {
        Path skinsDirectory = directory.resolve("skins");
        Files.createDirectories(skinsDirectory);
        BufferedImage source = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        source.setRGB(8, 8, 0xff123456);
        ImageIO.write(source, "PNG", skinsDirectory.resolve("0123456789abcdef0123456789abcdef.png").toFile());
        SkinCache cache = new SkinCache(skinsDirectory, false);
        ChatHeadSkins resolver = new ChatHeadSkins(cache,
                Map.of("n/notch", "0123456789abcdef0123456789abcdef"), Map.of(), null, null);
        BufferedImage texture = resolver.apply("t/0123456789abcdef0123456789abcdef");
        BufferedImage profile = resolver.apply("n/notch");
        assertNotNull(texture);
        assertNotNull(profile);
        assertEquals(0xff123456, texture.getRGB(8, 8));
        assertEquals(0xff123456, profile.getRGB(8, 8));
        assertNull(resolver.apply("n/nobody"));
    }

    @Test
    void anOfflineNamesDefaultSkinDependsOnItsCase() {
        assertEquals("entity/player/wide/zuri", ChatHeadSkins.defaultSkin(ChatHeadSkins.offlineId("PoseReview")));
        assertEquals("entity/player/slim/ari", ChatHeadSkins.defaultSkin(ChatHeadSkins.offlineId("posereview")));
    }

    @Test
    void defaultSkinFollowsJavaOrder() {
        String[] names = {
                "entity/player/slim/alex", "entity/player/slim/ari", "entity/player/slim/efe",
                "entity/player/slim/kai", "entity/player/slim/makena", "entity/player/slim/noor",
                "entity/player/slim/steve", "entity/player/slim/sunny", "entity/player/slim/zuri",
                "entity/player/wide/alex", "entity/player/wide/ari", "entity/player/wide/efe",
                "entity/player/wide/kai", "entity/player/wide/makena", "entity/player/wide/noor",
                "entity/player/wide/steve", "entity/player/wide/sunny", "entity/player/wide/zuri"
        };
        UUID notch = UUID.fromString("069a79f4-44e9-4726-a5be-fca90e38aaf5");
        // XOR of the four UUID words is negative and its floor modulus by 18 is zero.
        assertEquals(0, ChatHeadSkins.defaultSkinIndex(notch));
        assertEquals(names[0], ChatHeadSkins.defaultSkin(notch));
        assertEquals(0, ChatHeadSkins.defaultSkinIndex(new UUID(0, 0)));
        assertEquals("entity/player/slim/alex", ChatHeadSkins.defaultSkin(new UUID(0, 0)));
        for (int index = 0; index < names.length; index++) {
            assertEquals(names[index], ChatHeadSkins.defaultSkin(new UUID(0, index)));
        }
    }
}
