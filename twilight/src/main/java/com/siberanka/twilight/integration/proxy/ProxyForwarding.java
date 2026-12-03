/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.proxy;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.regex.Pattern;

/**
 * Whether this server is set up to sit behind a proxy (BungeeCord forwarding in {@code spigot.yml}, Velocity modern
 * forwarding in {@code config/paper-global.yml}). A server that is not has no twilight-proxy in front of it now, so
 * what a proxy once said about its Bedrock runtime (kept for 30 days) is not worth reporting.
 */
public final class ProxyForwarding {
    private static final Pattern BUNGEE = Pattern.compile("^\s*bungeecord:\s*true\s*(#.*)?$", Pattern.CASE_INSENSITIVE);
    private static final Pattern VELOCITY_BLOCK = Pattern.compile("^(\s*)(velocity|velocity-support):\s*(#.*)?$");
    private static final Pattern ENABLED = Pattern.compile("^(\s*)enabled:\s*true\s*(#.*)?$", Pattern.CASE_INSENSITIVE);

    private ProxyForwarding() {}

    /** @param serverFolder the folder holding {@code spigot.yml} and {@code config/} (the server's working directory) */
    public static boolean behindProxy(Path serverFolder) {
        return read(serverFolder.resolve("spigot.yml")).stream().anyMatch(line -> BUNGEE.matcher(line).matches())
                || velocity(read(serverFolder.resolve("config").resolve("paper-global.yml")))
                || velocity(read(serverFolder.resolve("paper.yml")));
    }

    private static boolean velocity(List<String> lines) {
        for (int i = 0; i < lines.size(); i++) {
            var block = VELOCITY_BLOCK.matcher(lines.get(i));
            if (!block.matches()) continue;
            int indent = block.group(1).length();
            for (int next = i + 1; next < lines.size(); next++) {
                String line = lines.get(next);
                if (line.isBlank() || line.strip().startsWith("#")) continue;
                int own = line.length() - line.stripLeading().length();
                if (own <= indent) break;
                if (ENABLED.matcher(line).matches()) return true;
            }
        }
        return false;
    }

    private static List<String> read(Path file) {
        try {
            return Files.isRegularFile(file) ? Files.readAllLines(file, StandardCharsets.UTF_8) : List.of();
        } catch (IOException | RuntimeException unreadable) {
            return List.of();
        }
    }
}
