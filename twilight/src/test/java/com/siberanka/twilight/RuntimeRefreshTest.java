/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight;

import com.siberanka.twilight.geyser.RuntimeContent;
import org.junit.jupiter.api.Test;

import java.util.concurrent.CompletableFuture;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

class RuntimeRefreshTest {
    private final AtomicInteger late = new AtomicInteger();

    private static RuntimeRefresh refresh(CompletableFuture<Void> answer, long timeout) {
        Logger quiet = Logger.getAnonymousLogger();
        quiet.setUseParentHandlers(false);
        return new RuntimeRefresh(new RuntimeContent(() -> answer, quiet), quiet, timeout);
    }

    @Test void publishedInTime() throws Exception {
        RuntimeRefresh refresh = refresh(CompletableFuture.completedFuture(null), 5_000);
        assertEquals("ready", refresh.status());
        assertTrue(refresh.run(late::incrementAndGet));
        assertEquals("last refresh ok, 1 done", refresh.status());
        assertFalse(refresh.running());
        assertEquals(0, late.get());
    }

    @Test void failureKeepsTheRestartPath() throws Exception {
        RuntimeRefresh refresh = refresh(CompletableFuture.failedFuture(new IllegalStateException("bad mapping")), 5_000);
        assertFalse(refresh.run(late::incrementAndGet));
        assertEquals("last refresh failed: IllegalStateException: bad mapping", refresh.status());
        assertEquals(0, late.get());
    }

    @Test void lateSuccessIsStillReported() throws Exception {
        var answer = new CompletableFuture<Void>();
        RuntimeRefresh refresh = refresh(answer, 20);
        assertFalse(refresh.run(late::incrementAndGet));
        assertTrue(refresh.running());
        answer.complete(null);
        assertEquals(1, late.get());
        assertFalse(refresh.running());
    }

    @Test void nothingRunsAfterClose() throws Exception {
        var answer = new CompletableFuture<Void>();
        RuntimeRefresh refresh = refresh(answer, 20);
        assertFalse(refresh.run(late::incrementAndGet));
        refresh.close();
        answer.complete(null);
        assertEquals(0, late.get());
        assertFalse(refresh.run(late::incrementAndGet));
    }

    @Test void refreshLeavesOnlyWhatIsStillMissing() {
        var pending = new TwilightPlugin.RestartRequest(true, true, 7);
        assertEquals(new TwilightPlugin.RestartRequest(false, false, 0), pending.afterRefresh(false, false));
        assertEquals(new TwilightPlugin.RestartRequest(false, true, 7), pending.afterRefresh(false, true));
    }
}
