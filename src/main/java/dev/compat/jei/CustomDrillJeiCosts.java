package dev.compat.jei;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.drill.custom.CustomDrillViewerCatalog.Entry;
import dev.recipe.DrillMiningCondition;
import dev.recipe.DrillMiningFluid;
import dev.recipe.DrillMiningRecipe;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeMap;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.neoforge.NeoForgeTypes;
import mezz.jei.api.recipe.RecipeIngredientRole;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import org.jetbrains.annotations.Nullable;

/**
 * Machine requirements are always derived from the runtime profile, never an author's decoration.
 */
record CustomDrillJeiCosts(
        List<Tank> tanks,
        List<Use> uses,
        List<Product> products,
        Set<ResourceLocation> dimensions,
        int minY,
        int maxY,
        List<DepthRate> rates,
        Map<ResourceLocation, Integer> dimensionRates,
        String redstone) {
    record Tank(String id, int capacity, @Nullable Filter filter) {}

    record Use(String tank, @Nullable Filter filter, int amount, String unit, int minimum) {}

    record Product(String tank, ResourceLocation fluid, int amount) {}

    record DepthRate(int min, int max, int percent) {}

    private record Filter(ResourceLocation id, boolean tag) {
        static @Nullable Filter parse(String name) {
            if (name.isEmpty()) return null;
            boolean tag = name.startsWith("#");
            return new Filter(ResourceLocation.parse(tag ? name.substring(1) : name), tag);
        }

        boolean matches(FluidStack fluid) {
            return tag
                    ? fluid.is(TagKey.create(Registries.FLUID, id))
                    : id.equals(BuiltInRegistries.FLUID.getKey(fluid.getFluid()));
        }

        List<FluidStack> stacks(int amount) {
            if (!tag) {
                Fluid fluid = BuiltInRegistries.FLUID.get(id);
                return fluid == Fluids.EMPTY ? List.of() : List.of(new FluidStack(fluid, amount));
            }
            return BuiltInRegistries.FLUID
                    .getTag(TagKey.create(Registries.FLUID, id))
                    .map(
                            set ->
                                    set.stream()
                                            .limit(32)
                                            .map(Holder::value)
                                            .map(fluid -> new FluidStack(fluid, amount))
                                            .toList())
                    .orElse(List.of());
        }

        @Override
        public String toString() {
            return (tag ? "#" : "") + id;
        }
    }

    static @Nullable CustomDrillJeiCosts read(Entry entry) {
        try {
            JsonObject data = entry.economics();
            if (data.has("overflow")) return null;
            List<Tank> tanks = new ArrayList<>();
            for (var member : array(data, "tanks")) {
                var tank = member.getAsJsonObject();
                tanks.add(
                        new Tank(
                                tank.get("id").getAsString(),
                                tank.get("capacity").getAsInt(),
                                Filter.parse(str(tank, "filter", ""))));
            }
            List<Use> fluid = new ArrayList<>();
            for (var member : array(data, "fluid")) {
                var use = member.getAsJsonObject();
                fluid.add(
                        new Use(
                                use.get("tank").getAsString(),
                                Filter.parse(str(use, "filter", "")),
                                use.get("amount").getAsInt(),
                                use.get("unit").getAsString(),
                                use.get("minimum").getAsInt()));
            }
            List<Product> products = new ArrayList<>();
            for (var member : array(data, "products")) {
                var product = member.getAsJsonObject();
                products.add(
                        new Product(
                                product.get("tank").getAsString(),
                                ResourceLocation.parse(product.get("id").getAsString()),
                                product.get("amount").getAsInt()));
            }
            Set<ResourceLocation> dimensions = new HashSet<>();
            for (var member : array(data, "dimensions"))
                dimensions.add(ResourceLocation.parse(member.getAsString()));
            List<DepthRate> rates = new ArrayList<>();
            for (var member : array(data, "rates")) {
                var rate = member.getAsJsonArray();
                rates.add(
                        new DepthRate(
                                rate.get(0).getAsInt(),
                                rate.get(1).getAsInt(),
                                rate.get(2).getAsInt()));
            }
            Map<ResourceLocation, Integer> dimensionRates = new TreeMap<>();
            if (data.has("dimension_rates"))
                data.getAsJsonObject("dimension_rates")
                        .entrySet()
                        .forEach(
                                entryRate ->
                                        dimensionRates.put(
                                                ResourceLocation.parse(entryRate.getKey()),
                                                entryRate.getValue().getAsInt()));
            return new CustomDrillJeiCosts(
                    List.copyOf(tanks),
                    List.copyOf(fluid),
                    List.copyOf(products),
                    Set.copyOf(dimensions),
                    number(data, "min_y", Integer.MIN_VALUE),
                    number(data, "max_y", Integer.MAX_VALUE),
                    List.copyOf(rates),
                    Map.copyOf(dimensionRates),
                    str(data, "redstone", "IGNORE"));
        } catch (RuntimeException invalid) {
            return null;
        }
    }

    boolean canShow(DrillMiningRecipe recipe) {
        if (recipe.fluid().isPresent() && !canSupply(recipe.fluid().orElseThrow())) return false;
        for (DrillMiningCondition condition : recipe.conditions()) {
            if (condition instanceof DrillMiningCondition.Dimension d
                    && !dimensions.isEmpty()
                    && !dimensions.contains(d.dimension())) return false;
            if (condition instanceof DrillMiningCondition.Height h
                    && (h.max() < minY || h.min() > maxY)) return false;
            if (condition instanceof DrillMiningCondition.Redstone r
                    && (redstone.equals("HIGH") && !r.powered()
                            || redstone.equals("LOW") && r.powered())) return false;
        }
        return true;
    }

    private boolean canSupply(DrillMiningFluid requirement) {
        List<FluidStack> visible = requirement.displayStacks();
        for (Tank tank : tanks) {
            List<Use> draws = uses.stream().filter(use -> use.tank.equals(tank.id)).toList();
            int reserved = draws.stream().mapToInt(use -> use.amount).sum();
            if (tank.capacity - reserved < requirement.amount()) continue;
            if (tank.filter == null && draws.isEmpty()) return true;
            if (visible.stream().anyMatch(stack -> supplies(tank, draws, stack))) return true;
            Filter smallestKnown = tank.filter;
            if (smallestKnown == null && !draws.isEmpty()) smallestKnown = draws.getFirst().filter;
            if (smallestKnown != null
                    && smallestKnown.stacks(requirement.amount()).stream()
                            .anyMatch(
                                    stack ->
                                            requirement.test(stack)
                                                    && supplies(tank, draws, stack))) return true;
        }
        return false;
    }

    private static boolean supplies(Tank tank, List<Use> draws, FluidStack stack) {
        return (tank.filter == null || tank.filter.matches(stack))
                && draws.stream().allMatch(use -> use.filter == null || use.filter.matches(stack));
    }

    void indexFluids(IRecipeLayoutBuilder builder) {
        for (Use use : uses) {
            if (use.filter == null) continue;
            List<FluidStack> stacks = use.filter.stacks(Math.max(1, use.amount));
            if (!stacks.isEmpty())
                builder.addInvisibleIngredients(RecipeIngredientRole.INPUT)
                        .addIngredients(NeoForgeTypes.FLUID_STACK, stacks);
        }
        for (Product product : products) {
            Fluid fluid = BuiltInRegistries.FLUID.get(product.fluid);
            if (fluid != Fluids.EMPTY && product.amount > 0) {
                builder.addInvisibleIngredients(RecipeIngredientRole.OUTPUT)
                        .addFluidStack(fluid, product.amount);
            }
        }
    }

    List<Component> details() {
        List<Component> lines = new ArrayList<>();
        for (Use use : uses) {
            Component filter =
                    use.filter == null
                            ? Component.translatableWithFallback(
                                    "recipe.ores_and_drills.custom.port_filter", "port fluid")
                            : Component.literal(use.filter.toString());
            Component unit =
                    use.unit.equals("TICK")
                            ? Component.translatableWithFallback(
                                    "recipe.ores_and_drills.custom.tick", "tick")
                            : Component.translatableWithFallback(
                                    "recipe.ores_and_drills.custom.cycle", "cycle");
            lines.add(
                    Component.translatableWithFallback(
                            "recipe.ores_and_drills.custom.input",
                            "Input %s: %s (%s mB/%s)",
                            use.tank,
                            filter,
                            use.amount,
                            unit));
            if (use.minimum > 0)
                lines.add(
                        Component.translatableWithFallback(
                                "recipe.ores_and_drills.custom.min_buffer",
                                "Minimum operating reserve: %s mB",
                                use.minimum));
        }
        for (Product product : products)
            lines.add(
                    Component.translatableWithFallback(
                            "recipe.ores_and_drills.custom.byproduct",
                            "Output %s: %s (%s mB/cycle)",
                            product.tank,
                            product.fluid.toString(),
                            product.amount));
        if (!dimensions.isEmpty())
            lines.add(
                    Component.translatableWithFallback(
                            "recipe.ores_and_drills.custom.dimensions",
                            "Dimensions: %s",
                            String.join(
                                    ", ",
                                    dimensions.stream()
                                            .map(ResourceLocation::toString)
                                            .sorted()
                                            .toList())));
        if (minY > Integer.MIN_VALUE || maxY < Integer.MAX_VALUE)
            lines.add(
                    Component.translatableWithFallback(
                            "recipe.ores_and_drills.custom.ore_height",
                            "Ore Y: %s to %s",
                            minY == Integer.MIN_VALUE ? "*" : minY,
                            maxY == Integer.MAX_VALUE ? "*" : maxY));
        if (!redstone.equals("IGNORE"))
            lines.add(
                    Component.translatableWithFallback(
                            "recipe.ores_and_drills.custom.redstone", "Redstone: %s", redstone));
        for (DepthRate rate : rates)
            lines.add(
                    Component.translatableWithFallback(
                            "recipe.ores_and_drills.custom.depth_rate",
                            "Depth %s to %s: %s%% speed",
                            rate.min,
                            rate.max,
                            rate.percent));
        dimensionRates.entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .forEach(
                        entry ->
                                lines.add(
                                        Component.translatableWithFallback(
                                                "recipe.ores_and_drills.custom.dimension_rate",
                                                "%s: %s%% speed",
                                                entry.getKey().toString(),
                                                entry.getValue())));
        return List.copyOf(lines);
    }

    private static JsonArray array(JsonObject data, String key) {
        return data.has(key) ? data.getAsJsonArray(key) : new JsonArray();
    }

    private static int number(JsonObject data, String key, int fallback) {
        return data.has(key) ? data.get(key).getAsInt() : fallback;
    }

    private static String str(JsonObject data, String key, String fallback) {
        return data.has(key) ? data.get(key).getAsString() : fallback;
    }
}
