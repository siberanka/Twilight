/*
 * Copyright (c) 2026 siberanka.
 * Licensed under the Twilight License (PolyForm Noncommercial 1.0.0 with additional terms); see LICENSE.
 */
package com.siberanka.twilight.conflicts;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Locale;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Reads what other tools put in a Geyser folder: extensions (ids), and the options of Geyser's own config. */
public final class GeyserFolder {
    private static final int MAX_EXTENSIONS = 128;
    /** Directory entries looked at; a folder flooded with files must not cost unbounded memory at start. */
    private static final int MAX_SCAN = 4096;
    private static final long MAX_YAML = 64 * 1024;
    private static final Pattern ID = Pattern.compile("(?m)^id:[ \t]*['\"]?([A-Za-z0-9_.-]+)");
    private static final Pattern NAME = Pattern.compile("(?m)^name:[ \t]*['\"]?([A-Za-z0-9_. -]+?)['\"]?[ \t]*$");

    /** Metadata from an extension jar. */
    public record Info(String file, String id, String name, String main, String version) {}

    /** Reads bounded extension descriptors; unreadable jars are skipped. */
    public static List<Info> describe(Path geyserFolder) {
        List<Info> result = new ArrayList<>();
        Path folder = geyserFolder == null ? null : geyserFolder.resolve("extensions");
        if (folder == null || !Files.isDirectory(folder) || Files.isSymbolicLink(folder)) return result;
        try {
            for (Path jar : jars(folder)) {
                if (Files.isSymbolicLink(jar)) continue;
                try (ZipFile zip = new ZipFile(jar.toFile())) {
                    ZipEntry entry = zip.getEntry("extension.yml");
                    if (entry == null || entry.getSize() > MAX_YAML) continue;
                    try (InputStream in = zip.getInputStream(entry)) {
                        byte[] bytes = in.readNBytes((int) MAX_YAML + 1);
                        if (bytes.length > MAX_YAML) continue;
                        String yaml = new String(bytes, StandardCharsets.UTF_8);
                        result.add(new Info(jar.getFileName().toString(), match(ID, yaml), match(NAME, yaml),
                                field(yaml, "main"), field(yaml, "version")));
                    }
                } catch (IOException | RuntimeException unreadable) {
                    // An unreadable descriptor cannot establish the extension's identity.
                }
            }
        } catch (IOException | RuntimeException unreadable) {
            return result;
        }
        return result;
    }

    /** The first jars by name, from at most MAX_SCAN directory entries, so a flooded folder costs bounded memory. */
    private static List<Path> jars(Path folder) throws IOException {
        List<Path> found = new ArrayList<>();
        try (var entries = Files.newDirectoryStream(folder)) {
            int seen = 0;
            for (Path path : entries) {
                if (++seen > MAX_SCAN) break;
                if (path.getFileName().toString().toLowerCase(Locale.ROOT).endsWith(".jar")) found.add(path);
            }
        }
        found.sort(null);
        return found.subList(0, Math.min(found.size(), MAX_EXTENSIONS));
    }

    private static String match(Pattern pattern, String yaml) {
        Matcher matcher = pattern.matcher(yaml);
        return matcher.find() ? matcher.group(1).strip() : "";
    }

    private static String field(String yaml, String key) {
        return match(Pattern.compile("(?m)^" + key + ":[ \\t]*['\"]?([A-Za-z0-9_.$+-]+)"), yaml);
    }

    private GeyserFolder() {}

    /**
     * The ids and names of the extension jars in {@code geyser/extensions} (from each jar's {@code extension.yml};
     * the file name when a jar has none). Unreadable jars are skipped; never throws.
     */
    public static Set<String> extensions(Path geyserFolder) {
        Set<String> found = new TreeSet<>();
        Path folder = geyserFolder == null ? null : geyserFolder.resolve("extensions");
        if (folder == null || !Files.isDirectory(folder) || Files.isSymbolicLink(folder)) return found;
        try {
            for (Path jar : jars(folder)) {
                found.add(jar.getFileName().toString().toLowerCase(Locale.ROOT).replaceAll("[.]jar$", ""));
                try (ZipFile zip = new ZipFile(jar.toFile())) {
                    ZipEntry entry = zip.getEntry("extension.yml");
                    if (entry == null || entry.getSize() > MAX_YAML) continue;
                    try (InputStream in = zip.getInputStream(entry)) {
                        String yaml = new String(in.readNBytes((int) MAX_YAML), StandardCharsets.UTF_8);
                        Matcher id = ID.matcher(yaml);
                        if (id.find()) found.add(id.group(1).toLowerCase(Locale.ROOT));
                        Matcher name = NAME.matcher(yaml);
                        if (name.find()) found.add(name.group(1).strip().toLowerCase(Locale.ROOT));
                    }
                } catch (IOException | RuntimeException unreadable) {
                    // A broken jar is Geyser's to report.
                }
            }
        } catch (IOException | RuntimeException unreadable) {
            // The listing is a hint.
        }
        return found;
    }

    /** A boolean option of Geyser's {@code config.yml} (top level or nested), if it is set there. */
    public static Optional<Boolean> option(Path geyserFolder, String key) {
        if (geyserFolder == null) return Optional.empty();
        Path file = geyserFolder.resolve("config.yml");
        try {
            if (!Files.isRegularFile(file) || Files.size(file) > 1_048_576) return Optional.empty();
            Matcher matcher = Pattern.compile("(?m)^[ \t]*" + Pattern.quote(key) + ":[ \t]*(true|false)(?![A-Za-z0-9])").matcher(Files.readString(file));
            return matcher.find() ? Optional.of(Boolean.parseBoolean(matcher.group(1))) : Optional.empty();
        } catch (IOException | RuntimeException unreadable) {
            return Optional.empty();
        }
    }
}
