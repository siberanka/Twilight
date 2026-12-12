/* Copyright (c) 2026 siberanka. Twilight License, see LICENSE. */
package com.siberanka.twilight.compiler;

import com.google.gson.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.Pattern;

/** Deduplicate private generated PNGs referenced by item/attachable declarations, never vanilla or font paths. */
final class PackTextureOptimizer {
    private PackTextureOptimizer() {}
    private static final Pattern TEXTURE_REFERENCE = Pattern.compile("textures/twilight/[a-zA-Z0-9_./-]+");
    record Stats(int removed,long bytesSaved,long rgbaBefore,long rgbaAfter,List<String> largeTextures) {
        JsonObject json(){
            JsonObject j=new JsonObject();
            j.addProperty("duplicate_textures_removed",removed);j.addProperty("png_bytes_saved",bytesSaved);
            j.addProperty("estimated_rgba_bytes_before",rgbaBefore);j.addProperty("estimated_rgba_bytes_after",rgbaAfter);
            j.add("large_textures",new Gson().toJsonTree(largeTextures));
            return j;
        }
    }
    private static boolean eligible(String p){
        return p.endsWith(".png") && p.startsWith("textures/twilight/");
    }
    static Stats optimize(Map<String,byte[]> files) {
        long before=rgba(files),saved=0;
        Map<String,String> aliases=new TreeMap<>();
        Map<Integer,List<String>> seen=new HashMap<>();
        for(String p:new TreeSet<>(files.keySet())) {
            if(!eligible(p)) continue;
            byte[] data=files.get(p);
            List<String> group=seen.computeIfAbsent(Arrays.hashCode(data),k->new ArrayList<>());
            String same=group.stream().filter(q->Arrays.equals(files.get(q),data)).findFirst().orElse(null);
            if(same==null) group.add(p);
            else aliases.put(p.substring(0,p.length()-4),same.substring(0,same.length()-4));
        }
        // Rewrite only the fields generated as path references in the client
        // texture declarations. Never rewrite Molang, mappings or runtime IDs.
        Set<String> referenced=new HashSet<>();
        if(!aliases.isEmpty()) for(var entry:files.entrySet()) {
            String path=entry.getKey();
            if(!(path.startsWith("attachables/") || path.equals("textures/item_texture.json"))) continue;
            if(!path.endsWith(".json")) continue;
            JsonElement root;
            try{root=JsonParser.parseString(new String(entry.getValue(),StandardCharsets.UTF_8));}
            catch(RuntimeException invalid){continue;}
            if (rewrite(path, root, aliases, referenced)) entry.setValue(BedrockPackCompiler.jsonBytes(root));
        }
        // Check all other files for remaining textual references. A conservative
        // byte/string search keeps anything used by a nonstandard resource.
        Set<String> keep=new HashSet<>();
        if(!referenced.isEmpty()) for(var entry:files.entrySet()) {
            if(entry.getKey().endsWith(".png") || entry.getKey().endsWith(".ogg") || entry.getKey().endsWith(".tga")) continue;
            String body=new String(entry.getValue(),StandardCharsets.UTF_8);
            // The paths in generated JSON are ASCII. Scan each resource once.
            var matcher = TEXTURE_REFERENCE.matcher(body.replace("\\/", "/"));
            while(matcher.find()) {
                String path=matcher.group();
                if(path.endsWith(".png")) path=path.substring(0,path.length()-4);
                if(referenced.contains(path)) keep.add(path);
            }
        }
        int count=0;
        for(String alias:referenced) if(!keep.contains(alias)){
            byte[] removed=files.remove(alias+".png");
            if(removed!=null){count++;saved+=removed.length;}
        }
        List<String> large=new ArrayList<>();
        for(String p:new TreeSet<>(files.keySet())) {
            long size=rgba(files.get(p),p);
            if(size>=64L*1024*1024) large.add(p+" ("+size+" estimated RGBA bytes)");
        }
        return new Stats(count,saved,before,rgba(files),List.copyOf(large));
    }
    private static boolean rewrite(String path, JsonElement node, Map<String, String> aliases, Set<String> referenced) {
        if (!(node instanceof JsonObject root)) return false;
        boolean changed = false;
        if (path.equals("textures/item_texture.json")) {
            if (!(root.get("texture_data") instanceof JsonObject declarations)) return false;
            for (JsonElement value : declarations.asMap().values()) {
                if (value instanceof JsonObject declaration)
                    changed |= replace(declaration, "textures", aliases, referenced);
            }
            return changed;
        }
        if (!(root.get("minecraft:attachable") instanceof JsonObject attachable)
                || !(attachable.get("description") instanceof JsonObject description)
                || !(description.get("textures") instanceof JsonObject textures)) return false;
        for (String key : textures.keySet()) changed |= replace(textures, key, aliases, referenced);
        return changed;
    }

    private static boolean replace(JsonObject object, String key, Map<String, String> aliases, Set<String> referenced) {
        if (!(object.get(key) instanceof JsonPrimitive value) || !value.isString()) return false;
        String alias = value.getAsString();
        String canonical = aliases.get(alias);
        if (canonical == null) return false;
        object.addProperty(key, canonical);
        referenced.add(alias);
        return true;
    }
    private static long rgba(Map<String,byte[]> files){long sum=0;for(var e:files.entrySet())sum+=rgba(e.getValue(),e.getKey());return sum;}
    private static long rgba(byte[] data,String path){
        if(!path.endsWith(".png")||data.length<24 || data[0]!=(byte)137 || data[1]!=80 || data[2]!=78 || data[3]!=71)return 0;
        ByteBuffer buffer=ByteBuffer.wrap(data);
        int w=buffer.getInt(16),h=buffer.getInt(20);
        return w>0&&h>0&&w<=32768&&h<=32768?4L*w*h:0;
    }
}
