package com.siberanka.twilight.source;

import com.siberanka.twilight.compiler.BedrockPackCompiler;
import com.siberanka.twilight.config.TwilightConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.awt.image.BufferedImage;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.zip.ZipEntry;
import java.util.zip.ZipInputStream;
import java.util.zip.ZipOutputStream;
import javax.imageio.ImageIO;

import static org.junit.jupiter.api.Assertions.*;

class ResourceIndexZipSizeTest {
    private static final String MODEL = "assets/demo/models/item/bow.json";

    @TempDir Path root;

    @Test
    void buildsAnItemsAdderPackWithUnderstatedSizesAndReadsAllModelBytes() throws Exception {
        String model = "{\"parent\":\"minecraft:item/generated\",\"textures\":{\"layer0\":\"demo:item/bow\"}}";
        model += " ".repeat(5446 - model.length());
        var png = new ByteArrayOutputStream();
        ImageIO.write(new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB), "png", png);
        Path pack = archive("generated.zip", Map.of(
                MODEL, utf8(model),
                "assets/demo/textures/item/bow.png", png.toByteArray(),
                "assets/minecraft/models/item/bow.json", utf8(
                        "{\"overrides\":[{\"predicate\":{\"custom_model_data\":7},\"model\":\"demo:item/bow\"}]}")));
        ZipSizeFixture.declareExpandedSize(pack, 1337);
        var sources = sources(pack);
        var config = config(32_768);
        assertEquals(1, new ContentInspector(config).inspect(sources).sources());
        try (var index = ResourceIndex.build(sources, config)) {
            var asset = index.find(MODEL).orElseThrow();
            assertEquals(5446, asset.size());
            assertEquals(model, asset.readUtf8());
        }
        assertEquals(1, new BedrockPackCompiler(root.resolve("output"), config).build(sources, List.of()).converted());
    }

    @Test
    void overstatedSizesAreAcceptedEvenWhenTheEstimateExceedsTheBudget() throws Exception {
        Path pack = archive("overstated.zip", Map.of(MODEL, utf8("{}")));
        ZipSizeFixture.declareExpandedSize(pack, 50_000);
        var config = config(2048);
        assertDoesNotThrow(() -> new ContentInspector(config).inspect(sources(pack)));
        try (var index = ResourceIndex.build(sources(pack), config)) {
            assertEquals(2, index.find(MODEL).orElseThrow().size());
            assertEquals("{}", index.find(MODEL).orElseThrow().readUtf8());
        }
    }

    @Test
    void acceptsDataDescriptorEntriesWhoseLocalSizeIsUnknown() throws Exception {
        byte[] contents = utf8("{\"parent\":\"minecraft:item/generated\"}");
        Path pack = archive("descriptor.zip", Map.of(MODEL, contents));
        try (var input = new ZipInputStream(Files.newInputStream(pack))) {
            assertEquals(-1, input.getNextEntry().getSize());
            assertArrayEquals(contents, input.readAllBytes());
        }
        try (var index = ResourceIndex.build(sources(pack), config(2048))) {
            assertEquals(contents.length, index.find(MODEL).orElseThrow().size());
            assertArrayEquals(contents, index.find(MODEL).orElseThrow().readBytes());
        }
    }

    @Test
    void aggregateLimitCountsRealBytesOfEveryEntryTwilightReads() throws Exception {
        var entries = new LinkedHashMap<String, byte[]>();
        byte[] contents = new byte[1024];
        for (int i = 0; i < 8; i++) entries.put("assets/demo/models/entry-" + i + ".json", contents);
        Path pack = archive("too-large.zip", entries);
        ZipSizeFixture.declareExpandedSize(pack, 1);
        var error = assertThrows(IOException.class, () -> ResourceIndex.build(sources(pack), config(4096)));
        assertTrue(error.getMessage().contains("too-large.zip"));
        assertTrue(error.getMessage().contains("generation.maximum-source-bytes"));
    }

    @Test
    void entriesTwilightNeverReadsAreNotDecompressedOrCounted() throws Exception {
        var entries = new LinkedHashMap<String, byte[]>();
        byte[] contents = new byte[1024];
        for (int i = 0; i < 8; i++) entries.put("unused/entry-" + i, contents);
        Path pack = archive("unused.zip", entries);
        ZipSizeFixture.declareExpandedSize(pack, 1);
        try (var index = ResourceIndex.build(sources(pack), config(4096))) {
            assertTrue(index.find("unused/entry-0").isEmpty());
        }
    }

    @Test
    void repeatedAndConcurrentReadsDoNotSpendTheVerifiedBudgetAgain() throws Exception {
        byte[] bow = new byte[2048];
        byte[] other = new byte[2048];
        other[0] = 42;
        Path pack = archive("concurrent.zip", Map.of(MODEL, bow, "assets/demo/models/other.json", other));
        try (var index = ResourceIndex.build(sources(pack), config(4096));
             var executor = Executors.newFixedThreadPool(4)) {
            var asset = index.find(MODEL).orElseThrow();
            var second = index.find("assets/demo/models/other.json").orElseThrow();
            assertArrayEquals(bow, asset.readBytes());
            assertArrayEquals(bow, asset.readBytes());
            var start = new CountDownLatch(1);
            var reads = new ArrayList<java.util.concurrent.Future<byte[]>>();
            for (int i = 0; i < 8; i++) {
                var selected = i % 2 == 0 ? asset : second;
                reads.add(executor.submit(() -> {
                    start.await();
                    return selected.readBytes();
                }));
            }
            start.countDown();
            for (int i = 0; i < reads.size(); i++) {
                assertArrayEquals(i % 2 == 0 ? bow : other, reads.get(i).get(10, TimeUnit.SECONDS));
            }
        }
    }

    @Test
    void singleEntryCeilingIsIndependentOfTheArchiveBudget() {
        int ceiling = ResourceIndex.MAX_ARCHIVE_ENTRY_BYTES;
        var input = new InputStream() {
            @Override public int read() { throw new UnsupportedOperationException(); }
            @Override public int read(byte[] bytes, int offset, int length) { return length; }
        };
        var error = assertThrows(IOException.class, () ->
                ResourceIndex.measureEntry(input, new byte[65_536], 2L * ceiling, root.resolve("big.zip"), MODEL));
        assertTrue(error.getMessage().contains("big.zip"));
        assertTrue(error.getMessage().contains("128 MiB"));
    }

    private Path archive(String name, Map<String, byte[]> entries) throws IOException {
        Path file = root.resolve(name);
        try (var zip = new ZipOutputStream(Files.newOutputStream(file))) {
            for (var item : entries.entrySet()) {
                zip.putNextEntry(new ZipEntry(item.getKey()));
                zip.write(item.getValue());
                zip.closeEntry();
            }
        }
        return file;
    }

    private static byte[] utf8(String value) {
        return value.getBytes(StandardCharsets.UTF_8);
    }

    private static List<ContentSource> sources(Path pack) {
        return List.of(new ContentSource("itemsadder", ContentSource.Kind.RESOURCE_PACK, pack, 1));
    }

    private static TwilightConfig config(long maximumBytes) {
        return new TwilightConfig(false, true, false, false, 40, 100, maximumBytes, 1000,
                false, false, List.of(), "auto", false, false, 3);
    }
}

