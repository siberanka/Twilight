/*
 * Copyright (c) 2026 siberanka.
 * Licensed under the Twilight License (PolyForm Noncommercial 1.0.0 with additional terms); see LICENSE.
 */
package com.siberanka.twilight.compiler;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.siberanka.twilight.config.TwilightConfig;
import com.siberanka.twilight.source.ContentSource;
import com.siberanka.twilight.source.CustomItemDescriptor;
import com.siberanka.twilight.source.DatapackLootEvaluator;
import com.siberanka.twilight.source.ResourceIndex;
import com.siberanka.twilight.text.TextLayoutTable;

import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Properties;
import java.util.Set;
import java.util.UUID;
import java.util.zip.ZipEntry;
import java.util.zip.ZipOutputStream;

public final class BedrockPackCompiler {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static final long ZIP_TIME = 315_532_800_000L;
    private static final int MAX_PACK_VERSION_COMPONENT = 65_535;
    private static final int MAX_BEDROCK_SAFE_IDENTIFIER_LENGTH = 36;
    /** The Geyser item mappings inside the pack, for twilight-proxy (Bedrock ignores the file). */
    public static final String PACK_MAPPINGS = "twilight/geyser_item_mappings.json";
    private final Path dataDirectory;
    private final TwilightConfig config;
    private final String minecraftVersion;
    private Map<String, Map<String, ?>> serverBiomes = Map.of();
    private Set<String> currentBiomes = Set.of();
    private boolean nameplatePlugin;
    private Set<String> chatSprites = Set.of();
    private Map<String, String> chatHeadsKnown = Map.of();
    private Map<String, String> chatHeadNames = Map.of();
    private Path chatHeadSkinCache;
    private Path chatHeadProfileCache;
    private boolean chatHeadDownload;
    private boolean chatHeadsConfigured;

    /**
     * Skins for chat player heads (with {@code withChatSprites}): learned players' skins by head, the players' names as
     * they are written by head ({@code n/<lower case name>}), the skin cache and a profile lookup cache; {@code download} allows asking Mojang's profile and texture services.
     */
    public BedrockPackCompiler withChatHeads(Map<String, String> known, Map<String, String> names, Path skinCache,
                                             Path profileCache, boolean download) {
        chatHeadsKnown = known == null ? Map.of() : Map.copyOf(known);
        chatHeadNames = names == null ? Map.of() : Map.copyOf(names);
        chatHeadSkinCache = skinCache;
        chatHeadProfileCache = profileCache;
        chatHeadDownload = download;
        chatHeadsConfigured = true;
        return this;
    }

    /** Sets the atlas sprite keys needed by chat object components. */
    public BedrockPackCompiler withChatSprites(Set<String> keys) {
        chatSprites = keys == null ? Set.of() : new HashSet<>(keys);
        return this;
    }
    private com.siberanka.twilight.conflicts.Conflicts.CraftEngineYield craftEngineYield = com.siberanka.twilight.conflicts.Conflicts.CraftEngineYield.NONE;

    /** Leaves overlapping content to CraftEngine's Geyser extension. */
    public BedrockPackCompiler withCraftEngineYield(com.siberanka.twilight.conflicts.Conflicts.CraftEngineYield value) {
        craftEngineYield = java.util.Objects.requireNonNull(value);
        return this;
    }

    public BedrockPackCompiler(Path dataDirectory, TwilightConfig config) {
        this(dataDirectory, config, null);
    }

    public BedrockPackCompiler(Path dataDirectory, TwilightConfig config, String minecraftVersion) {
        this.dataDirectory = dataDirectory.toAbsolutePath().normalize();
        this.config = config;
        this.minecraftVersion = minecraftVersion;
    }

    /**
     * Custom biomes of the running server's registry (datapack and plugin biomes, such as
     * RealisticSeasons' seasonal ones) as Java biome definitions; their looks get Bedrock biome slots.
     */
    public BedrockPackCompiler withServerBiomes(Map<String, Map<String, ?>> biomes) {
        return withServerBiomes(biomes, Set.of());
    }

    /** @param current biomes a seasons plugin shows now: their looks get slots first */
    public BedrockPackCompiler withServerBiomes(Map<String, Map<String, ?>> biomes, Set<String> current) {
        this.serverBiomes = Map.copyOf(biomes);
        this.currentBiomes = Set.copyOf(current);
        return this;
    }

    /**
     * Whether the pack carries the Bedrock entity that shows custom items in Java item displays (furniture, model
     * bones). It holds a copy of every 3D item's geometry and animation in one entity, which the client builds at
     * load: on a server with thousands of 3D items that takes minutes on a phone. Only Twilight's display bridge on
     * the same server's Geyser uses it, so a pack for a proxy's Geyser leaves it out.
     */
    /**
     * Whether a custom elytra also redraws Bedrock's own elytra. Geyser sends every glider in the chest slot to
     * Bedrock as the vanilla elytra (GliderUtils.toBedrockChest), so the client never sees the custom item there and
     * an attachable bound to it never applies; only an attachable for minecraft:elytra can show the wings.
     */
    public BedrockPackCompiler withElytraOverride(boolean value) {
        this.elytraOverride = value;
        return this;
    }

    /**
     * Whether a Bedrock player sees their own custom elytra with its wings. The vanilla elytra's attachable then
     * picks its texture from the wearer's {@code twilight:elytra} entity property, which the Geyser runtime sets
     * from the item a player wears (Geyser sends every worn glider as the vanilla elytra). Takes precedence over
     * {@link #withElytraOverride}.
     */
    public BedrockPackCompiler withElytraPerPlayer(boolean value) {
        this.elytraPerPlayer = value;
        return this;
    }

    public BedrockPackCompiler withItemDisplays(boolean value) {
        this.itemDisplays = value;
        return this;
    }

    private boolean itemDisplays = true;
    private boolean elytraOverride = false;
    private boolean elytraPerPlayer = false;
    /** Keys of the items shown in Java item displays ({@code DisplayedItems}); null gives every item a variant. */
    private Set<String> displayedItems;

    /**
     * Only items shown in item displays here (and model bones) get a display variant: the client builds every
     * variant's cubes while it loads the pack. Null (the default) gives every custom item one.
     */
    public BedrockPackCompiler withDisplayedItems(Set<String> keys) {
        this.displayedItems = keys == null ? null : Set.copyOf(keys);
        return this;
    }

    /** Items with their own model ({@code item=}) and block states ({@code block=}) seen in displays. */
    private Set<String> displayedOwn = Set.of();

    /**
     * Displays of items without custom data and block displays, seen on this server or reported by twilight-proxy:
     * they get display variants of the item's own model and of the block state's model.
     */
    public BedrockPackCompiler withDisplayedOwnModels(Set<String> keys) {
        this.displayedOwn = keys == null ? Set.of() : Set.copyOf(keys);
        return this;
    }

    private Set<String> headSkins = Set.of(), headNames = Set.of(), playerSkins = Set.of();

    /** The skins of the players who joined, most recent first (see {@code PlayerSkins}). */
    public BedrockPackCompiler withPlayerSkins(Set<String> skins) {
        this.playerSkins = skins == null ? Set.of() : new java.util.LinkedHashSet<>(skins);
        return this;
    }
    public enum ExperimentalFeature {
        DATAPACK_DISCOVERY, MULTIPART_BLOCKS, BIOME_AMBIENCE, VANILLA_BIOME_OVERRIDES,
        ITEM_DISPLAY_CONTEXTS, HELD_WEAPONS, PLAYER_WEAPON_ANIMATIONS, TRIDENT_PROJECTILES,
        ANIMATED_EQUIPMENT, WEARABLE_RIGS, PROVIDER_WEARABLES, OFFHAND_COSMETICS, EMISSIVE_ITEMS,
        PACK_TEXTURE_DEDUPLICATION, PLACED_FURNITURE, HORSE_ARMOR_SLOTS, FISHING_ROD_BUTTONS, NATIVE_PARTICLES,
        DATAPACK_STATIC_ANALYSIS, DYNAMIC_COMPOSITE_ITEMS, ANIMATION_SAMPLING;

        /** Switches kept in source but not in this release; the release process fills this set. */
        public static final Set<ExperimentalFeature> NOT_IN_RELEASE =
                java.util.Collections.unmodifiableSet(java.util.EnumSet.of(NATIVE_PARTICLES, FISHING_ROD_BUTTONS));

        /** Returns whether a configured switch is included in the release. */
        public static boolean active(ExperimentalFeature feature, boolean configured, Set<ExperimentalFeature> withheld) {
            return configured && !withheld.contains(feature);
        }

        /** Returns the configuration key for this switch. */
        public String configKey() {
            return "generation." + name().toLowerCase(Locale.ROOT).replace('_', '-');
        }
    }

    private Set<ExperimentalFeature> experimental = Set.of();

    public BedrockPackCompiler withExperimentalFeatures(Set<ExperimentalFeature> features) {
        experimental = Set.copyOf(features);
        return this;
    }

    private boolean vanillaItemNames;

    /** Mappings name items after their base item (a Bedrock vanilla key, else the Java en_us name). */
    public BedrockPackCompiler withVanillaItemNames(boolean enabled) {
        vanillaItemNames = enabled;
        return this;
    }

    private boolean enabled(ExperimentalFeature feature) {
        return experimental.contains(feature);
    }

    static boolean writesPlayerPatch(boolean playerWeaponAnimations, boolean offhandCosmetics, boolean anyVisibleOffhand) {
        return playerWeaponAnimations || (offhandCosmetics && anyVisibleOffhand);
    }

    private SkinCache skins;
    private boolean discoverDatapackHeads;
    private boolean entityTextures;
    private boolean entityTextureVariants;
    public BedrockPackCompiler withEntityTextures(boolean enabled, boolean variants) {
        entityTextures = enabled; entityTextureVariants = variants; return this;
    }
    private int datapackHeadLimit;

    /** Additional static loot skulls, beyond active/configured and literal entity skulls. */
    public BedrockPackCompiler withDatapackHeadLimit(int limit) {
        datapackHeadLimit = Math.clamp(limit, 0, com.siberanka.twilight.geyser.CustomSkulls.MAX);
        return this;
    }

    /**
     * The player heads the server shows ({@code PlayerHeads}): their skins (hashes) and user names go into the pack
     * for Geyser's custom skulls, and heads seen in displays get a display model drawn with their skin.
     *
     * @param skinCache where downloaded skins are kept; {@code download} allows asking Mojang's texture server
     */
    public BedrockPackCompiler withPlayerHeads(Set<String> skins, Set<String> names, Path skinCache, boolean download) {
        this.headSkins = skins == null ? Set.of() : new java.util.TreeSet<>(skins);
        this.headNames = names == null ? Set.of() : new java.util.TreeSet<>(names);
        this.skins = skinCache == null ? null : new SkinCache(skinCache, download);
        this.discoverDatapackHeads = download;
        return this;
    }
    private boolean pocketJavaLayout = true;
    private String scoreboardNumbers = "shown";
    private String sidebarWidth = "bedrock";
    private boolean customBlocks = true;
    private Map<String, CustomItemDescriptor.Equipment> baseEquipment = Map.of();

    /**
     * What each base item is worn as when it is armour (item id to slot and equipment asset). A resource pack item that
     * no provider registers has no live item to read its worn look from, so it keeps its base item's, as on Java.
     */
    public BedrockPackCompiler withBaseEquipment(Map<String, CustomItemDescriptor.Equipment> equipment) {
        this.baseEquipment = equipment == null ? Map.of() : Map.copyOf(equipment);
        return this;
    }

    private Map<String, Integer> blockLights = Map.of();

    /** Light levels of custom block states (Java state string to 1..15) that Bedrock's custom blocks emit. */
    public BedrockPackCompiler withBlockLights(Map<String, Integer> lights) {
        this.blockLights = lights == null ? Map.of() : Map.copyOf(lights);
        return this;
    }

    /** {@code geyser.custom-blocks}: convert content plugins' custom blocks (note blocks, mushroom blocks, tripwire). */
    public BedrockPackCompiler withCustomBlocks(boolean value) {
        this.customBlocks = value;
        return this;
    }

    /**
     * {@code ui.pocket-container-layout}: true gives chest screens of Bedrock's pocket UI profile (phones) the
     * Java layout of desktop screens; false keeps Bedrock's two-column pocket screens.
     */
    public BedrockPackCompiler withPocketContainerLayout(boolean java) {
        this.pocketJavaLayout = java;
        return this;
    }

    /** Selects how the sidebar displays score numbers. */
    public BedrockPackCompiler withScoreboardNumbers(String mode) {
        this.scoreboardNumbers = mode;
        return this;
    }

    /** Selects the sidebar width. */
    public BedrockPackCompiler withSidebarWidth(String mode) {
        this.sidebarWidth = mode;
        return this;
    }
    private int maxGlyphCell = 512;
    private int maxAnimatedFrame = 0;
    /** 0 preserves source resolution. The optional limit applies only to animated model atlases. */
    public BedrockPackCompiler withMaxAnimatedFrame(int pixels) {
        maxAnimatedFrame = pixels == 0 ? 0 : Math.clamp(pixels, 64, 2048);
        return this;
    }

    /** {@code ui.max-glyph-cell}: the largest glyph cell (512, 256, 128 or 64 pixels). */
    public BedrockPackCompiler withMaxGlyphCell(int size) {
        this.maxGlyphCell = size;
        return this;
    }

    /** A nameplate plugin draws its own tag backgrounds (ui.nametag-background: auto hides Bedrock's box). */
    public BedrockPackCompiler withNameplatePlugin(boolean value) {
        this.nameplatePlugin = value;
        return this;
    }

    public BuildResult build(List<ContentSource> sources, List<CustomItemDescriptor> liveItems) throws IOException {
        try (VanillaAssetCache vanillaAssets = minecraftVersion == null ? null : new VanillaAssetCache(
                     dataDirectory, minecraftVersion, config.downloadVanillaAssets());
             ResourceIndex resources = vanillaAssets == null ? ResourceIndex.build(sources, config)
                     : ResourceIndex.build(sources, config, vanillaAssets::packFormat)) {
            return build(resources, liveItems, vanillaAssets);
        }
    }

    private BuildResult build(ResourceIndex resources, List<CustomItemDescriptor> liveItems,
                              VanillaAssetCache vanillaAssets) throws IOException {
        TextureAnimation.MODE.set(TextureAnimation.Mode.of(config.animatedTextures()));
        TextureAnimation.SAMPLING.set(enabled(ExperimentalFeature.ANIMATION_SAMPLING));
        TextureSet.MAX_ANIMATED_FRAME.set(maxAnimatedFrame);
        TextureSet.DEDUPLICATE.set(enabled(ExperimentalFeature.PACK_TEXTURE_DEDUPLICATION));
        try {
            return compile(resources, liveItems, vanillaAssets);
        } finally {
            TextureAnimation.MODE.remove();
            TextureAnimation.SAMPLING.remove();
            TextureSet.MAX_ANIMATED_FRAME.remove();
            TextureSet.DEDUPLICATE.remove();
            TextureSet.MISSING_FILES.remove();
            TextureSet.ANIMATION_NOTES.remove();
            TextureSet.SKINS.remove();
        }
    }

    private BuildResult compile(ResourceIndex resources, List<CustomItemDescriptor> liveItems,
                                VanillaAssetCache vanillaAssets) throws IOException {
        boolean staticAnalysis = enabled(ExperimentalFeature.DATAPACK_DISCOVERY)
                && enabled(ExperimentalFeature.DATAPACK_STATIC_ANALYSIS);
        int dataPackFormat = 0;
        if (staticAnalysis && vanillaAssets != null) {
            try {
                dataPackFormat = vanillaAssets.packFormat(ContentSource.Kind.DATAPACK).major();
            } catch (Exception ignored) {
                dataPackFormat = 0;
            }
        }
        var datapack = enabled(ExperimentalFeature.DATAPACK_DISCOVERY)
                ? com.siberanka.twilight.source.DatapackItemCollector.collect(resources, staticAnalysis, dataPackFormat)
                : com.siberanka.twilight.source.DatapackItemCollector.Result.EMPTY;
        Set<String> displayedItems = this.displayedItems;
        Set<String> displayedOwn = this.displayedOwn;
        Set<String> headSkins = this.headSkins;
        Set<String> cachedDatapackDisplays = new java.util.HashSet<>();
        boolean heldWeapons = enabled(ExperimentalFeature.HELD_WEAPONS);
        boolean offhand = enabled(ExperimentalFeature.OFFHAND_COSMETICS);
        boolean emissive = enabled(ExperimentalFeature.EMISSIVE_ITEMS);
        Set<String> foreignSelectors = new java.util.TreeSet<>();
        for (CustomItemDescriptor item : liveItems) {
            item.itemModel().ifPresent(model -> foreignSelectors.add(item.baseItem() + "|" + model));
        }
        List<CustomItemDescriptor> combined = new ArrayList<>(liveItems);
        combined.addAll(datapack.items());
        liveItems = combined;
        if (displayedItems != null) {
            Set<String> merged = new java.util.TreeSet<>(displayedItems);
            merged.addAll(datapack.displayModels());
            displayedItems = merged;
        }
        if (discoverDatapackHeads && enabled(ExperimentalFeature.DATAPACK_DISCOVERY)) {
            Set<String> merged = new java.util.LinkedHashSet<>(new java.util.TreeSet<>(headSkins));
            merged.addAll(new java.util.TreeSet<>(datapack.entityHeads()));
            datapack.heads().stream().sorted().filter(hash -> !merged.contains(hash))
                    .limit(datapackHeadLimit).forEach(merged::add);
            headSkins = merged;
            // Precompile skull display variants; actual transforms remain runtime-driven.
            Set<String> own = new java.util.TreeSet<>(displayedOwn);
            for (String hash : datapack.displayHeads().stream().sorted().limit(256).toList()) {
                if (own.add("head=" + hash)) cachedDatapackDisplays.add(hash);
            }
            displayedOwn = own;
        }
        ItemCandidateCollector collector = new ItemCandidateCollector(resources, heldWeapons, enabled(ExperimentalFeature.DYNAMIC_COMPOSITE_ITEMS))
                .withCraftEngineYield(craftEngineYield);
        List<ItemCandidate> candidates = collector.collect(liveItems);
        JavaModelResolver resolver = new JavaModelResolver(resources, vanillaAssets);
        JavaItemDefinitionResolver contextResolver = new JavaItemDefinitionResolver(resources, enabled(ExperimentalFeature.DYNAMIC_COMPOSITE_ITEMS));
        VanillaItemReference vanillaItems = new VanillaItemReference(resources, vanillaAssets);
        Map<String, byte[]> packFiles = new LinkedHashMap<>();
        JsonObject textureData = new JsonObject();
        JsonObject mappedItems = new JsonObject();
        List<String> problems = new ArrayList<>();
        List<String> notices = new ArrayList<>(datapack.notices());
        problems.addAll(collector.problems());
        notices.addAll(collector.notices());
        for (String entry : resources.metadataProblems()) {
            String message = "Skipped source with invalid pack metadata: " + entry;
            if (config.strict()) problems.add(message);
            else notices.add(message);
        }
        for (String message : resources.skippedSources()) {
            if (config.strict()) problems.add(message);
            else notices.add(message);
        }
        DisplayEntityResources displays = new DisplayEntityResources(enabled(ExperimentalFeature.PLACED_FURNITURE));
        DisplayModels displayModels = new DisplayModels(resources, vanillaAssets, resolver);
        // Precompile actual placed furniture model IDs before ordinary item
        // displays consume the bounded animation budget.
        Set<String> claimedModels = new java.util.TreeSet<>();
        if (craftEngineYield.displays()) claimedModels.addAll(craftEngineYield.displayKeys());
        int furnitureModels = itemDisplays && enabled(ExperimentalFeature.PLACED_FURNITURE) ? displayModels.addFurniture(displays, notices, claimedModels) : 0;
        Set<String> visibleOffhand = new java.util.TreeSet<>();
        int converted = 0, threeDimensional = 0, displayOnly = 0, offhandCosmetics = 0;
        // Java item model -> Bedrock item: an item drawn with a custom block's model places that block.
        Map<String, String> itemModels = new LinkedHashMap<>();

        Map<String, CustomItemDescriptor.Equipment> worn = equipmentBySelector(liveItems);
        Map<String, CustomItemDescriptor.Use> uses = useBySelector(liveItems);
        Set<String> liveSelectors = liveSelectors(liveItems);
        ProviderWearables providerWearables = enabled(ExperimentalFeature.PROVIDER_WEARABLES)
                ? new ProviderWearables(resources) : null;
        Set<String> emitted = new HashSet<>();
        // Wings texture path -> the elytra items that wear it (items Geyser sends to Bedrock as the vanilla elytra).
        Map<String, List<String>> gliderWings = new java.util.TreeMap<>();
        Map<String, EquipmentAnimation.Frames> wingAnimations = new java.util.TreeMap<>();
        TridentProjectiles projectiles = new TridentProjectiles();
        for (ItemCandidate candidate : candidates) {
            TextureSet.MISSING_FILES.get().clear();
            flushAnimationNotes(notices);
            try {
                // A custom selector may show a vanilla model (menu buttons often use a barrier).
                boolean customSelector = candidate.customModelData().isPresent() || !candidate.predicates().isEmpty()
                        || ((heldWeapons || enabled(ExperimentalFeature.ITEM_DISPLAY_CONTEXTS)
                        || enabled(ExperimentalFeature.DATAPACK_DISCOVERY) || enabled(ExperimentalFeature.TRIDENT_PROJECTILES))
                        && !candidate.mappingModel().startsWith("minecraft:"));
                ResolvedJavaModel model = resolver.resolveAll(candidate.visualModels(), customSelector);
                ResolvedJavaModel authoredIcon = model;
                ResolvedJavaModel authoredDisplay = model;
                List<String> heldModels = candidate.visualModels();
                if (enabled(ExperimentalFeature.ITEM_DISPLAY_CONTEXTS)
                        && candidate.customModelData().isEmpty() && candidate.predicates().isEmpty()) {
                    List<String> gui = contextResolver.contextModels(candidate.mappingModel(), "gui");
                    List<String> held = contextResolver.contextModels(candidate.mappingModel(), "firstperson_righthand");
                    List<String> fixed = contextResolver.contextModels(candidate.mappingModel(), "fixed");
                    if (!gui.isEmpty() && !gui.equals(candidate.visualModels())) authoredIcon = resolver.resolveAll(gui, customSelector);
                    if (!fixed.isEmpty() && !fixed.equals(candidate.visualModels())) authoredDisplay = resolver.resolveAll(fixed, customSelector);
                    if (!held.isEmpty()) {
                        heldModels = held;
                        if (!held.equals(candidate.visualModels())) model = resolver.resolveAll(held, customSelector);
                    }
                }
                OffhandChoice firstOffhand = OffhandChoice.DEFAULT, thirdOffhand = OffhandChoice.DEFAULT;
                if (offhand && candidate.customModelData().isEmpty() && candidate.predicates().isEmpty()
                        && candidate.nativeStateModels().isEmpty()) {
                    firstOffhand = offhandChoice(contextResolver, resolver, candidate, heldModels,
                            "firstperson_lefthand", customSelector);
                    thirdOffhand = offhandChoice(contextResolver, resolver, candidate, heldModels,
                            "thirdperson_lefthand", customSelector);
                }
                boolean separateIcon = authoredIcon != model;
                boolean separateDisplay = authoredDisplay != model;
                if (!model.isThreeDimensional() && flatLayers(model).isEmpty()
                        && candidate.nativeStateModels().isEmpty()) {
                    // No elements and no layers: Java draws it with a special renderer (player skin heads,
                    // shields, banners). Geyser renders those natively; a converted icon would replace that.
                    notices.add(candidate.baseItem() + " -> " + candidate.visualModels()
                            + ": drawn by Java's special renderer; Bedrock keeps its native rendering");
                    continue;
                }
                String identifier = bedrockIdentifier(candidate);
                if (!emitted.add(identifier)) {
                    // Geyser matches one Bedrock item per selector; Java uses the first matching entry as well.
                    notices.add(candidate.baseItem() + " -> " + candidate.visualModels()
                            + ": another model already uses the same item selector; the first one is kept");
                    continue;
                }
                String safe = identifier.substring(identifier.indexOf(':') + 1);
                if (itemDisplays && modelBone(candidate) && model.isThreeDimensional()) {
                    String boneKey = boneKey(candidate);
                    // Only item displays show model bones: the display variant is all they need. Without a Bedrock
                    // item, attachable and icon each, a model-heavy pack loads faster and Geyser registers fewer items.
                    TextureSet atlas = TextureSet.atlas(resources, List.copyOf(usedTextures(model)), vanillaAssets);
                    displays.addModel(boneKey, geometry(safe, model, atlas, geometryBounds(model)), atlas.png(),
                            model.renderParts().stream().map(ResolvedJavaModel::display).toList(), oneSided(model), atlas.animation());
                    converted++;
                    threeDimensional++;
                    displayOnly++;
                    if (!TextureSet.MISSING_FILES.get().isEmpty()) {
                        notices.add(candidate.baseItem() + " -> " + candidate.visualModels() + ": textures that exist in no pack "
                                + "show Java's missing texture, as on Java: " + TextureSet.MISSING_FILES.get());
                    }
                    continue;
                }
                String texturePath = "textures/twilight/" + safe;
                String iconKey = "twilight." + safe;
                List<String> layers = flatLayers(model);
                NativeWeapon nativeWeapon = nativeWeapon(candidate, model, resolver, resources, vanillaItems, vanillaAssets);
                DynamicWeapon dynamicWeapon = nativeWeapon == null ? dynamicWeapon(candidate, resolver, displayModels, heldWeapons) : null;
                // Bedrock draws a plain flat item from its icon, which cannot animate: an animated one is drawn by
                // an attachable, whose texture can (its icon keeps the first frame).
                boolean animatedFlat = !model.isThreeDimensional() && nativeWeapon == null && dynamicWeapon == null
                        && TextureSet.anyAnimated(resources, layers, vanillaAssets);
                ResolvedJavaModel inventoryModel = model;
                if (heldWeapons && nativeWeapon == null && dynamicWeapon == null && customSelector
                        && (model.handheld() || weaponType(candidate.baseItem()) != null
                            || candidate.baseItem().equals("minecraft:fishing_rod")
                            || requiresCustomFlat(candidate, model, vanillaItems))
                        && !model.isThreeDimensional()) {
                    model = weaponGeometry(model, displayModels);
                }
                boolean customFlat = !model.isThreeDimensional() && nativeWeapon == null &&
                        (animatedFlat || requiresCustomFlat(candidate, model, vanillaItems)
                                 || firstOffhand.explicit() || thirdOffhand.explicit());
                byte[] icon;
                if (dynamicWeapon != null) {
                    Set<String> stateTextures = new LinkedHashSet<>();
                    for (ResolvedJavaModel state : dynamicWeapon.states()) stateTextures.addAll(usedTextures(state));
                    TextureSet atlas = TextureSet.atlas(resources, List.copyOf(stateTextures), vanillaAssets);
                    packFiles.put(texturePath + ".png", atlas.png());
                    icon = heldWeapons && !model.isThreeDimensional()
                            ? TextureSet.png(TextureSet.layeredIcon(resources, layers, vanillaAssets))
                            : TextureSet.png(GuiIconRenderer.render(model, atlas, geometryElements(model)));
                    packFiles.put("textures/twilight/" + safe + "_icon.png", icon);
                    boolean nativeTrident = dynamicWeapon.type().equals("trident")
                            && NativeWeaponRig.tridentCompatible(dynamicWeapon.states());
                    for (int state = 0; state < dynamicWeapon.states().size(); state++) {
                        String stateSafe = safe + "_state_" + state;
                        ResolvedJavaModel stateModel = dynamicWeapon.states().get(state);
                        GeometryBounds bounds = geometryBounds(stateModel);
                        JsonObject stateGeometry = geometry(stateSafe, stateModel, atlas, bounds);
                        if (nativeTrident) NativeWeaponRig.tridentGeometry(stateGeometry);
                        packFiles.put("models/entity/geometry." + stateSafe + ".geo.json", jsonBytes(stateGeometry));
                        packFiles.put("animations/" + stateSafe + ".animation.json",
                                jsonBytes(dynamicWeapon.type().equals("trident") && state > 0
                                        ? tridentUseAnimations(stateSafe, dynamicWeapon.states().getFirst(), stateModel, offhand)
                                        : animations(stateSafe, stateModel, false, heldWeapons ? drawKind(candidate.baseItem()) : null, offhand)));
                    }
                    JsonObject weaponAttachable = nativeTrident
                            ? NativeWeaponRig.trident(identifier, "geometry.twilight." + safe + "_state_0", texturePath)
                            : dynamicWeaponAttachable(identifier, safe, texturePath, dynamicWeapon.type(), dynamicWeapon.states().size(), heldWeapons);
                    JsonObject weaponController = dynamicRenderController(safe, dynamicWeapon.states().size());
                    if (nativeTrident) {
                        TextureAnimation.Plan motion = entityPlan(atlas, candidate.mappingModel(), notices);
                        if (motion != null) animateAttachable(weaponAttachable,safe,
                                writeFrames(packFiles,texturePath,atlas,motion),motion,packFiles);
                    } else {
                        TextureAnimation.Plan motion = heldWeapons ? entityPlan(atlas, candidate.mappingModel(), notices) : null;
                        if (motion != null) {
                            List<String> framePaths = writeFrames(packFiles, texturePath, atlas, motion);
                            animateDynamicWeapon(weaponAttachable, weaponController, safe, framePaths, motion);
                        }
                        packFiles.put("render_controllers/" + safe + ".render_controllers.json", jsonBytes(weaponController));
                    }
                    if (emissive) {
                        EmissiveLayers.unsupported(resources, stateTextures, candidate.mappingModel(), notices);
                    }
                    packFiles.put("attachables/" + safe + ".json", jsonBytes(weaponAttachable));
                    // Runtime weapon states are for hands. Frames, dropped items and
                    // item displays still need the resting model under the same item identifier.
                    ResolvedJavaModel resting = separateDisplay ? authoredDisplay : dynamicWeapon.states().getFirst();
                    if (itemDisplays && heldWeapons && (resting.isThreeDimensional()
                            ? displayed(candidate, displayedItems) : displayedFlat(candidate, displayedItems))) {
                        if (resting.isThreeDimensional()) {
                            TextureSet restingAtlas = separateDisplay
                                    ? TextureSet.atlas(resources, List.copyOf(usedTextures(resting)), vanillaAssets) : atlas;
                            displays.add(identifier, geometry(safe, resting, restingAtlas, geometryBounds(resting)), restingAtlas.png(),
                                    resting.renderParts().stream().map(ResolvedJavaModel::display).toList(),
                                    oneSided(resting), restingAtlas.animation());
                        } else {
                            flatDisplay(displayModels, identifier, resting, displays, candidate, notices);
                        }
                    }
                    if (dynamicWeapon.states().stream().anyMatch(ResolvedJavaModel::isThreeDimensional)) threeDimensional++;
                } else if (model.isThreeDimensional() || customFlat) {
                    Set<String> usedTextures = usedTextures(model);
                    if (usedTextures.contains(TextureSet.MISSING)) {
                        notices.add(candidate.baseItem() + " -> " + candidate.visualModels()
                                + ": faces without a defined texture show Java's missing texture, as on Java");
                    }
                    TextureSet atlas = TextureSet.atlas(resources, List.copyOf(usedTextures), vanillaAssets);
                    GeometryBounds bounds = geometryBounds(model);
                    packFiles.put(texturePath + ".png", atlas.png());
                    icon = (model != inventoryModel || animatedFlat && !requiresCustomFlat(candidate, model, vanillaItems))
                            ? TextureSet.png(TextureSet.layeredIcon(resources, layers, vanillaAssets))
                            : TextureSet.png(GuiIconRenderer.render(model, atlas, geometryElements(model)));
                    packFiles.put("textures/twilight/" + safe + "_icon.png", icon);
                    TextureAnimation.Plan motion = entityPlan(atlas, candidate.baseItem() + " -> " + candidate.visualModels(), notices);
                    List<String> statePaths = motion == null ? null : writeFrames(packFiles, texturePath, atlas, motion);
                    JsonObject itemGeometry = geometry(safe, model, atlas, bounds);
                    boolean offhandCosmetic = offhand && (firstOffhand.hidden() || hiddenOffhand(
                            firstOffhand.model() == null ? model : firstOffhand.model(), "firstperson_lefthand"))
                            && !(thirdOffhand.hidden() || hiddenOffhand(
                            thirdOffhand.model() == null ? model : thirdOffhand.model(), "thirdperson_lefthand"));
                    if (offhandCosmetic) expandOffhandBounds(itemGeometry, model, bounds);
                    // Bows and crossbows (pull and charge states) keep their measured mapping.
                    boolean tall = !candidate.baseItem().equals("minecraft:bow") && !candidate.baseItem().equals("minecraft:crossbow")
                            && candidate.nativeStateModels().isEmpty()
                            && (!heldWeapons || (!NativeWeaponRig.spear(candidate.baseItem())
                            && !candidate.baseItem().equals("minecraft:trident"))) && tallCorrection(model) != null;
                    if (tall) addViewBone(itemGeometry);
                    packFiles.put("models/entity/geometry." + safe + ".geo.json", jsonBytes(itemGeometry));
                    packFiles.put("animations/" + safe + ".animation.json",
                            jsonBytes(animations(safe, model, tall, drawKind(candidate.baseItem()), offhand)));
                    JsonObject itemAttachable = attachable(identifier, safe, texturePath, oneSided(model), drawKind(candidate.baseItem()), heldWeapons);
                    if (motion != null) animateAttachable(itemAttachable, safe, statePaths, motion, packFiles);
                    if (heldWeapons && NativeWeaponRig.spear(candidate.baseItem()) && !inventoryModel.isThreeDimensional()
                            && flatLayers(inventoryModel).size() == 1) {
                        // Native spear geometry is a texture mesh with the vanilla grip orientation.
                        // Use the separate authored in-hand sprite, not the GUI icon or packed atlas.
                        String spearTexture = texturePath + "_spear";
                        packFiles.put(spearTexture + ".png", TextureSet.png(TextureSet.frame(resources,
                                flatLayers(inventoryModel).getFirst(), vanillaAssets)));
                        itemAttachable = NativeWeaponRig.spear(identifier, spearTexture);
                        var spriteMotion=TextureSet.animatedSprite(resources,flatLayers(inventoryModel).getFirst(),vanillaAssets);
                        if(spriteMotion!=null) {
                            var plan=TextureAnimation.plan(spriteMotion,false,TextureAnimation.MAX_ENTITY_STATES);
                            if(plan!=null) animateAttachable(itemAttachable,safe,EquipmentAnimation.write(plan,packFiles).paths(),plan,packFiles);
                        }
                    } else if (heldWeapons && NativeWeaponRig.spear(candidate.baseItem()) && model.isThreeDimensional()) {
                        // Keep the authored grip and use native spear state animations.
                        // The texture-mesh idle offsets do not apply to these cubes.
                        NativeWeaponRig.spearGeometry(itemGeometry);
                        packFiles.put("models/entity/geometry." + safe + ".geo.json", jsonBytes(itemGeometry));
                        JsonObject poses=authoredSpearPoses(safe,model);
                        NativeWeaponRig.authoredSpear(itemAttachable,poses,safe);
                        packFiles.put("animations/" + safe + ".animation.json",jsonBytes(poses));
                    } else if (heldWeapons && candidate.baseItem().equals("minecraft:trident") && model.isThreeDimensional() && model.parts().isEmpty()) {
                        // A former sword model now configured as a trident may have no throwing override.
                        NativeWeaponRig.tridentGeometry(itemGeometry);
                        packFiles.put("models/entity/geometry." + safe + ".geo.json", jsonBytes(itemGeometry));
                        itemAttachable=NativeWeaponRig.trident(identifier,"geometry.twilight."+safe,texturePath);
                        if(motion!=null)animateAttachable(itemAttachable,safe,statePaths,motion,packFiles);
                    } else {
                        // Java offhand cosmetics remain actual held items, not extra entities or elytras.
                        if (offhand) applyOffhandContexts(resources, vanillaAssets, safe, model, firstOffhand, thirdOffhand,
                                itemAttachable, packFiles, notices);
                        if (offhandCosmetic) offhandCosmetics++;
                        // Emissive companion masks share the base atlas's UV layout and perspective.
                        if (emissive) try {
                            EmissiveLayers.apply(resources, vanillaAssets, safe, atlas, usedTextures,
                                    itemAttachable, packFiles, notices);
                        } catch (IOException | RuntimeException unsupported) {
                            notices.add(candidate.mappingModel()+": emissive mask unavailable: "+unsupported.getMessage());
                        }
                    }
                    packFiles.put("attachables/" + safe + ".json", jsonBytes(itemAttachable));
                    if (itemDisplays && separateDisplay && displayed(candidate, displayedItems)) {
                        if (authoredDisplay.isThreeDimensional()) {
                            TextureSet displayAtlas = TextureSet.atlas(resources, List.copyOf(usedTextures(authoredDisplay)), vanillaAssets);
                            displays.add(identifier, geometry(safe, authoredDisplay, displayAtlas, geometryBounds(authoredDisplay)), displayAtlas.png(),
                                    authoredDisplay.renderParts().stream().map(ResolvedJavaModel::display).toList(),
                                    oneSided(authoredDisplay), displayAtlas.animation());
                        } else flatDisplay(displayModels, identifier, authoredDisplay, displays, candidate, notices);
                    } else if (itemDisplays && model.isThreeDimensional() && displayed(candidate, displayedItems)) {
                        displays.add(identifier, geometry(safe, model, atlas, bounds), packFiles.get(texturePath + ".png"),
                                model.renderParts().stream().map(ResolvedJavaModel::display).toList(), oneSided(model),
                                atlas.animation());
                    } else if (itemDisplays && displayedFlat(candidate, displayedItems)) {
                        flatDisplay(displayModels, identifier, model, displays, candidate, notices);
                    }
                    if (model.isThreeDimensional()) threeDimensional++;
                } else {
                    icon = TextureSet.png(TextureSet.layeredIcon(resources, layers, vanillaAssets));
                    packFiles.put(texturePath + ".png", icon);
                    if (itemDisplays && displayedFlat(candidate, displayedItems)) {
                        flatDisplay(displayModels, identifier, model, displays, candidate, notices);
                    }
                    if (nativeWeapon != null) {
                        List<String> framePaths = new ArrayList<>();
                        for (int frame = 0; frame < nativeWeapon.frames().size(); frame++) {
                            String framePath = texturePath + "_native_frame_" + frame;
                            packFiles.put(framePath + ".png", nativeWeapon.frames().get(frame));
                            framePaths.add(framePath);
                        }
                        packFiles.put("attachables/" + safe + ".json",
                                jsonBytes(nativeWeaponAttachable(identifier, nativeWeapon.type(), framePaths)));
                    }
                }

                if (separateIcon) {
                    if (authoredIcon.isThreeDimensional()) {
                        TextureSet guiAtlas = TextureSet.atlas(resources, List.copyOf(usedTextures(authoredIcon)), vanillaAssets);
                        icon = TextureSet.png(GuiIconRenderer.render(authoredIcon, guiAtlas, geometryElements(authoredIcon)));
                    } else if (!flatLayers(authoredIcon).isEmpty()) {
                        icon = TextureSet.png(TextureSet.layeredIcon(resources, flatLayers(authoredIcon), vanillaAssets));
                    }
                    packFiles.put(model.isThreeDimensional() || customFlat || dynamicWeapon != null
                            ? texturePath + "_icon.png" : texturePath + ".png", icon);
                }
                JsonObject iconEntry = new JsonObject();
                iconEntry.addProperty("textures", model.isThreeDimensional() || customFlat || dynamicWeapon != null
                        ? "textures/twilight/" + safe + "_icon" : texturePath);
                textureData.add(iconKey, iconEntry);
                CustomItemDescriptor.Equipment equipment = worn.get(selectorKey(candidate));
                if (equipment == null && "legacy-pack".equals(candidate.source())
                        && !liveSelectors.contains(selectorKey(candidate))) {
                    // Only the pack describes this item: it is worn as its base item is (null for a non-armour item).
                    equipment = baseEquipment.get(candidate.baseItem());
                }
                ProviderWearables.Match providerLook = providerWearables == null
                        ? null : providerWearables.match(candidate, authoredIcon, equipment);
                if (providerLook != null) equipment = providerLook.equipment();
                boolean offhandVisible = offhand && packFiles.containsKey("attachables/" + safe + ".json")
                        && !firstOffhand.hidden() && !hiddenOffhand(
                            firstOffhand.model() == null ? model : firstOffhand.model(), "firstperson_lefthand");
                String componentKey = candidate.baseItem() + "|" + candidate.mappingModel();
                Map<String, DatapackLootEvaluator.Decision> decisions = candidate.customModelData().isPresent()
                        ? Map.of() : datapack.components().getOrDefault(componentKey, Map.of());
                CustomItemDescriptor.Use use = uses.get(selectorKey(candidate));
                if (!decisions.isEmpty() && foreignSelectors.contains(componentKey)) {
                    componentNotice(notices, "datapack discovery: ambiguous " + componentKey + " live item");
                    decisions = Map.of();
                }
                addMapping(mappedItems, candidate, identifier, iconKey, model.handheld(), equipment, offhandVisible,
                        decisions, notices, vanillaAssets, use);
                claimedModels.add(candidate.mappingModel());
                if (offhandVisible) visibleOffhand.add(identifier);
                if (providerLook != null && providerLook.sprite() != null) {
                    wearProvider(resources, vanillaAssets, safe, identifier, equipment, providerLook.sprite(), packFiles, notices);
                } else if (equipment != null && equipment.assetId().isPresent()) {
                    wear(resources, vanillaAssets, candidate, identifier, safe, equipment, packFiles, notices, gliderWings, wingAnimations);
                }
                if (inventoryModel.isThreeDimensional() && candidate.visualModels().size() == 1) {
                    itemModels.putIfAbsent(JavaModelResolver.qualified(candidate.visualModels().getFirst(), "minecraft"), identifier);
                    // Providers often give the item another model file than the block, with the same shape and art.
                    itemModels.putIfAbsent(CustomBlockCompiler.signature(resources, inventoryModel), identifier);
                }
                if (enabled(ExperimentalFeature.TRIDENT_PROJECTILES) && candidate.baseItem().equals("minecraft:trident") && customSelector && candidate.predicates().isEmpty()) {
                    try {
                        ResolvedJavaModel flight = dynamicWeapon != null ? dynamicWeapon.states().getFirst() : model;
                        if (flight.isThreeDimensional()) {
                            TextureSet flightAtlas = TextureSet.atlas(resources, List.copyOf(usedTextures(flight)), vanillaAssets);
                            GeometryBounds flightBounds=geometryBounds(flight);
                            projectiles.add(candidate, safe, geometry(safe + "_flight", flight, flightAtlas, flightBounds),
                                    flightAtlas.png(),flightBounds.maxY());
                        }
                    } catch (IOException | RuntimeException unavailable) {
                        notices.add("trident projectile " + candidate.mappingModel() + ": " + unavailable.getMessage());
                    }
                }
                converted++;
                if (!TextureSet.MISSING_FILES.get().isEmpty()) {
                    notices.add(candidate.baseItem() + " -> " + candidate.visualModels() + ": textures that exist in no pack "
                            + "show Java's missing texture, as on Java: " + TextureSet.MISSING_FILES.get());
                }
            } catch (JavaModelResolver.MissingModelException missing) {
                // Broken content Java tolerates: it draws its missing model; Bedrock keeps the base item.
                notices.add(candidate.baseItem() + " -> " + candidate.visualModels() + ": " + missing.getMessage()
                        + "; Java draws its missing model, Bedrock keeps the base item");
            } catch (Exception failure) {
                problems.add(candidate.baseItem() + " -> " + candidate.visualModels() + ": " + failure.getMessage());
            }
        }
        TextureSet.MISSING_FILES.remove();
        flushAnimationNotes(notices);
        if (elytraPerPlayer) perPlayerElytra(gliderWings, packFiles, notices, wingAnimations);
        else if (elytraOverride) overrideVanillaElytra(gliderWings, packFiles, notices, wingAnimations);

        int observedDisplayModels = itemDisplays && enabled(ExperimentalFeature.PLACED_FURNITURE) && displayedItems != null
                ? displayModels.addObservedModels(displayedItems, claimedModels, displays, notices) : 0;
        if (itemDisplays) for (String key : new java.util.TreeSet<>(displayedOwn)) {
            try {
                if (key.startsWith("item=")) displayModels.addItem(key.substring(5), displays, notices);
                else if (key.startsWith("block=")) displayModels.addBlock(key, displays, notices);
                else if (key.startsWith("head=") && skins != null) {
                    String skin = key.substring(5);
                    var png = cachedDatapackDisplays.contains(skin) ? skins.skin(skin, false) : skins.skin(skin);
                    if (png.isPresent()) displayModels.addHead(skin, png.get(), displays);
                    else notices.add("display " + key + ": its skin could not be read from Mojang's texture server; "
                            + "the head shows nothing on Bedrock until a later build");
                }
            } catch (JavaModelResolver.MissingModelException missing) {
                notices.add("display " + key + ": " + missing.getMessage() + "; Java draws its missing model, Bedrock shows nothing");
            } catch (IOException | RuntimeException failure) {
                notices.add("display " + key + ": " + failure.getMessage() + "; it shows nothing on Bedrock");
            }
        }
        displays.finish(packFiles);
        notices.addAll(displays.notes());
        flushAnimationNotes(notices);
        packFiles.put(SHULKER_CONTROLLER, jsonBytes(invisibleShulkers()));
        TextureSet.SKINS.remove();
        if (!headSkins.isEmpty() || !headNames.isEmpty()) {
            JsonObject heads = new JsonObject();
            heads.addProperty("format", 1);
            JsonArray skinList = new JsonArray(), nameList = new JsonArray();
            int count = 0;
            for (String skin : headSkins) if (com.siberanka.twilight.geyser.HeadTextures.valid(skin) && count++ < com.siberanka.twilight.geyser.CustomSkulls.MAX) skinList.add(skin);
            for (String name : headNames) if (com.siberanka.twilight.geyser.HeadTextures.name(name) && count++ < com.siberanka.twilight.geyser.CustomSkulls.MAX) nameList.add(name);
            heads.add("skins", skinList);
            heads.add("names", nameList);
            packFiles.put(com.siberanka.twilight.geyser.CustomSkulls.PATH, jsonBytes(heads));
        }
        if (!playerSkins.isEmpty()) {
            JsonObject players = new JsonObject();
            players.addProperty("format", 1);
            JsonArray list = new JsonArray();
            for (String skin : playerSkins) {
                if (list.size() >= com.siberanka.twilight.geyser.CustomSkulls.MAX) break;
                if (com.siberanka.twilight.geyser.HeadTextures.valid(skin)) list.add(skin);
            }
            players.add("skins", list);
            packFiles.put(com.siberanka.twilight.geyser.CustomSkulls.PLAYERS_PATH, jsonBytes(players));
        }
        CustomBlockCompiler.Result blocks = new CustomBlockCompiler.Result(0, 0, null);
        int yieldedBlockStates = 0;
        if (customBlocks) {
            try {
                CustomBlockCompiler blockCompiler = new CustomBlockCompiler(resources, resolver, vanillaAssets, config.vanillaOverride(), packFiles, notices)
                        .withLights(blockLights).withMultipart(enabled(ExperimentalFeature.MULTIPART_BLOCKS))
                        .withYieldedStates(craftEngineYield.blocks() ? craftEngineYield.blockStates() : Set.of());
                blocks = blockCompiler.compile(itemModels);
                yieldedBlockStates = blockCompiler.yieldedCount();
            } catch (IOException | RuntimeException failure) {
                problems.add("custom blocks: " + failure.getMessage());
            }
        }
        var bedrockReference = new BedrockReference(dataDirectory.resolve("cache/bedrock-reference"), config.downloadVanillaAssets());
        projectiles.write(bedrockReference, packFiles, notices);
        boolean weaponPoses = enabled(ExperimentalFeature.PLAYER_WEAPON_ANIMATIONS);
        if (writesPlayerPatch(weaponPoses, offhand, !visibleOffhand.isEmpty())) {
            PlayerWeaponAnimations.write(bedrockReference, mappedItems, visibleOffhand, weaponPoses, packFiles, notices);
        }
        var mobTextures = entityTextures ? new MobTextureCompiler(resources,bedrockReference,vanillaAssets,packFiles,notices).compile()
                : new MobTextureCompiler.Result(0,List.of(),List.of());
        var mobVariants = entityTextures && entityTextureVariants
                ? new MobVariantCompiler(resources,bedrockReference,packFiles,notices).compile()
                : new MobVariantCompiler.Result(0,0,0,0);
        int nativeParticles = enabled(ExperimentalFeature.NATIVE_PARTICLES)
                ? NativeParticleCompiler.compile(resources, bedrockReference, packFiles, notices) : 0;
        BitmapFontCompiler.Result fonts;
        // Text layout metrics serve every text surface; only chest titles also need the container layout.
        boolean textLayout = config.javaTextLayout();
        SoundCompiler.Result sounds;
        ProfileLookup chatHeadLookup = null;
        ChatHeadSkins chatHeads = null;
        if (chatHeadsConfigured && chatSprites.stream().anyMatch(key -> key.startsWith("twilight:heads|"))) {
            chatHeadLookup = new ProfileLookup(chatHeadProfileCache, chatHeadDownload);
            chatHeads = new ChatHeadSkins(new SkinCache(chatHeadSkinCache, chatHeadDownload), chatHeadsKnown, chatHeadNames,
                    chatHeadLookup, vanillaAssets);
        }
        if (craftEngineYield.surfaces()) {
            fonts = new BitmapFontCompiler.Result(0, 0, 0, 0, 0, 0, null, List.of(), List.of());
            sounds = new SoundCompiler(resources, config.vanillaOverride(), vanillaAssets).compile(packFiles);
        } else if (vanillaAssets == null) {
            fonts = new BitmapFontCompiler(resources, null, config.vanillaOverride(), textLayout, config.javaGlyphTint())
                    .withSprites(chatSprites).withHeadSkins(chatHeads).maxCell(maxGlyphCell).compile(packFiles);
            sounds = new SoundCompiler(resources, config.vanillaOverride(), null).compile(packFiles);
        } else {
            fonts = new BitmapFontCompiler(resources, vanillaAssets, config.vanillaOverride(), textLayout, config.javaGlyphTint())
                    .withSprites(chatSprites).withHeadSkins(chatHeads).maxCell(maxGlyphCell).compile(packFiles);
            sounds = new SoundCompiler(resources, config.vanillaOverride(), vanillaAssets).compile(packFiles);
        }
        if (chatHeadLookup != null) chatHeadLookup.save();
        problems.addAll(fonts.problems());
        problems.addAll(sounds.problems());
        notices.addAll(fonts.notices());
        notices.addAll(sounds.notices());
        List<String> modelRepairs = resolver.repairNotes();
        for (String repair : modelRepairs) notices.add("model-repaired | " + repair);
        LanguageCompiler.Result languages = LanguageCompiler.compile(resources, packFiles);
        languages.problems().forEach(problem -> notices.add("language file is malformed and ignored, as on Java: " + problem));
        if (vanillaAssets != null) {
            // Server-side lookup table for the biome bridge; Bedrock ignores the file.
            try {
                com.siberanka.twilight.world.BiomeMatcher matcher = VanillaBiomes.read(vanillaAssets);
                packFiles.put(com.siberanka.twilight.world.BiomeMatcher.PATH, jsonBytes(matcher.toJson()));
                if (config.bedrockBiomeMatching()) {
                    var slots = com.siberanka.twilight.world.BiomeSlots.assign(
                            CustomBiomes.read(resources, serverBiomes, matcher, enabled(ExperimentalFeature.VANILLA_BIOME_OVERRIDES)), matcher.vanilla().values(), currentBiomes);
                    // Written even without slots: a Geyser on a proxy applies biome matching only to packs that carry it.
                    packFiles.putAll(slots.packFiles());
                    if (enabled(ExperimentalFeature.BIOME_AMBIENCE))
                        BiomeAmbience.compile(CustomBiomes.definitions(resources, serverBiomes,
                                enabled(ExperimentalFeature.VANILLA_BIOME_OVERRIDES)), slots, packFiles, notices);
                }
            } catch (IOException | RuntimeException failure) {
                notices.add("vanilla biome appearances are unavailable; custom biomes keep Geyser's fallback: "
                        + failure.getMessage());
            }
        }
        // Lines that move back over themselves (text on a background) need one label per layer in the UI.
        java.util.Set<String> layerSurfaces = new java.util.TreeSet<>();
        if (fonts.layout() != null && config.javaTextLayers()) {
            if (config.javaContainerLayout()) layerSurfaces.add(TextLayoutTable.CHEST_LAYERS);
            if (config.javaTextSurfaces()) {
                layerSurfaces.add(TextLayoutTable.ACTIONBAR_LAYERS);
                layerSurfaces.add(TextLayoutTable.BOSS_LAYERS);
                layerSurfaces.add(TextLayoutTable.TITLE_LAYERS);
                layerSurfaces.add(TextLayoutTable.SUBTITLE_LAYERS);
            }
        }
        // Boss bars: colours Java draws transparent are hidden, colours with redrawn sprites keep them.
        java.util.Set<String> styledBars = java.util.Set.of();
        java.util.Set<String> barSprites = java.util.Set.of();
        if (fonts.layout() != null && layerSurfaces.contains(TextLayoutTable.BOSS_LAYERS)) {
            // Bedrock tints one white texture with its own palette; Java's sprites (the pack's, else vanilla)
            // give every visible colour Java's exact look.
            styledBars = vanillaAssets == null ? BossBars.styled(resources) : BossBars.visible(resources);
            java.util.Set<String> hiddenBars = BossBars.hidden(resources);
            barSprites = BossBars.writeSprites(resources, vanillaAssets, styledBars, hiddenBars, packFiles);
            styledBars = BossBars.drawn(styledBars, hiddenBars, barSprites);
        }
        if (fonts.layout() != null) {
            TextLayoutTable table = fonts.layout();
            // Bedrock's own chest UI keeps its title label at the left edge: no origin to reach.
            if (!config.javaContainerLayout()) table = table.withContainerOrigin(0);
            else table = table.withPocketJavaLayout(pocketJavaLayout).withPlainTitles(true);
            if (layerSurfaces.contains(TextLayoutTable.BOSS_LAYERS)) {
                table = table.withHiddenBossBars(BossBars.hidden(resources)).withStyledBossBars(styledBars);
            }
            packFiles.put(TextLayoutTable.PATH, table.withLayers(layerSurfaces)
                    .withScoreboardNumbersJava("java".equals(scoreboardNumbers)).toJson().toString()
                    .getBytes(StandardCharsets.UTF_8));
        }
        if (config.javaContainerLayout()) {
            packFiles.put(JavaContainerUi.PATH, jsonBytes(JavaContainerUi.chestScreen(fonts.layout() != null,
                    layerSurfaces.contains(TextLayoutTable.CHEST_LAYERS), pocketJavaLayout)));
            packFiles.put(JavaContainerUi.COMMON_PATH, jsonBytes(JavaContainerUi.commonScreen()));
            if (pocketJavaLayout) {
                packFiles.put(JavaContainerUi.REDSTONE_PATH, jsonBytes(JavaContainerUi.redstoneScreen()));
            }
        }
        if (layerSurfaces.contains(TextLayoutTable.BOSS_LAYERS) || (config.javaTextLayers() && config.javaTextSurfaces())) {
            packFiles.put(JavaHudUi.PATH, jsonBytes(fonts.layout() == null
                    ? JavaHudUi.withBedrockNames(JavaHudUi.hudScreen(styledBars, barSprites))
                    : JavaHudUi.hudScreen(styledBars, barSprites, fonts.layout().hudScreen())));
            packFiles.put(JavaHudUi.CLEAR_TEXTURE + ".png", TextureSet.png(
                    new java.awt.image.BufferedImage(1, 1, java.awt.image.BufferedImage.TYPE_INT_ARGB)));
        }

        String scoreboardMode = scoreboardNumbers;
        if ("java".equals(scoreboardMode) && !(textLayout && config.javaTextSurfaces())) {
            notices.add("ui.scoreboard-numbers: java needs ui.java-text-layout and ui.java-text-surfaces");
            scoreboardMode = "shown";
        } else if ("java".equals(scoreboardMode) && fonts.layout() == null) {
            // Without custom fonts there is no table to carry the setting.
            packFiles.put(TextLayoutTable.NUMBERS_PATH, "{\"scoreboard_numbers\":\"java\"}".getBytes(StandardCharsets.UTF_8));
        }
        JsonObject scoreboardUi = ScoreboardUi.build(scoreboardMode, "java".equals(sidebarWidth));
        if (scoreboardUi != null) packFiles.put("ui/scoreboards.json", jsonBytes(scoreboardUi));

        String background = config.nametagBackground();
        if ("hidden".equals(background) || "auto".equals(background) && nameplatePlugin) {
            packFiles.put(NametagMaterial.PATH, NametagMaterial.hiddenBackground());
        }

        if (converted == 0 && !candidates.isEmpty() && !problems.isEmpty()) throw new IOException("No custom item could be converted; first problem: " + problems.get(0));
        if (config.strict() && !problems.isEmpty()) {
            throw new ConversionException("Strict conversion rejected " + problems.size() +
                    " content problem(s); first problem: " + problems.get(0), problems);
        }
        JsonObject itemAtlas = new JsonObject();
        itemAtlas.addProperty("resource_pack_name", "twilight");
        itemAtlas.addProperty("texture_name", "atlas.items");
        itemAtlas.add("texture_data", textureData);
        packFiles.put("textures/item_texture.json", jsonBytes(itemAtlas));
        JsonObject mappings = new JsonObject();
        mappings.addProperty("format_version", 2);
        mappings.add("items", mappedItems);
        // twilight-proxy reads the mappings from the pack it receives and registers them with the proxy's Geyser.
        packFiles.put(PACK_MAPPINGS, jsonBytes(mappings));
        com.siberanka.twilight.compiler.entity.EntityModels.Summary entityModels = null;
        if (!config.modelsRender().equals("display")) {
            entityModels = addEntityModels(resources, packFiles, notices);
        }
        SkullItemLanguage.add(packFiles);
        PackTextureOptimizer.Stats textureStats = enabled(ExperimentalFeature.PACK_TEXTURE_DEDUPLICATION)
                ? PackTextureOptimizer.optimize(packFiles) : null;
        minifyJson(packFiles);
        packFiles.put("manifest.json", jsonBytes(manifest(packFiles)));
        packFiles.put("README.txt", ("Generated by Twilight. Converted " + converted + " of " + candidates.size() +
                " custom item definitions.\n").getBytes(StandardCharsets.UTF_8));

        Path staging = dataDirectory.resolve("build/.staging");
        Path current = dataDirectory.resolve("build/current");
        com.siberanka.twilight.deploy.BuildPublication.recover(current);
        deleteTree(staging);
        Files.createDirectories(staging.resolve("custom_mappings"));
        Path pack = staging.resolve("pack.zip");
        writeZip(pack, packFiles);
        Files.write(staging.resolve("custom_mappings/geyser_item_mappings.json"), jsonBytes(mappings));
        JsonObject report = new JsonObject();
        JsonObject longPaths = longPackPaths(packFiles.keySet());
        report.add("long_pack_paths", longPaths);
        int longPathCount = longPaths.get("count").getAsInt();
        if (longPathCount > 0) {
            notices.add(longPathCount + " pack file paths have 80 or more characters; Geyser warns about them and some Bedrock platforms may not load them (see long_pack_paths in build-report.json)");
        }
        if (textureStats != null) report.add("pack_texture_optimization", textureStats.json());
        report.addProperty("animated_equipment_attachables", packFiles.keySet().stream()
                .filter(p -> p.startsWith("render_controllers/") && p.endsWith("_equipment.json")).count());
        report.addProperty("custom_wearable_rigs", packFiles.keySet().stream()
                .filter(p -> p.startsWith("models/entity/wearable_")).count());
        report.addProperty("native_particle_overrides",nativeParticles);
        report.addProperty("entity_variant_mobs", mobVariants.mobs());
        report.addProperty("entity_variant_rules", mobVariants.rules());
        report.addProperty("entity_variant_skins", mobVariants.skins());
        report.addProperty("unsupported_entity_variant_rules", mobVariants.unsupported());
        report.addProperty("entity_texture_overrides", mobTextures.overrides());
        report.add("entity_texture_files", GSON.toJsonTree(mobTextures.written()));
        report.add("unsupported_entity_textures", GSON.toJsonTree(mobTextures.unsupported()));
        report.addProperty("datapack_items", datapack.items().size());
        report.addProperty("datapack_display_models", datapack.displayModels().size());
        report.addProperty("datapack_heads", datapack.heads().size());
        report.addProperty("datapack_entity_heads", datapack.entityHeads().size());
        report.addProperty("datapack_head_limit", datapackHeadLimit);
        report.addProperty("datapack_macro_block_mappings", datapack.macroBlockMappings());
        report.addProperty("datapack_macro_display_mappings", datapack.macroDisplayMappings());
        Set<String> selectors = new java.util.HashSet<>();
        for (ItemCandidate item : candidates) selectors.add(item.mappingModel());
        List<String> unmapped = new ArrayList<>();
        for (String path : resources.pathsStartingWith("assets/")) {
            String[] parts = path.split("/", 4);
            if (parts.length != 4 || parts[1].equals("minecraft") || !parts[2].equals("items")
                    || !parts[3].endsWith(".json") || parts[3].contains("._")) continue;
            String model = parts[1] + ":" + parts[3].substring(0, parts[3].length() - 5);
            if (!selectors.contains(model)) unmapped.add(model);
        }
        report.addProperty("unmapped_custom_item_definitions", unmapped.size());
        report.add("unmapped_custom_item_models", GSON.toJsonTree(unmapped));
        List<String> referencedUnmapped=unmapped.stream().filter(datapack.referencedModels()::contains).toList();
        report.addProperty("unmapped_referenced_custom_models",referencedUnmapped.size());
        report.add("unmapped_referenced_custom_model_ids",GSON.toJsonTree(referencedUnmapped));
        report.addProperty("candidates", candidates.size());
        report.addProperty("converted", converted);
        report.addProperty("offhand_cosmetic_models", offhandCosmetics);
        report.addProperty("placed_furniture_models", furnitureModels);
        if (enabled(ExperimentalFeature.PLACED_FURNITURE)) report.addProperty("observed_display_models", observedDisplayModels);
        report.addProperty("provider_worn_armour_textures", packFiles.keySet().stream().filter(p -> p.startsWith("textures/twilight/equipment/provider_")).count());
        report.addProperty("three_dimensional", threeDimensional);
        report.addProperty("custom_blocks", blocks.blocks());
        report.addProperty("craftengine_yielded_items", collector.yieldedItems());
        report.addProperty("craftengine_yielded_block_states", yieldedBlockStates);
        report.addProperty("block_items", blocks.items());
        report.addProperty("display_variants", displays.size());
        report.addProperty("player_heads", headSkins.size() + headNames.size());
        report.addProperty("display_only_models", displayOnly);
        report.addProperty("glyphs", fonts.glyphs());
        report.addProperty("font_pages", fonts.pages());
        report.addProperty("vanilla_fallback_textures", fonts.vanillaFallbackTextures());
        report.addProperty("named_fonts", fonts.namedFonts());
        report.addProperty("named_font_glyphs", fonts.namedGlyphs());
        report.addProperty("aliased_glyphs", fonts.aliasedGlyphs());
        report.addProperty("text_layout_entries", fonts.layout() == null ? 0 : fonts.layout().entryCount());
        report.addProperty("sound_definitions", sounds.definitions());
        report.addProperty("sound_files", sounds.files());
        report.addProperty("vanilla_fallback_sounds", sounds.vanillaFallbackFiles());
        report.addProperty("minecraft_version", minecraftVersion == null ? "unavailable" : minecraftVersion);
        report.addProperty("vanilla_asset_download", config.downloadVanillaAssets());
        report.addProperty("skipped", candidates.size() - converted);
        report.add("problems", GSON.toJsonTree(problems));
        report.add("notices", GSON.toJsonTree(notices));
        report.addProperty("language_locales", languages.locales());
        report.addProperty("language_strings", languages.strings());
        report.addProperty("vanilla_override", config.vanillaOverride());
        report.addProperty("animated_textures", config.animatedTextures());
        report.addProperty("max_animated_texture_frame", maxAnimatedFrame);
        report.addProperty("emissive_item_controllers",packFiles.keySet().stream()
                .filter(p->p.startsWith("render_controllers/")&&p.endsWith("_em.json")).count());
        report.addProperty("models_render", config.modelsRender());
        if (entityModels != null) {
            JsonObject models = new JsonObject();
            models.addProperty("models", entityModels.models());
            models.addProperty("entity", entityModels.entity());
            models.addProperty("display", entityModels.display());
            models.addProperty("bones", entityModels.bones());
            models.addProperty("animations", entityModels.animations());
            models.addProperty("bytes", entityModels.bytes());
            models.add("fallback_reasons", GSON.toJsonTree(entityModels.reasons()));
            models.add("fallbacks", GSON.toJsonTree(entityModels.fallbacks()));
            report.add("entity_models", models);
        }
        Files.write(staging.resolve("build-report.json"), jsonBytes(report));
        validate(pack, mappings, converted - displayOnly);
        com.siberanka.twilight.deploy.BuildPublication.publish(staging, current);
        return new BuildResult(current, candidates.size(), converted, threeDimensional, fonts.glyphs(), fonts.pages(),
                fonts.vanillaFallbackTextures(),
                fonts.namedFonts(), fonts.namedGlyphs(),
                sounds.definitions(), sounds.files(), sounds.vanillaFallbackFiles(),
                candidates.size() - converted, List.copyOf(problems), sha256(current.resolve("pack.zip")), modelRepairs,
                bedrockReference.incomplete());
    }

    /**
     * ModelEngine and BetterModel models as Bedrock entity resources (experimental, {@code models.render}). A model that
     * cannot be one stays a display model; this never fails a build.
     */
    private com.siberanka.twilight.compiler.entity.EntityModels.Summary addEntityModels(ResourceIndex resources,
            Map<String, byte[]> packFiles, List<String> notices) {
        Map<String, byte[]> sources = new LinkedHashMap<>();
        for (String path : resources.pathsStartingWith("blueprints/")) {
            if (!path.endsWith(".bbmodel")) continue;
            try {
                var asset = resources.find(path);
                if (asset.isPresent()) sources.put(path.substring("blueprints/".length()), asset.get().readBytes());
            } catch (IOException | RuntimeException unreadable) {
                sources.put(path.substring("blueprints/".length()), null);
            }
        }
        var output = com.siberanka.twilight.compiler.entity.EntityModels.build("", sources);
        packFiles.putAll(output.files());
        com.siberanka.twilight.compiler.entity.EntityModelLanguage.add(packFiles, output.manifest());
        var summary = output.summary();
        notices.add("Entity models: " + summary.line());
        int shown = 0;
        for (String notice : summary.notices()) {
            if (++shown > 25) {
                notices.add("... and " + (summary.notices().size() - 25) + " more entity model notices (see twilight/entity-models.json)");
                break;
            }
            notices.add(notice);
        }
        return summary;
    }

    private JsonObject manifest(Map<String, byte[]> contentWithoutManifest) throws IOException {
        Properties identity = new Properties();
        Path identityFile = dataDirectory.resolve("pack-identity.properties");
        if (Files.isRegularFile(identityFile)) try (InputStream input = Files.newInputStream(identityFile)) { identity.load(input); }
        String header = identity.getProperty("header", UUID.randomUUID().toString());
        String module = identity.getProperty("module", UUID.randomUUID().toString());
        identity.setProperty("header", header); identity.setProperty("module", module);
        Files.createDirectories(dataDirectory);
        try (var output = Files.newOutputStream(identityFile)) { identity.store(output, "Stable Twilight Bedrock pack identity"); }
        int contentHash = java.util.Arrays.hashCode(contentWithoutManifest.values().stream()
                .flatMapToInt(bytes -> java.util.stream.IntStream.of(java.util.Arrays.hashCode(bytes))).toArray());
        // Bedrock serializes legacy manifest version vectors through a bounded
        // protocol field. Very large positive Java integers can make the client
        // reject the complete server pack stack before entering the world.
        int build = Math.floorMod(contentHash, MAX_PACK_VERSION_COMPONENT) + 1;

        JsonObject headerJson = new JsonObject();
        headerJson.addProperty("name", "Twilight");
        headerJson.addProperty("description", "Server-generated custom content for Geyser");
        headerJson.addProperty("uuid", header);
        headerJson.add("version", intArray(1, 0, build));
        headerJson.add("min_engine_version", intArray(1, 21, 0));
        JsonObject moduleJson = new JsonObject();
        moduleJson.addProperty("type", "resources");
        moduleJson.addProperty("uuid", module);
        moduleJson.add("version", intArray(1, 0, build));
        JsonObject manifest = new JsonObject();
        manifest.addProperty("format_version", 2);
        manifest.add("header", headerJson);
        JsonArray modules = new JsonArray(); modules.add(moduleJson); manifest.add("modules", modules);
        return manifest;
    }

    static List<String> flatLayers(ResolvedJavaModel model) {
        List<String> layers = new ArrayList<>();
        for (int index = 0; index < 32; index++) {
            String texture = model.textures().get("layer" + index);
            if (texture == null) break;
            layers.add(texture);
        }
        return layers;
    }

    private static Set<String> usedTextures(ResolvedJavaModel model) throws IOException {
        Set<String> textures = new LinkedHashSet<>();
        if (!model.parts().isEmpty()) {
            for (ResolvedJavaModel part : model.parts()) textures.addAll(usedTextures(part));
            return textures;
        }
        for (JsonElement element : geometryElements(model)) {
            JsonObject faces = element.getAsJsonObject().getAsJsonObject("faces");
            if (faces == null) continue;
            for (Map.Entry<String, JsonElement> face : faces.entrySet()) {
                JsonObject faceJson = face.getValue().getAsJsonObject();
                if (!faceJson.has("texture")) continue;
                String reference = faceJson.get("texture").getAsString();
                if (reference.startsWith("#")) {
                    String resolved = model.textures().get(reference.substring(1));
                    // Java draws its missing texture for a face whose variable no model defines.
                    textures.add(resolved == null ? TextureSet.MISSING : resolved);
                } else textures.add(JavaModelResolver.qualified(reference, "minecraft"));
            }
        }
        if (textures.isEmpty()) textures.addAll(flatLayers(model));
        if (textures.isEmpty()) {
            String faces = ModelFaceRepair.unrepaired(model.elements(), 3);
            throw new IOException("3D model has no face textures" + (faces.isEmpty() ? "" : " (" + faces + ")"));
        }
        return textures;
    }

    private static NativeWeapon nativeWeapon(ItemCandidate candidate, ResolvedJavaModel model,
                                             JavaModelResolver resolver, ResourceIndex resources,
                                             VanillaItemReference vanillaItems, VanillaAssetCache vanillaAssets) throws IOException {
        String type;
        int expected;
        if (candidate.baseItem().equals("minecraft:bow")) {
            type = "bow";
            expected = 4;
        } else if (candidate.baseItem().equals("minecraft:crossbow")) {
            type = "crossbow";
            expected = 6;
        } else return null;
        if (model.isThreeDimensional() || flatLayers(model).size() != 1) return null;

        List<String> stateModels = candidate.nativeStateModels().isEmpty()
                ? List.of(candidate.visualModel()) : candidate.nativeStateModels();
        int referenceState = 0;
        boolean chargedCrossbow = false;
        if (type.equals("crossbow") && stateModels.size() == 1) {
            if (hasChargeType(candidate, "arrow")) referenceState = 4;
            else if (hasChargeType(candidate, "rocket")) referenceState = 5;
            else return null;
            chargedCrossbow = true;
        }
        // Bedrock's built-in weapon geometry selects every state at runtime.
        // Reusing it is safe only when Java supplied a matching texture for
        // every state that Bedrock can select.
        if (!chargedCrossbow && stateModels.size() != expected) return null;
        List<byte[]> frames = new ArrayList<>(expected);
        for (String stateModel : stateModels) {
            if (frames.size() == expected) break;
            ResolvedJavaModel state = resolver.resolve(stateModel);
            List<String> stateLayers = flatLayers(state);
            if (state.isThreeDimensional() || stateLayers.size() != 1) return null;
            try {
                if (!vanillaItems.matchesWeaponState(type, referenceState + frames.size(), state)) return null;
            } catch (IOException unavailableReference) {
                return null;
            }
            frames.add(TextureSet.png(TextureSet.layeredIcon(resources, stateLayers, vanillaAssets)));
        }
        if (chargedCrossbow) while (frames.size() < expected) frames.add(frames.getFirst());
        return frames.size() == expected ? new NativeWeapon(type, List.copyOf(frames)) : null;
    }

    private static boolean hasChargeType(ItemCandidate candidate, String expected) {
        for (JsonElement predicateValue : candidate.predicates()) {
            if (!predicateValue.isJsonObject()) continue;
            JsonObject predicate = predicateValue.getAsJsonObject();
            if (predicate.has("property") && predicate.has("value") &&
                    predicate.get("property").getAsString().equals("charge_type") &&
                    predicate.get("value").getAsString().equals(expected)) return true;
        }
        return false;
    }

    private static String weaponType(String baseItem) {
        return switch (baseItem) {
            case "minecraft:bow" -> "bow";
            case "minecraft:crossbow" -> "crossbow";
            case "minecraft:trident" -> "trident";
            default -> null;
        };
    }

    private static ResolvedJavaModel weaponGeometry(ResolvedJavaModel model, DisplayModels displays) {
        if (model.isThreeDimensional() || flatLayers(model).isEmpty()) return model;
        try {
            return displays.extruded(model, Map.of(), true);
        } catch (IOException | RuntimeException unsupported) {
            // The original alpha-tested sheet remains a safe fallback for very complex sprites.
            return model;
        }
    }

    private static DynamicWeapon dynamicWeapon(ItemCandidate candidate, JavaModelResolver resolver,
                                               DisplayModels displays, boolean expanded) throws IOException {
        String type = weaponType(candidate.baseItem());
        if (type == null || candidate.nativeStateModels().size() < (expanded ? 2 : 4)) return null;
        List<ResolvedJavaModel> states = new ArrayList<>(4);
        int stateCount = type.equals("trident") ? 2 : 4;
        for (String stateModel : candidate.nativeStateModels().stream().limit(stateCount).toList()) {
            ResolvedJavaModel state;
            try { state = resolver.resolve(stateModel); }
            catch (JavaModelResolver.MissingModelException missing) {
                if (!expanded) throw missing;
                if (states.isEmpty()) return null;
                state = states.getLast();
            }
            if (!state.isThreeDimensional() && flatLayers(state).isEmpty()) {
                if (!expanded || states.isEmpty()) return null;
                state = states.getLast();
            }
            states.add(expanded ? weaponGeometry(state, displays) : state);
        }
        while (states.size() < stateCount) states.add(states.getLast());
        return new DynamicWeapon(type, List.copyOf(states));
    }

    /**
     * A bone of a ModelEngine or BetterModel model: an item whose {@code item_model} only item displays show (the
     * plugins never hand it to players). With display models it needs no Bedrock item of its own.
     */
    /** A custom item Java draws flat gets its extruded display model only when a display named it (or with {@code all}). */
    static boolean displayedFlat(ItemCandidate candidate, Set<String> shown) {
        if (shown == null) return true;
        for (String key : displayKeys(candidate)) if (shown.contains(key)) return true;
        return false;
    }

    private static void flatDisplay(DisplayModels models, String identifier, ResolvedJavaModel model,
                                    DisplayEntityResources displays, ItemCandidate candidate, List<String> notices) {
        try {
            models.addFlatItem(identifier, model, displays);
        } catch (IOException | RuntimeException failure) {
            notices.add(candidate.baseItem() + " -> " + candidate.visualModels() + ": no display model ("
                    + failure.getMessage() + "); item displays of it show nothing on Bedrock");
        }
    }

    static boolean displayed(ItemCandidate candidate, Set<String> shown) {
        if (shown == null) return true;
        List<String> keys = displayKeys(candidate);
        if (keys.isEmpty()) return true; // No way to tell: shown rather than missing.
        for (String key : keys) if (shown.contains(key)) return true;
        return false;
    }

    /**
     * The keys an item display's stack would have for this item (see {@code DisplayedItems}): its custom model
     * data on the base item, or the item model it names.
     */
    static List<String> displayKeys(ItemCandidate candidate) {
        String base = candidate.baseItem().toLowerCase(java.util.Locale.ROOT);
        if (candidate.customModelData().isPresent()) return List.of(base + "|cmd=" + candidate.customModelData().getAsInt());
        List<String> keys = new ArrayList<>();
        if (!candidate.mappingModel().startsWith("minecraft:")) keys.add("model=" + candidate.mappingModel());
        for (JsonElement value : candidate.predicates()) {
            if (!value.isJsonObject()) continue;
            JsonObject predicate = value.getAsJsonObject();
            String property = predicate.has("property") ? predicate.get("property").getAsString() : "";
            if (!property.endsWith("custom_model_data")) continue;
            if (predicate.has("threshold")) keys.add(base + "|cmd=" + (int) Math.floor(predicate.get("threshold").getAsDouble()));
            if (predicate.has("value")) keys.add(base + "|str=" + predicate.get("value").getAsString());
        }
        return keys;
    }

    static boolean modelBone(ItemCandidate candidate) {
        return (candidate.source().equals("ModelEngine") || candidate.source().equals("BetterModel"))
                && candidate.customModelData().isEmpty() && boneKey(candidate) != null;
    }

    /**
     * Where a model bone's display variant is found: its item model, or, when one item model dispatches on the custom
     * model data (BetterModel 3.3 writes every bone into one {@code range_dispatch}), the item model with the number
     * or text of the bone ({@code <item model>|cmd=<n>}, see {@code DisplayKeys.modelCustomModelData}). Null when
     * the candidate depends on anything else.
     */
    static String boneKey(ItemCandidate candidate) {
        JsonArray predicates = candidate.predicates();
        if (predicates.isEmpty()) return candidate.mappingModel();
        if (predicates.size() != 1 || !predicates.get(0).isJsonObject()) return null;
        JsonObject predicate = predicates.get(0).getAsJsonObject();
        String property = predicate.has("property") ? predicate.get("property").getAsString() : "";
        if (!property.equals("custom_model_data") && !property.equals("minecraft:custom_model_data")) return null;
        if (predicate.has("index") && predicate.get("index").getAsInt() != 0) return null;
        String type = predicate.has("type") ? predicate.get("type").getAsString() : "";
        String key;
        if (type.equals("range_dispatch") && predicate.has("threshold")) {
            key = candidate.mappingModel() + "|cmd=" + (int) Math.floor(predicate.get("threshold").getAsDouble());
        } else if (type.equals("match") && predicate.has("value")) {
            key = candidate.mappingModel() + "|str=" + predicate.get("value").getAsString();
        } else {
            return null;
        }
        return com.siberanka.twilight.integration.display.DisplayKeys.validModelVariant(key) ? key : null;
    }

    private static boolean requiresCustomFlat(ItemCandidate candidate, ResolvedJavaModel model,
                                              VanillaItemReference vanillaItems) {
        List<String> layers = flatLayers(model);
        if (layers.size() != 1) return true;
        if (candidate.baseItem().equals("minecraft:bow") || candidate.baseItem().equals("minecraft:crossbow")) {
            return true;
        }
        if (candidate.baseItem().equals("minecraft:fishing_rod")) {
            boolean cast = com.siberanka.twilight.network.FishingRodButtons.isCast(candidate.predicates());
            try { return !vanillaItems.matchesFishingRod(cast, model); }
            catch (IOException unavailableReference) { return true; }
        }
        return !JavaModelResolver.hasStandardFlatDisplay(model.display());
    }

    /**
     * Java's generated item model is represented as ordered, alpha-tested
     * sheets. A small depth keeps both faces stable in Bedrock while each
     * layer retains its own texture and Java display transform.
     */
    static JsonArray geometryElements(ResolvedJavaModel model) throws IOException {
        if (model.elements() != null && !model.elements().isEmpty()) return model.elements();
        List<String> layers = flatLayers(model);
        if (layers.isEmpty()) throw new IOException("Flat item has no texture layers");
        JsonArray elements = new JsonArray();
        for (int layer = 0; layer < layers.size(); layer++) {
            double front = 7.5 + layer * 0.0125;
            JsonObject element = new JsonObject();
            element.add("from", numberArray(0, 0, front));
            element.add("to", numberArray(16, 16, front + 0.01));
            JsonObject faces = new JsonObject();
            JsonObject north = new JsonObject();
            north.add("uv", numberArray(16, 0, 0, 16));
            north.addProperty("texture", "#layer" + layer);
            faces.add("north", north);
            JsonObject south = new JsonObject();
            south.add("uv", numberArray(0, 0, 16, 16));
            south.addProperty("texture", "#layer" + layer);
            faces.add("south", south);
            element.add("faces", faces);
            elements.add(element);
        }
        return elements;
    }

    private static JsonObject geometry(String safe, ResolvedJavaModel model, TextureSet atlas,
                                       GeometryBounds bounds) throws IOException {
        if (!model.parts().isEmpty()) {
            JsonObject result = null;
            JsonArray bones = new JsonArray();
            for (int i = 0; i < model.parts().size(); i++) {
                JsonObject part = geometry(safe, model.parts().get(i), atlas, bounds);
                if (result == null) result = part;
                JsonObject bone = part.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject()
                        .getAsJsonArray("bones").get(0).getAsJsonObject();
                bone.addProperty("name", "bone_" + i);
                bones.add(bone);
            }
            result.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject().add("bones", bones);
            return result;
        }
        JsonArray cubes = new JsonArray();
        List<JsonObject> elements = new ArrayList<>();
        for (JsonElement elementValue : geometryElements(model)) {
            // Inverted elements show only their inside on Java: their faces become one-sided planes (see oneSided).
            JsonObject source = elementValue.getAsJsonObject();
            if (InvertedElements.inverted(source)) elements.addAll(InvertedElements.faces(source));
            else elements.add(source);
        }
        for (JsonObject element : elements) {
            double[] from = vector(element.getAsJsonArray("from"), 0, 0, 0);
            double[] to = vector(element.getAsJsonArray("to"), 16, 16, 16);
            JsonObject cube = new JsonObject();
            cube.add("origin", numberArray(from[0] - 8, from[1], 8 - to[2]));
            cube.add("size", numberArray(to[0] - from[0], to[1] - from[1], to[2] - from[2]));
            if (element.has("rotation")) {
                JsonObject rotation = element.getAsJsonObject("rotation");
                double[] pivot = vector(rotation.getAsJsonArray("origin"), 8, 8, 8);
                double angle = rotation.has("angle") ? rotation.get("angle").getAsDouble() : 0;
                String axis = rotation.has("axis") ? rotation.get("axis").getAsString() : "y";
                cube.add("pivot", numberArray(pivot[0] - 8, pivot[1], 8 - pivot[2]));
                if (modernElementRotation(rotation)) {
                    // Same reflected model frame and Bedrock angle signs as
                    // the tested legacy axis-angle path. Java applies Z,Y,X;
                    // decompose the conjugated turn for Bedrock's X,Y,Z order.
                    double[] r = modernAngles(rotation);
                    Quaternion converted = Quaternion.axis(-r[0], 1, 0, 0)
                            .mul(Quaternion.axis(r[1], 0, 1, 0)).mul(Quaternion.axis(-r[2], 0, 0, 1));
                    double[] angles = converted.eulerXYZ();
                    cube.add("rotation", numberArray(-angles[0], -angles[1], angles[2]));
                } else cube.add("rotation", switch (axis) {
                    case "x" -> numberArray(angle, 0, 0);
                    case "z" -> numberArray(0, 0, -angle);
                    default -> numberArray(0, -angle, 0);
                });
            }
            JsonObject uv = new JsonObject();
            JsonObject faces = element.getAsJsonObject("faces");
            if (faces != null) for (Map.Entry<String, JsonElement> faceEntry : faces.entrySet()) {
                JsonObject face = faceEntry.getValue().getAsJsonObject();
                if (!face.has("texture")) continue;
                String reference = face.get("texture").getAsString();
                String texture = reference.startsWith("#") ? model.textures().get(reference.substring(1))
                        : JavaModelResolver.qualified(reference, "minecraft");
                if (texture == null) texture = TextureSet.MISSING;
                TextureSet.Region region = atlas.region(texture);
                double[] faceUv = face.has("uv") ? vector4(face.getAsJsonArray("uv"))
                        : defaultFaceUv(faceEntry.getKey(), from, to);
                JsonObject mapped = new JsonObject();
                mapped.add("uv", numberArray(region.x() + faceUv[0] * region.width() / 16.0,
                        region.y() + faceUv[1] * region.height() / 16.0));
                mapped.add("uv_size", numberArray((faceUv[2] - faceUv[0]) * region.width() / 16.0,
                        (faceUv[3] - faceUv[1]) * region.height() / 16.0));
                if (face.has("rotation")) mapped.addProperty("uv_rotation", face.get("rotation").getAsInt());
                uv.add(mapFace(faceEntry.getKey()), mapped);
            }
            cube.add("uv", uv);
            cubes.add(cube);
        }
        JsonObject description = new JsonObject();
        description.addProperty("identifier", "geometry.twilight." + safe);
        description.addProperty("texture_width", atlas.width());
        description.addProperty("texture_height", atlas.height());
        description.addProperty("visible_bounds_width", Math.max(1,
                Math.max(bounds.maxX() - bounds.minX(), bounds.maxZ() - bounds.minZ()) / 16.0 + 1));
        description.addProperty("visible_bounds_height", Math.max(1,
                (bounds.maxY() - bounds.minY()) / 16.0 + 1));
        description.add("visible_bounds_offset", numberArray(
                (bounds.minX() + bounds.maxX()) / 32.0,
                (bounds.minY() + bounds.maxY()) / 32.0,
                (bounds.minZ() + bounds.maxZ()) / 32.0));
        JsonObject bone = new JsonObject(); bone.addProperty("name", "bone");
        bone.addProperty("binding", "q.item_slot_to_bone_name(context.item_slot)"); bone.add("pivot", numberArray(0, 8, 0)); bone.add("cubes", cubes);
        JsonArray bones = new JsonArray(); bones.add(bone);
        JsonObject geometry = new JsonObject(); geometry.add("description", description); geometry.add("bones", bones);
        JsonArray geometries = new JsonArray(); geometries.add(geometry);
        JsonObject root = new JsonObject(); root.addProperty("format_version", "1.21.0"); root.add("minecraft:geometry", geometries);
        return root;
    }

    /**
     * Whether a model needs Java's one-sided faces: inverted elements show their inside only because Java draws
     * one side of each face. Such models use a one-sided material; others keep the two-sided one they always had.
     */
    static boolean oneSided(ResolvedJavaModel model) throws IOException {
        if (!model.parts().isEmpty()) {
            for (ResolvedJavaModel part : model.parts()) if (oneSided(part)) return true;
            return false;
        }
        if (model.elements() == null) return false;
        for (JsonElement element : model.elements()) {
            if (element.isJsonObject() && InvertedElements.inverted(element.getAsJsonObject())) return true;
        }
        return false;
    }

    /** The geometry of a model for its display variant (see {@link DisplayEntityResources}). */
    static JsonObject displayGeometry(String safe, ResolvedJavaModel model, TextureSet atlas) throws IOException {
        return geometry(safe, model, atlas, geometryBounds(model));
    }

    /** Every texture a model's faces draw. */
    static Set<String> modelTextures(ResolvedJavaModel model) throws IOException {
        return usedTextures(model);
    }

    static double[] defaultFaceUv(String face, double[] from, double[] to) {
        return switch (face) {
            case "down" -> new double[]{from[0], 16 - to[2], to[0], 16 - from[2]};
            case "up" -> new double[]{from[0], from[2], to[0], to[2]};
            case "north" -> new double[]{16 - to[0], 16 - to[1], 16 - from[0], 16 - from[1]};
            case "south" -> new double[]{from[0], 16 - to[1], to[0], 16 - from[1]};
            case "west" -> new double[]{from[2], 16 - to[1], to[2], 16 - from[1]};
            case "east" -> new double[]{16 - to[2], 16 - to[1], 16 - from[2], 16 - from[1]};
            default -> throw new IllegalArgumentException("Unknown Java face " + face);
        };
    }

    /** "bow" or "crossbow" for the vanilla items whose drawing Java shows with its own first person pose, else null. */
    static String drawKind(String baseItem) {
        return switch (baseItem) {
            case "minecraft:bow" -> "bow";
            case "minecraft:crossbow" -> "crossbow";
            default -> null;
        };
    }

    /** The condition that starts the first person draw pose of bows and crossbows. */
    static final String USING = "q.is_using_item && q.item_remaining_use_duration(c.item_slot) > 0.0";
    static final String DRAW_CONDITION = "context.is_first_person == 1.0 && context.item_slot == 'main_hand' && " + USING;
    private static String drawUse(String draw, boolean heldWeapons) {
        return USING + (heldWeapons && "crossbow".equals(draw) ? " && !q.item_is_charged" : "");
    }
    private static String drawCondition(String draw, boolean heldWeapons) {
        return "context.is_first_person == 1.0 && context.item_slot == 'main_hand' && " + drawUse(draw, heldWeapons);
    }

    /**
     * @param draw "bow" or "crossbow" adds Java's first person draw pose (see {@link #drawn}): the pose replaces the
     *             held pose while the main hand item is in use; other items are not given it
     */
    static JsonObject attachable(String identifier, String safe, String texturePath, boolean oneSided, String draw) {
        return attachable(identifier, safe, texturePath, oneSided, draw, false);
    }

    static JsonObject attachable(String identifier, String safe, String texturePath, boolean oneSided, String draw, boolean heldWeapons) {
        JsonObject description = new JsonObject(); description.addProperty("identifier", identifier);
        JsonObject materials = new JsonObject(); materials.addProperty("default", oneSided ? ONE_SIDED : "entity_alphatest"); materials.addProperty("enchanted", "entity_alphatest_glint"); description.add("materials", materials);
        JsonObject textures = new JsonObject(); textures.addProperty("default", texturePath); textures.addProperty("enchanted", "textures/misc/enchanted_item_glint"); description.add("textures", textures);
        JsonObject geometries = new JsonObject(); geometries.addProperty("default", "geometry.twilight." + safe); description.add("geometry", geometries);
        JsonObject animationNames = new JsonObject();
        for (String view : List.of("first_person_right", "first_person_left", "third_person_right", "third_person_left", "head"))
            animationNames.addProperty(view, "animation.twilight." + safe + "." + view);
        description.add("animations", animationNames);
        JsonArray animate = new JsonArray();
        animate.add(condition("first_person_right", "context.is_first_person == 1.0 && context.item_slot == 'main_hand'"
                + (draw == null ? "" : " && !(" + drawUse(draw, heldWeapons) + ")")));
        if (draw != null) {
            animationNames.addProperty("first_person_pull", "animation.twilight." + safe + ".first_person_pull");
            animate.add(condition("first_person_pull", drawCondition(draw, heldWeapons)));
        }
        animate.add(condition("first_person_left", "context.is_first_person == 1.0 && context.item_slot == 'off_hand'"));
        animate.add(condition("third_person_right", "context.is_first_person == 0.0 && context.item_slot == 'main_hand'"));
        animate.add(condition("third_person_left", "context.is_first_person == 0.0 && context.item_slot == 'off_hand'"));
        animate.add(condition("head", "context.is_first_person == 0.0 && context.item_slot == 'head'"));
        JsonObject scripts = new JsonObject(); scripts.add("animate", animate); description.add("scripts", scripts);
        JsonArray controllers = new JsonArray(); controllers.add("controller.render.item_default"); description.add("render_controllers", controllers);
        JsonObject attachable = new JsonObject(); attachable.add("description", description);
        JsonObject root = new JsonObject(); root.addProperty("format_version", "1.21.0"); root.add("minecraft:attachable", attachable); return root;
    }

    /** Distinct modern display_context meshes and explicit empty branches, not name-based cosmetics. */
    private record OffhandChoice(ResolvedJavaModel model, boolean hidden) {
        private static final OffhandChoice DEFAULT = new OffhandChoice(null, false);
        boolean explicit() { return model != null || hidden; }
    }

    private static OffhandChoice offhandChoice(JavaItemDefinitionResolver contexts, JavaModelResolver resolver,
            ItemCandidate candidate, List<String> held, String context, boolean custom) throws IOException {
        if (contexts.contextEmpty(candidate.mappingModel(), context)) return new OffhandChoice(null, true);
        List<String> models = contexts.contextModels(candidate.mappingModel(), context);
        if (models.isEmpty() || models.equals(held)) return OffhandChoice.DEFAULT;
        ResolvedJavaModel model = resolver.resolveAll(models, custom);
        // Special native renderers cannot be represented by an ordinary attachable.
        return model.isThreeDimensional() || !flatLayers(model).isEmpty()
                ? new OffhandChoice(model, false) : OffhandChoice.DEFAULT;
    }

    private static boolean hiddenOffhand(ResolvedJavaModel model, String context) {
        String right = context.replace("lefthand", "righthand");
        return model.renderParts().stream().allMatch(part -> {
            double[] scale = vector(transform(part.display(), context, transform(part.display(), right, null))
                    .getAsJsonArray("scale"), 1, 1, 1);
            return scale[0] == 0 && scale[1] == 0 && scale[2] == 0;
        });
    }

    /** Model-space bounds alone can cull a large cosmetic that is offset behind the player. */
    private static void expandOffhandBounds(JsonObject geometry, ResolvedJavaModel model, GeometryBounds bounds) {
        double radius = Math.sqrt(Math.pow(Math.max(Math.abs(bounds.minX()), Math.abs(bounds.maxX())), 2)
                + Math.pow(Math.max(Math.abs(bounds.minY()-8), Math.abs(bounds.maxY()-8)), 2)
                + Math.pow(Math.max(Math.abs(bounds.minZ()), Math.abs(bounds.maxZ())), 2));
        double extent = radius;
        for (ResolvedJavaModel part : model.renderParts()) {
            JsonObject pose = transform(part.display(), "thirdperson_lefthand", transform(part.display(), "thirdperson_righthand", null));
            double[] translation = vector(pose.getAsJsonArray("translation"),0,0,0);
            double[] scale = vector(pose.getAsJsonArray("scale"),1,1,1);
            double maxScale = Math.max(Math.abs(scale[0]), Math.max(Math.abs(scale[1]), Math.abs(scale[2])));
            extent = Math.max(extent, radius * maxScale + Math.sqrt(translation[0]*translation[0]
                    + translation[1]*translation[1] + translation[2]*translation[2]) + 24);
        }
        double size = 2 * extent / 16 + 1;
        if (!Double.isFinite(size)) return;
        JsonObject d = geometry.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject().getAsJsonObject("description");
        d.addProperty("visible_bounds_width", Math.max(size,d.get("visible_bounds_width").getAsDouble()));
        d.addProperty("visible_bounds_height", Math.max(size,d.get("visible_bounds_height").getAsDouble()));
    }

    private static final String OFFHAND_FIRST = "context.is_first_person == 1.0 && context.item_slot == 'off_hand'";
    private static final String OFFHAND_THIRD = "context.is_first_person == 0.0 && context.item_slot == 'off_hand'";

    /** Select authored meshes or hide them per view, keeping the original controller for every other context. */
    private static void applyOffhandContexts(ResourceIndex resources, VanillaAssetCache vanilla, String safe,
            ResolvedJavaModel base, OffhandChoice first, OffhandChoice third, JsonObject attachable,
            Map<String,byte[]> files, List<String> notices) throws IOException {
        JsonObject d = attachable.getAsJsonObject("minecraft:attachable").getAsJsonObject("description");
        JsonArray baseControllers = d.getAsJsonArray("render_controllers");
        JsonArray controllers = new JsonArray();
        List<String> excluded = new ArrayList<>();
        for (int i=0;i<2;i++) {
            boolean firstPerson = i==0;
            OffhandChoice choice = firstPerson ? first : third;
            String condition = firstPerson ? OFFHAND_FIRST : OFFHAND_THIRD;
            String context = firstPerson ? "firstperson_lefthand" : "thirdperson_lefthand";
            String pose = firstPerson ? "first_person_left" : "third_person_left";
            ResolvedJavaModel selected = choice.model()==null ? base : choice.model();
            if (choice.hidden() || hiddenOffhand(selected,context)) {
                excluded.add("("+condition+")");
                continue;
            }
            if (choice.model()==null) continue;
            String alias = firstPerson ? "offhand_first" : "offhand_third";
            // Short path suffixes keep the existing Bedrock path budget intact.
            String variant = safe + (firstPerson ? "_of" : "_ot");
            TextureSet atlas = TextureSet.atlas(resources,List.copyOf(usedTextures(selected)),vanilla);
            GeometryBounds bounds = geometryBounds(selected);
            JsonObject geo = geometry(variant, selected, atlas, bounds);
            if (!firstPerson) expandOffhandBounds(geo, selected, bounds);
            String texturePath = "textures/twilight/"+variant;
            files.put("models/entity/geometry."+variant+".geo.json",jsonBytes(geo));
            files.put(texturePath+".png",atlas.png());
            JsonObject anims=animations(variant,selected,false);
            files.put("animations/"+variant+".animation.json",jsonBytes(anims));
            d.getAsJsonObject("geometry").addProperty(alias,"geometry.twilight."+variant);
            d.getAsJsonObject("textures").addProperty(alias,texturePath);
            d.getAsJsonObject("materials").addProperty(alias,oneSided(selected)?ONE_SIDED:"entity_alphatest");
            d.getAsJsonObject("animations").addProperty(alias,"animation.twilight."+variant+"."+pose);
            JsonArray old=d.getAsJsonObject("scripts").getAsJsonArray("animate"), next=new JsonArray();
            for(JsonElement entry:old) {
                if(entry.isJsonObject() && entry.getAsJsonObject().has(pose)) continue;
                next.add(entry);
            }
            next.add(condition(alias,condition));
            d.getAsJsonObject("scripts").add("animate",next);
            JsonObject controller=new JsonObject();
            controller.addProperty("geometry","Geometry."+alias);
            JsonArray materials=new JsonArray();
            materials.add(property("*",new com.google.gson.JsonPrimitive("variable.is_enchanted ? Material.enchanted : Material."+alias)));
            controller.add("materials",materials);
            JsonArray textures=new JsonArray();
            TextureAnimation.Plan plan=entityPlan(atlas,variant,notices);
            if(plan==null) textures.add("Texture."+alias);
            else {
                List<String> framePaths=writeFrames(files,texturePath,atlas,plan);
                JsonArray sequence=new JsonArray();
                for(int n=0;n<framePaths.size();n++) d.getAsJsonObject("textures").addProperty(alias+"_f"+n,framePaths.get(n));
                for(int n:plan.schedule()) sequence.add("Texture."+alias+"_f"+n);
                JsonObject arrays=new JsonObject();
                arrays.add("textures",property("Array.offhand_frames",sequence));
                controller.add("arrays",arrays);
                textures.add(frameExpression("Array.offhand_frames",plan));
            }
            textures.add("Texture.enchanted");controller.add("textures",textures);
            String name="controller.render.twilight."+variant;
            JsonObject root=new JsonObject();root.addProperty("format_version","1.8.0");
            root.add("render_controllers",property(name,controller));
            files.put("render_controllers/"+variant+".json",jsonBytes(root));
            controllers.add(condition(name,condition));
            excluded.add("("+condition+")");
        }
        if(excluded.isEmpty()) return;
        String fallback="!("+String.join(" || ",excluded)+")";
        for(JsonElement entry:baseControllers) {
            if(entry.isJsonPrimitive()) controllers.add(condition(entry.getAsString(),fallback));
            else for(var e:entry.getAsJsonObject().entrySet())
                controllers.add(condition(e.getKey(),"("+e.getValue().getAsString()+") && "+fallback));
        }
        d.add("render_controllers",controllers);
    }

    /** Moves the animation notes the texture loader collected into the pack's notices. */
    static void flushAnimationNotes(List<String> notices) {
        notices.addAll(TextureSet.ANIMATION_NOTES.get());
        TextureSet.ANIMATION_NOTES.get().clear();
    }

    /**
     * How an atlas with animated sprites plays as an entity texture (Bedrock has no flipbook for entities): one
     * texture per state and a schedule, or null when nothing moves or the animation does not fit the limits.
     */
    static TextureAnimation.Plan entityPlan(TextureSet atlas, String label, List<String> notices) {
        if (atlas.animation() == null) return null;
        TextureAnimation.Plan plan = TextureAnimation.plan(atlas.animation(), false, TextureAnimation.MAX_ENTITY_STATES);
        if (plan == null) {
            notices.add(label + ": its animated texture does not fit the Bedrock limits; it shows its first frame");
            return null;
        }
        for (String note : plan.notes()) notices.add(label + ": " + note);
        return plan;
    }

    /** The state textures of an animated entity texture: {@code <path>_f<n>.png}. */
    static List<String> writeFrames(Map<String, byte[]> files, String texturePath, TextureSet atlas,
                                    TextureAnimation.Plan plan) throws IOException {
        List<String> paths = new ArrayList<>();
        int[] base = atlas.animation().base().getRGB(0, 0, atlas.animation().base().getWidth(),
                atlas.animation().base().getHeight(), null, 0, atlas.animation().base().getWidth());
        for (java.awt.image.BufferedImage state : plan.states()) {
            if (state.getWidth() == atlas.animation().base().getWidth() && state.getHeight() == atlas.animation().base().getHeight()
                    && java.util.Arrays.equals(base, state.getRGB(0, 0, state.getWidth(), state.getHeight(), null, 0, state.getWidth()))) {
                paths.add(texturePath);
                continue;
            }
            byte[] png = TextureSet.pngCompact(state);
            String path = animationTexture(png);
            files.putIfAbsent(path + ".png", png);
            paths.add(path);
        }
        return paths;
    }

    /** Pack path of a state texture, named by its content: equal states of any item share one file. */
    static String animationTexture(byte[] png) {
        try {
            return "textures/twilight/anim/" + java.util.HexFormat.of().formatHex(
                    java.security.MessageDigest.getInstance("SHA-256").digest(png)).substring(0, 16);
        } catch (java.security.NoSuchAlgorithmException impossible) {
            throw new IllegalStateException(impossible);
        }
    }

    /** The molang that picks the state of the current tick: Bedrock steps entities at 20 ticks per second. */
    static String frameExpression(String array, TextureAnimation.Plan plan) {
        return array + "[math.mod(math.floor(q.life_time * 20 / " + plan.unitTicks() + "), " + plan.schedule().length + ")]";
    }

    /**
     * Gives an attachable a render controller that shows the state textures in turn (a texture array indexed by
     * the time), keeping the item's glint texture and material choice.
     */
    static void animateAttachable(JsonObject attachable, String safe, List<String> statePaths, TextureAnimation.Plan plan,
                                  Map<String, byte[]> files) {
        JsonObject description = attachable.getAsJsonObject("minecraft:attachable").getAsJsonObject("description");
        JsonObject textures = description.getAsJsonObject("textures");
        JsonArray array = new JsonArray();
        for (int state = 0; state < plan.states().size(); state++) textures.addProperty("f" + state, statePaths.get(state));
        for (int unit : plan.schedule()) array.add("Texture.f" + unit);
        JsonObject arrays = new JsonObject();
        arrays.add("Array.twilight_frames", array);
        JsonObject controller = new JsonObject();
        controller.add("arrays", property("textures", arrays));
        controller.addProperty("geometry", "geometry.default");
        JsonArray materials = new JsonArray();
        JsonObject material = new JsonObject();
        material.addProperty("*", "variable.is_enchanted ? material.enchanted : material.default");
        materials.add(material);
        controller.add("materials", materials);
        JsonArray used = new JsonArray();
        used.add(frameExpression("Array.twilight_frames", plan));
        used.add("texture.enchanted");
        controller.add("textures", used);
        String name = "controller.render.twilight." + safe + "_animated";
        JsonObject controllers = new JsonObject();
        controllers.add(name, controller);
        JsonObject root = new JsonObject();
        root.addProperty("format_version", "1.10");
        root.add("render_controllers", controllers);
        files.put("render_controllers/" + safe + ".a.json", jsonBytes(root));
        JsonArray references = new JsonArray();
        references.add(name);
        description.add("render_controllers", references);
    }

    private static JsonObject property(String key, JsonElement value) {
        JsonObject object = new JsonObject();
        object.add(key, value);
        return object;
    }

    private static JsonObject nativeWeaponAttachable(String identifier, String type, List<String> framePaths) {
        List<String> textureKeys = type.equals("bow")
                ? List.of("default", "bow_pulling_0", "bow_pulling_1", "bow_pulling_2")
                : List.of("default", "crossbow_pulling_0", "crossbow_pulling_1", "crossbow_pulling_2",
                "crossbow_arrow", "crossbow_rocket");
        List<String> geometries = type.equals("bow")
                ? List.of("geometry.bow_standby", "geometry.bow_pulling_0", "geometry.bow_pulling_1", "geometry.bow_pulling_2")
                : List.of("geometry.crossbow_standby", "geometry.crossbow_pulling_0", "geometry.crossbow_pulling_1",
                "geometry.crossbow_pulling_2", "geometry.crossbow_arrow", "geometry.crossbow_rocket");
        JsonObject description = new JsonObject();
        description.addProperty("identifier", identifier);
        JsonObject materials = new JsonObject();
        materials.addProperty("default", "entity_alphatest");
        materials.addProperty("enchanted", "entity_alphatest_glint");
        description.add("materials", materials);
        JsonObject textures = new JsonObject();
        for (int index = 0; index < textureKeys.size(); index++) textures.addProperty(textureKeys.get(index), framePaths.get(index));
        textures.addProperty("enchanted", "textures/misc/enchanted_item_glint");
        description.add("textures", textures);
        JsonObject geometry = new JsonObject();
        for (int index = 0; index < textureKeys.size(); index++) geometry.addProperty(textureKeys.get(index), geometries.get(index));
        description.add("geometry", geometry);
        JsonObject animations = new JsonObject();
        animations.addProperty("wield", "animation." + type + ".wield");
        animations.addProperty("wield_first_person_pull", "animation." + type + ".wield_first_person_pull");
        description.add("animations", animations);
        JsonObject scripts = new JsonObject();
        JsonArray preAnimation = new JsonArray();
        preAnimation.add("variable.charge_amount = math.clamp((query.main_hand_item_max_duration - " +
                "(query.main_hand_item_use_duration - query.frame_alpha + 1.0)) / 10.0, 0.0, 1.0f);");
        scripts.add("pre_animation", preAnimation);
        JsonArray animate = new JsonArray();
        animate.add("wield");
        animate.add(condition("wield_first_person_pull",
                "query.main_hand_item_use_duration > 0.0f && c.is_first_person"));
        scripts.add("animate", animate);
        description.add("scripts", scripts);
        JsonArray controllers = new JsonArray();
        controllers.add("controller.render." + type);
        description.add("render_controllers", controllers);
        JsonObject attachable = new JsonObject(); attachable.add("description", description);
        JsonObject root = new JsonObject(); root.addProperty("format_version", "1.21.0");
        root.add("minecraft:attachable", attachable);
        return root;
    }

    private static JsonObject dynamicWeaponAttachable(String identifier, String safe, String texturePath,
                                                      String type, int stateCount, boolean expanded) {
        JsonObject description = new JsonObject();
        description.addProperty("identifier", identifier);
        JsonObject materials = new JsonObject();
        materials.addProperty("default", "entity_alphatest");
        materials.addProperty("enchanted", "entity_alphatest_glint");
        description.add("materials", materials);
        JsonObject textures = new JsonObject();
        textures.addProperty("default", texturePath);
        textures.addProperty("enchanted", "textures/misc/enchanted_item_glint");
        description.add("textures", textures);
        JsonObject geometry = new JsonObject();
        geometry.addProperty("default", "geometry.twilight." + safe + "_state_0");
        for (int state = 0; state < stateCount; state++)
            geometry.addProperty("state_" + state, "geometry.twilight." + safe + "_state_" + state);
        description.add("geometry", geometry);
        JsonObject animationNames = new JsonObject();
        List<String> views = List.of("first_person_right", "first_person_left", "third_person_right", "third_person_left", "head");
        for (int state = 0; state < stateCount; state++) for (String view : views)
            animationNames.addProperty("state_" + state + '_' + view,
                    "animation.twilight." + safe + "_state_" + state + '.' + view);
        boolean draw = expanded && (type.equals("bow") || type.equals("crossbow"));
        if (draw) for (int state = 0; state < stateCount; state++)
            animationNames.addProperty("state_" + state + "_first_person_pull",
                    "animation.twilight." + safe + "_state_" + state + ".first_person_pull");
        description.add("animations", animationNames);

        JsonObject scripts = new JsonObject();
        JsonArray preAnimation = new JsonArray();
        preAnimation.add("v.twilight_model_index = " + dynamicStateExpression(type, expanded) + ";");
        if (type.equals("trident")) preAnimation.add("v.twilight_trident_charge = q.can_damage_nearby_mobs ? 1.0 : "
                + "math.clamp(q.item_in_use_duration * 2.0, 0.0, 1.0);");
        scripts.add("pre_animation", preAnimation);
        JsonArray animate = new JsonArray();
        for (int state = 0; state < stateCount; state++) {
            String selected = "v.twilight_model_index == " + state;
            animate.add(condition("state_" + state + "_first_person_right",
                    selected + " && context.is_first_person == 1.0 && context.item_slot == 'main_hand'"
                            + (draw ? " && !(" + drawUse(type, expanded) + ")" : "")));
            if (draw) animate.add(condition("state_" + state + "_first_person_pull", selected + " && " + drawCondition(type, expanded)));
            animate.add(condition("state_" + state + "_first_person_left",
                    selected + " && context.is_first_person == 1.0 && context.item_slot == 'off_hand'"));
            animate.add(condition("state_" + state + "_third_person_right",
                    selected + " && context.is_first_person == 0.0 && context.item_slot == 'main_hand'"));
            animate.add(condition("state_" + state + "_third_person_left",
                    selected + " && context.is_first_person == 0.0 && context.item_slot == 'off_hand'"));
            animate.add(condition("state_" + state + "_head",
                    selected + " && context.is_first_person == 0.0 && context.item_slot == 'head'"));
        }
        scripts.add("animate", animate);
        description.add("scripts", scripts);
        JsonArray controllers = new JsonArray();
        controllers.add("controller.render.twilight." + safe + "_runtime");
        description.add("render_controllers", controllers);
        JsonObject attachable = new JsonObject(); attachable.add("description", description);
        JsonObject root = new JsonObject(); root.addProperty("format_version", "1.21.0");
        root.add("minecraft:attachable", attachable);
        return root;
    }

    /** Preserve the selected geometry state while independently selecting an animated texture atlas. */
    static void animateDynamicWeapon(JsonObject attachable, JsonObject controllerRoot, String safe,
                                     List<String> paths, TextureAnimation.Plan plan) {
        JsonObject description = attachable.getAsJsonObject("minecraft:attachable").getAsJsonObject("description");
        JsonObject textures = description.getAsJsonObject("textures");
        for (int state = 0; state < paths.size(); state++) textures.addProperty("f" + state, paths.get(state));
        JsonArray sequence = new JsonArray();
        for (int frame : plan.schedule()) sequence.add("Texture.f" + frame);
        JsonObject controller = controllerRoot.getAsJsonObject("render_controllers")
                .getAsJsonObject("controller.render.twilight." + safe + "_runtime");
        JsonObject array = new JsonObject(); array.add("Array.twilight_frames", sequence);
        controller.getAsJsonObject("arrays").add("textures", array);
        JsonArray active = new JsonArray(); active.add(frameExpression("Array.twilight_frames", plan)); active.add("Texture.enchanted");
        controller.add("textures", active);
    }

    private static JsonObject dynamicRenderController(String safe, int stateCount) {
        JsonArray geometries = new JsonArray();
        for (int state = 0; state < stateCount; state++) geometries.add("Geometry.state_" + state);
        JsonObject geometryArrays = new JsonObject();
        geometryArrays.add("Array.twilight_geometries", geometries);
        JsonObject arrays = new JsonObject(); arrays.add("geometries", geometryArrays);
        JsonObject controller = new JsonObject();
        controller.add("arrays", arrays);
        controller.addProperty("geometry", "Array.twilight_geometries[v.twilight_model_index]");
        JsonArray materials = new JsonArray();
        JsonObject material = new JsonObject();
        material.addProperty("*", "variable.is_enchanted ? Material.enchanted : Material.default");
        materials.add(material);
        controller.add("materials", materials);
        JsonArray textures = new JsonArray(); textures.add("Texture.default"); textures.add("Texture.enchanted");
        controller.add("textures", textures);
        JsonObject controllers = new JsonObject();
        controllers.add("controller.render.twilight." + safe + "_runtime", controller);
        JsonObject root = new JsonObject(); root.addProperty("format_version", "1.8.0");
        root.add("render_controllers", controllers);
        return root;
    }

    static String dynamicStateExpression(String type, boolean expanded) {
        if (type.equals("trident")) return "(q.can_damage_nearby_mobs || (" + USING
                + ") || (c.item_slot == 'main_hand' && q.main_hand_item_use_duration > 0.0)) ? 1 : 0";
        // Java bow pull is elapsed use ticks / 20; Bedrock counts down from the maximum, so the difference is elapsed ticks (K20).
        // The gate leaves out item_remaining_use_duration: in pre_animation it reads 0 for a drawn bow on current clients,
        // which kept every custom bow on its idle model (measured 2026-12-19).
        // The default-config crossbow keeps its released expression.
        boolean releasedCrossbow = type.equals("crossbow") && !expanded;
        String progress = type.equals("crossbow")
                ? (expanded
                    // Java crossbow/pull is elapsed ticks over the charge time (25 ticks without Quick Charge); Bedrock's
                    // maximum use duration is far longer, so dividing by it never left the first stage (measured 2026-12-19).
                    ? "math.clamp((q.main_hand_item_max_duration - q.main_hand_item_use_duration) / 25.0, 0.0, 1.0)"
                    : "math.clamp(1.0 - q.item_remaining_use_duration(c.item_slot, 1.0), 0.0, 1.0)")
                : "math.clamp((q.main_hand_item_max_duration - q.main_hand_item_use_duration) / 20.0, 0.0, 1.0)";
        String secondThreshold = type.equals("crossbow") ? "0.58" : "0.65";
        String finalThreshold = type.equals("crossbow") ? "1.0" : "0.9";
        String gate = releasedCrossbow ? "(q.is_using_item && q.item_remaining_use_duration(c.item_slot) > 0.0) ? ("
                : "(c.item_slot == 'main_hand' && q.is_using_item" + (type.equals("crossbow") ? " && !q.item_is_charged" : "") + ") ? (";
        return gate + progress +
                " >= " + finalThreshold + " ? 3 : (" + progress + " >= " + secondThreshold + " ? 2 : 1)) : 0";
    }

    /**
     * Trident use raises the authored held pose towards the authored throwing pose.
     * Use shortest-arc Euler interpolation and a small fully charged shake; the
     * item remains driven by the real client use duration, not a server timer.
     */
    static JsonObject tridentUseAnimations(String safe, ResolvedJavaModel idle, ResolvedJavaModel use) {
        return tridentUseAnimations(safe, idle, use, false);
    }

    static JsonObject tridentUseAnimations(String safe, ResolvedJavaModel idle, ResolvedJavaModel use, boolean reflectedOffhand) {
        JsonObject result = animations(safe, use, false, null, reflectedOffhand);
        if (!idle.parts().isEmpty() || !use.parts().isEmpty()) return result;
        JsonObject definitions = result.getAsJsonObject("animations");
        for (String hand : List.of("right", "left")) {
            boolean left = hand.equals("left");
            for (String view : List.of("first", "third")) {
                String context = view + "person_" + hand + "hand";
                JsonObject start = transform(idle.display(), context, transform(idle.display(), view + "person_righthand", null));
                JsonObject end = transform(use.display(), context, transform(use.display(), view + "person_righthand", null));
                if (left) { start = mirror(start); end = mirror(end); }
                MappedTransform from = view.equals("first") ? mapFirst(start, left && reflectedOffhand) : mapThird(start);
                MappedTransform to = view.equals("first") ? mapFirst(end, left && reflectedOffhand) : mapThird(end);
                JsonObject bone = definitions.getAsJsonObject("animation.twilight." + safe + "." + view + "_person_" + hand)
                        .getAsJsonObject("bones").getAsJsonObject("bone");
                // Only blend geometry-compatible authored poses. Use the final scale
                // immediately if the source has different meshes.
                if (java.util.Objects.equals(idle.elements(), use.elements())) {
                    bone.add("position", chargeVector(from.position(), to.position(), false, view.equals("first")));
                    bone.add("rotation", chargeVector(from.rotation(), to.rotation(), true, false));
                    bone.add("scale", chargeVector(from.scale(), to.scale(), false, false));
                }
            }
        }
        return result;
    }

    static JsonArray chargeVector(double[] from, double[] to, boolean angle, boolean shake) {
        JsonArray result = new JsonArray();
        for (int i = 0; i < 3; i++) {
            double delta = to[i] - from[i];
            if (angle) delta = ((delta + 180) % 360 + 360) % 360 - 180;
            String value = "(" + from[i] + " + (" + delta + ") * v.twilight_trident_charge)";
            if (shake && i == 1) value += " + (v.twilight_trident_charge >= 1.0 ? math.sin(q.life_time * 468.0) * 0.08 : 0.0)";
            result.add(value);
        }
        return result;
    }

    private static JsonObject animations(String safe, ResolvedJavaModel model, boolean tallView) {
        return animations(safe, model, tallView, null);
    }

    static JsonObject animations(String safe, ResolvedJavaModel model, boolean tallView, String draw) {
        return animations(safe, model, tallView, draw, false);
    }

    static JsonObject animations(String safe, ResolvedJavaModel model, boolean tallView, String draw, boolean reflectedOffhand) {
        if (model.parts().isEmpty()) {
            JsonObject result = animations(safe, model.display(), reflectedOffhand);
            if (tallView) addViewAnimation(result, tallCorrection(model), reflectedOffhand);
            if (draw != null) {
                result.getAsJsonObject("animations").add("animation.twilight." + safe + ".first_person_pull",
                        animation(mapFirst(drawn(transform(model.display(), "firstperson_righthand", null), draw.equals("crossbow")))));
            }
            return result;
        }
        JsonObject result = null;
        for (int i = 0; i < model.parts().size(); i++) {
            JsonObject part = animations(safe, model.parts().get(i).display(), reflectedOffhand);
            if (draw != null) part.getAsJsonObject("animations").add("animation.twilight." + safe + ".first_person_pull",
                    animation(mapFirst(drawn(transform(model.parts().get(i).display(), "firstperson_righthand", null), draw.equals("crossbow")))));
            for (var entry : part.getAsJsonObject("animations").entrySet()) {
                JsonObject bones = entry.getValue().getAsJsonObject().getAsJsonObject("bones");
                bones.add("bone_" + i, bones.remove("bone"));
                if (result != null) result.getAsJsonObject("animations").getAsJsonObject(entry.getKey())
                        .getAsJsonObject("bones").add("bone_" + i, bones.get("bone_" + i));
            }
            if (result == null) result = part;
        }
        return result;
    }

    /** Re-map the working offhand source grip into the ordinary right-hand
     * frame. Leave offhand/head poses untouched and respect hidden grips. */
    static JsonObject authoredSpearPoses(String safe, ResolvedJavaModel model) {
        JsonObject poses=animations(safe,model,false);
        JsonObject definitions=poses.getAsJsonObject("animations");
        List<ResolvedJavaModel> parts=model.parts().isEmpty()?List.of(model):model.parts();
        for(int i=0;i<parts.size();i++) {
            JsonObject display=parts.get(i).display();
            String bone=model.parts().isEmpty()?"bone":"bone_"+i;
            for(String view:List.of("first","third")) {
                JsonObject grip=transform(display,view+"person_lefthand",transform(display,view+"person_righthand",null));
                double[] scale=vector(grip.getAsJsonArray("scale"),1,1,1);
                if(scale[0]==0 || scale[1]==0 || scale[2]==0)continue;
                JsonObject mapped=animation(view.equals("first")?mapFirst(grip):mapThird(grip))
                        .getAsJsonObject("bones").getAsJsonObject("bone");
                definitions.getAsJsonObject("animation.twilight."+safe+"."+view+"_person_right")
                        .getAsJsonObject("bones").add(bone,mapped);
            }
        }
        // The vanilla held controller always evaluates these complete grip
        // poses. Apply its native public rotation to the child shaft in model
        // space, so a twist never moves the authored hand pivot.
        for(String view:List.of("first","third")) {
            JsonObject pose=definitions.getAsJsonObject("animation.twilight."+safe+"."+view+"_person_right").deepCopy();
            JsonObject bones=pose.getAsJsonObject("bones");
            for(int i=0;i<parts.size();i++) {
                String name=model.parts().isEmpty()?"bone":"bone_"+i;
                JsonObject shaft=new JsonObject();
                String roll=view.equals("first")
                        ?"c.owning_entity->v.fp_melee_spear_use_attachable_rotation_z + c.owning_entity->v.fp_melee_spear_attack_attachable_rotation_z"
                        :"-c.owning_entity->v.tp_melee_spear_use_attachable_rotation_z";
                JsonArray rotation=new JsonArray();rotation.add(0);
                rotation.add("c.owning_entity->v.item_use_normalized > 0.0 || c.owning_entity->v.attack_time > 0.0 ? ("+roll+") : 0.0");rotation.add(0);
                shaft.add("rotation",rotation);bones.add(name+"_shaft",shaft);
            }
            if(view.equals("third")) {
                JsonObject wrapper=new JsonObject();JsonArray motion=new JsonArray();
                motion.add(0);motion.add(0);
                motion.add("c.owning_entity->v.attack_time > 0.0 ? c.owning_entity->v.tp_melee_spear_attack_attachable_position_z : 0.0");
                wrapper.add("position",motion);bones.add("spear",wrapper);
            }
            definitions.add("animation.twilight."+safe+".spear_"+view+"_delta",pose);
        }
        return poses;
    }

    private static JsonObject animations(String safe, JsonObject display, boolean reflectedOffhand) {
        JsonObject definitions = new JsonObject();
        JsonObject firstRight = transform(display, "firstperson_righthand", null);
        JsonObject firstLeft = transform(display, "firstperson_lefthand", firstRight);
        JsonObject thirdRight = transform(display, "thirdperson_righthand", null);
        JsonObject thirdLeft = transform(display, "thirdperson_lefthand", thirdRight);
        definitions.add("animation.twilight." + safe + ".first_person_right", animation(mapFirst(firstRight)));
        definitions.add("animation.twilight." + safe + ".first_person_left", animation(mapFirst(mirror(firstLeft), reflectedOffhand)));
        definitions.add("animation.twilight." + safe + ".third_person_right", animation(mapThird(thirdRight)));
        definitions.add("animation.twilight." + safe + ".third_person_left", animation(mapThird(
                mirror(thirdLeft))));
        definitions.add("animation.twilight." + safe + ".head", animation(mapHead(transform(display, "head", null))));
        JsonObject root = new JsonObject(); root.addProperty("format_version", "1.8.0"); root.add("animations", definitions); return root;
    }

    private static JsonObject animation(MappedTransform mapped) {
        JsonObject bone = new JsonObject(); bone.add("position", numberArray(mapped.position)); bone.add("rotation", numberArray(mapped.rotation)); bone.add("scale", numberArray(mapped.scale));
        JsonObject bones = new JsonObject(); bones.add("bone", bone);
        JsonObject animation = new JsonObject(); animation.addProperty("loop", true); animation.add("bones", bones); return animation;
    }

    /**
     * Where Bedrock's first person hand bone shows a model, in Java's first person view frame (x right, y up, z
     * towards the eye): measured with a model whose faces differ, then levelled against Java 1.21.4 captures.
     */
    private static final Quaternion FIRST_PERSON_VIEW = Quaternion.axis(15, 0, 0, 1).mul(Quaternion.axis(20, 1, 0, 0))
            .mul(Quaternion.axis(-25, 0, 1, 0)).mul(Quaternion.axis(-135, 0, 0, 1)).mul(Quaternion.axis(90, 1, 0, 0));
    /** Java holds first person items lower, further right and nearer than Bedrock's hand (view pixels). */
    private static final double[] FIRST_PERSON_OFFSET = {1.5, -1.5, 3};

    /** Switch for the three-dimensional handheld correction below; false restores the previous output exactly. */
    static final boolean TALL_VIEW_CORRECTION = true;
    /**
     * Models whose first person vertical extent (Java px after the firstperson_righthand scale and rotation) is at
     * most TALL_MIN_HEIGHT get no correction; the effect grows linearly up to TALL_FULL_HEIGHT. Fitted on 2026-11-26
     * (m21-ce, Java 1.21.4 against Bedrock at the same 16:9 view): vanilla-sized tools show about 11 px, an 8 px cube
     * 11.3 px and was already close, every real 3D tool or weapon measured (14.9 to 31.8 px) was clearly too small.
     */
    static final double TALL_MIN_HEIGHT = 11, TALL_FULL_HEIGHT = 13.5;
    /**
     * Extra uniform scale at full effect. Fitted: Java shows the models 1.3 to 1.8 times larger by area than Bedrock;
     * 1.58 about the wrapper pivot brought the silhouette areas of nine real and synthetic models to 0.77 to 1.12
     * of Java's (from 0.29 to 0.64).
     */
    static final double TALL_SCALE_GAIN = 0.58;
    /**
     * Roll in degrees about Java's view axis towards the eye (positive = counter-clockwise for the viewer). The fitted
     * models already lean like Java's without it (axe 13.7 against 13.4 degrees), so it stays 0.
     */
    static final double TALL_ROLL_DEGREES = 0;
    /**
     * Shift in Java view pixels at full effect: {right, up}. Fitted so the silhouette centroid and bounding box
     * line up with Java's: Java holds these models further left and higher than the scaled Bedrock model.
     */
    static final double TALL_SIDE_PIXELS = -2.8, TALL_LIFT_PIXELS = -4;
    /**
     * Height of the wrapper bone's pivot in the hand frame (bone pivot 8 plus the 12.5 hand offset is the model
     * centre, 20.5). A pivot nearer the tool's head keeps the head where Java has it while the model grows.
     */
    static final double TALL_VIEW_PIVOT_HEIGHT = 28;

    /**
     * Scale, roll and shift for a large three-dimensional handheld, or null. Decided by geometry only: the vertical
     * extent of the model box in Java's first person view after the firstperson_righthand scale and rotation.
     */
    static double[] tallCorrection(ResolvedJavaModel model) {
        if (!TALL_VIEW_CORRECTION || !model.parts().isEmpty() || !model.isThreeDimensional()) return null;
        try {
            GeometryBounds bounds = geometryBounds(model);
            if (!bounds.finite()) return null;
            JsonObject pose = transform(model.display(), "firstperson_righthand", null);
            double[] r = vector(pose.getAsJsonArray("rotation"), 0, 0, 0), s = vector(pose.getAsJsonArray("scale"), 1, 1, 1);
            Quaternion q = Quaternion.axis(r[0], 1, 0, 0).mul(Quaternion.axis(r[1], 0, 1, 0)).mul(Quaternion.axis(r[2], 0, 0, 1));
            double low = Double.POSITIVE_INFINITY, high = Double.NEGATIVE_INFINITY;
            for (int mask = 0; mask < 8; mask++) {
                // geometryBounds is in the bone frame (x - 8, y, 8 - z); Java's centred frame is (x - 8, y - 8, z - 8).
                double[] corner = q.rotate(new double[]{((mask & 1) == 0 ? bounds.minX() : bounds.maxX()) * s[0],
                        (((mask & 2) == 0 ? bounds.minY() : bounds.maxY()) - 8) * s[1],
                        -((mask & 4) == 0 ? bounds.minZ() : bounds.maxZ()) * s[2]});
                low = Math.min(low, corner[1]);
                high = Math.max(high, corner[1]);
            }
            double t = Math.max(0, Math.min(1, ((high - low) - TALL_MIN_HEIGHT) / (TALL_FULL_HEIGHT - TALL_MIN_HEIGHT)));
            return t <= 0 ? null : new double[]{1 + TALL_SCALE_GAIN * t, TALL_ROLL_DEGREES * t, TALL_LIFT_PIXELS * t,
                    TALL_SIDE_PIXELS * t};
        } catch (IOException e) {
            return null;
        }
    }

    /** Puts the item's bone under a wrapper bone that takes the binding, so first person can correct it. */
    static void addViewBone(JsonObject geometry) {
        JsonObject description = geometry.getAsJsonArray("minecraft:geometry").get(0).getAsJsonObject();
        JsonArray bones = description.getAsJsonArray("bones");
        JsonObject bone = bones.get(0).getAsJsonObject();
        JsonObject wrapper = new JsonObject();
        wrapper.addProperty("name", "bone_view");
        wrapper.addProperty("binding", bone.remove("binding").getAsString());
        wrapper.add("pivot", numberArray(0, TALL_VIEW_PIVOT_HEIGHT, 0));
        bone.addProperty("parent", "bone_view");
        JsonArray result = new JsonArray();
        // The item's bone stays first: everything that reads the geometry finds it where it always was.
        result.add(bone);
        result.add(wrapper);
        description.add("bones", result);
    }

    /** Euler turn of the wrapper bone that rolls the model by the given degrees about Java's view axis. */
    static double[] viewRotation(double rollDegrees) {
        // The view rotation of a bone turn q is V Mx q Mx V^-1, so rolling it by Z about the view axis needs
        // the extra turn Mx V^-1 Z V Mx in front of q.
        return FIRST_PERSON_VIEW.inverse().mul(Quaternion.axis(rollDegrees, 0, 0, 1)).mul(FIRST_PERSON_VIEW)
                .mirrorX().eulerXYZ();
    }

    /** Hand frame position of the wrapper bone that moves the model right and up in Java's view frame. */
    static double[] viewShift(double right, double up) {
        // The way mapFirst carries translations into the hand frame.
        double[] shift = FIRST_PERSON_VIEW.inverse().rotate(new double[]{right, up, 0});
        return new double[]{shift[0], shift[1], -shift[2]};
    }

    /** First person animations of the wrapper bone: scale, shift and roll, all expressed in Java's view frame. */
    private static void addViewAnimation(JsonObject animations, double[] correction, boolean reflectedOffhand) {
        for (var entry : animations.getAsJsonObject("animations").entrySet()) {
            if (!entry.getKey().endsWith(".first_person_right") && !entry.getKey().endsWith(".first_person_left")) continue;
            JsonObject view = new JsonObject();
            // Tall item correction is calibrated for the right-hand camera.
            // Reflect its local frame for the left hand, keeping the item
            // away from the centre of the screen.
            boolean left = entry.getKey().endsWith(".first_person_left");
            double[] rotation = viewRotation(correction[1]);
            double[] position = viewShift(correction[3], correction[2]);
            if (left && reflectedOffhand) {
                rotation[1] = -rotation[1];
                rotation[2] = -rotation[2];
                position[0] = -position[0];
            }
            view.add("rotation", numberArray(rotation));
            view.add("position", numberArray(position));
            view.add("scale", numberArray(correction[0], correction[0], correction[0]));
            entry.getValue().getAsJsonObject().getAsJsonObject("bones").add("bone_view", view);
        }
    }

    /**
     * The pose of a bow or crossbow Java's first person view shows while it is drawn: Java's hand renderer moves it
     * to the middle of the screen before the model's own {@code firstperson_righthand} transform applies (the
     * constants are ItemInHandRenderer's: a translation, then x, y and z turns, then a turn of 45 degrees back
     * about y). The charge-dependent 4 percent shift and 20 percent stretch along the item's depth are left out.
     *
     * @return the composed transform in {@code firstperson_righthand} form (translation in pixels, degrees)
     */
    static JsonObject drawn(JsonObject held, boolean crossbow) {
        double[] use = crossbow ? new double[]{-0.4785682, -0.094387, 0.05731531} : new double[]{-0.2785682, 0.18344387, 0.15731531};
        Quaternion turn = Quaternion.axis(crossbow ? -11.935 : -13.935, 1, 0, 0).mul(Quaternion.axis(crossbow ? 65.3 : 35.3, 0, 1, 0))
                .mul(Quaternion.axis(-9.785, 0, 0, 1)).mul(Quaternion.axis(-45, 0, 1, 0));
        double[] t = vector(held.getAsJsonArray("translation"), 0, 0, 0), r = vector(held.getAsJsonArray("rotation"), 0, 0, 0);
        double[] moved = turn.rotate(t);
        Quaternion rotation = turn.mul(Quaternion.axis(r[0], 1, 0, 0)).mul(Quaternion.axis(r[1], 0, 1, 0)).mul(Quaternion.axis(r[2], 0, 0, 1));
        JsonObject result = held.deepCopy();
        result.add("translation", numberArray(use[0] * 16 + moved[0], use[1] * 16 + moved[1], use[2] * 16 + moved[2]));
        result.add("rotation", numberArray(rotation.eulerJava()));
        return result;
    }

    private static MappedTransform mapFirst(JsonObject transform) {
        return mapFirst(transform, false);
    }

    private static MappedTransform mapFirst(JsonObject transform, boolean left) {
        double[] t = vector(transform.getAsJsonArray("translation"), 0, 0, 0), r = vector(transform.getAsJsonArray("rotation"), 0, 0, 0), s = vector(transform.getAsJsonArray("scale"), 1, 1, 1);
        // Java applies translation, then rotation in its view frame. The bone frame is that frame turned by
        // FIRST_PERSON_VIEW with x mirrored, so the rotation is conjugated by the mirror (y and z signs flip).
        // The offhand has its own reflected hand frame, not the main-hand
        // frame with an authored X sign change alone.
        Quaternion view = left ? FIRST_PERSON_VIEW.mirrorX() : FIRST_PERSON_VIEW;
        Quaternion q = view.mirrorX().inverse().mul(Quaternion.axis(r[0], 1, 0, 0)).mul(Quaternion.axis(-r[1], 0, 1, 0))
                .mul(Quaternion.axis(-r[2], 0, 0, 1));
        double[] offset = view.inverse().rotate(new double[]{t[0] + (left ? -FIRST_PERSON_OFFSET[0] : FIRST_PERSON_OFFSET[0]), t[1] + FIRST_PERSON_OFFSET[1],
                t[2] + FIRST_PERSON_OFFSET[2]});
        return new MappedTransform(new double[]{offset[0], 12.5 + offset[1], -offset[2]}, q.eulerXYZ(), s);
    }

    private static MappedTransform mapThird(JsonObject transform) {
        double[] t = vector(transform.getAsJsonArray("translation"), 0, 0, 0), r = vector(transform.getAsJsonArray("rotation"), 0, 0, 0), s = vector(transform.getAsJsonArray("scale"), 1, 1, 1);
        // Java display is intrinsic XYZ. Bedrock reverses X/Y rotation signs,
        // while Z keeps its sign. Bridge our Z-reflected geometry to Bedrock's
        // X-reflected model frame before applying the authored display pose.
        Quaternion q = Quaternion.axis(90, 1, 0, 0)
                .mul(Quaternion.axis(-r[0], 1, 0, 0))
                .mul(Quaternion.axis(-r[1], 0, 1, 0))
                .mul(Quaternion.axis(r[2], 0, 0, 1))
                .mul(Quaternion.axis(180, 0, 1, 0));
        return new MappedTransform(new double[]{-t[0], 12.5 + t[2], -t[1]}, q.eulerXYZ(), s);
    }

    private static MappedTransform mapHead(JsonObject transform) {
        double[] t = vector(transform.getAsJsonArray("translation"), 0, 0, 0), r = vector(transform.getAsJsonArray("rotation"), 0, 0, 0), s = vector(transform.getAsJsonArray("scale"), 1, 1, 1);
        // Java's CustomHeadLayer turns a worn item so its north face looks forward (a carved pumpkin's face); the
        // head bone here starts half a turn from that (measured against Java with a model whose faces differ).
        Quaternion q = Quaternion.axis(180, 0, 1, 0)
                .mul(Quaternion.axis(-r[0], 1, 0, 0))
                .mul(Quaternion.axis(-r[1], 0, 1, 0))
                .mul(Quaternion.axis(r[2], 0, 0, 1));
        return new MappedTransform(new double[]{t[0] * .655, 20 + t[1] * .655, -t[2] * .655}, q.eulerXYZ(), scale(s, .655));
    }

    private static JsonObject transform(JsonObject display, String name, JsonObject fallback) {
        JsonObject result = fallback == null ? new JsonObject() : fallback.deepCopy();
        if (display.has(name)) result = display.getAsJsonObject(name).deepCopy();
        if (!result.has("translation")) result.add("translation", numberArray(0, 0, 0));
        if (!result.has("rotation")) result.add("rotation", numberArray(0, 0, 0));
        if (!result.has("scale")) result.add("scale", numberArray(1, 1, 1));
        return result;
    }

    private static JsonObject mirror(JsonObject input) {
        // Java ItemTransform.apply mirrors every left-hand context, including
        // explicitly authored ones; the fallback only selects the source pose.
        JsonObject result = input.deepCopy();
        double[] r = vector(result.getAsJsonArray("rotation"), 0, 0, 0), t = vector(result.getAsJsonArray("translation"), 0, 0, 0);
        result.add("rotation", numberArray(r[0], -r[1], -r[2])); result.add("translation", numberArray(-t[0], t[1], t[2])); return result;
    }

    static boolean modernElementRotation(JsonObject rotation) {
        return rotation != null && !rotation.has("axis") && (rotation.has("x") || rotation.has("y") || rotation.has("z"));
    }
    static double[] modernAngles(JsonObject rotation) {
        return new double[]{rotation.has("x") ? rotation.get("x").getAsDouble() : 0,
                rotation.has("y") ? rotation.get("y").getAsDouble() : 0,
                rotation.has("z") ? rotation.get("z").getAsDouble() : 0};
    }

    private static GeometryBounds geometryBounds(ResolvedJavaModel model) throws IOException {
        GeometryBounds bounds = GeometryBounds.empty();
        for (JsonElement elementValue : geometryElements(model)) {
            JsonObject element = elementValue.getAsJsonObject();
            double[] from = vector(element.getAsJsonArray("from"), 0, 0, 0);
            double[] to = vector(element.getAsJsonArray("to"), 16, 16, 16);
            JsonObject rotation = element.has("rotation") ? element.getAsJsonObject("rotation") : null;
            double[] pivot = rotation == null ? new double[]{8, 8, 8}
                    : vector(rotation.getAsJsonArray("origin"), 8, 8, 8);
            double angle = rotation != null && rotation.has("angle")
                    ? Math.toRadians(rotation.get("angle").getAsDouble()) : 0;
            String axis = rotation != null && rotation.has("axis")
                    ? rotation.get("axis").getAsString() : "y";
            double cosine = Math.cos(angle), sine = Math.sin(angle);
            Quaternion modern = null;
            if (modernElementRotation(rotation)) {
                double[] r = modernAngles(rotation);
                modern = Quaternion.axis(r[0], 1, 0, 0).mul(Quaternion.axis(r[1], 0, 1, 0))
                        .mul(Quaternion.axis(r[2], 0, 0, 1));
            }
            for (int mask = 0; mask < 8; mask++) {
                double x = ((mask & 1) == 0 ? from[0] : to[0]) - pivot[0];
                double y = ((mask & 2) == 0 ? from[1] : to[1]) - pivot[1];
                double z = ((mask & 4) == 0 ? from[2] : to[2]) - pivot[2];
                double rotatedX = x, rotatedY = y, rotatedZ = z;
                if (modern != null) {
                    double[] r = modern.rotate(new double[]{x, y, z});
                    rotatedX = r[0]; rotatedY = r[1]; rotatedZ = r[2];
                } else switch (axis) {
                    case "x" -> {
                        rotatedY = y * cosine - z * sine;
                        rotatedZ = y * sine + z * cosine;
                    }
                    case "z" -> {
                        rotatedX = x * cosine - y * sine;
                        rotatedY = x * sine + y * cosine;
                    }
                    case "y" -> {
                        rotatedX = x * cosine + z * sine;
                        rotatedZ = -x * sine + z * cosine;
                    }
                    default -> throw new IOException("Unsupported element rotation axis " + axis);
                }
                bounds = bounds.include(rotatedX + pivot[0] - 8,
                        rotatedY + pivot[1], 8 - (rotatedZ + pivot[2]));
            }
        }
        if (!bounds.finite()) throw new IOException("3D model geometry bounds must be finite");
        return bounds;
    }

    private JsonObject englishNames;

    /** The Java en_us name of a vanilla item (parsed once per build), for items without a Bedrock key. */
    private Optional<String> englishName(VanillaAssetCache vanillaAssets, String baseItem) {
        if (vanillaAssets == null || !baseItem.startsWith("minecraft:")) return Optional.empty();
        if (englishNames == null) {
            englishNames = new JsonObject();
            try {
                var bytes = vanillaAssets.readEnglishNames();
                if (bytes.isPresent()) englishNames = JsonParser.parseString(new String(bytes.get(), java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
            } catch (IOException | RuntimeException unavailable) {
                // Without vanilla assets the mapping keeps Geyser's default name.
            }
        }
        String path = baseItem.substring("minecraft:".length());
        for (String prefix : List.of("item.minecraft.", "block.minecraft.")) {
            var value = englishNames.get(prefix + path);
            if (value != null && value.isJsonPrimitive() && value.getAsJsonPrimitive().isString()) return Optional.of(value.getAsString());
        }
        return Optional.empty();
    }

    /**
     * The predicates written to the Geyser mapping. Java shows the {@code damaged} branch only when the damage is
     * above 0, but Geyser evaluates damaged as damage >= 0, so a new item would already look damaged. The true
     * branch becomes "raw damage >= 1"; the false branch drops its condition, because the true branch has the
     * higher priority. The candidate keeps its predicates, so the Bedrock identifiers do not change.
     */
    private static JsonArray geyserPredicates(JsonArray predicates) {
        JsonArray result = new JsonArray();
        for (JsonElement element : predicates) {
            if (element.isJsonObject()) {
                JsonObject predicate = element.getAsJsonObject();
                if (predicate.has("type") && predicate.has("property")
                        && predicate.get("type").isJsonPrimitive() && predicate.get("type").getAsJsonPrimitive().isString()
                        && predicate.get("property").isJsonPrimitive() && predicate.get("property").getAsJsonPrimitive().isString()
                        && "condition".equals(predicate.get("type").getAsString())
                        && "damaged".equals(predicate.get("property").getAsString())) {
                    if (!predicate.has("expected") || predicate.get("expected").getAsBoolean()) {
                        JsonObject range = new JsonObject();
                        range.addProperty("type", "range_dispatch");
                        range.addProperty("property", "damage");
                        range.addProperty("threshold", 1);
                        range.addProperty("normalize", false);
                        result.add(range);
                    }
                    continue;
                }
            }
            result.add(element.deepCopy());
        }
        return result;
    }

    private void addMapping(JsonObject mappedItems, ItemCandidate candidate, String identifier, String iconKey,
                            boolean displayHandheld, CustomItemDescriptor.Equipment equipment, boolean offhandVisible,
                            Map<String, DatapackLootEvaluator.Decision> decisions, List<String> notices,
                            VanillaAssetCache vanillaAssets, CustomItemDescriptor.Use use) {
        JsonArray definitions = mappedItems.has(candidate.baseItem()) ? mappedItems.getAsJsonArray(candidate.baseItem()) : new JsonArray();
        JsonObject mapping = new JsonObject();
        if (candidate.customModelData().isPresent()) { mapping.addProperty("type", "legacy"); mapping.addProperty("custom_model_data", candidate.customModelData().getAsInt()); }
        else { mapping.addProperty("type", "definition"); mapping.addProperty("model", candidate.mappingModel()); }
        mapping.addProperty("bedrock_identifier", identifier);
        if (vanillaItemNames && !mapping.has("display_name")) {
            Optional<String> name = VanillaItemNames.key(candidate.baseItem());
            if (name.isEmpty()) name = englishName(vanillaAssets, candidate.baseItem());
            name.ifPresent(value -> mapping.addProperty("display_name", value));
        }
        JsonArray predicates = geyserPredicates(candidate.predicates());
        if (!predicates.isEmpty()) {
            mapping.add("predicate", predicates.size() == 1
                    ? predicates.get(0) : predicates);
            if (predicates.size() > 1) mapping.addProperty("predicate_strategy", "and");
        }
        if (candidate.priority() != 0) mapping.addProperty("priority", candidate.priority());
        JsonObject options = new JsonObject();
        options.addProperty("icon", iconKey);
        // Java permits arbitrary items in the offhand. Geyser v2 translates this to allow_off_hand.
        if (enabled(ExperimentalFeature.OFFHAND_COSMETICS)) options.addProperty("allow_offhand", true);
        boolean heldWeapons = enabled(ExperimentalFeature.HELD_WEAPONS);
        List<String> nativeTags = new ArrayList<>(heldWeapons ? NativeWeaponRig.nativeTags(candidate.baseItem()) : List.of());
        // Player pose patches select visible offhand items by this tag.
        if (offhandVisible) {
            nativeTags.add("twilight:visible_offhand");
        }
        if (displayHandheld || heldWeapons && (NativeWeaponRig.spear(candidate.baseItem())
                || candidate.baseItem().equals("minecraft:fishing_rod")))
            options.addProperty("display_handheld", true);
        if (!nativeTags.isEmpty()) {
            JsonArray tags = new JsonArray(); nativeTags.forEach(tags::add); options.add("tags", tags);
        }
        mapping.add("bedrock_options", options);
        if (equipment != null && !equipment.slot().equals("body")) {
            // The provider may make any item wearable: Geyser then lets Bedrock players wear it in that slot too.
            JsonObject equippable = new JsonObject();
            equippable.addProperty("slot", equipment.slot());
            JsonObject components = new JsonObject();
            components.add("minecraft:equippable", equippable);
            mapping.add("components", components);
        }
        // Bedrock cannot equip stackable wearable items; retain the Java base item's body slot.
        if (enabled(ExperimentalFeature.HORSE_ARMOR_SLOTS) && candidate.baseItem().endsWith("_horse_armor")) {
            JsonObject components = mapping.has("components") ? mapping.getAsJsonObject("components") : new JsonObject();
            components.addProperty("minecraft:max_stack_size", 1);
            mapping.add("components", components);
        }
        String key = candidate.baseItem() + "|" + candidate.mappingModel();
        for (String name : List.of("minecraft:food", "minecraft:consumable", "minecraft:use_effects",
                "minecraft:enchantment_glint_override", "minecraft:max_stack_size", "minecraft:equippable")) {
            DatapackLootEvaluator.Decision decision = decisions.get(name);
            if (decision == null) continue;
            JsonObject components = mapping.has("components") ? mapping.getAsJsonObject("components") : new JsonObject();
            if (decision.kind() == DatapackLootEvaluator.Kind.REMOVE) {
                if (components.has(name)) {
                    componentNotice(notices, "datapack discovery: ambiguous " + key + " " + name);
                } else {
                    components.add("!" + name, new JsonObject());
                    mapping.add("components", components);
                }
            } else if (decision.kind() == DatapackLootEvaluator.Kind.VALUE && !name.equals("minecraft:equippable")) {
                try {
                    JsonElement value = validatedComponent(name, decision.value());
                    if (components.has(name)) {
                        if (!components.get(name).equals(value)) {
                            componentNotice(notices, "datapack discovery: ambiguous " + key + " " + name);
                        }
                    } else if (!components.has("!" + name)) {
                        components.add(name, value);
                        mapping.add("components", components);
                    }
                } catch (IllegalArgumentException ex) {
                    componentNotice(notices, "datapack discovery: " + ex.getMessage() + " " + key + " " + name);
                }
            }
        }
        // Datapack decisions and removals take precedence over the live component.
        if (use != null) {
            JsonObject components = mapping.has("components") ? mapping.getAsJsonObject("components") : new JsonObject();
            if (use.consumable()) {
                JsonObject value = new JsonObject();
                use.consumeSeconds().ifPresent(number -> value.addProperty("consume_seconds", number));
                use.animation().ifPresent(animation -> value.addProperty("animation", animation));
                addLiveUse(components, "minecraft:consumable", value, decisions, key, notices);
            }
            if (use.food()) {
                JsonObject value = new JsonObject();
                use.nutrition().ifPresent(number -> value.addProperty("nutrition", number));
                use.saturation().ifPresent(number -> value.addProperty("saturation", number));
                value.addProperty("can_always_eat", use.canAlwaysEat());
                addLiveUse(components, "minecraft:food", value, decisions, key, notices);
            }
            if (!components.isEmpty()) mapping.add("components", components);
        }
        definitions.add(mapping); mappedItems.add(candidate.baseItem(), definitions);
    }

    private static void addLiveUse(JsonObject components, String name, JsonObject value,
                                   Map<String, DatapackLootEvaluator.Decision> decisions, String key, List<String> notices) {
        if (decisions.containsKey(name) || components.has(name) || components.has("!" + name)) {
            if (components.has("!" + name) || components.has(name) && !components.get(name).equals(value)) {
                componentNotice(notices, "datapack discovery: ambiguous " + key + " " + name);
            }
            return;
        }
        components.add(name, value);
    }

    private static void componentNotice(List<String> notices, String notice) {
        if (!notices.contains(notice)) notices.add(notice);
    }

    private static JsonElement validatedComponent(String name, JsonElement value) {
        if (name.equals("minecraft:enchantment_glint_override")) {
            if (!value.isJsonPrimitive() || !value.getAsJsonPrimitive().isBoolean()) throw new IllegalArgumentException("invalid");
            return value;
        }
        if (name.equals("minecraft:max_stack_size")) {
            double size = componentNumber(value, true);
            if (size < 1 || size > 99) throw new IllegalArgumentException("unsupported");
            return new com.google.gson.JsonPrimitive((int) size);
        }
        if (!value.isJsonObject()) throw new IllegalArgumentException("invalid");
        JsonObject input = value.getAsJsonObject();
        JsonObject output = new JsonObject();
        if (name.equals("minecraft:food")) {
            double nutrition = componentNumber(input.get("nutrition"), true);
            double saturation = componentNumber(input.get("saturation"), false);
            if (nutrition < 0 || saturation < 0 || nutrition > Integer.MAX_VALUE) throw new IllegalArgumentException("unsupported");
            JsonElement always = input.get("can_always_eat");
            if (always != null && (!always.isJsonPrimitive() || !always.getAsJsonPrimitive().isBoolean())) throw new IllegalArgumentException("invalid");
            output.addProperty("nutrition", (int) nutrition);
            output.addProperty("saturation", saturation);
            output.addProperty("can_always_eat", always != null && always.getAsBoolean());
        } else if (name.equals("minecraft:consumable")) {
            double seconds = input.has("consume_seconds") ? componentNumber(input.get("consume_seconds"), false) : 1.6;
            JsonElement animation = input.get("animation");
            if (animation != null && (!animation.isJsonPrimitive() || !animation.getAsJsonPrimitive().isString())) throw new IllegalArgumentException("invalid");
            String style = animation == null ? "eat" : animation.getAsString();
            if (seconds <= 0 || !Set.of("none", "eat", "drink", "block", "bow", "spear", "crossbow", "spyglass", "brush").contains(style)) throw new IllegalArgumentException("unsupported");
            output.addProperty("consume_seconds", seconds);
            output.addProperty("animation", style);
        } else {
            double speed = input.has("speed_multiplier") ? componentNumber(input.get("speed_multiplier"), false) : 0.2;
            if (speed < 0 || speed > 1) throw new IllegalArgumentException("unsupported");
            output.addProperty("speed_multiplier", speed);
        }
        return output;
    }

    private static double componentNumber(JsonElement value, boolean integral) {
        if (value == null || !value.isJsonPrimitive() || !value.getAsJsonPrimitive().isNumber()) throw new IllegalArgumentException("invalid");
        double number = value.getAsDouble();
        if (!Double.isFinite(number)) throw new IllegalArgumentException("invalid");
        if (integral) {
            try {
                if (value.getAsBigDecimal().stripTrailingZeros().scale() > 0) throw new IllegalArgumentException("invalid");
            } catch (NumberFormatException ex) {
                throw new IllegalArgumentException("invalid");
            }
        }
        return number;
    }

    /** Bedrock's entity material that draws one side of each face with alpha testing, as Java draws item models. */
    static final String ONE_SIDED = "entity_alphatest_one_sided";
    static final String SHULKER_CONTROLLER = "render_controllers/twilight_shulker.render_controllers.json";

    /**
     * Invisible shulkers. Furniture plugins (CraftEngine) block building with invisible shulkers; Java draws nothing,
     * but Bedrock draws invisible shulkers, so a shell stood over every such piece of furniture. Geyser marks the
     * shulkers it sends (the bribed flag) for a pack to hide; Bedrock's own shulker controller, with its parts
     * hidden while such a shulker is invisible.
     */
    static JsonObject invisibleShulkers() {
        JsonArray variants = new JsonArray();
        for (String colour : List.of("black", "red", "green", "brown", "blue", "purple", "cyan", "silver", "gray", "pink",
                "lime", "yellow", "light_blue", "magenta", "orange", "white", "undyed")) variants.add("Texture." + colour);
        JsonObject textureArrays = new JsonObject();
        textureArrays.add("Array.variants", variants);
        JsonObject arrays = new JsonObject();
        arrays.add("textures", textureArrays);
        JsonObject controller = new JsonObject();
        controller.add("arrays", arrays);
        controller.addProperty("geometry", "Geometry.default");
        JsonArray materials = new JsonArray();
        JsonObject material = new JsonObject();
        material.addProperty("*", "Material.default");
        materials.add(material);
        controller.add("materials", materials);
        JsonArray textures = new JsonArray();
        textures.add("Array.variants[query.variant]");
        controller.add("textures", textures);
        JsonArray visibility = new JsonArray();
        JsonObject all = new JsonObject();
        all.addProperty("*", "!(query.is_invisible && query.is_bribed)");
        visibility.add(all);
        controller.add("part_visibility", visibility);
        JsonObject controllers = new JsonObject();
        controllers.add("controller.render.shulker", controller);
        JsonObject root = new JsonObject();
        root.addProperty("format_version", "1.8.0");
        root.add("render_controllers", controllers);
        return root;
    }

    /** The equipment of the live items by the selector Geyser matches them with (the first in a stable order). */
    static Map<String, CustomItemDescriptor.Equipment> equipmentBySelector(List<CustomItemDescriptor> liveItems) {
        Map<String, CustomItemDescriptor.Equipment> result = new java.util.TreeMap<>();
        List<CustomItemDescriptor> ordered = new ArrayList<>(liveItems == null ? List.of() : liveItems);
        ordered.sort(java.util.Comparator.comparing(CustomItemDescriptor::provider).thenComparing(CustomItemDescriptor::baseItem)
                .thenComparing(item -> item.itemModel().orElse(""))
                .thenComparingInt(item -> item.customModelData().orElse(Integer.MIN_VALUE)));
        for (CustomItemDescriptor item : ordered) {
            if (item.equipment().isEmpty()) continue;
            item.itemModel().ifPresent(model -> result.putIfAbsent(item.baseItem() + "|definition|"
                    + JavaModelResolver.qualified(model, "minecraft"), item.equipment().get()));
            if (item.customModelData().isPresent()) {
                result.putIfAbsent(item.baseItem() + "|legacy|" + item.customModelData().getAsInt(), item.equipment().get());
            }
        }
        return result;
    }

    /** The live use components indexed by the selector Geyser matches. */
    static Map<String, CustomItemDescriptor.Use> useBySelector(List<CustomItemDescriptor> liveItems) {
        Map<String, CustomItemDescriptor.Use> result = new java.util.TreeMap<>();
        List<CustomItemDescriptor> ordered = new ArrayList<>(liveItems == null ? List.of() : liveItems);
        ordered.sort(java.util.Comparator.comparing(CustomItemDescriptor::provider).thenComparing(CustomItemDescriptor::baseItem)
                .thenComparing(item -> item.itemModel().orElse(""))
                .thenComparingInt(item -> item.customModelData().orElse(Integer.MIN_VALUE)));
        for (CustomItemDescriptor item : ordered) {
            if (item.use().isEmpty()) continue;
            item.itemModel().ifPresent(model -> result.putIfAbsent(item.baseItem() + "|definition|"
                    + JavaModelResolver.qualified(model, "minecraft"), item.use().get()));
            if (item.customModelData().isPresent()) {
                result.putIfAbsent(item.baseItem() + "|legacy|" + item.customModelData().getAsInt(), item.use().get());
            }
        }
        return result;
    }

    /** The selector keys (the {@link #selectorKey} format) of every live item, whether or not it has equipment. */
    static Set<String> liveSelectors(List<CustomItemDescriptor> liveItems) {
        Set<String> result = new HashSet<>();
        for (CustomItemDescriptor item : liveItems == null ? List.<CustomItemDescriptor>of() : liveItems) {
            item.itemModel().ifPresent(model -> result.add(item.baseItem() + "|definition|"
                    + JavaModelResolver.qualified(model, "minecraft")));
            if (item.customModelData().isPresent()) {
                result.add(item.baseItem() + "|legacy|" + item.customModelData().getAsInt());
            }
        }
        return result;
    }

    static String selectorKey(ItemCandidate candidate) {
        return candidate.customModelData().isPresent()
                ? candidate.baseItem() + "|legacy|" + candidate.customModelData().getAsInt()
                : candidate.baseItem() + "|definition|" + candidate.mappingModel();
    }

    /** Provider layer files are already full body UV layouts, not Java shader atlases. */
    private void wearProvider(ResourceIndex resources, VanillaAssetCache vanilla, String safe, String identifier,
                                     CustomItemDescriptor.Equipment equipment, String sprite,
                                     Map<String,byte[]> files, List<String> notices) {
        try {
            var look=EquipmentModels.look(equipment.slot(),new JsonObject()).orElseThrow();
            var texture=EquipmentModels.layer(resources,vanilla,sprite,-1).orElseThrow();
            String path="textures/twilight/equipment/provider_"+shortHash(sprite);
            files.putIfAbsent(path+".png",TextureSet.png(texture));
            var attachable=EquipmentModels.attachable(identifier,equipment,look,path);
            var plan = enabled(ExperimentalFeature.ANIMATED_EQUIPMENT)
                    ? EquipmentAnimation.single(resources, vanilla, sprite, -1) : null;
            if(plan!=null) EquipmentAnimation.attach(attachable,safe+"_worn",EquipmentAnimation.write(plan,files),files);
            if (enabled(ExperimentalFeature.EMISSIVE_ITEMS)) {
                EmissiveLayers.unsupported(resources, Set.of(sprite), identifier, notices);
            }
            files.put("attachables/"+safe+".worn.json",jsonBytes(attachable));
        } catch(IOException | RuntimeException failure) {
            notices.add(identifier+": provider armour layer could not be converted: "+failure.getMessage());
        }
    }

    /** Worn custom armour and elytras: the equipment asset Java draws on the body (see {@link EquipmentModels}). */
    private void wear(ResourceIndex resources, VanillaAssetCache vanillaAssets, ItemCandidate candidate,
                             String identifier, String safe, CustomItemDescriptor.Equipment equipment,
                             Map<String, byte[]> packFiles, List<String> notices,
                             Map<String, List<String>> gliderWings, Map<String, EquipmentAnimation.Frames> wingAnimations) {
        String asset = equipment.assetId().orElseThrow();
        String label = candidate.baseItem() + " -> " + candidate.visualModels() + " worn as " + asset;
        try {
            Optional<JsonObject> layers = EquipmentModels.layers(resources, vanillaAssets, asset);
            if (layers.isEmpty()) {
                notices.add(label + ": the equipment asset exists in no pack; Java draws nothing on the body, nor does Bedrock");
                return;
            }
            Optional<EquipmentModels.Look> look = EquipmentModels.look(equipment.slot(), layers.get());
            if (look.isEmpty()) return;
            List<String> missing = new ArrayList<>();
            Optional<java.awt.image.BufferedImage> texture = Optional.empty();
            String variant = asset + '|' + look.get().layer();
            // ItemsAdder's armour is dyed leather a shader draws by colour (see ItemsAdderArmours).
            Optional<ItemsAdderArmours.Rendering> custom = equipment.dye().isPresent() && !look.get().wings()
                    ? ItemsAdderArmours.forColour(resources, equipment.dye().getAsInt()) : Optional.empty();
            if (custom.isPresent()) {
                String sprite = custom.get().layer(look.get().layer());
                texture = EquipmentModels.layer(resources, vanillaAssets, sprite, custom.get().tint());
                if (texture.isEmpty()) missing.add(sprite);
                variant = sprite + '|' + custom.get().tint();
            }
            boolean shaderLayer = texture.isPresent();
            if (texture.isEmpty()) {
                texture = EquipmentModels.texture(resources, vanillaAssets, layers.get(), look.get().layer(), equipment.dye(), missing);
                if (equipment.dye().isPresent()) variant += "|dye=" + equipment.dye().getAsInt();
            }
            if (!missing.isEmpty()) notices.add(label + ": equipment textures that exist in no pack are left out: " + missing);
            if (texture.isEmpty()) return;
            String raw = asset.replaceAll("[^a-z0-9_]", "_");
            // Pack paths stay under 80 characters: Geyser warns and some Bedrock platforms fail to load longer ones.
            if (raw.length() > 30) raw = raw.substring(raw.length() - 30);
            String texturePath = "textures/twilight/equipment/" + raw + '_' + shortHash(variant);
            packFiles.putIfAbsent(texturePath + ".png", TextureSet.png(texture.get()));
            JsonObject attachable = EquipmentModels.attachable(identifier, equipment, look.get(), texturePath);
            EquipmentAnimation.Frames frames = null;
            if (enabled(ExperimentalFeature.ANIMATED_EQUIPMENT)) try {
                TextureAnimation.Plan plan = shaderLayer && custom.isPresent()
                        ? EquipmentAnimation.single(resources, vanillaAssets, custom.get().layer(look.get().layer()), custom.get().tint())
                        : EquipmentAnimation.plan(resources, vanillaAssets, layers.get(), look.get().layer(), equipment.dye());
                if (plan != null) {
                    frames = EquipmentAnimation.write(plan, packFiles);
                    EquipmentAnimation.attach(attachable, safe + "_worn", frames, packFiles);
                    notices.addAll(plan.notes());
                }
            } catch (IOException | RuntimeException unsupported) {
                notices.add(label + ": equipment animation unavailable; first frame retained: " + unsupported.getMessage());
            }
            if (enabled(ExperimentalFeature.WEARABLE_RIGS) && !look.get().wings()) {
                try {
                    WearableRig.apply(resources, asset, equipment.slot(), safe, attachable, packFiles);
                } catch (IOException | RuntimeException invalid) {
                    notices.add(label + ": custom wearable rig rejected; native armour retained: " + invalid.getMessage());
                }
            }
            packFiles.put("attachables/" + safe + ".worn.json", jsonBytes(attachable));
            if (look.get().wings() && candidate.baseItem().equals("minecraft:elytra")) {
                gliderWings.computeIfAbsent(texturePath, key -> new ArrayList<>()).add(identifier);
                if (frames != null) wingAnimations.putIfAbsent(texturePath, frames);
            }
        } catch (IOException | RuntimeException failure) {
            notices.add(label + ": " + failure.getMessage() + "; worn, it shows nothing on Bedrock");
        }
    }

    /**
     * Geyser sends any glider in the chest slot to Bedrock as the vanilla {@code minecraft:elytra} (the client only
     * glides with it), for the player's own inventory and for every viewer. The custom item's worn attachable never
     * matches then, so the wings are drawn by an attachable for the vanilla identifier instead. It cannot tell one
     * elytra from another, so it applies only while the pack's custom elytras all wear the same wings.
     */
    private static void perPlayerElytra(Map<String, List<String>> gliderWings, Map<String, byte[]> packFiles,
                                        List<String> notices, Map<String, EquipmentAnimation.Frames> wingAnimations) {
        if (gliderWings.isEmpty()) return;
        List<String> textures = new ArrayList<>(gliderWings.keySet());
        if (textures.size() > com.siberanka.twilight.geyser.ElytraWings.MAX) {
            notices.add("custom elytras wear " + textures.size() + " different wings; only the first "
                    + com.siberanka.twilight.geyser.ElytraWings.MAX + " show on the wearer's own screen");
            textures = textures.subList(0, com.siberanka.twilight.geyser.ElytraWings.MAX);
        }
        List<List<String>> items = new ArrayList<>();
        for (String texture : textures) items.add(gliderWings.get(texture));
        JsonObject attachable = EquipmentModels.perPlayerElytraAttachable(textures);
        packFiles.put("render_controllers/twilight_elytra.render_controllers.json",
                jsonBytes(EquipmentModels.perPlayerElytraController(textures.size(), com.siberanka.twilight.geyser.ElytraWings.PROPERTY)));
        EquipmentAnimation.perWearer(attachable, textures, wingAnimations, packFiles);
        packFiles.put("attachables/twilight_vanilla_elytra.json", jsonBytes(attachable));
        packFiles.put(com.siberanka.twilight.geyser.ElytraWings.PATH,
                com.siberanka.twilight.geyser.ElytraWings.json(items).getBytes(java.nio.charset.StandardCharsets.UTF_8));
        notices.add("Bedrock draws a worn elytra with the wings its wearer's twilight:elytra property selects ("
                + textures.size() + " custom wings for " + gliderWings.values().stream().mapToInt(List::size).sum() + " item(s)); "
                + "vanilla elytras keep the vanilla wings");
    }

    private static void overrideVanillaElytra(Map<String, List<String>> gliderWings, Map<String, byte[]> packFiles,
                                              List<String> notices, Map<String, EquipmentAnimation.Frames> wingAnimations) {
        if (gliderWings.isEmpty()) return;
        if (gliderWings.size() > 1) {
            notices.add("custom elytras wear " + gliderWings.size() + " different wings " + gliderWings.keySet()
                    + ": Geyser shows every worn elytra to Bedrock as the vanilla one, which can draw only one look, so "
                    + "they stay vanilla there");
            return;
        }
        String texture = gliderWings.keySet().iterator().next();
        JsonObject attachable = EquipmentModels.vanillaElytraAttachable(texture);
        if (wingAnimations.containsKey(texture))
            EquipmentAnimation.attach(attachable, "vanilla_elytra", wingAnimations.get(texture), packFiles);
        packFiles.put("attachables/twilight_vanilla_elytra.json", jsonBytes(attachable));
        notices.add("Bedrock draws every worn elytra, vanilla ones too, with the wings " + texture + " of "
                + gliderWings.get(texture) + " (Geyser sends them all as minecraft:elytra)");
    }

    /** Pack entries Geyser warns about at start-up (its loader checks {@code ZipEntry.getName().length() >= 80}). */
    static JsonObject longPackPaths(java.util.Collection<String> paths) {
        List<String> matching = paths.stream().filter(path -> path.length() >= 80).sorted().toList();
        JsonArray examples = new JsonArray();
        matching.stream().limit(25).forEach(path -> examples.add(path.length() > 200 ? path.substring(0, 200) + "..." : path));
        JsonObject result = new JsonObject();
        result.addProperty("threshold", 80);
        result.addProperty("count", matching.size());
        result.add("examples", examples);
        return result;
    }

    /**
     * The Bedrock item of a Java selector. It depends only on what Geyser matches (the Java item, its custom
     * model data or item model, and the predicates), never on the model a pack draws: every backend of a proxy
     * network then gives the same Java item the same Bedrock item, the proxy's single Geyser registry has no
     * conflicting entries, and each server's own pack decides how that item looks there.
     */
    static String bedrockIdentifier(ItemCandidate candidate) {
        String selector = candidate.customModelData().isPresent()
                ? candidate.baseItem() + "_" + candidate.customModelData().getAsInt()
                : candidate.mappingModel();
        String raw = selector.toLowerCase(Locale.ROOT).replace(':', '_').replaceAll("[^a-z0-9._-]", "_");
        // Keep every emitted resource-pack path below Geyser's 80-character
        // portability boundary, including dynamic `_state_N.animation.json`
        // suffixes. The stable hash remains the collision boundary when the
        // readable model portion has to be shortened.
        int readableLength = MAX_BEDROCK_SAFE_IDENTIFIER_LENGTH - 13; // '_' plus the 12-character hash
        if (raw.length() > readableLength) raw = raw.substring(raw.length() - readableLength);
        String key = candidate.customModelData().isPresent()
                ? candidate.baseItem() + "|legacy|" + candidate.customModelData().getAsInt()
                : candidate.baseItem() + "|definition|" + candidate.mappingModel();
        return "twilight:" + raw + "_" + shortHash(key + '|' + candidate.predicates());
    }

    private static String shortHash(String value) {
        try { return HexFormat.of().formatHex(MessageDigest.getInstance("SHA-256").digest(value.getBytes(StandardCharsets.UTF_8)), 0, 6); }
        catch (NoSuchAlgorithmException impossible) { throw new IllegalStateException(impossible); }
    }

    /**
     * The Bedrock name of a Java face of the same box. Bedrock's entity geometry names the faces of each axis the
     * other way round: a box's east texture showed on its west side (a furnace front faced the wrong way, the
     * west face of a thin plane on a box's west side ended up inside the box; measured against Java).
     */
    private static String mapFace(String face) {
        return switch (face) {
            case "north" -> "south";
            case "south" -> "north";
            case "east" -> "west";
            case "west" -> "east";
            default -> face;
        };
    }
    private static JsonObject condition(String animation, String expression) { JsonObject value = new JsonObject(); value.addProperty(animation, expression); return value; }
    private static double[] scale(double[] value, double factor) { return new double[]{value[0] * factor, value[1] * factor, value[2] * factor}; }
    private static double[] vector(JsonArray value, double x, double y, double z) { if (value == null || value.size() < 3) return new double[]{x,y,z}; return new double[]{value.get(0).getAsDouble(),value.get(1).getAsDouble(),value.get(2).getAsDouble()}; }
    private static double[] vector4(JsonArray value) throws IOException { if (value == null || value.size() < 4) throw new IOException("Face UV must contain four numbers"); return new double[]{value.get(0).getAsDouble(),value.get(1).getAsDouble(),value.get(2).getAsDouble(),value.get(3).getAsDouble()}; }
    static JsonArray numberArray(double... values) { JsonArray array = new JsonArray(); for (double value : values) array.add(value); return array; }
    static JsonArray intArray(int... values) { JsonArray array = new JsonArray(); for (int value : values) array.add(value); return array; }
    private static final Gson COMPACT = new GsonBuilder().disableHtmlEscaping().create();

    /**
     * Writes every JSON file of the pack without indentation. The client reads all of them while it loads the
     * pack; pretty printing doubled the size of large packs (geometry and animations of thousands of models).
     */
    static void minifyJson(Map<String, byte[]> packFiles) {
        for (Map.Entry<String, byte[]> entry : packFiles.entrySet()) {
            if (!entry.getKey().endsWith(".json")) continue;
            try {
                JsonElement parsed = com.google.gson.JsonParser.parseString(new String(entry.getValue(), StandardCharsets.UTF_8));
                entry.setValue(COMPACT.toJson(parsed).getBytes(StandardCharsets.UTF_8));
            } catch (RuntimeException notJson) {
                // Kept as written: Bedrock reads some files with comments that strict JSON rejects.
            }
        }
    }

    static byte[] jsonBytes(JsonElement element) { return GSON.toJson(element).getBytes(StandardCharsets.UTF_8); }

    private static void validate(Path pack, JsonObject mappings, int expected) throws IOException {
        if (!Files.isRegularFile(pack) || Files.size(pack) == 0) throw new IOException("Generated pack is empty");
        int definitions = 0; for (JsonElement array : mappings.getAsJsonObject("items").asMap().values()) definitions += array.getAsJsonArray().size();
        if (definitions != expected) throw new IOException("Mapping count mismatch: expected " + expected + ", got " + definitions);
        try (java.util.zip.ZipFile zip = new java.util.zip.ZipFile(pack.toFile())) {
            if (zip.getEntry("manifest.json") == null || zip.getEntry("textures/item_texture.json") == null) throw new IOException("Generated pack lacks required files");
            var entries = zip.entries(); while (entries.hasMoreElements()) { ZipEntry e = entries.nextElement(); if (e.getName().endsWith(".json")) try (InputStream in = zip.getInputStream(e)) { JsonParser.parseReader(new java.io.InputStreamReader(in, StandardCharsets.UTF_8)); } }
        }
    }

    private static void writeZip(Path path, Map<String, byte[]> files) throws IOException {
        Files.createDirectories(path.getParent());
        try (ZipOutputStream zip = new ZipOutputStream(Files.newOutputStream(path))) {
            for (Map.Entry<String, byte[]> file : files.entrySet().stream().sorted(Map.Entry.comparingByKey()).toList()) {
                ZipEntry entry = new ZipEntry(file.getKey()); entry.setTime(ZIP_TIME); zip.putNextEntry(entry); zip.write(file.getValue()); zip.closeEntry();
            }
        }
    }

    private static String sha256(Path path) throws IOException { try { MessageDigest d=MessageDigest.getInstance("SHA-256"); try(InputStream in=Files.newInputStream(path)){byte[] b=new byte[65536]; for(int n;(n=in.read(b))>=0;)if(n>0)d.update(b,0,n);} return HexFormat.of().formatHex(d.digest()).toUpperCase(Locale.ROOT);}catch(NoSuchAlgorithmException e){throw new IllegalStateException(e);} }
    private static void deleteTree(Path path) throws IOException { if(!Files.exists(path))return; try(var stream=Files.walk(path)){for(Path entry:stream.sorted(Comparator.reverseOrder()).toList()){if(Files.isSymbolicLink(entry))throw new IOException("Symbolic build path rejected: "+entry); Files.deleteIfExists(entry);}} }

    private record MappedTransform(double[] position, double[] rotation, double[] scale) {}
    private record NativeWeapon(String type, List<byte[]> frames) {}
    private record DynamicWeapon(String type, List<ResolvedJavaModel> states) {}
    private record GeometryBounds(double minX, double minY, double minZ,
                                  double maxX, double maxY, double maxZ) {
        static GeometryBounds empty() {
            return new GeometryBounds(Double.POSITIVE_INFINITY, Double.POSITIVE_INFINITY,
                    Double.POSITIVE_INFINITY, Double.NEGATIVE_INFINITY,
                    Double.NEGATIVE_INFINITY, Double.NEGATIVE_INFINITY);
        }

        GeometryBounds include(double x, double y, double z) {
            return new GeometryBounds(Math.min(minX, x), Math.min(minY, y), Math.min(minZ, z),
                    Math.max(maxX, x), Math.max(maxY, y), Math.max(maxZ, z));
        }

        boolean finite() {
            return Double.isFinite(minX) && Double.isFinite(minY) && Double.isFinite(minZ)
                    && Double.isFinite(maxX) && Double.isFinite(maxY) && Double.isFinite(maxZ);
        }

    }
    private record Quaternion(double x,double y,double z,double w) {
        static Quaternion axis(double degrees,double ax,double ay,double az){double h=Math.toRadians(degrees)/2,s=Math.sin(h);return new Quaternion(ax*s,ay*s,az*s,Math.cos(h));}
        Quaternion mul(Quaternion b){return new Quaternion(w*b.x+x*b.w+y*b.z-z*b.y,w*b.y-x*b.z+y*b.w+z*b.x,w*b.z+x*b.y-y*b.x+z*b.w,w*b.w-x*b.x-y*b.y-z*b.z);}
        Quaternion inverse() { return new Quaternion(-x, -y, -z, w); }
        /** The same turn seen in a frame whose x axis is mirrored. */
        Quaternion mirrorX() { return new Quaternion(x, -y, -z, w); }
        double[] rotate(double[] v) {
            Quaternion p = mul(new Quaternion(v[0], v[1], v[2], 0)).mul(inverse());
            return new double[]{p.x, p.y, p.z};
        }
        /** Angles (degrees) of the turn as Java composes them: x, then y, then z (rotationXYZ). */
        double[] eulerJava() {
            double xx = x * x, yy = y * y, zz = z * z;
            double m00 = 1 - 2 * (yy + zz), m01 = 2 * (x * y - z * w), m02 = 2 * (x * z + y * w);
            double m12 = 2 * (y * z - x * w), m22 = 1 - 2 * (xx + yy);
            double m11 = 1 - 2 * (xx + zz), m10 = 2 * (x * y + z * w);
            double yAngle = Math.asin(Math.max(-1, Math.min(1, m02))), xAngle, zAngle;
            if (Math.abs(Math.cos(yAngle)) > 1.0e-7) {
                xAngle = Math.atan2(-m12, m22);
                zAngle = Math.atan2(-m01, m00);
            } else {
                xAngle = Math.atan2(m10, m11);
                zAngle = 0;
            }
            return new double[]{Math.toDegrees(xAngle), Math.toDegrees(yAngle), Math.toDegrees(zAngle)};
        }
        double[] eulerXYZ() {
            double xx = x * x, yy = y * y, zz = z * z;
            double m00 = 1 - 2 * (yy + zz), m01 = 2 * (x * y - z * w);
            double m10 = 2 * (x * y + z * w), m11 = 1 - 2 * (xx + zz);
            double m20 = 2 * (x * z - y * w), m21 = 2 * (y * z + x * w);
            double m22 = 1 - 2 * (xx + yy);
            double sy = Math.max(-1, Math.min(1, -m20));
            double yAngle = Math.asin(sy), xAngle, zAngle;
            if (Math.abs(Math.cos(yAngle)) > 1.0e-7) {
                xAngle = Math.atan2(m21, m22);
                zAngle = Math.atan2(m10, m00);
            } else {
                // At +90 degrees m01 = sin(x-z); at -90 it is -sin(x+z).
                // Choose z=0 without changing the represented orientation.
                xAngle = Math.atan2(sy * m01, m11);
                zAngle = 0;
            }
            return new double[]{Math.toDegrees(xAngle), Math.toDegrees(yAngle), Math.toDegrees(zAngle)};
        }
    }
}
