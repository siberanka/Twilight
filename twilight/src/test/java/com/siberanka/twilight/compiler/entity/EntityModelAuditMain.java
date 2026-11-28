/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.compiler.entity;

import java.nio.file.Files;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.Map;

/** Measures the entity converter on real servers' models, read-only: {@code auditEntityModels -Ptwilight.audit.roots=<dir>,<dir>}. */
public final class EntityModelAuditMain {
    private EntityModelAuditMain() {}

    public static void main(String[] args) throws Exception {
        Path output = Path.of(args[0]);
        Map<String, byte[]> sources = new LinkedHashMap<>();
        for (int i = 1; i < args.length; i++) {
            Path root = Path.of(args[i]);
            try (var walk = Files.walk(root)) {
                for (Path file : walk.filter(p -> p.toString().endsWith(".bbmodel")).toList()) {
                    sources.put(root.getFileName() + "/" + root.relativize(file).toString().replace(java.io.File.separatorChar, '/'), Files.readAllBytes(file));
                }
            }
        }
        long start = System.nanoTime();
        EntityModels.Output result = EntityModels.build("audit", sources);
        long millis = (System.nanoTime() - start) / 1_000_000;
        long packBytes = result.files().values().stream().mapToLong(b -> b.length).sum();
        EntityModels.Summary s = result.summary();
        long dropped = s.notices().stream().filter(n -> n.contains("dropped:")).count();
        long notExported = s.notices().stream().filter(n -> n.contains("not exported")).count();
        int maxProperties = 0;
        for (var model : result.manifest().getAsJsonArray("models")) {
            var o = model.getAsJsonObject();
            if (o.has("properties")) maxProperties = Math.max(maxProperties, o.getAsJsonArray("properties").size());
        }
        String text = "dropped animations " + dropped + ", skipped unexported bones " + notExported + ", most properties " + maxProperties + " | " + s.line() + "\nbones " + s.bones() + ", animations " + s.animations() + ", resource bytes " + packBytes
                + ", converted in " + millis + " ms\nreasons " + s.reasons() + "\n";
        Files.writeString(output, text);
        // The converted resources (for a live render check) and the manifest next to the report.
        Path pack = output.resolveSibling("entity-pack");
        for (var file : result.files().entrySet()) {
            Path target = pack.resolve(file.getKey());
            Files.createDirectories(target.getParent());
            Files.write(target, file.getValue());
        }
        System.out.print(text);
    }
}
