/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.geyser;

import org.geysermc.geyser.api.GeyserApi;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionException;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.TimeUnit;
import java.util.function.Supplier;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Publishes changed custom content without a restart, on a Geyser that offers {@code GeyserApi#refreshCustomContent()}.
 *
 * <p>Geyser's own releases have no such method: custom items, blocks, heads and entities are then registered only when
 * the server starts. The method is looked up by name, so Twilight needs no other Geyser API. During a refresh Geyser fires
 * its registration events again; every Twilight part keeps the new registration as a candidate, and all parts switch
 * together after Geyser published the content, or keep the old one when it did not.
 */
public final class RuntimeContent {
    /** A Twilight part that registers content with Geyser. */
    public interface Part {
        /** Geyser published the content registered last. */
        void commit();

        /** Geyser kept the old content. */
        void rollback();
    }

    static final String METHOD = "refreshCustomContent";

    private final Supplier<? extends CompletableFuture<?>> call;
    private final Logger logger;
    private final List<Part> parts = new CopyOnWriteArrayList<>();
    private CompletableFuture<Void> last = CompletableFuture.completedFuture(null);

    /** @param call asks Geyser for a refresh; the future completes when the content is published */
    public RuntimeContent(Supplier<? extends CompletableFuture<?>> call, Logger logger) {
        this.call = call;
        this.logger = logger;
    }

    /** The refresh of the Geyser on this server, or null when it has none. Does not need a started Geyser. */
    public static RuntimeContent find(Logger logger) {
        try {
            Method method = method(GeyserApi.class);
            return method == null ? null : new RuntimeContent(() -> settled(invoke(method, GeyserApi.api())), logger);
        } catch (LinkageError | RuntimeException unavailable) {
            return null;
        }
    }

    /**
     * A login takes its content a moment before Twilight hears of the session. Switching shortly after Geyser published
     * makes a login that was under way count as an old session, which is always safe.
     */
    private static CompletableFuture<?> settled(CompletableFuture<?> published) {
        return published.thenRunAsync(() -> { }, CompletableFuture.delayedExecutor(1, TimeUnit.SECONDS));
    }

    /** The public refresh method without parameters that returns a future, or null. */
    static Method method(Class<?> api) {
        try {
            Method method = api.getMethod(METHOD);
            return CompletableFuture.class.isAssignableFrom(method.getReturnType()) ? method : null;
        } catch (NoSuchMethodException absent) {
            return null;
        }
    }

    static CompletableFuture<?> invoke(Method method, Object api) {
        if (api == null) return CompletableFuture.failedFuture(new IllegalStateException("Geyser is not running"));
        try {
            Object result = method.invoke(api);
            return result instanceof CompletableFuture<?> future ? future
                    : CompletableFuture.failedFuture(new IllegalStateException("Geyser returned no result"));
        } catch (InvocationTargetException failure) {
            return CompletableFuture.failedFuture(failure.getCause() == null ? failure : failure.getCause());
        } catch (ReflectiveOperationException | RuntimeException failure) {
            return CompletableFuture.failedFuture(failure);
        }
    }

    public void add(Part part) {
        if (part != null) parts.add(part);
    }

    public void remove(Part part) {
        parts.remove(part);
    }

    /**
     * Asks Geyser to register the deployed content again. Requests run one after another, so a part never holds the
     * candidates of two refreshes. The result completes after every part switched; it fails when Geyser kept the old content.
     */
    public synchronized CompletableFuture<Void> refresh() {
        CompletableFuture<Void> next = last.handle((done, failed) -> null).thenCompose(ignored -> request()).handle((done, failed) -> {
            for (Part part : parts) {
                try {
                    if (failed == null) part.commit();
                    else part.rollback();
                } catch (RuntimeException | LinkageError broken) {
                    logger.log(Level.WARNING, "A Twilight part could not switch to the refreshed Bedrock content", broken);
                }
            }
            if (failed != null) throw new CompletionException(cause(failed));
            return null;
        });
        last = next;
        // A caller that gives up waiting must not cancel the bookkeeping above.
        return next.copy();
    }

    private CompletableFuture<?> request() {
        try {
            CompletableFuture<?> result = call.get();
            return result == null ? CompletableFuture.failedFuture(new IllegalStateException("Geyser returned no result")) : result;
        } catch (RuntimeException | LinkageError failure) {
            return CompletableFuture.failedFuture(failure);
        }
    }

    /** The reason under the wrappers futures add. */
    public static Throwable cause(Throwable failure) {
        Throwable at = failure;
        while (at instanceof CompletionException && at.getCause() != null) at = at.getCause();
        return at;
    }

    /** One log line for a failed refresh: Geyser's own message and, when it wraps another failure, the first cause. */
    public static String reason(Throwable failure) {
        Throwable outer = cause(failure);
        Throwable root = outer;
        for (int depth = 0; depth < 16 && root.getCause() != null && root.getCause() != root; depth++) root = root.getCause();
        String text = line(outer);
        return root == outer || text.contains(line(root)) ? text : text + ", caused by " + line(root);
    }

    private static String line(Throwable failure) {
        String message = failure.getMessage();
        if (message == null || message.isBlank()) return failure.getClass().getSimpleName();
        message = message.strip().replaceAll("\\R+", " ");
        return failure.getClass().getSimpleName() + ": " + (message.length() > 200 ? message.substring(0, 200) + "..." : message);
    }
}
