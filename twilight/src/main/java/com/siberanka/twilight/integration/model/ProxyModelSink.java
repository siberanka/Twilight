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
        boolean markSent, everSent, full, reveal;
        final Map<UUID, Set<Integer>> trackedViewers = new java.util.HashMap<>();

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
    private static final AtomicLong LAST_EPOCH = new AtomicLong();
    private final long epoch;
    private long revision;
    private final Map<UUID, Entry> entries = new LinkedHashMap<>();
    /** Tombstones to send: uuid to the java id (unmark) or -1 (forget). */
    private final Map<UUID, Integer> removals = new LinkedHashMap<>();
    private volatile Set<UUID> viewers = Set.of();
    private volatile long viewersTime;
    private volatile Set<String> ready = Set.of();
    private volatile long readyTime;
    private boolean active;
    private long nextRefresh, nextHeartbeat;
    private long windowStart, windowBytes;
    private final AtomicLong ops = new AtomicLong(), messages = new AtomicLong(), bytes = new AtomicLong(), deferred = new AtomicLong(), resyncs = new AtomicLong();

    public ProxyModelSink(EntityModelCatalog catalog, Transport transport, LongSupplier clock) {
        this.catalog = catalog;
        this.transport = transport;
        this.clock = clock;
        this.epoch = LAST_EPOCH.updateAndGet(previous -> Math.max(clock.getAsLong(), previous + 1));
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
        if (old.everSent) removals.put(uuid, old.javaId);
    }

    @Override public void unmark(UUID uuid, int javaId) {
        Entry old = entries.get(uuid);
        if (old != null) retire(uuid, old);
    }

    @Override public void forget(UUID uuid) {
        Entry old = entries.remove(uuid);
        if (old != null && old.everSent) removals.put(uuid, -1);
    }

    @Override public void bones(UUID uuid, Set<Integer> ids) {
        Entry entry = entries.get(uuid);
        if (entry != null) entry.bones = ids.size() > ModelWire.MAX_BONES ? Set.of() : Set.copyOf(ids);
    }

    @Override public void update(int javaId, UUID uuid, ModelFrame frame, boolean full) {
        Entry entry = entries.get(uuid);
        if (entry == null) return;
        if (entry.javaId != javaId) {
            entry.markSent = false;
            entry.trackedViewers.clear();
        }
        entry.javaId = javaId;
        entry.frame = frame;
        entry.full |= full;
    }

    @Override public void reveal(UUID uuid) {
        Entry entry = entries.get(uuid);
        if (entry != null) entry.reveal = true;
    }

    /** Sends the full mark and bone links on the connection about to track them. */
    public boolean beforeTrack(UUID viewer, UUID carrier, int displayId,
                               java.util.function.BiPredicate<UUID, byte[]> send) {
        if (!viewers().contains(viewer)) return false;
        UUID uuid = carrier;
        Entry entry = entries.get(uuid);
        if (entry == null && displayId >= 0) {
            for (var model : entries.entrySet()) {
                if (!model.getValue().bones.contains(displayId)) continue;
                uuid = model.getKey();
                entry = model.getValue();
                break;
            }
        }
        if (entry == null || entry.javaId < 0 || removals.containsKey(uuid) || !has(entry.modelId)) return false;
        if (entry.bones.equals(entry.trackedViewers.get(viewer))) return true;
        long now = clock.getAsLong();
        if (now - windowStart >= 1000) {
            windowStart = now;
            windowBytes = 0;
        }
        byte[] body;
        try {
            body = ModelWire.encodeState(epoch, ++revision, List.of(new ModelWire.Mark(uuid, entry.javaId, entry.modelId, entry.provider,
                    entry.key, entry.frame), new ModelWire.Bones(uuid, entry.bones)), BODY_LIMIT);
        } catch (IllegalArgumentException oversized) {
            return false;
        }
        if (body.length + windowBytes > MAX_BYTES_PER_SECOND) {
            deferred.incrementAndGet();
            return false;
        }
        if (!send.test(viewer, body)) return false;
        entry.trackedViewers.keySet().retainAll(viewers());
        entry.trackedViewers.put(viewer, entry.bones);
        entry.markSent = true;
        entry.everSent = true;
        entry.sent = entry.frame;
        entry.sentBones = entry.bones;
        windowBytes += body.length;
        bytes.addAndGet(body.length);
        messages.incrementAndGet();
        nextHeartbeat = now + 5_000;
        ops.addAndGet(2);
        return true;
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
            return;
        }
        if (!active) {
            active = true;
            resyncs.incrementAndGet();
            for (Entry e : entries.values()) {
                e.markSent = false;
                e.sent = null;
                e.sentBones = null;
                e.trackedViewers.clear();
            }
            nextRefresh = now + REFRESH_MILLIS;
        } else if (now >= nextRefresh) {
            nextRefresh = now + REFRESH_MILLIS;
            for (Entry e : entries.values()) {
                e.markSent = false;
                e.sent = null;
                e.sentBones = null;
                e.trackedViewers.clear();
            }
        }
        if (now - windowStart >= 1000) {
            windowStart = now;
            windowBytes = 0;
        }
        List<ModelWire.Op> batch = new ArrayList<>();
        int sentMessages = 0;
        // A dropped removal can leave a viewer without its fallback bones. Keep it until the transport accepts it.
        for (var removal : removals.entrySet()) {
            int javaId = removal.getValue();
            UUID uuid = removal.getKey();
            batch.add(javaId >= 0 ? new ModelWire.Unmark(uuid, javaId) : new ModelWire.Forget(uuid));
            if (batch.size() == MAX_OPS_PER_MESSAGE) break;
        }
        if (!batch.isEmpty()) {
            sentMessages += send(batch, MAX_MESSAGES_PER_FLUSH);
            if (sentMessages == 0) return;
            batch = new ArrayList<>();
        }
        for (Map.Entry<UUID, Entry> e : entries.entrySet()) {
            Entry entry = e.getValue();
            if (entry.javaId < 0 || !has(entry.modelId) || removals.containsKey(e.getKey())) continue;
            if (sentMessages >= MAX_MESSAGES_PER_FLUSH || windowBytes >= MAX_BYTES_PER_SECOND) {
                if (!batch.isEmpty() && sentMessages < MAX_MESSAGES_PER_FLUSH) {
                    sentMessages += send(batch, MAX_MESSAGES_PER_FLUSH - sentMessages);
                    batch = new ArrayList<>();
                }
                deferred.incrementAndGet();
                continue;
            }
            if (batch.size() > MAX_OPS_PER_MESSAGE - 3) {
                sentMessages += send(batch, MAX_MESSAGES_PER_FLUSH - sentMessages);
                batch = new ArrayList<>();
                if (sentMessages >= MAX_MESSAGES_PER_FLUSH) break;
            }
            UUID uuid = e.getKey();
            if (!entry.markSent) {
                batch.add(new ModelWire.Mark(uuid, entry.javaId, entry.modelId, entry.provider, entry.key, entry.frame));
            } else {
                boolean full = entry.full;
                boolean body = !entry.frame.sameBody(entry.sent);
                Map<String, Number> changed = entry.frame.changes(full ? null : entry.sent);
                if (!changed.isEmpty() || body || full) {
                    batch.add(new ModelWire.Frame(uuid, entry.javaId, full, body, entry.frame.scale(), entry.frame.width(),
                            entry.frame.height(), changed));
                }
            }
            if (!entry.markSent || !entry.bones.equals(entry.sentBones)) {
                batch.add(new ModelWire.Bones(uuid, entry.bones));
            }
            if (entry.reveal) {
                batch.add(new ModelWire.Reveal(uuid));
            }
        }
        if (!batch.isEmpty()) sentMessages += send(batch, MAX_MESSAGES_PER_FLUSH - sentMessages);
        if (sentMessages == 0 && nextHeartbeat != 0 && now >= nextHeartbeat) send(List.of(new ModelWire.Heartbeat()), MAX_MESSAGES_PER_FLUSH);
    }

    /** Encodes and sends a batch, splitting it when it does not fit one message; returns the messages sent. */
    private int send(List<ModelWire.Op> batch, int messagesLeft) {
        if (batch.isEmpty() || messagesLeft <= 0) return 0;
        if (batch.size() > MAX_OPS_PER_MESSAGE) {
            int sent = send(batch.subList(0, MAX_OPS_PER_MESSAGE), messagesLeft);
            return sent + send(batch.subList(MAX_OPS_PER_MESSAGE, batch.size()), messagesLeft - sent);
        }
        try {
            byte[] body = ModelWire.encodeState(epoch, ++revision, batch, BODY_LIMIT);
            if (body.length + windowBytes > MAX_BYTES_PER_SECOND) return 0;
            if (!transport.send(body)) return 0;
            for (var op : batch) {
                switch (op) {
                    case ModelWire.Mark mark -> {
                        Entry entry = entries.get(mark.uuid());
                        if (entry != null) {
                            entry.everSent = true;
                            entry.markSent = true;
                            entry.sent = mark.frame();
                            entry.full = false;
                        }
                    }
                    case ModelWire.Frame frame -> {
                        Entry entry = entries.get(frame.uuid());
                        if (entry != null) {
                            entry.sent = entry.frame;
                            entry.full = false;
                        }
                    }
                    case ModelWire.Bones bones -> {
                        Entry entry = entries.get(bones.uuid());
                        if (entry != null) entry.sentBones = bones.ids();
                    }
                    case ModelWire.Reveal reveal -> {
                        Entry entry = entries.get(reveal.uuid());
                        if (entry != null) entry.reveal = false;
                    }
                    case ModelWire.Unmark unmark -> removals.remove(unmark.uuid(), unmark.javaId());
                    case ModelWire.Forget forget -> removals.remove(forget.uuid(), -1);
                    default -> { }
                }
            }
            ops.addAndGet(batch.size());
            messages.incrementAndGet();
            nextHeartbeat = clock.getAsLong() + 5_000;
            bytes.addAndGet(body.length);
            windowBytes += body.length;
            return 1;
        } catch (IllegalArgumentException tooBig) {
            if (batch.size() == 1) return 0; // a single operation that breaks a bound is dropped
            int half = batch.size() / 2;
            UUID carrier = batch.get(half).uuid();
            // Keep a carrier's mark and links in the same ordered message.
            while (half > 0 && java.util.Objects.equals(batch.get(half - 1).uuid(), carrier)) half--;
            if (half == 0) {
                half = 1;
                while (half < batch.size() && java.util.Objects.equals(batch.get(half).uuid(), carrier)) half++;
                if (half == batch.size()) return 0;
            }
            int sent = send(batch.subList(0, half), messagesLeft);
            return sent + send(batch.subList(half, batch.size()), messagesLeft - sent);
        }
    }

    public void close() {
        windowBytes = 0;
        send(List.of(new ModelWire.Reset()), 1);
        entries.clear();
        removals.clear();
    }

    // ---- diagnostics ----

    @Override public int liveEntities() { return 0; }

    @Override public int spawns() { return 0; }

    @Override public String spawnStats() { return "shown by the proxy's Geyser"; }

    @Override public int removedDisplays() { return 0; }

    /** Lines for {@code /twilight diagnose}. */
    public List<String> report() {
        List<String> lines = new ArrayList<>();
        long now = clock.getAsLong();
        int readyCount = now - readyTime <= READY_TTL_MILLIS ? ready.size() : 0;
        String state = !proxyKnown() ? "waiting for proxy model capabilities"
                : viewers().isEmpty() ? "idle (no eligible Bedrock viewers)"
                : readyCount == 0 ? "display mode (no current proxy model definitions)"
                : "ready to send model state";
        lines.add("Entity models over twilight-proxy: " + state
                + "; " + viewers().size() + " viewer(s), " + readyCount + " model id(s) the proxy can show, "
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
