package dev.drill.custom;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import dev.OresAndDrillsMod;
import dev.registry.ModMenuTypes;
import dev.world.item.DrillModuleItem;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerData;
import net.minecraft.world.inventory.SimpleContainerData;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.items.ItemStackHandler;
import net.neoforged.neoforge.items.SlotItemHandler;

/** Synchronized machine slots are separate from declarative client presentation. */
public final class CustomDrillLayoutMenu extends AbstractContainerMenu {
    private static final int TELEMETRY = 11;
    private static final int TANK_FIELDS = 3;
    private final CustomDrillEntity machine;
    private final BlockPos accessedCell;
    private final Opening opening;
    private final CustomDrillGuiLayout layout;
    private final ContainerData telemetry;
    private final SimpleContainer preview = new SimpleContainer(CustomDrillGuiLayout.MAX_PREVIEWS);
    private final ItemStackHandler resultStorage;
    private int shownOutputIndex;
    private final boolean singleOutput;
    private int machineSlots;
    private List<?> lastTargets;

    private record Opening(
            String raw,
            List<String> tanks,
            int modules,
            int heads,
            int outputs,
            Set<ResourceLocation> componentItems,
            List<String> componentTooltips) {
        static Opening read(RegistryFriendlyByteBuf buf) {
            String raw = buf.readUtf(CustomDrillGuiLayout.MAX_BYTES);
            int size = buf.readVarInt();
            if (size < 0 || size > CustomDrillGuiLayout.MAX_VISIBLE_TANKS)
                throw new IllegalArgumentException("Invalid tank count");
            var tanks = new ArrayList<String>(size);
            for (int i = 0; i < size; i++) tanks.add(buf.readUtf(48));
            int modules = buf.readVarInt();
            if (modules < 0 || modules > CustomDrillGuiLayout.MAX_MODULES)
                throw new IllegalArgumentException("Invalid module count");
            int heads = buf.readVarInt();
            if (heads < 0 || heads > CustomDrillGuiLayout.MAX_HEADS)
                throw new IllegalArgumentException("Invalid head slot count");
            int outputs = buf.readVarInt(), accepted = buf.readVarInt();
            if (outputs < 1
                    || outputs > CustomDrillGuiLayout.MAX_OUTPUTS
                    || accepted < 0
                    || accepted > 160)
                throw new IllegalArgumentException("Invalid machine inventory");
            Set<ResourceLocation> componentItems = new LinkedHashSet<>();
            for (int i = 0; i < accepted; i++) componentItems.add(buf.readResourceLocation());
            int tooltipCount = buf.readVarInt();
            if (tooltipCount < 0 || tooltipCount > 64)
                throw new IllegalArgumentException("Invalid component tooltip count");
            var tooltips = new ArrayList<String>(tooltipCount);
            for (int i = 0; i < tooltipCount; i++) tooltips.add(buf.readUtf(160));
            return new Opening(
                    raw,
                    List.copyOf(tanks),
                    modules,
                    heads,
                    outputs,
                    Set.copyOf(componentItems),
                    List.copyOf(tooltips));
        }

        void write(RegistryFriendlyByteBuf buf) {
            buf.writeUtf(raw, CustomDrillGuiLayout.MAX_BYTES);
            buf.writeVarInt(tanks.size());
            for (String id : tanks) buf.writeUtf(id, 48);
            buf.writeVarInt(modules);
            buf.writeVarInt(heads);
            buf.writeVarInt(outputs);
            buf.writeVarInt(componentItems.size());
            componentItems.forEach(buf::writeResourceLocation);
            buf.writeVarInt(componentTooltips.size());
            for (String line : componentTooltips) buf.writeUtf(line, 160);
        }

        int values() {
            return TELEMETRY + TANK_FIELDS * tanks.size();
        }
    }

    static boolean shouldUse(CustomDrillEntity drill) {
        var layout = drill.layout();
        return !drill.extension("gui").isEmpty()
                || drill.componentSlotCount() > 0
                || drill.tankIds().size() > 1
                || layout.energyCapacity() == 0
                || drill.debugOutput().getSlots() != CustomDrillDebugMenu.OUTPUT_SLOTS
                || layout.ports().stream()
                        .anyMatch(
                                port ->
                                        port.filter() != null
                                                || switch (port.type()) {
                                                    case ENERGY_IN ->
                                                            !port.id().equals("energy")
                                                                    || !port.connector()
                                                                            .equals(
                                                                                    layout
                                                                                            .energyIn());
                                                    case FLUID_IN ->
                                                            !port.id().equals("fluid")
                                                                    || !port.connector()
                                                                            .equals(
                                                                                    layout
                                                                                            .fluidIn())
                                                                    || port.capacity()
                                                                            != layout
                                                                                    .fluidCapacity();
                                                    case ITEMS_OUT ->
                                                            !port.id().equals("items")
                                                                    || !port.connector()
                                                                            .equals(
                                                                                    layout
                                                                                            .itemsOut());
                                                    case FLUID_OUT,
                                                                    CHEMICAL_IN,
                                                                    CHEMICAL_OUT,
                                                                    ESSENTIA_IN,
                                                                    ESSENTIA_OUT,
                                                                    MI_ENERGY_IN ->
                                                            true;
                                                });
    }

    static void open(ServerPlayer player, CustomDrillEntity drill, BlockPos access) {
        List<String> ids =
                drill.tankIds().stream().limit(CustomDrillGuiLayout.MAX_VISIBLE_TANKS).toList();
        int modules = Math.min(drill.moduleSlots(), CustomDrillGuiLayout.MAX_MODULES);
        int heads = Math.min(drill.headSlots(), CustomDrillGuiLayout.MAX_HEADS);
        int outputs = drill.debugOutput().getSlots();
        if (outputs < 1 || outputs > CustomDrillGuiLayout.MAX_OUTPUTS) return;
        JsonObject raw = drill.extension("gui");
        String text = raw.toString();
        try {
            if (text.getBytes(java.nio.charset.StandardCharsets.UTF_8).length
                    > CustomDrillGuiLayout.MAX_BYTES)
                throw new IllegalArgumentException("GUI definition is too large");
            CustomDrillGuiLayout.parse(raw, ids, modules, heads, outputs);
        } catch (RuntimeException e) {
            OresAndDrillsMod.LOGGER.warn(
                    "Custom drill {} GUI rejected; using generic screen: {}",
                    drill.profileId(),
                    e.getMessage());
            text = "{}";
        }
        Set<ResourceLocation> accepted = new LinkedHashSet<>();
        var profile = CustomDrillProfiles.get(drill.profileId());
        if (profile != null) {
            if (modules > 0) {
                for (var grade : DrillModuleItem.Grade.values())
                    accepted.add(
                            ResourceLocation.fromNamespaceAndPath(
                                    OresAndDrillsMod.MOD_ID, grade.id));
                accepted.addAll(profile.options().modules().overrides().keySet());
            }
            if (heads + modules > 0) {
                for (var def : profile.components().byKey().values())
                    if (def.mode() == CustomDrillComponents.InstallMode.SLOT)
                        accepted.add(def.item());
            }
        }
        accepted.removeIf(
                candidate ->
                        !drill.componentSlotAcceptsAny(
                                new ItemStack(BuiltInRegistries.ITEM.get(candidate))));
        Opening open =
                new Opening(
                        text,
                        ids,
                        modules,
                        heads,
                        outputs,
                        Set.copyOf(accepted),
                        List.copyOf(drill.componentTooltipLines()));
        player.openMenu(
                new SimpleMenuProvider(
                        (id, inv, viewer) ->
                                new CustomDrillLayoutMenu(id, inv, drill, access.immutable(), open),
                        Component.literal(drill.debugName())),
                open::write);
    }

    public CustomDrillLayoutMenu(int id, Inventory inv, RegistryFriendlyByteBuf buf) {
        this(id, inv, null, null, Opening.read(buf));
    }

    private CustomDrillLayoutMenu(
            int id, Inventory inv, CustomDrillEntity machine, BlockPos access, Opening opening) {
        super(ModMenuTypes.CUSTOM_DRILL_LAYOUT.get(), id);
        this.machine = machine;
        this.accessedCell = access;
        this.opening = opening;
        this.layout =
                CustomDrillGuiLayout.parse(
                        JsonParser.parseString(opening.raw()).getAsJsonObject(),
                        opening.tanks(),
                        opening.modules(),
                        opening.heads(),
                        opening.outputs());
        this.resultStorage =
                machine != null ? machine.debugOutput() : new ItemStackHandler(opening.outputs());
        var modules =
                machine != null
                        ? machine.modules()
                        : new ItemStackHandler(opening.modules()) {
                            @Override
                            public boolean isItemValid(int slot, ItemStack stack) {
                                return !stack.isEmpty()
                                        && opening.componentItems()
                                                .contains(
                                                        BuiltInRegistries.ITEM.getKey(
                                                                stack.getItem()));
                            }
                        };
        var heads =
                machine != null
                        ? machine.heads()
                        : new ItemStackHandler(opening.heads()) {
                            @Override
                            public boolean isItemValid(int slot, ItemStack stack) {
                                return !stack.isEmpty()
                                        && opening.componentItems()
                                                .contains(
                                                        BuiltInRegistries.ITEM.getKey(
                                                                stack.getItem()));
                            }
                        };
        this.singleOutput =
                layout.slots().stream()
                                .filter(s -> s.kind() == CustomDrillGuiLayout.SlotKind.OUTPUT)
                                .count()
                        == 1;
        for (var slot : layout.slots()) {
            switch (slot.kind()) {
                case OUTPUT -> addSlot(new OutputSlot(slot.index(), slot.x(), slot.y()));
                case PREVIEW -> addSlot(new PreviewSlot(preview, slot.index(), slot.x(), slot.y()));
                case MODULE -> addSlot(new ModuleSlot(modules, slot.index(), slot.x(), slot.y()));
                case HEAD -> addSlot(new ModuleSlot(heads, slot.index(), slot.x(), slot.y()));
            }
        }
        machineSlots = slots.size();

        for (int row = 0; row < 3; row++)
            for (int col = 0; col < 9; col++)
                addSlot(
                        new Slot(
                                inv,
                                9 + row * 9 + col,
                                layout.inventoryX() + col * 18,
                                layout.inventoryY() + row * 18));
        for (int col = 0; col < 9; col++)
            addSlot(new Slot(inv, col, layout.inventoryX() + col * 18, layout.inventoryY() + 58));

        telemetry =
                machine == null
                        ? new SimpleContainerData(opening.values())
                        : new ContainerData() {
                            @Override
                            public int getCount() {
                                return opening.values();
                            }

                            @Override
                            public void set(int index, int value) {}

                            @Override
                            public int get(int index) {
                                if (index < TELEMETRY) return machine.debugValue(index);
                                int tank = (index - TELEMETRY) / TANK_FIELDS;
                                String name = opening.tanks().get(tank);
                                return switch ((index - TELEMETRY) % TANK_FIELDS) {
                                    case 0 -> {
                                        var fluid = machine.fluidInTank(name);
                                        yield fluid.isEmpty()
                                                ? -1
                                                : BuiltInRegistries.FLUID.getId(fluid.getFluid());
                                    }
                                    case 1 -> machine.fluidAmount(name);
                                    default -> machine.fluidCapacity(name);
                                };
                            }
                        };
        addDataSlots(telemetry);
        refresh();
    }

    private final class OutputSlot extends SlotItemHandler {
        OutputSlot(int index, int x, int y) {
            super(resultStorage, index, x, y);
        }

        private int backing() {
            return singleOutput ? shownOutputIndex : index;
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return false;
        }

        @Override
        public boolean mayPickup(Player player) {
            return !resultStorage.extractItem(backing(), 1, true).isEmpty();
        }

        @Override
        public void initialize(ItemStack stack) {
            set(stack);
        }

        @Override
        public ItemStack getItem() {
            return resultStorage.getStackInSlot(backing());
        }

        @Override
        public void set(ItemStack item) {
            resultStorage.setStackInSlot(backing(), item);
        }

        @Override
        public ItemStack remove(int amount) {
            return resultStorage.extractItem(backing(), amount, false);
        }

        @Override
        public void setChanged() {
            if (machine != null) machine.setChanged();
        }
    }

    private static final class PreviewSlot extends Slot {
        PreviewSlot(SimpleContainer storage, int index, int x, int y) {
            super(storage, index, x, y);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return false;
        }

        @Override
        public boolean mayPickup(Player player) {
            return false;
        }
    }

    private static final class ModuleSlot extends SlotItemHandler {
        ModuleSlot(ItemStackHandler storage, int index, int x, int y) {
            super(storage, index, x, y);
        }

        @Override
        public int getMaxStackSize() {
            return 1;
        }

        @Override
        public int getMaxStackSize(ItemStack stack) {
            return 1;
        }
    }

    private void refresh() {
        if (machine == null) return;
        if (singleOutput && resultStorage.getStackInSlot(shownOutputIndex).isEmpty()) {
            for (int i = 0; i < resultStorage.getSlots(); i++)
                if (!resultStorage.getStackInSlot(i).isEmpty()) {
                    shownOutputIndex = i;
                    break;
                }
        }
        var targets = machine.previewTargets();
        if (targets == lastTargets) return;
        lastTargets = targets;
        var seen = new ArrayList<ItemStack>();
        for (var row : targets) {
            ItemStack item = row.target().result();
            if (item.isEmpty()
                    || seen.stream().anyMatch(x -> ItemStack.isSameItemSameComponents(x, item)))
                continue;
            seen.add(item.copyWithCount(1));
            if (seen.size() >= preview.getContainerSize()) break;
        }
        for (int i = 0; i < preview.getContainerSize(); i++)
            preview.setItem(i, i < seen.size() ? seen.get(i) : ItemStack.EMPTY);
    }

    @Override
    public void broadcastChanges() {
        refresh();
        super.broadcastChanges();
    }

    @Override
    public void broadcastFullState() {
        refresh();
        super.broadcastFullState();
    }

    @Override
    public void clicked(int id, int button, ClickType type, Player p) {
        if (id >= 0 && id < machineSlots && getSlot(id) instanceof PreviewSlot) return;
        super.clicked(id, button, type, p);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        if (index < 0 || index >= slots.size()) return ItemStack.EMPTY;
        Slot slot = getSlot(index);
        if (!slot.hasItem() || slot instanceof PreviewSlot || !slot.mayPickup(player))
            return ItemStack.EMPTY;
        ItemStack current = slot.getItem();
        ItemStack copy = current.copy();
        if (index < machineSlots) {
            ItemStack remaining = current.copy();
            if (!moveItemStackTo(remaining, machineSlots, slots.size(), true))
                return ItemStack.EMPTY;
            slot.remove(copy.getCount() - remaining.getCount());
            slot.onTake(player, copy.copyWithCount(copy.getCount() - remaining.getCount()));
            return copy;
        }
        if (opening.componentItems().contains(BuiltInRegistries.ITEM.getKey(current.getItem()))
                && moveItemStackTo(current, 0, machineSlots, false)) {
            if (current.isEmpty()) slot.setByPlayer(ItemStack.EMPTY);
            else slot.setChanged();
            return copy;
        }
        return ItemStack.EMPTY;
    }

    @Override
    public boolean stillValid(Player player) {
        if (machine == null) return true;
        var level = machine.getLevel();
        return level != null
                && player.level() == level
                && !machine.isRemoved()
                && level.hasChunkAt(accessedCell)
                && CustomDrillBlocks.getEntity(
                                level, accessedCell, level.getBlockState(accessedCell))
                        == machine
                && player.distanceToSqr(
                                accessedCell.getX() + .5,
                                accessedCell.getY() + .5,
                                accessedCell.getZ() + .5)
                        <= 64;
    }

    public CustomDrillGuiLayout layout() {
        return layout;
    }

    public List<String> componentTooltips() {
        return opening.componentTooltips();
    }

    public Component status() {
        String key = CustomDrillDebugMenu.stateName(value(CustomDrillDebugMenu.STATUS));
        String custom = layout.statusText().get(key);
        if (custom == null)
            return Component.translatable("message.ores_and_drills.custom_drill.reason." + key);
        return custom.startsWith("@")
                ? Component.translatable(custom.substring(1))
                : Component.literal(custom);
    }

    public int value(int index) {
        return telemetry.get(index);
    }

    private int tankBase(String binding) {
        int i = binding.startsWith("tank:") ? opening.tanks().indexOf(binding.substring(5)) : -1;
        return i < 0 ? -1 : TELEMETRY + i * TANK_FIELDS;
    }

    public int metric(String binding, boolean maximum) {
        switch (binding) {
            case "energy":
                return value(
                        maximum
                                ? CustomDrillDebugMenu.ENERGY_CAPACITY
                                : CustomDrillDebugMenu.ENERGY);
            case "progress":
                return value(maximum ? CustomDrillDebugMenu.CYCLE : CustomDrillDebugMenu.PROGRESS);
            case "productivity":
                return maximum ? 100 : value(CustomDrillDebugMenu.PRODUCTIVITY_CARRY);
            default:
                int slot = tankBase(binding);
                return slot < 0 ? 0 : value(slot + (maximum ? 2 : 1));
        }
    }

    public FluidStack tank(String binding) {
        int slot = tankBase(binding);
        if (slot < 0 || value(slot) < 0 || value(slot + 1) <= 0) return FluidStack.EMPTY;
        var fluid = BuiltInRegistries.FLUID.byId(value(slot));
        return fluid == null || fluid == Fluids.EMPTY
                ? FluidStack.EMPTY
                : new FluidStack(fluid, value(slot + 1));
    }
}
