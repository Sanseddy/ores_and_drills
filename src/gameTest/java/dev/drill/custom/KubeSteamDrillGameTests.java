package dev.drill.custom;

import dev.OresAndDrillsMod;
import dev.registry.ModBlocks;
import dev.world.level.levelgen.OreDepositData;
import dev.world.level.levelgen.OreDepositOrePalette;
import dev.world.level.levelgen.OreDepositStonePalette;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

/** Run only when the bundled KubeJS example scripts are actually installed in the fixture. */
@GameTestHolder(OresAndDrillsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class KubeSteamDrillGameTests {
    private static final ResourceLocation STEAM_ID =
            ResourceLocation.parse("ores_and_drills:example_steam");
    private static final ResourceLocation PROFILE_ID =
            ResourceLocation.parse("ores_and_drills:steam_demo");

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void kubeJsSteamConsumesAndOutputsOnlyAtCommit(GameTestHelper helper) {
        if (!net.neoforged.fml.ModList.get().isLoaded("kubejs")) {
            OresAndDrillsMod.LOGGER.info("Steam fixture skipped: KubeJS is not installed");
            helper.succeed();
            return;
        }
        var level = helper.getLevel();
        var profile = CustomDrillProfiles.get(PROFILE_ID);
        helper.assertTrue(profile != null, "KubeJS did not register the example profile");
        var steam = BuiltInRegistries.FLUID.getOptional(STEAM_ID).orElseThrow();
        BlockPos base = helper.absolutePos(new BlockPos(4, 4, 4));
        // Keep the 2x2x2 body inside the controller chunk wherever the GameTest grid places it.
        BlockPos at = base.offset(footprintNudge(base.getX()), 0, footprintNudge(base.getZ()));
        for (int x = 0; x < 2; x++)
            for (int z = 0; z < 2; z++)
                level.setBlock(
                        at.offset(x, -1, z), Blocks.STONE.defaultBlockState(), Block.UPDATE_ALL);
        var state =
                ModBlocks.CUSTOM_DRILL
                        .get()
                        .defaultBlockState()
                        .setValue(CustomDrillBlocks.FACING, Direction.NORTH);
        level.setBlock(at, state, Block.UPDATE_ALL);
        ModBlocks.CUSTOM_DRILL
                .get()
                .setPlacedBy(
                        level, at, state, null, CustomDrillBlocks.kit(PROFILE_ID, profile.name()));
        var drill = (CustomDrillEntity) level.getBlockEntity(at);
        helper.assertTrue(
                drill != null
                        && CustomDrillBlocks.complete(level, at, Direction.NORTH, profile.layout()),
                "Custom drill with precise collision did not place");
        var ore = at.below(2);
        level.setBlock(ore, ModBlocks.ORE_DEPOSIT.get().defaultBlockState(), Block.UPDATE_ALL);
        OreDepositData.set(
                level,
                ore,
                OreDepositStonePalette.indexOf(level, Blocks.STONE),
                OreDepositOrePalette.indexOf(level, Blocks.IRON_ORE),
                30,
                0,
                0,
                2);
        var in =
                level.getCapability(
                        Capabilities.FluidHandler.BLOCK, at.offset(1, 0, 1), Direction.SOUTH);
        var out =
                level.getCapability(
                        Capabilities.FluidHandler.BLOCK, at.offset(0, 0, 1), Direction.WEST);
        var items =
                level.getCapability(
                        Capabilities.ItemHandler.BLOCK, at.offset(1, 0, 0), Direction.NORTH);
        var extra =
                level.getCapability(
                        Capabilities.ItemHandler.BLOCK, at.offset(1, 0, 1), Direction.EAST);
        helper.assertTrue(
                in != null && out != null && items != null && extra != null,
                "Missing named capability");
        helper.assertTrue(
                items.getSlots() == 3 && extra.getSlots() == 3,
                "Output ports share the wrong buffer");
        helper.assertTrue(
                level.getCapability(Capabilities.EnergyStorage.BLOCK, at, Direction.NORTH) == null,
                "Pure steam drill exposes FE");
        helper.assertTrue(
                in.fill(new FluidStack(Fluids.WATER, 900), IFluidHandler.FluidAction.EXECUTE) == 0
                        && out.fill(
                                        new FluidStack(Fluids.WATER, 900),
                                        IFluidHandler.FluidAction.EXECUTE)
                                == 0,
                "Wrong fluid entered the input or output");
        helper.assertTrue(
                in.fill(new FluidStack(steam, 499), IFluidHandler.FluidAction.EXECUTE) == 499,
                "Steam could not enter its configured port");
        for (int i = 0; i < 60; i++) CustomDrillEntity.tick(level, at, state, drill);
        helper.assertTrue(
                OreDepositData.remainingOreAt(level, ore) == 30
                        && in.getFluidInTank(0).getAmount() == 499,
                "A sub-threshold inlet was spent");
        helper.assertTrue(
                in.fill(new FluidStack(steam, 101), IFluidHandler.FluidAction.EXECUTE) == 101,
                "Steam did not fill independently");
        for (int i = 0; i < 65; i++) CustomDrillEntity.tick(level, at, state, drill);
        helper.assertTrue(
                OreDepositData.remainingOreAt(level, ore) == 29
                        && in.getFluidInTank(0).getAmount() == 350
                        && out.getFluidInTank(0).getAmount() == 150,
                "A full cycle must use 250 mB of steam, output one ore and 150 mB of condensate");
        helper.assertTrue(
                items.getStackInSlot(0).is(Items.RAW_IRON) && extra.getStackInSlot(0).isEmpty(),
                "The first ore did not go to the primary output");
        helper.assertTrue(
                drill.modules().isItemValid(0, new ItemStack(Items.AMETHYST_SHARD))
                        && !drill.modules().isItemValid(0, new ItemStack(Items.DIRT)),
                "Custom module rules were ignored");
        helper.assertTrue(
                CustomDrillGuiLayout.parse(
                                        drill.extension("gui"),
                                        drill.tankIds(),
                                        drill.moduleSlots(),
                                        drill.debugOutput().getSlots())
                                .width()
                        == 176,
                "Example GUI declaration was rejected");
        var saved = drill.saveWithoutMetadata(level.registryAccess());
        var restored = new CustomDrillEntity(at, state);
        restored.loadWithComponents(saved, level.registryAccess());
        helper.assertTrue(
                restored.fluidAmount("steam") == 350 && restored.fluidAmount("condensate") == 150,
                "Independent tanks lost contents across serialization");
        helper.assertTrue(
                out.drain(150, IFluidHandler.FluidAction.EXECUTE).is(Fluids.WATER)
                        && out.getFluidInTank(0).isEmpty(),
                "Condensate cannot be extracted at the declared side");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 60)
    public static void kubeJsExamplesAndAddonRecipesLoad(GameTestHelper helper) {
        if (!net.neoforged.fml.ModList.get().isLoaded("kubejs")) {
            helper.succeed();
            return;
        }
        for (String id :
                List.of(
                        "ores_and_drills:component_demo",
                        "ores_and_drills:render_type_demo",
                        "ores_and_drills:fluid_power_demo")) {
            helper.assertTrue(
                    CustomDrillProfiles.get(ResourceLocation.parse(id)) != null,
                    "Example profile was not generated: " + id);
        }
        checkProfileWhenLoaded(helper, "create", "ores_and_drills:kinetic_demo");
        checkProfileWhenLoaded(helper, "mekanism", "ores_and_drills:chemical_demo");
        if (net.neoforged.fml.ModList.get().isLoaded("thaumaturge")) {
            helper.assertTrue(
                    CustomDrillProfiles.get(ResourceLocation.parse("ores_and_drills:essentia_demo"))
                                    != null
                            && CustomDrillProfiles.get(
                                            ResourceLocation.parse("ores_and_drills:vis_demo"))
                                    != null,
                    "Thaumaturge example profiles were not generated");
        }
        if (net.neoforged.fml.ModList.get().isLoaded("modern_industrialization")) {
            helper.assertTrue(
                    CustomDrillProfiles.get(ResourceLocation.parse("ores_and_drills:mi_eu_demo"))
                                    != null
                            && CustomDrillProfiles.get(
                                            ResourceLocation.parse(
                                                    "ores_and_drills:mi_fluids_demo"))
                                    != null,
                    "Modern Industrialization example profiles were not generated");
        }
        var recipes = helper.getLevel().getRecipeManager();
        checkRecipeWhenLoaded(
                helper,
                "enderio",
                recipes,
                "ores_and_drills:enderio_alloy_example",
                "ores_and_drills:enderio_soul_binding_example");
        checkRecipeWhenLoaded(
                helper,
                "mekanism",
                recipes,
                "ores_and_drills:mekanism_infusing_example",
                "ores_and_drills:mekanism_crushing_example");
        checkRecipeWhenLoaded(
                helper,
                "kubethaum",
                recipes,
                "ores_and_drills:thaumaturge_crucible_example",
                "ores_and_drills:thaumaturge_infusion_example");
        checkRecipeWhenLoaded(
                helper,
                "modern_industrialization",
                recipes,
                "ores_and_drills:mi_assembler_example");
        helper.succeed();
    }

    private static void checkProfileWhenLoaded(GameTestHelper helper, String mod, String profile) {
        if (net.neoforged.fml.ModList.get().isLoaded(mod)) {
            helper.assertTrue(
                    CustomDrillProfiles.get(ResourceLocation.parse(profile)) != null,
                    "Example profile was not generated for " + mod + ": " + profile);
        }
    }

    private static void checkRecipeWhenLoaded(
            GameTestHelper helper,
            String mod,
            net.minecraft.world.item.crafting.RecipeManager recipes,
            String... ids) {
        if (!net.neoforged.fml.ModList.get().isLoaded(mod)) return;
        for (String id : ids) {
            helper.assertTrue(
                    recipes.byKey(ResourceLocation.parse(id)).isPresent(),
                    "Addon example recipe was not loaded for " + mod + ": " + id);
        }
    }

    private static int footprintNudge(int coordinate) {
        return Math.floorMod(coordinate, 16) == 15 ? -2 : 0;
    }
}
