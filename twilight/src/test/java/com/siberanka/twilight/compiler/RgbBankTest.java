package com.siberanka.twilight.compiler;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.siberanka.twilight.config.TwilightConfig;
import com.siberanka.twilight.source.ContentSource;
import com.siberanka.twilight.source.ResourceIndex;
import com.siberanka.twilight.text.RgbPalette;
import com.siberanka.twilight.text.TextLayoutTable;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.*;

class RgbBankTest {
    @TempDir Path root;
    private final JsonArray providers = new JsonArray();

    @Test
    void offLeavesThePackByteIdentical() throws Exception {
        vanillaFont();
        packGlyph(0xE000);
        Map<String, byte[]> plain = compile(true, true, null).files;
        Map<String, byte[]> off = compile(true, true, false).files;
        assertEquals(plain.keySet(), off.keySet());
        plain.forEach((path, bytes) -> assertArrayEquals(bytes, off.get(path), path));
    }

    @Test
    void bankHoldsRecolouredJavaGlyphsForEveryBase() throws Exception {
        vanillaFont();
        Output output = compile(true, true, true);
        TextLayoutTable table = output.result.layout();
        assertNotNull(table);
        // 94 letters: the free pages hold fewer than all bases, so the bank is cut at a whole base.
        assertTrue(table.rgbBaseCount() > 10 && table.rgbBaseCount() <= RgbPalette.BASES.length, "bases=" + table.rgbBaseCount());
        java.util.Set<Integer> codes = new java.util.HashSet<>();
        for (int base = 0; base < table.rgbBaseCount(); base++) {
            for (int cp : new int[]{'A', 'z', '!', '~'}) {
                int code = table.rgbGlyph(base, cp);
                assertTrue(code >= 0xE200 && code <= 0xF8FF, Integer.toHexString(code));
                assertTrue(codes.add(code), "shared code point");
            }
        }
        assertEquals(-1, table.rgbGlyph(0, ' '));
        assertEquals(-1, table.rgbGlyph(0, 0x4E00));
        assertEquals(-1, table.rgbGlyph(table.rgbBaseCount(), 'A'));
        // The white Java glyph is stored in the base colour; Bedrock's tint then multiplies it.
        int base = 3, code = table.rgbGlyph(base, 'A');
        BufferedImage page = output.page("%02X".formatted(code >> 8));
        int cell = page.getWidth() / 16, x = (code & 0xF) * cell, y = ((code >> 4) & 0xF) * cell;
        int expected = RgbPalette.combine(0xFFFFFF, RgbPalette.BASES[base]);
        boolean found = false;
        for (int dy = 0; dy < cell && !found; dy++) {
            for (int dx = 0; dx < cell && !found; dx++) {
                int argb = page.getRGB(x + dx, y + dy);
                if (argb >>> 24 != 0) {
                    assertEquals(expected, argb & 0xFFFFFF);
                    found = true;
                }
            }
        }
        assertTrue(found, "bank glyph has no ink");
    }

    @Test
    void tableRoundTripsThroughJson() throws Exception {
        vanillaFont();
        TextLayoutTable table = compile(true, true, true).result.layout();
        TextLayoutTable read = TextLayoutTable.fromJson(JsonParser.parseString(table.toJson().toString()).getAsJsonObject());
        assertEquals(table.rgbBaseCount(), read.rgbBaseCount());
        for (int base = 0; base < table.rgbBaseCount(); base++) {
            for (int cp = 0x21; cp <= 0x7E; cp++) assertEquals(table.rgbGlyph(base, cp), read.rgbGlyph(base, cp));
        }
        assertFalse(compileTableJson(false).has("rgb_bank"));
    }

    @Test
    void missingJavaFontGivesANoticeAndNoBank() throws Exception {
        packGlyph(0xE000);
        Output output = compile(false, true, true);
        assertTrue(output.result.problems().isEmpty(), output.result.problems().toString());
        assertTrue(output.result.notices().stream().anyMatch(n -> n.contains("download-vanilla-assets")),
                output.result.notices().toString());
        TextLayoutTable table = output.result.layout();
        assertTrue(table == null || table.rgbBaseCount() == 0);
    }

    @Test
    void fullGlyphPagesLimitTheBaseCount() throws Exception {
        vanillaFont();
        for (int page = 0xE2; page <= 0xF4; page++) packGlyph(page << 8);
        Output output = compile(true, true, true);
        TextLayoutTable table = output.result.layout();
        int full = compileFreshBaseCount();
        assertTrue(table.rgbBaseCount() < full, "bases=" + table.rgbBaseCount() + " full=" + full);
        assertTrue(output.result.notices().stream().anyMatch(n -> n.contains("extra text colours")),
                output.result.notices().toString());
        // Pack glyphs keep their own code points.
        for (int page = 0xE2; page <= 0xF4; page++) assertTrue(output.files.containsKey("font/glyph_%02X.png".formatted(page)));
    }

    @Test
    void withoutTextLayoutTheSwitchDoesNothing() throws Exception {
        vanillaFont();
        packGlyph(0xE000);
        Map<String, byte[]> plain = compile(true, false, false).files;
        Map<String, byte[]> on = compile(true, false, true).files;
        assertEquals(plain.keySet(), on.keySet());
        plain.forEach((path, bytes) -> assertArrayEquals(bytes, on.get(path), path));
    }

    @Test
    void everyTableCopyKeepsTheBank() {
        TextLayoutTable table = new TextLayoutTable(Map.of(), 0xF800, 32)
                .withRgbBank(new int[]{'A'}, new int[][]{{0xE200}, {0xE201}});
        List<TextLayoutTable> copies = List.of(table.withContainerOrigin(TextLayoutTable.ORIGIN),
                table.withLayers(java.util.Set.of("actionbar", "boss")), table.withPlainTitles(true),
                table.withPocketJavaLayout(false), table.withScoreboardNumbersJava(true),
                table.withHiddenBossBars(java.util.Set.of("red")), table.withStyledBossBars(java.util.Set.of("red")),
                table.withNativeFonts(Map.of()),
                table.withLayers(java.util.Set.of("boss")).withContainerOrigin(TextLayoutTable.ORIGIN).withPlainTitles(true));
        for (TextLayoutTable copy : copies) {
            assertEquals(2, copy.rgbBaseCount());
            assertEquals(0xE201, copy.rgbGlyph(1, 'A'));
        }
    }

    private int compileFreshBaseCount() throws Exception {
        JsonArray saved = providers.deepCopy();
        while (!providers.isEmpty()) providers.remove(0);
        int count = compile(true, true, true).result.layout().rgbBaseCount();
        saved.forEach(providers::add);
        return count;
    }

    private JsonObject compileTableJson(boolean rgb) throws Exception {
        TextLayoutTable table = compile(true, true, rgb).result.layout();
        return table == null ? new JsonObject() : JsonParser.parseString(table.toJson().toString()).getAsJsonObject();
    }

    private void packGlyph(int codePoint) throws Exception {
        BufferedImage image = new BufferedImage(8, 8, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 8; y++) for (int x = 0; x < 6; x++) image.setRGB(x, y, 0xFFFF0000);
        String name = "g" + Integer.toHexString(codePoint);
        Path path = root.resolve("pack/assets/test/textures/" + name + ".png");
        Files.createDirectories(path.getParent());
        ImageIO.write(image, "PNG", path.toFile());
        JsonObject provider = new JsonObject();
        provider.addProperty("type", "bitmap");
        provider.addProperty("file", "test:" + name + ".png");
        provider.addProperty("height", 8);
        provider.addProperty("ascent", 7);
        JsonArray chars = new JsonArray();
        chars.add(Character.toString(codePoint));
        provider.add("chars", chars);
        providers.add(provider);
    }

    /** A cached client jar whose default font maps ASCII 0x20-0x7F to white 5x8 glyphs on an ascii sheet. */
    private void vanillaFont() throws Exception {
        BufferedImage sheet = new BufferedImage(128, 48, BufferedImage.TYPE_INT_ARGB);
        JsonArray rows = new JsonArray();
        for (int row = 0; row < 6; row++) {
            StringBuilder line = new StringBuilder();
            for (int column = 0; column < 16; column++) {
                int cp = 0x20 + row * 16 + column;
                line.appendCodePoint(cp == 0x7F ? 0 : cp);
                if (cp == 0x20 || cp == 0x7F) continue;
                for (int y = 0; y < 7; y++) for (int x = 0; x < 5; x++) sheet.setRGB(column * 8 + x, row * 8 + y, 0xFFFFFFFF);
            }
            rows.add(line.toString());
        }
        JsonObject provider = new JsonObject();
        provider.addProperty("type", "bitmap");
        provider.addProperty("file", "minecraft:font/ascii.png");
        provider.addProperty("ascent", 7);
        provider.add("chars", rows);
        JsonArray list = new JsonArray();
        list.add(provider);
        JsonObject font = new JsonObject();
        font.add("providers", list);
        ByteArrayOutputStream png = new ByteArrayOutputStream();
        ImageIO.write(sheet, "PNG", png);
        Path cache = Files.createDirectories(root.resolve("data/cache/vanilla/26.2"));
        try (var zip = new ZipOutputStream(Files.newOutputStream(cache.resolve("client.jar")))) {
            zip.putNextEntry(new ZipEntry("assets/minecraft/font/include/default.json"));
            zip.write(font.toString().getBytes(StandardCharsets.UTF_8));
            zip.closeEntry();
            zip.putNextEntry(new ZipEntry("assets/minecraft/textures/font/ascii.png"));
            zip.write(png.toByteArray());
            zip.closeEntry();
        }
        Files.writeString(cache.resolve("client.sha1"), java.util.HexFormat.of().formatHex(
                java.security.MessageDigest.getInstance("SHA-1").digest(Files.readAllBytes(cache.resolve("client.jar")))));
    }

    private Output compile(boolean vanilla, boolean textLayout, Boolean rgb) throws Exception {
        Path pack = Files.createDirectories(root.resolve("pack"));
        Files.deleteIfExists(pack.resolve("assets/minecraft/font/default.json"));
        if (!providers.isEmpty()) {
            Path path = pack.resolve("assets/minecraft/font/default.json");
            Files.createDirectories(path.getParent());
            JsonObject font = new JsonObject();
            font.add("providers", providers);
            Files.writeString(path, font.toString());
        }
        var config = new TwilightConfig(false, true, false, false, 40, 100, 10_000_000, 1000, false, false, List.of(),
                "auto", false, false, 3);
        try (var index = ResourceIndex.build(List.of(new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, pack, 1)), config);
             VanillaAssetCache assets = vanilla ? new VanillaAssetCache(root.resolve("data"), "26.2", false) : null) {
            Map<String, byte[]> files = new LinkedHashMap<>();
            BitmapFontCompiler compiler = new BitmapFontCompiler(index, assets, false, textLayout, false);
            if (rgb != null) compiler.rgbText(rgb);
            return new Output(compiler.compile(files), files);
        }
    }

    private record Output(BitmapFontCompiler.Result result, Map<String, byte[]> files) {
        BufferedImage page(String hex) throws Exception {
            return ImageIO.read(new ByteArrayInputStream(files.get("font/glyph_" + hex + ".png")));
        }
    }
}
