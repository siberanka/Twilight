/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.text;

import com.google.gson.JsonParser;
import com.siberanka.twilight.text.LayerEncoding;
import com.siberanka.twilight.text.TextLayout;
import com.siberanka.twilight.text.TextLayoutTable;
import org.geysermc.geyser.api.GeyserApi;
import org.geysermc.geyser.api.event.EventRegistrar;
import org.geysermc.geyser.api.event.lifecycle.GeyserPostInitializeEvent;
import org.geysermc.geyser.api.event.lifecycle.GeyserPostReloadEvent;
import org.geysermc.geyser.registry.Registries;
import org.geysermc.geyser.session.GeyserSession;
import org.geysermc.geyser.translator.protocol.PacketTranslator;
import org.geysermc.mcprotocollib.network.packet.Packet;
import org.geysermc.mcprotocollib.protocol.data.game.Holder;
import org.geysermc.mcprotocollib.protocol.data.game.RegistryEntry;
import org.geysermc.mcprotocollib.protocol.data.game.ServerLink;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundBossEventPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundDisguisedChatPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundPlayerChatPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundSystemChatPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.ClientboundShowDialogGamePacket;
import org.geysermc.mcprotocollib.protocol.packet.configuration.clientbound.ClientboundShowDialogConfigurationPacket;
import org.geysermc.mcprotocollib.protocol.packet.configuration.clientbound.ClientboundRegistryDataPacket;
import org.geysermc.mcprotocollib.protocol.packet.common.clientbound.ClientboundServerLinksPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.entity.ClientboundSetEntityDataPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.entity.ClientboundSetPassengersPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.inventory.ClientboundOpenScreenPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.scoreboard.ClientboundSetObjectivePacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.scoreboard.ClientboundSetPlayerTeamPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.scoreboard.ClientboundSetScorePacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.title.ClientboundSetActionBarTextPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.title.ClientboundSetSubtitleTextPacket;
import org.geysermc.mcprotocollib.protocol.packet.ingame.clientbound.title.ClientboundSetTitleTextPacket;

import java.io.IOException;
import java.io.InputStreamReader;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;
import java.util.zip.ZipFile;

/**
 * Lays out Java text for Bedrock players with Java font metrics before Geyser translates it.
 *
 * <p>Chest titles always pass through the layout: the generated chest UI starts the title
 * label {@link TextLayoutTable#containerOrigin()} units left of Java's origin. The other
 * surfaces (chat, action bar, titles, boss bars, scoreboards, entity names and text
 * displays, other container titles) are rewritten only when they contain characters the
 * table knows, so custom-font glyphs, Java-remapped characters and space shifts look like
 * Java everywhere; other packets reach Geyser unchanged.
 *
 * <p>Geyser fills its translator registry during start-up and may reload packs, so the
 * bridge attaches after Geyser's initialize and reload events. The table comes from a
 * {@link LayoutSource}: the pack a server's own Geyser serves, or on a proxy the pack each
 * Bedrock session loaded for its server. Packet fields are read and replaced by name, because
 * Geyser relocates Adventure on some platforms; components are handled by {@link AdventureTextLayout}.
 */
public final class GeyserTextLayoutBridge implements AutoCloseable {
    private static final ThreadLocal<GeyserSession> LAYING_OUT = new ThreadLocal<>();
    /**
     * Chat packets are walked with an empty table while chat sprites are learned and the served pack has no table yet,
     * so that the first sprites can be learned; with no glyphs, the text stays unchanged.
     */
    private static final TextLayoutTable NO_GLYPHS = new TextLayoutTable(Map.of(), 0xF800, 32);
    private static final Set<Class<?>> CHAT = Set.of(ClientboundSystemChatPacket.class, ClientboundPlayerChatPacket.class,
            ClientboundDisguisedChatPacket.class);

    /**
     * Reports the chat atlas sprites laid out for a session (on the thread that lays them out; keep it cheap),
     * or stops reporting with null. Replaces any other sprite observer of this runtime.
     */
    public void onSprites(java.util.function.BiConsumer<GeyserSession, String> listener) {
        if (listener == null) {
            AdventureTextLayout.observeSprites(null);
        } else {
            AdventureTextLayout.observeSprites(key -> {
                GeyserSession session = LAYING_OUT.get();
                if (session != null) listener.accept(session, key);
            });
        }
    }

    /**
     * What one pack says about text.
     *
     * @param table the layout table, or null for a pack without custom fonts
     * @param packKeys the pack's translation keys
     * @param numbersJava whether the pack's scoreboard hides numbers that Java does not show
     */
    public record Layout(TextLayoutTable table, Set<String> packKeys, boolean numbersJava) {
        public Layout(TextLayoutTable table, Set<String> packKeys) {
            this(table, packKeys, table != null && table.scoreboardNumbersJava());
        }

        /** For the log. */
        public static String describe(Layout layout) {
            if (layout == null) return "idle: the served pack has no layout table";
            return layout.table == null ? "only scoreboard numbers: the served pack has no layout table"
                    : layout.table.entryCount() + " font entries";
        }
    }

    /** Where the layout of a Bedrock session's pack comes from. */
    public interface LayoutSource {
        /** Reads again what may have changed; called when Geyser initialises or reloads. */
        void refresh() throws IOException;

        /** The layout of the pack this session loaded, or null when it has none. */
        Layout layout(GeyserSession session);

        /** For the log: "for 12 Bedrock packet types (15 font entries)". */
        String describe();
    }

    /** The one pack a server's own Geyser serves. */
    public static LayoutSource servedPack(Path pack) {
        return new LayoutSource() {
            private volatile Layout layout;

            @Override public void refresh() throws IOException {
                layout = readLayout(pack);
            }

            @Override public Layout layout(GeyserSession session) {
                return layout;
            }

            @Override public String describe() {
                return Layout.describe(layout);
            }
        };
    }

    /** The layout of a pack file, for sources that cache it per pack. */
    public static Layout readLayout(Path pack) throws IOException {
        TextLayoutTable table = readTable(pack);
        if (table == null) return numbersJava(pack) ? new Layout(null, Set.of(), true) : null;
        Set<String> keys = new java.util.HashSet<>();
        GeyserLanguageBridge.read(pack).values().forEach(strings -> keys.addAll(strings.keySet()));
        return new Layout(table, Set.copyOf(keys));
    }

    private final LayoutSource source;
    private final Logger logger;
    private final EventRegistrar registrar;
    private final TextDump dump = TextDump.fromSystemProperty();
    private boolean dumpLogged;
    private final Map<Class<? extends Packet>, Surface<?>> surfaces = new LinkedHashMap<>();
    private final Set<String> loggedFailures = ConcurrentHashMap.newKeySet();

    private GeyserTextLayoutBridge(Object owner, LayoutSource source, Logger logger, boolean allSurfaces) {
        this.source = source;
        this.logger = logger;
        this.registrar = EventRegistrar.of(owner);
        surface(ClientboundOpenScreenPacket.class, this::openScreen);
        if (!allSurfaces) return;
        try {
            surface(ClientboundShowDialogGamePacket.class, (session, packet, table) -> {
                if (!packet.getDialog().isCustom()) return packet;
                var original = packet.getDialog().custom();
                var rewritten = dialogText(session, original, table);
                return rewritten == original ? packet : packet.withDialog(Holder.ofCustom(rewritten));
            });
            surface(ClientboundShowDialogConfigurationPacket.class, (session, packet, table) -> {
                var original = packet.getDialog();
                var rewritten = dialogText(session, original, table);
                return rewritten == original ? packet : packet.withDialog(rewritten);
            });
            surface(ClientboundRegistryDataPacket.class, (session, packet, table) -> {
                Object key = ClientboundRegistryDataPacket.class.getMethod("getRegistry").invoke(packet);
                // The key class is package-private; asString is called through its public interface.
                String registry = null;
                for (Class<?> type : key.getClass().getInterfaces()) {
                    try {
                        registry = String.valueOf(type.getMethod("asString").invoke(key));
                        break;
                    } catch (NoSuchMethodException ignored) {
                        // Another interface of the key class.
                    }
                }
                if (registry == null) registry = String.valueOf(key);
                if (!registry.equals("minecraft:dialog")) return packet;
                List<Object> entries = DialogText.registryEntries(packet.getEntries(), dialog -> dialogText(session, dialog, table));
                if (entries == (Object) packet.getEntries()) return packet;
                @SuppressWarnings("unchecked")
                List<RegistryEntry> rewritten = (List<RegistryEntry>) (List<?>) entries;
                return packet.withEntries(rewritten);
            });
            surface(ClientboundServerLinksPacket.class, (session, packet, table) -> {
                List<ServerLink> links = new ArrayList<>();
                boolean changed = false;
                for (ServerLink link : packet.getLinks()) {
                    Object label = ServerLink.class.getMethod("unknownType").invoke(link);
                    ServerLink replacement = link;
                    if (label != null) {
                        Object laid = TextSurfaces.layoutValue(label, table, TextLayout.Mode.LEFT,
                                new TextSurfaces.Options(translations(session), false, null));
                        if (laid != label) {
                            replacement = null;
                            for (var constructor : ServerLink.class.getConstructors()) {
                                if (constructor.getParameterCount() == 3) {
                                    replacement = (ServerLink) constructor.newInstance(link.knownType(), laid, link.link());
                                    break;
                                }
                            }
                            if (replacement == null) throw new NoSuchMethodException("ServerLink constructor");
                            changed = true;
                        }
                    }
                    links.add(replacement);
                }
                return changed ? packet.withLinks(links) : packet;
            });
        } catch (NoClassDefFoundError missing) {
            surfaces.keySet().removeIf(type -> type.getSimpleName().equals("ClientboundShowDialogGamePacket")
                    || type.getSimpleName().equals("ClientboundShowDialogConfigurationPacket")
                    || type.getSimpleName().equals("ClientboundRegistryDataPacket")
                    || type.getSimpleName().equals("ClientboundServerLinksPacket"));
            logger.info("Geyser dialog or server link packet classes are unavailable; their text keeps Bedrock's layout.");
        }
        surface(ClientboundSystemChatPacket.class, (session, packet, table) -> packet.isOverlay()
                ? TextSurfaces.rewrite(packet, table, hud(session, TextLayoutTable.ACTIONBAR_LAYERS), TextLayout.Mode.CENTERED, "Content")
                : TextSurfaces.rewrite(packet, table, translations(session), TextLayout.Mode.LEFT, "Content"));
        surface(ClientboundPlayerChatPacket.class, (session, packet, table) -> TextSurfaces.rewrite(packet, table, translations(session), TextLayout.Mode.LEFT, "Content", "UnsignedContent", "Name", "TargetName"));
        surface(ClientboundDisguisedChatPacket.class, (session, packet, table) -> TextSurfaces.rewrite(packet, table, translations(session), TextLayout.Mode.LEFT, "Message", "Name", "TargetName"));
        surface(ClientboundSetActionBarTextPacket.class, (session, packet, table) -> TextSurfaces.rewrite(packet, table, hud(session, TextLayoutTable.ACTIONBAR_LAYERS), TextLayout.Mode.CENTERED, "Text"));
        surface(ClientboundSetTitleTextPacket.class, (session, packet, table) -> TextSurfaces.rewrite(packet, table, hud(session, TextLayoutTable.TITLE_LAYERS), TextLayout.Mode.CENTERED, "Text"));
        surface(ClientboundSetSubtitleTextPacket.class, (session, packet, table) -> TextSurfaces.rewrite(packet, table, hud(session, TextLayoutTable.SUBTITLE_LAYERS), TextLayout.Mode.CENTERED, "Text"));
        surface(ClientboundBossEventPacket.class, this::bossBar);
        surface(ClientboundSetObjectivePacket.class, (session, packet, table) -> {
            ClientboundSetObjectivePacket rewritten = TextSurfaces.rewrite(packet, table, translations(session), TextLayout.Mode.CENTERED, "DisplayName");
            return table.scoreboardNumbersJava() ? TextSurfaces.hideNumbers(rewritten) : rewritten;
        });
        surface(ClientboundSetPlayerTeamPacket.class, (session, packet, table) -> TextSurfaces.rewrite(packet, table, translations(session), TextLayout.Mode.LEFT, "DisplayName", "PlayerPrefix", "PlayerSuffix"));
        surface(ClientboundSetScorePacket.class, (session, packet, table) -> TextSurfaces.rewrite(packet, table, translations(session), TextLayout.Mode.LEFT, "Display"));
        surface(ClientboundSetEntityDataPacket.class, (session, packet, table) -> TextSurfaces.entityData(packet, table,
                translations(session), id -> session.getEntityCache().getEntityByJavaId(id)
                        instanceof org.geysermc.geyser.entity.type.TextDisplayEntity
                        ? textDisplay(session, id, packet)
                        : null, TEXT_SHAPES ? (id, above) -> showLayers(session, id, above) : null));
        if (TEXT_SHAPES && MOUNT_DROP > 0) surface(ClientboundSetPassengersPacket.class, (session, packet, table) -> {
            mountedDisplays(session, packet);
            return packet;
        });
    }

    /**
     * Follows Geyser's lifecycle; text passes through unchanged while the served pack has no layout table.
     *
     * @param allSurfaces also lay out chat, titles, boss bars, scoreboards and entity names, not only containers
     */
    public static GeyserTextLayoutBridge create(Object owner, Path servedPack, Logger logger, boolean allSurfaces) {
        return create(owner, servedPack(servedPack), logger, allSurfaces);
    }

    /** As {@link #create(Object, Path, Logger, boolean)}, with the layout of each session from {@code source}. */
    public static GeyserTextLayoutBridge create(Object owner, LayoutSource source, Logger logger, boolean allSurfaces) {
        GeyserTextLayoutBridge bridge = new GeyserTextLayoutBridge(owner, source, logger, allSurfaces);
        com.siberanka.twilight.geyser.GeyserEvents.subscribe(bridge.registrar, GeyserPostInitializeEvent.class, event -> bridge.attach());
        com.siberanka.twilight.geyser.GeyserEvents.subscribe(bridge.registrar, GeyserPostReloadEvent.class, event -> bridge.attach());
        if (Registries.JAVA_PACKET_TRANSLATORS.get().get(ClientboundOpenScreenPacket.class) != null) bridge.attach();
        return bridge;
    }

    private <P extends Packet> void surface(Class<P> type, Rewrite<P> rewrite) {
        surfaces.put(type, new Surface<>(type, rewrite));
    }

    private org.cloudburstmc.nbt.NbtMap dialogText(GeyserSession session, org.cloudburstmc.nbt.NbtMap dialog,
                                                   TextLayoutTable table) {
        String locale = session.locale() == null ? "en_us" : session.locale();
        var options = new TextSurfaces.Options(translations(session), false, null);
        return DialogText.rewrite(dialog, tag -> {
            try {
                Object component = org.geysermc.geyser.translator.text.MessageTranslator.class
                        .getMethod("componentFromNbtTag", Object.class).invoke(null, tag);
                Object laid = TextSurfaces.layoutValue(component, table, TextLayout.Mode.LEFT, options);
                return laid == component ? tag : GeyserMessages.convert(laid, locale, true);
            } catch (ReflectiveOperationException failure) {
                throw new IllegalStateException(failure);
            }
        });
    }

    private synchronized void attach() {
        if (dump != null && !dumpLogged) {
            logger.info("Text dump active: " + dump.path());
            dumpLogged = true;
        }
        try {
            source.refresh();
        } catch (IOException | RuntimeException failure) {
            logger.log(Level.SEVERE, "Could not read the text layout of the served Twilight pack", failure);
        }
        var translators = Registries.JAVA_PACKET_TRANSLATORS.get();
        List<String> missing = new ArrayList<>();
        for (Surface<?> surface : surfaces.values()) {
            PacketTranslator<? extends Packet> current = translators.get(surface.type);
            if (current == null) {
                missing.add(surface.type.getSimpleName());
                continue;
            }
            // Already in the chain (another Twilight part wrapped it since): stays where it is.
            if (!com.siberanka.twilight.geyser.TranslatorChain.installed(current, surface)) {
                surface.original = current;
                translators.put(surface.type, surface);
            }
        }
        if (!missing.isEmpty()) logger.warning("Geyser has no translator for " + missing + "; their text keeps Bedrock's layout.");
        logger.info("Java text layout active for " + (surfaces.size() - missing.size()) + " Bedrock packet types ("
                + source.describe() + ").");
    }

    /**
     * Pack strings for translation keys the resource packs define, in the session's language with Java's
     * fallback order (Geyser's language maps carry them, see {@link GeyserLanguageBridge}); null when none.
     */
    private java.util.function.Function<String, String> translations(GeyserSession session) {
        Layout layout = source.layout(session);
        Set<String> keys = layout == null ? Set.of() : layout.packKeys();
        if (keys.isEmpty()) return null;
        String locale = session.locale() == null ? "en_us" : session.locale();
        return key -> keys.contains(key) ? org.geysermc.geyser.text.MinecraftLocale.getLocaleString(key, locale) : null;
    }

    private static final boolean TEXT_SHAPES = GeyserTextDisplays.shapes();

    /** Further layers of text displays per session, null where the connection takes no handler (weak keys). */
    private final Map<Object, java.util.Optional<TextDisplayLayers>> displayLayers =
            java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    private boolean showLayers(GeyserSession session, int javaId, List<AdventureTextLayout.DisplayLayer> above)
            throws ReflectiveOperationException {
        java.util.Optional<TextDisplayLayers> layers = shapes(session);
        var entity = session.getEntityCache().getEntityByJavaId(javaId);
        if (layers.isEmpty() || entity == null) return false;
        String locale = session.locale() == null ? "en_us" : session.locale();
        List<TextDisplayLayers.Layer> texts = new ArrayList<>();
        for (AdventureTextLayout.DisplayLayer layer : above) {
            texts.add(new TextDisplayLayers.Layer(GeyserMessages.convert(layer.component(), locale, true), layer.shift()));
        }
        layers.get().set(entity.geyserId(), texts);
        return true;
    }

    private java.util.Optional<TextDisplayLayers> shapes(GeyserSession session) {
        return displayLayers.computeIfAbsent(session, ignored -> {
            TextDisplayLayers created = new TextDisplayLayers(shape -> towardsViewer(session, shape));
            return TextDisplayHandler.attach(session, created, shapes -> {
                var packet = new org.cloudburstmc.protocol.bedrock.packet.DebugDrawerPacket();
                packet.getShapes().addAll(shapes);
                session.sendUpstreamPacket(packet);
            }) ? java.util.Optional.of(created) : java.util.Optional.empty();
        });
    }

    private TextDisplayState.Settings textDisplay(GeyserSession session, int javaId, ClientboundSetEntityDataPacket packet) {
        TextDisplayState.Settings display = textDisplays.computeIfAbsent(session, ignored -> new TextDisplayState())
                .update(javaId, packet.getMetadata());
        if (TEXT_SHAPES) {
            var entity = session.getEntityCache().getEntityByJavaId(javaId);
            float depth = display.facing() ? display.depth() : 0;
            // Without a handler yet a depth of 0 needs none.
            if (entity != null && (depth != 0 || displayLayers.containsKey(session))) {
                shapes(session).ifPresent(shapes -> shapes.depth(entity.geyserId(), depth));
            }
        }
        return display;
    }

    /** Whether an entity's position is Java's (its feet); earlier Geyser builds add Bedrock's offset to it. */
    private static final boolean JAVA_POSITIONS = java.util.Arrays.stream(org.geysermc.geyser.entity.type.Entity.class.getMethods())
            .anyMatch(method -> method.getName().equals("bedrockPosition"));
    private static final float EYES = 1.62f;

    /** The unit vector from a text shape to the viewer's eyes. */
    private static org.cloudburstmc.math.vector.Vector3f towardsViewer(GeyserSession session,
                                                                       org.cloudburstmc.protocol.bedrock.data.debugshape.DebugShape shape) {
        if (shape.getAttachedToEntityId() == null) return null;
        var entity = session.getEntityCache().getEntityByGeyserId(shape.getAttachedToEntityId());
        var player = session.getPlayerEntity();
        // The viewer's own entity is not in the cache.
        if (entity == null && player != null && player.geyserId() == shape.getAttachedToEntityId()) entity = player;
        if (entity == null || player == null) return null;
        float feet = JAVA_POSITIONS || !(entity instanceof org.geysermc.geyser.entity.type.player.PlayerEntity) ? 0 : EYES;
        var to = player.getPosition().add(0, JAVA_POSITIONS ? EYES : 0, 0)
                .sub(entity.getPosition().sub(0, feet, 0).add(shape.getPosition()));
        return to.lengthSquared() < 1.0e-6f ? org.cloudburstmc.math.vector.Vector3f.UNIT_Y : to.normalize();
    }

    private static final float MOUNT_DROP = TextDisplayHandler.mountDrop();

    /** Text displays that ride an entity: Java draws them at its passenger point, Geyser lower. */
    private void mountedDisplays(GeyserSession session, ClientboundSetPassengersPacket packet) {
        var vehicle = session.getEntityCache().getEntityByJavaId(packet.getEntityId());
        if (vehicle == null) return;
        for (int id : packet.getPassengerIds()) {
            if (!(session.getEntityCache().getEntityByJavaId(id) instanceof org.geysermc.geyser.entity.type.TextDisplayEntity display)) continue;
            float rise = MOUNT_DROP;
            if (vehicle instanceof org.geysermc.geyser.entity.type.LivingEntity) {
                float height = vehicle.getBoundingBoxHeight();
                var seat = com.siberanka.twilight.integration.display.JavaSeats.of(vehicle.getEntityType().name(), height,
                        vehicle.getJavaDefinition().height());
                if (seat != null) rise += seat.getY() - height;
            }
            float blocks = rise;
            shapes(session).ifPresent(shapes -> shapes.rise(display.geyserId(), blocks));
        }
    }

    /** Alignment flags and line width per text display, per session (weak keys: closed sessions are released). */
    private final Map<Object, TextDisplayState> textDisplays =
            java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    /**
     * Colour, overlay and last Java title of every boss bar of a session: titles arrive without the
     * style after the first packet, and a style change must re-send the title with the new marker.
     * Sessions are weak keys, so bars of closed sessions are released.
     */
    private final Map<GeyserSession, Map<java.util.UUID, BossBarState>> bossBars =
            java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());
    private final Map<GeyserSession, HudAnchorBars> hudAnchorBars =
            java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());
    /** Packets a rewrite asks to translate after the current one (same thread). */
    private final ThreadLocal<List<Packet>> followUps = ThreadLocal.withInitial(ArrayList::new);

    private static final class BossBarState {
        int colour = -1;
        int overlay;
        Object title;
        String marker = "";
    }

    /** The boss bar handler of each session's connection, if it takes one (weak keys). */
    private final Map<GeyserSession, java.util.Optional<BossNameHandler>> bossHandlers =
            java.util.Collections.synchronizedMap(new java.util.WeakHashMap<>());

    private boolean percentNames(GeyserSession session) {
        return bossHandlers.getOrDefault(session, java.util.Optional.empty()).isPresent();
    }

    /** Before Geyser adds a bar, with or without a layout in the player's pack. */
    private void beforeBossBar(GeyserSession session, TextLayoutTable table) {
        try {
            // Only the pack's own boss bar labels show a name as it is.
            bossHandlers.computeIfAbsent(session, BossNameHandler::attach)
                    .ifPresent(handler -> handler.ownLabels(table != null && table.layers(TextLayoutTable.BOSS_LAYERS)));
            BossBarOrder.keep(session.getEntityCache());
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            logOnce(BossBarOrder.class, failure);
        }
    }

    private ClientboundBossEventPacket bossBar(GeyserSession session, ClientboundBossEventPacket packet,
                                               TextLayoutTable table) throws ReflectiveOperationException {
        HudAnchorBars anchors = hudAnchorBars.get(session);
        try {
            if (anchors != null && anchors.synthetic(packet.getUuid())) return packet;
            if (packet.getAction() == org.geysermc.mcprotocollib.protocol.data.game.BossBarAction.REMOVE && anchors != null) {
                followUps.get().addAll(anchors.remove(packet.getUuid()));
            }
            if (packet.getAction() == org.geysermc.mcprotocollib.protocol.data.game.BossBarAction.ADD && anchors != null) {
                followUps.get().addAll(anchors.moveBehind(packet.getUuid(), packet));
            }
        } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
            logOnce(HudAnchorBars.class, failure);
        }
        Map<java.util.UUID, BossBarState> bars = bossBars.computeIfAbsent(session, ignored -> new ConcurrentHashMap<>());
        if (packet.getAction() == org.geysermc.mcprotocollib.protocol.data.game.BossBarAction.REMOVE) {
            bars.remove(packet.getUuid());
            return packet;
        }
        BossBarState state = bars.computeIfAbsent(packet.getUuid(), ignored -> new BossBarState());
        if (packet.getColor() != null) state.colour = packet.getColor().ordinal();
        if (packet.getDivision() != null) state.overlay = packet.getDivision().ordinal();
        String colour = state.colour < 0 || state.colour >= BOSS_BAR_COLOURS.size() ? "" : BOSS_BAR_COLOURS.get(state.colour);
        String lead = TextSurfaces.bossBarMarker(table, colour, state.colour, state.overlay);
        // By name: Geyser relocates Adventure on some platforms, so getTitle() cannot be linked directly.
        Object title = TextSurfaces.get(packet, "Title");
        if (title == null) {
            // A style change: Geyser updates only the colour, so the marker in the name is sent again.
            if (!lead.equals(state.marker) && state.title != null) {
                followUps.get().add(TextSurfaces.with(
                        packet.withAction(org.geysermc.mcprotocollib.protocol.data.game.BossBarAction.UPDATE_TITLE),
                        "Title", state.title));
            }
            return packet;
        }
        state.title = title;
        state.marker = lead;
        if (!table.hudScreen().isEmpty()) {
            try {
                HudAnchorBars current = hudAnchorBars.computeIfAbsent(session, ignored -> new HudAnchorBars());
                String locale = session.locale() == null ? "en_us" : session.locale();
                HudAnchorBars.Split split = current.title(packet, title, table, translations(session), component -> {
                    try {
                        return GeyserMessages.convert(component, locale, true).length();
                    } catch (ReflectiveOperationException failure) {
                        throw new IllegalStateException(failure);
                    }
                }, bars.size() - 1);
                Object rest = split.rest();
                followUps.get().addAll(split.packets());
                // A name showing an anchor's layer already starts with the anchor marker (a hidden bar's own).
                if (split.anchored()) return TextSurfaces.with(packet, "Title", rest);
                if (rest != null) {
                    if (HudAnchorBars.blank(table, rest)) {
                        // Geyser drops trailing formatting codes: a name left without text would lose its marker.
                        return TextSurfaces.with(packet, "Title", lead.isEmpty() ? rest : AdventureTextLayout.prepend(rest, lead + " "));
                    }
                    // The rest (another plugin's lines merged into the HUD line) takes the usual layered layout.
                    packet = TextSurfaces.with(packet, "Title", split.javaRest());
                }
            } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                logOnce(HudAnchorBars.class, failure);
            }
        }
        // Layered names start with their own marker: the HUD shows other names whole, however long.
        java.util.function.Function<List<Object>, Object> encode = layers(session, table, TextLayoutTable.BOSS_LAYERS,
                lead);
        boolean[] layered = {false};
        java.util.function.Function<List<Object>, Object> tracked = encode == null ? null : components -> {
            Object encoded = encode.apply(components);
            layered[0] = encoded != null;
            return encoded;
        };
        TextSurfaces.Options options = new TextSurfaces.Options(translations(session), false, tracked, 1, true,
                table.layerCount(TextLayoutTable.BOSS_LAYERS));
        ClientboundBossEventPacket laidOut = TextSurfaces.rewrite(packet, table, options, TextLayout.Mode.CENTERED, "Title");
        // Layered titles carry the marker in their first block; others get it in front.
        return lead.isEmpty() || layered[0] ? laidOut : TextSurfaces.prepend(laidOut, "Title", lead);
    }

    /** Java's boss bar colour names in protocol order. */
    private static final List<String> BOSS_BAR_COLOURS = List.of("pink", "blue", "red", "green", "yellow", "purple", "white");

    /** Action bar and boss bar options: the generated HUD shows layered lines. */
    private TextSurfaces.Options hud(GeyserSession session, String surface) {
        // The action bar label is centred vertically: half of every added line moves it up.
        int lines = TextLayoutTable.ACTIONBAR_LAYERS.equals(surface) ? 2 : 1;
        Layout layout = source.layout(session);
        return new TextSurfaces.Options(translations(session), false,
                layers(session, layout == null ? null : layout.table(), surface, ""), lines, true,
                layout == null || layout.table() == null ? 4 : layout.table().layerCount(surface));
    }

    /**
     * Encodes the layers of a line for a surface whose generated UI shows them, or null. The result is
     * plain text that Geyser converts to exactly the encoded bytes (checked with Geyser's own conversion,
     * otherwise the line keeps the single-label layout).
     */
    private java.util.function.Function<List<Object>, Object> layers(GeyserSession session, TextLayoutTable current,
                                                                       String surface, String lead) {
        if (current == null || !current.layers(surface)) return null;
        boolean bossBar = TextLayoutTable.BOSS_LAYERS.equals(surface);
        int block = LayerEncoding.BLOCK_BYTES.get(surface);
        int first = LayerEncoding.FIRST_BLOCK_BYTES.get(surface);
        int characters = bossBar ? LayerEncoding.BOSS_CHARACTERS : Integer.MAX_VALUE;
        int spacer = current.minimumSpacer() <= 4 && current.maximumSpacer() >= 4 ? current.spacer(4) : -1;
        String locale = session.locale() == null ? "en_us" : session.locale();
        return components -> {
            try {
                List<String> legacy = new ArrayList<>();
                for (Object layer : components) {
                    // Boss bar names are white by themselves and short of characters.
                    legacy.add(LayerEncoding.compact(GeyserMessages.convert(layer, locale, false), current::isSpacer,
                            bossBar ? 'f' : (char) 0));
                }
                String encoded = bossBar
                        ? LayerEncoding.encodeBossBar(legacy, characters, LayerEncoding.LAYERED, lead, current.layerCount(surface), spacer)
                        : LayerEncoding.encode(legacy, first, block, characters, lead, current.layerCount(surface), spacer);
                if (encoded == null && dump != null) {
                    List<Integer> sizes = new ArrayList<>();
                    for (String layer : legacy) sizes.add(LayerEncoding.bytes(layer));
                    dump.record("LayerBytes " + surface, session.bedrockUsername(), sizes, legacy);
                }
                // Geyser's own limit counts the percent signs it adds; the handler takes them out again.
                if (encoded == null || bossBar && encoded.indexOf('%') >= 0
                        && (!percentNames(session) || BossNameHandler.escapedLength(encoded) + 2 > characters)) return null;
                Object candidate = AdventureTextLayout.plainText(components.getFirst(), encoded);
                return ("\u00a7r" + encoded).equals(GeyserMessages.convert(candidate, locale, true)) ? candidate : null;
            } catch (ReflectiveOperationException | RuntimeException failure) {
                logOnce(LayerEncoding.class, failure);
                return null;
            }
        };
    }

    /** Geyser's Java-to-Bedrock text conversion, resolved by name (Geyser may relocate Adventure). */
    private static final class GeyserMessages {
        private static final Map<String, java.lang.reflect.Method> METHODS = new ConcurrentHashMap<>();

        static String convert(Object component, String locale, boolean leadingReset) throws ReflectiveOperationException {
            String name = leadingReset ? "convertMessage" : "convertMessageRaw";
            java.lang.reflect.Method method = METHODS.get(name);
            if (method == null) {
                for (java.lang.reflect.Method candidate : org.geysermc.geyser.translator.text.MessageTranslator.class.getMethods()) {
                    Class<?>[] parameters = candidate.getParameterTypes();
                    if (candidate.getName().equals(name) && parameters.length == 2 && parameters[1] == String.class
                            && parameters[0].isInstance(component)) method = candidate;
                }
                if (method == null) throw new NoSuchMethodException("MessageTranslator." + name);
                METHODS.put(name, method);
            }
            return (String) method.invoke(null, component, locale);
        }
    }

    private static boolean numbersJava(Path pack) throws IOException {
        if (!Files.isRegularFile(pack)) return false;
        try (ZipFile zip = new ZipFile(pack.toFile())) {
            return zip.getEntry(TextLayoutTable.NUMBERS_PATH) != null;
        }
    }

    static TextLayoutTable readTable(Path pack) throws IOException {
        if (!Files.isRegularFile(pack)) return null;
        try (ZipFile zip = new ZipFile(pack.toFile())) {
            var entry = zip.getEntry(TextLayoutTable.PATH);
            if (entry == null) return null;
            if (entry.getSize() > 64L * 1024 * 1024) throw new IOException("Text layout table exceeds size limit");
            try (Reader reader = new InputStreamReader(zip.getInputStream(entry), StandardCharsets.UTF_8)) {
                return TextLayoutTable.fromJson(JsonParser.parseReader(reader).getAsJsonObject());
            }
        }
    }

    @Override public synchronized void close() {
        if (dump != null) dump.close();
        com.siberanka.twilight.geyser.GeyserEvents.unregisterAll(registrar);
        var translators = Registries.JAVA_PACKET_TRANSLATORS.get();
        for (Surface<?> surface : surfaces.values()) {
            if (surface.original != null) translators.replace(surface.type, surface, surface.original);
        }
    }

    private ClientboundOpenScreenPacket openScreen(GeyserSession session, ClientboundOpenScreenPacket packet,
                                                   TextLayoutTable table) throws ReflectiveOperationException {
        // Bedrock's own pocket layout keeps its centred native title; only glyph substitution applies there.
        // A pack whose pocket chest screens use the Java layout lays their titles out like desktop ones.
        boolean pocket = ClientUiProfile.of(session) == ClientUiProfile.POCKET && !table.pocketJavaLayout();
        if (!pocket && table.plainTitles() && TextSurfaces.CHEST_SCREENS.contains(packet.getType())) {
            return chestTitle(session, packet, table);
        }
        return TextSurfaces.openScreen(packet, table, pocket, translations(session),
                layers(session, table, TextLayoutTable.CHEST_LAYERS, ""));
    }

    /**
     * A chest title for a pack with plain title labels (see {@link TextLayoutTable#PLAIN_TITLE_BYTES}): a title
     * without custom characters goes out as it is and shows at Java's position in its own label; a laid-out
     * title follows a block of zero-width codes, so that only the labels left of Java's origin show it.
     */
    private ClientboundOpenScreenPacket chestTitle(GeyserSession session, ClientboundOpenScreenPacket packet,
                                                   TextLayoutTable table) throws ReflectiveOperationException {
        Object title = TextSurfaces.get(packet, "Title");
        if (!AdventureTextLayout.isComponent(title)) return packet;
        String locale = session.locale() == null ? "en_us" : session.locale();
        var translations = translations(session);
        Object plain = AdventureTextLayout.plainTitle(table, title, translations);
        if (plain != null && LayerEncoding.bytes(GeyserMessages.convert(plain, locale, true)) <= TextLayoutTable.PLAIN_TITLE_BYTES) {
            return plain == title ? packet : TextSurfaces.with(packet, "Title", plain);
        }
        ClientboundOpenScreenPacket laidOut = TextSurfaces.openScreen(packet, table, false, translations,
                layers(session, table, TextLayoutTable.CHEST_LAYERS, ""));
        // Geyser's leading reset and the filler make the plain block; the reset after it starts the laid-out text
        // as Geyser's own reset started it before, so the layer blocks keep their offsets.
        String filler = LayerEncoding.filler(TextLayoutTable.PLAIN_TITLE_BYTES - LayerEncoding.bytes(LayerEncoding.CLIENT_PREFIX));
        Object candidate = AdventureTextLayout.prepend(TextSurfaces.get(laidOut, "Title"), filler + LayerEncoding.CLIENT_PREFIX);
        String converted = GeyserMessages.convert(candidate, locale, true);
        if (converted.startsWith(LayerEncoding.CLIENT_PREFIX + filler + LayerEncoding.CLIENT_PREFIX)) {
            return TextSurfaces.with(laidOut, "Title", candidate);
        }
        // Geyser rewrote the zero-width block: the title is shown as Java sent it rather than off-screen.
        return packet;
    }

    private void logOnce(Class<?> type, Throwable failure) {
        if (loggedFailures.add(type.getName())) {
            logger.log(Level.WARNING, "Java text layout failed for " + type.getSimpleName()
                    + "; such text is shown unchanged. Further failures of this kind are not logged.", failure);
        }
    }

    @FunctionalInterface
    interface Rewrite<P> {
        P apply(GeyserSession session, P packet, TextLayoutTable table) throws ReflectiveOperationException;
    }

    private final class Surface<P extends Packet> extends PacketTranslator<P> implements com.siberanka.twilight.geyser.TranslatorChain.Link {
        private final Class<P> type;
        private final Rewrite<P> rewrite;
        private volatile PacketTranslator<? extends Packet> original;

        private Surface(Class<P> type, Rewrite<P> rewrite) {
            this.type = type;
            this.rewrite = rewrite;
        }

        @SuppressWarnings("unchecked")
        @Override public void translate(GeyserSession session, P packet) {
            try {
                if (packet instanceof ClientboundSystemChatPacket chat && chat.isOverlay()) {
                    PacketTranslator<ClientboundSetActionBarTextPacket> actionBar =
                            (PacketTranslator<ClientboundSetActionBarTextPacket>) Registries.JAVA_PACKET_TRANSLATORS.get()
                                    .get(ClientboundSetActionBarTextPacket.class);
                    if (actionBar != null) {
                        // Java shows both overlays identically; Bedrock's tip adds a box and loses layers.
                        // By name and reflection: Geyser relocates Adventure on some platforms.
                        Object content = TextSurfaces.get(chat, "Content");
                        for (var constructor : ClientboundSetActionBarTextPacket.class.getConstructors()) {
                            if (constructor.getParameterCount() == 1 && content != null
                                    && constructor.getParameterTypes()[0].isInstance(content)) {
                                actionBar.translate(session,
                                        (ClientboundSetActionBarTextPacket) constructor.newInstance(content));
                                return;
                            }
                        }
                    }
                }
            } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                logOnce(type, failure);
            }
            P forwarded = packet;
            Layout layout = null;
            try {
                layout = source.layout(session);
            } catch (RuntimeException failure) {
                logOnce(LayoutSource.class, failure);
            }
            TextLayoutTable current = layout == null ? null : layout.table();
            if (packet instanceof ClientboundBossEventPacket bar
                    && bar.getAction() == org.geysermc.mcprotocollib.protocol.data.game.BossBarAction.ADD) {
                beforeBossBar(session, current);
            }
            if (current == null && AdventureTextLayout.spriteObserver != null && CHAT.contains(type)
                    && !(packet instanceof ClientboundSystemChatPacket chat && chat.isOverlay())) {
                current = NO_GLYPHS;
            }
            if (current != null) {
                try {
                    LAYING_OUT.set(session);
                    try {
                        forwarded = rewrite.apply(session, packet, current);
                    } finally {
                        LAYING_OUT.remove();
                    }
                } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                    logOnce(type, failure);
                }
            } else if (layout != null && layout.numbersJava() && packet instanceof ClientboundSetObjectivePacket objective) {
                try {
                    forwarded = type.cast(TextSurfaces.hideNumbers(objective));
                } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                    logOnce(type, failure);
                }
            }
            if (dump != null) {
                try {
                    dump.record(type.getSimpleName(), session.bedrockUsername(), packet, forwarded);
                } catch (RuntimeException ignored) {
                    // Capture must not affect packet translation.
                }
            }
            ((PacketTranslator<P>) original).translate(session, forwarded);
            List<Packet> pending = followUps.get();
            if (pending.isEmpty()) return;
            List<Packet> next = List.copyOf(pending);
            pending.clear();
            for (Packet followUp : next) {
                if (type.isInstance(followUp)) translate(session, type.cast(followUp));
            }
        }

        @Override public boolean shouldExecuteInEventLoop() {
            return original.shouldExecuteInEventLoop();
        }

        @Override public Object next() {
            return original;
        }
    }
}
