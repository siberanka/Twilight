/*
 * Copyright (c) 2026 siberanka.
 * Licensed under the Twilight License (PolyForm Noncommercial 1.0.0 with additional terms); see LICENSE.
 */
package com.siberanka.twilight.proxy;

import com.siberanka.twilight.protocol.PackChannel;

import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Receives the packs Twilight on the backends announces. Only signed messages count; a transfer
 * must match the nonce of this proxy's own request, arrive in order and match the announced size
 * and SHA-256, otherwise it is dropped and its partial file deleted. At most a few transfers run
 * at once and an idle one is abandoned, so a broken or hostile backend cannot fill memory or disk.
 */
final class AutoTransfers {
    private static final int MAX_ACTIVE = 4;
    private static final long IDLE_MILLIS = 30_000;
    /** Transfers at least this large are logged when they start. */
    private static final long LARGE_BYTES = 8L * 1_048_576;

    private final Platform platform;
    private final PackStore store;
    private final SecureRandom random = new SecureRandom();
    private final Map<String, Active> active = new HashMap<>();
    private final Map<String, PackChannel.Key> learned = new java.util.concurrent.ConcurrentHashMap<>();
    private volatile List<PackChannel.Key> keys = List.of();

    AutoTransfers(Platform platform, PackStore store) {
        this.platform = platform;
        this.store = store;
    }

    void keys(List<PackChannel.Key> keys) {
        this.keys = List.copyOf(keys);
        learned.values().removeIf(key -> !this.keys.contains(key));
    }

    List<PackChannel.Key> keys() {
        return keys;
    }

    boolean enabled() {
        return !keys.isEmpty();
    }

    void learn(String server, PackChannel.Key key) {
        if (key != null && keys.contains(key)) learned.put(server.toLowerCase(Locale.ROOT), key);
    }

    PackChannel.Key keyFor(String server) {
        List<PackChannel.Key> current = keys;
        PackChannel.Key key = learned.get(server.toLowerCase(Locale.ROOT));
        return key != null && current.contains(key) ? key : current.isEmpty() ? null : current.getFirst();
    }

    /**
     * A message from backend {@code server}; returns the request to send back to that server, or null.
     * Never throws for malformed input.
     */
    byte[] onMessage(String server, byte[] message, long maxBytes) {
        List<PackChannel.Key> current = keys;
        if (current.isEmpty() || !store.auto(server)) return null;
        Object decoded = PackChannel.read(message, current, System.currentTimeMillis());
        PackChannel.Key signer = decoded == null ? null : PackChannel.signer(message, current);
        learn(server, signer);
        if (decoded instanceof PackChannel.Announce announce) return onAnnounce(server.toLowerCase(Locale.ROOT), announce, maxBytes, signer);
        if (decoded instanceof PackChannel.Chunk chunk) onChunk(server.toLowerCase(Locale.ROOT), chunk);
        return null;
    }

    /**
     * The signed features of this proxy's runtime, answering a valid announcement from a backend (whatever its
     * pack source here); null for anything else.
     */
    byte[] capabilities(String server, byte[] message, int flags) {
        List<PackChannel.Key> current = keys;
        if (current.isEmpty()) return null;
        if (!(PackChannel.read(message, current, System.currentTimeMillis()) instanceof PackChannel.Announce)) return null;
        PackChannel.Key signer = PackChannel.signer(message, current);
        learn(server, signer);
        return PackChannel.capabilities(signer, System.currentTimeMillis(), flags);
    }

    /** The signed features of this proxy's runtime, unprompted (a backend without a pack has nothing to announce). */
    List<byte[]> capabilities(String server, int flags) {
        List<PackChannel.Key> current = keys;
        PackChannel.Key key = learned.get(server.toLowerCase(Locale.ROOT));
        List<PackChannel.Key> selected = key != null && current.contains(key) ? List.of(key) : current;
        return selected.stream().map(item -> PackChannel.capabilities(item, System.currentTimeMillis(), flags)).toList();
    }

    private synchronized byte[] onAnnounce(String server, PackChannel.Announce announce, long maxBytes,
                                           PackChannel.Key signer) {
        Active running = active.get(server);
        var have = store.pack(server);
        if (have.isPresent() && MessageDigest.isEqual(have.get().sha256(), announce.sha256())) {
            if (running != null && !MessageDigest.isEqual(running.sha256, announce.sha256())) supersede(server, running);
            return null;
        }
        if (running != null && MessageDigest.isEqual(running.sha256, announce.sha256())) return null;
        if (running != null) supersede(server, running);
        if (announce.size() > maxBytes) {
            platform.warn("The Bedrock pack of " + server + " (" + announce.size() / 1048576 + " MiB) exceeds max-pack-size-mb.", null);
            return null;
        }
        if (active.size() >= MAX_ACTIVE) return null;
        try {
            byte[] nonce = new byte[16];
            random.nextBytes(nonce);
            int total = (int) ((announce.size() + PackChannel.CHUNK_BYTES - 1) / PackChannel.CHUNK_BYTES);
            Path file = store.temporaryFile(server);
            active.put(server, new Active(nonce, announce.sha256(), announce.size(), total, file,
                    FileChannel.open(file, StandardOpenOption.WRITE, StandardOpenOption.TRUNCATE_EXISTING)));
            if (announce.size() >= LARGE_BYTES) {
                platform.info("Receiving the Bedrock pack of " + server + " from Twilight (" + announce.size() / 1_048_576 + " MiB).");
            }
            return PackChannel.request(signer, System.currentTimeMillis(), nonce, announce.sha256());
        } catch (IOException failure) {
            platform.warn("Could not prepare the Bedrock pack transfer of " + server, failure);
            return null;
        }
    }

    private synchronized void onChunk(String server, PackChannel.Chunk chunk) {
        Active transfer = active.get(server);
        if (transfer == null || transfer.finishing || !MessageDigest.isEqual(transfer.nonce, chunk.nonce())) return;
        if (chunk.index() != transfer.next || chunk.total() != transfer.total) {
            drop(server, transfer);
            return;
        }
        long expected = Math.min(PackChannel.CHUNK_BYTES, transfer.size - (long) transfer.next * PackChannel.CHUNK_BYTES);
        if (chunk.data().length != expected) {
            drop(server, transfer);
            return;
        }
        try {
            ByteBuffer data = ByteBuffer.wrap(chunk.data());
            while (data.hasRemaining()) transfer.channel.write(data);
            transfer.digest.update(chunk.data());
            transfer.next++;
            transfer.touched = System.currentTimeMillis();
            if (transfer.next < transfer.total) return;
            transfer.channel.close();
            if (!MessageDigest.isEqual(transfer.digest.digest(), transfer.sha256)) throw new IOException("checksum mismatch");
            transfer.finishing = true;
            long seconds = (System.currentTimeMillis() - transfer.started + 500) / 1000;
            platform.async(() -> finish(server, transfer, seconds));
        } catch (IOException | java.util.concurrent.RejectedExecutionException failure) {
            platform.warn("The Bedrock pack transfer of " + server + " failed: " + failure.getMessage(), null);
            drop(server, transfer);
        }
    }

    private void finish(String server, Active transfer, long seconds) {
        try {
            synchronized (this) {
                if (active.get(server) != transfer) return;
            }
            if (store.auto(server)) store.acceptAuto(server, transfer.file, seconds);
        } catch (IOException failure) {
            platform.warn("Refused the Bedrock pack of " + server + ": " + failure.getMessage(), null);
        } finally {
            synchronized (this) {
                drop(server, transfer);
            }
        }
    }

    /** Abandons transfers that stopped (player left, backend restarted). */
    synchronized void sweep() {
        for (Iterator<Map.Entry<String, Active>> iterator = active.entrySet().iterator(); iterator.hasNext();) {
            Map.Entry<String, Active> entry = iterator.next();
            if (entry.getValue().idle()) {
                Active transfer = entry.getValue();
                iterator.remove();
                close(transfer);
                platform.warn("The Bedrock pack transfer of " + entry.getKey() + " stopped after "
                        + (long) transfer.next * PackChannel.CHUNK_BYTES / 1_048_576 + " of " + transfer.size / 1_048_576
                        + " MiB (no data for " + IDLE_MILLIS / 1000 + " s: the player left or the backend restarted); it starts"
                        + " again when Twilight there next announces the pack.", null);
            }
        }
    }

    synchronized void close() {
        active.values().forEach(this::close);
        active.clear();
    }

    synchronized int activeCount() {
        return active.size();
    }

    /**
     * A newer announcement replaces {@code transfer}. A transfer that is already being accepted keeps its file:
     * its {@link #finish} deletes what is left, and the store accepts packs one at a time.
     */
    private void supersede(String server, Active transfer) {
        if (transfer.finishing) active.remove(server, transfer);
        else drop(server, transfer);
    }

    private void drop(String server, Active transfer) {
        active.remove(server, transfer);
        close(transfer);
    }

    private void close(Active transfer) {
        try { transfer.channel.close(); } catch (IOException ignored) { }
        delete(transfer.file);
    }

    private static void delete(Path file) {
        try { Files.deleteIfExists(file); } catch (IOException ignored) { }
    }

    private static final class Active {
        final byte[] nonce;
        final byte[] sha256;
        final long size;
        final int total;
        final Path file;
        final FileChannel channel;
        final MessageDigest digest;
        int next;
        boolean finishing;
        final long started = System.currentTimeMillis();
        long touched = started;

        Active(byte[] nonce, byte[] sha256, long size, int total, Path file, FileChannel channel) {
            this.nonce = nonce;
            this.sha256 = sha256;
            this.size = size;
            this.total = total;
            this.file = file;
            this.channel = channel;
            try {
                this.digest = MessageDigest.getInstance("SHA-256");
            } catch (NoSuchAlgorithmException impossible) {
                throw new IllegalStateException(impossible);
            }
        }

        boolean idle() {
            return !finishing && System.currentTimeMillis() - touched > IDLE_MILLIS;
        }
    }
}
