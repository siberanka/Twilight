/* Copyright (c) 2026 siberanka. Twilight License, see LICENSE. */
package com.siberanka.twilight.compiler;

import com.siberanka.twilight.source.*;
import java.util.*;
import org.yaml.snakeyaml.Yaml;
import org.yaml.snakeyaml.LoaderOptions;
import org.yaml.snakeyaml.constructor.SafeConstructor;

/** Match provider armour by actual model icon and exact companion layer pair, never by display name. */
final class ProviderWearables {
    private final ResourceIndex resources;
    private final Map<String,Set<String>> hats=new HashMap<>();
    private final Map<Selector, List<Configured>> configured = new HashMap<>();
    private record Selector(String base, String field, String value) {}
    private record Configured(Set<String> icons, String slot) {}
    record Match(CustomItemDescriptor.Equipment equipment,String sprite) {}
    ProviderWearables(ResourceIndex resources) {
        this.resources=resources;
        int records = 0;
        long inputBytes = 0;
        for(String provider:List.of("oraxen","nexo")) {
            for(String path:resources.pathsStartingWith("provider-data/"+provider+"/items/")) {
                if(!path.endsWith(".yml")&&!path.endsWith(".yaml"))continue;
                try {
                    var asset=resources.find(path).orElseThrow();
                    if(asset.size()>1_048_576)continue;
                    inputBytes += asset.size();
                    if (inputBytes > 64L * 1024 * 1024) return;
                    LoaderOptions opts=new LoaderOptions();opts.setMaxAliasesForCollections(20);opts.setNestingDepthLimit(40);opts.setCodePointLimit(1_048_576);
                    String yaml=asset.readUtf8().replaceAll("(?m)^[\\u200B-\\u200F\\uFEFF]+[ \\t]*$","");
                    if(!(new Yaml(new SafeConstructor(opts)).load(yaml) instanceof Map<?,?> items))continue;
                    for(var entry:items.entrySet()) {
                        if(!(entry.getValue() instanceof Map<?,?> item))continue;
                        if(!(item.get("Pack") instanceof Map<?,?> pack))continue;
                        if(!(item.get("material") instanceof String material))continue;
                        String base=JavaModelResolver.qualified(material.toLowerCase(Locale.ROOT),"minecraft");
                        boolean hat=item.get("Mechanics") instanceof Map<?,?> mechanics
                                && mechanics.get("hat") instanceof Map<?,?> mechanic && Boolean.TRUE.equals(mechanic.get("enabled"));
                        String slot=slot(base);
                        if(item.get("Components") instanceof Map<?,?> components
                                && components.get("equippable") instanceof Map<?,?> equip
                                && equip.get("slot") instanceof String declared) {
                            String normalized=declared.toLowerCase(Locale.ROOT);
                            if(Set.of("head","chest","legs","feet").contains(normalized))slot=normalized;
                        }
                        Set<String> models=new HashSet<>(),icons=new HashSet<>();
                        if(pack.get("model") instanceof String model)models.add(JavaModelResolver.qualified(model,"minecraft"));
                        if(pack.get("textures") instanceof List<?> textures && textures.size() <= 64)for(Object value:textures)
                            if(value instanceof String texture)icons.add(normalizeSprite(texture));
                        Integer cmd=pack.get("custom_model_data") instanceof Number n?n.intValue():null;
                        if(hat)slot="head";
                        if (slot != null && (!models.isEmpty() || !icons.isEmpty() || cmd != null)) {
                            if (++records > 8_192) return;
                            Configured metadata = new Configured(Set.copyOf(icons), slot);
                            for (String model : models) index(new Selector(base, "model", model), metadata);
                            for (String icon : icons) index(new Selector(base, "icon", icon), metadata);
                            if (cmd != null) index(new Selector(base, "cmd", cmd.toString()), metadata);
                        }
                        if(hat || "head".equals(slot) && !models.isEmpty() && icons.isEmpty()) {
                            hats.computeIfAbsent(base,k->new HashSet<>()).addAll(models);
                            if(cmd!=null)hats.get(base).add("cmd="+cmd);
                        }
                    }
                }catch(Exception ignored){/* malformed metadata must not affect ordinary items */}
            }
        }
    }

    private void index(Selector selector, Configured metadata) {
        List<Configured> bucket = configured.computeIfAbsent(selector, ignored -> new ArrayList<>());
        // Two distinct entries establish ambiguity. Retain that fact for each
        // possible slot without growing a common icon's bucket with the pack.
        if (!bucket.contains(metadata) && bucket.stream().filter(entry -> entry.slot().equals(metadata.slot())).count() < 2)
            bucket.add(metadata);
    }

    Match match(ItemCandidate candidate, ResolvedJavaModel icon, CustomItemDescriptor.Equipment equipment) {
        if(equipment!=null && equipment.assetId().filter(id->!id.startsWith("minecraft:")).isPresent())return null;
        String slot=equipment==null?slot(candidate.baseItem()):equipment.slot();
        Set<String> actualIcons=new HashSet<>();
        for(String sprite:BedrockPackCompiler.flatLayers(icon)) actualIcons.add(normalizeSprite(sprite));
        Set<String> actualModels=new HashSet<>();
        for(String model:candidate.visualModels())actualModels.add(JavaModelResolver.qualified(model,"minecraft"));
        Set<Configured> matching = new HashSet<>();
        for (String model : actualModels)
            matching.addAll(configured.getOrDefault(new Selector(candidate.baseItem(), "model", model), List.of()));
        for (String sprite : actualIcons)
            matching.addAll(configured.getOrDefault(new Selector(candidate.baseItem(), "icon", sprite), List.of()));
        if (candidate.customModelData().isPresent())
            matching.addAll(configured.getOrDefault(new Selector(candidate.baseItem(), "cmd",
                    Integer.toString(candidate.customModelData().getAsInt())), List.of()));
        Set<String> declaredSlots=new HashSet<>();
        matching.forEach(c->declaredSlots.add(c.slot()));
        if(slot==null && declaredSlots.size()==1)slot=declaredSlots.iterator().next();
        if((slot==null || "head".equals(slot)) && icon.isThreeDimensional()) {
            Set<String> keys=hats.getOrDefault(candidate.baseItem(),Set.of());
            boolean hat=candidate.visualModels().stream().map(id->JavaModelResolver.qualified(id,"minecraft")).anyMatch(keys::contains)
                    || candidate.customModelData().isPresent()&&keys.contains("cmd="+candidate.customModelData().getAsInt());
            if(hat)return new Match(new CustomItemDescriptor.Equipment("head",Optional.empty()),null);
        }
        if(slot==null || !Set.of("head","chest","legs","feet").contains(slot))return null;
        String part=switch(slot){case "head"->"helmet";case "chest"->"chestplate";case "legs"->"leggings";default->"boots";};
        Set<String> matches=new TreeSet<>();
        Set<String> sprites=new TreeSet<>(actualIcons);
        // A provider's explicit icon path remains useful if a generated item
        // model refers to an atlas alias instead of the original texture.
        if (matching.size() == 1) sprites.addAll(matching.iterator().next().icons());
        for(String texture:sprites) {
            String id=TextureSet.spriteTexture(resources,texture);
            int colon=id.indexOf(':');
            if(colon<0 || id.contains(".."))continue;
            String tail=id.substring(colon+1);
            if(!tail.matches("[a-z0-9_./-]+"))continue;
            String suffix="_"+part;
            if(tail.endsWith("_icon"))tail=tail.substring(0,tail.length()-5);
            if(!tail.endsWith(suffix))continue;
            String stem=id.substring(0,colon+1)+tail.substring(0,tail.length()-suffix.length());
            for(String sep:List.of("_armor_layer_","_armour_layer_","_layer_")) {
                String one=stem+sep+"1",two=stem+sep+"2";
                if(resources.find(JavaModelResolver.texturePath(one)).isPresent()&&resources.find(JavaModelResolver.texturePath(two)).isPresent())
                    matches.add(slot.equals("legs")?two:one);
            }
        }
        if(matches.size()!=1)return null;
        return new Match(new CustomItemDescriptor.Equipment(slot,Optional.empty()),matches.iterator().next());
    }
    private static String normalizeSprite(String value) {
        if(value.startsWith("tint#") && value.indexOf('#',5)>=0)value=value.substring(value.indexOf('#',5)+1);
        if(value.endsWith(".png"))value=value.substring(0,value.length()-4);
        return JavaModelResolver.qualified(value,"minecraft");
    }
    static String slot(String base) {
        if(base.endsWith("_helmet"))return "head";
        if(base.endsWith("_chestplate"))return "chest";
        if(base.endsWith("_leggings"))return "legs";
        if(base.endsWith("_boots"))return "feet";
        return null;
    }
}
