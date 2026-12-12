/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.datapack;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.OptionalInt;
import java.util.Set;

/** Appearance properties extracted from an item stack. */
public record ItemAppearance(String baseItem, Optional<String> itemModel, OptionalInt legacyCustomModelData,
        List<Float> modelFloats, List<Boolean> modelFlags, List<String> modelStrings, List<Integer> modelColors,
        Optional<String> profileTextures, Optional<String> profileName, Optional<String> equipmentSlot,
        Optional<String> equipmentAsset, OptionalInt dyeColor, Optional<String> trimPattern,
        Optional<String> trimMaterial, boolean hasGlintOverride, boolean glint, List<String> warnings) {
    /** Copies mutable lists supplied by callers. */
    public ItemAppearance {
        modelFloats = List.copyOf(modelFloats);
        modelFlags = List.copyOf(modelFlags);
        modelStrings = List.copyOf(modelStrings);
        modelColors = List.copyOf(modelColors);
        warnings = List.copyOf(warnings);
    }

    /** Extracts appearance properties from a parsed stack. */
    public static ItemAppearance of(ItemStackParser.ItemStack stack) {
        Builder b = new Builder();
        b.legacy(stack.legacyTag());
        b.components(stack.components());
        b.removals(stack.removedComponents());
        return new ItemAppearance(stack.id(), b.model, b.custom, b.floats, b.flags, b.strings, b.colors,
                b.textures, b.name, b.slot, b.asset, b.dye, b.pattern, b.material, b.override, b.glint,
                b.warnings);
    }

    private static final class Builder {
        private final List<String> warnings = new ArrayList<>();
        private Optional<String> model = Optional.empty();
        private OptionalInt custom = OptionalInt.empty();
        private List<Float> floats = List.of();
        private List<Boolean> flags = List.of();
        private List<String> strings = List.of();
        private List<Integer> colors = List.of();
        private Optional<String> textures = Optional.empty();
        private Optional<String> name = Optional.empty();
        private Optional<String> slot = Optional.empty();
        private Optional<String> asset = Optional.empty();
        private OptionalInt dye = OptionalInt.empty();
        private Optional<String> pattern = Optional.empty();
        private Optional<String> material = Optional.empty();
        private boolean override;
        private boolean glint;
        private boolean legacyGlint;
        private boolean storedGlint;
        private boolean modernGlint;

        private void warn(String field) {
            warnings.add("Invalid " + field);
        }

        private Nbt get(Nbt.CompoundTag compound, String key) {
            return compound == null ? null : compound.values().get(key);
        }

        private Nbt.CompoundTag compound(Nbt value, String field) {
            if (value instanceof Nbt.CompoundTag tag) {
                return tag;
            }
            if (value != null) {
                warn(field);
            }
            return null;
        }

        private Optional<String> string(Nbt value, String field, Optional<String> previous) {
            if (value instanceof Nbt.StringTag tag) {
                return Optional.of(tag.value());
            }
            if (value != null) {
                warn(field);
            }
            return previous;
        }

        private OptionalInt integer(Nbt value, String field, OptionalInt previous) {
            long number;
            if (value instanceof Nbt.ByteTag tag) {
                number = tag.value();
            } else if (value instanceof Nbt.ShortTag tag) {
                number = tag.value();
            } else if (value instanceof Nbt.IntTag tag) {
                number = tag.value();
            } else if (value instanceof Nbt.LongTag tag) {
                number = tag.value();
            } else {
                if (value != null) {
                    warn(field);
                }
                return previous;
            }
            if (number < Integer.MIN_VALUE || number > Integer.MAX_VALUE) {
                warn(field);
                return OptionalInt.empty();
            }
            return OptionalInt.of((int) number);
        }

        private Double number(Nbt value) {
            if (value instanceof Nbt.ByteTag tag) {
                return (double) tag.value();
            }
            if (value instanceof Nbt.ShortTag tag) {
                return (double) tag.value();
            }
            if (value instanceof Nbt.IntTag tag) {
                return (double) tag.value();
            }
            if (value instanceof Nbt.LongTag tag) {
                return (double) tag.value();
            }
            if (value instanceof Nbt.FloatTag tag) {
                return (double) tag.value();
            }
            if (value instanceof Nbt.DoubleTag tag) {
                return tag.value();
            }
            return null;
        }

        private Boolean bool(Nbt value, String field) {
            if (value instanceof Nbt.ByteTag tag && (tag.value() == 0 || tag.value() == 1)) {
                return tag.value() == 1;
            }
            if (value != null) {
                warn(field);
            }
            return null;
        }

        private List<Nbt> list(Nbt value, String field) {
            if (value instanceof Nbt.ListTag tag) {
                return tag.values();
            }
            if (value != null) {
                warn(field);
            }
            return null;
        }

        private void legacy(Nbt.CompoundTag tag) {
            if (tag == null) {
                return;
            }
            custom = integer(get(tag, "CustomModelData"), "CustomModelData", custom);
            Nbt.CompoundTag display = compound(get(tag, "display"), "display");
            dye = integer(get(display, "color"), "display.color", dye);
            Nbt owner = get(tag, "SkullOwner");
            if (owner instanceof Nbt.StringTag) {
                name = string(owner, "SkullOwner", name);
            } else if (owner != null) {
                Nbt.CompoundTag skull = compound(owner, "SkullOwner");
                name = string(get(skull, "Name"), "SkullOwner.Name", name);
                Nbt.CompoundTag properties = compound(get(skull, "Properties"), "SkullOwner.Properties");
                List<Nbt> entries = list(get(properties, "textures"), "SkullOwner.Properties.textures");
                if (entries != null && !entries.isEmpty()) {
                    Nbt.CompoundTag entry = compound(entries.get(0), "SkullOwner texture");
                    textures = string(get(entry, "Value"), "SkullOwner texture value", textures);
                }
            }
            trim(get(tag, "Trim"), "Trim");
            List<Nbt> enchantments = list(get(tag, "Enchantments"), "Enchantments");
            List<Nbt> stored = list(get(tag, "StoredEnchantments"), "StoredEnchantments");
            legacyGlint = enchantments != null && !enchantments.isEmpty();
            storedGlint = stored != null && !stored.isEmpty();
            glint = legacyGlint || storedGlint;
        }

        private void trim(Nbt value, String field) {
            Nbt.CompoundTag tag = compound(value, field);
            pattern = string(get(tag, "pattern"), field + ".pattern", pattern);
            material = string(get(tag, "material"), field + ".material", material);
        }

        private void components(Map<String, Nbt> values) {
            model = string(values.get("minecraft:item_model"), "item_model", model);
            Nbt cmd = values.get("minecraft:custom_model_data");
            if (cmd instanceof Nbt.CompoundTag tag) {
                modelData(tag);
            } else {
                custom = integer(cmd, "custom_model_data", custom);
            }
            profile(values.get("minecraft:profile"));
            Nbt.CompoundTag equipment = compound(values.get("minecraft:equippable"), "equippable");
            slot = string(get(equipment, "slot"), "equippable.slot", slot);
            Nbt assetValue = get(equipment, "asset_id");
            if (assetValue == null) {
                assetValue = get(equipment, "model");
            }
            asset = string(assetValue, "equippable asset", asset);
            Nbt dyed = values.get("minecraft:dyed_color");
            if (dyed instanceof Nbt.CompoundTag tag) {
                dyed = get(tag, "rgb");
            }
            dye = integer(dyed, "dyed_color", dye);
            trim(values.get("minecraft:trim"), "trim");
            Nbt enchantments = values.get("minecraft:enchantments");
            Nbt.CompoundTag enchantTag = compound(enchantments, "enchantments");
            if (enchantTag != null) {
                Nbt levels = get(enchantTag, "levels");
                if (levels == null) {
                    modernGlint = !enchantTag.values().isEmpty();
                } else {
                    Nbt.CompoundTag levelTag = compound(levels, "enchantments.levels");
                    modernGlint = levelTag != null && !levelTag.values().isEmpty();
                }
            }
            glint = legacyGlint || storedGlint || modernGlint;
            Boolean forced = bool(values.get("minecraft:enchantment_glint_override"), "glint override");
            if (forced != null) {
                override = true;
                glint = forced;
            }
        }

        private void modelData(Nbt.CompoundTag tag) {
            List<Nbt> values = list(get(tag, "floats"), "custom_model_data.floats");
            if (values != null) {
                List<Float> result = new ArrayList<>();
                for (Nbt value : values) {
                    Double number = number(value);
                    if (number == null || !Float.isFinite(number.floatValue())) {
                        warn("custom_model_data float");
                    } else {
                        result.add(number.floatValue());
                    }
                }
                floats = result;
            }
            values = list(get(tag, "flags"), "custom_model_data.flags");
            if (values != null) {
                List<Boolean> result = new ArrayList<>();
                for (Nbt value : values) {
                    Boolean flag = bool(value, "custom_model_data flag");
                    if (flag != null) {
                        result.add(flag);
                    }
                }
                flags = result;
            }
            values = list(get(tag, "strings"), "custom_model_data.strings");
            if (values != null) {
                List<String> result = new ArrayList<>();
                for (Nbt value : values) {
                    Optional<String> entry = string(value, "custom_model_data string", Optional.empty());
                    entry.ifPresent(result::add);
                }
                strings = result;
            }
            Nbt colorValue = get(tag, "colors");
            if (colorValue instanceof Nbt.IntArrayTag array) {
                List<Integer> result = new ArrayList<>();
                for (int value : array.values()) {
                    result.add(value);
                }
                colors = result;
            } else {
                values = list(colorValue, "custom_model_data.colors");
                if (values != null) {
                    List<Integer> result = new ArrayList<>();
                    for (Nbt value : values) {
                        OptionalInt color = color(value);
                        if (color.isPresent()) {
                            result.add(color.getAsInt());
                        }
                    }
                    colors = result;
                }
            }
        }

        private OptionalInt color(Nbt value) {
            if (!(value instanceof Nbt.ListTag triple)) {
                return integer(value, "custom_model_data color", OptionalInt.empty());
            }
            if (triple.values().size() != 3) {
                warn("custom_model_data color triple");
                return OptionalInt.empty();
            }
            int result = 0;
            for (Nbt channel : triple.values()) {
                Double number = number(channel);
                if (number == null || !Double.isFinite(number) || number < 0 || number > 1) {
                    warn("custom_model_data color channel");
                    return OptionalInt.empty();
                }
                result = (result << 8) | (int) Math.round(number * 255);
            }
            return OptionalInt.of(result);
        }

        private void profile(Nbt value) {
            if (value instanceof Nbt.StringTag) {
                name = string(value, "profile", name);
                return;
            }
            Nbt.CompoundTag tag = compound(value, "profile");
            name = string(get(tag, "name"), "profile.name", name);
            Nbt properties = get(tag, "properties");
            if (properties instanceof Nbt.ListTag entries) {
                for (Nbt entry : entries.values()) {
                    Nbt.CompoundTag property = compound(entry, "profile property");
                    Optional<String> propertyName = string(get(property, "name"), "profile property name", Optional.empty());
                    if (propertyName.isPresent() && propertyName.get().equals("textures")) {
                        textures = string(get(property, "value"), "profile texture value", textures);
                        break;
                    }
                }
            } else if (properties != null) {
                Nbt.CompoundTag propertyMap = compound(properties, "profile.properties");
                List<Nbt> entries = list(get(propertyMap, "textures"), "profile textures");
                if (entries != null && !entries.isEmpty()) {
                    Nbt.CompoundTag entry = compound(entries.get(0), "profile texture");
                    textures = string(get(entry, "value"), "profile texture value", textures);
                }
            }
        }

        private void removals(Set<String> removed) {
            if (removed.contains("minecraft:item_model")) {
                model = Optional.empty();
            }
            if (removed.contains("minecraft:custom_model_data")) {
                custom = OptionalInt.empty();
                floats = List.of();
                flags = List.of();
                strings = List.of();
                colors = List.of();
            }
            if (removed.contains("minecraft:profile")) {
                name = Optional.empty();
                textures = Optional.empty();
            }
            if (removed.contains("minecraft:equippable")) {
                slot = Optional.empty();
                asset = Optional.empty();
            }
            if (removed.contains("minecraft:dyed_color")) {
                dye = OptionalInt.empty();
            }
            if (removed.contains("minecraft:trim")) {
                pattern = Optional.empty();
                material = Optional.empty();
            }
            if (removed.contains("minecraft:enchantments")) {
                modernGlint = false;
                legacyGlint = false;
            }
            if (removed.contains("minecraft:stored_enchantments")) {
                storedGlint = false;
            }
            if (removed.contains("minecraft:enchantment_glint_override")) {
                override = false;
            }
            if (!override) {
                glint = legacyGlint || storedGlint || modernGlint;
            }
        }
    }
}
