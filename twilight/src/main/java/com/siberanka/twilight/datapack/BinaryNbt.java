/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.datapack;

import java.io.ByteArrayInputStream;
import java.io.DataInputStream;
import java.io.EOFException;
import java.io.FilterInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.GZIPInputStream;

/** Reads bounded Java binary NBT. */
public final class BinaryNbt {
    /** Limits on decoded input and its structure. */
    public record Limits(long maxBytes, int maxDepth, int maxNodes) {}

    /** Default limits for structure files. */
    public static final Limits DEFAULT = new Limits(16L * 1024 * 1024, 512, 2_000_000);

    /** Limits for structure files. */
    public static final Limits STRUCTURE = new Limits(48L * 1024 * 1024, 512, 2_000_000);

    /** A named root value. */
    public record Named(String name, Nbt value) {}

    private BinaryNbt() {}

    /** Reads a root using default limits. */
    public static Named read(byte[] data) throws IOException {
        return read(data, DEFAULT);
    }

    /** Reads a root using the supplied limits. */
    public static Named read(byte[] data, Limits limits) throws IOException {
        return read(data, limits, Set.of());
    }

    /** Reads a root while discarding named compound entries. */
    public static Named read(byte[] data, Limits limits, Set<String> skipKeys) throws IOException {
        InputStream source = new ByteArrayInputStream(data);
        if (data.length >= 2 && (data[0] & 255) == 31 && (data[1] & 255) == 139) {
            source = new GZIPInputStream(source);
        }
        try (Counter counter = new Counter(source, limits.maxBytes())) {
            DataInputStream input = new DataInputStream(counter);
            if (input.readUnsignedByte() != 10) {
                throw new IOException("bad root tag");
            }
            String name = input.readUTF();
            Reader reader = new Reader(input, counter, limits, skipKeys);
            return new Named(name, reader.tag(10, 1));
        }
    }

    private static final class Counter extends FilterInputStream {
        private final long limit;
        private long count;

        private Counter(InputStream source, long limit) {
            super(source);
            this.limit = limit;
        }

        @Override
        public int read() throws IOException {
            int value = in.read();
            if (value >= 0 && ++count > limit) {
                throw new IOException("nbt too large");
            }
            return value;
        }

        @Override
        public int read(byte[] bytes, int offset, int length) throws IOException {
            int result = in.read(bytes, offset, length);
            if (result > 0) {
                count += result;
                if (count > limit) {
                    throw new IOException("nbt too large");
                }
            }
            return result;
        }

        @Override
        public long skip(long amount) throws IOException {
            long skipped = 0;
            while (skipped < amount && read() != -1) {
                skipped++;
            }
            return skipped;
        }
    }

    private static final class Reader {
        private final DataInputStream input;
        private final Counter counter;
        private final Limits limits;
        private final Set<String> skipKeys;
        private int nodes;

        private Reader(DataInputStream input, Counter counter, Limits limits, Set<String> skipKeys) {
            this.input = input;
            this.counter = counter;
            this.limits = limits;
            this.skipKeys = skipKeys;
        }

        private int length(int size) throws IOException {
            int length = input.readInt();
            if (length < 0) {
                throw new IOException("negative length");
            }
            if ((long) length * size > limits.maxBytes() - counter.count) {
                throw new IOException("nbt too large");
            }
            return length;
        }

        private byte[] arrayBytes(int length, int size) throws IOException {
            // Custom limits may exceed the default byte budget, so check before multiplying.
            if (length > Integer.MAX_VALUE / size) {
                throw new IOException("nbt too large");
            }
            int byteLength = length * size;
            byte[] bytes = input.readNBytes(byteLength);
            if (bytes.length != byteLength) {
                throw new EOFException("nbt truncated");
            }
            return bytes;
        }

        private Nbt tag(int type, int depth) throws IOException {
            if (type < 1 || type > 12) {
                throw new IOException("bad tag id");
            }
            if (++nodes > limits.maxNodes()) {
                throw new IOException("nbt too many nodes");
            }
            if ((type == 9 || type == 10) && depth > limits.maxDepth()) {
                throw new IOException("nbt too deep");
            }
            return switch (type) {
                case 1 -> new Nbt.ByteTag(input.readByte());
                case 2 -> new Nbt.ShortTag(input.readShort());
                case 3 -> new Nbt.IntTag(input.readInt());
                case 4 -> new Nbt.LongTag(input.readLong());
                case 5 -> new Nbt.FloatTag(input.readFloat());
                case 6 -> new Nbt.DoubleTag(input.readDouble());
                case 7 -> {
                    byte[] values = arrayBytes(length(1), 1);
                    yield new Nbt.ByteArrayTag(values);
                }
                case 8 -> new Nbt.StringTag(input.readUTF());
                case 9 -> {
                    int element = input.readUnsignedByte();
                    int length = length(1);
                    if (element > 12 || (element == 0 && length != 0)) {
                        throw new IOException("bad tag id");
                    }
                    List<Nbt> values = new ArrayList<>(Math.min(length, 1024));
                    for (int i = 0; i < length; i++) {
                        values.add(tag(element, depth + 1));
                    }
                    yield new Nbt.ListTag(values);
                }
                case 10 -> {
                    Map<String, Nbt> values = new LinkedHashMap<>();
                    while (true) {
                        int child = input.readUnsignedByte();
                        if (child == 0) {
                            break;
                        }
                        if (child > 12) {
                            throw new IOException("bad tag id");
                        }
                        String name = input.readUTF();
                        if (skipKeys.contains(name)) {
                            discard(child, depth + 1);
                        } else {
                            values.put(name, tag(child, depth + 1));
                        }
                    }
                    yield new Nbt.CompoundTag(values);
                }
                case 11 -> {
                    int length = length(4);
                    ByteBuffer bytes = ByteBuffer.wrap(arrayBytes(length, 4));
                    int[] values = new int[length];
                    for (int i = 0; i < values.length; i++) {
                        values[i] = bytes.getInt();
                    }
                    yield new Nbt.IntArrayTag(values);
                }
                case 12 -> {
                    int length = length(8);
                    ByteBuffer bytes = ByteBuffer.wrap(arrayBytes(length, 8));
                    long[] values = new long[length];
                    for (int i = 0; i < values.length; i++) {
                        values[i] = bytes.getLong();
                    }
                    yield new Nbt.LongArrayTag(values);
                }
                default -> throw new IOException("bad tag id");
            };
        }

        private void discard(int type, int depth) throws IOException {
            if (type < 1 || type > 12) {
                throw new IOException("bad tag id");
            }
            if ((type == 9 || type == 10) && depth > limits.maxDepth()) {
                throw new IOException("nbt too deep");
            }
            switch (type) {
                case 1 -> input.readByte();
                case 2 -> input.readShort();
                case 3, 5 -> input.readInt();
                case 4, 6 -> input.readLong();
                case 7, 11, 12 -> {
                    int size = type == 7 ? 1 : type == 11 ? 4 : 8;
                    long remaining = (long) length(size) * size;
                    while (remaining-- > 0) {
                        input.readByte();
                    }
                }
                case 8 -> input.readUTF();
                case 9 -> {
                    int element = input.readUnsignedByte();
                    int count = length(1);
                    if (element > 12 || (element == 0 && count != 0)) {
                        throw new IOException("bad tag id");
                    }
                    for (int i = 0; i < count; i++) {
                        discard(element, depth + 1);
                    }
                }
                case 10 -> {
                    while (true) {
                        int child = input.readUnsignedByte();
                        if (child == 0) {
                            break;
                        }
                        if (child > 12) {
                            throw new IOException("bad tag id");
                        }
                        input.readUTF();
                        discard(child, depth + 1);
                    }
                }
                default -> throw new IOException("bad tag id");
            }
        }
    }
}
