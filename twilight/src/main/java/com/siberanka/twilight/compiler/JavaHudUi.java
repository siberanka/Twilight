/*
 * Copyright (c) 2026 siberanka.
 * Licensed under the Twilight License (PolyForm Noncommercial 1.0.0 with additional terms); see LICENSE.
 */
package com.siberanka.twilight.compiler;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.siberanka.twilight.text.LayerEncoding;
import com.siberanka.twilight.text.TextLayoutTable;

/**
 * Bedrock HUD labels that show Java's layered action bar and boss bar text.
 *
 * <p>Plugins such as CustomNameplates draw text on a background image by moving the pen back
 * with negative spaces; one Bedrock label cannot. The action bar and every boss bar name get
 * extra labels at the vanilla label's position, one per further {@link LayerLabels layer}; the
 * vanilla label shows the first. Java draws no backdrop behind the action bar, so its Bedrock background is
 * cleared as well. The definitions are merged with the vanilla {@code hud} namespace; vanilla
 * labels are re-inserted with the same values plus a visibility binding.
 */
final class JavaHudUi {
    static final String PATH = "ui/hud_screen.json";
    /** Transparent texture for cleared backgrounds. */
    static final String CLEAR_TEXTURE = "textures/ui/twilight_clear";

    private JavaHudUi() {}

    static JsonObject hudScreen() {
        return hudScreen(java.util.Set.of(), java.util.Set.of());
    }

    /**
     * @param styled  boss bar colours drawn with the pack's sprites
     * @param sprites sprite names converted to {@link BossBars#BEDROCK_FOLDER} (colour and notch sprites)
     */
    static JsonObject hudScreen(java.util.Set<String> styled, java.util.Set<String> sprites) {
        return hudScreen(styled, sprites, java.util.Map.of());
    }

    static JsonObject hudScreen(java.util.Set<String> styled, java.util.Set<String> sprites,
                                java.util.Map<Integer, double[]> anchors) {
        JsonObject root = new JsonObject();
        root.addProperty("namespace", "hud");

        JsonArray titleModifications = new JsonArray();
        for (String frame : new String[]{"title_frame", "subtitle_frame"}) {
            JsonObject remove = new JsonObject();
            remove.addProperty("array_name", "controls");
            remove.addProperty("operation", "remove");
            remove.addProperty("control_name", frame);
            titleModifications.add(remove);
        }
        JsonArray titleFrames = new JsonArray();
        titleFrames.add(titleFrame("title", titleBackground(false), titleLabel(false),
                "#hud_title_text_string", TextLayoutTable.TITLE_LAYERS));
        titleFrames.add(titleFrame("subtitle", titleBackground(true), titleLabel(true),
                "#hud_subtitle_text_string", TextLayoutTable.SUBTITLE_LAYERS));
        titleModifications.addAll(LayerLabels.insertBack(titleFrames));
        JsonObject titleText = new JsonObject();
        titleText.add("modifications", titleModifications);
        root.add("hud_title_text", titleText);

        JsonObject actionbarLabel = new JsonObject();
        actionbarLabel.addProperty("type", "label");
        actionbarLabel.addProperty("anchor_from", "center");
        actionbarLabel.addProperty("anchor_to", "center");
        actionbarLabel.addProperty("color", "$tool_tip_text");
        actionbarLabel.addProperty("enable_profanity_filter", true);
        actionbarLabel.addProperty("layer", 31);
        actionbarLabel.addProperty("text", "$actionbar_text");
        actionbarLabel.addProperty("shadow", true);
        actionbarLabel.addProperty("localize", false);
        actionbarLabel.addProperty("alpha", "@hud.anim_actionbar_text_alpha_out");
        JsonObject actionbar = new JsonObject();
        actionbar.addProperty("texture", CLEAR_TEXTURE);
        actionbar.add("modifications", relabel("actionbar_message", "twilight_actionbar", actionbarLabel,
                LayerLabels.Source.variable("$actionbar_text", LayerLabels.HUD_EMPTY),
                LayerEncoding.BLOCK_BYTES.get(TextLayoutTable.ACTIONBAR_LAYERS)));
        root.add("hud_actionbar_text", actionbar);

        JsonObject bossBinding = new JsonObject();
        bossBinding.addProperty("binding_name", "#bossName");
        bossBinding.addProperty("binding_type", "collection");
        bossBinding.addProperty("binding_collection_name", "boss_bars");
        JsonObject bossLabel = new JsonObject();
        bossLabel.addProperty("type", "label");
        bossLabel.addProperty("color", "$boss_name_text_color");
        bossLabel.addProperty("enable_profanity_filter", true);
        bossLabel.addProperty("text", "#bossName");
        bossLabel.addProperty("anchor_from", "top_middle");
        bossLabel.addProperty("anchor_to", "top_middle");
        bossLabel.addProperty("shadow", true);
        // Java never clips a boss bar name; Bedrock's label would end at the 182-unit bar with an ellipsis.
        JsonArray unclipped = new JsonArray();
        unclipped.add("default");
        unclipped.add("default");
        bossLabel.add("size", unclipped);
        // Top-anchored like a chest title: layer line spacing lifts the first line (measured 4 October 2026).
        JsonArray lifted = new JsonArray();
        lifted.add(0);
        lifted.add(LayerLabels.FIRST_LINE_LIFT);
        bossLabel.add("offset", lifted);
        JsonObject bossPanel = new JsonObject();
        bossPanel.add("modifications", relabelBoss(bossLabel, bossBinding, !anchors.isEmpty()));
        root.add("boss_name_panel", bossPanel);

        // Bars Java draws transparent or with the pack's sprites start with a zero-width marker: no vanilla bar.
        JsonObject bar = new JsonObject();
        bar.add("offset", array(0, 10));
        bar.add("bindings", visibility(bossBinding, "(not " + startsWith(LayerEncoding.HIDDEN_BAR) + ")"));
        JsonObject barControl = new JsonObject();
        barControl.add("progress_bar_for_collections@common.progress_bar_for_collections", bar);
        JsonArray barControls = new JsonArray();
        barControls.add(barControl);
        for (String colour : styled) {
            barControls.add(styledBar(colour, sprites, bossBinding));
        }
        JsonObject removeBar = new JsonObject();
        removeBar.addProperty("array_name", "controls");
        removeBar.addProperty("operation", "remove");
        removeBar.addProperty("control_name", "progress_bar_for_collections");
        JsonArray healthModifications = new JsonArray();
        healthModifications.add(removeBar);
        healthModifications.addAll(LayerLabels.insertBack(barControls));
        JsonObject health = new JsonObject();
        health.add("modifications", healthModifications);
        root.add("boss_health_panel", health);
        if (!anchors.isEmpty()) {
            // Bedrock ignores collection_index outside grids: a grid gives every boss bar its own item. Items are
            // HUD_ITEM_HEIGHT percent of the screen tall, so they all sit at the top,
            // and each label is placed in percent of the screen scaled to the item.
            JsonArray labels = new JsonArray();
            for (int id : new java.util.TreeSet<>(anchors.keySet())) for (int layer = 0; layer < LayerEncoding.HUD_LAYERS; layer++) {
                // One label per draw layer: Java draws later glyphs over earlier ones, here higher layers do.
                String marker = LayerEncoding.hudAnchor(id, layer);
                if (marker == null) continue;
                double[] position = anchors.get(id);
                JsonObject label = new JsonObject();
                label.addProperty("type", "label");
                // The marker is formatting codes only (zero width); subtracting it would also strip the leading
                // spacers that keep the glyphs where Java draws them.
                label.addProperty("text", "#bossName");
                label.addProperty("anchor_from", "top_left");
                label.addProperty("anchor_to", position[1] >= 50 ? "bottom_middle" : "top_middle");
                JsonArray offset = new JsonArray();
                offset.add(percent(position[0]));
                offset.add(java.math.BigDecimal.valueOf(position[1]).multiply(java.math.BigDecimal.valueOf(100))
                        .divide(java.math.BigDecimal.valueOf(HUD_ITEM_HEIGHT)).stripTrailingZeros().toPlainString() + "%");
                label.add("offset", offset);
                label.addProperty("layer", 40 + (int) position[2] * LayerEncoding.HUD_LAYERS + layer);
                label.addProperty("alpha", position[3]);
                label.addProperty("shadow", false);
                label.addProperty("localize", false);
                // In grid items only the substring test works: "contains the marker".
                label.add("bindings", visibility(bossBinding, contains(marker)));
                JsonObject control = new JsonObject();
                control.add("twilight_hud_anchor_" + id + "_" + layer, label);
                labels.add(control);
            }
            JsonObject item = new JsonObject();
            item.addProperty("type", "panel");
            JsonArray itemSize = new JsonArray();
            itemSize.add("100%");
            itemSize.add(percent(100.0 / HUD_ITEMS));
            item.add("size", itemSize);
            item.add("controls", labels);
            root.add("twilight_hud_anchor_item", item);
            JsonObject grid = new JsonObject();
            grid.addProperty("type", "grid");
            JsonArray gridSize = new JsonArray();
            gridSize.add("100%");
            gridSize.add(percent(HUD_ITEM_HEIGHT * HUD_ITEMS));
            grid.add("size", gridSize);
            grid.addProperty("anchor_from", "top_left");
            grid.addProperty("anchor_to", "top_left");
            grid.add("grid_dimensions", array(1, HUD_ITEMS));
            grid.addProperty("grid_item_template", "hud.twilight_hud_anchor_item");
            grid.addProperty("collection_name", "boss_bars");
            grid.addProperty("grid_fill_direction", "vertical");
            JsonObject gridControl = new JsonObject();
            gridControl.add("twilight_hud_anchors", grid);
            JsonArray controls = new JsonArray();
            controls.add(gridControl);
            JsonObject rootPanel = new JsonObject();
            rootPanel.add("modifications", LayerLabels.insertBack(controls));
            root.add("root_panel", rootPanel);
        }
        return root;
    }

    /** Above a styled bar's sprites (layers 1 to 4, see {@link #styledBar}), below the HUD anchors (from 40). */
    static final int BOSS_NAME_LAYER = 5;

    /**
     * A boss bar of one colour drawn like Java's {@code BossHealthOverlay}: background sprite, notch
     * background, progress sprite cut at the progress, notch progress. Bedrock's own bar is one tinted
     * white texture, so the sprites are images of their own; the name's marker selects colour and notches.
     */
    private static JsonObject styledBar(String colour, java.util.Set<String> sprites, JsonObject bossBinding) {
        int colourIndex = BossBars.COLOURS.indexOf(colour);
        String colourMarker = LayerEncoding.styledBarColour(colourIndex);
        JsonArray images = new JsonArray();
        int layer = 1;
        String background = colour + "_background";
        if (sprites.contains(background)) images.add(spriteImage("background", background, layer, false, null, bossBinding));
        for (int notch = 0; notch < BossBars.NOTCHES.size(); notch++) {
            String sprite = BossBars.NOTCHES.get(notch) + "_background";
            if (sprites.contains(sprite)) {
                images.add(spriteImage("notch_background_" + notch, sprite, layer + 1, false,
                        LayerEncoding.styledBar(colourIndex, notch + 1), bossBinding));
            }
        }
        String progress = colour + "_progress";
        if (sprites.contains(progress)) images.add(spriteImage("progress", progress, layer + 2, true, null, bossBinding));
        for (int notch = 0; notch < BossBars.NOTCHES.size(); notch++) {
            String sprite = BossBars.NOTCHES.get(notch) + "_progress";
            if (sprites.contains(sprite)) {
                images.add(spriteImage("notch_progress_" + notch, sprite, layer + 3, true,
                        LayerEncoding.styledBar(colourIndex, notch + 1), bossBinding));
            }
        }
        JsonObject panel = new JsonObject();
        panel.addProperty("type", "panel");
        panel.addProperty("anchor_from", "top_middle");
        panel.addProperty("anchor_to", "top_middle");
        panel.add("size", array(182, 5));
        panel.add("offset", array(0, 10));
        panel.add("controls", images);
        panel.add("bindings", visibleWhen(bossBinding, colourMarker));
        JsonObject control = new JsonObject();
        control.add("twilight_boss_bar_" + colour, panel);
        return control;
    }

    private static JsonObject spriteImage(String name, String sprite, int layer, boolean progress, String marker,
                                          JsonObject bossBinding) {
        JsonObject image = new JsonObject();
        image.addProperty("type", "image");
        image.addProperty("texture", BossBars.BEDROCK_FOLDER + sprite);
        image.add("size", array(182, 5));
        image.addProperty("layer", layer);
        JsonArray bindings = marker == null ? new JsonArray() : visibleWhen(bossBinding, marker);
        if (progress) {
            // The same cut as Bedrock's own boss bar (common.filled_progress_bar_for_collections).
            image.addProperty("clip_direction", "left");
            image.addProperty("clip_pixelperfect", false);
            JsonObject clip = new JsonObject();
            clip.addProperty("binding_name", "#progress_percentage");
            clip.addProperty("binding_name_override", "#clip_ratio");
            clip.addProperty("binding_type", "collection");
            clip.addProperty("binding_collection_name", "boss_bars");
            bindings.add(clip);
        }
        if (!bindings.isEmpty()) image.add("bindings", bindings);
        JsonObject control = new JsonObject();
        control.add("twilight_boss_" + name, image);
        return control;
    }

    /**
     * Visible when the boss bar name has the styled bar {@code marker}. One substring test: Bedrock evaluates the
     * bindings of hidden controls too, and testing every place the marker can start at, for the 60 sprites of eight
     * bars, slowed all its UI animations to a quarter of their speed (measured 24 December 2026).
     */
    private static JsonArray visibleWhen(JsonObject bossBinding, String marker) {
        return visibility(bossBinding, contains(marker));
    }

    static String contains(String marker) {
        return "(not ((#bossName - '" + marker + "') = #bossName))";
    }

    /**
     * Whether the boss bar name starts with a bar marker, directly or after the layered marker (cut by UTF-8
     * length, measured live). {@code marker} excludes Geyser's leading reset.
     */
    static String startsWith(String marker) {
        String expression = "(" + prefixIs(LayerEncoding.CLIENT_PREFIX + marker) + " or "
                + prefixIs(LayerEncoding.CLIENT_PREFIX + LayerEncoding.LAYERED + marker);
        if (!marker.isEmpty()) {
            for (int p = 1; p < LayerEncoding.BOSS_PROFILES.size(); p++) {
                expression += " or " + prefixIs(LayerEncoding.CLIENT_PREFIX + LayerEncoding.LAYERED
                        + LayerEncoding.profileMark(p) + marker);
            }
        }
        return expression + ")";
    }

    /** Whether the boss bar name is a layered one (block labels) rather than one shown whole. */
    static String layered() {
        return prefixIs(LayerEncoding.CLIENT_PREFIX + LayerEncoding.LAYERED);
    }

    static String layeredProfile(int p) {
        if (p >= 1) {
            return prefixIs(LayerEncoding.CLIENT_PREFIX + LayerEncoding.LAYERED + LayerEncoding.profileMark(p));
        }
        return "(" + layered() + " and (not "
                + prefixIs(LayerEncoding.CLIENT_PREFIX + LayerEncoding.LAYERED + LayerEncoding.PROFILED) + "))";
    }

    private static String prefixIs(String prefix) {
        return "(('%." + LayerEncoding.bytes(prefix) + "s' * #bossName) = '" + prefix + "')";
    }

    /**
     * Height of one HUD anchor grid item, in percent of the screen. The items of all bars together must stay well
     * under a pixel: a bar's fill and its frame are different items, with other plugins' bars between them.
     * The grid is only as tall as its items: Bedrock works out the rows that fit in a grid, and a full-screen grid
     * with such items has 100,000 of them, which hangs the client.
     */
    static final double HUD_ITEM_HEIGHT = 0.001;
    /** Boss bars whose HUD anchor text is shown: Bedrock draws at most eight boss bars. */
    static final int HUD_ITEMS = 8;

    private static String percent(double value) {
        return java.math.BigDecimal.valueOf(value).stripTrailingZeros().toPlainString() + "%";
    }

    /**
     * For packs without a text layout: no runtime layer handles their names, so the plain boss bar label formats them
     * as Bedrock's own does ("80%" would read "80%%").
     */
    static JsonObject withBedrockNames(JsonObject hud) {
        localizeNames(hud.get("boss_name_panel"));
        return hud;
    }

    private static void localizeNames(JsonElement element) {
        if (element == null) return;
        if (element.isJsonArray()) element.getAsJsonArray().forEach(JavaHudUi::localizeNames);
        else if (element.isJsonObject()) {
            for (var entry : element.getAsJsonObject().entrySet()) {
                if (entry.getKey().equals("boss_name")) entry.getValue().getAsJsonObject().addProperty("localize", true);
                else localizeNames(entry.getValue());
            }
        }
    }

    /**
     * Boss names: a layered name is shown by the block labels (lower layers first, block 0 at the vanilla
     * label's place); any other name, however long, by one label showing it whole.
     * All of them are drawn above the sprites of the bar, as Java draws a bar first and its name after it.
     */
    private static JsonArray relabelBoss(JsonObject vanilla, JsonObject bossBinding, boolean anchors) {
        int first = LayerEncoding.FIRST_BLOCK_BYTES.get(TextLayoutTable.BOSS_LAYERS);
        int block = LayerEncoding.BLOCK_BYTES.get(TextLayoutTable.BOSS_LAYERS);
        LayerLabels.Source source = LayerLabels.Source.binding(bossBinding, "#bossName");
        JsonObject template = vanilla.deepCopy();
        template.remove("text");
        template.remove("bindings");
        template.addProperty("shadow", false);
        JsonArray controls = LayerLabels.layerLabels("twilight_boss_name", template, source, first, block);
        JsonObject top = vanilla.deepCopy();
        LayerLabels.showBlock(top, source, 0, first, block);
        JsonObject topControl = new JsonObject();
        topControl.add("twilight_boss_name_layer_0", top);
        controls.add(topControl);
        for (JsonElement control : controls) {
            JsonObject label = control.getAsJsonObject().entrySet().iterator().next().getValue().getAsJsonObject();
            label.getAsJsonArray("bindings").add(visibilityView(bossNameVisibility(layeredProfile(0), anchors)));
        }
        // The vanilla label shows every other name whole, with the same line spacing and lift.
        JsonObject whole = vanilla.deepCopy();
        whole.addProperty("localize", false);
        whole.addProperty("line_padding", LayerLabels.LINE_PADDING);
        JsonArray bindings = new JsonArray();
        bindings.add(bossBinding.deepCopy());
        bindings.add(visibilityView(bossNameVisibility("(not " + layered() + ")", anchors)));
        whole.add("bindings", bindings);
        JsonObject wholeControl = new JsonObject();
        wholeControl.add("boss_name", whole);
        controls.add(wholeControl);

        for (int p = 1; p < LayerEncoding.BOSS_PROFILES.size(); p++) {
            int[] sizes = LayerEncoding.BOSS_PROFILES.get(p);
            String prefix = "twilight_boss_name_p" + p;
            JsonArray profileControls = LayerLabels.layerLabels(prefix, template, source, sizes, sizes.length);
            JsonObject profileTop = vanilla.deepCopy();
            LayerLabels.showBlock(profileTop, source, 0, sizes);
            JsonObject profileTopControl = new JsonObject();
            profileTopControl.add(prefix + "_layer_0", profileTop);
            profileControls.add(profileTopControl);
            for (JsonElement control : profileControls) {
                JsonObject label = control.getAsJsonObject().entrySet().iterator().next().getValue().getAsJsonObject();
                label.getAsJsonArray("bindings").add(visibilityView(bossNameVisibility(layeredProfile(p), anchors)));
            }
            controls.addAll(profileControls);
        }
        for (JsonElement control : controls) {
            control.getAsJsonObject().entrySet().iterator().next().getValue().getAsJsonObject()
                    .addProperty("layer", BOSS_NAME_LAYER);
        }

        JsonObject remove = new JsonObject();
        remove.addProperty("array_name", "controls");
        remove.addProperty("operation", "remove");
        remove.addProperty("control_name", "boss_name");
        JsonArray modifications = new JsonArray();
        modifications.add(remove);
        modifications.addAll(LayerLabels.insertBack(controls));
        return modifications;
    }

    private static String bossNameVisibility(String expression, boolean anchors) {
        // HUD bars carry their marker right after Geyser's reset, never after a layered mark. A single prefix
        // test keeps the expression short: with every layered profile spelled out Bedrock showed all labels of
        // a layered name (CustomNameplates' panels) at once.
        return anchors ? "(" + expression + " and (not "
                + prefixIs(LayerEncoding.CLIENT_PREFIX + LayerEncoding.HIDDEN_BAR + LayerEncoding.HUD_ANCHOR) + "))"
                : expression;
    }

    private static JsonObject visibilityView(String expression) {
        JsonObject visible = new JsonObject();
        visible.addProperty("binding_type", "view");
        visible.addProperty("source_property_name", expression);
        visible.addProperty("target_property_name", "#visible");
        return visible;
    }

    private static JsonArray visibility(JsonObject bossBinding, String expression) {
        JsonArray bindings = new JsonArray();
        bindings.add(bossBinding.deepCopy());
        bindings.add(visibilityView(expression));
        return bindings;
    }

    private static JsonArray array(int... values) {
        JsonArray array = new JsonArray();
        for (int value : values) array.add(value);
        return array;
    }

    private static JsonObject titleFrame(String name, JsonObject background, JsonObject label, String property,
                                         String surface) {
        JsonObject binding = new JsonObject();
        binding.addProperty("binding_name", property);
        binding.addProperty("binding_type", "global");
        LayerLabels.Source source = LayerLabels.Source.binding(binding, property);
        int block = LayerEncoding.BLOCK_BYTES.get(surface);
        background.add("bindings", visibility(binding, "(('%." + block + "s' * " + property + ") = " + property + ")"));
        JsonArray controls = new JsonArray();
        JsonObject backgroundControl = new JsonObject();
        backgroundControl.add(name + "_background", background);
        JsonObject template = label.deepCopy();
        template.remove("text");
        template.remove("bindings");
        template.addProperty("shadow", false);
        // As in Bedrock's frame the box and the top label are the only siblings ("%sm" sizes the box from the
        // label); the lower layers sit in a zero-size panel at the same anchor, drawn one layer below.
        controls.add(backgroundControl);
        JsonObject top = label.deepCopy();
        LayerLabels.showBlock(top, source, 0, block);
        JsonObject topControl = new JsonObject();
        topControl.add(name, top);
        controls.add(topControl);
        JsonObject lower = new JsonObject();
        lower.addProperty("type", "panel");
        lower.add("size", array(0, 0));
        lower.addProperty("anchor_from", "top_middle");
        lower.addProperty("anchor_to", "top_middle");
        lower.addProperty("layer", -1);
        lower.add("controls", LayerLabels.layerLabels("twilight_" + name + "_text", template, source, block, block,
                LayerEncoding.layers(surface)));
        JsonObject lowerControl = new JsonObject();
        lowerControl.add("twilight_" + name + "_layers", lower);
        controls.add(lowerControl);
        JsonObject frame = new JsonObject();
        frame.addProperty("type", "panel");
        JsonArray size = new JsonArray();
        size.add("100%");
        size.add("100%cm");
        frame.add("size", size);
        frame.add("controls", controls);
        JsonObject result = new JsonObject();
        result.add("twilight_" + name + "_frame", frame);
        return result;
    }

    /**
     * Units the layer line padding lifts one title / subtitle line: the 4.5-unit lift of a normal label scaled
     * with the font (extra_large is 4 times, large 2 times the line height; measured 19 December 2026).
     */
    static final double TITLE_LIFT = LayerLabels.FIRST_LINE_LIFT * 4;
    static final double SUBTITLE_LIFT = LayerLabels.FIRST_LINE_LIFT * 2;

    private static JsonObject titleBackground(boolean subtitle) {
        JsonObject background = new JsonObject();
        background.addProperty("type", "image");
        JsonArray size = new JsonArray();
        size.add(subtitle ? "100%sm + 20px" : "100%sm + 30px");
        // Layer labels pull their lines together (line_padding), so the box cannot take its height from the
        // label: these are Bedrock's own heights for one line (label plus padding, measured 19 December 2026).
        size.add(subtitle ? "25px" : "45.5px");
        background.add("size", size);
        background.addProperty("texture", "textures/ui/hud_tip_text_background");
        if (subtitle) {
            background.add("offset", array(0, 16));
            background.addProperty("alpha", "$subtitle_bg");
            JsonArray variables = new JsonArray();
            variables.add(titleVariable("$subtitle_initially_visible", "$subtitle_bg", "@hud.anim_title_background_alpha_in"));
            variables.add(titleVariable("(not $subtitle_initially_visible)", "$subtitle_bg", "@hud.anim_subtitle_background_alpha_in"));
            background.add("variables", variables);
        } else {
            background.addProperty("alpha", "@hud.anim_title_background_alpha_in");
        }
        return background;
    }

    private static JsonObject titleLabel(boolean subtitle) {
        JsonObject label = new JsonObject();
        label.addProperty("type", "label");
        label.addProperty("anchor_from", "top_middle");
        label.addProperty("anchor_to", "top_middle");
        label.addProperty("color", "$title_command_text_color");
        label.addProperty("enable_profanity_filter", true);
        label.addProperty("layer", 31);
        label.addProperty("localize", false);
        label.addProperty("font_size", subtitle ? "large" : "extra_large");
        label.addProperty("text_alignment", "center");
        // Bedrock's offsets plus the lift the layer line padding takes away (measured 19 December 2026).
        JsonArray offset = new JsonArray();
        offset.add(subtitle ? 1 : 0);
        offset.add(subtitle ? 19 + SUBTITLE_LIFT : 6 + TITLE_LIFT);
        label.add("offset", offset);
        label.addProperty("shadow", "$show_shadow");
        JsonArray variables = new JsonArray();
        variables.add(titleVariable("(not $title_shadow)", "$show_shadow", false));
        variables.add(titleVariable("$title_shadow", "$show_shadow", true));
        if (subtitle) {
            label.addProperty("alpha", "$anim_type");
            variables.add(titleVariable("$subtitle_initially_visible", "$anim_type", 1.0));
            variables.add(titleVariable("(not $subtitle_initially_visible)", "$anim_type", "@hud.anim_subtitle_text_alpha_in"));
        }
        label.add("variables", variables);
        return label;
    }

    private static JsonObject titleVariable(String requirement, String name, Object value) {
        JsonObject variable = new JsonObject();
        variable.addProperty("requires", requirement);
        if (value instanceof Boolean flag) variable.addProperty(name, flag);
        else if (value instanceof Number number) variable.addProperty(name, number);
        else variable.addProperty(name, (String) value);
        return variable;
    }

    private static JsonArray relabel(String name, String prefix, JsonObject vanilla, LayerLabels.Source source,
                                     int blockBytes) {
        JsonObject label = vanilla.deepCopy();
        LayerLabels.showBlock(label, source, 0, blockBytes);
        JsonObject template = vanilla.deepCopy();
        template.remove("text");
        template.remove("bindings");
        // Lower layers carry the text Java draws without a shadow; the top (vanilla) label keeps it.
        template.addProperty("shadow", false);
        // Lower layers first, the vanilla label with the top layer last (drawn on top).
        JsonArray controls = LayerLabels.layerLabels(prefix, template, source, blockBytes, blockBytes,
                LayerEncoding.layers(TextLayoutTable.ACTIONBAR_LAYERS));
        JsonObject control = new JsonObject();
        control.add(name, label);
        controls.add(control);

        JsonObject remove = new JsonObject();
        remove.addProperty("array_name", "controls");
        remove.addProperty("operation", "remove");
        remove.addProperty("control_name", name);
        JsonArray modifications = new JsonArray();
        modifications.add(remove);
        modifications.addAll(LayerLabels.insertBack(controls));
        return modifications;
    }
}
