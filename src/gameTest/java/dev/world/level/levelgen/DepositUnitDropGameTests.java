package dev.world.level.levelgen;

import dev.OresAndDrillsMod;
import dev.registry.ModBlocks;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(OresAndDrillsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class DepositUnitDropGameTests {
    @GameTest(template = "empty", timeoutTicks = 100)
    public static void onlyLargeTiersLimitEachExtractedUnit(GameTestHelper helper) {
        var level = helper.getLevel();
        var palette = OreDepositPaletteData.get(level);
        int base = palette.baseIndex(Blocks.STONE);
        int ore = palette.oreIndex(Blocks.COPPER_ORE);
        helper.assertTrue(base >= 0 && ore >= 0, "Test ore and host missing from palette");
        var entries = new ArrayList<OreDepositData.GeneratedDeposit>();
        for (OreDepositTier tier : OreDepositTier.values()) {
            BlockPos pos =
                    helper.absolutePos(new BlockPos(1 + tier.index() % 2, 2, 1 + tier.index() / 2));
            level.setBlock(pos, ModBlocks.ORE_DEPOSIT.get().defaultBlockState(), Block.UPDATE_ALL);
            entries.add(new OreDepositData.GeneratedDeposit(pos, base, ore, 8, tier.index()));
        }
        OreDepositData.setGeneratedBatch(level, entries);
        ItemStack recipe = new ItemStack(Items.RAW_COPPER, 4);
        for (OreDepositTier tier : OreDepositTier.values()) {
            BlockPos pos = entries.get(tier.index()).pos();
            int expected = tier.index() >= OreDepositTier.MEDIUM.index() ? 1 : 4;
            ItemStack mined =
                    OreDepositData.mineOneIfAccepted(
                            level, pos, recipe, stack -> stack.getCount() == expected);
            helper.assertTrue(
                    mined.is(Items.RAW_COPPER) && mined.getCount() == expected,
                    "Unexpected recipe yield for " + tier);
            helper.assertTrue(
                    OreDepositData.remainingOreAt(level, pos) == 7,
                    "One successful extraction did not spend one reserve unit for " + tier);
            if (expected == 1) {
                ItemStack nativeDrop = OreDepositData.mineOne(level, pos);
                helper.assertTrue(
                        nativeDrop.is(Items.RAW_COPPER) && nativeDrop.getCount() == 1,
                        "Native copper loot was not capped for " + tier);
                List<ItemStack> blastLoot = OreDepositData.mineByExplosion(level, pos, 2);
                helper.assertTrue(
                        blastLoot.size() == 2
                                && blastLoot.stream()
                                        .allMatch(
                                                stack ->
                                                        stack.is(Items.RAW_COPPER)
                                                                && stack.getCount() == 1),
                        "Blast extraction did not cap each unit for " + tier);
                helper.assertTrue(
                        OreDepositData.remainingOreAt(level, pos) == 4,
                        "Blast extraction did not debit each unit for " + tier);
            }
        }
        helper.assertTrue(recipe.getCount() == 4, "Shared recipe output was mutated");
        helper.succeed();
    }

    @GameTest(template = "empty", timeoutTicks = 100)
    public static void fortuneUsesVanillaFormulaOnOneBaseItem(GameTestHelper helper) {
        var level = helper.getLevel();
        var palette = OreDepositPaletteData.get(level);
        int base = palette.baseIndex(Blocks.STONE);
        int ore = palette.oreIndex(Blocks.COPPER_ORE);
        helper.assertTrue(base >= 0 && ore >= 0, "Test ore and host missing from palette");
        BlockPos pos = helper.absolutePos(new BlockPos(1, 2, 1));
        level.setBlock(pos, ModBlocks.ORE_DEPOSIT.get().defaultBlockState(), Block.UPDATE_ALL);
        OreDepositData.setGeneratedBatch(
                level,
                List.of(
                        new OreDepositData.GeneratedDeposit(
                                pos, base, ore, 120, OreDepositTier.LARGE.index())));
        ItemStack ordinary = new ItemStack(Items.DIAMOND_PICKAXE);
        ItemStack enchanted = ordinary.copy();
        enchanted.enchant(
                level.registryAccess()
                        .lookupOrThrow(Registries.ENCHANTMENT)
                        .getOrThrow(Enchantments.FORTUNE),
                3);
        boolean sawBonus = false;
        for (int i = 0; i < 48; i++) {
            ItemStack plain = OreDepositData.mineOne(level, pos, null, ordinary);
            helper.assertTrue(
                    plain.is(Items.RAW_COPPER) && plain.getCount() == 1,
                    "Unenchanted tool did not get exactly one raw copper");
            ItemStack lucky = OreDepositData.mineOne(level, pos, null, enchanted);
            helper.assertTrue(
                    lucky.is(Items.RAW_COPPER) && lucky.getCount() >= 1 && lucky.getCount() <= 4,
                    "Fortune III did not multiply a base stack of one");
            sawBonus |= lucky.getCount() > 1;
        }
        helper.assertTrue(sawBonus, "Fortune never produced a bonus item");
        helper.assertTrue(
                OreDepositData.remainingOreAt(level, pos) == 24,
                "Fortune bonus consumed additional reserve units");
        helper.succeed();
    }
}
