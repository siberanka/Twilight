/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.proxy;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;

import static org.junit.jupiter.api.Assertions.*;

class ContentRefreshTest {
    private record Task(long at, Runnable action) {}

    private static final class Fixture {
        long time;
        final List<Task> tasks = new ArrayList<>();
        final List<CompletableFuture<Void>> calls = new ArrayList<>();
        final List<Set<String>> successes = new ArrayList<>();
        final List<Throwable> failures = new ArrayList<>();
        final List<String> fallback = new ArrayList<>();
        final ContentRefresh refresh = new ContentRefresh(this::later, this::call, successes::add, failures::add);

        void later(Runnable action, Long delay) {
            tasks.add(new Task(time + delay, action));
        }

        CompletableFuture<Void> call() {
            CompletableFuture<Void> future = new CompletableFuture<>();
            calls.add(future);
            return future;
        }

        void request(String reason) {
            refresh.request(reason, () -> fallback.add(reason));
        }

        void advance(long millis) {
            long end = time + millis;
            while (true) {
                Task next = tasks.stream().filter(task -> task.at() <= end).min(Comparator.comparingLong(Task::at)).orElse(null);
                if (next == null) break;
                tasks.remove(next);
                time = next.at();
                next.action().run();
            }
            time = end;
        }
    }

    @Test void batchesChangesAndRunsAgainAfterAnActiveRefresh() {
        Fixture fixture = new Fixture();
        fixture.request("items");
        fixture.advance(2_000);
        fixture.request("blocks");
        fixture.advance(2_999);
        assertTrue(fixture.calls.isEmpty());
        fixture.advance(1);
        assertEquals(1, fixture.calls.size());
        fixture.request("heads");
        fixture.advance(3_000);
        assertEquals(1, fixture.calls.size());
        fixture.calls.get(0).complete(null);
        assertEquals(List.of(Set.of("items", "blocks")), fixture.successes);
        fixture.advance(3_000);
        assertEquals(2, fixture.calls.size());
        fixture.calls.get(1).complete(null);
        assertEquals(List.of(Set.of("items", "blocks"), Set.of("heads")), fixture.successes);
        assertTrue(fixture.fallback.isEmpty());
    }

    @Test void failureRunsEveryFallbackOnce() {
        Fixture fixture = new Fixture();
        fixture.request("items");
        fixture.request("blocks");
        fixture.advance(3_000);
        fixture.calls.get(0).completeExceptionally(new IllegalStateException("failed"));
        assertEquals(1, fixture.failures.size());
        assertEquals(List.of("items", "blocks"), fixture.fallback);
        fixture.advance(300_000);
        assertEquals(1, fixture.failures.size());
    }

    @Test void lateSuccessAfterTimeoutIsReported() {
        Fixture fixture = new Fixture();
        fixture.request("items");
        fixture.advance(303_000);
        assertEquals(List.of("items"), fixture.fallback);
        assertEquals(1, fixture.failures.size());
        fixture.calls.get(0).complete(null);
        assertEquals(List.of(Set.of("items")), fixture.successes);
        assertFalse(fixture.refresh.running());
    }

    @Test void changesWhileGeyserHangsAreReportedAtOnce() {
        Fixture fixture = new Fixture();
        fixture.request("items");
        fixture.advance(303_000);
        fixture.request("blocks");
        assertEquals(List.of("items", "blocks"), fixture.fallback);
        assertTrue(fixture.refresh.joined("files", () -> fixture.fallback.add("files")));
        assertEquals(List.of("items", "blocks", "files"), fixture.fallback);
        fixture.calls.get(0).complete(null);
        fixture.advance(3_000);
        assertEquals(2, fixture.calls.size());
    }

    @Test void changesInsideARefreshBelongToIt() {
        Fixture fixture = new Fixture();
        assertFalse(fixture.refresh.joined("items", () -> { }));
        fixture.request("blocks");
        fixture.advance(3_000);
        assertTrue(fixture.refresh.joined("items", () -> fixture.fallback.add("items")));
        fixture.calls.get(0).completeExceptionally(new IllegalStateException("failed"));
        assertEquals(List.of("blocks", "items"), fixture.fallback);
        fixture.advance(10_000);
        assertEquals(1, fixture.calls.size());
    }

    @Test void closeSuppressesPendingCallbacks() {
        Fixture fixture = new Fixture();
        fixture.request("items");
        fixture.advance(3_000);
        fixture.refresh.close();
        fixture.calls.get(0).complete(null);
        fixture.advance(300_000);
        assertTrue(fixture.successes.isEmpty());
        assertTrue(fixture.failures.isEmpty());
        assertTrue(fixture.fallback.isEmpty());
    }
}
