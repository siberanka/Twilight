package com.siberanka.twilight.integration.proxy;

import com.siberanka.twilight.protocol.PackChannel;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.*;

class ProxyFeaturesTest {
    @TempDir Path root;

    @Test void spritesRoundTripAndRejectTamperingAndOtherSecrets() {
        long now = 1_000_000_000_000L;
        var key = PackChannel.Key.derive("a sufficiently long shared secret");
        var other = PackChannel.Key.derive("another sufficiently long secret");
        var keys = java.util.List.of("minecraft:blocks|minecraft:block/stone");
        byte[] message = PackChannel.sprites(key, now, keys);
        var sprites = assertInstanceOf(PackChannel.Sprites.class, PackChannel.read(message, java.util.List.of(key), now));
        assertEquals(java.util.List.of("minecraft:blocks|minecraft:block/stone"), sprites.keys());
        assertNull(PackChannel.read(message, java.util.List.of(other), now));
        byte[] tampered = message.clone();
        tampered[tampered.length - 1] ^= 1;
        assertNull(PackChannel.read(tampered, java.util.List.of(key), now));
        assertNull(PackChannel.read(message, java.util.List.of(key), now + 10 * 60 * 1000));
        assertInstanceOf(PackChannel.Displayed.class,
                PackChannel.read(PackChannel.displayed(key, now, keys), java.util.List.of(key), now));
    }

    @Test void craftEngineCapabilityRoundTripsChangesAndExpires() {
        long now = 1_000_000_000_000L;
        var key = PackChannel.Key.derive("a sufficiently long shared secret");
        int flags = PackChannel.withVersion(PackChannel.CRAFTENGINE_EXTENSION, 10203);
        var message = PackChannel.capabilities(key, now, flags);
        var capability = assertInstanceOf(PackChannel.Capabilities.class, PackChannel.read(message, java.util.List.of(key), now));
        assertTrue(capability.has(PackChannel.CRAFTENGINE_EXTENSION));
        assertEquals(10203, PackChannel.versionOf(capability.flags()));
        var features = ProxyFeatures.load(root.resolve("features.properties"));
        assertTrue(features.accept(capability, now).craftEngineChanged());
        assertFalse(features.accept(capability, now + 1).craftEngineChanged());
        assertTrue(features.craftEngineExtension(now + 1 + ProxyFeatures.MAX_AGE_MILLIS));
        assertFalse(features.craftEngineExtension(now + 2 + ProxyFeatures.MAX_AGE_MILLIS));
        assertTrue(features.accept(new PackChannel.Capabilities(now, 0), now + 2).craftEngineChanged());
        assertFalse(features.accept(new PackChannel.Capabilities(now, 0), now + 3).craftEngineChanged());
    }

    @Test void remembersWhatTheProxyShowsAcrossRestarts() throws Exception {
        Path file = root.resolve("proxy-features.properties");
        ProxyFeatures features = ProxyFeatures.load(file);
        long now = 1_000_000_000_000L;
        assertFalse(features.itemDisplays(now), "nothing said yet");
        ProxyFeatures.Update update = features.accept(new PackChannel.Capabilities(now, PackChannel.ITEM_DISPLAYS), now);
        assertTrue(update.itemDisplaysChanged());
        assertTrue(update.save());
        features.save();
        assertTrue(ProxyFeatures.load(file).itemDisplays(now + 1000));

        ProxyFeatures.Update repeated = features.accept(new PackChannel.Capabilities(now, PackChannel.ITEM_DISPLAYS), now + 1000);
        assertFalse(repeated.itemDisplaysChanged());
        assertFalse(repeated.save(), "an unchanged statement is not written on every join");

        ProxyFeatures.Update off = features.accept(new PackChannel.Capabilities(now, 0), now + 2000);
        assertTrue(off.itemDisplaysChanged());
        assertFalse(features.itemDisplays(now + 2000));
    }

    @Test void aStatementNobodyRepeatsExpiresAndBrokenFilesMeanNothing() throws Exception {
        Path file = root.resolve("proxy-features.properties");
        ProxyFeatures features = ProxyFeatures.load(file);
        long now = 1_000_000_000_000L;
        features.accept(new PackChannel.Capabilities(now, PackChannel.ITEM_DISPLAYS), now);
        assertTrue(features.itemDisplays(now + ProxyFeatures.MAX_AGE_MILLIS));
        assertFalse(features.itemDisplays(now + ProxyFeatures.MAX_AGE_MILLIS + 1));
        assertFalse(features.itemDisplays(now - 1), "a clock set back does not extend it");
        Files.writeString(file, "flags=x\nconfirmed=?");
        assertFalse(ProxyFeatures.load(file).itemDisplays(now));
    }
}
