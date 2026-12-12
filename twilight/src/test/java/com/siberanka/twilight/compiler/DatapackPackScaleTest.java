package com.siberanka.twilight.compiler;

import com.siberanka.twilight.config.TwilightConfig;
import com.siberanka.twilight.source.ContentSource;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.io.TempDir;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import java.util.Set;
import java.util.zip.ZipFile;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DatapackPackScaleTest {
    @TempDir Path root;

    @Test void discoversAndCompilesFourThousandDistinctItems() throws Exception {
        Path resources = root.resolve("resources");
        Path definitions = resources.resolve("assets/scale/items");
        Path models = resources.resolve("assets/scale/models/item");
        Path textures = resources.resolve("assets/scale/textures/item");
        Path loot = root.resolve("datapack/data/scale/loot_table");
        for (Path directory : List.of(definitions, models, textures, loot)) Files.createDirectories(directory);
        Files.writeString(models.resolve("shared.json"), """
                {"parent":"minecraft:item/generated","textures":{"layer0":"scale:item/shared"}}
                """);
        var sprite = new BufferedImage(16, 16, BufferedImage.TYPE_INT_ARGB);
        sprite.setRGB(8, 8, 0xff335577);
        ImageIO.write(sprite, "png", textures.resolve("shared.png").toFile());
        String stack = """
                {"pools":[{"rolls":1,"entries":[{"type":"minecraft:item","name":"minecraft:paper",
                "functions":[{"function":"minecraft:set_components","components":{"minecraft:item_model":"scale:%s"}}]}]}]}
                """;
        int items = 4_000;
        for (int i = 0; i < items; i++) {
            String name = "item_" + i;
            Files.writeString(definitions.resolve(name + ".json"), """
                    {"model":{"type":"minecraft:model","model":"scale:item/shared"}}
                    """);
            Files.writeString(loot.resolve(name + ".json"), stack.formatted(name));
        }
        TwilightConfig config = new TwilightConfig(false, true, false, false, 1, 1, 64 * 1024 * 1024L,
                20_000, false, false, List.of(), "", false, false, 0);
        var result = new BedrockPackCompiler(root.resolve("output"), config)
                .withExperimentalFeatures(Set.of(BedrockPackCompiler.ExperimentalFeature.DATAPACK_DISCOVERY))
                .build(List.of(new ContentSource("resources", ContentSource.Kind.RESOURCE_PACK, resources, 0),
                        new ContentSource("datapack", ContentSource.Kind.DATAPACK, root.resolve("datapack"), 1)), List.of());
        assertTrue(result.problems().isEmpty(), result.problems().toString());
        assertEquals(items, result.candidates());
        assertEquals(items, result.converted());
        try (ZipFile pack = new ZipFile(result.outputDirectory().resolve("pack.zip").toFile())) {
            assertNotNull(pack.getEntry("twilight/geyser_item_mappings.json"));
        }
    }
}
