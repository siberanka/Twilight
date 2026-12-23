/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.geyser;

import org.geysermc.geyser.api.connection.GeyserConnection;
import org.geysermc.geyser.session.GeyserSession;

import java.util.Collection;
import java.util.Collections;
import java.util.Locale;
import java.util.Set;
import java.util.WeakHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

/** Notifies sessions that retain an older content generation. */
public final class RefreshNotice {
    private static final String MESSAGE = "This server has new Bedrock content. Reconnect to see it.";
    private final Logger logger;
    private final Set<GeyserConnection> notified = Collections.newSetFromMap(new WeakHashMap<>());

    /** The action to take for sessions with older content. */
    public enum Mode {
        NOTIFY, RECONNECT, SILENT;

        /** Parses a setting, using the default for unknown values. */
        public static Mode of(String value) {
            if (value == null) return NOTIFY;
            try {
                return valueOf(value.strip().toUpperCase(Locale.ROOT));
            } catch (IllegalArgumentException invalid) {
                return NOTIFY;
            }
        }
    }

    public RefreshNotice(Logger logger) {
        this.logger = logger;
    }

    /** Applies the chosen action once per session and returns the number reached. */
    public synchronized int apply(Mode mode, Collection<? extends GeyserConnection> old) {
        if (mode == Mode.SILENT) return 0;
        int count = 0;
        for (GeyserConnection connection : old) {
            if (!notified.add(connection)) continue;
            try {
                if (mode == Mode.RECONNECT) {
                    ((GeyserSession) connection).disconnect(MESSAGE);
                } else {
                    connection.sendMessage(MESSAGE);
                }
                count++;
            } catch (RuntimeException | LinkageError failure) {
                logger.log(Level.WARNING, "Could not notify a Bedrock player about refreshed content", failure);
            }
        }
        return count;
    }
}
