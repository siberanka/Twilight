/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.conflicts;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.LinkOption;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.Arrays;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Set;
import java.util.zip.ZipEntry;
import java.util.zip.ZipFile;

/** Reads CraftEngine's extension identity and bounded Bedrock data. */
public final class CraftEngineExtension {
    private static final long MAX_FILE = 256L * 1024 * 1024;
    private static final int MAX_ENTRY = 16 * 1024 * 1024;
    private static final int MAX_KEYS = 200_000;
    private static final String ID = "craftengine";
    private static final String MAIN_SUFFIX = ".CraftEngineGeyserExtension";

    /** File-level availability of the extension. */
    public enum Presence { ABSENT, IDLE, ACTIVE, BROKEN }

    /** The data available to the conflict decision. */
    public record State(Presence presence, String version, String dataFileName, String dataSha256, int items, int blocks,
                        boolean displays, boolean clientPack, Set<String> itemKeys, Set<String> blockStates,
                        Set<String> displayKeys, String problem) {
        public State {
            // These come from files in Geyser's folder and end up in log lines.
            version = printable(version);
            dataFileName = printable(dataFileName);
            problem = printable(problem);
        }

        /** No matching extension was found. */
        public static State absent() {
            return new State(Presence.ABSENT, "", "", "", 0, 0, false, false, Set.of(), Set.of(), Set.of(), "");
        }
    }

    private CraftEngineExtension() {}

    /** Probes without letting malformed files interrupt startup. */
    public static State probe(Path geyserFolder, Boolean runtimeEnabled) {
        String version = "";
        String fileName = "craftengine.cedata";
        try {
            var info = GeyserFolder.describe(geyserFolder).stream()
                    .filter(i -> i.id().equals(ID) && i.main().endsWith(MAIN_SUFFIX)).findFirst();
            if (info.isEmpty()) return State.absent();
            version = info.get().version();
            Path folder = geyserFolder.resolve("extensions").resolve(ID);
            Path config = folder.resolve("config.yml");
            checkLinks(geyserFolder, config);
            if (Files.exists(config, LinkOption.NOFOLLOW_LINKS)) {
                if (!Files.isRegularFile(config, LinkOption.NOFOLLOW_LINKS) || Files.size(config) > 1_048_576) throw new IllegalArgumentException("invalid config.yml");
                var matcher = java.util.regex.Pattern.compile("(?m)^[ \\t]*data-file:[ \\t]*([^\\r\\n#]*)").matcher(Files.readString(config));
                if (matcher.find()) {
                    fileName = matcher.group(1).strip();
                    if (fileName.length() >= 2 && ((fileName.startsWith("'") && fileName.endsWith("'"))
                            || (fileName.startsWith("\"") && fileName.endsWith("\"")))) fileName = fileName.substring(1, fileName.length() - 1);
                }
            }
            if (!fileName.endsWith(".cedata") || fileName.contains("/") || fileName.contains("\\") || fileName.equals(".cedata")
                    || fileName.contains(":") || fileName.equals("..")) throw new IllegalArgumentException("invalid data-file");
            Path data = folder.resolve("data").resolve(fileName);
            checkLinks(geyserFolder, data);
            if (!Files.exists(data, LinkOption.NOFOLLOW_LINKS)) return empty(Presence.IDLE, version, fileName, "");
            if (!Files.isRegularFile(data, LinkOption.NOFOLLOW_LINKS) || Files.size(data) > MAX_FILE) throw new IllegalArgumentException("invalid or oversized data file");
            String fingerprint;
            try (InputStream in = Files.newInputStream(data, LinkOption.NOFOLLOW_LINKS)) {
                MessageDigest digest = MessageDigest.getInstance("SHA-256");
                byte[] buffer = new byte[8192];
                long total = 0;
                for (int n; (n = in.read(buffer)) != -1;) {
                    total += n;
                    if (total > MAX_FILE) throw new IllegalArgumentException("oversized data file");
                    digest.update(buffer, 0, n);
                }
                fingerprint = HexFormat.of().formatHex(digest.digest());
            }
            Set<String> items = new HashSet<>();
            Set<String> blocks = new HashSet<>();
            Set<String> displays = new HashSet<>();
            try (ZipFile zip = new ZipFile(data.toFile())) {
                var entries = zip.entries();
                Set<String> names = new HashSet<>();
                while (entries.hasMoreElements()) {
                    ZipEntry entry = entries.nextElement();
                    String name = entry.getName();
                    if (name.startsWith("/") || name.contains("\\") || Arrays.asList(name.split("/", -1)).contains("..")
                            || !names.add(name) || names.size() > MAX_KEYS)
                        throw new IllegalArgumentException("invalid or oversized ZIP entry");
                }
                JsonParser.parseString(new String(read(zip, "craftengine/fonts.json", true), StandardCharsets.UTF_8)).getAsJsonObject();
                JsonObject itemPlan = plan(zip, "craftengine/items.json", "craftengine:item_registration_plan");
                JsonObject blockPlan = plan(zip, "craftengine/blocks.json", "craftengine:block_registration_plan");
                if (itemPlan != null) items(itemPlan, items);
                if (blockPlan != null) blocks(blockPlan, blocks);
                byte[] model = read(zip, "craftengine/model_displays.json", false);
                if (model != null) displays(JsonParser.parseString(new String(model, StandardCharsets.UTF_8)).getAsJsonObject(), displays);
                byte[] expected = read(zip, "craftengine/client.sha256", true);
                String sha = new String(expected, StandardCharsets.UTF_8).strip();
                ZipEntry pack = zip.getEntry("client.mcpack");
                if (pack == null) throw new IllegalArgumentException("missing client.mcpack");
                MessageDigest packDigest = MessageDigest.getInstance("SHA-256");
                try (InputStream in = zip.getInputStream(pack)) {
                    byte[] buffer = new byte[8192];
                    long total = 0;
                    for (int n; (n = in.read(buffer)) != -1;) {
                        total += n;
                        if (total > MAX_FILE) throw new IllegalArgumentException("oversized client.mcpack");
                        packDigest.update(buffer, 0, n);
                    }
                }
                String actual = HexFormat.of().formatHex(packDigest.digest());
                if (!sha.matches("[0-9a-fA-F]{64}") || !actual.equalsIgnoreCase(sha)) throw new IllegalArgumentException("client pack checksum mismatch");
                if (Boolean.FALSE.equals(runtimeEnabled)) throw new IllegalArgumentException("extension is not enabled");
                return new State(Presence.ACTIVE, version, fileName, fingerprint, items.size(), blocks.size(),
                        model != null, true, Set.copyOf(items), Set.copyOf(blocks), Set.copyOf(displays), "");
            }
        } catch (Exception failure) {
            String problem = failure.getMessage();
            return empty(Presence.BROKEN, version, fileName, problem == null ? "unreadable data" : problem.substring(0, Math.min(problem.length(), 160)));
        }
    }

    /** Drops control characters and keeps at most 120 characters. */
    static String printable(String text) {
        if (text == null) return "";
        StringBuilder out = new StringBuilder(Math.min(text.length(), 121));
        for (int i = 0; i < text.length() && out.length() < 120; i++) {
            char c = text.charAt(i);
            if (c >= 0x20 && c != 0x7f && !(c >= 0x80 && c < 0xa0)) out.append(c);
        }
        return out.length() == 120 && text.length() > 120 ? out + "..." : out.toString();
    }

    private static State empty(Presence presence, String version, String file, String problem) {
        return new State(presence, version, file, "", 0, 0, false, false, Set.of(), Set.of(), Set.of(), problem);
    }

    private static void checkLinks(Path root, Path path) {
        Path current = root;
        if (Files.isSymbolicLink(current)) throw new IllegalArgumentException("symbolic link");
        for (Path part : root.relativize(path)) {
            current = current.resolve(part);
            if (Files.isSymbolicLink(current)) throw new IllegalArgumentException("symbolic link");
        }
    }

    private static byte[] read(ZipFile zip, String name, boolean required) throws java.io.IOException {
        ZipEntry entry = zip.getEntry(name);
        if (entry == null) {
            if (required) throw new IllegalArgumentException("missing " + name);
            return null;
        }
        try (InputStream in = zip.getInputStream(entry)) {
            byte[] data = in.readNBytes(MAX_ENTRY + 1);
            if (data.length > MAX_ENTRY) throw new IllegalArgumentException("oversized " + name);
            return data;
        }
    }

    private static JsonObject plan(ZipFile zip, String name, String kind) throws java.io.IOException {
        byte[] bytes = read(zip, name, false);
        if (bytes == null) return null;
        JsonObject plan = JsonParser.parseString(new String(bytes, StandardCharsets.UTF_8)).getAsJsonObject();
        if (!kind.equals(plan.get("kind").getAsString()) || plan.get("format_version").getAsInt() != 1)
            throw new IllegalArgumentException("invalid " + name + " plan");
        return plan;
    }

    private static void add(Set<String> keys, String value) {
        keys.add(value);
        if (keys.size() > MAX_KEYS) throw new IllegalArgumentException("too many keys");
    }

    private static void items(JsonObject plan, Set<String> keys) {
        for (JsonElement value : plan.getAsJsonArray("entries")) {
            JsonObject entry = value.getAsJsonObject();
            for (JsonElement variant : entry.getAsJsonArray("variants")) {
                JsonObject resources = variant.getAsJsonObject().getAsJsonObject("resources");
                if (resources != null && !resources.has("unsupported_reason") && resources.has("generated")
                        && resources.get("generated").getAsBoolean()) add(keys, entry.get("item_type").getAsString() + "|" + entry.get("model").getAsString());
            }
        }
    }

    private static void blocks(JsonObject plan, Set<String> keys) {
        if (plan.has("world_state_mappings")) {
            for (String state : plan.getAsJsonObject("world_state_mappings").keySet()) add(keys, blockKey(state));
        }
        for (String name : new String[]{"entries", "vanilla_overrides"}) {
            if (!plan.has(name)) continue;
            for (JsonElement value : plan.getAsJsonArray(name)) {
                JsonObject entry = value.getAsJsonObject();
                if (entry.has("java_state")) add(keys, blockKey(entry.get("java_state").getAsString()));
            }
        }
    }

    private static void displays(JsonObject data, Set<String> keys) {
        for (String name : new String[]{"items", "entity_items", "blocks"}) {
            if (data.has(name)) for (String key : data.getAsJsonObject(name).keySet()) add(keys, key);
        }
    }

    /** Sorts block properties into Twilight's canonical order. */
    public static String blockKey(String state) {
        int start = state.indexOf('[');
        if (start < 0 || !state.endsWith("]")) return state;
        String[] properties = state.substring(start + 1, state.length() - 1).split(",");
        Arrays.sort(properties);
        return state.substring(0, start + 1) + String.join(",", properties) + "]";
    }
}
