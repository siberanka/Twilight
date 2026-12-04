/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight;

import org.junit.jupiter.api.Test;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

/** A section sign that went through a wrong charset turns into several garbage characters in every chat and console line. */
class SourceEncodingTest {
    @Test void sourcesContainNoDoubleEncodedCharacters() throws IOException {
        List<String> broken = new ArrayList<>();
        for (String root : List.of("src/main/java", "../protocol/src/main/java", "../twilight-proxy/src/main/java")) {
            Path directory = Path.of(root);
            if (!Files.isDirectory(directory)) continue;
            try (var files = Files.walk(directory)) {
                for (Path file : files.filter(path -> path.toString().endsWith(".java")).toList()) {
                    String text = Files.readString(file, StandardCharsets.UTF_8);
                    // U+00C3 followed by U+0082 / U+0083 / U+201A is how UTF-8 text looks after being decoded as Windows-1252 or Latin-1 twice.
                    if (text.contains("\u00c3\u0082") || text.contains("\u00c3\u0083") || text.contains("\u00c3\u201a")) broken.add(file.toString());
                }
            }
        }
        assertEquals(List.of(), broken);
    }
}
