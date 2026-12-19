/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.compiler;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.siberanka.twilight.geyser.HeadTextures;
import java.io.BufferedReader;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;
import java.util.function.LongSupplier;

/** Asks Mojang's public profile service like the Java client, only when allowed, with bounded requests per build and a small cache file. */
final class ProfileLookup {
    private static final int MAX_REQUESTS = 32;
    private static final long POSITIVE_SECONDS = 7 * 24 * 3600;
    private static final long NEGATIVE_SECONDS = 24 * 3600;
    private static final int MAX_BYTES = 64 * 1024;
    private static final int MAX_ENTRIES = 20_000;
    private static final Duration TIMEOUT = Duration.ofSeconds(10);
    private final Path cacheFile;
    private final boolean download;
    private final Function<URI, byte[]> fetch;
    private final LongSupplier clock;
    private final Map<String, Entry> entries = new LinkedHashMap<>();
    private int requests;

    ProfileLookup(Path cacheFile, boolean download) {
        this(cacheFile, download, ProfileLookup::fetch, () -> System.currentTimeMillis() / 1000);
    }

    ProfileLookup(Path cacheFile, boolean download, Function<URI, byte[]> fetch, LongSupplier clock) {
        this.cacheFile = cacheFile;
        this.download = download;
        this.fetch = fetch;
        this.clock = clock;
        load();
    }

    String hash(String head) {
        try {
            if (!validHead(head)) return null;
            long now = clock.getAsLong();
            Entry cached = entries.get(head);
            if (cached != null && now >= cached.time() && now - cached.time() <
                    (cached.hash() == null ? NEGATIVE_SECONDS : POSITIVE_SECONDS)) return cached.hash();
            if (!download || requests >= MAX_REQUESTS) return null;
            String id = head.substring(2);
            String result = null;
            try {
                if (head.startsWith("n/")) {
                    byte[] response = request("https://api.mojang.com/users/profiles/minecraft/" + id);
                    if (response == null) return remember(head, null, now);
                    id = json(response).get("id").getAsString();
                    if (!id.matches("[0-9a-fA-F]{32}")) return remember(head, null, now);
                    if (requests >= MAX_REQUESTS) return null;
                }
                byte[] response = request("https://sessionserver.mojang.com/session/minecraft/profile/" + id);
                if (response != null) {
                    var properties = json(response).getAsJsonArray("properties");
                    if (properties != null) {
                        for (var property : properties) {
                            if (!property.isJsonObject()) continue;
                            JsonObject object = property.getAsJsonObject();
                            if (object.has("name") && "textures".equals(object.get("name").getAsString())) {
                                result = HeadTextures.fromValue(object.get("value").getAsString());
                                break;
                            }
                        }
                    }
                }
            } catch (RuntimeException failure) {
                result = null;
            }
            return remember(head, result, now);
        } catch (RuntimeException failure) {
            return null;
        }
    }

    void save() {
        Path temporary = null;
        try {
            Path target = cacheFile.toAbsolutePath();
            Path parent = target.getParent();
            Files.createDirectories(parent);
            temporary = Files.createTempFile(parent, ".profiles-", ".tmp");
            try (var writer = Files.newBufferedWriter(temporary, StandardCharsets.UTF_8)) {
                for (var entry : entries.entrySet()) {
                    Entry value = entry.getValue();
                    writer.write(entry.getKey() + " " + (value.hash() == null ? "-" : value.hash()) + " " + value.time());
                    writer.newLine();
                }
            }
            Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
        } catch (IOException | RuntimeException failure) {
            // A cache write failure must not prevent compilation.
        } finally {
            if (temporary != null) {
                try {
                    Files.deleteIfExists(temporary);
                } catch (IOException | RuntimeException failure) {
                    // A leftover temporary file does not affect lookups.
                }
            }
        }
    }

    private void load() {
        try (BufferedReader reader = Files.newBufferedReader(cacheFile, StandardCharsets.UTF_8)) {
            String line;
            while (entries.size() < MAX_ENTRIES && (line = reader.readLine()) != null) {
                String[] parts = line.split(" ", -1);
                if (parts.length != 3 || !validHead(parts[0]) ||
                        !(parts[1].equals("-") || HeadTextures.valid(parts[1]))) continue;
                try {
                    long time = Long.parseLong(parts[2]);
                    if (time < 0) continue;
                    entries.put(parts[0], new Entry(parts[1].equals("-") ? null : parts[1], time));
                } catch (NumberFormatException invalid) {
                    // Ignore malformed cache entries.
                }
            }
        } catch (IOException | RuntimeException failure) {
            // An unavailable cache is equivalent to an empty one.
        }
    }

    private String remember(String head, String hash, long now) {
        if (!entries.containsKey(head) && entries.size() >= MAX_ENTRIES) entries.remove(entries.keySet().iterator().next());
        entries.put(head, new Entry(hash, now));
        return hash;
    }

    private byte[] request(String url) {
        requests++;
        byte[] bytes = fetch.apply(URI.create(url));
        return bytes != null && bytes.length <= MAX_BYTES ? bytes : null;
    }

    private static JsonObject json(byte[] bytes) {
        return JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject();
    }

    private static boolean validHead(String head) {
        return head != null && (head.matches("n/[a-z0-9_]{3,16}") || head.matches("u/[0-9a-f]{32}"));
    }

    private static byte[] fetch(URI uri) {
        try {
            HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5))
                    .followRedirects(HttpClient.Redirect.NEVER).build();
            HttpRequest request = HttpRequest.newBuilder(uri).timeout(TIMEOUT).header("User-Agent", "Twilight").GET().build();
            var response = BoundedDownload.read(client, request, MAX_BYTES, TIMEOUT);
            return response.statusCode() == 200 ? response.body() : null;
        } catch (IOException | RuntimeException failure) {
            return null;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return null;
        }
    }

    private record Entry(String hash, long time) {}
}
