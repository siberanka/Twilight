/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.datapack;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;
import java.util.Optional;
import java.util.OptionalInt;
import org.junit.jupiter.api.Test;

class ItemAppearanceTest {
    @Test
    void legacyForms() {
        ItemAppearance custom = appearance("carrot_on_a_stick{CustomModelData:12}");
        assertEquals(OptionalInt.of(12), custom.legacyCustomModelData());
        ItemAppearance dyed = appearance("leather_helmet{display:{color:16711680}}");
        assertEquals(OptionalInt.of(16711680), dyed.dyeColor());
        ItemAppearance head = appearance("player_head{SkullOwner:{Name:\"Steve\",Properties:{textures:[{Value:\"abc\"}]}}}");
        assertEquals(Optional.of("Steve"), head.profileName());
        assertEquals(Optional.of("abc"), head.profileTextures());
        ItemAppearance named = appearance("player_head{SkullOwner:\"Alex\"}");
        assertEquals(Optional.of("Alex"), named.profileName());
    }

    @Test
    void intCustomModelData() {
        ItemAppearance result = appearance("stick[custom_model_data=7]");
        assertEquals(OptionalInt.of(7), result.legacyCustomModelData());
    }

    @Test
    void compoundCustomModelData() {
        ItemAppearance result = appearance("stick[custom_model_data={floats:[1.5f,2],flags:[1b,false],strings:[\"a\"],colors:[I;255]}]");
        assertEquals(List.of(1.5f, 2.0f), result.modelFloats());
        assertEquals(List.of(true, false), result.modelFlags());
        assertEquals(List.of("a"), result.modelStrings());
        assertEquals(List.of(255), result.modelColors());
    }

    @Test
    void colorTriples() {
        ItemAppearance result = appearance("stick[custom_model_data={colors:[[1.0f,0.0f,0.5f]]}]");
        // The channels round to 255, 0 and 128, respectively.
        assertEquals(List.of(16711808), result.modelColors());
    }

    @Test
    void profileForms() {
        ItemAppearance list = appearance("player_head[profile={name:\"Steve\",properties:[{name:\"other\",value:\"ignored\"},{name:\"textures\",value:\"abc\"},{name:\"textures\",value:\"later\"}]}]");
        assertEquals(Optional.of("Steve"), list.profileName());
        assertEquals(Optional.of("abc"), list.profileTextures());
        ItemAppearance map = appearance("player_head[profile={name:\"Alex\",properties:{textures:[{value:\"xyz\"}]}}]");
        assertEquals(Optional.of("Alex"), map.profileName());
        assertEquals(Optional.of("xyz"), map.profileTextures());
        ItemAppearance string = appearance("player_head[profile=\"Sam\"]");
        assertEquals(Optional.of("Sam"), string.profileName());
        assertEquals(Optional.empty(), string.profileTextures());
    }

    @Test
    void equipment() {
        ItemAppearance asset = appearance("diamond_helmet[equippable={slot:\"head\",asset_id:\"demo:crown\"}]");
        assertEquals(Optional.of("head"), asset.equipmentSlot());
        assertEquals(Optional.of("demo:crown"), asset.equipmentAsset());
        ItemAppearance model = appearance("diamond_helmet[equippable={slot:\"head\",model:\"demo:helmet\"}]");
        assertEquals(Optional.of("head"), model.equipmentSlot());
        assertEquals(Optional.of("demo:helmet"), model.equipmentAsset());
    }

    @Test
    void dyeForms() {
        ItemAppearance direct = appearance("leather_helmet[dyed_color=255]");
        assertEquals(OptionalInt.of(255), direct.dyeColor());
        ItemAppearance compound = appearance("leather_helmet[dyed_color={rgb:255}]");
        assertEquals(OptionalInt.of(255), compound.dyeColor());
    }

    @Test
    void glint() {
        ItemAppearance forced = appearance("stick[enchantment_glint_override=false,enchantments={levels:{sharpness:1}}]");
        assertTrue(forced.hasGlintOverride());
        assertFalse(forced.glint());
        ItemAppearance modern = appearance("stick[enchantments={sharpness:1}]");
        assertFalse(modern.hasGlintOverride());
        assertTrue(modern.glint());
        ItemAppearance legacy = appearance("stick{Enchantments:[{id:\"x\",lvl:1}]}");
        assertFalse(legacy.hasGlintOverride());
        assertTrue(legacy.glint());
    }

    @Test
    void removalClears() {
        ItemAppearance result = appearance("stick[!custom_model_data]{CustomModelData:3}");
        assertEquals(OptionalInt.empty(), result.legacyCustomModelData());
    }

    @Test
    void wrongTypesWarn() {
        ItemAppearance result = appearance("stick[item_model=5]");
        assertEquals(Optional.empty(), result.itemModel());
        assertEquals(1, result.warnings().size());
    }

    @Test
    void longCustomModelData() {
        ItemAppearance result = appearance("stick{CustomModelData:3000000000L}");
        assertEquals(OptionalInt.empty(), result.legacyCustomModelData());
        assertEquals(1, result.warnings().size());
    }

    @Test
    void removedGlintOverride() {
        ItemAppearance result = appearance("stick[!enchantment_glint_override]{Enchantments:[{id:\"x\",lvl:1}]}");
        assertTrue(result.glint());
        assertFalse(result.hasGlintOverride());
    }

    private static ItemAppearance appearance(String text) {
        return ItemAppearance.of(ItemStackParser.parse(text, 0));
    }
}
