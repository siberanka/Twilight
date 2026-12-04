/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.compiler.entity;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import com.siberanka.twilight.integration.model.EntityModelCatalog;

import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Locale;
import java.util.TreeMap;
import java.util.function.Predicate;

/**
 * Geyser defines custom entities while it starts, a few moments after Twilight enables and long before the first build
 * after a start has finished. The pack Twilight served last time knows only the models of that time, so after an update
 * (or with new models) the entities would exist only after one more restart. The model files themselves are on disk at
 * that moment, and a model converts to the same identifiers and properties as in the build, so the catalog for Geyser is
 * made from them: models the served pack lists and that did not change since are taken from it, the others are converted
 * now (within a time budget; a model that did not fit waits for the restart notice of the build).
 */
public final class EarlyEntityCatalog {
    /** Providers whose model folders are read, as SourceDiscovery names them. */
    private static final List<String> PROVIDERS = List.of("bettermodel", "modelengine");

    public record Result(EntityModelCatalog catalog, int converted, int skipped, int unfinished) {}

    private EarlyEntityCatalog() {}

    /**
     * @param plugins      the server's plugins folder
     * @param enabled      whether a provider's models are read at all (Twilight's source mode is not off)
     * @param served       the catalog of the pack served now
     * @param servedSince  when that pack was written (milliseconds); newer model files count as changed
     * @param maxFileBytes largest model file that is read
     * @param budgetNanos  how long the conversions may take together
     */
    public static Result read(Path plugins, Predicate<String> enabled, EntityModelCatalog served, long servedSince,
                              long maxFileBytes, long budgetNanos) throws IOException {
        TreeMap<String, Path> candidates = new TreeMap<>();
        if (!Files.isDirectory(plugins)) return new Result(served, 0, 0, 0);
        try (var children = Files.list(plugins)) {
            for (Path folder : children.filter(Files::isDirectory).toList()) {
                String provider = folder.getFileName().toString().toLowerCase(Locale.ROOT);
                if (!PROVIDERS.contains(provider) || !enabled.test(provider)) continue;
                for (String name : List.of("blueprints", "models")) {
                    Path directory = folder.resolve(name);
                    if (!Files.isDirectory(directory) || Files.isSymbolicLink(directory)) continue;
                    Path root = directory.toRealPath();
                    try (var walk = Files.walk(root, 20)) {
                        for (Path file : walk.filter(path -> Files.isRegularFile(path)
                                && path.getFileName().toString().endsWith(".bbmodel")).toList()) {
                            candidates.putIfAbsent(provider + "/" + root.relativize(file).toString().replace((char) 92, '/'), file);
                        }
                    }
                }
            }
        }
        long deadline = System.nanoTime() + budgetNanos;
        JsonArray models = new JsonArray();
        int converted = 0, skipped = 0, unfinished = 0;
        for (var candidate : candidates.entrySet()) {
            Path file = candidate.getValue();
            boolean current = served.listedSources().contains(candidate.getKey())
                    && Files.getLastModifiedTime(file).toMillis() <= servedSince;
            if (current) {
                skipped++;
                continue;
            }
            if (System.nanoTime() - deadline > 0 || Files.size(file) > maxFileBytes) {
                unfinished++;
                continue;
            }
            try {
                var result = EntityModelConverter.convert("", candidate.getKey(), Files.readAllBytes(file));
                models.add(result.manifest());
                converted++;
            } catch (IOException | RuntimeException unreadable) {
                unfinished++;
            }
        }
        if (converted == 0) return new Result(served, 0, skipped, unfinished);
        JsonObject manifest = new JsonObject();
        manifest.addProperty("version", 1);
        manifest.add("models", models);
        return new Result(served.with(EntityModelCatalog.parse(manifest.toString())), converted, skipped, unfinished);
    }
}
