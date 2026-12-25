package dev.drill.custom;

import dev.OresAndDrillsMod;
import dev.registry.ModBlocks;
import dev.world.level.levelgen.OreDepositData;
import java.lang.reflect.InvocationTargetException;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * Regressions for normal BlockItem placement of custom drills next to already placed conduits. The
 * drill must refresh neighbor shapes on configured port faces after install so a tube placed first
 * recomputes its own connection state; no conduit state is set from the drill itself.
 */
@GameTestHolder(OresAndDrillsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CustomDrillEssentiaPlacementGameTests {
    static final String PLACEMENT_PROFILE =
            "ores_and_drills:runtime_essentia_conduit_placement_test";
    private static final String SUPPORT = "dev.drill.custom.ThaumaturgeConduitPlacementTestSupport";

    private CustomDrillEssentiaPlacementGameTests() {}

    /** Clears a small pad and puts solid support below every cell used by placement tests. */
    static void preparePad(ServerLevel level, BlockPos core) {
        for (int x = -4; x <= 4; x++) {
            for (int z = -4; z <= 4; z++) {
                for (int y = -2; y <= 5; y++) {
                    level.setBlockAndUpdate(
                            core.offset(x, y, z),
                            y == -1 || y == -2
                                    ? Blocks.STONE.defaultBlockState()
                                    : Blocks.AIR.defaultBlockState());
                }
            }
        }
    }

    static void placeDrillNormally(
            GameTestHelper helper,
            ServerLevel level,
            Player player,
            BlockPos core,
            Direction front,
            CustomDrillProfiles.Profile profile) {
        player.setYRot(front.getOpposite().toYRot());
        BlockPos support = core.below();
        BlockHitResult hit =
                new BlockHitResult(
                        Vec3.atCenterOf(support).add(0.0D, 0.5D, 0.0D),
                        Direction.UP,
                        support,
                        false);
        ItemStack kit = CustomDrillBlocks.kit(profile.id(), profile.name());
        InteractionResult result =
                ((BlockItem) kit.getItem())
                        .place(new BlockPlaceContext(player, InteractionHand.MAIN_HAND, kit, hit));
        BlockState placed = level.getBlockState(core);
        helper.assertTrue(
                result.consumesAction()
                        && placed.is(ModBlocks.CUSTOM_DRILL.get())
                        && placed.getValue(CustomDrillBlocks.FACING) == front,
                "Normal drill placement failed: result="
                        + result
                        + " state="
                        + placed
                        + " expectedFacing="
                        + front);
        helper.assertTrue(
                level.getBlockEntity(core) instanceof CustomDrillEntity drill
                        && drill.layout() != null,
                "Normal drill placement did not install the drill entity and layout");
    }

    private static boolean requireThaumaturge(GameTestHelper helper, String testName) {
        if (ModList.get().isLoaded("thaumaturge")) return true;
        OresAndDrillsMod.LOGGER.info(
                "Essentia placement test {} skipped: Thaumaturge is not installed", testName);
        helper.succeed();
        return false;
    }

    private static void runSupport(
            String method, GameTestHelper helper, Direction front, boolean tubesFirst) {
        try {
            Class.forName(SUPPORT)
                    .getMethod(method, GameTestHelper.class, Direction.class, boolean.class)
                    .invoke(null, helper, front, tubesFirst);
        } catch (InvocationTargetException exception) {
            Throwable cause = exception.getCause();
            if (cause instanceof RuntimeException runtime) throw runtime;
            if (cause instanceof Error error) throw error;
            throw new RuntimeException(cause);
        } catch (ReflectiveOperationException exception) {
            throw new AssertionError("Thaumaturge placement test support failed", exception);
        }
    }

    private static void drillFirst(GameTestHelper helper, Direction front) {
        if (!requireThaumaturge(helper, "essentiaPlacementDrillFirst" + front)) return;
        runSupport("normalPlacement", helper, front, false);
    }

    private static void tubesFirst(GameTestHelper helper, Direction front) {
        if (!requireThaumaturge(helper, "essentiaPlacementTubesFirst" + front)) return;
        runSupport("normalPlacement", helper, front, true);
    }

    @GameTest(template = "empty", batch = "essentiaPlacementDrillFirstNorth", timeoutTicks = 260)
    public static void drillFirstNorth(GameTestHelper helper) {
        drillFirst(helper, Direction.NORTH);
    }

    @GameTest(template = "empty", batch = "essentiaPlacementDrillFirstEast", timeoutTicks = 260)
    public static void drillFirstEast(GameTestHelper helper) {
        drillFirst(helper, Direction.EAST);
    }

    @GameTest(template = "empty", batch = "essentiaPlacementDrillFirstSouth", timeoutTicks = 260)
    public static void drillFirstSouth(GameTestHelper helper) {
        drillFirst(helper, Direction.SOUTH);
    }

    @GameTest(template = "empty", batch = "essentiaPlacementDrillFirstWest", timeoutTicks = 260)
    public static void drillFirstWest(GameTestHelper helper) {
        drillFirst(helper, Direction.WEST);
    }

    @GameTest(template = "empty", batch = "essentiaPlacementTubesFirstNorth", timeoutTicks = 260)
    public static void tubesFirstNorth(GameTestHelper helper) {
        tubesFirst(helper, Direction.NORTH);
    }

    @GameTest(template = "empty", batch = "essentiaPlacementTubesFirstEast", timeoutTicks = 260)
    public static void tubesFirstEast(GameTestHelper helper) {
        tubesFirst(helper, Direction.EAST);
    }

    @GameTest(template = "empty", batch = "essentiaPlacementTubesFirstSouth", timeoutTicks = 260)
    public static void tubesFirstSouth(GameTestHelper helper) {
        tubesFirst(helper, Direction.SOUTH);
    }

    @GameTest(template = "empty", batch = "essentiaPlacementTubesFirstWest", timeoutTicks = 260)
    public static void tubesFirstWest(GameTestHelper helper) {
        tubesFirst(helper, Direction.WEST);
    }

    @GameTest(template = "empty", batch = "essentiaPlacementWithoutThaumaturge", timeoutTicks = 120)
    public static void normalPlacementWithoutThaumaturgeRefreshesNeighboursSafely(
            GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos core = helper.absolutePos(new BlockPos(4, 4, 4));
        preparePad(level, core);
        BlockPos southNeighbour = core.south();
        BlockPos westNeighbour = core.west();
        level.setBlockAndUpdate(southNeighbour, Blocks.STONE.defaultBlockState());
        level.setBlockAndUpdate(westNeighbour, Blocks.STONE.defaultBlockState());

        CustomDrillProfiles.Profile profile =
                CustomDrillProfiles.get(
                        ResourceLocation.parse("ores_and_drills:runtime_essentia_power_test"));
        helper.assertTrue(profile != null, "Missing essentia placement absence fixture profile");
        Player player = helper.makeMockPlayer(GameType.CREATIVE);
        placeDrillNormally(helper, level, player, core, Direction.NORTH, profile);
        CustomDrillEntity drill = (CustomDrillEntity) level.getBlockEntity(core);
        helper.assertTrue(drill != null && drill.layout() != null, "Absence fixture drill missing");
        helper.assertTrue(
                level.getBlockState(southNeighbour).is(Blocks.STONE)
                        && level.getBlockState(westNeighbour).is(Blocks.STONE),
                "Port neighbour blocks changed during without-Thaumaturge placement");
        boolean installed = ModList.get().isLoaded("thaumaturge");
        helper.assertTrue(
                CustomDrillExternal.available(CustomDrillExternal.Kind.ESSENTIA) == installed,
                "Essentia availability did not follow the mod list");
        boolean conduitClassPresent;
        try {
            Class.forName("com.leclowndu93150.thaumaturge.api.essentia.IEssentiaConduit");
            conduitClassPresent = true;
        } catch (ClassNotFoundException ignored) {
            conduitClassPresent = false;
        }
        helper.assertTrue(
                conduitClassPresent == installed,
                "Thaumaturge conduit class presence did not follow the mod list");
        BlockPos ore = core.below(2);
        CustomDrillPowerGameTests.deposit(level, ore, 10);
        CustomDrillEntity.tick(level, core, drill.getBlockState(), drill);
        helper.assertTrue(
                drill.debugValue(CustomDrillDebugMenu.PROGRESS) == 0
                        && OreDepositData.remainingOreAt(level, ore) == 10,
                "Unfed essentia drill advanced without input");
        helper.succeed();
    }
}
