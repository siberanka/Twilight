/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.integration.text;

import com.siberanka.twilight.text.SpriteFonts;
import com.siberanka.twilight.text.TextLayout;
import com.siberanka.twilight.text.TextLayoutTable;
import org.junit.jupiter.api.Assumptions;
import org.junit.jupiter.api.Test;

import java.io.File;
import java.net.URL;
import java.net.URLClassLoader;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.*;

class ObjectSpriteLayoutTest {
    @Test
    void reportsPlayerHeadsAsHeadSprites() throws Exception {
        String classpath = System.getProperty("twilight.adventure5");
        Assumptions.assumeTrue(classpath != null && !classpath.isBlank());
        String[] paths = classpath.split(java.util.regex.Pattern.quote(File.pathSeparator));
        URL[] urls = new URL[paths.length];
        for (int i = 0; i < paths.length; i++) {
            urls[i] = new File(paths[i]).toURI().toURL();
        }
        try (URLClassLoader loader = new URLClassLoader(urls, ClassLoader.getPlatformClassLoader())) {
            Class<?> component = loader.loadClass("net.kyori.adventure.text.Component");
            Class<?> text = loader.loadClass("net.kyori.adventure.text.TextComponent");
            Class<?> contents = loader.loadClass("net.kyori.adventure.text.object.ObjectContents");
            Object headContents = contents.getMethod("playerHead", String.class).invoke(null, "Steve");
            Object head = component.getMethod("object", contents).invoke(null, headContents);
            TextLayoutTable empty = new TextLayoutTable(Map.of(), 0xF800, 32);
            List<String> observed = new ArrayList<>();
            AdventureTextLayout.spriteObserver = observed::add;
            try {
                assertSame(head, AdventureTextLayout.layout(empty, head, TextLayout.Mode.LEFT));
                assertEquals(List.of("twilight:heads|minecraft:n/steve/hat"), observed);
                TextLayoutTable table = new TextLayoutTable(Map.of(
                        SpriteFonts.font(com.siberanka.twilight.text.HeadSprites.ATLAS, "n/steve/hat"),
                        Map.of(0xFFFC, new TextLayoutTable.Entry(0xE200, -1, 0, 8, 8))), 0xF800, 32);
                Object result = AdventureTextLayout.layout(table, head, TextLayout.Mode.LEFT);
                assertTrue(((String) text.getMethod("content").invoke(result)).contains("\uE200"));
            } finally {
                AdventureTextLayout.spriteObserver = null;
            }
        }
    }

    @Test
    void replacesAtlasSpriteAndPreservesOtherComponents() throws Exception {
        String classpath = System.getProperty("twilight.adventure5");
        Assumptions.assumeTrue(classpath != null && !classpath.isBlank());
        String[] paths = classpath.split(java.util.regex.Pattern.quote(File.pathSeparator));
        URL[] urls = new URL[paths.length];
        for (int i = 0; i < paths.length; i++) {
            urls[i] = new File(paths[i]).toURI().toURL();
        }
        try (URLClassLoader loader = new URLClassLoader(urls, ClassLoader.getPlatformClassLoader())) {
            Class<?> component = loader.loadClass("net.kyori.adventure.text.Component");
            Class<?> text = loader.loadClass("net.kyori.adventure.text.TextComponent");
            Class<?> key = loader.loadClass("net.kyori.adventure.key.Key");
            Class<?> contents = loader.loadClass("net.kyori.adventure.text.object.ObjectContents");
            Class<?> builder = loader.loadClass("net.kyori.adventure.text.ObjectComponent$Builder");
            Class<?> componentBuilder = loader.loadClass("net.kyori.adventure.text.ComponentBuilder");
            Class<?> colorType = loader.loadClass("net.kyori.adventure.text.format.TextColor");
            Object atlas = key.getMethod("key", String.class).invoke(null, "minecraft:blocks");
            Object spriteKey = key.getMethod("key", String.class).invoke(null, "block/stone");
            Object spriteContents = contents.getMethod("sprite", key, key).invoke(null, atlas, spriteKey);
            Object objectBuilder = component.getMethod("object").invoke(null);
            builder.getMethod("contents", contents).invoke(objectBuilder, spriteContents);
            Object color = colorType.getMethod("color", int.class).invoke(null, 0x12AB34);
            componentBuilder.getMethod("color", colorType).invoke(objectBuilder, color);
            Object sprite = componentBuilder.getMethod("build").invoke(objectBuilder);
            Object headContents = contents.getMethod("playerHead", String.class).invoke(null, "Steve");
            Object head = component.getMethod("object", contents).invoke(null, headContents);
            Object root = component.getMethod("text", String.class).invoke(null, "a ");
            root = component.getMethod("append", component).invoke(root, sprite);
            root = component.getMethod("append", component).invoke(root,
                    component.getMethod("text", String.class).invoke(null, " b"));
            root = component.getMethod("append", component).invoke(root, head);
            TextLayoutTable table = new TextLayoutTable(Map.of(
                    SpriteFonts.font("minecraft:blocks", "block/stone"),
                    Map.of(0xFFFC, new TextLayoutTable.Entry(0xE200, -1, 0, 8, 8))), 0xF800, 32);
            List<String> observed = new ArrayList<>();
            AdventureTextLayout.spriteObserver = observed::add;
            try {
                Object result = AdventureTextLayout.layout(table, root, TextLayout.Mode.LEFT);
                // Left layout emits a pending space just before the next positioned glyph, so "a " may lend its
                // space to the sprite run; the visible text keeps the same order either way.
                String root0 = (String) text.getMethod("content").invoke(result);
                assertTrue(root0.equals("a ") || root0.equals("a"));
                List<?> children = (List<?>) component.getMethod("children").invoke(result);
                assertEquals(3, children.size());
                assertTrue(text.isInstance(children.get(0)));
                String glyphText = (String) text.getMethod("content").invoke(children.get(0));
                assertTrue(glyphText.contains("\uE200"));
                // The space may become a four-unit spacer; the letters and the glyph keep their order.
                assertEquals("a\uE200", (root0 + glyphText).replaceAll("[ \uF800-\uF8FF]", ""));
                assertEquals(color, component.getMethod("color").invoke(children.get(0)));
                assertEquals(" b", text.getMethod("content").invoke(children.get(1)));
                assertSame(head, children.get(2));
                assertTrue(observed.contains("minecraft:blocks|minecraft:block/stone"));
                TextLayoutTable empty = new TextLayoutTable(Map.of(), 0xF800, 32);
                assertSame(root, AdventureTextLayout.layout(empty, root, TextLayout.Mode.LEFT));
                assertSame(head, AdventureTextLayout.layout(table, head, TextLayout.Mode.LEFT));
            } finally {
                AdventureTextLayout.spriteObserver = null;
            }
        }
    }
}
