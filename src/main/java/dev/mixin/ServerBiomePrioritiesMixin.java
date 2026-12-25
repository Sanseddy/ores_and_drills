package dev.mixin;

import dev.world.level.levelgen.OreUnifier;
import net.minecraft.server.MinecraftServer;
import net.neoforged.neoforge.server.ServerLifecycleHooks;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** NeoForge posts ServerAboutToStartEvent only after it bakes the biome modifiers. */
@Mixin(value = ServerLifecycleHooks.class, remap = false)
public abstract class ServerBiomePrioritiesMixin {
    @Inject(method = "runModifiers", at = @At("HEAD"), remap = false)
    private static void oresAndDrills$applyWorldPriorities(
            MinecraftServer server, CallbackInfo info) {
        OreUnifier.activateWorldPriorities(server);
    }
}
