package dev.config;

import dev.world.level.levelgen.OreDepositTier;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.resources.ResourceLocation;

/**
 * Per-ore enabled sizes for new deposits in the current world, shared by settings, placement and
 * prediction. Ancient debris starts with only TINY and SMALL enabled; every other ore starts with
 * all sizes enabled. Explicit overrides, including MEDIUM or LARGE for ancient debris, are kept
 * verbatim. An explicit {@code oreId|0} entry disables every size for that ore.
 */
public final class OreVeinSizes {
    public static final int ALL = 0b1111;
    public static final int TINY_SMALL = 0b0011;

    private static final ResourceLocation ANCIENT_DEBRIS =
            ResourceLocation.withDefaultNamespace("ancient_debris");
    private static volatile Map<ResourceLocation, Integer> overrides = Map.of();

    private OreVeinSizes() {}

    /** Sizes enabled for {@code ore} when the world has no explicit override for it. */
    public static int defaultMask(ResourceLocation ore) {
        return ANCIENT_DEBRIS.equals(ore) ? TINY_SMALL : ALL;
    }

    /** Configured mask for {@code ore}, with unsupported bits removed. */
    public static int configuredMask(ResourceLocation ore) {
        if (ore == null) {
            return 0;
        }
        return overrides.getOrDefault(ore, defaultMask(ore)) & ALL;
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
                parsed.put(ore, mask & ALL);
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
