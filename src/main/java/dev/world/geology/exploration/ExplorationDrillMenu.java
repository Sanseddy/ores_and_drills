package dev.world.geology.exploration;

import dev.network.ExplorationReportPayload;
import dev.registry.ModBlocks;
import dev.registry.ModMenuTypes;
import dev.world.geology.lidar.LidarMap;
import dev.world.geology.lidar.LidarSync;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.network.PacketDistributor;

/** Exploration drill console: player inventory, live figures and the latest digital report. */
public final class ExplorationDrillMenu extends AbstractContainerMenu implements LidarSync.Source {
    public static final int BUTTON_START = 0;
    public static final int BUTTON_STOP = 1;

    public static final int DATA_ENERGY = 0;
    public static final int DATA_CAPACITY = 1;
    public static final int DATA_STATE = 2;
    public static final int DATA_TOP = 3;
    public static final int DATA_CURSOR = 4;
    public static final int DATA_BOTTOM = 5;
    public static final int DATA_LEVEL = 6;
    public static final int DATA_ANALYZER = 7;
    public static final int DATA_REASON = 8;
    public static final int DATA_STEP_PROGRESS = 9;
    public static final int DATA_STEP_TICKS = 10;
    public static final int DATA_COST = 11;
    public static final int DATA_HAS_HOLE = 12;
    public static final int DATA_HOLE_X = 13;
    public static final int DATA_HOLE_Y = 14;
    public static final int DATA_HOLE_Z = 15;
    public static final int DATA_REAR = 16;
    public static final int DATA_COUNT = 17;

    public static final int WIDTH = 260;
    public static final int HEIGHT = 231;
    public static final int INVENTORY_X = 50;
    public static final int INVENTORY_Y = 150;
    public static final int HOTBAR_Y = 208;

    private static final Component TITLE =
            Component.translatable("block.ores_and_drills.exploration_drill");

    private final ContainerLevelAccess access;
    private final ContainerData data;
    private final Inventory inventory;
    private PrecisionSurveyReport lastSentReport;
    private PrecisionSurveyReport clientReport;
    private final BlockPos pos;
    private final BlockPos hole;

    public ExplorationDrillMenu(
            int containerId, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        this(
                containerId,
                inventory,
                ContainerLevelAccess.NULL,
                new SimpleContainerData(DATA_COUNT),
                buffer.readBlockPos(),
                buffer.readBlockPos());
    }

    private ExplorationDrillMenu(
            int containerId,
            Inventory inventory,
            ContainerLevelAccess access,
            ContainerData data,
            BlockPos pos,
            BlockPos hole) {
        super(ModMenuTypes.EXPLORATION_DRILL.get(), containerId);
        this.access = access;
        this.inventory = inventory;
        this.data = data;
        this.pos = pos.immutable();
        this.hole = hole.immutable();
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 9; column++) {
                addSlot(
                        new Slot(
                                inventory,
                                column + row * 9 + 9,
                                INVENTORY_X + column * 18,
                                INVENTORY_Y + row * 18));
            }
        }
        for (int column = 0; column < 9; column++) {
            addSlot(new Slot(inventory, column, INVENTORY_X + column * 18, HOTBAR_Y));
        }
        addDataSlots(data);
    }

    public static void open(ServerPlayer player, ExplorationDrillBlockEntity drill) {
        BlockPos pos = drill.getBlockPos();
        BlockPos hole = drill.currentHole();
        player.openMenu(
                new SimpleMenuProvider(
                        (id, inventory, menuPlayer) ->
                                new ExplorationDrillMenu(
                                        id,
                                        inventory,
                                        ContainerLevelAccess.create(drill.getLevel(), pos),
                                        new DrillData(drill),
                                        pos,
                                        hole),
                        TITLE),
                buffer -> {
                    buffer.writeBlockPos(pos);
                    buffer.writeBlockPos(hole);
                });
    }

    public int value(int index) {
        return data.get(index);
    }

    /**
     * Current or last borehole, or its preview before starting; differs from the block on a Sable
     * body, whose block lies in a plot far from the ground it bores.
     */
    public BlockPos hole() {
        return hasBorehole()
                ? new BlockPos(value(DATA_HOLE_X), value(DATA_HOLE_Y), value(DATA_HOLE_Z))
                : hole;
    }

    public boolean hasBorehole() {
        return value(DATA_HAS_HOLE) != 0;
    }

    public Direction surveyRear() {
        return Direction.from2DDataValue(value(DATA_REAR));
    }

    public ExplorationDrillDiagnostic diagnostic() {
        return ExplorationDrillDiagnostic.byId(value(DATA_REASON));
    }

    @Override
    public BlockPos lidarOwner() {
        return pos;
    }

    @Override
    public LidarMap lidarMap(ServerPlayer player) {
        if (!stillValid(player)) {
            return null;
        }
        return access.evaluate(
                        (level, origin) ->
                                level.getBlockEntity(origin)
                                                instanceof ExplorationDrillBlockEntity drill
                                        ? drill.lidarMap()
                                        : null)
                .orElse(null);
    }

    public PrecisionSurveyReport report() {
        return data instanceof DrillData original ? original.drill().lastReport() : clientReport;
    }

    public void acceptReport(PrecisionSurveyReport report) {
        clientReport = report;
    }

    @Override
    public void broadcastChanges() {
        super.broadcastChanges();
        if (inventory.player instanceof ServerPlayer player
                && player.containerMenu == this
                && stillValid(player)) {
            PrecisionSurveyReport current = report();
            if (current != null && current != lastSentReport) {
                PacketDistributor.sendToPlayer(
                        player, new ExplorationReportPayload(containerId, pos, current));
                lastSentReport = current;
            }
        }
    }

    @Override
    public boolean clickMenuButton(Player player, int id) {
        if (player.isSpectator() || !player.mayBuild() || !stillValid(player)) {
            return false;
        }
        return Boolean.TRUE.equals(
                access.evaluate(
                        (level, pos) -> {
                            if (!(level.getBlockEntity(pos)
                                    instanceof ExplorationDrillBlockEntity drill)) {
                                return false;
                            }
                            if (id == BUTTON_START) {
                                return drill.start();
                            }
                            if (id == BUTTON_STOP) {
                                drill.stop();
                                return true;
                            }
                            return false;
                        },
                        false));
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        Slot slot = slots.get(index);
        if (!slot.hasItem()) {
            return ItemStack.EMPTY;
        }
        ItemStack stack = slot.getItem();
        ItemStack original = stack.copy();
        if (!(index < 27
                ? moveItemStackTo(stack, 27, 36, false)
                : moveItemStackTo(stack, 0, 27, false))) return ItemStack.EMPTY;
        if (stack.isEmpty()) {
            slot.setByPlayer(ItemStack.EMPTY);
        } else {
            slot.setChanged();
        }
        return original;
    }

    @Override
    public boolean stillValid(Player player) {
        return access.evaluate(
                (level, at) -> {
                    var state = level.getBlockState(at);
                    if (!ExplorationDrillBlock.usable(level, at, state)
                            || data instanceof DrillData original
                                    && level.getBlockEntity(at) != original.drill()) {
                        return false;
                    }
                    return state.getValue(ExplorationDrillBlock.BODY)
                            ? ModBlocks.EXPLORATION_STRUCTURE.isWithinInteractionDistance(
                                    player, at, state.getValue(ExplorationDrillBlock.FACING), 64.0D)
                            : player.distanceToSqr(
                                            at.getX() + 0.5D, at.getY() + 0.5D, at.getZ() + 0.5D)
                                    <= 64.0D;
                },
                true);
    }

    private record DrillData(ExplorationDrillBlockEntity drill) implements ContainerData {
        @Override
        public int get(int index) {
            return switch (index) {
                case DATA_ENERGY -> drill.energyStored();
                case DATA_CAPACITY -> drill.energyCapacity();
                case DATA_STATE -> drill.state();
                case DATA_TOP -> drill.topY();
                case DATA_CURSOR -> drill.cursorY();
                case DATA_BOTTOM -> drill.bottomLimit();
                case DATA_LEVEL -> drill.scannerLevel();
                case DATA_ANALYZER -> drill.analyzerLevel();
                case DATA_REASON -> drill.diagnostic().id();
                case DATA_STEP_PROGRESS -> drill.blockProgress();
                case DATA_STEP_TICKS -> drill.ticksPerBlock();
                case DATA_COST -> drill.energyPerTick();
                case DATA_HAS_HOLE -> drill.hasBorehole() ? 1 : 0;
                case DATA_HOLE_X -> drill.hole().getX();
                case DATA_HOLE_Y -> drill.hole().getY();
                case DATA_HOLE_Z -> drill.hole().getZ();
                case DATA_REAR -> drill.surveyRear().get2DDataValue();
                default -> 0;
            };
        }

        @Override
        public void set(int index, int value) {}

        @Override
        public int getCount() {
            return DATA_COUNT;
        }
    }
}
