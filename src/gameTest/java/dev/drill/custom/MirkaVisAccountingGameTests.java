package dev.drill.custom;

import com.leclowndu93150.thaumaturge.api.aura.AuraHelper;
import dev.OresAndDrillsMod;
import dev.world.level.levelgen.OreDepositData;
import net.minecraft.core.BlockPos;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(OresAndDrillsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class MirkaVisAccountingGameTests {
    @GameTest(template = "empty", timeoutTicks = 120)
    public static void visMustCoverCombinedCosts(GameTestHelper h) {
        if (!ModList.get().isLoaded("thaumaturge")) {
            h.succeed();
            return;
        }
        ServerLevel l = h.getLevel();
        BlockPos pos = CustomDrillPowerGameTests.placeDrill(h, "ores_and_drills:mirka_shared_vis");
        var d = (CustomDrillEntity) l.getBlockEntity(pos);
        var ore = pos.below(2);
        CustomDrillPowerGameTests.deposit(l, ore, 30);
        AuraHelper.drainVis(l, pos, 100000.0F, false);
        AuraHelper.addVis(l, pos, 0.75F);
        float before = AuraHelper.getVis(l, pos);
        h.assertTrue(before >= 0.5F && before < 1.0F, "Vis fixture invalid: " + before);
        CustomDrillEntity.tick(l, pos, d.getBlockState(), d);
        float after = AuraHelper.getVis(l, pos);
        int stock = OreDepositData.remainingOreAt(l, ore);
        h.assertTrue(
                Math.abs(before - after) < 0.01F && stock == 30,
                "Combined aura demand incorrectly committed: stock="
                        + stock
                        + ", vis="
                        + before
                        + " -> "
                        + after);
        h.succeed();
    }
}
