/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.compiler;

import com.siberanka.twilight.config.TwilightConfig;
import com.siberanka.twilight.source.ContentSource;
import com.siberanka.twilight.source.ResourceIndex;
import com.siberanka.twilight.text.TextLayoutTable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class HudShaderFontTest {
    @TempDir Path root;

    private static final String SHADER = """
            #define HEIGHT_BIT 13
            #define MAX_BIT 10
            #define ADD_OFFSET 4095
            #define DEFAULT_OFFSET 10
            void main() {
              int bit = int(pos.y) >> HEIGHT_BIT;
              if (((bit >> MAX_BIT) & 1) == 1) {
                switch (bit) {
                  case 2: xGui = ui.x * 35.0 / 100.0; yGui = ui.y * 100.0 / 100.0;
                    layer = -2.5; opacity = 0.75; property = 7; break;
                }
              }
            }
            """;

    @Test
    void overlayShaderCompilesEncodedGlyphAndPreservesOffPath() throws Exception {
        Path font = root.resolve("assets/minecraft/font/default.json");
        Files.createDirectories(font.getParent());
        // 1026 * 8192 + (4095 + 10 - 20) = 8409077.
        Files.writeString(font, """
                {"providers":[
                  {"type":"bitmap","file":"test:g.png","height":20,"ascent":-8409077,"chars":["\\ue000"]},
                  {"type":"bitmap","file":"test:g.png","height":20,"ascent":7,"chars":["\\ue001"]}
                ]}
                """);
        Path imagePath = root.resolve("assets/test/textures/g.png");
        Files.createDirectories(imagePath.getParent());
        BufferedImage image = new BufferedImage(2, 2, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0, 0, 0xffff0000);
        ImageIO.write(image, "PNG", imagePath.toFile());
        Path shader = root.resolve("overlay/assets/minecraft/shaders/core/rendertype_text.vsh");
        Files.createDirectories(shader.getParent());
        Files.writeString(shader, SHADER);
        Files.writeString(root.resolve("pack.mcmeta"), """
                {"overlays":{"entries":[{"directory":"overlay","formats":88}]}}
                """);
        Map<String, byte[]> enabled = compile(true);
        TextLayoutTable table = TextLayoutTable.fromJson(com.google.gson.JsonParser.parseString(
                new String(enabled.get(TextLayoutTable.PATH), java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject());
        assertTrue(table.lookup(null, 0xe000).visible());
        assertTrue(table.lookup(null, 0xe001).visible());
        assertEquals(2, table.hudAnchor(null, 0xe000));
        assertEquals(-1, table.hudAnchor(null, 0xe001));
        assertArrayEquals(new double[]{35, 100, -2.5, 0.75, 7}, table.hudScreen().get(2));
        Map<String, byte[]> offWithShader = compile(false);
        Files.writeString(shader, "ordinary shader");
        Map<String, byte[]> unrecognized = compile(true);
        Files.delete(shader);
        Map<String, byte[]> offWithoutShader = compile(false);
        assertEquals(offWithShader.keySet(), offWithoutShader.keySet());
        offWithShader.forEach((path, bytes) -> assertArrayEquals(bytes, offWithoutShader.get(path), path));
        Map<String, byte[]> without = compile(true);
        assertEquals(unrecognized.keySet(), without.keySet());
        unrecognized.forEach((path, bytes) -> assertArrayEquals(bytes, without.get(path), path));
        String json = new String(without.get(TextLayoutTable.PATH), java.nio.charset.StandardCharsets.UTF_8);
        assertFalse(json.contains("\"hud_"));
    }

    @Test
    void hudSectionsRoundTripAndSurviveCopies() {
        TextLayoutTable table = new TextLayoutTable(Map.of(), 0xe200, 32)
                .withHudAnchors(Map.of("test:font", Map.of(0xe123, 2)),
                        Map.of(2, new double[]{35, 100, -2.5, 0.75, 7}))
                .withContainerOrigin(0).withLayers(java.util.Set.of()).withNativeFonts(Map.of());
        TextLayoutTable read = TextLayoutTable.fromJson(table.toJson());
        assertEquals(2, read.hudAnchor("test:font", 0xe123));
        assertEquals(-1, read.hudAnchor("test:font", 0xe124));
        assertArrayEquals(new double[]{35, 100, -2.5, 0.75, 7}, read.hudScreen().get(2));
        assertEquals(table.toJson(), read.toJson());
    }

    private Map<String, byte[]> compile(boolean layout) throws Exception {
        TwilightConfig config = new TwilightConfig(false, true, false, false, 40, 100, 10_000_000, 1000,
                false, false, List.of(), "auto", false, false, 3);
        try (ResourceIndex index = ResourceIndex.build(List.of(new ContentSource("test",
                ContentSource.Kind.RESOURCE_PACK, root, 1)), config, ignored -> new ResourceIndex.PackFormat(88, 0))) {
            Map<String, byte[]> files = new LinkedHashMap<>();
            new BitmapFontCompiler(index, null, false, layout).compile(files);
            return files;
        }
    }
}
