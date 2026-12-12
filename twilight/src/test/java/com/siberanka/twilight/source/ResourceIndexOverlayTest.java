package com.siberanka.twilight.source;

import com.siberanka.twilight.config.TwilightConfig;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.zip.*;
import static org.junit.jupiter.api.Assertions.*;

class ResourceIndexOverlayTest {
    @TempDir Path root;
    private static final String ASSET = "assets/demo/models/test.json";
    private static final String METADATA = """
            {"overlays":{"entries":[
              {"directory":"old","formats":[15,36]},
              {"directory":"z_first","formats":{"min_inclusive":63,"max_inclusive":100}},
              {"directory":"a_last","min_format":[88,0],"max_format":[88,2]},
              {"directory":"future","min_format":[88,3],"max_format":100}]}}
            """;

    @Test void directoryAndReversedZipRespectDeclarationOrderAndExcludeInactiveAssets() throws Exception {
        Map<String, String> entries = entries();
        Path directory = root.resolve("directory");
        for (var entry : entries.entrySet()) {
            Path file = directory.resolve(entry.getKey());
            Files.createDirectories(file.getParent());
            Files.writeString(file, entry.getValue());
        }
        Path archive = root.resolve("wrapped.zip");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(archive))) {
            for (String name : new ArrayList<>(entries.keySet()).reversed()) {
                zip.putNextEntry(new ZipEntry("wrapper/" + name));
                zip.write(entries.get(name).getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        for (Path source : List.of(directory, archive)) {
            try (ResourceIndex index = ResourceIndex.build(sources(source), config(), ignored -> new ResourceIndex.PackFormat(88,1))) {
                assertEquals("last", index.find(ASSET).orElseThrow().readUtf8());
                assertEquals(List.of("last", "first", "base"), index.findAll(ASSET).stream().map(asset -> {
                    try { return asset.readUtf8(); } catch (Exception failure) { throw new RuntimeException(failure); }
                }).toList());
                assertTrue(index.find("assets/demo/models/old-only.json").isEmpty());
                assertTrue(index.find("assets/demo/models/future-only.json").isEmpty());
                assertTrue(index.find("assets/demo/models/undeclared.json").isEmpty());
            }
        }
    }

    @Test void selectsModernMinorVersionBoundariesAndLegacyRanges() throws Exception {
        Path directory = root.resolve("pack");
        for (var entry : entries().entrySet()) {
            Path file = directory.resolve(entry.getKey());
            Files.createDirectories(file.getParent()); Files.writeString(file, entry.getValue());
        }
        for (var sample : Map.of(new ResourceIndex.PackFormat(88,2), "last",
                new ResourceIndex.PackFormat(88,3), "future", new ResourceIndex.PackFormat(36,0), "old").entrySet()) {
            try (ResourceIndex index = ResourceIndex.build(sources(directory), config(), ignored -> sample.getKey())) {
                assertEquals(sample.getValue(), index.find(ASSET).orElseThrow().readUtf8());
            }
        }
        assertThrows(java.io.IOException.class, () -> ResourceIndex.build(sources(directory), config()));
    }

    @Test void sourceDiscoveryDoesNotReimportOverlayAsIndependentPack() throws Exception {
        Path provider = root.resolve("plugins/ModelEngine/resource pack");
        Files.createDirectories(provider.resolve("old/assets/demo"));
        Files.writeString(provider.resolve("pack.mcmeta"), METADATA);
        TwilightConfig discovery = new TwilightConfig(false,true,false,false,40,100,10_000_000,1000,
                false,true,List.of(),"auto",false,false,3);
        List<ContentSource> found = new SourceDiscovery(root, discovery).discover(Set.of());
        assertEquals(1, found.size());
        assertEquals(provider.toRealPath(), found.getFirst().path());
    }

    @Test void rejectsTraversalInOverlayDirectory() throws Exception {
        Files.createDirectories(root.resolve(ASSET).getParent());
        Files.writeString(root.resolve(ASSET), "base");
        for (String name : List.of("../escape", ".", "..", "", "nested/path", "C:escape")) {
            Files.writeString(root.resolve("pack.mcmeta"),
                    "{\"overlays\":{\"entries\":[{\"directory\":\"" + name + "\",\"formats\":88}]}}");
            try (ResourceIndex index = ResourceIndex.build(sources(root), config(),
                    ignored -> new ResourceIndex.PackFormat(88,0))) {
                assertTrue(index.find(ASSET).isEmpty(), name);
                assertEquals(1, index.metadataProblems().size());
                assertTrue(index.metadataProblems().getFirst().contains("overlays.entries[0]: directory"));
            }
        }
    }

    @Test void singleElementArrayEndpointsMeanMajorVersions() throws Exception {
        Files.createDirectories(root.resolve(ASSET).getParent());
        Files.createDirectories(root.resolve("o").resolve(ASSET).getParent());
        Files.writeString(root.resolve(ASSET), "base");
        Files.writeString(root.resolve("o").resolve(ASSET), "overlay");
        Files.writeString(root.resolve("pack.mcmeta"), "{\"overlays\":{\"entries\":[{\"directory\":\"o\",\"min_format\":[75],\"max_format\":[75]}]}}");
        for (var sample : Map.of(new ResourceIndex.PackFormat(75,0), "overlay", new ResourceIndex.PackFormat(75,9), "overlay",
                new ResourceIndex.PackFormat(76,0), "base", new ResourceIndex.PackFormat(74,2147483647), "base").entrySet()) {
            try (ResourceIndex index = ResourceIndex.build(sources(root), config(), ignored -> sample.getKey())) {
                assertEquals(sample.getValue(), index.find(ASSET).orElseThrow().readUtf8());
            }
        }
    }

    @Test void exactTwoElementEndpointsCompareMinor() throws Exception {
        Files.createDirectories(root.resolve(ASSET).getParent());
        Files.createDirectories(root.resolve("o").resolve(ASSET).getParent());
        Files.writeString(root.resolve(ASSET), "base");
        Files.writeString(root.resolve("o").resolve(ASSET), "overlay");
        Files.writeString(root.resolve("pack.mcmeta"), "{\"overlays\":{\"entries\":[{\"directory\":\"o\",\"min_format\":[75,2],\"max_format\":[75,4]}]}}");
        for (var sample : Map.of(1, "base", 2, "overlay", 4, "overlay", 5, "base").entrySet()) {
            try (ResourceIndex index = ResourceIndex.build(sources(root), config(), ignored -> new ResourceIndex.PackFormat(75, sample.getKey()))) {
                assertEquals(sample.getValue(), index.find(ASSET).orElseThrow().readUtf8());
            }
        }
    }

    @Test void nonIntegerEndpointsAreRejectedWithTheirLocation() throws Exception {
        Files.createDirectories(root.resolve(ASSET).getParent());
        Files.writeString(root.resolve(ASSET), "base");
        for (String value : List.of("75.5", "\"75\"", "true", "-1", "2147483648", "[75,1,2]", "[]")) {
            Files.writeString(root.resolve("pack.mcmeta"), "{\"overlays\":{\"entries\":[{\"directory\":\"a\",\"formats\":1},{\"directory\":\"o\",\"min_format\":1,\"max_format\":" + value + "}]}}");
            try (ResourceIndex index = ResourceIndex.build(sources(root), config(), ignored -> new ResourceIndex.PackFormat(75,0))) {
                assertTrue(index.find(ASSET).isEmpty(), value);
                assertEquals(1, index.metadataProblems().size());
                assertTrue(index.metadataProblems().getFirst().contains("overlays.entries[1]: max_format"), value);
            }
        }
    }

    @Test void oneSidedRangeNamesTheMissingEndpoint() throws Exception {
        Files.writeString(root.resolve("pack.mcmeta"), "{\"overlays\":{\"entries\":[{\"directory\":\"o\",\"min_format\":75}]}}");
        try (ResourceIndex index = ResourceIndex.build(sources(root), config(), ignored -> new ResourceIndex.PackFormat(75,0))) {
            assertEquals(1, index.metadataProblems().size());
            assertTrue(index.metadataProblems().getFirst().contains("overlays.entries[0]: missing max_format"));
        }
    }

    @Test void anInvalidSourceDoesNotHideOtherSources() throws Exception {
        Path first = root.resolve("first"), second = root.resolve("second");
        Files.createDirectories(first.resolve(ASSET).getParent());
        Files.createDirectories(second.resolve(ASSET).getParent());
        Files.writeString(first.resolve(ASSET), "first");
        Files.writeString(second.resolve(ASSET), "second");
        Files.writeString(second.resolve("pack.mcmeta"), "{\"overlays\":{\"entries\":[{\"directory\":\"../x\",\"formats\":1}]}}");
        List<ContentSource> packs = List.of(new ContentSource("first", ContentSource.Kind.RESOURCE_PACK, first, 1),
                new ContentSource("second", ContentSource.Kind.RESOURCE_PACK, second, 1));
        try (ResourceIndex index = ResourceIndex.build(packs, config(), ignored -> new ResourceIndex.PackFormat(75,0))) {
            assertEquals("first", index.find(ASSET).orElseThrow().readUtf8());
            assertEquals(1, index.metadataProblems().size());
        }
    }

    @Test void longValuesAreShortenedInTheMessage() throws Exception {
        String name = "a".repeat(200) + "/x";
        Files.writeString(root.resolve("pack.mcmeta"), "{\"overlays\":{\"entries\":[{\"directory\":\"" + name + "\",\"formats\":1}]}}");
        try (ResourceIndex index = ResourceIndex.build(sources(root), config(), ignored -> new ResourceIndex.PackFormat(75,0))) {
            assertEquals(1, index.metadataProblems().size());
            String message = index.metadataProblems().getFirst();
            assertTrue(message.contains("..."));
            assertTrue(message.length() < 400);
        }
    }

    @Test void versionedAndUppercaseOverlayNamesWorkInDirectoriesAndArchives() throws Exception {
        Map<String,String> files = new LinkedHashMap<>();
        files.put("pack.mcmeta", """
                {"overlays":{"entries":[
                  {"directory":"1.21.5","formats":[55,100]},
                  {"directory":"New_26.2-RC","formats":[88,100]}]}}
                """);
        files.put(ASSET, "base");
        files.put("1.21.5/" + ASSET, "versioned");
        files.put("New_26.2-RC/" + ASSET, "uppercase");
        Path directory = root.resolve("versioned");
        Path archive = root.resolve("versioned.zip");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(archive))) {
            for (var file : files.entrySet()) {
                Path target = directory.resolve(file.getKey());
                Files.createDirectories(target.getParent());
                Files.writeString(target, file.getValue());
                zip.putNextEntry(new ZipEntry(file.getKey()));
                zip.write(file.getValue().getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        for (Path source : List.of(directory, archive)) {
            for (var sample : Map.of(54, "base", 55, "versioned", 88, "uppercase").entrySet()) {
                try (ResourceIndex index = ResourceIndex.build(sources(source), config(),
                        ignored -> new ResourceIndex.PackFormat(sample.getKey(),0))) {
                    assertEquals(sample.getValue(), index.find(ASSET).orElseThrow().readUtf8());
                }
            }
        }
    }

    @Test void directoryAssetsRemainBoundedByTheirIndexedSize() throws Exception {
        Path asset = root.resolve(ASSET);
        Files.createDirectories(asset.getParent());
        Files.writeString(asset, "old");
        try (ResourceIndex index = ResourceIndex.build(sources(root), config())) {
            var entry = index.find(ASSET).orElseThrow();
            assertEquals("old", entry.readUtf8());
            Files.writeString(asset, "replacement");
            assertThrows(java.io.IOException.class, entry::readBytes);
        }
    }

    /** Some pack packers write one name twice; the pack still loads and the entry the archive resolves wins. */
    @Test void archivesWithARepeatedEntryNameStillIndex() throws Exception {
        Path archive = root.resolve("repeated.zip");
        String twin = ASSET.replace("test.json", "tesX.json");
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(archive))) {
            for (String[] entry : new String[][]{{"pack.mcmeta", METADATA}, {ASSET, "one"}, {twin, "two"}}) {
                zip.putNextEntry(new ZipEntry(entry[0]));
                zip.write(entry[1].getBytes(StandardCharsets.UTF_8));
                zip.closeEntry();
            }
        }
        byte[] bytes = Files.readAllBytes(archive);
        byte[] from = "tesX.json".getBytes(StandardCharsets.US_ASCII), to = "test.json".getBytes(StandardCharsets.US_ASCII);
        for (int i = 0; i + from.length <= bytes.length; i++) {
            if (Arrays.equals(bytes, i, i + from.length, from, 0, from.length)) System.arraycopy(to, 0, bytes, i, to.length);
        }
        Files.write(archive, bytes);
        String expected;
        try (ZipFile zip = new ZipFile(archive.toFile())) {
            assertEquals(2, Collections.list(zip.entries()).stream().filter(entry -> entry.getName().equals(ASSET)).count());
            expected = new String(zip.getInputStream(zip.getEntry(ASSET)).readAllBytes(), StandardCharsets.UTF_8);
        }
        try (ResourceIndex index = ResourceIndex.build(sources(archive), config(), ignored -> new ResourceIndex.PackFormat(88,1))) {
            assertEquals(expected, index.find(ASSET).orElseThrow().readUtf8());
        }
    }

    @Test void modelDirectoryUsesTheConfiguredAggregateLimit() throws Exception {
        Files.writeString(root.resolve("first.bbmodel"), "12345");
        Files.writeString(root.resolve("second.bbmodel"), "12345");
        var sources = List.of(new ContentSource("bettermodel", ContentSource.Kind.MODEL_SOURCE, root, 0));
        var limited = new TwilightConfig(false, false, false, false, 40, 100, 9, 1000,
                false, true, List.of(), "auto", false, false, 3);
        assertThrows(java.io.IOException.class, () -> ResourceIndex.build(sources, limited));
    }

    private static Map<String,String> entries() {
        Map<String,String> entries = new LinkedHashMap<>();
        entries.put("pack.mcmeta", METADATA);
        entries.put(ASSET,"base");
        entries.put("old/"+ASSET,"old");
        entries.put("z_first/"+ASSET,"first");
        entries.put("a_last/"+ASSET,"last");
        entries.put("future/"+ASSET,"future");
        entries.put("old/assets/demo/models/old-only.json","old-only");
        entries.put("future/assets/demo/models/future-only.json","future-only");
        entries.put("unused/assets/demo/models/undeclared.json","unreferenced");
        return entries;
    }

    private static List<ContentSource> sources(Path path) {
        return List.of(new ContentSource("test",ContentSource.Kind.RESOURCE_PACK,path,1));
    }
    private static TwilightConfig config() {
        return new TwilightConfig(false,true,false,false,40,100,10_000_000,1000,
                false,false,List.of(),"auto",false,false,3);
    }
}
