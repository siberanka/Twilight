/* Copyright (c) 2026 siberanka. Twilight License, see LICENSE. */
package com.siberanka.twilight.integration.mob;

import com.google.gson.*;
import com.siberanka.twilight.geyser.PackCatalogJson;
import java.io.*;
import java.nio.file.*;
import java.util.*;
import java.util.regex.Pattern;
import java.util.zip.ZipFile;

/** Stable, pack-local rules for native Bedrock mob skins. Zero always means vanilla. */
public final class MobSkinCatalog {
    public static final String PATH="twilight/mob_skins.json";
    public static final String PROPERTY="twilight:mob_skin";
    public static final String LEVEL_PROPERTY="twilight:mob_skin_level";
    public static final int MAX_ID=32767;
    private static final Pattern IDENTIFIER = Pattern.compile("[a-z0-9_.-]{1,64}:[a-z0-9_./-]{1,256}");
    private static final Pattern TAG = Pattern.compile("\\*?[a-zA-Z0-9_.:-]{1,254}\\*?");
    private static final int MAX_BIOMES = 1024;
    public record Choice(int id,int weight) {}
    public record Rule(String variant,Set<String> biomes,String tag,List<Choice> choices) {
        public Rule { biomes=Set.copyOf(biomes);choices=List.copyOf(choices); }
        boolean matches(String variantKey,String biome,Set<String> tags) {
            if(variant!=null&&!variant.equals(variantKey))return false;
            if(!biomes.isEmpty()&&(biome==null||!biomes.contains(biome)))return false;
            if(tag==null)return true;
            boolean start=tag.startsWith("*"),end=tag.endsWith("*");
            int first = start ? 1 : 0;
            int last = end ? tag.length() - 1 : tag.length();
            if (last <= first) return false;
            String literal = tag.substring(first, last);
            if(literal.isEmpty())return false;
            return tags.stream().anyMatch(t->start&&end?t.contains(literal):start?t.endsWith(literal):end?t.startsWith(literal):t.equals(literal));
        }
        int choose(UUID entity) {
            int total=choices.stream().mapToInt(Choice::weight).sum();
            if(total<=0)return 0;
            int pick=Math.floorMod(entity.hashCode(),total);
            for(Choice choice:choices){pick-=choice.weight();if(pick<0)return choice.id();}
            return 0;
        }
    }
    public record Mob(String bedrock,String property,List<Rule> rules) {
        public Mob(String bedrock,List<Rule> rules){this(bedrock,PROPERTY,rules);}
        public Mob { rules=List.copyOf(rules); }
        public int select(UUID uuid,String variant,String biome,Set<String> tags) {
            for(Rule rule:rules)if(rule.matches(variant,biome,tags))return rule.choose(uuid);
            return 0;
        }
    }
    private final Map<String,Mob> mobs;
    private final Map<String,List<String>> channels;

    public MobSkinCatalog(Map<String,Mob> mobs){
        this.mobs=Map.copyOf(mobs);
        Map<String,List<String>> grouped = new HashMap<>();
        for (String channel : new TreeSet<>(mobs.keySet())) {
            int separator = channel.indexOf('#');
            String type = separator < 0 ? channel : channel.substring(0, separator);
            grouped.computeIfAbsent(type, ignored -> new ArrayList<>()).add(channel);
        }
        grouped.replaceAll((type, group) -> List.copyOf(group));
        this.channels = Map.copyOf(grouped);
    }
    public Map<String,Mob> mobs(){return mobs;}
    public boolean isEmpty(){return mobs.isEmpty();}
    public List<String> channels(String type){return channels.getOrDefault(type, List.of());}
    public static MobSkinCatalog read(Path pack) throws IOException {
        if(!Files.isRegularFile(pack))return new MobSkinCatalog(Map.of());
        try(ZipFile zip=new ZipFile(pack.toFile())){
            JsonObject catalog = PackCatalogJson.read(zip, PATH, 2 * 1024 * 1024);
            return catalog == null ? new MobSkinCatalog(Map.of()) : parse(catalog);
        }catch(RuntimeException bad){throw new IOException("Invalid mob skin catalog",bad);}
    }
    public JsonObject toJson(){
        JsonObject root=new JsonObject(),all=new JsonObject();
        root.addProperty("format",1);
        for(var entry:new TreeMap<>(mobs).entrySet()){
            JsonObject mob=new JsonObject();mob.addProperty("bedrock",entry.getValue().bedrock());mob.addProperty("property",entry.getValue().property());
            JsonArray rules=new JsonArray();
            for(Rule rule:entry.getValue().rules()){
                JsonObject r=new JsonObject();
                if(rule.variant()!=null)r.addProperty("variant",rule.variant());
                if(rule.tag()!=null)r.addProperty("tag",rule.tag());
                JsonArray biomes=new JsonArray();new TreeSet<>(rule.biomes()).forEach(biomes::add);r.add("biomes",biomes);
                JsonArray choices=new JsonArray();
                for(Choice choice:rule.choices()){
                    JsonObject c=new JsonObject();c.addProperty("id",choice.id());c.addProperty("weight",choice.weight());choices.add(c);
                }
                r.add("choices",choices);rules.add(r);
            }
            mob.add("rules",rules);all.add(entry.getKey(),mob);
        }
        root.add("mobs",all);return root;
    }
    static MobSkinCatalog parse(JsonObject root){
        if(root.get("format").getAsInt()!=1)throw new IllegalArgumentException("Unsupported skin catalog format");
        Map<String,Mob> all=new TreeMap<>();
        for(var entry:root.getAsJsonObject("mobs").entrySet()){
            if(all.size()>=32)break;
            JsonObject mob=entry.getValue().getAsJsonObject();
            String channel = entry.getKey();
            if (!channel.matches("minecraft:[a-z_]{1,64}(#(biome|level))?")) continue;
            String bedrock = mob.get("bedrock").getAsString();
            if (!bedrock.matches("minecraft:[a-z0-9_]{1,64}")) continue;
            List<Rule> rules=new ArrayList<>();
            for(JsonElement e:mob.getAsJsonArray("rules")){
                if(rules.size()>=128)break;
                JsonObject r=e.getAsJsonObject();
                String variant = r.has("variant") ? r.get("variant").getAsString() : null;
                String tag = r.has("tag") ? r.get("tag").getAsString() : null;
                if ((variant != null && !IDENTIFIER.matcher(variant).matches())
                        || (tag != null && !TAG.matcher(tag).matches())) continue;
                JsonArray biomeList = r.getAsJsonArray("biomes");
                if (biomeList.size() > MAX_BIOMES) continue;
                Set<String> biomes = new TreeSet<>();
                for (JsonElement b : biomeList) {
                    if (IDENTIFIER.matcher(b.getAsString()).matches()) biomes.add(b.getAsString());
                }
                if (!biomeList.isEmpty() && biomes.isEmpty()) continue;
                List<Choice> choices=new ArrayList<>();
                for(JsonElement c:r.getAsJsonArray("choices")){
                    if(choices.size()>=64)break;
                    JsonObject choice=c.getAsJsonObject();int id=choice.get("id").getAsInt(),weight=choice.get("weight").getAsInt();
                    if(id>=0&&id<=MAX_ID&&weight>0&&weight<=10000)choices.add(new Choice(id,weight));
                }
                if(!choices.isEmpty())rules.add(new Rule(variant,biomes,tag,choices));
            }
            String property=mob.has("property")?mob.get("property").getAsString():PROPERTY;
            if(!Set.of(PROPERTY,LEVEL_PROPERTY).contains(property))continue;
            if(!rules.isEmpty())all.put(channel,new Mob(bedrock,property,rules));
        }
        return new MobSkinCatalog(all);
    }
}
