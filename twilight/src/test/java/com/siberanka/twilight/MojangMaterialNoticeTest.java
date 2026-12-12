/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight;

import java.util.List;
import java.util.Set;
import com.siberanka.twilight.compiler.BedrockPackCompiler.ExperimentalFeature;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class MojangMaterialNoticeTest {
    @Test
    void releaseGateRespectsConfigurationAndWithheldFeatures() {
        Set<ExperimentalFeature> withheld = Set.of(ExperimentalFeature.NATIVE_PARTICLES);
        assertFalse(ExperimentalFeature.active(ExperimentalFeature.NATIVE_PARTICLES, true, withheld));
        assertTrue(ExperimentalFeature.active(ExperimentalFeature.PLAYER_WEAPON_ANIMATIONS, true, withheld));
        assertFalse(ExperimentalFeature.active(ExperimentalFeature.PLAYER_WEAPON_ANIMATIONS, false, withheld));
    }

    @Test
    void withheldFeatureNoticeNamesTheSetting() {
        assertEquals("generation.native-particles is not part of this Twilight release and stays off.",
                TwilightPlugin.withheldFeatureNotice(ExperimentalFeature.NATIVE_PARTICLES));
    }

    @Test
    void featureConfigKeyUsesHyphens() {
        assertEquals("generation.pack-texture-deduplication",
                ExperimentalFeature.PACK_TEXTURE_DEDUPLICATION.configKey());
    }

    @Test
    void reportsEnabledSwitchesInConfigOrder() {
        assertNull(TwilightPlugin.mojangMaterialNotice(List.of()));
        assertEquals("Mojang material: generation.native-particles, generation.offhand-cosmetics, geyser.entity-textures download files made by "
                        + "Mojang (Minecraft EULA) on this server and use them in the Bedrock pack. "
                        + "Twilight itself ships none of them. See NOTICE.",
                TwilightPlugin.mojangMaterialNotice(List.of("generation.native-particles", "generation.offhand-cosmetics", "geyser.entity-textures")));
    }
}
