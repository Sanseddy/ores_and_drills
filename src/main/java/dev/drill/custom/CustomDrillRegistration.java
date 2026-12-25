package dev.drill.custom;

import dev.registry.ModBlocks;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;

public final class CustomDrillRegistration {
    private CustomDrillRegistration() {}

    public static void registerCapabilities(RegisterCapabilitiesEvent event) {
        var core = ModBlocks.CUSTOM_DRILL.get();
        var part = ModBlocks.CUSTOM_DRILL_PART.get();
        CustomDrillKinetics.registerCapabilities(event);
        CustomDrillExternal.registerCapabilities(event);
        event.registerBlock(
                Capabilities.EnergyStorage.BLOCK,
                (level, pos, state, be, side) -> {
                    CustomDrillEntity e = CustomDrillBlocks.getEntity(level, pos, state);
                    return e == null ? null : e.energyAt(state, side);
                },
                core,
                part);
        event.registerBlock(
                Capabilities.FluidHandler.BLOCK,
                (level, pos, state, be, side) -> {
                    CustomDrillEntity e = CustomDrillBlocks.getEntity(level, pos, state);
                    return e == null ? null : e.fluidAt(state, side);
                },
                core,
                part);
        event.registerBlock(
                Capabilities.ItemHandler.BLOCK,
                (level, pos, state, be, side) -> {
                    CustomDrillEntity e = CustomDrillBlocks.getEntity(level, pos, state);
                    return e == null ? null : e.itemsAt(state, side);
                },
                core,
                part);
    }
}
