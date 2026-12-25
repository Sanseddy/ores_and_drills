package dev.compat.create;

import com.simibubi.create.content.kinetics.base.KineticBlockEntity;
import dev.drill.custom.CustomDrillBlocks;
import dev.drill.custom.CustomDrillEntity;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;

/** Real Create kinetic member backed by the custom drill's configured SU load. */
public final class CustomDrillKineticPortEntity extends KineticBlockEntity {
    public CustomDrillKineticPortEntity(BlockPos pos, BlockState state) {
        super(CreateKineticCompat.PORT_BE.get(), pos, state);
    }

    @Nullable
    private CustomDrillEntity core() {
        Level current = getLevel();
        if (current == null) return null;
        return CustomDrillBlocks.getEntity(current, worldPosition, getBlockState());
    }

    @Override
    public float calculateStressApplied() {
        CustomDrillEntity drill = core();
        float applied = drill == null ? 0.0F : drill.kineticStressSU();
        lastStressApplied = applied;
        return applied;
    }

    void updateDrillStress(float stress) {
        if (!(level instanceof net.minecraft.server.level.ServerLevel)) return;
        lastStressApplied = stress;
        if (hasNetwork()) {
            getOrCreateNetwork().updateStressFor(this, stress);
        } else {
            networkDirty = true;
        }
        setChanged();
    }

    float currentDrillStress() {
        CustomDrillEntity drill = core();
        return drill == null ? lastStressApplied : drill.kineticStressSU();
    }
}
