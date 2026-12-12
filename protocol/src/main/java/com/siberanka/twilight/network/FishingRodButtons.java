/* Copyright (c) 2026 siberanka. Twilight License, see LICENSE. */
package com.siberanka.twilight.network;

import com.google.gson.*;
import com.siberanka.twilight.geyser.PackCatalogJson;
import java.nio.file.*;
import java.util.*;
import java.util.logging.Logger;
import java.util.zip.ZipFile;
import org.cloudburstmc.nbt.NbtMap;
import org.cloudburstmc.protocol.bedrock.data.definitions.ItemDefinition;
import org.cloudburstmc.protocol.bedrock.data.definitions.SimpleItemDefinition;
import org.cloudburstmc.protocol.bedrock.packet.BedrockPacket;
import org.cloudburstmc.protocol.bedrock.packet.ItemComponentPacket;

/** Add the documented touch-button affordance to mapped rods, without changing their server behaviour. */
public final class FishingRodButtons {
    private FishingRodButtons(){}
    public static Map<String,String> read(Path pack,Logger logger) {
        if(!Files.isRegularFile(pack))return Map.of();
        try(ZipFile zip=new ZipFile(pack.toFile())){
            JsonObject catalog = PackCatalogJson.read(zip, "twilight/geyser_item_mappings.json", 8 * 1024 * 1024);
            return catalog == null ? Map.of() : selectors(catalog.getAsJsonObject("items"));
        }catch(Exception failure){logger.warning("Fishing rod mappings unavailable: "+failure.getMessage());return Map.of();}
    }
    static Map<String,String> selectors(JsonObject items){
        if(items==null||!items.has("minecraft:fishing_rod"))return Map.of();
        Map<String,String> ids=new TreeMap<>();
        for(JsonElement value:items.getAsJsonArray("minecraft:fishing_rod")){
            JsonObject mapping=value.getAsJsonObject();
            String id=mapping.get("bedrock_identifier").getAsString();
            if(!id.matches("twilight:[a-z0-9_]+"))continue;
            boolean cast = isCast(mapping.get("predicate"));
            ids.put(id,cast?"Reel In":"Cast");
        }
        return Map.copyOf(ids);
    }

    public static boolean isCast(JsonElement predicate) {
        if (predicate instanceof JsonArray conditions) {
            for (JsonElement condition : conditions) {
                if (castCondition(condition)) return true;
            }
            return false;
        }
        return castCondition(predicate);
    }

    private static boolean castCondition(JsonElement predicate) {
        if (!(predicate instanceof JsonObject condition)) return false;
        JsonElement property = condition.get("property");
        JsonElement expected = condition.get("expected");
        return new JsonPrimitive("fishing_rod_cast").equals(property)
                && (expected == null || new JsonPrimitive(true).equals(expected));
    }
    public static void patch(BedrockPacket packet,Map<String,String> rods){
        if(rods.isEmpty()||!(packet instanceof ItemComponentPacket components))return;
        // Packet-local copy: don't mutate the shared Geyser registry definition.
        var list=components.getItems();
        for(int i=0;i<list.size();i++){
            ItemDefinition old=list.get(i);
            String label=rods.get(old.getIdentifier());
            if(label==null||!old.isComponentBased())continue;
            NbtMap data=old.getComponentData();
            if(data==null||!data.containsKey("components"))continue;
            NbtMap next=rewrite(data,label);
            if(next!=data)list.set(i,new SimpleItemDefinition(old.getIdentifier(),old.getRuntimeId(),
                    old.getVersion(),true,next));
        }
    }
    static NbtMap rewrite(NbtMap data,String label){
        if(!(data.get("components") instanceof NbtMap components)||components.containsKey("minecraft:interact_button"))return data;
        NbtMap updated=components.toBuilder().putCompound("minecraft:interact_button",
                NbtMap.builder().putString("value",label).build()).build();
        return data.toBuilder().putCompound("components",updated).build();
    }
}
