/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.datapack;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.zip.GZIPOutputStream;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

class BinaryNbtTest {
    @Test
    void truncatedLargeArrays() throws IOException {
        for (int type : new int[] {7, 11, 12}) {
            int count = type == 7 ? 40_000_000 : type == 11 ? 10_000_000 : 5_000_000;
            byte[] data = document(out -> {
                header(out, type, "x");
                out.writeInt(count);
            });
            assertEquals("nbt truncated", assertThrows(IOException.class,
                    () -> BinaryNbt.read(data, BinaryNbt.STRUCTURE)).getMessage());
        }
    }

    @Test
    void skippedPosition() throws IOException {
        byte[] data = document(out -> {
            header(out, 9, "pos");
            out.writeByte(3);
            out.writeInt(3);
            out.writeInt(1);
            out.writeInt(2);
            out.writeInt(3);
            header(out, 3, "state");
            out.writeInt(5);
        });
        assertEquals(new BinaryNbt.Named("", new Nbt.CompoundTag(Map.of("state", new Nbt.IntTag(5)))),
                BinaryNbt.read(data, BinaryNbt.DEFAULT, Set.of("pos")));
        assertEquals(new BinaryNbt.Named("", new Nbt.CompoundTag(Map.of("pos", new Nbt.ListTag(
                List.of(new Nbt.IntTag(1), new Nbt.IntTag(2), new Nbt.IntTag(3))), "state", new Nbt.IntTag(5)))),
                BinaryNbt.read(data));
    }

    @Test
    void skippedNodesDoNotCount() throws IOException {
        byte[] data = document(out -> {
            header(out, 9, "pos");
            out.writeByte(3);
            out.writeInt(10);
            for (int i = 0; i < 10; i++) {
                out.writeInt(i);
            }
            header(out, 3, "a");
            out.writeInt(1);
        });
        BinaryNbt.Limits limits = new BinaryNbt.Limits(1024 * 1024, 512, 3);
        assertEquals(new BinaryNbt.Named("", new Nbt.CompoundTag(Map.of("a", new Nbt.IntTag(1)))),
                BinaryNbt.read(data, limits, Set.of("pos")));
        assertEquals("nbt too many nodes", assertThrows(IOException.class,
                () -> BinaryNbt.read(data, limits, Set.of())).getMessage());
    }

    @Test
    void skippedBytesCount() throws IOException {
        byte[] data = document(out -> {
            header(out, 12, "pos");
            out.writeInt(2);
            out.writeLong(1);
            out.writeLong(2);
        });
        assertEquals("nbt too large", assertThrows(IOException.class,
                () -> BinaryNbt.read(data, new BinaryNbt.Limits(20, 512, 3), Set.of("pos"))).getMessage());
    }
    private interface Writer {
        void write(DataOutputStream out) throws IOException;
    }

    private byte[] document(Writer writer) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        DataOutputStream out = new DataOutputStream(bytes);
        out.writeByte(10);
        out.writeUTF("");
        writer.write(out);
        out.writeByte(0);
        return bytes.toByteArray();
    }

    private void header(DataOutputStream out, int type, String name) throws IOException {
        out.writeByte(type);
        out.writeUTF(name);
    }

    private byte[] gzip(byte[] input) throws IOException {
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (GZIPOutputStream out = new GZIPOutputStream(bytes)) {
            out.write(input);
        }
        return bytes.toByteArray();
    }

    @Test
    void everyTagKind() throws IOException {
        byte[] data = document(out -> {
            header(out, 1, "b");
            out.writeByte(1);
            header(out, 2, "s");
            out.writeShort(2);
            header(out, 3, "i");
            out.writeInt(3);
            header(out, 4, "l");
            out.writeLong(4);
            header(out, 5, "f");
            out.writeFloat(5);
            header(out, 6, "d");
            out.writeDouble(6);
            header(out, 7, "ba");
            out.writeInt(1);
            out.writeByte(7);
            header(out, 8, "str");
            out.writeUTF("text");
            header(out, 9, "list");
            out.writeByte(3);
            out.writeInt(2);
            out.writeInt(8);
            out.writeInt(9);
            header(out, 10, "compound");
            header(out, 8, "x");
            out.writeUTF("y");
            out.writeByte(0);
            header(out, 11, "ia");
            out.writeInt(1);
            out.writeInt(10);
            header(out, 12, "la");
            out.writeInt(1);
            out.writeLong(11);
        });
        Nbt expected = new Nbt.CompoundTag(Map.ofEntries(
                Map.entry("b", new Nbt.ByteTag((byte) 1)),
                Map.entry("s", new Nbt.ShortTag((short) 2)),
                Map.entry("i", new Nbt.IntTag(3)),
                Map.entry("l", new Nbt.LongTag(4)),
                Map.entry("f", new Nbt.FloatTag(5)),
                Map.entry("d", new Nbt.DoubleTag(6)),
                Map.entry("ba", new Nbt.ByteArrayTag(new byte[] {7})),
                Map.entry("str", new Nbt.StringTag("text")),
                Map.entry("list", new Nbt.ListTag(List.of(new Nbt.IntTag(8), new Nbt.IntTag(9)))),
                Map.entry("compound", new Nbt.CompoundTag(Map.of("x", new Nbt.StringTag("y")))),
                Map.entry("ia", new Nbt.IntArrayTag(new int[] {10})),
                Map.entry("la", new Nbt.LongArrayTag(new long[] {11}))));
        assertEquals(new BinaryNbt.Named("", expected), BinaryNbt.read(data));
    }

    @Test
    void gzipAndRaw() throws IOException {
        byte[] data = document(out -> {
            header(out, 3, "x");
            out.writeInt(42);
        });
        assertEquals(BinaryNbt.read(data), BinaryNbt.read(gzip(data)));
    }

    @Test
    void rejectsBadInput() throws IOException {
        assertThrows(IOException.class, () -> BinaryNbt.read(new byte[] {9}));
        assertThrows(IOException.class, () -> BinaryNbt.read(document(out -> out.writeByte(13))));
        assertThrows(IOException.class, () -> BinaryNbt.read(document(out -> {
            header(out, 7, "x");
            out.writeInt(-1);
        })));
        assertThrows(IOException.class, () -> BinaryNbt.read(document(out -> {
            header(out, 9, "x");
            out.writeByte(0);
            out.writeInt(3);
        })));
        assertThrows(IOException.class, () -> BinaryNbt.read(new byte[] {10, 0}));
    }

    @Test
    void limits() throws IOException {
        byte[] large = document(out -> {
            header(out, 7, "x");
            out.writeInt(2_000_000_000);
        });
        assertEquals("nbt too large", assertThrows(IOException.class, () -> BinaryNbt.read(large)).getMessage());
        byte[] deep = document(out -> {
            for (int i = 0; i < 600; i++) {
                header(out, 10, "x");
            }
            for (int i = 0; i < 600; i++) {
                out.writeByte(0);
            }
        });
        assertEquals("nbt too deep", assertThrows(IOException.class, () -> BinaryNbt.read(deep)).getMessage());
        byte[] many = document(out -> {
            for (int i = 0; i < 20; i++) {
                header(out, 3, "x");
                out.writeInt(i);
            }
        });
        assertEquals("nbt too many nodes", assertThrows(IOException.class,
                () -> BinaryNbt.read(many, new BinaryNbt.Limits(1024, 512, 10))).getMessage());
    }

    @Test
    void gzipBomb() throws IOException {
        byte[] data = document(out -> {
            header(out, 7, "x");
            out.writeInt(20 * 1024 * 1024);
            out.write(new byte[20 * 1024 * 1024]);
        });
        byte[] compressed = gzip(data);
        assertEquals("nbt too large", assertThrows(IOException.class, () -> BinaryNbt.read(compressed)).getMessage());
    }

    @Test
    void duplicateKeys() throws IOException {
        byte[] data = document(out -> {
            header(out, 3, "a");
            out.writeInt(1);
            header(out, 3, "a");
            out.writeInt(2);
        });
        assertEquals(new BinaryNbt.Named("", new Nbt.CompoundTag(Map.of("a", new Nbt.IntTag(2)))),
                BinaryNbt.read(data));
    }
}
