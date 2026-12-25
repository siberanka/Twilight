/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.text;

import io.netty.channel.embedded.EmbeddedChannel;
import org.cloudburstmc.protocol.bedrock.data.BuildPlatform;
import org.cloudburstmc.protocol.bedrock.netty.BedrockPacketWrapper;
import org.cloudburstmc.protocol.bedrock.packet.PlayerListPacket;
import org.junit.jupiter.api.Test;

import java.awt.Color;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

class TabNameHandlerTest {
    @Test
    void addCopiesAllFieldsAndPreservesOriginal() {
        UUID id = new UUID(1, 2);
        TabNames names = new TabNames();
        names.put(id, "Bedrock");
        PlayerListPacket.Entry entry = new PlayerListPacket.Entry(id);
        entry.setAction(PlayerListPacket.Action.REMOVE);
        entry.setEntityId(42);
        entry.setName("Java");
        entry.setXuid("xuid");
        entry.setPlatformChatId("chat");
        entry.setBuildPlatform(BuildPlatform.GOOGLE);
        entry.setTeacher(true);
        entry.setHost(true);
        entry.setSubClient(true);
        entry.setTrustedSkin(true);
        entry.setColor(Color.BLUE);
        PlayerListPacket.Entry unknown = new PlayerListPacket.Entry(new UUID(3, 4));
        PlayerListPacket packet = packet(PlayerListPacket.Action.ADD, entry);
        packet.getEntries().add(unknown);
        EmbeddedChannel channel = new EmbeddedChannel(new TabNameHandler(names));
        channel.writeOutbound(BedrockPacketWrapper.create(0, 0, 0, packet, null));
        BedrockPacketWrapper output = channel.readOutbound();
        PlayerListPacket result = (PlayerListPacket) output.getPacket();
        PlayerListPacket.Entry copy = result.getEntries().get(0);
        assertNotSame(packet, result);
        assertEquals(PlayerListPacket.Action.ADD, result.getAction());
        assertNotSame(entry, copy);
        assertEquals("Bedrock", copy.getName());
        assertEquals(id, copy.getUuid());
        assertEquals(PlayerListPacket.Action.REMOVE, copy.getAction());
        assertEquals(42, copy.getEntityId());
        assertEquals("xuid", copy.getXuid());
        assertEquals("chat", copy.getPlatformChatId());
        assertEquals(BuildPlatform.GOOGLE, copy.getBuildPlatform());
        assertSame(entry.getSkin(), copy.getSkin());
        assertTrue(copy.isTeacher());
        assertTrue(copy.isHost());
        assertTrue(copy.isSubClient());
        assertTrue(copy.isTrustedSkin());
        assertEquals(Color.BLUE, copy.getColor());
        assertSame(unknown, result.getEntries().get(1));
        assertEquals("Java", entry.getName());
        assertSame(entry, packet.getEntries().get(0));
        output.release();
        channel.finishAndReleaseAll();
    }

    @Test
    void anEntryWithoutAnActionTakesThePackets() {
        UUID id = new UUID(1, 2);
        TabNames names = new TabNames();
        names.put(id, "Bedrock");
        EmbeddedChannel channel = new EmbeddedChannel(new TabNameHandler(names));
        channel.writeOutbound(BedrockPacketWrapper.create(0, 0, 0,
                packet(PlayerListPacket.Action.ADD, new PlayerListPacket.Entry(id)), null));
        BedrockPacketWrapper output = channel.readOutbound();
        assertEquals(PlayerListPacket.Action.ADD, ((PlayerListPacket) output.getPacket()).getEntries().getFirst().getAction());
        output.release();
        channel.finishAndReleaseAll();
    }

    @Test
    void addWithoutMatchingNamePassesSamePacket() {
        PlayerListPacket packet = packet(PlayerListPacket.Action.ADD, new PlayerListPacket.Entry(new UUID(1, 2)));
        EmbeddedChannel channel = new EmbeddedChannel(new TabNameHandler(new TabNames()));
        channel.writeOutbound(BedrockPacketWrapper.create(0, 0, 0, packet, null));
        BedrockPacketWrapper output = channel.readOutbound();
        assertSame(packet, output.getPacket());
        output.release();
        channel.finishAndReleaseAll();
    }

    @Test
    void removePassesSamePacket() {
        UUID id = new UUID(1, 2);
        TabNames names = new TabNames();
        names.put(id, "Bedrock");
        PlayerListPacket packet = packet(PlayerListPacket.Action.REMOVE, new PlayerListPacket.Entry(id));
        EmbeddedChannel channel = new EmbeddedChannel(new TabNameHandler(names));
        channel.writeOutbound(BedrockPacketWrapper.create(0, 0, 0, packet, null));
        BedrockPacketWrapper output = channel.readOutbound();
        assertSame(packet, output.getPacket());
        output.release();
        channel.finishAndReleaseAll();
    }

    @Test
    void boundedNamesAllowUpdatesAndEmptyRemoval() {
        TabNames names = new TabNames();
        for (int i = 0; i < 4096; i++) {
            names.put(new UUID(0, i), "name");
        }
        UUID extra = new UUID(0, 4096);
        names.put(extra, "extra");
        assertEquals(4096, names.size());
        assertNull(names.get(extra));
        UUID first = new UUID(0, 0);
        names.put(first, "updated");
        assertEquals("updated", names.get(first));
        names.put(first, "");
        assertNull(names.get(first));
        assertEquals(4095, names.size());
        names.put(extra, "extra");
        names.put(extra, null);
        assertNull(names.get(extra));
        names.remove(new UUID(0, 1));
        assertEquals(4094, names.size());
        names.clear();
        assertEquals(0, names.size());
    }

    private static PlayerListPacket packet(PlayerListPacket.Action action, PlayerListPacket.Entry entry) {
        PlayerListPacket packet = new PlayerListPacket();
        packet.setAction(action);
        packet.getEntries().add(entry);
        return packet;
    }
}
