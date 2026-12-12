package com.siberanka.twilight.source;

import com.siberanka.twilight.config.TwilightConfig;

import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.Comparator;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

public final class ResourceIndex implements AutoCloseable {
    static final int MAX_ARCHIVE_ENTRY_BYTES = 128 * 1024 * 1024;
    private final Map<String, Asset> assets;
    private final Map<String, List<Asset>> alternatives;
    private final List<ZipFile> archives;
    private final List<String> metadataProblems;
    private final List<String> skippedSources;
    private AtlasSprites atlasSprites;

    private ResourceIndex(Map<String, Asset> assets, Map<String, List<Asset>> alternatives, List<ZipFile> archives,
                          List<String> metadataProblems, List<String> skippedSources) {
        this.assets = Map.copyOf(assets);
        this.alternatives = Map.copyOf(alternatives);
        this.archives = List.copyOf(archives);
        this.metadataProblems = List.copyOf(metadataProblems);
        this.skippedSources = List.copyOf(skippedSources);
    }

    public static ResourceIndex build(List<ContentSource> sources, TwilightConfig config) throws IOException {
        return build(sources, config, ignored -> { throw new IOException("Minecraft pack format is required to select pack overlays"); });
    }

    public static ResourceIndex build(List<ContentSource> sources, TwilightConfig config, PackFormatSupplier packFormat) throws IOException {
        Map<String, Asset> assets = new LinkedHashMap<>();
        Map<String, List<Asset>> alternatives = new LinkedHashMap<>();
        List<ZipFile> archives = new ArrayList<>();
        List<String> metadataProblems = new ArrayList<>();
        List<String> skippedSources = new ArrayList<>();
        try {
            for (ContentSource source : sources) {
                try {
                if (source.kind() == ContentSource.Kind.MODEL_SOURCE) indexModelDirectory(source, assets, alternatives, config);
                else if (source.kind() == ContentSource.Kind.PROVIDER_DATA) indexProviderData(source, assets, alternatives, config);
                else if (Files.isDirectory(source.path())) indexDirectory(source, assets, alternatives, config, packFormat);
                else {
                    ZipFile archive;
                    try {
                        archive = new ZipFile(source.path().toFile());
                    } catch (java.util.zip.ZipException unreadable) {
                        // A damaged or truncated archive is left out like a pack Java cannot open; the others convert.
                        skippedSources.add("Skipped unreadable source archive " + source.path().getFileName() + " ("
                                + source.provider() + "): " + unreadable.getMessage());
                        continue;
                    }
                    archives.add(archive);
                    indexArchive(source, archive, assets, alternatives, config, packFormat);
                }
                } catch (PackOverlays.MetadataException invalid) {
                    metadataProblems.add(source.provider() + " (" + source.kind() + "): " + invalid.getMessage());
                }
            }
            alternatives.replaceAll((ignored, stack) -> List.copyOf(stack.reversed()));
            return new ResourceIndex(assets, alternatives, archives, metadataProblems, skippedSources);
        } catch (IOException | RuntimeException failure) {
            for (ZipFile archive : archives) try { archive.close(); } catch (IOException suppressed) { failure.addSuppressed(suppressed); }
            if (failure instanceof IOException io) throw io;
            throw (RuntimeException) failure;
        }
    }

    /** Metadata errors for sources omitted from this index. */
    public List<String> metadataProblems() { return metadataProblems; }

    /** Archives that could not be opened (damaged or truncated ZIPs) and were left out of this index. */
    public List<String> skippedSources() { return skippedSources; }

    public Optional<Asset> find(String path) {
        return Optional.ofNullable(assets.get(normalize(path)));
    }

    /** Effective asset first, followed by lower-priority layers for validated fallback. */
    public List<Asset> findAll(String path) {
        return alternatives.getOrDefault(normalize(path), List.of());
    }

    /** Sprite renames declared by the packs' texture atlases (read once). */
    public synchronized AtlasSprites atlasSprites() {
        if (atlasSprites == null) atlasSprites = AtlasSprites.read(this);
        return atlasSprites;
    }

    public Collection<String> paths() {
        return assets.keySet();
    }

    public List<String> pathsStartingWith(String prefix) {
        String normalized = normalize(prefix);
        return assets.keySet().stream().filter(path -> path.startsWith(normalized)).sorted().toList();
    }

    private static void indexArchive(ContentSource source, ZipFile zip, Map<String, Asset> target,
                                     Map<String, List<Asset>> alternatives, TwilightConfig config, PackFormatSupplier packFormat) throws IOException {
            Map<String, Asset> collected = new LinkedHashMap<>();
            if (zip.size() > config.maximumArchiveEntries()) throw new IOException("Archive entry limit exceeded: " + source.path());
        var seen = new HashSet<String>();
        byte[] buffer = new byte[65_536];
            long expandedBytes = 0;
            var entries = zip.entries();
            while (entries.hasMoreElements()) {
                ZipEntry entry = entries.nextElement();
                if (entry.isDirectory()) continue;
                String name = entry.getName();
                String original = ContentInspector.safeEntry(name, source.path());
                // Some packers write the same name twice. Like the Java client, read the entry the archive
                // resolves for that name, once, and account for that entry's size.
                if (!seen.add(name)) continue;
                String logical = logicalPath(original);
                // Entries Twilight never reads (sounds, other files) are not decompressed or counted.
                if ((logical == null && !original.endsWith("pack.mcmeta")) || collected.containsKey(original)) continue;
                long size;
                try (InputStream input = zip.getInputStream(zip.getEntry(name))) {
                    size = measureEntry(input, buffer, config.maximumSourceBytes() - expandedBytes, source.path(), name);
                }
                expandedBytes += size;
                collected.put(original, new Asset(source, logical, size, () -> {
                    ZipEntry selected = zip.getEntry(name);
                    if (selected == null) throw new IOException("Archive entry disappeared: " + name);
                    try (InputStream input = zip.getInputStream(selected)) {
                        byte[] bytes = input.readNBytes((int) size + 1);
                        if (bytes.length != size) throw new IOException("Source archive changed while reading " + name
                                + " in " + source.path() + "; retry the build after the archive has finished writing");
                        return bytes;
                    }
                }));
            }
            selectLayers(collected, target, alternatives, packFormat, source.kind());
    }

    /** Validate the archive before handing any asset to a caller that might skip unreadable input. */
    static long measureEntry(InputStream input, byte[] buffer, long remaining, Path archive, String name) throws IOException {
        long limit = Math.min(remaining, MAX_ARCHIVE_ENTRY_BYTES);
        long size = 0;
        while (size <= limit) {
            int read = input.read(buffer, 0, (int) Math.min(buffer.length, limit - size + 1));
            if (read < 0) return size;
            size += read;
        }
        if (size > remaining) throw new IOException("Expanded archive exceeds size limit: " + archive
                + ". Raise generation.maximum-source-bytes to allow a larger archive.");
        throw new IOException("Entry " + name + " in " + archive
                + " exceeds the 128 MiB expanded entry limit. Split or reduce the entry.");
    }

    private static void indexDirectory(ContentSource source, Map<String, Asset> target,
                                       Map<String, List<Asset>> alternatives, TwilightConfig config, PackFormatSupplier packFormat) throws IOException {
        Map<String, Asset> collected = new LinkedHashMap<>();
        Path root = source.path().toRealPath();
        long totalBytes = 0;
        int entries = 0;
        try (var stream = Files.walk(root, 20)) {
            var files = stream.filter(Files::isRegularFile).iterator();
            while (files.hasNext()) {
                Path file = files.next();
                if (Files.isSymbolicLink(file)) throw new IOException("Symbolic pack entry rejected: " + file);
                String original = root.relativize(file).toString().replace('\\', '/');
                String logical = logicalPath(original);
                if (logical == null && !original.endsWith("pack.mcmeta")) continue;
                long size = Files.size(file);
                if (size > config.maximumSourceBytes()) throw new IOException("Oversized source entry: " + file);
                totalBytes = Math.addExact(totalBytes, size);
                if (totalBytes > config.maximumSourceBytes()) throw new IOException("Source directory exceeds size limit: " + root);
                if (++entries > config.maximumArchiveEntries()) throw new IOException("Source directory entry limit exceeded: " + root);
                collected.put(original, new Asset(source, logical, size, () -> readFile(root, file, size)));
            }
        }
        selectLayers(collected, target, alternatives, packFormat, source.kind());
    }

    private static void selectLayers(Map<String, Asset> entries, Map<String, Asset> target,
                                     Map<String, List<Asset>> alternatives, PackFormatSupplier format, ContentSource.Kind kind) throws IOException {
        PackOverlays overlays = PackOverlays.read(entries, format, kind);
        for (String original : entries.keySet().stream().filter(path -> overlays.order(path) >= 0)
                .sorted(Comparator.comparingInt(overlays::order).thenComparing(String::compareTo)).toList()) {
            Asset asset = entries.get(original);
            if (asset.path() != null) add(target, alternatives, asset.path(), asset);
        }
    }

    @FunctionalInterface
    public interface PackFormatSupplier { PackFormat get(ContentSource.Kind kind) throws IOException; }

    public record PackFormat(int major, int minor) implements Comparable<PackFormat> {
        public PackFormat {
            if (major < 0 || minor < 0) throw new IllegalArgumentException("Negative pack format");
        }
        @Override public int compareTo(PackFormat other) {
            int comparison = Integer.compare(major, other.major);
            return comparison == 0 ? Integer.compare(minor, other.minor) : comparison;
        }
    }

    private static void indexModelDirectory(ContentSource source, Map<String, Asset> target,
                                            Map<String, List<Asset>> alternatives, TwilightConfig config) throws IOException {
        Path root = source.path().toRealPath();
        long totalBytes = 0;
        int entries = 0;
        try (var stream = Files.walk(root, 20)) {
            var files = stream.filter(path -> path.getFileName().toString().endsWith(".bbmodel") && Files.isRegularFile(path)).iterator();
            while (files.hasNext()) {
                Path file = files.next();
                if (Files.isSymbolicLink(file)) throw new IOException("Symbolic model source rejected: " + file);
                String relative = root.relativize(file).toString().replace('\\', '/');
                long size = Files.size(file);
                totalBytes = Math.addExact(totalBytes, size);
                if (totalBytes > config.maximumSourceBytes()) throw new IOException("Model sources exceed size limit: " + root);
                if (++entries > config.maximumArchiveEntries()) throw new IOException("Model source entry limit exceeded: " + root);
                String logical = "blueprints/" + source.provider() + "/" + relative;
                add(target, alternatives, logical, new Asset(source, logical, size, () -> readFile(root, file, size)));
            }
        }
    }

    private static void indexProviderData(ContentSource source, Map<String, Asset> target,
                                          Map<String, List<Asset>> alternatives, TwilightConfig config) throws IOException {
        Path root = source.path().toRealPath();
        long totalBytes = 0;
        int entries = 0;
        try (var stream = Files.walk(root, 20)) {
            var files = stream.filter(Files::isRegularFile).iterator();
            while (files.hasNext()) {
                Path file = files.next();
                if (Files.isSymbolicLink(file)) throw new IOException("Symbolic provider metadata rejected: " + file);
                if (!ContentInspector.isProviderMetadata(file)) continue;
                long size = Files.size(file);
                totalBytes = Math.addExact(totalBytes, size);
                if (totalBytes > config.maximumSourceBytes()) throw new IOException("Provider metadata exceeds size limit: " + root);
                if (++entries > config.maximumArchiveEntries()) throw new IOException("Provider metadata entry limit exceeded: " + root);
                String relative = root.relativize(file).toString().replace('\\', '/');
                String logical = "provider-data/" + source.provider() + '/' + root.getFileName().toString().toLowerCase(Locale.ROOT) + '/' + relative;
                add(target, alternatives, logical, new Asset(source, logical, size, () -> readFile(root, file, size)));
            }
        }
    }

    private static String logicalPath(String path) {
        String normalized = normalize(path);
        int assets = normalized.indexOf("assets/");
        int data = normalized.indexOf("data/");
        if (assets >= 0 && (data < 0 || assets < data)) return normalized.substring(assets);
        if (data >= 0) return normalized.substring(data);
        if (normalized.endsWith(".bbmodel")) return "blueprints/embedded/" + normalized;
        return null;
    }

    private static void add(Map<String, Asset> target, Map<String, List<Asset>> alternatives,
                            String logical, Asset asset) {
        target.put(logical, asset);
        alternatives.computeIfAbsent(logical, ignored -> new ArrayList<>()).add(asset);
    }

    private static String normalize(String path) {
        String normalized = path.replace('\\', '/');
        while (normalized.startsWith("/")) normalized = normalized.substring(1);
        return normalized;
    }

    private static byte[] readLimited(InputStream input, long maximum, String name) throws IOException {
        java.io.ByteArrayOutputStream output = new java.io.ByteArrayOutputStream();
        byte[] buffer = new byte[65_536];
        long total = 0;
        for (int read; (read = input.read(buffer)) >= 0;) {
            if (read == 0) continue;
            total += read;
            if (total > maximum) throw new IOException("Source entry exceeds its indexed size: " + name);
            output.write(buffer, 0, read);
        }
        return output.toByteArray();
    }

    private static byte[] readFile(Path root, Path file, long maximum) throws IOException {
        if (!file.toRealPath().startsWith(root)) throw new IOException("Source entry escapes root: " + file);
        try (InputStream input = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
            return readLimited(input, maximum, file.toString());
        }
    }

    @FunctionalInterface
    private interface Reader { byte[] read() throws IOException; }

    public record Asset(ContentSource source, String path, long size, Reader reader) {
        public byte[] readBytes() throws IOException { return reader.read(); }
        public String readUtf8() throws IOException { return new String(readBytes(), java.nio.charset.StandardCharsets.UTF_8); }
    }

    @Override
    public void close() throws IOException {
        IOException failure = null;
        for (ZipFile archive : archives) {
            try { archive.close(); }
            catch (IOException closeFailure) {
                if (failure == null) failure = closeFailure;
                else failure.addSuppressed(closeFailure);
            }
        }
        if (failure != null) throw failure;
    }
}
