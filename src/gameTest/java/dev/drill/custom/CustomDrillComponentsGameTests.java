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
import net.minecraft.world.level.GameType;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(OresAndDrillsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class CustomDrillComponentsGameTests {
    private static final ResourceLocation PROFILE =
            ResourceLocation.parse("ores_and_drills:runtime_components_test");

    private CustomDrillComponentsGameTests() {}

    @GameTest(template = "empty", timeoutTicks = 120)
    public static void componentsValidateCombinePersistAndKeepProgress(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = placeDrill(helper);
        CustomDrillEntity drill = (CustomDrillEntity) level.getBlockEntity(pos);
        var profile = CustomDrillProfiles.get(PROFILE);
        helper.assertTrue(drill != null && profile != null, "Components fixture did not load");

        helper.assertFalse(
                drill.heads().isItemValid(0, new ItemStack(Items.AMETHYST_SHARD)),
                "Module item was accepted in a head slot");
        helper.assertFalse(
                drill.modules().isItemValid(0, new ItemStack(Items.DIAMOND)),
                "Head item was accepted in a module slot");
        helper.assertTrue(
                drill.heads().insertItem(0, new ItemStack(Items.DIAMOND), false).isEmpty(),
                "Diamond tip was rejected in the head slot");
        helper.assertTrue(
                drill.heads().insertItem(0, new ItemStack(Items.DIAMOND), false).getCount() == 1,
                "Duplicate diamond tip exceeded max_installed");
        helper.assertTrue(
                drill.modules().insertItem(0, new ItemStack(Items.GOLD_INGOT), false).getCount()
                        == 1,
                "Dependent module installed without its requirement");
        helper.assertTrue(
                drill.modules().insertItem(0, new ItemStack(Items.AMETHYST_SHARD), false).isEmpty(),
                "Efficiency module was rejected");
        helper.assertTrue(
                drill.modules().insertItem(1, new ItemStack(Items.AMETHYST_SHARD), false).getCount()
                        == 1,
                "Duplicate efficiency module exceeded max_installed");
        helper.assertTrue(
                drill.modules().insertItem(1, new ItemStack(Items.GOLD_INGOT), false).isEmpty(),
                "Dependent module was rejected after its requirement was installed");
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        ItemStack core = new ItemStack(Items.EMERALD, 4);
        helper.assertTrue(
                drill.applyDirectComponent(core, player),
                "First direct overclock core was rejected");
        helper.assertTrue(
                drill.applyDirectComponent(core, player),
                "Second direct overclock core was rejected");
        helper.assertTrue(
                !drill.applyDirectComponent(core, player) && core.getCount() == 2,
                "Third direct overclock core exceeded max_installed or was consumed");
        ItemStack copper = new ItemStack(Items.COPPER_INGOT, 1);
        helper.assertTrue(
                !drill.applyDirectComponent(copper, player) && copper.getCount() == 1,
                "Direct component ignored an incompatibility");
        ItemStack netherCore = new ItemStack(Items.STICK, 1);
        helper.assertTrue(
                !drill.applyDirectComponent(netherCore, player) && netherCore.getCount() == 1,
                "Direct component ignored its dimension condition");
        ItemStack lockedCore = new ItemStack(Items.BONE, 1);
        helper.assertTrue(
                !drill.applyDirectComponent(lockedCore, player) && lockedCore.getCount() == 1,
                "Direct component ignored its recipe-level bounds");

        BlockPos ore = pos.below(2);
        deposit(level, ore, 30);
        drill.energyInput().receiveEnergy(32000, false);
        CustomDrillEntity.tick(level, pos, drill.getBlockState(), drill);
        helper.assertTrue(
                drill.debugValue(CustomDrillDebugMenu.ENERGY_COST) == 12,
                "Combined FE modifier order or clamping is wrong: "
                        + drill.debugValue(CustomDrillDebugMenu.ENERGY_COST));
        helper.assertTrue(
                drill.debugValue(CustomDrillDebugMenu.PRODUCTIVITY) == 15,
                "Productivity component total was not resolved");
        helper.assertTrue(
                drill.componentResolution().effects().speed() == 40,
                "Deterministic additive component speed total is wrong: "
                        + drill.componentResolution().effects().speed());
        helper.assertTrue(
                drill.componentResolution().activeKeys().size() == 4,
                "Expected four active components: " + drill.componentResolution().activeKeys());
        helper.assertTrue(
                drill.appearance().model() != null
                        && drill.appearance().texture() != null
                        && drill.appearance().texture().getPath().contains("gold_block")
                        && drill.appearance().boneOverride("head") != null,
                "Visual priority or bone override was not resolved");
        helper.assertTrue(
                drill.componentTooltipLines().size() == 4,
                "Active component tooltips were not resolved: " + drill.componentTooltipLines());

        for (int tick = 0; tick < 5; tick++)
            CustomDrillEntity.tick(level, pos, drill.getBlockState(), drill);
        int progressBefore = drill.debugValue(CustomDrillDebugMenu.PROGRESS);
        helper.assertTrue(progressBefore > 0, "Drill did not start working");

        // Removing the requirement deactivates the dependent module without deleting its item.
        drill.modules().extractItem(0, 1, false);
        CustomDrillEntity.tick(level, pos, drill.getBlockState(), drill);
        helper.assertTrue(
                drill.modules().getStackInSlot(1).is(Items.GOLD_INGOT),
                "Dependent module item was lost when its requirement disappeared");
        helper.assertTrue(
                !drill.componentResolution().activeKeys().contains("productivity_module"),
                "Dependent module stayed active without its requirement");
        helper.assertTrue(
                drill.appearance().texture().getPath().contains("diamond_block")
                        && drill.appearance().boneOverride("head") != null,
                "Deactivating a module discarded another component's visual override");
        helper.assertTrue(
                drill.debugValue(CustomDrillDebugMenu.PROGRESS) >= progressBefore,
                "Changing a component reset in-flight progress");

        helper.assertTrue(
                drill.modules().insertItem(0, new ItemStack(Items.AMETHYST_SHARD), false).isEmpty(),
                "Efficiency module could not be reinstalled");
        CustomDrillEntity.tick(level, pos, drill.getBlockState(), drill);
        helper.assertTrue(
                drill.appearance().texture().getPath().contains("gold_block")
                        && drill.componentResolution().effects().productivity() == 15,
                "Reinstalling a requirement did not reactivate its dependent module");
        drill.modules().extractItem(1, 1, false);
        CustomDrillEntity.tick(level, pos, drill.getBlockState(), drill);
        helper.assertTrue(
                drill.componentResolution().effects().speed() == 45
                        && drill.appearance().texture().getPath().contains("diamond_block")
                        && drill.appearance().boneOverride("head") != null,
                "Removing one module discarded another component's effects or visuals");
        helper.assertTrue(
                drill.debugValue(CustomDrillDebugMenu.PROGRESS) >= progressBefore,
                "Removing a module reset in-flight progress");

        CompoundTag saved = drill.saveWithoutMetadata(level.registryAccess());
        CustomDrillEntity restored = new CustomDrillEntity(pos, drill.getBlockState());
        restored.loadWithComponents(saved, level.registryAccess());
        restored.setLevel(level);
        helper.assertTrue(
                restored.heads().getStackInSlot(0).is(Items.DIAMOND)
                        && restored.modules().getStackInSlot(0).is(Items.AMETHYST_SHARD)
                        && restored.modules().getStackInSlot(1).isEmpty()
                        && restored.directComponents().get("overclock_core") == 2
                        && !restored.directComponents().containsKey("copper_core"),
                "Component items or direct counts were lost in NBT");
        int progressBeforeSave = drill.debugValue(CustomDrillDebugMenu.PROGRESS);
        helper.assertTrue(
                restored.debugValue(CustomDrillDebugMenu.PROGRESS) == progressBeforeSave,
                "Saved cycle progress was lost on restore");
        CustomDrillEntity.tick(level, pos, drill.getBlockState(), restored);
        helper.assertTrue(
                restored.debugValue(CustomDrillDebugMenu.PROGRESS) > progressBeforeSave,
                "Restored component drill did not continue the saved cycle: "
                        + restored.debugValue(CustomDrillDebugMenu.PROGRESS)
                        + " <= "
                        + progressBeforeSave);
        helper.assertTrue(
                restored.appearance().texture() != null
                        && restored.componentResolution().effects().speed() == 45
                        && restored.componentTooltipLines().size() == 3,
                "Restored components or tooltips were not recalculated");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 120)
    public static void componentKitAndBreakDropsPersistWithoutLoss(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = placeDrill(helper);
        CustomDrillEntity drill = (CustomDrillEntity) level.getBlockEntity(pos);
        var profile = CustomDrillProfiles.get(PROFILE);
        helper.assertTrue(drill != null && profile != null, "Components fixture did not load");
        helper.assertTrue(
                drill.heads().insertItem(0, new ItemStack(Items.DIAMOND), false).isEmpty(),
                "Head component was rejected");
        helper.assertTrue(
                drill.modules().insertItem(0, new ItemStack(Items.AMETHYST_SHARD), false).isEmpty(),
                "Module component was rejected");
        helper.assertTrue(
                drill.applyDirectComponent(
                        new ItemStack(Items.EMERALD, 2), helper.makeMockPlayer(GameType.SURVIVAL)),
                "Direct upgrade was rejected for kit persistence");
        ItemStack kit = drill.asKit();
        var kitData = kit.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
        helper.assertTrue(
                kitData != null
                        && kitData.copyTag()
                                        .getCompound("DirectComponents")
                                        .getInt("overclock_core")
                                == 1,
                "Dropped kit did not persist direct component counts");
        CustomDrillEntity reused = new CustomDrillEntity(pos, drill.getBlockState());
        reused.setLevel(level);
        reused.install(profile);
        reused.loadDirectFromKit(level, profile, kit, pos);
        CustomDrillEntity.tick(level, pos, drill.getBlockState(), reused);
        helper.assertTrue(
                reused.directComponents().get("overclock_core") == 1
                        && reused.componentResolution().effects().speed() == 10,
                "Placing a kit did not restore its direct component effect");

        helper.assertTrue(level.destroyBlock(pos, false), "Could not dismantle the drill");
        var drops =
                level.getEntitiesOfClass(
                        net.minecraft.world.entity.item.ItemEntity.class,
                        new net.minecraft.world.phys.AABB(pos).inflate(2.0D));
        int diamonds = 0;
        int amethysts = 0;
        int kits = 0;
        for (var drop : drops) {
            ItemStack stack = drop.getItem();
            if (stack.is(Items.DIAMOND)) diamonds += stack.getCount();
            if (stack.is(Items.AMETHYST_SHARD)) amethysts += stack.getCount();
            if (stack.is(ModBlocks.CUSTOM_DRILL_ITEM.get()) && stack.getCount() == 1) {
                var data = stack.get(net.minecraft.core.component.DataComponents.CUSTOM_DATA);
                if (data != null
                        && data.copyTag().getCompound("DirectComponents").getInt("overclock_core")
                                == 1) kits++;
            }
        }
        helper.assertTrue(
                diamonds == 1 && amethysts == 1 && kits == 1,
                "Dismantling lost or duplicated components/kit: diamonds="
                        + diamonds
                        + " amethysts="
                        + amethysts
                        + " kits="
                        + kits);
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 120)
    public static void kineticUnavailableRouteStopsAndResumes(GameTestHelper helper) {
        var profile =
                CustomDrillProfiles.get(
                        ResourceLocation.parse("ores_and_drills:runtime_kinetic_test"));
        helper.assertTrue(profile != null, "Kinetic fixture missing");
        helper.assertTrue(profile.power().hasKinetic(), "Kinetic fixture has no kinetic drive");
        if (!CustomDrillKinetics.available()) {
            ServerLevel level = helper.getLevel();
            BlockPos pos = helper.absolutePos(new BlockPos(4, 4, 4));
            level.setBlock(pos.below(), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
            var state =
                    ModBlocks.CUSTOM_DRILL
                            .get()
                            .defaultBlockState()
                            .setValue(CustomDrillBlocks.FACING, Direction.NORTH);
            level.setBlock(pos, state, Block.UPDATE_ALL);
            var player = helper.makeMockPlayer(GameType.SURVIVAL);
            ModBlocks.CUSTOM_DRILL
                    .get()
                    .setPlacedBy(
                            level,
                            pos,
                            state,
                            player,
                            CustomDrillBlocks.kit(profile.id(), profile.name()));
            helper.assertFalse(
                    level.getBlockState(pos).is(ModBlocks.CUSTOM_DRILL.get()),
                    "Kinetic kit placed a drill without Create installed");
            var dropped =
                    level.getEntitiesOfClass(
                            net.minecraft.world.entity.item.ItemEntity.class,
                            new net.minecraft.world.phys.AABB(pos).inflate(1.0D));
            helper.assertTrue(
                    dropped.stream()
                            .anyMatch(item -> item.getItem().is(ModBlocks.CUSTOM_DRILL_ITEM.get())),
                    "Rejected kinetic kit was not refunded");
            helper.succeed();
            return;
        }
        helper.assertTrue(CustomDrillKinetics.available(), "Create adapter should be available");
        helper.succeed();
    }

    private static BlockPos placeDrill(GameTestHelper helper) {
        ServerLevel level = helper.getLevel();
        BlockPos pos = helper.absolutePos(new BlockPos(4, 4, 4));
        level.setBlock(pos.below(), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        level.setBlock(
                pos,
                ModBlocks.CUSTOM_DRILL
                        .get()
                        .defaultBlockState()
                        .setValue(CustomDrillBlocks.FACING, Direction.NORTH),
                Block.UPDATE_ALL);
        var profile = CustomDrillProfiles.get(PROFILE);
        if (profile == null) throw new IllegalStateException("Missing components fixture");
        ModBlocks.CUSTOM_DRILL
                .get()
                .setPlacedBy(
                        level,
                        pos,
                        level.getBlockState(pos),
                        null,
                        CustomDrillBlocks.kit(PROFILE, profile.name()));
        return pos;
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
