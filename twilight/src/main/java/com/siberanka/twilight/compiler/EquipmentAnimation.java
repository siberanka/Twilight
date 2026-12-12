/* Copyright (c) 2026 siberanka. Twilight License, see LICENSE. */
package com.siberanka.twilight.compiler;

import com.google.gson.*;
import com.siberanka.twilight.source.ResourceIndex;
import java.awt.*;
import java.awt.image.BufferedImage;
import java.io.IOException;
import java.util.*;
import java.util.List;

/** Worn textures use the same bounded scheduler as held items, but composite layers with alpha. */
final class EquipmentAnimation {
    private EquipmentAnimation() {}
    record Frames(List<String> paths, TextureAnimation.Plan plan) {}
    private record Layer(BufferedImage base, TextureAnimation.Track track) {}

    static TextureAnimation.Plan single(ResourceIndex resources, VanillaAssetCache vanilla, String sprite, int tint) throws IOException {
        var animation = TextureSet.animatedSprite(resources, TextureSet.tinted(tint, sprite), vanilla);
        return animation == null ? null : TextureAnimation.plan(animation, false, TextureAnimation.MAX_ENTITY_STATES);
    }

    static TextureAnimation.Plan plan(ResourceIndex resources, VanillaAssetCache vanilla, JsonObject layers,
                                      String type, OptionalInt dye) throws IOException {
        if (TextureAnimation.MODE.get() == TextureAnimation.Mode.OFF || !(layers.get(type) instanceof JsonArray list)) return null;
        List<Layer> input = new ArrayList<>();
        boolean animated = false;
        for (JsonElement e : list) {
            if (!(e instanceof JsonObject layer) || !layer.has("texture")
                    || layer.has("use_player_texture") && layer.get("use_player_texture").getAsBoolean()) continue;
            int tint = -1;
            if (layer.get("dyeable") instanceof JsonObject color) {
                if (dye.isPresent()) tint = 0xff000000 | dye.getAsInt();
                else if (color.has("color_when_undyed")) tint = 0xff000000 | color.get("color_when_undyed").getAsInt();
                else continue;
            }
            String id = JavaModelResolver.qualified(layer.get("texture").getAsString(), "minecraft");
            int colon = id.indexOf(':');
            String sprite = id.substring(0,colon) + ":entity/equipment/" + type + "/" + id.substring(colon+1);
            var image = EquipmentModels.layer(resources, vanilla, sprite, tint);
            if (image.isEmpty()) continue;
            var motion = TextureSet.animatedSprite(resources, TextureSet.tinted(tint,sprite), vanilla);
            TextureAnimation.Track track = null;
            if (motion != null && motion.base().getWidth() == image.get().getWidth()
                    && motion.base().getHeight() == image.get().getHeight()) {
                track = motion.layers().getFirst().track();
                animated = true;
            }
            input.add(new Layer(image.get(),track));
        }
        if (!animated || input.isEmpty()) return null;
        int width = input.stream().mapToInt(l -> l.base().getWidth()).max().orElseThrow();
        int height = input.stream().mapToInt(l -> l.base().getHeight()).max().orElseThrow();
        if (input.size() > 16 || (long)width * height * input.size() > TextureAnimation.MAX_PIXELS / 2)
            throw new IOException("equipment layer animation exceeds pixel budget");
        // Pack the layers vertically for the scheduler: its Src replacement must
        // not erase lower translucent equipment layers. Composite after sampling.
        BufferedImage stack = new BufferedImage(width,height*input.size(),BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = stack.createGraphics();
        List<TextureAnimation.Layer> tracks = new ArrayList<>();
        try {
            g.setComposite(AlphaComposite.Src);
            for (int i=0;i<input.size();i++) {
                Layer l=input.get(i);
                g.drawImage(resize(l.base(),width,height),0,i*height,null);
                if (l.track()!=null) tracks.add(new TextureAnimation.Layer(l.track().map(im -> resize(im,width,height)),0,i*height));
            }
        } finally {g.dispose();}
        var plan=TextureAnimation.plan(new TextureAnimation.Animated(stack,tracks),false,TextureAnimation.MAX_ENTITY_STATES);
        if (plan==null) return null;
        List<BufferedImage> composed=new ArrayList<>();
        for (BufferedImage frame:plan.states()) {
            List<BufferedImage> parts=new ArrayList<>();
            for(int i=0;i<input.size();i++) parts.add(frame.getSubimage(0,i*height,width,height));
            composed.add(EquipmentModels.over(parts).orElseThrow());
        }
        return TextureAnimation.compact(new TextureAnimation.Plan(plan.unitTicks(),plan.schedule(),composed,false,plan.notes()));
    }
    private static BufferedImage resize(BufferedImage image,int w,int h) {
        if (image.getWidth()==w && image.getHeight()==h) return image;
        BufferedImage result=new BufferedImage(w,h,BufferedImage.TYPE_INT_ARGB);
        Graphics2D g=result.createGraphics();
        try {g.setComposite(AlphaComposite.Src);g.setRenderingHint(RenderingHints.KEY_INTERPOLATION,RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);g.drawImage(image,0,0,w,h,null);}
        finally {g.dispose();}
        return result;
    }
    static Frames write(TextureAnimation.Plan plan, Map<String,byte[]> files) throws IOException {
        List<String> paths=new ArrayList<>();
        for (BufferedImage im:plan.states()) {
            byte[] bytes=TextureSet.pngCompact(im);
            String path=BedrockPackCompiler.animationTexture(bytes);
            files.putIfAbsent(path+".png",bytes);
            paths.add(path);
        }
        return new Frames(List.copyOf(paths),plan);
    }
    static void attach(JsonObject attachable,String safe,Frames frames,Map<String,byte[]> files) {
        JsonObject d=description(attachable);
        String controller=controller(d,safe,frames,files);
        JsonArray refs=new JsonArray();refs.add(controller);d.add("render_controllers",refs);
    }
    static void perWearer(JsonObject attachable,List<String> textures,Map<String,Frames> animations,Map<String,byte[]> files) {
        JsonObject d=description(attachable);
        JsonArray refs=new JsonArray();
        List<String> conditions=new ArrayList<>();
        for(int i=0;i<textures.size();i++) {
            Frames frame=animations.get(textures.get(i));
            if(frame==null) continue;
            String condition="q.property('"+com.siberanka.twilight.geyser.ElytraWings.PROPERTY+"') == "+(i+1);
            conditions.add("("+condition+")");
            String name=controller(d,"elytra_"+(i+1),frame,files);
            JsonObject ref=new JsonObject();ref.addProperty(name,condition);refs.add(ref);
        }
        if(conditions.isEmpty()) return;
        JsonObject fallback=new JsonObject();
        fallback.addProperty(EquipmentModels.PLAYER_ELYTRA_CONTROLLER,"!("+String.join(" || ",conditions)+")");
        refs.add(fallback);d.add("render_controllers",refs);
    }
    private static JsonObject description(JsonObject a){return a.getAsJsonObject("minecraft:attachable").getAsJsonObject("description");}
    private static String controller(JsonObject d,String safe,Frames frames,Map<String,byte[]> files) {
        JsonObject textures=d.getAsJsonObject("textures");
        JsonArray sequence=new JsonArray();
        String prefix="tw_"+safe+"_";
        for(int i=0;i<frames.paths().size();i++) textures.addProperty(prefix+i,frames.paths().get(i));
        for(int i:frames.plan().schedule()) sequence.add("Texture."+prefix+i);
        JsonObject arrays=new JsonObject(), textureArrays=new JsonObject();
        textureArrays.add("Array.equipment_frames",sequence);arrays.add("textures",textureArrays);
        JsonObject rc=new JsonObject();rc.add("arrays",arrays);rc.addProperty("geometry","Geometry.default");
        JsonArray mats=new JsonArray();JsonObject mat=new JsonObject();
        mat.addProperty("*","variable.is_enchanted ? Material.enchanted : Material.default");mats.add(mat);rc.add("materials",mats);
        JsonArray active=new JsonArray();active.add(BedrockPackCompiler.frameExpression("Array.equipment_frames",frames.plan()));active.add("Texture.enchanted");rc.add("textures",active);
        String name="controller.render.twilight."+safe+"_equipment";
        JsonObject controllers=new JsonObject();controllers.add(name,rc);
        JsonObject root=new JsonObject();root.addProperty("format_version","1.8.0");root.add("render_controllers",controllers);
        files.put("render_controllers/"+safe+"_equipment.json",BedrockPackCompiler.jsonBytes(root));
        return name;
    }
}
