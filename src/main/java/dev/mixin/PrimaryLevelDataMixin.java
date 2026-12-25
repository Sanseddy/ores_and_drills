package dev.mixin;

import com.mojang.serialization.Dynamic;
import com.mojang.serialization.Lifecycle;
import dev.config.ModPriorityOrder;
import dev.config.OreDimensionOverrides;
import dev.config.OreGenerationMode;
import dev.config.OreOverrides;
import dev.config.OreVeinSizes;
import dev.config.OreWorldDisabledOres;
import dev.world.level.levelgen.OreUnifier;
import dev.world.level.storage.OreWorldSettingsHolder;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.RegistryAccess;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.world.level.LevelSettings;
import net.minecraft.world.level.levelgen.WorldOptions;
import net.minecraft.world.level.storage.PrimaryLevelData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Stores editable Ore Settings in the root tag of level.dat, alongside vanilla world-generation
 * settings.
 */
@Mixin(PrimaryLevelData.class)
public abstract class PrimaryLevelDataMixin implements OreWorldSettingsHolder {
    private static final String ORES_AND_DRILLS_SETTINGS = "OresAndDrillsOreSettings";
    private static final String ORE_OVERRIDES = "OreOverrides";
    private static final String ORE_DIMENSION_OVERRIDES = "OreDimensionOverrides";
    private static final String VANILLA_LIKE_GENERATION = "VanillaLikeGeneration";
    private static final String MOD_PRIORITIES = "ModPriorities";
    private static final String DISABLED_ORES = "DisabledOres";
    @Unique private static final String VEIN_SIZE_OVERRIDES = "VeinSizeOverrides";

    @Unique private List<String> oresAndDrills$modPriorities = List.of();
    @Unique private List<String> oresAndDrills$oreOverrides = List.of();
    @Unique private List<String> oresAndDrills$oreDimensionOverrides = List.of();
    @Unique private boolean oresAndDrills$vanillaLikeGeneration;
    @Unique private List<String> oresAndDrills$veinSizeOverrides = List.of();
    @Unique private List<String> oresAndDrills$disabledOres = List.of();

    @Inject(
            method =
                    "<init>(Lnet/minecraft/world/level/LevelSettings;Lnet/minecraft/world/level/levelgen/WorldOptions;Lnet/minecraft/world/level/storage/PrimaryLevelData$SpecialWorldProperty;Lcom/mojang/serialization/Lifecycle;)V",
            at = @At("RETURN"))
    private void oresAndDrills$captureNewWorldSettings(
            LevelSettings settings,
            WorldOptions options,
            PrimaryLevelData.SpecialWorldProperty property,
            Lifecycle lifecycle,
            CallbackInfo callbackInfo) {
        oresAndDrills$setModPriorities(OreUnifier.templatePriorities());
        oresAndDrills$setOreOverrides(OreOverrides.worldOverrides());
        oresAndDrills$setOreDimensionOverrides(OreDimensionOverrides.encoded());
        oresAndDrills$setVanillaLikeGeneration(OreGenerationMode.vanillaLikeGeneration());
        oresAndDrills$setDisabledOres(OreWorldDisabledOres.entries());
        oresAndDrills$setVeinSizeOverrides(OreVeinSizes.encoded());
    }

    @Inject(method = "parse", at = @At("RETURN"))
    private static <T> void oresAndDrills$readSettings(
            Dynamic<T> tag,
            LevelSettings settings,
            PrimaryLevelData.SpecialWorldProperty property,
            WorldOptions options,
            Lifecycle lifecycle,
            CallbackInfoReturnable<PrimaryLevelData> callbackInfo) {
        List<String> entries =
                tag.get(ORES_AND_DRILLS_SETTINGS)
                        .get(ORE_OVERRIDES)
                        .asStream()
                        .flatMap(value -> value.asString().result().stream())
                        .toList();
        OreWorldSettingsHolder holder = (OreWorldSettingsHolder) callbackInfo.getReturnValue();
        // A present, empty list is deliberate. Only a missing key uses the legacy order.
        var priorities =
                tag.get(ORES_AND_DRILLS_SETTINGS).get(MOD_PRIORITIES).asStreamOpt().result();
        holder.oresAndDrills$setModPriorities(
                priorities.isPresent()
                        ? priorities
                                .get()
                                .flatMap(value -> value.asString().result().stream())
                                .toList()
                        : OreUnifier.legacyPriorities());
        holder.oresAndDrills$setOreOverrides(entries);
        OreOverrides.setWorldOverrides(entries);
        List<String> dimensionEntries =
                tag.get(ORES_AND_DRILLS_SETTINGS)
                        .get(ORE_DIMENSION_OVERRIDES)
                        .asStream()
                        .flatMap(value -> value.asString().result().stream())
                        .toList();
        holder.oresAndDrills$setOreDimensionOverrides(dimensionEntries);
        OreDimensionOverrides.setDisabled(dimensionEntries);
        // Worlds saved before this setting existed use the regular mode.
        boolean vanillaLike =
                tag.get(ORES_AND_DRILLS_SETTINGS).get(VANILLA_LIKE_GENERATION).asBoolean(false);
        holder.oresAndDrills$setVanillaLikeGeneration(vanillaLike);
        OreGenerationMode.setVanillaLikeGeneration(vanillaLike);
        List<String> sizeOverrides =
                tag.get(ORES_AND_DRILLS_SETTINGS)
                        .get(VEIN_SIZE_OVERRIDES)
                        .asStream()
                        .flatMap(value -> value.asString().result().stream())
                        .toList();
        holder.oresAndDrills$setVeinSizeOverrides(sizeOverrides);
        OreVeinSizes.setOverrides(holder.oresAndDrills$veinSizeOverrides());
        dev.world.level.levelgen.OreGenerationWeights.invalidateVeinSizeCache();
        List<String> disabledOres =
                tag.get(ORES_AND_DRILLS_SETTINGS)
                        .get(DISABLED_ORES)
                        .asStream()
                        .flatMap(value -> value.asString().result().stream())
                        .toList();
        holder.oresAndDrills$setDisabledOres(disabledOres);
        OreWorldDisabledOres.set(disabledOres);
    }

    @Inject(method = "setTagData", at = @At("TAIL"))
    private void oresAndDrills$writeSettings(
            RegistryAccess registries,
            CompoundTag nbt,
            CompoundTag playerNbt,
            CallbackInfo callbackInfo) {
        CompoundTag settings = new CompoundTag();
        ListTag entries = new ListTag();
        for (String entry : oresAndDrills$oreOverrides) {
            entries.add(StringTag.valueOf(entry));
        }
        settings.put(ORE_OVERRIDES, entries);
        ListTag dimensionEntries = new ListTag();
        for (String entry : oresAndDrills$oreDimensionOverrides) {
            dimensionEntries.add(StringTag.valueOf(entry));
        }
        settings.put(ORE_DIMENSION_OVERRIDES, dimensionEntries);
        settings.putBoolean(VANILLA_LIKE_GENERATION, oresAndDrills$vanillaLikeGeneration);
        ListTag disabledOres = new ListTag();
        for (String entry : oresAndDrills$disabledOres) {
            disabledOres.add(StringTag.valueOf(entry));
        }
        settings.put(DISABLED_ORES, disabledOres);
        ListTag priorities = new ListTag();
        for (String mod : oresAndDrills$modPriorities) priorities.add(StringTag.valueOf(mod));
        settings.put(MOD_PRIORITIES, priorities);
        ListTag sizeOverrides = new ListTag();
        for (String entry : oresAndDrills$veinSizeOverrides) {
            sizeOverrides.add(StringTag.valueOf(entry));
        }
        settings.put(VEIN_SIZE_OVERRIDES, sizeOverrides);
        nbt.put(ORES_AND_DRILLS_SETTINGS, settings);
    }

    @Override
    public List<String> oresAndDrills$modPriorities() {
        return oresAndDrills$modPriorities;
    }

    @Override
    public void oresAndDrills$setModPriorities(List<String> order) {
        oresAndDrills$modPriorities = ModPriorityOrder.snapshot(order, List.of());
    }

    @Override
    public List<String> oresAndDrills$oreOverrides() {
        return oresAndDrills$oreOverrides;
    }

    @Override
    public void oresAndDrills$setOreOverrides(List<String> entries) {
        oresAndDrills$oreOverrides =
                List.copyOf(entries == null ? List.of() : new ArrayList<>(entries));
    }

    @Override
    public List<String> oresAndDrills$oreDimensionOverrides() {
        return oresAndDrills$oreDimensionOverrides;
    }

    @Override
    public void oresAndDrills$setOreDimensionOverrides(List<String> entries) {
        oresAndDrills$oreDimensionOverrides =
                List.copyOf(entries == null ? List.of() : new ArrayList<>(entries));
    }

    @Override
    public List<String> oresAndDrills$disabledOres() {
        return oresAndDrills$disabledOres;
    }

    @Override
    public void oresAndDrills$setDisabledOres(List<String> entries) {
        oresAndDrills$disabledOres =
                List.copyOf(entries == null ? List.of() : new ArrayList<>(entries));
    }

    @Override
    public List<String> oresAndDrills$veinSizeOverrides() {
        return oresAndDrills$veinSizeOverrides;
    }

    @Override
    public void oresAndDrills$setVeinSizeOverrides(List<String> entries) {
        oresAndDrills$veinSizeOverrides =
                List.copyOf(entries == null ? List.of() : new ArrayList<>(entries));
    }

    @Override
    public boolean oresAndDrills$vanillaLikeGeneration() {
        return oresAndDrills$vanillaLikeGeneration;
    }

    @Override
    public void oresAndDrills$setVanillaLikeGeneration(boolean enabled) {
        oresAndDrills$vanillaLikeGeneration = enabled;
    }
}
