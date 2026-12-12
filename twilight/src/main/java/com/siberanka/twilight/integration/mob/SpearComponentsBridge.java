/* Copyright (c) 2026 siberanka. Twilight License, see LICENSE. */
package com.siberanka.twilight.integration.mob;

import com.siberanka.twilight.geyser.GeyserEvents;
import org.bukkit.plugin.Plugin;
import org.cloudburstmc.nbt.NbtMap;
import org.cloudburstmc.nbt.NbtMapBuilder;
import org.cloudburstmc.protocol.bedrock.data.definitions.SimpleItemDefinition;
import org.geysermc.geyser.api.event.EventRegistrar;
import org.geysermc.geyser.api.event.lifecycle.GeyserPostInitializeEvent;
import org.geysermc.geyser.api.event.lifecycle.GeyserPostReloadEvent;
import org.geysermc.geyser.registry.Registries;

import java.lang.reflect.Field;
import java.util.*;
import java.util.logging.Level;

/**
 * Geyser's custom item populator translates piercing/kinetic weapons but
 * currently omits their sustained use modifiers and two kinetic phase
 * conditions. Complete only Twilight spear component payloads before login.
 * No item ID swap, vanilla registry edit or inventory packet rewriting.
 */
public final class SpearComponentsBridge implements AutoCloseable {
    // Fallback timings from Mojang bedrock-samples, pinned reference
    // 15701fa9c13923f12662984c32c124327e40e3d3, behavior_pack/items/*_spear.json.
    record Profile(int delay,int dismount,int knockback,int damage,float speed,float multiplier,float swing) {}
    static final Map<String,Profile> PROFILES=Map.of(
        "wooden",new Profile(15,100,200,300,14,.7f,.65f),
        "stone",new Profile(14,90,180,275,13,.82f,.75f),
        "copper",new Profile(13,80,165,250,12,.82f,.85f),
        "iron",new Profile(12,50,135,225,11,.95f,.95f),
        "golden",new Profile(14,70,170,275,13,.7f,.95f),
        "diamond",new Profile(10,60,130,200,10,1.075f,1.05f),
        "netherite",new Profile(8,50,110,175,9,1.2f,1.15f));
    private final Plugin plugin;
    private final EventRegistrar registrar;
    private final Field componentsField;
    private final Map<SimpleItemDefinition,NbtMap> previous=new IdentityHashMap<>();
    private boolean closed;

    private SpearComponentsBridge(Plugin plugin) throws ReflectiveOperationException {
        this.plugin=plugin;
        registrar=EventRegistrar.of(plugin);
        // Cloudburst's SimpleItemDefinition is shared by the registry and
        // custom item mappings. Preserve its identity (the codec validates
        // it by identity) and replace only the immutable NBT payload.
        componentsField=SimpleItemDefinition.class.getDeclaredField("componentData");
        if(!componentsField.trySetAccessible())throw new IllegalAccessException("SimpleItemDefinition.componentData");
    }

    public static SpearComponentsBridge start(Plugin plugin) throws ReflectiveOperationException {
        var bridge=new SpearComponentsBridge(plugin);
        GeyserEvents.subscribe(bridge.registrar,GeyserPostInitializeEvent.class,event->bridge.patch());
        GeyserEvents.subscribe(bridge.registrar,GeyserPostReloadEvent.class,event->bridge.patch());
        return bridge;
    }

    static NbtMap complete(NbtMap root,NbtMap nativeRoot,String material) {
        Profile profile=Objects.requireNonNull(PROFILES.get(material));
        NbtMap old=root.getCompound("components");
        NbtMap nativeComponents=nativeRoot==null?NbtMap.EMPTY:nativeRoot.getCompound("components");
        NbtMapBuilder out=old.toBuilder();
        NbtMap reach=NbtMap.builder().putFloat("min",2f).putFloat("max",4.5f).build();
        NbtMap creativeReach=NbtMap.builder().putFloat("min",2f).putFloat("max",7.5f).build();
        NbtMap fallbackPiercing=NbtMap.builder().putCompound("reach",reach).putCompound("creative_reach",creativeReach).putFloat("hitbox_margin",.25f).build();
        NbtMap fallbackKinetic=fallbackPiercing.toBuilder().putShort("delay",(short)profile.delay())
            .putFloat("damage_modifier",0f).putFloat("damage_multiplier",profile.multiplier())
            .putCompound("dismount_conditions",condition(profile.dismount(),"min_speed",profile.speed()))
            .putCompound("knockback_conditions",condition(profile.knockback(),"min_speed",5.1f))
            .putCompound("damage_conditions",condition(profile.damage(),"min_relative_speed",4.6f)).build();
        // Keep actual custom reach/delay/dismount if Geyser supplied them;
        // fill missing native phase settings, not the item's identity or art.
        out.putCompound("minecraft:kinetic_weapon",merge(fallbackKinetic,nativeComponents.getCompound("minecraft:kinetic_weapon"),old.getCompound("minecraft:kinetic_weapon")));
        out.putCompound("minecraft:piercing_weapon",merge(fallbackPiercing,nativeComponents.getCompound("minecraft:piercing_weapon"),old.getCompound("minecraft:piercing_weapon")));
        NbtMap fallbackUse=NbtMap.builder().putFloat("use_duration",3600f).putBoolean("emit_vibrations",false)
                .putString("start_sound","item."+material+"_spear.use").putFloat("movement_modifier",1f).build();
        out.putCompound("minecraft:use_modifiers",merge(fallbackUse,nativeComponents.getCompound("minecraft:use_modifiers"),NbtMap.EMPTY));
        if(!old.containsKey("minecraft:swing_duration"))
            out.putCompound("minecraft:swing_duration",merge(NbtMap.builder().putFloat("value",profile.swing()).build(),nativeComponents.getCompound("minecraft:swing_duration"),NbtMap.EMPTY));
        if(nativeComponents.containsKey("minecraft:swing_sounds"))
            out.putCompound("minecraft:swing_sounds",nativeComponents.getCompound("minecraft:swing_sounds"));
        if(!old.containsKey("minecraft:cooldown"))
            out.putCompound("minecraft:cooldown",merge(NbtMap.builder().putString("category","spear").putFloat("duration",profile.swing()).putString("type","attack").build(),nativeComponents.getCompound("minecraft:cooldown"),NbtMap.EMPTY));
        NbtMap nativeProperties=nativeComponents.getCompound("item_properties");
        NbtMapBuilder itemProperties=old.getCompound("item_properties").toBuilder();
        itemProperties.putInt("use_duration",nativeProperties.getInt("use_duration",72000));
        // Like a native spear, do not treat a sustained touch attack as
        // creative instant block destruction. Server-side combat is intact.
        itemProperties.putBoolean("can_destroy_in_creative",false);
        out.putCompound("minecraft:can_destroy_in_creative",NbtMap.builder().putBoolean("value",false).build());
        out.putCompound("item_properties",itemProperties.build());
        return root.toBuilder().putCompound("components",out.build()).build();
    }
    private static NbtMap condition(int duration,String key,float speed) {
        return NbtMap.builder().putShort("max_duration",(short)duration).putFloat(key,speed).build();
    }
    private static NbtMap merge(NbtMap fallback,NbtMap nativeData,NbtMap custom) {
        NbtMapBuilder builder=fallback.toBuilder();
        builder.putAll(nativeData);builder.putAll(custom);
        return builder.build();
    }

    private synchronized void patch() {
        if(closed)return;
        int count=0;
        try {
            // Registries are finalized before GeyserPostInitializeEvent.
            // A reload creates new definitions; drop references to old ones.
            Set<SimpleItemDefinition> live=Collections.newSetFromMap(new IdentityHashMap<>());
            // Geyser shades fastutil in its distributed jar. Calling values()
            // through the compile-time Int2ObjectMap would link to the
            // unshaded class. Cross the boundary as a standard Java Map.
            Object registry = Registries.ITEMS.getClass().getMethod("get").invoke(Registries.ITEMS);
            if (!(registry instanceof Map<?,?> versions))
                throw new IllegalStateException("Unexpected Geyser item registry type");
            for (Object version : versions.values()) {
                if (!(version instanceof org.geysermc.geyser.registry.type.ItemMappings mappings)) continue;
                for(String material:PROFILES.keySet()) {
                var mapping=mappings.getMapping("minecraft:"+material+"_spear");
                if(mapping==null || mapping.getCustomItemDefinitions()==null)continue;
                NbtMap nativeNbt=mapping.getBedrockDefinition() instanceof SimpleItemDefinition nativeDef?nativeDef.getComponentData():null;
                for(var custom:mapping.getCustomItemDefinitions().values()) {
                    if(!(custom.itemDefinition() instanceof SimpleItemDefinition definition)
                            || !definition.getIdentifier().startsWith("twilight:"))continue;
                    NbtMap current=definition.getComponentData();
                    if(current==null||!current.containsKey("components"))continue;
                    live.add(definition);
                    NbtMap patched=complete(current,nativeNbt,material);
                    if(!patched.equals(current)) {
                        previous.putIfAbsent(definition,current);
                        componentsField.set(definition,patched);
                        count++;
                    }
                }
            }
            }
            previous.keySet().retainAll(live);
            if(count>0)plugin.getLogger().info("Completed native use components for "+count+" Twilight spear definitions (all supported Bedrock protocols).");
        } catch(ReflectiveOperationException | RuntimeException | LinkageError failure) {
            plugin.getLogger().log(Level.WARNING,"Could not complete custom spear use components on this Geyser build.",failure);
        }
    }

    @Override public synchronized void close() {
        closed=true;
        GeyserEvents.unregisterAll(registrar);
        for(var entry:previous.entrySet())try {
            componentsField.set(entry.getKey(),entry.getValue());
        } catch(ReflectiveOperationException | RuntimeException failure) {
            plugin.getLogger().log(Level.WARNING,"Could not restore custom spear component payload.",failure);
        }
        previous.clear();
    }
}
