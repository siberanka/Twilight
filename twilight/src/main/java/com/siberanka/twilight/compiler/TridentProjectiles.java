/* Copyright (c) 2026 siberanka. Twilight License, see LICENSE. */
package com.siberanka.twilight.compiler;

import com.google.gson.*;
import java.util.*;

/** Custom projectile visuals follow the real Java trident's direction and carried item. */
final class TridentProjectiles {
    static final String PROPERTY = "twilight:trident_variant";
    static final String CATALOG = "twilight/trident-projectiles.json";
    private record Variant(String selector, String safe, JsonObject geometry, byte[] texture, double tipY) {}
    private final Map<String, Variant> variants = new TreeMap<>();

    void add(ItemCandidate candidate, String safe, JsonObject geometry, byte[] texture) {
        add(candidate,safe,geometry,texture,8.0);
    }
    void add(ItemCandidate candidate, String safe, JsonObject geometry, byte[] texture,double tipY) {
        String selector = candidate.customModelData().isPresent() ? "cmd=" + candidate.customModelData().getAsInt()
                : "model=" + candidate.mappingModel();
        if (variants.size() >= 256) return;
        JsonObject copy = geometry.deepCopy();
        // A projectile has no item slot: the model must be bound to the native
        // projectile actor, not the player's hand. Retain original cube pivots.
        for (JsonElement element : copy.getAsJsonArray("minecraft:geometry")) {
            for (JsonElement bone : element.getAsJsonObject().getAsJsonArray("bones")) {
                bone.getAsJsonObject().remove("binding");
            }
        }
        variants.putIfAbsent(selector, new Variant(selector, safe, copy, texture,Double.isFinite(tipY)?tipY:8.0));
    }

    void write(BedrockReference reference, Map<String, byte[]> files, List<String> notices) {
        if (variants.isEmpty()) return;
        try {
            files.putAll(compile());
            for (Variant v : variants.values()) {
                if (TridentAxis.of(v.geometry()).isEmpty()) {
                    notices.add("trident projectile " + v.selector() + ": no measurable axis, model kept as authored");
                }
            }
            notices.add("custom trident projectile actors: " + variants.size());
        } catch (RuntimeException failure) {
            notices.add("custom trident projectiles unavailable: " + failure.getMessage());
        }
    }

    /** Use an ordinary custom client entity, not the hardcoded native thrown-trident renderer. */
    Map<String,byte[]> compile() {
        Map<String,byte[]> result=new LinkedHashMap<>();
        JsonObject selectors=new JsonObject();
        int index=0;
        for(Variant v:variants.values()) {
            String actor="twilight:trident_projectile_"+(++index);
            String safe="trident_projectile_"+index;
            String geometryId=v.geometry().getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject()
                    .getAsJsonObject("description").get("identifier").getAsString();
            String texturePath="textures/twilight/"+v.safe()+"_flight";
            Optional<TridentAxis.Result> axis=TridentAxis.of(v.geometry());
            JsonObject mesh=axis.isPresent() ? TridentAxis.centred(v.geometry(),axis.get()) : v.geometry().deepCopy();
            JsonArray bones=mesh.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject().getAsJsonArray("bones");
            JsonObject flight=new JsonObject();flight.addProperty("name","twilight_flight");
            flight.add("pivot",BedrockPackCompiler.numberArray(0,0,0));
            JsonObject tip=new JsonObject();tip.addProperty("name","twilight_tip");
            tip.addProperty("parent","twilight_flight");tip.add("pivot",BedrockPackCompiler.numberArray(0,0,0));
            for(JsonElement e:bones)if(!e.getAsJsonObject().has("parent"))e.getAsJsonObject().addProperty("parent",axis.isPresent()?"twilight_align_z":"twilight_tip");
            flight.addProperty("parent","twilight_yaw");
            JsonObject yaw=new JsonObject();yaw.addProperty("name","twilight_yaw");
            yaw.add("pivot",BedrockPackCompiler.numberArray(0,0,0));
            JsonArray ordered=new JsonArray();ordered.add(yaw);ordered.add(flight);ordered.add(tip);
            if (axis.isPresent()) {
                TridentAxis.Result r=axis.get();
                JsonObject alignX=new JsonObject();alignX.addProperty("name","twilight_align_x");
                alignX.addProperty("parent","twilight_tip");alignX.add("pivot",BedrockPackCompiler.numberArray(0,0,0));
                alignX.add("rotation",BedrockPackCompiler.numberArray(-r.xDegrees(),0,0));
                JsonObject alignZ=new JsonObject();alignZ.addProperty("name","twilight_align_z");
                alignZ.addProperty("parent","twilight_align_x");alignZ.add("pivot",BedrockPackCompiler.numberArray(0,0,0));
                // Bedrock Z values turn opposite to right-handed angles (live test K19/K20).
                alignZ.add("rotation",BedrockPackCompiler.numberArray(0,0,-r.zDegrees()));
                ordered.add(alignX);ordered.add(alignZ);
            }
            for(JsonElement bone:bones)ordered.add(bone);
            mesh.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject().add("bones",ordered);
            result.put("models/entity/geometry."+v.safe()+"_flight.geo.json",BedrockPackCompiler.jsonBytes(mesh));
            result.put(texturePath+".png",v.texture());
            JsonObject d=new JsonObject();d.addProperty("identifier",actor);
            JsonObject materials=new JsonObject();materials.addProperty("default","entity_alphatest");d.add("materials",materials);
            JsonObject textures=new JsonObject();textures.addProperty("default",texturePath);d.add("textures",textures);
            JsonObject geometry=new JsonObject();geometry.addProperty("default",geometryId);d.add("geometry",geometry);
            JsonObject aliases=new JsonObject();aliases.addProperty("flight","animation.twilight.trident_projectile.flight");d.add("animations",aliases);
            JsonObject scripts=new JsonObject();
            JsonArray initialize=new JsonArray();
            // Vanilla trident's pole pivot is near the head. Anchor the
            // custom head three model pixels ahead of the projectile origin.
            initialize.add("v.twilight_tip_offset = "+(3.0-(axis.isPresent()?axis.get().tip():v.tipY()))+";");
            scripts.add("initialize",initialize);
            JsonArray pre=new JsonArray();
            // Authoritative Java velocity (Minecraft yaw = -atan2(x,z)).
            // Generic actors face model -Z at world yaw zero. Bedrock bone
            // X/Y animation rotations have inverted mathematical signs.
            // +90 pitch maps a +Y shaft into model -Z (world forward);
            // 0 points up and 180 points down.
            pre.add("v.twilight_yaw = query.property('twilight:flight_yaw') - query.body_y_rotation; v.twilight_pitch = 90.0 - query.property('twilight:flight_elevation');");
            scripts.add("pre_animation",pre);
            JsonArray active=new JsonArray();active.add("flight");scripts.add("animate",active);d.add("scripts",scripts);
            JsonArray controllers=new JsonArray();controllers.add("controller.render.default");d.add("render_controllers",controllers);
            JsonObject client=new JsonObject();client.add("description",d);
            JsonObject root=new JsonObject();root.addProperty("format_version","1.10.0");root.add("minecraft:client_entity",client);
            result.put("entity/"+safe+".entity.json",BedrockPackCompiler.jsonBytes(root));
            selectors.addProperty(v.selector(),index);
        }
        // Separate yaw/pitch bones consume the server's direction, including
        // stationary embedded projectiles and projectiles seen after impact.
        JsonObject animation=JsonParser.parseString("""
            {"format_version":"1.8.0","animations":{"animation.twilight.trident_projectile.flight":{
            "loop":true,"bones":{"twilight_yaw":{"rotation":[0,"v.twilight_yaw",0]},"twilight_flight":{"rotation":["v.twilight_pitch",0,0]},"twilight_tip":{"position":[0,"v.twilight_tip_offset",0]}}}}}
            """).getAsJsonObject();
        result.put("animations/twilight_trident_projectile.animation.json",BedrockPackCompiler.jsonBytes(animation));
        JsonObject catalog=new JsonObject();catalog.addProperty("format",3);catalog.add("selectors",selectors);
        result.put(CATALOG,BedrockPackCompiler.jsonBytes(catalog));
        // Ordinary tridents use the client's untouched vanilla entity definition.
        return result;
    }
}
