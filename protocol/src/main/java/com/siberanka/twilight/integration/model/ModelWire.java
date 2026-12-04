/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.model;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;

/**
 * The body of a {@code MODEL_STATE} message (backend to twilight-proxy): a bounded list of operations on the Java entities that
 * carry models. The signature, timestamp and size limit are checked by {@code PackChannel}; this class rejects everything that is
 * not exactly well formed (counts, lengths, characters, trailing bytes), so a malformed body never reaches the proxy's state.
 */
public final class ModelWire {
    /** Model protocol revision, the first byte of every body. */
    public static final byte REVISION = 1;
    private static final byte TARGET_REVISION = 2, PIVOT_REVISION = 3;
    public static final String PIVOT_LINKS = "twilight:interaction_pivots";
    /** Reserved MODEL_READY capability and display-only mark id. */
    public static final String INTERACTION = "twilight:interaction_v2";

    public record Target(int javaId, UUID uuid) {
        public Target {
            if (javaId < 0 || uuid == null) throw new IllegalArgumentException("invalid model base");
        }
    }
    public static final int MAX_OPS = 128, MAX_VALUES = 128, MAX_BONES = 1024, MAX_NAME = 64;

    public sealed interface Op permits Reset, Heartbeat, Mark, Frame, Bones, Unmark, Forget, Reveal {
        default UUID uuid() { return null; }
    }

    public record Reset() implements Op {}

    public record Heartbeat() implements Op {}

    /** A model carrier: the entity and the model it shows, with the full frame. */
    public record Mark(UUID uuid, int javaId, String modelId, String provider, String key, ModelFrame frame,
                       Target target, List<Target> pivots) implements Op {
        public Mark {
            pivots = List.copyOf(pivots);
            if (pivots.size() > 2) throw new IllegalArgumentException("pivot count");
        }

        public Mark(UUID uuid, int javaId, String modelId, String provider, String key, ModelFrame frame, Target target) {
            this(uuid, javaId, modelId, provider, key, frame, target, List.of());
        }
        public Mark(UUID uuid, int javaId, String modelId, String provider, String key, ModelFrame frame) {
            this(uuid, javaId, modelId, provider, key, frame, null);
        }
    }

    /** @param body whether {@code scale}, {@code width} and {@code height} are present; {@code values} are the changed ones (all when full) */
    public record Frame(UUID uuid, int javaId, boolean full, boolean body, float scale, float width, float height,
                        Map<String, Number> values) implements Op {}

    public record Bones(UUID uuid, Set<Integer> ids) implements Op {}

    public record Unmark(UUID uuid, int javaId) implements Op {}

    public record Forget(UUID uuid) implements Op {}

    public record Reveal(UUID uuid) implements Op {}

    private static final byte RESET = 1, MARK = 2, FRAME = 3, BONES = 4, UNMARK = 5, FORGET = 6, REVEAL = 7, HEARTBEAT = 8;

    public static final byte STATE_VERSION = 2;
    public static final int STATE_HEADER = 17;

    public record State(long epoch, long revision, List<Op> ops) {}

    /** The signed body includes the publisher lifetime and sequence number. */
    public static byte[] encodeState(long epoch, long revision, List<Op> ops, int limit) {
        byte[] operations = encode(ops, limit - STATE_HEADER);
        return ByteBuffer.allocate(STATE_HEADER + operations.length)
                .put(STATE_VERSION).putLong(epoch).putLong(revision).put(operations).array();
    }

    public static State decodeState(byte[] body) {
        if (body == null || body.length <= STATE_HEADER) return null;
        ByteBuffer input = ByteBuffer.wrap(body);
        if (input.get() != STATE_VERSION) return null;
        long epoch = input.getLong(), revision = input.getLong();
        List<Op> ops = decode(java.util.Arrays.copyOfRange(body, STATE_HEADER, body.length));
        return epoch > 0 && revision > 0 && ops != null ? new State(epoch, revision, ops) : null;
    }

    private ModelWire() {}

    /** Encodes the operations; throws when they do not fit {@code limit} bytes or break a bound (callers split them). */
    public static byte[] encode(List<Op> ops, int limit) {
        if (ops.isEmpty() || ops.size() > MAX_OPS) throw new IllegalArgumentException("op count");
        try {
            ByteArrayOutputStream bytes = new ByteArrayOutputStream(256);
            DataOutputStream out = new DataOutputStream(bytes);
            boolean targets = ops.stream().anyMatch(op -> op instanceof Mark m && m.target() != null);
            boolean pivots = ops.stream().anyMatch(op -> op instanceof Mark m && !m.pivots().isEmpty());
            out.writeByte(pivots ? PIVOT_REVISION : targets ? TARGET_REVISION : REVISION);
            out.writeShort(ops.size());
            for (Op op : ops) {
                switch (op) {
                    case Reset ignored -> out.writeByte(RESET);
                    case Heartbeat ignored -> out.writeByte(HEARTBEAT);
                    case Mark m -> {
                        out.writeByte(MARK);
                        uuid(out, m.uuid());
                        out.writeInt(m.javaId());
                        text(out, m.modelId());
                        text(out, m.provider());
                        text(out, m.key());
                        out.writeFloat(m.frame().scale());
                        out.writeFloat(m.frame().width());
                        out.writeFloat(m.frame().height());
                        values(out, m.frame().values());
                        if (targets || pivots) {
                            out.writeBoolean(m.target() != null);
                            if (m.target() != null) {
                                out.writeInt(m.target().javaId());
                                uuid(out, m.target().uuid());
                            }
                        }
                        if (pivots) {
                            out.writeByte(m.pivots().size());
                            for (Target pivot : m.pivots()) {
                                out.writeInt(pivot.javaId());
                                uuid(out, pivot.uuid());
                            }
                        }
                    }
                    case Frame f -> {
                        out.writeByte(FRAME);
                        uuid(out, f.uuid());
                        out.writeInt(f.javaId());
                        out.writeByte((f.full() ? 1 : 0) | (f.body() ? 2 : 0));
                        if (f.body()) {
                            out.writeFloat(f.scale());
                            out.writeFloat(f.width());
                            out.writeFloat(f.height());
                        }
                        values(out, f.values());
                    }
                    case Bones b -> {
                        out.writeByte(BONES);
                        uuid(out, b.uuid());
                        if (b.ids().size() > MAX_BONES) throw new IllegalArgumentException("bone count");
                        out.writeShort(b.ids().size());
                        for (int id : new TreeSet<>(b.ids())) out.writeInt(id);
                    }
                    case Unmark u -> {
                        out.writeByte(UNMARK);
                        uuid(out, u.uuid());
                        out.writeInt(u.javaId());
                    }
                    case Forget f -> {
                        out.writeByte(FORGET);
                        uuid(out, f.uuid());
                    }
                    case Reveal r -> {
                        out.writeByte(REVEAL);
                        uuid(out, r.uuid());
                    }
                }
            }
            if (bytes.size() > limit) throw new IllegalArgumentException("body size");
            return bytes.toByteArray();
        } catch (IOException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    /** The operations of a body, or null when anything about it is wrong. */
    public static List<Op> decode(byte[] body) {
        if (body == null || body.length < 3) return null;
        ByteBuffer in = ByteBuffer.wrap(body);
        try {
            byte revision = in.get();
            if (revision != REVISION && revision != TARGET_REVISION && revision != PIVOT_REVISION) return null;
            int count = Short.toUnsignedInt(in.getShort());
            if (count == 0 || count > MAX_OPS) return null;
            List<Op> ops = new ArrayList<>(count);
            for (int i = 0; i < count; i++) {
                Op op = switch (in.get()) {
                    case RESET -> new Reset();
                    case HEARTBEAT -> new Heartbeat();
                    case MARK -> {
                        UUID uuid = uuid(in);
                        int javaId = in.getInt();
                        String modelId = text(in, true), provider = text(in, false), key = text(in, false);
                        float scale = in.getFloat(), width = in.getFloat(), height = in.getFloat();
                        Map<String, Number> values = values(in);
                        if (modelId == null || provider == null || key == null || values == null || !finite(scale, width, height)) yield null;
                        Target target = null;
                        if (revision >= TARGET_REVISION) {
                            byte present = in.get();
                            if (present == 1) target = new Target(in.getInt(), uuid(in));
                            else if (present != 0) yield null;
                        }
                        List<Target> pivots = List.of();
                        if (revision == PIVOT_REVISION) {
                            int n = Byte.toUnsignedInt(in.get());
                            if (n > 2) yield null;
                            var read = new ArrayList<Target>(n);
                            for (int j = 0; j < n; j++) read.add(new Target(in.getInt(), uuid(in)));
                            pivots = read;
                        }
                        yield new Mark(uuid, javaId, modelId, provider, key, new ModelFrame(values, scale, width, height), target, pivots);
                    }
                    case FRAME -> {
                        UUID uuid = uuid(in);
                        int javaId = in.getInt();
                        int flags = in.get();
                        if ((flags & ~3) != 0) yield null;
                        boolean hasBody = (flags & 2) != 0;
                        float scale = 0, width = 0, height = 0;
                        if (hasBody) {
                            scale = in.getFloat();
                            width = in.getFloat();
                            height = in.getFloat();
                            if (!finite(scale, width, height)) yield null;
                        }
                        Map<String, Number> values = values(in);
                        yield values == null ? null : new Frame(uuid, javaId, (flags & 1) != 0, hasBody, scale, width, height, values);
                    }
                    case BONES -> {
                        UUID uuid = uuid(in);
                        int n = Short.toUnsignedInt(in.getShort());
                        if (n > MAX_BONES || in.remaining() < n * 4) yield null;
                        Set<Integer> ids = new TreeSet<>();
                        for (int j = 0; j < n; j++) ids.add(in.getInt());
                        yield new Bones(uuid, Set.copyOf(ids));
                    }
                    case UNMARK -> new Unmark(uuid(in), in.getInt());
                    case FORGET -> new Forget(uuid(in));
                    case REVEAL -> new Reveal(uuid(in));
                    default -> null;
                };
                if (op == null) return null;
                ops.add(op);
            }
            return in.hasRemaining() ? null : List.copyOf(ops);
        } catch (RuntimeException malformed) {
            // Buffer underflow: the body ended inside an operation.
            return null;
        }
    }

    private static boolean finite(float... values) {
        for (float v : values) if (!Float.isFinite(v) || Math.abs(v) > 1e6f) return false;
        return true;
    }

    private static void uuid(DataOutputStream out, UUID uuid) throws IOException {
        out.writeLong(uuid.getMostSignificantBits());
        out.writeLong(uuid.getLeastSignificantBits());
    }

    private static UUID uuid(ByteBuffer in) {
        return new UUID(in.getLong(), in.getLong());
    }

    private static void text(DataOutputStream out, String value) throws IOException {
        byte[] bytes = (value == null ? "" : value).getBytes(StandardCharsets.UTF_8);
        if (bytes.length > MAX_NAME) throw new IllegalArgumentException("text length");
        out.writeByte(bytes.length);
        out.write(bytes);
    }

    /** Printable ASCII only (identifiers and file names); {@code required} rejects an empty text. */
    private static String text(ByteBuffer in, boolean required) {
        int length = Byte.toUnsignedInt(in.get());
        if (length > MAX_NAME || in.remaining() < length || (required && length == 0)) return null;
        byte[] bytes = new byte[length];
        in.get(bytes);
        for (byte b : bytes) if (b < 0x20 || b > 0x7e) return null;
        return new String(bytes, StandardCharsets.US_ASCII);
    }

    private static void values(DataOutputStream out, Map<String, Number> values) throws IOException {
        if (values.size() > MAX_VALUES) throw new IllegalArgumentException("value count");
        out.writeShort(values.size());
        for (Map.Entry<String, Number> e : values.entrySet()) {
            text(out, e.getKey());
            if (e.getValue() instanceof Float || e.getValue() instanceof Double) {
                out.writeByte(1);
                out.writeFloat(e.getValue().floatValue());
            } else {
                out.writeByte(0);
                out.writeInt(e.getValue().intValue());
            }
        }
    }

    private static Map<String, Number> values(ByteBuffer in) {
        int n = Short.toUnsignedInt(in.getShort());
        if (n > MAX_VALUES) return null;
        Map<String, Number> values = new LinkedHashMap<>();
        for (int i = 0; i < n; i++) {
            String name = text(in, true);
            if (name == null) return null;
            byte type = in.get();
            if (type == 1) {
                float v = in.getFloat();
                if (!Float.isFinite(v)) return null;
                values.put(name, v);
            } else if (type == 0) {
                values.put(name, in.getInt());
            } else {
                return null;
            }
        }
        return values;
    }
}
