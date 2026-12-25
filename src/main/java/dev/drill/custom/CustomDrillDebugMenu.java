package dev.drill.custom;

import dev.drill.custom.CustomDrillProfiles.Connector;
import dev.registry.ModMenuTypes;
import dev.util.ProgressMath;
import dev.world.block.DrillStructure;
import dev.world.block.entity.AbstractDrillBlockEntity;
import dev.world.block.entity.drill.OreScanner;
import dev.world.inventory.AbstractEnergyDrillMenu;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.items.ItemStackHandler;

/** Custom drill inventory and server-authoritative telemetry. */
public final class CustomDrillDebugMenu extends AbstractEnergyDrillMenu {
    static final int OUTPUT_SLOTS = 9; // persistent internal buffer, not the GUI slot count
    private static final int VISIBLE_OUTPUT = 1; // backing index used by the shared output Slot
    private static final String KEY = "gui.ores_and_drills.custom_drill_debug.";

    public static final int STATUS = 0;
    public static final int ENERGY = 1;
    public static final int ENERGY_CAPACITY = 2;
    public static final int ENERGY_COST = 3;
    public static final int FLUID_ID = 4;
    public static final int FLUID_AMOUNT = 5;
    public static final int FLUID_CAPACITY = 6;
    public static final int PROGRESS = 7;
    public static final int CYCLE = 8;
    public static final int PRODUCTIVITY = 9;
    public static final int PRODUCTIVITY_CARRY = 10;
    private static final int DATA_COUNT = 11;
    private static final List<String> STATES =
            List.of(
                    "unconfigured",
                    "missing",
                    "layout_changed",
                    "incomplete",
                    "fluid",
                    "output",
                    "energy",
                    "mining",
                    "ore_changed",
                    "no_ore",
                    "offline",
                    "byproduct",
                    "redstone",
                    "dimension",
                    "fuel",
                    "power_output",
                    "kinetic_missing",
                    "kinetic_overloaded",
                    "kinetic_stopped",
                    "kinetic_slow",
                    "chemical",
                    "essentia",
                    "vis",
                    "mi_energy");

    public record PortLine(Direction side, BlockPos local, BlockPos world) {
        private PortLine(RegistryFriendlyByteBuf buf) {
            this(buf.readEnum(Direction.class), buf.readBlockPos(), buf.readBlockPos());
        }

        private void write(RegistryFriendlyByteBuf buf) {
            buf.writeEnum(side);
            buf.writeBlockPos(local);
            buf.writeBlockPos(world);
        }

        private static PortLine from(BlockPos origin, Direction front, Connector p) {
            var cell = p.cell();
            return new PortLine(
                    p.side().worldSide(front),
                    new BlockPos(cell.x(), cell.y(), cell.z()),
                    CustomDrillBlocks.portCell(origin, front, p));
        }
    }

    /** Ports are fixed at placement, so only send their positions when the screen opens. */
    public record Identity(
            ResourceLocation profile,
            BlockPos origin,
            Direction facing,
            BlockPos dimensions,
            PortLine energyIn,
            PortLine fluidIn,
            PortLine itemsOut,
            List<String> componentTooltips) {
        private static Identity from(CustomDrillEntity drill) {
            var l = drill.layout();
            Direction facing = drill.getBlockState().getValue(CustomDrillBlocks.FACING);
            BlockPos pos = drill.getBlockPos();
            return new Identity(
                    drill.debugProfileId(),
                    pos,
                    facing,
                    new BlockPos(l.width(), l.height(), l.depth()),
                    PortLine.from(pos, facing, l.energyIn()),
                    l.fluidCapacity() == 0 ? null : PortLine.from(pos, facing, l.fluidIn()),
                    PortLine.from(pos, facing, l.itemsOut()),
                    drill.componentTooltipLines());
        }

        private static Identity read(RegistryFriendlyByteBuf buf) {
            Identity identity =
                    new Identity(
                            buf.readResourceLocation(),
                            buf.readBlockPos(),
                            buf.readEnum(Direction.class),
                            buf.readBlockPos(),
                            new PortLine(buf),
                            buf.readBoolean() ? new PortLine(buf) : null,
                            new PortLine(buf),
                            readComponentTooltips(buf));
            return identity;
        }

        private static List<String> readComponentTooltips(RegistryFriendlyByteBuf buf) {
            int count = buf.readVarInt();
            if (count < 0 || count > 64)
                throw new IllegalArgumentException("Invalid component tooltip count");
            var lines = new ArrayList<String>(count);
            for (int i = 0; i < count; i++) lines.add(buf.readUtf(160));
            return List.copyOf(lines);
        }

        private void write(RegistryFriendlyByteBuf buf) {
            buf.writeResourceLocation(profile);
            buf.writeBlockPos(origin);
            buf.writeEnum(facing);
            buf.writeBlockPos(dimensions);
            energyIn.write(buf);
            buf.writeBoolean(fluidIn != null);
            if (fluidIn != null) fluidIn.write(buf);
            itemsOut.write(buf);
            buf.writeVarInt(componentTooltips.size());
            for (String line : componentTooltips) buf.writeUtf(line, 160);
        }
    }

    private final CustomDrillEntity drill;
    private final BlockPos accessedCell;
    private final ContainerData data;
    private final Identity identity;
    private final SimpleContainer preview;
    private final OutputView output;
    private List<OreScanner.RectangularTarget> lastTargets;

    public CustomDrillDebugMenu(int id, Inventory inventory, RegistryFriendlyByteBuf buffer) {
        this(id, inventory, null, null, Identity.read(buffer), new SimpleContainerData(DATA_COUNT));
    }

    private static StockSlots layout(Identity identity) {
        return identity.fluidIn() == null ? ELECTRIC_I_SLOTS : ELECTRIC_II_SLOTS;
    }

    private CustomDrillDebugMenu(
            int id,
            Inventory inventory,
            CustomDrillEntity drill,
            BlockPos accessedCell,
            Identity identity,
            ContainerData data) {
        this(
                id,
                inventory,
                drill,
                accessedCell,
                identity,
                data,
                new SimpleContainer(layout(identity).previewCount()),
                new OutputView(drill));
    }

    private CustomDrillDebugMenu(
            int id,
            Inventory inventory,
            CustomDrillEntity drill,
            BlockPos accessedCell,
            Identity identity,
            ContainerData data,
            SimpleContainer preview,
            OutputView output) {
        super(
                ModMenuTypes.CUSTOM_DRILL_DEBUG.get(),
                id,
                inventory,
                output,
                preview,
                layout(identity));
        this.drill = drill;
        this.accessedCell = accessedCell;
        this.identity = identity;
        this.data = data;
        this.preview = preview;
        this.output = output;
        addDataSlots(data);
    }

    public boolean hasTankLayout() {
        return identity.fluidIn() != null;
    }

    static void open(ServerPlayer player, CustomDrillEntity drill, BlockPos accessedCell) {
        if (CustomDrillLayoutMenu.shouldUse(drill)) {
            CustomDrillLayoutMenu.open(player, drill, accessedCell);
            return;
        }
        Identity identity = Identity.from(drill);
        player.openMenu(
                new SimpleMenuProvider(
                        (id, inventory, viewer) ->
                                new CustomDrillDebugMenu(
                                        id,
                                        inventory,
                                        drill,
                                        accessedCell.immutable(),
                                        identity,
                                        new ContainerData() {
                                            @Override
                                            public int get(int index) {
                                                return drill.debugValue(index);
                                            }

                                            @Override
                                            public void set(int index, int value) {}

                                            @Override
                                            public int getCount() {
                                                return DATA_COUNT;
                                            }
                                        }),
                        Component.literal(drill.debugName())),
                identity::write);
    }

    static int stateId(String state) {
        return Math.max(0, STATES.indexOf(state));
    }

    public String state() {
        return stateName(value(STATUS));
    }

    static boolean isKnownState(String state) {
        return STATES.contains(state);
    }

    static String stateName(int value) {
        return value >= 0 && value < STATES.size() ? STATES.get(value) : STATES.getFirst();
    }

    public Identity identity() {
        return identity;
    }

    public int value(int index) {
        return data.get(index);
    }

    @Override
    public void broadcastChanges() {
        updateView();
        super.broadcastChanges();
    }

    @Override
    public void broadcastFullState() {
        updateView();
        super.broadcastFullState();
    }

    private void updateView() {
        if (drill == null) return;
        output.refresh();
        List<OreScanner.RectangularTarget> targets = drill.previewTargets();
        if (targets == lastTargets) return;
        lastTargets = targets;
        var seen = new ArrayList<ItemStack>(preview.getContainerSize());
        for (var hit : targets) {
            ItemStack item = hit.target().result();
            if (item.isEmpty()
                    || seen.stream().anyMatch(x -> ItemStack.isSameItemSameComponents(x, item)))
                continue;
            seen.add(item.copyWithCount(1));
            if (seen.size() == preview.getContainerSize()) break;
        }
        for (int i = 0; i < preview.getContainerSize(); i++) {
            preview.setItem(i, i < seen.size() ? seen.get(i) : ItemStack.EMPTY);
        }
    }

    @Override
    public void clicked(int id, int button, ClickType type, Player player) {
        // Preview entries never become real items, including creative clone.
        if (id > 0 && id <= preview.getContainerSize()) return;
        super.clicked(id, button, type, player);
    }

    /**
     * Present one stable extract-only slot, the same as a stock drill. The other stacks stay in the
     * existing buffer (and remain available to pipes). Advance only at sync boundaries, never
     * between Slot#getItem and Slot#remove or during a click.
     */
    private static final class OutputView extends SimpleContainer {
        private final CustomDrillEntity drill;
        private final ItemStackHandler handler;
        private int front;

        OutputView(CustomDrillEntity drill) {
            super(2);
            this.drill = drill;
            this.handler = drill == null ? null : drill.debugOutput();
        }

        void refresh() {
            if (handler == null || !handler.getStackInSlot(front).isEmpty()) return;
            for (int i = 0; i < handler.getSlots(); i++) {
                if (!handler.getStackInSlot(i).isEmpty()) {
                    front = i;
                    return;
                }
            }
        }

        @Override
        public ItemStack getItem(int slot) {
            return handler == null || slot != VISIBLE_OUTPUT
                    ? super.getItem(slot)
                    : handler.getStackInSlot(front);
        }

        @Override
        public ItemStack removeItem(int slot, int amount) {
            return handler == null || slot != VISIBLE_OUTPUT
                    ? super.removeItem(slot, amount)
                    : handler.extractItem(front, amount, false);
        }

        @Override
        public void setItem(int slot, ItemStack stack) {
            if (handler == null || slot != VISIBLE_OUTPUT) super.setItem(slot, stack);
            else handler.setStackInSlot(front, stack);
        }

        @Override
        public void setChanged() {
            super.setChanged();
            if (drill != null) drill.setChanged(); // partial shift-click may mutate a live stack
        }
    }

    @Override
    protected Block blockForValidation() {
        return dev.registry.ModBlocks.CUSTOM_DRILL.get();
    }

    @Override
    protected DrillStructure structureForValidation() {
        return null;
    } // custom stillValid below

    @Override
    public int getModuleSlotCount() {
        return 0;
    }

    @Override
    public boolean supportsProductivityModules() {
        return false;
    }

    @Override
    public boolean supportsTankContainerClick() {
        return false;
    }

    @Override
    public int getEnergyStored() {
        return value(ENERGY);
    }

    @Override
    public int getEnergyCapacity() {
        return value(ENERGY_CAPACITY);
    }

    @Override
    public int getEnergyProgressHeight(int size) {
        return ProgressMath.scaled(getEnergyStored(), getEnergyCapacity(), size);
    }

    @Override
    public int getMiningProgress() {
        return value(PROGRESS);
    }

    @Override
    public int getMiningDuration() {
        return value(CYCLE);
    }

    @Override
    public int getMiningProgressHeight(int size) {
        return ProgressMath.scaled(getMiningProgress(), getMiningDuration(), size);
    }

    @Override
    public int getMiningProgressWidth(int size) {
        return getMiningProgressHeight(size);
    }

    @Override
    public int getMiningProgressPercent() {
        return ProgressMath.percent(getMiningProgress(), getMiningDuration());
    }

    @Override
    public int getFluidAmount(int tank) {
        return tank == 0 ? value(FLUID_AMOUNT) : 0;
    }

    @Override
    public int getFluidCapacity(int tank) {
        return tank == 0 ? value(FLUID_CAPACITY) : 0;
    }

    @Override
    public int getFluidProgressHeight(int tank, int size) {
        return ProgressMath.scaled(getFluidAmount(tank), getFluidCapacity(tank), size);
    }

    @Override
    public int getProductivityPercent() {
        return value(PRODUCTIVITY);
    }

    @Override
    public int getProductivityProgressPercent() {
        return value(PRODUCTIVITY_CARRY);
    }

    @Override
    public int getProductivityProgressWidth(int size) {
        return ProgressMath.scaled(getProductivityProgressPercent(), 100, size);
    }

    // Bonus results are paid immediately when the productivity bar fills; nothing waits for a cycle
    // end.
    @Override
    public int getPendingBonusCycles() {
        return 0;
    }

    @Override
    public int getAnimationFrame() {
        return "mining".equals(state()) && getMiningDuration() > 0
                ? (getMiningProgress() / 2) % AbstractDrillBlockEntity.GUI_ANIMATION_FRAME_COUNT
                : 0;
    }

    @Override
    public FluidStack getFluidForRender(int tank) {
        int id = value(FLUID_ID);
        int amount = getFluidAmount(tank);
        var fluid = id < 0 ? null : BuiltInRegistries.FLUID.byId(id);
        return amount <= 0 || fluid == null || fluid == Fluids.EMPTY
                ? FluidStack.EMPTY
                : new FluidStack(fluid, amount);
    }

    public enum InfoRow {
        PROFILE,
        STATE,
        CYCLE,
        PRODUCTIVITY,
        ORIGIN,
        ENERGY_PORT,
        FLUID_PORT,
        ITEM_PORT,
        COMPONENTS
    }

    @Override
    public List<Component> getUiDiagnostics() {
        return java.util.Arrays.stream(InfoRow.values()).map(this::getUiDiagnostic).toList();
    }

    public Component getUiDiagnostic(InfoRow row) {
        return switch (row) {
            case PROFILE -> {
                var dims = identity.dimensions();
                yield line(
                        "identity",
                        identity.profile().toString(),
                        dims.getX(),
                        dims.getZ(),
                        dims.getY());
            }
            case STATE ->
                    line(
                            "state",
                            Component.translatable(
                                    "message.ores_and_drills.custom_drill.reason." + state()));
            case CYCLE -> line("cycle", getMiningProgress(), getMiningDuration());
            case PRODUCTIVITY ->
                    line(
                            "productivity",
                            getProductivityPercent(),
                            getProductivityProgressPercent());
            case ORIGIN -> line("origin", axes(identity.origin()), direction(identity.facing()));
            case ENERGY_PORT -> portLine("energy", identity.energyIn());
            case FLUID_PORT -> portLine("fluid", identity.fluidIn());
            case ITEM_PORT -> portLine("items", identity.itemsOut());
            case COMPONENTS ->
                    identity.componentTooltips().isEmpty()
                            ? line("components_none")
                            : line("components", String.join(" | ", identity.componentTooltips()));
        };
    }

    private static Component line(String key, Object... args) {
        return Component.translatable(KEY + key, args);
    }

    private static Component direction(Direction side) {
        return line("direction." + side.getName());
    }

    private static String axes(BlockPos p) {
        return p.getX() + ", " + p.getY() + ", " + p.getZ();
    }

    private static Component portLine(String kind, PortLine p) {
        Component type = line("port." + kind);
        return p == null
                ? line("port_disabled", type)
                : line("port_detail", type, direction(p.side()), axes(p.local()), axes(p.world()));
    }

    @Override
    public boolean stillValid(Player player) {
        if (drill == null) return true;
        var level = drill.getLevel();
        return level != null
                && player.level() == level
                && !drill.isRemoved()
                && level.hasChunkAt(accessedCell)
                && CustomDrillBlocks.getEntity(
                                level, accessedCell, level.getBlockState(accessedCell))
                        == drill
                && player.distanceToSqr(
                                accessedCell.getX() + .5,
                                accessedCell.getY() + .5,
                                accessedCell.getZ() + .5)
                        <= 64;
    }
}
