/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.proxy;

import org.bukkit.configuration.file.YamlConfiguration;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Whether this server is set up to sit behind a proxy (BungeeCord forwarding in {@code spigot.yml}, Velocity modern
 * forwarding in {@code config/paper-global.yml}). A server that is not has no twilight-proxy in front of it now, so
 * what a proxy once said about its Bedrock runtime (kept for 30 days) is not worth reporting.
 */
public final class ProxyForwarding {
    private ProxyForwarding() {}

    /** @param serverFolder the folder holding {@code spigot.yml} and {@code config/} */
    public static boolean behindProxy(Path serverFolder) {
        return enabled(serverFolder.resolve("spigot.yml"), "settings.bungeecord")
                || enabled(serverFolder.resolve("config/paper-global.yml"), "proxies.velocity.enabled")
                || enabled(serverFolder.resolve("paper.yml"), "settings.velocity-support.enabled");
    }

    private static boolean enabled(Path file, String path) {
        return Files.isRegularFile(file) && YamlConfiguration.loadConfiguration(file.toFile()).getBoolean(path);
    }
}
