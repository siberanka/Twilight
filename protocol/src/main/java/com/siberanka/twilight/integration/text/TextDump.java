/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.text;

import java.io.BufferedWriter;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.atomic.AtomicLong;

/** Optional asynchronous packet text capture. */
public final class TextDump implements AutoCloseable {
    private static final int TEXT_LIMIT = 65536;
    private static final long SIZE_LIMIT = 33554432L;
    private final Path path;
    private final LinkedBlockingQueue<String> queue = new LinkedBlockingQueue<>(4096);
    private final AtomicLong dropped = new AtomicLong();
    private volatile boolean stopped;
    private boolean closed;
    private boolean waiting;
    private Thread worker;

    private TextDump(Path path) {
        this.path = path;
    }

    /** Creates a capture when the system property names a file. */
    public static TextDump fromSystemProperty() {
        String value = System.getProperty("twilight.textDump");
        return value == null || value.isBlank() ? null : new TextDump(Path.of(value));
    }

    /** Returns the destination file. */
    public Path path() {
        return path;
    }

    /** Queues one packet comparison without waiting for disk writes. */
    public void record(String packetType, String player, Object before, Object after) {
        if (stopped) return;
        String record = "=== " + Instant.now() + " " + packetType + " player=" + player
                + "\nBEFORE: " + cut(String.valueOf(before))
                + "\nAFTER: " + (after == before ? "(unchanged)" : cut(String.valueOf(after))) + "\n";
        synchronized (this) {
            if (closed || stopped) return;
            if (!queue.offer(record)) {
                dropped.incrementAndGet();
                return;
            }
            if (worker == null) {
                worker = new Thread(this::writeRecords, "Twilight-TextDump");
                worker.setDaemon(true);
                worker.start();
            }
        }
    }

    private static String cut(String text) {
        return text.length() <= TEXT_LIMIT ? text : text.substring(0, TEXT_LIMIT) + "...(cut)";
    }

    private void writeRecords() {
        long written = 0;
        try (BufferedWriter writer = Files.newBufferedWriter(path, StandardCharsets.UTF_8,
                StandardOpenOption.CREATE, StandardOpenOption.APPEND)) {
            while (true) {
                String record;
                synchronized (this) {
                    if (closed && queue.isEmpty()) break;
                    waiting = !closed;
                }
                if (waiting) {
                    try {
                        record = queue.take();
                    } catch (InterruptedException interrupted) {
                        record = queue.poll();
                    } finally {
                        synchronized (this) {
                            waiting = false;
                            Thread.interrupted();
                        }
                    }
                } else {
                    record = queue.poll();
                }
                if (record == null) break;
                int bytes = record.getBytes(StandardCharsets.UTF_8).length;
                if (written + bytes >= SIZE_LIMIT) {
                    long remaining = SIZE_LIMIT - written;
                    int end = 0;
                    while (end < record.length()) {
                        int codePoint = record.codePointAt(end);
                        int width = codePoint < 0x80 ? 1 : codePoint < 0x800 ? 2 : codePoint < 0x10000 ? 3 : 4;
                        if (width > remaining) break;
                        remaining -= width;
                        end += Character.charCount(codePoint);
                    }
                    writer.write(record, 0, end);
                    if (end > 0 && record.charAt(end - 1) != '\n') writer.write('\n');
                    writer.write("=== dump size limit reached\n");
                    break;
                }
                writer.write(record);
                written += bytes;
                if (queue.isEmpty()) writer.flush();
                synchronized (this) {
                    if (closed && queue.isEmpty()) break;
                }
            }
        } catch (IOException ignored) {
            // Capture failures must not affect packet translation.
        } finally {
            stopped = true;
        }
    }

    /** Stops accepting records and waits briefly for queued writes. */
    @Override public void close() {
        Thread current;
        synchronized (this) {
            closed = true;
            current = worker;
            if (current != null && waiting) current.interrupt();
        }
        if (current != null) {
            try {
                current.join(2000);
            } catch (InterruptedException interrupted) {
                Thread.currentThread().interrupt();
            }
        }
    }
}
