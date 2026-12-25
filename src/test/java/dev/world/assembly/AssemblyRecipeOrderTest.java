package dev.world.assembly;

import static org.junit.jupiter.api.Assertions.assertEquals;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import org.junit.jupiter.api.Test;

class AssemblyRecipeOrderTest {
    @Test
    void stockOrderGroupsMachinesComponentsAndUpgradeFamilies() {
        var expected =
                List.of(
                        "electric_mining_drill",
                        "advanced_mining_drill",
                        "ultimate_mining_drill",
                        "exploration_drill",
                        "seismic_survey_station",
                        "electric_motor",
                        "reinforced_drill_head",
                        "precision_control",
                        "fluid_manifold",
                        "speed_module_1",
                        "speed_module_2",
                        "speed_module_3",
                        "efficiency_module_1",
                        "efficiency_module_2",
                        "efficiency_module_3",
                        "productivity_module_1",
                        "productivity_module_2",
                        "productivity_module_3",
                        "seismic_upgrade_module",
                        "cave_analyzer_module");
        var outputs = new ArrayList<>(expected);
        Collections.shuffle(outputs, new Random(23));
        outputs.sort(
                (a, b) ->
                        AssemblyRecipeOrder.ORDER.compare(
                                AssemblyRecipeOrder.key("ores_and_drills:" + a, false, "pack:" + a),
                                AssemblyRecipeOrder.key(
                                        "ores_and_drills:" + b, false, "pack:" + b)));
        assertEquals(expected, outputs);
    }

    @Test
    void datapackVariantsStayTogetherAndUnknownRecipesAreKeptInStableOrder() {
        var stock =
                AssemblyRecipeOrder.key("ores_and_drills:electric_mining_drill", true, "od:base");
        var variant =
                AssemblyRecipeOrder.key(
                        "ores_and_drills:electric_mining_drill", true, "addon:variant");
        var earlyBlock = AssemblyRecipeOrder.key("addon:alpha", true, "z:recipe");
        var lateBlock = AssemblyRecipeOrder.key("addon:beta", true, "a:recipe");
        var addonItem = AssemblyRecipeOrder.key("addon:electric_mining_drill", false, "a:override");
        var rows = new ArrayList<>(List.of(lateBlock, stock, addonItem, earlyBlock, variant));
        rows.sort(AssemblyRecipeOrder.ORDER);
        assertEquals(List.of(variant, stock, earlyBlock, lateBlock, addonItem), rows);
    }
}
