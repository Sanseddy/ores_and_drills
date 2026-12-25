package dev.world.geology.exploration;

import com.mojang.serialization.MapCodec;
import dev.registry.ModBlockEntities;
import dev.registry.ModBlocks;
import dev.registry.ModDataComponents;
import dev.world.block.AbstractDrillBlock;
import dev.world.geology.CaveAnalyzer;
import dev.world.geology.ScannerUpgrade;
import dev.world.geology.UpgradeModuleItem;
import java.util.List;
import javax.annotation.Nullable;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

/** One controller for the eight-cell body. Legacy single blocks remain valid in old worlds. */
public final class ExplorationDrillBlock extends AbstractDrillBlock {
    public static final MapCodec<ExplorationDrillBlock> CODEC =
            simpleCodec(ExplorationDrillBlock::new);
    public static final BooleanProperty BODY = BooleanProperty.create("body");
    public static final BooleanProperty ACTIVE = BooleanProperty.create("active");
    public static final IntegerProperty LEVEL =
            IntegerProperty.create("level", 0, ScannerUpgrade.MAX_LEVEL);

    /** Installed cave analyser level; adds the analyser's sensor parts to the model. */
    public static final IntegerProperty ANALYZER =
            IntegerProperty.create("analyzer", 0, CaveAnalyzer.MAX_LEVEL);

    private static final VoxelShape SHAPE =
            Shapes.or(
                    Block.box(1.0D, 0.0D, 1.0D, 15.0D, 3.0D, 15.0D),
                    Block.box(4.0D, 3.0D, 4.0D, 12.0D, 16.0D, 12.0D));

    public ExplorationDrillBlock(Properties properties) {
        super(properties, ModBlocks.EXPLORATION_STRUCTURE, ExplorationDrillBlock::openMenu);
        registerDefaultState(
                stateDefinition
                        .any()
                        .setValue(FACING, Direction.NORTH)
                        .setValue(BODY, false)
                        .setValue(ACTIVE, false)
                        .setValue(LEVEL, 0)
                        .setValue(ANALYZER, 0));
    }

    @Override
    protected MapCodec<? extends BaseEntityBlock> codec() {
        return CODEC;
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> builder) {
        super.createBlockStateDefinition(builder);
        builder.add(BODY, ACTIVE, LEVEL, ANALYZER);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        Integer level = context.getItemInHand().get(ModDataComponents.SCANNER_LEVEL);
        Integer analyzer = context.getItemInHand().get(ModDataComponents.ANALYZER_LEVEL);
        BlockState state = super.getStateForPlacement(context);
        return state == null
                ? null
                : state.setValue(BODY, true)
                        .setValue(LEVEL, level == null ? 0 : ScannerUpgrade.clamp(level))
                        .setValue(ANALYZER, analyzer == null ? 0 : CaveAnalyzer.clamp(analyzer));
    }

    @Override
    public void setPlacedBy(
            Level level, BlockPos pos, BlockState state, LivingEntity placer, ItemStack stack) {
        // The kit commits the entire structure in BlockItem.placeBlock before vanilla consumes it.
    }

    @Override
    public boolean hasStructure(BlockState state) {
        return state.getValue(BODY);
    }

    @Override
    protected boolean isPlacingStructure(Level level) {
        return ExplorationDrillPlacement.isPlacing(level);
    }

    @Override
    protected VoxelShape getShape(
            BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return hasStructure(state) ? super.getShape(state, level, pos, ctx) : SHAPE;
    }

    @Override
    protected VoxelShape getCollisionShape(
            BlockState state, BlockGetter level, BlockPos pos, CollisionContext ctx) {
        return hasStructure(state) ? super.getCollisionShape(state, level, pos, ctx) : SHAPE;
    }

    @Override
    protected VoxelShape getInteractionShape(BlockState state, BlockGetter level, BlockPos pos) {
        return hasStructure(state) ? super.getInteractionShape(state, level, pos) : SHAPE;
    }

    @Override
    public RenderShape getRenderShape(BlockState state) {
        return RenderShape.MODEL;
    }

    static InteractionResult openMenu(Level level, BlockPos pos, Player player) {
        if (!level.isClientSide
                && player instanceof ServerPlayer serverPlayer
                && level.getBlockEntity(pos) instanceof ExplorationDrillBlockEntity drill
                && usable(level, pos, drill.getBlockState())) {
            ExplorationDrillMenu.open(serverPlayer, drill);
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    static boolean usable(Level level, BlockPos pos, BlockState state) {
        if (!state.is(ModBlocks.EXPLORATION_DRILL.get())) return false;
        if (!state.getValue(BODY)) return true;
        var structure = ModBlocks.EXPLORATION_STRUCTURE;
        Direction rear = state.getValue(FACING);
        for (BlockPos cell : structure.positions(pos, rear)) {
            if (!level.hasChunkAt(cell)) return false;
        }
        return structure.isComplete(level, pos, rear);
    }

    static ItemInteractionResult installModule(
            ItemStack stack, Level level, BlockPos origin, Player player) {
        return UpgradeModuleItem.install(
                stack,
                level,
                origin,
                player,
                level.getBlockEntity(origin) instanceof ExplorationDrillBlockEntity drill
                                && usable(level, origin, drill.getBlockState())
                        ? drill
                        : null);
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
        return installModule(stack, level, pos, player);
    }

    @Nullable
    @Override
    public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
        return new ExplorationDrillBlockEntity(pos, state);
    }

    @Nullable
    @Override
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(
            Level level, BlockState state, BlockEntityType<T> type) {
        return level.isClientSide
                ? null
                : createTickerHelper(
                        type,
                        ModBlockEntities.EXPLORATION_DRILL.get(),
                        ExplorationDrillBlockEntity::serverTick);
    }

    @Override
    public void appendHoverText(
            ItemStack stack,
            Item.TooltipContext context,
            List<Component> tooltip,
            TooltipFlag flag) {
        tooltip.add(
                Component.translatable("tooltip.ores_and_drills.exploration_drill.desc")
                        .withStyle(ChatFormatting.GRAY));
        tooltip.add(
                Component.translatable("tooltip.ores_and_drills.exploration_drill.body")
                        .withStyle(ChatFormatting.GRAY));
        Integer level = stack.get(ModDataComponents.SCANNER_LEVEL);
        tooltip.add(
                Component.translatable(
                                "tooltip.ores_and_drills.exploration_drill.level",
                                level == null ? 0 : level,
                                ScannerUpgrade.MAX_LEVEL)
                        .withStyle(ChatFormatting.DARK_AQUA));
        Integer analyzer = stack.get(ModDataComponents.ANALYZER_LEVEL);
        tooltip.add(
                Component.translatable(
                                "tooltip.ores_and_drills.equipment.analyzer",
                                analyzer == null ? 0 : analyzer,
                                CaveAnalyzer.MAX_LEVEL)
                        .withStyle(ChatFormatting.DARK_AQUA));
    }
}
