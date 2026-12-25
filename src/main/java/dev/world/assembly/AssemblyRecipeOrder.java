package dev.world.assembly;

import java.util.Comparator;
import java.util.List;

/** Same locale-independent recipe order on the server and client. */
final class AssemblyRecipeOrder {
    private static final String STOCK_NAMESPACE = "ores_and_drills:";
    private static final List<String> STOCK_OUTPUTS =
            List.of(
                    // Mining tiers, then survey machines.
                    "electric_mining_drill",
                    "advanced_mining_drill",
                    "ultimate_mining_drill",
                    "exploration_drill",
                    "seismic_survey_station",
                    // Components.
                    "electric_motor",
                    "reinforced_drill_head",
                    "precision_control",
                    "fluid_manifold",
                    // Drill upgrades, increasing tier within each family.
                    "speed_module_1",
                    "speed_module_2",
                    "speed_module_3",
                    "efficiency_module_1",
                    "efficiency_module_2",
                    "efficiency_module_3",
                    "productivity_module_1",
                    "productivity_module_2",
                    "productivity_module_3",
                    // Survey upgrades.
                    "seismic_upgrade_module",
                    "cave_analyzer_module");

    static final Comparator<Key> ORDER =
            Comparator.comparingInt(Key::rank)
                    .thenComparing(Key::outputId)
                    .thenComparing(Key::recipeId);

    private AssemblyRecipeOrder() {}

    static Key key(String outputId, boolean block, String recipeId) {
        int stock =
                outputId.startsWith(STOCK_NAMESPACE)
                        ? STOCK_OUTPUTS.indexOf(outputId.substring(STOCK_NAMESPACE.length()))
                        : -1;
        // Recipes added by packs remain discoverable. Variants producing the same item
        // stay together even when their recipe IDs use a different namespace.
        int rank = stock < 0 ? STOCK_OUTPUTS.size() + (block ? 0 : 1) : stock;
        return new Key(rank, outputId, recipeId);
    }

    record Key(int rank, String outputId, String recipeId) {}
}
