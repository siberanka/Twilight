package com.siberanka.twilight.logging;

import java.io.BufferedWriter;
import java.io.IOException;
import java.io.PrintWriter;
import java.io.StringWriter;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.format.DateTimeFormatter;
import java.util.Locale;
import java.util.UUID;

/** Per-operation append-only diagnostic log. Never contains resource-pack file contents. */
public final class OperationLog implements AutoCloseable {
    private static final DateTimeFormatter FILE_TIME = DateTimeFormatter.ofPattern("yyyyMMdd-HHmmss-SSS");
    private final Path path;
    /** Lines written before the file is open. */
    private final StringBuilder pending = new StringBuilder();
    private BufferedWriter writer;

    private OperationLog(Path path) {
        this.path = path;
    }

    public static OperationLog create(Path dataDirectory, String operation) throws IOException {
        OperationLog log = deferred(dataDirectory, operation);
        log.open();
        return log;
    }

    /**
     * A log whose file is created by {@link #open()} (or {@link #close()}) on a worker thread. Creating a file can
     * take seconds on a busy disk or behind a virus scanner, and the server thread must not wait for it.
     */
    public static OperationLog deferred(Path dataDirectory, String operation) {
        String safe = operation.toLowerCase(Locale.ROOT).replaceAll("[^a-z0-9_-]", "_");
        Path directory = dataDirectory.toAbsolutePath().normalize().resolve("logs");
        Path path = directory.resolve(safe + "-log-" + FILE_TIME.format(LocalDateTime.now()) + '-' +
                UUID.randomUUID().toString().substring(0, 8) + ".txt");
        OperationLog log = new OperationLog(path);
        log.info("operation", operation);
        return log;
    }

    /** Creates the file and writes the lines collected so far; does nothing when it is open. */
    public void open() throws IOException {
        synchronized (this) {
            if (writer != null) return;
        }
        // Outside the lock: a line from the server thread must not wait for the disk either.
        Files.createDirectories(path.getParent());
        BufferedWriter opened = Files.newBufferedWriter(path, StandardCharsets.UTF_8,
                StandardOpenOption.CREATE_NEW, StandardOpenOption.WRITE);
        synchronized (this) {
            writer = opened;
            writer.write(pending.toString());
            writer.flush();
            pending.setLength(0);
        }
    }

    public Path path() { return path; }

    public synchronized void info(String phase, Object value) {
        write("INFO", phase, String.valueOf(value));
    }

    public synchronized void warn(String phase, Object value) {
        write("WARN", phase, String.valueOf(value));
    }

    public synchronized void failure(String phase, Throwable failure) {
        StringWriter trace = new StringWriter();
        failure.printStackTrace(new PrintWriter(trace));
        write("ERROR", phase, trace.toString());
    }

    private void write(String level, String phase, String value) {
        String line = Instant.now() + " [" + level + "] [" + Thread.currentThread().getName() + "] " + phase + " | " + value + System.lineSeparator();
        if (writer == null) {
            pending.append(line);
            return;
        }
        try {
            writer.write(line);
            writer.flush();
        } catch (IOException ignored) {
            // The primary operation must still fail or complete independently of secondary diagnostic I/O.
        }
    }

    @Override
    public void close() throws IOException {
        open();
        synchronized (this) {
            writer.close();
        }
    }
}
