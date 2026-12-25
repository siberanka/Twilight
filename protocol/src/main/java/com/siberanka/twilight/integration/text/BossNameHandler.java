/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.text;

import com.siberanka.twilight.network.BedrockNetwork;
import io.netty.channel.Channel;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPromise;
import io.netty.util.ReferenceCountUtil;
import org.cloudburstmc.protocol.bedrock.data.ServerboundLoadingScreenPacketType;
import org.cloudburstmc.protocol.bedrock.netty.BedrockPacketWrapper;
import org.cloudburstmc.protocol.bedrock.netty.codec.packet.BedrockPacketCodec;
import org.cloudburstmc.protocol.bedrock.packet.BossEventPacket;
import org.cloudburstmc.protocol.bedrock.packet.ChangeDimensionPacket;
import org.cloudburstmc.protocol.bedrock.packet.ServerboundLoadingScreenPacket;

import java.lang.reflect.Method;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.TimeUnit;
import java.util.logging.Level;
import java.util.logging.Logger;

/**
 * Order of boss bars and percent signs in their names.
 *
 * <p>Geyser sends a session's bars again when the player has joined and after every world change. Bedrock keeps a bar
 * it already shows in its place and puts the ones it missed below, so every bar sent again is removed first and all of
 * them stack in the order in which they come ({@link BossBarOrder}).
 *
 * <p>A client drops all its bars when it closes the loading screen of a world, and Geyser sends them only once, often
 * before that. So they are sent again when the client says that the screen is closed, without removing them: a bar on
 * screen stays as it is.
 *
 * <p>Bedrock formats a name twice, once when it arrives and once in its own label, so Geyser writes four percent signs
 * for one. The pack's labels show the name as it is, and "80%" would read "80%%".
 */
final class BossNameHandler extends ChannelDuplexHandler {
    static final String NAME = "twilight-boss-names";
    /** What Geyser writes for one percent sign. */
    static final String ESCAPED = "%%%%";
    private static final Logger LOGGER = Logger.getLogger(BossNameHandler.class.getName());
    /** Milliseconds after a loading screen at which the bars are sent again; the second time in case the first was early. */
    static final long[] AGAIN = {200, 1500};
    /** Bars sent to the client as they are now, in the order of the stack; used on the channel's loop only. */
    private final Map<Long, BossEventPacket> shown = new LinkedHashMap<>();
    /** World changes so far; bars are sent again only for the last one. */
    private int worlds;
    /** The world whose loading screen closed last, and how many times its bars are still to be sent. */
    private int waitingFor;
    private int waiting;
    /** Whether Geyser has yet to send the bars of the world the player goes to. */
    private boolean worldChanged;
    /** Whether the served pack's own labels show the names. */
    private volatile boolean ownLabels;
    private boolean failed;

    /** Schedules installation after the packet codec when the channel is available. */
    static Optional<BossNameHandler> attach(Object geyserSession) {
        Channel channel = BedrockNetwork.channel(geyserSession);
        if (channel == null) return Optional.empty();
        BossNameHandler handler = new BossNameHandler();
        Runnable install = () -> {
            try {
                if (channel.isActive() && channel.pipeline().get(NAME) == null
                        && channel.pipeline().get(BedrockPacketCodec.NAME) != null) {
                    channel.pipeline().addAfter(BedrockPacketCodec.NAME, NAME, handler);
                }
            } catch (RuntimeException | LinkageError failure) {
                LOGGER.log(Level.WARNING, "Could not add the boss bar name handler", failure);
            }
        };
        BedrockNetwork.install(channel.eventLoop(), install);
        return Optional.of(handler);
    }

    void ownLabels(boolean own) {
        ownLabels = own;
    }

    static String unescape(String title) {
        return title.replace(ESCAPED, "%%");
    }

    /** Characters Geyser's name has with its escaping, which its limit counts. */
    static int escapedLength(String name) {
        int length = name.length();
        for (int index = name.indexOf('%'); index >= 0; index = name.indexOf('%', index + 1)) length += ESCAPED.length() - 1;
        return length;
    }

    @Override
    public void channelRead(ChannelHandlerContext ctx, Object message) throws Exception {
        if (!failed && message instanceof BedrockPacketWrapper wrapper
                && wrapper.getPacket() instanceof ServerboundLoadingScreenPacket screen
                && screen.getType() == ServerboundLoadingScreenPacketType.END_LOADING_SCREEN) {
            waitingFor = worlds;
            // A client that repeats the packet starts nothing new while bars wait to be sent again.
            if (waiting == 0) {
                waiting = AGAIN.length;
                for (long delay : AGAIN) ctx.executor().schedule(() -> again(ctx), delay, TimeUnit.MILLISECONDS);
            }
        }
        super.channelRead(ctx, message);
    }

    @Override
    public void write(ChannelHandlerContext ctx, Object message, ChannelPromise promise) throws Exception {
        if (!failed && message instanceof BedrockPacketWrapper wrapper) {
            try {
                if (wrapper.getPacket() instanceof ChangeDimensionPacket) {
                    worlds++;
                    worldChanged = true;
                } else if (wrapper.getPacket() instanceof BossEventPacket packet) {
                    boolean news = bar(ctx, packet);
                    if (!news) {
                        ReferenceCountUtil.release(message);
                        promise.trySuccess();
                        return;
                    }
                }
            } catch (ReflectiveOperationException | RuntimeException | LinkageError failure) {
                failed = true;
                LOGGER.log(Level.WARNING, "Boss bars pass unchanged for this session", failure);
            }
        }
        super.write(ctx, message, promise);
    }

    /**
     * @return whether the packet tells the client something new: HUD plugins repeat a name every tick, and the client
     *         lays out every label of the bar again each time
     */
    private boolean bar(ChannelHandlerContext ctx, BossEventPacket packet) throws ReflectiveOperationException {
        String title = packet.getTitle();
        if (ownLabels && title != null && title.contains(ESCAPED)) title(packet, unescape(title));
        long id = packet.getBossUniqueEntityId();
        BossEventPacket bar = shown.get(id);
        switch (packet.getAction()) {
            case REMOVE -> shown.remove(id);
            case CREATE -> {
                if (bar != null) {
                    BossEventPacket remove = new BossEventPacket();
                    remove.setBossUniqueEntityId(id);
                    remove.setAction(BossEventPacket.Action.REMOVE);
                    send(ctx, remove);
                    shown.remove(id);
                }
                shown.put(id, packet.clone());
                worldChanged = false;
            }
            case UPDATE_NAME -> {
                if (bar == null) return true;
                if (Objects.equals(bar.getTitle(), packet.getTitle())) return false;
                title(bar, packet.getTitle());
            }
            case UPDATE_PERCENTAGE -> {
                if (bar != null) bar.setHealthPercentage(packet.getHealthPercentage());
            }
            // Geyser fills in only the colour.
            case UPDATE_STYLE -> {
                if (bar != null) bar.setColor(packet.getColor());
            }
            default -> { }
        }
        return true;
    }

    private void again(ChannelHandlerContext ctx) {
        waiting--;
        if (failed || waitingFor != worlds || worldChanged || shown.isEmpty() || ctx.isRemoved() || !ctx.channel().isActive()) return;
        for (BossEventPacket bar : shown.values()) send(ctx, bar.clone());
        ctx.flush();
    }

    /** Geyser has no split-screen players: both sub client ids are always 0. */
    private static void send(ChannelHandlerContext ctx, BossEventPacket packet) {
        ctx.write(BedrockPacketWrapper.create(0, 0, 0, packet, null));
    }

    /** The parameter is a String or a CharSequence, depending on the protocol library. */
    private static void title(BossEventPacket packet, String title) throws ReflectiveOperationException {
        for (Method method : BossEventPacket.class.getMethods()) {
            if (method.getName().equals("setTitle") && method.getParameterCount() == 1
                    && method.getParameterTypes()[0].isAssignableFrom(String.class)) {
                method.invoke(packet, title);
                return;
            }
        }
        throw new NoSuchMethodException("BossEventPacket.setTitle");
    }
}
