/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.model;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.LongSupplier;

/**
 * Entity render mode when Geyser runs on the proxy: the same state {@link EntityModelBridge} would apply to a local Geyser is
 * sent to twilight-proxy over the signed channel ({@code MODEL_STATE}), which applies it to its Geyser sessions.
 *
 * <p>Only for Bedrock viewers: the proxy says which players it can show entity models to ({@code VIEWERS}) and which model ids
 * its Geyser has definitions for ({@code MODEL_READY}); nothing is sent while there is no such viewer, and a model the proxy has
 * no definition for is not marked at all (it stays in display mode, the proxy draws its bone displays as before). Frames are
 * coalesced per entity and diffed against what was sent, flushed with a bounded number of operations, messages and bytes per
 * second, so a burst of models never floods the player's connection; whatever is dropped is repaired by the next frame or the
 * periodic full resend. The state is replayed in full whenever the sink becomes active again (a viewer arrives after none).
 */
public final class ProxyModelSink implements ModelSink {
    /** Sends one {@code MODEL_STATE} body signed through a player's connection; false when nobody can carry it. */
    public interface Transport {
        boolean send(byte[] body);
    }

    /** How long the proxy's statements stay valid: it repeats them every 30 s (viewers) and 60 s (ready ids). */
    static final long VIEWERS_TTL_MILLIS = 90_000, READY_TTL_MILLIS = 180_000;
    /** Per flush (one every other tick) and per second. */
    static final int MAX_OPS_PER_MESSAGE = 96, MAX_MESSAGES_PER_FLUSH = 6, MAX_BYTES_PER_SECOND = 192 * 1024, MAX_MARKS = 8192;
    private static final int BODY_LIMIT = 24_000;
    /**
     * Marks and bones are sent again this often. The proxy keeps no state across its own restart and a backend cannot tell
     * that it restarted (viewers and ready ids simply continue), so without it a restarted proxy would receive only frame
     * diffs for models it never heard of and show every one in display mode until the backend restarted too.
     */
    static final long REFRESH_MILLIS = 30_000;

    private static final class Entry {
        final String modelId, provider, key;
        int javaId;
        ModelFrame frame, sent;
        Set<Integer> bones = Set.of(), sentBones;
        boolean markSent, full, reveal;

        Entry(String modelId, String provider, String key, int javaId, ModelFrame frame) {
            this.modelId = modelId;
            this.provider = provider;
            this.key = key;
            this.javaId = javaId;
            this.frame = frame;
        }
    }

    private final EntityModelCatalog catalog;
    private final Transport transport;
    private final LongSupplier clock;
    private final Map<UUID, Entry> entries = new LinkedHashMap<>();
    /** Tombstones to send: uuid to the java id (unmark) or -1 (forget). */
    private final Map<UUID, Integer> removals = new LinkedHashMap<>();
    private volatile Set<UUID> viewers = Set.of();
    private volatile long viewersTime;
    private volatile Set<String> ready = Set.of();
    private volatile long readyTime;
    private boolean active;
    private long nextRefresh;
    private long windowStart, windowBytes;
    private final AtomicLong ops = new AtomicLong(), messages = new AtomicLong(), bytes = new AtomicLong(), deferred = new AtomicLong(), resyncs = new AtomicLong();

    public ProxyModelSink(EntityModelCatalog catalog, Transport transport, LongSupplier clock) {
        this.catalog = catalog;
        this.transport = transport;
        this.clock = clock;
    }

    // ---- what the proxy said (any thread) ----

    public void viewers(List<UUID> players) {
        viewers = Set.copyOf(players);
        viewersTime = clock.getAsLong();
    }

    public void ready(boolean reset, List<String> ids) {
        Set<String> next = reset ? new HashSet<>() : new HashSet<>(ready);
        if (next.size() + ids.size() <= 16_384) next.addAll(ids);
        ready = Set.copyOf(next);
        readyTime = clock.getAsLong();
    }

    /** The Bedrock players the proxy can show models to right now (empty when its statement is stale). */
    public Set<UUID> viewers() {
        return clock.getAsLong() - viewersTime <= VIEWERS_TTL_MILLIS ? viewers : Set.of();
    }

    public boolean proxyKnown() {
        return viewersTime > 0 || readyTime > 0;
    }

    // ---- ModelSink (server thread) ----

    @Override public EntityModelCatalog catalog() { return catalog; }

    @Override public boolean has(String modelId) {
        return clock.getAsLong() - readyTime <= READY_TTL_MILLIS && ready.contains(modelId);
    }

    @Override public void mark(UUID uuid, String modelId, String provider, String key, ModelFrame frame) {
        Entry old = entries.get(uuid);
        if (old != null && old.modelId.equals(modelId)) {
            old.frame = frame;
            return;
        }
        if (old == null && entries.size() >= MAX_MARKS) return;
        if (old != null) retire(uuid, old);
        entries.put(uuid, new Entry(modelId, provider, key, -1, frame));
    }

    private void retire(UUID uuid, Entry old) {
        entries.remove(uuid);
        if (old.markSent) removals.put(uuid, old.javaId);
    }

    @Override public void unmark(UUID uuid, int javaId) {
        Entry old = entries.get(uuid);
        if (old != null) retire(uuid, old);
    }

    @Override public void forget(UUID uuid) {
        Entry old = entries.remove(uuid);
        if (old != null && old.markSent) removals.put(uuid, -1);
    }

    @Override public void bones(UUID uuid, Set<Integer> ids) {
        Entry entry = entries.get(uuid);
        if (entry != null) entry.bones = ids.size() > ModelWire.MAX_BONES ? Set.of() : Set.copyOf(ids);
    }

    @Override public void update(int javaId, UUID uuid, ModelFrame frame, boolean full) {
        Entry entry = entries.get(uuid);
        if (entry == null) return;
        entry.javaId = javaId;
        entry.frame = frame;
        entry.full |= full;
    }

    @Override public void reveal(UUID uuid) {
        Entry entry = entries.get(uuid);
        if (entry != null) entry.reveal = true;
    }

    // ---- flush (server thread, every other tick) ----

    /** Sends what changed, within the budget. */
    @Override public void flush() {
        long now = clock.getAsLong();
        boolean wanted = !viewers().isEmpty();
        if (!wanted) {
            if (active) {
                active = false; // the proxy clears the backend's state by itself once nobody watches
            }
            removals.clear();
            return;
        }
        if (!active) {
            active = true;
            resyncs.incrementAndGet();
            for (Entry e : entries.values()) {
                e.markSent = false;
                e.sent = null;
                e.sentBones = null;
            }
            removals.clear();
            nextRefresh = now + REFRESH_MILLIS;
        } else if (now >= nextRefresh) {
            nextRefresh = now + REFRESH_MILLIS;
            for (Entry e : entries.values()) {
                e.markSent = false;
                e.sent = null;
                e.sentBones = null;
            }
        }
        if (now - windowStart >= 1000) {
            windowStart = now;
            windowBytes = 0;
        }
        List<ModelWire.Op> batch = new ArrayList<>();
        int sentMessages = 0;
        for (var it = removals.entrySet().iterator(); it.hasNext();) {
            var removal = it.next();
            batch.add(removal.getValue() >= 0 ? new ModelWire.Unmark(removal.getKey(), removal.getValue()) : new ModelWire.Forget(removal.getKey()));
            it.remove();
            if (batch.size() >= MAX_OPS_PER_MESSAGE) {
                sentMessages += send(batch);
                batch = new ArrayList<>();
            }
        }
        for (Map.Entry<UUID, Entry> e : entries.entrySet()) {
            Entry entry = e.getValue();
            if (entry.javaId < 0 || !has(entry.modelId)) continue;
            if (sentMessages >= MAX_MESSAGES_PER_FLUSH || windowBytes >= MAX_BYTES_PER_SECOND) {
                if (!batch.isEmpty() && sentMessages < MAX_MESSAGES_PER_FLUSH) {
                    sentMessages += send(batch);
                    batch = new ArrayList<>();
                }
                deferred.incrementAndGet();
                continue;
            }
            UUID uuid = e.getKey();
            if (!entry.markSent) {
                batch.add(new ModelWire.Mark(uuid, entry.javaId, entry.modelId, entry.provider, entry.key, entry.frame));
                entry.markSent = true;
                entry.sent = entry.frame;
                entry.full = false;
            } else {
                boolean full = entry.full;
                boolean body = !entry.frame.sameBody(entry.sent);
                Map<String, Number> changed = entry.frame.changes(full ? null : entry.sent);
                if (!changed.isEmpty() || body || full) {
                    batch.add(new ModelWire.Frame(uuid, entry.javaId, full, body, entry.frame.scale(), entry.frame.width(),
                            entry.frame.height(), changed));
                    entry.sent = entry.frame;
                    entry.full = false;
                }
            }
            if (!entry.bones.equals(entry.sentBones)) {
                batch.add(new ModelWire.Bones(uuid, entry.bones));
                entry.sentBones = entry.bones;
            }
            if (entry.reveal) {
                batch.add(new ModelWire.Reveal(uuid));
                entry.reveal = false;
            }
            if (batch.size() >= MAX_OPS_PER_MESSAGE) {
                sentMessages += send(batch);
                batch = new ArrayList<>();
            }
        }
        if (!batch.isEmpty()) send(batch);
    }

    /** Encodes and sends a batch, splitting it when it does not fit one message; returns the messages sent. */
    private int send(List<ModelWire.Op> batch) {
        if (batch.isEmpty()) return 0;
        try {
            byte[] body = ModelWire.encode(batch, BODY_LIMIT);
            if (!transport.send(body)) return 0;
            ops.addAndGet(batch.size());
            messages.incrementAndGet();
            bytes.addAndGet(body.length);
            windowBytes += body.length;
            return 1;
        } catch (IllegalArgumentException tooBig) {
            if (batch.size() == 1) return 0; // a single operation that breaks a bound is dropped
            int half = batch.size() / 2;
            return send(new ArrayList<>(batch.subList(0, half))) + send(new ArrayList<>(batch.subList(half, batch.size())));
        }
    }

    // ---- diagnostics ----

    @Override public int liveEntities() { return 0; }

    @Override public int spawns() { return 0; }

    @Override public String spawnStats() { return "shown by the proxy's Geyser"; }

    @Override public int hiddenDisplays() { return 0; }

    /** Lines for {@code /twilight diagnose}. */
    public List<String> report() {
        List<String> lines = new ArrayList<>();
        long now = clock.getAsLong();
        lines.add("Entity models over twilight-proxy: " + (active ? "sending" : "idle (no Bedrock viewer the proxy can show models to)")
                + "; " + viewers().size() + " viewer(s), " + (now - readyTime <= READY_TTL_MILLIS ? ready.size() : 0) + " model id(s) the proxy can show, "
                + entries.size() + " marked");
        lines.add("  sent " + ops.get() + " operation(s) in " + messages.get() + " message(s), " + bytes.get() / 1024 + " KiB; "
                + deferred.get() + " deferred by the rate limit, " + resyncs.get() + " full resync(s)");
        if (!proxyKnown()) lines.add("  the proxy has not said anything yet: no twilight-proxy with entity-models in front of this server, or no Bedrock player has joined");
        return lines;
    }

    /** Marks per model id (diagnostics). */
    public Map<String, Integer> marks() {
        Map<String, Integer> counts = new TreeMap<>();
        for (Entry e : entries.values()) counts.merge(e.modelId, 1, Integer::sum);
        return counts;
    }
}
