package com.siberanka.twilight.integration.proxy;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class ProxyForwardingTest {
    @TempDir Path root;

    private void write(String name, String text) throws Exception {
        Path file = root.resolve(name);
        Files.createDirectories(file.getParent());
        Files.writeString(file, text);
    }

    @Test void aServerWithoutForwardingIsNotBehindAProxy() throws Exception {
        assertFalse(ProxyForwarding.behindProxy(root), "no config files at all");
        write("spigot.yml", "settings:\n  bungeecord: false\n");
        write("config/paper-global.yml", "proxies:\n  bungee-cord:\n    online-mode: true\n  velocity:\n    enabled: false\n    secret: ''\n");
        assertFalse(ProxyForwarding.behindProxy(root));
    }

    @Test void bungeeCordForwardingCounts() throws Exception {
        write("spigot.yml", "settings:\n  bungeecord: true\n");
        assertTrue(ProxyForwarding.behindProxy(root));
    }

    @Test void velocityForwardingCountsOnlyInsideItsOwnBlock() throws Exception {
        write("config/paper-global.yml", "proxies:\n  velocity:\n    enabled: true\n    secret: x\n");
        assertTrue(ProxyForwarding.behindProxy(root));
        write("config/paper-global.yml", "proxies:\n  velocity:\n    secret: x\n  other:\n    enabled: true\n");
        assertFalse(ProxyForwarding.behindProxy(root), "an enabled flag of a different block is not Velocity's");
    }
}
