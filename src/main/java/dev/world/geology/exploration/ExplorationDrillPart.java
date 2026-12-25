package dev.world.geology.exploration;

import dev.registry.ModBlocks;
import dev.world.block.AbstractDrillPartBlock;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.neoforged.neoforge.energy.IEnergyStorage;
import org.jetbrains.annotations.Nullable;

/** Seven non-dropping shell cells, including the two lower rear energy sockets. */
public final class ExplorationDrillPart extends AbstractDrillPartBlock {
    public static final IntegerProperty X = IntegerProperty.create("offset_x", 0, 1);
    public static final IntegerProperty Y = IntegerProperty.create("offset_y", 0, 1);
    public static final IntegerProperty Z = IntegerProperty.create("offset_z", 0, 1);

    public ExplorationDrillPart(Properties properties) {
        super(properties, ModBlocks.EXPLORATION_STRUCTURE, ExplorationDrillBlock::openMenu);
        registerDefaultState(
                defaultBlockState()
                        .setValue(ExplorationDrillBlock.ACTIVE, false)
                        .setValue(ExplorationDrillBlock.LEVEL, 0)
                        .setValue(ExplorationDrillBlock.ANALYZER, 0));
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(
                ExplorationDrillBlock.FACING,
                X,
                Y,
                Z,
                ExplorationDrillBlock.ACTIVE,
                ExplorationDrillBlock.LEVEL,
                ExplorationDrillBlock.ANALYZER);
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    @Override
    protected boolean isPlacingStructure(Level level) {
        return ExplorationDrillPlacement.isPlacing(level);
    }

    static BlockState appearance(BlockState part, BlockState origin) {
        return part.setValue(
                        ExplorationDrillBlock.ACTIVE, origin.getValue(ExplorationDrillBlock.ACTIVE))
                .setValue(ExplorationDrillBlock.LEVEL, origin.getValue(ExplorationDrillBlock.LEVEL))
                .setValue(
                        ExplorationDrillBlock.ANALYZER,
                        origin.getValue(ExplorationDrillBlock.ANALYZER));
    }

    @Override
    protected ItemInteractionResult useItemOn(
            ItemStack stack,
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            InteractionHand hand,
            BlockHitResult hit) {
        BlockPos origin = structure.originFromPart(pos, state);
        if (!level.hasChunkAt(origin))
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        return ExplorationDrillBlock.installModule(stack, level, origin, player);
    }

    @Nullable
    public static IEnergyStorage energyInput(
            Level level, BlockPos pos, BlockState state, @Nullable Direction side) {
        if (state.getValue(Y) != 0
                || state.getValue(Z) != 1
                || side != state.getValue(ExplorationDrillBlock.FACING)) return null;
        var structure = ModBlocks.EXPLORATION_STRUCTURE;
        BlockPos origin = structure.originFromPart(pos, state);
        if (!level.hasChunkAt(origin)
                || !(level.getBlockEntity(origin) instanceof ExplorationDrillBlockEntity drill)
                || !validPort(level, pos, origin, drill, side)) return null;
        return new IEnergyStorage() {
            @Override
            public int receiveEnergy(int amount, boolean simulate) {
                return canReceive() ? drill.energyStorage().receiveEnergy(amount, simulate) : 0;
            }

            @Override
            public int extractEnergy(int amount, boolean simulate) {
                return 0;
            }

            @Override
            public int getEnergyStored() {
                return canReceive() ? drill.energyStored() : 0;
            }

            @Override
            public int getMaxEnergyStored() {
                return canReceive() ? drill.energyCapacity() : 0;
            }

            @Override
            public boolean canExtract() {
                return false;
            }

            @Override
            public boolean canReceive() {
                return validPort(level, pos, origin, drill, side)
                        && drill.energyStorage().canReceive();
            }
        };
    }

    private static boolean validPort(
            Level level,
            BlockPos pos,
            BlockPos origin,
            ExplorationDrillBlockEntity drill,
            Direction side) {
        if (drill.isRemoved()
                || !level.hasChunkAt(pos)
                || !level.hasChunkAt(origin)
                || level.getBlockEntity(origin) != drill) return false;
        BlockState controller = drill.getBlockState();
        if (!controller.is(ModBlocks.EXPLORATION_DRILL.get())
                || !controller.getValue(ExplorationDrillBlock.BODY)
                || controller.getValue(ExplorationDrillBlock.FACING) != side) return false;
        BlockState current = level.getBlockState(pos);
        return current.is(ModBlocks.EXPLORATION_DRILL_PART.get())
                && current.getValue(Y) == 0
                && current.getValue(Z) == 1
                && current.getValue(ExplorationDrillBlock.FACING) == side
                && ModBlocks.EXPLORATION_STRUCTURE.originFromPart(pos, current).equals(origin);
    }
}
