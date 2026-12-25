/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.text;

import io.netty.channel.embedded.EmbeddedChannel;
import org.cloudburstmc.protocol.bedrock.data.ServerboundLoadingScreenPacketType;
import org.cloudburstmc.protocol.bedrock.netty.BedrockPacketWrapper;
import org.cloudburstmc.protocol.bedrock.packet.BossEventPacket;
import org.cloudburstmc.protocol.bedrock.packet.ChangeDimensionPacket;
import org.cloudburstmc.protocol.bedrock.packet.ServerboundLoadingScreenPacket;
import org.junit.jupiter.api.Test;

import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class BossNameHandlerTest {
    @Test
    void onePercentSignStaysOne() {
        BossEventPacket packet = new BossEventPacket();
        packet.setTitle("+40 Mining XP (80%%%%) 5%%%%");
        BossNameHandler handler = new BossNameHandler();
        handler.ownLabels(true);
        EmbeddedChannel channel = new EmbeddedChannel(handler);
        channel.writeOutbound(BedrockPacketWrapper.create(0, 0, 0, packet, null));
        BedrockPacketWrapper sent = channel.readOutbound();
        // Bedrock formats the name once more when it arrives.
        assertEquals("+40 Mining XP (80%%) 5%%", ((BossEventPacket) sent.getPacket()).getTitle());
        assertEquals("80%".length() + 3, BossNameHandler.escapedLength("80%"));
        handler.ownLabels(false);
        packet.setTitle("80%%%%");
        channel.writeOutbound(BedrockPacketWrapper.create(0, 0, 0, packet, null));
        assertEquals("80%%%%", title(channel), "Bedrock's own label formats it again");
    }

    private static String title(EmbeddedChannel channel) {
        BedrockPacketWrapper sent = channel.readOutbound();
        return String.valueOf(((BossEventPacket) sent.getPacket()).getTitle());
    }

    private static void write(EmbeddedChannel channel, long bar, BossEventPacket.Action action) {
        BossEventPacket packet = new BossEventPacket();
        packet.setBossUniqueEntityId(bar);
        packet.setAction(action);
        channel.writeOutbound(BedrockPacketWrapper.create(0, 0, 0, packet, null));
    }

    @Test
    void barsSentAgainAreRemovedFirst() {
        EmbeddedChannel channel = new EmbeddedChannel(new BossNameHandler());
        write(channel, 1, BossEventPacket.Action.CREATE);
        write(channel, 2, BossEventPacket.Action.CREATE);
        write(channel, 1, BossEventPacket.Action.CREATE);
        write(channel, 2, BossEventPacket.Action.REMOVE);
        write(channel, 2, BossEventPacket.Action.CREATE);
        assertEquals("C1 C2 R1 C1 R2 C2 ", sent(channel));
    }

    @Test
    void aRepeatedNameIsNotSent() {
        EmbeddedChannel channel = new EmbeddedChannel(new BossNameHandler());
        for (String name : new String[]{"a", "a", "b", "b", "a"}) {
            BossEventPacket packet = new BossEventPacket();
            packet.setBossUniqueEntityId(1);
            packet.setAction(name.equals("a") && channel.outboundMessages().isEmpty()
                    ? BossEventPacket.Action.CREATE : BossEventPacket.Action.UPDATE_NAME);
            packet.setTitle(name);
            assertTrue(channel.writeOutbound(BedrockPacketWrapper.create(0, 0, 0, packet, null)));
        }
        StringBuilder names = new StringBuilder();
        while (channel.readOutbound() instanceof BedrockPacketWrapper wrapper) names.append(((BossEventPacket) wrapper.getPacket()).getTitle());
        assertEquals("aba", names.toString());
    }

    @Test
    void barsAreSentAgainAsTheyAreWhenALoadingScreenCloses() {
        EmbeddedChannel channel = new EmbeddedChannel(new BossNameHandler());
        channel.freezeTime();
        write(channel, 1, BossEventPacket.Action.CREATE);
        write(channel, 2, BossEventPacket.Action.CREATE);
        write(channel, 3, BossEventPacket.Action.CREATE);
        assertEquals("C1 C2 C3 ", sent(channel));
        later(channel);
        assertEquals("", sent(channel), "No loading screen");
        channel.writeOutbound(BedrockPacketWrapper.create(0, 0, 0, new ChangeDimensionPacket(), null));
        channel.readOutbound();
        write(channel, 1, BossEventPacket.Action.CREATE);
        write(channel, 2, BossEventPacket.Action.CREATE);
        write(channel, 3, BossEventPacket.Action.CREATE);
        write(channel, 2, BossEventPacket.Action.REMOVE);
        BossEventPacket health = new BossEventPacket();
        health.setBossUniqueEntityId(3);
        health.setAction(BossEventPacket.Action.UPDATE_PERCENTAGE);
        health.setHealthPercentage(.25f);
        channel.writeOutbound(BedrockPacketWrapper.create(0, 0, 0, health, null));
        sent(channel);
        loaded(channel);
        channel.advanceTimeBy(BossNameHandler.AGAIN[0], TimeUnit.MILLISECONDS);
        channel.runPendingTasks();
        BedrockPacketWrapper first = channel.readOutbound();
        assertEquals(1, ((BossEventPacket) first.getPacket()).getBossUniqueEntityId());
        BedrockPacketWrapper second = channel.readOutbound();
        assertEquals(3, ((BossEventPacket) second.getPacket()).getBossUniqueEntityId());
        assertEquals(.25f, ((BossEventPacket) second.getPacket()).getHealthPercentage());
        later(channel);
        assertEquals("C1 C3 ", sent(channel));
        later(channel);
        assertEquals("", sent(channel));
    }

    @Test
    void barsOfAWorldAlreadyLeftAreNotSentAgain() {
        EmbeddedChannel channel = new EmbeddedChannel(new BossNameHandler());
        channel.freezeTime();
        write(channel, 1, BossEventPacket.Action.CREATE);
        loaded(channel);
        channel.writeOutbound(BedrockPacketWrapper.create(0, 0, 0, new ChangeDimensionPacket(), null));
        while (channel.readOutbound() != null) { }
        later(channel);
        assertEquals("", sent(channel));
    }

    @Test
    void barsGeyserHasYetToSendAreLeftToIt() {
        EmbeddedChannel channel = new EmbeddedChannel(new BossNameHandler());
        channel.freezeTime();
        write(channel, 1, BossEventPacket.Action.CREATE);
        channel.writeOutbound(BedrockPacketWrapper.create(0, 0, 0, new ChangeDimensionPacket(), null));
        while (channel.readOutbound() != null) { }
        loaded(channel);
        channel.advanceTimeBy(BossNameHandler.AGAIN[0], TimeUnit.MILLISECONDS);
        channel.runPendingTasks();
        assertEquals("", sent(channel));
        write(channel, 1, BossEventPacket.Action.CREATE);
        assertEquals("R1 C1 ", sent(channel));
        later(channel);
        assertEquals("C1 ", sent(channel));
    }

    @Test
    void repeatedLoadingScreensDoNotMultiplyTheBars() {
        EmbeddedChannel channel = new EmbeddedChannel(new BossNameHandler());
        channel.freezeTime();
        write(channel, 1, BossEventPacket.Action.CREATE);
        sent(channel);
        for (int i = 0; i < 1000; i++) loaded(channel);
        later(channel);
        assertEquals("C1 ".repeat(BossNameHandler.AGAIN.length), sent(channel));
        loaded(channel);
        later(channel);
        assertEquals("C1 ".repeat(BossNameHandler.AGAIN.length), sent(channel), "The next one counts again");
    }

    private static void loaded(EmbeddedChannel channel) {
        ServerboundLoadingScreenPacket screen = new ServerboundLoadingScreenPacket();
        screen.setType(ServerboundLoadingScreenPacketType.END_LOADING_SCREEN);
        channel.writeInbound(BedrockPacketWrapper.create(0, 0, 0, screen, null));
    }

    private static void later(EmbeddedChannel channel) {
        channel.advanceTimeBy(10, TimeUnit.SECONDS);
        channel.runPendingTasks();
    }

    private static String sent(EmbeddedChannel channel) {
        StringBuilder sent = new StringBuilder();
        for (BedrockPacketWrapper wrapper; (wrapper = channel.readOutbound()) != null; ) {
            BossEventPacket packet = (BossEventPacket) wrapper.getPacket();
            sent.append(packet.getAction().name().charAt(0)).append(packet.getBossUniqueEntityId()).append(' ');
        }
        return sent.toString();
    }
}
