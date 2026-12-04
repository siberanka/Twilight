package com.siberanka.twilight.integration.model;

import org.junit.jupiter.api.Test;

import java.util.ArrayDeque;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

class ModelSessionWorkTest {
    private final ArrayDeque<Runnable> ready = new ArrayDeque<>();
    private final ArrayDeque<Runnable> delayed = new ArrayDeque<>();

    @Test void stalledViewerReceivesTheFinalStateOnTheNextExecutorTurn() {
        var latest = new HashMap<Integer, ModelFrame>();
        var sent = new HashMap<Integer, ModelFrame>();
        var reveal = new ModelReveal();
        var reveals = new AtomicInteger();
        long recovery = TimeUnit.SECONDS.toNanos(20);
        var work = new ModelSessionWork<Integer>(ready::add, delayed::add, batch -> {
            batch.visitFrames(key -> sent.put(key, latest.get(key)), () -> fail("Unexpected full refresh"));
            assertFalse(reveal.retry(recovery, reveals::incrementAndGet));
        }, () -> fail("No reveal retries remain"));
        ModelFrame initial = new ModelFrame(Map.of("initial", 1), 1, 1, 1);
        latest.put(1, initial);
        latest.put(2, initial);
        work.frame(2);
        for (int i = 0; i < 100_000; i++) {
            latest.put(1, new ModelFrame(Map.of("frame", i), 2, i == 0 ? 3 : 0, 4)
                    .withPreviousOverrides(latest.get(1)));
            work.frame(1);
            reveal.request(i, i == 0);
        }
        assertEquals(1, ready.size());
        assertTrue(delayed.isEmpty());
        assertTrue(sent.isEmpty());

        ready.remove().run();
        assertEquals(Map.of(1, new ModelFrame(Map.of("initial", 1, "frame", 99_999), 2, 3, 4),
                2, initial), sent);
        assertEquals(1, reveals.get());
        assertTrue(ready.isEmpty());
        assertTrue(delayed.isEmpty());
    }

    @Test void onlyAViewerWideRefreshScansTheFakeCache() {
        var cache = new HashMap<Integer, Integer>();
        for (int i = 0; i < 10_000; i++) cache.put(i, i);
        var lookups = new AtomicInteger();
        var scanned = new AtomicInteger();
        var scans = new AtomicInteger();
        var work = new ModelSessionWork<Integer>(ready::add, delayed::add, batch -> {
            batch.visitFrames(key -> {
                assertNotNull(cache.get(key));
                lookups.incrementAndGet();
            }, () -> {
                scans.incrementAndGet();
                cache.values().forEach(entity -> scanned.incrementAndGet());
            });
        }, () -> fail("Unexpected reveal retry"));
        for (int i = 0; i < 1000; i++) {
            work.frame(4);
            work.frame(500);
            work.frame(9999);
        }
        assertEquals(1, ready.size());
        ready.remove().run();
        assertEquals(3, lookups.get());
        assertEquals(0, scanned.get());

        work.reap();
        ready.remove().run();
        assertEquals(3, lookups.get());
        assertEquals(0, scans.get());

        work.refresh();
        work.refresh();
        work.frame(500);
        assertEquals(1, ready.size());
        ready.remove().run();
        assertEquals(1, scans.get());
        assertEquals(10_000, scanned.get());
        assertEquals(3, lookups.get());

        work.frame(9999);
        ready.remove().run();
        assertEquals(1, scans.get());
        assertEquals(4, lookups.get());
    }

    @Test void retiredMarksDiscardTheirDirtyKeysAndRestoreOnTheNextTurn() {
        var batch = new AtomicReference<ModelSessionWork.Batch<Integer>>();
        var work = new ModelSessionWork<Integer>(ready::add, delayed::add, batch::set, () -> {});
        for (int i = 0; i < 100_000; i++) {
            work.frame(i);
            work.discardFrame(i);
        }
        work.frame(5);
        work.restore(3);
        work.restore(3);
        assertEquals(1, ready.size());
        assertTrue(delayed.isEmpty());
        ready.remove().run();
        assertEquals(Set.of(5), batch.get().dirty());
        assertEquals(Set.of(3), batch.get().restores());
    }

    @Test void requestsDuringReconciliationScheduleOneFollowup() {
        var scans = new AtomicInteger();
        var running = new AtomicReference<ModelSessionWork<Integer>>();
        var work = new ModelSessionWork<Integer>(ready::add, delayed::add, batch -> {
            if (scans.incrementAndGet() == 1) {
                for (int i = 0; i < 100; i++) running.get().frame(2);
                assertTrue(ready.isEmpty());
            } else {
                assertEquals(Set.of(2), batch.dirty());
            }
        }, () -> {});
        running.set(work);
        work.frame(1);
        ready.remove().run();
        assertEquals(1, ready.size());
        ready.remove().run();
        assertEquals(2, scans.get());
        assertTrue(ready.isEmpty());
    }

    @Test void oneDelayedRevealRetryDoesNotDelayFramesAndDisconnectInvalidatesBothLanes() {
        var drains = new AtomicInteger();
        var retries = new AtomicInteger();
        var work = new ModelSessionWork<Integer>(ready::add, delayed::add,
                batch -> drains.incrementAndGet(), retries::incrementAndGet);
        for (int i = 0; i < 1000; i++) work.scheduleRetry();
        work.frame(1);
        assertEquals(1, delayed.size());
        assertEquals(1, ready.size());
        ready.remove().run();
        assertEquals(1, drains.get());
        assertEquals(0, retries.get());

        work.frame(2);
        work.close();
        work.frame(3);
        work.scheduleRetry();
        ready.remove().run();
        delayed.remove().run();
        assertEquals(1, drains.get());
        assertEquals(0, retries.get());
        assertTrue(ready.isEmpty());
        assertTrue(delayed.isEmpty());
    }
}
