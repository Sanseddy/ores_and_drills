package dev.config;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import dev.world.level.levelgen.OreDepositTier;
import java.util.List;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;

class OreVeinSizesTest {
    private static final ResourceLocation IRON = ResourceLocation.withDefaultNamespace("iron_ore");
    private static final ResourceLocation COPPER =
            ResourceLocation.withDefaultNamespace("copper_ore");
    private static final ResourceLocation DEBRIS =
            ResourceLocation.withDefaultNamespace("ancient_debris");
    private static final ResourceLocation GOLD = ResourceLocation.withDefaultNamespace("gold_ore");

    @AfterEach
    void restoreDefaults() {
        OreVeinSizes.setOverrides(List.of());
    }

    @Test
    void defaultsEnableAllSizesExceptAncientDebrisMediumAndLarge() {
        for (ResourceLocation ore : List.of(IRON, COPPER, GOLD)) {
            assertEquals(OreVeinSizes.ALL, OreVeinSizes.defaultMask(ore));
            assertEquals(OreVeinSizes.ALL, OreVeinSizes.configuredMask(ore));
            for (OreDepositTier tier : OreDepositTier.values()) {
                assertTrue(OreVeinSizes.allows(ore, tier.index()));
            }
        }
        assertEquals(OreVeinSizes.TINY_SMALL, OreVeinSizes.defaultMask(DEBRIS));
        assertEquals(OreVeinSizes.TINY_SMALL, OreVeinSizes.configuredMask(DEBRIS));
        assertTrue(OreVeinSizes.allows(DEBRIS, OreDepositTier.TINY.index()));
        assertTrue(OreVeinSizes.allows(DEBRIS, OreDepositTier.SMALL.index()));
        assertFalse(OreVeinSizes.allows(DEBRIS, OreDepositTier.MEDIUM.index()));
        assertFalse(OreVeinSizes.allows(DEBRIS, OreDepositTier.LARGE.index()));
        assertFalse(OreVeinSizes.allows(null, OreDepositTier.TINY.index()));
    }

    @Test
    void explicitAncientDebrisSizesAreNotClamped() {
        OreVeinSizes.setOverrides(
                List.of(
                        "minecraft:iron_ore|0",
                        "minecraft:copper_ore|2",
                        "minecraft:ancient_debris|15",
                        "minecraft:gold_ore|31",
                        "not-an-entry",
                        "minecraft:diamond_ore|not-a-mask"));

        assertEquals(0, OreVeinSizes.configuredMask(IRON));
        for (OreDepositTier tier : OreDepositTier.values()) {
            assertFalse(OreVeinSizes.allows(IRON, tier.index()));
        }
        assertEquals(0b0010, OreVeinSizes.configuredMask(COPPER));
        assertFalse(OreVeinSizes.allows(COPPER, OreDepositTier.TINY.index()));
        assertTrue(OreVeinSizes.allows(COPPER, OreDepositTier.SMALL.index()));
        assertFalse(OreVeinSizes.allows(COPPER, OreDepositTier.MEDIUM.index()));
        assertEquals(OreVeinSizes.ALL, OreVeinSizes.configuredMask(DEBRIS));
        for (OreDepositTier tier : OreDepositTier.values()) {
            assertTrue(OreVeinSizes.allows(DEBRIS, tier.index()));
        }
        assertEquals(OreVeinSizes.ALL, OreVeinSizes.configuredMask(GOLD));
        assertEquals(
                List.of(
                        "minecraft:ancient_debris|15",
                        "minecraft:copper_ore|2",
                        "minecraft:gold_ore|15",
                        "minecraft:iron_ore|0"),
                OreVeinSizes.encoded());

        OreVeinSizes.setOverrides(List.of("minecraft:ancient_debris|12"));
        assertEquals(0b1100, OreVeinSizes.configuredMask(DEBRIS));
        assertFalse(OreVeinSizes.allows(DEBRIS, OreDepositTier.TINY.index()));
        assertFalse(OreVeinSizes.allows(DEBRIS, OreDepositTier.SMALL.index()));
        assertTrue(OreVeinSizes.allows(DEBRIS, OreDepositTier.MEDIUM.index()));
        assertTrue(OreVeinSizes.allows(DEBRIS, OreDepositTier.LARGE.index()));
    }

    @Test
    void encodedOverridesRoundTripAndApplierResetsForNewWorld() {
        List<String> encoded =
                List.of(
                        "minecraft:copper_ore|8",
                        "minecraft:ancient_debris|12",
                        "minecraft:iron_ore|0");
        OreVeinSizes.setOverrides(encoded);
        List<String> first = OreVeinSizes.encoded();
        OreVeinSizes.setOverrides(first);
        assertEquals(first, OreVeinSizes.encoded());
        assertTrue(OreVeinSizes.allows(COPPER, OreDepositTier.LARGE.index()));
        assertTrue(OreVeinSizes.allows(DEBRIS, OreDepositTier.MEDIUM.index()));
        assertTrue(OreVeinSizes.allows(DEBRIS, OreDepositTier.LARGE.index()));

        OreWorldSettingsApplier.applyOreWorldSettings(
                Set.of(), List.of(), List.of(), false, encoded);
        assertEquals(first, OreVeinSizes.encoded());
        assertTrue(OreVeinSizes.allows(DEBRIS, OreDepositTier.MEDIUM.index()));

        OreWorldSettingsApplier.resetForNewWorld();
        assertEquals(List.of(), OreVeinSizes.encoded());
        assertTrue(OreVeinSizes.allows(IRON, OreDepositTier.TINY.index()));
        assertTrue(OreVeinSizes.allows(DEBRIS, OreDepositTier.TINY.index()));
        assertTrue(OreVeinSizes.allows(DEBRIS, OreDepositTier.SMALL.index()));
        assertFalse(OreVeinSizes.allows(DEBRIS, OreDepositTier.MEDIUM.index()));
        assertFalse(OreVeinSizes.allows(DEBRIS, OreDepositTier.LARGE.index()));
    }
}
