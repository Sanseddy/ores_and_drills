package dev.drill.custom;

import dev.OresAndDrillsMod;
import dev.drill.custom.CustomDrillProfiles.Profile;
import dev.world.level.levelgen.OreDepositData;
import dev.world.level.levelgen.OreDepositRemovalGuard;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(OresAndDrillsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CustomDrillCyclePersistenceGameTests {
    private static final ResourceLocation CYCLE_PROFILE =
            ResourceLocation.parse("ores_and_drills:runtime_cycle_persistence_test");
    private static final ResourceLocation COMPONENTS_PROFILE =
            ResourceLocation.parse("ores_and_drills:runtime_components_test");
    private static final ResourceLocation PRODUCTIVITY_PROFILE =
            ResourceLocation.parse("ores_and_drills:runtime_productivity_test");

    private CustomDrillCyclePersistenceGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 120)
    public static void cycleProgressAndCarrySurviveSaveAndComplete(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos =
                CustomDrillPowerGameTests.placeDrill(
                        helper, "ores_and_drills:runtime_cycle_persistence_test");
        CustomDrillEntity drill = (CustomDrillEntity) level.getBlockEntity(pos);
        BlockPos ore = pos.below(2);
        CustomDrillPowerGameTests.deposit(level, ore, 30);
        helper.assertTrue(
                drill.applyDirectComponent(
                        new ItemStack(Items.GOLD_INGOT), helper.makeMockPlayer(GameType.SURVIVAL)),
                "Speed component was rejected");
        CustomDrillEntity.tick(level, pos, drill.getBlockState(), drill);
        helper.assertTrue(
                drill.debugValue(CustomDrillDebugMenu.PROGRESS) == 1,
                "Fixture did not reach one progress tick");

        CompoundTag saved = drill.saveWithoutMetadata(level.registryAccess());
        helper.assertTrue(
                saved.getInt("CycleProgress") == 1
                        && saved.getInt("CycleProgressCarry") == 50
                        && saved.getInt("CycleTicks") == 10
                        && saved.contains("CycleTargetPos")
                        && !saved.getString("CycleTargetBlock").isEmpty()
                        && !saved.getString("CycleTargetSource").isEmpty(),
                "Paid cycle progress, carry or target were not saved");
        CustomDrillEntity restored = new CustomDrillEntity(pos, drill.getBlockState());
        restored.loadWithComponents(saved, level.registryAccess());
        restored.setLevel(level);
        helper.assertTrue(
                restored.debugValue(CustomDrillDebugMenu.PROGRESS) == 1,
                "Loaded cycle progress was discarded before the first tick");
        CustomDrillEntity.tick(level, pos, drill.getBlockState(), restored);
        helper.assertTrue(
                restored.debugValue(CustomDrillDebugMenu.PROGRESS) == 3
                        && OreDepositData.remainingOreAt(level, ore) == 30
                        && outputCount(restored) == 0,
                "Restored cycle lost its fractional carry or progress: "
                        + restored.debugValue(CustomDrillDebugMenu.PROGRESS));
        for (int i = 0; i < 5; i++)
            CustomDrillEntity.tick(level, pos, drill.getBlockState(), restored);
        helper.assertTrue(
                restored.debugValue(CustomDrillDebugMenu.PROGRESS) == 0
                        && OreDepositData.remainingOreAt(level, ore) == 29
                        && restored.debugOutput().getStackInSlot(0).is(Items.RAW_IRON),
                "Continued cycle did not settle at the same completion point");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 120)
    public static void savedCycleIsDroppedWhenItsTargetChanged(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos =
                CustomDrillPowerGameTests.placeDrill(
                        helper, "ores_and_drills:runtime_cycle_persistence_test");
        CustomDrillEntity drill = (CustomDrillEntity) level.getBlockEntity(pos);
        BlockPos ore = pos.below(2);
        CustomDrillPowerGameTests.deposit(level, ore, 30);
        drill.applyDirectComponent(
                new ItemStack(Items.GOLD_INGOT), helper.makeMockPlayer(GameType.SURVIVAL));
        CustomDrillEntity.tick(level, pos, drill.getBlockState(), drill);
        CompoundTag saved = drill.saveWithoutMetadata(level.registryAccess());
        helper.assertTrue(
                BlockPos.of(saved.getLong("CycleTargetPos")).equals(ore),
                "Saved target was not the ore deposit: "
                        + BlockPos.of(saved.getLong("CycleTargetPos"))
                        + " vs "
                        + ore
                        + " block="
                        + saved.getString("CycleTargetBlock")
                        + " source="
                        + saved.getString("CycleTargetSource"));
        helper.assertTrue(
                OreDepositRemovalGuard.runAuthorized(
                        level,
                        ore,
                        () -> {
                            level.setBlock(ore, Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
                            return true;
                        }),
                "Could not authorize replacement of the saved target");
        helper.assertTrue(
                level.getBlockState(ore).is(Blocks.STONE),
                "Could not replace the target with stone: " + level.getBlockState(ore));

        CustomDrillEntity restored = new CustomDrillEntity(pos, drill.getBlockState());
        restored.loadWithComponents(saved, level.registryAccess());
        restored.setLevel(level);
        CustomDrillEntity.tick(level, pos, drill.getBlockState(), restored);
        helper.assertTrue(
                restored.debugValue(CustomDrillDebugMenu.PROGRESS) == 0
                        && "no_ore".equals(restored.workState()),
                "Saved progress was applied after its target disappeared: progress="
                        + restored.debugValue(CustomDrillDebugMenu.PROGRESS)
                        + " state="
                        + restored.workState());
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 120)
    public static void savedCycleRejectsMismatchedProfileAndBounds(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos =
                CustomDrillPowerGameTests.placeDrill(
                        helper, "ores_and_drills:runtime_cycle_persistence_test");
        CustomDrillEntity drill = (CustomDrillEntity) level.getBlockEntity(pos);
        BlockPos ore = pos.below(2);
        CustomDrillPowerGameTests.deposit(level, ore, 30);
        drill.applyDirectComponent(
                new ItemStack(Items.GOLD_INGOT), helper.makeMockPlayer(GameType.SURVIVAL));
        CustomDrillEntity.tick(level, pos, drill.getBlockState(), drill);
        CompoundTag saved = drill.saveWithoutMetadata(level.registryAccess());

        CompoundTag wrongTicks = saved.copy();
        wrongTicks.putInt("CycleTicks", 11);
        CompoundTag invalidProgress = saved.copy();
        invalidProgress.putInt("CycleProgress", 10);
        CompoundTag invalidCarry = saved.copy();
        invalidCarry.putInt("CycleProgressCarry", 100);
        for (CompoundTag invalid : java.util.List.of(wrongTicks, invalidProgress, invalidCarry)) {
            CustomDrillEntity rejected = new CustomDrillEntity(pos, drill.getBlockState());
            rejected.loadWithComponents(invalid, level.registryAccess());
            helper.assertTrue(
                    rejected.debugValue(CustomDrillDebugMenu.PROGRESS) == 0,
                    "Invalid saved cycle state was accepted");
        }

        CompoundTag wrongTarget = saved.copy();
        wrongTarget.putString("CycleTargetBlock", "minecraft:stone");
        CustomDrillEntity restored = new CustomDrillEntity(pos, drill.getBlockState());
        restored.loadWithComponents(wrongTarget, level.registryAccess());
        restored.setLevel(level);
        CustomDrillEntity.tick(level, pos, drill.getBlockState(), restored);
        helper.assertTrue(
                restored.debugValue(CustomDrillDebugMenu.PROGRESS) == 1
                        && OreDepositData.remainingOreAt(level, ore) == 30,
                "Mismatched saved target resumed old progress instead of starting fresh");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 120)
    public static void reloadAndComponentChangesKeepProgressAndCarry(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos =
                CustomDrillPowerGameTests.placeDrill(
                        helper, "ores_and_drills:runtime_components_test");
        CustomDrillEntity drill = (CustomDrillEntity) level.getBlockEntity(pos);
        BlockPos ore = pos.below(2);
        CustomDrillPowerGameTests.deposit(level, ore, 30);
        helper.assertTrue(
                drill.heads().insertItem(0, new ItemStack(Items.DIAMOND), false).isEmpty()
                        && drill.modules()
                                .insertItem(0, new ItemStack(Items.AMETHYST_SHARD), false)
                                .isEmpty(),
                "Components could not be installed");
        helper.assertTrue(
                drill.energyInput().receiveEnergy(32000, false) == 32000,
                "Could not charge the component test drill");
        CustomDrillEntity.tick(level, pos, drill.getBlockState(), drill);
        CustomDrillEntity.tick(level, pos, drill.getBlockState(), drill);
        helper.assertTrue(
                drill.debugValue(CustomDrillDebugMenu.PROGRESS) == 2,
                "Component fixture did not reach its expected progress");

        Profile before = CustomDrillProfiles.get(COMPONENTS_PROFILE);
        CustomDrillProfiles.reload(level.getServer().getResourceManager());
        Profile after = CustomDrillProfiles.get(COMPONENTS_PROFILE);
        helper.assertTrue(
                before != null && after != null && before != after,
                "Profile reload did not replace the profile");
        CustomDrillEntity.tick(level, pos, drill.getBlockState(), drill);
        helper.assertTrue(
                drill.debugValue(CustomDrillDebugMenu.PROGRESS) == 3
                        && drill.appearance().texture() != null
                        && drill.appearance().texture().getPath().contains("diamond_block"),
                "Reload reset paid progress or component visuals");
        drill.modules().extractItem(0, 1, false);
        CustomDrillEntity.tick(level, pos, drill.getBlockState(), drill);
        helper.assertTrue(
                drill.debugValue(CustomDrillDebugMenu.PROGRESS) == 5
                        && drill.componentResolution().effects().speed() == 25
                        && drill.appearance().texture().getPath().contains("diamond_block"),
                "Removing a component reset cycle progress or another component's visuals");

        CompoundTag saved = drill.saveWithoutMetadata(level.registryAccess());
        CustomDrillEntity restored = new CustomDrillEntity(pos, drill.getBlockState());
        restored.loadWithComponents(saved, level.registryAccess());
        restored.setLevel(level);
        CustomDrillEntity.tick(level, pos, drill.getBlockState(), restored);
        helper.assertTrue(
                restored.debugValue(CustomDrillDebugMenu.PROGRESS) == 6
                        && restored.heads().getStackInSlot(0).is(Items.DIAMOND)
                        && restored.modules().getStackInSlot(0).isEmpty()
                        && restored.appearance().texture().getPath().contains("diamond_block"),
                "Save/load did not continue component cycle progress exactly: "
                        + restored.debugValue(CustomDrillDebugMenu.PROGRESS));
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void reloadAndRestorePayProductivityExactlyOnce(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos =
                CustomDrillPowerGameTests.placeDrill(
                        helper, "ores_and_drills:runtime_productivity_test");
        CustomDrillEntity drill = (CustomDrillEntity) level.getBlockEntity(pos);
        BlockPos ore = pos.below(2);
        CustomDrillPowerGameTests.deposit(level, ore, 10);
        for (int tick = 0; tick < 88; tick++)
            CustomDrillEntity.tick(level, pos, drill.getBlockState(), drill);
        helper.assertTrue(
                outputCount(drill) == 2
                        && drill.debugValue(CustomDrillDebugMenu.PRODUCTIVITY_CARRY) == 99
                        && drill.debugValue(CustomDrillDebugMenu.PROGRESS) == 8,
                "Productivity fixture did not reach the pre-payout state");
        Profile before = CustomDrillProfiles.get(PRODUCTIVITY_PROFILE);
        CustomDrillProfiles.reload(level.getServer().getResourceManager());
        helper.assertTrue(
                before != null
                        && CustomDrillProfiles.get(PRODUCTIVITY_PROFILE) != null
                        && before != CustomDrillProfiles.get(PRODUCTIVITY_PROFILE),
                "Profile reload did not replace the productivity fixture");
        CustomDrillEntity.tick(level, pos, drill.getBlockState(), drill);
        helper.assertTrue(
                outputCount(drill) == 3
                        && drill.debugValue(CustomDrillDebugMenu.PRODUCTIVITY_CARRY) == 0
                        && drill.debugValue(CustomDrillDebugMenu.PROGRESS) == 9
                        && OreDepositData.remainingOreAt(level, ore) == 8,
                "Reload duplicated or skipped the productivity payout");

        CompoundTag saved = drill.saveWithoutMetadata(level.registryAccess());
        CustomDrillEntity restored = new CustomDrillEntity(pos, drill.getBlockState());
        restored.loadWithComponents(saved, level.registryAccess());
        restored.setLevel(level);
        CustomDrillEntity.tick(level, pos, drill.getBlockState(), restored);
        helper.assertTrue(
                outputCount(restored) == 3
                        && restored.debugValue(CustomDrillDebugMenu.PROGRESS) == 10
                        && OreDepositData.remainingOreAt(level, ore) == 8,
                "Restoring after a reload repeated a payout or reset progress: output="
                        + outputCount(restored)
                        + " meter="
                        + restored.debugValue(CustomDrillDebugMenu.PRODUCTIVITY_CARRY)
                        + " progress="
                        + restored.debugValue(CustomDrillDebugMenu.PROGRESS)
                        + " ore="
                        + OreDepositData.remainingOreAt(level, ore));
        helper.succeed();
    }

    private static int outputCount(CustomDrillEntity drill) {
        int count = 0;
        for (int slot = 0; slot < drill.debugOutput().getSlots(); slot++)
            count += drill.debugOutput().getStackInSlot(slot).getCount();
        return count;
    }
}
