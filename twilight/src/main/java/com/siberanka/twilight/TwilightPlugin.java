/*
 * Copyright (c) 2026 siberanka.
 * Licensed under the Twilight License (PolyForm Noncommercial 1.0.0 with additional terms); see LICENSE.
 */
package com.siberanka.twilight;

import com.siberanka.twilight.config.TwilightConfig;
import com.siberanka.twilight.compiler.BedrockPackCompiler;
import com.siberanka.twilight.compiler.BedrockPackCompiler.ExperimentalFeature;
import com.siberanka.twilight.compiler.BuildResult;
import com.siberanka.twilight.compiler.ConversionException;
import com.siberanka.twilight.api.TwilightApi;
import com.siberanka.twilight.api.event.TwilightBuildCompleteEvent;
import com.siberanka.twilight.api.event.TwilightDeployCompleteEvent;
import com.siberanka.twilight.api.event.TwilightOperationFailedEvent;
import com.siberanka.twilight.api.event.TwilightScanCompleteEvent;
import com.siberanka.twilight.deploy.DeploymentResult;
import com.siberanka.twilight.deploy.GeyserDeploymentService;
import com.siberanka.twilight.report.ContentReportWriter;
import com.siberanka.twilight.source.ContentInspector;
import com.siberanka.twilight.source.ContentReport;
import com.siberanka.twilight.source.ContentSource;
import com.siberanka.twilight.source.BukkitItemCollector;
import com.siberanka.twilight.source.CustomItemDescriptor;
import com.siberanka.twilight.source.SourceDiscovery;
import com.siberanka.twilight.source.SourceFingerprint;
import com.siberanka.twilight.source.WorldLayout;
import com.siberanka.twilight.logging.OperationLog;
import com.siberanka.twilight.integration.ProviderHookManager;
import com.siberanka.twilight.integration.ProviderCommandClassifier;
import com.siberanka.twilight.menu.MenuAction;
import com.siberanka.twilight.menu.SourceSettings;
import org.bukkit.Bukkit;
import org.bukkit.World;
import org.bukkit.command.CommandSender;
import org.bukkit.entity.Player;
import org.bukkit.plugin.java.JavaPlugin;
import org.bukkit.plugin.ServicePriority;
import org.bukkit.event.EventHandler;
import org.bukkit.event.Listener;
import org.bukkit.event.player.PlayerCommandPreprocessEvent;
import org.bukkit.event.server.PluginEnableEvent;
import org.bukkit.event.server.ServerCommandEvent;
import org.bukkit.event.server.ServerLoadEvent;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.AtomicMoveNotSupportedException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.List;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import java.util.logging.Level;
import java.util.stream.Collectors;

public final class TwilightPlugin extends JavaPlugin {
    private final AtomicBoolean operationRunning = new AtomicBoolean();
    private OperatorMenu operatorMenu;
    private final AtomicReference<ContentReport> lastReport = new AtomicReference<>();
    private final AtomicReference<String> lastSuccessfulInputFingerprint = new AtomicReference<>();
    // Inputs of the last automatic strict build that was rejected.
    private final AtomicReference<String> lastRejectedInputFingerprint = new AtomicReference<>();
    private final AtomicBoolean automaticBuildPending = new AtomicBoolean();
    private ExecutorService worker;
    private ServerScheduler scheduler;
    private volatile boolean magicPackSent;
    private Path serverRoot;
    private TwilightConfig config;
    private GeyserDeploymentService deployment;
    private ProviderHookManager providerHooks;
    private AutoCloseable displayBridge;
    private String entityModelStatus = "display mode (no local Geyser or configured twilight-proxy channel)";
    private com.siberanka.twilight.integration.model.EntityModelBridge entityModelBridge;
    private com.siberanka.twilight.integration.model.EntityModelRuntime entityModels;
    private com.siberanka.twilight.integration.model.ProxyModelSink proxyModels;
    /** Sends Bedrock players the pack deployed when they join; null when Geyser's start-up pack is all there is. */
    private com.siberanka.twilight.integration.pack.LivePacks livePacks;
    private com.siberanka.twilight.integration.text.GeyserTextLayoutBridge textBridge;
    private com.siberanka.twilight.integration.text.ItemTextBridge itemTextBridge;
    private com.siberanka.twilight.integration.text.TabNameBridge tabNameBridge;
    private com.siberanka.twilight.integration.world.GeyserBiomeBridge biomeBridge;
    private com.siberanka.twilight.integration.display.GeyserRiderNames riderNames;
    private com.siberanka.twilight.integration.mob.GeyserCustomRiptide customRiptide;
    private com.siberanka.twilight.integration.display.GeyserWornElytra wornElytra;
    private com.siberanka.twilight.integration.mob.MobSkinBridge mobSkins;
    private com.siberanka.twilight.integration.mob.TridentProjectileBridge tridentProjectiles;
    private com.siberanka.twilight.integration.mob.SpearComponentsBridge spearComponents;
    private com.siberanka.twilight.integration.proxy.ProxyPackChannel proxyChannel;
    /** The custom items this server shows in item displays; only they (and model bones) get display models. */
    private com.siberanka.twilight.integration.display.DisplayedItems displayedItems;
    private com.siberanka.twilight.integration.items.InventoryItems inventoryItems;
    private com.siberanka.twilight.integration.text.ChatSprites chatSprites;
    private com.siberanka.twilight.integration.heads.PlayerHeads playerHeads;
    private com.siberanka.twilight.integration.heads.PlayerSkins playerSkins;
    private com.siberanka.twilight.integration.menus.MenuAudit menuAudit;
    private volatile Object[] menuTable = {null, -1L};
    private com.siberanka.twilight.geyser.CustomSkulls customSkulls;
    /** What the twilight-proxy in front of this server shows (its item displays need the display models). */
    private volatile com.siberanka.twilight.integration.proxy.ProxyFeatures proxyFeatures;
    private com.siberanka.twilight.integration.text.GeyserLanguageBridge languageBridge;
    private com.siberanka.twilight.integration.pack.GeyserPackHosting packHosting;
    /** Why there is no {@link #packHosting}, for {@code /twilight diagnose}. */
    private volatile String packHostOff = "off (pack-host.enabled: false) or Geyser absent";
    private com.siberanka.twilight.geyser.LoadingGuard loadingGuard;
    private com.siberanka.twilight.network.BedrockNetwork bedrockNetwork;
    private volatile com.siberanka.twilight.network.NetworkSettings networkSettings =
            com.siberanka.twilight.network.NetworkSettings.DEFAULTS;
    private com.siberanka.twilight.geyser.CustomBlocks customBlocks;
    private volatile com.siberanka.twilight.update.UpdateCheck updates;
    private volatile boolean notifyUpdatePlayers = true;
    private volatile boolean runtimeRefreshEnabled = true;
    /** Null when the running Geyser offers no content refresh or the option was off at start. */
    private volatile RuntimeRefresh runtimeRefresh;
    private com.siberanka.twilight.geyser.RefreshNotice refreshNotice;
    private volatile com.siberanka.twilight.geyser.RefreshNotice.Mode runtimeRefreshPlayers = com.siberanka.twilight.geyser.RefreshNotice.Mode.NOTIFY;

    /**
     * Before any plugin enables, so before Geyser loads its folder: moves Twilight files this server does not own
     * out of its Geyser (item mappings and packs from older versions, copies or sync tools), which would otherwise
     * register items twice or send a second Twilight pack.
     */
    @Override
    public void onLoad() {
        try {
            saveDefaultConfig();
            maintainConfig();
            reloadConfig();
            startCustomBlocks();
            startPlayerHeads();
            readConflictSettings();
            if (!getConfig().getBoolean("geyser.retire-stale-files", true)) {
                checkForeignMappings(true);
                return;
            }
            Path root = getServer().getWorldContainer().toPath().toAbsolutePath().normalize();
            var service = new GeyserDeploymentService(root, getDataFolder().toPath(), TwilightConfig.read(getConfig(), root));
            for (var file : service.retireStaleFiles()) {
                getLogger().warning("Moved " + file.file() + " out of Geyser to "
                        + getDataFolder().toPath().toAbsolutePath().normalize().relativize(file.to().toAbsolutePath().normalize())
                        + ": a Twilight file this server does not own (older version, copy or sync tool) that would register"
                        + " items twice or send a second Twilight pack.");
            }
            checkForeignMappings(true);
        } catch (java.io.IOException noLocalGeyser) {
            // Geyser is not on this server (the usual proxy layout): nothing to clean up.
        } catch (RuntimeException failure) {
            getLogger().log(Level.WARNING, "Could not check Geyser for stale Twilight files", failure);
        }
    }

    // --- Conflicts with other Bedrock content tools (integrations.conflicts) ----------------------------------------

    private volatile com.siberanka.twilight.conflicts.ConflictSettings conflictSettings =
            com.siberanka.twilight.conflicts.ConflictSettings.DEFAULTS;
    private volatile com.siberanka.twilight.conflicts.Conflicts.Assessment conflictAssessment =
            com.siberanka.twilight.conflicts.Conflicts.Assessment.NONE;

    /** The build and bridge settings: the configured ones, minus the text surfaces CraftEngine's Geyser extension owns when Twilight yields to it. */
    private TwilightConfig effectiveConfig() {
        return conflictAssessment.craftEngine().surfaces() ? config.withYieldedSurfaces() : config;
    }

    /** Reads {@code integrations.conflicts}; an invalid section keeps the previous settings. */
    private void readConflictSettings() {
        try {
            conflictSettings = com.siberanka.twilight.conflicts.ConflictSettings.parse(
                    key -> getConfig().get("integrations.conflicts." + key));
        } catch (IllegalArgumentException invalid) {
            getLogger().warning(invalid.getMessage() + "; the previous conflict settings stay.");
        }
    }

    private Path geyserFolderOrNull() {
        try {
            return deployment == null ? new GeyserDeploymentService(serverRoot != null ? serverRoot
                    : getServer().getWorldContainer().toPath().toAbsolutePath().normalize(), getDataFolder().toPath(),
                    TwilightConfig.read(getConfig(), getServer().getWorldContainer().toPath().toAbsolutePath().normalize()))
                    .resolveGeyserDirectory() : deployment.resolveGeyserDirectory();
        } catch (java.io.IOException | RuntimeException noLocalGeyser) {
            return null;
        }
    }

    /** The remembered statement of a proxy only matters while this server is set up to sit behind one. */
    private boolean behindProxy() {
        java.io.File plugins = getDataFolder().getAbsoluteFile().getParentFile();
        java.io.File root = plugins == null ? null : plugins.getParentFile();
        return root == null || com.siberanka.twilight.integration.proxy.ProxyForwarding.behindProxy(root.toPath());
    }

    /** What twilight-proxy in front of this server announced: its version code and whether it shows item displays. */
    private com.siberanka.twilight.conflicts.Environment conflictEnvironment() {
        var features = proxyFeatures();
        long now = System.currentTimeMillis();
        return com.siberanka.twilight.integration.ConflictProbe.environment(getServer(), geyserFolderOrNull(),
                features == null ? 0 : features.proxyVersionCode(now), features != null && features.itemDisplays(now) && behindProxy(),
                features != null && features.craftEngineExtension(now) && behindProxy());
    }

    /**
     * Looks for mapping files of other tools that map what Twilight maps, and for packs with Twilight's pack id.
     * In the load phase (before Geyser reads its folder) {@code foreign-mappings: retire} moves such files out.
     */
    private java.util.List<com.siberanka.twilight.conflicts.Conflicts.Finding> checkForeignMappings(boolean loadPhase) {
        Path folder = geyserFolderOrNull();
        if (folder == null) return java.util.List.of();
        try {
            var result = com.siberanka.twilight.conflicts.MappingOverlaps.scan(folder, conflictSettings);
            if (loadPhase && conflictSettings.foreignMappings() == com.siberanka.twilight.conflicts.ConflictSettings.Foreign.RETIRE) {
                for (String moved : com.siberanka.twilight.conflicts.MappingOverlaps.retire(folder, result.overlaps(),
                        getDataFolder().toPath().resolve("retired"))) {
                    getLogger().warning("Moved " + moved + ": another tool's mapping file that overlapped Twilight's mappings.");
                }
            } else if (loadPhase) {
                for (var finding : result.findings()) getLogger().warning("Conflict: " + finding.text());
            }
            return result.findings();
        } catch (java.io.IOException | RuntimeException failure) {
            getLogger().log(Level.WARNING, "Could not check Geyser's folders for other tools' mappings", failure);
            return java.util.List.of();
        }
    }

    /** Decides who shows what (model bones, display entities) and logs each conflict once, with the setting that changes it. */
    private void resolveConflicts() {
        var environment = conflictEnvironment();
        var assessment = com.siberanka.twilight.conflicts.Conflicts.assess(environment, conflictSettings);
        conflictAssessment = assessment;
        for (var finding : assessment.findings()) {
            if (finding.level() == com.siberanka.twilight.conflicts.Conflicts.Level.WARN) getLogger().warning("Conflict: " + finding.text());
            else getLogger().info("Conflict resolved: " + finding.text());
        }
        var mismatch = com.siberanka.twilight.conflicts.Conflicts.versionMismatch(
                com.siberanka.twilight.conflicts.Environment.versionCode(getDescription().getVersion()), environment.peerVersionCode(), false);
        if (mismatch != null) getLogger().warning("Conflict: " + mismatch.text());
    }

    /** {@code /twilight diagnose}: the capability probe (which layers run, and why not) and every conflict finding. */
    void diagnose(CommandSender sender) {
        var environment = conflictEnvironment();
        var assessment = com.siberanka.twilight.conflicts.Conflicts.assess(environment, conflictSettings);
        java.util.List<com.siberanka.twilight.conflicts.Conflicts.Finding> extra = new java.util.ArrayList<>(
                com.siberanka.twilight.conflicts.Diagnostics.geyserFacts(environment, geyserFolderOrNull()));
        extra.addAll(checkForeignMappings(false));
        var mismatch = com.siberanka.twilight.conflicts.Conflicts.versionMismatch(
                com.siberanka.twilight.conflicts.Environment.versionCode(getDescription().getVersion()), environment.peerVersionCode(), false);
        if (mismatch != null) extra.add(mismatch);
        var lines = com.siberanka.twilight.conflicts.Diagnostics.render("Twilight " + getDescription().getVersion() + " diagnostics",
                environment, assessment, layers(environment), extra, conflictSettings);
        if (localGeyserEnabled()) {
            RuntimeRefresh refresh = runtimeRefresh;
            lines.add("Runtime content refresh: " + (!runtimeRefreshEnabled ? "off" : refresh == null ? "not offered by this Geyser" : refresh.status()));
        }
        if (entityModels != null) lines.addAll(entityModels.report());
        if (proxyModels != null) lines.addAll(proxyModels.report());
        if (entityModels == null && proxyModels == null) {
            lines.add("Entity models: " + (config.modelsRender().equals("display")
                    ? "display mode (models.render: display)" : entityModelStatus));
        }
        for (String line : lines) send(sender, line);
        try {
            Path report = getDataFolder().toPath().resolve("reports/diagnostics.txt");
            java.nio.file.Files.createDirectories(report.getParent());
            java.nio.file.Files.write(report, lines, java.nio.charset.StandardCharsets.UTF_8);
            send(sender, "Saved to plugins/Twilight/reports/diagnostics.txt");
        } catch (java.io.IOException failure) {
            send(sender, "The report could not be saved: " + failure.getMessage());
        }
    }

    /**
     * Entity render mode (models.render auto or entity): ModelEngine and BetterModel models of the served pack
     * that converted fully are shown to Bedrock players as one animated entity. The bridge subscribes now (Geyser defines
     * its entities when it starts); the state reader starts once Geyser is up.
     */
    private void startEntityModels() {
        try {
            var live = livePacks;
            boolean renderEntities = !config.modelsRender().equals("display") && live != null && live.tracksEntityPacks()
                    && (!com.siberanka.twilight.integration.model.EntityModelRuntime.isFolia()
                        || displayBridge instanceof com.siberanka.twilight.integration.display.GeyserDisplayBridge);
            var catalog = renderEntities ? live.startupModels().forProviders(this::entityProviderEnabled)
                    : com.siberanka.twilight.integration.model.EntityModelCatalog.EMPTY;
            entityModelStatus = "waiting for local Geyser entity definitions";
            boolean strict = config.modelsRender().equals("entity");
            boolean waitForDeployment = config.autoBuildOnStartup() && config.deployAfterBuild() && config.sendPackToBedrock();
            scheduler.delayed(() -> {
                if (entityModelBridge == null) return;
                if (!entityModelBridge.defined()) entityModelBridge.reuseRegisteredDefinitions();
                if (!entityModelBridge.defined()) {
                    entityModelStatus = "display mode (Geyser registered no model definitions)";
                }
                entityModels = new com.siberanka.twilight.integration.model.EntityModelRuntime(this, entityModelBridge, strict)
                        .availableModels(model -> renderEntities && live.hasCurrentModel(model, waitForDeployment));
                if (entityModels.start()) {
                    getLogger().info("Entity models: active through local Geyser.");
                } else {
                    entityModels = null;
                    entityModelBridge.close();
                    entityModelBridge = null;
                    if (displayBridge instanceof com.siberanka.twilight.integration.display.GeyserDisplayBridge display) display.entityModels(null);
                    entityModelStatus = "display mode (entity scheduling failed)";
                }
            }, 100L);
            entityModelBridge = new com.siberanka.twilight.integration.model.EntityModelBridge(this, catalog, getLogger(),
                    new com.siberanka.twilight.integration.model.EntityModelBridge.Scoping() {
                        @Override public String scope(org.geysermc.geyser.api.connection.GeyserConnection connection) {
                            return com.siberanka.twilight.integration.model.EntityModelBridge.LOCAL;
                        }

                        @Override public boolean usable(org.geysermc.geyser.api.connection.GeyserConnection connection, String id) {
                            var bridge = entityModelBridge;
                            return renderEntities && bridge != null && live.hasModel(connection, bridge.model(connection, id));
                        }
                    }, runtimeRefresh == null ? null : refreshedModels(renderEntities, catalog));
            if (displayBridge instanceof com.siberanka.twilight.integration.display.GeyserDisplayBridge display) display.entityModels(entityModelBridge);
        } catch (Exception | LinkageError failure) {
            entityModelStatus = "display mode (local Geyser integration could not start)";
            getLogger().log(Level.WARNING, "Entity models are unavailable; models stay in display mode.", failure);
        }
    }

    /** The models Geyser is given: those of the pack it starts with, then those of the pack deployed before a refresh. */
    private java.util.function.Supplier<com.siberanka.twilight.integration.model.EntityModelCatalog> refreshedModels(boolean renderEntities,
            com.siberanka.twilight.integration.model.EntityModelCatalog startup) {
        var started = new java.util.concurrent.atomic.AtomicBoolean();
        return () -> {
            if (!renderEntities || started.compareAndSet(false, true)) return startup;
            try {
                return com.siberanka.twilight.integration.model.EntityModelCatalog.read(servedPack())
                        .forProviders(this::entityProviderEnabled);
            } catch (java.io.IOException unreadable) {
                throw new java.io.UncheckedIOException(unreadable);
            }
        };
    }

    /** Magic draws its wand GUI only for players who confirmed its pack; for Bedrock players it is part of Twilight's pack. */
    private void confirmMagicPack(org.bukkit.entity.Player player) {
        var magic = getServer().getPluginManager().getPlugin("Magic");
        if (!magicPackSent || magic == null || !magic.isEnabled() || !player.isOnline() || !bedrockPlayer(player)) return;
        try {
            com.siberanka.twilight.integration.pack.MagicPack.confirm(magic, player);
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unsupported) {
            magicPackSent = false;
            getLogger().warning("This Magic version does not accept Bedrock players' resource pack state (" + rootMessage(unsupported)
                    + "). Set assume_resource_pack_downloaded: true in Magic's config.yml to show its wand GUI on Bedrock.");
        }
    }

    /** With Geyser on a proxy, Floodgate's player ids have no upper half. */
    private boolean bedrockPlayer(org.bukkit.entity.Player player) {
        return localGeyserEnabled() ? org.geysermc.geyser.api.GeyserApi.api().connectionByUuid(player.getUniqueId()) != null
                : player.getUniqueId().getMostSignificantBits() == 0L;
    }

    /** The pack Magic sends Java players; read on the server thread, downloaded by the build. */
    private com.siberanka.twilight.integration.pack.MagicPack.Address magicPackAddress(OperationLog operationLog) {
        var none = com.siberanka.twilight.integration.pack.MagicPack.Address.NONE;
        String mode = config.sourceMode(com.siberanka.twilight.integration.pack.MagicPack.PROVIDER);
        if (!config.autoDiscoverSources() || mode.equals("off") || mode.equals("contents")) return none;
        var magic = getServer().getPluginManager().getPlugin("Magic");
        if (magic == null || !magic.isEnabled()) return none;
        try {
            var address = com.siberanka.twilight.integration.pack.MagicPack.address(magic, getServer().getResourcePack());
            magicPackSent = address.sends();
            operationLog.info("magic-pack", address);
            return address;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError unsupported) {
            operationLog.warn("magic-pack", "This Magic version does not tell its resource pack address: " + rootMessage(unsupported)
                    + ". Add the pack's file to sources.additional.");
            return none;
        }
    }

    private boolean entityProviderEnabled(String provider) {
        return !config.sourceMode(provider).equals("off");
    }

    /**
     * Entity render mode when Geyser runs on the proxy (no Geyser here, twilight-proxy shares a secret): the state goes to the proxy
     * over the signed channel; the proxy decides per Bedrock viewer and falls back to display mode for anything it cannot show.
     */
    private void startProxyEntityModels() {
        if (proxyChannel == null || localGeyserEnabled()) return;
        try {
            boolean renderEntities = !config.modelsRender().equals("display");
            var catalog = renderEntities ? exportedEntityModels()
                    : com.siberanka.twilight.integration.model.EntityModelCatalog.EMPTY;
            var channel = proxyChannel;
            var sink = new com.siberanka.twilight.integration.model.ProxyModelSink(catalog,
                    body -> channel.sendModelState(body, proxyModels == null ? java.util.Set.of() : proxyModels.viewers()), System::currentTimeMillis);
            boolean strict = config.modelsRender().equals("entity");
            scheduler.delayed(() -> {
                if (proxyModels != sink) return;
                entityModels = new com.siberanka.twilight.integration.model.EntityModelRuntime(this, sink, strict)
                        .availableModels(model -> renderEntities)
                        .trackingTransport(channel::sendModelStateTo).viewers(() -> {
                    var found = new java.util.ArrayList<org.bukkit.entity.Player>();
                    for (java.util.UUID id : sink.viewers()) {
                        var player = getServer().getPlayer(id);
                        if (player != null) found.add(player);
                    }
                    return found;
                });
                if (entityModels.start()) {
                    getLogger().info(sink.report().getFirst());
                } else {
                    entityModels = null;
                    proxyModels = null;
                    channel.onViewers(ignored -> {});
                    channel.onModelReady(ignored -> {});
                    channel.onViewerQuit(ignored -> {});
                    entityModelStatus = "display mode (entity scheduling failed)";
                }
            }, 100L);
            proxyModels = sink;
            channel.onViewers(sink::viewers);
            channel.onModelReady(sink::ready);
            channel.onViewerQuit(sink::forgetViewer);
        } catch (Exception | LinkageError failure) {
            entityModelStatus = "display mode (twilight-proxy integration could not start)";
            getLogger().log(Level.WARNING, "Entity models over twilight-proxy are unavailable; models stay in display mode.", failure);
        }
    }

    private com.siberanka.twilight.integration.model.EntityModelCatalog exportedEntityModels() {
        try {
            return com.siberanka.twilight.integration.model.EntityModelCatalog.read(servedPack())
                    .forProviders(this::entityProviderEnabled);
        } catch (java.io.IOException failure) {
            getLogger().warning("Entity models: could not read the exported pack: " + failure.getMessage());
            return com.siberanka.twilight.integration.model.EntityModelCatalog.EMPTY;
        }
    }

    /** The runtime layers and whether each runs on this server. */
    private java.util.List<com.siberanka.twilight.conflicts.Diagnostics.Layer> layers(com.siberanka.twilight.conflicts.Environment environment) {
        var layers = new java.util.ArrayList<com.siberanka.twilight.conflicts.Diagnostics.Layer>();
        boolean geyser = environment.geyserHere();
        String none = geyser ? "failed to start; see the log" : "Geyser is not on this server (a proxy's Geyser uses twilight-proxy)";
        layers.add(layer("pack compiler", true, "builds the Bedrock pack and Geyser mappings", ""));
        layers.add(layer("live pack delivery", livePacks != null, "players get the newest pack on join",
                !geyser ? none : config != null && !config.sendPackToBedrock() ? "geyser.send-pack-to-bedrock is false" : "Geyser loads the pack at its start only"));
        boolean bridge = displayBridge instanceof com.siberanka.twilight.integration.display.GeyserDisplayBridge shown && shown.registered();
        layers.add(layer("item-display bridge (furniture, model bones)", bridge, "item/block displays show with the pack's models",
                !geyser ? none : !conflictAssessment.registerDisplays() ? "another extension owns display entities (integrations.conflicts.display-entities)"
                        : "not registered (no display models in the pack yet, or another translator owns item_display)"));
        layers.add(layer("model bones (ModelEngine, BetterModel)", bridge && conflictAssessment.showModelBones(),
                "shown through the item-display bridge", !conflictAssessment.showModelBones()
                        ? "GeyserModelEngine renders them (integrations.conflicts.model-bones)" : "needs the item-display bridge"));
        layers.add(layer("resource-pack translations", languageBridge != null, "Java language files for Bedrock", geyser ? "off or unavailable" : none));
        layers.add(layer("Java text layout", textBridge != null, "custom font glyphs and menu titles", geyser ? "off (ui.java-text-layout) or unavailable" : none));
        layers.add(layer("custom biomes", biomeBridge != null, "exact biome looks", geyser ? "off (geyser.bedrock-biome-matching) or unavailable" : none));
        layers.add(layer("custom elytras on other players", wornElytra != null, "Java elytra models", geyser ? "unavailable for this Geyser build" : none));
        layers.add(layer("rider name rule", riderNames != null, "ridden mobs show no name, as on Java", geyser ? "unavailable for this Geyser build" : none));
        layers.add(layer("custom trident riptide", customRiptide != null, "custom tridents launch Bedrock players like Java", geyser ? "unavailable for this Geyser build" : none));
        layers.add(layer("loading protection", loadingGuard != null, "keeps clients alive while packs load", geyser ? "off or unavailable" : none));
        layers.add(layer("custom blocks", customBlocks != null, "note block / tripwire / mushroom blocks", geyser ? "off (geyser.custom-blocks) or unavailable" : none));
        layers.add(layer("Bedrock network layer", bedrockNetwork != null, "held-back updates, per-connection limits", geyser ? "off (bedrock-network.enabled) or unavailable" : none));
        layers.add(layer("pack hosting", packHosting != null, "Twilight's own pack download host", packHostOff));
        layers.add(layer("twilight-proxy pack sharing", proxyChannel != null, "pack shared with the proxy's Geyser",
                getConfig().getBoolean("proxy.share-pack", true) ? "no proxy secret, Velocity forwarding secret or BungeeGuard token found" : "proxy.share-pack is false"));
        return layers;
    }

    private static com.siberanka.twilight.conflicts.Diagnostics.Layer layer(String name, boolean active, String detail, String whyNot) {
        return active ? com.siberanka.twilight.conflicts.Diagnostics.Layer.on(name, detail)
                : com.siberanka.twilight.conflicts.Diagnostics.Layer.off(name, whyNot);
    }

    /**
     * Geyser-Spigot registers custom blocks and items when it enables, right after this load phase: the blocks of
     * the deployed pack are handed to it then (a build that changes them needs a restart, like items).
     */
    /** {@code geyser.player-heads}: player heads show their skins on Bedrock (Geyser custom skulls). */
    private boolean playerHeadsEnabled() {
        return getConfig().getBoolean("geyser.player-heads", true);
    }

    /** Hands the deployed pack's player heads to Geyser-Spigot, which registers skulls when it enables. */
    private void startPlayerHeads() {
        if (!playerHeadsEnabled() || getServer().getPluginManager().getPlugin("Geyser-Spigot") == null) return;
        try {
            Path root = getServer().getWorldContainer().toPath().toAbsolutePath().normalize();
            TwilightConfig settings = TwilightConfig.read(getConfig(), root);
            Path pack;
            try {
                pack = settings.sendPackToBedrock()
                        ? new GeyserDeploymentService(root, getDataFolder().toPath(), settings).resolveGeyserDirectory().resolve("packs/twilight.zip")
                        : getDataFolder().toPath().resolve(com.siberanka.twilight.deploy.PackExport.PACK);
            } catch (java.io.IOException noFolder) {
                pack = getDataFolder().toPath().resolve(com.siberanka.twilight.deploy.PackExport.PACK);
            }
            Path served = pack;
            customSkulls = com.siberanka.twilight.geyser.CustomSkulls.start(this, () -> java.util.List.of(served),
                    getLogger()::info, (message, failure) -> getLogger().log(Level.WARNING, message, failure));
        } catch (RuntimeException | LinkageError failure) {
            getLogger().log(Level.WARNING, "Player head skins are unavailable for this Geyser build; Bedrock shows Steve's head.", failure);
        }
    }

    /**
     * Learns the player heads this server shows and reads the ones its plugins' configurations name (off the server
     * thread, a little after start so that HeadDatabase has loaded); new heads go into the next build.
     */
    private void startHeadLearning() {
        if (!playerHeadsEnabled()) return;
        try {
            playerHeads = com.siberanka.twilight.integration.heads.PlayerHeads.start(this, getDataFolder().toPath().resolve("player-heads.txt"));
            if (playerSkins == null && getConfig().getInt("geyser.player-head-skins-of-players", 1024) > 0) {
                playerSkins = com.siberanka.twilight.integration.heads.PlayerSkins.start(this,
                        getDataFolder().toPath().resolve("player-skins.txt"));
            }
            playerHeads.onNew(added -> {
                if (itemDisplayModels() || localGeyserEnabled()
                        || proxyChannel != null) scheduleBuild(added.size() + " new player head(s)", 1200L);
            });
            var tracked = playerHeads;
            scheduler.delayed(() -> CompletableFuture.runAsync(() -> {
                if (!isEnabled()) return;
                try {
                    var found = com.siberanka.twilight.integration.heads.HeadSources.scan(getDataFolder().toPath().getParent(),
                            this::headDatabase);
                    if (!isEnabled()) return;
                    tracked.report(com.siberanka.twilight.integration.heads.HeadSources.heads(found));
                    getLogger().info("Player heads in plugin configurations: " + found.skins().size() + " skin(s), "
                            + found.names().size() + " player name(s), " + found.headDatabase().size()
                            + " HeadDatabase id(s) in " + found.files() + " file(s).");
                } catch (java.io.IOException | RuntimeException | LinkageError failure) {
                    // A server that stops during the scan closes the plugin's class loader: nothing is left to report.
                    if (isEnabled()) getLogger().log(Level.WARNING, "Could not read the plugins' configurations for player heads", failure);
                }
            }, worker), 200L);
        } catch (RuntimeException | LinkageError failure) {
            getLogger().log(Level.WARNING, "Could not watch player heads; Bedrock keeps Steve's head for heads it has not seen.", failure);
        }
    }

    /** The Base64 profile HeadDatabase stores for an id, or null without HeadDatabase. */
    private String headDatabase(String id) {
        try {
            Class<?> api = Class.forName("me.arcaniax.hdb.api.HeadDatabaseAPI");
            Object instance = api.getConstructor().newInstance();
            Object value = api.getMethod("getBase64", String.class).invoke(instance, id);
            return value instanceof String text ? text : null;
        } catch (ReflectiveOperationException | RuntimeException | LinkageError absent) {
            return null;
        }
    }

    private void startCustomBlocks() {
        if (!getConfig().getBoolean("geyser.custom-blocks", true)) return;
        if (getServer().getPluginManager().getPlugin("Geyser-Spigot") == null) return;
        try {
            Path root = getServer().getWorldContainer().toPath().toAbsolutePath().normalize();
            TwilightConfig settings = TwilightConfig.read(getConfig(), root);
            var service = new GeyserDeploymentService(root, getDataFolder().toPath(), settings);
            Path pack;
            try {
                pack = settings.sendPackToBedrock() ? service.resolveGeyserDirectory().resolve("packs/twilight.zip")
                        : getDataFolder().toPath().resolve(com.siberanka.twilight.deploy.PackExport.PACK);
            } catch (java.io.IOException noFolder) {
                pack = getDataFolder().toPath().resolve(com.siberanka.twilight.deploy.PackExport.PACK);
            }
            Path served = pack;
            customBlocks = com.siberanka.twilight.geyser.CustomBlocks.start(this, () -> java.util.List.of(served),
                    getLogger()::info, (message, failure) -> getLogger().log(Level.WARNING, message, failure));
        } catch (RuntimeException | LinkageError failure) {
            getLogger().log(Level.WARNING, "Custom blocks are unavailable for this Geyser build; they keep the vanilla look on Bedrock.", failure);
        }
    }

    @Override
    public void onEnable() {
        saveDefaultConfig();
        serverRoot = getServer().getWorldContainer().toPath().toAbsolutePath().normalize();
        scheduler = new ServerScheduler(this);
        worker = Executors.newSingleThreadExecutor(runnable -> {
            Thread thread = new Thread(runnable, "Twilight-Worker");
            thread.setDaemon(true);
            return thread;
        });
        loadServices();
        String mojangNotice = mojangMaterialNotice(enabledMojangMaterialSwitches());
        if (mojangNotice != null) getLogger().info(mojangNotice);
        for (ExperimentalFeature feature : ExperimentalFeature.NOT_IN_RELEASE) {
            if (getConfig().getBoolean(feature.configKey(), false)) {
                getLogger().info(withheldFeatureNotice(feature));
            }
        }
        readConflictSettings();
        resolveConflicts();
        if (localGeyserEnabled()) {
            findRuntimeRefresh();
            if (config.sendPackToBedrock()) {
                try {
                    if (com.siberanka.twilight.integration.display.DisplayIndex.legacy(servedPack())) {
                        if (config.autoBuildOnStartup()) {
                            getLogger().info("The deployed Twilight pack uses an older display contract; the build after this start replaces it. "
                                    + "Bedrock players see model bones in the old pack only after that build and a reconnect.");
                        } else {
                            getLogger().warning("The deployed Twilight pack uses an older display contract. Restart with automatic pack building enabled, "
                                    + "or rebuild and deploy it manually, then reconnect Bedrock players with the updated pack.");
                        }
                    }
                    livePacks = com.siberanka.twilight.integration.pack.LivePacks.start(this, servedPack(),
                            getDataFolder().toPath().resolve("live-packs"), getLogger());
                    deployment.liveDisplayVariants(true);
                } catch (Exception | LinkageError failure) {
                    getLogger().log(Level.WARNING, "Bedrock players get the Twilight pack Geyser loaded at its start; "
                            + "a new build reaches them after Geyser reloads.", failure);
                }
            } else if (!config.modelsRender().equals("display")) {
                try {
                    livePacks = com.siberanka.twilight.integration.pack.LivePacks.start(this, servedPack(),
                            getDataFolder().toPath().resolve("live-packs"), getLogger());
                } catch (Exception | LinkageError failure) {
                    getLogger().log(Level.WARNING, "Could not track the Twilight pack offered by Geyser.", failure);
                }
            }
            try {
                var live = livePacks;
                if (conflictAssessment.registerDisplays()) {
                    var created = live == null
                            ? com.siberanka.twilight.integration.display.GeyserDisplayBridge.forPack(this, servedPack(),
                                    getLogger(), itemDisplayModels())
                            : new com.siberanka.twilight.integration.display.GeyserDisplayBridge(this, live::index, getLogger(),
                                    itemDisplayModels() || !live.index(null).isEmpty());
                    displayBridge = created.modelBones(conflictAssessment.showModelBones())
                            .frameShadowHitbox(getConfig().getBoolean("geyser.frame-shadow-hitbox", true))
                            .visibleFrameModels(getConfig().getBoolean("geyser.visible-frame-models", true));
                }
            } catch (Exception | LinkageError failure) {
                getLogger().log(Level.SEVERE, "Live item-display bridge is unavailable; model animation parity is not supported.", failure);
            }
            startEntityModels();
            if (config.javaTranslations()) {
                try {
                    languageBridge = com.siberanka.twilight.integration.text.GeyserLanguageBridge.create(this,
                            servedPack(), getLogger());
                } catch (Exception | LinkageError failure) {
                    getLogger().log(Level.WARNING, "Resource-pack translations are unavailable for this Geyser build.", failure);
                }
            }
            try {
                riderNames = com.siberanka.twilight.integration.display.GeyserRiderNames.create(this, getLogger());
            } catch (Exception | LinkageError failure) {
                getLogger().log(Level.WARNING, "Java's rider name rule is unavailable for this Geyser build.", failure);
            }
            try {
                customRiptide = com.siberanka.twilight.integration.mob.GeyserCustomRiptide.create(this, getLogger());
            } catch (Exception | LinkageError failure) {
                getLogger().log(Level.WARNING, "Custom trident Riptide is unavailable for this Geyser build.", failure);
            }
            try {
                wornElytra = com.siberanka.twilight.integration.display.GeyserWornElytra.create(this, getLogger(), ownElytraWings());
            } catch (Exception | LinkageError failure) {
                getLogger().log(Level.WARNING, "Custom elytras on other players are unavailable for this Geyser build.", failure);
            }
            if (nativeMobSkinsEnabled()) {
                try {
                    mobSkins = com.siberanka.twilight.integration.mob.MobSkinBridge.start(this, servedPack(), runtimeRefresh != null);
                } catch (Exception | LinkageError failure) {
                    getLogger().log(Level.WARNING, "Native mob skin selection unavailable for this Geyser build.", failure);
                }
            }
            if ((nativeMobSkinsEnabled() || experimental(ExperimentalFeature.TRIDENT_PROJECTILES))
                    && java.nio.file.Files.notExists(servedPack())) {
                getLogger().info("No deployed Twilight pack yet; custom mob and projectile catalogs will be available after conversion and restart.");
            }
            if (experimental(ExperimentalFeature.HELD_WEAPONS)) {
                try {
                    spearComponents = com.siberanka.twilight.integration.mob.SpearComponentsBridge.start(this);
                } catch (Exception | LinkageError failure) {
                    getLogger().log(Level.WARNING, "Native custom spear use components unavailable.", failure);
                }
            }
            if (experimental(ExperimentalFeature.TRIDENT_PROJECTILES)) {
                try {
                    tridentProjectiles = com.siberanka.twilight.integration.mob.TridentProjectileBridge.start(this, servedPack(), runtimeRefresh != null);
                } catch (Exception | LinkageError failure) {
                    getLogger().log(Level.WARNING, "Custom trident projectile rendering unavailable.", failure);
                }
            }
            if (config.bedrockBiomeMatching()) {
                try {
                    var resender = new com.siberanka.twilight.integration.world.ChunkResender(this);
                    biomeBridge = com.siberanka.twilight.integration.world.GeyserBiomeBridge.create(this,
                            servedPack(), getLogger(), resender::request,
                            experimental(ExperimentalFeature.VANILLA_BIOME_OVERRIDES));
                } catch (Exception | LinkageError failure) {
                    getLogger().log(Level.WARNING, "Custom biome matching is unavailable for this Geyser build.", failure);
                }
            }
            addRuntimeRefreshParts();
            startPackHost();
            startBedrockNetwork();
            warnConnectionGuards();
            try {
                loadingGuard = com.siberanka.twilight.geyser.LoadingGuard.start(this,
                        getConfig().getInt("geyser.loading-protection-seconds", 300), getLogger()::info);
            } catch (Exception | LinkageError failure) {
                getLogger().log(Level.WARNING, "Loading protection is unavailable for this Geyser build.", failure);
            }
            if (effectiveConfig().javaTextLayout()) {
                try {
                    var layouts = livePacks == null
                            ? com.siberanka.twilight.integration.text.GeyserTextLayoutBridge.servedPack(servedPack())
                            : livePacks.layouts();
                    textBridge = com.siberanka.twilight.integration.text.GeyserTextLayoutBridge.create(this,
                            layouts, getLogger(), effectiveConfig().javaTextSurfaces());
                    if (getConfig().getBoolean("ui.java-item-text", false)) {
                        itemTextBridge = com.siberanka.twilight.integration.text.ItemTextBridge.create(this, layouts, getLogger());
                    }
                    if (getConfig().getBoolean("ui.java-tab-names", false)) {
                        tabNameBridge = com.siberanka.twilight.integration.text.TabNameBridge.create(this, layouts, getLogger());
                    }
                } catch (Exception | LinkageError failure) {
                    getLogger().log(Level.SEVERE, "Java text layout is unavailable; Bedrock chest titles of a pack "
                            + "built with the layout will be misplaced. Rebuild with ui.java-text-layout: false.", failure);
                }
            }
        }

        if (getConfig().getBoolean("proxy.share-pack", true)) {
            try {
                proxyChannel = com.siberanka.twilight.integration.proxy.ProxyPackChannel.start(this, scheduler::delayed,
                        getDataFolder().toPath().resolve(com.siberanka.twilight.deploy.PackExport.PACK),
                        getConfig().getString("proxy.secret", ""), worker, getDataFolder().toPath().resolve("cache/proxy-pack"));
                if (proxyChannel != null) {
                    proxyChannel.prepareLater();
                    proxyChannel.onCapabilities(this::proxyCapabilities);
                    proxyChannel.onDisplayed(keys -> {
                        var items = displayedItems;
                        if (items != null) items.report(keys);
                    });
                    proxyChannel.onSprites(keys -> {
                        var sprites = chatSprites;
                        if (sprites != null) keys.forEach(sprites::record);
                    });
                }
            } catch (RuntimeException | LinkageError failure) {
                getLogger().log(Level.WARNING, "twilight-proxy pack sharing is unavailable.", failure);
            }
        }

        startProxyEntityModels();

        TwilightCommand command = new TwilightCommand(this);
        var registered = getCommand("twilight");
        if (registered == null) throw new IllegalStateException("Twilight command is missing from plugin.yml");
        registered.setExecutor(command);
        registered.setTabCompleter(command);
        getServer().getServicesManager().register(TwilightApi.class, new Api(), this, ServicePriority.Normal);
        providerHooks = new ProviderHookManager(this, reason -> {
            String provider = reason.substring(0, Math.max(0, reason.indexOf(':')));
            if (packPending.contains(provider)) {
                // Its other events (items loaded) come before the pack exists; the pack event builds.
                if (!reason.contains("PackGenerated")) return;
                packPending.remove(provider);
            }
            scheduleProviderBuild(reason, config.startupDelayTicks());
        });
        getServer().getPluginManager().registerEvents(new AutomationListener(), this);
        operatorMenu = new OperatorMenu(this);
        getServer().getPluginManager().registerEvents(operatorMenu, this);
        for (org.bukkit.plugin.Plugin installed : getServer().getPluginManager().getPlugins()) providerHooks.register(installed);
        configureUpdates();

        getLogger().info("Twilight server-side content compiler enabled. Vanilla overrides: " + config.vanillaOverride());
        if (getServer().getPluginManager().getPlugin("Geyser-Spigot") != null && !localGeyserEnabled()) {
            getLogger().warning("Geyser-Spigot is installed but did not start (see its errors above, usually a server version it "
                    + "does not support yet). Twilight keeps building the Bedrock pack without a local Geyser until Geyser starts.");
        } else if (!localGeyserEnabled()) {
            getLogger().info(geyserElsewhere());
        }
        if (!"DEFINITION".toLowerCase(java.util.Locale.getDefault()).equals("definition")) {
            getLogger().warning("This JVM locale can break Geyser custom-item enum parsing. If Geyser rejects definition mappings, "
                    + "restart with -Duser.language=en -Duser.country=US; keep the generated mapping names unchanged.");
        }
        if (getConfig().getBoolean("ui.java-chat-sprites", false)) {
            if (playerSkins == null) {
                playerSkins = com.siberanka.twilight.integration.heads.PlayerSkins.start(this,
                        getDataFolder().toPath().resolve("player-skins.txt"));
            }
            if (!effectiveConfig().javaTextLayout()) {
                getLogger().warning("ui.java-chat-sprites needs ui.java-text-layout to be enabled.");
            }
            chatSprites = com.siberanka.twilight.integration.text.ChatSprites.start(getLogger(),
                    getDataFolder().toPath().resolve("chat-sprites.txt"));
            chatSprites.onNew(key -> scheduler.execute(() -> scheduleBuild("a new chat sprite was seen", 1200L)));
        }
        if (getConfig().getBoolean("geyser.learn-inventory-items", false)) {
            inventoryItems = com.siberanka.twilight.integration.items.InventoryItems.start(this,
                    getDataFolder().toPath().resolve("inventory-items.txt"));
            inventoryItems.onNew(key -> scheduler.execute(() ->
                    scheduleBuild("a new custom item was seen in a player inventory", 1200L)));
        }
        try {
            displayedItems = com.siberanka.twilight.integration.display.DisplayedItems.start(this,
                    getDataFolder().toPath().resolve("displayed-items.txt"), getConfig().getBoolean("geyser.visible-frame-models", true));
            displayedItems.onNew(this::newDisplayedItems);
            startHeadLearning();
            menuAudit = com.siberanka.twilight.integration.menus.MenuAudit.start(this,
                    getDataFolder().toPath().resolve("reports/menus.json"), this::servedLayoutTable);
            var tracked = displayedItems;
            if (displayBridge instanceof com.siberanka.twilight.integration.display.GeyserDisplayBridge bridge) {
                bridge.onUnshown((session, keys) -> tracked.report(keys));
            }
            scheduler.delayed(displayedItems::scanLoaded, 20L);
        } catch (RuntimeException | LinkageError failure) {
            getLogger().log(Level.WARNING, "Could not watch item displays; every custom item gets a display model.", failure);
        }
        if (config.autoBuildOnStartup()) {
            // Oraxen and Nexo write their pack again at every start, after Twilight's start-up delay: a build before
            // that reads half of it and changes the Bedrock items twice (a needless restart prompt). Their
            // "pack generated" event starts the build instead; without it, the start-up build runs a bit later.
            for (String provider : PACK_AT_START) {
                // Installed is enough: one that enables after Twilight writes its pack later still.
                if (getServer().getPluginManager().getPlugin(provider) != null) packPending.add(provider);
            }
            if (packPending.isEmpty()) scheduleBuild("startup", config.startupDelayTicks());
            else {
                getLogger().info("Start-up build waits for " + String.join(" and ", packPending) + " to write its pack.");
                scheduler.delayed(() -> {
                    if (packPending.isEmpty()) return;
                    getLogger().info(String.join(" and ", packPending) + " wrote no pack within 3 minutes; building with its files as they are.");
                    packPending.clear();
                    scheduleBuild("startup", 1L);
                }, PACK_AT_START_TICKS);
            }
        }
    }

    /** Content plugins that regenerate their pack at every start (asynchronously, after enabling). */
    private static final java.util.List<String> PACK_AT_START = java.util.List.of("Oraxen", "Nexo");
    private static final long PACK_AT_START_TICKS = 3600L;
    private static final long PACK_ON_RELOAD_TICKS = 1200L;
    private final java.util.Set<String> packPending = java.util.concurrent.ConcurrentHashMap.newKeySet();

    /**
     * Items appeared in item displays for the first time: the next build gives them display models. A minute's
     * delay gathers the items of a busy start or a newly loaded area into one build.
     */
    private void newDisplayedItems(java.util.List<String> keys) {
        var heads = playerHeads;
        if (heads != null) {
            java.util.List<String> skins = keys.stream().filter(key -> key.startsWith("head=")).map(key -> key.substring(5)).toList();
            if (!skins.isEmpty()) heads.report(skins);
        }
        boolean seen = displayVariantsSeen();
        long count = keys.stream().filter(com.siberanka.twilight.integration.display.DisplayedItems::matters)
                .filter(key -> seen || com.siberanka.twilight.integration.display.DisplayedItems.own(key)).count();
        if (count == 0 || !itemDisplayModels()) return;
        scheduleBuild(count + " item(s) or block(s) newly seen in displays", 1200L);
    }

    /**
     * {@code geyser.item-display-variants}: {@code seen} (default) gives display models to the items this server
     * shows in item displays and to model bones; {@code all} to every custom item, at a much longer client
     * loading time.
     */
    private boolean displayVariantsSeen() {
        String setting = getConfig().getString("geyser.item-display-variants", "seen").strip().toLowerCase(java.util.Locale.ROOT);
        if (!setting.equals("seen") && !setting.equals("all")) {
            getLogger().warning("geyser.item-display-variants must be seen or all, not '" + setting + "'; using seen.");
        }
        return !setting.equals("all");
    }

    @Override
    public void onDisable() {
        if (runtimeRefresh != null) runtimeRefresh.close();
        if (updates != null) updates.close();
        if (entityModels != null) entityModels.close();
        if (entityModelBridge != null) entityModelBridge.close();
        if (languageBridge != null) {
            try { languageBridge.close(); }
            catch (Exception failure) { getLogger().log(Level.WARNING, "Could not close translations", failure); }
        }
        if (proxyChannel != null) proxyChannel.close();
        if (displayedItems != null) displayedItems.close();
        if (inventoryItems != null) inventoryItems.close();
        if (chatSprites != null) chatSprites.close();
        if (playerHeads != null) playerHeads.close();
        if (playerSkins != null) playerSkins.close();
        if (menuAudit != null) menuAudit.close();
        if (customSkulls != null) customSkulls.close();
        if (loadingGuard != null) loadingGuard.close();
        if (bedrockNetwork != null) bedrockNetwork.close();
        if (customBlocks != null) customBlocks.close();
        if (packHosting != null) packHosting.close();
        if (riderNames != null) {
            try { riderNames.close(); }
            catch (Exception failure) { getLogger().log(Level.WARNING, "Could not close the rider name rule", failure); }
        }
        if (customRiptide != null) {
            try { customRiptide.close(); }
            catch (Exception failure) { getLogger().log(Level.WARNING, "Could not close custom trident Riptide", failure); }
        }
        if (spearComponents != null) spearComponents.close();
        if (tridentProjectiles != null) {
            try { tridentProjectiles.close(); }
            catch (RuntimeException | LinkageError failure) { getLogger().log(Level.WARNING, "Could not close trident projectile bridge", failure); }
        }
        if (mobSkins != null) {
            try { mobSkins.close(); } catch (RuntimeException | LinkageError failure) { getLogger().log(Level.WARNING, "Could not close mob skin selection", failure); }
        }
        if (wornElytra != null) {
            try { wornElytra.close(); }
            catch (Exception failure) { getLogger().log(Level.WARNING, "Could not close the custom elytra bridge", failure); }
        }
        if (biomeBridge != null) {
            try { biomeBridge.close(); }
            catch (Exception failure) { getLogger().log(Level.WARNING, "Could not close biome matching", failure); }
        }
        if (tabNameBridge != null) {
            try { tabNameBridge.close(); }
            catch (Exception failure) { getLogger().log(Level.WARNING, "Could not close tab names", failure); }
        }
        if (itemTextBridge != null) {
            try { itemTextBridge.close(); }
            catch (Exception failure) { getLogger().log(Level.WARNING, "Could not close item text", failure); }
        }
        if (textBridge != null) {
            try { textBridge.close(); }
            catch (Exception failure) { getLogger().log(Level.WARNING, "Could not close text layout", failure); }
        }
        if (livePacks != null) {
            try { livePacks.close(); }
            catch (RuntimeException | LinkageError failure) { getLogger().log(Level.WARNING, "Could not close live packs", failure); }
        }
        if (displayBridge != null) {
            try { displayBridge.close(); }
            catch (Exception failure) { getLogger().log(Level.WARNING, "Could not close display bridge", failure); }
        }
        getServer().getServicesManager().unregisterAll(this);
        if (worker != null) worker.shutdownNow();
    }

    private void loadServices() {
        reloadConfig();
        readRuntimeRefreshSettings();
        config = TwilightConfig.read(getConfig(), serverRoot);
        if (deployment == null) deployment = new GeyserDeploymentService(serverRoot, getDataFolder().toPath(), config);
        else deployment.reconfigure(config);
    }

    /** Opens the operator menu for a player. */
    void openMenu(CommandSender sender) {
        if (!(sender instanceof Player player)) {
            send(sender, "The menu needs a player; the console uses /twilight <status|scan|convert|deploy|rollback|reload|network|diagnose>.");
            return;
        }
        openMenuPage(player, OperatorMenu.Page.MAIN);
    }

    /** Returns the operator menu used to read source settings. */
    OperatorMenu operatorMenu() {
        return operatorMenu;
    }

    /** Opens a form when available, otherwise the inventory menu. */
    void openMenuPage(Player player, OperatorMenu.Page page) {
        if (getServer().getPluginManager().getPlugin("Geyser-Spigot") != null) {
            try {
                if (BedrockOperatorForms.open(this, player, page)) return;
            } catch (LinkageError unavailable) {
                // Geyser without the form API: the chest menu works for every client.
            }
        }
        operatorMenu.open(player, page);
    }

    /** Runs an operation selected from the operator menu. */
    void runMenuAction(CommandSender sender, MenuAction action) {
        switch (action) {
            case STATUS -> sendStatus(sender);
            case SCAN -> scan(sender, false);
            case CONVERT -> scan(sender, true);
            case DEPLOY -> deploy(sender);
            case ROLLBACK -> rollback(sender, 1);
            case RELOAD -> reloadTwilight(sender);
            case DIAGNOSE -> diagnose(sender);
            case NETWORK -> network(sender);
            case SOURCES -> {
                if (sender instanceof Player player) openMenuPage(player, OperatorMenu.Page.SOURCES);
            }
        }
    }

    /** Updates a provider's source mode. */
    boolean setSourceMode(CommandSender sender, String key, String mode) {
        String name = SourceSettings.PROVIDERS.stream().filter(provider -> provider.key().equals(key))
                .map(SourceSettings.Provider::plugin).findFirst().orElse(key);
        return changeSources(sender, text -> SourceSettings.withProvider(text, key, mode),
                name + " source: " + mode + ". Run Convert to rebuild the pack.");
    }

    /** Updates whether world datapacks are read. */
    boolean setDatapacks(CommandSender sender, boolean enabled) {
        return changeSources(sender, text -> SourceSettings.withDatapacks(text, enabled),
                "World datapacks: " + (enabled ? "on" : "off") + ". Run Convert to rebuild the pack.");
    }

    private boolean changeSources(CommandSender sender, java.util.function.UnaryOperator<String> edit, String message) {
        if (operationRunning.get()) {
            send(sender, "Wait for the active Twilight operation before changing sources.");
            return false;
        }
        Path file = getDataFolder().toPath().resolve("config.yml");
        try {
            if (Files.notExists(file)) saveDefaultConfig();
            String original = Files.readString(file, StandardCharsets.UTF_8);
            String changed = edit.apply(original);
            if (!original.equals(changed)) {
                Path temp = file.resolveSibling("config.yml.tmp");
                Files.writeString(temp, changed, StandardCharsets.UTF_8);
                try {
                    Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING, StandardCopyOption.ATOMIC_MOVE);
                } catch (AtomicMoveNotSupportedException unsupported) {
                    Files.move(temp, file, StandardCopyOption.REPLACE_EXISTING);
                }
            }
            send(sender, message);
            reloadTwilight(sender);
            return true;
        } catch (IOException failure) {
            send(sender, "config.yml could not be changed: " + failure.getMessage());
            return false;
        }
    }

    void scan(CommandSender sender, boolean buildRequested) {
        scan(sender, buildRequested, false);
    }

    private void scan(CommandSender sender, boolean buildRequested, boolean skipUnchanged) {
        if (!operationRunning.compareAndSet(false, true)) {
            send(sender, "Another Twilight operation is already running.");
            return;
        }
        String operation = buildRequested ? "convert" : "scan";
        OperationLog operationLog = OperationLog.deferred(getDataFolder().toPath(), operation);
        Set<Path> runtimeWorlds = Bukkit.getWorlds().stream().map(World::getWorldFolder).map(java.io.File::toPath)
                .collect(Collectors.toUnmodifiableSet());
        BukkitItemCollector.CollectionResult runtimeCollection = collectRuntimeItems();
        java.util.Map<String, Integer> blockLights = collectBlockLights();
        if (skipUnchanged && buildRequested && config.strict() && !runtimeCollection.issues().isEmpty()
                && java.nio.file.Files.isRegularFile(servedPack())) {
            // An automatic build can come before a provider has loaded its items (ItemsAdder answers with errors
            // until then). Strict builds keep the served pack either way; the provider's load event starts the next
            // build, and /twilight convert still reports the failure in full.
            for (String issue : runtimeCollection.issues()) operationLog.warn("provider-api", issue);
            operationLog.info("operation-complete", "deferred until the provider reports its items");
            worker.execute(() -> closeLog(operationLog));
            operationRunning.set(false);
            getLogger().info("Automatic build waits until a content plugin lists its items (" + runtimeCollection.issues().getFirst()
                    + "); its next load or reload starts the build, and /twilight convert shows the details.");
            return;
        }
        // Decided once per build: the proxy's statement can change while the build runs.
        boolean displays = itemDisplayModels();
        java.util.Set<String> shownItems = !displays || !displayVariantsSeen() ? null
                : displayedItems == null ? null : displayedItems.keys().stream()
                        .filter(com.siberanka.twilight.integration.display.DisplayedItems::matters)
                        .collect(java.util.stream.Collectors.toUnmodifiableSet());
        java.util.Set<String> chatSpriteKeys = chatSprites == null ? java.util.Set.of() : chatSprites.keys();
        java.util.Set<String> usedChatHeads = chatSpriteKeys.stream()
                .filter(key -> key.startsWith("twilight:heads|minecraft:"))
                .map(key -> key.substring("twilight:heads|minecraft:".length()))
                .map(head -> head.endsWith("/hat") ? head.substring(0, head.length() - 4) : head)
                .collect(java.util.stream.Collectors.toUnmodifiableSet());
        java.util.Map<String, String> chatHeadsKnown = chatSprites == null || playerSkins == null ? java.util.Map.of()
                : playerSkins.heads().entrySet().stream().filter(entry -> usedChatHeads.contains(entry.getKey()))
                        .collect(java.util.stream.Collectors.toUnmodifiableMap(java.util.Map.Entry::getKey, java.util.Map.Entry::getValue));
        // Java picks the default skin of a name without a profile by the name as it is written.
        java.util.Map<String, String> chatHeadNames = new java.util.TreeMap<>();
        for (String head : usedChatHeads) {
            if (!head.startsWith("n/")) continue;
            var cached = getServer().getOfflinePlayerIfCached(head.substring(2));
            if (cached != null && cached.getName() != null) chatHeadNames.put(head, cached.getName());
        }
        var heads = playerHeads;
        java.util.Set<String> headSkins = heads == null || !playerHeadsEnabled() ? java.util.Set.of() : heads.skins();
        java.util.Set<String> headNames = heads == null || !playerHeadsEnabled() ? java.util.Set.of() : heads.names();
        var joined = playerSkins;
        java.util.Set<String> joinedSkins = joined == null || !playerHeadsEnabled() ? java.util.Set.of()
                : joined.recent(Math.clamp(getConfig().getInt("geyser.player-head-skins-of-players", 1024), 0,
                        com.siberanka.twilight.geyser.CustomSkulls.MAX));
        java.util.Set<String> shownOwn = !displays || displayedItems == null ? java.util.Set.of()
                : displayedItems.keys().stream().filter(com.siberanka.twilight.integration.display.DisplayedItems::own)
                        .collect(java.util.stream.Collectors.toUnmodifiableSet());
        List<CustomItemDescriptor> liveItems = modelBones(runtimeCollection.items(), displays && conflictAssessment.showModelBones());
        String minecraftVersion = minecraftVersion(Bukkit.getBukkitVersion());
        var features = java.util.EnumSet.noneOf(ExperimentalFeature.class);
        for (ExperimentalFeature feature : ExperimentalFeature.values()) {
            if (experimental(feature)) features.add(feature);
        }
        boolean usingLocalGeyser = localGeyserEnabled();
        boolean nativeTextures = getConfig().getBoolean("geyser.entity-textures", false);
        boolean nativeVariants = nativeMobSkinsEnabled() && usingLocalGeyser
                && com.siberanka.twilight.integration.mob.MobSkinBridge.runtimeSupported();
        if (buildRequested && nativeMobSkinsEnabled() && !nativeVariants) {
            operationLog.warn("native-mob-variants", "Native mob variants need a local Geyser and supported entity lookup.");
        }
        if (features.contains(ExperimentalFeature.TRIDENT_PROJECTILES) && (!usingLocalGeyser
                || !com.siberanka.twilight.integration.mob.TridentProjectileBridge.runtimeSupported())) {
            features.remove(ExperimentalFeature.TRIDENT_PROJECTILES);
            if (buildRequested) operationLog.warn("trident-projectiles", "Custom projectiles need a local Geyser and supported entity lookup.");
        }
        int datapackHeadLimit = getConfig().getInt("geyser.datapack-head-limit", 0);
        int maxAnimatedFrame = getConfig().getInt("generation.max-animated-texture-frame", 0);
        boolean elytraOverride = getConfig().getBoolean("geyser.elytra-override", false);
        boolean elytraPerPlayer = getConfig().getBoolean("geyser.elytra-per-player", false);
        boolean hasLocalGeyser = localGeyser();
        var magicPack = magicPackAddress(operationLog);
        operationLog.info("runtime-items", liveItems.size());
        for (String issue : runtimeCollection.issues()) operationLog.warn("provider-api", issue);
        for (String notice : runtimeCollection.notices()) {
            boolean expected = notice.startsWith(com.siberanka.twilight.source.BukkitItemCollector.INFO);
            String text = expected ? notice.substring(com.siberanka.twilight.source.BukkitItemCollector.INFO.length()) : notice;
            if (expected) operationLog.info("runtime-items", text);
            else operationLog.warn("runtime-items", text);
            if (reportedRuntimeNotices.add(notice)) {
                if (expected) getLogger().info(text);
                else getLogger().warning(text);
            }
        }
        operationLog.info("runtime-worlds", runtimeWorlds);
        send(sender, (buildRequested ? "Build" : "Scan") + " started off the server thread.");
        CompletableFuture.supplyAsync(() -> {
            try {
                openLog(operationLog);
                // Strict publication keeps the last good pack; with none deployed yet, a first pack that leaves
                // out the reported content serves Bedrock players better than no pack at all.
                boolean firstPack = buildRequested && config.strict() && config.deployAfterBuild()
                        && !java.nio.file.Files.isRegularFile(servedPack());
                if (buildRequested && config.strict() && !runtimeCollection.issues().isEmpty()) {
                    if (!firstPack) throw new ConversionException("Strict conversion rejected incomplete provider item discovery: "
                            + runtimeCollection.issues().getFirst(), runtimeCollection.issues());
                    operationLog.warn("first-pack", "provider item discovery is incomplete: " + runtimeCollection.issues().getFirst());
                }
                Set<Path> worlds = WorldLayout.discover(serverRoot, runtimeWorlds);
                operationLog.info("world-discovery", worlds);
                List<ContentSource> sources = new SourceDiscovery(serverRoot, config,
                        features.contains(ExperimentalFeature.PROVIDER_WEARABLES)).discover(worlds);
                sources = com.siberanka.twilight.integration.pack.MagicPack.with(sources,
                        new com.siberanka.twilight.integration.pack.MagicPack(getDataFolder().toPath().resolve("cache/sent-packs"),
                                config.maximumSourceBytes()).refresh(magicPack, text -> {
                            operationLog.warn("magic-pack", text);
                            getLogger().warning(text);
                        }));
                operationLog.info("source-discovery", sources);
                WorldInputs world = buildRequested ? worldInputs(operationLog) : WorldInputs.NONE;
                // Build options that change the pack without changing its sources.
                String inputFingerprint = SourceFingerprint.compute(sources, liveItems, effectiveConfig()) + world.fingerprint()
                        + "|craftengine=" + conflictAssessment.craftEngine().fingerprint()
                        + "|displays=" + displays + "|shown=" + (shownItems == null ? "all"
                                : Integer.toHexString(new java.util.TreeSet<>(shownItems).hashCode()))
                        + "|own=" + Integer.toHexString(new java.util.TreeSet<>(shownOwn).hashCode())
                        + "|sprites=" + Integer.toHexString(new java.util.TreeSet<>(chatSpriteKeys).hashCode())
                        + (chatSprites == null ? "" : "|chat-heads=" + Integer.toHexString(new java.util.TreeMap<>(chatHeadsKnown).hashCode())
                                + "|chat-head-names=" + Integer.toHexString(chatHeadNames.hashCode()))
                        + "|heads=" + Integer.toHexString(java.util.Objects.hash(headSkins, headNames)) + "|pocket=" + pocketContainerLayout()
                        + "|scoreboard=" + scoreboardNumbers()
                        + "|sidebar=" + sidebarWidth()
                        + "|experimental=" + features
                        + "|entity-textures=" + nativeTextures
                        + "|entity-texture-variants=" + nativeVariants
                        + "|datapack-head-limit=" + datapackHeadLimit
                        + "|elytra-override=" + elytraOverride + "|elytra-per-player=" + elytraPerPlayer
                        + "|blocks=" + getConfig().getBoolean("geyser.custom-blocks", true)
                        + "|lights=" + Integer.toHexString(new java.util.TreeMap<>(blockLights).hashCode())
                        + "|cell=" + getConfig().getInt("ui.max-glyph-cell", 512)
                        + "|animated-frame=" + maxAnimatedFrame
                        + "|base-equipment=" + Integer.toHexString(new java.util.TreeMap<>(runtimeCollection.baseEquipment()).hashCode());
                operationLog.info("input-fingerprint", inputFingerprint);
                ContentReport report = new ContentInspector(config).inspect(sources);
                operationLog.info("content-report", report);
                try {
                    ContentReportWriter.write(getDataFolder().toPath().resolve("reports/content-report.json"), report);
                } catch (java.io.IOException | RuntimeException reportFailure) {
                    // The report is diagnostic only; it never stops a build.
                    operationLog.warn("content-report-file", rootMessage(reportFailure));
                    getLogger().warning("Could not write reports/content-report.json: " + rootMessage(reportFailure));
                }
                lastReport.set(report);
                boolean unchanged = buildRequested && skipUnchanged &&
                        inputFingerprint.equals(lastSuccessfulInputFingerprint.get())
                        && (!config.deployAfterBuild() || !hasLocalGeyser || !config.sendPackToBedrock()
                        || java.nio.file.Files.isRegularFile(servedPack()))
                        && java.nio.file.Files.isRegularFile(getDataFolder().toPath().resolve("build/current/pack.zip"));
                if (unchanged) operationLog.info("build-skip", "normalized inputs are unchanged");
                if (buildRequested && !skipUnchanged) {
                    lastRejectedInputFingerprint.set(null);
                } else if (buildRequested && !unchanged && inputFingerprint.equals(lastRejectedInputFingerprint.get())) {
                    operationLog.warn("build-skip", "inputs are unchanged since the last rejected strict build; fix the reported problems or run /twilight convert");
                    send(sender, "Automatic build skipped: the inputs are unchanged since the last rejected build. Fix the reported problems or run /twilight convert.");
                    return new ScanOutcome(report, null, null, inputFingerprint, false);
                }
                BuildResult build = null;
                if (buildRequested && !unchanged) {
                    try {
                        build = new BedrockPackCompiler(getDataFolder().toPath(), effectiveConfig(), minecraftVersion)
                                .withCraftEngineYield(conflictAssessment.craftEngine())
                                .withServerBiomes(world.biomes(), world.current())
                                .withNameplatePlugin(world.nameplates()).withItemDisplays(displays).withDisplayedItems(shownItems).withChatSprites(chatSpriteKeys)
                                .withChatHeads(chatHeadsKnown, chatHeadNames, getDataFolder().toPath().resolve("cache/skins"),
                                        getDataFolder().toPath().resolve("cache/chat-head-profiles.txt"), getConfig().getBoolean("generation.download-vanilla-assets", true))
                                .withDisplayedOwnModels(shownOwn)
                                .withPlayerHeads(headSkins, headNames, getDataFolder().toPath().resolve("cache/skins"), playerHeadsEnabled())
                                .withPlayerSkins(joinedSkins)
                                .withExperimentalFeatures(features)
                                .withVanillaItemNames(getConfig().getBoolean("generation.vanilla-item-names", true))
                                .withDatapackHeadLimit(datapackHeadLimit)
                                .withEntityTextures(nativeTextures, nativeVariants)
                                .withElytraOverride(elytraOverride).withElytraPerPlayer(elytraPerPlayer)
                                .withMaxGlyphCell(getConfig().getInt("ui.max-glyph-cell", 512))
                                .withMaxAnimatedFrame(maxAnimatedFrame)
                                .withPocketContainerLayout(pocketContainerLayout())
                                .withScoreboardNumbers(scoreboardNumbers())
                                .withSidebarWidth(sidebarWidth())
                                .withCustomBlocks(getConfig().getBoolean("geyser.custom-blocks", true)).withBlockLights(blockLights)
                                .withBaseEquipment(runtimeCollection.baseEquipment())
                                .build(sources, liveItems);
                    } catch (ConversionException rejected) {
                        if (!firstPack) {
                            if (skipUnchanged) lastRejectedInputFingerprint.set(inputFingerprint);
                            throw rejected;
                        }
                        operationLog.warn("first-pack", rejected.problems());
                        getLogger().warning("Strict conversion found " + rejected.problems().size() + " problem(s) and no "
                                + "Bedrock pack is deployed yet: deploying a first pack without that content. Later builds "
                                + "stay strict. Details: " + operationLog.path());
                        build = new BedrockPackCompiler(getDataFolder().toPath(), effectiveConfig().withStrict(false), minecraftVersion)
                                .withCraftEngineYield(conflictAssessment.craftEngine())
                                .withServerBiomes(world.biomes(), world.current())
                                .withNameplatePlugin(world.nameplates()).withItemDisplays(displays).withDisplayedItems(shownItems).withChatSprites(chatSpriteKeys)
                                .withChatHeads(chatHeadsKnown, chatHeadNames, getDataFolder().toPath().resolve("cache/skins"),
                                        getDataFolder().toPath().resolve("cache/chat-head-profiles.txt"), getConfig().getBoolean("generation.download-vanilla-assets", true))
                                .withDisplayedOwnModels(shownOwn)
                                .withPlayerHeads(headSkins, headNames, getDataFolder().toPath().resolve("cache/skins"), playerHeadsEnabled())
                                .withPlayerSkins(joinedSkins)
                                .withExperimentalFeatures(features)
                                .withVanillaItemNames(getConfig().getBoolean("generation.vanilla-item-names", true))
                                .withDatapackHeadLimit(datapackHeadLimit)
                                .withEntityTextures(nativeTextures, nativeVariants)
                                .withElytraOverride(elytraOverride).withElytraPerPlayer(elytraPerPlayer)
                                .withMaxGlyphCell(getConfig().getInt("ui.max-glyph-cell", 512))
                                .withMaxAnimatedFrame(maxAnimatedFrame)
                                .withPocketContainerLayout(pocketContainerLayout())
                                .withScoreboardNumbers(scoreboardNumbers())
                                .withSidebarWidth(sidebarWidth())
                                .withCustomBlocks(getConfig().getBoolean("geyser.custom-blocks", true)).withBlockLights(blockLights)
                                .withBaseEquipment(runtimeCollection.baseEquipment())
                                .build(sources, liveItems);
                    }
                }
                if (build != null) operationLog.info("build-result", build);
                DeploymentResult deployed = null;
                if (build != null) {
                    com.siberanka.twilight.deploy.PackExport.write(build.outputDirectory(), getDataFolder().toPath());
                    operationLog.info("export", getDataFolder().toPath().resolve(com.siberanka.twilight.deploy.PackExport.PACK));
                    var modelSink = proxyModels;
                    if (modelSink != null) modelSink.published(exportedEntityModels());
                    if (proxyChannel != null) proxyChannel.prepare();
                    if (proxyChannel != null) proxyChannel.announceToAnyPlayer();
                    if (config.deployAfterBuild()) {
                        if (hasLocalGeyser) deployed = deployment.deploy(build.outputDirectory());
                        else operationLog.info("deploy-skip", "no Geyser on this server; use the exported pack and mappings");
                    }
                }
                if (deployed != null) {
                    operationLog.info("deploy-result", deployed);
                    deployed = reloadGeyser(operationLog, deployed);
                }
                return new ScanOutcome(report, build, deployed, inputFingerprint, unchanged);
            } catch (Exception exception) {
                throw new java.util.concurrent.CompletionException(exception);
            }
        }, worker).whenComplete((outcome, failure) -> {
            operationRunning.set(false);
            if (failure != null) {
                Throwable root = rootCause(failure);
                if (root instanceof ConversionException conversion) {
                    for (String problem : conversion.problems()) operationLog.warn("conversion-problem", problem);
                }
                operationLog.failure("operation-failed", root);
                if (root instanceof ConversionException conversion) {
                    // Content problems are not crashes: list them without a stack trace; the last good pack stays.
                    getLogger().warning("Twilight " + operation + " rejected the content (the last good pack stays served):");
                    conversion.problems().stream().limit(10).forEach(problem -> getLogger().warning("  - " + problem));
                    if (conversion.problems().size() > 10) {
                        getLogger().warning("  ... " + (conversion.problems().size() - 10) + " more in " + operationLog.path());
                    }
                } else {
                    getLogger().log(Level.SEVERE, "Twilight " + operation + " failed", failure);
                }
                send(sender, "Twilight " + operation + " failed: " + rootMessage(failure) + ". Log: " + operationLog.path());
                scheduler.execute(() -> Bukkit.getPluginManager().callEvent(
                        new TwilightOperationFailedEvent(operation, operationLog.path(), root)));
            } else {
                ContentReport report = outcome.report();
                if (outcome.build() != null) {
                    for (String repair : outcome.build().modelRepairs()) operationLog.warn("model-repaired", repair);
                }
                operationLog.info("operation-complete", "success");
                send(sender, "Scan passed: " + report.sources() + " sources, " + report.entries() + " files, " +
                        report.itemDefinitions() + " current items, " + report.legacyItemModels() + " legacy item roots, " +
                        report.bbmodels() + " bbmodels, " + report.biomeDefinitions() + " custom biomes.");
                if (outcome.build() != null) {
                    BuildResult build = outcome.build();
                    lastSuccessfulInputFingerprint.set(recordAsSuccessful(build) ? outcome.inputFingerprint() : null);
                    if (build.referenceIncomplete()) {
                        getLogger().warning("Mojang reference files could not be downloaded; this pack lacks the features that need them and the next build tries again.");
                    }
                    lastRejectedInputFingerprint.set(null);
                    send(sender, "Build passed: " + build.converted() + "/" + build.candidates() + " custom items, " +
                            build.threeDimensional() + " volumetric models, " + build.glyphs() + " glyphs/" +
                            build.fontPages() + " font pages, " + build.vanillaFallbackTextures() + " vanilla texture fallbacks, " +
                            build.namedFonts() + " named fonts/" + build.namedGlyphs() + " globally safe glyphs, " +
                            build.soundDefinitions() + " sound events/" + build.soundFiles() + " OGG files/" +
                            build.vanillaFallbackSounds() + " vanilla sound fallbacks, " +
                            build.problems().size() + " isolated problems, SHA-256 " + build.packSha256() + '.');
                    for (String line : com.siberanka.twilight.compiler.entity.EntityModelBuildNotes.lines(
                            build.outputDirectory().resolve("build-report.json"))) send(sender, line);
                }
                if (outcome.unchanged()) send(sender, "Automatic build skipped: normalized provider inputs are unchanged.");
                if (outcome.deployment() != null) send(sender, outcome.deployment().message());
                scheduler.execute(() -> {
                    Bukkit.getPluginManager().callEvent(new TwilightScanCompleteEvent(report));
                    if (outcome.build() != null) Bukkit.getPluginManager().callEvent(new TwilightBuildCompleteEvent(outcome.build()));
                    if (outcome.deployment() != null) Bukkit.getPluginManager().callEvent(new TwilightDeployCompleteEvent(outcome.deployment()));
                });
            }
            closeLog(operationLog);
        });
    }

    static boolean recordAsSuccessful(BuildResult build) {
        return !build.referenceIncomplete();
    }

    /** Bedrock players download Geyser's packs from Twilight's own host when {@code pack-host.enabled} is set. */
    private void startPackHost() {
        com.siberanka.twilight.host.HostSettings settings;
        try {
            settings = com.siberanka.twilight.host.HostSettings.parse(key -> getConfig().get("pack-host." + key));
        } catch (IllegalArgumentException invalid) {
            packHostOff = "invalid settings: " + invalid.getMessage();
            getLogger().severe("pack-host is disabled: " + invalid.getMessage());
            return;
        }
        if (!settings.enabled()) return;
        if (!config.sendPackToBedrock()) {
            getLogger().warning("pack-host is enabled but geyser.send-pack-to-bedrock is false; Geyser's own packs are still hosted.");
        }
        try {
            packHosting = com.siberanka.twilight.integration.pack.GeyserPackHosting.start(this, settings,
                    getDataFolder().toPath().resolve("pack-host"), getLogger());
        } catch (java.io.IOException | RuntimeException | LinkageError failure) {
            packHostOff = "could not start: " + failure.getMessage();
            getLogger().log(Level.SEVERE, "pack-host could not start; Geyser sends the packs itself: " + failure.getMessage());
        }
    }

    /**
     * The wings the served pack lists for a player's own custom elytra ({@code geyser.elytra-per-player}); empty when
     * the option is off or the pack has none yet (a pack built later needs a Geyser restart, as for items).
     */
    private com.siberanka.twilight.geyser.ElytraWings ownElytraWings() {
        if (!getConfig().getBoolean("geyser.elytra-per-player", false)) return com.siberanka.twilight.geyser.ElytraWings.EMPTY;
        try {
            return com.siberanka.twilight.geyser.ElytraWings.read(servedPack());
        } catch (java.io.IOException unreadable) {
            getLogger().log(Level.WARNING, "The custom elytra wings of the served pack could not be read; players' own custom elytras stay vanilla-looking.", unreadable);
            return com.siberanka.twilight.geyser.ElytraWings.EMPTY;
        }
    }

    /** The pack Bedrock players receive: Geyser's copy, or the exported one that another plugin sends. */
    private java.nio.file.Path servedPack() {
        java.nio.file.Path export = getDataFolder().toPath().resolve(com.siberanka.twilight.deploy.PackExport.PACK);
        if (!config.sendPackToBedrock()) return export;
        try {
            return deployment.resolveGeyserDirectory().resolve("packs/twilight.zip");
        } catch (java.io.IOException noLocalGeyser) {
            return export;
        }
    }

    /**
     * The usual network layout runs Geyser on the proxy only. Says where the pack goes instead of reporting a
     * missing Geyser as a problem.
     */
    /**
     * The Minecraft release id of a Bukkit version string, as Mojang's version manifest names it: "1.21.4" from
     * "1.21.4-R0.1-SNAPSHOT", "26.4" from Paper's "26.4.build.58-alpha", "26.4.1" from "26.4.1.build.3-beta".
     */
    public static String minecraftVersion(String bukkitVersion) {
        String version = bukkitVersion.split("-", 2)[0];
        int build = version.indexOf(".build");
        return build > 0 ? version.substring(0, build) : version;
    }

    /** Geyser-Spigot is on this server and enabled; a Geyser that failed to start is treated as absent. */
    private boolean localGeyserEnabled() {
        org.bukkit.plugin.Plugin geyser = getServer().getPluginManager().getPlugin("Geyser-Spigot");
        return geyser != null && geyser.isEnabled();
    }

    private String geyserElsewhere() {
        String export = getDataFolder().toPath().resolve(com.siberanka.twilight.deploy.PackExport.PACK).toString();
        return "Geyser is not on this server (normal when it runs on the proxy): builds are exported to " + export
                + (proxyChannel != null ? " and shared with twilight-proxy." : "; pack sharing with twilight-proxy is off"
                + " (no proxy.secret, Velocity forwarding secret or BungeeGuard token found).");
    }

    /**
     * ModelEngine's and BetterModel's bone items are only ever shown by item displays, which Bedrock draws through
     * the display models; without them (Geyser on a proxy) the bones would only make the pack larger.
     */
    static List<CustomItemDescriptor> modelBones(List<CustomItemDescriptor> items, boolean displays) {
        if (displays) return items;
        return items.stream().filter(item -> !item.provider().equals("ModelEngine") && !item.provider().equals("BetterModel"))
                .toList();
    }

    /**
     * {@code ui.pocket-container-layout}: {@code java} (default) gives chest screens on Bedrock's pocket UI profile
     * (phones, tablets) the Java layout of desktop screens; {@code bedrock} keeps Bedrock's two-column screens.
     */
    private boolean pocketContainerLayout() {
        String setting = getConfig().getString("ui.pocket-container-layout", "java").strip().toLowerCase(java.util.Locale.ROOT);
        if (!setting.equals("java") && !setting.equals("bedrock")) {
            getLogger().warning("ui.pocket-container-layout must be java or bedrock, not '" + setting + "'; using java.");
        }
        return !setting.equals("bedrock");
    }

    /** Returns the configured sidebar width, falling back to Bedrock. */
    private String sidebarWidth() {
        String setting = getConfig().getString("ui.sidebar-width", "bedrock").strip().toLowerCase(java.util.Locale.ROOT);
        return setting.equals("java") ? "java" : "bedrock";
    }

    private String scoreboardNumbers() {
        String setting = getConfig().getString("ui.scoreboard-numbers", "shown").strip().toLowerCase(java.util.Locale.ROOT);
        return setting.equals("hidden") || setting.equals("java") ? setting : "shown";
    }

    /**
     * {@code geyser.item-display-models}: auto puts them in the pack only when Geyser runs on this server, where
     * Twilight's display bridge uses them; a proxy's Geyser does not.
     */
    private boolean itemDisplayModels() {
        String setting = getConfig().getString("geyser.item-display-models", "auto").strip().toLowerCase(java.util.Locale.ROOT);
        if (setting.equals("on") || setting.equals("true")) return true;
        if (setting.equals("off") || setting.equals("false")) return false;
        if (localGeyserEnabled() && localGeyser()) return true;
        var features = proxyFeatures();
        return features != null && features.itemDisplays(System.currentTimeMillis());
    }

    private com.siberanka.twilight.integration.proxy.ProxyFeatures proxyFeatures() {
        var features = proxyFeatures;
        if (features == null) {
            features = com.siberanka.twilight.integration.proxy.ProxyFeatures.load(getDataFolder().toPath().resolve("proxy-features.properties"));
            proxyFeatures = features;
        }
        return features;
    }

    /**
     * twilight-proxy said what its Bedrock runtime shows. When it starts or stops showing item displays, the pack
     * is built again with or without their models (auto mode).
     */
    private void proxyCapabilities(com.siberanka.twilight.protocol.PackChannel.Capabilities capabilities) {
        var features = proxyFeatures();
        var update = features.accept(capabilities, System.currentTimeMillis());
        if (update.save()) {
            java.util.concurrent.CompletableFuture.runAsync(() -> {
                try {
                    features.save();
                } catch (java.io.IOException failure) {
                    getLogger().warning("Could not save what twilight-proxy shows: " + failure.getMessage());
                }
            });
        }
        if (update.craftEngineChanged() && behindProxy()) scheduler.execute(() -> {
            resolveConflicts();
            scheduleBuild("a change in the proxy's CraftEngine extension", 20L);
        });
        if (!update.itemDisplaysChanged()) return;
        String setting = getConfig().getString("geyser.item-display-models", "auto").strip().toLowerCase(java.util.Locale.ROOT);
        if (!setting.equals("auto")) return;
        boolean shows = features.itemDisplays(System.currentTimeMillis());
        getLogger().info(shows ? "twilight-proxy shows Java item displays (furniture, model bones): the pack gets their models."
                : "twilight-proxy no longer shows Java item displays: the pack leaves their models out.");
        scheduleBuild("a change in what twilight-proxy shows", 20L);
    }

    private boolean localGeyser() {
        try {
            deployment.resolveGeyserDirectory();
            return true;
        } catch (java.io.IOException absent) {
            return false;
        }
    }

    /**
     * CustomNameplates draws name tags from text displays with their own (transparent) backgrounds. Only a Geyser that
     * shows text displays as name tags needs Bedrock's box hidden for them: text shapes have Java's background.
     */
    private boolean nameplatePlugin() {
        if (!com.siberanka.twilight.integration.text.GeyserTextDisplays.nameTags()) return false;
        org.bukkit.plugin.Plugin plugin = getServer().getPluginManager().getPlugin("CustomNameplates");
        if (plugin == null) return false;
        java.io.File file = new java.io.File(plugin.getDataFolder(), "config.yml");
        return file.isFile() && org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(file)
                .getBoolean("modules.nametags", false);
    }

    /**
     * Server state the pack depends on beyond its sources: the custom biomes of the registry (exact Bedrock
     * biome looks), the ones a seasons plugin shows now, and whether a nameplate plugin draws tag backgrounds.
     * Part of the input fingerprint, so a season change rebuilds the pack.
     */
    private WorldInputs worldInputs(OperationLog operationLog) {
        java.util.Map<String, java.util.Map<String, ?>> biomes = java.util.Map.of();
        java.util.Set<String> current = java.util.Set.of();
        if (config.bedrockBiomeMatching()) {
            try {
                biomes = com.siberanka.twilight.integration.world.ServerBiomes.read(getServer());
                operationLog.info("server-biomes", biomes.keySet());
            } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                operationLog.warn("server-biomes", "registry biomes are unavailable; datapack biomes are still used: " + failure);
            }
            try {
                current = com.siberanka.twilight.integration.world.SeasonalBiomes.current(getServer(), biomes);
                if (!current.isEmpty()) operationLog.info("season-biomes", current);
            } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                operationLog.warn("season-biomes", "the current season's biomes are unknown; slots follow the looks only: " + failure);
            }
        }
        return new WorldInputs(biomes, current, nameplatePlugin());
    }

    private record WorldInputs(java.util.Map<String, java.util.Map<String, ?>> biomes, java.util.Set<String> current,
                               boolean nameplates) {
        static final WorldInputs NONE = new WorldInputs(java.util.Map.of(), java.util.Set.of(), false);

        String fingerprint() {
            if (biomes.isEmpty() && current.isEmpty() && !nameplates) return "";
            String state = new java.util.TreeMap<>(biomes) + "|" + new java.util.TreeSet<>(current) + "|" + nameplates;
            try {
                return "+" + java.util.HexFormat.of().formatHex(java.security.MessageDigest.getInstance("SHA-256")
                        .digest(state.getBytes(java.nio.charset.StandardCharsets.UTF_8))).substring(0, 16);
            } catch (java.security.NoSuchAlgorithmException impossible) {
                throw new IllegalStateException(impossible);
            }
        }
    }

    void deploy(CommandSender sender) {
        runExclusive(sender, "Geyser deployment", log -> {
            com.siberanka.twilight.deploy.BuildPublication.recover(getDataFolder().toPath().resolve("build/current"));
            DeploymentResult result = deployment.deploy(getDataFolder().toPath().resolve("build/current"));
            return reloadGeyser(log, result);
        });
    }

    void rollback(CommandSender sender, int index) {
        runExclusive(sender, "Geyser rollback", log -> {
            DeploymentResult result = deployment.rollback(index);
            return reloadGeyser(log, result);
        });
    }

    /** Creates the operation's log file; called on the worker, because a busy disk can take seconds. */
    private static void openLog(OperationLog operationLog) throws java.io.IOException {
        try { operationLog.open(); }
        catch (java.io.IOException failure) {
            throw new java.io.IOException("Could not create operation log: " + rootMessage(failure));
        }
    }

    private void closeLog(OperationLog operationLog) {
        try { operationLog.close(); }
        catch (Exception failure) { getLogger().log(Level.WARNING, "Could not close operation log", failure); }
    }

    private void runExclusive(CommandSender sender, String label, Operation operation) {
        if (!operationRunning.compareAndSet(false, true)) {
            send(sender, "Another Twilight operation is already running.");
            return;
        }
        OperationLog operationLog = OperationLog.deferred(getDataFolder().toPath(), label);
        send(sender, label + " started.");
        CompletableFuture.supplyAsync(() -> {
            try {
                openLog(operationLog);
                return operation.run(operationLog);
            }
            catch (Exception exception) { throw new java.util.concurrent.CompletionException(exception); }
        }, worker).whenComplete((result, failure) -> {
            operationRunning.set(false);
            if (failure != null) {
                Throwable root = rootCause(failure);
                operationLog.failure("operation-failed", root);
                if (root instanceof com.siberanka.twilight.deploy.GeyserDeploymentService.UnavailableSnapshotException) {
                    getLogger().warning(label + " failed: " + rootMessage(failure));
                } else {
                    getLogger().log(Level.SEVERE, label + " failed", failure);
                }
                send(sender, label + " failed: " + rootMessage(failure) + ". Log: " + operationLog.path());
                scheduler.execute(() -> Bukkit.getPluginManager().callEvent(
                        new TwilightOperationFailedEvent(label, operationLog.path(), root)));
            } else {
                operationLog.info("operation-complete", result);
                send(sender, result.message());
                if (label.toLowerCase(java.util.Locale.ROOT).contains("deploy")) {
                    scheduler.execute(() -> Bukkit.getPluginManager().callEvent(new TwilightDeployCompleteEvent(result)));
                }
            }
            closeLog(operationLog);
        });
    }

    /** The layout table of the pack Bedrock players get, read again when the pack changes. */
    private com.siberanka.twilight.text.TextLayoutTable servedLayoutTable() {
        java.nio.file.Path pack = servedPack();
        try {
            long modified = java.nio.file.Files.isRegularFile(pack) ? java.nio.file.Files.getLastModifiedTime(pack).toMillis() : -1;
            Object[] cached = menuTable;
            if ((long) cached[1] == modified) return (com.siberanka.twilight.text.TextLayoutTable) cached[0];
            var layout = modified < 0 ? null : com.siberanka.twilight.integration.text.GeyserTextLayoutBridge.readLayout(pack);
            var table = layout == null ? null : layout.table();
            menuTable = new Object[]{table, modified};
            return table;
        } catch (java.io.IOException | RuntimeException unreadable) {
            return null;
        }
    }

    /** {@code /twilight menus [reset]}: the menus players opened and how Bedrock shows their titles. */
    void menus(CommandSender sender, boolean reset) {
        var audit = menuAudit;
        if (audit == null) {
            send(sender, "Menu analysis is unavailable on this server.");
            return;
        }
        if (reset) {
            audit.reset();
            send(sender, "Menu analysis restarted: open the menus to analyse them again.");
            return;
        }
        CompletableFuture.supplyAsync(() -> {
            try {
                return audit.report();
            } catch (java.io.IOException failure) {
                return java.util.List.of("Could not write the menu report: " + failure.getMessage());
            }
        }, worker).thenAccept(lines -> scheduler.execute(() -> lines.forEach(line -> send(sender, line))));
    }

    void reloadTwilight(CommandSender sender) {
        if (operationRunning.get()) {
            send(sender, "Wait for the active Twilight operation before reloading.");
            return;
        }
        try (OperationLog log = OperationLog.create(getDataFolder().toPath(), "reload")) {
            maintainConfig();
            loadServices();
            configureUpdates();
            readNetworkSettings();
            readConflictSettings();
            log.info("configuration", "reloaded; vanilla-override=" + config.vanillaOverride());
            send(sender, "Twilight configuration reloaded. Vanilla overrides: " + config.vanillaOverride());
        } catch (Exception failure) {
            getLogger().log(Level.SEVERE, "Twilight configuration reload failed", failure);
            send(sender, "Configuration reload failed: " + rootMessage(failure));
        }
    }

    /**
     * Twilight's network layer for Bedrock players on this server's Geyser: held-back updates of entities they
     * cannot see, a budget per connection and adaptive compression ({@code bedrock-network}).
     */
    /**
     * Plugins that refuse connections which did not come through their proxy also refuse Geyser's own connection
     * on this server, unless they are told about Geyser: Bedrock players then see "Connection failed. Please try
     * again or contact an administrator." Said once at start, with the setting that fixes it.
     */
    private void warnConnectionGuards() {
        if (getServer().getPluginManager().getPlugin("TCPShield") == null) return;
        java.nio.file.Path file = getDataFolder().toPath().getParent().resolve("TCPShield").resolve("config.yml");
        try {
            if (!java.nio.file.Files.isRegularFile(file) || java.nio.file.Files.size(file) > 65_536) return;
            var tcpShield = org.bukkit.configuration.file.YamlConfiguration.loadConfiguration(file.toFile());
            if (tcpShield.getBoolean("only-allow-proxy-connections", true) && !tcpShield.getBoolean("enable-geyser-support", false)) {
                getLogger().warning("TCPShield refuses connections that did not come through TCPShield, and Geyser's own"
                        + " connection on this server is one of them: Bedrock players get \"Connection failed. Please try"
                        + " again or contact an administrator.\" Set enable-geyser-support: true in plugins/TCPShield/config.yml"
                        + " (Floodgate is required) and restart.");
            }
        } catch (java.io.IOException | RuntimeException unreadable) {
            // Only a hint.
        }
    }

    private void startBedrockNetwork() {
        if (!readNetworkSettings()) return;
        var settings = networkSettings;
        if (!settings.enabled()) return;
        // The server's own network threads (spigot.yml settings.netty-threads) size the workers.
        int netty = com.siberanka.twilight.network.Threads.nettyThreads(serverRoot.resolve("spigot.yml"));
        int threads = com.siberanka.twilight.network.Threads.network(settings.threads(), netty);
        try {
            bedrockNetwork = com.siberanka.twilight.network.BedrockNetwork.start(this, () -> networkSettings, threads,
                    getLogger()::info, (message, failure) -> getLogger().log(Level.WARNING, message, failure));
            if (experimental(ExperimentalFeature.HORSE_ARMOR_SLOTS)) {
                var armor = com.siberanka.twilight.network.HorseArmorSlots.read(servedPack(), getLogger());
                bedrockNetwork.horseArmor(armor);
                getLogger().info(armor.isEmpty()
                        ? "Custom horse armour allowed in the Bedrock mount armour slot: no custom horse armour items in the served pack."
                        : "Custom horse armour allowed in the Bedrock mount armour slot: " + armor.size() + " item(s).");
            }
            if (experimental(ExperimentalFeature.FISHING_ROD_BUTTONS)) {
                var mappings = com.siberanka.twilight.network.FishingRodButtons.read(servedPack(), getLogger());
                bedrockNetwork.fishingRods(mappings);
                long rods = mappings.values().stream().filter("Cast"::equals).count();
                getLogger().info(rods == 0
                        ? "Fishing rod touch buttons: no custom fishing rods in the served pack."
                        : "Fishing rod touch buttons: " + rods + " custom rod(s) (" + mappings.size() + " mapping(s)).");
            }
            getLogger().info("Bedrock network layer active: updates of entities a Bedrock player cannot see are held back"
                    + " and limits follow each connection (" + threads + " line-of-sight thread(s)).");
        } catch (RuntimeException | LinkageError failure) {
            getLogger().log(Level.WARNING, "The Bedrock network layer is unavailable for this Geyser build; packets go unchanged.", failure);
        }
    }

    /**
     * Brings {@code config.yml} up to date before it is read: settings of a newer version are added with their
     * defaults and explanations, invalid values are set back to their defaults one by one, and a file that is not
     * readable YAML is restored from the last version that worked. A copy of the old file is kept in
     * {@code config-backups/} first; values that are fine are never changed.
     */
    private void maintainConfig() {
        java.nio.file.Path file = getDataFolder().toPath().resolve("config.yml");
        try (var defaults = getResource("config.yml")) {
            if (defaults == null) return;
            String text = new String(defaults.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
            java.nio.file.Path root = getServer().getWorldContainer().toPath().toAbsolutePath().normalize();
            var report = com.siberanka.twilight.settings.ConfigMaintenance.run(file,
                    com.siberanka.twilight.config.BackendConfigCheck.upgradeDefaults(text),
                    new com.siberanka.twilight.config.BackendConfigCheck(root),
                    com.siberanka.twilight.config.BackendConfigCheck.FREE_FORM, getLogger()::info, getLogger()::warning,
                    java.time.LocalDateTime.now());
            if (report.skipped() != null && !report.skipped().equals("missing")) {
                getLogger().warning("config.yml was not updated: " + report.skipped() + ".");
            }
            com.siberanka.twilight.settings.ConfigMaintenance.warnUnknown("config.yml", report, withheldConfigKeys(),
                    getLogger()::warning);
        } catch (java.io.IOException | RuntimeException failure) {
            getLogger().log(Level.WARNING, "config.yml could not be checked for new or invalid settings; it is read as it is.", failure);
        }
    }

    /** Reads {@code bedrock-network}; an invalid section keeps the previous settings. */
    private boolean readNetworkSettings() {
        try {
            networkSettings = com.siberanka.twilight.network.NetworkSettings.parse(key -> getConfig().get("bedrock-network." + key));
            return true;
        } catch (IllegalArgumentException invalid) {
            getLogger().severe(invalid.getMessage() + "; the previous bedrock-network settings stay.");
            return false;
        }
    }

    void network(CommandSender sender) {
        var network = bedrockNetwork;
        if (network == null) {
            send(sender, "The Bedrock network layer is not running on this server (no Geyser here, or bedrock-network.enabled: false).");
            return;
        }
        network.report().forEach(line -> send(sender, line));
    }

    void sendStatus(CommandSender sender) {
        ContentReport report = lastReport.get();
        send(sender, "Twilight " + getDescription().getVersion() + " | operation=" +
                (operationRunning.get() ? "running" : "idle") + " | vanilla-override=" + config.vanillaOverride());
        if (report == null) send(sender, "No scan has completed since startup.");
        else send(sender, "Last scan " + report.scannedAt() + ": " + report.sources() + " sources, " +
                report.itemDefinitions() + " current items, " + report.bbmodels() + " bbmodels, " +
                report.biomeDefinitions() + " custom biomes.");
        String fingerprint = lastSuccessfulInputFingerprint.get();
        if (fingerprint != null) send(sender, "Last successful input fingerprint: " + fingerprint.substring(0, 16));
        var check = updates;
        send(sender, "Updates: " + (check == null ? "check disabled" : check.status()));
        try {
            send(sender, "Geyser=" + deployment.resolveGeyserDirectory() + " | snapshots=" + deployment.snapshots().size() + "/" + config.backupsToKeep());
        } catch (Exception unavailable) {
            send(sender, geyserElsewhere());
        }
    }

    void send(CommandSender sender, String message) {
        scheduler.execute(() -> sender.sendMessage("\u00a75[Twilight] \u00a7f" + message));
    }

    /**
     * {@code update-check}: looks for newer releases on GitHub (GitLab when GitHub cannot be reached) and
     * tells the console and players with {@value #UPDATE_PERMISSION}. Applied on start and reload.
     */
    private void configureUpdates() {
        notifyUpdatePlayers = getConfig().getBoolean("update-check.notify-players", true);
        boolean enabled = getConfig().getBoolean("update-check.enabled", true);
        if (!enabled && updates != null) {
            updates.close();
            updates = null;
        } else if (enabled && updates == null) {
            updates = com.siberanka.twilight.update.UpdateCheck.start("Twilight", getDescription().getVersion(),
                    getLogger()::info, release -> scheduler.execute(() -> {
                        if (!notifyUpdatePlayers) return;
                        for (org.bukkit.entity.Player online : Bukkit.getOnlinePlayers()) {
                            if (online.hasPermission(UPDATE_PERMISSION)) tellUpdate(online, release);
                        }
                    })).orElse(null);
        }
    }

    static final String UPDATE_PERMISSION = "twilight.update";
    record RestartRequest(boolean items, boolean models, long since) {
        RestartRequest afterDeployment(boolean changedItems, boolean missingModels, long now) {
            boolean itemsPending = items || changedItems;
            if (itemsPending == items && missingModels == models) return this;
            long pendingSince = itemsPending || missingModels ? (since == 0 ? now : since) : 0;
            return new RestartRequest(itemsPending, missingModels, pendingSince);
        }

        /** What is still missing after Geyser registered the deployed content while running. */
        RestartRequest afterRefresh(boolean missingItems, boolean missingModels) {
            return new RestartRequest(missingItems, missingModels, missingItems || missingModels ? since : 0);
        }

        boolean addsReasonTo(RestartRequest before) {
            return items && !before.items || models && !before.models;
        }
    }

    private volatile RestartRequest restartRequest = new RestartRequest(false, false, 0);
    private volatile boolean restarting;

    /**
     * Geyser registers custom items only when the server starts. Tells the console and players with twilight.admin,
     * and with {@code geyser.restart-for-item-changes: when-empty} restarts the server once nobody is online.
     */
    private void refreshRestartRequest(boolean items, boolean models) {
        RestartRequest before = restartRequest;
        RestartRequest next = before.afterDeployment(items, models, System.currentTimeMillis());
        restartRequest = next;
        if (!next.addsReasonTo(before)) return;
        boolean automatic = restartWhenEmpty();
        getLogger().warning(restartNotice());
        scheduler.execute(() -> {
            if (restartRequest.since() == 0) return;
            for (org.bukkit.entity.Player online : Bukkit.getOnlinePlayers()) {
                if (online.hasPermission("twilight.admin")) online.sendMessage("\u00a75[Twilight] \u00a7f" + restartNotice());
            }
        });
        if (before.since() == 0 && automatic) scheduler.delayed(this::restartIfEmpty, 600L);
    }

    private boolean restartWhenEmpty() {
        return "when-empty".equalsIgnoreCase(getConfig().getString("geyser.restart-for-item-changes", "notify").strip());
    }

    private void readRuntimeRefreshSettings() {
        String refresh = getConfig().getString("geyser.runtime-refresh", "auto").strip().toLowerCase(java.util.Locale.ROOT);
        if (!refresh.equals("auto") && !refresh.equals("off")) {
            getLogger().warning("geyser.runtime-refresh must be auto or off, not '" + refresh + "'; using auto.");
            refresh = "auto";
        }
        runtimeRefreshEnabled = !refresh.equals("off");
        String players = getConfig().getString("geyser.runtime-refresh-players", "notify").strip().toLowerCase(java.util.Locale.ROOT);
        if (!players.equals("notify") && !players.equals("reconnect") && !players.equals("silent")) {
            getLogger().warning("geyser.runtime-refresh-players must be notify, reconnect or silent, not '" + players + "'; using notify.");
        }
        runtimeRefreshPlayers = com.siberanka.twilight.geyser.RefreshNotice.Mode.of(players);
    }

    private String restartNotice() {
        RestartRequest request = restartRequest;
        String what = request.items() && request.models() ? "Bedrock custom items and entity models or property catalogs changed"
                : request.models() ? "Bedrock entity models or property catalogs changed" : "Bedrock custom items changed";
        return what + ". Restart the server so Geyser shows them"
                + (restartWhenEmpty() ? "; it restarts by itself once nobody is online." : ".");
    }

    /** With when-empty: restarts once the change has waited a minute and nobody is online; checks every 30 s. */
    private void restartIfEmpty() {
        RestartRequest request = restartRequest;
        if (restarting || request.since() == 0 || !restartWhenEmpty() || !isEnabled()) return;
        RuntimeRefresh refresh = runtimeRefresh;
        if (System.currentTimeMillis() - request.since() >= 60_000 && (refresh == null || !refresh.running()) && Bukkit.getOnlinePlayers().isEmpty()
                && restartRequest == request) {
            restarting = true;
            getLogger().warning(restartNotice() + " Restarting now because nobody is online.");
            try {
                Bukkit.restart();
            } catch (NoSuchMethodError spigot) {
                getServer().spigot().restart();
            }
            return;
        }
        scheduler.delayed(this::restartIfEmpty, 600L);
    }

    private void tellUpdate(CommandSender target, com.siberanka.twilight.update.UpdateCheck.Release release) {
        String details = "Version " + release.version() + " is available (this server runs "
                + getDescription().getVersion() + "): ";
        try {
            target.sendMessage(net.kyori.adventure.text.Component.text("[Twilight] ", net.kyori.adventure.text.format.NamedTextColor.DARK_PURPLE)
                    .append(net.kyori.adventure.text.Component.text(details, net.kyori.adventure.text.format.NamedTextColor.WHITE))
                    .append(net.kyori.adventure.text.Component.text(release.page(), net.kyori.adventure.text.format.NamedTextColor.AQUA)
                            .clickEvent(net.kyori.adventure.text.event.ClickEvent.openUrl(release.page()))));
        } catch (LinkageError spigot) {
            target.sendMessage("[Twilight] " + details + release.page());
        }
    }

    /**
     * How many models of the pack just deployed have no Bedrock entity in the running Geyser (Geyser defines entities only
     * when it starts). Zero in display mode, without a local Geyser, or when everything is registered already.
     */
    private int pendingEntityModels() {
        if (config.modelsRender().equals("display") || !localGeyserEnabled()
                || (com.siberanka.twilight.integration.model.EntityModelRuntime.isFolia()
                    && !(displayBridge instanceof com.siberanka.twilight.integration.display.GeyserDisplayBridge))) return 0;
        try {
            var next = com.siberanka.twilight.integration.model.EntityModelCatalog.read(servedPack())
                    .forProviders(this::entityProviderEnabled);
            var bridge = entityModelBridge;
            return next.missingFrom(bridge == null ? com.siberanka.twilight.integration.model.EntityModelCatalog.EMPTY : bridge.catalog(),
                    bridge == null ? java.util.Set.of() : bridge.definedIds());
        } catch (java.io.IOException | RuntimeException | LinkageError failure) {
            return restartRequest.models() ? 1 : 0;
        }
    }

    private boolean experimental(ExperimentalFeature feature) {
        return ExperimentalFeature.active(feature, getConfig().getBoolean(feature.configKey(), false),
                ExperimentalFeature.NOT_IN_RELEASE);
    }

    /** Settings of earlier prereleases that no longer exist; a config that still has them gets no warning. */
    static final java.util.Set<String> RETIRED_CONFIG_KEYS = java.util.Set.of("ui.java-rgb-text");

    /** Keys of switches left out of this release: they get the withheld notice, not the unknown-setting one. */
    static java.util.Set<String> withheldConfigKeys() {
        java.util.Set<String> keys = new java.util.HashSet<>();
        for (ExperimentalFeature feature : ExperimentalFeature.NOT_IN_RELEASE) keys.add(feature.configKey());
        keys.addAll(RETIRED_CONFIG_KEYS);
        return java.util.Set.copyOf(keys);
    }

    static String withheldFeatureNotice(ExperimentalFeature feature) {
        return feature.configKey() + " is not part of this Twilight release and stays off.";
    }

    /** Enabled switches whose features download files made by Mojang, in config order. */
    private List<String> enabledMojangMaterialSwitches() {
        List<String> enabled = new java.util.ArrayList<>();
        if (experimental(ExperimentalFeature.NATIVE_PARTICLES)) {
            enabled.add("generation.native-particles");
        }
        if (experimental(ExperimentalFeature.PLAYER_WEAPON_ANIMATIONS)) {
            enabled.add("generation.player-weapon-animations");
        }
        if (experimental(ExperimentalFeature.OFFHAND_COSMETICS)) {
            enabled.add("generation.offhand-cosmetics");
        }
        boolean entityTextures = getConfig().getBoolean("geyser.entity-textures", false);
        if (entityTextures) {
            enabled.add("geyser.entity-textures");
        }
        // Variants only build together with entity textures.
        if (entityTextures && getConfig().getBoolean("geyser.entity-texture-variants", false)) {
            enabled.add("geyser.entity-texture-variants");
        }
        return enabled;
    }

    /** The one start-up line naming enabled Mojang-material switches, or null when none is enabled. */
    static String mojangMaterialNotice(List<String> enabledSwitches) {
        if (enabledSwitches.isEmpty()) return null;
        return "Mojang material: " + String.join(", ", enabledSwitches)
                + " download files made by Mojang (Minecraft EULA) on this server and use them in the Bedrock pack."
                + " Twilight itself ships none of them. See NOTICE.";
    }

    private boolean nativeMobSkinsEnabled() {
        return getConfig().getBoolean("geyser.entity-textures", false)
                && getConfig().getBoolean("geyser.entity-texture-variants", false);
    }

    /**
     * Pack-local property indices must match the catalog captured before Geyser registration. A Geyser that did
     * not start registers nothing, so there is nothing to compare (its classes may be missing too).
     */
    private boolean pendingNativeCatalogs() {
        if (!localGeyser() || !localGeyserEnabled()
                || com.siberanka.twilight.integration.model.EntityModelRuntime.isFolia()) return false;
        try {
            if ((tridentProjectiles != null || experimental(ExperimentalFeature.TRIDENT_PROJECTILES))
                    && com.siberanka.twilight.integration.mob.TridentProjectileBridge.runtimeSupported()) {
                var next = com.siberanka.twilight.integration.mob.TridentProjectileBridge.readCatalog(servedPack());
                var active = tridentProjectiles == null
                        ? new com.siberanka.twilight.integration.mob.TridentProjectileBridge.Catalog(java.util.Map.of(), false)
                        : tridentProjectiles.activeCatalog();
                if (!next.equals(active)) return true;
            }
            if ((mobSkins != null || nativeMobSkinsEnabled())
                    && com.siberanka.twilight.integration.mob.MobSkinBridge.runtimeSupported()) {
                var next = com.siberanka.twilight.integration.mob.MobSkinCatalog.read(servedPack()).mobs();
                var active = mobSkins == null
                        ? java.util.Map.<String, com.siberanka.twilight.integration.mob.MobSkinCatalog.Mob>of()
                        : mobSkins.activeCatalog();
                if (!next.equals(active)) return true;
            }
            return false;
        } catch (java.io.IOException | RuntimeException | LinkageError failure) {
            getLogger().warning("Could not compare native entity catalogs: " + failure.getMessage());
            return true;
        }
    }

    private void findRuntimeRefresh() {
        if (!runtimeRefreshEnabled) return;
        try {
            var content = com.siberanka.twilight.geyser.RuntimeContent.find(getLogger());
            if (content == null) return;
            refreshNotice = new com.siberanka.twilight.geyser.RefreshNotice(getLogger());
            runtimeRefresh = new RuntimeRefresh(content, getLogger(), RuntimeRefresh.TIMEOUT_MILLIS);
            getLogger().info("This Geyser can refresh Bedrock content while it runs; new items and models need no restart.");
        } catch (LinkageError unavailable) {
            runtimeRefresh = null;
        }
    }

    private void addRuntimeRefreshParts() {
        RuntimeRefresh refresh = runtimeRefresh;
        if (refresh == null) return;
        if (customBlocks != null) refresh.add(customBlocks.content());
        if (customSkulls != null) refresh.add(customSkulls.content());
        if (entityModelBridge != null) refresh.add(entityModelBridge.content());
        if (mobSkins != null) refresh.add(mobSkins.content());
        if (tridentProjectiles != null) refresh.add(tridentProjectiles.content());
    }

    /**
     * Lets a Geyser that offers it register the deployed content now. Runs on the worker, as does the late completion, so
     * no other deployment changes the files in between. Returns whether the content is registered.
     */
    private boolean refreshGeyser(OperationLog operationLog, boolean nativeCatalogs) throws Exception {
        RuntimeRefresh refresh = runtimeRefresh;
        if (refresh == null || !runtimeRefreshEnabled || !localGeyser() || !localGeyserEnabled()) return false;
        var live = config.sendPackToBedrock() ? livePacks : null;
        var state = deployment.registrationState();
        // Property catalogs belong to their registration: the new pack is offered only once Geyser published it.
        Object pack = live == null ? null : nativeCatalogs ? live.stage() : live.refreshing();
        operationLog.info("geyser-refresh", "asking Geyser to register the new content");
        boolean done = refresh.run(() -> {
            try {
                worker.execute(() -> {
                    try {
                        published(live, pack, state);
                    } catch (Exception | LinkageError failure) {
                        getLogger().log(Level.WARNING, "Could not finish the Bedrock content refresh", failure);
                    }
                });
            } catch (java.util.concurrent.RejectedExecutionException stopping) {
                // The server is stopping.
            }
        });
        if (done) published(live, pack, state);
        operationLog.info("geyser-refresh", refresh.status());
        return done;
    }

    /** Geyser published the content of {@code state}: what was deployed after it, or was refused, still needs a restart. */
    private void published(com.siberanka.twilight.integration.pack.LivePacks live, Object pack,
                           java.util.Map<Path, java.util.Map<String, String>> state) throws java.io.IOException {
        deployment.registered(state);
        if (live != null) live.refreshed(pack);
        if (languageBridge != null) languageBridge.refresh();
        restartRequest = restartRequest.afterRefresh(deployment.registrationPending(), pendingEntityModels() > 0 || pendingNativeCatalogs());
        getLogger().info("Geyser published the new Bedrock content without a restart.");
        refreshNotice.apply(runtimeRefreshPlayers, org.geysermc.geyser.api.GeyserApi.api().onlineConnections());
    }

    /** Makes Geyser use the deployed files; returns the result as it is after that. */
    private DeploymentResult reloadGeyser(OperationLog operationLog, DeploymentResult deploymentResult) throws Exception {
        var live = config.sendPackToBedrock() ? livePacks : null;
        boolean nativeCatalogs = deploymentResult.success() && pendingNativeCatalogs();
        if (live != null && deploymentResult.success() && !nativeCatalogs) {
            // Players who join from now on get this pack (and its display variants); nobody is disconnected.
            live.prepare();
            if (languageBridge != null) languageBridge.refresh();
            operationLog.info("live-pack", "Bedrock players get the new pack when they join");
        }
        int models = pendingEntityModels();
        boolean items = deploymentResult.restartRequired();
        if (deploymentResult.success() && (items || models > 0 || nativeCatalogs) && refreshGeyser(operationLog, nativeCatalogs)) {
            items = deployment.registrationPending();
            models = pendingEntityModels();
            nativeCatalogs = pendingNativeCatalogs();
            if (!items) deploymentResult = deploymentResult.refreshed();
            if (!items && models == 0 && !nativeCatalogs) return deploymentResult;
        }
        if (nativeCatalogs) operationLog.warn("native-catalog-restart", "Mob or projectile property catalog changed; a full restart is required.");
        refreshRestartRequest(items, models > 0 || nativeCatalogs);
        if (items || models > 0 || nativeCatalogs) {
            operationLog.warn("geyser-restart-required", items ? deploymentResult.message()
                    : nativeCatalogs ? "Native mob or projectile catalogs changed; restart the server to register them."
                    : "The new pack has " + models + " entity model(s) Geyser has not registered; a restart registers them.");
            return deploymentResult;
        }
        if (!config.reloadAfterDeploy()) {
            operationLog.info("geyser-reload", "disabled by configuration");
            return deploymentResult;
        }
        if (live != null) {
            operationLog.info("geyser-reload", "not needed: the pack is offered to each joining player");
            return deploymentResult;
        }
        if (!localGeyserEnabled()) {
            // A Geyser folder without a running Geyser-Spigot (it failed to start, or was removed): the deployed
            // files load when Geyser next starts; there is no command to dispatch.
            operationLog.info("geyser-reload", "skipped: Geyser-Spigot is not running; the files load when it starts");
            return deploymentResult;
        }
        operationLog.info("geyser-reload", "dispatching console command: geyser reload");
        CompletableFuture<Boolean> result = new CompletableFuture<>();
        scheduler.execute(() -> {
            try {
                result.complete(Bukkit.dispatchCommand(Bukkit.getConsoleSender(), "geyser reload"));
            } catch (Throwable failure) {
                result.completeExceptionally(failure);
            }
        });
        boolean accepted = result.get(15, TimeUnit.SECONDS);
        if (!accepted) throw new IllegalStateException("Geyser rejected the reload command after deployment");
        operationLog.info("geyser-reload", "command accepted");
        return deploymentResult;
    }

    private void scheduleProviderBuild(String reason, long delayTicks) {
        if (!config.syncProviderChanges()) return;
        scheduleBuild(reason, delayTicks);
        // Providers can still be writing their pack when they announce it (ItemsAdder 5 replaces generated.zip
        // after its compressed event). One later look sees the finished files; unchanged inputs skip the build.
        long settle = providerSettle.incrementAndGet();
        scheduler.delayed(() -> {
            if (settle == providerSettle.get()) scheduleBuild(reason + ", settled", delayTicks, true);
        }, PROVIDER_SETTLE_TICKS);
    }

    /** Ticks after a provider's last event at which its files are looked at again. */
    private static final long PROVIDER_SETTLE_TICKS = 900L;
    private final java.util.concurrent.atomic.AtomicLong providerSettle = new java.util.concurrent.atomic.AtomicLong();

    private void scheduleBuild(String reason, long delayTicks) {
        scheduleBuild(reason, delayTicks, false);
    }

    private void scheduleBuild(String reason, long delayTicks, boolean deferred) {
        if (!automaticBuildPending.compareAndSet(false, true)) return;
        // A build that waits for the running one is announced once, not on every retry.
        if (!deferred) getLogger().info("Scheduled automatic Twilight conversion after " + reason);
        scheduler.delayed(() -> {
            if (operationRunning.get()) {
                automaticBuildPending.set(false);
                scheduleBuild(reason, config.startupDelayTicks(), true);
                return;
            }
            automaticBuildPending.set(false);
            scan(Bukkit.getConsoleSender(), true, true);
        }, delayTicks);
    }

    /** Runtime items; another plugin's broken state never stops the build (the packs still describe the items). */
    private BukkitItemCollector.CollectionResult collectRuntimeItems() {
        try {
            // Online inventories are read directly; keeping them means a restart before their owner rejoins still builds them.
            if (inventoryItems != null) inventoryItems.learnOnline();
            var result = BukkitItemCollector.collect(inventoryItems == null ? List.of() : inventoryItems.stacks());
            if (inventoryItems != null) inventoryItems.known(result.items().stream()
                    .map(BukkitItemCollector::key).collect(java.util.stream.Collectors.toSet()));
            return result;
        } catch (RuntimeException | LinkageError failure) {
            getLogger().log(Level.WARNING, "Runtime items could not be read; this build uses the packs only", failure);
            return new BukkitItemCollector.CollectionResult(List.of(), List.of(),
                    List.of("runtime items could not be read: " + rootMessage(failure)));
        }
    }

    /** Light levels of the content plugins' custom blocks; cosmetic, so a failure only means no glow on Bedrock. */
    private java.util.Map<String, Integer> collectBlockLights() {
        try {
            return com.siberanka.twilight.source.BlockLights.collect();
        } catch (RuntimeException | LinkageError failure) {
            return java.util.Map.of();
        }
    }

    private final Set<String> reportedRuntimeNotices = java.util.concurrent.ConcurrentHashMap.newKeySet();

    private static String rootMessage(Throwable throwable) {
        Throwable current = rootCause(throwable);
        return current.getMessage() == null ? current.getClass().getSimpleName() : current.getMessage();
    }

    private static Throwable rootCause(Throwable throwable) {
        Throwable current = throwable;
        while (current.getCause() != null) current = current.getCause();
        return current;
    }

    @FunctionalInterface
    private interface Operation { DeploymentResult run(OperationLog log) throws Exception; }

    private record ScanOutcome(ContentReport report, BuildResult build, DeploymentResult deployment,
                               String inputFingerprint, boolean unchanged) {}

    private final class AutomationListener implements Listener {
        @EventHandler
        public void onServerLoaded(ServerLoadEvent event) {
            if (config.autoBuildOnStartup() && packPending.isEmpty()) scheduleBuild("server loaded", config.startupDelayTicks());
        }

        @EventHandler
        public void onPluginEnabled(PluginEnableEvent event) {
            int hooks = providerHooks.register(event.getPlugin());
            if (hooks > 0 && !packPending.contains(event.getPlugin().getName())) {
                scheduleProviderBuild(event.getPlugin().getName() + " enabled", config.startupDelayTicks());
            }
        }

        @EventHandler(priority = org.bukkit.event.EventPriority.MONITOR)
        public void onPlayerJoin(org.bukkit.event.player.PlayerJoinEvent event) {
            org.bukkit.entity.Player joined = event.getPlayer();
            // After Magic has sent its pack and Geyser has answered; a second time for a slow login.
            scheduler.delayed(() -> confirmMagicPack(joined), 60L);
            scheduler.delayed(() -> confirmMagicPack(joined), 200L);
            if (restartRequest.since() != 0 && joined.hasPermission("twilight.admin")) {
                scheduler.delayed(() -> {
                    if (restartRequest.since() != 0 && joined.isOnline()) joined.sendMessage("\u00a75[Twilight] \u00a7f" + restartNotice());
                }, 70L);
            }
            var check = updates;
            if (check == null || !notifyUpdatePlayers) return;
            var release = check.latest();
            org.bukkit.entity.Player player = event.getPlayer();
            if (release.isEmpty() || !player.hasPermission(UPDATE_PERMISSION)) return;
            scheduler.delayed(() -> {
                if (player.isOnline()) tellUpdate(player, release.get());
            }, 60L);
        }

        @EventHandler(ignoreCancelled = true)
        public void onPlayerCommand(PlayerCommandPreprocessEvent event) {
            if (event.getPlayer().hasPermission("twilight.admin")) {
                observeProviderCommand(event.getMessage(), event.getPlayer().getName());
            }
        }

        @EventHandler(ignoreCancelled = true)
        public void onServerCommand(ServerCommandEvent event) {
            observeProviderCommand(event.getCommand(), "console");
        }

        private void observeProviderCommand(String command, String actor) {
            ProviderCommandClassifier.classify(command).ifPresent(mutation -> {
                org.bukkit.plugin.Plugin provider = getServer().getPluginManager().getPlugin(mutation.provider());
                if (provider == null || !provider.isEnabled()) return;
                getLogger().info("Observed content-changing provider command " + mutation + " from " + actor);
                String reason = "provider command " + mutation;
                if (mutation.writesPack() && config.syncProviderChanges()) {
                    // The provider empties its pack and writes it again; a build in between would publish half of it.
                    // Its "pack generated" event starts the build, or this timer when the command wrote none.
                    packPending.add(mutation.provider());
                    scheduler.delayed(() -> {
                        if (packPending.remove(mutation.provider())) scheduleProviderBuild(reason, 1L);
                    }, PACK_ON_RELOAD_TICKS);
                    return;
                }
                long delay = config.providerCommandDelayTicks();
                scheduleProviderBuild(reason, delay);
                scheduler.delayed(() -> scheduleProviderBuild(reason + " settle check", 1L), delay * 4L);
            });
        }
    }

    private final class Api implements TwilightApi {
        @Override public boolean isOperationRunning() { return operationRunning.get(); }
        @Override public boolean requestScan() { return request(false); }
        @Override public boolean requestConvert() { return request(true); }
        @Override public boolean requestDeploy() {
            if (operationRunning.get()) return false;
            scheduler.execute(() -> deploy(Bukkit.getConsoleSender()));
            return true;
        }
        private boolean request(boolean build) {
            if (operationRunning.get()) return false;
            scheduler.execute(() -> scan(Bukkit.getConsoleSender(), build));
            return true;
        }
        @Override public java.util.Optional<ContentReport> lastContentReport() { return java.util.Optional.ofNullable(lastReport.get()); }
        @Override public Path dataDirectory() { return getDataFolder().toPath().toAbsolutePath().normalize(); }
    }
}
