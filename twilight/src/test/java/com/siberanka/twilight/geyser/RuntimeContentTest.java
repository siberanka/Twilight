/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.geyser;

import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;

import static org.junit.jupiter.api.Assertions.*;

class RuntimeContentTest {
    public static class FutureApi {
        public CompletableFuture<Void> refreshCustomContent() { return null; }
    }

    public static class WrongApi {
        public String refreshCustomContent() { return null; }
    }

    private static RuntimeContent.Part part(List<String> events, String name, boolean broken) {
        return new RuntimeContent.Part() {
            @Override public void commit() {
                events.add(name + " commit");
                if (broken) throw new IllegalStateException(name);
            }

            @Override public void rollback() {
                events.add(name + " rollback");
                if (broken) throw new IllegalStateException(name);
            }
        };
    }

    private static RuntimeContent runtime(java.util.function.Supplier<CompletableFuture<?>> call) {
        return new RuntimeContent(call, Logger.getLogger("RuntimeContentTest"));
    }

    @Test void methodRequiresPublicFuture() {
        assertNotNull(RuntimeContent.method(FutureApi.class));
        assertNull(RuntimeContent.method(Object.class));
        assertNull(RuntimeContent.method(WrongApi.class));
    }

    @Test void successCommitsInOrderBeforeCompletion() {
        CompletableFuture<Void> request = new CompletableFuture<>();
        List<String> events = new ArrayList<>();
        RuntimeContent content = runtime(() -> request);
        content.add(part(events, "one", true));
        content.add(part(events, "two", false));
        CompletableFuture<Void> result = content.refresh();
        result.thenRun(() -> events.add("completed"));
        request.complete(null);
        result.join();
        assertEquals(List.of("one commit", "two commit", "completed"), events);
    }

    @Test void failureRollsBackAllAndPreservesCause() {
        CompletableFuture<Void> request = new CompletableFuture<>();
        List<String> events = new ArrayList<>();
        RuntimeContent content = runtime(() -> request);
        content.add(part(events, "one", true));
        content.add(part(events, "two", false));
        CompletableFuture<Void> result = content.refresh();
        IllegalArgumentException failure = new IllegalArgumentException("original");
        request.completeExceptionally(failure);
        CompletionException thrown = assertThrows(CompletionException.class, result::join);
        assertSame(failure, RuntimeContent.cause(thrown));
        assertEquals(List.of("one rollback", "two rollback"), events);
    }

    @Test void requestsAreSerializedAfterSuccessAndFailure() {
        for (boolean fail : List.of(false, true)) {
            CompletableFuture<Void> first = new CompletableFuture<>();
            CompletableFuture<Void> second = new CompletableFuture<>();
            List<String> events = new ArrayList<>();
            AtomicInteger calls = new AtomicInteger();
            RuntimeContent content = runtime(() -> {
                int index = calls.getAndIncrement();
                events.add("request " + index);
                return index == 0 ? first : second;
            });
            content.add(part(events, "part", false));
            CompletableFuture<Void> one = content.refresh();
            CompletableFuture<Void> two = content.refresh();
            assertEquals(List.of("request 0"), events);
            if (fail) first.completeExceptionally(new IllegalStateException());
            else first.complete(null);
            assertEquals(List.of("request 0", fail ? "part rollback" : "part commit", "request 1"), events);
            second.complete(null);
            two.join();
            if (fail) assertThrows(CompletionException.class, one::join);
            else one.join();
            assertEquals(List.of("request 0", fail ? "part rollback" : "part commit", "request 1", "part commit"), events);
        }
    }

    @Test void cancellationDoesNotCancelCommit() {
        CompletableFuture<Void> request = new CompletableFuture<>();
        List<String> events = new ArrayList<>();
        RuntimeContent content = runtime(() -> request);
        content.add(part(events, "part", false));
        CompletableFuture<Void> result = content.refresh();
        assertTrue(result.cancel(false));
        request.complete(null);
        assertEquals(List.of("part commit"), events);
    }

    @Test void nullFutureAndThrowingSupplierFail() {
        RuntimeContent missing = runtime(() -> null);
        assertThrows(CompletionException.class, () -> missing.refresh().join());
        IllegalStateException failure = new IllegalStateException("supplier");
        RuntimeContent throwing = runtime(() -> { throw failure; });
        CompletionException thrown = assertThrows(CompletionException.class, () -> throwing.refresh().join());
        assertSame(failure, RuntimeContent.cause(thrown));
    }

    @Test void reasonNamesTheFirstCause() {
        var disk = new java.io.IOException("disk full");
        assertEquals("IllegalStateException: Unable to build 4, caused by IOException: disk full",
                RuntimeContent.reason(new java.util.concurrent.CompletionException(new IllegalStateException("Unable to build 4", disk))));
        assertEquals("IOException: disk full", RuntimeContent.reason(disk));
        assertEquals("NullPointerException", RuntimeContent.reason(new NullPointerException()));
    }
}
