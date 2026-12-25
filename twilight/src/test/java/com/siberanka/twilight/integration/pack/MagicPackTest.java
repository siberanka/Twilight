/*
 * Copyright (c) 2026 siberanka.
 * Licensed under the Twilight License (PolyForm Noncommercial 1.0.0 with additional terms); see LICENSE.
 */
package com.siberanka.twilight.integration.pack;

import com.siberanka.twilight.source.ContentSource;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.net.InetAddress;
import java.net.InetSocketAddress;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MagicPackTest {
    @TempDir Path directory;
    private final List<String> warnings = new ArrayList<>();
    private final List<Integer> answers = new ArrayList<>();
    private HttpServer server;
    private volatile byte[] body;
    private volatile String tag = "\"1\"";
    private volatile int status = 200;
    private volatile boolean stall;

    @BeforeEach void start() throws IOException {
        body = pack("one");
        server = HttpServer.create(new InetSocketAddress(InetAddress.getLoopbackAddress(), 0), 0);
        server.setExecutor(java.util.concurrent.Executors.newCachedThreadPool(task -> {
            Thread thread = new Thread(task);
            thread.setDaemon(true);
            return thread;
        }));
        server.createContext("/moved.zip", exchange -> {
            exchange.getResponseHeaders().add("Location", "/pack.zip");
            exchange.sendResponseHeaders(302, -1);
            exchange.close();
        });
        server.createContext("/pack.zip", exchange -> {
            boolean same = tag.equals(exchange.getRequestHeaders().getFirst("If-None-Match"));
            int answer = status != 200 ? status : same ? 304 : 200;
            answers.add(answer);
            exchange.getResponseHeaders().add("ETag", tag);
            exchange.sendResponseHeaders(answer, answer == 200 ? body.length : -1);
            if (answer == 200) {
                if (stall) {
                    exchange.getResponseBody().write(body, 0, 10);
                    exchange.getResponseBody().flush();
                    try { Thread.sleep(4000); } catch (InterruptedException ended) { Thread.currentThread().interrupt(); }
                } else exchange.getResponseBody().write(body);
            }
            exchange.close();
        });
        server.start();
    }

    @AfterEach void stop() {
        server.stop(0);
    }

    @Test void downloadsOnceAndAgainOnlyAfterAChange() throws IOException {
        MagicPack magic = new MagicPack(directory, 1 << 20);
        Path pack = magic.refresh(sent("/pack.zip"), warnings::add);
        assertArrayEquals(body, Files.readAllBytes(pack));
        assertEquals(pack, magic.refresh(sent("/pack.zip"), warnings::add));
        body = pack("two");
        tag = "\"2\"";
        assertArrayEquals(body, Files.readAllBytes(magic.refresh(sent("/pack.zip"), warnings::add)));
        assertEquals(List.of(200, 304, 200), answers);
        assertEquals(List.of(), warnings);
    }

    @Test void followsARedirect() throws IOException {
        assertArrayEquals(body, Files.readAllBytes(new MagicPack(directory, 1 << 20).refresh(sent("/moved.zip"), warnings::add)));
    }

    @Test void keepsTheLastPackWhenTheAddressFails() throws IOException {
        MagicPack magic = new MagicPack(directory, 1 << 20);
        byte[] first = body;
        magic.refresh(sent("/pack.zip"), warnings::add);
        tag = "\"2\"";
        status = 500;
        assertArrayEquals(first, Files.readAllBytes(magic.refresh(sent("/pack.zip"), warnings::add)));
        status = 200;
        body = "<html>".getBytes();
        assertArrayEquals(first, Files.readAllBytes(magic.refresh(sent("/pack.zip"), warnings::add)));
        assertEquals(2, warnings.size());
        assertTrue(warnings.get(0).contains("HTTP 500") && warnings.get(0).contains("stays in use"), warnings.get(0));
        assertTrue(warnings.get(1).contains("not a resource pack"), warnings.get(1));
        // Magic has not loaded its settings yet: the known pack stays.
        assertArrayEquals(first, Files.readAllBytes(magic.refresh(new MagicPack.Address(true, null), warnings::add)));
        try (var files = Files.list(directory)) {
            assertEquals(2, files.count(), "no partial downloads stay behind");
        }
    }

    @Test void refusesWhatIsTooLargeStalledOrNoWebAddress() {
        assertNull(new MagicPack(directory, 20).refresh(sent("/pack.zip"), warnings::add));
        assertNull(new MagicPack(directory, 1 << 20).refresh(new MagicPack.Address(true, "file:///etc/passwd"), warnings::add));
        assertNull(new MagicPack(directory, 1 << 20).refresh(new MagicPack.Address(true, "not a url"), warnings::add));
        stall = true;
        assertNull(new MagicPack(directory, 1 << 20, Duration.ofMillis(700)).refresh(sent("/pack.zip"), warnings::add));
        assertEquals(4, warnings.size());
        assertTrue(warnings.stream().allMatch(text -> text.contains("sources.additional")), warnings.toString());
        assertNull(new MagicPack(directory, 1 << 20).refresh(MagicPack.Address.NONE, warnings::add));
        assertEquals(4, warnings.size());
    }

    @Test void aFileTheOwnerAddedIsNotReadTwice() throws IOException {
        Path pack = new MagicPack(directory.resolve("cache"), 1 << 20).refresh(sent("/pack.zip"), warnings::add);
        Path own = Files.write(directory.resolve("own.zip"), body);
        var configured = List.of(new ContentSource("configured", ContentSource.Kind.RESOURCE_PACK, own, 900));
        assertSame(configured, MagicPack.with(configured, pack));
        assertSame(configured, MagicPack.with(configured, null));
        Files.write(own, pack("edited"));
        var both = MagicPack.with(configured, pack);
        assertEquals(List.of("magic", "configured"), both.stream().map(ContentSource::provider).toList());
    }

    private MagicPack.Address sent(String path) {
        return new MagicPack.Address(true, "http://127.0.0.1:" + server.getAddress().getPort() + path);
    }

    private static byte[] pack(String text) throws IOException {
        var bytes = new ByteArrayOutputStream();
        try (var zip = new ZipOutputStream(bytes)) {
            zip.putNextEntry(new ZipEntry("pack.mcmeta"));
            zip.write(text.getBytes());
            zip.closeEntry();
        }
        return bytes.toByteArray();
    }
}
