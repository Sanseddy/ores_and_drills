package dev.drill.custom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.awt.image.BufferedImage;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashSet;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import javax.imageio.ImageIO;
import org.junit.jupiter.api.Test;

class ExampleDrillVisualAssetsTest {
    private static final Path KUBEJS = Path.of("examples", "kubejs", "custom-drills", "kubejs");
    private static final Path ASSETS = KUBEJS.resolve("assets");
    private static final Path SCRIPT =
            KUBEJS.resolve("server_scripts/ores_and_drills_custom_drills.js");
    private static final String TEXTURE_PREFIX = "ores_drills_example:textures/block/";

    @Test
    void exampleComponentTexturesAreOpaqueBrightAndDistinct() throws IOException {
        String[] names = {
            "component_drill_frame",
            "component_drill_frame_working",
            "component_drill_ember",
            "component_drill_gear",
            "component_drill_overclock",
            "steam_drill"
        };
        double[] average = new double[names.length];
        for (int i = 0; i < names.length; i++) {
            Path file = ASSETS.resolve("ores_drills_example/textures/block/" + names[i] + ".png");
            assertTrue(Files.isRegularFile(file), "Missing example texture " + file);
            BufferedImage image = ImageIO.read(file.toFile());
            assertNotNull(image, "Could not decode example texture " + file);
            assertEquals(16, image.getWidth(), "Unexpected texture width: " + file);
            assertEquals(16, image.getHeight(), "Unexpected texture height: " + file);
            double total = 0.0D;
            for (int y = 0; y < image.getHeight(); y++) {
                for (int x = 0; x < image.getWidth(); x++) {
                    int argb = image.getRGB(x, y);
                    assertEquals(
                            0xFF, argb >>> 24, "Example texture has transparent pixels: " + file);
                    int red = (argb >> 16) & 0xFF;
                    int green = (argb >> 8) & 0xFF;
                    int blue = argb & 0xFF;
                    total += red * 0.2126D + green * 0.7152D + blue * 0.0722D;
                }
            }
            average[i] = total / (image.getWidth() * image.getHeight());
            assertTrue(
                    average[i] >= 95.0D,
                    "Example texture is too dark to read in world lighting: " + file);
        }
        assertTrue(
                Math.abs(average[0] - average[4]) >= 25.0D,
                "Overclock visual is not visibly distinct from the base frame");
    }

    @Test
    void exampleScriptReferencesExistingOpaqueTexturesAndDoesNotUseMissingArt() throws IOException {
        String script = Files.readString(SCRIPT);
        assertFalse(script.contains("drill_frame_side.png"), "Example still uses missing texture");
        assertFalse(
                script.contains("ores_and_drills:textures/item/reinforced_drill_head.png"),
                "Component demo still maps an item icon with transparent holes");
        assertFalse(
                script.contains("ores_and_drills:textures/item/electric_motor.png"),
                "Overclock core still maps a dark item icon");
        Matcher textures =
                Pattern.compile(Pattern.quote(TEXTURE_PREFIX) + "([a-z0-9_]+\\.png)")
                        .matcher(script);
        Set<String> referenced = new HashSet<>();
        while (textures.find()) {
            String name = textures.group(1);
            referenced.add(name);
            assertTrue(
                    Files.isRegularFile(
                            ASSETS.resolve("ores_drills_example/textures/block/" + name)),
                    "Script references missing texture " + name);
        }
        assertTrue(
                referenced.containsAll(
                        Set.of(
                                "component_drill_frame.png",
                                "component_drill_frame_working.png",
                                "component_drill_overclock.png",
                                "component_drill_ember.png",
                                "component_drill_gear.png",
                                "render_type_cutout.png",
                                "render_type_solid.png",
                                "render_type_translucent.png",
                                "steam_drill.png")),
                "Example script does not reference the shipped opaque textures: " + referenced);
        for (String mode : new String[] {"solid", "cutout", "cutout_mipped", "translucent"}) {
            assertTrue(
                    script.contains("render_type: '" + mode + "'")
                            || script.contains("render_type: \"" + mode + "\""),
                    "Example script does not demonstrate render_type '" + mode + "'");
        }
        assertTrue(
                Files.isRegularFile(ASSETS.resolve("ores_drills_example/geo/steam_drill.geo.json"))
                        && Files.isRegularFile(
                                ASSETS.resolve(
                                        "ores_drills_example/animations/steam_drill.animation.json")),
                "Example model or animation assets are missing");
    }

    @Test
    void exampleRenderTypeTexturesExpressExpectedAlphaAndBrightness() throws IOException {
        BufferedImage solid = decodeTexture("render_type_solid.png");
        double solidBrightness = 0.0D;
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                int argb = solid.getRGB(x, y);
                assertEquals(0xFF, argb >>> 24, "Solid render_type texture has alpha pixels");
                solidBrightness += brightness(argb);
            }
        }
        assertTrue(solidBrightness / 256.0D >= 95.0D, "Solid render_type texture is too dark");

        BufferedImage cutout = decodeTexture("render_type_cutout.png");
        int transparent = 0;
        int cutoutOpaque = 0;
        double cutoutBrightness = 0.0D;
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                int alpha = cutout.getRGB(x, y) >>> 24;
                assertTrue(
                        alpha == 0 || alpha == 0xFF,
                        "Cutout render_type texture must use hard alpha edges");
                if (alpha == 0) {
                    transparent++;
                } else {
                    cutoutOpaque++;
                    cutoutBrightness += brightness(cutout.getRGB(x, y));
                }
            }
        }
        assertTrue(transparent > 0 && cutoutOpaque > 0, "Cutout texture is not cut out");
        assertTrue(
                cutoutBrightness / cutoutOpaque >= 95.0D, "Cutout render_type texture is too dark");

        BufferedImage translucent = decodeTexture("render_type_translucent.png");
        int translucentSemi = 0;
        int translucentOpaque = 0;
        double translucentBrightness = 0.0D;
        int translucentVisible = 0;
        for (int y = 0; y < 16; y++) {
            for (int x = 0; x < 16; x++) {
                int argb = translucent.getRGB(x, y);
                int alpha = argb >>> 24;
                assertTrue(alpha >= 26, "Translucent texture alpha would be discarded: " + alpha);
                if (alpha == 0xFF) {
                    translucentOpaque++;
                } else if (alpha > 0) {
                    translucentSemi++;
                }
                if (alpha > 0) {
                    translucentVisible++;
                    translucentBrightness += brightness(argb);
                }
            }
        }
        assertTrue(
                translucentSemi > 0 && translucentOpaque > 0,
                "Translucent render_type texture needs both a frame and semi-transparent panes");
        assertTrue(
                translucentBrightness / translucentVisible >= 95.0D,
                "Translucent render_type texture is too dark");
    }

    private static BufferedImage decodeTexture(String name) throws IOException {
        Path file = ASSETS.resolve("ores_drills_example/textures/block/" + name);
        assertTrue(Files.isRegularFile(file), "Missing example texture " + file);
        BufferedImage image = ImageIO.read(file.toFile());
        assertNotNull(image, "Could not decode example texture " + file);
        assertEquals(16, image.getWidth(), "Unexpected texture width: " + file);
        assertEquals(16, image.getHeight(), "Unexpected texture height: " + file);
        return image;
    }

    private static double brightness(int argb) {
        int red = (argb >> 16) & 0xFF;
        int green = (argb >> 8) & 0xFF;
        int blue = argb & 0xFF;
        return red * 0.2126D + green * 0.7152D + blue * 0.0722D;
    }
}
