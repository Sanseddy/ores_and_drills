package dev.world.geology.exploration;

import dev.registry.ModBlocks;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.component.BlockItemStateProperties;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.shapes.CollisionContext;
import org.jetbrains.annotations.Nullable;

/** Commits the eight cells before vanilla consumes the item or awards placement. */
public final class ExplorationDrillPlacement extends BlockItem {
    private static final ThreadLocal<Level> FORMING = new ThreadLocal<>();
    private static final int PLACEMENT_FLAGS = Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE;

    public ExplorationDrillPlacement(Block block, Properties properties) {
        super(block, properties);
    }

    @Override
    @Nullable
    public BlockPlaceContext updatePlacementContext(BlockPlaceContext context) {
        // Vanilla applies this component after placeBlock. Don't let it desync the shell.
        return context.getItemInHand()
                        .getOrDefault(DataComponents.BLOCK_STATE, BlockItemStateProperties.EMPTY)
                        .isEmpty()
                ? context
                : null;
    }

    @Override
    protected boolean placeBlock(BlockPlaceContext ctx, BlockState state) {
        Level level = ctx.getLevel();
        if (level.isClientSide) return super.placeBlock(ctx, state);
        var collision =
                ctx.getPlayer() == null
                        ? CollisionContext.empty()
                        : CollisionContext.of(ctx.getPlayer());
        return placeBody(level, ctx.getClickedPos(), state, collision);
    }

    public static boolean placeBody(
            Level level, BlockPos origin, BlockState state, CollisionContext collision) {
        if (level.isClientSide
                || isPlacing(level)
                || !state.is(ModBlocks.EXPLORATION_DRILL.get())
                || !state.getValue(ExplorationDrillBlock.BODY)) return false;
        var structure = ModBlocks.EXPLORATION_STRUCTURE;
        Direction rear = state.getValue(ExplorationDrillBlock.FACING);
        if (!structure.canPlace(level, origin, rear)) return false;
        var cells = new ArrayList<Cell>(8);
        for (int x = 0; x < 2; x++)
            for (int y = 0; y < 2; y++)
                for (int z = 0; z < 2; z++) {
                    BlockPos pos = structure.offset(origin, rear, x, y, z);
                    if (pos.equals(origin)) continue;
                    BlockState part =
                            ModBlocks.EXPLORATION_DRILL_PART
                                    .get()
                                    .defaultBlockState()
                                    .setValue(ExplorationDrillBlock.FACING, rear)
                                    .setValue(ExplorationDrillPart.X, x)
                                    .setValue(ExplorationDrillPart.Y, y)
                                    .setValue(ExplorationDrillPart.Z, z);
                    cells.add(
                            new Cell(
                                    pos,
                                    level.getBlockState(pos),
                                    ExplorationDrillPart.appearance(part, state)));
                }
        // Place the controller last; until then the shell cannot expose a live port.
        cells.add(new Cell(origin, level.getBlockState(origin), state));
        for (var cell : cells) {
            if (!cell.before().canBeReplaced()
                    || cell.before().hasBlockEntity()
                    || !level.isUnobstructed(cell.after(), cell.pos(), collision)) return false;
        }
        Level previous = FORMING.get();
        FORMING.set(level);
        var placed = new ArrayList<Cell>(8);
        boolean captured = level.captureBlockSnapshots;
        int flags = captured ? Block.UPDATE_ALL : PLACEMENT_FLAGS;
        try {
            for (var cell : cells) {
                if (!level.hasChunkAt(cell.pos())
                        || level.getBlockState(cell.pos()) != cell.before()) {
                    rollback(level, placed);
                    return false;
                }
                boolean accepted = level.setBlock(cell.pos(), cell.after(), flags);
                if (level.getBlockState(cell.pos()) == cell.after()) placed.add(cell);
                if (!accepted || level.getBlockState(cell.pos()) != cell.after()) {
                    rollback(level, placed);
                    return false;
                }
            }
        } finally {
            if (previous == null) FORMING.remove();
            else FORMING.set(previous);
        }
        for (var cell : cells) {
            level.invalidateCapabilities(cell.pos());
            if (!captured) level.updateNeighborsAt(cell.pos(), cell.before().getBlock());
        }
        return true;
    }

    private static void rollback(Level level, List<Cell> placed) {
        for (var cell : placed.reversed()) {
            if (level.getBlockState(cell.pos()) == cell.after()) {
                level.setBlock(cell.pos(), cell.before(), PLACEMENT_FLAGS);
            }
            level.invalidateCapabilities(cell.pos());
        }
    }

    static boolean isPlacing(Level level) {
        return FORMING.get() == level || level.restoringBlockSnapshots;
    }

    private record Cell(BlockPos pos, BlockState before, BlockState after) {}
}
