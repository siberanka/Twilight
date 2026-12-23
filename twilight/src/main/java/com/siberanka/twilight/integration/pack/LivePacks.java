/*
 * Copyright (c) 2026 siberanka.
 * Licensed under the Twilight License (PolyForm Noncommercial 1.0.0 with additional terms); see LICENSE.
 */
package com.siberanka.twilight.integration.pack;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.siberanka.twilight.integration.display.DisplayIndex;
import com.siberanka.twilight.integration.model.EntityModelCatalog;
import com.siberanka.twilight.integration.text.GeyserTextLayoutBridge;
import com.siberanka.twilight.host.HostedPackCodec;
import org.geysermc.geyser.api.connection.GeyserConnection;
import org.geysermc.geyser.api.event.EventRegistrar;
import org.geysermc.geyser.api.event.bedrock.SessionLoadResourcePacksEvent;
import org.geysermc.geyser.api.pack.PackCodec;
import org.geysermc.geyser.api.pack.PathPackCodec;
import org.geysermc.geyser.api.pack.ResourcePack;
import org.geysermc.geyser.api.pack.option.ResourcePackOption;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.nio.file.attribute.BasicFileAttributes;
import java.util.Collections;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.WeakHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.zip.ZipFile;

/**
 * Sends each Bedrock player the Twilight pack deployed when it joins, without Geyser reloading (which disconnects
 * every Bedrock player) or the server restarting.
 *
 * <p>Geyser reads its packs folder when it starts; a pack replaced afterwards would be sent with the size and hash
 * of the old file. Every deployment is therefore copied into an immutable snapshot, and a session whose Geyser
 * record is older gets the snapshot instead. The display variants and the text layout a session uses are those of
 * the pack it loaded, so new furniture and model variants show for players who join after the build. Item, block
 * and skull registrations still need Geyser's start (the deployment says when).
 */
public final class LivePacks implements AutoCloseable {
    /** Snapshots kept on disk: a session may still download one it was offered just before the next build. */
    private static final int KEEP = 3;
    private static final int MAX_MANIFEST_CHARS = 64 * 1024;

    private record FileStamp(Object key, long size, java.nio.file.attribute.FileTime modified) {
        static FileStamp read(Path file) throws IOException {
            var attributes = Files.readAttributes(file, BasicFileAttributes.class);
            return new FileStamp(attributes.fileKey(), attributes.size(), attributes.lastModifiedTime());
        }

        boolean matches(Path file) throws IOException {
            return equals(read(file));
        }
    }

    /** One pack file: what a session loads, its display variants and its text layout. */
    public static final class Snapshot {
        private final Path file;
        private final UUID uuid;
        private final int[] version;
        private final ResourcePack pack;
        private final DisplayIndex index;
        private final EntityModelCatalog models;
        private final FileStamp stamp;
        private volatile GeyserTextLayoutBridge.Layout layout;
        private volatile boolean layoutRead;

        private Snapshot(Path file, UUID uuid, int[] version, ResourcePack pack, DisplayIndex index,
                         EntityModelCatalog models, FileStamp stamp) {
            this.file = file;
            this.uuid = uuid;
            this.version = version;
            this.pack = pack;
            this.index = index;
            this.models = models;
            this.stamp = stamp;
        }

        public DisplayIndex index() {
            return index;
        }

        GeyserTextLayoutBridge.Layout layout() {
            if (!layoutRead) {
                synchronized (this) {
                    if (!layoutRead) {
                        try {
                            layout = GeyserTextLayoutBridge.readLayout(file);
                        } catch (IOException | RuntimeException unreadable) {
                            layout = null;
                        }
                        layoutRead = true;
                    }
                }
            }
            return layout;
        }

        boolean sameVersion(ResourcePack served) {
            var header = served.manifest().header();
            var other = header.version();
            return header.uuid().equals(uuid) && other.major() == version[0] && other.minor() == version[1]
                    && other.patch() == version[2];
        }

        boolean matchesFile(ResourcePack served) throws IOException {
            Path offered = sourceFile(served);
            return offered != null && sameVersion(served) && matchesFile(offered);
        }

        boolean matchesFile(Path offered) throws IOException {
            if (!stamp.matches(file)) return false;
            return Files.isSameFile(file, offered) || Files.mismatch(file, offered) == -1;
        }
    }

    private final Path deployed;
    private final Path store;
    private final Logger logger;
    private final EventRegistrar registrar;
    private final Snapshot startup;
    private final Map<GeyserConnection, Snapshot> sessions = Collections.synchronizedMap(new WeakHashMap<>());
    private volatile Snapshot current;
    private volatile List<Snapshot> offers;
    private Snapshot staged;
    private volatile boolean ordered;

    private LivePacks(Object owner, Path deployed, Path store, Snapshot startup, Logger logger) {
        this.deployed = deployed;
        this.store = store;
        this.startup = startup;
        this.current = startup;
        this.offers = startup == null ? List.of() : List.of(startup);
        this.logger = logger;
        this.registrar = EventRegistrar.of(owner);
    }

    /**
     * Starts with the pack Geyser loaded when it started ({@code deployed}, which may not exist yet).
     *
     * @param store a folder of Twilight's own for the snapshots
     */
    public static LivePacks start(Object owner, Path deployed, Path store, Logger logger) throws IOException {
        Snapshot startup = Files.isRegularFile(deployed) ? snapshot(deployed, store, logger) : null;
        LivePacks packs = new LivePacks(owner, deployed, store, startup, logger);
        com.siberanka.twilight.geyser.GeyserEvents.subscribe(packs.registrar, SessionLoadResourcePacksEvent.class, packs::load);
        packs.ordered = com.siberanka.twilight.geyser.GeyserEvents.subscribeLast(packs.registrar,
                SessionLoadResourcePacksEvent.class, packs::recordOffer);
        return packs;
    }

    /**
     * Copies the deployed pack into a snapshot that sessions joining from now on load. Call after every deployment
     * (off the server thread: the copy and the hash read the whole pack).
     */
    public synchronized void prepare() throws IOException {
        if (!Files.isRegularFile(deployed)) return;
        Snapshot next = snapshot(deployed, store, logger);
        current = next;
        staged = null;
        retire(next.file);
    }

    /** Takes the deployed pack without offering it yet; {@link #refreshed} starts to offer it. */
    public synchronized Object stage() throws IOException {
        if (!Files.isRegularFile(deployed)) return current;
        staged = snapshot(deployed, store, logger);
        return staged;
    }

    /** The pack associated with a refresh request. */
    public Object refreshing() {
        return current;
    }

    /** Retains a pack Geyser may offer after publishing a refresh. */
    public synchronized void refreshed(Object snapshot) {
        if (!(snapshot instanceof Snapshot offer)) return;
        if (offer == staged) {
            current = offer;
            staged = null;
        }
        var next = new java.util.ArrayList<>(offers);
        next.remove(offer);
        next.add(offer);
        while (next.size() > 3) next.remove(0);
        offers = List.copyOf(next);
    }

    private static Snapshot snapshot(Path deployed, Path store, Logger logger) throws IOException {
        Files.createDirectories(store);
        Path temporary = Files.createTempFile(store, "incoming-", ".tmp");
        Path target = store.resolve("twilight-" + UUID.randomUUID() + ".zip");
        try {
            FileStamp before = FileStamp.read(deployed);
            Files.copy(deployed, temporary, StandardCopyOption.REPLACE_EXISTING);
            if (!before.matches(deployed)) throw new IOException("The deployed Twilight pack changed during copying");
            Snapshot probe = read(temporary, logger);
            try {
                Files.move(temporary, target, StandardCopyOption.ATOMIC_MOVE);
            } catch (AtomicMoveNotSupportedException unsupported) {
                Files.move(temporary, target);
            }
            ResourcePack pack = ResourcePack.create(PackCodec.path(target));
            // Hash and size now, before a session needs them.
            pack.codec().sha256();
            pack.codec().size();
            return new Snapshot(target, probe.uuid, probe.version, pack, probe.index, probe.models, FileStamp.read(target));
        } catch (IOException | RuntimeException | LinkageError failed) {
            try { Files.deleteIfExists(target); }
            catch (IOException cleanup) { failed.addSuppressed(cleanup); }
            throw failed;
        } finally {
            Files.deleteIfExists(temporary);
        }
    }

    /** The pack a session loaded; the one Geyser started with for sessions that joined before this listened. */
    public Snapshot of(GeyserConnection session) {
        Snapshot found = session == null ? null : sessions.get(session);
        return found != null ? found : startup != null ? startup : current;
    }

    /** The display variants of a session's pack (empty when there is none). */
    public DisplayIndex index(GeyserConnection session) {
        Snapshot snapshot = of(session);
        return snapshot == null ? DisplayIndex.EMPTY : snapshot.index();
    }

    public EntityModelCatalog startupModels() {
        return startup == null ? EntityModelCatalog.EMPTY : startup.models;
    }

    public boolean tracksEntityPacks() {
        return ordered;
    }

    public boolean hasCurrentModel(EntityModelCatalog.Model model, boolean waitForDeployment) {
        Snapshot latest = current;
        return latest != null && (!waitForDeployment || latest != startup) && latest.models.supports(model);
    }

    /** Entity swaps require a pack known to have been offered to this specific session. */
    public boolean hasModel(GeyserConnection session, EntityModelCatalog.Model model) {
        Snapshot offered = sessions.get(session);
        return ordered && offered != null && offered.models.supports(model);
    }

    /** The text layout of the pack each session loaded. */
    public GeyserTextLayoutBridge.LayoutSource layouts() {
        return new GeyserTextLayoutBridge.LayoutSource() {
            @Override public void refresh() {
                // Every snapshot reads its own layout once; nothing changes in place.
            }

            @Override public GeyserTextLayoutBridge.Layout layout(org.geysermc.geyser.session.GeyserSession session) {
                Snapshot snapshot = of(session);
                return snapshot == null ? null : snapshot.layout();
            }

            @Override public String describe() {
                Snapshot snapshot = current;
                GeyserTextLayoutBridge.Layout layout = snapshot == null ? null : snapshot.layout();
                return layout == null ? "idle: the served pack has no layout table" : layout.table().entryCount() + " font entries";
            }
        };
    }

    private void load(SessionLoadResourcePacksEvent event) {
        try {
            Snapshot latest = current;
            if (latest == null) return;
            ResourcePack served = null;
            for (ResourcePack pack : event.resourcePacks()) {
                if (pack.uuid().equals(latest.uuid)) served = pack;
            }
            if (served != null && latest.pack != null) {
                Path source = sourceFile(served);
                boolean replace = false;
                for (Snapshot offer : offers) {
                    if (source != null && offer.sameVersion(served) && replaceStartupOffer(deployed, source, offer, latest)) {
                        replace = true;
                        break;
                    }
                }
                if (replace) {
                    ResourcePackOption<?>[] options = event.options(served.uuid()).toArray(ResourcePackOption<?>[]::new);
                    event.unregister(served.uuid());
                    try {
                        event.register(latest.pack, options);
                    } catch (RuntimeException | LinkageError failed) {
                        event.register(served, options);
                        throw failed;
                    }
                }
            }
        } catch (IOException | RuntimeException | LinkageError failure) {
            // Geyser then sends what it loaded at start, as without this listener.
            logger.log(Level.WARNING, "Could not offer the current Twilight pack to a Bedrock player", failure);
        }
    }

    static boolean replaceStartupOffer(Path deployed, Path offered, Snapshot startup, Snapshot latest) throws IOException {
        // Geyser still holds the original manifest even when the file at its registered path was replaced.
        if (offered.toAbsolutePath().normalize().equals(deployed.toAbsolutePath().normalize())) return true;
        return !java.util.Arrays.equals(startup.version, latest.version) && startup.matchesFile(offered);
    }

    private void recordOffer(SessionLoadResourcePacksEvent event) {
        Snapshot latest = current;
        if (latest == null) return;
        try {
            for (ResourcePack pack : event.resourcePacks()) {
                if (latest.matchesFile(pack)) {
                    sessions.put(event.connection(), latest);
                    return;
                }
                for (Snapshot offer : offers) {
                    if (offer != latest && offer.matchesFile(pack)) {
                        sessions.put(event.connection(), offer);
                        return;
                    }
                }
            }
        } catch (IOException | RuntimeException | LinkageError failure) {
            logger.log(Level.FINE, "Could not verify the Twilight pack offered to a Bedrock player", failure);
        }
    }

    private static Path sourceFile(ResourcePack pack) {
        var codec = pack.codec();
        if (codec instanceof PathPackCodec file) return file.path();
        if (codec instanceof HostedPackCodec hosted) return hosted.sourceFile();
        return null;
    }

    private void retire(Path keep) {
        try (var files = Files.list(store)) {
            List<Path> snapshots = files.filter(path -> path.getFileName().toString().startsWith("twilight-")
                            && path.getFileName().toString().endsWith(".zip"))
                    .sorted(Comparator.comparing(LivePacks::modified).reversed()).toList();
            for (int i = KEEP; i < snapshots.size(); i++) {
                Path file = snapshots.get(i);
                if (file.equals(keep) || staged != null && file.equals(staged.file) || startup != null && file.equals(startup.file)
                        || offers.stream().anyMatch(offer -> offer.file.equals(file))) continue;
                synchronized (sessions) {
                    if (sessions.values().stream().anyMatch(offer -> offer.file.equals(file))) continue;
                }
                try {
                    Files.deleteIfExists(snapshots.get(i));
                } catch (IOException inUse) {
                    // A download still reads it; the next build removes it.
                }
            }
        } catch (IOException ignored) {
            // Old snapshots only take space.
        }
    }

    private static long modified(Path path) {
        try {
            return Files.getLastModifiedTime(path).toMillis();
        } catch (IOException gone) {
            return 0;
        }
    }

    /** The manifest identity and display variants of a pack Twilight built. */
    static Snapshot read(Path file, Logger logger) throws IOException {
        FileStamp before = FileStamp.read(file);
        UUID uuid;
        int[] version = new int[3];
        try (ZipFile zip = new ZipFile(file.toFile())) {
            var entry = zip.getEntry("manifest.json");
            if (entry == null || entry.getSize() > MAX_MANIFEST_CHARS) throw new IOException("The Twilight pack has no readable manifest");
            JsonObject header;
            try (Reader reader = new InputStreamReader(zip.getInputStream(entry), StandardCharsets.UTF_8)) {
                header = JsonParser.parseReader(reader).getAsJsonObject().getAsJsonObject("header");
            }
            uuid = UUID.fromString(header.get("uuid").getAsString());
            var numbers = header.getAsJsonArray("version");
            for (int i = 0; i < 3; i++) version[i] = numbers.get(i).getAsInt();
        } catch (RuntimeException malformed) {
            throw new IOException("The Twilight pack manifest is malformed", malformed);
        }
        EntityModelCatalog models;
        try {
            models = EntityModelCatalog.read(file);
        } catch (IOException unreadable) {
            logger.warning("Could not read entity models from the Twilight pack: " + unreadable.getMessage());
            models = EntityModelCatalog.EMPTY;
        }
        DisplayIndex displays = DisplayIndex.read(file);
        if (!before.matches(file)) throw new IOException("The Twilight pack changed while reading it");
        return new Snapshot(file, uuid, version, null, displays, models, before);
    }

    @Override
    public void close() {
        com.siberanka.twilight.geyser.GeyserEvents.unregisterAll(registrar);
        sessions.clear();
    }
}
