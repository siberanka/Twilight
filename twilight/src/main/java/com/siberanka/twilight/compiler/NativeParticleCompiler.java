/* Copyright (c) 2026 siberanka. Twilight License, see LICENSE. */
package com.siberanka.twilight.compiler;
import com.google.gson.*;
import com.siberanka.twilight.source.ResourceIndex;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;

/** Convert Java dragon breath sprites without replacing the shared Bedrock particle atlas. */
final class NativeParticleCompiler {
    static int compile(ResourceIndex resources,BedrockReference reference,Map<String,byte[]> output,List<String> notices){
        var definition=resources.find("assets/minecraft/particles/dragon_breath.json");
        if(definition.isEmpty())return 0;
        try{
            if (definition.get().size() > 64 * 1024) throw new IOException("Particle definition exceeds 64 KiB");
            JsonArray sprites=JsonParser.parseString(definition.get().readUtf8()).getAsJsonObject().getAsJsonArray("textures");
            if(sprites==null||sprites.isEmpty()||sprites.size()>64)throw new IOException("Unsupported particle frame count");
            List<BufferedImage> frames=new ArrayList<>();
            for(JsonElement e:sprites){
                String id=JavaModelResolver.qualified(e.getAsString(),"minecraft");
                if (!id.matches("[a-z0-9_.-]{1,64}:[a-z0-9_./-]{1,192}") || id.contains(".."))
                    throw new IOException("Invalid particle sprite");
                String[] p=id.split(":",2);
                String path="assets/"+p[0]+"/textures/particle/"+p[1]+".png";
                var asset=resources.find(path).orElseThrow(()->new IOException("Missing "+path));
                if(asset.size()>1024*1024)throw new IOException("Particle sprite too large");
                BufferedImage frame = PngImages.read(asset.readBytes(), 128, 128 * 128);
                if (frame == null) throw new IOException("Unreadable particle sprite " + id);
                if (!frames.isEmpty() && (frame.getWidth() != frames.getFirst().getWidth()
                        || frame.getHeight() != frames.getFirst().getHeight()))
                    throw new IOException("Particle sprite dimensions differ");
                if (frame.getWidth() * (frames.size() + 1) > 2048)
                    throw new IOException("Particle atlas exceeds 2048 pixels");
                frames.add(frame);
            }
            int w=frames.getFirst().getWidth(),h=frames.getFirst().getHeight();
            if(w>128||h>128||w*frames.size()>2048)throw new IOException("Particle atlas too large");
            BufferedImage strip=new BufferedImage(w*frames.size(),h,BufferedImage.TYPE_INT_ARGB);
            var graphics=strip.createGraphics();
            try{for(int i=0;i<frames.size();i++)graphics.drawImage(frames.get(i),i*w,0,w,h,null);}
            finally{graphics.dispose();}
            String path="textures/twilight_particles/dragon_breath";
            Map<String, byte[]> staged = new LinkedHashMap<>();
            for(String name:List.of("dragon_breath_fire","dragon_breath_lingering","dragon_breath_trail")){
                String file="particles/"+name+".json";
                var original=reference.read(file);
                if(original.isEmpty()){notices.add("particle "+name+": native reference unavailable");continue;}
                JsonObject root=JsonParser.parseString(new String(original.get(),StandardCharsets.UTF_8)).getAsJsonObject();
                JsonObject effect=root.getAsJsonObject("particle_effect");
                JsonObject desc=effect.getAsJsonObject("description");
                if(!("minecraft:"+name).equals(desc.get("identifier").getAsString()))continue;
                desc.getAsJsonObject("basic_render_parameters").addProperty("texture",path);
                JsonObject components=effect.getAsJsonObject("components");
                // Java's coloured custom sprite is already tinted; do not multiply Bedrock's purple over it.
                components.remove("minecraft:particle_appearance_tinting");
                JsonObject uv=components.getAsJsonObject("minecraft:particle_appearance_billboard").getAsJsonObject("uv");
                uv.addProperty("texture_width",strip.getWidth());uv.addProperty("texture_height",strip.getHeight());
                uv.remove("uv");uv.remove("uv_size");
                JsonObject flip=new JsonObject();
                flip.add("base_UV",BedrockPackCompiler.intArray(0,0));
                flip.add("size_UV",BedrockPackCompiler.intArray(w,h));
                flip.add("step_UV",BedrockPackCompiler.intArray(w,0));
                flip.addProperty("max_frame",frames.size());flip.addProperty("frames_per_second",3);
                flip.addProperty("stretch_to_lifetime",true);
                uv.add("flipbook",flip);
                staged.put(file, BedrockPackCompiler.jsonBytes(root));
            }
            int count = staged.size();
            if (count > 0) {
                staged.put(path + ".png", TextureSet.png(strip));
                output.putAll(staged);
            }
            return count;
        }catch(IOException|RuntimeException failure){notices.add("native dragon breath particle: "+failure.getMessage());return 0;}
    }
}
