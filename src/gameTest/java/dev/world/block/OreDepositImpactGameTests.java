package dev.world.block;

import dev.OresAndDrillsMod;
import dev.registry.ModBlocks;
import dev.world.level.levelgen.OreDepositData;
import dev.world.level.levelgen.OreDepositOrePalette;
import dev.world.level.levelgen.OreDepositStonePalette;
import dev.world.level.levelgen.OreDepositTier;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Supplier;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.chunk.ChunkAccess;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/**
 * The game tests have no Sable, so each test stands in for a sub-level by collecting the veins in
 * the chunks of its own area and keeping only its own ores: deposits of parallel tests in the same
 * chunks must not take the hit.
 */
@GameTestHolder(OresAndDrillsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OreDepositImpactGameTests {
    private static final Block VEIN_ORE = Blocks.DEEPSLATE_COPPER_ORE;
    private static final Block OTHER_ORE = Blocks.DEEPSLATE_LAPIS_ORE;
    private static final Block SECOND_VEIN_ORE = Blocks.DEEPSLATE_REDSTONE_ORE;
    private static final Block CUBE_ORE = Blocks.DEEPSLATE_EMERALD_ORE;

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void oneEdgeHitLeavesTheFarSideAndOtherOreIntact(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        for (OreDepositTier tier : OreDepositTier.values()) {
            int z = 1 + tier.index();
            BlockPos hit = deposit(helper, new BlockPos(1, 1, z), VEIN_ORE, 100, tier);
            BlockPos near = deposit(helper, new BlockPos(2, 1, z), VEIN_ORE, 100, tier);
            BlockPos far = deposit(helper, new BlockPos(5, 1, z), VEIN_ORE, 100, tier);
            BlockPos other = deposit(helper, new BlockPos(6, 1, z), OTHER_ORE, 100, tier);
            var body = body(level, tier, List.of(VEIN_ORE, OTHER_ORE), hit, near, far, other);

            OreDepositImpactDamage.onBodyImpact(
                    level,
                    bodyId(tier),
                    OreDepositImpactMath.MAX_DAMAGE_SPEED,
                    body,
                    veins -> contacts(hit));
            int lostNear = 100 - OreDepositData.remainingOreAt(level, near);
            helper.assertTrue(
                    OreDepositData.remainingOreAt(level, hit) == 85
                            && (lostNear == 13 || lostNear == 14)
                            && veinLeft(level, far, other) == 200,
                    "The " + tier + " hit was not confined to the contact area");
            int left = veinLeft(level, hit, near, far, other);
            OreDepositImpactDamage.onBodyImpact(
                    level,
                    bodyId(tier),
                    OreDepositImpactMath.MAX_DAMAGE_SPEED,
                    () -> {
                        throw new AssertionError("A duplicate read scanned plot chunks");
                    },
                    veins -> contacts(far));
            helper.assertTrue(
                    veinLeft(level, hit, near, far, other) == left,
                    "A bounce charged the other edge");
        }
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void noContactOrSlowContactPreservesTheFullVein(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        OreDepositTier tier = OreDepositTier.LARGE;
        BlockPos first =
                deposit(helper, new BlockPos(1, 1, 1), Blocks.DEEPSLATE_IRON_ORE, 100, tier);
        var body = body(level, tier, List.of(Blocks.DEEPSLATE_IRON_ORE), first);
        UUID id = new UUID(0, 52);
        OreDepositImpactDamage.onBodyImpact(
                level, id, OreDepositImpactMath.MAX_DAMAGE_SPEED, body, veins -> contacts());
        OreDepositImpactDamage.onBodyImpact(level, id, 2.9D, body, veins -> contacts(first));
        helper.assertTrue(veinLeft(level, first) == 100, "A non-crash depleted the stock");
        OreDepositImpactDamage.onBodyImpact(
                level, id, OreDepositImpactMath.MAX_DAMAGE_SPEED, body, veins -> contacts(first));
        helper.assertTrue(veinLeft(level, first) == 85, "A real contact was blocked after a no-op");
        helper.succeed();
    }

    /**
     * Seen from above, a vein wears down from its outline in x/z inwards, every layer of a column
     * alike, and its centre column is left alone. An exhausted column stays part of the outline and
     * keeps covering the centre behind it.
     */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void veinErodesFromItsOutlineAndKeepsItsCentre(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        OreDepositTier tier = OreDepositTier.MEDIUM;
        List<BlockPos> cube = new ArrayList<>();
        for (int x = 1; x <= 3; x++) {
            for (int y = 1; y <= 3; y++) {
                for (int z = 1; z <= 3; z++) {
                    cube.add(deposit(helper, new BlockPos(x, y, z), CUBE_ORE, 1_000, tier));
                }
            }
        }
        List<BlockPos> exhaustedColumn = new ArrayList<>();
        List<BlockPos> centreColumn = new ArrayList<>();
        for (int y = 1; y <= 3; y++) {
            exhaustedColumn.add(helper.absolutePos(new BlockPos(2, y, 1)));
            centreColumn.add(helper.absolutePos(new BlockPos(2, y, 2)));
        }
        exhaustedColumn.forEach(pos -> OreDepositData.depleteByImpact(level, pos, 1_000));
        var body = body(level, tier, List.of(CUBE_ORE), cube.toArray(BlockPos[]::new));

        OreDepositImpactDamage.onBodyImpact(
                level,
                new UUID(0, 11),
                OreDepositImpactMath.HEAVY_IMPACT_SPEED,
                body,
                veins -> contacts(helper.absolutePos(new BlockPos(1, 1, 2))));
        helper.assertTrue(
                exhaustedColumn.stream()
                        .allMatch(
                                pos ->
                                        level.getBlockState(pos)
                                                .is(ModBlocks.EXHAUSTED_ORE_DEPOSIT.get())),
                "The exhausted column did not stay in the vein");
        helper.assertTrue(
                veinLeft(level, centreColumn.toArray(BlockPos[]::new)) == 3_000,
                "The centre column lost ore while the outline still held some");
        // However much the vein holds, no block loses more than 10% of its own ore to one hit.
        helper.assertTrue(
                cube.stream()
                        .filter(pos -> !exhaustedColumn.contains(pos))
                        .mapToInt(pos -> OreDepositData.remainingOreAt(level, pos))
                        .allMatch(left -> left >= 900),
                "A block lost more than 10% of its ore to one hit");
        // Falling onto its underside, the bottom of the outline is nearer the impact than its top.
        helper.assertTrue(
                veinLeft(level, outlineLayer(helper, 1)) < veinLeft(level, outlineLayer(helper, 3)),
                "The underside did not take more of a fall than the top");
        helper.succeed();
    }

    /** The outline blocks with ore in one layer of the cube above, seen from the test's corner. */
    private static BlockPos[] outlineLayer(GameTestHelper helper, int y) {
        List<BlockPos> layer = new ArrayList<>();
        for (int x = 1; x <= 3; x++) {
            for (int z = 1; z <= 3; z++) {
                boolean centre = x == 2 && z == 2;
                boolean exhausted = x == 2 && z == 1;
                if (!centre && !exhausted) {
                    layer.add(helper.absolutePos(new BlockPos(x, y, z)));
                }
            }
        }
        return layer.toArray(BlockPos[]::new);
    }

    /** A crash can take a few ticks to stop: a stronger reading only adds the difference. */
    @GameTest(template = "empty", timeoutTicks = 200)
    public static void strongerReadingOfTheSameImpactAddsOnlyTheDifference(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        OreDepositTier tier = OreDepositTier.LARGE;
        // A single block is its own epicentre, so the numbers are exact.
        BlockPos first = deposit(helper, new BlockPos(1, 1, 1), SECOND_VEIN_ORE, 5_000, tier);
        var body = body(level, tier, List.of(SECOND_VEIN_ORE), first);

        OreDepositImpactDamage.onBodyImpact(
                level,
                new UUID(0, 7),
                OreDepositImpactMath.LIGHT_IMPACT_SPEED,
                body,
                veins -> contacts(first));
        helper.assertTrue(veinLeft(level, first) == 4_950, "A light hit did not take 1%");
        OreDepositImpactDamage.onBodyImpact(
                level,
                new UUID(0, 7),
                OreDepositImpactMath.HEAVY_IMPACT_SPEED,
                body,
                veins -> contacts(first));
        helper.assertTrue(
                veinLeft(level, first) == 4_500,
                "A heavier reading of the same impact did not bring the loss up to 10%");

        helper.runAfterDelay(
                OreDepositImpactDamage.IMMUNITY_TICKS,
                () -> {
                    OreDepositImpactDamage.onBodyImpact(
                            level,
                            new UUID(0, 7),
                            OreDepositImpactMath.HEAVY_IMPACT_SPEED,
                            body,
                            veins -> contacts(first));
                    helper.assertTrue(
                            veinLeft(level, first) == 4_000,
                            "A new impact did not cost another 10% of the block's ore");

                    helper.assertTrue(
                            OreDepositData.depleteByImpact(level, first, 10_000)
                                    && level.getBlockState(first)
                                            .is(ModBlocks.EXHAUSTED_ORE_DEPOSIT.get()),
                            "A deposit emptied by impacts did not become exhausted");
                    helper.succeed();
                });
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void reboundDoesNotMoveTheDamageToTheOppositeSide(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        OreDepositTier tier = OreDepositTier.LARGE;
        BlockPos back =
                deposit(helper, new BlockPos(1, 1, 1), Blocks.DEEPSLATE_DIAMOND_ORE, 2_000, tier);
        BlockPos front =
                deposit(helper, new BlockPos(2, 1, 1), Blocks.DEEPSLATE_DIAMOND_ORE, 2_000, tier);
        var body = body(level, tier, List.of(Blocks.DEEPSLATE_DIAMOND_ORE), back, front);
        UUID id = new UUID(0, 31);
        OreDepositImpactDamage.onBodyImpact(
                level, id, OreDepositImpactMath.LIGHT_IMPACT_SPEED, body, veins -> contacts(front));
        OreDepositImpactDamage.onBodyImpact(
                level, id, OreDepositImpactMath.HEAVY_IMPACT_SPEED, body, veins -> contacts(back));
        helper.assertTrue(
                Math.abs(veinLeft(level, back) - 1_822) <= 1 && veinLeft(level, front) == 1_800,
                "A stronger bounce spent the damage again or changed the side of impact");
        helper.succeed();
    }

    private static LongOpenHashSet contacts(BlockPos... positions) {
        LongOpenHashSet result = new LongOpenHashSet();
        for (BlockPos pos : positions) result.add(pos.asLong());
        return result;
    }

    private static BlockPos deposit(
            GameTestHelper helper, BlockPos relative, Block ore, int amount, OreDepositTier tier) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(relative);
        level.setBlock(pos, ModBlocks.ORE_DEPOSIT.get().defaultBlockState(), Block.UPDATE_ALL);
        OreDepositData.set(
                level,
                pos,
                OreDepositStonePalette.indexOf(level, Blocks.STONE),
                OreDepositOrePalette.indexOf(level, ore),
                amount,
                0,
                0,
                tier.index());
        return pos;
    }

    /** This test's veins in the chunks around its deposits, freshly read at every impact. */
    private static Supplier<List<OreDepositData.PhysicalVein>> body(
            ServerLevel level, OreDepositTier tier, List<Block> ores, BlockPos... positions) {
        Set<ChunkAccess> chunks = new LinkedHashSet<>();
        for (BlockPos pos : positions) {
            chunks.add(level.getChunkAt(pos));
        }
        Set<OreDepositData.VeinIdentity> own = new HashSet<>();
        for (Block ore : ores) {
            own.add(
                    new OreDepositData.VeinIdentity(
                            OreDepositOrePalette.indexOf(level, ore), tier.index()));
        }
        return () ->
                OreDepositData.physicalVeins(level, chunks).stream()
                        .filter(vein -> own.contains(vein.identity()))
                        .toList();
    }

    private static int veinLeft(ServerLevel level, BlockPos... positions) {
        int left = 0;
        for (BlockPos pos : positions) {
            left += OreDepositData.remainingOreAt(level, pos);
        }
        return left;
    }

    private static UUID bodyId(OreDepositTier tier) {
        return new UUID(0, 100L + tier.index());
    }
}
