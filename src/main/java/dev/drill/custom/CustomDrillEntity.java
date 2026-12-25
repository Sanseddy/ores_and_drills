package dev.drill.custom;

import com.google.gson.JsonObject;
import dev.drill.custom.CustomDrillComponents.Definition;
import dev.drill.custom.CustomDrillComponents.Effects;
import dev.drill.custom.CustomDrillComponents.Resolution;
import dev.drill.custom.CustomDrillPower.ExtraSource;
import dev.drill.custom.CustomDrillPower.ExtraType;
import dev.drill.custom.CustomDrillPower.FluidSource;
import dev.drill.custom.CustomDrillPower.Kinetic;
import dev.drill.custom.CustomDrillPower.Settings;
import dev.drill.custom.CustomDrillProfiles.Layout;
import dev.drill.custom.CustomDrillProfiles.Profile;
import dev.drill.custom.CustomDrillRuntime.NamedPort;
import dev.drill.custom.CustomDrillRuntime.PortType;
import dev.drill.custom.CustomDrillRuntime.Unit;
import dev.recipe.DrillMiningFluid;
import dev.recipe.DrillMiningInput;
import dev.recipe.DrillMiningRecipe;
import dev.recipe.DrillMiningRecipes;
import dev.registry.ModBlockEntities;
import dev.registry.ModBlocks;
import dev.world.block.entity.drill.DrillModuleMath;
import dev.world.block.entity.drill.OreScanner;
import dev.world.block.entity.drill.ProductivityBonus;
import dev.world.level.levelgen.OreDepositData;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.StringTag;
import net.minecraft.nbt.Tag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.ItemInteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.CustomData;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.energy.IEnergyStorage;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.fluids.FluidUtil;
import net.neoforged.neoforge.fluids.capability.IFluidHandler;
import net.neoforged.neoforge.fluids.capability.templates.FluidTank;
import net.neoforged.neoforge.items.IItemHandler;
import net.neoforged.neoforge.items.ItemHandlerHelper;
import net.neoforged.neoforge.items.ItemStackHandler;
import software.bernie.geckolib.animatable.GeoBlockEntity;
import software.bernie.geckolib.animatable.instance.AnimatableInstanceCache;
import software.bernie.geckolib.animation.AnimatableManager;
import software.bernie.geckolib.util.GeckoLibUtil;

public final class CustomDrillEntity extends BlockEntity implements GeoBlockEntity {
    private static final int SCAN_INTERVAL = 20;
    private static final int LEGACY_PRODUCTIVITY_BAR = 100;
    private ResourceLocation profileId;
    private String profileName = "";
    private Layout layout;
    private final Map<String, FluidTank> tanks = new LinkedHashMap<>();
    private final Map<String, IFluidHandler> tankPorts = new LinkedHashMap<>();
    private final Map<String, CustomDrillExternal.Tank> externalTanks = new LinkedHashMap<>();
    private final Map<String, ItemStackHandler> outputs = new LinkedHashMap<>();
    private final Map<String, IItemHandler> outputPorts = new LinkedHashMap<>();
    private final Map<String, Integer> exportSlots = new LinkedHashMap<>();
    private ItemStackHandler componentItems = new ItemStackHandler(0);
    private ItemStackHandler modulesView = new ItemStackHandler(0);
    private ItemStackHandler headsView = new ItemStackHandler(0);
    private final Map<String, Integer> directComponents = new LinkedHashMap<>();
    private final Map<String, Integer> fluidPowerRemainders = new LinkedHashMap<>();
    private Resolution resolution = Resolution.EMPTY;
    private CustomDrillAppearance baseAppearance = CustomDrillAppearance.empty();
    private CustomDrillAppearance appearance = CustomDrillAppearance.empty();
    private String resolvedVisualSignature = "";
    private boolean componentsDirty = true;
    private boolean syncDirty;
    private boolean modeledDirty;
    private float kineticStressSu;
    private double syncedKineticShaftPx;
    private List<String> syncedComponentTooltips = List.of();
    private boolean clientEverWorkedAnimations;
    private final AnimatableInstanceCache animationCache = GeckoLibUtil.createInstanceCache(this);
    private Map<String, JsonObject> syncedExtensions = Map.of();
    private int comparator = -1;
    private int cachedOutputSignal;
    private boolean outputComparatorDirty = true;
    private int effectiveEnergyCost;
    private int effectiveProductivity;
    private int progressCarry;
    private int stored;
    private boolean cycleRestorePending;
    private boolean cycleRestoreHasTarget;
    @Nullable private BlockPos cycleRestorePosition;
    private String cycleRestoreBlock = "";
    private String cycleRestoreSource = "";
    private final ProductivityBonus productivity = new ProductivityBonus(0);
    private boolean noKitDrop;
    private int progress;
    private long nextScan;
    private List<OreScanner.RectangularTarget> targets = List.of();
    private Profile lastProfile;
    private Candidate current;
    private String reason = "unconfigured";

    private record Candidate(
            OreScanner.Target target,
            BlockState block,
            BlockState source,
            DrillMiningRecipe recipe,
            DrillMiningFluid fluid) {}

    private final IEnergyStorage energyPort =
            new IEnergyStorage() {
                @Override
                public int receiveEnergy(int maxReceive, boolean simulate) {
                    if (!canReceive() || maxReceive <= 0) return 0;
                    int amount = Math.min(maxReceive, getMaxEnergyStored() - stored);
                    if (!simulate && amount > 0) {
                        stored += amount;
                        setChanged();
                    }
                    return amount;
                }

                @Override
                public int extractEnergy(int amount, boolean simulate) {
                    return 0;
                }

                @Override
                public int getEnergyStored() {
                    return stored;
                }

                @Override
                public int getMaxEnergyStored() {
                    return layout == null ? 0 : layout.energyCapacity();
                }

                @Override
                public boolean canExtract() {
                    return false;
                }

                @Override
                public boolean canReceive() {
                    return !isRemoved() && liveProfile() != null;
                }
            };

    public CustomDrillEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.CUSTOM_DRILL.get(), pos, state);
    }

    @Nullable
    public Layout layout() {
        return layout;
    }

    @Nullable
    public ResourceLocation profileId() {
        return profileId;
    }

    public JsonObject extension(String key) {
        Profile p = level != null && !level.isClientSide ? liveProfile() : null;
        if (p != null) return p.extension(key);
        JsonObject source = syncedExtensions.get(key);
        return source == null ? new JsonObject() : source.deepCopy();
    }

    public String workState() {
        return reason;
    }

    public boolean working() {
        return reason.equals("mining");
    }

    public CustomDrillAppearance appearance() {
        return appearance;
    }

    public CustomDrillAppearance baseAppearance() {
        return baseAppearance;
    }

    @Nullable private CustomDrillAppearance renderAppearance;

    public CustomDrillAppearance effectiveRenderAppearance() {
        return renderAppearance == null ? appearance : renderAppearance;
    }

    public void setRenderAppearance(@Nullable CustomDrillAppearance appearance) {
        this.renderAppearance = appearance;
    }

    public Resolution componentResolution() {
        return resolution;
    }

    public List<String> componentTooltipLines() {
        return resolution.tooltips();
    }

    public List<String> syncedComponentTooltips() {
        return syncedComponentTooltips;
    }

    public Map<String, Integer> directComponents() {
        return Map.copyOf(directComponents);
    }

    public double kineticShaftLengthPx() {
        return syncedKineticShaftPx;
    }

    public float kineticStressSU() {
        return kineticStressSu;
    }

    /** Client-only animation latch so the stop cycle plays only after this machine worked. */
    public boolean animationEverWorked() {
        return clientEverWorkedAnimations;
    }

    public void noteWorkingAnimation() {
        clientEverWorkedAnimations = true;
    }

    @Override
    public AnimatableInstanceCache getAnimatableInstanceCache() {
        return animationCache;
    }

    @Override
    public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        CustomDrillAppearance.registerAnimations(this, controllers);
    }

    public IEnergyStorage energyInput() {
        return energyPort;
    }

    @Nullable
    public IFluidHandler fluidInput() {
        NamedPort primary = layout == null ? null : layout.primaryFluidInput();
        return primary == null ? null : tankPorts.get(primary.id());
    }

    public IItemHandler outputItems() {
        return outputPorts.get(layout.primaryItemOutput().id());
    }

    @Nullable
    public IFluidHandler fluidAt(BlockState state, @Nullable Direction side) {
        if (layout == null) return null;
        for (NamedPort port : layout.ports())
            if (port.fluid() && CustomDrillBlocks.atPort(state, port.connector(), side))
                return tankPorts.get(port.id());
        return null;
    }

    @Nullable
    public IItemHandler itemsAt(BlockState state, @Nullable Direction side) {
        if (layout == null) return null;
        for (NamedPort port : layout.ports())
            if (port.type() == PortType.ITEMS_OUT
                    && CustomDrillBlocks.atPort(state, port.connector(), side))
                return outputPorts.get(port.id());
        return null;
    }

    @Nullable
    public IEnergyStorage energyAt(BlockState state, @Nullable Direction side) {
        if (layout == null || layout.energyCapacity() == 0) return null;
        for (NamedPort port : layout.ports())
            if (port.type() == PortType.ENERGY_IN
                    && CustomDrillBlocks.atPort(state, port.connector(), side)) return energyPort;
        return null;
    }

    public List<String> tankIds() {
        return List.copyOf(tanks.keySet());
    }

    public FluidStack fluidInTank(String id) {
        FluidTank tank = tanks.get(id);
        return tank == null ? FluidStack.EMPTY : tank.getFluid().copy();
    }

    public int fluidAmount(String id) {
        FluidTank tank = tanks.get(id);
        return tank == null ? 0 : tank.getFluidAmount();
    }

    public int fluidCapacity(String id) {
        FluidTank tank = tanks.get(id);
        return tank == null ? 0 : tank.getCapacity();
    }

    public ItemStackHandler modules() {
        return modulesView;
    }

    public ItemStackHandler heads() {
        return headsView;
    }

    public int moduleSlots() {
        return layout == null ? 0 : layout.moduleSlots();
    }

    public int headSlots() {
        return layout == null ? 0 : layout.headSlots();
    }

    public int componentSlotCount() {
        return layout == null ? 0 : layout.moduleSlots() + layout.headSlots();
    }

    public boolean componentSlotAcceptsAny(ItemStack stack) {
        for (int slot = 0; slot < componentItems.getSlots(); slot++)
            if (componentItems.isItemValid(slot, stack)) return true;
        return false;
    }

    public List<String> outputIds() {
        return List.copyOf(outputs.keySet());
    }

    @Nullable
    public ItemStackHandler outputBuffer(String id) {
        return outputs.get(id);
    }

    void install(Profile profile) {
        profileId = profile.id();
        profileName = profile.name();
        layout = profile.layout();
        syncedExtensions = profile.extensions();
        baseAppearance = profile.appearance();
        appearance = baseAppearance;
        resolvedVisualSignature = appearance.visualSignature();
        directComponents.clear();
        fluidPowerRemainders.clear();
        resolution = Resolution.EMPTY;
        componentsDirty = true;
        resetStorage();
        setChanged();
    }

    private void resetStorage() {
        tanks.clear();
        tankPorts.clear();
        externalTanks.clear();
        outputs.clear();
        outputComparatorDirty = true;
        outputPorts.clear();
        exportSlots.clear();
        componentItems =
                new ItemStackHandler(componentSlotCount()) {
                    @Override
                    public boolean isItemValid(int slot, ItemStack stack) {
                        Profile p = liveProfile();
                        return p != null
                                && CustomDrillComponents.canInstallSlot(
                                        p,
                                        slot,
                                        stack,
                                        componentItems,
                                        directComponents,
                                        level,
                                        worldPosition);
                    }

                    @Override
                    public int getSlotLimit(int slot) {
                        return 1;
                    }

                    @Override
                    protected void onContentsChanged(int slot) {
                        componentsDirty = true;
                        setChanged();
                        Profile p = liveProfile();
                        if (p != null
                                && level instanceof ServerLevel server
                                && !isRemoved()
                                && !server.isClientSide) {
                            refreshComponents(server, p, worldPosition);
                        }
                    }
                };
        headsView = new ComponentView(0, headSlots());
        modulesView = new ComponentView(headSlots(), moduleSlots());
        if (layout == null) return;
        for (NamedPort port : layout.ports()) {
            if (port.fluid()) {
                FluidTank tank =
                        new FluidTank(
                                port.capacity(),
                                stack -> port.filter() == null || port.filter().matches(stack)) {
                            @Override
                            protected void onContentsChanged() {
                                setChanged();
                            }
                        };
                tanks.put(port.id(), tank);
                tankPorts.put(port.id(), wrapTank(port, tank));
            } else if (port.type() == PortType.ITEMS_OUT) {
                ItemStackHandler buffer =
                        new ItemStackHandler(port.capacity()) {
                            @Override
                            public boolean isItemValid(int slot, ItemStack stack) {
                                return port.filter() == null || port.filter().matches(stack);
                            }

                            @Override
                            protected void onContentsChanged(int slot) {
                                outputComparatorDirty = true;
                                setChanged();
                            }
                        };
                outputs.put(port.id(), buffer);
                outputPorts.put(port.id(), wrapItems(buffer));
            } else if (port.type().externalStorage()) {
                externalTanks.put(
                        port.id(),
                        CustomDrillExternal.create(
                                port,
                                () -> level == null ? null : level.registryAccess(),
                                this::setChanged));
            }
        }
    }

    @Nullable
    public Object externalCapabilityAt(
            BlockState state, @Nullable Direction side, CustomDrillExternal.Kind kind) {
        if (layout == null) return null;
        for (NamedPort port : layout.ports()) {
            if (CustomDrillExternal.kind(port.type()) == kind
                    && CustomDrillBlocks.atPort(state, port.connector(), side)) {
                var tank = externalTanks.get(port.id());
                return tank == null ? null : tank.capabilityView();
            }
        }
        return null;
    }

    /** Legacy module/head handler views mapped onto one authoritative component inventory. */
    private final class ComponentView extends ItemStackHandler {
        private final int offset;
        private final int count;

        ComponentView(int offset, int count) {
            super(count);
            this.offset = offset;
            this.count = count;
        }

        private int map(int slot) {
            if (slot < 0 || slot >= count)
                throw new IndexOutOfBoundsException("Component slot " + slot);
            return offset + slot;
        }

        @Override
        public int getSlots() {
            return count;
        }

        @Override
        public ItemStack getStackInSlot(int slot) {
            return componentItems.getStackInSlot(map(slot));
        }

        @Override
        public void setStackInSlot(int slot, ItemStack stack) {
            componentItems.setStackInSlot(map(slot), stack);
        }

        @Override
        public boolean isItemValid(int slot, ItemStack stack) {
            return componentItems.isItemValid(map(slot), stack);
        }

        @Override
        public int getSlotLimit(int slot) {
            return 1;
        }

        @Override
        public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
            return componentItems.insertItem(map(slot), stack, simulate);
        }

        @Override
        public ItemStack extractItem(int slot, int amount, boolean simulate) {
            return componentItems.extractItem(map(slot), amount, simulate);
        }

        @Override
        public CompoundTag serializeNBT(HolderLookup.Provider access) {
            ItemStackHandler copy = new ItemStackHandler(count);
            for (int i = 0; i < count; i++) copy.setStackInSlot(i, getStackInSlot(i).copy());
            return copy.serializeNBT(access);
        }

        @Override
        public void deserializeNBT(HolderLookup.Provider access, CompoundTag tag) {
            ItemStackHandler copy = new ItemStackHandler(count);
            copy.deserializeNBT(access, tag);
            for (int i = 0; i < count; i++) setStackInSlot(i, copy.getStackInSlot(i));
        }
    }

    void refreshComponents(Level currentLevel, Profile p, BlockPos pos) {
        Resolution next =
                CustomDrillComponents.resolve(
                        p, componentItems, directComponents, currentLevel, pos);
        boolean baseChanged = resolvedBase != p.appearance();
        boolean visualChanged =
                baseChanged || !next.visualSignature().equals(resolvedVisualSignature);
        boolean tooltipsChanged = !next.tooltips().equals(syncedComponentTooltips);
        boolean activeChanged = !next.activeKeys().equals(resolution.activeKeys());
        resolution = next;
        resolvedBase = p.appearance();
        componentsDirty = false;
        if (visualChanged) {
            appearance = next.appearance();
            resolvedVisualSignature = next.visualSignature();
            modeledDirty = true;
            syncDirty = true;
        }
        if (tooltipsChanged) {
            syncedComponentTooltips = next.tooltips();
            syncDirty = true;
        }
        if (activeChanged) syncDirty = true;
        if (currentLevel instanceof ServerLevel server && !server.isClientSide) {
            syncedKineticShaftPx =
                    p.power().hasKinetic() ? p.power().kinetic().shaftLengthPx() : 0.0D;
            float nextStress = kineticStress(p.power(), next.effects());
            if (Float.compare(nextStress, kineticStressSu) != 0) {
                kineticStressSu = nextStress;
                if (p.power().hasKinetic()) {
                    Direction front = getBlockState().getValue(CustomDrillBlocks.FACING);
                    BlockPos port =
                            CustomDrillBlocks.portCell(pos, front, p.power().kinetic().port());
                    CustomDrillKinetics.updateStress(server, port, kineticStressSu);
                }
            }
        }
    }

    private static float kineticStress(Settings power, Effects effects) {
        if (!power.hasKinetic()) return 0.0F;
        int percent = Math.clamp(100 + effects.kineticLoad(), 10, 400);
        double stress = power.kinetic().loadSu() * percent / 100.0D;
        return (float) Math.max(0.01D, stress);
    }

    void publishComponentSync(ServerLevel level, Profile p) {
        syncModeledIfNeeded(level, p);
        if (syncDirty) {
            syncDirty = false;
            BlockState state = getBlockState();
            level.sendBlockUpdated(
                    worldPosition,
                    state,
                    state,
                    net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
        }
    }

    void syncModeledIfNeeded(ServerLevel level, Profile p) {
        if (!modeledDirty) return;
        modeledDirty = false;
        Direction front = getBlockState().getValue(CustomDrillBlocks.FACING);
        CustomDrillBlocks.syncModeled(level, worldPosition, front, layout, appearance.modeled());
    }

    private CustomDrillAppearance resolvedBase;

    boolean applyDirectComponent(ItemStack stack, Player player) {
        Profile p = liveProfile();
        if (p == null || !(level instanceof ServerLevel server)) return false;
        Definition def = CustomDrillComponents.applyDefinition(p, stack);
        if (def == null)
            throw new IllegalArgumentException("Stack is not a direct component of this profile");
        if (!CustomDrillComponents.canApplyDirect(
                p, def, componentItems, directComponents, server, worldPosition)) {
            player.displayClientMessage(
                    Component.translatable(
                            "message.ores_and_drills.custom_drill.component.incompatible"),
                    true);
            return false;
        }
        directComponents.put(def.key(), directComponents.getOrDefault(def.key(), 0) + 1);
        stack.consume(1, player);
        componentsDirty = true;
        refreshComponents(server, p, worldPosition);
        syncModeledIfNeeded(server, p);
        syncDirty = true;
        BlockState state = getBlockState();
        server.sendBlockUpdated(
                worldPosition, state, state, net.minecraft.world.level.block.Block.UPDATE_CLIENTS);
        setChanged();
        player.displayClientMessage(
                Component.translatable(
                        "message.ores_and_drills.custom_drill.component.applied",
                        new ItemStack(BuiltInRegistries.ITEM.get(def.item())).getHoverName()),
                true);
        return true;
    }

    ItemInteractionResult tryDirectComponent(ItemStack stack, Player player) {
        Profile p = liveProfile();
        if (p == null || stack.isEmpty())
            return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        Definition def = CustomDrillComponents.applyDefinition(p, stack);
        if (def == null) return ItemInteractionResult.PASS_TO_DEFAULT_BLOCK_INTERACTION;
        if (!(level instanceof ServerLevel)) return ItemInteractionResult.SUCCESS;
        if (!player.mayBuild()) return ItemInteractionResult.FAIL;
        return applyDirectComponent(stack, player)
                ? ItemInteractionResult.CONSUME
                : ItemInteractionResult.CONSUME_PARTIAL;
    }

    private IFluidHandler wrapTank(NamedPort port, FluidTank tank) {
        boolean input = port.type() == PortType.FLUID_IN;
        return new IFluidHandler() {
            @Override
            public int getTanks() {
                return 1;
            }

            @Override
            public FluidStack getFluidInTank(int index) {
                return index == 0 ? tank.getFluid().copy() : FluidStack.EMPTY;
            }

            @Override
            public int getTankCapacity(int index) {
                return index == 0 ? tank.getCapacity() : 0;
            }

            @Override
            public boolean isFluidValid(int index, FluidStack stack) {
                return index == 0
                        && input
                        && !isRemoved()
                        && liveProfile() != null
                        && tank.isFluidValid(stack);
            }

            @Override
            public int fill(FluidStack stack, FluidAction action) {
                return isFluidValid(0, stack) ? tank.fill(stack, action) : 0;
            }

            @Override
            public FluidStack drain(FluidStack stack, FluidAction action) {
                return input || isRemoved() ? FluidStack.EMPTY : tank.drain(stack, action);
            }

            @Override
            public FluidStack drain(int amount, FluidAction action) {
                return input || isRemoved() ? FluidStack.EMPTY : tank.drain(amount, action);
            }
        };
    }

    private IItemHandler wrapItems(ItemStackHandler buffer) {
        return new IItemHandler() {
            @Override
            public int getSlots() {
                return buffer.getSlots();
            }

            @Override
            public ItemStack getStackInSlot(int slot) {
                return isRemoved() ? ItemStack.EMPTY : buffer.getStackInSlot(slot).copy();
            }

            @Override
            public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
                return stack;
            }

            @Override
            public ItemStack extractItem(int slot, int amount, boolean simulate) {
                return isRemoved() ? ItemStack.EMPTY : buffer.extractItem(slot, amount, simulate);
            }

            @Override
            public int getSlotLimit(int slot) {
                return buffer.getSlotLimit(slot);
            }

            @Override
            public boolean isItemValid(int slot, ItemStack stack) {
                return false;
            }
        };
    }

    @Nullable
    private Profile liveProfile() {
        Profile p = CustomDrillProfiles.get(profileId);
        return p != null && p.layout().equals(layout) ? p : null;
    }

    public static void tick(Level level, BlockPos pos, BlockState state, CustomDrillEntity drill) {
        if (!(level instanceof ServerLevel server) || !state.is(ModBlocks.CUSTOM_DRILL.get()))
            return;
        boolean wasWorking = drill.working();
        Profile previous = drill.lastProfile;
        String oldReason = drill.reason;
        drill.work(server, state.getValue(CustomDrillBlocks.FACING));
        CustomDrillExternal.tick(server, drill);
        if (drill.lastProfile != null) drill.publishComponentSync(server, drill.lastProfile);
        boolean working = drill.working();
        CustomDrillAppearance.playWorkEffects(server, pos, drill.appearance, wasWorking, working);
        if (!oldReason.equals(drill.reason) || previous != drill.lastProfile) {
            BlockState current = drill.getBlockState();
            server.sendBlockUpdated(pos, current, current, Block.UPDATE_CLIENTS);
        }
        int signal = drill.comparatorSignal();
        if (signal != drill.comparator) {
            drill.comparator = signal;
            server.updateNeighbourForOutputSignal(pos, state.getBlock());
        }
    }

    public int comparatorSignal() {
        Profile p = liveProfile();
        if (p == null) return 0;
        return switch (p.options().redstone().comparator()) {
            case ENERGY -> analog(stored, layout.energyCapacity());
            case PROGRESS -> analog(progress, p.cycleTicks());
            case WORKING -> working() ? 15 : 0;
            case FLUID ->
                    analog(
                            tanks.values().stream().mapToInt(FluidTank::getFluidAmount).sum(),
                            tanks.values().stream().mapToInt(FluidTank::getCapacity).sum());
            case OUTPUT -> outputsFullness();
        };
    }

    private int outputsFullness() {
        if (!outputComparatorDirty) return cachedOutputSignal;
        double fullness = 0;
        int slots = 0;
        for (var buffer : outputs.values()) {
            for (int i = 0; i < buffer.getSlots(); i++) {
                ItemStack stack = buffer.getStackInSlot(i);
                if (!stack.isEmpty())
                    fullness += (double) stack.getCount() / stack.getMaxStackSize();
            }
            slots += buffer.getSlots();
        }
        cachedOutputSignal =
                slots == 0 || fullness <= 0 ? 0 : Math.min(15, 1 + (int) (14 * fullness / slots));
        outputComparatorDirty = false;
        return cachedOutputSignal;
    }

    private static int analog(int value, int capacity) {
        return value <= 0 || capacity <= 0 ? 0 : Math.min(15, 1 + (int) (14L * value / capacity));
    }

    private void work(ServerLevel level, Direction front) {
        Profile p = liveProfile();
        if (p == null) {
            reason = CustomDrillProfiles.get(profileId) == null ? "missing" : "layout_changed";
            clearCycle();
            lastProfile = null;
            targets = List.of();
            return;
        }
        long now = level.getGameTime();
        if (lastProfile != p) {
            Profile old = lastProfile;
            lastProfile = p;
            syncedExtensions = p.extensions();
            baseAppearance = p.appearance();
            componentsDirty = true;
            if (old != null && old.cycleTicks() != p.cycleTicks()) clearCycle();
            if (old == null
                    || old.scanDepth() != p.scanDepth()
                    || old.margin() != p.margin()
                    || !old.tier().equals(p.tier())
                    || !old.options().conditions().equals(p.options().conditions())) {
                nextScan = now;
                targets = List.of();
            }
            setChanged();
        }
        if (componentsDirty) refreshComponents(level, p, worldPosition);
        if (now % 8 == 0) export(level, front);
        if (!p.options().conditions().allowsDimension(level.dimension().location())) {
            reason = "dimension";
            clearCycle();
            targets = List.of();
            return;
        }
        if (now >= nextScan) {
            nextScan = now + SCAN_INTERVAL;
            if (!CustomDrillBlocks.complete(level, worldPosition, front, layout)) {
                reason = "incomplete";
                targets = List.of();
                clearCycle();
                return;
            }
            targets =
                    OreScanner.scanRectangular(
                            level,
                            worldPosition,
                            front,
                            layout.width(),
                            layout.depth(),
                            p.margin(),
                            p.scanDepth(),
                            p.tier());
        }
        validateRestoredCycle(level, p);

        Resolution resolved = resolution;
        Effects effects = resolved.effects();
        effectiveProductivity =
                Math.clamp(p.productivityPercent() + effects.productivity(), 0, 400);
        effectiveEnergyCost =
                p.power().fe()
                        ? DrillModuleMath.energyCost(p.energyPerTick(), effects.energy())
                        : 0;
        var mode = p.options().redstone().mode();
        if (mode != CustomDrillRuntime.RedstoneMode.IGNORE
                && level.hasNeighborSignal(worldPosition)
                        != (mode == CustomDrillRuntime.RedstoneMode.HIGH)) {
            reason = "redstone";
            return;
        }
        if (current != null && !isCurrent(level, p, current)) clearCycle();
        if (current == null) current = select(level, p, 1);
        if (current == null) return;
        if (!byproductsFit(p)) {
            reason = "byproduct";
            return;
        }
        if (outputFor(current.target().result(), current.target().maxCount(), 1) == null) {
            reason = "output";
            return;
        }

        int depth = worldPosition.getY() - current.target().pos().getY();
        Settings power = p.power();
        Kinetic kinetic = power.kinetic();
        CustomDrillKinetics.Reading kineticReading = null;
        boolean kineticAvailable = false;
        String kineticFailure = null;
        if (kinetic != null) {
            BlockPos port = CustomDrillBlocks.portCell(worldPosition, front, kinetic.port());
            kineticReading = CustomDrillKinetics.read(level, port);
            if (kineticReading == null || !kineticReading.present()) {
                kineticFailure = "kinetic_missing";
            } else if (kineticReading.overloaded()) {
                kineticFailure = "kinetic_overloaded";
            } else if (kineticReading.rpm() <= 0.01D) {
                kineticFailure = "kinetic_stopped";
            } else if (kineticReading.rpm() + 1.0e-6D < kinetic.minRpm()) {
                kineticFailure = "kinetic_slow";
            } else {
                kineticAvailable = true;
            }
        }
        boolean feAvailable = !power.fe() || stored >= effectiveEnergyCost;
        boolean hasAnySources = power.sourceCount() > 0;
        boolean useKineticSpeed = false;
        boolean selectedFe = false;
        boolean selectedKinetic = false;
        List<FluidPowerPlan> fluidPlans = new ArrayList<>();
        List<ExtraPowerPlan> extraPlans = new ArrayList<>();
        String powerFailure = null;
        if (hasAnySources) {
            if (power.requirement() == CustomDrillPower.Requirement.ALL) {
                if (kinetic != null) {
                    if (!kineticAvailable) {
                        reason = kineticFailure;
                        return;
                    }
                    useKineticSpeed = true;
                }
                int speed =
                        computeSpeed(
                                p,
                                effects,
                                level,
                                depth,
                                useKineticSpeed
                                        ? kinetic.speedPercent(kineticReading.rpm())
                                        : 100.0D);
                int advance = progressCarry + speed;
                boolean completing = progress + advance / 100 >= p.cycleTicks();
                if (power.fe()) {
                    selectedFe = true;
                    if (!feAvailable) {
                        reason = "energy";
                        return;
                    }
                }
                if (kinetic != null) selectedKinetic = true;
                for (FluidSource source : power.fluids()) {
                    FluidPowerResult checked = planFluidPower(source, completing, effects);
                    if (checked.plan() == null) {
                        reason = checked.reason();
                        return;
                    }
                    fluidPlans.add(checked.plan());
                }
                for (ExtraSource source : power.extras()) {
                    ExtraPowerResult checked =
                            planExtraPower(p, source, completing, effects, level);
                    if (checked.plan() == null) {
                        reason = checked.reason();
                        return;
                    }
                    extraPlans.add(checked.plan());
                }
            } else {
                // ANY: deterministic priority FE -> kinetic -> configured fluid sources.
                String firstFailure = null;
                if (power.fe()) {
                    if (feAvailable) {
                        selectedFe = true;
                    } else {
                        firstFailure = "energy";
                    }
                }
                if (!selectedFe && kinetic != null) {
                    if (kineticAvailable) {
                        selectedKinetic = true;
                        useKineticSpeed = true;
                    } else if (firstFailure == null) {
                        firstFailure = kineticFailure;
                    }
                }
                if (!selectedFe && !selectedKinetic && !power.fluids().isEmpty()) {
                    int baseSpeed = computeSpeed(p, effects, level, depth, 100.0D);
                    int baseAdvance = progressCarry + baseSpeed;
                    boolean baseCompleting = progress + baseAdvance / 100 >= p.cycleTicks();
                    for (FluidSource source : power.fluids()) {
                        FluidPowerResult checked = planFluidPower(source, baseCompleting, effects);
                        if (checked.plan() != null) {
                            fluidPlans.add(checked.plan());
                            break;
                        }
                        if ("fuel".equals(checked.reason())
                                || "power_output".equals(checked.reason()))
                            firstFailure = checked.reason();
                    }
                }
                if (!selectedFe
                        && !selectedKinetic
                        && fluidPlans.isEmpty()
                        && !power.extras().isEmpty()) {
                    int baseSpeed = computeSpeed(p, effects, level, depth, 100.0D);
                    int baseAdvance = progressCarry + baseSpeed;
                    boolean baseCompleting = progress + baseAdvance / 100 >= p.cycleTicks();
                    for (ExtraSource source : power.extras()) {
                        ExtraPowerResult checked =
                                planExtraPower(p, source, baseCompleting, effects, level);
                        if (checked.plan() != null) {
                            extraPlans.add(checked.plan());
                            break;
                        }
                        if (firstFailure == null) firstFailure = checked.reason();
                    }
                }
                if (!selectedFe
                        && !selectedKinetic
                        && fluidPlans.isEmpty()
                        && extraPlans.isEmpty()) {
                    if (firstFailure == null) {
                        if (kinetic != null) firstFailure = kineticFailure;
                        else if (power.fe()) firstFailure = "energy";
                        else firstFailure = "fuel";
                    }
                    reason = firstFailure;
                    return;
                }
            }
        }

        int speed =
                computeSpeed(
                        p,
                        effects,
                        level,
                        depth,
                        useKineticSpeed ? kinetic.speedPercent(kineticReading.rpm()) : 100.0D);
        int advance = progressCarry + speed;
        boolean completing = progress + advance / 100 >= p.cycleTicks();
        // Re-plan fluid power for the final completing decision when the first pass used another
        // speed (relevant for ANY profiles whose fluids may or may not complete this tick).
        if (hasAnySources && (!fluidPlans.isEmpty() || !extraPlans.isEmpty())) {
            boolean needsReplan =
                    fluidPlans.stream().anyMatch(plan -> plan.source().unit() == Unit.CYCLE)
                            || extraPlans.stream()
                                    .anyMatch(plan -> plan.source().unit() == Unit.CYCLE);
            if (needsReplan) {
                List<FluidPowerPlan> replanned = new ArrayList<>();
                for (FluidPowerPlan old : fluidPlans) {
                    FluidPowerResult checked = planFluidPower(old.source(), completing, effects);
                    if (checked.plan() == null) {
                        reason = checked.reason();
                        return;
                    }
                    replanned.add(checked.plan());
                }
                fluidPlans = replanned;
                List<ExtraPowerPlan> replannedExtra = new ArrayList<>();
                for (ExtraPowerPlan old : extraPlans) {
                    ExtraPowerResult checked =
                            planExtraPower(p, old.source(), completing, effects, level);
                    if (checked.plan() == null) {
                        reason = checked.reason();
                        return;
                    }
                    replannedExtra.add(checked.plan());
                }
                extraPlans = replannedExtra;
            }
        }
        Map<String, Integer> powerFluidReserve = new LinkedHashMap<>();
        for (FluidPowerPlan plan : fluidPlans) {
            powerFluidReserve.merge(plan.source().tank(), plan.debit(), Integer::sum);
        }
        FluidCostPlan costPlan = planFluidCosts(p, current.fluid(), completing, powerFluidReserve);
        if (costPlan == null) {
            reason = "fluid";
            return;
        }
        Map<String, Integer> fluidReserve = new LinkedHashMap<>(costPlan.reserve());
        Set<String> powerFuelTanks = new LinkedHashSet<>();
        for (FluidPowerPlan plan : fluidPlans) {
            fluidReserve.merge(plan.source().tank(), plan.debit(), Integer::sum);
            powerFuelTanks.add(plan.source().tank());
        }
        for (var entry : fluidReserve.entrySet()) {
            FluidTank tank = tanks.get(entry.getKey());
            if (tank == null || tank.getFluidAmount() < entry.getValue()) {
                reason = powerFuelTanks.contains(entry.getKey()) ? "fuel" : "fluid";
                return;
            }
        }
        Map<String, FluidStack> fluidOutputs = new LinkedHashMap<>();
        Set<String> powerOutputTanks = new LinkedHashSet<>();
        Set<String> conflictingOutputs = new LinkedHashSet<>();
        for (var product : p.options().byproducts()) {
            FluidStack addition =
                    new FluidStack(BuiltInRegistries.FLUID.get(product.fluid()), product.amount());
            mergeFluidAddition(fluidOutputs, conflictingOutputs, product.tank(), addition);
        }
        for (FluidPowerPlan plan : fluidPlans) {
            FluidSource source = plan.source();
            if (!source.hasOutput()) continue;
            powerOutputTanks.add(source.outputTank());
            FluidStack addition =
                    new FluidStack(
                            BuiltInRegistries.FLUID.get(source.outputFluid()),
                            source.outputAmount());
            mergeFluidAddition(fluidOutputs, conflictingOutputs, source.outputTank(), addition);
        }
        for (var entry : fluidOutputs.entrySet()) {
            FluidTank output = tanks.get(entry.getKey());
            boolean fromPower = powerOutputTanks.contains(entry.getKey());
            if (output == null
                    || conflictingOutputs.contains(entry.getKey())
                    || output.fill(entry.getValue(), IFluidHandler.FluidAction.SIMULATE)
                            != entry.getValue().getAmount()) {
                reason = fromPower ? "power_output" : "byproduct";
                return;
            }
        }
        Map<String, Long> externalInputs = new LinkedHashMap<>();
        Map<String, ExtraSource> externalInputOwners = new LinkedHashMap<>();
        Map<String, Long> externalOutputs = new LinkedHashMap<>();
        Map<String, ResourceLocation> externalOutputIds = new LinkedHashMap<>();
        Set<String> conflictingExternalOutputs = new LinkedHashSet<>();
        double visReserve = 0.0D;
        double visCharge = 0.0D;
        double visMinimum = 0.0D;
        boolean hasVis = false;
        int fuelPercent = Math.clamp(100 + effects.fuel(), 10, 400);
        for (ExtraPowerPlan plan : extraPlans) {
            ExtraSource source = plan.source();
            if (source.type() == ExtraType.VIS) {
                hasVis = true;
                double cost = source.amount() * fuelPercent / 100.0D;
                visReserve += cost;
                visMinimum = Math.max(visMinimum, source.minimum());
                if (plan.charge()) visCharge += plan.visCost();
                continue;
            }
            externalInputs.merge(source.tank(), plan.debit(), Long::sum);
            externalInputOwners.putIfAbsent(source.tank(), source);
            if (source.hasOutput()) {
                String outputTank = source.outputTank();
                if (outputTank == null) continue;
                externalOutputs.merge(outputTank, (long) source.intOutputAmount(), Long::sum);
                ResourceLocation previous = externalOutputIds.get(outputTank);
                if (previous == null) {
                    externalOutputIds.put(outputTank, source.outputId());
                } else if (!previous.equals(source.outputId())) {
                    conflictingExternalOutputs.add(outputTank);
                }
            }
        }
        for (var entry : externalInputs.entrySet()) {
            CustomDrillExternal.Tank tank = externalTanks.get(entry.getKey());
            if (tank == null || !tank.available() || tank.amount() < entry.getValue()) {
                reason = extraFailureReason(externalInputOwners.get(entry.getKey()));
                return;
            }
        }
        for (var entry : externalOutputs.entrySet()) {
            CustomDrillExternal.Tank tank = externalTanks.get(entry.getKey());
            ResourceLocation id = externalOutputIds.get(entry.getKey());
            long amount = entry.getValue();
            if (tank == null
                    || !tank.available()
                    || id == null
                    || conflictingExternalOutputs.contains(entry.getKey())
                    || tank.insert(id, amount, true) != amount) {
                reason = "power_output";
                return;
            }
        }
        if (hasVis) {
            float available = CustomDrillExternal.visAt(level, worldPosition);
            if (!CustomDrillExternal.visAvailable()
                    || available + 1.0e-4D < Math.max(visMinimum, visReserve)) {
                reason = "vis";
                return;
            }
        }
        if (selectedFe && stored < effectiveEnergyCost) {
            reason = "energy";
            return;
        }
        int bonusCopies = productivity.previewAccrual(effectiveProductivity, speed, p.cycleTicks());
        Map<String, ItemStackHandler> simulatedOutputs = copyOutputs();
        ItemStack bonusItem = current.target().result();
        if (bonusCopies > 0 && !simulatePut(simulatedOutputs, bonusItem, bonusCopies)) {
            reason = "output";
            return;
        }
        ItemStack mined = ItemStack.EMPTY;
        if (completing) {
            boolean[] accepted = {false};
            mined =
                    mine(
                            level,
                            current,
                            stack -> {
                                boolean fits = simulatePut(simulatedOutputs, stack, 1);
                                if (fits) accepted[0] = true;
                                return fits;
                            });
            if (mined.isEmpty()) {
                if (!accepted[0]) {
                    reason = "output";
                    return;
                }
                reason = "ore_changed";
                clearCycle();
                nextScan = now + 1;
                return;
            }
        }
        reason = "mining";
        if (selectedFe) stored -= effectiveEnergyCost;
        for (var entry : costPlan.commit().entrySet()) {
            if (entry.getValue() > 0)
                tanks.get(entry.getKey())
                        .drain(entry.getValue(), IFluidHandler.FluidAction.EXECUTE);
        }
        for (FluidPowerPlan plan : fluidPlans) {
            if (!plan.charge()) continue;
            if (plan.debit() > 0)
                tanks.get(plan.source().tank())
                        .drain(plan.debit(), IFluidHandler.FluidAction.EXECUTE);
            fluidPowerRemainders.put(plan.source().tank(), plan.nextRemainder());
            if (plan.outputAmount() > 0) {
                tanks.get(plan.source().outputTank())
                        .fill(
                                new FluidStack(
                                        BuiltInRegistries.FLUID.get(plan.source().outputFluid()),
                                        plan.outputAmount()),
                                IFluidHandler.FluidAction.EXECUTE);
            }
        }
        for (ExtraPowerPlan plan : extraPlans) {
            if (!plan.charge()) continue;
            ExtraSource source = plan.source();
            if (source.type() == ExtraType.VIS) continue;
            CustomDrillExternal.Tank tank = externalTanks.get(source.tank());
            if (tank != null && plan.debit() > 0 && plan.contentId() != null)
                tank.extract(plan.contentId(), plan.debit(), false);
            fluidPowerRemainders.put(extraRemainderKey(source), plan.nextRemainder());
            if (source.hasOutput()) {
                CustomDrillExternal.Tank output = externalTanks.get(source.outputTank());
                if (output != null && output.available() && source.outputId() != null) {
                    output.insert(source.outputId(), source.intOutputAmount(), false);
                }
            }
        }
        if (visCharge > 0.0D) CustomDrillExternal.drainVis(level, worldPosition, (float) visCharge);
        int paid = productivity.accrue(effectiveProductivity, speed, p.cycleTicks());
        if (paid > 0) put(bonusItem, paid);
        if (completing) {
            put(mined, 1);
            fillByproducts(p);
            progress = Math.min(p.cycleTicks() - 1, progress + advance / 100 - p.cycleTicks());
            progressCarry = advance % 100;
            if (!isCurrent(level, p, current)) current = null;
        } else {
            progress += advance / 100;
            progressCarry = advance % 100;
        }
        setChanged();
    }

    private static void mergeFluidAddition(
            Map<String, FluidStack> additions,
            Set<String> conflicts,
            String tank,
            FluidStack addition) {
        FluidStack previous = additions.get(tank);
        if (previous == null) {
            additions.put(tank, addition.copy());
        } else if (previous.getFluid() == addition.getFluid()) {
            previous.grow(addition.getAmount());
        } else {
            conflicts.add(tank);
        }
    }

    private static String extraFailureReason(@Nullable ExtraSource source) {
        if (source == null) return "power_output";
        return switch (source.type()) {
            case CHEMICAL -> "chemical";
            case ESSENTIA -> "essentia";
            case MI_EU -> "mi_energy";
            case VIS -> "vis";
        };
    }

    private static int computeSpeed(
            Profile p, Effects effects, ServerLevel level, int depth, double kineticPercent) {
        long scaled =
                (100L + effects.speed())
                        * p.options().conditions().speedAt(level.dimension().location(), depth);
        if (kineticPercent != 100.0D) scaled = Math.round(scaled * (kineticPercent / 100.0D));
        return (int) Math.clamp(scaled / 100L, 20L, 400L);
    }

    private record FluidPowerPlan(
            FluidSource source, boolean charge, int debit, int nextRemainder, int outputAmount) {}

    private record FluidPowerResult(@Nullable FluidPowerPlan plan, @Nullable String reason) {}

    private FluidPowerResult planFluidPower(
            FluidSource source, boolean completing, Effects effects) {
        int percent = Math.clamp(100 + effects.fuel(), 10, 400);
        int remainder = Math.clamp(fluidPowerRemainders.getOrDefault(source.tank(), 0), 0, 99);
        boolean charge = source.unit() == Unit.TICK || completing;
        long numerator = (long) source.amount() * percent + remainder;
        int debit = (int) (numerator / 100L);
        int nextRemainder = (int) (numerator % 100L);
        FluidTank tank = tanks.get(source.tank());
        if (tank == null
                || tank.getFluidAmount() < source.minimum()
                || tank.getFluidAmount() < debit
                || !source.fluid().matches(tank.getFluid()))
            return new FluidPowerResult(null, "fuel");
        if (source.hasOutput()) {
            FluidTank output = tanks.get(source.outputTank());
            if (output == null) return new FluidPowerResult(null, "fuel");
            FluidStack produced =
                    new FluidStack(
                            BuiltInRegistries.FLUID.get(source.outputFluid()),
                            source.outputAmount());
            if (output.fill(produced, IFluidHandler.FluidAction.SIMULATE) != source.outputAmount())
                return new FluidPowerResult(null, "power_output");
        }
        return new FluidPowerResult(
                new FluidPowerPlan(
                        source,
                        charge,
                        debit,
                        nextRemainder,
                        charge && source.hasOutput() ? source.outputAmount() : 0),
                null);
    }

    private Map<String, ItemStackHandler> copyOutputs() {
        Map<String, ItemStackHandler> copy = new LinkedHashMap<>();
        for (var entry : outputs.entrySet()) {
            ItemStackHandler real = entry.getValue();
            ItemStackHandler simulated =
                    new ItemStackHandler(real.getSlots()) {
                        @Override
                        public boolean isItemValid(int slot, ItemStack stack) {
                            return real.isItemValid(slot, stack);
                        }

                        @Override
                        public int getSlotLimit(int slot) {
                            return real.getSlotLimit(slot);
                        }
                    };
            for (int i = 0; i < real.getSlots(); i++) {
                simulated.setStackInSlot(i, real.getStackInSlot(i).copy());
            }
            copy.put(entry.getKey(), simulated);
        }
        return copy;
    }

    private static boolean simulatePut(
            Map<String, ItemStackHandler> simulated, ItemStack item, int copies) {
        if (item.isEmpty() || copies <= 0) return true;
        int left = item.getCount() * copies;
        ItemStackHandler output = outputFor(simulated, item, item.getCount(), copies);
        if (output == null) return false;
        for (int pass = 0; pass < 2; pass++) {
            for (int i = 0; left > 0 && i < output.getSlots(); i++) {
                if (output.getStackInSlot(i).isEmpty() != (pass == 1)) continue;
                ItemStack request = item.copyWithCount(Math.min(left, item.getMaxStackSize()));
                ItemStack rest = output.insertItem(i, request, false);
                left -= request.getCount() - rest.getCount();
            }
        }
        return left <= 0;
    }

    private void clearCycle() {
        progress = 0;
        progressCarry = 0;
        current = null;
        cycleRestorePending = false;
        cycleRestoreHasTarget = false;
        cycleRestorePosition = null;
        cycleRestoreBlock = "";
        cycleRestoreSource = "";
    }

    @Nullable
    private Candidate candidateFor(
            ServerLevel level, Profile p, OreScanner.RectangularTarget snapshot) {
        OreScanner.Target t = snapshot.target();
        BlockPos pos = t.pos();
        if (t.remainingInVein() <= 0
                || !level.hasChunkAt(pos)
                || !p.options().conditions().allowsTarget(pos)) return null;
        BlockState block = level.getBlockState(pos);
        BlockState source = DrillMiningRecipes.sourceState(level, pos);
        if (block != snapshot.block()
                || source != snapshot.source()
                || block.isAir()
                || block.hasBlockEntity()
                || block.is(ModBlocks.ORE_DEPOSIT.get())
                        && OreDepositData.remainingOreAt(level, pos) <= 0
                || !p.tier().canHarvest(source)) return null;
        DrillMiningRecipe recipe = DrillMiningRecipes.find(level, source);
        if (recipe == null
                || !recipe.matches(
                        new DrillMiningInput(source, worldPosition, pos, p.tier().recipeLevel()),
                        level)) return null;
        DrillMiningFluid fluid = recipe.fluid().orElse(null);
        return new Candidate(t, block, source, recipe, fluid);
    }

    private void validateRestoredCycle(ServerLevel level, Profile p) {
        if (!cycleRestorePending) return;
        cycleRestorePending = false;
        if (!cycleRestoreHasTarget) return;
        BlockPos savedPosition = cycleRestorePosition;
        String savedBlock = cycleRestoreBlock;
        String savedSource = cycleRestoreSource;
        cycleRestoreHasTarget = false;
        cycleRestorePosition = null;
        cycleRestoreBlock = "";
        cycleRestoreSource = "";
        if (savedPosition == null) {
            clearCycle();
            return;
        }
        OreScanner.RectangularTarget match = null;
        for (OreScanner.RectangularTarget snapshot : targets) {
            if (snapshot.target().pos().equals(savedPosition)) {
                match = snapshot;
                break;
            }
        }
        Candidate candidate = match == null ? null : candidateFor(level, p, match);
        if (candidate == null
                || !BuiltInRegistries.BLOCK
                        .getKey(candidate.block().getBlock())
                        .toString()
                        .equals(savedBlock)
                || !BuiltInRegistries.BLOCK
                        .getKey(candidate.source().getBlock())
                        .toString()
                        .equals(savedSource)) {
            clearCycle();
            return;
        }
        current = candidate;
    }

    @Nullable
    private Candidate select(ServerLevel level, Profile p, int copies) {
        boolean needsFluid = false;
        boolean outputFull = false;
        for (OreScanner.RectangularTarget snapshot : targets) {
            Candidate candidate = candidateFor(level, p, snapshot);
            if (candidate == null) continue;
            if (planFluidCosts(p, candidate.fluid(), false, Map.of()) == null) {
                needsFluid = true;
                continue;
            }
            if (outputFor(candidate.target().result(), candidate.target().maxCount(), copies)
                    == null) {
                outputFull = true;
                continue;
            }
            return candidate;
        }
        reason = outputFull ? "output" : needsFluid ? "fluid" : "no_ore";
        return null;
    }

    private boolean isCurrent(ServerLevel level, Profile p, Candidate c) {
        BlockPos pos = c.target().pos();
        if (!level.hasChunkAt(pos)
                || !p.options().conditions().allowsTarget(pos)
                || level.getBlockState(pos) != c.block()) return false;
        if (c.block().is(ModBlocks.ORE_DEPOSIT.get())
                && OreDepositData.remainingOreAt(level, pos) <= 0) return false;
        BlockState source = DrillMiningRecipes.sourceState(level, pos);
        if (source != c.source()) return false;
        DrillMiningRecipe recipe = DrillMiningRecipes.find(level, source);
        return recipe != null
                && sameRecipe(c.recipe(), recipe)
                && recipe.matches(
                        new DrillMiningInput(source, worldPosition, pos, p.tier().recipeLevel()),
                        level);
    }

    /**
     * Compares the recipe behavior that matters to an in-flight cycle. Selection objects are
     * rebuilt by a resource reload, so identity and raw record equality would drop paid progress
     * even when the reloaded definition is unchanged.
     */
    private static boolean sameRecipe(DrillMiningRecipe first, DrillMiningRecipe second) {
        if (first == second) return true;
        if (first.minimumDrillTier() != second.minimumDrillTier()
                || first.priority() != second.priority()
                || !first.conditions().equals(second.conditions())
                || first.fluid().isPresent() != second.fluid().isPresent()
                || first.result().isPresent() != second.result().isPresent()) return false;
        if (first.fluid().isPresent()
                && !sameFluidRequirement(first.fluid().get(), second.fluid().get())) return false;
        return !first.result().isPresent()
                || ItemStack.matches(first.result().get(), second.result().get());
    }

    private static boolean sameFluidRequirement(DrillMiningFluid first, DrillMiningFluid second) {
        if (first == second) return true;
        if (first.amount() != second.amount()) return false;
        List<FluidStack> left = first.displayStacks();
        List<FluidStack> right = second.displayStacks();
        if (left.size() != right.size()) return false;
        for (FluidStack candidate : left) {
            boolean found = false;
            for (FluidStack other : right) {
                if (FluidStack.isSameFluidSameComponents(candidate, other)) {
                    found = true;
                    break;
                }
            }
            if (!found) return false;
        }
        return true;
    }

    private record FluidCostPlan(Map<String, Integer> commit, Map<String, Integer> reserve) {}

    @Nullable
    private FluidCostPlan planFluidCosts(
            Profile profile,
            @Nullable DrillMiningFluid recipe,
            boolean completing,
            Map<String, Integer> powerReserve) {
        var resources = profile.options().resources();
        if (resources.isEmpty() && recipe == null) {
            return new FluidCostPlan(Map.of(), Map.of());
        }
        Map<String, Integer> commit = new LinkedHashMap<>();
        Map<String, Integer> total = new LinkedHashMap<>();
        for (var use : resources) {
            FluidTank tank = tanks.get(use.tank());
            if (tank == null
                    || tank.getFluidAmount() < use.minimum()
                    || !use.fluid().matches(tank.getFluid())) return null;
            int needed = total.merge(use.tank(), use.amount(), Integer::sum);
            if (tank.getFluidAmount() < needed) return null;
            if (completing || use.unit() == Unit.TICK)
                commit.merge(use.tank(), use.amount(), Integer::sum);
        }
        if (recipe == null) return new FluidCostPlan(commit, total);
        for (var port : layout.ports()) {
            if (port.type() != PortType.FLUID_IN) continue;
            FluidTank tank = tanks.get(port.id());
            long reserved =
                    (long) total.getOrDefault(port.id(), 0)
                            + powerReserve.getOrDefault(port.id(), 0)
                            + recipe.amount();
            if (tank != null && recipe.test(tank.getFluid()) && tank.getFluidAmount() >= reserved) {
                Map<String, Integer> reserve = new LinkedHashMap<>(total);
                reserve.merge(port.id(), recipe.amount(), Integer::sum);
                if (completing) commit.merge(port.id(), recipe.amount(), Integer::sum);
                return new FluidCostPlan(commit, reserve);
            }
        }
        return null;
    }

    private record ExtraPowerPlan(
            ExtraSource source,
            boolean charge,
            long debit,
            int nextRemainder,
            @Nullable ResourceLocation contentId,
            double visCost) {}

    private record ExtraPowerResult(@Nullable ExtraPowerPlan plan, @Nullable String reason) {}

    private static String extraRemainderKey(ExtraSource source) {
        return "x:" + source.id();
    }

    private static ExtraPowerResult extraFailure(String reason) {
        return new ExtraPowerResult(null, reason);
    }

    private ExtraPowerResult planExtraPower(
            Profile p, ExtraSource source, boolean completing, Effects effects, ServerLevel level) {
        boolean charge = source.unit() == Unit.TICK || completing;
        int fuelPercent = Math.clamp(100 + effects.fuel(), 10, 400);
        int energyPercent = Math.clamp(100 + effects.energy(), 20, 400);
        if (source.type() == ExtraType.VIS) {
            if (!CustomDrillExternal.visAvailable()) return extraFailure("vis");
            double cost = source.amount() * fuelPercent / 100.0D;
            double available = CustomDrillExternal.visAt(level, worldPosition);
            if (available + 1.0e-4D < Math.max(source.minimum(), cost)) return extraFailure("vis");
            return new ExtraPowerResult(
                    new ExtraPowerPlan(source, charge, 0, 0, null, charge ? cost : 0.0D), null);
        }
        CustomDrillExternal.Tank tank = externalTanks.get(source.tank());
        if (tank == null || !tank.available()) {
            return extraFailure(
                    switch (source.type()) {
                        case CHEMICAL -> "chemical";
                        case ESSENTIA -> "essentia";
                        case MI_EU -> "mi_energy";
                        case VIS -> "vis";
                    });
        }
        long percent = source.type() == ExtraType.MI_EU ? energyPercent : fuelPercent;
        int remainder =
                Math.clamp(fluidPowerRemainders.getOrDefault(extraRemainderKey(source), 0), 0, 99);
        long numerator = (long) source.intAmount() * percent + remainder;
        long debit = numerator / 100L;
        int nextRemainder = (int) (numerator % 100L);
        if (tank.amount() < source.intMinimum() || tank.amount() < debit)
            return extraFailure(
                    switch (source.type()) {
                        case CHEMICAL -> "chemical";
                        case ESSENTIA -> "essentia";
                        case MI_EU -> "mi_energy";
                        case VIS -> "vis";
                    });
        ResourceLocation content;
        if (source.type() == ExtraType.MI_EU) {
            content = CustomDrillExternal.EU_ID;
        } else {
            if (!tank.matches(source.filter()))
                return extraFailure(source.type() == ExtraType.CHEMICAL ? "chemical" : "essentia");
            content = tank.contentId();
            if (content == null)
                return extraFailure(source.type() == ExtraType.CHEMICAL ? "chemical" : "essentia");
        }
        if (source.hasOutput()) {
            CustomDrillExternal.Tank out = externalTanks.get(source.outputTank());
            if (out == null
                    || !out.available()
                    || out.insert(source.outputId(), source.intOutputAmount(), true)
                            < source.intOutputAmount()) return extraFailure("power_output");
        }
        return new ExtraPowerResult(
                new ExtraPowerPlan(source, charge, debit, nextRemainder, content, 0.0D), null);
    }

    private boolean byproductsFit(Profile p) {
        for (var product : p.options().byproducts()) {
            FluidTank tank = tanks.get(product.tank());
            if (tank.fill(
                            new FluidStack(
                                    BuiltInRegistries.FLUID.get(product.fluid()), product.amount()),
                            IFluidHandler.FluidAction.SIMULATE)
                    != product.amount()) return false;
        }
        return true;
    }

    private void fillByproducts(Profile p) {
        for (var product : p.options().byproducts()) {
            tanks.get(product.tank())
                    .fill(
                            new FluidStack(
                                    BuiltInRegistries.FLUID.get(product.fluid()), product.amount()),
                            IFluidHandler.FluidAction.EXECUTE);
        }
    }

    private ItemStack mine(ServerLevel level, Candidate c, Predicate<ItemStack> canAccept) {
        BlockPos pos = c.target().pos();
        if (c.block().is(ModBlocks.ORE_DEPOSIT.get())) {
            return OreDepositData.mineOneIfAccepted(
                    level, pos, c.recipe().result().orElse(null), canAccept);
        }
        ItemStack result = c.target().result();
        if (result.isEmpty() || !canAccept.test(result)) return ItemStack.EMPTY;
        return level.setBlock(pos, Blocks.AIR.defaultBlockState(), Block.UPDATE_ALL)
                ? result
                : ItemStack.EMPTY;
    }

    @Nullable
    private ItemStackHandler outputFor(ItemStack item, int count, int copies) {
        return outputFor(outputs, item, count, copies);
    }

    @Nullable
    private static ItemStackHandler outputFor(
            Map<String, ItemStackHandler> buffers, ItemStack item, int count, int copies) {
        if (item.isEmpty()) return null;
        for (var output : buffers.values()) {
            long need = (long) Math.max(1, count) * copies;
            for (int i = 0; i < output.getSlots(); i++) {
                if (!output.isItemValid(i, item)) continue;
                ItemStack existing = output.getStackInSlot(i);
                int limit = Math.min(item.getMaxStackSize(), output.getSlotLimit(i));
                if (existing.isEmpty()) need -= limit;
                else if (ItemStack.isSameItemSameComponents(item, existing))
                    need -= Math.max(0, limit - existing.getCount());
                if (need <= 0) return output;
            }
        }
        return null;
    }

    private void put(ItemStack item, int copies) {
        int left = item.getCount() * copies;
        var output = isRemoved() ? null : outputFor(item, item.getCount(), copies);
        if (output != null) {
            for (int pass = 0; pass < 2; pass++)
                for (int i = 0; left > 0 && i < output.getSlots(); i++) {
                    if (output.getStackInSlot(i).isEmpty() != (pass == 1)) continue;
                    ItemStack request = item.copyWithCount(Math.min(left, item.getMaxStackSize()));
                    ItemStack rest = output.insertItem(i, request, false);
                    left -= request.getCount() - rest.getCount();
                }
        }
        // Preserve yield under a third-party synchronous callback changing capacity during removal.
        if (left > 0 && level instanceof ServerLevel server) {
            while (left > 0) {
                int count = Math.min(left, item.getMaxStackSize());
                Block.popResource(server, worldPosition, item.copyWithCount(count));
                left -= count;
            }
        }
    }

    private void export(ServerLevel level, Direction front) {
        for (NamedPort definition : layout.ports()) {
            var type = definition.type();
            if (type != PortType.ITEMS_OUT && type != PortType.FLUID_OUT) continue;
            Direction side = definition.connector().side().worldSide(front);
            BlockPos port =
                    CustomDrillBlocks.portCell(worldPosition, front, definition.connector());
            BlockPos to = port.relative(side);
            if (!level.hasChunkAt(to)
                    || CustomDrillBlocks.getEntity(level, port, level.getBlockState(port)) != this)
                continue;
            if (type == PortType.FLUID_OUT) {
                if (tanks.get(definition.id()).getFluidAmount() <= 0) continue;
                var source = tankPorts.get(definition.id());
                var dest =
                        level.getCapability(
                                Capabilities.FluidHandler.BLOCK, to, side.getOpposite());
                if (dest != null && !tankPorts.containsValue(dest))
                    FluidUtil.tryFluidTransfer(dest, source, 1000, true);
                continue;
            }
            var output = outputs.get(definition.id());
            int slot = -1;
            int cursor = exportSlots.getOrDefault(definition.id(), 0);
            for (int j = 0; j < output.getSlots(); j++) {
                int i = (cursor + j) % output.getSlots();
                if (!output.getStackInSlot(i).isEmpty()) {
                    slot = i;
                    break;
                }
            }
            if (slot < 0) continue;
            var dest = level.getCapability(Capabilities.ItemHandler.BLOCK, to, side.getOpposite());
            if (dest == null || outputPorts.containsValue(dest)) continue;
            ItemStack stack = output.getStackInSlot(slot);
            ItemStack rest = ItemHandlerHelper.insertItemStacked(dest, stack.copy(), false);
            if (rest.getCount() < stack.getCount()) output.setStackInSlot(slot, rest);
            exportSlots.put(definition.id(), (slot + 1) % output.getSlots());
        }
    }

    public void withdraw(Player player) {
        for (var output : outputs.values()) {
            for (int slot = 0; slot < output.getSlots(); slot++) {
                ItemStack stack = output.getStackInSlot(slot);
                if (stack.isEmpty()) continue;
                ItemStack remainder = stack.copy();
                player.getInventory().add(remainder);
                if (remainder.getCount() < stack.getCount()) output.setStackInSlot(slot, remainder);
            }
        }
    }

    private record OutputAt(ItemStackHandler buffer, int index) {}

    private OutputAt outputAt(int slot) {
        for (var buffer : outputs.values()) {
            if (slot >= 0 && slot < buffer.getSlots()) return new OutputAt(buffer, slot);
            slot -= buffer.getSlots();
        }
        throw new IndexOutOfBoundsException("Invalid aggregate output slot");
    }

    private final ItemStackHandler outputView =
            new ItemStackHandler(0) {
                @Override
                public int getSlots() {
                    return outputs.values().stream().mapToInt(ItemStackHandler::getSlots).sum();
                }

                @Override
                public ItemStack getStackInSlot(int slot) {
                    var at = outputAt(slot);
                    return at.buffer.getStackInSlot(at.index);
                }

                @Override
                public void setStackInSlot(int slot, ItemStack stack) {
                    var at = outputAt(slot);
                    at.buffer.setStackInSlot(at.index, stack);
                }

                @Override
                public ItemStack extractItem(int slot, int amount, boolean simulate) {
                    var at = outputAt(slot);
                    return at.buffer.extractItem(at.index, amount, simulate);
                }

                @Override
                public ItemStack insertItem(int slot, ItemStack stack, boolean simulate) {
                    return stack;
                }

                @Override
                public int getSlotLimit(int slot) {
                    var at = outputAt(slot);
                    return at.buffer.getSlotLimit(at.index);
                }

                @Override
                public boolean isItemValid(int slot, ItemStack stack) {
                    return false;
                }
            };

    ResourceLocation debugProfileId() {
        return profileId;
    }

    String debugName() {
        Profile p = liveProfile();
        return p == null ? profileName : p.name();
    }

    ItemStackHandler debugOutput() {
        return outputView;
    }

    List<OreScanner.RectangularTarget> previewTargets() {
        return targets;
    }

    private FluidTank primaryTank() {
        NamedPort primary = layout == null ? null : layout.primaryFluidInput();
        return primary == null ? null : tanks.get(primary.id());
    }

    int debugValue(int index) {
        Profile p = liveProfile();
        FluidTank tank = primaryTank();
        FluidStack fluid = tank == null ? FluidStack.EMPTY : tank.getFluid();
        String status =
                p != null
                        ? reason
                        : CustomDrillProfiles.get(profileId) == null ? "missing" : "layout_changed";
        return switch (index) {
            case CustomDrillDebugMenu.STATUS -> CustomDrillDebugMenu.stateId(status);
            case CustomDrillDebugMenu.ENERGY -> stored;
            case CustomDrillDebugMenu.ENERGY_CAPACITY -> layout.energyCapacity();
            case CustomDrillDebugMenu.ENERGY_COST ->
                    p == null ? 0 : lastProfile == p ? effectiveEnergyCost : p.energyPerTick();
            case CustomDrillDebugMenu.FLUID_ID ->
                    fluid.isEmpty() ? -1 : BuiltInRegistries.FLUID.getId(fluid.getFluid());
            case CustomDrillDebugMenu.FLUID_AMOUNT -> fluid.getAmount();
            case CustomDrillDebugMenu.FLUID_CAPACITY -> layout.fluidCapacity();
            case CustomDrillDebugMenu.PROGRESS -> p == null ? 0 : progress;
            case CustomDrillDebugMenu.CYCLE -> p == null ? 0 : p.cycleTicks();
            case CustomDrillDebugMenu.PRODUCTIVITY ->
                    p == null
                            ? 0
                            : lastProfile == p ? effectiveProductivity : p.productivityPercent();
            case CustomDrillDebugMenu.PRODUCTIVITY_CARRY -> productivity.visiblePercent();
            default -> 0;
        };
    }

    public Component status() {
        if (layout == null)
            return Component.translatableWithFallback(
                    "message.ores_and_drills.custom_drill.missing",
                    "Custom drill profile unavailable.");
        Profile p = liveProfile();
        int count = 0;
        for (var output : outputs.values())
            for (int i = 0; i < output.getSlots(); i++)
                count += output.getStackInSlot(i).getCount();
        FluidTank tank = primaryTank();
        String status = p == null ? "offline" : reason;
        return Component.translatable(
                "message.ores_and_drills.custom_drill.status",
                profileName,
                Component.translatable("message.ores_and_drills.custom_drill.reason." + status),
                stored,
                layout.energyCapacity(),
                count,
                tank == null ? 0 : tank.getFluidAmount());
    }

    void suppressKitDrop() {
        noKitDrop = true;
    }

    void loadDirectFromKit(ServerLevel server, Profile p, ItemStack stack, BlockPos pos) {
        CustomData data = stack.get(DataComponents.CUSTOM_DATA);
        if (data == null) return;
        CustomDrillComponents.loadDirect(data.copyTag(), directComponents);
        CustomDrillComponents.sanitizeDirect(p, directComponents);
        componentsDirty = true;
        refreshComponents(server, p, pos);
    }

    void dropContents(ServerLevel level, BlockPos pos) {
        if (!noKitDrop) Block.popResource(level, pos, asKit());
        for (var output : outputs.values()) drop(level, pos, output);
        for (int i = 0; i < componentItems.getSlots(); i++) {
            ItemStack stack = componentItems.getStackInSlot(i);
            if (!stack.isEmpty()) Block.popResource(level, pos, stack.copy());
        }
        for (int i = 0; i < componentItems.getSlots(); i++)
            componentItems.setStackInSlot(i, ItemStack.EMPTY);
    }

    private static void drop(ServerLevel level, BlockPos pos, ItemStackHandler buffer) {
        for (int i = 0; i < buffer.getSlots(); i++) {
            ItemStack stack = buffer.getStackInSlot(i);
            if (!stack.isEmpty()) Block.popResource(level, pos, stack);
            buffer.setStackInSlot(i, ItemStack.EMPTY);
        }
    }

    ItemStack asKit() {
        if (profileId == null) return ItemStack.EMPTY;
        ItemStack kit = CustomDrillBlocks.kit(profileId, profileName);
        Profile p = liveProfile();
        if (p != null) CustomDrillComponents.sanitizeDirect(p, directComponents);
        CustomData data = kit.get(DataComponents.CUSTOM_DATA);
        CompoundTag tag = data == null ? new CompoundTag() : data.copyTag();
        CustomDrillComponents.saveDirect(tag, directComponents);
        kit.set(DataComponents.CUSTOM_DATA, CustomData.of(tag));
        return kit;
    }

    @Override
    protected void saveAdditional(CompoundTag tag, HolderLookup.Provider access) {
        super.saveAdditional(tag, access);
        if (profileId == null || layout == null) return;
        saveIdentity(tag);
        tag.putInt("Energy", stored);
        Profile activeProfile = liveProfile();
        if (activeProfile != null && (progress != 0 || progressCarry != 0)) {
            tag.putInt("CycleTicks", activeProfile.cycleTicks());
            tag.putInt("CycleProgress", progress);
            tag.putInt("CycleProgressCarry", progressCarry);
            BlockPos targetPosition = null;
            String targetBlock = null;
            String targetSource = null;
            if (current != null) {
                targetPosition = current.target().pos();
                targetBlock = BuiltInRegistries.BLOCK.getKey(current.block().getBlock()).toString();
                targetSource =
                        BuiltInRegistries.BLOCK.getKey(current.source().getBlock()).toString();
            } else if (cycleRestorePending
                    && cycleRestoreHasTarget
                    && cycleRestorePosition != null) {
                targetPosition = cycleRestorePosition;
                targetBlock = cycleRestoreBlock;
                targetSource = cycleRestoreSource;
            }
            if (targetPosition != null && targetBlock != null && targetSource != null) {
                tag.putLong("CycleTargetPos", targetPosition.asLong());
                tag.putString("CycleTargetBlock", targetBlock);
                tag.putString("CycleTargetSource", targetSource);
            }
        }
        // Keep the legacy percent key for older builds; the fixed-point keys are authoritative.
        tag.putInt("ProductivityCarry", productivity.visiblePercent());
        tag.putInt("ProductivityBonusProgress", productivity.progress());
        tag.putLong("ProductivityBonusFraction", productivity.fractionNumerator());
        tag.putLong("ProductivityBonusFractionDenominator", productivity.fractionDenominator());
        CompoundTag storedItems = new CompoundTag();
        outputs.forEach((id, buffer) -> storedItems.put(id, buffer.serializeNBT(access)));
        tag.put("Outputs", storedItems);
        CompoundTag storedFluids = new CompoundTag();
        tanks.forEach(
                (id, tank) -> storedFluids.put(id, tank.writeToNBT(access, new CompoundTag())));
        tag.put("Fluids", storedFluids);
        tag.put("Components", componentItems.serializeNBT(access));
        tag.put("Modules", modulesView.serializeNBT(access));
        CustomDrillComponents.saveDirect(tag, directComponents);
        if (!fluidPowerRemainders.isEmpty()) {
            CompoundTag remainders = new CompoundTag();
            fluidPowerRemainders.forEach(remainders::putInt);
            tag.put("FluidPowerRemainders", remainders);
        }
        if (!externalTanks.isEmpty()) {
            CompoundTag storedExternal = new CompoundTag();
            externalTanks.forEach((id, tank) -> storedExternal.put(id, tank.save()));
            tag.put("ExternalTanks", storedExternal);
        }
    }

    private void saveIdentity(CompoundTag tag) {
        tag.putString("Profile", profileId.toString());
        tag.putString("ProfileName", profileName);
        tag.put("Layout", layout.save());
        CompoundTag sections = new CompoundTag();
        syncedExtensions.forEach((key, value) -> sections.putString(key, value.toString()));
        tag.put("ProfileSections", sections);
    }

    @Override
    protected void loadAdditional(CompoundTag tag, HolderLookup.Provider access) {
        super.loadAdditional(tag, access);
        clearCycle();
        ResourceLocation id = ResourceLocation.tryParse(tag.getString("Profile"));
        if (id == null || !tag.contains("Layout")) return;
        boolean identityChanged;
        try {
            Layout loaded = Layout.load(tag.getCompound("Layout"));
            boolean changed = !loaded.equals(layout);
            identityChanged = changed || !id.equals(profileId);
            layout = loaded;
            if (changed) resetStorage();
        } catch (IllegalArgumentException ex) {
            return; // Do not guess body dimensions for corrupted saves.
        }
        profileId = id;
        profileName = tag.getString("ProfileName");
        if (profileName.isEmpty()) profileName = id.toString();
        stored = Math.clamp(tag.getInt("Energy"), 0, layout.energyCapacity());
        if (tag.contains("ProductivityBonusProgress")) {
            long fraction =
                    tag.contains("ProductivityBonusFraction")
                            ? tag.getLong("ProductivityBonusFraction")
                            : 0L;
            long denominator =
                    tag.contains("ProductivityBonusFractionDenominator")
                            ? tag.getLong("ProductivityBonusFractionDenominator")
                            : 1L;
            productivity.loadState(tag.getInt("ProductivityBonusProgress"), fraction, denominator);
        } else if (tag.contains("ProductivityCarry")) {
            // Legacy percents stored in old KubeJS custom drills.
            int legacy =
                    Math.clamp(tag.getInt("ProductivityCarry"), 0, LEGACY_PRODUCTIVITY_BAR - 1);
            productivity.setProgress(
                    legacy * (ProductivityBonus.FULL_BAR / LEGACY_PRODUCTIVITY_BAR));
        } else {
            productivity.setProgress(0);
        }
        CompoundTag sections = tag.getCompound("ProfileSections");
        Map<String, JsonObject> read = new LinkedHashMap<>();
        for (String section : List.of("appearance", "gui", "jei")) {
            String json = sections.getString(section);
            if (json.isEmpty() || json.length() > 131_072) continue;
            try {
                read.put(section, GsonHelper.parse(json));
            } catch (RuntimeException ignored) {
                /* do not use corrupted presentation */
            }
        }
        if (identityChanged || !read.equals(syncedExtensions)) {
            syncedExtensions = Map.copyOf(read);
            try {
                baseAppearance =
                        CustomDrillAppearance.parse(
                                id,
                                layout.width(),
                                layout.depth(),
                                layout.height(),
                                read.getOrDefault("appearance", new JsonObject()));
            } catch (IllegalArgumentException ex) {
                baseAppearance = CustomDrillAppearance.empty();
            }
            appearance = baseAppearance;
            resolvedVisualSignature = appearance.visualSignature();
            resolvedBase = null;
        }
        if (tag.contains("ResolvedVisual")) {
            appearance =
                    CustomDrillAppearance.applyVisualSync(
                            baseAppearance, tag.getCompound("ResolvedVisual"));
            resolvedVisualSignature = appearance.visualSignature();
        }
        syncedKineticShaftPx = tag.getDouble("KineticShaftPx");
        List<String> syncedTooltips = new ArrayList<>();
        ListTag tooltipTags = tag.getList("ComponentTooltips", Tag.TAG_STRING);
        for (int i = 0; i < Math.min(tooltipTags.size(), 64); i++) {
            String line = tooltipTags.getString(i);
            if (!line.isEmpty() && line.length() <= 160) syncedTooltips.add(line);
        }
        syncedComponentTooltips = List.copyOf(syncedTooltips);
        if (tag.contains("WorkState")) reason = tag.getString("WorkState");
        if (tag.contains("Components")) {
            readItems(componentItems, tag.getCompound("Components"), access);
        } else if (tag.contains("Modules")) {
            readItems(modulesView, tag.getCompound("Modules"), access);
        }
        CustomDrillComponents.loadDirect(tag, directComponents);
        fluidPowerRemainders.clear();
        if (tag.contains("FluidPowerRemainders")) {
            CompoundTag remainders = tag.getCompound("FluidPowerRemainders");
            for (String key : remainders.getAllKeys()) {
                if (key.length() > 32) continue;
                int value = remainders.getInt(key);
                if (value > 0 && value < 100) fluidPowerRemainders.put(key, value);
            }
        }
        if (tag.contains("ExternalTanks")) {
            CompoundTag storedExternal = tag.getCompound("ExternalTanks");
            externalTanks.forEach(
                    (portId, tank) -> {
                        if (storedExternal.contains(portId))
                            tank.load(storedExternal.getCompound(portId));
                    });
        }
        Profile profile = CustomDrillProfiles.get(profileId);
        if (profile != null && profile.layout().equals(layout)) {
            CustomDrillComponents.sanitizeDirect(profile, directComponents);
            componentsDirty = true;
            if (level instanceof ServerLevel server) {
                refreshComponents(server, profile, worldPosition);
            }
        }
        if (tag.contains("CycleProgress") || tag.contains("CycleProgressCarry")) {
            int savedProgress = tag.getInt("CycleProgress");
            int savedCarry = tag.getInt("CycleProgressCarry");
            boolean valid =
                    profile != null
                            && profile.layout().equals(layout)
                            && tag.contains("CycleTicks")
                            && tag.getInt("CycleTicks") == profile.cycleTicks()
                            && savedProgress >= 0
                            && savedProgress < profile.cycleTicks()
                            && savedCarry >= 0
                            && savedCarry < 100;
            if (!valid) {
                clearCycle();
            } else if (savedProgress > 0 || savedCarry > 0) {
                progress = savedProgress;
                progressCarry = savedCarry;
                if (tag.contains("CycleTargetPos")
                        && tag.contains("CycleTargetBlock")
                        && tag.contains("CycleTargetSource")) {
                    String blockId = tag.getString("CycleTargetBlock");
                    String sourceId = tag.getString("CycleTargetSource");
                    if (!blockId.isEmpty()
                            && blockId.length() <= 256
                            && !sourceId.isEmpty()
                            && sourceId.length() <= 256) {
                        cycleRestorePosition = BlockPos.of(tag.getLong("CycleTargetPos"));
                        cycleRestoreBlock = blockId;
                        cycleRestoreSource = sourceId;
                        cycleRestoreHasTarget = true;
                    }
                }
                cycleRestorePending = true;
            }
        }
        if (tag.contains("Outputs")) {
            CompoundTag buffers = tag.getCompound("Outputs");
            outputs.forEach((key, buffer) -> readItems(buffer, buffers.getCompound(key), access));
        } else if (tag.contains("Output")) {
            readItems(
                    outputs.get(layout.primaryItemOutput().id()),
                    tag.getCompound("Output"),
                    access);
        }
        if (tag.contains("Fluids")) {
            CompoundTag fluids = tag.getCompound("Fluids");
            tanks.forEach((key, tank) -> readTank(tank, fluids.getCompound(key), access));
        } else if (tag.contains("MiningFluid") && primaryTank() != null) {
            readTank(primaryTank(), tag.getCompound("MiningFluid"), access);
        }
    }

    private static void readItems(
            ItemStackHandler inventory, CompoundTag data, HolderLookup.Provider access) {
        if (data.getInt("Size") == inventory.getSlots()) inventory.deserializeNBT(access, data);
    }

    private static void readTank(FluidTank tank, CompoundTag stored, HolderLookup.Provider access) {
        tank.readFromNBT(access, stored);
        if (tank.getFluidAmount() > tank.getCapacity()) {
            tank.setFluid(tank.getFluid().copyWithAmount(tank.getCapacity()));
        }
    }

    @Override
    public CompoundTag getUpdateTag(HolderLookup.Provider access) {
        CompoundTag tag = new CompoundTag();
        if (profileId != null && layout != null) {
            if (componentsDirty && level instanceof ServerLevel server) {
                Profile p = liveProfile();
                if (p != null) refreshComponents(server, p, worldPosition);
            }
            saveIdentity(tag);
            tag.putString("WorkState", reason);
            if (appearance.modeled()) {
                tag.put("ResolvedVisual", appearance.saveVisualSync());
            } else {
                tag.put("ResolvedVisual", CustomDrillAppearance.empty().saveVisualSync());
            }
            tag.putDouble("KineticShaftPx", syncedKineticShaftPx);
            ListTag tooltips = new ListTag();
            for (String line : syncedComponentTooltips) tooltips.add(StringTag.valueOf(line));
            tag.put("ComponentTooltips", tooltips);
        }
        return tag;
    }

    @Override
    public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
