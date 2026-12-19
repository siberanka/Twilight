/* Copyright (c) 2026 siberanka. Twilight License (PolyForm Noncommercial 1.0.0 + terms), see LICENSE. */
package com.siberanka.twilight.compiler;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.siberanka.twilight.config.TwilightConfig;
import com.siberanka.twilight.source.ContentSource;
import com.siberanka.twilight.source.ResourceIndex;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.*;

class DisplayModelsDyeTest {
    @TempDir Path root;

    @Test
    void observedDyeBakesPixelsAndIndexesBothVariants() throws Exception {
        fixture("dyed", "[{\"type\":\"minecraft:dye\",\"default\":-1}]");
        try (ResourceIndex index = index()) {
            DisplayEntityResources displays = new DisplayEntityResources();
            DisplayModels models = new DisplayModels(index, null, new JavaModelResolver(index));
            List<String> notices = new ArrayList<>();
            assertEquals(2, models.addObservedModels(Set.of("model=t:dyed", "model=t:dyed|dye=ff0000"),
                    Set.of(), displays, notices));
            assertTrue(notices.isEmpty(), notices.toString());
            Map<String, byte[]> files = new HashMap<>();
            displays.finish(files);
            JsonObject keys = JsonParser.parseString(new String(files.get(DisplayEntityResources.INDEX),
                    StandardCharsets.UTF_8)).getAsJsonObject().getAsJsonObject("models");
            assertEquals(Set.of("t:dyed", "t:dyed|dye=ff0000"), keys.keySet());
            boolean red = false, darkRed = false, white = false, grey = false;
            for (var entry : files.entrySet()) {
                if (!entry.getKey().matches("textures/twilight/display_sheet[0-9]+\\.png")) continue;
                BufferedImage sheet = ImageIO.read(new ByteArrayInputStream(entry.getValue()));
                for (int y = 0; y < sheet.getHeight(); y++) for (int x = 0; x < sheet.getWidth(); x++) {
                    int pixel = sheet.getRGB(x, y);
                    red |= pixel == 0xFFFF0000;
                    darkRed |= pixel == 0xFF800000;
                    white |= pixel == 0xFFFFFFFF;
                    grey |= pixel == 0xFF808080;
                }
            }
            assertTrue(red && darkRed && white && grey);
        }
    }

    @Test
    void dyeWithoutDyeTintProducesNoVariant() throws Exception {
        fixture("plain", "[{\"type\":\"minecraft:constant\",\"value\":-1}]");
        try (ResourceIndex index = index()) {
            DisplayEntityResources displays = new DisplayEntityResources();
            DisplayModels models = new DisplayModels(index, null, new JavaModelResolver(index));
            assertEquals(0, models.addObservedModels(Set.of("model=t:plain|dye=ff0000"), Set.of(), displays,
                    new ArrayList<>()));
            Map<String, byte[]> files = new HashMap<>();
            displays.finish(files);
            assertFalse(files.containsKey(DisplayEntityResources.INDEX));
        }
    }

    private void fixture(String name, String tints) throws Exception {
        Path items = root.resolve("assets/t/items");
        Path models = root.resolve("assets/t/models/item");
        Path textures = root.resolve("assets/t/textures/item");
        Files.createDirectories(items);
        Files.createDirectories(models);
        Files.createDirectories(textures);
        Files.writeString(items.resolve(name + ".json"), "{\"model\":{\"type\":\"minecraft:model\",\"model\":\"t:item/" + name + "\",\"tints\":" + tints + "}}");
        Files.writeString(models.resolve(name + ".json"), "{\"textures\":{\"all\":\"t:item/" + name + "\"},\"elements\":[{\"from\":[0,0,0],\"to\":[16,16,16],\"faces\":{\"north\":{\"texture\":\"#all\",\"tintindex\":0}}}]}");
        BufferedImage image = new BufferedImage(2, 1, BufferedImage.TYPE_INT_ARGB);
        image.setRGB(0, 0, 0xFFFFFFFF);
        image.setRGB(1, 0, 0xFF808080);
        ImageIO.write(image, "PNG", textures.resolve(name + ".png").toFile());
    }

    private ResourceIndex index() throws Exception {
        return ResourceIndex.build(List.of(new ContentSource("test", ContentSource.Kind.RESOURCE_PACK, root, 1)),
                new TwilightConfig(false, true, false, false, 40, 100, 10_000_000, 1000, false, false, List.of(),
                        "auto", false, false, 3));
    }
}
