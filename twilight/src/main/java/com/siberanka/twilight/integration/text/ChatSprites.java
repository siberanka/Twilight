/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.text;

import com.siberanka.twilight.text.SpriteFonts;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.HashSet;
import java.util.Set;
import java.util.TreeSet;
import java.util.concurrent.CompletableFuture;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Remembers the atlas sprites observed in chat for later pack builds. */
public final class ChatSprites implements AutoCloseable {
    static final int MAX_KEYS = 1024;
    private final Logger logger;
    private final Path file;
    private final Set<String> keys = new HashSet<>();
    private boolean saving;
    private boolean full;
    private volatile Consumer<String> listener;
    private volatile boolean closed;

    ChatSprites(Logger logger, Path file) {
        this.logger = logger;
        this.file = file;
    }

    /** Loads previously observed sprites and starts observing the sprites chat layout meets. */
    public static ChatSprites start(Logger logger, Path file) {
        ChatSprites sprites = new ChatSprites(logger, file);
        sprites.load();
        AdventureTextLayout.observeSprites(sprites::record);
        return sprites;
    }

    static boolean valid(String key) {
        if (key == null) return false;
        int separator = key.indexOf('|');
        return separator >= 0 && separator == key.lastIndexOf('|')
                && key.equals(SpriteFonts.key(key.substring(0, separator), key.substring(separator + 1)));
    }

    /** Records a new sprite and notifies the listener without performing file I/O. */
    public void record(String key) {
        try {
            if (!valid(key)) return;
            synchronized (keys) {
                if (keys.contains(key)) return;
                if (keys.size() >= MAX_KEYS) {
                    if (!full) {
                        full = true;
                        logger.warning("More than 1024 distinct chat sprites; further ones are not added to the pack.");
                    }
                    return;
                }
                keys.add(key);
                if (!saving) {
                    saving = true;
                    try {
                        CompletableFuture.runAsync(this::save);
                    } catch (RuntimeException failure) {
                        saving = false;
                        throw failure;
                    }
                }
            }
            Consumer<String> current = listener;
            if (!closed && current != null) current.accept(key);
        } catch (RuntimeException failure) {
            try {
                logger.log(Level.WARNING, "Could not record a chat sprite.", failure);
            } catch (RuntimeException ignored) {
                // A logging failure must not interrupt chat processing.
            }
        }
    }

    /** Sets the callback for newly observed sprites. */
    public void onNew(Consumer<String> listener) {
        if (!closed) this.listener = listener;
    }

    /** Returns an immutable snapshot of the observed sprites. */
    public Set<String> keys() {
        synchronized (keys) {
            return Set.copyOf(keys);
        }
    }

    private void load() {
        if (!Files.isRegularFile(file)) return;
        try {
            for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                if (valid(line) && keys.size() < MAX_KEYS) keys.add(line);
            }
        } catch (IOException | RuntimeException failure) {
            logger.warning("Could not read " + file.getFileName() + "; chat sprites are learned again.");
        }
    }

    private void save() {
        boolean complete = false;
        try {
            Thread.sleep(2_000);
            Files.createDirectories(file.toAbsolutePath().getParent());
            Path temporary = file.resolveSibling(file.getFileName() + ".tmp");
            while (true) {
                Set<String> written;
                synchronized (keys) {
                    written = new TreeSet<>(keys);
                }
                Files.write(temporary, written, StandardCharsets.UTF_8);
                try {
                    Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException unsupported) {
                    Files.move(temporary, file, StandardCopyOption.REPLACE_EXISTING);
                }
                synchronized (keys) {
                    if (written.size() == keys.size()) {
                        saving = false;
                        complete = true;
                        return;
                    }
                }
            }
        } catch (IOException | RuntimeException failure) {
            logger.log(Level.WARNING, "Could not save " + file.getFileName(), failure);
        } catch (InterruptedException stopping) {
            Thread.currentThread().interrupt();
        } finally {
            if (!complete) {
                synchronized (keys) {
                    saving = false;
                }
            }
        }
    }

    /** Stops observing and notifying without waiting for an outstanding save. */
    @Override public void close() {
        closed = true;
        listener = null;
        AdventureTextLayout.observeSprites(null);
    }
}
