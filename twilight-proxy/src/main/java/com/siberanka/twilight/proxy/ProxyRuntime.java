/*
 * Copyright (c) 2026 siberanka.
 * Licensed under the Twilight License (PolyForm Noncommercial 1.0.0 with additional terms); see LICENSE.
 */
package com.siberanka.twilight.proxy;

import com.siberanka.twilight.geyser.CustomBlocks;
import com.siberanka.twilight.geyser.LoadingGuard;
import com.siberanka.twilight.integration.display.DisplayIndex;
import com.siberanka.twilight.integration.display.GeyserDisplayBridge;
import com.siberanka.twilight.integration.display.GeyserRiderNames;
import com.siberanka.twilight.integration.mob.GeyserCustomRiptide;
import com.siberanka.twilight.integration.display.GeyserWornElytra;
import com.siberanka.twilight.integration.text.GeyserLanguageBridge;
import com.siberanka.twilight.integration.text.GeyserTextLayoutBridge;
import com.siberanka.twilight.integration.text.ItemTextBridge;
import com.siberanka.twilight.integration.text.TabNameBridge;
import org.geysermc.geyser.api.GeyserApi;
import org.geysermc.geyser.session.GeyserSession;

import java.io.IOException;
import java.nio.file.Path;
import java.util.Collection;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;
import java.util.function.Supplier;
import java.util.logging.Handler;
import java.util.logging.Level;
import java.util.logging.LogRecord;
import java.util.logging.Logger;

/**
 * Twilight's runtime on the proxy's Geyser, the part a backend's own Geyser would otherwise run: the Java text
 * layout (custom font glyphs, menu titles, aliases of ordinary characters and named fonts, spacing), the packs'
 * translations, keeping clients alive while they load large packs, custom blocks, Java item displays (furniture,
 * ModelEngine and BetterModel bones) and Java's rider name rule. Each Bedrock session gets the layout and display
 * variants of the pack it loaded for its server. Only this class and the bridges it starts touch Geyser's internals.
 */
final class ProxyRuntime implements AutoCloseable {
    private static final int MAX_CACHED = 64;

    private final GeyserTextLayoutBridge text;
    private ItemTextBridge itemText;
    private TabNameBridge tabNames;
    private final GeyserLanguageBridge language;
    private final LoadingGuard guard;
    private volatile GeyserDisplayBridge displays;
    private volatile GeyserRiderNames riderNames;
    private volatile GeyserCustomRiptide customRiptide;
    private volatile GeyserWornElytra wornElytra;
    private volatile SessionDisplays sessionDisplays;
    private final DisplaySightings sightings = new DisplaySightings();
    private final SpriteSightings spriteSightings = new SpriteSightings();
    private volatile com.siberanka.twilight.network.NetworkSettings networkSettings =
            com.siberanka.twilight.network.NetworkSettings.DEFAULTS;
    private volatile com.siberanka.twilight.network.BedrockNetwork network;
    volatile com.siberanka.twilight.conflicts.Conflicts.Assessment assessment = com.siberanka.twilight.conflicts.Conflicts.Assessment.NONE;

    private ProxyRuntime(GeyserTextLayoutBridge text, GeyserLanguageBridge language, LoadingGuard guard) {
        this.text = text;
        this.language = language;
        this.guard = guard;
    }

    /**
     * Starts what {@code config} enables. {@code packOf} gives the pack file a Bedrock session (by XUID) loaded,
     * {@code packs} every server's current pack.
     */
    static ProxyRuntime start(Object owner, ProxyConfig config, Platform platform, Function<String, Optional<Path>> packOf,
                              Supplier<Collection<Path>> packs) {
        return start(owner, config, platform, packOf, packs, null, null, null);
    }

    /**
     * @param registered      custom blocks already subscribed in the proxy's load phase, or null
     * @param earlyDisplays   the display bridge subscribed in the load phase with its variant holder, or null
     */
    static ProxyRuntime start(Object owner, ProxyConfig config, Platform platform, Function<String, Optional<Path>> packOf,
                              Supplier<Collection<Path>> packs, CustomBlocks registered, EarlyDisplays earlyDisplays,
                              com.siberanka.twilight.geyser.CustomSkulls registeredSkulls) {
        Logger logger = logger(platform);
        var decision = ProxyConflicts.assess(platform.dataDirectory(), platform, config.conflicts());
        GeyserTextLayoutBridge text = null;
        SessionLayouts layouts = new SessionLayouts(packOf);
        GeyserLanguageBridge language = null;
        LoadingGuard guard = null;
        try {
            if (config.textLayout() && !decision.craftEngine().surfaces()) text = GeyserTextLayoutBridge.create(owner, layouts, logger, true);
        } catch (RuntimeException | LinkageError failure) {
            platform.warn("Java text layout is unavailable for this Geyser build; custom font glyphs keep Bedrock's layout.", failure);
        }
        try {
            if (config.translations()) language = GeyserLanguageBridge.create(owner, packs, logger);
        } catch (RuntimeException | LinkageError failure) {
            platform.warn("Resource-pack translations are unavailable for this Geyser build.", failure);
        }
        try {
            guard = LoadingGuard.start(owner, config.loadingProtectionSeconds(), platform::info);
        } catch (RuntimeException | LinkageError failure) {
            platform.warn("Loading protection is unavailable for this Geyser build.", failure);
        }
        ProxyRuntime runtime = new ProxyRuntime(text, language, guard);
        try {
            if (text != null) {
                SpriteSightings sprites = runtime.spriteSightings;
                text.onSprites((session, key) -> {
                    java.util.UUID player = session.javaUuid();
                    if (player != null) platform.currentServer(player).ifPresent(server -> sprites.seen(server, key));
                });
            }
        } catch (RuntimeException | LinkageError failure) {
            platform.warn("Chat sprites cannot be reported to the servers for this Geyser build.", failure);
        }
        try {
            if (text != null && config.textLayout() && config.itemText()) {
                runtime.itemText = ItemTextBridge.create(owner, layouts, logger);
            }
        } catch (RuntimeException | LinkageError failure) {
            platform.warn("Item text is unavailable for this Geyser build.", failure);
        }
        try {
            if (text != null && config.textLayout() && config.tabNames()) {
                runtime.tabNames = TabNameBridge.create(owner, layouts, logger);
            }
        } catch (RuntimeException | LinkageError failure) {
            platform.warn("Player-list names are unavailable for this Geyser build.", failure);
        }
        runtime.networkSettings = config.network();
        if (config.network().enabled()) {
            int threads = com.siberanka.twilight.network.Threads.network(config.network().threads(), 0);
            try {
                runtime.network = com.siberanka.twilight.network.BedrockNetwork.start(owner, () -> runtime.networkSettings,
                        threads, platform::info, platform::warn);
                platform.info("Bedrock network layer active: updates of entities a Bedrock player cannot see are held"
                        + " back and limits follow each connection (" + threads + " line-of-sight thread(s)).");
            } catch (RuntimeException | LinkageError failure) {
                platform.warn("The Bedrock network layer is unavailable for this Geyser build; packets go unchanged.", failure);
            }
        }
        try {
            if (registered != null) runtime.blocks = registered;
            else if (config.customBlocks()) runtime.blocks = CustomBlocks.start(owner, packs, platform::info, platform::warn,
                    state -> CraftEngineFilter.keepBlock(decision.craftEngine(), state));
        } catch (RuntimeException | LinkageError failure) {
            platform.warn("Custom blocks are unavailable for this Geyser build; they keep the vanilla look on Bedrock.", failure);
        }
        try {
            if (registeredSkulls != null) runtime.skulls = registeredSkulls;
            else if (config.playerHeads()) runtime.skulls = com.siberanka.twilight.geyser.CustomSkulls.start(owner, packs,
                    platform::info, platform::warn);
        } catch (RuntimeException | LinkageError failure) {
            platform.warn("Player head skins are unavailable for this Geyser build; Bedrock shows Steve's head.", failure);
        }
        runtime.assessment = decision;
        for (var finding : decision.findings()) {
            if (finding.level() == com.siberanka.twilight.conflicts.Conflicts.Level.WARN) platform.warn("Conflict: " + finding.text(), null);
            else platform.info("Conflict resolved: " + finding.text());
        }
        if (config.itemDisplays() && decision.registerDisplays()) {
            try {
                SessionDisplays variants = new SessionDisplays(packOf, platform::info);
                runtime.sessionDisplays = variants;
                if (earlyDisplays != null) {
                    earlyDisplays.variants = variants;
                    runtime.displays = earlyDisplays.bridge;
                } else {
                    runtime.displays = new GeyserDisplayBridge(owner, variants, logger, true).modelBones(decision.showModelBones());
                }
                runtime.displays.frameShadowHitbox(config.frameShadowHitbox());
                runtime.displays.visibleFrameModels(config.visibleFrameModels());
                runtime.displays.scopes(session -> {
                    java.util.UUID player = session.javaUuid();
                    return player == null ? null : platform.currentServer(player)
                            .map(server -> server.toLowerCase(java.util.Locale.ROOT)).orElse(null);
                });
                DisplaySightings sightings = runtime.sightings;
                runtime.displays.onUnshown((session, keys) -> {
                    java.util.UUID player = session.javaUuid();
                    if (player != null) platform.currentServer(player).ifPresent(server -> sightings.seen(server, keys));
                });
            } catch (RuntimeException | LinkageError failure) {
                platform.warn("Item displays are unavailable for this Geyser build; furniture and model bones stay"
                        + " invisible for Bedrock players.", failure);
            }
        }
        try {
            runtime.riderNames = GeyserRiderNames.create(owner, logger);
        } catch (RuntimeException | LinkageError failure) {
            platform.warn("Java's rider name rule is unavailable for this Geyser build.", failure);
        }
        try {
            runtime.customRiptide = GeyserCustomRiptide.create(owner, logger);
        } catch (RuntimeException | LinkageError failure) {
            platform.warn("Custom trident Riptide is unavailable for this Geyser build.", failure);
        }
        try {
            runtime.wornElytra = GeyserWornElytra.createForSessions(owner, logger, packOf);
        } catch (RuntimeException | LinkageError failure) {
            platform.warn("Custom elytras stay vanilla for Bedrock viewers on this Geyser build.", failure);
        }
        return runtime;
    }

    /**
     * The display bridge subscribed in the proxy's load phase (BungeeCord forks start Geyser before this plugin
     * enables); its variants follow the sessions' packs once the runtime starts.
     */
    static final class EarlyDisplays implements GeyserDisplayBridge.Variants {
        volatile GeyserDisplayBridge.Variants variants = session -> DisplayIndex.EMPTY;
        GeyserDisplayBridge bridge;

        @Override public DisplayIndex of(GeyserSession session) {
            return variants.of(session);
        }
    }

    /** New {@code bedrock-network} settings from a reload ({@code enabled} and {@code threads} need a restart). */
    void networkSettings(com.siberanka.twilight.network.NetworkSettings settings) {
        if (settings != null) networkSettings = settings;
    }

    /** {@code /twilightproxy network}. */
    java.util.List<String> networkReport() {
        var running = network;
        return running == null ? java.util.List.of("The Bedrock network layer is not running (bedrock-network.enabled: false,"
                + " or this Geyser build cannot take it).") : running.report();
    }

    void displayScopeChanged(java.util.UUID player) {
        var bridge = displays;
        if (bridge != null && GeyserApi.api().connectionByUuid(player) instanceof GeyserSession session) {
            bridge.sessionChanged(session);
        }
    }

    /** Whether Java item displays are shown: Geyser registered the display entity with this runtime. */
    /** The runtime layers and whether each runs (the capability probe of {@code /twilightproxy diagnose}). */
    java.util.List<com.siberanka.twilight.conflicts.Diagnostics.Layer> layers() {
        var layers = new java.util.ArrayList<com.siberanka.twilight.conflicts.Diagnostics.Layer>();
        layers.add(layer("item-display bridge (furniture, model bones)", showsItemDisplays(), "item/block displays show with the servers' models",
                !assessment.registerDisplays() ? "another extension owns display entities (integrations.conflicts.display-entities)"
                        : "off (bedrock.item-displays) or unavailable for this Geyser build"));
        layers.add(layer("model bones (ModelEngine, BetterModel)", showsItemDisplays() && assessment.showModelBones(),
                "shown through the item-display bridge", !assessment.showModelBones()
                        ? "GeyserModelEngine renders them (integrations.conflicts.model-bones)" : "needs the item-display bridge"));
        layers.add(layer("Java text layout", text != null, "custom font glyphs and menu titles", assessment.craftEngine().surfaces()
                ? "CraftEngine's Geyser extension owns menus and text (integrations.conflicts.craftengine-extension)"
                : "off (bedrock.text-layout) or unavailable"));
        layers.add(layer("resource-pack translations", language != null, "Java language files for Bedrock", "off (bedrock.translations) or unavailable"));
        layers.add(layer("loading protection", guard != null, "keeps clients alive while packs load", "unavailable for this Geyser build"));
        layers.add(layer("custom blocks", blocks != null, "note block / tripwire / mushroom blocks", "off (bedrock.custom-blocks) or unavailable"));
        layers.add(layer("player head skins", skulls != null, "custom skulls", "off (bedrock.player-heads) or unavailable"));
        layers.add(layer("rider name rule", riderNames != null, "ridden mobs show no name", "unavailable for this Geyser build"));
        layers.add(layer("custom trident riptide", customRiptide != null, "custom tridents launch Bedrock players like Java", "unavailable for this Geyser build"));
        layers.add(layer("custom elytras on other players", wornElytra != null, "Java elytra models", "unavailable for this Geyser build"));
        layers.add(layer("Bedrock network layer", network != null, "held-back updates, per-connection limits", "off (bedrock-network.enabled) or unavailable"));
        return layers;
    }

    private static com.siberanka.twilight.conflicts.Diagnostics.Layer layer(String name, boolean active, String detail, String whyNot) {
        return active ? com.siberanka.twilight.conflicts.Diagnostics.Layer.on(name, detail)
                : com.siberanka.twilight.conflicts.Diagnostics.Layer.off(name, whyNot);
    }

    /** Geyser has not taken the display entity yet: it asks for entity definitions some seconds after the proxy starts. */
    boolean displaysPending() {
        GeyserDisplayBridge bridge = displays;
        return bridge != null && !bridge.registered();
    }

    boolean showsItemDisplays() {
        GeyserDisplayBridge bridge = displays;
        return bridge != null && bridge.registered();
    }

    /** Items seen in displays without a model, to report to their servers. */
    DisplaySightings sightings() {
        return sightings;
    }

    /** Chat sprites to report to their servers. */
    SpriteSightings spriteSightings() {
        return spriteSightings;
    }

    /** Reads a new pack's display variants off the event loop, before a session needs them. */
    void prepare(Path pack) {
        SessionDisplays variants = sessionDisplays;
        if (variants != null) variants.load(pack);
    }

    private volatile ProxyModels models;

    /** Links entity render mode to the item-display bridge (the bone displays of entity-mode models stay hidden) and closes it with the runtime. */
    void models(ProxyModels shown) {
        models = shown;
        GeyserDisplayBridge bridge = displays;
        if (bridge != null) bridge.entityModels(shown.bridge());
    }

    private volatile CustomBlocks blocks;
    private volatile com.siberanka.twilight.geyser.CustomSkulls skulls;

    private Sessions contentSessions;
    private java.util.List<com.siberanka.twilight.geyser.RuntimeContent.Part> registeredParts = java.util.List.of();

    void contentParts(Sessions sessions) {
        java.util.List<com.siberanka.twilight.geyser.RuntimeContent.Part> parts = new java.util.ArrayList<>();
        if (blocks != null) parts.add(blocks.content());
        if (skulls != null) parts.add(skulls.content());
        if (models != null) {
            parts.add(models.bridge().content());
            parts.add(models.content());
        }
        contentSessions = sessions;
        registeredParts = java.util.List.copyOf(parts);
        sessions.contentParts(parts);
    }

    /**
     * The servers' packs changed: their translations are read again.
     *
     * @return a description of the custom blocks when they differ from what Geyser registered at start (Geyser
     *         registers blocks only then), otherwise null
     */
    String packsChanged() {
        if (language != null) language.refresh();
        java.util.List<String> changed = new java.util.ArrayList<>();
        CustomBlocks custom = blocks;
        CustomBlocks.Merged registered = custom == null ? null : custom.registered();
        if (registered != null) {
            CustomBlocks.Merged now = custom.current();
            if (!now.hash().equals(registered.hash())) changed.add(now.blocks().size() + " custom block(s)");
        }
        var heads = skulls;
        var registeredHeads = heads == null ? null : heads.registered();
        if (registeredHeads != null) {
            var now = heads.current();
            if (!now.sameShown(registeredHeads)) changed.add(now.skins().size() + now.names().size() + " player head(s)");
        }
        return changed.isEmpty() ? null : String.join(" and ", changed);
    }

    @Override
    public void close() {
        if (contentSessions != null) contentSessions.removeContentParts(registeredParts);
        try {
            if (text != null) text.onSprites(null);
        } catch (RuntimeException ignored) {
        }
        for (AutoCloseable part : new AutoCloseable[]{network, tabNames, itemText, text, language, guard, blocks, skulls, displays, riderNames, customRiptide, wornElytra, models}) {
            if (part == null) continue;
            try {
                part.close();
            } catch (Exception ignored) {
                // Geyser is shutting down as well.
            }
        }
    }

    /** The layout of the pack each session loaded, read once per pack version (versions never change). */
    private static final class SessionLayouts implements GeyserTextLayoutBridge.LayoutSource {
        private static final GeyserTextLayoutBridge.Layout NONE = new GeyserTextLayoutBridge.Layout(null, java.util.Set.of());
        private final Function<String, Optional<Path>> packOf;
        private final Map<Path, GeyserTextLayoutBridge.Layout> layouts = new ConcurrentHashMap<>();

        SessionLayouts(Function<String, Optional<Path>> packOf) {
            this.packOf = packOf;
        }

        @Override public void refresh() {
            layouts.clear();
        }

        @Override public GeyserTextLayoutBridge.Layout layout(GeyserSession session) {
            String xuid = session.xuid();
            if (xuid == null) return null;
            Optional<Path> pack = packOf.apply(xuid);
            if (pack.isEmpty()) return null;
            GeyserTextLayoutBridge.Layout layout = layouts.get(pack.get());
            if (layout == null) {
                try {
                    layout = GeyserTextLayoutBridge.readLayout(pack.get());
                } catch (IOException | RuntimeException unreadable) {
                    layout = null;
                }
                if (layouts.size() >= MAX_CACHED) layouts.clear();
                // A pack without a layout table (a server without custom fonts) is remembered as NONE.
                if (layout == null) layout = NONE;
                layouts.put(pack.get(), layout);
            }
            return layout == NONE || layout.table() == null ? null : layout;
        }

        @Override public String describe() {
            return "the layout of each server's pack";
        }
    }

    /** The display variants of the pack each session loaded, read once per pack version (versions never change). */
    static final class SessionDisplays implements GeyserDisplayBridge.Variants {
        private final Function<String, Optional<Path>> packOf;
        private final Map<Path, DisplayIndex> variants = new ConcurrentHashMap<>();

        private final java.util.function.Consumer<String> log;
        private final java.util.concurrent.atomic.AtomicBoolean legacyReported = new java.util.concurrent.atomic.AtomicBoolean();

        SessionDisplays(Function<String, Optional<Path>> packOf) {
            this(packOf, ignored -> {});
        }

        SessionDisplays(Function<String, Optional<Path>> packOf, java.util.function.Consumer<String> log) {
            this.packOf = packOf;
            this.log = log;
        }

        @Override public DisplayIndex of(GeyserSession session) {
            String xuid = session.xuid();
            if (xuid == null || xuid.isEmpty()) return DisplayIndex.EMPTY;
            Optional<Path> pack = packOf.apply(xuid);
            return pack.isEmpty() ? DisplayIndex.EMPTY : load(pack.get());
        }

        DisplayIndex load(Path pack) {
            DisplayIndex known = variants.get(pack);
            if (known != null) return known;
            DisplayIndex read;
            try {
                read = DisplayIndex.read(pack);
                if (DisplayIndex.legacy(pack) && legacyReported.compareAndSet(false, true)) {
                    log.accept("An older Twilight pack is in use. Restart the backend to rebuild it with the default settings, "
                            + "or rebuild and deploy it manually. Restart the proxy after its packs arrive if entity definitions changed, "
                            + "then reconnect Bedrock players with the updated pack.");
                }
            } catch (IOException | RuntimeException unreadable) {
                // A malformed or hostile index shows nothing rather than wrong models.
                read = DisplayIndex.EMPTY;
            }
            if (variants.size() >= MAX_CACHED) variants.clear();
            variants.put(pack, read);
            return read;
        }
    }

    /** The bridges log through java.util.logging; this forwards to the proxy's log. */
    private static Logger logger(Platform platform) {
        return logger(platform::info, platform::warn);
    }

    static Logger logger(java.util.function.Consumer<String> info, java.util.function.BiConsumer<String, Throwable> warn) {
        Logger logger = Logger.getAnonymousLogger();
        logger.setUseParentHandlers(false);
        logger.addHandler(new Handler() {
            @Override public void publish(LogRecord record) {
                String message = record.getMessage();
                if (record.getLevel().intValue() >= Level.WARNING.intValue()) warn.accept(message, record.getThrown());
                else info.accept(message);
            }

            @Override public void flush() {
            }

            @Override public void close() {
            }
        });
        return logger;
    }
}
