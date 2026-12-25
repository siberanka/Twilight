/*
 * Copyright (c) 2026 siberanka.
 * Licensed under the Twilight License (PolyForm Noncommercial 1.0.0 with additional terms); see LICENSE.
 */
package com.siberanka.twilight.proxy;

import com.siberanka.twilight.integration.model.EntityModelBridge;
import com.siberanka.twilight.integration.model.EntityModelCatalog;
import com.siberanka.twilight.integration.model.ModelFrame;
import com.siberanka.twilight.integration.model.ModelWire;
import com.siberanka.twilight.protocol.PackChannel;
import org.geysermc.geyser.api.GeyserApi;
import org.geysermc.geyser.api.connection.GeyserConnection;

import java.io.IOException;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Logger;

/**
 * Entity render mode on the proxy's Geyser. Backends with Twilight send which of their Java entities carry which model, and the
 * model's state, over the signed plugin channel ({@code MODEL_STATE}); this class applies it through the same
 * {@link EntityModelBridge} a Geyser on a backend uses, scoped by backend. Definitions come from the pool of the backends' packs
 * ({@link ModelPool}) and are registered when Geyser starts; a model the proxy cannot show for a viewer (definition missing
 * until a restart, unknown backend, session pack without the model, over budget) is refused with a reason and stays in display
 * mode, which the proxy's display bridge draws. The proxy tells each backend which Bedrock players can see entity models there
 * ({@code VIEWERS}) and which ids it can show ({@code MODEL_READY}), so backends send nothing for models and viewers it cannot use.
 */
final class ProxyModels implements AutoCloseable {
    /** What the proxy offers this class. */
    interface Host {
        /** Every pack the proxy knows, by server name (or file name before the servers are known). */
        Map<String, Path> packs();

        Optional<Path> pack(String server);

        Optional<Path> sessionPack(String xuid);

        Optional<String> currentServer(UUID player);

        boolean send(String server, byte[] message);

        List<PackChannel.Key> keys();

        default PackChannel.Key keyFor(String server) {
            List<PackChannel.Key> current = keys();
            return current.isEmpty() ? null : current.getFirst();
        }

        Path dataDirectory();

        void info(String message);

        void warn(String message);
    }

    private static final long VIEWERS_REFRESH_MILLIS = 30_000, READY_REFRESH_MILLIS = 60_000, IDLE_CLEAR_MILLIS = 10_000;
    private static final int MAX_CATALOGS = 64;

    private final Host host;
    private final Path poolFile;
    private final EntityModelBridge bridge;
    private final ModelMirror mirror;
    private final SessionScope sessions;
    private final boolean late;
    private final Set<String> reported = ConcurrentHashMap.newKeySet();
    private final Map<Path, Cached> catalogs = new ConcurrentHashMap<>();
    private final Map<String, Long> idleSince = new HashMap<>();
    private final Map<String, Sent> viewersSent = new HashMap<>();
    private final Map<String, Sent> readySent = new HashMap<>();
    private volatile ModelPool.Merged current = ModelPool.Merged.EMPTY;
    private volatile Set<String> registered = Set.of();
    private volatile String registeredSignature = ModelPool.signatureOf(EntityModelCatalog.EMPTY);
    private boolean defined;
    private ModelPool.Merged pending;
    private final com.siberanka.twilight.geyser.RuntimeContent.Part content = new com.siberanka.twilight.geyser.RuntimeContent.Part() {
        @Override public void commit() {
            synchronized (ProxyModels.this) {
                if (pending != null) publish(pending);
                pending = null;
            }
        }

        @Override public void rollback() {
            synchronized (ProxyModels.this) {
                pending = null;
            }
        }
    };

    com.siberanka.twilight.geyser.RuntimeContent.Part content() {
        return content;
    }
    private volatile Map<String, List<UUID>> viewers = Map.of();
    private volatile long rejected, revisions, cleared, sentViewers, sentReady, reaped;
    private volatile boolean reportedConflicts;
    private String reportedRestart;

    private record Cached(long size, long modified, EntityModelCatalog catalog) {}

    private record Sent(String what, long time) {}

    private ProxyModels(Object owner, Host host, Logger logger, boolean late, boolean renderEntities) {
        this.host = host;
        this.late = late;
        this.poolFile = host.dataDirectory().resolve(ModelPool.FILE);
        this.sessions = new SessionScope();
        this.bridge = new EntityModelBridge(owner, EntityModelCatalog.EMPTY, logger, sessions, renderEntities ? this::define : null);
        this.mirror = new ModelMirror(new BridgeTarget(), id -> bridge.catalog().byId(id), this::refuse, this::refused, System::currentTimeMillis);
    }

    /**
     * Subscribes to Geyser's entity definitions. {@code late}: Geyser has probably defined its entities already (twilight-proxy
     * attached after it started), so the definitions can only come with the next start.
     */
    static ProxyModels create(Object owner, Host host, Logger logger, boolean late) {
        return create(owner, host, logger, late, true);
    }

    static ProxyModels create(Object owner, Host host, Logger logger, boolean late, boolean renderEntities) {
        return new ProxyModels(owner, host, logger, late, renderEntities);
    }

    // ---- the pool ----

    /** The pool to register: the servers' packs, else the one persisted by the last run. */
    private synchronized EntityModelCatalog define() {
        ModelPool.Merged merged = poolNow();
        if (merged.catalog().isEmpty()) {
            EntityModelCatalog persisted = ModelPool.read(poolFile);
            if (!persisted.isEmpty()) merged = new ModelPool.Merged(persisted, Map.of(), List.of());
        }
        current = merged;
        if (defined) pending = merged;
        else {
            defined = true;
            publish(merged);
        }
        report(merged);
        host.info("Entity models: registering " + merged.catalog().models().size() + " model definition(s) with Geyser.");
        return merged.catalog();
    }

    private void publish(ModelPool.Merged merged) {
        registered = Set.copyOf(merged.catalog().models().keySet());
        registeredSignature = merged.signature();
        persist(merged);
    }

    private void persist(ModelPool.Merged merged) {
        try {
            ModelPool.write(poolFile, merged.catalog());
        } catch (IOException failure) {
            host.warn("Could not write " + ModelPool.FILE + ": " + failure.getMessage());
        }
    }

    private void report(ModelPool.Merged merged) {
        if (!merged.conflicts().isEmpty() && !reportedConflicts) {
            reportedConflicts = true;
            host.warn(merged.conflicts().size() + " model id(s) are described differently by two servers' packs and are not registered "
                    + "(both stay in display mode): " + merged.conflicts().stream().limit(5).toList());
        }
    }

    private ModelPool.Merged poolNow() {
        Map<String, EntityModelCatalog> servers = new TreeMap<>();
        for (Map.Entry<String, Path> pack : host.packs().entrySet()) {
            EntityModelCatalog catalog = catalog(pack.getValue());
            if (!catalog.isEmpty()) servers.put(pack.getKey(), catalog);
        }
        return ModelPool.merge(servers);
    }

    private EntityModelCatalog catalog(Path pack) {
        try {
            long size = java.nio.file.Files.size(pack), modified = java.nio.file.Files.getLastModifiedTime(pack).toMillis();
            Cached known = catalogs.get(pack);
            if (known != null && known.size == size && known.modified == modified) return known.catalog;
            EntityModelCatalog read = EntityModelCatalog.read(pack);
            if (catalogs.size() >= MAX_CATALOGS) catalogs.clear();
            catalogs.put(pack, new Cached(size, modified, read));
            return read;
        } catch (IOException | RuntimeException unreadable) {
            return EntityModelCatalog.EMPTY;
        }
    }

    /**
     * A pack changed. Returns what a restart would bring when Geyser already registered other definitions, else null. Definitions
     * can only be registered when Geyser starts, like items.
     */
    synchronized String packsChanged() {
        String text = missing();
        if (text != null) warnRestart();
        return text;
    }

    /** What Geyser has not registered yet, without a warning; null when nothing is missing. */
    synchronized String missing() {
        ModelPool.Merged now = poolNow();
        if (now.catalog().isEmpty() && !current.catalog().isEmpty()) return null; // packs not loaded yet: keep the persisted pool
        current = now;
        report(now);
        if (!ModelPool.restartNeeded(registeredSignature, now, bridge.fired() || late)) return null;
        persist(now);
        return now.catalog().models().size() + " entity model definition(s)";
    }

    /** Says once per change that the models need a restart. */
    synchronized void warnRestart() {
        ModelPool.Merged now = current;
        String text = now.catalog().models().size() + " entity model definition(s)";
        if (!now.signature().equals(reportedRestart)) {
            reportedRestart = now.signature();
            host.warn("Entity models changed (" + text + "). Geyser registers model entities when it starts: restart the proxy; "
                    + "until then the new or changed models stay in display mode.");
        }
    }

    /** Whether entity models can be shown at all: Geyser registered at least one definition. */
    boolean active() {
        return bridge.defined();
    }

    // ---- sessions ----

    private final class SessionScope implements EntityModelBridge.Scoping {
        private final Map<Path, EntityModelCatalog> sessionCatalogs = new ConcurrentHashMap<>();

        @Override public String scope(GeyserConnection connection) {
            UUID player = connection.javaUuid();
            if (player == null) return null;
            return host.currentServer(player).map(name -> name.toLowerCase(Locale.ROOT)).orElse(null);
        }

        @Override public boolean usable(GeyserConnection connection, String modelId) {
            return sessionCatalog(connection).supports(bridge.catalog().byId(modelId));
        }

        EntityModelCatalog sessionCatalog(GeyserConnection connection) {
            String xuid = connection.xuid();
            if (xuid == null || xuid.isEmpty()) return EntityModelCatalog.EMPTY;
            Optional<Path> pack = host.sessionPack(xuid);
            if (pack.isEmpty()) return EntityModelCatalog.EMPTY;
            EntityModelCatalog known = sessionCatalogs.get(pack.get());
            if (known != null) return known;
            EntityModelCatalog read = catalog(pack.get());
            if (sessionCatalogs.size() >= MAX_CATALOGS) sessionCatalogs.clear();
            sessionCatalogs.put(pack.get(), read);
            return read;
        }
    }

    /** The session changed server or left: the model entities it had are gone with its world. */
    void switched(UUID player) {
        try {
            GeyserConnection connection = GeyserApi.api().connectionByUuid(player);
            if (connection == null) return;
            bridge.sessionChanged(connection);
            reaped += bridge.reap();
        } catch (RuntimeException | LinkageError unavailable) {
            // Geyser is stopping.
        }
    }

    // ---- messages from backends ----

    boolean admitState(String server, int bytes) {
        return viewers.containsKey(server.toLowerCase(Locale.ROOT)) && mirror.admitBytes(server, bytes);
    }

    /** A verified-or-not message: returns whether it was accepted (false: rejected, counted). */
    void onState(String server, PackChannel.ModelState state) {
        ModelWire.State decoded = ModelWire.decodeState(state.body());
        if (decoded == null) {
            rejected++;
            if (reported.add("malformed:" + server)) {
                host.warn("Rejected a malformed or incompatible entity model message from " + server
                        + " (model protocol " + ModelWire.STATE_VERSION + "; are Twilight and twilight-proxy on the same version?). Logged once per server.");
            }
            return;
        }
        // Replays, older revisions and deltas that wait for their baseline are ignored silently; only the rate limit is news.
        if (mirror.applyState(server, decoded, state.time()) == ModelMirror.Outcome.RATE_LIMITED && reported.add("rate:" + server)) {
            host.warn("Entity model updates from " + server + " exceeded the proxy's rate limit and were dropped; the next full resend repairs the state. Logged once per server.");
        }
    }

    /** A message on the channel did not verify (unsigned, stale, wrong key or malformed): counted, logged once. */
    void rejected(String server) {
        rejected++;
        if (reported.add("unsigned:" + server)) {
            host.warn("Rejected an unsigned, stale or malformed twilight:proxy message from " + server
                    + " (wrong shared secret, clocks apart by more than 2 minutes, or someone else sending). Logged once per server.");
        }
    }

    private String refuse(String modelId) {
        if (!bridge.defined()) return "proxy-not-restarted";
        if (bridge.has(modelId) && current.catalog().models().containsKey(modelId)) return null;
        return current.catalog().models().containsKey(modelId) ? "needs-restart" : "unknown-model";
    }

    private void refused(ModelMirror.Refusal refusal) {
        if (reported.add("refused:" + refusal.reason() + ":" + refusal.server())) {
            String text = switch (refusal.reason()) {
                case "proxy-not-restarted" -> "this proxy's Geyser started without entity model definitions (restart the proxy once their packs are known)";
                case "needs-restart" -> "its definition is not registered with Geyser yet (restart the proxy)";
                case "over-budget" -> "this server has more model entities than the proxy shows as entities (" + ModelMirror.MAX_MARKS_PER_SERVER + ")";
                case "bone-budget" -> "this server reached the proxy's limit for model bone links";
                default -> "the proxy has no definition for it (its pack is not known here)";
            };
            host.info("Entity models: " + refusal.server() + "'s model " + refusal.modelId() + " stays in display mode: " + text + ". Logged once per reason and server.");
        }
    }

    // ---- sweep (every few seconds) ----

    /** Tells backends who can see entity models and what the proxy can show; clears the state of backends nobody watches. */
    void sweep() {
        long now = System.currentTimeMillis();
        Map<String, List<UUID>> found = new TreeMap<>();
        try {
            for (GeyserConnection connection : GeyserApi.api().onlineConnections()) {
                UUID player = connection.javaUuid();
                String scope = sessions.scope(connection);
                if (player == null || scope == null) continue;
                found.computeIfAbsent(scope, s -> new ArrayList<>()).add(player);
            }
        } catch (RuntimeException | LinkageError unavailable) {
            return;
        }
        found.values().forEach(list -> list.sort(null));
        viewers = found;
        List<PackChannel.Key> keys = host.keys();
        synchronized (this) {
            Set<String> servers = new TreeSet<>(found.keySet());
            servers.addAll(viewersSent.keySet());
            for (String server : servers) {
                List<UUID> list = found.getOrDefault(server, List.of());
                Sent last = viewersSent.get(server);
                String text = list.toString();
                boolean changed = last == null || !last.what.equals(text);
                if (changed || now - last.time >= VIEWERS_REFRESH_MILLIS) {
                    if (list.isEmpty() && last != null && last.what.equals("[]")) {
                        viewersSent.remove(server);
                    } else {
                        long signedAt = last == null ? now : Math.max(now, last.time + 1);
                        PackChannel.Key signer = host.keyFor(server);
                        if (signer != null && host.send(server, PackChannel.viewers(signer, signedAt,
                                list.subList(0, Math.min(list.size(), PackChannel.MAX_VIEWERS))))) {
                            viewersSent.put(server, new Sent(text, signedAt));
                            sentViewers++;
                        } else if (list.isEmpty()) {
                            viewersSent.remove(server);
                        }
                    }
                }
                if (!list.isEmpty()) sendReady(server, keys, now);
            }
            // State of a backend nobody watches any more goes with its last viewer (a switch to another backend, a quit).
            Set<String> known = new TreeSet<>(mirror.servers());
            known.addAll(bridge.markedByScope().keySet());
            for (String server : known) {
                if (found.containsKey(server)) {
                    idleSince.remove(server);
                    continue;
                }
                long since = idleSince.computeIfAbsent(server, s -> now);
                if (now - since >= IDLE_CLEAR_MILLIS) {
                    idleSince.remove(server);
                    mirror.clear(server);
                    readySent.remove(server);
                    cleared++;
                }
            }
        }
        mirror.expire();
        reaped += bridge.reap(); // models of a backend the session left, and entities of sessions that are gone
    }

    static Set<String> compatibleIds(EntityModelCatalog offered, EntityModelCatalog registered, Set<String> defined) {
        Set<String> ids = new TreeSet<>();
        for (String id : defined) {
            if (offered.supports(registered.byId(id))) ids.add(id);
        }
        return ids;
    }

    private void sendReady(String server, List<PackChannel.Key> keys, long now) {
        PackChannel.Key signer = host.keyFor(server);
        if (signer == null) return;
        Optional<Path> pack = host.pack(server);
        Set<String> ids = compatibleIds(pack.map(this::catalog).orElse(EntityModelCatalog.EMPTY),
                bridge.catalog(), bridge.definedIds());
        if (bridge.ensureInteractions()) {
            ids.add(ModelWire.INTERACTION);
            ids.add(ModelWire.PIVOT_LINKS);
        }
        String text = ids.toString();
        Sent last = readySent.get(server);
        if (last != null && last.what.equals(text) && now - last.time < READY_REFRESH_MILLIS) return;
        long signedAt = last == null ? now : Math.max(now, last.time + 1);
        List<String> all = new ArrayList<>(ids);
        boolean sent = true;
        int step = PackChannel.MAX_READY_IDS;
        for (int from = 0; from < Math.max(all.size(), 1) && sent; from += step) {
            List<String> part = all.subList(Math.min(from, all.size()), Math.min(from + step, all.size()));
            sent = host.send(server, PackChannel.modelReady(signer, signedAt, from == 0, part));
        }
        if (sent) {
            readySent.put(server, new Sent(text, signedAt));
            sentReady++;
        }
    }

    /** The server's viewers changed right now (a Bedrock player connected): do not wait for the next sweep. */
    void connected() {
        bridge.ensureInteractions();
        sweep();
    }

    /**
     * A player plays on {@code server} now. What was sent while the player was still connecting may never have arrived
     * (nothing answers it), and would only be repeated after {@link #READY_REFRESH_MILLIS}: say it again.
     */
    void playing(String server) {
        synchronized (this) {
            forget(viewersSent, server.toLowerCase(Locale.ROOT));
            forget(readySent, server.toLowerCase(Locale.ROOT));
        }
        sweep();
    }

    /** Keeps the time, so the next statement is still newer than the last. */
    private static void forget(Map<String, Sent> sent, String server) {
        sent.computeIfPresent(server, (name, last) -> new Sent("", last.time));
    }

    // ---- state for status and tests ----

    /** The capability the proxy announces: entity models can be shown. */
    boolean showsEntityModels() {
        return bridge.defined();
    }

    /** Lines for {@code /twilightproxy diagnose}. */
    List<String> report(String restartPending) {
        List<String> lines = new ArrayList<>();
        lines.addAll(bridge.interactionReport());
        ModelPool.Merged pool = current;
        if (!bridge.fired() && !late) {
            lines.add("Entity models: waiting for Geyser to define its entities (" + pool.catalog().models().size() + " model(s) known).");
            return lines;
        }
        lines.add("Entity models: " + (bridge.defined() ? "active, " + bridge.definedIds().size() + " model definition(s) registered with Geyser"
                : "not active (Geyser started without model definitions" + (late ? "; twilight-proxy attached after Geyser started" : "") + ")")
                + " [pool " + registeredSignature + ", " + pool.catalog().models().size() + " known now]");
        if (!registeredSignature.equals(pool.signature())) {
            lines.add("  restart needed: the servers' packs describe " + pool.catalog().models().size()
                    + " model(s), Geyser registered " + registered.size() + " ("
                    + (restartPending == null ? "restart the proxy" : restartPending) + "). Until then the new or changed models stay in display mode.");
        }
        if (!pool.conflicts().isEmpty()) lines.add("  conflicting ids (not registered, display mode): " + pool.conflicts());
        Map<String, Integer> marksByServer = new TreeMap<>(bridge.markedByScope());
        lines.add("  state: " + marksByServer + " marked model entities per server, " + bridge.liveEntities()
                + " alive for Bedrock viewers (" + bridge.spawnStats() + "), " + bridge.removedDisplays() + " bone displays removed");
        lines.add("  viewers: " + viewers.entrySet().stream().map(e -> e.getKey() + "=" + e.getValue().size()).toList()
                + "; messages: " + mirror.applied() + " operations applied, " + mirror.dropped() + " dropped by the rate limit, "
                + rejected + " rejected; sent " + sentViewers + " viewer list(s), " + sentReady + " ready list(s); "
                + cleared + " server state(s) cleared, " + reaped + " model entit(ies) of a left server removed");
        Map<String, Integer> refusals = mirror.refusals();
        if (!refusals.isEmpty()) lines.add("  models kept in display mode (fallback reasons): " + refusals);
        return lines;
    }

    Map<String, List<UUID>> viewers() {
        return viewers;
    }

    ModelMirror mirror() {
        return mirror;
    }

    EntityModelBridge bridge() {
        return bridge;
    }

    @Override public void close() {
        bridge.close();
    }

    /** The mirror's target: the bridge. */
    private final class BridgeTarget implements ModelMirror.Target {
        @Override public void mark(String scope, UUID uuid, String modelId, String provider, String key, ModelFrame frame) {
            bridge.mark(scope, uuid, modelId, provider, key, frame);
        }

        @Override public void mark(String scope, UUID uuid, String modelId, String provider, String key, ModelFrame frame,
                                   ModelWire.Target base) {
            bridge.mark(scope, uuid, modelId, provider, key, frame, base);
        }

        @Override public void mark(String scope, UUID uuid, String modelId, String provider, String key, ModelFrame frame,
                                   ModelWire.Target base, List<ModelWire.Target> pivots) {
            bridge.mark(scope, uuid, modelId, provider, key, frame, base, pivots);
        }

        @Override public void update(String scope, int javaId, UUID uuid, ModelFrame frame, boolean full) {
            bridge.update(scope, javaId, uuid, frame, full);
        }

        @Override public void unmark(String scope, UUID uuid, int javaId) {
            bridge.unmark(scope, uuid, javaId);
        }

        @Override public void forget(String scope, UUID uuid) {
            bridge.forget(scope, uuid);
        }

        @Override public void bones(String scope, UUID uuid, Set<Integer> ids) {
            bridge.bones(scope, uuid, ids);
        }

        @Override public void reveal(String scope, UUID uuid) {
            bridge.reveal(scope, uuid);
        }

        @Override public int clear(String scope) {
            return bridge.clear(scope);
        }
    }
}
