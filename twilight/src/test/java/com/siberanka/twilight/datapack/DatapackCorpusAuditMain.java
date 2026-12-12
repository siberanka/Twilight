/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.datapack;

import com.google.gson.GsonBuilder;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.zip.ZipFile;

/** Audits a directory of datapacks without modifying it. */
public final class DatapackCorpusAuditMain {
    private static final long LIMIT = 512L * 1024 * 1024;

    private DatapackCorpusAuditMain() {
    }

    /** Writes a report for the supplied corpus. */
    public static void main(String[] args) throws Exception {
        Path output = Path.of(args[0]).toAbsolutePath().normalize();
        Path corpus = Path.of(args[1]).toRealPath();
        Path ancestor = output.getParent();
        while (ancestor != null && !Files.exists(ancestor)) {
            ancestor = ancestor.getParent();
        }
        Path resolved = ancestor.toRealPath().resolve(ancestor.relativize(output)).normalize();
        if (output.startsWith(corpus) || resolved.startsWith(corpus)
                || (Files.exists(output) && output.toRealPath().startsWith(corpus))) {
            throw new IOException("Output must be outside the corpus");
        }
        List<Report> packs = new ArrayList<>();
        Totals totals = new Totals();
        String format = args.length > 2 ? args[2] : System.getProperty("twilight.audit.format");
        Integer targetFormat = format == null ? null : Integer.valueOf(format);
        try (var children = Files.list(corpus)) {
            for (Path path : children.sorted(Comparator.comparing(p -> p.getFileName().toString())).toList()) {
                if (Files.isSymbolicLink(path) || !(Files.isDirectory(path) ||
                        (Files.isRegularFile(path) && path.getFileName().toString().endsWith(".zip")))) {
                    continue;
                }
                Report report = audit(path, targetFormat);
                packs.add(report);
                totals.add(report);
            }
        }
        totals.problemKinds = top(totals.problemKinds);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("packs", packs);
        result.put("totals", totals);
        Files.createDirectories(output.getParent());
        Files.writeString(output, new GsonBuilder().serializeNulls().setPrettyPrinting().create().toJson(result), StandardCharsets.UTF_8);
        System.out.println("Audited " + packs.size() + " packs; errors: " + totals.errors);
    }

    private static Report audit(Path path, Integer targetFormat) {
        Report report = new Report();
        report.name = path.getFileName().toString();
        long start = System.nanoTime();
        try {
            Map<String, byte[]> files = new TreeMap<>();
            long[] bytes = {0};
            int[] count = {0};
            if (Files.isDirectory(path)) {
                report.sha256 = "folder";
                try (var walk = Files.walk(path)) {
                    for (Path file : walk.sorted().toList()) {
                        if (Files.isSymbolicLink(file)) {
                            throw new IOException("Symbolic link in pack");
                        }
                        if (Files.isRegularFile(file)) {
                            String name = path.relativize(file).toString().replace('\\', '/');
                            try (InputStream in = Files.newInputStream(file)) {
                                add(files, name, in, count, bytes);
                            }
                        }
                    }
                }
            } else {
                MessageDigest digest = MessageDigest.getInstance("SHA-256");
                try (InputStream in = Files.newInputStream(path)) {
                    byte[] buffer = new byte[8192];
                    int n;
                    while ((n = in.read(buffer)) != -1) {
                        digest.update(buffer, 0, n);
                    }
                }
                report.sha256 = HexFormat.of().formatHex(digest.digest());
                try (ZipFile zip = new ZipFile(path.toFile())) {
                    var entries = zip.entries();
                    while (entries.hasMoreElements()) {
                        var entry = entries.nextElement();
                        String name = entry.getName();
                        validate(name);
                        if (entry.isDirectory()) {
                            if (++count[0] > 50000) {
                                throw new IOException("Entry limit exceeded");
                            }
                            continue;
                        }
                        try (InputStream in = zip.getInputStream(entry)) {
                            add(files, name, in, count, bytes);
                        }
                    }
                }
            }
            String metadata = files.keySet().stream().filter(n -> n.equals("pack.mcmeta") || n.endsWith("/pack.mcmeta"))
                    .min(Comparator.comparingInt(String::length).thenComparing(Comparator.naturalOrder()))
                    .orElseThrow(() -> new IOException("Missing pack.mcmeta"));
            String prefix = metadata.substring(0, metadata.length() - "pack.mcmeta".length());
            Map<String, byte[]> rooted = new TreeMap<>();
            files.forEach((name, value) -> {
                if (name.startsWith(prefix)) {
                    rooted.put(name.substring(prefix.length()), value);
                }
            });
            JsonObject json = JsonParser.parseString(new String(rooted.get("pack.mcmeta"), StandardCharsets.UTF_8)).getAsJsonObject();
            JsonObject pack = json.getAsJsonObject("pack");
            if (pack != null && pack.has("pack_format")) {
                report.packFormat = pack.get("pack_format").getAsInt();
            } else if (pack != null && pack.has("min_format")) {
                var format = pack.get("min_format");
                report.packFormat = format.isJsonArray() ? format.getAsJsonArray().get(0).getAsInt() : format.getAsInt();
            }
            if (json.has("overlays") && json.getAsJsonObject("overlays").has("entries")) {
                var entries = json.getAsJsonObject("overlays").getAsJsonArray("entries");
                report.overlays = entries.size();
                int target = targetFormat == null ? report.packFormat : targetFormat;
                Map<String, byte[]> original = new TreeMap<>(rooted);
                for (JsonElement element : entries) {
                    JsonObject entry = element.getAsJsonObject();
                    String directory = entry.get("directory").getAsString();
                    if (!directory.matches("[a-zA-Z0-9_.-]+") || directory.equals(".") || directory.equals("..")) {
                        throw new IOException("Invalid overlay directory: " + directory);
                    }
                    int min;
                    int max;
                    if (entry.has("min_format") && entry.has("max_format")) {
                        min = major(entry.get("min_format"));
                        max = major(entry.get("max_format"));
                    } else {
                        JsonElement range = entry.get("formats");
                        if (range.isJsonObject()) {
                            min = major(range.getAsJsonObject().get("min_inclusive"));
                            max = major(range.getAsJsonObject().get("max_inclusive"));
                        } else if (range.isJsonArray()) {
                            min = major(range.getAsJsonArray().get(0));
                            max = major(range.getAsJsonArray().get(1));
                        } else {
                            min = major(range);
                            max = min;
                        }
                    }
                    if (min > max) {
                        throw new IOException("Reversed overlay range: " + directory);
                    }
                    if (target >= min && target <= max) {
                        report.activeOverlays++;
                        String overlayPrefix = directory + "/";
                        Map<String, byte[]> replacements = new TreeMap<>();
                        original.forEach((name, value) -> {
                            if (name.startsWith(overlayPrefix)) {
                                replacements.put(name.substring(overlayPrefix.length()), value);
                            }
                        });
                        rooted.putAll(replacements);
                    }
                }
            }
            DatapackScan.Source source = new DatapackScan.Source() {
                public List<String> paths() { return new ArrayList<>(rooted.keySet()); }
                public long size(String name) { return rooted.get(name).length; }
                public byte[] read(String name) { return rooted.get(name); }
            };
            DatapackScan.Result scan = DatapackScan.scan(source, targetFormat == null ? report.packFormat : targetFormat);
            report.functions = scan.counters().functions();
            report.commands = scan.counters().commands();
            report.structures = scan.counters().structures();
            report.items = scan.counters().items();
            report.problemsTotal = scan.counters().problemsTotal();
            report.withStorage = scan.counters().withStorage();
            report.withEntity = scan.counters().withEntity();
            report.withBlock = scan.counters().withBlock();
            TreeSet<String> models = new TreeSet<>();
            scan.items().forEach(item -> item.appearance().itemModel().filter(s -> !s.isEmpty()).ifPresent(models::add));
            report.distinctModels = models.size();
            report.models = models.stream().limit(50).toList();
            report.problems = scan.problems().size();
            for (String problem : scan.problems()) {
                int index = problem.lastIndexOf(": ");
                String kind = index < 0 ? problem : problem.substring(index + 2);
                report.problemKinds.merge(kind, 1, Integer::sum);
                List<String> samples = report.problemSamples.computeIfAbsent(kind, key -> new ArrayList<>());
                if (samples.size() < 5) {
                    samples.add(problem.substring(0, Math.min(problem.length(), 300)));
                }
            }
        } catch (Exception ex) {
            report.error = ex.getMessage() == null ? ex.toString() : ex.getMessage();
        }
        report.millis = (System.nanoTime() - start) / 1_000_000;
        return report;
    }

    private static int major(JsonElement value) {
        return value.isJsonArray() ? value.getAsJsonArray().get(0).getAsInt() : value.getAsInt();
    }

    private static void validate(String name) throws IOException {
        if (name.startsWith("/") || name.contains("\\") || name.matches("^[A-Za-z]:.*")) {
            throw new IOException("Invalid entry name: " + name);
        }
        for (String part : name.split("/")) {
            if (part.equals("..")) {
                throw new IOException("Invalid entry name: " + name);
            }
        }
    }

    private static void add(Map<String, byte[]> files, String name, InputStream in, int[] count, long[] bytes) throws IOException {
        validate(name);
        if (++count[0] > 50000) {
            throw new IOException("Entry limit exceeded");
        }
        ByteArrayOutputStream out = new ByteArrayOutputStream();
        byte[] buffer = new byte[8192];
        int n;
        while ((n = in.read(buffer)) != -1) {
            bytes[0] += n;
            if (bytes[0] > LIMIT) {
                throw new IOException("Byte limit exceeded");
            }
            out.write(buffer, 0, n);
        }
        if (files.putIfAbsent(name, out.toByteArray()) != null) {
            throw new IOException("Duplicate entry: " + name);
        }
    }

    private static Map<String, Integer> top(Map<String, Integer> kinds) {
        Map<String, Integer> result = new LinkedHashMap<>();
        kinds.entrySet().stream().sorted(Map.Entry.<String, Integer>comparingByValue().reversed()
                .thenComparing(Map.Entry.comparingByKey())).limit(100).forEach(e -> result.put(e.getKey(), e.getValue()));
        return result;
    }

    private static final class Report {
        String name;
        String sha256;
        int packFormat;
        int overlays;
        int activeOverlays;
        int problemsTotal;
        int withStorage;
        int withEntity;
        int withBlock;
        int functions;
        int commands;
        int structures;
        int items;
        int distinctModels;
        List<String> models = List.of();
        int problems;
        Map<String, Integer> problemKinds = new TreeMap<>();
        Map<String, List<String>> problemSamples = new TreeMap<>();
        String error;
        long millis;
    }

    private static final class Totals {
        int packs;
        int errors;
        long functions;
        long commands;
        long structures;
        long items;
        long problems;
        long problemsTotal;
        long withStorage;
        long withEntity;
        long withBlock;
        long activeOverlays;
        Map<String, Integer> problemKinds = new TreeMap<>();

        void add(Report report) {
            packs++;
            if (report.error != null) {
                errors++;
            }
            functions += report.functions;
            commands += report.commands;
            structures += report.structures;
            items += report.items;
            problems += report.problems;
            problemsTotal += report.problemsTotal;
            withStorage += report.withStorage;
            withEntity += report.withEntity;
            withBlock += report.withBlock;
            activeOverlays += report.activeOverlays;
            report.problemKinds.forEach((kind, count) -> problemKinds.merge(kind, count, Integer::sum));
            report.problemKinds = top(report.problemKinds);
        }
    }
}
