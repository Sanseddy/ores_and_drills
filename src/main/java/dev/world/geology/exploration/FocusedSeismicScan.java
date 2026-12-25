package dev.world.geology.exploration;

import dev.registry.ModBlocks;
import dev.world.geology.CaveAnalysis;
import dev.world.geology.survey.CaveSnapshot;
import dev.world.level.levelgen.OreDepositData;
import dev.world.level.levelgen.OreTags;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;

/** Four by four columns, anchored on the same local axes as the two-by-two station. */
final class FocusedSeismicScan {
    static final int FIRST = -1;
    static final int LAST = 2;
    static final int WIDTH = LAST - FIRST + 1;
    static final int CELLS_PER_LAYER = WIDTH * WIDTH;

    record Reading(Map<ResourceLocation, Integer> oreContacts, List<Cavity> cavities) {}

    record Cavity(BlockPos pos, byte fill) {}

    private FocusedSeismicScan() {}

    static BlockPos cell(BlockPos mouth, Direction rear, int x, int y, int z) {
        return mouth.atY(y).relative(rear.getClockWise(), x - 1).relative(rear, z);
    }

    static boolean loaded(ServerLevel level, BlockPos mouth, Direction rear, int y) {
        // A 4x4 cardinal square crosses at most four chunks, all represented by its corners.
        for (int x : new int[] {FIRST, LAST})
            for (int z : new int[] {FIRST, LAST}) {
                if (!level.hasChunkAt(cell(mouth, rear, x, y, z))) return false;
            }
        return true;
    }

    static Reading read(
            ServerLevel level, BlockPos mouth, Direction rear, int y, boolean revealCavities) {
        Map<ResourceLocation, Integer> ores = new LinkedHashMap<>();
        List<Cavity> voids = new ArrayList<>();
        for (int x = FIRST; x <= LAST; x++)
            for (int z = FIRST; z <= LAST; z++) {
                BlockPos pos = cell(mouth, rear, x, y, z);
                BlockState state = level.getBlockState(pos);
                ResourceLocation ore =
                        state.is(ModBlocks.ORE_DEPOSIT.get())
                                ? OreDepositData.oreBlockIdAt(level, pos)
                                : OreTags.isOre(state)
                                        ? BuiltInRegistries.BLOCK.getKey(state.getBlock())
                                        : null;
                if (ore != null) {
                    ores.merge(ore, 1, Integer::sum);
                } else if (revealCavities
                        && y
                                < level.getHeight(
                                        Heightmap.Types.OCEAN_FLOOR, pos.getX(), pos.getZ())) {
                    byte fill = CaveSnapshot.code(state);
                    if (CaveAnalysis.open(fill)) voids.add(new Cavity(pos, fill));
                }
            }
        return new Reading(ores, voids);
    }
}
