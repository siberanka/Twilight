/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.compiler;

import com.google.gson.JsonParser;
import com.siberanka.twilight.config.TwilightConfig;
import com.siberanka.twilight.source.ContentSource;
import com.siberanka.twilight.source.ResourceIndex;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class SpriteGlyphTest {
    @TempDir Path root;

    @Test
    void writesSpriteGlyphWithoutFontDefinitions() throws Exception {
        texture("stone", 16, 16);
        Output output = compile(Set.of("minecraft:blocks|minecraft:block/stone"), true);
        var json = JsonParser.parseString(new String(output.files().get("twilight/text-layout.json"),
                StandardCharsets.UTF_8)).getAsJsonObject();
        var entry = json.getAsJsonObject("fonts")
                .getAsJsonObject("twilight:s/minecraft/blocks/minecraft/block/stone").getAsJsonArray("FFFC");
        assertEquals(8f, entry.get(4).getAsFloat());
        int glyph = entry.get(0).getAsInt();
        byte[] page = output.files().get("font/glyph_%02X.png".formatted(glyph >>> 8));
        assertNotNull(page);
        BufferedImage image = ImageIO.read(new ByteArrayInputStream(page));
        assertNotNull(image);
        int size = image.getWidth() / 16;
        int x = (glyph & 15) * size;
        int y = ((glyph & 255) >>> 4) * size;
        boolean hasInk = false;
        for (int row = 0; row < size; row++) {
            for (int column = 0; column < size; column++) {
                hasInk |= (image.getRGB(x + column, y + row) >>> 24) != 0;
            }
        }
        assertTrue(hasInk);
        assertTrue(output.result().problems().isEmpty(), output.result().problems().toString());
    }

    @Test
    void skipsAnimatedMissingAndNonSquareSprites() throws Exception {
        texture("animated", 16, 16);
        texture("wide", 16, 8);
        Files.writeString(root.resolve("assets/minecraft/textures/block/animated.png.mcmeta"), "{}");
        Output output = compile(Set.of("minecraft:blocks|minecraft:block/animated",
                "minecraft:blocks|minecraft:block/missing", "minecraft:blocks|minecraft:block/wide"), true);
        assertTrue(output.files().isEmpty());
        assertTrue(output.result().notices().stream().anyMatch(notice -> notice.contains("3 chat sprite skipped")));
    }

    @Test
    void emptyAndNullSetsPreserveExistingOutput() throws Exception {
        texture("stone", 16, 16);
        Path font = root.resolve("assets/minecraft/font/default.json");
        Files.createDirectories(font.getParent());
        Files.writeString(font, "{\"providers\":[{\"type\":\"bitmap\",\"file\":\"minecraft:block/stone.png\",\"ascent\":7,\"chars\":[\"\\uE000\"]}]}");
        Output baseline = compile(null, false);
        for (Set<String> keys : java.util.Arrays.asList(null, Set.<String>of())) {
            Output actual = compile(keys, true);
            assertEquals(baseline.files().keySet(), actual.files().keySet());
            baseline.files().forEach((path, bytes) -> assertArrayEquals(bytes, actual.files().get(path), path));
            assertEquals(baseline.result().notices(), actual.result().notices());
            assertEquals(baseline.result().problems(), actual.result().problems());
        }
    }

    private void texture(String name, int width, int height) throws Exception {
        Path path = root.resolve("assets/minecraft/textures/block/" + name + ".png");
        Files.createDirectories(path.getParent());
        BufferedImage image = new BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) image.setRGB(x, y, 0xFFFF0000);
        }
        ImageIO.write(image, "PNG", path.toFile());
    }

    private Output compile(Set<String> keys, boolean setSprites) throws Exception {
        var config = new TwilightConfig(false, true, false, false, 40, 100, 10_000_000, 1000,
                false, false, List.of(), "auto", false, false, 3);
        try (var index = ResourceIndex.build(List.of(new ContentSource("test", ContentSource.Kind.RESOURCE_PACK,
                root, 1)), config)) {
            Map<String, byte[]> files = new LinkedHashMap<>();
            BitmapFontCompiler compiler = new BitmapFontCompiler(index, null, false, true);
            if (setSprites) compiler.withSprites(keys);
            return new Output(compiler.compile(files), files);
        }
    }

    private record Output(BitmapFontCompiler.Result result, Map<String, byte[]> files) {}
}
