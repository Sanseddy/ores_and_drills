package dev.world.level.storage;

import com.mojang.serialization.Dynamic;
import dev.OresAndDrillsMod;
import dev.world.level.levelgen.OreUnifier;
import java.util.List;
import net.minecraft.gametest.framework.GameTest;
import net.minecraft.gametest.framework.GameTestHelper;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.NbtOps;
import net.minecraft.world.level.storage.PrimaryLevelData;
import net.neoforged.neoforge.gametest.GameTestHolder;
import net.neoforged.neoforge.gametest.PrefixGameTestTemplate;

@GameTestHolder(OresAndDrillsMod.MOD_ID)
@PrefixGameTestTemplate(false)
public final class WorldModPrioritiesGameTests {
    @GameTest(template = "empty")
    public static void storedWorldPriorityOrderRoundTripsEmptyAndOrdered(GameTestHelper helper) {
        var server = helper.getLevel().getServer();
        var original = server.getWorldData();
        var dimensionType =
                original.isDebugWorld()
                        ? PrimaryLevelData.SpecialWorldProperty.DEBUG
                        : original.isFlatWorld()
                                ? PrimaryLevelData.SpecialWorldProperty.FLAT
                                : PrimaryLevelData.SpecialWorldProperty.NONE;
        var registries = server.registryAccess();
        var originalTag = original.createTag(registries, null);
        var originalOrder = ((OreWorldSettingsHolder) original).oresAndDrills$modPriorities();

        for (List<String> order : List.of(List.of("thermal", "create"), List.<String>of())) {
            var copy =
                    PrimaryLevelData.parse(
                            new Dynamic<>(NbtOps.INSTANCE, originalTag),
                            original.getLevelSettings(),
                            dimensionType,
                            original.worldGenOptions(),
                            original.worldGenSettingsLifecycle());
            ((OreWorldSettingsHolder) copy).oresAndDrills$setModPriorities(order);
            CompoundTag tag = copy.createTag(registries, null);
            var restored =
                    PrimaryLevelData.parse(
                            new Dynamic<>(NbtOps.INSTANCE, tag),
                            original.getLevelSettings(),
                            dimensionType,
                            original.worldGenOptions(),
                            original.worldGenSettingsLifecycle());
            helper.assertTrue(
                    ((OreWorldSettingsHolder) restored).oresAndDrills$modPriorities().equals(order),
                    "World lost its explicit priorities: " + order);
        }

        var legacyTag = originalTag.copy();
        legacyTag.getCompound("OresAndDrillsOreSettings").remove("ModPriorities");
        var legacy =
                PrimaryLevelData.parse(
                        new Dynamic<>(NbtOps.INSTANCE, legacyTag),
                        original.getLevelSettings(),
                        dimensionType,
                        original.worldGenOptions(),
                        original.worldGenSettingsLifecycle());
        helper.assertTrue(
                ((OreWorldSettingsHolder) legacy)
                        .oresAndDrills$modPriorities()
                        .equals(OreUnifier.legacyPriorities()),
                "Missing legacy migration");
        helper.assertTrue(
                ((OreWorldSettingsHolder) original)
                        .oresAndDrills$modPriorities()
                        .equals(originalOrder),
                "Opening detached world data changed the running world's saved order");
        helper.succeed();
    }
}
