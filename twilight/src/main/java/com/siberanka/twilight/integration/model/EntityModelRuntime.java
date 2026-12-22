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
        ModelWire.Target base;
        List<ModelWire.Target> pivots = List.of();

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
    private final Map<String, ModelSource> sources = new java.util.LinkedHashMap<>();
    private final Map<String, Plugin> providers = new HashMap<>();
    private final Map<String, String> providerStatus = new java.util.LinkedHashMap<>();
    private final boolean strict;
    private final java.util.function.Function<Plugin, ModelSource> sourceFactory;
    private final Map<UUID, Tracked> tracked = new ConcurrentHashMap<>();
    private final Set<String> reported = ConcurrentHashMap.newKeySet();
    private final Map<String, Integer> reasons = new ConcurrentHashMap<>();
    private BukkitTask task;
    private final boolean folia = isFolia();
    private Runnable cancelFolia;
    private volatile boolean closed;
    private boolean flushQueued;
    private java.util.function.Predicate<EntityModelCatalog.Model> availableModels = model -> true;

    public EntityModelRuntime availableModels(java.util.function.Predicate<EntityModelCatalog.Model> available) {
        availableModels = available;
        return this;
    }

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
            Bukkit.getGlobalRegionScheduler().execute(runtime.plugin, () -> {
                if (runtime.closed) return;
                scheduleLoadedChunks(Bukkit.getWorlds(),
                        (world, x, z, action) -> Bukkit.getRegionScheduler().execute(runtime.plugin, world, x, z, action),
                        () -> !runtime.closed, entity -> runtime.owned(entity, () -> runtime.probe(entity)));
            });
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
        Runnable guarded = () -> {
            synchronized (this) {
                if (!closed) action.run();
            }
        };
        if (closed) return;
        if (folia) {
            if (Folia.owns(entity)) guarded.run();
            else Folia.entity(plugin, entity, guarded, null);
        } else if (Bukkit.isPrimaryThread()) {
            guarded.run();
        } else {
            Bukkit.getScheduler().runTask(plugin, guarded);
        }
    }

    private long tick;
    private List<Player> bedrock = List.of();
    private int scanned, events, respawns, hurtFrames;

    /** @param strict {@code models.render: entity}: fallbacks are warnings instead of notes */
    public EntityModelRuntime(Plugin plugin, ModelSink bridge, boolean strict) {
        this(plugin, bridge, strict, provider -> provider.getName().equals("ModelEngine")
                ? new ModelEngineSource(provider) : new BetterModelSource(provider));
    }

    EntityModelRuntime(Plugin plugin, ModelSink bridge, boolean strict,
                       java.util.function.Function<Plugin, ModelSource> sourceFactory) {
        this.plugin = plugin;
        this.bridge = bridge;
        this.strict = strict;
        this.sourceFactory = sourceFactory;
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

    private synchronized void startScheduled() {
        Bukkit.getPluginManager().registerEvents(this, plugin);
        if (trackingTransport != null && paperTrackEvent()) Bukkit.getPluginManager().registerEvents(new PaperTrackListener(this), plugin);
        for (String name : List.of("ModelEngine", "BetterModel")) {
            Plugin provider = Bukkit.getPluginManager().getPlugin(name);
            if (provider == null) providerStatus.put(name, name + ": not installed");
            else if (!provider.isEnabled()) providerStatus.put(name, name + ": disabled");
            else attach(provider);
        }
        scan();
        if (folia) cancelFolia = Folia.repeat(plugin, this::runFolia);
        else task = Bukkit.getScheduler().runTaskTimer(plugin, this::run, 20L, READ_TICKS);
    }

    synchronized boolean attach(Plugin provider) {
        String name = provider.getName();
        if (!name.equals("ModelEngine") && !name.equals("BetterModel")) return false;
        if (providers.get(name) == provider) return true;
        ModelSource source = sourceFactory.apply(provider);
        if (!source.available()) {
            String status = name + " " + source.version() + ": API not reachable (" + source.apiStatus() + "); its models stay in display mode";
            providerStatus.put(name, status);
            if (reported.add("provider:" + name + ":" + source.version())) plugin.getLogger().warning(status);
            return false;
        }
        ModelSource previous = sources.put(source.provider(), source);
        if (previous != null) detach(previous);
        providers.put(name, provider);
        providerStatus.put(name, name + " " + source.version() + ": attached");

        java.util.function.Consumer<Entity> added = entity -> {
            Runnable discover = () -> owned(entity, () -> {
                if (!current(source)) return;
                events++;
                discover(entity, source, true);
                publishBeforeTracking(tracked.get(entity.getUniqueId()));
            });
            // ModelEngine fires AddModelEvent before it commits the new model.
            if (!(source instanceof ModelEngineSource)) discover.run();
            else if (folia) Folia.entity(plugin, entity, discover, null);
            else Bukkit.getScheduler().runTask(plugin, discover);
        };
        java.util.function.Consumer<Entity> removed = entity -> {
            Runnable refreshRemoved = () -> owned(entity, () -> {
                Tracked t = tracked.get(entity.getUniqueId());
                if (current(source) && t != null && t.entity == entity && t.source == source) refresh(t);
            });
            if (folia) Folia.entity(plugin, entity, refreshRemoved, null);
            else Bukkit.getScheduler().runTask(plugin, refreshRemoved);
        };
        if (source instanceof ModelEngineSource engine) {
            engine.listen(plugin, added, removed, model -> {
                synchronized (this) {
                    if (!closed && current(source)) trackLocation(engine, model);
                }
            });
        } else {
            source.listen(plugin, added, removed);
        }
        return true;
    }

    private boolean current(ModelSource source) {
        return sources.get(source.provider()) == source && source.available();
    }

    private void trackLocation(ModelEngineSource engine, ModelEngineSource.LocationModel model) {
        Tracked previous = tracked.get(model.id());
        if (previous != null && (previous.locationModel == null
                || previous.source == engine && previous.locationModel.modeled() == model.modeled())) return;
        if (previous != null) retire(previous);
        tracked.put(model.id(), new Tracked(engine, model));
    }

    @org.bukkit.event.EventHandler(priority = org.bukkit.event.EventPriority.MONITOR)
    public synchronized void onPluginEnable(org.bukkit.event.server.PluginEnableEvent event) {
        if (closed || !attach(event.getPlugin())) return;
        if (folia) scan();
        else Bukkit.getScheduler().runTask(plugin, () -> {
            if (!closed) scan();
        });
    }

    private void scan() {
        if (sources.values().stream().noneMatch(ModelSource::available)) return;
        if (sources.get("modelengine") instanceof ModelEngineSource engine) {
            engine.models(entity -> owned(entity, () -> {
                if (!closed && current(engine)) probe(entity);
            }), model -> trackLocation(engine, model));
        }
        if (folia) Folia.scan(this);
        else scanLoaded(Bukkit.getWorlds());
    }

    @FunctionalInterface
    interface ChunkScheduler {
        void execute(org.bukkit.World world, int x, int z, Runnable action);
    }

    static void scheduleLoadedChunks(Iterable<org.bukkit.World> worlds, ChunkScheduler scheduler,
                                     java.util.function.BooleanSupplier active, java.util.function.Consumer<Entity> probe) {
        for (var world : worlds) {
            for (var loaded : world.getLoadedChunks()) {
                int x = loaded.getX(), z = loaded.getZ();
                scheduler.execute(world, x, z, () -> {
                    if (!active.getAsBoolean() || !world.isChunkLoaded(x, z)) return;
                    var chunk = world.getChunkAt(x, z);
                    if (chunk.isEntitiesLoaded()) {
                        for (Entity entity : chunk.getEntities()) probe.accept(entity);
                    }
                });
            }
        }
    }

    private synchronized void runFolia() {
        if (closed) return;
        tick += READ_TICKS;
        if (tick % 10 == 0) refreshBedrock();
        if (tick % SCAN_TICKS == 0) scan();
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
                if (!current(t.source)) refresh(t);
                else if (!t.entity.isValid() && !modelOutlivesEntity(t)) drop(t);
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
        if (!current(t.source)) {
            retire(t);
            return;
        }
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

    private void retire(Tracked t) {
        tracked.remove(t.id, t);
        if (t.carrier != null) bridge.unmark(t.carrier, t.carrierId);
    }

    static void refreshAtOwnedLocation(java.util.function.Supplier<Location> location,
                                       java.util.function.Predicate<Location> owns,
                                       java.util.function.Supplier<ModelSnapshot> read,
                                       java.util.function.Consumer<ModelSnapshot> publish) {
        // A model can move while its callback is queued. The next tick routes to its new location.
        Location current = location.get();
        if (current == null || !owns.test(current)) return;
        ModelSnapshot snapshot;
        try {
            snapshot = read.get();
        } catch (RuntimeException transientRead) {
            return;
        }
        current = location.get();
        if (current != null && owns.test(current)) publish.accept(snapshot);
    }

    void scanLoaded(Iterable<org.bukkit.World> worlds) {
        for (org.bukkit.World world : worlds) {
            for (Entity e : world.getEntities()) probe(e);
        }
    }

    @org.bukkit.event.EventHandler(priority = org.bukkit.event.EventPriority.MONITOR)
    public void onEntitiesLoad(org.bukkit.event.world.EntitiesLoadEvent event) {
        for (Entity e : event.getEntities()) {
            owned(e, () -> {
                probe(e);
                publishBeforeTracking(tracked.get(e.getUniqueId()));
            });
        }
    }

    private void publishBeforeTracking(Tracked model) {
        if (!(bridge instanceof ProxyModelSink proxy) || trackingTransport == null || model == null || model.carrier == null) return;
        for (UUID viewer : proxy.viewers()) proxy.beforeTrack(viewer, model.carrier, -1, trackingTransport);
    }

    void probe(Entity e) {
        if (e instanceof Player || !e.isValid()) return;
        Tracked existing = tracked.get(e.getUniqueId());
        if (existing != null && existing.entity == e && current(existing.source)) return;
        scanned++;
        for (ModelSource source : sources.values()) {
            if (discover(e, source, false)) return;
        }
    }

    boolean discover(Entity entity, ModelSource source, boolean added) {
        if (entity instanceof Player || !entity.isValid() || !current(source)) return false;
        ModelSnapshot snapshot = readSnapshot(() -> source.snapshot(entity));
        reportIncomplete(source);
        if (snapshot == null) return false;
        UUID id = entity.getUniqueId();
        Tracked existing = tracked.get(id);
        if (existing != null && (existing.entity != entity || existing.source != source)) {
            if (existing.carrier != null) bridge.unmark(existing.carrier, existing.carrierId);
            existing = null;
        }
        if (existing == null) {
            existing = new Tracked(entity, source);
            tracked.put(id, existing);
        }
        applySnapshot(existing, snapshot);
        if (added && existing.carrier != null) bridge.reveal(existing.carrier);
        return true;
    }

    private synchronized void run() {
        if (closed) return;
        tick += READ_TICKS;
        try {
            if (tick % 10 == 0) refreshBedrock();
            if (tick % SCAN_TICKS == 0) scan();
            for (Tracked t : tracked.values().toArray(new Tracked[0])) {
                if (t.locationModel != null) {
                    if (current(t.source)) refresh(t);
                    else retire(t);
                    continue;
                }
                if (!current(t.source)) {
                    refresh(t);
                    continue;
                }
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

    /** Reads the model once and applies the result: frame to the bridge, or a switch of mode. */
    private void refresh(Tracked t) {
        if (!current(t.source)) {
            applySnapshot(t, null);
            return;
        }
        ModelSnapshot snapshot;
        try {
            snapshot = t.snapshot();
            reportIncomplete(t.source);
        } catch (RuntimeException transientRead) {
            // The renderer may be publishing a new frame. Keep the current links until a successful read.
            return;
        }
        applySnapshot(t, snapshot);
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
            if (t.carrier != null) bridge.forget(t.carrier);
            tracked.remove(t.id, t);
            return;
        }
        ModelWire.Target target = null;
        if ("modelengine".equals(snapshot.provider()) && t.entity != null && t.entity.isValid()
                && snapshot.carrierUuid() != null && !t.id.equals(snapshot.carrierUuid())
                && t.entity.getEntityId() != snapshot.carrierId()) {
            target = new ModelWire.Target(t.entity.getEntityId(), t.entity.getUniqueId());
        }
        List<ModelWire.Target> pivots = snapshot.pivots();
        var candidates = bridge.catalog().byKey(snapshot.key());
        EntityModelCatalog.Model definition = preferred(candidates, snapshot.provider(), id -> true);
        if (definition == null) {
            boolean matchingProvider = candidates.stream().anyMatch(model -> fromProvider(model, snapshot.provider()));
            fallback(t, matchingProvider ? "ambiguous-model-source" : "not-converted");
            displayInteraction(t, snapshot, target, pivots);
            return;
        }
        if (!bridge.has(definition.id()) || !availableModels.test(definition)) {
            t.definition = definition;
            fallback(t, bridge.has(definition.id()) ? "model-pack-pending-or-changed" : "no-bedrock-definition");
            displayInteraction(t, snapshot, target, pivots);
            return;
        }
        if (snapshot.unsupported() != null) {
            t.definition = definition;
            fallback(t, snapshot.unsupported());
            displayInteraction(t, snapshot, target, pivots);
            return;
        }
        if (snapshot.carrierUuid() == null) {
            // The model plugin has not created its hitbox entity yet: look again on the next read.
            t.definition = definition;
            if (t.entityMode) fallback(t, "pending");
            if (t.carrier != null) {
                bridge.forget(t.carrier);
                t.carrier = null;
            }
            else if (t.reason == null) t.reason = "pending";
            return;
        }
        ModelFrame frame = ModelFrames.map(definition, snapshot);
        if (snapshot.hurt()) hurtFrames++;
        boolean fresh = !t.entityMode || t.definition != definition || !snapshot.carrierUuid().equals(t.carrier)
                || snapshot.carrierId() != t.carrierId || !java.util.Objects.equals(t.base, target) || !t.pivots.equals(pivots);
        t.definition = definition;
        if (fresh) {
            if (t.carrier != null && !t.carrier.equals(snapshot.carrierUuid())) bridge.unmark(t.carrier, t.carrierId);
            t.entityMode = true;
            t.reason = null;
            t.carrier = snapshot.carrierUuid();
            t.carrierId = snapshot.carrierId();
            t.base = target;
            t.pivots = pivots;
            bridge.mark(t.carrier, definition.id(), snapshot.provider(), snapshot.key(), frame, target, pivots);
        }
        bridge.bones(t.carrier, snapshot.boneIds());
        bridge.update(t.carrierId, t.carrier, frame, fresh || (t.tick++ % (FULL_TICKS / READ_TICKS)) == 0);
        t.last = frame;
    }

    private void displayInteraction(Tracked t, ModelSnapshot snapshot, ModelWire.Target target,
                                    List<ModelWire.Target> pivots) {
        UUID carrier = snapshot.carrierUuid();
        int carrierId = snapshot.carrierId();
        boolean valid = "modelengine".equals(snapshot.provider()) && carrier != null && carrierId >= 0;
        if (t.carrier != null && (!valid
                || !t.carrier.equals(carrier) || t.carrierId != carrierId)) {
            bridge.unmark(t.carrier, t.carrierId);
            t.carrier = null;
        }
        if (!valid) return;
        ModelFrame frame = new ModelFrame(java.util.Map.of(), 1, snapshot.hitboxWidth(), snapshot.hitboxHeight());
        if (t.carrier == null || !java.util.Objects.equals(t.base, target) || !t.pivots.equals(pivots)) {
            t.carrier = carrier;
            t.carrierId = carrierId;
            t.base = target;
            t.pivots = pivots;
            bridge.mark(carrier, ModelWire.INTERACTION, snapshot.provider(), snapshot.key(), frame, target, pivots);
        }
        bridge.bones(carrier, snapshot.boneIds());
        bridge.update(carrierId, carrier, frame, (t.tick++ % (FULL_TICKS / READ_TICKS)) == 0);
    }

    private static boolean fromProvider(EntityModelCatalog.Model model, String provider) {
        return model.source() != null && model.source().startsWith(provider + "/");
    }

    /**
     * Both providers can have a model of the same name. Only use this provider's own definition.
     */
    static EntityModelCatalog.Model preferred(java.util.List<EntityModelCatalog.Model> candidates, String provider, java.util.function.Predicate<String> defined) {
        EntityModelCatalog.Model chosen = null;
        for (EntityModelCatalog.Model m : candidates) {
            if (!fromProvider(m, provider)) continue;
            if (chosen != null) return null;
            chosen = m;
        }
        return chosen != null && defined.test(chosen.id()) ? chosen : null;
    }

    private void fallback(Tracked t, String reason) {
        boolean was = t.entityMode;
        t.entityMode = false;
        if (!reason.equals(t.reason)) {
            t.reason = reason;
            String key = (t.definition != null ? t.definition.key()
                    : t.entity != null ? t.entity.getType().name() : t.source.provider()) + ": " + reason;
            reasons.merge(reason, 1, Integer::sum);
            if (!reason.equals("model-pack-pending-or-changed") && reported.add(key)) {
                String text = "Model " + key + ": shown in display mode.";
                if (strict) plugin.getLogger().warning(text);
                else plugin.getLogger().info(text);
            }
        }
        if (was && t.carrier != null) {
            bridge.unmark(t.carrier, t.carrierId);
            t.carrier = null;
            // The bone displays were never created for these viewers: have the model plugin send them.
            if (current(t.source) && (!folia || t.source instanceof ModelEngineSource)) {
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

    private void reportIncomplete(ModelSource source) {
        String status = source.apiStatus();
        if (status.startsWith("incomplete, missing ") && reported.add("accessors:" + source.provider() + ":" + source.version())) {
            plugin.getLogger().warning("Model provider " + source.provider() + " " + source.version() + ": " + status);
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
        for (var entry : providerStatus.entrySet()) {
            String status = entry.getValue();
            ModelSource source = sources.get(entry.getKey().toLowerCase(java.util.Locale.ROOT));
            if (source != null && status.endsWith(": attached") && !source.apiStatus().equals("ok")) {
                status += " (" + source.apiStatus() + ")";
            }
            lines.add("Model provider " + status);
        }
        lines.add("Entity models: " + bedrock.size() + " Bedrock player(s) in reach, " + events + " model event(s), " + scanned + " entities scanned, " + respawns + " viewer respawn(s), " + hurtFrames + " damage-flash frame(s)");
        lines.add("Entity models: " + entity + (bridge instanceof ProxyModelSink ? " marked for proxy entity mode, " : " marked for local entity mode, ") + display + " in display mode"
                + (now.isEmpty() ? "" : " " + now) + "; " + bridge.liveEntities() + " alive for Bedrock viewers, "
                + bridge.spawns() + " spawned since start (" + bridge.spawnStats() + "), " + bridge.removedDisplays() + " bone displays removed");
        if (bridge instanceof EntityModelBridge local) lines.addAll(local.interactionReport());
        if (!models.isEmpty()) lines.add("  entity models: " + models);
        if (!folia && !bedrock.isEmpty()) {
            Map<String, Integer> near = new TreeMap<>();
            int others = 0;
            for (Entity e : bedrock.get(0).getNearbyEntities(48, 48, 48)) {
                String key = null;
                for (ModelSource source : sources.values()) {
                    ModelSnapshot snapshot = source.available() ? source.snapshot(e) : null;
                    if (snapshot != null) key = snapshot.provider() + ":" + snapshot.key();
                }
                if (key == null) {
                    others++;
                    for (ModelSource source : sources.values()) {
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
        detachProvider(event.getPlugin());
    }

    synchronized void detachProvider(Plugin disabled) {
        if (disabled == plugin) {
            if (bridge instanceof ProxyModelSink) close();
            return;
        }
        String name = disabled.getName();
        if (name.equals("ModelEngine") || name.equals("BetterModel")) {
            if (!providers.containsKey(name) || providers.get(name) == disabled) providerStatus.put(name, name + ": disabled");
        }
        if (!providers.remove(disabled.getName(), disabled)) return;
        String key = disabled.getName().toLowerCase(java.util.Locale.ROOT);
        ModelSource source = sources.remove(key);
        if (source != null) detach(source);
    }

    private void detach(ModelSource source) {
        source.unlisten();
        for (Tracked model : tracked.values()) {
            if (model.source == source) retire(model);
        }
    }

    @Override public synchronized void close() {
        if (closed) return;
        closed = true;
        if (cancelFolia != null) cancelFolia.run();
        if (task != null) task.cancel();
        sources.values().forEach(ModelSource::unlisten);
        sources.clear();
        providers.clear();
        for (Tracked t : tracked.values()) if (t.carrier != null) bridge.unmark(t.carrier, t.carrierId);
        tracked.clear();
        if (bridge instanceof ProxyModelSink proxy) proxy.close();
    }
}
