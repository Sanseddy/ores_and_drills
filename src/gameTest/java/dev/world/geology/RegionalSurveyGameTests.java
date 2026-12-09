package dev.world.geology;

import dev.OresAndDrillsMod;
import dev.world.geology.lidar.LidarCodec;
import dev.world.geology.lidar.LidarObject;
import dev.world.geology.ore.OreIdentification;
import dev.world.geology.ore.OreTraits;
import io.netty.buffer.Unpooled;
import java.util.stream.IntStream;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.network.FriendlyByteBuf;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(OresAndDrillsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class RegionalSurveyGameTests {
    @GameTest(template = "empty")
    public static void regionalAlternativesReachTheClient(GameTestHelper helper) {
        var candidates =
                IntStream.range(0, SurveyTarget.MAXIMUM_REGIONAL_CANDIDATES)
                        .mapToObj(
                                index ->
                                        new SurveyTarget.Candidate(
                                                OreIdentification.Source.ORE,
                                                OreTraits.Category.GEM,
                                                "ores_and_drills:test_ore_" + index,
                                                (32 - index) / 512.0D))
                        .toList();
        var report =
                new LidarObject(
                        1,
                        LidarObject.Kind.TARGET,
                        0,
                        Float.NaN,
                        0,
                        40,
                        Float.NaN,
                        40,
                        0,
                        8,
                        Float.NaN,
                        3.2F,
                        0.4F,
                        0,
                        4,
                        -1,
                        0,
                        0,
                        0,
                        0,
                        1,
                        0,
                        candidates);
        var buffer = new FriendlyByteBuf(Unpooled.buffer());
        try {
            LidarCodec.writeObject(buffer, report);
            var decoded = LidarCodec.readObject(buffer);
            helper.assertTrue(
                    decoded.candidates().equals(candidates),
                    "Regional alternatives were lost in transit");
            helper.assertTrue(!buffer.isReadable(), "Report leaves trailing bytes");
        } finally {
            buffer.release();
        }
        helper.succeed();
    }
}
