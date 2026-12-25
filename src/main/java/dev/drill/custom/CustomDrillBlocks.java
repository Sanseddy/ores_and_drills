package dev.drill.custom;

import com.mojang.serialization.MapCodec;
import dev.drill.custom.CustomDrillProfiles.Connector;
import dev.drill.custom.CustomDrillProfiles.Layout;
import dev.drill.custom.CustomDrillProfiles.Profile;
import dev.drill.custom.CustomDrillRuntime.NamedPort;
import dev.drill.custom.CustomDrillRuntime.PortType;
import dev.registry.ModBlockEntities;
import dev.registry.ModBlocks;
import dev.world.block.DryMachineHousing;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.BaseEntityBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.RenderShape;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.DirectionProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.neoforged.neoforge.fluids.FluidUtil;

/** The origin is the front-left bottom cell; offsets extend right, back and up. */
public final class CustomDrillBlocks {
    public static final DirectionProperty FACING = BlockStateProperties.HORIZONTAL_FACING;
    public static final BooleanProperty MODELED = BooleanProperty.create("modeled");
    public static final IntegerProperty X = IntegerProperty.create("offset_x", 0, 6);
    public static final IntegerProperty Y = IntegerProperty.create("offset_y", 0, 3);
    public static final IntegerProperty Z = IntegerProperty.create("offset_z", 0, 6);
    private static final String PROFILE = "OresAndDrillsProfile";

    private CustomDrillBlocks() {}

    public static BlockPos cell(BlockPos core, Direction front, int x, int y, int z) {
        var offset = CustomDrillGeometry.rotate(front.getStepX(), front.getStepZ(), x, y, z);
        return core.offset(offset.x(), offset.y(), offset.z());
    }

    private static BlockPos core(BlockPos pos, BlockState state) {
        return cell(
                pos,
                state.getValue(FACING),
                -state.getValue(X),
                -state.getValue(Y),
                -state.getValue(Z));
    }

    static BlockPos coreFor(BlockPos pos, BlockState state) {
        return isOwnedPart(state) ? core(pos, state) : pos;
    }

    static boolean isOwnedPart(BlockState state) {
        return state.is(ModBlocks.CUSTOM_DRILL_PART.get()) || CustomDrillKinetics.isPort(state);
    }

    static boolean partMatches(BlockState state, Direction front, int x, int y, int z) {
        return isOwnedPart(state)
                && state.getValue(FACING) == front
                && state.getValue(X) == x
                && state.getValue(Y) == y
                && state.getValue(Z) == z;
    }

    static boolean complete(Level level, BlockPos origin, Direction front, Layout l) {
        for (int x = 0; x < l.width(); x++)
            for (int y = 0; y < l.height(); y++)
                for (int z = 0; z < l.depth(); z++) {
                    if ((x | y | z) == 0) continue;
                    if (!partMatches(
                            level.getBlockState(cell(origin, front, x, y, z)), front, x, y, z))
                        return false;
                }
        return true;
    }

    private static boolean canBuild(Level level, BlockPos origin, Direction front, Layout l) {
        // Same-chunk construction makes completeness and dismantling deterministic without
        // ever force-loading a chunk or leaving an unloaded structure half behind.
        for (int x = 0; x < l.width(); x++)
            for (int y = 0; y < l.height(); y++)
                for (int z = 0; z < l.depth(); z++) {
                    BlockPos p = cell(origin, front, x, y, z);
                    if (level.isOutsideBuildHeight(p)
                            || !level.getWorldBorder().isWithinBounds(p)
                            || (p.getX() >> 4) != (origin.getX() >> 4)
                            || (p.getZ() >> 4) != (origin.getZ() >> 4)) {
                        return false;
                    }
                    if ((x | y | z) != 0
                            && (!level.getBlockState(p).isAir()
                                    || !level.isUnobstructed(
                                            ModBlocks.CUSTOM_DRILL_PART.get().defaultBlockState(),
                                            p,
                                            CollisionContext.empty()))) return false;
                    boolean bottomPort = l.isBottomPort(x, y, z);
                    if (y == 0 && !bottomPort) {
                        BlockPos below = p.below();
                        if (level.isOutsideBuildHeight(below)
                                || !level.getBlockState(below)
                                        .isFaceSturdy(level, below, Direction.UP)) return false;
                    }
                }
        return true;
    }

    private static boolean buildParts(
            ServerLevel level, BlockPos origin, Direction front, Profile profile, boolean modeled) {
        Layout l = profile.layout();
        CustomDrillProfiles.Connector kineticPort =
                profile.power().hasKinetic() ? profile.power().kinetic().port() : null;
        if (kineticPort != null && !CustomDrillKinetics.available()) return false;
        for (int x = 0; x < l.width(); x++)
            for (int y = 0; y < l.height(); y++)
                for (int z = 0; z < l.depth(); z++) {
                    if ((x | y | z) == 0) continue;
                    BlockPos p = cell(origin, front, x, y, z);
                    if (!level.getBlockState(p).isAir()) return false;
                    BlockState s;
                    var kc = kineticPort == null ? null : kineticPort.cell();
                    if (kc != null && kc.x() == x && kc.y() == y && kc.z() == z) {
                        Direction outward = kineticPort.side().worldSide(front);
                        s = CustomDrillKinetics.portState(front, x, y, z, outward, modeled);
                        if (s == null) return false;
                    } else {
                        s =
                                ModBlocks.CUSTOM_DRILL_PART
                                        .get()
                                        .defaultBlockState()
                                        .setValue(FACING, front)
                                        .setValue(X, x)
                                        .setValue(Y, y)
                                        .setValue(Z, z)
                                        .setValue(MODELED, modeled);
                    }
                    // No neighbor callbacks until the whole ownership group is installed.
                    if (!level.setBlock(p, s, Block.UPDATE_CLIENTS)) return false;
                }
        return true;
    }

    /** Update baked-mesh visibility only when the profile actually changes. */
    static void syncModeled(
            ServerLevel level, BlockPos origin, Direction front, Layout layout, boolean modeled) {
        BlockState controller = level.getBlockState(origin);
        if (!controller.is(ModBlocks.CUSTOM_DRILL.get())) return;
        if (controller.getValue(MODELED) == modeled) return;
        for (int x = 0; x < layout.width(); x++)
            for (int y = 0; y < layout.height(); y++) {
                for (int z = 0; z < layout.depth(); z++) {
                    BlockPos pos = cell(origin, front, x, y, z);
                    BlockState state = level.getBlockState(pos);
                    if ((x | y | z) == 0
                            ? state.is(ModBlocks.CUSTOM_DRILL.get())
                            : partMatches(state, front, x, y, z)) {
                        if (!state.hasProperty(MODELED)) continue;
                        level.setBlock(pos, state.setValue(MODELED, modeled), Block.UPDATE_CLIENTS);
                    }
                }
            }
    }

    public static VoxelShape shapeForPart(BlockState state, BlockGetter level, BlockPos pos) {
        boolean part = isOwnedPart(state);
        BlockPos origin = part ? core(pos, state) : pos;
        if (!(level.getBlockEntity(origin) instanceof CustomDrillEntity drill)
                || drill.layout() == null) return Shapes.block();
        return drill.appearance()
                .shape(
                        state.getValue(FACING),
                        part ? state.getValue(X) : 0,
                        part ? state.getValue(Y) : 0,
                        part ? state.getValue(Z) : 0);
    }

    private static void removeParts(ServerLevel level, BlockPos origin, Direction front, Layout l) {
        for (int x = 0; x < l.width(); x++)
            for (int y = 0; y < l.height(); y++)
                for (int z = 0; z < l.depth(); z++) {
                    if ((x | y | z) == 0) continue;
                    BlockPos p = cell(origin, front, x, y, z);
                    if (partMatches(level.getBlockState(p), front, x, y, z)) {
                        level.setBlock(p, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL);
                    }
                }
    }

    static boolean atPort(BlockState state, Connector p, @Nullable Direction direction) {
        if (p == null || (!state.is(ModBlocks.CUSTOM_DRILL.get()) && !isOwnedPart(state)))
            return false;
        Direction side = p.side().worldSide(state.getValue(FACING));
        if (direction != null && direction != side) return false;
        boolean part = isOwnedPart(state);
        int x = part ? state.getValue(X) : 0;
        int y = part ? state.getValue(Y) : 0;
        int z = part ? state.getValue(Z) : 0;
        var offset = p.cell();
        return x == offset.x() && y == offset.y() && z == offset.z();
    }

    public static BlockPos portCell(BlockPos core, Direction front, Connector p) {
        var offset = p.cell();
        return cell(core, front, offset.x(), offset.y(), offset.z());
    }

    @Nullable
    public static CustomDrillEntity getEntity(LevelReader level, BlockPos pos, BlockState state) {
        if (!state.is(ModBlocks.CUSTOM_DRILL.get()) && !isOwnedPart(state)) return null;
        BlockPos core = coreFor(pos, state);
        if (!level.hasChunkAt(core)
                || !level.getBlockState(core).is(ModBlocks.CUSTOM_DRILL.get())
                || !(level.getBlockEntity(core) instanceof CustomDrillEntity e)
                || e.layout() == null
                || e.getBlockState().getValue(FACING) != state.getValue(FACING)) {
            return null;
        }
        if (isOwnedPart(state)
                && (state.getValue(X) >= e.layout().width()
                        || state.getValue(Y) >= e.layout().height()
                        || state.getValue(Z) >= e.layout().depth())) return null;
        return e;
    }

    public static ItemStack kit(ResourceLocation profileId, String name) {
        ItemStack stack = new ItemStack(ModBlocks.CUSTOM_DRILL_ITEM.get());
        CompoundTag tag = new CompoundTag();
        tag.putString(PROFILE, profileId.toString());
        stack.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        stack.set(DataComponents.CUSTOM_NAME, Component.literal(name));
        return stack;
    }

    @Nullable
    public static ResourceLocation profileId(ItemStack stack) {
        CustomData tag = stack.get(DataComponents.CUSTOM_DATA);
        return tag == null ? null : ResourceLocation.tryParse(tag.copyTag().getString(PROFILE));
    }

    public static void suppressKitDropOnCreativeBreak(
            Level level, BlockPos pos, BlockState state, Player player) {
        if (!player.isCreative()) return;
        CustomDrillEntity entity = getEntity(level, pos, state);
        if (entity != null) entity.suppressKitDrop();
    }

    public static void destroyCoreWhenPartBroken(Level level, BlockPos pos, BlockState state) {
        if (!(level instanceof ServerLevel)) return;
        CustomDrillEntity entity = getEntity(level, pos, state);
        if (entity != null) level.destroyBlock(entity.getBlockPos(), false);
    }

    public static ItemStack cloneKitForPart(LevelReader level, BlockPos pos, BlockState state) {
        CustomDrillEntity entity = getEntity(level, pos, state);
        return entity == null ? ItemStack.EMPTY : entity.asKit();
    }

    public static InteractionResult interact(
            BlockState state, Level level, BlockPos pos, Player player) {
        CustomDrillEntity e = getEntity(level, pos, state);
        if (e == null) return InteractionResult.PASS;
        if (player instanceof ServerPlayer serverPlayer) {
            if (player.isShiftKeyDown() && player.getMainHandItem().isEmpty()) {
                e.withdraw(player);
                player.displayClientMessage(e.status(), true);
            } else {
                CustomDrillDebugMenu.open(serverPlayer, e, pos);
            }
        }
        return InteractionResult.sidedSuccess(level.isClientSide);
    }

    public static ItemInteractionResult useContainer(
            BlockState state,
            Level level,
            BlockPos pos,
            Player player,
            InteractionHand hand,
            BlockHitResult hit) {
        var e = getEntity(level, pos, state);
        if (e != null) {
            var direct = e.tryDirectComponent(player.getItemInHand(hand), player);
            if (direct != ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION) return direct;
        }
        var handler = e == null ? null : e.fluidAt(state, hit.getDirection());
        if (handler == null || FluidUtil.getFluidHandler(player.getItemInHand(hand)).isEmpty()) {
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        }
        if (level.isClientSide) return ItemInteractionResult.SUCCESS;
        return FluidUtil.interactWithFluidHandler(player, hand, handler)
                ? ItemInteractionResult.CONSUME
                : ItemInteractionResult.CONSUME_PARTIAL;
    }

    public static final class Core extends BaseEntityBlock implements DryMachineHousing {
        private static final MapCodec<Core> CODEC = simpleCodec(Core::new);

        public Core(Properties props) {
            super(props.dynamicShape());
            registerDefaultState(
                    stateDefinition
                            .any()
                            .setValue(FACING, Direction.NORTH)
                            .setValue(MODELED, false));
        }

        @Override
        protected MapCodec<Core> codec() {
            return CODEC;
        }

        @Override
        protected RenderShape getRenderShape(BlockState state) {
            // MODELED only hides the baked cube; GeckoLib draws the body. It must never
            // occlude neighbor faces because the model can be cut out or translucent.
            return state.getValue(MODELED) ? RenderShape.INVISIBLE : RenderShape.MODEL;
        }

        @Override
        protected VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) {
            return Shapes.empty();
        }

        @Override
        protected VoxelShape getShape(
                BlockState s, BlockGetter level, BlockPos pos, CollisionContext ctx) {
            return shapeForPart(s, level, pos);
        }

        @Override
        protected VoxelShape getCollisionShape(
                BlockState s, BlockGetter level, BlockPos pos, CollisionContext ctx) {
            return shapeForPart(s, level, pos);
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
            b.add(FACING, MODELED);
        }

        @Override
        public BlockState getStateForPlacement(BlockPlaceContext c) {
            return defaultBlockState().setValue(FACING, c.getHorizontalDirection().getOpposite());
        }

        @Override
        public void setPlacedBy(
                Level level,
                BlockPos pos,
                BlockState state,
                @Nullable LivingEntity placer,
                ItemStack stack) {
            if (!(level instanceof ServerLevel server)
                    || !(level.getBlockEntity(pos) instanceof CustomDrillEntity e)) return;
            Profile p = CustomDrillProfiles.get(profileId(stack));
            Direction front = state.getValue(FACING);
            if (p == null
                    || !canBuild(level, pos, front, p.layout())
                    || p.power().hasKinetic() && !CustomDrillKinetics.available()) {
                level.removeBlock(pos, false);
                // If a concurrent callback invalidated a previously allowed placement, refund
                // the one kit vanilla will consume after returning from setPlacedBy.
                if (placer instanceof Player player && !player.isCreative())
                    popResource(level, pos, stack.copyWithCount(1));
                if (p != null
                        && p.power().hasKinetic()
                        && !CustomDrillKinetics.available()
                        && placer instanceof Player player) {
                    player.displayClientMessage(
                            Component.translatable(
                                    "message.ores_and_drills.custom_drill.kinetic_missing"),
                            true);
                }
                return;
            }
            e.install(p);
            e.loadDirectFromKit(server, p, stack, pos);
            boolean modeled = e.appearance().modeled();
            if (!buildParts(server, pos, front, p, modeled)) {
                level.removeBlock(pos, false);
                return;
            }
            if (!complete(level, pos, front, p.layout())) {
                level.removeBlock(pos, false); // drops configured kit and removes exact owned cells
                return;
            }
            syncModeled(server, pos, front, p.layout(), modeled);
            BlockState current = level.getBlockState(pos);
            level.sendBlockUpdated(pos, current, current, Block.UPDATE_CLIENTS);
            for (Connector port : p.layout().connectors())
                level.invalidateCapabilities(portCell(pos, front, port));
            // Thaumaturge conduits derive their connection blockstate through neighbor shape
            // updates. Notify only loaded neighbors of essentia port faces once capabilities are
            // valid; UPDATE_KNOWN_SHAPE keeps this targeted and avoids cascading updates.
            for (NamedPort named : p.layout().ports()) {
                if (named.type() != PortType.ESSENTIA_IN && named.type() != PortType.ESSENTIA_OUT)
                    continue;
                Connector connector = named.connector();
                BlockPos cell = portCell(pos, front, connector);
                Direction face = connector.side().worldSide(front);
                BlockPos adjacent = cell.relative(face);
                if (!level.hasChunkAt(cell) || !level.hasChunkAt(adjacent)) continue;
                level.neighborShapeChanged(
                        face.getOpposite(),
                        level.getBlockState(cell),
                        adjacent,
                        cell,
                        Block.UPDATE_CLIENTS | Block.UPDATE_KNOWN_SHAPE,
                        1);
            }
        }

        @Override
        protected boolean hasAnalogOutputSignal(BlockState state) {
            return true;
        }

        @Override
        protected int getAnalogOutputSignal(BlockState state, Level level, BlockPos pos) {
            var drill = getEntity(level, pos, state);
            return drill == null ? 0 : drill.comparatorSignal();
        }

        @Override
        public BlockEntity newBlockEntity(BlockPos pos, BlockState state) {
            return new CustomDrillEntity(pos, state);
        }

        @Override
        public <T extends BlockEntity> BlockEntityTicker<T> getTicker(
                Level level, BlockState state, BlockEntityType<T> type) {
            return level.isClientSide
                    ? null
                    : createTickerHelper(
                            type, ModBlockEntities.CUSTOM_DRILL.get(), CustomDrillEntity::tick);
        }

        @Override
        protected boolean canBeReplaced(BlockState state, Fluid fluid) {
            return false;
        }

        @Override
        protected InteractionResult useWithoutItem(
                BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
            return interact(state, level, pos, player);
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
            return useContainer(state, level, pos, player, hand, hit);
        }

        @Override
        public BlockState playerWillDestroy(
                Level level, BlockPos pos, BlockState state, Player player) {
            if (player.isCreative() && getEntity(level, pos, state) != null)
                getEntity(level, pos, state).suppressKitDrop();
            return super.playerWillDestroy(level, pos, state, player);
        }

        @Override
        public void onRemove(
                BlockState state, Level level, BlockPos pos, BlockState next, boolean pushed) {
            if (!next.is(state.getBlock())
                    && level instanceof ServerLevel server
                    && level.getBlockEntity(pos) instanceof CustomDrillEntity e
                    && e.layout() != null) {
                removeParts(server, pos, state.getValue(FACING), e.layout());
                CustomDrillAppearance.playBreakEffects(server, pos, e.appearance());
                e.dropContents(server, pos);
            }
            super.onRemove(state, level, pos, next, pushed);
        }

        @Override
        public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
            var e = getEntity(level, pos, state);
            return e == null ? ItemStack.EMPTY : e.asKit();
        }

        @Override
        public ItemStack getCloneItemStack(
                BlockState state,
                HitResult target,
                LevelReader level,
                BlockPos pos,
                Player player) {
            return getCloneItemStack(level, pos, state);
        }
    }

    public static final class Part extends Block implements DryMachineHousing {
        public Part(Properties props) {
            super(props.dynamicShape());
            registerDefaultState(
                    stateDefinition
                            .any()
                            .setValue(FACING, Direction.NORTH)
                            .setValue(X, 0)
                            .setValue(Y, 0)
                            .setValue(Z, 0)
                            .setValue(MODELED, false));
        }

        @Override
        protected void createBlockStateDefinition(StateDefinition.Builder<Block, BlockState> b) {
            b.add(FACING, X, Y, Z, MODELED);
        }

        @Override
        protected RenderShape getRenderShape(BlockState state) {
            return state.getValue(MODELED) ? RenderShape.INVISIBLE : RenderShape.MODEL;
        }

        @Override
        protected VoxelShape getOcclusionShape(BlockState state, BlockGetter level, BlockPos pos) {
            return Shapes.empty();
        }

        @Override
        protected VoxelShape getShape(
                BlockState s, BlockGetter level, BlockPos pos, CollisionContext ctx) {
            return shapeForPart(s, level, pos);
        }

        @Override
        protected VoxelShape getCollisionShape(
                BlockState s, BlockGetter level, BlockPos pos, CollisionContext ctx) {
            return shapeForPart(s, level, pos);
        }

        @Override
        protected boolean canBeReplaced(BlockState state, Fluid fluid) {
            return false;
        }

        @Override
        protected InteractionResult useWithoutItem(
                BlockState state, Level level, BlockPos pos, Player player, BlockHitResult hit) {
            return interact(state, level, pos, player);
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
            return useContainer(state, level, pos, player, hand, hit);
        }

        @Override
        public BlockState playerWillDestroy(
                Level level, BlockPos pos, BlockState state, Player player) {
            if (player.isCreative() && getEntity(level, pos, state) != null)
                getEntity(level, pos, state).suppressKitDrop();
            return super.playerWillDestroy(level, pos, state, player);
        }

        @Override
        public void onRemove(
                BlockState state, Level level, BlockPos pos, BlockState next, boolean pushed) {
            if (!next.is(state.getBlock()) && level instanceof ServerLevel) {
                CustomDrillEntity e = getEntity(level, pos, state);
                if (e != null) level.destroyBlock(e.getBlockPos(), false);
            }
            super.onRemove(state, level, pos, next, pushed);
        }

        @Override
        public ItemStack getCloneItemStack(LevelReader level, BlockPos pos, BlockState state) {
            var e = getEntity(level, pos, state);
            return e == null ? ItemStack.EMPTY : e.asKit();
        }

        @Override
        public ItemStack getCloneItemStack(
                BlockState state,
                HitResult target,
                LevelReader level,
                BlockPos pos,
                Player player) {
            return getCloneItemStack(level, pos, state);
        }
    }

    public static final class Kit extends BlockItem {
        public Kit(Block block, Properties props) {
            super(block, props);
        }

        @Override
        protected BlockState getPlacementState(BlockPlaceContext ctx) {
            BlockState state = super.getPlacementState(ctx);
            ResourceLocation id = profileId(ctx.getItemInHand());
            if (state == null || id == null) return null;
            if (ctx.getLevel().isClientSide) return state; // Server owns the datapack.
            Profile p = CustomDrillProfiles.get(id);
            if (p != null && p.power().hasKinetic() && !CustomDrillKinetics.available()) {
                if (ctx.getPlayer() != null) {
                    ctx.getPlayer()
                            .displayClientMessage(
                                    Component.translatable(
                                            "message.ores_and_drills.custom_drill.kinetic_missing"),
                                    true);
                }
                return null;
            }
            if (p != null
                    && canBuild(
                            ctx.getLevel(),
                            ctx.getClickedPos(),
                            state.getValue(FACING),
                            p.layout())) return state.setValue(MODELED, p.appearance().modeled());
            if (ctx.getPlayer() != null) {
                ctx.getPlayer()
                        .displayClientMessage(
                                Component.translatable(
                                        p == null
                                                ? "message.ores_and_drills.custom_drill.missing"
                                                : "message.ores_and_drills.custom_drill.placement"),
                                true);
            }
            return null;
        }

        // Never allow item BlockEntityData to bypass checked server placement or restore output.
        @Override
        protected boolean updateCustomBlockEntityTag(
                BlockPos pos,
                Level level,
                @Nullable Player player,
                ItemStack stack,
                BlockState state) {
            return false;
        }
    }
}
