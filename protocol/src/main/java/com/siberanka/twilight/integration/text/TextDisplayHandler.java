/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.text;

import com.siberanka.twilight.network.BedrockNetwork;
import io.netty.channel.Channel;
import io.netty.channel.ChannelDuplexHandler;
import io.netty.channel.ChannelHandlerContext;
import io.netty.channel.ChannelPromise;
import org.cloudburstmc.protocol.bedrock.data.debugshape.DebugShape;
import org.cloudburstmc.protocol.bedrock.netty.BedrockPacketWrapper;
import org.cloudburstmc.protocol.bedrock.netty.codec.packet.BedrockPacketCodec;
import org.cloudburstmc.protocol.bedrock.packet.DebugDrawerPacket;
import org.cloudburstmc.protocol.bedrock.packet.PlayerAuthInputPacket;

import java.util.List;
import java.util.function.Consumer;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Adds the further layers of text displays to the text shapes Geyser sends (see {@link TextDisplayLayers}). */
public final class TextDisplayHandler extends ChannelDuplexHandler {
    static final String NAME = "twilight-text-displays";
    private static final Logger LOGGER = Logger.getLogger(TextDisplayHandler.class.getName());
    private final TextDisplayLayers layers;
    private final Consumer<List<DebugShape>> sender;
    private boolean failed;
    private int inputs;

    /** @param sender sends shapes through Geyser and this handler */
    TextDisplayHandler(TextDisplayLayers layers, Consumer<List<DebugShape>> sender) {
        this.layers = layers;
        this.sender = sender;
    }

    /** Blocks by which this Geyser lowers a text display that rides an entity: Java draws it at the passenger point. */
    static float mountDrop() {
        try (java.io.InputStream in = Class.forName("org.geysermc.geyser.entity.type.TextDisplayEntity", false,
                TextDisplayHandler.class.getClassLoader()).getResourceAsStream("TextDisplayEntity.class")) {
            return in != null && lowersPassengers(in.readAllBytes()) ? 0.2f : 0;
        } catch (java.io.IOException | ReflectiveOperationException | LinkageError unknown) {
            return 0;
        }
    }

    /** Whether the class file has the float constant 0.2 (2.12.x subtracts it from the vehicle's height; nothing else uses it). */
    static boolean lowersPassengers(byte[] classFile) {
        for (int at = 0; at + 4 < classFile.length; at++) {
            if (classFile[at] == 4 && classFile[at + 1] == 0x3E && classFile[at + 2] == 0x4C
                    && (classFile[at + 3] & 0xFF) == 0xCC && (classFile[at + 4] & 0xFF) == 0xCD) return true;
        }
        return false;
    }

    /** Schedules installation after the packet codec when the channel is available. */
    static boolean attach(Object geyserSession, TextDisplayLayers layers, Consumer<List<DebugShape>> sender) {
        Channel channel = BedrockNetwork.channel(geyserSession);
        if (channel == null) return false;
        Runnable install = () -> {
            try {
                if (channel.isActive() && channel.pipeline().get(NAME) == null
                        && channel.pipeline().get(BedrockPacketCodec.NAME) != null) {
                    channel.pipeline().addAfter(BedrockPacketCodec.NAME, NAME, new TextDisplayHandler(layers, sender));
                }
            } catch (RuntimeException | LinkageError failure) {
                LOGGER.log(Level.WARNING, "Could not add the text display handler", failure);
            }
        };
        BedrockNetwork.install(channel.eventLoop(), install);
        return true;
    }

    /** Input packets (20 a second) between two looks at the viewer's direction. */
    private static final int INPUTS = 4;

    @Override
    public void channelRead(ChannelHandlerContext ctx, Object message) throws Exception {
        if (!failed && message instanceof BedrockPacketWrapper wrapper && wrapper.getPacket() instanceof PlayerAuthInputPacket
                && ++inputs % INPUTS == 0) {
            try {
                List<DebugShape> turned = layers.turned();
                if (!turned.isEmpty()) sender.accept(turned);
            } catch (RuntimeException | LinkageError failure) {
                failed = true;
                LOGGER.log(Level.WARNING, "Text display layers stopped for this session; packets pass unchanged", failure);
            }
        }
        super.channelRead(ctx, message);
    }

    @Override
    public void write(ChannelHandlerContext ctx, Object message, ChannelPromise promise) throws Exception {
        if (!failed && message instanceof BedrockPacketWrapper wrapper
                && wrapper.getPacket() instanceof DebugDrawerPacket packet) {
            try {
                List<DebugShape> expanded = layers.expand(packet.getShapes());
                if (expanded != packet.getShapes()) {
                    DebugDrawerPacket replacement = new DebugDrawerPacket();
                    replacement.getShapes().addAll(expanded);
                    wrapper.setPacket(replacement);
                }
            } catch (RuntimeException | LinkageError failure) {
                failed = true;
                LOGGER.log(Level.WARNING, "Text display layers stopped for this session; packets pass unchanged", failure);
            }
        }
        super.write(ctx, message, promise);
    }
}
