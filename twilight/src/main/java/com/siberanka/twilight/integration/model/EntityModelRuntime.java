/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.model;

import org.bukkit.Bukkit;
import org.bukkit.Location;
import org.bukkit.entity.Entity;
import org.bukkit.entity.Player;
import org.bukkit.plugin.Plugin;
import org.bukkit.scheduler.BukkitTask;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;

/**
 * Entity render mode, server side: finds the entities that carry a ModelEngine or BetterModel model, reads each
 * model's state every other tick while a Bedrock player is near, and hands the frame to the {@link EntityModelBridge}
 * (diffed there). A model that cannot be shown as an entity (not converted, state the renderer lacks, several models)
 * stays in display mode; it moves back and forth as its state changes, one log line per reason.
 */
public final class EntityModelRuntime implements AutoCloseable, org.bukkit.event.Listener {
    /** Ticks between state reads, between rescans for models, and between full resends. */
    static final int READ_TICKS = 2, SCAN_TICKS = 100, FULL_TICKS = 100;
    /** Bedrock players farther than this (blocks) do not get updates (Bedrock's own entity range is smaller). */
    static final double RANGE = 160;

    private static final class Tracked {
        final UUID id;
        final Entity entity;
        final ModelSource source;
        final ModelEngineSource.LocationModel locationModel;
        EntityModelCatalog.Model definition;
        boolean entityMode, refreshQueued;
        String reason;
        ModelFrame last;
        long tick;
        UUID carrier;
        int carrierId;

        Tracked(Entity entity, ModelSource source) {
            this.id = entity.getUniqueId();
            this.entity = entity;
            this.source = source;
            this.locationModel = null;
        }

        Tracked(ModelEngineSource source, ModelEngineSource.LocationModel model) {
            this.id = model.id();
            this.entity = null;
            this.source = source;
            this.locationModel = model;
        }

        ModelSnapshot snapshot() {
            return locationModel == null ? source.snapshot(entity) : locationModel.snapshot();
        }
    }

    private final Plugin plugin;
    private final ModelSink bridge;
    private volatile java.util.function.Supplier<List<Player>> viewerSource;
    private final List<ModelSource> sources;
    private final boolean strict;
    private final Map<UUID, Tracked> tracked = new ConcurrentHashMap<>();
    private final Set<String> reported = ConcurrentHashMap.newKeySet();
    private final Map<String, Integer> reasons = new ConcurrentHashMap<>();
    private BukkitTask task;
    private final boolean folia = isFolia();
    private Runnable cancelFolia;
    private boolean closed, flushQueued;

    public static boolean isFolia() {
        try {
            Class.forName("io.papermc.paper.threadedregions.RegionizedServer", false, EntityModelRuntime.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException absent) {
            return false;
        }
    }

    /** Folia API linkage is isolated from the Spigot scheduler path. */
    private static final class Folia {
        static boolean entity(Plugin plugin, Entity entity, Runnable action, Runnable retired) {
            return entity.getScheduler().execute(plugin, action, retired, 1L);
        }

        static Runnable repeat(Plugin plugin, Runnable action) {
            var task = Bukkit.getGlobalRegionScheduler().runAtFixedRate(plugin, ignored -> action.run(), 20L, READ_TICKS);
            return task::cancel;
        }

        static void scan(EntityModelRuntime runtime) {
            for (var world : Bukkit.getWorlds()) {
                for (var chunk : world.getLoadedChunks()) {
                    int x = chunk.getX(), z = chunk.getZ();
                    Bukkit.getRegionScheduler().execute(runtime.plugin, world, x, z, () -> {
                        if (!world.isChunkLoaded(x, z)) return;
                        for (Entity entity : chunk.getEntities()) runtime.owned(entity, () -> runtime.probe(entity));
                    });
                }
            }
        }

        static boolean owns(Entity entity) {
            return Bukkit.isOwnedByCurrentRegion(entity);
        }

        static void region(Plugin plugin, Location at, Runnable action) {
            Bukkit.getRegionScheduler().execute(plugin, at, action);
        }

        static boolean owns(Location at) {
            return Bukkit.isOwnedByCurrentRegion(at);
        }
    }

    private void owned(Entity entity, Runnable action) {
        if (!folia || Folia.owns(entity)) {
            synchronized (this) {
                if (!closed) action.run();
            }
        } else {
            Folia.entity(plugin, entity, () -> {
                synchronized (this) {
                    if (!closed) action.run();
                }
            }, null);
        }
    }

    private long tick;
    private List<Player> bedrock = List.of();
    private int scanned, events, respawns, hurtFrames;

    /** @param strict {@code models.render: entity}: fallbacks are warnings instead of notes */
    public EntityModelRuntime(Plugin plugin, ModelSink bridge, List<ModelSource> sources, boolean strict) {
        this.plugin = plugin;
        this.bridge = bridge;
        this.sources = sources;
        this.strict = strict;
    }

    /** Where the Bedrock viewers come from when Geyser is not on this server (the proxy says who they are). */
    public EntityModelRuntime viewers(java.util.function.Supplier<List<Player>> source) {
        viewerSource = source;
        return this;
    }

    private java.util.function.BiPredicate<UUID, byte[]> trackingTransport;

    public EntityModelRuntime trackingTransport(java.util.function.BiPredicate<UUID, byte[]> transport) {
        trackingTransport = transport;
        return this;
    }

    /**
     * Paper's track event, kept in its own listener class: the event does not exist on Spigot, and a listener whose
     * methods name a missing class cannot be registered at all.
     */
    static final class PaperTrackListener implements org.bukkit.event.Listener {
        private final EntityModelRuntime runtime;

        PaperTrackListener(EntityModelRuntime runtime) { this.runtime = runtime; }

        @org.bukkit.event.EventHandler(priority = org.bukkit.event.EventPriority.MONITOR, ignoreCancelled = true)
        public void onTrack(io.papermc.paper.event.player.PlayerTrackEntityEvent event) {
            if (!runtime.folia || Folia.owns(event.getPlayer())) {
                UUID viewer = event.getPlayer().getUniqueId();
                runtime.owned(event.getEntity(), () -> runtime.onTrack(event.getEntity(), viewer));
            }
        }
    }

    static boolean paperTrackEvent() {
        try {
            Class.forName("io.papermc.paper.event.player.PlayerTrackEntityEvent", false, EntityModelRuntime.class.getClassLoader());
            return true;
        } catch (ClassNotFoundException | LinkageError missing) {
            return false;
        }
    }

    void onTrack(Entity entity, UUID viewer) {
        if (!(bridge instanceof ProxyModelSink proxy) || trackingTransport == null) return;
        if (!proxy.viewers().contains(viewer)) return;
        Tracked model = tracked.get(entity.getUniqueId());
        if (model == null && !(entity instanceof org.bukkit.entity.Display)) {
            probe(entity);
            model = tracked.get(entity.getUniqueId());
        }
        if (model != null) {
            if (model.entity == entity) refresh(model);
            if (model.carrier != null) proxy.beforeTrack(viewer, model.carrier, -1, trackingTransport);
        } else if (entity instanceof org.bukkit.entity.Display) {
            proxy.beforeTrack(viewer, entity.getUniqueId(), entity.getEntityId(), trackingTransport);
        }
    }

    public boolean start() {
        try {
            startScheduled();
            return true;
        } catch (RuntimeException | LinkageError failure) {
            close();
            plugin.getLogger().log(Level.WARNING, "Entity model scheduling failed; models stay in display mode.", failure);
            return false;
        }
    }

    private void startScheduled() {
        if (folia) cancelFolia = Folia.repeat(plugin, this::runFolia);
        else task = Bukkit.getScheduler().runTaskTimer(plugin, this::run, 20L, READ_TICKS);
        for (ModelSource source : sources) {
            if (!source.available()) continue;
            java.util.function.Consumer<Entity> added = entity -> {
                Runnable discover = () -> owned(entity, () -> {
                    events++;
                    consider(entity, source);
                    if (!folia) publishBeforeTracking(tracked.get(entity.getUniqueId()));
                });
                // The ModelEngine add event fires before it commits the model to the base.
                if (folia && source instanceof ModelEngineSource) Folia.entity(plugin, entity, discover, null);
                else discover.run();
            };
            java.util.function.Consumer<Entity> removed = entity -> {
                Runnable refreshRemoved = () -> {
                    Tracked t = tracked.get(entity.getUniqueId());
                    if (t != null && t.entity == entity) refresh(t);
                };
                if (folia) Folia.entity(plugin, entity, () -> owned(entity, refreshRemoved), null);
                else Bukkit.getScheduler().runTask(plugin, refreshRemoved);
            };
            if (folia && source instanceof ModelEngineSource modelEngine) {
                modelEngine.listen(plugin, added, removed, model -> {
                    synchronized (this) {
                        if (closed) return;
                        Tracked previous = tracked.get(model.id());
                        if (previous != null && (previous.locationModel == null
                                || previous.locationModel.modeled() == model.modeled())) return;
                        if (previous != null) drop(previous);
                        tracked.put(model.id(), new Tracked(modelEngine, model));
                        events++;
                    }
                });
            } else {
                source.listen(plugin, added, removed);
            }
        }
        if (folia) Folia.scan(this);
        else scanLoaded();
        Bukkit.getPluginManager().registerEvents(this, plugin);
        if (trackingTransport != null && paperTrackEvent()) Bukkit.getPluginManager().registerEvents(new PaperTrackListener(this), plugin);
    }

    private synchronized void runFolia() {
        if (closed) return;
        tick += READ_TICKS;
        if (tick % 10 == 0) refreshBedrock();
        for (Tracked t : tracked.values()) {
            if (t.refreshQueued) continue;
            if (t.locationModel != null) {
                queueLocationRefresh(t);
                continue;
            }
            t.refreshQueued = true;
            Runnable retired = () -> {
                synchronized (this) {
                    if (tracked.remove(t.id, t) && t.carrier != null) bridge.forget(t.carrier);
                }
            };
            if (!Folia.entity(plugin, t.entity, () -> owned(t.entity, () -> {
                t.refreshQueued = false;
                if (tracked.get(t.id) != t) return;
                if (!t.entity.isValid() && !modelOutlivesEntity(t)) drop(t);
                else refresh(t);
            }), retired)) retired.run();
        }
        if (!(bridge instanceof ProxyModelSink)) {
            bridge.flush();
        } else if (!flushQueued) {
            Player carrier = bedrock.isEmpty() ? Bukkit.getOnlinePlayers().stream().findFirst().orElse(null) : bedrock.getFirst();
            if (carrier == null) return;
            flushQueued = Folia.entity(plugin, carrier, () -> {
                synchronized (this) {
                    flushQueued = false;
                    if (!closed) bridge.flush();
                }
            }, () -> {
                synchronized (this) {
                    flushQueued = false;
                }
            });
        }
    }

    private void queueLocationRefresh(Tracked t) {
        Location at = t.locationModel.location();
        if (at == null) return;
        t.refreshQueued = true;
        try {
            Folia.region(plugin, at, () -> {
                synchronized (this) {
                    t.refreshQueued = false;
                    if (closed || tracked.get(t.id) != t) return;
                    refreshAtOwnedLocation(t.locationModel::location, Folia::owns, t::snapshot,
                            snapshot -> applySnapshot(t, snapshot));
                }
            });
        } catch (RuntimeException failure) {
            t.refreshQueued = false;
            if (reported.add("ModelEngine region scheduling")) {
                plugin.getLogger().log(Level.WARNING, "Could not schedule a ModelEngine region update.", failure);
            }
        }
    }

    static void refreshAtOwnedLocation(java.util.function.Supplier<Location> location,
                                       java.util.function.Predicate<Location> owns,
                                       java.util.function.Supplier<ModelSnapshot> read,
                                       java.util.function.Consumer<ModelSnapshot> publish) {
        // A model can move while its callback is queued. The next tick routes to its new location.
        Location current = location.get();
        if (current == null || !owns.test(current)) return;
        ModelSnapshot snapshot = readSnapshot(read);
        current = location.get();
        if (current != null && owns.test(current)) publish.accept(snapshot);
    }

    private void scanLoaded() {
        for (org.bukkit.World world : Bukkit.getWorlds()) {
            for (Entity e : world.getEntities()) probe(e);
        }
    }

    @org.bukkit.event.EventHandler(priority = org.bukkit.event.EventPriority.MONITOR)
    public void onEntitiesLoad(org.bukkit.event.world.EntitiesLoadEvent event) {
        for (Entity e : event.getEntities()) {
            owned(e, () -> {
                probe(e);
                if (!folia) publishBeforeTracking(tracked.get(e.getUniqueId()));
            });
        }
    }

    private void publishBeforeTracking(Tracked model) {
        if (!(bridge instanceof ProxyModelSink proxy) || trackingTransport == null || model == null || model.carrier == null) return;
        for (UUID viewer : proxy.viewers()) proxy.beforeTrack(viewer, model.carrier, -1, trackingTransport);
    }

    private void probe(Entity e) {
        if (e instanceof Player || tracked.containsKey(e.getUniqueId())) return;
        for (ModelSource source : sources) {
            if (source.available() && source.snapshot(e) != null) {
                consider(e, source);
                return;
            }
        }
    }

    private void run() {
        tick += READ_TICKS;
        try {
            if (tick % 10 == 0) refreshBedrock();
            if (tick % SCAN_TICKS == 0) rescan();
            for (Tracked t : tracked.values().toArray(new Tracked[0])) {
                if (!t.entity.isValid() && !modelOutlivesEntity(t)) {
                    drop(t);
                    continue;
                }
                if (!nearBedrock(t.entity.getLocation())) {
                    // Far from every Bedrock player: keep the mark and the bone ids current, but slowly.
                    if (tick % 20 == 0) refresh(t);
                    continue;
                }
                refresh(t);
            }
            bridge.flush();
        } catch (RuntimeException failure) {
            plugin.getLogger().log(Level.WARNING, "Entity model update failed; models keep their last frame", failure);
        }
    }

    private void refreshBedrock() {
        var source = viewerSource;
        if (source != null) {
            bedrock = source.get();
            return;
        }
        List<Player> found = new ArrayList<>();
        try {
            for (var connection : org.geysermc.geyser.api.GeyserApi.api().onlineConnections()) {
                Player player = Bukkit.getPlayer(connection.javaUuid());
                if (player != null) found.add(player);
            }
        } catch (RuntimeException | LinkageError unavailable) {
            // Geyser is stopping.
        }
        bedrock = found;
    }

    private boolean nearBedrock(Location at) {
        for (Player p : bedrock) {
            Location l = p.getLocation();
            if (l.getWorld() == at.getWorld() && l.distanceSquared(at) < RANGE * RANGE) return true;
        }
        return false;
    }

    /** Safety net for models whose add event was missed (restored with their chunk, plugins that skip events). */
    private void rescan() {
        for (Player p : bedrock) {
            for (Entity e : p.getNearbyEntities(RANGE, RANGE, RANGE)) {
                if (tracked.containsKey(e.getUniqueId()) || e instanceof Player) continue;
                scanned++;
                for (ModelSource source : sources) {
                    if (source.available() && source.snapshot(e) != null) {
                        consider(e, source);
                        break;
                    }
                }
            }
        }
    }

    private void consider(Entity entity, ModelSource source) {
        Tracked existing = tracked.get(entity.getUniqueId());
        if (existing != null && existing.entity == entity) {
            refresh(existing);
            // The plugin announced the model again (reload): its entity data was sent again too.
            if (existing.carrier != null) bridge.reveal(existing.carrier);
            return;
        }
        if (!entity.isValid() || entity instanceof Player) return;
        if (existing != null) drop(existing);
        Tracked t = new Tracked(entity, source);
        tracked.put(t.id, t);
        refresh(t);
    }

    /** Reads the model once and applies the result: frame to the bridge, or a switch of mode. */
    private void refresh(Tracked t) {
        applySnapshot(t, readSnapshot(t::snapshot));
    }

    private static ModelSnapshot readSnapshot(java.util.function.Supplier<ModelSnapshot> read) {
        try {
            return read.get();
        } catch (RuntimeException failure) {
            return null;
        }
    }

    private void applySnapshot(Tracked t, ModelSnapshot snapshot) {
        if (snapshot == null) {
            fallback(t, "model-removed");
            tracked.remove(t.id, t);
            return;
        }
        EntityModelCatalog.Model definition = pick(t, snapshot);
        if (definition == null) {
            fallback(t, bridge.catalog().byKey(snapshot.key()).isEmpty() ? "not-converted" : "no-bedrock-definition");
            return;
        }
        if (snapshot.unsupported() != null) {
            t.definition = definition;
            fallback(t, snapshot.unsupported());
            return;
        }
        if (snapshot.carrierUuid() == null) {
            // The model plugin has not created its hitbox entity yet: look again on the next read.
            t.definition = definition;
            if (t.reason == null) t.reason = "pending";
            return;
        }
        ModelFrame frame = ModelFrames.map(definition, snapshot);
        if (snapshot.hurt()) hurtFrames++;
        boolean fresh = !t.entityMode || t.definition != definition || !snapshot.carrierUuid().equals(t.carrier);
        t.definition = definition;
        if (fresh) {
            if (t.carrier != null && !t.carrier.equals(snapshot.carrierUuid())) bridge.unmark(t.carrier, t.carrierId);
            t.entityMode = true;
            t.reason = null;
            t.carrier = snapshot.carrierUuid();
            t.carrierId = snapshot.carrierId();
            bridge.mark(t.carrier, definition.id(), snapshot.provider(), snapshot.key(), frame);
        }
        bridge.bones(t.carrier, snapshot.boneIds());
        bridge.update(t.carrierId, t.carrier, frame, fresh || (t.tick++ % (FULL_TICKS / READ_TICKS)) == 0);
        t.last = frame;
    }

    private EntityModelCatalog.Model pick(Tracked t, ModelSnapshot snapshot) {
        return preferred(bridge.catalog().byKey(snapshot.key()), snapshot.provider(), bridge::has);
    }

    /**
     * Both providers can have a model of the same name. Only use this provider's own definition.
     */
    static EntityModelCatalog.Model preferred(java.util.List<EntityModelCatalog.Model> candidates, String provider, java.util.function.Predicate<String> defined) {
        for (EntityModelCatalog.Model m : candidates) {
            if (!defined.test(m.id())) continue;
            if (m.source() != null && m.source().startsWith(provider + "/")) return m;
        }
        return null;
    }

    private void fallback(Tracked t, String reason) {
        boolean was = t.entityMode;
        t.entityMode = false;
        if (!reason.equals(t.reason)) {
            t.reason = reason;
            String key = (t.definition != null ? t.definition.key()
                    : t.entity != null ? t.entity.getType().name() : t.source.provider()) + ": " + reason;
            reasons.merge(reason, 1, Integer::sum);
            if (reported.add(key)) {
                String text = "Model " + key + ": shown in display mode.";
                if (strict) plugin.getLogger().warning(text);
                else plugin.getLogger().info(text);
            }
        }
        if (was && t.carrier != null) {
            bridge.unmark(t.carrier, t.carrierId);
            t.carrier = null;
            // The bone displays were never created for these viewers: have the model plugin send them.
            if (!folia || t.source instanceof ModelEngineSource) {
                for (Player viewer : bedrock) {
                    if (t.locationModel == null) t.source.resend(t.entity, viewer.getUniqueId());
                    else t.locationModel.resend(viewer.getUniqueId());
                }
            }
        }
    }

    /**
     * A dead base entity keeps its model while the model plugin plays the death animation: the Bedrock entity stays and
     * keeps animating until the plugin destroys the model (follow the model's lifecycle, not the base entity's).
     */
    private boolean modelOutlivesEntity(Tracked t) {
        try {
            return t.entityMode && t.source.snapshot(t.entity) != null;
        } catch (RuntimeException failure) {
            return false;
        }
    }

    private void drop(Tracked t) {
        tracked.remove(t.id, t);
        if (t.carrier != null) bridge.forget(t.carrier);
    }

    /** Sends the entity to its Bedrock viewers again, so Geyser applies (or no longer applies) the model definition. */
    private void respawn(Tracked t) {
        List<Player> viewers = new ArrayList<>();
        try {
            for (Player p : t.entity.getTrackedBy()) {
                if (org.geysermc.geyser.api.GeyserApi.api().connectionByUuid(p.getUniqueId()) != null) viewers.add(p);
            }
        } catch (RuntimeException | LinkageError ignored) {
            return;
        }
        respawns += viewers.size();
        if (viewers.isEmpty()) return;
        for (Player p : viewers) p.hideEntity(plugin, t.entity);
        Bukkit.getScheduler().runTaskLater(plugin, () -> {
            for (Player p : viewers) if (p.isOnline()) p.showEntity(plugin, t.entity);
        }, 2L);
    }

    // ---- diagnostics ----

    /** Lines for {@code /twilight diagnose}. */
    public synchronized List<String> report() {
        int entity = 0, display = 0;
        Map<String, Integer> now = new TreeMap<>();
        Map<String, Integer> models = new TreeMap<>();
        for (Tracked t : tracked.values()) {
            if (t.entityMode) {
                entity++;
                models.merge(t.definition.key(), 1, Integer::sum);
            } else {
                display++;
                now.merge(t.reason == null ? "pending" : t.reason, 1, Integer::sum);
            }
        }
        List<String> lines = new ArrayList<>();
        lines.add("Entity models: " + bedrock.size() + " Bedrock player(s) in reach, " + events + " model event(s), " + scanned + " entities scanned, " + respawns + " viewer respawn(s), " + hurtFrames + " damage-flash frame(s)");
        lines.add("Entity models: " + entity + (bridge instanceof ProxyModelSink ? " marked for proxy entity mode, " : " marked for local entity mode, ") + display + " in display mode"
                + (now.isEmpty() ? "" : " " + now) + "; " + bridge.liveEntities() + " alive for Bedrock viewers, "
                + bridge.spawns() + " spawned since start (" + bridge.spawnStats() + "), " + bridge.removedDisplays() + " bone displays removed");
        if (!models.isEmpty()) lines.add("  entity models: " + models);
        if (!folia && !bedrock.isEmpty()) {
            Map<String, Integer> near = new TreeMap<>();
            int others = 0;
            for (Entity e : bedrock.get(0).getNearbyEntities(48, 48, 48)) {
                String key = null;
                for (ModelSource source : sources) {
                    ModelSnapshot snapshot = source.available() ? source.snapshot(e) : null;
                    if (snapshot != null) key = snapshot.provider() + ":" + snapshot.key();
                }
                if (key == null) {
                    others++;
                    for (ModelSource source : sources) {
                        if (others > 3) break;
                        if (source instanceof ModelEngineSource me) lines.add("  probe " + e.getType() + ": " + me.probe(e));
                        else if (source instanceof BetterModelSource bm) lines.add("  probe " + e.getType() + ": bettermodel " + bm.probe(e));
                    }
                }
                else near.merge(key, 1, Integer::sum);
            }
            lines.add("  within 48 blocks of " + bedrock.get(0).getName() + ": " + near + ", " + others + " entities without a model");
        }
        if (!reasons.isEmpty()) lines.add("  fallbacks since start: " + new TreeMap<>(reasons));
        return lines;
    }

    public synchronized int entityCount() {
        int n = 0;
        for (Tracked t : tracked.values()) if (t.entityMode) n++;
        return n;
    }

    public int trackedCount() { return tracked.size(); }

    @org.bukkit.event.EventHandler(priority = org.bukkit.event.EventPriority.MONITOR)
    public void onPluginDisable(org.bukkit.event.server.PluginDisableEvent event) {
        if (event.getPlugin() == plugin && bridge instanceof ProxyModelSink) close();
    }

    @Override public synchronized void close() {
        if (closed) return;
        closed = true;
        if (cancelFolia != null) cancelFolia.run();
        if (task != null) task.cancel();
        for (Tracked t : tracked.values()) if (t.carrier != null) bridge.unmark(t.carrier, t.carrierId);
        tracked.clear();
        if (bridge instanceof ProxyModelSink proxy) proxy.close();
    }
}
