package dev.world.block.entity;

import dev.OresAndDrillsMod;
import dev.drill.AdvancedMiningDrill;
import dev.drill.ElectricMiningDrill;
import dev.drill.UltimateMiningDrill;
import dev.registry.ModBlocks;
import dev.world.inventory.AbstractEnergyDrillMenu;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.GameType;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(OresAndDrillsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class DrillModuleTierGameTests {
    private DrillModuleTierGameTests() {}

    @GameTest(template = "empty")
    public static void productivityModulesOnlyAffectElectricTiersTwoAndThree(
            GameTestHelper helper) {
        BlockPos pos = helper.absolutePos(BlockPos.ZERO);
        var drills =
                List.of(
                        new ElectricMiningDrill.BlockEntity(
                                pos, ModBlocks.ELECTRIC_MINING_DRILL.get().defaultBlockState()),
                        new AdvancedMiningDrill.BlockEntity(
                                pos, ModBlocks.ADVANCED_MINING_DRILL.get().defaultBlockState()),
                        new UltimateMiningDrill.BlockEntity(
                                pos, ModBlocks.ULTIMATE_MINING_DRILL.get().defaultBlockState()));
        var player = helper.makeMockPlayer(GameType.SURVIVAL);
        var playerInv = player.getInventory();
        var menus =
                List.of(
                        new ElectricMiningDrill.Menu(1, playerInv),
                        new AdvancedMiningDrill.Menu(2, playerInv),
                        new UltimateMiningDrill.Menu(3, playerInv));
        ItemStack prod = module("productivity_module_1");
        ItemStack speed = module("speed_module_1");
        ItemStack efficiency = module("efficiency_module_1");
        helper.assertTrue(
                !prod.isEmpty() && !speed.isEmpty() && !efficiency.isEmpty(),
                "Missing module item");
        int slot = AbstractEnergyDrillBlockEntity.FIRST_MODULE_SLOT;
        for (int i = 0; i < drills.size(); i++) {
            var drill = drills.get(i);
            boolean compatible = i > 0;
            var inventory = drill.getInventory();
            var menu = menus.get(i);
            helper.assertTrue(
                    menu.clickMenuButton(player, AbstractEnergyDrillMenu.OPEN_MODULE_PANEL),
                    "Could not open the module panel for tier " + (i + 1));
            var menuSlot =
                    menu.slots.stream()
                            .filter(
                                    s ->
                                            s.x == AbstractEnergyDrillMenu.MODULE_SLOT_X
                                                    && s.y == AbstractEnergyDrillMenu.MODULE_SLOT_Y)
                            .findFirst()
                            .orElseThrow(() -> new AssertionError("Missing module slot"));
            helper.assertTrue(
                    inventory.canPlaceItem(slot, prod) == compatible
                            && menuSlot.mayPlace(prod) == compatible,
                    "Server or display accepted productivity at the wrong tier");
            helper.assertTrue(
                    inventory.canPlaceItem(slot, speed) && inventory.canPlaceItem(slot, efficiency),
                    "A different module family was incorrectly disabled");
            int base = drill.getProductivityPercent();
            // An old world may already have the module installed; it must stay retrievable.
            inventory.setItem(slot, prod.copy());
            helper.assertTrue(
                    drill.getProductivityPercent() == base + (compatible ? 4 : 0)
                            && drill.getModuleSpeedPercent() == (compatible ? -5 : 0)
                            && drill.getModuleEnergyPercent() == (compatible ? 40 : 0),
                    "A legacy module added a bonus or penalty at an incompatible tier");
            helper.assertTrue(
                    ItemStack.isSameItemSameComponents(inventory.removeItem(slot, 1), prod),
                    "The module could not be removed from its old slot");
        }
        helper.succeed();
    }

    private static ItemStack module(String id) {
        return new ItemStack(
                BuiltInRegistries.ITEM.get(
                        ResourceLocation.fromNamespaceAndPath(OresAndDrillsMod.MOD_ID, id)));
    }
}
