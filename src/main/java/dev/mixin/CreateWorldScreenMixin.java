package dev.mixin;

import dev.config.OreWorldSettingsApplier;
import dev.world.level.levelgen.OreUnifier;
import dev.world.level.storage.OreWorldSettingsHolder;
import dev.world.level.storage.WorldPriorityDraft;
import java.util.List;
import java.util.Optional;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.world.level.storage.WorldData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyArg;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Every world creation starts from default ore settings. The constructor runs once per creation
 * (unlike {@code init}, which repeats after returning from the Ore Settings screen), so edits made
 * during this creation survive while the previous world's settings do not.
 */
@Mixin(CreateWorldScreen.class)
public abstract class CreateWorldScreenMixin implements WorldPriorityDraft {
    @Unique private Optional<List<String>> oresAndDrills$localPriorities = Optional.empty();

    @Override
    public Optional<List<String>> oresAndDrills$localPriorities() {
        return oresAndDrills$localPriorities;
    }

    @Override
    public void oresAndDrills$setLocalPriorities(List<String> order) {
        oresAndDrills$localPriorities = Optional.of(List.copyOf(order));
    }

    @ModifyArg(
            method = "createNewWorld",
            at =
                    @At(
                            value = "INVOKE",
                            target =
                                    "Lnet/minecraft/client/gui/screens/worldselection/WorldOpenFlows;createLevelFromExistingSettings(Lnet/minecraft/world/level/storage/LevelStorageSource$LevelStorageAccess;Lnet/minecraft/server/ReloadableServerResources;Lnet/minecraft/core/LayeredRegistryAccess;Lnet/minecraft/world/level/storage/WorldData;)V"),
            index = 3)
    private WorldData oresAndDrills$applyNewWorldPriorityOrder(WorldData data) {
        if (data instanceof OreWorldSettingsHolder holder) {
            holder.oresAndDrills$setModPriorities(
                    oresAndDrills$localPriorities.orElseGet(OreUnifier::templatePriorities));
        }
        return data;
    }

    @Inject(method = "<init>", at = @At("RETURN"))
    private void oresAndDrills$resetOreSettings(CallbackInfo callbackInfo) {
        OreWorldSettingsApplier.resetForNewWorld();
    }
}
