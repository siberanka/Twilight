/* Copyright (c) 2026 siberanka. Twilight License, see LICENSE. */
package com.siberanka.twilight.compiler;

import com.google.gson.*;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.util.*;
import java.util.regex.*;

/** Extend the pinned native player animation conditions to the actual mapped custom weapons. */
final class PlayerWeaponAnimations {
    private PlayerWeaponAnimations() {}
    static final String CONTROLLER="animation_controllers/player.animation_controllers.json";
    private static final int MAX_ITEM_SELECTORS = 256;
    static final String FIRST_PERSON="animations/player_firstperson.animation.json";
    static final String THIRD_PERSON="animations/player.animation.json";
    static final String RENDER="render_controllers/player.render_controllers.json";
    static final String HUMANOID="animations/humanoid.animation.json";
    private static final String OFFHAND_VISIBLE="query.equipped_item_any_tag('slot.weapon.offhand', 'twilight:visible_offhand')";
    private static final Pattern NAME=Pattern.compile("query\\.get_equipped_item_name(\\('off_hand'\\))?\\s*(==|!=)\\s*'(bow|crossbow)'");
    static Set<String> ids(JsonObject mappings,String base) {
        Set<String> result=new TreeSet<>();
        if(mappings.has("minecraft:"+base))for(JsonElement e:mappings.getAsJsonArray("minecraft:"+base)){
            String id=e.getAsJsonObject().get("bedrock_identifier").getAsString();
            if(id.matches("twilight:[a-z0-9_]+"))result.add(id);
        }
        return result;
    }
    static String any(String slot,Collection<String> ids) {
        if(ids.isEmpty())return "0.0";
        List<String> parts=new ArrayList<>(),group=new ArrayList<>();
        for(String id:new TreeSet<>(ids)) {
            if(!id.matches("[a-z0-9_.-]+:[a-z0-9_./-]+"))continue;
            group.add("'"+id+"'");
            if(group.size()==12){parts.add(call(slot,group));group.clear();}
        }
        if(!group.isEmpty())parts.add(call(slot,group));
        return parts.isEmpty()?"0.0":"("+String.join(" || ",parts)+")";
    }
    private static String call(String slot,List<String> group) {
        return "query.is_item_name_any('slot.weapon."+slot+"', "+String.join(", ",group)+")";
    }
    static String rewrite(String expression,Map<String,Set<String>> weapons) {
        Matcher matcher=NAME.matcher(expression);StringBuffer output=new StringBuffer();
        while(matcher.find()) {
            // The native crossbow FSM assumes native item identity and charge
            // lifecycle. Never enroll custom identifiers in its transitions.
            if (matcher.group(3).equals("crossbow")) continue;
            Set<String> ids=weapons.getOrDefault(matcher.group(3),Set.of());
            if(ids.isEmpty())continue;
            String vanilla=matcher.group().replace("!=","==");
            String custom=any(matcher.group(1)==null?"mainhand":"offhand",ids);
            String replacement="("+vanilla+" || "+custom+")";
            if(matcher.group(2).equals("!="))replacement="!"+replacement;
            matcher.appendReplacement(output,Matcher.quoteReplacement(replacement));
        }
        matcher.appendTail(output);
        String bow=any("mainhand",weapons.getOrDefault("bow",Set.of()));
        if(!bow.equals("0.0"))output=new StringBuffer(output.toString().replace(
                "query.is_item_name_any('slot.weapon.mainhand', 'minecraft:bow')",
                "(query.is_item_name_any('slot.weapon.mainhand', 'minecraft:bow') || "+bow+")"));
        String spear=any("mainhand",weapons.getOrDefault("spear",Set.of()));
        String authored=any("mainhand",weapons.getOrDefault("authored_spear",Set.of()));
        // Native spear player poses assume a texture mesh. Authored cubes use
        // the ordinary hand frame, even when identified by minecraft:is_spear.
        if(!spear.equals("0.0") || !authored.equals("0.0"))
            return output.toString().replace("variable.melee_spear_equipped",
                "((variable.melee_spear_equipped || "+spear+") && !("+authored+"))");
        return output.toString();
    }
    static void write(BedrockReference reference,JsonObject mappings,Set<String> visibleOffhand,boolean weaponPoses,
                      Map<String,byte[]> files,List<String> notices) {
        Map<String,Set<String>> weapons=new TreeMap<>();
        for(String type:List.of("bow","crossbow","trident"))weapons.put(type,weaponPoses?ids(mappings,type):Set.of());
        Set<String> spears=new TreeSet<>();
        for(String base:mappings.keySet())if(weaponPoses && NativeWeaponRig.spear(base))
            spears.addAll(ids(mappings,base.substring("minecraft:".length())));
        weapons.put("spear",spears);
        // Only cube-based authored spear attachables need the native texture-mesh
        // grip offsets removed. Native sprite spears retain the vanilla grip.
        Set<String> authoredSpears=new TreeSet<>();
        for(String id:spears) {
            byte[] attachable=files.get("attachables/"+id.substring("twilight:".length())+".json");
            if(attachable!=null && new String(attachable,StandardCharsets.UTF_8).contains(".spear_first_delta"))
                authoredSpears.add(id);
        }
        weapons.put("authored_spear",authoredSpears);
        if(weapons.values().stream().allMatch(Set::isEmpty)&&visibleOffhand.isEmpty())return;
        if (weapons.values().stream().mapToLong(Set::size).sum() > MAX_ITEM_SELECTORS) {
            notices.add("Custom weapon player animation patch skipped: exceeds " + MAX_ITEM_SELECTORS + " item selectors");
            return;
        }
        // Do not overwrite a player controller supplied by another compiler stage.
        if(files.containsKey(CONTROLLER)){notices.add("Custom weapon player animation patch skipped: controller already supplied");return;}
        try {
            var source=reference.read(CONTROLLER);
            if(source.isEmpty()){notices.add("Custom weapon player animation patch unavailable: native reference missing");return;}
            JsonObject root=JsonParser.parseString(new String(source.get(),StandardCharsets.UTF_8)).getAsJsonObject();
            patch(root,weapons,visibleOffhand);
            files.put(CONTROLLER,BedrockPackCompiler.jsonBytes(root));
            // Patch the actual native hand animations rather than simulating
            // a map. Each optional asset fails independently and vanilla is
            // retained when another compiler stage owns the path.
            String authored=any("mainhand",authoredSpears);
            if(!visibleOffhand.isEmpty() || !authoredSpears.isEmpty())
                patchAsset(reference,files,notices,FIRST_PERSON,asset -> {
                    if(!visibleOffhand.isEmpty())patchFirstPerson(asset);
                    if(!authoredSpears.isEmpty())patchNativeSpearFirstPerson(asset,authored);
                });
            if(!visibleOffhand.isEmpty())
                patchAsset(reference,files,notices,RENDER,PlayerWeaponAnimations::patchRender);
            if(!authoredSpears.isEmpty())
                patchAsset(reference,files,notices,THIRD_PERSON,asset -> patchNativeSpearAttack(asset,authored));
            if(!authoredSpears.isEmpty())
                patchAsset(reference,files,notices,HUMANOID,asset -> patchNativeSpearThirdPerson(asset,authored));
        } catch(IOException | RuntimeException failure) {
            notices.add("Custom weapon player animation patch unavailable: "+failure.getMessage());
        }
    }
    private static void patchAsset(BedrockReference reference,Map<String,byte[]> files,List<String> notices,
                                   String path,java.util.function.Consumer<JsonObject> edit) {
        if(files.containsKey(path)) {
            notices.add("Custom weapon pose patch skipped: "+path+" already supplied");
            return;
        }
        try {
            var source=reference.read(path);
            if(source.isEmpty()) { notices.add("Custom weapon pose reference unavailable: "+path); return; }
            JsonObject root=JsonParser.parseString(new String(source.get(),StandardCharsets.UTF_8)).getAsJsonObject();
            edit.accept(root);
            files.put(path,BedrockPackCompiler.jsonBytes(root));
        } catch(IOException | RuntimeException failure) {
            notices.add("Custom weapon pose patch unavailable: "+path+": "+failure.getMessage());
        }
    }

    // Suppress the ordinary left-hand stance when vanilla two-handed drawing
    // or blocking owns that hand.
    private static String ordinaryStance() {
        return OFFHAND_VISIBLE+" && !query.is_using_item"
                +" && !query.is_item_name_any('slot.weapon.mainhand', 'minecraft:filled_map')";
    }

    static void patchFirstPerson(JsonObject root) {
        JsonObject definitions=root.getAsJsonObject("animations");
        JsonObject empty=definitions.getAsJsonObject("animation.player.first_person.empty_hand").getAsJsonObject("bones");
        if(empty.has("leftarm"))throw new IllegalArgumentException("Native left-arm base pose changed");
        JsonObject right=empty.getAsJsonObject("rightarm");
        JsonObject left=right.deepCopy();
        // The right arm is the native first-person reference. Reflect it
        // about X and preserve the existing VR expressions and offsets.
        for(String key:List.of("position","rotation")) {
            JsonArray original=right.getAsJsonArray(key), reflected=new JsonArray();
            for(int i=0;i<3;i++) {
                boolean negate=key.equals("position")?i==0:i!=0;
                reflected.add("("+ordinaryStance()+") ? "+(negate?"-(":"(")+original.get(i).getAsString()+") : 0.0");
            }
            left.add(key,reflected);
        }
        empty.add("leftarm",left);
        // Native arm-lowering for an absent offhand item is wrong for a
        // registered, visible custom item. Keep it for all other items.
        JsonObject swap=definitions.getAsJsonObject("animation.player.first_person.swap_item").getAsJsonObject("bones").getAsJsonObject("leftarm");
        JsonArray pos=swap.getAsJsonArray("position");
        pos.set(1,new JsonPrimitive("("+ordinaryStance()+") ? 0.0 : ("+pos.get(1).getAsString()+")"));
    }

    static void patchRender(JsonObject root) {
        JsonArray parts=root.getAsJsonObject("render_controllers").getAsJsonObject("controller.render.player.first_person").getAsJsonArray("part_visibility");
        for(JsonElement element:parts) {
            JsonObject entry=element.getAsJsonObject();
            for(String part:List.of("leftArm","leftSleeve"))if(entry.has(part))
                entry.addProperty(part,"("+entry.get(part).getAsString()+") && !("+OFFHAND_VISIBLE+")");
        }
    }

    /** Retain exactly the native phase deltas but remove the vanilla texture
     * mesh's static grip for authored models. Hold is a strict zero delta,
     * including the third-person arm (the source of the old floating grip).
     * Vanilla and texture-based custom spears keep their original values. */
    private static void nativeDelta(JsonObject bone,String channel,double[] rest,String custom,boolean hold) {
        if(bone==null || !bone.has(channel))return;
        JsonArray values=bone.getAsJsonArray(channel);
        for(int i=0;i<values.size();i++) {
            String nativeValue=values.get(i).getAsString();
            String delta=hold?"0.0":"("+nativeValue+") - ("+rest[i]+")";
            values.set(i,new JsonPrimitive(custom+" ? ("+delta+") : ("+nativeValue+")"));
        }
    }
    static void patchNativeSpearFirstPerson(JsonObject root,String custom) {
        JsonObject definitions=root.getAsJsonObject("animations");
        for(String phase:List.of("hold","use","attack")) {
            JsonObject item=definitions.getAsJsonObject("animation.player.first_person.melee_spear_"+phase)
                    .getAsJsonObject("bones").getAsJsonObject("rightitem");
            nativeDelta(item,"position",new double[]{-1.5,2.0,3.5},custom,phase.equals("hold"));
            nativeDelta(item,"rotation",new double[]{45.0,55.0,-12.5},custom,phase.equals("hold"));
        }
    }
    static void patchNativeSpearThirdPerson(JsonObject root,String custom) {
        JsonObject definitions=root.getAsJsonObject("animations");
        for(String phase:List.of("hold","use")) {
            JsonObject bones=definitions.getAsJsonObject("animation.humanoid.melee_spear_"+phase).getAsJsonObject("bones");
            JsonObject item=bones.getAsJsonObject("rightitem");
            nativeDelta(item,"position",new double[]{0.0,-1.5,-1.5},custom,phase.equals("hold"));
            if(phase.equals("hold"))nativeDelta(bones.getAsJsonObject("rightarm"),"rotation",new double[]{0,0,0},custom,true);
            else nativeDelta(item,"rotation",new double[]{0,0,0},custom,false);
        }
    }
    static void patchNativeSpearAttack(JsonObject root,String custom) {
        JsonObject item=root.getAsJsonObject("animations").getAsJsonObject("animation.player.melee_spear_attack")
                .getAsJsonObject("bones").getAsJsonObject("rightitem");
        nativeDelta(item,"position",new double[]{0.0,-1.5,-1.5},custom,false);
        nativeDelta(item,"rotation",new double[]{0,0,0},custom,false);
    }

    static void patch(JsonObject root,Map<String,Set<String>> weapons,Set<String> visibleOffhand) {
        JsonObject states=root.getAsJsonObject("animation_controllers").getAsJsonObject("controller.animation.player.root").getAsJsonObject("states");
        JsonArray third=states.getAsJsonObject("third_person").getAsJsonArray("animations");
        JsonArray first=states.getAsJsonObject("first_person").getAsJsonArray("animations");
        walk(root,weapons);
        // Avoid the unrelated trident brandish pose on authored melee spears.
        String authored=any("mainhand",weapons.getOrDefault("authored_spear",Set.of()));
        if(!authored.equals("0.0")) {
            for(JsonElement e:first)if(e.isJsonObject()&&e.getAsJsonObject().has("first_person_attack_controller")) {
                JsonObject entry=e.getAsJsonObject();
                entry.addProperty("first_person_attack_controller","("+entry.get("first_person_attack_controller").getAsString()+") && !("+authored+")");
            }
            for(JsonElement e:third)if(e.isJsonObject()) {
                JsonObject entry=e.getAsJsonObject();
                for(String key:List.of("brandish_spear","use_item_progress","attack.positions","attack.rotations"))
                    if(entry.has(key))entry.addProperty(key,"("+entry.get(key).getAsString()+") && !("+authored+")");
            }
            // Same native arm-raise alias, only while an authored spear is
            // charging/jabbing. Its rightitem offsets are neutralized above.
            // Run the exact same vanilla state controller as the sprite
            // spear. Custom hold channels are neutral and all action channels
            // are native deltas, so this does not restore the floating grip.
            extend(first,"first_person_melee_spear_controller",authored);
            extend(third,"third_person_melee_spear_controller",authored);
        }
        String trident=any("mainhand",weapons.getOrDefault("trident",Set.of()));
        String customTrident="(query.is_using_item && "+trident+")";
        String customBow="(query.is_using_item && "+any("mainhand",weapons.getOrDefault("bow",Set.of()))+")";
        if(!trident.equals("0.0")) {
            extend(third,"brandish_spear",customTrident);
            for(JsonElement e:third)if(e.isJsonObject()&&e.getAsJsonObject().has("use_item_progress")){
                JsonObject entry=e.getAsJsonObject();
                entry.addProperty("use_item_progress","("+entry.get("use_item_progress").getAsString()+") && !"+customTrident);
            }
        }
        if(!weapons.getOrDefault("bow",Set.of()).isEmpty())extend(third,"third_person_bow_equipped",customBow);
        String crossbow=any("mainhand",weapons.getOrDefault("crossbow",Set.of()));
        if (!crossbow.equals("0.0")) {
            String charging="("+crossbow+" && query.is_using_item && query.item_remaining_use_duration > 0.0 && !query.item_is_charged)";
            String charged="("+crossbow+" && !query.is_using_item && query.item_is_charged)";
            // The custom attachable draws the first-person charge pose. Extending
            // the native pose also moved the item out of view in live measurement,
            // so only third person is patched.
            append(third,"third_person_crossbow_equipped",charging);
            append(third,"crossbow_hold",charged);
        }
        // A map pose is not a generic offhand pose. It moves the hand across
        // the camera and interferes with shield/bow/crossbow animation.
        // Ordinary custom offhand attachables use their own hand binding.
    }
    private static void append(JsonArray animations,String name,String condition) {
        JsonObject entry=new JsonObject(); entry.addProperty(name,condition); animations.add(entry);
    }
    private static void extend(JsonArray animations,String name,String condition) {
        for(JsonElement e:animations)if(e.isJsonObject()&&e.getAsJsonObject().has(name)){
            JsonObject entry=e.getAsJsonObject();
            entry.addProperty(name,"("+entry.get(name).getAsString()+") || "+condition);
            return;
        }
    }
    private static void walk(JsonElement node,Map<String,Set<String>> weapons){
        if(node instanceof JsonObject obj)for(var e:obj.entrySet()){
            JsonElement value=e.getValue();
            if(value.isJsonPrimitive()&&value.getAsJsonPrimitive().isString())e.setValue(new JsonPrimitive(rewrite(value.getAsString(),weapons)));
            else walk(value,weapons);
        }else if(node instanceof JsonArray arr)for(int i=0;i<arr.size();i++){
            JsonElement value=arr.get(i);
            if(value.isJsonPrimitive()&&value.getAsJsonPrimitive().isString())arr.set(i,new JsonPrimitive(rewrite(value.getAsString(),weapons)));
            else walk(value,weapons);
        }
    }
}
