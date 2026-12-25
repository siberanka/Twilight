package com.siberanka.twilight.logging;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import java.nio.file.Files;
import java.nio.file.Path;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class OperationLogTest {
    @TempDir Path root;

    @Test
    void recordsPhasesThreadsAndCompleteFailureTrace() throws Exception {
        Path path;
        try (OperationLog log = OperationLog.create(root, "convert")) {
            path = log.path();
            log.info("discovery", "3 sources");
            log.warn("conversion-problem", "missing model");
            log.failure("failed", new IllegalStateException("outer", new IllegalArgumentException("inner")));
        }
        String text = Files.readString(path);
        assertTrue(path.getFileName().toString().startsWith("convert-log-"));
        assertTrue(text.contains("[INFO]"));
        assertTrue(text.contains("[WARN]"));
        assertTrue(text.contains("[ERROR]"));
        assertTrue(text.contains("IllegalStateException: outer"));
        assertTrue(text.contains("Caused by: java.lang.IllegalArgumentException: inner"));
        assertTrue(text.contains(Thread.currentThread().getName()));
    }

    @Test
    void deferredLogTouchesTheDiskOnlyWhenOpened() throws Exception {
        OperationLog log = OperationLog.deferred(root, "scan");
        log.info("runtime-items", 7);
        assertFalse(Files.exists(root.resolve("logs")));
        log.open();
        log.open();
        log.warn("later", "after open");
        log.close();
        java.util.List<String> lines = Files.readAllLines(log.path());
        assertEquals(3, lines.size());
        assertTrue(lines.get(0).endsWith("operation | scan"));
        assertTrue(lines.get(1).endsWith("runtime-items | 7"));
        assertTrue(lines.get(2).endsWith("later | after open"));
    }

    @Test
    void closingAnUnopenedLogStillWritesIt() throws Exception {
        OperationLog log = OperationLog.deferred(root, "convert");
        log.info("operation-complete", "deferred");
        log.close();
        assertEquals(2, Files.readAllLines(log.path()).size());
    }

    @Test
    void anUnusableFolderFailsOnOpenAndKeepsTheOperationAlive() throws Exception {
        Files.writeString(root.resolve("logs"), "a file where the folder should be");
        OperationLog log = OperationLog.deferred(root, "convert");
        assertThrows(java.io.IOException.class, log::open);
        log.info("still", "works");
    }
}
