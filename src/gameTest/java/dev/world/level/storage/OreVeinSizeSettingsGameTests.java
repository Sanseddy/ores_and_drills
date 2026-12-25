package dev.world.level.storage;

import com.mojang.serialization.Dynamic;
import dev.OresAndDrillsMod;
import dev.config.OreVeinSizes;
import dev.world.level.levelgen.OreDepositTier;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.storage.PrimaryLevelData;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(OresAndDrillsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class OreVeinSizeSettingsGameTests {
    private static final ResourceLocation IRON = ResourceLocation.withDefaultNamespace("iron_ore");
    private static final ResourceLocation COPPER =
            ResourceLocation.withDefaultNamespace("copper_ore");
    private static final ResourceLocation DEBRIS =
            ResourceLocation.withDefaultNamespace("ancient_debris");

    @GameTest(template = "empty", timeoutTicks = 200)
    public static void perOreVeinSizesRoundTripAndMissingListUsesDefaults(GameTestHelper helper) {
        List<String> previous = OreVeinSizes.encoded();
        try {
            var server = helper.getLevel().getServer();
            var original = server.getWorldData();
            var dimensionType =
                    original.isDebugWorld()
                            ? PrimaryLevelData.SpecialWorldProperty.DEBUG
                            : original.isFlatWorld()
                                    ? PrimaryLevelData.SpecialWorldProperty.FLAT
                                    : PrimaryLevelData.SpecialWorldProperty.NONE;
            var registries = server.registryAccess();
            var originalSizes =
                    ((OreWorldSettingsHolder) original).oresAndDrills$veinSizeOverrides();
            var originalTag = original.createTag(registries, null);
            List<String> input =
                    List.of(
                            "minecraft:iron_ore|0",
                            "minecraft:copper_ore|2",
                            "minecraft:ancient_debris|15");

            var copy =
                    PrimaryLevelData.parse(
                            new Dynamic<>(NbtOps.INSTANCE, originalTag),
                            original.getLevelSettings(),
                            dimensionType,
                            original.worldGenOptions(),
                            original.worldGenSettingsLifecycle());
            ((OreWorldSettingsHolder) copy).oresAndDrills$setVeinSizeOverrides(input);
            CompoundTag tag = copy.createTag(registries, null);
            CompoundTag settings = tag.getCompound("OresAndDrillsOreSettings");
            ListTag stored = settings.getList("VeinSizeOverrides", Tag.TAG_STRING);
            helper.assertTrue(
                    stored.size() == input.size(),
                    "level.dat lost the per-ore vein size list: " + stored);

            var restored =
                    PrimaryLevelData.parse(
                            new Dynamic<>(NbtOps.INSTANCE, tag),
                            original.getLevelSettings(),
                            dimensionType,
                            original.worldGenOptions(),
                            original.worldGenSettingsLifecycle());
            helper.assertTrue(
                    ((OreWorldSettingsHolder) restored)
                            .oresAndDrills$veinSizeOverrides()
                            .equals(input),
                    "World lost its explicit per-ore vein sizes");
            helper.assertTrue(
                    OreVeinSizes.encoded()
                            .equals(
                                    List.of(
                                            "minecraft:ancient_debris|15",
                                            "minecraft:copper_ore|2",
                                            "minecraft:iron_ore|0")),
                    "Restored masks were not preserved as expected: " + OreVeinSizes.encoded());
            helper.assertTrue(
                    !OreVeinSizes.allows(IRON, OreDepositTier.TINY.index())
                            && !OreVeinSizes.allows(IRON, OreDepositTier.LARGE.index()),
                    "An explicit empty selection still allows iron deposits");
            helper.assertTrue(
                    OreVeinSizes.allows(COPPER, OreDepositTier.SMALL.index())
                            && !OreVeinSizes.allows(COPPER, OreDepositTier.TINY.index()),
                    "Copper mask did not keep only SMALL");
            helper.assertTrue(
                    OreVeinSizes.allows(DEBRIS, OreDepositTier.MEDIUM.index())
                            && OreVeinSizes.allows(DEBRIS, OreDepositTier.LARGE.index()),
                    "Ancient debris lost its explicit Medium/Large sizes from NBT");

            ((OreWorldSettingsHolder) restored)
                    .oresAndDrills$setVeinSizeOverrides(List.of("minecraft:ancient_debris|12"));
            OreVeinSizes.setOverrides(
                    ((OreWorldSettingsHolder) restored).oresAndDrills$veinSizeOverrides());
            helper.assertTrue(
                    OreVeinSizes.encoded().equals(List.of("minecraft:ancient_debris|12"))
                            && !OreVeinSizes.allows(DEBRIS, OreDepositTier.TINY.index())
                            && !OreVeinSizes.allows(DEBRIS, OreDepositTier.SMALL.index())
                            && OreVeinSizes.allows(DEBRIS, OreDepositTier.MEDIUM.index())
                            && OreVeinSizes.allows(DEBRIS, OreDepositTier.LARGE.index()),
                    "An explicit Medium/Large-only ancient debris choice was overridden on load");

            OreVeinSizes.setOverrides(List.of("minecraft:iron_ore|0"));
            CompoundTag legacyTag = originalTag.copy();
            CompoundTag legacySettings = legacyTag.getCompound("OresAndDrillsOreSettings");
            legacySettings.remove("VeinSizeOverrides");
            legacyTag.put("OresAndDrillsOreSettings", legacySettings);
            var legacy =
                    PrimaryLevelData.parse(
                            new Dynamic<>(NbtOps.INSTANCE, legacyTag),
                            original.getLevelSettings(),
                            dimensionType,
                            original.worldGenOptions(),
                            original.worldGenSettingsLifecycle());
            helper.assertTrue(
                    ((OreWorldSettingsHolder) legacy).oresAndDrills$veinSizeOverrides().isEmpty(),
                    "Missing legacy vein size list did not load as empty overrides");
            helper.assertTrue(
                    OreVeinSizes.encoded().isEmpty()
                            && OreVeinSizes.allows(IRON, OreDepositTier.TINY.index())
                            && OreVeinSizes.allows(IRON, OreDepositTier.LARGE.index()),
                    "A world without the list did not restore all default sizes");
            helper.assertTrue(
                    OreVeinSizes.allows(DEBRIS, OreDepositTier.TINY.index())
                            && OreVeinSizes.allows(DEBRIS, OreDepositTier.SMALL.index())
                            && !OreVeinSizes.allows(DEBRIS, OreDepositTier.MEDIUM.index())
                            && !OreVeinSizes.allows(DEBRIS, OreDepositTier.LARGE.index()),
                    "A world without the list did not restore ancient debris defaults");
            helper.assertTrue(
                    ((OreWorldSettingsHolder) original)
                            .oresAndDrills$veinSizeOverrides()
                            .equals(originalSizes),
                    "Detached world data changed the running world");
        } finally {
            OreVeinSizes.setOverrides(previous);
        }
        helper.succeed();
    }
}
