/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.datapack;

import java.io.ByteArrayOutputStream;
import java.io.DataOutputStream;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.zip.GZIPOutputStream;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class DatapackRobustnessTest {
    private static final String ALPHABET = "{}[]:;,\"'\\ bslfdBIL0123456789.-+eE!=~minecraft_stick";

    private static void parse(String text) {
        try { SnbtParser.parse(text); } catch (SnbtException expected) { }
        try { SnbtParser.parsePrefix(text, 0); } catch (SnbtException expected) { }
        try { ItemStackParser.parse(text, 0); } catch (SnbtException expected) { }
    }

    @Test void randomSnbtAndItemStacks() {
        assertTimeoutPreemptively(Duration.ofSeconds(20), () -> {
            Random random = new Random(101);
            for (int i = 0; i < 5000; i++) {
                StringBuilder text = new StringBuilder();
                int length = random.nextInt(201);
                for (int j = 0; j < length; j++) text.append(ALPHABET.charAt(random.nextInt(ALPHABET.length())));
                parse(text.toString());
            }
        });
    }

    @Test void mutatedValidSnbt() {
        assertTimeoutPreemptively(Duration.ofSeconds(20), () -> {
            Random random = new Random(102);
            String[] literals = {"{}", "[]", "1", "1b", "1.5d", "\"hello\"", "{a:1}", "[1,2]", "[B;1b]", "{a:[{b:2}]}"};
            for (String literal : literals) {
                for (int i = 0; i < 2000; i++) {
                    StringBuilder text = new StringBuilder(literal);
                    int operation = random.nextInt(3);
                    int index = random.nextInt(text.length() + (operation == 0 ? 1 : 0));
                    char c = ALPHABET.charAt(random.nextInt(ALPHABET.length()));
                    if (operation == 0) text.insert(index, c);
                    else if (operation == 1) text.deleteCharAt(index);
                    else text.setCharAt(index, c);
                    parse(text.toString());
                }
            }
        });
    }

    @Test void deepNesting() {
        assertTimeoutPreemptively(Duration.ofSeconds(5), () -> {
            assertThrows(SnbtException.class, () -> SnbtParser.parse("[".repeat(100_000)));
            assertThrows(SnbtException.class, () -> SnbtParser.parse("{a:".repeat(100_000)));
        });
    }

    private static byte[] gzip(byte[] bytes) throws IOException {
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        try (GZIPOutputStream gzip = new GZIPOutputStream(out)) { gzip.write(bytes); }
        return out.toByteArray();
    }

    @Test void randomBinaryNbt() {
        assertTimeoutPreemptively(Duration.ofSeconds(20), () -> {
            Random random = new Random(103);
            for (int i = 0; i < 3000; i++) {
                byte[] bytes = new byte[i % 2 == 0 ? 3 + random.nextInt(510) : random.nextInt(513)];
                random.nextBytes(bytes);
                if (i % 2 == 0) { bytes[0] = 10; bytes[1] = 0; bytes[2] = 0; }
                if (i % 2 != 0) bytes = gzip(bytes);
                try { BinaryNbt.read(bytes); } catch (IOException expected) { }
            }
        });
    }

    @Test void randomCommands() {
        assertTimeoutPreemptively(Duration.ofSeconds(20), () -> {
            Random random = new Random(104);
            String[] tokens = {"give", "item", "loot", "function", "schedule", "summon", "setblock", "fill", "data", "merge", "modify", "storage", "set", "value", "with", "execute", "run", "as", "at", "if", "@s", "@a[tag=x]", "~", "~1", "^", "{}", "{a:1}", "[B;1b]", "\"s\"", "'s'", "$(x)", "#demo:t", "demo:f", "minecraft:stick[item_model=\"a:b\"]"};
            for (int i = 0; i < 5000; i++) {
                List<String> line = new ArrayList<>();
                int count = 1 + random.nextInt(12);
                for (int j = 0; j < count; j++) line.add(tokens[random.nextInt(tokens.length)]);
                String command = String.join(" ", line);
                CommandScanner.scan(command);
                CommandScanner.problems(command);
                FunctionLines.runTarget(command);
            }
        });
    }

    private static DatapackScan.Source source() throws IOException {
        Map<String, byte[]> files = new LinkedHashMap<>();
        for (int i = 0; i < 300; i++) {
            String text = "function demo:f" + ((i + 1) % 300) + " {x:\"v\"}\n$function demo:f" + i + " {x:\"$(x)a\"}\n";
            files.put("data/demo/function/f" + i + ".mcfunction", text.getBytes(StandardCharsets.UTF_8));
        }
        files.put("data/demo/tags/function/a.json", "{\"values\":[\"#demo:b\"]}".getBytes(StandardCharsets.UTF_8));
        files.put("data/demo/tags/function/b.json", "{\"values\":[\"#demo:a\"]}".getBytes(StandardCharsets.UTF_8));
        files.put("data/demo/function/long.mcfunction", "say x\n".repeat(70_000).getBytes(StandardCharsets.UTF_8));
        byte[] randomBytes = new byte[512];
        new Random(105).nextBytes(randomBytes);
        files.put("data/demo/structure/random.nbt", randomBytes);
        ByteArrayOutputStream bytes = new ByteArrayOutputStream();
        try (DataOutputStream out = new DataOutputStream(bytes)) {
            out.writeByte(10); out.writeUTF("");
            out.writeByte(9); out.writeUTF("blocks"); out.writeByte(10); out.writeInt(1);
            out.writeByte(10); out.writeUTF("nbt");
            out.writeByte(9); out.writeUTF("deep");
            for (int i = 0; i < 2000; i++) { out.writeByte(9); out.writeInt(1); }
            out.writeByte(1); out.writeInt(0);
            out.writeByte(0); out.writeByte(0); out.writeByte(0);
        }
        files.put("data/demo/structure/deep.nbt", gzip(bytes.toByteArray()));
        return new DatapackScan.Source() {
            public List<String> paths() { return new ArrayList<>(files.keySet()); }
            public long size(String path) { return files.get(path).length; }
            public byte[] read(String path) { return files.get(path); }
        };
    }

    @Test void hostileDatapack() {
        assertTimeoutPreemptively(Duration.ofSeconds(60), () -> {
            DatapackScan.Result result = DatapackScan.scan(source(), 48);
            assertTrue(result.problems().size() <= 1001);
        });
    }

    @Test void deterministic() {
        assertTimeoutPreemptively(Duration.ofSeconds(60), () -> {
            DatapackScan.Source input = source();
            DatapackScan.Result first = DatapackScan.scan(input, 48);
            DatapackScan.Result second = DatapackScan.scan(input, 48);
            assertEquals(first.items(), second.items());
            assertEquals(first.problems(), second.problems());
        });
    }
}
