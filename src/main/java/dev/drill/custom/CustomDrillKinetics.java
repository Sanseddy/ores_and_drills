package dev.drill.custom;

import dev.compat.create.CreateKineticCompat;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.ModList;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;

/** Soft bridge to Create 6.0. No Create class is loaded unless the optional mod is present. */
public final class CustomDrillKinetics {
    private static final boolean AVAILABLE = ModList.get().isLoaded("create");

    private CustomDrillKinetics() {}

    public record Reading(boolean present, double rpm, boolean overloaded) {}

    public static boolean available() {
        return AVAILABLE;
    }

    public static void register(IEventBus modEventBus) {
        if (AVAILABLE) CreateKineticCompat.register(modEventBus);
    }

    public static void registerCapabilities(RegisterCapabilitiesEvent event) {
        if (AVAILABLE) CreateKineticCompat.registerCapabilities(event);
    }

    @Nullable
    public static BlockState portState(
            Direction front, int x, int y, int z, Direction outward, boolean modeled) {
        return AVAILABLE ? CreateKineticCompat.portState(front, x, y, z, outward, modeled) : null;
    }

    @Nullable
    public static net.minecraft.world.level.block.Block portBlock() {
        return AVAILABLE && CreateKineticCompat.PORT.isBound()
                ? CreateKineticCompat.PORT.get()
                : null;
    }

    public static boolean isPort(BlockState state) {
        return AVAILABLE && CreateKineticCompat.isPort(state);
    }

    @Nullable
    public static Reading read(ServerLevel level, BlockPos portPos) {
        return AVAILABLE ? CreateKineticCompat.read(level, portPos) : null;
    }

    public static void updateStress(ServerLevel level, BlockPos portPos, float stress) {
        if (AVAILABLE) CreateKineticCompat.updateStress(level, portPos, stress);
    }

    public static float readStress(ServerLevel level, BlockPos portPos) {
        return AVAILABLE ? CreateKineticCompat.readStress(level, portPos) : 0.0F;
    }
}
