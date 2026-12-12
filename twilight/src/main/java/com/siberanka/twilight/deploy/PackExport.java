/*
 * Copyright (c) 2026 siberanka.
 * Licensed under the Twilight License (PolyForm Noncommercial 1.0.0 with additional terms); see LICENSE.
 */
package com.siberanka.twilight.deploy;

import java.io.IOException;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

/**
 * Every successful build is also written to {@code plugins/Twilight/export}: the Bedrock pack as
 * {@code Twilight.mcpack} and Geyser's item mappings. Servers whose Geyser runs on a proxy, or that
 * send the pack with another plugin ({@code geyser.send-pack-to-bedrock: false}), take them from there.
 * Files are replaced atomically, so a reader never sees a half-written pack.
 * Other files in the mappings folder are left alone.
 */
public final class PackExport {
    /** The exported pack, relative to Twilight's data folder. */
    public static final String PACK = "export/Twilight.mcpack";

    private PackExport() {}

    public static void write(Path buildOutput, Path dataDirectory) throws IOException {
        Path export = dataDirectory.resolve("export");
        Files.createDirectories(export);
        Path pack = buildOutput.resolve("pack.zip");
        if (!Files.isRegularFile(pack)) throw new IOException("The build has no pack to export: " + pack);
        Map<Path, Path> copies = new LinkedHashMap<>();
        copies.put(dataDirectory.resolve(PACK), pack);
        Path mappings = export.resolve("custom_mappings");
        Set<String> written = new HashSet<>();
        Path source = buildOutput.resolve("custom_mappings");
        if (Files.isDirectory(source)) {
            Files.createDirectories(mappings);
            try (var files = Files.list(source)) {
                for (Path file : files.filter(Files::isRegularFile).sorted().toList()) {
                    String name = "twilight_" + file.getFileName().toString().replaceFirst("^geyser_", "");
                    copies.put(mappings.resolve(name), file);
                    written.add(name);
                }
            }
        }
        Set<Path> temporary = new HashSet<>();
        try {
            for (var copy : copies.entrySet()) {
                Path tmp = copy.getKey().resolveSibling(copy.getKey().getFileName() + ".tmp");
                temporary.add(tmp);
                Files.copy(copy.getValue(), tmp, StandardCopyOption.REPLACE_EXISTING);
            }
        } catch (IOException failure) {
            for (Path tmp : temporary) {
                try {
                    Files.deleteIfExists(tmp);
                } catch (IOException cleanupFailure) {
                    failure.addSuppressed(cleanupFailure);
                }
            }
            throw failure;
        }
        for (Path target : copies.keySet()) move(target);
        if (Files.isDirectory(mappings)) try (var files = Files.list(mappings)) {
            for (Path stale : files.filter(Files::isRegularFile).toList()) {
                String name = stale.getFileName().toString();
                if (name.startsWith("twilight_") && name.endsWith(".json") && !written.contains(name)) Files.delete(stale);
            }
        }
    }

    private static void move(Path target) throws IOException {
        Path temporary = target.resolveSibling(target.getFileName() + ".tmp");
        try {
            Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING);
        } catch (AtomicMoveNotSupportedException unsupported) {
            Files.move(temporary, target, StandardCopyOption.REPLACE_EXISTING);
        }
    }
}
