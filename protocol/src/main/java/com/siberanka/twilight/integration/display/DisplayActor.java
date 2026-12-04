/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.display;

import org.cloudburstmc.protocol.bedrock.packet.RemoveEntityPacket;

import java.util.function.Consumer;

/** Bedrock presence of a display whose Java state remains in Geyser's cache. */
final class DisplayActor {
    private boolean withheld;

    void initialize(boolean suppress) {
        withheld = suppress;
    }

    /** Odd revisions import a pose, including the full pose of a restored actor. */
    static int revision(int sequence, boolean sendsPose) {
        return sequence * 2 + (sendsPose ? 1 : 0);
    }

    boolean withheld() {
        return withheld;
    }

    boolean exposed(boolean currentScope, boolean hasSpawnScope, boolean tracksHitbox) {
        return !withheld && (currentScope || !hasSpawnScope && tracksHitbox);
    }

    void reconcile(boolean current, boolean suppress, long uniqueId, Consumer<RemoveEntityPacket> remove, Runnable restore) {
        if (!current || withheld == suppress) return;
        withheld = suppress;
        if (suppress) {
            var packet = new RemoveEntityPacket();
            packet.setUniqueEntityId(uniqueId);
            remove.accept(packet);
        } else {
            restore.run();
        }
    }
}
