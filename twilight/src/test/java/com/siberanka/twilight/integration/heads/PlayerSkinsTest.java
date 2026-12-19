/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.heads;

import org.junit.jupiter.api.Test;

import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;

final class PlayerSkinsTest {
    @Test
    void parsesOldAndNewLines() {
        Map<String, Long> seen = new HashMap<>();
        Map<String, String> profiles = new HashMap<>();
        PlayerSkins.parseLine("0123456789abcdef0123456789abcdef 1700000000", seen, profiles);
        assertEquals(Map.of("0123456789abcdef0123456789abcdef", 1700000000L), seen);
        assertEquals(Map.of(), profiles);

        PlayerSkins.parseLine("0123456789abcdef0123456789abcdef 1700000000 n/notch u/069a79f444e94726a5befca90e38aaf5 bad/x", seen, profiles);
        assertEquals(Map.of("n/notch", "0123456789abcdef0123456789abcdef",
                "u/069a79f444e94726a5befca90e38aaf5", "0123456789abcdef0123456789abcdef"), profiles);

        PlayerSkins.parseLine("zz 1", seen, profiles);
        PlayerSkins.parseLine("0123456789abcdef0123456789abcdef notanumber", seen, profiles);
        PlayerSkins.parseLine("", seen, profiles);
        assertEquals(Map.of("0123456789abcdef0123456789abcdef", 1700000000L), seen);
        assertEquals(Map.of("n/notch", "0123456789abcdef0123456789abcdef",
                "u/069a79f444e94726a5befca90e38aaf5", "0123456789abcdef0123456789abcdef"), profiles);
    }
}
