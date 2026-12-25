/*
 * Copyright (c) 2026 siberanka.
 * Licensed under the Twilight License (PolyForm Noncommercial 1.0.0 with additional terms); see LICENSE.
 */
package com.siberanka.twilight.integration.pack;

import com.siberanka.twilight.source.ContentSource;

import java.io.IOException;
import java.io.InputStream;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Properties;
import java.util.concurrent.TimeUnit;
import java.util.function.Consumer;
import java.util.zip.ZipFile;

/**
 * The resource pack of the Magic plugin. Magic keeps no copy on the server: it sends Java players a web address, so
 * the pack behind that address is downloaded and read like the packs other plugins generate.
 */
public final class MagicPack {
    public static final String PROVIDER = "magic";
    /** Below a pack the owner adds with {@code sources.additional}, like the generated packs of other plugins. */
    static final int PRIORITY = 690;
    static final long MAXIMUM_BYTES = 512L * 1024 * 1024;

    /** @param sends whether Java players get a pack; {@code url} is null while Magic has not loaded its settings */
    public record Address(boolean sends, String url) {
        public static final Address NONE = new Address(false, null);
    }

    private final Path file;
    private final Path record;
    private final long maximumBytes;
    private final Duration timeout;

    public MagicPack(Path cacheDirectory, long maximumBytes) {
        this(cacheDirectory, maximumBytes, Duration.ofSeconds(60));
    }

    MagicPack(Path cacheDirectory, long maximumBytes, Duration timeout) {
        this.file = cacheDirectory.resolve("magic.zip");
        this.record = cacheDirectory.resolve("magic.properties");
        this.maximumBytes = Math.min(maximumBytes, MAXIMUM_BYTES);
        this.timeout = timeout;
    }

    /**
     * What Magic sends, through its public API ({@code MagicAPI#getController}).
     *
     * @param plugin     the enabled Magic plugin
     * @param serverPack the pack of {@code server.properties}, which Magic leaves in place of its own
     */
    public static Address address(Object plugin, String serverPack) throws ReflectiveOperationException {
        ClassLoader loader = plugin.getClass().getClassLoader();
        Object controller = Class.forName("com.elmakers.mine.bukkit.api.magic.MagicAPI", false, loader)
                .getMethod("getController").invoke(plugin);
        if (controller == null) return new Address(true, null);
        Class<?> api = Class.forName("com.elmakers.mine.bukkit.api.magic.MageController", false, loader);
        if ((boolean) api.getMethod("isResourcePackSetByServer").invoke(controller)) {
            return serverPack == null || serverPack.isBlank() ? Address.NONE : new Address(true, serverPack.trim());
        }
        if (!(boolean) api.getMethod("isResourcePackEnabled").invoke(controller)) return Address.NONE;
        String url = (String) api.getMethod("getResourcePackURL").invoke(controller);
        return new Address(true, url == null || url.isBlank() ? null : url.trim());
    }

    /** Tells Magic that a player has its pack ({@code MageController#onResourcePackStatus}). */
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static void confirm(Object plugin, org.bukkit.entity.Player player) throws ReflectiveOperationException {
        ClassLoader loader = plugin.getClass().getClassLoader();
        Object controller = Class.forName("com.elmakers.mine.bukkit.api.magic.MagicAPI", false, loader)
                .getMethod("getController").invoke(plugin);
        if (controller == null) return;
        Class status = Class.forName("com.elmakers.mine.bukkit.api.rp.ResourcePackStatus", true, loader);
        Class.forName("com.elmakers.mine.bukkit.api.magic.MageController", false, loader)
                .getMethod("onResourcePackStatus", org.bukkit.entity.Player.class, status)
                .invoke(controller, player, Enum.valueOf(status, "LOADED"));
    }

    /** The sources with Magic's pack, unless a configured source is the same file. */
    public static List<ContentSource> with(List<ContentSource> sources, Path pack) throws IOException {
        if (pack == null) return sources;
        for (ContentSource source : sources) {
            if (source.kind() == ContentSource.Kind.RESOURCE_PACK && Files.isRegularFile(source.path())
                    && Files.mismatch(source.path(), pack) < 0) return sources;
        }
        List<ContentSource> all = new ArrayList<>(sources);
        all.add(new ContentSource(PROVIDER, ContentSource.Kind.RESOURCE_PACK, pack.toRealPath(), PRIORITY));
        all.sort(Comparator.comparingInt(ContentSource::priority).thenComparing(source -> source.path().toString()));
        return List.copyOf(all);
    }

    /**
     * The current pack, downloaded only when it changed. When that fails, the last downloaded pack stays in use.
     *
     * @return the pack, or null when Magic sends none or it was never downloaded
     */
    public synchronized Path refresh(Address address, Consumer<String> warning) {
        if (!address.sends()) return null;
        boolean cached = Files.isRegularFile(file);
        if (address.url() == null) return cached ? file : null;
        try {
            download(address.url(), cached);
            return file;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
        } catch (IOException | RuntimeException failure) {
            warning.accept("Magic's resource pack could not be downloaded from " + address.url() + " ("
                    + (failure.getMessage() == null ? failure.getClass().getSimpleName() : failure.getMessage()) + "). "
                    + (cached ? "The last downloaded copy stays in use."
                    : "Download it and add the file to sources.additional in Twilight's config.yml."));
        }
        return cached ? file : null;
    }

    private void download(String url, boolean cached) throws IOException, InterruptedException {
        URI uri = URI.create(url);
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        if (uri.getHost() == null || !scheme.equals("http") && !scheme.equals("https")) throw new IOException("not a web address");
        Properties known = cached ? record() : new Properties();
        HttpRequest.Builder request = HttpRequest.newBuilder(uri).timeout(timeout).header("User-Agent", "Twilight").GET();
        if (url.equals(known.getProperty("url"))) {
            if (known.containsKey("etag")) request.header("If-None-Match", known.getProperty("etag"));
            if (known.containsKey("modified")) request.header("If-Modified-Since", known.getProperty("modified"));
        }
        Files.createDirectories(file.getParent());
        Path part = Files.createTempFile(file.getParent(), "magic", ".part");
        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NORMAL).build();
        try {
            HttpResponse<InputStream> response = client.send(request.build(), HttpResponse.BodyHandlers.ofInputStream());
            try (InputStream body = response.body()) {
                if (response.statusCode() == 304 && cached) return;
                if (response.statusCode() != 200) throw new IOException("HTTP " + response.statusCode());
                // The request timeout ends with the headers; closing the stream ends a transfer that stalls.
                var stop = java.util.concurrent.CompletableFuture.delayedExecutor(timeout.toMillis(), TimeUnit.MILLISECONDS);
                var watch = java.util.concurrent.CompletableFuture.runAsync(() -> close(body), stop);
                try {
                    copy(body, part);
                } finally {
                    watch.cancel(false);
                }
            }
            if (!isPack(part)) throw new IOException("the file is not a resource pack");
            Files.move(part, file, StandardCopyOption.REPLACE_EXISTING);
            Properties next = new Properties();
            next.setProperty("url", url);
            response.headers().firstValue("ETag").ifPresent(value -> next.setProperty("etag", value));
            response.headers().firstValue("Last-Modified").ifPresent(value -> next.setProperty("modified", value));
            try (var output = Files.newBufferedWriter(record)) {
                next.store(output, null);
            }
        } finally {
            client.shutdownNow();
            Files.deleteIfExists(part);
        }
    }

    private void copy(InputStream body, Path target) throws IOException {
        try (var output = Files.newOutputStream(target)) {
            byte[] buffer = new byte[65536];
            long total = 0;
            for (int read; (read = body.read(buffer)) >= 0; ) {
                total += read;
                if (total > maximumBytes) throw new IOException("larger than " + maximumBytes + " bytes");
                output.write(buffer, 0, read);
            }
        }
    }

    private static void close(InputStream body) {
        try {
            body.close();
        } catch (IOException ignored) {
            // The reader reports the ended transfer.
        }
    }

    private static boolean isPack(Path path) {
        try (ZipFile zip = new ZipFile(path.toFile())) {
            return zip.getEntry("pack.mcmeta") != null || zip.stream().anyMatch(entry -> entry.getName().startsWith("assets/"));
        } catch (IOException | RuntimeException unreadable) {
            return false;
        }
    }

    private Properties record() {
        Properties values = new Properties();
        if (Files.isRegularFile(record)) try (var input = Files.newBufferedReader(record)) {
            values.load(input);
        } catch (IOException | RuntimeException unreadable) {
            return new Properties();
        }
        return values;
    }
}
