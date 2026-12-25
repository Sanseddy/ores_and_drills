package dev.drill.custom;

import dev.OresAndDrillsMod;
import dev.registry.ModBlocks;
import dev.world.level.levelgen.OreDepositData;
import dev.world.level.levelgen.OreDepositOrePalette;
import dev.world.level.levelgen.OreDepositStonePalette;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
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
public final class CustomDrillProductivityGameTests {
    private static final ResourceLocation PROFILE =
            ResourceLocation.parse("ores_and_drills:runtime_productivity_test");

    private CustomDrillProductivityGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void customDrillPaysBeforeCycleEndAndKeepsRemainderAcrossSaveAndLegacy(
            GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(2, 4, 2));
        Fixture fixture = place(level, pos);
        BlockPos ore = pos.below(2);
        deposit(level, ore, 10);

        for (int tick = 0; tick < 80; tick++) {
            CustomDrillEntity.tick(level, pos, fixture.state(), fixture.drill());
        }
        helper.assertTrue(
                outputCount(fixture.drill()) == 2
                        && productivityPercent(fixture.drill()) == 90
                        && OreDepositData.remainingOreAt(level, ore) == 8,
                "Two 45% cycles should produce 2 ore and a 90% productivity bar");
        for (int tick = 0; tick < 8; tick++) {
            CustomDrillEntity.tick(level, pos, fixture.state(), fixture.drill());
        }
        helper.assertTrue(
                productivityPercent(fixture.drill()) == 99 && outputCount(fixture.drill()) == 2,
                "Third cycle should reach 99% before the bonus");
        CustomDrillEntity.tick(level, pos, fixture.state(), fixture.drill());
        helper.assertTrue(
                outputCount(fixture.drill()) == 3
                        && productivityPercent(fixture.drill()) == 0
                        && OreDepositData.remainingOreAt(level, ore) == 8,
                "45% bonus must pay before cycle end and consume no reserve");
        for (int tick = 0; tick < 31; tick++) {
            CustomDrillEntity.tick(level, pos, fixture.state(), fixture.drill());
        }
        helper.assertTrue(
                outputCount(fixture.drill()) == 4
                        && productivityPercent(fixture.drill()) == 35
                        && OreDepositData.remainingOreAt(level, ore) == 7,
                "Third cycle should end with one regular ore and exactly 35% productivity");

        CompoundTag saved = fixture.drill().saveWithoutMetadata(level.registryAccess());
        CompoundTag legacy = saved.copy();
        legacy.remove("ProductivityBonusProgress");
        legacy.remove("ProductivityBonusFraction");
        legacy.remove("ProductivityBonusFractionDenominator");
        legacy.putInt("ProductivityCarry", 90);
        CustomDrillEntity migrated = new CustomDrillEntity(pos, fixture.state());
        migrated.loadWithComponents(legacy, level.registryAccess());
        migrated.setLevel(level);
        helper.assertTrue(
                productivityPercent(migrated) == 90 && outputCount(migrated) == 4,
                "Legacy ProductivityCarry percent was not migrated without extra payout");

        CustomDrillEntity restored = new CustomDrillEntity(pos, fixture.state());
        restored.loadWithComponents(saved, level.registryAccess());
        restored.setLevel(level);
        helper.assertTrue(
                productivityPercent(restored) == 35 && outputCount(restored) == 4,
                "NBT round trip lost custom productivity or duplicated output");
        CustomDrillEntity.tick(level, pos, fixture.state(), restored);
        helper.assertTrue(
                outputCount(restored) == 4 && productivityPercent(restored) == 36,
                "Resumed custom meter repeated or skipped a payout");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void customDrillOutputBlockingStallsAndResumesWithoutDuplicatingBonus(
            GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(2, 4, 2));
        Fixture fixture = place(level, pos);
        BlockPos ore = pos.below(2);
        deposit(level, ore, 10);
        for (int tick = 0; tick < 88; tick++) {
            CustomDrillEntity.tick(level, pos, fixture.state(), fixture.drill());
        }
        helper.assertTrue(
                productivityPercent(fixture.drill()) == 99,
                "Fixture did not reach the tick before custom bonus payout");

        var output = fixture.drill().debugOutput();
        output.setStackInSlot(0, new ItemStack(Items.RAW_IRON, 64));
        output.setStackInSlot(1, new ItemStack(Items.RAW_IRON, 63));
        CustomDrillEntity.tick(level, pos, fixture.state(), fixture.drill());
        helper.assertTrue(
                outputCount(fixture.drill()) == 128 && productivityPercent(fixture.drill()) == 0,
                "Custom bonus did not fit into the last free slot");
        int outputBefore = outputCount(fixture.drill());
        int percentBefore = productivityPercent(fixture.drill());
        for (int tick = 0; tick < 3; tick++) {
            CustomDrillEntity.tick(level, pos, fixture.state(), fixture.drill());
        }
        helper.assertTrue(
                outputCount(fixture.drill()) == outputBefore
                        && productivityPercent(fixture.drill()) == percentBefore
                        && OreDepositData.remainingOreAt(level, ore) == 8,
                "Full custom output must stall paid progress without losing productivity");
        output.setStackInSlot(0, ItemStack.EMPTY);
        CustomDrillEntity.tick(level, pos, fixture.state(), fixture.drill());
        helper.assertTrue(
                productivityPercent(fixture.drill()) == 1
                        && outputCount(fixture.drill()) == 64
                        && OreDepositData.remainingOreAt(level, ore) == 8,
                "Resumed custom drill duplicated its already-paid bonus");
        helper.succeed();
    }

    private record Fixture(
            CustomDrillEntity drill, net.minecraft.world.level.block.state.BlockState state) {}

    private static Fixture place(ServerLevel level, BlockPos pos) {
        var state =
                ModBlocks.CUSTOM_DRILL
                        .get()
                        .defaultBlockState()
                        .setValue(CustomDrillBlocks.FACING, Direction.NORTH);
        level.setBlock(pos, state, Block.UPDATE_ALL);
        CustomDrillEntity drill = (CustomDrillEntity) level.getBlockEntity(pos);
        var profile = CustomDrillProfiles.get(PROFILE);
        if (drill == null || profile == null) {
            throw new IllegalStateException("Custom productivity fixture did not load");
        }
        drill.install(profile);
        return new Fixture(drill, state);
    }

    private static int productivityPercent(CustomDrillEntity drill) {
        return drill.debugValue(CustomDrillDebugMenu.PRODUCTIVITY_CARRY);
    }

    private static int outputCount(CustomDrillEntity drill) {
        int count = 0;
        for (int slot = 0; slot < drill.debugOutput().getSlots(); slot++) {
            count += drill.debugOutput().getStackInSlot(slot).getCount();
        }
        return count;
    }

    private static void deposit(ServerLevel level, BlockPos pos, int amount) {
        level.setBlock(pos, ModBlocks.ORE_DEPOSIT.get().defaultBlockState(), Block.UPDATE_ALL);
        OreDepositData.set(
                level,
                pos,
                OreDepositStonePalette.indexOf(level, Blocks.STONE),
                OreDepositOrePalette.indexOf(level, Blocks.IRON_ORE),
                amount,
                0,
                0,
                2);
    }
}
