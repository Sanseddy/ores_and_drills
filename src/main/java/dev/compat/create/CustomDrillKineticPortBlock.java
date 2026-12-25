package dev.compat.create;

import com.mojang.serialization.MapCodec;
import com.simibubi.create.content.kinetics.base.KineticBlock;
import com.simibubi.create.foundation.block.IBE;
import dev.drill.custom.CustomDrillBlocks;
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
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** Optional kinetic port cell integrated into a multi-block custom drill body. */
public final class CustomDrillKineticPortBlock extends KineticBlock
        implements IBE<CustomDrillKineticPortEntity> {
    public static final DirectionProperty OUTWARD = DirectionProperty.create("outward");
    private static final MapCodec<CustomDrillKineticPortBlock> CODEC =
            simpleCodec(CustomDrillKineticPortBlock::new);

    public CustomDrillKineticPortBlock(Properties properties) {
        super(properties);
        registerDefaultState(
                stateDefinition
                        .any()
                        .setValue(CustomDrillBlocks.FACING, Direction.NORTH)
                        .setValue(CustomDrillBlocks.X, 0)
                        .setValue(CustomDrillBlocks.Y, 0)
                        .setValue(CustomDrillBlocks.Z, 0)
                        .setValue(CustomDrillBlocks.MODELED, false)
                        .setValue(OUTWARD, Direction.NORTH));
    }

    @Override
    protected MapCodec<CustomDrillKineticPortBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(
                CustomDrillBlocks.FACING,
                CustomDrillBlocks.X,
                CustomDrillBlocks.Y,
                CustomDrillBlocks.Z,
                CustomDrillBlocks.MODELED,
                OUTWARD);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return null;
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return state.getValue(CustomDrillBlocks.MODELED)
                ? RenderShape.INVISIBLE
                : RenderShape.MODEL;
    }

    @Override
    protected VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) {
        return Shapes.empty();
    }

    @Override
    protected VoxelShape getShape(
            BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return CustomDrillBlocks.shapeForPart(state, level, pos);
    }

    @Override
    protected VoxelShape getCollisionShape(
            BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return CustomDrillBlocks.shapeForPart(state, level, pos);
    }

    @Override
    protected boolean canBeReplaced(BlockState state, Fluid fluid) {
        return false;
    }

    @Override
    protected InteractionResult useWithoutItem(
            BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
        return CustomDrillBlocks.interact(state, level, pos, player);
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
        return CustomDrillBlocks.useContainer(state, level, pos, player, hand, hit);
    }

    @Override
    public BlockState playerWillDestroy(
            Level level, BlockPos pos, BlockState state, Player player) {
        CustomDrillBlocks.suppressKitDropOnCreativeBreak(level, pos, state, player);
        return super.playerWillDestroy(level, pos, state, player);
    }

    @Override
    public void onRemove(
            BlockState state, Level level, BlockPos pos, BlockState next, boolean movedByPiston) {
        super.onRemove(state, level, pos, next, movedByPiston);
        if (!next.is(state.getBlock())) {
            CustomDrillBlocks.destroyCoreWhenPartBroken(level, pos, state);
        }
    }

    @Override
    public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
        return CustomDrillBlocks.cloneKitForPart(level, pos, state);
    }

    @Override
    public ItemStack getCloneItemStack(
            BlockState state,
            net.minecraft.world.phys.HitResult target,
            LevelReader level,
            BlockPos pos,
            Player player) {
        return getCloneItemStack(level, pos, state);
    }

    @Override
    public boolean hasShaftTowards(
            LevelReader level, BlockPos pos, BlockState state, Direction direction) {
        return direction == state.getValue(OUTWARD);
    }

    @Override
    public Direction.Axis getRotationAxis(BlockState state) {
        return state.getValue(OUTWARD).getAxis();
    }

    @Override
    public Class<CustomDrillKineticPortEntity> getBlockEntityClass() {
        return CustomDrillKineticPortEntity.class;
    }

    @Override
    public BlockEntityType<? extends CustomDrillKineticPortEntity> getBlockEntityType() {
        return CreateKineticCompat.PORT_BE.get();
    }
}
