package com.siberanka.twilight.compiler;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.concurrent.CompletionException;
import java.util.concurrent.Flow;

import static org.junit.jupiter.api.Assertions.*;

class SkinCacheTest {
    @Test void cacheOnlyLookupPreservesLegacySkinAndNormalizesDimensions(@TempDir Path cache) throws IOException {
        String hash = "a".repeat(64);
        SkinCache skins = new SkinCache(cache, true);
        assertTrue(skins.skin(hash, false).isEmpty());
        var legacy = new BufferedImage(64, 32, BufferedImage.TYPE_INT_ARGB);
        legacy.setRGB(8, 8, 0xff335577);
        ImageIO.write(legacy, "png", cache.resolve(hash + ".png").toFile());

        var image = ImageIO.read(new ByteArrayInputStream(skins.skin(hash, false).orElseThrow()));
        assertEquals(64, image.getHeight());
        assertEquals(0xff335577, image.getRGB(8, 8));
        assertEquals(0, image.getRGB(8, 40));
    }

    @Test void legacySolidHatLayerIsClearedAsJavaDoes(@TempDir Path cache) throws IOException {
        var legacy = new BufferedImage(64, 32, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 32; y++) for (int x = 32; x < 64; x++) legacy.setRGB(x, y, 0xff000000);
        legacy.setRGB(8, 8, 0x00335577);
        var output = new java.io.ByteArrayOutputStream();
        ImageIO.write(legacy, "png", output);
        var image = ImageIO.read(new ByteArrayInputStream(SkinCache.normalized(output.toByteArray())));
        assertEquals(0, image.getRGB(40, 8) >>> 24);
        assertEquals(0xff335577, image.getRGB(8, 8));

        legacy.setRGB(63, 31, 0);
        output.reset();
        ImageIO.write(legacy, "png", output);
        image = ImageIO.read(new ByteArrayInputStream(SkinCache.normalized(output.toByteArray())));
        assertEquals(0xff000000, image.getRGB(40, 8));
    }

    @Test void olderWidenedCacheEntryIsReadAsLegacy(@TempDir Path cache) throws IOException {
        String hash = "c".repeat(64);
        var widened = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 32; y++) for (int x = 32; x < 64; x++) widened.setRGB(x, y, 0xff000000);
        ImageIO.write(widened, "png", cache.resolve(hash + ".png").toFile());
        var image = ImageIO.read(new ByteArrayInputStream(new SkinCache(cache, false).skin(hash).orElseThrow()));
        assertEquals(0, image.getRGB(40, 8) >>> 24);

        var modern = new BufferedImage(64, 64, BufferedImage.TYPE_INT_ARGB);
        for (int y = 0; y < 64; y++) for (int x = 32; x < 64; x++) modern.setRGB(x, y, 0xff000000);
        ImageIO.write(modern, "png", cache.resolve(hash + ".java.png").toFile());
        image = ImageIO.read(new ByteArrayInputStream(new SkinCache(cache, false).skin(hash).orElseThrow()));
        assertEquals(0xff000000, image.getRGB(40, 8));
    }

    @Test void oversizedCachedRasterIsIgnored(@TempDir Path cache) throws IOException {
        String hash = "b".repeat(64);
        ImageIO.write(new BufferedImage(65, 64, BufferedImage.TYPE_INT_ARGB), "png", cache.resolve(hash + ".png").toFile());
        assertTrue(new SkinCache(cache, false).skin(hash).isEmpty());
    }

    @Test void countsAllResponseBuffersAgainstTheDownloadLimit() {
        var body = new BoundedDownload.Body(4);
        var subscription = new TestSubscription();
        body.onSubscribe(subscription);
        body.onNext(List.of(ByteBuffer.wrap(new byte[]{1, 2}), ByteBuffer.wrap(new byte[]{3, 4})));
        assertFalse(subscription.cancelled);
        body.onNext(List.of(ByteBuffer.wrap(new byte[]{5})));
        assertTrue(subscription.cancelled);
        var error = assertThrows(CompletionException.class, () -> body.getBody().toCompletableFuture().join());
        assertInstanceOf(IOException.class, error.getCause());
    }

    private static final class TestSubscription implements Flow.Subscription {
        private boolean cancelled;
        @Override public void request(long count) {}
        @Override public void cancel() { cancelled = true; }
    }
}
