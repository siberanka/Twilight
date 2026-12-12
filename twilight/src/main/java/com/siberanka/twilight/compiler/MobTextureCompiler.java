/* Copyright (c) 2026 siberanka. Twilight License, see LICENSE. */
package com.siberanka.twilight.compiler;

import com.google.gson.*;
import com.siberanka.twilight.source.ResourceIndex;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.*;

/** Direct Java vanilla entity texture replacements, without changing native Bedrock entity behaviour. */
final class MobTextureCompiler {
    private static final String SOURCE="assets/minecraft/textures/entity/";
    static final int MAX_PNG_BYTES = 2 * 1024 * 1024;
    static final int MAX_PIXELS = 1_048_576;
    record Result(int overrides, List<String> written, List<String> unsupported) {}
    private final ResourceIndex resources;
    private final BedrockReference reference;
    private final VanillaAssetCache vanilla;
    private final Map<String,byte[]> files;
    private final List<String> notices;
    private final List<String> written=new ArrayList<>();
    private final Set<String> consumed=new HashSet<>();

    MobTextureCompiler(ResourceIndex resources, BedrockReference reference, VanillaAssetCache vanilla,
                       Map<String,byte[]> files,List<String> notices) {
        this.resources=resources;this.reference=reference;this.vanilla=vanilla;this.files=files;this.notices=notices;
    }

    Result compile() {
        dragon();
        eye("enderman/enderman_eyes.png","enderman/enderman.png","textures/entity/enderman/enderman.tga",3);
        eye("phantom/phantom_eyes.png","phantom/phantom.png","textures/entity/phantom.tga",18);
        png("enderdragon/dragon_fireball.png","textures/items/dragon_fireball.png");
        png("shulker/shulker.png","textures/entity/shulker/shulker_undyed.png");
        List<String> unsupported=resources.pathsStartingWith(SOURCE).stream()
                .filter(p->p.endsWith(".png")&&!p.contains("/equipment/")&&!consumed.contains(p))
                .toList();
        for (String path : unsupported.stream().limit(100).toList())
            notices.add("entity texture: no verified Bedrock UV mapping for " + path);
        return new Result(written.size(),List.copyOf(written),unsupported);
    }

    private void dragon() {
        String body="enderdragon/dragon.png",eyes="enderdragon/dragon_eyes.png";
        if(!has(body)&&!has(eyes))return;
        try {
            BufferedImage base=has(body)?image(body):nativeBody("textures/entity/dragon/dragon.tga",body);
            if(has(eyes)) {
                BufferedImage overlay=image(eyes);
                base=MobTga.composite(base,overlay);
                put("textures/entity/dragon/dragon_eyes.png",TextureSet.png(overlay));
                consumed.add(SOURCE+eyes);
            }
            put("textures/entity/dragon/dragon.tga",MobTga.write(base));
            if(has(body))consumed.add(SOURCE+body);
        }catch(IOException|RuntimeException failure){notices.add("entity texture dragon: "+failure.getMessage());}
    }

    private void eye(String overlay,String javaBody,String target,int mask) {
        if(!has(overlay)&&!has(javaBody))return;
        try {
            BufferedImage body=has(javaBody)?image(javaBody):nativeBody(target,javaBody);
            if(has(overlay))body=MobTga.eyes(body,image(overlay),mask);
            put(target,MobTga.write(body));
            if(has(javaBody))consumed.add(SOURCE+javaBody);
            if(has(overlay))consumed.add(SOURCE+overlay);
        }catch(IOException|RuntimeException failure){notices.add("entity texture "+overlay+": "+failure.getMessage());}
    }

    private void png(String source,String target){
        if(!has(source))return;
        try{put(target,TextureSet.png(image(source)));consumed.add(SOURCE+source);}
        catch(IOException|RuntimeException failure){notices.add("entity texture "+source+": "+failure.getMessage());}
    }
    private boolean has(String source){return resources.find(SOURCE+source).isPresent();}
    private BufferedImage image(String source)throws IOException{
        var asset = resources.find(SOURCE + source).orElseThrow();
        if (asset.size() > MAX_PNG_BYTES) throw new IOException("Entity PNG exceeds size limit");
        return decode(asset.readBytes());
    }
    private BufferedImage nativeBody(String target,String javaBody)throws IOException{
        var bytes=reference.read(target);
        if(bytes.isPresent())return MobTga.read(bytes.get());
        // Offline fallback uses the Java vanilla body when UV dimensions agree.
        if(vanilla!=null){
            var fallback=vanilla.readTexture(SOURCE+javaBody);
            if(fallback.isPresent()){
                notices.add("entity texture "+javaBody+": Bedrock reference unavailable; Java body UV fallback");
                return decode(fallback.get());
            }
        }
        throw new IOException("Native body is unavailable (enable vanilla asset downloads or supply cached reference)");
    }
    static BufferedImage decode(byte[] bytes)throws IOException{
        return decode(bytes, MAX_PIXELS);
    }
    static BufferedImage decode(byte[] bytes, long maxPixels) throws IOException {
        if (bytes.length > MAX_PNG_BYTES) throw new IOException("Entity PNG exceeds size limit");
        BufferedImage image = PngImages.read(bytes, 65_535, Math.min(MAX_PIXELS, maxPixels));
        if (image == null) throw new IOException("Unsupported entity PNG");
        return image;
    }
    private void put(String path,byte[] bytes){files.put(path,bytes);written.add(path);}
}
