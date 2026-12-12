/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.proxy;

import com.siberanka.twilight.protocol.PackChannel;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.nio.channels.FileChannel;
import java.nio.file.*;
import java.nio.file.attribute.FileTime;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.UUID;

final class PackTransferSnapshot {
    final Path path;
    final long size;
    final long sourceSize;
    final FileTime sourceModified;
    private final byte[] sha256;

    private PackTransferSnapshot(Path path, byte[] sha256, long size, long sourceSize, FileTime sourceModified) {
        this.path = path;
        this.sha256 = sha256.clone();
        this.size = size;
        this.sourceSize = sourceSize;
        this.sourceModified = sourceModified;
    }

    static PackTransferSnapshot create(Path source, Path directory) throws IOException {
        Files.createDirectories(directory);
        long sourceSize = Files.size(source);
        FileTime modified = Files.getLastModifiedTime(source);
        Path temp = directory.resolve(UUID.randomUUID() + ".tmp");
        try {
            MessageDigest digest;
            try { digest = MessageDigest.getInstance("SHA-256"); }
            catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
            long size = 0;
            try (var input = Files.newInputStream(source); var output = Files.newOutputStream(temp, StandardOpenOption.CREATE_NEW)) {
                byte[] buffer = new byte[65_536];
                for (int count; (count = input.read(buffer)) != -1;) {
                    output.write(buffer, 0, count);
                    digest.update(buffer, 0, count);
                    size += count;
                }
            }
            byte[] hash = digest.digest();
            Path target = directory.resolve(HexFormat.of().formatHex(hash) + ".mcpack");
            try { Files.move(temp, target, StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING); }
            catch (AtomicMoveNotSupportedException unsupported) { Files.move(temp, target, StandardCopyOption.REPLACE_EXISTING); }
            return new PackTransferSnapshot(target, hash, size, sourceSize, modified);
        } catch (IOException | RuntimeException | Error failure) {
            try { Files.deleteIfExists(temp); } catch (IOException cleanup) { failure.addSuppressed(cleanup); }
            throw failure;
        }
    }

    byte[] sha256() { return sha256.clone(); }

    boolean matches(Path source) {
        try { return Files.isRegularFile(source) && Files.size(source) == sourceSize && Files.getLastModifiedTime(source).equals(sourceModified); }
        catch (IOException failure) { return false; }
    }

    int chunks() { return Math.toIntExact((size + PackChannel.CHUNK_BYTES - 1) / PackChannel.CHUNK_BYTES); }

    int read(int index, byte[] buffer) throws IOException {
        if (index < 0 || index >= chunks() || buffer.length < PackChannel.CHUNK_BYTES) throw new IllegalArgumentException();
        long position = (long) index * PackChannel.CHUNK_BYTES;
        int length = (int) Math.min(PackChannel.CHUNK_BYTES, size - position);
        ByteBuffer target = ByteBuffer.wrap(buffer, 0, length);
        try (FileChannel file = FileChannel.open(path, StandardOpenOption.READ)) {
            while (target.hasRemaining()) {
                if (file.read(target, position + target.position()) < 0) throw new IOException("Pack snapshot was truncated: " + path);
            }
        }
        return length;
    }

    void delete() { try { Files.deleteIfExists(path); } catch (IOException ignored) { } }
}
