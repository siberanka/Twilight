/* Copyright (c) 2026 siberanka. Twilight License, see LICENSE. */
package com.siberanka.twilight.integration.mob;

import com.siberanka.twilight.geyser.GeyserEvents;
import com.siberanka.twilight.geyser.ContentGenerations;
import com.siberanka.twilight.geyser.RuntimeContent;
import com.siberanka.twilight.geyser.TranslatorChain;
import org.bukkit.Bukkit;
import org.bukkit.Keyed;
import org.bukkit.plugin.Plugin;
import org.geysermc.geyser.api.entity.property.type.GeyserIntEntityProperty;
import org.geysermc.geyser.api.event.EventRegistrar;
import org.geysermc.geyser.api.event.bedrock.SessionInitializeEvent;
import org.geysermc.geyser.api.event.bedrock.SessionDisconnectEvent;
import org.geysermc.geyser.api.event.lifecycle.*;
import org.geysermc.geyser.api.util.Identifier;
import org.geysermc.geyser.entity.type.Entity;
import org.geysermc.geyser.registry.Registries;
import org.geysermc.geyser.session.GeyserSession;
import org.geysermc.geyser.translator.protocol.PacketTranslator;
import org.geysermc.mcprotocollib.network.packet.Packet;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.entity.ClientboundAddEntityPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.entity.ClientboundSetEntityDataPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.entity.ClientboundRemoveEntitiesPacket;
import java.io.IOException;
import java.nio.file.Path;
import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.Semaphore;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.logging.Level;

/** Paper-local runtime selection. Original Geyser translators always run first. */
public final class MobSkinBridge implements AutoCloseable {
    private static final int MAX_TRACKED_PER_SESSION = 4096;
    private static final int REFRESH_PER_TICK = 32;
    private final Plugin plugin;
    private record Generation(MobSkinCatalog catalog, Map<String, GeyserIntEntityProperty> properties) {
        Generation { properties = Map.copyOf(properties); }
    }
    private final Path pack;
    private final MobSkinCatalog initialCatalog;
    private final ContentGenerations<Generation> generations;
    private volatile boolean registered;
    private final AtomicBoolean refreshWarning = new AtomicBoolean();
    private final EventRegistrar registrar;
    private final Map<GeyserSession,Map<Integer,Tracked>> tracked=Collections.synchronizedMap(new WeakHashMap<>());
    private final List<Hook<?>> hooks=new ArrayList<>();
    private final AtomicBoolean logged=new AtomicBoolean();
    private final Semaphore pendingUpdates = new Semaphore(256);
    // The Bukkit refresh task alone advances these across ticks.
    private Iterator<Map.Entry<GeyserSession, Map<Integer, Tracked>>> refreshSessions = Collections.emptyIterator();
    private Iterator<Map.Entry<Integer, Tracked>> refreshEntities = Collections.emptyIterator();
    private GeyserSession refreshSession;
    private volatile boolean closed;
    private volatile boolean hooksAttached;
    private org.bukkit.scheduler.BukkitTask refreshTask;

    private static final class Tracked {
        final UUID uuid;final String type;
        volatile long last;final Map<String,Integer> applied=new ConcurrentHashMap<>();
        final AtomicBoolean pending=new AtomicBoolean();
        Tracked(UUID uuid,String type){this.uuid=uuid;this.type=type;}
    }
    private MobSkinBridge(Plugin plugin,Path pack,MobSkinCatalog catalog){
        this.plugin=plugin;this.pack=pack;this.initialCatalog=catalog;this.registrar=EventRegistrar.of(plugin);
        this.generations = new ContentGenerations<>(new Generation(catalog, Map.of()));
        hooks.add(new Hook<>(ClientboundAddEntityPacket.class,(session,packet)->{
            String type="minecraft:"+packet.getType().name().toLowerCase(Locale.ROOT);
            if(generations.of(session).catalog().channels(type).isEmpty())return;
            Entity entity=session.getEntityCache().getEntityByJavaId(packet.getEntityId());
            if(entity==null||!entity.isValid()||entity.uuid()==null)return;
            Map<Integer,Tracked> map=entities(session);
            if(map.size()>=MAX_TRACKED_PER_SESSION && !map.containsKey(packet.getEntityId()))return;
            Tracked state=new Tracked(entity.uuid(),type);
            map.put(packet.getEntityId(),state);
            update(session,packet.getEntityId(),state,true);
        }));
        hooks.add(new Hook<>(ClientboundSetEntityDataPacket.class,(session,packet)->{
            Tracked state=entities(session).get(packet.getEntityId());
            if(state!=null)update(session,packet.getEntityId(),state,false);
        }));
        hooks.add(new Hook<>(ClientboundRemoveEntitiesPacket.class,(session,packet)->{
            Map<Integer,Tracked> map=entities(session);
            for(int id:packet.getEntityIds())map.remove(id);
        }));
    }
    public MobSkinCatalog catalog() { return generations.active().catalog(); }

    /** Content publication for runtime refreshes. */
    public RuntimeContent.Part content() { return generations; }

    static MobSkinCatalog refreshCatalog(Path pack, MobSkinCatalog previous, java.util.function.Consumer<IOException> warning) {
        try {
            if (!java.nio.file.Files.isRegularFile(pack) || !java.nio.file.Files.isReadable(pack)) throw new IOException("Pack is unreadable");
            return MobSkinCatalog.read(pack);
        } catch (IOException failure) {
            warning.accept(failure);
            return previous;
        }
    }

    static boolean shouldStart(MobSkinCatalog catalog, boolean refreshable) {
        return refreshable || !catalog.isEmpty();
    }

    public Map<String, MobSkinCatalog.Mob> activeCatalog() {
        if (closed || !hooksAttached) return Map.of();
        Generation generation = generations.active();
        Map<String, MobSkinCatalog.Mob> active = new HashMap<>();
        for (String channel : generation.properties().keySet()) active.put(channel, generation.catalog().mobs().get(channel));
        return Map.copyOf(active);
    }

    public static boolean runtimeSupported() {
        if (com.siberanka.twilight.integration.model.EntityModelRuntime.isFolia()) return false;
        try {
            Bukkit.class.getMethod("getEntity", UUID.class);
            return true;
        } catch (NoSuchMethodException unavailable) {
            return false;
        }
    }

    public static MobSkinBridge start(Plugin plugin,Path pack)throws IOException{
        return start(plugin, pack, false);
    }
    public static MobSkinBridge start(Plugin plugin,Path pack,boolean refreshable)throws IOException{
        MobSkinCatalog catalog=MobSkinCatalog.read(pack);
        if(!shouldStart(catalog, refreshable))return null;
        // Bukkit world reads here require the ordinary Paper main thread; never read another Folia region.
        if (!runtimeSupported()) {
            plugin.getLogger().warning("Native mob skins need main-thread UUID entity lookup; vanilla appearances are retained.");
            return null;
        }
        MobSkinBridge bridge=new MobSkinBridge(plugin,pack,catalog);
        GeyserEvents.subscribe(bridge.registrar,GeyserDefineEntityPropertiesEvent.class,event->{
            MobSkinCatalog current = bridge.initialCatalog;
            if (bridge.registered) {
                current = refreshCatalog(bridge.pack, bridge.generations.active().catalog(), failure -> {
                    if (bridge.refreshWarning.compareAndSet(false, true)) plugin.getLogger().log(Level.WARNING, "Could not read the refreshed mob skin catalog; retaining the previous catalog.", failure);
                });
            }
            bridge.registered = true;
            Map<String, GeyserIntEntityProperty> properties = new HashMap<>();
            for(var entry:current.mobs().entrySet()){
                try{
                    GeyserIntEntityProperty property=event.registerIntegerProperty(Identifier.of(entry.getValue().bedrock()),
                            Identifier.of(entry.getValue().property()),0,MobSkinCatalog.MAX_ID,0);
                    properties.put(entry.getKey(),property);
                }catch(RuntimeException failure){bridge.warn(failure);}
            }
            bridge.generations.define(new Generation(current, properties));
        });
        GeyserEvents.subscribe(bridge.registrar,SessionInitializeEvent.class,event->bridge.generations.pin(event.connection()));
        GeyserEvents.subscribe(bridge.registrar,SessionDisconnectEvent.class,event->bridge.generations.forget(event.connection()));
        GeyserEvents.subscribe(bridge.registrar,GeyserPostInitializeEvent.class,event->bridge.attach());
        GeyserEvents.subscribe(bridge.registrar,GeyserPostReloadEvent.class,event->bridge.attach());
        if(Registries.JAVA_PACKET_TRANSLATORS.get().get(ClientboundAddEntityPacket.class)!=null)bridge.attach();
        // Metadata need not change when a mob crosses a biome or receives a scoreboard tag.
        // Revisit a bounded rotating slice of tracked entities on the Paper thread.
        bridge.refreshTask = Bukkit.getScheduler().runTaskTimer(plugin, bridge::refreshTracked, 1L, 1L);
        plugin.getLogger().info("Loaded native mob skin rules for "+catalog.mobs().size()+" entity types.");
        return bridge;
    }
    private Map<Integer,Tracked> entities(GeyserSession session){
        synchronized(tracked){return tracked.computeIfAbsent(session,ignored->new ConcurrentHashMap<>());}
    }
    private void refreshTracked() {
        if (closed) return;
        if (!refreshEntities.hasNext() && !refreshSessions.hasNext()) {
            List<Map.Entry<GeyserSession, Map<Integer, Tracked>>> sessions = new ArrayList<>();
            synchronized (tracked) {
                tracked.entrySet().removeIf(entry -> entry.getKey() == null || entry.getKey().isClosed());
                tracked.forEach((session, entries) -> {
                    if (session != null && !entries.isEmpty()) sessions.add(Map.entry(session, entries));
                });
            }
            refreshSessions = sessions.iterator();
        }
        for (int budget = 0; budget < REFRESH_PER_TICK; budget++) {
            if (!refreshEntities.hasNext() || refreshSession.isClosed()) {
                if (!refreshSessions.hasNext()) {
                    refreshEntities = Collections.emptyIterator();
                    refreshSession = null;
                    return;
                }
                var session = refreshSessions.next();
                refreshSession = session.getKey();
                refreshEntities = session.getValue().entrySet().iterator();
            } else {
                var entry = refreshEntities.next();
                update(refreshSession, entry.getKey(), entry.getValue(), false);
            }
        }
    }
    private void update(GeyserSession session,int id,Tracked state,boolean force){
        Generation generation = generations.of(session);
        MobSkinCatalog catalog = generation.catalog();
        Map<String, GeyserIntEntityProperty> properties = generation.properties();
        List<String> channels=catalog.channels(state.type);
        if(closed||session.isClosed()||channels.stream().noneMatch(properties::containsKey))return;
        long now=System.nanoTime();
        if(!force&&now-state.last<1_000_000_000L)return;
        if(!state.pending.compareAndSet(false,true))return;
        if (!pendingUpdates.tryAcquire()) {
            state.pending.set(false);
            return;
        }
        state.last=now;
        try{
            Bukkit.getScheduler().runTask(plugin,()->{
                try{
                    if(closed||session.isClosed())return;
                    var bukkit=Bukkit.getEntity(state.uuid);
                    if(bukkit==null||!bukkit.isValid())return;
                    String variant=variant(bukkit),biome=biome(bukkit);
                    Map<String,Integer> selected=new TreeMap<>();
                    Set<String> tags=bukkit.getScoreboardTags();
                    for(String channel:channels)selected.put(channel,catalog.mobs().get(channel).select(state.uuid,variant,biome,tags));
                    session.executeInEventLoop(()->{
                        if(closed||session.isClosed()||entities(session).get(id)!=state)return;
                        Entity current=session.getEntityCache().getEntityByJavaId(id);
                        if(current==null||!current.isValid()||!state.uuid.equals(current.uuid()))return;
                        for(var entry:selected.entrySet()){
                            String channel=entry.getKey();int chosen=entry.getValue();
                            if(state.applied.getOrDefault(channel,-1)==chosen)continue;
                            GeyserIntEntityProperty property=properties.get(channel);
                            if(property==null)continue;
                            try{current.updateProperty(property,chosen);current.updateBedrockMetadata();state.applied.put(channel,chosen);}
                            catch(RuntimeException|LinkageError failed){warn(failed);}
                        }
                    });
                }catch(RuntimeException|LinkageError failed){warn(failed);}
                finally{state.pending.set(false); pendingUpdates.release();}
            });
        }catch(RuntimeException | LinkageError failed){state.pending.set(false);pendingUpdates.release();warn(failed);}
    }
    /** Resolve registry keys without pinning this plugin to a particular Paper NMS version. */
    static String variant(org.bukkit.entity.Entity entity){
        Object handle=call(entity,"getHandle");
        String value=key(call(handle,"getVariant"));
        if(value!=null)return value;
        for(String method:List.of("getVariant","getCatType","getFrogType")){
            value=key(call(entity,method));
            if(value!=null)return value;
        }
        return null;
    }
    static String biome(org.bukkit.entity.Entity entity){
        Object handle=call(entity,"getHandle");
        Object level=call(handle,"level"),pos=call(handle,"blockPosition");
        if(level!=null&&pos!=null){
            try{
                for(var method:level.getClass().getMethods()){
                    if(!method.getName().equals("getBiome")||method.getParameterCount()!=1||
                            !method.getParameterTypes()[0].isInstance(pos))continue;
                    String value=key(method.invoke(level,pos));
                    if(value!=null)return value;
                }
            }catch(ReflectiveOperationException|RuntimeException ignored){}
        }
        return key(entity.getLocation().getBlock().getBiome());
    }
    private static String key(Object object){
        if(object==null)return null;
        if(object instanceof Keyed keyed){
            try{return checked(keyed.getKey().toString());}catch(RuntimeException ignored){}
        }
        Object unwrapped=call(object,"unwrapKey");
        if(unwrapped instanceof Optional<?> optional&&optional.isPresent()){
            Object resource=optional.get();
            for(String method:List.of("location","identifier")){
                Object loc=call(resource,method);
                if(loc!=null){String v=checked(loc.toString());if(v!=null)return v;}
            }
        }
        for(String method:List.of("getKey","getKeyOrThrow","key")){
            Object loc=call(object,method);
            if(loc!=null){String v=checked(loc.toString());if(v!=null)return v;}
        }
        // Registry holders on newer Paper can expose their key through a different accessor.
        Object identifier=call(object,"identifier");
        if(identifier!=null){String v=checked(identifier.toString());if(v!=null)return v;}
        return checked(object.toString());
    }
    private static String checked(String value){return value.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")?value:null;}
    private static Object call(Object target,String method){
        if(target==null)return null;
        try{return target.getClass().getMethod(method).invoke(target);}
        catch(ReflectiveOperationException|RuntimeException|LinkageError ignored){return null;}
    }
    private void warn(Throwable failure){
        if(logged.compareAndSet(false,true))plugin.getLogger().log(Level.WARNING,
                "Native mob skin selection failed; affected entities keep vanilla appearances.",failure);
    }
    private synchronized void attach(){
        if(closed)return;
        var translators=Registries.JAVA_PACKET_TRANSLATORS.get();
        boolean complete = true;
        for(Hook<?> hook:hooks){
            var current=translators.get(hook.type);
            if (current == null) {
                complete = false;
                continue;
            }
            if(TranslatorChain.installed(current,hook))continue;
            hook.original=current;translators.put(hook.type,hook);
        }
        hooksAttached = complete;
    }
    @Override public synchronized void close(){
        closed=true;if(refreshTask!=null)refreshTask.cancel();GeyserEvents.unregisterAll(registrar);
        var translators=Registries.JAVA_PACKET_TRANSLATORS.get();
        for(Hook<?> hook:hooks)if(hook.original!=null)translators.replace(hook.type,hook,hook.original);
        tracked.clear();generations.clear();
    }
    @FunctionalInterface private interface Action<P>{void run(GeyserSession session,P packet);}
    private final class Hook<P extends Packet> extends PacketTranslator<P> implements TranslatorChain.Link{
        private final Class<P> type;private final Action<P> action;
        private volatile PacketTranslator<? extends Packet> original;
        Hook(Class<P> type,Action<P> action){this.type=type;this.action=action;}
        @SuppressWarnings("unchecked") @Override public void translate(GeyserSession session,P packet){
            ((PacketTranslator<P>)original).translate(session,packet);
            try{action.run(session,packet);}catch(RuntimeException|LinkageError failure){warn(failure);}
        }
        @Override public boolean shouldExecuteInEventLoop(){return original.shouldExecuteInEventLoop();}
        @Override public Object next(){return original;}
    }
}
