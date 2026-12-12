/* Copyright (c) 2026 siberanka. Twilight License, see LICENSE. */
package com.siberanka.twilight.compiler;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.Optional;

/** Bounded, pinned official Bedrock reference assets. No proprietary reference assets are bundled in the plugin. */
final class BedrockReference {
    static final String REVISION = "15701fa9c13923f12662984c32c124327e40e3d3";
    private static final int MAX = 2 * 1024 * 1024;
    private static final Duration TIMEOUT = Duration.ofSeconds(10);
    private final Path directory;
    private final boolean download;
    private final HttpClient client;
    private final URI baseUri;
    private final Sleeper sleeper;
    private boolean unavailable;

    BedrockReference(Path cache, boolean download) {
        this(cache, download, URI.create("https://raw.githubusercontent.com/Mojang/bedrock-samples/"
                + REVISION + "/resource_pack/"), Thread::sleep);
    }

    BedrockReference(Path cache, boolean download, URI baseUri, Sleeper sleeper) {
        this.directory = cache.resolve(REVISION);
        this.download = download;
        this.baseUri = baseUri;
        this.sleeper = sleeper;
        this.client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
                .followRedirects(HttpClient.Redirect.NEVER).build();
    }

    boolean incomplete() { return unavailable; }

    @FunctionalInterface
    interface Sleeper {
        void sleep(long millis) throws InterruptedException;
    }

    Optional<byte[]> read(String path) throws IOException {
        if (!path.matches("[a-zA-Z0-9_./-]+") || path.contains("..") || path.startsWith("/"))
            throw new IOException("Invalid Bedrock reference path");
        Path file = directory.resolve(path);
        for (Path part = file; !part.equals(directory); part = part.getParent()) {
            if (Files.isSymbolicLink(part)) throw new IOException("Symbolic Bedrock reference path");
        }
        if (Files.isRegularFile(file, LinkOption.NOFOLLOW_LINKS) && Files.size(file) <= MAX) {
            try (var cached = Files.newInputStream(file, LinkOption.NOFOLLOW_LINKS)) {
                byte[] bytes = cached.readNBytes(MAX + 1);
                if (bytes.length > 0 && bytes.length <= MAX) return Optional.of(bytes);
            }
        }
        if (!download || unavailable) return Optional.empty();
        var uri = baseUri.resolve(path);
        try {
            var request = HttpRequest.newBuilder(uri).timeout(TIMEOUT).GET().build();
            byte[] bytes = null;
            for (int attempt = 0; attempt < 3; attempt++) {
                try {
                    var response = BoundedDownload.read(client, request, MAX, TIMEOUT);
                    int status = response.statusCode();
                    if (status == 404) return Optional.empty();
                    if (status == 200) {
                        bytes = response.body();
                        if (bytes.length == 0) throw new IOException("Bedrock reference is empty");
                        break;
                    }
                    if (status != 429 && (status < 500 || status >= 600)) break;
                } catch (IOException failed) {
                    // Retry transient transport failures within the same build.
                }
                if (attempt < 2) sleeper.sleep(attempt == 0 ? 1000 : 3000);
            }
            if (bytes == null || bytes.length == 0) { unavailable = true; return Optional.empty(); }
            Files.createDirectories(file.getParent());
            Path temporary = Files.createTempFile(file.getParent(), ".reference-", ".tmp");
            try {
                Files.write(temporary, bytes);
                Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
            } finally { Files.deleteIfExists(temporary); }
            return Optional.of(bytes);
        } catch (InterruptedException stopped) {
            Thread.currentThread().interrupt();
            unavailable = true;
            return Optional.empty();
        } catch (IOException failed) {
            unavailable = true;
            return Optional.empty();
        }
    }
}
