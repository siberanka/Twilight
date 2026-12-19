/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.proxy;

import com.siberanka.twilight.protocol.PackChannel;
import com.siberanka.twilight.text.SpriteFonts;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.BiPredicate;

/**
 * Chat atlas sprites shown to Bedrock players by the proxy. Twilight on that server learns them when
 * {@code ui.java-chat-sprites} is on and draws them after its next build. Sightings are bounded per server
 * and per run.
 */
final class SpriteSightings {
    static final int MAX_PER_SERVER = 1024;
    static final int MAX_SERVERS = 256;

    private final Map<String, Set<String>> reported = new ConcurrentHashMap<>();
    private final Map<String, Set<String>> pending = new ConcurrentHashMap<>();

    void seen(String server, String key) {
        String name = server.toLowerCase(Locale.ROOT);
        if (!reported.containsKey(name) && reported.size() >= MAX_SERVERS) return;
        if (key == null || key.isEmpty() || key.length() > PackChannel.MAX_DISPLAYED_KEY) return;
        int separator = key.indexOf('|');
        if (separator < 0 || separator != key.lastIndexOf('|')
                || !key.equals(SpriteFonts.key(key.substring(0, separator), key.substring(separator + 1)))) return;
        Set<String> known = reported.computeIfAbsent(name, ignored -> ConcurrentHashMap.newKeySet());
        if (known.size() >= MAX_PER_SERVER || !known.add(key)) return;
        pending.computeIfAbsent(name, ignored -> ConcurrentHashMap.newKeySet()).add(key);
    }

    void flush(java.util.function.Function<String, PackChannel.Key> keys, BiPredicate<String, byte[]> send) {
        for (Map.Entry<String, Set<String>> entry : pending.entrySet()) {
            PackChannel.Key signer = keys.apply(entry.getKey());
            if (signer == null) continue;
            List<String> batch = new ArrayList<>(PackChannel.MAX_DISPLAYED);
            for (String key : entry.getValue()) {
                batch.add(key);
                if (batch.size() == PackChannel.MAX_DISPLAYED) break;
            }
            if (batch.isEmpty()) continue;
            byte[] message = PackChannel.sprites(signer, System.currentTimeMillis(), batch);
            if (send.test(entry.getKey(), message)) entry.getValue().removeAll(batch);
        }
    }

    int pending() {
        return pending.values().stream().mapToInt(Set::size).sum();
    }
}
