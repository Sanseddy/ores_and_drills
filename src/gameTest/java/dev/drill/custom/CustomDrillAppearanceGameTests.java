package dev.drill.custom;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.OresAndDrillsMod;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(OresAndDrillsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CustomDrillAppearanceGameTests {
    private static final ResourceLocation ID = ResourceLocation.parse("example:steam_drill");

    @GameTest(template = "empty")
    public static void solidModeFillsPhysicalSizeWithoutAnyModelFile(GameTestHelper helper) {
        var defaultAppearance = CustomDrillAppearance.parse(ID, 3, 2, 2, new JsonObject());
        helper.assertTrue(!defaultAppearance.modeled(), "Legacy profile should use baked cubes");
        for (Direction side : Direction.Plane.HORIZONTAL) {
            equal(helper, 1.0, defaultAppearance.shape(side, 0, 0, 0).bounds().maxY);
            equal(helper, 1.0, defaultAppearance.shape(side, 2, 1, 1).bounds().maxX);
        }
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void modelVoxelizationKeepsEntranceOpenAndRotatesRectangularBody(
            GameTestHelper helper) {
        var appearance = CustomDrillAppearance.parse(ID, 3, 2, 2, preciseProfile());
        helper.assertTrue(appearance.modeled(), "Precise profile should declare a model");
        for (Direction side : Direction.Plane.HORIZONTAL) {
            helper.assertTrue(
                    appearance.shape(side, 1, 0, 0).isEmpty(), "Doorway blocked: " + side);
            helper.assertTrue(
                    appearance.shape(side, 0, 1, 0).isEmpty(), "Empty upper cell blocked: " + side);
            helper.assertTrue(!appearance.shape(side, 0, 0, 0).isEmpty(), "Post missing: " + side);
        }
        var north = appearance.shape(Direction.NORTH, 0, 0, 0).bounds();
        equal(helper, 0.0, north.minX);
        equal(helper, 0.5, north.maxX);
        var east = appearance.shape(Direction.EAST, 0, 0, 0).bounds();
        equal(helper, 0.0, east.minZ);
        equal(helper, 0.5, east.maxZ);
        var south = appearance.shape(Direction.SOUTH, 0, 0, 0).bounds();
        equal(helper, 0.5, south.minX);
        equal(helper, 1.0, south.maxX);
        var west = appearance.shape(Direction.WEST, 0, 0, 0).bounds();
        equal(helper, 0.5, west.minZ);
        equal(helper, 1.0, west.maxZ);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void clientOnlyGeoPathCannotSilentlyBecomeAuthoritativeCollision(
            GameTestHelper helper) {
        var profile = preciseProfile();
        profile.remove("collision_geometry");
        requireRejected(helper, profile);
        helper.succeed();
    }

    @GameTest(template = "empty")
    public static void maliciouslyCostlyCollisionIsRejected(GameTestHelper helper) {
        var profile = preciseProfile();
        var bone =
                profile.getAsJsonObject("collision_geometry")
                        .getAsJsonArray("minecraft:geometry")
                        .get(0)
                        .getAsJsonObject()
                        .getAsJsonArray("bones")
                        .get(0)
                        .getAsJsonObject();
        bone.getAsJsonArray("cubes")
                .set(
                        0,
                        JsonParser.parseString(
                                "{\"origin\":[-32,0,-32],\"size\":[64,64,64],\"rotation\":[0,15,0]}"));
        requireRejected(helper, profile);
        helper.succeed();
    }

    private static void equal(GameTestHelper helper, double expected, double observed) {
        helper.assertTrue(
                Math.abs(expected - observed) < 1.0e-5,
                "Unexpected shape coordinate: expected " + expected + ", got " + observed);
    }

    private static void requireRejected(GameTestHelper helper, JsonObject profile) {
        try {
            CustomDrillAppearance.parse(ID, 3, 2, 2, profile);
        } catch (IllegalArgumentException ex) {
            return;
        }
        helper.fail("Unsafe or incomplete model geometry was accepted");
    }

    private static JsonObject preciseProfile() {
        return JsonParser.parseString(
                        """
                {"model":"example:geo/steam.geo.json",
                 "texture":"example:textures/block/steam.png",
                 "collision":"model",
                 "collision_geometry":{"minecraft:geometry":[{"bones":[{"name":"frame",
                   "cubes":[{"origin":[-24,0,0],"size":[8,16,16]}]}]}]}}
                """)
                .getAsJsonObject();
    }
}
