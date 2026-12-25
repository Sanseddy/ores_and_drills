package dev.world.block.entity;

import dev.OresAndDrillsMod;
import dev.drill.AdvancedMiningDrill;
import dev.registry.ModBlockEntities;
import dev.registry.ModBlocks;
import dev.world.block.MiningDrillTier;
import dev.world.block.entity.drill.DrillBit;
import dev.world.block.entity.drill.OreScanner;
import dev.world.level.levelgen.OreDepositData;
import dev.world.level.levelgen.OreDepositOrePalette;
import dev.world.level.levelgen.OreDepositStonePalette;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(OresAndDrillsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class DrillProductivityGameTests {
    private DrillProductivityGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void fortyFivePercentPaysBonusBeforeCycleEndAndKeepsRemainder(
            GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = helper.absolutePos(new BlockPos(2, 4, 2));
        BlockPos ore = origin.below(2);
        deposit(level, ore, Blocks.IRON_ORE, 10);
        TestDrill drill = new TestDrill(origin, level, 45, 10, 1);
        List<OreScanner.Target> targets = targets(ore, 10);

        for (int tick = 0; tick < 20; tick++) {
            tick(drill, level, targets, true);
        }
        helper.assertTrue(
                drill.getInventory().getItem(1).getCount() == 2
                        && drill.getProductivityProgress() == 9_000
                        && drill.getVisibleProductivityPercent() == 90
                        && OreDepositData.remainingOreAt(level, ore) == 8,
                "Two complete cycles should yield 2 ore and 90% carried productivity");

        for (int tick = 0; tick < 2; tick++) {
            tick(drill, level, targets, true);
        }
        helper.assertTrue(
                drill.getInventory().getItem(1).getCount() == 2
                        && drill.getProductivityProgress() == 9_900,
                "Third cycle should be at 99% productivity before the bonus");
        tick(drill, level, targets, true);
        helper.assertTrue(
                drill.getInventory().getItem(1).getCount() == 3
                        && drill.getProductivityProgress() == 350
                        && OreDepositData.remainingOreAt(level, ore) == 8,
                "45% bonus must pay mid-cycle, keep 3.5% remainder and consume no reserve");
        helper.assertTrue(
                drill.getMiningProgress() == 3,
                "Regular mining progress should continue independently of the bonus");

        for (int tick = 0; tick < 7; tick++) {
            tick(drill, level, targets, true);
        }
        helper.assertTrue(
                drill.getInventory().getItem(1).getCount() == 4
                        && drill.getProductivityProgress() == 3_500
                        && OreDepositData.remainingOreAt(level, ore) == 7
                        && drill.getMiningProgress() == 0,
                "End of third cycle should pay one regular ore and hold exactly 35%");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void outputBlockingStallsAndResumesWithoutDuplicatingBonus(
            GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = helper.absolutePos(new BlockPos(2, 4, 2));
        BlockPos ore = origin.below(2);
        deposit(level, ore, Blocks.IRON_ORE, 10);
        TestDrill drill = new TestDrill(origin, level, 45, 10, 1);
        List<OreScanner.Target> targets = targets(ore, 10);

        for (int tick = 0; tick < 22; tick++) {
            tick(drill, level, targets, true);
        }
        helper.assertTrue(
                drill.getProductivityProgress() == 9_900
                        && drill.getInventory().getItem(1).getCount() == 2,
                "Fixture did not reach the tick before bonus payout");

        drill.getInventory().setItem(1, new ItemStack(Items.RAW_IRON, 63));
        helper.assertTrue(
                tick(drill, level, targets, true)
                        && drill.getInventory().getItem(1).getCount() == 64
                        && drill.getProductivityProgress() == 350
                        && drill.getMiningProgress() == 3
                        && OreDepositData.remainingOreAt(level, ore) == 8,
                "The crossing tick should pay one bonus when one output slot remains");
        for (int tick = 0; tick < 3; tick++) {
            tick(drill, level, targets, true);
        }
        helper.assertTrue(
                drill.getInventory().getItem(1).getCount() == 64
                        && drill.getProductivityProgress() == 350
                        && drill.getMiningProgress() == 3
                        && OreDepositData.remainingOreAt(level, ore) == 8,
                "A full output must stall progress and productivity without losing or duplicating");

        drill.getInventory().setItem(1, ItemStack.EMPTY);
        tick(drill, level, targets, true);
        helper.assertTrue(
                drill.getInventory().getItem(1).isEmpty()
                        && drill.getProductivityProgress() == 800
                        && drill.getMiningProgress() == 4,
                "Resuming must continue from the stored meter without an immediate duplicate"
                        + " bonus");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void multipleBonusesAndModuleChangesUseExactAccumulator(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = helper.absolutePos(new BlockPos(2, 4, 2));
        BlockPos ore = origin.below(2);
        deposit(level, ore, Blocks.IRON_ORE, 20);
        TestDrill rich = new TestDrill(origin, level, 250, 4, 1);
        List<OreScanner.Target> targets = targets(ore, 20);

        for (int tick = 0; tick < 4; tick++) {
            tick(rich, level, targets, true);
        }
        helper.assertTrue(
                rich.getInventory().getItem(1).getCount() == 3
                        && rich.getProductivityProgress() == 5_000
                        && OreDepositData.remainingOreAt(level, ore) == 19,
                "250% productivity must pay two bonuses in the first cycle plus one regular ore");
        for (int tick = 0; tick < 4; tick++) {
            tick(rich, level, targets, true);
        }
        helper.assertTrue(
                rich.getInventory().getItem(1).getCount() == 7
                        && rich.getProductivityProgress() == 0
                        && OreDepositData.remainingOreAt(level, ore) == 18,
                "Two 250% cycles must pay five bonuses and two regular ores exactly");

        BlockPos moduleOre = origin.below(4);
        deposit(level, moduleOre, Blocks.IRON_ORE, 10);
        TestDrill modular = new TestDrill(origin, level, 20, 10, 1);
        List<OreScanner.Target> moduleTargets = targets(moduleOre, 10);
        for (int tick = 0; tick < 5; tick++) {
            tick(modular, level, moduleTargets, true);
        }
        helper.assertTrue(
                modular.getProductivityProgress() == 1_000,
                "Five base 20% ticks should accumulate 1000 units");

        ItemStack productivityModule =
                new ItemStack(
                        BuiltInRegistries.ITEM.get(
                                ResourceLocation.fromNamespaceAndPath(
                                        OresAndDrillsMod.MOD_ID, "productivity_module_1")));
        modular.getInventory()
                .setItem(AbstractEnergyDrillBlockEntity.FIRST_MODULE_SLOT, productivityModule);
        for (int tick = 0; tick < 5; tick++) {
            tick(modular, level, moduleTargets, true);
        }
        helper.assertTrue(
                modular.getProductivityPercent() == 24
                        && modular.getProductivityProgress() == 2_140
                        && modular.getMiningProgress() == 9
                        && modular.getInventory().getItem(1).isEmpty(),
                "Module speed and productivity changes mid-cycle must be exact and continuous");

        modular.getInventory()
                .setItem(AbstractEnergyDrillBlockEntity.FIRST_MODULE_SLOT, ItemStack.EMPTY);
        tick(modular, level, moduleTargets, true);
        helper.assertTrue(
                modular.getProductivityPercent() == 20
                        && modular.getProductivityProgress() == 2_340
                        && modular.getMiningProgress() == 0
                        && modular.getInventory().getItem(1).getCount() == 1,
                "Removing the module mid-cycle must neither reset nor rewind the meter");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void saveLoadAndLegacyMigrationPreserveMeterWithoutPayout(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos origin = helper.absolutePos(new BlockPos(2, 4, 2));
        BlockPos ore = origin.below(2);
        deposit(level, ore, Blocks.IRON_ORE, 10);
        TestDrill drill = new TestDrill(origin, level, 45, 10, 1);
        List<OreScanner.Target> targets = targets(ore, 10);
        for (int tick = 0; tick < 23; tick++) {
            tick(drill, level, targets, true);
        }
        helper.assertTrue(
                drill.getProductivityProgress() == 350
                        && drill.getInventory().getItem(1).getCount() == 3,
                "Fixture did not reach the post-bonus state");
        CompoundTag saved = drill.saveWithoutMetadata(level.registryAccess());

        TestDrill restored = new TestDrill(origin, level, 45, 10, 1);
        restored.loadWithComponents(saved, level.registryAccess());
        restored.setLevel(level);
        helper.assertTrue(
                restored.getProductivityProgress() == 350
                        && restored.getVisibleProductivityPercent() == 3
                        && restored.getInventory().getItem(1).getCount() == 3
                        && restored.getMiningProgress() == 3,
                "NBT round trip lost productivity, output or regular progress");
        tick(restored, level, targets, true);
        helper.assertTrue(
                restored.getProductivityProgress() == 800
                        && restored.getInventory().getItem(1).getCount() == 3,
                "Loading the stored meter must not pay its bonus again");
        for (int tick = 0; tick < 6; tick++) {
            tick(restored, level, targets, true);
        }
        helper.assertTrue(
                restored.getProductivityProgress() == 3_500
                        && restored.getInventory().getItem(1).getCount() == 4
                        && OreDepositData.remainingOreAt(level, ore) == 7,
                "Restored meter did not continue to the exact end-of-cycle remainder");

        CompoundTag legacy = saved.copy();
        legacy.remove("ProductivityBonusProgress");
        legacy.remove("ProductivityBonusFraction");
        legacy.remove("ProductivityBonusFractionDenominator");
        legacy.putInt("ProductivityProgress", 90);
        TestDrill migrated = new TestDrill(origin, level, 45, 10, 1);
        migrated.loadWithComponents(legacy, level.registryAccess());
        migrated.setLevel(level);
        helper.assertTrue(
                migrated.getProductivityProgress() == 9_000
                        && migrated.getVisibleProductivityPercent() == 90
                        && migrated.getInventory().getItem(1).getCount() == 3
                        && migrated.getMiningProgress() == 3,
                "Legacy percent progress was not migrated without an instant payout");
        helper.succeed();
    }

    private static boolean tick(
            TestDrill drill, ServerLevel level, List<OreScanner.Target> targets, boolean powered) {
        return AbstractDrillBlockEntity.advanceMining(drill, level, powered, targets);
    }

    private static List<OreScanner.Target> targets(BlockPos ore, int remaining) {
        return List.of(new OreScanner.Target(ore, new ItemStack(Items.RAW_IRON), 1, 1, remaining));
    }

    private static void deposit(ServerLevel level, BlockPos pos, Block ore, int amount) {
        level.setBlock(pos, ModBlocks.ORE_DEPOSIT.get().defaultBlockState(), Block.UPDATE_ALL);
        OreDepositData.set(
                level,
                pos,
                OreDepositStonePalette.indexOf(level, Blocks.STONE),
                OreDepositOrePalette.indexOf(level, ore),
                amount,
                0,
                0,
                2);
    }

    private static final class TestDrill extends AbstractEnergyDrillBlockEntity {
        TestDrill(BlockPos pos, ServerLevel level, int percent, int duration, int progressPerTick) {
            super(
                    ModBlockEntities.ADVANCED_MINING_DRILL.get(),
                    pos,
                    ModBlocks.ADVANCED_MINING_DRILL.get().defaultBlockState(),
                    new MiningDrillTier(5, duration, 1, new ItemStack(Items.DIAMOND_PICKAXE), 4)
                            .withProgressPerTick(progressPerTick),
                    AdvancedMiningDrill.ENERGY,
                    ModBlocks.ADVANCED_STRUCTURE,
                    percent,
                    0);
            setLevel(level);
        }

        @Override
        protected DrillBit drillBit() {
            return AdvancedMiningDrill.DRILL_BIT;
        }
    }
}
