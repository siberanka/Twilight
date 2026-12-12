/* Copyright (c) 2026 siberanka. Twilight License, see LICENSE. */
package com.siberanka.twilight.compiler;

import com.google.gson.*;
import com.siberanka.twilight.integration.mob.MobSkinCatalog;
import com.siberanka.twilight.integration.mob.MobSkinCatalog.*;
import com.siberanka.twilight.source.ResourceIndex;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.*;

/** Native variants and common OptiFine random-entity skin rules. Never globally recolours conditional skins. */
final class MobVariantCompiler {
    private static final int MAX_RULE_BYTES = 128 * 1024;
    private static final int MAX_RULE_FILES = 4_096;
    private static final long MAX_TOTAL_RULE_BYTES = 16L * 1024 * 1024;
    private static final int MAX_OPTIFINE_PRIORITIES = 128;
    private static final long MAX_SKIN_PIXELS = 8_388_608;
    private static final long MAX_GENERATED_BYTES = 32L * 1024 * 1024;
    record Type(String javaName,String bedrockName,String controller,String render,boolean separateBaby) {}
    private static final Map<String,Type> TYPES=new TreeMap<>();
    static {
        type("cat","cat","cat.v2","cat.v2",true);
        type("chicken","chicken","chicken.v3","chicken.v3",true);
        type("cow","cow","cow.v3","cow.v3",true);
        type("pig","pig","pig.v4","pig.v4",true);
        type("frog","frog","frog","frog",false);
        type("wolf","wolf","wolf.v2","wolf.v2",true);
        type("skeleton","skeleton","skeleton","skeleton",false);
        type("zombie","zombie","zombie.v2","zombie.v2",true);
        type("slime","slime","slime","slime",false);
        type("silverfish","silverfish","silverfish","silverfish",false);
        type("zombified_piglin","zombie_pigman","zombie_pigman.v2","zombie_pigman.v2",true);
        TYPES.put("villager#biome",new Type("villager#biome","villager_v2","villager_v3","controller.render.villager_v3_masked",true));
        TYPES.put("villager#level",new Type("villager#level","villager_v2","villager_v3","controller.render.villager_v3_level",true));
    }
    private static void type(String javaName,String bedrock,String controller,String render,boolean baby){
        TYPES.put(javaName,new Type(javaName,bedrock,controller,"controller.render."+render,baby));
    }
    private record Skin(int id,Map<String,String> roles) {}
    private final ResourceIndex resources;
    private final BedrockReference reference;
    private final Map<String,byte[]> output;
    private final List<String> notices;
    private final Map<String,List<Rule>> rules=new TreeMap<>();
    private final Map<String,Map<Integer,Skin>> skins=new TreeMap<>();
    private final Map<String,Map<String,byte[]>> texturesByMob = new HashMap<>();
    private final Map<String,Map<Integer,String>> fingerprints=new HashMap<>();
    private long skinPixels;
    private long ruleBytes;
    private long skinSourceBytes;
    private long generatedBytes;
    private int unsupported;
    record Result(int mobs,int rules,int skins,int unsupported) {}
    MobVariantCompiler(ResourceIndex resources,BedrockReference reference,Map<String,byte[]> output,List<String> notices){
        this.resources=resources;this.reference=reference;this.output=output;this.notices=notices;
    }

    Result compile(){
        int files = 0;
        for(String path:resources.pathsStartingWith("data/")){
            String[] p=path.split("/",4);
            if(p.length!=4||!p[2].endsWith("_variant")||!p[3].endsWith(".json")||p[3].contains("._"))continue;
            String type=p[2].substring(0,p[2].length()-8);
            if(!TYPES.containsKey(type))continue;
            if (++files > MAX_RULE_FILES) {
                skip("catalog", "native variant file limit reached");
                break;
            }
            try {nativeVariant(type,p[1]+":"+p[3].substring(0,p[3].length()-5),path);}
            catch(IOException|RuntimeException failure){skip(path,failure.getMessage());}
            if (ruleBytes >= MAX_TOTAL_RULE_BYTES) break;
        }
        files = 0;
        for(String path:resources.pathsStartingWith("assets/")){
            if(!path.endsWith(".properties")||!(path.contains("/optifine/mob/")||path.contains("/optifine/random/entity/")))continue;
            if (++files > MAX_RULE_FILES) {
                skip("catalog", "OptiFine rule file limit reached");
                break;
            }
            try{optifine(path);}catch(IOException|RuntimeException failure){skip(path,failure.getMessage());}
            if (ruleBytes >= MAX_TOTAL_RULE_BYTES) break;
        }
        Map<String,Mob> catalog=new TreeMap<>();int totalRules=0,totalSkins=0;
        for(var entry:rules.entrySet()){
            String type=entry.getKey();
            if(type.startsWith("villager#"))continue;
            try{
                Type info=TYPES.get(type);
                Map<Integer,Skin> used=skins.getOrDefault(type,Map.of());
                if(used.isEmpty())continue;
                patch(info,used);
                output.putAll(texturesByMob.get(type));
                catalog.put("minecraft:"+type,new Mob("minecraft:"+info.bedrockName(),entry.getValue()));
                totalRules+=entry.getValue().size();totalSkins+=used.size();
            }catch(IOException|RuntimeException failure){skip(type,"native Bedrock renderer unavailable: "+failure.getMessage());}
        }
        try {
            List<String> layers=List.of("villager#biome","villager#level").stream().filter(k->rules.containsKey(k)&&skins.containsKey(k)).toList();
            if(!layers.isEmpty()){
                patchVillager(layers);
                for(String layer:layers){
                    output.putAll(texturesByMob.get(layer));
                    String property=layer.endsWith("#level")?MobSkinCatalog.LEVEL_PROPERTY:MobSkinCatalog.PROPERTY;
                    catalog.put("minecraft:"+layer,new Mob("minecraft:villager_v2",property,rules.get(layer)));
                    totalRules+=rules.get(layer).size();totalSkins+=skins.get(layer).size();
                }
            }
        }catch(IOException|RuntimeException failure){skip("villager","native layered renderer unavailable: "+failure.getMessage());}
        if(!catalog.isEmpty())output.put(MobSkinCatalog.PATH,BedrockPackCompiler.jsonBytes(new MobSkinCatalog(catalog).toJson()));
        return new Result(catalog.size(),totalRules,totalSkins,unsupported);
    }

    private void nativeVariant(String type,String id,String path)throws IOException{
        var definition = resources.find(path).orElseThrow();
        if (rules.getOrDefault(type, List.of()).size() >= 128) return;
        if (!reserveRuleBytes(path, definition.size())) return;
        JsonObject json=json(definition.readBytes());
        // Vanilla variants with custom assets are also supported; unmodified vanilla assets aren't emitted.
        if(json.has("model")&&!Set.of("normal","minecraft:normal").contains(json.get("model").getAsString())){
            skip(path,"custom geometry model is not supported");return;
        }
        Map<String,String> roles=new TreeMap<>();
        asset(roles,"adult",str(json,"asset_id"));
        asset(roles,"baby",str(json,"baby_asset_id"));
        for(String field:List.of("assets","baby_assets")){
            if(!json.has(field)||!json.get(field).isJsonObject())continue;
            for(var e:json.getAsJsonObject(field).entrySet()){
                if(!Set.of("wild","angry","tame").contains(e.getKey())||!e.getValue().isJsonPrimitive())continue;
                asset(roles,(field.equals("baby_assets")?"baby_":"adult_")+e.getKey(),e.getValue().getAsString());
            }
        }
        if(roles.isEmpty())return;
        int skin=skin(type,roles);
        if(skin>0)addRule(type,new Rule(id,Set.of(),null,List.of(new Choice(skin,1))));
    }
    private void asset(Map<String,String> roles,String role,String id){
        if(id==null||!id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+")||id.contains(".."))return;
        String[] p=id.split(":",2);
        String path="assets/"+p[0]+"/textures/"+p[1]+".png";
        if(resources.find(path).isPresent())roles.put(role,path);
    }
    private void optifine(String path)throws IOException{
        String name=path.substring(path.lastIndexOf('/')+1,path.length()-11);
        String type=name;
        if(path.endsWith("/villager/type/plains.properties"))type="villager#biome";
        if(path.endsWith("/villager/profession_level/diamond.properties"))type="villager#level";
        if(!TYPES.containsKey(type)){
            skip(path,"layered or unknown OptiFine mob rule");return;
        }
        var asset=resources.find(path).orElseThrow();
        if (!reserveRuleBytes(path, asset.size())) return;
        Properties properties=new Properties();
        properties.load(new StringReader(asset.readUtf8()));
        TreeSet<Integer> priorities=new TreeSet<>();
        Set<Integer> unsupportedPriorities = new HashSet<>();
        for(String key:properties.stringPropertyNames()){
            String[] parts = key.split("\\.", 3);
            if (parts.length < 2 || !parts[1].matches("[1-9][0-9]{0,8}")) continue;
            int priority = Integer.parseInt(parts[1]);
            if (parts.length == 2 && Set.of("skins", "textures").contains(parts[0])) priorities.add(priority);
            else if (!(parts.length == 2 && Set.of("weights", "biomes").contains(parts[0]))
                    && !(parts.length == 3 && parts[0].equals("nbt") && parts[2].equals("Tags")))
                unsupportedPriorities.add(priority);
        }
        int checked = 0;
        for(int priority:priorities){
            if (rules.getOrDefault(type, List.of()).size() >= 128) break;
            if (++checked > MAX_OPTIFINE_PRIORITIES) {
                skip(path, "OptiFine priority limit reached");
                break;
            }
            String suffix="."+priority;
            if(unsupportedPriorities.contains(priority)){skip(path,"unsupported OptiFine predicate "+priority);continue;}
            String raw=properties.getProperty("skins"+suffix,properties.getProperty("textures"+suffix,""));
            if(raw.isBlank())continue;
            List<Integer> nums=numbers(raw),weights=numbers(properties.getProperty("weights"+suffix,""));
            Set<String> biomes=new TreeSet<>();
            for(String b:properties.getProperty("biomes"+suffix,"").trim().split("\\s+")){
                if(b.isBlank())continue;
                if(!b.matches("[a-z0-9_.-]+(?::[a-z0-9_./-]+)?")){biomes.clear();biomes.add("invalid:unsupported");break;}
                biomes.add(b.contains(":")?b:"minecraft:"+b);
            }
            String tag=properties.getProperty("nbt"+suffix+".Tags");
            if(tag!=null&&(tag.length()>256||!tag.matches("\\*?[a-zA-Z0-9_.:-]+\\*?"))){
                skip(path,"unsupported tag expression");continue;
            }
            List<Choice> choices=new ArrayList<>();
            for(int i=0;i<nums.size();i++){
                int number=nums.get(i),weight=i<weights.size()?weights.get(i):1;
                if(weight<=0||weight>10000)continue;
                if(number==1){choices.add(new Choice(0,weight));continue;}
                String texture=path.substring(0,path.length()-11)+number+".png";
                if(resources.find(texture).isEmpty()){skip(path,"missing skin "+texture);continue;}
                int id=skin(type,Map.of("adult",texture));
                if(id>0)choices.add(new Choice(id,weight));
            }
            if(!choices.isEmpty())addRule(type,new Rule(null,biomes,tag,choices));
        }
    }
    private static List<Integer> numbers(String raw){
        List<Integer> out=new ArrayList<>();
        for(String value:raw.trim().split("\\s+")){
            if(value.isBlank())continue;
            if(value.matches("\\d{1,4}"))out.add(Integer.parseInt(value));
            else if(value.matches("\\d{1,4}-\\d{1,4}")){
                String[] p=value.split("-");int a=Integer.parseInt(p[0]),b=Integer.parseInt(p[1]);
                for(int i=a;i<=b&&out.size()<64;i++)out.add(i);
            }
            if(out.size()>=64)break;
        }
        return out;
    }
    private void addRule(String type,Rule rule){
        List<Rule> list=rules.computeIfAbsent(type,k->new ArrayList<>());
        if(list.size()<128)list.add(rule);
    }
    private int skin(String type,Map<String,String> sources)throws IOException{
        Map<String,String> ordered=new TreeMap<>(sources);
        String key=type+"|"+ordered;
        int id=stableId(key);
        Map<Integer,String> used=fingerprints.computeIfAbsent(type,k->new HashMap<>());
        String existing=used.get(id);
        if(existing!=null&&!existing.equals(key)){skip(type,"stable skin id collision for "+sources);return 0;}
        Map<Integer,Skin> mob=skins.computeIfAbsent(type,k->new TreeMap<>());
        if(mob.containsKey(id))return id;
        if(mob.size()>=64){skip(type,"skin limit reached");return 0;}
        Map<String,String> roles=new TreeMap<>();
        Map<String,byte[]> generated=new LinkedHashMap<>();
        for(var entry:ordered.entrySet()){
            var source=resources.find(entry.getValue()).orElseThrow();
            if(source.size()>MobTextureCompiler.MAX_PNG_BYTES)throw new IOException("mob skin too large");
            if (skinPixels >= MAX_SKIN_PIXELS || generatedBytes >= MAX_GENERATED_BYTES
                    || source.size() > MAX_GENERATED_BYTES - skinSourceBytes)
                throw new IOException("mob skin budget exhausted");
            skinSourceBytes += source.size();
            String texture="textures/twilight_mobs/"+type.replace('#','_')+"_"+id+"_"+entry.getKey();
            var image = MobTextureCompiler.decode(source.readBytes(), MAX_SKIN_PIXELS - skinPixels);
            skinPixels += (long) image.getWidth() * image.getHeight();
            byte[] png = TextureSet.png(image);
            if (png.length > MAX_GENERATED_BYTES - generatedBytes)
                throw new IOException("generated mob textures exceed size limit");
            generatedBytes += png.length;
            generated.put(texture+".png", png);
            roles.put(entry.getKey(),texture);
        }
        texturesByMob.computeIfAbsent(type, ignored -> new LinkedHashMap<>()).putAll(generated);
        used.put(id,key);mob.put(id,new Skin(id,roles));return id;
    }
    static int stableId(String key){
        try {
            byte[] digest=MessageDigest.getInstance("SHA-256").digest(key.getBytes(StandardCharsets.UTF_8));
            return 1+(((digest[0]&255)*256+(digest[1]&255))%MobSkinCatalog.MAX_ID);
        }catch(java.security.NoSuchAlgorithmException impossible){throw new AssertionError(impossible);}
    }
    private void patch(Type type,Map<Integer,Skin> skins)throws IOException{
        String entityPath="entity/"+type.bedrockName()+".entity.json";
        String controllerPath="render_controllers/"+type.controller()+".render_controllers.json";
        JsonObject entity=json(reference.read(entityPath).orElseThrow(()->new IOException(entityPath+" missing")));
        JsonObject description=entity.getAsJsonObject("minecraft:client_entity").getAsJsonObject("description");
        if(!("minecraft:"+type.bedrockName()).equals(str(description,"identifier")))throw new IOException("Unexpected client entity");
        JsonObject textures=description.getAsJsonObject("textures");
        if(textures==null)throw new IOException("Native texture table missing");
        for(Skin skin:skins.values())for(var entry:skin.roles().entrySet())
            textures.addProperty(alias(skin.id(),entry.getKey()),entry.getValue());
        JsonObject controllers=json(reference.read(controllerPath).orElseThrow(()->new IOException(controllerPath+" missing")));
        JsonObject originals=controllers.getAsJsonObject("render_controllers");
        JsonObject generated=new JsonObject();
        String controllerName=patchController(type,originals,type.render(),skins,generated);
        replaceController(description,type.render(),controllerName);
        if(type.javaName().equals("slime")){
            String extra="controller.render.slime_armor";
            JsonObject armor=json(reference.read("render_controllers/slime_armor.render_controllers.json")
                    .orElseThrow(()->new IOException("slime outer renderer missing")));
            String newExtra=patchController(type,armor.getAsJsonObject("render_controllers"),extra,skins,generated);
            replaceController(description,extra,newExtra);
        }
        JsonObject root=new JsonObject();root.addProperty("format_version","1.8.0");root.add("render_controllers",generated);
        output.put(entityPath,BedrockPackCompiler.jsonBytes(entity));
        output.put("render_controllers/twilight_mob_"+type.javaName()+".json",BedrockPackCompiler.jsonBytes(root));
    }
    private void patchVillager(List<String> layers)throws IOException{
        String entityPath="entity/villager_v2.entity.json";
        JsonObject entity=json(reference.read(entityPath).orElseThrow(()->new IOException("Villager entity reference missing")));
        JsonObject description=entity.getAsJsonObject("minecraft:client_entity").getAsJsonObject("description");
        if(!"minecraft:villager_v2".equals(str(description,"identifier")))throw new IOException("Unexpected villager client entity");
        JsonObject textures=description.getAsJsonObject("textures");
        JsonObject originals=json(reference.read("render_controllers/villager_v3.render_controllers.json")
                .orElseThrow(()->new IOException("Villager renderer missing"))).getAsJsonObject("render_controllers");
        JsonObject generated=new JsonObject();
        for(String layer:layers){
            Type type=TYPES.get(layer);
            Map<Integer,Skin> variants=skins.get(layer);
            for(Skin skin:variants.values())for(var entry:skin.roles().entrySet())
                textures.addProperty(alias(skin.id(),entry.getKey()),entry.getValue());
            String controller=patchController(type,originals,type.render(),variants,generated);
            replaceController(description,type.render(),controller);
        }
        JsonObject root=new JsonObject();root.addProperty("format_version","1.8.0");root.add("render_controllers",generated);
        output.put(entityPath,BedrockPackCompiler.jsonBytes(entity));
        output.put("render_controllers/twilight_mob_villager.json",BedrockPackCompiler.jsonBytes(root));
    }

    private static String patchController(Type type,JsonObject originals,String name,Map<Integer,Skin> skins,JsonObject generated)throws IOException{
        if(originals==null||!originals.has(name))throw new IOException("Native controller missing: "+name);
        JsonObject copy=originals.getAsJsonObject(name).deepCopy();
        JsonArray textures=copy.getAsJsonArray("textures");
        if(textures==null||textures.isEmpty())throw new IOException("Native controller has no textures");
        String original=textures.get(0).getAsString(),expression=original;
        for(Skin skin:new TreeMap<>(skins).descendingMap().values()){
            String custom=expression(type,skin,original);
            String property=type.javaName().endsWith("#level")?MobSkinCatalog.LEVEL_PROPERTY:MobSkinCatalog.PROPERTY;
            String condition="query.has_property('"+property+"') && query.property('"+property+"') == "+skin.id();
            if(type.javaName().equals("villager#biome"))condition+=" && query.mark_variant == 0";
            if(type.javaName().equals("villager#level"))condition+=" && variable.level_index == 4";
            expression=condition+" ? ("+custom+") : ("+expression+")";
        }
        textures.set(0,new JsonPrimitive(expression));
        String replacement="controller.render.twilight."+name.substring("controller.render.".length());
        generated.add(replacement,copy);return replacement;
    }
    private static void replaceController(JsonObject description,String old,String replacement)throws IOException{
        JsonArray references=description.getAsJsonArray("render_controllers");
        boolean found=false;
        for(int i=0;i<references.size();i++){
            JsonElement e=references.get(i);
            if(e.isJsonPrimitive()&&old.equals(e.getAsString())){references.set(i,new JsonPrimitive(replacement));found=true;}
            else if(e.isJsonObject()&&e.getAsJsonObject().has(old)){
                JsonObject o=e.getAsJsonObject();JsonElement condition=o.remove(old);o.add(replacement,condition);found=true;
            }
        }
        if(!found)throw new IOException("Client does not reference "+old);
    }
    private static String expression(Type type,Skin skin,String original){
        String adult=texture(skin,"adult",texture(skin,"adult_wild",original));
        String baby=texture(skin,"baby",texture(skin,"baby_wild",type.separateBaby()?original:adult));
        if(type.javaName().equals("wolf")){
            adult="query.is_angry ? "+texture(skin,"adult_angry",adult)+" : (query.is_tamed ? "+texture(skin,"adult_tame",adult)+" : "+adult+")";
            baby="query.is_angry ? "+texture(skin,"baby_angry",baby)+" : (query.is_tamed ? "+texture(skin,"baby_tame",baby)+" : "+baby+")";
        }
        return type.separateBaby()?"query.is_baby ? ("+baby+") : ("+adult+")":adult;
    }
    private static String texture(Skin skin,String role,String fallback){
        return skin.roles().containsKey(role)?"Texture."+alias(skin.id(),role):fallback;
    }
    private static String alias(int id,String role){return "twilight_skin_"+id+"_"+role;}
    private static JsonObject json(byte[] bytes){return JsonParser.parseString(new String(bytes,StandardCharsets.UTF_8)).getAsJsonObject();}
    private static String str(JsonObject object,String key){
        JsonElement e=object.get(key);return e!=null&&e.isJsonPrimitive()&&e.getAsJsonPrimitive().isString()?e.getAsString():null;
    }
    private void skip(String path,String reason){
        unsupported++;if(unsupported<=100)notices.add("mob variant "+path+": "+reason);
    }

    private boolean reserveRuleBytes(String path, long size) {
        if (size > MAX_RULE_BYTES || size > MAX_TOTAL_RULE_BYTES - ruleBytes) {
            skip(path, "rule byte limit reached");
            return false;
        }
        ruleBytes += size;
        return true;
    }
}
