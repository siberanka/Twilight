/*
 * Copyright (c) 2026 siberanka.
 * Licensed under the Twilight License (PolyForm Noncommercial 1.0.0 with additional terms); see LICENSE.
 */
package com.siberanka.twilight.proxy;

import com.siberanka.twilight.integration.model.EntityModelCatalog;
import com.siberanka.twilight.integration.model.ModelFrame;
import com.siberanka.twilight.integration.model.ModelWire;
import com.siberanka.twilight.protocol.PackChannel;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.LongSupplier;

/**
 * The proxy's copy of what each backend says about its model entities, applied to the entity bridge. A backend sends only the
 * values that changed; the full frame is rebuilt here, so the bridge diffs exactly as it does for a Geyser on the backend.
 * Everything a backend sends is untrusted: models the proxy cannot show are refused with a reason (they stay in display mode,
 * which the proxy's display bridge already draws), and the number of marks and operations is bounded.
 */
final class ModelMirror {
    /** What the entity bridge does; scoped by backend name. */
    interface Target {
        void mark(String scope, UUID uuid, String modelId, String provider, String key, ModelFrame frame);
        default void mark(String scope, UUID uuid, String modelId, String provider, String key, ModelFrame frame,
                          ModelWire.Target base) {
            mark(scope, uuid, modelId, provider, key, frame);
        }

        default void mark(String scope, UUID uuid, String modelId, String provider, String key, ModelFrame frame,
                          ModelWire.Target base, List<ModelWire.Target> pivots) {
            mark(scope, uuid, modelId, provider, key, frame, base);
        }

        void update(String scope, int javaId, UUID uuid, ModelFrame frame, boolean full);

        void unmark(String scope, UUID uuid, int javaId);

        void forget(String scope, UUID uuid);

        void bones(String scope, UUID uuid, Set<Integer> ids);

        void reveal(String scope, UUID uuid);

        int clear(String scope);
    }

    /** One refused model, for the log (once per reason) and the counters. */
    record Refusal(String server, String reason, String modelId) {}

    private static final class Mark {
        final String modelId;
        final int javaId;
        Map<String, Number> values;
        float scale, width, height;
        long renewed;
        int boneCount;

        Mark(String modelId, int javaId, ModelFrame frame) {
            this.modelId = modelId;
            this.javaId = javaId;
            this.values = new HashMap<>(frame.values());
            this.scale = frame.scale();
            this.width = frame.width();
            this.height = frame.height();
        }

        ModelFrame frame() {
            return new ModelFrame(values, scale, width, height);
        }
    }

    static final int MAX_MARKS_PER_SERVER = 8192, MAX_SERVERS = 256, OPS_PER_SECOND = 6000;
    static final int MAX_BONE_LINKS_PER_SERVER = 65_536;
    static final int BYTES_PER_SECOND = 512 * 1024;

    private static final long LEASE_MILLIS = 65_000, PUBLISHER_LEASE_MILLIS = 15_000;
    private static final int REVISION_WINDOW = 65_536;
    private static final class Publisher {
        long epoch, latest, floor, lastState, lastSeen;
        final java.util.NavigableSet<Long> received = new java.util.TreeSet<>();
        final Map<UUID, Long> revisions = new HashMap<>();
    }

    private static final class Window {
        final long started;
        int ops, bytes;

        Window(long started) {
            this.started = started;
        }
    }

    private final Map<String, Publisher> publishers = new HashMap<>();
    private final Function<String, EntityModelCatalog.Model> schema;
    private final Target target;
    /** The reason a model cannot be shown (null: it can), by model id. */
    private final Function<String, String> refuse;
    private final java.util.function.Consumer<Refusal> refused;
    private final LongSupplier clock;
    private final long started;
    private final Map<String, Map<UUID, Mark>> marks = new ConcurrentHashMap<>();
    private final Map<String, Window> windows = new HashMap<>();
    private final Map<String, Integer> boneCounts = new HashMap<>();
    private final Map<String, Integer> refusals = new ConcurrentHashMap<>();
    private volatile long applied, dropped;

    ModelMirror(Target target, Function<String, EntityModelCatalog.Model> schema, Function<String, String> refuse, java.util.function.Consumer<Refusal> refused, LongSupplier clock) {
        this.target = target;
        this.schema = schema;
        this.refuse = refuse;
        this.refused = refused;
        this.clock = clock;
        this.started = clock.getAsLong();
    }

    /** What became of a state message: ignored ones are normal (replays, older revisions, deltas ahead of their baseline). */
    enum Outcome { APPLIED, IGNORED, RATE_LIMITED }

    synchronized Outcome applyState(String server, ModelWire.State state, long signedAt) {
        long before = dropped;
        if (apply(server, state, signedAt)) return Outcome.APPLIED;
        return dropped > before ? Outcome.RATE_LIMITED : Outcome.IGNORED;
    }

    synchronized boolean apply(String server, ModelWire.State state, long signedAt) {
        String scope = server.toLowerCase(java.util.Locale.ROOT);
        if (signedAt < started || state.epoch() > signedAt || (!publishers.containsKey(scope) && publishers.size() >= MAX_SERVERS)) return false;
        if (!allowOps(scope, state.ops().size())) return false;
        Publisher publisher = publishers.computeIfAbsent(scope, ignored -> new Publisher());
        if (state.epoch() < publisher.epoch) return false;
        if (state.epoch() > publisher.epoch) {
            if (publisher.epoch != 0) clear(scope);
            publisher = new Publisher();
            publisher.epoch = state.epoch();
            publishers.put(scope, publisher);
        }
        long revision = state.revision();
        if (revision <= publisher.floor || !publisher.received.add(revision)) return false;
        publisher.lastSeen = clock.getAsLong();
        publisher.latest = Math.max(publisher.latest, revision);
        long floor = Math.max(publisher.floor, publisher.latest - REVISION_WINDOW);
        if (floor > publisher.floor) {
            publisher.floor = floor;
            publisher.received.headSet(floor, true).clear();
        }
        var ops = new java.util.ArrayList<ModelWire.Op>();
        Map<UUID, Integer> markedInBatch = new HashMap<>();
        Map<UUID, Mark> table = marks.getOrDefault(scope, Map.of());
        for (ModelWire.Op op : state.ops()) {
            UUID uuid = op.uuid();
            if (op instanceof ModelWire.Heartbeat) {
                ops.add(op);
            } else if (uuid == null) {
                if (revision == publisher.latest) {
                    publisher.floor = revision;
                    publisher.received.clear();
                    publisher.revisions.clear();
                    ops.add(op);
                }
            } else if (revision >= publisher.revisions.getOrDefault(uuid, 0L)) {
                // The pre-track baseline may travel on a different player connection. A delta
                // that cannot be applied must not prevent that baseline from arriving later.
                if (op instanceof ModelWire.Frame || op instanceof ModelWire.Bones || op instanceof ModelWire.Reveal) {
                    Mark baseline = table.get(uuid);
                    int javaId = markedInBatch.getOrDefault(uuid, baseline == null ? -1 : baseline.javaId);
                    if (javaId < 0 || op instanceof ModelWire.Frame frame && frame.javaId() != javaId) continue;
                } else if (op instanceof ModelWire.Mark mark) {
                    markedInBatch.put(uuid, mark.javaId());
                }
                publisher.revisions.put(uuid, revision);
                ops.add(op);
            }
        }
        if (publisher.revisions.size() > REVISION_WINDOW) {
            publisher.floor = publisher.latest;
            publisher.received.clear();
            publisher.revisions.clear();
            clear(scope);
            return false;
        }
        if (publisher.revisions.size() > MAX_MARKS_PER_SERVER * 2) {
            long cutoff = publisher.floor;
            publisher.revisions.values().removeIf(value -> value <= cutoff);
        }
        if (ops.isEmpty() || !applyOps(scope, ops)) return false;
        publisher.lastState = clock.getAsLong();
        return true;
    }

    private boolean valid(String modelId, Map<String, Number> values) {
        if (ModelWire.INTERACTION.equals(modelId)) return values.isEmpty();
        EntityModelCatalog.Model model = schema.apply(modelId);
        if (model == null) return false;
        for (var entry : values.entrySet()) {
            var prop = model.property(entry.getKey());
            Number value = entry.getValue();
            double number = value.doubleValue();
            if (prop == null || !Double.isFinite(number) || number < prop.min() || number > prop.max()) return false;
            if (prop.decimal() ? !(value instanceof Float) : !(value instanceof Integer) || Math.abs(number) > (1 << 24)) return false;
        }
        return true;
    }

    synchronized void expire() {
        long now = clock.getAsLong();
        windows.values().removeIf(window -> now - window.started >= 1000);
        publishers.forEach((scope, publisher) -> {
            if (marks.containsKey(scope) && now - publisher.lastState > PUBLISHER_LEASE_MILLIS) clear(scope);
        });
        // Keep replay history until all messages signed during the previous activity have expired.
        publishers.values().removeIf(publisher -> now - publisher.lastSeen > 2 * PackChannel.MAX_AGE_MILLIS);
        marks.forEach((scope, table) -> table.entrySet().removeIf(entry -> {
            Mark mark = entry.getValue();
            if (now - mark.renewed <= LEASE_MILLIS) return false;
            changeBoneCount(scope, -mark.boneCount);
            target.unmark(scope, entry.getKey(), mark.javaId);
            return true;
        }));
    }

    /** Applies a decoded body from {@code server}; false when it was dropped for exceeding the rate limit. */
    synchronized boolean apply(String server, List<ModelWire.Op> ops) {
        String scope = server.toLowerCase(java.util.Locale.ROOT);
        return allowOps(scope, ops.size()) && applyOps(scope, ops);
    }

    synchronized boolean admitBytes(String server, int bytes) {
        Window window = window(server.toLowerCase(java.util.Locale.ROOT));
        if (window == null || bytes > BYTES_PER_SECOND - window.bytes) return false;
        window.bytes += bytes;
        return true;
    }

    private Window window(String scope) {
        long now = clock.getAsLong();
        Window window = windows.get(scope);
        if (window != null && now - window.started < 1000) return window;
        if (window == null && windows.size() >= MAX_SERVERS) return null;
        Window next = new Window(now);
        windows.put(scope, next);
        return next;
    }

    private boolean allowOps(String scope, int ops) {
        Window window = window(scope);
        if (window != null && ops <= OPS_PER_SECOND - window.ops) {
            window.ops += ops;
            return true;
        }
        dropped += ops;
        return false;
    }

    private boolean applyOps(String scope, List<ModelWire.Op> ops) {
        if (!marks.containsKey(scope) && marks.size() >= MAX_SERVERS) return false;
        long now = clock.getAsLong();
        Map<UUID, Mark> table = marks.computeIfAbsent(scope, s -> new ConcurrentHashMap<>());
        for (ModelWire.Op op : ops) {
            switch (op) {
                case ModelWire.Heartbeat ignored -> { }
                case ModelWire.Reset ignored -> {
                    restoreDisplays(scope, table);
                    table.clear();
                    boneCounts.remove(scope);
                    target.clear(scope);
                }
                case ModelWire.Mark m -> {
                    boolean interactionOnly = ModelWire.INTERACTION.equals(m.modelId());
                    String why = interactionOnly
                            ? ("modelengine".equals(m.provider()) && m.javaId() >= 0 ? null : "invalid-hitbox")
                            : refuse.apply(m.modelId());
                    if (m.target() != null && (!"modelengine".equals(m.provider()) || m.javaId() < 0
                            || m.javaId() == m.target().javaId() || m.uuid().equals(m.target().uuid()))) {
                        why = "invalid-base";
                    }
                    if (!m.pivots().isEmpty() && (!"modelengine".equals(m.provider()) || m.javaId() < 0
                            || m.pivots().stream().anyMatch(pivot -> pivot.javaId() == m.javaId() || pivot.uuid().equals(m.uuid())))) {
                        why = "invalid-pivot";
                    }
                    if (why == null && !valid(m.modelId(), m.frame().values())) why = "invalid-properties";
                    if (why != null) {
                        refusals.merge(why, 1, Integer::sum);
                        refused.accept(new Refusal(scope, why, m.modelId()));
                        // A mark that was shown before and is refused now (a different model on the entity) stops being one.
                        Mark old = remove(scope, table, m.uuid());
                        if (old != null) target.unmark(scope, m.uuid(), old.javaId);
                        continue;
                    }
                    if (!table.containsKey(m.uuid()) && table.size() >= MAX_MARKS_PER_SERVER) {
                        refusals.merge("over-budget", 1, Integer::sum);
                        refused.accept(new Refusal(scope, "over-budget", m.modelId()));
                        continue;
                    }
                    Mark old = table.get(m.uuid());
                    Mark mark = new Mark(m.modelId(), m.javaId(), m.frame());
                    if (old != null) {
                        if (old.modelId.equals(m.modelId()) && old.javaId == m.javaId()) {
                            mark.boneCount = old.boneCount;
                        } else {
                            changeBoneCount(scope, -old.boneCount);
                            target.unmark(scope, m.uuid(), old.javaId);
                        }
                    }
                    mark.renewed = now;
                    table.put(m.uuid(), mark);
                    target.mark(scope, m.uuid(), m.modelId(), m.provider(), m.key(), mark.frame(), m.target(), m.pivots());
                    target.update(scope, mark.javaId, m.uuid(), mark.frame(), true);
                }
                case ModelWire.Frame f -> {
                    Mark mark = table.get(f.uuid());
                    if (mark == null || mark.javaId != f.javaId() || !valid(mark.modelId, f.values())) continue;
                    if (f.full()) mark.values = new HashMap<>(f.values());
                    else mark.values.putAll(f.values());
                    if (f.body()) {
                        mark.scale = f.scale();
                        mark.width = f.width();
                        mark.height = f.height();
                    }
                    target.update(scope, mark.javaId, f.uuid(), mark.frame(), f.full());
                }
                case ModelWire.Bones b -> {
                    Mark mark = table.get(b.uuid());
                    if (mark == null) continue;
                    int delta = b.ids().size() - mark.boneCount;
                    if (delta > MAX_BONE_LINKS_PER_SERVER - boneCounts.getOrDefault(scope, 0)) {
                        refusals.merge("bone-budget", 1, Integer::sum);
                        refused.accept(new Refusal(scope, "bone-budget", mark.modelId));
                        continue;
                    }
                    changeBoneCount(scope, delta);
                    mark.boneCount = b.ids().size();
                    target.bones(scope, b.uuid(), b.ids());
                }
                case ModelWire.Unmark u -> {
                    Mark old = remove(scope, table, u.uuid());
                    if (old != null) target.unmark(scope, u.uuid(), old.javaId);
                }
                case ModelWire.Forget f -> {
                    if (remove(scope, table, f.uuid()) != null) target.forget(scope, f.uuid());
                }
                case ModelWire.Reveal r -> {
                    if (table.containsKey(r.uuid())) target.reveal(scope, r.uuid());
                }
            }
            applied++;
        }
        return true;
    }

    /** The backend's state is gone (nobody to show it to, or the backend restarted). */
    synchronized int clear(String server) {
        String scope = server.toLowerCase(java.util.Locale.ROOT);
        Map<UUID, Mark> table = marks.remove(scope);
        boneCounts.remove(scope);
        restoreDisplays(scope, table);
        int n = target.clear(scope);
        return Math.max(n, table == null ? 0 : table.size());
    }

    private Mark remove(String scope, Map<UUID, Mark> table, UUID uuid) {
        Mark old = table.remove(uuid);
        if (old != null) changeBoneCount(scope, -old.boneCount);
        return old;
    }

    private void changeBoneCount(String scope, int delta) {
        if (delta == 0) return;
        int total = boneCounts.getOrDefault(scope, 0) + delta;
        if (total == 0) boneCounts.remove(scope);
        else boneCounts.put(scope, total);
    }

    private void restoreDisplays(String scope, Map<UUID, Mark> table) {
        if (table != null) table.forEach((uuid, mark) -> target.unmark(scope, uuid, mark.javaId));
    }

    Set<String> servers() {
        return Set.copyOf(marks.keySet());
    }

    int marks(String server) {
        Map<UUID, Mark> table = marks.get(server.toLowerCase(java.util.Locale.ROOT));
        return table == null ? 0 : table.size();
    }

    int totalMarks() {
        int n = 0;
        for (Map<UUID, Mark> table : marks.values()) n += table.size();
        return n;
    }

    Map<String, Integer> refusals() {
        return new TreeMap<>(refusals);
    }

    long applied() {
        return applied;
    }

    long dropped() {
        return dropped;
    }
}
