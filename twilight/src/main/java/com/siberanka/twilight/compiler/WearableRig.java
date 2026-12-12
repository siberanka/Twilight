/* Copyright (c) 2026 siberanka. Twilight License, see LICENSE. */
package com.siberanka.twilight.compiler;

import com.google.gson.*;
import com.siberanka.twilight.source.ResourceIndex;
import java.io.IOException;
import java.util.*;

/** Explicit source-side wearable rig: Java equipment assets do not define arbitrary body meshes. */
final class WearableRig {
    private WearableRig() {}
    private static final Set<String> PLAYER_BONES=Set.of("root","waist","body","head","rightArm","leftArm","rightLeg","leftLeg");
    private static final Set<String> SLOTS=Set.of("head","chest","legs","feet");
    private static final java.util.regex.Pattern SCRIPT_SYNTAX = java.util.regex.Pattern.compile(
            "[;{}\\r\\n]|->|(?<![=!<>])=(?!=)|\\b(?:loop\\s*\\(|for_each\\s*\\(|return\\b|break\\b|continue\\b)",
            java.util.regex.Pattern.CASE_INSENSITIVE);
    static void apply(ResourceIndex resources,String asset,String slot,String safe,JsonObject attachable,Map<String,byte[]> files) throws IOException {
        if(!SLOTS.contains(slot)) return;
        String[] parts=asset.split(":",2);
        if(parts.length!=2 || !parts[0].matches("[a-z0-9_.-]+") || !parts[1].matches("[a-z0-9_./-]+") || parts[1].contains("..")) return;
        String path="assets/"+parts[0]+"/twilight/equipment/"+parts[1]+"/"+slot+".json";
        var source=resources.find(path);
        if(source.isEmpty()) return;
        if (source.get().size() > 512 * 1024) throw new IOException("wearable source exceeds 512 KiB");
        var root=JsonParser.parseString(source.get().readUtf8()).getAsJsonObject();
        Map<String,byte[]> staged=new LinkedHashMap<>();
        JsonObject copy=attachable.deepCopy();
        compile(root,safe,copy,staged);
        files.putAll(staged);
        attachable.add("minecraft:attachable",copy.get("minecraft:attachable"));
    }
    static void compile(JsonObject root,String safe,JsonObject attachable,Map<String,byte[]> files) throws IOException {
        validateTree(root, 0, new int[]{32_768});
        if(!root.has("format") || root.get("format").getAsInt()!=1) throw new IOException("unsupported wearable format");
        JsonObject geometry=root.getAsJsonObject("geometry").deepCopy();
        JsonArray models=geometry.getAsJsonArray("minecraft:geometry");
        if(models.size()!=1) throw new IOException("wearable requires exactly one geometry");
        JsonObject model=models.get(0).getAsJsonObject(), desc=model.getAsJsonObject("description");
        int w=desc.get("texture_width").getAsInt(), h=desc.get("texture_height").getAsInt();
        if(w<1 || h<1 || w>1024 || h>1024) throw new IOException("wearable texture dimensions out of bounds");
        JsonArray bones=model.getAsJsonArray("bones");
        if(bones.isEmpty() || bones.size()>128) throw new IOException("wearable bone count out of bounds");
        Set<String> names=new HashSet<>();
        Map<String,String> parents=new HashMap<>();
        boolean attached=false;
        int cubes=0;
        for(JsonElement element:bones) {
            JsonObject bone=element.getAsJsonObject();
            String name=bone.get("name").getAsString();
            if(!name.matches("[A-Za-z0-9_]{1,64}") || !names.add(name)) throw new IOException("invalid or duplicate bone");
            if(PLAYER_BONES.contains(name)) attached=true;
            if(bone.has("binding")) {
                if(!PLAYER_BONES.contains(bone.get("binding").getAsString())) throw new IOException("unsupported wearable bone binding");
                attached=true;
            }
            if(bone.has("parent")) parents.put(name,bone.get("parent").getAsString());
            if(bone.has("cubes")) cubes+=bone.getAsJsonArray("cubes").size();
        }
        if(!attached || cubes<1 || cubes>2048) throw new IOException("wearable requires player bone binding and bounded cube geometry");
        for(String name:names) {
            Set<String> chain=new HashSet<>();
            for(String next=name;next!=null;next=parents.get(next)) {
                if(!names.contains(next) || !chain.add(next)) throw new IOException("invalid wearable parent chain");
            }
        }
        String geoId="geometry.twilight.wearable_"+safe;
        desc.addProperty("identifier",geoId);
        JsonObject a=attachable.getAsJsonObject("minecraft:attachable").getAsJsonObject("description");
        a.getAsJsonObject("geometry").addProperty("default",geoId);
        if(root.has("emissive") && root.get("emissive").getAsBoolean()) {
            // Opt-in fullbright material. No implicit emissive mask or custom shader conversion.
            JsonObject materials=a.getAsJsonObject("materials");
            materials.addProperty("default","entity_emissive_alpha");
            materials.addProperty("enchanted","entity_alphatest_glint");
        }
        if(root.has("animations")) {
            JsonObject source=root.getAsJsonObject("animations");
            if(source.size()>32) throw new IOException("wearable animation count out of bounds");
            JsonObject definitions=new JsonObject(), aliases=new JsonObject();
            JsonArray active=new JsonArray();
            for(var entry:source.entrySet()) {
                if(!entry.getKey().matches("[a-z0-9_]{1,40}")) throw new IOException("invalid wearable animation name");
                JsonObject motion=entry.getValue().getAsJsonObject();
                if (!Set.of("loop", "animation_length", "anim_time_update", "blend_weight", "override_previous_animation",
                        "start_delay", "loop_delay", "bones").containsAll(motion.keySet()))
                    throw new IOException("wearable animations accept bone transforms only");
                validateExpressions(motion);
                if(motion.has("bones") && !names.containsAll(motion.getAsJsonObject("bones").keySet()))
                    throw new IOException("animation references unknown wearable bone");
                String id="animation.twilight.wearable_"+safe+"."+entry.getKey();
                definitions.add(id,motion.deepCopy()); aliases.addProperty(entry.getKey(),id);
                active.add(entry.getKey());
            }
            JsonObject animationFile=new JsonObject();
            animationFile.addProperty("format_version","1.8.0");animationFile.add("animations",definitions);
            if(root.has("controllers")) {
                JsonObject controllers=root.getAsJsonObject("controllers");
                if(controllers.size()>16) throw new IOException("wearable controller count out of bounds");
                JsonObject output=new JsonObject();
                active=new JsonArray();
                for(var entry:controllers.entrySet()) {
                    String key=entry.getKey();
                    if(!key.matches("[a-z0-9_]{1,40}") || aliases.has(key)) throw new IOException("invalid wearable controller alias");
                    JsonObject controller=entry.getValue().getAsJsonObject();
                    JsonObject states=controller.getAsJsonObject("states");
                    if(states==null || states.size()==0 || states.size()>64) throw new IOException("wearable controller state count out of bounds");
                    String initial=controller.has("initial_state")?controller.get("initial_state").getAsString():"default";
                    if(!states.has(initial)) throw new IOException("wearable controller initial state missing");
                    for(var state:states.entrySet()) {
                        if (!state.getKey().matches("[A-Za-z0-9_]{1,64}"))
                            throw new IOException("invalid wearable controller state name");
                        JsonObject body=state.getValue().getAsJsonObject();
                        if (!Set.of("animations", "transitions", "variables", "blend_transition",
                                "blend_via_shortest_path").containsAll(body.keySet()))
                            throw new IOException("wearable controller contains unsupported state fields");
                        validateExpressions(body);
                        if(body.has("animations")) for(JsonElement e:body.getAsJsonArray("animations")) {
                            if(e.isJsonPrimitive()) {
                                if(!source.has(e.getAsString())) throw new IOException("controller animation alias missing");
                            } else for(String name:e.getAsJsonObject().keySet())
                                if(!source.has(name)) throw new IOException("controller animation alias missing");
                        }
                        if(body.has("transitions")) for(JsonElement e:body.getAsJsonArray("transitions"))
                            for(String target:e.getAsJsonObject().keySet())
                                if(!states.has(target)) throw new IOException("controller transition target missing");
                    }
                    String id="controller.animation.twilight.wearable_"+safe+"."+key;
                    output.add(id,controller.deepCopy());aliases.addProperty(key,id);active.add(key);
                }
                JsonObject controllersFile=new JsonObject();controllersFile.addProperty("format_version","1.10.0");
                controllersFile.add("animation_controllers",output);
                files.put("animation_controllers/wearable_"+safe+".json",BedrockPackCompiler.jsonBytes(controllersFile));
            }
            if(root.has("animate")) {
                active=root.getAsJsonArray("animate").deepCopy();
                for(JsonElement e:active) {
                    if(!e.isJsonPrimitive() || !aliases.has(e.getAsString())) throw new IOException("unknown wearable animate alias");
                }
            }
            a.add("animations",aliases);a.getAsJsonObject("scripts").add("animate",active);
            files.put("animations/wearable_"+safe+".json",BedrockPackCompiler.jsonBytes(animationFile));
        }
        files.put("models/entity/wearable_"+safe+".geo.json",BedrockPackCompiler.jsonBytes(geometry));
    }

    private static void validateTree(JsonElement element, int depth, int[] remaining) throws IOException {
        if (depth > 32 || --remaining[0] < 0) throw new IOException("wearable structure exceeds its complexity budget");
        if (element instanceof JsonObject object) {
            for (var entry : object.entrySet()) {
                if (entry.getKey().length() > 128) throw new IOException("wearable field name exceeds 128 characters");
                validateTree(entry.getValue(), depth + 1, remaining);
            }
        } else if (element instanceof JsonArray array) {
            for (JsonElement entry : array) validateTree(entry, depth + 1, remaining);
        } else if (element instanceof JsonPrimitive primitive) {
            if (primitive.isNumber() && !Double.isFinite(primitive.getAsDouble()))
                throw new IOException("non-finite wearable number");
            if (primitive.isString() && primitive.getAsString().length() > 1024)
                throw new IOException("wearable string exceeds 1024 characters");
        }
    }

    private static void validateExpressions(JsonElement element) throws IOException {
        if (element instanceof JsonObject object) {
            for (var entry : object.entrySet()) validateExpressions(entry.getValue());
        } else if (element instanceof JsonArray array) {
            for (JsonElement value : array) validateExpressions(value);
        } else if (element instanceof JsonPrimitive primitive && primitive.isString()
                && SCRIPT_SYNTAX.matcher(primitive.getAsString()).find()) {
            throw new IOException("wearable animations accept single expressions without assignments or loops");
        }
    }
}
