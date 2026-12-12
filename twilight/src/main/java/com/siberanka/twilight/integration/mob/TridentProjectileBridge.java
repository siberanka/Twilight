/* Copyright (c) 2026 siberanka. Twilight License, see LICENSE. */
package com.siberanka.twilight.integration.mob;

import com.google.gson.*;
import com.siberanka.twilight.geyser.GeyserEvents;
import com.siberanka.twilight.geyser.PackCatalogJson;
import com.siberanka.twilight.geyser.TranslatorChain;
import org.bukkit.Bukkit;
import org.bukkit.entity.Trident;
import org.bukkit.inventory.ItemStack;
import org.bukkit.plugin.Plugin;
import org.geysermc.geyser.api.entity.property.type.GeyserIntEntityProperty;
import org.geysermc.geyser.api.event.EventRegistrar;
import org.geysermc.geyser.api.event.lifecycle.*;
import org.geysermc.geyser.api.util.Identifier;
import org.geysermc.geyser.registry.Registries;
import org.geysermc.geyser.session.GeyserSession;
import org.geysermc.geyser.translator.protocol.PacketTranslator;
import org.geysermc.mcprotocollib.network.packet.Packet;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.entity.ClientboundAddEntityPacket;

import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;
import java.util.zip.ZipFile;

/** Selects the actual projectile's carried item, never the shooter's mutable hand. */
public final class TridentProjectileBridge implements AutoCloseable {
    private static final String PROPERTY = "twilight:trident_variant";
    private static final String PATH = "twilight/trident-projectiles.json";
    private final Plugin plugin;
    private final Map<String, Integer> selectors;
    private final boolean customActors;
    private final boolean authoritative;
    private static final String YAW="twilight:flight_yaw", ELEVATION="twilight:flight_elevation";
    private record Viewer(GeyserSession session,int javaId,UUID uuid,int variant,long runtimeId) {}
    record Direction(float yaw,float elevation) {}
    private static final class Track {
        Direction direction;
        int ticks;
        Track(Direction direction){this.direction=direction;}
    }
    private final Map<Viewer,Track> tracked=new java.util.concurrent.ConcurrentHashMap<>();
    private org.bukkit.scheduler.BukkitTask orientationTask;
    private final org.bukkit.event.Listener impactListener=new org.bukkit.event.Listener() {
        @org.bukkit.event.EventHandler(priority=org.bukkit.event.EventPriority.MONITOR,ignoreCancelled=true)
        public void impact(org.bukkit.event.entity.ProjectileHitEvent event) {
            if(!(event.getEntity() instanceof Trident trident))return;
            var velocity=trident.getVelocity();
            for(var entry:tracked.entrySet())if(entry.getKey().uuid().equals(trident.getUniqueId())) {
                Track track=entry.getValue();
                Direction next=direction(velocity.getX(),velocity.getY(),velocity.getZ(),track.direction);
                if(!next.equals(track.direction)){track.direction=next;publish(entry.getKey(),track,next);}
            }
        }
    };
    private final Map<Integer,org.geysermc.geyser.entity.BedrockEntityDefinition> actors=new java.util.concurrent.ConcurrentHashMap<>();
    private final EventRegistrar registrar;
    private final Hook hook = new Hook();
    private final AtomicBoolean warned = new AtomicBoolean();
    private final Semaphore pendingLookups = new Semaphore(256);
    private volatile GeyserIntEntityProperty property;
    private volatile boolean closed;
    private volatile boolean hookAttached;

    private TridentProjectileBridge(Plugin plugin, Catalog catalog) {
        this.plugin = plugin;
        this.selectors = catalog.selectors();
        this.customActors = catalog.customActors();
        this.authoritative = catalog.authoritative();
        this.registrar = EventRegistrar.of(plugin);
    }

    /** Missing pack or catalog is normal before the first conversion. */
    public record Catalog(Map<String,Integer> selectors,boolean customActors,boolean authoritative) {
        public Catalog(Map<String,Integer> selectors,boolean customActors){this(selectors,customActors,false);}
        public Catalog { selectors=Map.copyOf(selectors); }
    }
    public static Map<String,Integer> readSelectors(Path pack) throws IOException { return readCatalog(pack).selectors(); }
    public static Catalog readCatalog(Path pack) throws IOException {
        if (java.nio.file.Files.notExists(pack)) return new Catalog(Map.of(),false);
        boolean customActors=false,authoritative=false;
        Map<String, Integer> selectors = new HashMap<>();
        try (ZipFile zip = new ZipFile(pack.toFile())) {
            JsonObject root = PackCatalogJson.read(zip, PATH, 64 * 1024);
            if (root == null) return new Catalog(Map.of(), false, false);
            int format = root.get("format").getAsInt();
            if (format < 1 || format > 3) throw new IOException("Unsupported trident projectile catalog format");
            customActors = format >= 2;
            authoritative = format == 3;
            for (var value : root.getAsJsonObject("selectors").entrySet()) {
                int id = value.getValue().getAsInt();
                if (id > 0 && id <= 256) selectors.put(value.getKey(), id);
            }
        } catch (RuntimeException invalid) {
            throw new IOException("Invalid trident projectile catalog", invalid);
        }
        return new Catalog(selectors, customActors && !selectors.isEmpty(), authoritative);
    }

    public Map<String,Integer> selectors() { return selectors; }
    public Catalog catalog() { return new Catalog(selectors,customActors,authoritative); }

    public Catalog activeCatalog() {
        if (closed || !hookAttached) return new Catalog(Map.of(), false);
        if (!customActors) return property == null ? new Catalog(Map.of(), false) : catalog();
        Map<String, Integer> active = new HashMap<>();
        selectors.forEach((selector, id) -> {
            if (actors.containsKey(id)) active.put(selector, id);
        });
        return new Catalog(active, !active.isEmpty());
    }

    public static boolean runtimeSupported() {
        if (!MobSkinBridge.runtimeSupported()) return false;
        try {
            Trident.class.getMethod("getItemStack");
            org.bukkit.inventory.meta.ItemMeta.class.getMethod("getItemModel");
            return true;
        } catch (NoSuchMethodException unavailable) {
            return false;
        }
    }

    public static TridentProjectileBridge start(Plugin plugin, Path pack) throws IOException {
        Catalog catalog=readCatalog(pack);
        var selectors=catalog.selectors();
        if (selectors.isEmpty()) return null;
        if (!runtimeSupported()) {
            plugin.getLogger().warning("Custom trident projectiles require main-thread UUID entity lookup and carried item access.");
            return null;
        }
        var bridge = new TridentProjectileBridge(plugin, catalog);
        if(catalog.customActors()) {
            GeyserEvents.subscribe(bridge.registrar,GeyserDefineEntitiesEvent.class,event -> {
                bridge.actors.clear();
                for(int id:new TreeSet<>(selectors.values())){
                    try {
                        var actor=org.geysermc.geyser.api.entity.custom.CustomEntityDefinition.of(
                                Identifier.of("twilight:trident_projectile_"+id));
                        event.register(actor);
                        bridge.actors.put(id,(org.geysermc.geyser.entity.BedrockEntityDefinition)actor);
                    } catch(RuntimeException | LinkageError failure){bridge.warn(failure);}
                }
                plugin.getLogger().info("Registered "+bridge.actors.size()+" custom trident projectile actors.");
            });
            if(catalog.authoritative()) {
                GeyserEvents.subscribe(bridge.registrar,GeyserDefineEntityPropertiesEvent.class,event -> {
                    for(int id:new TreeSet<>(bridge.actors.keySet())) {
                        Identifier actor=Identifier.of("twilight:trident_projectile_"+id);
                        event.registerFloatProperty(actor,Identifier.of(YAW),-180f,180f,0f);
                        event.registerFloatProperty(actor,Identifier.of(ELEVATION),-90f,90f,0f);
                    }
                });
                Bukkit.getPluginManager().registerEvents(bridge.impactListener,plugin);
                bridge.orientationTask=Bukkit.getScheduler().runTaskTimer(plugin,bridge::tickOrientation,1L,1L);
            }
        } else GeyserEvents.subscribe(bridge.registrar, GeyserDefineEntityPropertiesEvent.class, event ->
                bridge.property = event.registerIntegerProperty(Identifier.of("minecraft:thrown_trident"),
                        Identifier.of(PROPERTY), 0, 256, 0));
        GeyserEvents.subscribe(bridge.registrar, GeyserPostInitializeEvent.class, event -> bridge.attach());
        GeyserEvents.subscribe(bridge.registrar, GeyserPostReloadEvent.class, event -> bridge.attach());
        bridge.attach();
        plugin.getLogger().info("Loaded " + selectors.size() + " custom trident projectile selectors.");
        return bridge;
    }

    static int select(Map<String,Integer> selectors, String model, Integer cmd) {
        if (cmd != null && selectors.containsKey("cmd=" + cmd)) return selectors.get("cmd=" + cmd);
        return model == null ? 0 : selectors.getOrDefault("model=" + model, 0);
    }

    @SuppressWarnings("deprecation")
    private int select(ItemStack stack) {
        if (stack == null || stack.getType() != org.bukkit.Material.TRIDENT || !stack.hasItemMeta()) return 0;
        var meta = stack.getItemMeta();
        String model = meta.hasItemModel() && meta.getItemModel() != null ? meta.getItemModel().toString() : null;
        Integer cmd = meta.hasCustomModelData() ? meta.getCustomModelData() : null;
        return select(selectors, model, cmd);
    }

    private void spawned(GeyserSession session, ClientboundAddEntityPacket packet) {
        if (closed || (customActors ? actors.isEmpty() : property == null) || !packet.getType().name().equals("TRIDENT")) return;
        var entity = session.getEntityCache().getEntityByJavaId(packet.getEntityId());
        if (entity == null || entity.uuid() == null || !pendingLookups.tryAcquire()) return;
        UUID uuid = entity.uuid();
        int javaId = packet.getEntityId();
        try {
            Bukkit.getScheduler().runTask(plugin, () -> resolve(session, javaId, uuid, true));
        } catch (RuntimeException | LinkageError failure) {
            pendingLookups.release();
            throw failure;
        }
    }

    private void resolve(GeyserSession session, int javaId, UUID uuid, boolean retry) {
        boolean retryQueued = false;
        try {
            if (closed || session.isClosed()) return;
            Trident trident = Bukkit.getEntity(uuid) instanceof Trident found && found.isValid() ? found : null;
            int id = trident == null ? 0 : select(trident.getItemStack());
            if (id == 0) {
                if (retry) {
                    Bukkit.getScheduler().runTaskLater(plugin, () -> resolve(session, javaId, uuid, false), 2L);
                    retryQueued = true;
                }
                return;
            }
            var velocity=trident.getVelocity();
            // NMS arrow rotations are atan2(x,z) and positive-up elevation,
            // unlike player look yaw/pitch. They are retained in the block.
            var location=trident.getLocation();
            Direction fallback=new Direction(wrap(-location.getYaw()),Math.max(-90f,Math.min(90f,location.getPitch())));
            Direction initial=trident.isInBlock()?fallback:direction(velocity.getX(),velocity.getY(),velocity.getZ(),fallback);
            session.executeInEventLoop(() -> {
                if (closed || session.isClosed()) return;
                var current = session.getEntityCache().getEntityByJavaId(javaId);
                if (current == null || !current.isValid() || !uuid.equals(current.uuid())) return;
                try {
                    if(customActors) {
                        var actor=actors.get(id);
                        if(actor==null || actor.equals(current.bedrockDefinition()))return;
                        if(authoritative && (actor.registeredProperties().isEmpty()
                                || actor.registeredProperties().getPropertyIndex(YAW)<0
                                || actor.registeredProperties().getPropertyIndex(ELEVATION)<0))return;
                        var original=current.bedrockDefinition();
                        var remove=new org.cloudburstmc.protocol.bedrock.packet.RemoveEntityPacket();
                        remove.setUniqueEntityId(current.geyserId());
                        session.sendUpstreamPacket(remove);
                        try {
                            // The Java entity remains in Geyser's cache; only its
                            // client-side representation changes. Movement and
                            // removal continue through the original translator.
                            current.bedrockDefinition(actor);
                            current.getMetadata().put(org.cloudburstmc.protocol.bedrock.data.entity.EntityDataTypes.WIDTH,current.getBoundingBoxWidth());
                            current.getMetadata().put(org.cloudburstmc.protocol.bedrock.data.entity.EntityDataTypes.HEIGHT,current.getBoundingBoxHeight());
                            current.spawnEntity();
                            if(authoritative) {
                                Viewer viewer=new Viewer(session,javaId,uuid,id,current.geyserId());
                                Track track=new Track(initial);
                                sendOrientation(viewer,initial);
                                tracked.put(viewer,track);
                            }
                        } catch(RuntimeException | LinkageError failure) {
                            current.bedrockDefinition(original);
                            current.spawnEntity();
                            throw failure;
                        }
                    } else if(property!=null) {
                        current.updateProperty(property, id);
                        current.updateBedrockMetadata();
                    }
                } catch (RuntimeException | LinkageError failure) { warn(failure); }
            });
        } catch (RuntimeException | LinkageError failure) {
            warn(failure);
        } finally {
            if (!retryQueued) pendingLookups.release();
        }
    }

    static float wrap(double angle) {
        return (float)(((angle+180)%360+360)%360-180);
    }
    static Direction direction(double x,double y,double z,Direction previous) {
        double horizontal=Math.hypot(x,z),length=Math.hypot(horizontal,y);
        if(!Double.isFinite(length)||length<1e-5)return previous;
        float yaw=horizontal<1e-5?previous.yaw():wrap(-Math.toDegrees(Math.atan2(x,z)));
        return new Direction(yaw,(float)Math.toDegrees(Math.atan2(y,horizontal)));
    }
    private void tickOrientation() {
        if(closed)return;
        // Only track actual custom projectiles visible to Bedrock viewers.
        // World access stays on the Paper thread; Geyser packets on its loop.
        for(var entry:tracked.entrySet()) {
            Viewer viewer=entry.getKey();Track track=entry.getValue();
            if(viewer.session().isClosed() || !(Bukkit.getEntity(viewer.uuid()) instanceof Trident trident)
                    || !trident.isValid()) {tracked.remove(viewer,track);continue;}
            Direction next=track.direction;
            if(!trident.isInBlock()) {
                var velocity=trident.getVelocity();
                next=direction(velocity.getX(),velocity.getY(),velocity.getZ(),next);
            }
            if(!next.equals(track.direction) || ++track.ticks>=20) {
                track.direction=next;track.ticks=0;publish(viewer,track,next);
            }
        }
    }
    private void publish(Viewer viewer,Track track,Direction next) {
        viewer.session().executeInEventLoop(() -> {
            if(closed||viewer.session().isClosed()||tracked.get(viewer)!=track)return;
            var entity=viewer.session().getEntityCache().getEntityByJavaId(viewer.javaId());
            if(entity==null||!entity.isValid()||!viewer.uuid().equals(entity.uuid())||entity.geyserId()!=viewer.runtimeId()
                    ||!Objects.equals(actors.get(viewer.variant()),entity.bedrockDefinition())) {
                tracked.remove(viewer,track);return;
            }
            try {sendOrientation(viewer,next);} catch(RuntimeException | LinkageError failure){tracked.remove(viewer,track);warn(failure);}
        });
    }
    private void sendOrientation(Viewer viewer,Direction direction) {
        var props=actors.get(viewer.variant()).registeredProperties();
        var packet=new org.cloudburstmc.protocol.bedrock.packet.SetEntityDataPacket();
        packet.setRuntimeEntityId(viewer.runtimeId());
        packet.getProperties().getFloatProperties().add(new org.cloudburstmc.protocol.bedrock.data.entity.FloatEntityProperty(props.getPropertyIndex(YAW),direction.yaw()));
        packet.getProperties().getFloatProperties().add(new org.cloudburstmc.protocol.bedrock.data.entity.FloatEntityProperty(props.getPropertyIndex(ELEVATION),direction.elevation()));
        viewer.session().sendUpstreamPacket(packet);
    }

    private void warn(Throwable failure) {
        if (warned.compareAndSet(false,true)) plugin.getLogger().log(Level.WARNING,
                "Custom trident projectile selection failed; vanilla projectile retained.", failure);
    }

    private synchronized void attach() {
        if (closed) return;
        var map = Registries.JAVA_PACKET_TRANSLATORS.get();
        var current = map.get(ClientboundAddEntityPacket.class);
        if (current != null && !TranslatorChain.installed(current, hook)) {
            hook.original = current;
            map.put(ClientboundAddEntityPacket.class, hook);
        }
        hookAttached = current != null;
    }

    @Override public synchronized void close() {
        closed = true;
        if(orientationTask!=null)orientationTask.cancel();
        org.bukkit.event.HandlerList.unregisterAll(impactListener);
        tracked.clear();
        GeyserEvents.unregisterAll(registrar);
        if (hook.original != null) Registries.JAVA_PACKET_TRANSLATORS.get()
                .replace(ClientboundAddEntityPacket.class, hook, hook.original);
    }

    private final class Hook extends PacketTranslator<ClientboundAddEntityPacket> implements TranslatorChain.Link {
        private volatile PacketTranslator<? extends Packet> original;
        @SuppressWarnings("unchecked")
        @Override public void translate(GeyserSession session, ClientboundAddEntityPacket packet) {
            ((PacketTranslator<ClientboundAddEntityPacket>)original).translate(session, packet);
            try { spawned(session, packet); } catch (RuntimeException | LinkageError failure) { warn(failure); }
        }
        @Override public boolean shouldExecuteInEventLoop() { return original.shouldExecuteInEventLoop(); }
        @Override public Object next() { return original; }
    }
}
