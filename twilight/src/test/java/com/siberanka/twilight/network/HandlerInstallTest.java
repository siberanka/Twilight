/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.network;

import io.netty.channel.DefaultEventLoop;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertTrue;

class HandlerInstallTest {
    @Test
    void aHandlerIsInPlaceBeforeTheNextPacketOfABusyConnection() throws Exception {
        DefaultEventLoop loop = new DefaultEventLoop();
        try {
            CountDownLatch sending = new CountDownLatch(1);
            loop.execute(() -> {
                sending.countDown();
                try {
                    Thread.sleep(150);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
            });
            assertTrue(sending.await(5, TimeUnit.SECONDS));
            AtomicBoolean installed = new AtomicBoolean();
            BedrockNetwork.install(loop, () -> installed.set(true));
            assertTrue(installed.get(), "the next packet passes the handler");
        } finally {
            loop.shutdownGracefully(0, 1, TimeUnit.SECONDS);
        }
    }

    @Test
    void theConnectionsOwnThreadInstallsAtOnce() throws Exception {
        DefaultEventLoop loop = new DefaultEventLoop();
        try {
            AtomicReference<Boolean> inline = new AtomicReference<>();
            loop.submit(() -> {
                AtomicBoolean installed = new AtomicBoolean();
                BedrockNetwork.install(loop, () -> installed.set(true));
                inline.set(installed.get());
            }).await(5, TimeUnit.SECONDS);
            assertTrue(inline.get());
        } finally {
            loop.shutdownGracefully(0, 1, TimeUnit.SECONDS);
        }
    }
}
