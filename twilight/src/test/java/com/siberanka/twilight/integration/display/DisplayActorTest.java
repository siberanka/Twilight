package com.siberanka.twilight.integration.display;

import org.cloudburstmc.protocol.bedrock.packet.RemoveEntityPacket;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DisplayActorTest {
    @Test void anEarlyUnscopedSpawnRequiresATrackedHitboxInTheSameSession() {
        var actor = new DisplayActor();
        assertTrue(actor.exposed(true, true, false));
        assertFalse(actor.exposed(false, false, false));
        assertTrue(actor.exposed(false, false, true));
        assertFalse(actor.exposed(false, true, true));
        actor.initialize(true);
        assertFalse(actor.exposed(true, true, true));
    }

    @Test void fullRestorationUsesAPoseRevisionEvenWhenThePoseDidNotChange() {
        assertEquals(9, DisplayActor.revision(4, true));
        assertEquals(8, DisplayActor.revision(4, false));
    }

    @Test
    void lateMarkRemovesTheActorAndFallbackRestoresTheLatestState() {
        var actor = new DisplayActor();
        var removals = new ArrayList<RemoveEntityPacket>();
        var spawns = new ArrayList<String>();
        actor.reconcile(true, true, 42, removals::add, () -> fail("spawn while marked"));
        actor.reconcile(true, true, 42, removals::add, () -> fail("spawn while marked"));
        assertTrue(actor.withheld());
        assertEquals(1, removals.size());
        assertEquals(42, removals.getFirst().getUniqueEntityId());
        actor.reconcile(true, false, 42, removals::add, () -> spawns.add("latest pose and item"));
        assertFalse(actor.withheld());
        assertEquals(List.of("latest pose and item"), spawns);
    }

    @Test
    void spawnWithAKnownMarkStaysWithheldAfterScopeOrCacheIdentityChanges() {
        var actor = new DisplayActor();
        actor.initialize(true);
        actor.reconcile(false, false, 42, ignored -> fail("remove after scope change"), () -> fail("spawn after scope change"));
        assertTrue(actor.withheld());
    }
}
