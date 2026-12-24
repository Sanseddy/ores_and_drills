package dev.config;

import dev.world.level.levelgen.OreDepositTier;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;

/**
 * Per-ore allowed sizes for new deposits in the current world, shared by settings, placement and
 * prediction. An absent ore override means all sizes the ore supports are enabled; an explicit
 * {@code oreId|0} entry disables every size for that ore.
 */
public final class OreVeinSizes {
    public static final int ALL = 0b1111;
    public static final int TINY_SMALL = 0b0011;

    private static final ResourceLocation ANCIENT_DEBRIS =
            ResourceLocation.withDefaultNamespace("ancient_debris");
    private static volatile Map<ResourceLocation, Integer> overrides = Map.of();

    private OreVeinSizes() {}

    /** Sizes this ore is physically allowed to generate, ignoring the world's toggles. */
    public static int allowedMask(ResourceLocation ore) {
        return ANCIENT_DEBRIS.equals(ore) ? TINY_SMALL : ALL;
    }

    /** Configured mask for {@code ore}, already clamped to the sizes the ore supports. */
    public static int configuredMask(ResourceLocation ore) {
        if (ore == null) {
            return 0;
        }
        int allowed = allowedMask(ore);
        int configured = overrides.getOrDefault(ore, allowed);
        return configured & allowed & ALL;
    }

    public static boolean allows(ResourceLocation ore, int tier) {
        return ore != null
                && tier >= 0
                && tier <= OreDepositTier.LARGE.index()
                && (configuredMask(ore) & (1 << tier)) != 0;
    }

    /** Replaces all per-ore overrides from encoded {@code oreId|mask} entries. */
    public static void setOverrides(List<String> encoded) {
        Map<ResourceLocation, Integer> parsed = new LinkedHashMap<>();
        if (encoded != null) {
            for (String value : encoded) {
                if (value == null) {
                    continue;
                }
                int split = value.indexOf('|');
                if (split <= 0 || split != value.lastIndexOf('|')) {
                    continue;
                }
                ResourceLocation ore = ResourceLocation.tryParse(value.substring(0, split));
                if (ore == null) {
                    continue;
                }
                int mask;
                try {
                    mask = Integer.parseInt(value.substring(split + 1));
                } catch (NumberFormatException ignored) {
                    continue;
                }
                parsed.put(ore, mask & allowedMask(ore) & ALL);
            }
        }
        overrides = Map.copyOf(parsed);
    }

    /** Encoded explicit per-ore overrides, sorted for stable level.dat output. */
    public static List<String> encoded() {
        return overrides.entrySet().stream()
                .sorted(Comparator.comparing(entry -> entry.getKey().toString()))
                .map(entry -> entry.getKey() + "|" + entry.getValue())
                .toList();
    }
}
