/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.text;

import com.siberanka.twilight.text.HeadSprites;
import com.siberanka.twilight.text.LayeredTextLayout;
import com.siberanka.twilight.text.SpriteFonts;
import com.siberanka.twilight.text.TextLayout;
import com.siberanka.twilight.text.TextLayoutTable;

import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Applies {@link TextLayout} to an Adventure component tree without linking against
 * Adventure: Geyser relocates it on Spigot, so methods are resolved by name from the
 * component's own classes. Styles, colours and the tree structure are preserved; only
 * text contents change, and unmeasurable components are preceded by spacers.
 */
final class AdventureTextLayout {
    private static final Map<Class<?>, Adventure> ADVENTURE = new ConcurrentHashMap<>();
    private static final Map<Class<?>, Boolean> COMPONENT_TYPES = new ConcurrentHashMap<>();
    static volatile java.util.function.Consumer<String> spriteObserver;

    private AdventureTextLayout() {}

    /** Sets the callback for observed atlas sprites, or clears it with null. */
    public static void observeSprites(java.util.function.Consumer<String> observer) {
        spriteObserver = observer;
    }

    /** Whether a value is an Adventure component, relocated or not. */
    static boolean isComponent(Object value) {
        return value != null && COMPONENT_TYPES.computeIfAbsent(value.getClass(), AdventureTextLayout::implementsComponent);
    }

    private static boolean implementsComponent(Class<?> type) {
        for (Class<?> current = type; current != null; current = current.getSuperclass()) {
            for (Class<?> contract : current.getInterfaces()) {
                if (contract.getName().endsWith("kyori.adventure.text.Component") || implementsComponent(contract)) return true;
            }
        }
        return false;
    }

    /** Lays out a chest title (relocated or not) and returns the rewritten component. */
    static Object layoutTitle(TextLayoutTable table, Object title) throws ReflectiveOperationException {
        return layoutTitle(table, title, false);
    }

    /** @param substituteOnly touch layout: replace glyphs without Java positioning (see {@link TextLayout#substitute}) */
    static Object layoutTitle(TextLayoutTable table, Object title, boolean substituteOnly)
            throws ReflectiveOperationException {
        return substituteOnly ? substitute(table, title, true) : layout(table, title, TextLayout.Mode.CONTAINER, null, true);
    }

    /**
     * Lays out text for a surface. Returns the same instance when nothing changes, which is
     * the common case for chat and entity names without custom font characters.
     */
    static Object layout(TextLayoutTable table, Object component, TextLayout.Mode mode)
            throws ReflectiveOperationException {
        return layout(table, component, mode, null);
    }

    /**
     * @param translations the string Java players see for a translation key that resource packs define,
     *                     or null (such argument-free translatable components are laid out as text)
     */
    static Object layout(TextLayoutTable table, Object component, TextLayout.Mode mode,
                         Function<String, String> translations) throws ReflectiveOperationException {
        return layout(table, component, mode, translations, false);
    }

    /** @param title a container title, whose uncoloured images Java darkens (see {@link TextLayoutTable#shade}) */
    static Object layout(TextLayoutTable table, Object component, TextLayout.Mode mode,
                         Function<String, String> translations, boolean title) throws ReflectiveOperationException {
        return layout(table, component, mode, translations, title, TextLayout.Align.CENTER);
    }

    /** @param align how Java aligns the lines of a text display (see {@link TextLayout.Align}) */
    static Object layout(TextLayoutTable table, Object component, TextLayout.Mode mode,
                         Function<String, String> translations, boolean title, TextLayout.Align align)
            throws ReflectiveOperationException {
        return layout(table, component, mode, translations, title, align, TextLayout.NO_ANCHOR_FILTER);
    }

    /** @param anchor the HUD anchor whose glyphs are drawn (see {@link TextLayout#layout(TextLayoutTable, List, TextLayout.Mode, TextLayout.Align, int)}) */
    static Object layout(TextLayoutTable table, Object component, TextLayout.Mode mode,
                         Function<String, String> translations, boolean title, TextLayout.Align align, int anchor)
            throws ReflectiveOperationException {
        return layout(table, component, mode, translations, title, align, anchor == TextLayout.NO_ANCHOR_FILTER ? null
                : (TextLayout.GlyphFilter) (index, font, codePoint) -> table.hudAnchor(font, codePoint) == anchor);
    }

    /** @param filter the visible glyphs that are drawn, null for all (see {@link TextLayout.GlyphFilter}) */
    static Object layout(TextLayoutTable table, Object component, TextLayout.Mode mode,
                         Function<String, String> translations, boolean title, TextLayout.Align align,
                         TextLayout.GlyphFilter filter) throws ReflectiveOperationException {
        Adventure adventure = Adventure.of(component);
        List<TextLayout.Segment> segments = segments(adventure, component, translations, title, table);
        TextLayout.Result result = TextLayout.layout(table, segments, mode, align, filter);
        boolean origin = mode == TextLayout.Mode.CONTAINER && table.containerOrigin() > 0;
        // Plain centred text stays as it is (today's behaviour); plain aligned text needs its padding.
        boolean aligned = align == TextLayout.Align.LEFT || align == TextLayout.Align.RIGHT;
        if (result.customCharacters() == 0 && !origin && (!aligned || unchanged(segments, result))) return component;
        List<String> texts = new ArrayList<>(result.texts());
        String lead = boldLead(table, segments, texts);
        Object rebuilt = rebuild(adventure, component, texts, new int[]{0}, translations, table);
        if (result.suffix().isEmpty() && lead.isEmpty()) return rebuilt;
        // An unstyled wrapper keeps the padding free of the text's own style: Bedrock widens bold spacers.
        Object wrapper = adventure.text("");
        if (!lead.isEmpty()) wrapper = adventure.append(wrapper, adventure.text(lead));
        wrapper = adventure.append(wrapper, rebuilt);
        return result.suffix().isEmpty() ? wrapper : adventure.append(wrapper, adventure.text(result.suffix()));
    }

    /** Whether one label could only approximate the line: Java moves back over characters it already drew. */
    static boolean movesBack(TextLayoutTable table, Object component, Function<String, String> translations,
                             boolean title) throws ReflectiveOperationException {
        return LayeredTextLayout.movesBack(table, segments(Adventure.of(component), component, translations, title, table));
    }

    /** Whether the layout only copied the text: no padding, every segment as it was. */
    private static boolean unchanged(List<TextLayout.Segment> segments, TextLayout.Result result) {
        if (!result.suffix().isEmpty()) return false;
        for (int index = 0; index < segments.size(); index++) {
            String text = segments.get(index).text();
            if (!result.texts().get(index).equals(text == null ? "" : text)) return false;
        }
        return true;
    }

    /**
     * Removes the spacers that start a line inside bold text and returns them, so they can precede the
     * component unstyled (Bedrock draws bold spacers wider, moving the whole line).
     */
    private static String boldLead(TextLayoutTable table, List<TextLayout.Segment> segments, List<String> texts) {
        for (int index = 0; index < texts.size(); index++) {
            String text = texts.get(index);
            if (text.isEmpty()) continue;
            if (!segments.get(index).bold() || segments.get(index).text() == null) return "";
            int end = 0;
            while (end < text.length() && table.isSpacer(text.codePointAt(end))) {
                end += Character.charCount(text.codePointAt(end));
            }
            texts.set(index, text.substring(end));
            return text.substring(0, end);
        }
        return "";
    }

    /**
     * The line as Bedrock layers when Java moves back over earlier characters (see {@link LayeredTextLayout}):
     * one component per layer, each a flat list of runs carrying their source component's full style
     * (spacer runs are unstyled). Null when the line fits one layer or cannot be layered.
     */
    static List<Object> layered(TextLayoutTable table, Object component, TextLayout.Mode mode,
                                Function<String, String> translations, boolean title) throws ReflectiveOperationException {
        return layered(table, component, mode, translations, title, 1);
    }

    /** @param linesPerUnit label lines per unit of vertical shift, see {@link LayeredTextLayout#layout} */
    static List<Object> layered(TextLayoutTable table, Object component, TextLayout.Mode mode,
                                Function<String, String> translations, boolean title, int linesPerUnit)
            throws ReflectiveOperationException {
        return layered(table, component, mode, translations, title, linesPerUnit, false);
    }

    /** @param shadows see {@link LayeredTextLayout#layout(TextLayoutTable, List, TextLayout.Mode, int, boolean)} */
    static List<Object> layered(TextLayoutTable table, Object component, TextLayout.Mode mode,
                                Function<String, String> translations, boolean title, int linesPerUnit,
                                boolean shadows) throws ReflectiveOperationException {
        return layered(table, component, mode, translations, title, linesPerUnit, shadows, LayeredTextLayout.MAX_LAYERS);
    }

    static List<Object> layered(TextLayoutTable table, Object component, TextLayout.Mode mode,
                                Function<String, String> translations, boolean title, int linesPerUnit,
                                boolean shadows, int maxLayers) throws ReflectiveOperationException {
        return layered(table, component, mode, translations, title, linesPerUnit, shadows, maxLayers,
                LayeredTextLayout.Relaxation.NONE);
    }

    static List<Object> layered(TextLayoutTable table, Object component, TextLayout.Mode mode,
                                Function<String, String> translations, boolean title, int linesPerUnit,
                                boolean shadows, int maxLayers, LayeredTextLayout.Relaxation relaxation)
            throws ReflectiveOperationException {
        Adventure adventure = Adventure.of(component);
        List<TextLayout.Segment> segments = new ArrayList<>(segments(adventure, component, translations, title, table));
        List<Object> styles = new ArrayList<>();
        effectiveStyles(adventure, component, null, styles, translations, table);
        if (shadows) {
            for (int index = 0; index < segments.size(); index++) {
                segments.set(index, segments.get(index).withShadowless(adventure.shadowless(styles.get(index))));
            }
        }
        LayeredTextLayout.Result result = LayeredTextLayout.layout(table, segments, mode, linesPerUnit, shadows, maxLayers, relaxation);
        if (result == null) return null;
        List<Object> layers = new ArrayList<>();
        for (int index = 0; index < result.count(); index++) {
            // Leading newlines move the layer down; unstyled, before any formatting code of the layer.
            layers.add(layer(adventure, "\n".repeat(result.lines().get(index)), result.layers().get(index), styles));
        }
        return layers;
    }

    private static Object layer(Adventure adventure, String lead, List<LayeredTextLayout.Run> runs, List<Object> styles)
            throws ReflectiveOperationException {
        Object root = adventure.text(lead);
        for (LayeredTextLayout.Run run : runs) {
            Object text = adventure.text(run.text());
            root = adventure.append(root, run.segment() < 0 ? text : adventure.withStyle(text, styles.get(run.segment())));
        }
        return root;
    }

    /** One layer of a text display: its component and how many Java text units lower it sits. */
    record DisplayLayer(Object component, int shift) {}

    /** Most text shapes one display may need: plates of tiles take two, text and icons over them one or two more. */
    private static final int DISPLAY_LAYERS = 6;

    /**
     * The layers of a text display's line, bottom first, when Java moves back over characters it already drew;
     * null when one label shows it (or it has several lines, wraps, or cannot be layered).
     */
    static List<DisplayLayer> displayLayers(TextLayoutTable table, Object component, Function<String, String> translations,
                                            int lineWidth) throws ReflectiveOperationException {
        Adventure adventure = Adventure.of(component);
        List<TextLayout.Segment> segments = segments(adventure, component, translations, false, table);
        if (!LayeredTextLayout.movesBack(table, segments)) return null;
        if (!(LayeredTextLayout.width(table, segments) <= lineWidth)) return null;
        for (LayeredTextLayout.Relaxation relaxation : List.of(LayeredTextLayout.Relaxation.NONE, LayeredTextLayout.Relaxation.NEAR)) {
            LayeredTextLayout.Result result = LayeredTextLayout.layout(table, segments, TextLayout.Mode.CENTERED, 1, false,
                    DISPLAY_LAYERS, relaxation);
            if (result == null || result.count() < 2) continue;
            List<Object> styles = new ArrayList<>();
            effectiveStyles(adventure, component, null, styles, translations, table);
            List<DisplayLayer> layers = new ArrayList<>();
            for (int index = 0; index < result.count(); index++) {
                layers.add(new DisplayLayer(layer(adventure, "", result.layers().get(index), styles), result.lines().get(index)));
            }
            return layers;
        }
        return null;
    }

    /**
     * A chest title that needs no layout (no custom character, nothing the layout would move): the component with
     * pack translations resolved, or null when the title needs the layout.
     */
    static Object plainTitle(TextLayoutTable table, Object component, Function<String, String> translations)
            throws ReflectiveOperationException {
        Adventure adventure = Adventure.of(component);
        List<TextLayout.Segment> segments = segments(adventure, component, translations, true, table);
        TextLayout.Result result = TextLayout.layout(table, segments, TextLayout.Mode.CONTAINER);
        if (result.customCharacters() > 0 || result.approximations() > 0) return null;
        List<String> texts = new ArrayList<>();
        for (TextLayout.Segment segment : segments) texts.add(segment.text() == null ? "" : segment.text());
        return rebuild(adventure, component, texts, new int[]{0}, translations, table);
    }

    /** The title's text runs with their fonts (no translations), for analysis. */
    static List<TextLayout.Segment> titleSegments(Object component) throws ReflectiveOperationException {
        return segments(Adventure.of(component), component, null, true, null);
    }

    /** The segments {@link #layout(TextLayoutTable, Object, TextLayout.Mode, Function, boolean, TextLayout.Align, TextLayout.GlyphFilter)} lays out. */
    static List<TextLayout.Segment> layoutSegments(TextLayoutTable table, Object component, Function<String, String> translations,
                                                   boolean title) throws ReflectiveOperationException {
        return segments(Adventure.of(component), component, translations, title, table);
    }

    /**
     * The component with the visible glyphs {@code hidden} names replaced by moves of their Java advance (see
     * {@link com.siberanka.twilight.text.OffsetTags}), so a later layout keeps everything else where Java draws it.
     */
    static Object withoutGlyphs(TextLayoutTable table, Object component, Function<String, String> translations,
                                java.util.function.BiPredicate<String, Integer> hidden) throws ReflectiveOperationException {
        Adventure adventure = Adventure.of(component);
        List<TextLayout.Segment> segments = segments(adventure, component, translations, false, table);
        List<String> texts = new ArrayList<>(segments.size());
        boolean changed = false;
        for (TextLayout.Segment segment : segments) {
            String text = segment.text();
            if (text == null) { texts.add(""); continue; }
            StringBuilder out = new StringBuilder(text.length());
            int[] codePoints = text.codePoints().toArray();
            for (int index = 0; index < codePoints.length; index++) {
                int codePoint = codePoints[index];
                if (codePoint == '\u00a7' && index + 1 < codePoints.length) {
                    out.appendCodePoint(codePoint).appendCodePoint(codePoints[++index]);
                    continue;
                }
                TextLayoutTable.Entry entry = table.lookup(segment.font(), codePoint);
                if (entry != null && entry.visible() && hidden.test(segment.font(), codePoint)) {
                    out.appendCodePoint(com.siberanka.twilight.text.OffsetTags.codePoint(Math.round(entry.advance())));
                    changed = true;
                } else {
                    out.appendCodePoint(codePoint);
                }
            }
            texts.add(out.toString());
        }
        return changed ? rebuild(adventure, component, texts, new int[]{0}, translations, table) : component;
    }

    /** {@code text} followed by the component (an unstyled parent, so the component keeps its style). */
    static Object prepend(Object component, String text) throws ReflectiveOperationException {
        Adventure adventure = Adventure.of(component);
        return adventure.append(adventure.text(text), component);
    }

    /** Plain text in the component family of {@code sample} (relocated Adventure or not). */
    static Object plainText(Object sample, String text) throws ReflectiveOperationException {
        return Adventure.of(sample).text(text);
    }

    /** Pre-order like {@link #collect}: each segment's style with everything it inherits. */
    private static void effectiveStyles(Adventure adventure, Object component, Object inherited, List<Object> styles,
                                        Function<String, String> translations, TextLayoutTable table) throws ReflectiveOperationException {
        Object style = adventure.inherit(adventure.style.invoke(component), inherited);
        styles.add(style);
        if (!adventure.isText(component) && !adventure.isTransparent(component)
                && adventure.translated(component, translations) == null && !spriteGlyph(adventure, component, table)) return;
        for (Object child : adventure.children(component)) effectiveStyles(adventure, child, style, styles, translations, table);
    }

    /** Glyph substitution only (touch layouts). */
    static Object substitute(TextLayoutTable table, Object component) throws ReflectiveOperationException {
        return substitute(table, component, false);
    }

    static Object substitute(TextLayoutTable table, Object component, boolean title) throws ReflectiveOperationException {
        Adventure adventure = Adventure.of(component);
        TextLayout.Result result = TextLayout.substitute(table, segments(adventure, component, null, title, table));
        if (result.customCharacters() == 0) return component;
        return rebuild(adventure, component, result.texts(), new int[]{0}, null, table);
    }

    /** Lays out plain default-font text, such as the signed content of a player chat message. */
    static String layout(TextLayoutTable table, String text, TextLayout.Mode mode) {
        TextLayout.Result result = TextLayout.layout(table, List.of(new TextLayout.Segment(text, null)), mode);
        return result.customCharacters() == 0 ? text : result.texts().getFirst() + result.suffix();
    }

    /** Fallback: Java text unchanged, preceded only by the spacers that reach Java's origin. */
    static Object originOnly(TextLayoutTable table, Object title) throws ReflectiveOperationException {
        Adventure adventure = Adventure.of(title);
        String origin = TextLayout.layout(table, List.of(new TextLayout.Segment(null, null))).texts().getFirst();
        return adventure.append(adventure.text(origin), title);
    }

    /** Segments without sprite glyphs (no table); kept for analysis callers. */
    private static List<TextLayout.Segment> segments(Adventure adventure, Object component,
                                                     Function<String, String> translations, boolean title)
            throws ReflectiveOperationException {
        return segments(adventure, component, translations, title, null);
    }

    private static List<TextLayout.Segment> segments(Adventure adventure, Object component,
                                                     Function<String, String> translations, boolean title, TextLayoutTable table)
            throws ReflectiveOperationException {
        List<TextLayout.Segment> segments = new ArrayList<>();
        // A title's text is uncoloured (shaded) until a component sets a colour.
        collect(adventure, component, null, false, !title, segments, translations, table);
        return segments;
    }

    /** Pre-order: a text component's content precedes its children; other components are opaque. */
    private static void collect(Adventure adventure, Object component, String inheritedFont, boolean inheritedBold,
                                boolean inheritedColour, List<TextLayout.Segment> segments,
                                Function<String, String> translations, TextLayoutTable table) throws ReflectiveOperationException {
        String font = adventure.font(component, inheritedFont);
        boolean bold = adventure.bold(component, inheritedBold);
        boolean coloured = inheritedColour || adventure.coloured(component);
        String translated = adventure.translated(component, translations);
        boolean transparent = adventure.isTransparent(component);
        String[] sprite = adventure.sprite(component);
        String spriteFont = sprite == null ? null : SpriteFonts.font(sprite[0], sprite[1]);
        if (sprite != null && spriteObserver != null) {
            try {
                spriteObserver.accept(SpriteFonts.key(sprite[0], sprite[1]));
            } catch (Exception ignored) {
                // An observer must not affect rendering.
            }
        }
        boolean glyph = spriteFont != null && table != null && table.lookup(spriteFont, SpriteFonts.GLYPH) != null;
        if (!adventure.isText(component) && !transparent && translated == null && !glyph) {
            segments.add(new TextLayout.Segment(null, font, bold, !coloured));
            return;
        }
        segments.add(new TextLayout.Segment(glyph ? "\uFFFC" : translated != null ? translated : transparent ? "" : adventure.content(component), glyph ? spriteFont : font, bold,
                !coloured));
        for (Object child : adventure.children(component)) {
            collect(adventure, child, font, bold, coloured, segments, translations, table);
        }
    }

    private static Object rebuild(Adventure adventure, Object component, List<String> texts, int[] cursor,
                                  Function<String, String> translations, TextLayoutTable table) throws ReflectiveOperationException {
        String replacement = texts.get(cursor[0]++);
        boolean translated = adventure.translated(component, translations) != null;
        boolean transparent = adventure.isTransparent(component);
        boolean glyph = spriteGlyph(adventure, component, table);
        if (!adventure.isText(component) && !transparent && !translated && !glyph) {
            return replacement.isEmpty() ? component : adventure.append(adventure.text(replacement), component);
        }
        Object rebuilt = translated || glyph || transparent && !replacement.isEmpty() ? adventure.styled(adventure.text(replacement), component)
                : transparent ? component
                : replacement.equals(adventure.content(component)) ? component
                : adventure.withContent(component, replacement);
        List<?> children = adventure.children(component);
        if (children.isEmpty()) return rebuilt;
        List<Object> replaced = new ArrayList<>(children.size());
        boolean changed = false;
        for (Object child : children) {
            Object next = rebuild(adventure, child, texts, cursor, translations, table);
            changed |= next != child;
            replaced.add(next);
        }
        if (transparent && changed && rebuilt == component) rebuilt = adventure.styled(adventure.text(replacement), component);
        return changed || translated || glyph || transparent && rebuilt != component
                ? adventure.withChildren(rebuilt, replaced) : rebuilt;
    }

    private static boolean spriteGlyph(Adventure adventure, Object component, TextLayoutTable table)
            throws ReflectiveOperationException {
        if (table == null) return false;
        String[] sprite = adventure.sprite(component);
        if (sprite == null) return false;
        String font = SpriteFonts.font(sprite[0], sprite[1]);
        return font != null && table.lookup(font, SpriteFonts.GLYPH) != null;
    }

    /** Adventure access through the (possibly relocated) runtime classes of a component. */
    record Adventure(Class<?> component, Class<?> textComponent, Class<?> scoreComponent, Class<?> nbtComponent, Method children, Method withChildren,
                     Method style, Method font, Method keyString, Method content, Method withContent,
                     Method text, Method append, Method decoration, Object boldDecoration, Method color,
                     Class<?> objectComponent, Class<?> spriteContents, Method objectContents, Method atlas, Method sprite,
                     Class<?> headContents, Method headName, Method headId, Method headProperties, Method headHat,
                     Method propertyName, Method propertyValue) {
        static Adventure of(Object sample) throws ReflectiveOperationException {
            Adventure cached = ADVENTURE.get(sample.getClass());
            if (cached != null) return cached;
            String name = sample.getClass().getName();
            int split = name.indexOf(".text.");
            if (split < 0) throw new ClassNotFoundException("Not an Adventure component: " + name);
            String base = name.substring(0, split);
            ClassLoader loader = sample.getClass().getClassLoader();
            Class<?> component = Class.forName(base + ".text.Component", false, loader);
            Class<?> textComponent = Class.forName(base + ".text.TextComponent", false, loader);
            Class<?> style = Class.forName(base + ".text.format.Style", false, loader);
            Class<?> key = Class.forName(base + ".key.Key", false, loader);
            Class<?> decorations = Class.forName(base + ".text.format.TextDecoration", false, loader);
            Object bold = null;
            for (Object constant : decorations.getEnumConstants()) {
                if (((Enum<?>) constant).name().equals("BOLD")) bold = constant;
            }
            Class<?> objectComponent = optionalClass(base + ".text.ObjectComponent", loader);
            Class<?> spriteContents = optionalClass(base + ".text.object.SpriteObjectContents", loader);
            Method objectContents = null, atlas = null, sprite = null;
            if (objectComponent != null && spriteContents != null) {
                try {
                    objectContents = objectComponent.getMethod("contents");
                    atlas = spriteContents.getMethod("atlas");
                    sprite = spriteContents.getMethod("sprite");
                } catch (NoSuchMethodException ignored) {
                    objectContents = null;
                    atlas = null;
                    sprite = null;
                }
            }
            Class<?> headContents = optionalClass(base + ".text.object.PlayerHeadObjectContents", loader);
            Class<?> property = optionalClass(base + ".text.object.PlayerHeadObjectContents$ProfileProperty", loader);
            Method headName = null;
            Method headId = null;
            Method headProperties = null;
            Method headHat = null;
            Method propertyName = null;
            Method propertyValue = null;
            if (objectContents != null && headContents != null && property != null) {
                try {
                    headName = headContents.getMethod("name");
                    headId = headContents.getMethod("id");
                    headProperties = headContents.getMethod("profileProperties");
                    headHat = headContents.getMethod("hat");
                    propertyName = property.getMethod("name");
                    propertyValue = property.getMethod("value");
                } catch (NoSuchMethodException ignored) {
                    headContents = null;
                    headName = null;
                    headId = null;
                    headProperties = null;
                    headHat = null;
                    propertyName = null;
                    propertyValue = null;
                }
            } else {
                headContents = null;
            }
            Adventure adventure = new Adventure(component, textComponent,
                    optionalClass(base + ".text.ScoreComponent", loader), optionalClass(base + ".text.NBTComponent", loader),
                    component.getMethod("children"), component.getMethod("children", List.class),
                    component.getMethod("style"), style.getMethod("font"), key.getMethod("asString"),
                    textComponent.getMethod("content"), textComponent.getMethod("content", String.class),
                    component.getMethod("text", String.class), component.getMethod("append", component),
                    style.getMethod("decoration", decorations), bold, style.getMethod("color"),
                    objectComponent, spriteContents, objectContents, atlas, sprite,
                    headContents, headName, headId, headProperties, headHat, propertyName, propertyValue);
            ADVENTURE.put(sample.getClass(), adventure);
            return adventure;
        }

        boolean isText(Object value) { return textComponent.isInstance(value); }

        String[] sprite(Object value) throws ReflectiveOperationException {
            if (objectContents == null || !objectComponent.isInstance(value)) return null;
            Object contents = objectContents.invoke(value);
            if (spriteContents.isInstance(contents)) {
                return new String[]{(String) keyString.invoke(atlas.invoke(contents)),
                        (String) keyString.invoke(sprite.invoke(contents))};
            }
            if (headContents != null && headContents.isInstance(contents)) {
                String name = (String) headName.invoke(contents);
                UUID id = (UUID) headId.invoke(contents);
                List<?> properties = (List<?>) headProperties.invoke(contents);
                boolean hat = (Boolean) headHat.invoke(contents);
                String textures = null;
                for (Object property : properties) {
                    if ("textures".equals(propertyName.invoke(property))) {
                        textures = (String) propertyValue.invoke(property);
                        break;
                    }
                }
                String path = HeadSprites.path(name, id, textures, hat);
                return path == null ? null : new String[]{HeadSprites.ATLAS, path};
            }
            return null;
        }

        boolean isTransparent(Object value) {
            return scoreComponent != null && scoreComponent.isInstance(value)
                    || nbtComponent != null && nbtComponent.isInstance(value);
        }

        private static Class<?> optionalClass(String name, ClassLoader loader) {
            try {
                return Class.forName(name, false, loader);
            } catch (ClassNotFoundException ignored) {
                return null;
            }
        }

        /** The pack string of an argument-free translatable component, or null. */
        String translated(Object value, Function<String, String> translations) throws ReflectiveOperationException {
            if (translations == null || isText(value)) return null;
            Class<?> type = value.getClass();
            Method key = null, arguments = null;
            for (Class<?> contract : type.getInterfaces()) {
                if (!contract.getName().endsWith(".text.TranslatableComponent")) continue;
                key = contract.getMethod("key");
                arguments = contract.getMethod("arguments");
            }
            if (key == null || !((List<?>) arguments.invoke(value)).isEmpty()) return null;
            return translations.apply((String) key.invoke(value));
        }

        /** A text component carrying {@code source}'s style. */
        Object styled(Object text, Object source) throws ReflectiveOperationException {
            return component.getMethod("style", this.style.getReturnType()).invoke(text, this.style.invoke(source));
        }

        String font(Object value, String inherited) throws ReflectiveOperationException {
            Object key = font.invoke(style.invoke(value));
            return key == null ? inherited : (String) keyString.invoke(key);
        }

        /** {@code own} with every property it leaves unset taken from {@code parent} (null: none). */
        Object inherit(Object own, Object parent) throws ReflectiveOperationException {
            if (parent == null) return own;
            Class<?> styleType = this.style.getReturnType();
            Class<?> strategy = Class.forName(styleType.getName() + "$Merge$Strategy", false, styleType.getClassLoader());
            Object ifAbsent = null;
            for (Object constant : strategy.getEnumConstants()) {
                if (((Enum<?>) constant).name().equals("IF_ABSENT_ON_TARGET")) ifAbsent = constant;
            }
            return styleType.getMethod("merge", styleType, strategy).invoke(own, parent, ifAbsent);
        }

        /** A text component with exactly {@code style}. */
        Object withStyle(Object text, Object style) throws ReflectiveOperationException {
            return component.getMethod("style", this.style.getReturnType()).invoke(text, style);
        }

        /** Whether a (merged) style draws no shadow: a transparent shadow colour (Adventure 4.18+). */
        boolean shadowless(Object style) throws ReflectiveOperationException {
            Method method;
            try {
                method = style.getClass().getMethod("shadowColor");
            } catch (NoSuchMethodException older) {
                return false;
            }
            method.setAccessible(true);
            Object colour = method.invoke(style);
            if (colour == null) return false;
            Method value = colour.getClass().getMethod("value");
            value.setAccessible(true);
            return (((Number) value.invoke(colour)).intValue() >>> 24) == 0;
        }

        /** Whether the component sets its own text colour. */
        boolean coloured(Object value) throws ReflectiveOperationException {
            return color.invoke(style.invoke(value)) != null;
        }

        /** Whether Java renders the component bold: TRUE/FALSE set it, NOT_SET inherits. */
        boolean bold(Object value, boolean inherited) throws ReflectiveOperationException {
            String state = ((Enum<?>) decoration.invoke(style.invoke(value), boldDecoration)).name();
            return state.equals("NOT_SET") ? inherited : state.equals("TRUE");
        }

        String content(Object value) throws ReflectiveOperationException { return (String) content.invoke(value); }
        List<?> children(Object value) throws ReflectiveOperationException { return (List<?>) children.invoke(value); }
        Object withContent(Object value, String text) throws ReflectiveOperationException { return withContent.invoke(value, text); }
        Object withChildren(Object value, List<?> list) throws ReflectiveOperationException { return withChildren.invoke(value, list); }
        Object text(String value) throws ReflectiveOperationException { return text.invoke(null, value); }
        Object append(Object parent, Object child) throws ReflectiveOperationException { return append.invoke(parent, child); }
    }
}
