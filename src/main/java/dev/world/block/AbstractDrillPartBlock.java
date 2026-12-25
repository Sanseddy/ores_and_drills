package dev.world.block;

import dev.compat.sable.SableAssemblyTransfer;
import dev.world.block.entity.DrillPartBlockEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.Mirror;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.VoxelShape;

public abstract class AbstractDrillPartBlock extends Block
        implements EntityBlock, DryMachineHousing {
    protected final DrillStructure structure;
    protected final DrillMenuOpener menuOpener;

    protected AbstractDrillPartBlock(
            Properties properties, DrillStructure structure, DrillMenuOpener menuOpener) {
        super(properties);
        this.structure = structure;
        this.menuOpener = menuOpener;
        registerDefaultState(
                stateDefinition
                        .any()
                        .setValue(AbstractDrillBlock.FACING, Direction.NORTH)
                        .setValue(structure.offsetXProperty(), 0)
                        .setValue(structure.offsetYProperty(), 0)
                        .setValue(structure.offsetZProperty(), 1));
    }

    public DrillStructure structure() {
        return structure;
    }

    /**
     * A part is named after its drill (e.g. "burner_mining_drill_part" shows as the burner drill).
     */
    @Override
    public String getDescriptionId() {
        String id = super.getDescriptionId();
        return id.endsWith("_part") ? id.substring(0, id.length() - "_part".length()) : id;
    }

    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new DrillPartBlockEntity(pos, state);
    }

    // Block's constructor calls this before structure is assigned; subclasses use their static
    // offset fields.
    @Override
    protected abstract void createBlockStateDefinition(
            StateDefinition.Builder<Block, BlockState> builder);

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return null;
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        // Keeps the part out of chunk-model rendering while allowing vanilla terrain hit particles,
        // which are suppressed only for RenderShape.INVISIBLE.
        return RenderShape.ENTITYBLOCK_ANIMATED;
    }

    @Override
    public boolean propagatesSkylightDown(BlockState state, BlockGetter level, BlockPos pos) {
        return true;
    }

    @Override
    protected VoxelShape getShape(
            BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return shapeForState(state);
    }

    @Override
    protected VoxelShape getCollisionShape(
            BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return shapeForState(state);
    }

    @Override
    protected VoxelShape getInteractionShape(BlockState state, BlockGetter level, BlockPos pos) {
        return shapeForState(state);
    }

    @Override
    protected BlockState rotate(BlockState state, Rotation rotation) {
        return state.setValue(
                AbstractDrillBlock.FACING,
                rotation.rotate(state.getValue(AbstractDrillBlock.FACING)));
    }

    @Override
    protected BlockState mirror(BlockState state, Mirror mirror) {
        return rotate(state, mirror.getRotation(state.getValue(AbstractDrillBlock.FACING)));
    }

    @Override
    protected boolean canBeReplaced(BlockState state, Fluid fluid) {
        // Bucket placement has a separate replacement path from FlowingFluid.
        return false;
    }

    @Override
    protected InteractionResult useWithoutItem(
            BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hitResult) {
        return menuOpener.open(level, structure.originFromPart(pos, state), player);
    }

    @SuppressWarnings("deprecation")
    @Override
    protected ItemInteractionResult useItemOn(
            ItemStack stack,
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            InteractionHand hand,
            BlockHitResult hitResult) {
        if (!isFluidPort(state)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }

        net.minecraft.world.level.block.entity.BlockEntity origin =
                level.getBlockEntity(structure.originFromPart(pos, state));
        if (!(origin instanceof dev.world.block.entity.AbstractEnergyDrillBlockEntity energyDrill)
                || !energyDrill.canInteractWithFluidContainer(stack)) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }

        if (level.isClientSide) {
            return ItemInteractionResult.SUCCESS;
        }

        return energyDrill.interactWithFluidContainer(player, hand)
                ? ItemInteractionResult.CONSUME
                : ItemInteractionResult.CONSUME_PARTIAL;
    }

    @Override
    protected void onPlace(
            BlockState state,
            Level level,
            BlockPos pos,
            BlockState oldState,
            boolean movedByPiston) {
        super.onPlace(state, level, pos, oldState, movedByPiston);
        level.invalidateCapabilities(pos);
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        return structure.cloneItemStack();
    }

    @Override
    public ItemStack getCloneItemStack(
            BlockState state, HitResult target, LevelReader level, BlockPos pos, Player player) {
        return structure.cloneItemStack();
    }

    @Override
    public BlockState playerWillDestroy(
            Level level, BlockPos pos, BlockState state, Player player) {
        if (!level.isClientSide) {
            BlockPos origin = structure.originFromPart(pos, state);
            BlockState originState = level.getBlockState(origin);
            if (structure.isMainBlock(originState)) {
                level.destroyBlock(origin, !player.isCreative(), player);
            }
        }

        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    public void onRemove(
            BlockState state,
            Level level,
            BlockPos pos,
            BlockState newState,
            boolean movedByPiston) {
        if (!state.is(newState.getBlock()) && !level.isClientSide) {
            level.invalidateCapabilities(pos);
            if (!SableAssemblyTransfer.isMoving(level, pos) && !isPlacingStructure(level)) {
                BlockPos origin = structure.originFromPart(pos, state);
                BlockState originState = level.getBlockState(origin);
                if (structure.isMainBlock(originState)) {
                    level.destroyBlock(origin, true);
                }
            }
        }
        super.onRemove(state, level, pos, newState, movedByPiston);
    }

    protected boolean isPlacingStructure(Level level) {
        return false;
    }

    private boolean isFluidPort(BlockState state) {
        int size = structure.size();
        int center = size / 2;
        int offsetX = state.getValue(structure.offsetXProperty());
        int offsetY = state.getValue(structure.offsetYProperty());
        int offsetZ = state.getValue(structure.offsetZProperty());
        if (offsetY != 0 || offsetZ != center) {
            return false;
        }

        return offsetX == 0 || offsetX == size - 1;
    }

    private VoxelShape shapeForState(BlockState state) {
        return structure.collisionShapeForOffset(
                state.getValue(AbstractDrillBlock.FACING),
                state.getValue(structure.offsetXProperty()),
                state.getValue(structure.offsetYProperty()),
                state.getValue(structure.offsetZProperty()));
    }
}
