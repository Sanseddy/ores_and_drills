package dev.drill.custom;

import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.essentia.EssentiaCapabilities;
import dev.world.level.levelgen.OreDepositData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;

/** Thaumaturge physical tube fixture body, loaded only when the mod is installed. */
public final class MirkaThaumaturgePhysicalNetworkTestSupport {
    private MirkaThaumaturgePhysicalNetworkTestSupport() {}

    private static Block block(String id) {
        Block b = BuiltInRegistries.BLOCK.get(ResourceLocation.parse(id));
        if (b == Blocks.AIR) throw new AssertionError("Missing block " + id);
        return b;
    }

    private static void place(GameTestHelper helper, BlockPos pos, String id) {
        helper.getLevel().setBlock(pos, block(id).defaultBlockState(), Block.UPDATE_ALL);
    }

    public static void thaumaturgeTubesFeedAndDrainEssentia(GameTestHelper h) {
        var l = h.getLevel();
        var p =
                CustomDrillPowerGameTests.placeDrill(
                        h, "ores_and_drills:runtime_essentia_power_test");
        var ore = p.below(2);
        CustomDrillPowerGameTests.deposit(l, ore, 50);
        var ignis =
                l.registryAccess()
                        .registryOrThrow(IAspect.REGISTRY_KEY)
                        .getHolderOrThrow(
                                ResourceKey.create(
                                        IAspect.REGISTRY_KEY,
                                        ResourceLocation.parse("thaumaturge:ignis")));
        place(h, p.south().below(), "thaumaturge:jar_normal");
        place(h, p.west().below(), "thaumaturge:jar_normal");
        place(h, p.south(), "thaumaturge:tube");
        place(h, p.west(), "thaumaturge:tube");
        var source = l.getCapability(EssentiaCapabilities.STORAGE, p.south().below(), Direction.UP);
        var sink = l.getCapability(EssentiaCapabilities.STORAGE, p.west().below(), Direction.UP);
        h.assertTrue(source != null && sink != null, "Thaumaturge top jar capability missing");
        h.assertTrue(source.insert(ignis, 40, false) == 40, "Thaumaturge source rejected ignis");
        System.out.println(
                "MIRKA THAUM_CAP inputStorage="
                        + (l.getCapability(EssentiaCapabilities.STORAGE, p, Direction.SOUTH)
                                != null)
                        + " inputConduit="
                        + (l.getCapability(EssentiaCapabilities.CONDUIT, p, Direction.SOUTH)
                                != null)
                        + " outputConduit="
                        + (l.getCapability(EssentiaCapabilities.CONDUIT, p, Direction.WEST) != null)
                        + " tubeConduit="
                        + (l.getCapability(EssentiaCapabilities.CONDUIT, p.south(), Direction.NORTH)
                                != null));
        h.runAfterDelay(
                150,
                () -> {
                    int mined = 50 - OreDepositData.remainingOreAt(l, ore);
                    h.assertTrue(
                            mined > 0 && sink.amount(ignis) > 0,
                            "Thaumaturge tubes: mined="
                                    + mined
                                    + ", jar="
                                    + sink.amount(ignis)
                                    + ", source="
                                    + source.amount(ignis));
                    System.out.println(
                            "MIRKA THAUM_TUBE mined=" + mined + " ignis=" + sink.amount(ignis));
                    h.succeed();
                });
    }
}
