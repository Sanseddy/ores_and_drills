package dev.drill.custom;

import com.google.gson.JsonObject;
import dev.drill.custom.CustomDrillProfiles.Layout;
import dev.drill.custom.CustomDrillRuntime.Effects;
import dev.drill.custom.CustomDrillRuntime.NamedPort;
import dev.drill.custom.CustomDrillRuntime.PortType;
import dev.drill.custom.CustomDrillRuntime.Unit;
import dev.drill.custom.CustomDrillProfiles.Profile;
import dev.recipe.DrillMiningFluid;
import dev.recipe.DrillMiningInput;
import dev.recipe.DrillMiningRecipe;
import dev.recipe.DrillMiningRecipes;
import dev.registry.ModBlockEntities;
import dev.registry.ModBlocks;
import dev.world.block.entity.drill.OreScanner;
import dev.world.block.entity.drill.DrillModuleMath;
import dev.world.level.levelgen.OreDepositData;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.HolderLookup;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.protocol.game.ClientboundBlockEntityDataPacket;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.GsonHelper;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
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
    private static final int PRODUCTIVITY_BAR = 100;
    private ResourceLocation profileId;
    private String profileName = "";
    private Layout layout;
    private final Map<String,FluidTank> tanks = new LinkedHashMap<>();
    private final Map<String,IFluidHandler> tankPorts = new LinkedHashMap<>();
    private final Map<String,ItemStackHandler> outputs = new LinkedHashMap<>();
    private final Map<String,IItemHandler> outputPorts = new LinkedHashMap<>();
    private final Map<String,Integer> exportSlots = new LinkedHashMap<>();
    private ItemStackHandler modules = new ItemStackHandler(0);
    private final AnimatableInstanceCache animationCache = GeckoLibUtil.createInstanceCache(this);
    private CustomDrillAppearance appearance = CustomDrillAppearance.empty();
    private Map<String,JsonObject> syncedExtensions = Map.of();
    private int comparator = -1;
    private int cachedOutputSignal;
    private boolean outputComparatorDirty = true;
    private int effectiveEnergyCost;
    private int effectiveProductivity;
    private int progressCarry;
    private int stored;
    private int productivityCarry;
    private boolean noKitDrop;
    private int progress;
    private long nextScan;
    private List<OreScanner.RectangularTarget> targets = List.of();
    private Profile lastProfile;
    private Candidate current;
    private String reason = "unconfigured";

    private record Candidate(OreScanner.Target target, BlockState block, BlockState source,
                             DrillMiningRecipe recipe, DrillMiningFluid fluid) {}

    private final IEnergyStorage energyPort = new IEnergyStorage() {
        @Override public int receiveEnergy(int maxReceive, boolean simulate) {
            if (!canReceive() || maxReceive <= 0) return 0;
            int amount = Math.min(maxReceive, getMaxEnergyStored() - stored);
            if (!simulate && amount > 0) {
                stored += amount;
                setChanged();
            }
            return amount;
        }
        @Override public int extractEnergy(int amount, boolean simulate) { return 0; }
        @Override public int getEnergyStored() { return stored; }
        @Override public int getMaxEnergyStored() { return layout == null ? 0 : layout.energyCapacity(); }
        @Override public boolean canExtract() { return false; }
        @Override public boolean canReceive() { return !isRemoved() && liveProfile() != null; }
    };

    public CustomDrillEntity(BlockPos pos, BlockState state) {
        super(ModBlockEntities.CUSTOM_DRILL.get(), pos, state);
    }

    @Nullable public Layout layout() { return layout; }
    @Nullable public ResourceLocation profileId() { return profileId; }
    public JsonObject extension(String key) {
        Profile p = level != null && !level.isClientSide ? liveProfile() : null;
        if (p != null) return p.extension(key);
        JsonObject source = syncedExtensions.get(key);
        return source == null ? new JsonObject() : source.deepCopy();
    }
    public String workState() { return reason; }
    public boolean working() { return reason.equals("mining"); }
    public CustomDrillAppearance appearance() { return appearance; }

    @Override public AnimatableInstanceCache getAnimatableInstanceCache() { return animationCache; }
    @Override public void registerControllers(AnimatableManager.ControllerRegistrar controllers) {
        CustomDrillAppearance.registerAnimations(this,controllers);
    }

    public IEnergyStorage energyInput() { return energyPort; }
    @Nullable public IFluidHandler fluidInput() {
        NamedPort primary = layout == null ? null : layout.primaryFluidInput();
        return primary == null ? null : tankPorts.get(primary.id());
    }
    public IItemHandler outputItems() { return outputPorts.get(layout.primaryItemOutput().id()); }
    @Nullable public IFluidHandler fluidAt(BlockState state, @Nullable Direction side) {
        if (layout == null) return null;
        for (NamedPort port : layout.ports())
            if (port.fluid() && CustomDrillBlocks.atPort(state,port.connector(),side)) return tankPorts.get(port.id());
        return null;
    }
    @Nullable public IItemHandler itemsAt(BlockState state,@Nullable Direction side) {
        if (layout == null) return null;
        for (NamedPort port : layout.ports())
            if (port.type()==PortType.ITEMS_OUT && CustomDrillBlocks.atPort(state,port.connector(),side))
                return outputPorts.get(port.id());
        return null;
    }
    @Nullable public IEnergyStorage energyAt(BlockState state,@Nullable Direction side) {
        if (layout == null || layout.energyCapacity() == 0) return null;
        for (NamedPort port : layout.ports())
            if (port.type()==PortType.ENERGY_IN && CustomDrillBlocks.atPort(state,port.connector(),side))
                return energyPort;
        return null;
    }

    public List<String> tankIds() { return List.copyOf(tanks.keySet()); }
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
    public ItemStackHandler modules() { return modules; }
    public int moduleSlots() { return layout == null ? 0 : layout.moduleSlots(); }
    public List<String> outputIds() { return List.copyOf(outputs.keySet()); }
    @Nullable public ItemStackHandler outputBuffer(String id) { return outputs.get(id); }

    void install(Profile profile) {
        profileId = profile.id();
        profileName = profile.name();
        layout = profile.layout();
        syncedExtensions = profile.extensions();
        appearance = profile.appearance();
        resetStorage();
        setChanged();
    }

    private void resetStorage() {
        tanks.clear();
        tankPorts.clear();
        outputs.clear();
        outputComparatorDirty = true;
        outputPorts.clear();
        exportSlots.clear();
        modules = new ItemStackHandler(moduleSlots()) {
            @Override public boolean isItemValid(int slot, ItemStack stack) {
                Profile p = liveProfile();
                return p != null && p.options().modules().effect(stack) != null;
            }
            @Override public int getSlotLimit(int slot) { return 1; }
            @Override protected void onContentsChanged(int slot) { setChanged(); }
        };
        if (layout == null) return;
        for (NamedPort port : layout.ports()) {
            if (port.fluid()) {
                FluidTank tank = new FluidTank(port.capacity(),
                        stack -> port.filter() == null || port.filter().matches(stack)) {
                    @Override protected void onContentsChanged() { setChanged(); }
                };
                tanks.put(port.id(),tank);
                tankPorts.put(port.id(),wrapTank(port,tank));
            } else if (port.type() == PortType.ITEMS_OUT) {
                ItemStackHandler buffer = new ItemStackHandler(port.capacity()) {
                    @Override public boolean isItemValid(int slot,ItemStack stack) {
                        return port.filter() == null || port.filter().matches(stack);
                    }
                    @Override protected void onContentsChanged(int slot) {
                        outputComparatorDirty = true;
                        setChanged();
                    }
                };
                outputs.put(port.id(),buffer);
                outputPorts.put(port.id(),wrapItems(buffer));
            }
        }
    }

    private IFluidHandler wrapTank(NamedPort port,FluidTank tank) {
        boolean input = port.type() == PortType.FLUID_IN;
        return new IFluidHandler() {
            @Override public int getTanks() { return 1; }
            @Override public FluidStack getFluidInTank(int index) {
                return index == 0 ? tank.getFluid().copy() : FluidStack.EMPTY;
            }
            @Override public int getTankCapacity(int index) { return index == 0 ? tank.getCapacity() : 0; }
            @Override public boolean isFluidValid(int index,FluidStack stack) {
                return index == 0 && input && !isRemoved() && liveProfile() != null && tank.isFluidValid(stack);
            }
            @Override public int fill(FluidStack stack,FluidAction action) {
                return isFluidValid(0,stack) ? tank.fill(stack,action) : 0;
            }
            @Override public FluidStack drain(FluidStack stack,FluidAction action) {
                return input || isRemoved() ? FluidStack.EMPTY : tank.drain(stack,action);
            }
            @Override public FluidStack drain(int amount,FluidAction action) {
                return input || isRemoved() ? FluidStack.EMPTY : tank.drain(amount,action);
            }
        };
    }

    private IItemHandler wrapItems(ItemStackHandler buffer) {
        return new IItemHandler() {
            @Override public int getSlots() { return buffer.getSlots(); }
            @Override public ItemStack getStackInSlot(int slot) {
                return isRemoved() ? ItemStack.EMPTY : buffer.getStackInSlot(slot).copy();
            }
            @Override public ItemStack insertItem(int slot,ItemStack stack,boolean simulate) { return stack; }
            @Override public ItemStack extractItem(int slot,int amount,boolean simulate) {
                return isRemoved() ? ItemStack.EMPTY : buffer.extractItem(slot,amount,simulate);
            }
            @Override public int getSlotLimit(int slot) { return buffer.getSlotLimit(slot); }
            @Override public boolean isItemValid(int slot,ItemStack stack) { return false; }
        };
    }

    @Nullable private Profile liveProfile() {
        Profile p = CustomDrillProfiles.get(profileId);
        return p != null && p.layout().equals(layout) ? p : null;
    }

    public static void tick(Level level, BlockPos pos, BlockState state, CustomDrillEntity drill) {
        if (!(level instanceof ServerLevel server) || !state.is(ModBlocks.CUSTOM_DRILL.get())) return;
        boolean wasWorking = drill.working();
        Profile previous = drill.lastProfile;
        String oldReason = drill.reason;
        drill.work(server,state.getValue(CustomDrillBlocks.FACING));
        boolean working = drill.working();
        if (previous != drill.lastProfile && drill.lastProfile != null) {
            var profile = drill.lastProfile;
            CustomDrillBlocks.syncModeled(server,pos,state.getValue(CustomDrillBlocks.FACING),
                    profile.layout(),drill.appearance.modeled());
        }
        CustomDrillAppearance.playWorkEffects(server,pos,drill.appearance,wasWorking,working);
        if (!oldReason.equals(drill.reason) || previous != drill.lastProfile) {
            BlockState current = drill.getBlockState();
            server.sendBlockUpdated(pos,current,current,Block.UPDATE_CLIENTS);
        }
        int signal = drill.comparatorSignal();
        if (signal != drill.comparator) {
            drill.comparator = signal;
            server.updateNeighbourForOutputSignal(pos,state.getBlock());
        }
    }

    public int comparatorSignal() {
        Profile p = liveProfile();
        if (p == null) return 0;
        return switch(p.options().redstone().comparator()) {
            case ENERGY -> analog(stored,layout.energyCapacity());
            case PROGRESS -> analog(progress,p.cycleTicks());
            case WORKING -> working() ? 15 : 0;
            case FLUID -> analog(tanks.values().stream().mapToInt(FluidTank::getFluidAmount).sum(),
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
                if (!stack.isEmpty()) fullness += (double)stack.getCount() / stack.getMaxStackSize();
            }
            slots += buffer.getSlots();
        }
        cachedOutputSignal = slots == 0 || fullness <= 0 ? 0 : Math.min(15,1+(int)(14*fullness/slots));
        outputComparatorDirty = false;
        return cachedOutputSignal;
    }

    private static int analog(int value,int capacity) {
        return value <= 0 || capacity <= 0 ? 0 : Math.min(15,1+(int)(14L*value/capacity));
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
            lastProfile = p;
            syncedExtensions = p.extensions();
            appearance = p.appearance();
            clearCycle();
            nextScan = now;
            targets = List.of();
            setChanged();
        }
        if (now % 8 == 0) export(level,front);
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
            targets = OreScanner.scanRectangular(level,worldPosition,front,layout.width(),
                    layout.depth(),p.margin(),p.scanDepth(),p.tier());
        }

        Effects effects = Effects.NONE;
        for (int slot = 0; slot < modules.getSlots(); slot++) {
            Effects module = p.options().modules().effect(modules.getStackInSlot(slot));
            if (module != null) effects = effects.add(module);
        }
        effectiveProductivity = Math.min(400,p.productivityPercent() + effects.productivity());
        effectiveEnergyCost = DrillModuleMath.energyCost(p.energyPerTick(),effects.energy());
        var mode = p.options().redstone().mode();
        if (mode != CustomDrillRuntime.RedstoneMode.IGNORE
                && level.hasNeighborSignal(worldPosition) != (mode == CustomDrillRuntime.RedstoneMode.HIGH)) {
            reason = "redstone";
            return;
        }
        int accrued = productivityCarry + effectiveProductivity;
        int copies = 1 + accrued / PRODUCTIVITY_BAR;
        if (current != null && !isCurrent(level,p,current)) clearCycle();
        if (current == null) current = select(level,p,copies);
        if (current == null) return;
        if (!byproductsFit(p)) {
            reason = "byproduct";
            return;
        }
        if (outputFor(current.target().result(),current.target().maxCount(),copies) == null) {
            reason = "output";
            return;
        }
        if (stored < effectiveEnergyCost) {
            reason = "energy";
            return;
        }

        int depth = worldPosition.getY() - current.target().pos().getY();
        int speed = (int)Math.clamp((100L + effects.speed())*p.options().conditions().speedAt(level.dimension().location(),depth)/100L,20,400);
        int advance = progressCarry + speed;
        boolean completing = progress + advance / 100 >= p.cycleTicks();
        Map<String,Integer> costs = planFluidCosts(p,current.fluid(),completing);
        if (costs == null) {
            reason = "fluid";
            return;
        }
        reason = "mining";
        if (!completing) {
            spend(costs);
            progress += advance / 100;
            progressCarry = advance % 100;
            return;
        }
        ItemStack mined = mine(level,current,copies);
        if (mined.isEmpty()) {
            reason = "ore_changed";
            clearCycle();
            nextScan = now + 1;
            return;
        }
        // Reserve buffers before mining; pay cycle costs and fill outputs only when ore was removed.
        spend(costs);
        put(mined,copies);
        fillByproducts(p);
        productivityCarry = accrued % PRODUCTIVITY_BAR;
        progress = Math.min(p.cycleTicks()-1,progress + advance / 100 - p.cycleTicks());
        progressCarry = advance % 100;
        if (!isCurrent(level,p,current)) current = null;
        setChanged();
    }

    private void clearCycle() {
        progress = 0;
        progressCarry = 0;
        current = null;
    }

    @Nullable private Candidate select(ServerLevel level, Profile p, int copies) {
        boolean needsFluid = false;
        boolean outputFull = false;
        for (OreScanner.RectangularTarget snapshot : targets) {
            OreScanner.Target t = snapshot.target();
            BlockPos pos = t.pos();
            if (t.remainingInVein() <= 0 || !level.hasChunkAt(pos) || !p.options().conditions().allowsTarget(pos))
                continue;
            BlockState block = level.getBlockState(pos);
            BlockState source = DrillMiningRecipes.sourceState(level,pos);
            if (block != snapshot.block() || source != snapshot.source()
                    || block.isAir() || block.hasBlockEntity()
                    || block.is(ModBlocks.ORE_DEPOSIT.get()) && OreDepositData.remainingOreAt(level,pos) <= 0
                    || !p.tier().canHarvest(source)) continue;
            DrillMiningRecipe recipe = DrillMiningRecipes.find(level,source);
            if (recipe == null || !recipe.matches(new DrillMiningInput(
                    source,worldPosition,pos,p.tier().recipeLevel()),level)) continue;
            DrillMiningFluid fluid = recipe.fluid().orElse(null);
            if (planFluidCosts(p,fluid,false) == null) { needsFluid = true; continue; }
            if (outputFor(t.result(),t.maxCount(),copies) == null) { outputFull = true; continue; }
            return new Candidate(t,block,source,recipe,fluid);
        }
        reason = outputFull ? "output" : needsFluid ? "fluid" : "no_ore";
        return null;
    }

    private boolean isCurrent(ServerLevel level, Profile p, Candidate c) {
        BlockPos pos = c.target().pos();
        if (!level.hasChunkAt(pos) || !p.options().conditions().allowsTarget(pos)
                || level.getBlockState(pos) != c.block()) return false;
        if (c.block().is(ModBlocks.ORE_DEPOSIT.get()) && OreDepositData.remainingOreAt(level,pos) <= 0) return false;
        BlockState source = DrillMiningRecipes.sourceState(level,pos);
        return source == c.source() && DrillMiningRecipes.find(level,source) == c.recipe()
                && c.recipe().matches(new DrillMiningInput(source,worldPosition,pos,p.tier().recipeLevel()),level);
    }

    @Nullable private Map<String,Integer> planFluidCosts(Profile profile,
            @Nullable DrillMiningFluid recipe,boolean completing) {
        var resources = profile.options().resources();
        if (resources.isEmpty() && recipe == null) return Map.of();
        Map<String,Integer> pay = new LinkedHashMap<>();
        Map<String,Integer> total = new LinkedHashMap<>();
        for (var use : resources) {
            FluidTank tank = tanks.get(use.tank());
            if (tank == null || tank.getFluidAmount() < use.minimum() || !use.fluid().matches(tank.getFluid()))
                return null;
            // Do not drain tick costs into the amount reserved for a completed cycle.
            int needed = total.merge(use.tank(),use.amount(),Integer::sum);
            if (tank.getFluidAmount() < needed) return null;
            if (completing || use.unit()==Unit.TICK) pay.merge(use.tank(),use.amount(),Integer::sum);
        }
        if (recipe == null) return pay;
        for (var port : layout.ports()) {
            if (port.type()!=PortType.FLUID_IN) continue;
            FluidTank tank = tanks.get(port.id());
            if (tank != null && recipe.test(tank.getFluid())
                    && tank.getFluidAmount() - total.getOrDefault(port.id(),0) >= recipe.amount()) {
                if (completing) pay.merge(port.id(),recipe.amount(),Integer::sum);
                return pay;
            }
        }
        return null;
    }

    private void spend(Map<String,Integer> costs) {
        stored -= effectiveEnergyCost;
        costs.forEach((id,amount)->tanks.get(id).drain(amount,IFluidHandler.FluidAction.EXECUTE));
        setChanged();
    }

    private boolean byproductsFit(Profile p) {
        for (var product : p.options().byproducts()) {
            FluidTank tank = tanks.get(product.tank());
            if (tank.fill(new FluidStack(BuiltInRegistries.FLUID.get(product.fluid()),product.amount()),
                    IFluidHandler.FluidAction.SIMULATE) != product.amount()) return false;
        }
        return true;
    }

    private void fillByproducts(Profile p) {
        for (var product : p.options().byproducts()) {
            tanks.get(product.tank()).fill(new FluidStack(BuiltInRegistries.FLUID.get(product.fluid()),product.amount()),
                    IFluidHandler.FluidAction.EXECUTE);
        }
    }

    private ItemStack mine(ServerLevel level, Candidate c, int copies) {
        BlockPos pos = c.target().pos();
        if (c.block().is(ModBlocks.ORE_DEPOSIT.get())) {
            return OreDepositData.mineOneIfAccepted(level,pos,c.recipe().result().orElse(null),
                    stack -> outputFor(stack,stack.getCount(),copies) != null);
        }
        ItemStack result = c.target().result();
        if (outputFor(result,result.getCount(),copies) == null) return ItemStack.EMPTY;
        return level.setBlock(pos,Blocks.AIR.defaultBlockState(),Block.UPDATE_ALL) ? result : ItemStack.EMPTY;
    }

    @Nullable private ItemStackHandler outputFor(ItemStack item,int count,int copies) {
        if (item.isEmpty()) return null;
        for (var output : outputs.values()) {
            long need = (long)Math.max(1,count)*copies;
            for (int i=0; i<output.getSlots(); i++) {
                if (!output.isItemValid(i,item)) continue;
                ItemStack existing = output.getStackInSlot(i);
                int limit = Math.min(item.getMaxStackSize(),output.getSlotLimit(i));
                if (existing.isEmpty()) need -= limit;
                else if (ItemStack.isSameItemSameComponents(item,existing))
                    need -= Math.max(0,limit-existing.getCount());
                if (need <= 0) return output;
            }
        }
        return null;
    }

    private void put(ItemStack item,int copies) {
        int left = item.getCount()*copies;
        var output = isRemoved() ? null : outputFor(item,item.getCount(),copies);
        if (output != null) {
            for (int pass=0; pass<2; pass++) for (int i=0; left>0 && i<output.getSlots(); i++) {
                if (output.getStackInSlot(i).isEmpty() != (pass==1)) continue;
                ItemStack request = item.copyWithCount(Math.min(left,item.getMaxStackSize()));
                ItemStack rest = output.insertItem(i,request,false);
                left -= request.getCount() - rest.getCount();
            }
        }
        // Preserve yield under a third-party synchronous callback changing capacity during removal.
        if (left > 0 && level instanceof ServerLevel server) {
            while (left > 0) {
                int count = Math.min(left,item.getMaxStackSize());
                Block.popResource(server,worldPosition,item.copyWithCount(count));
                left -= count;
            }
        }
    }

    private void export(ServerLevel level,Direction front) {
        for (NamedPort definition : layout.ports()) {
            var type = definition.type();
            if (type != PortType.ITEMS_OUT && type != PortType.FLUID_OUT) continue;
            Direction side = definition.connector().side().worldSide(front);
            BlockPos port = CustomDrillBlocks.portCell(worldPosition,front,definition.connector());
            BlockPos to = port.relative(side);
            if (!level.hasChunkAt(to)
                    || CustomDrillBlocks.getEntity(level,port,level.getBlockState(port)) != this) continue;
            if (type==PortType.FLUID_OUT) {
                if (tanks.get(definition.id()).getFluidAmount() <= 0) continue;
                var source = tankPorts.get(definition.id());
                var dest = level.getCapability(Capabilities.FluidHandler.BLOCK,to,side.getOpposite());
                if (dest != null && !tankPorts.containsValue(dest)) FluidUtil.tryFluidTransfer(dest,source,1000,true);
                continue;
            }
            var output = outputs.get(definition.id());
            int slot = -1;
            int cursor = exportSlots.getOrDefault(definition.id(),0);
            for (int j=0; j<output.getSlots(); j++) {
                int i = (cursor+j)%output.getSlots();
                if (!output.getStackInSlot(i).isEmpty()) { slot=i; break; }
            }
            if (slot < 0) continue;
            var dest = level.getCapability(Capabilities.ItemHandler.BLOCK,to,side.getOpposite());
            if (dest == null || outputPorts.containsValue(dest)) continue;
            ItemStack stack = output.getStackInSlot(slot);
            ItemStack rest = ItemHandlerHelper.insertItemStacked(dest,stack.copy(),false);
            if (rest.getCount()<stack.getCount()) output.setStackInSlot(slot,rest);
            exportSlots.put(definition.id(),(slot+1)%output.getSlots());
        }
    }

    public void withdraw(Player player) {
        for (var output : outputs.values()) {
            for (int slot=0; slot<output.getSlots(); slot++) {
                ItemStack stack = output.getStackInSlot(slot);
                if (stack.isEmpty()) continue;
                ItemStack remainder = stack.copy();
                player.getInventory().add(remainder);
                if (remainder.getCount()<stack.getCount()) output.setStackInSlot(slot,remainder);
            }
        }
    }

    private record OutputAt(ItemStackHandler buffer,int index) {}

    private OutputAt outputAt(int slot) {
        for (var buffer : outputs.values()) {
            if (slot >= 0 && slot < buffer.getSlots()) return new OutputAt(buffer,slot);
            slot -= buffer.getSlots();
        }
        throw new IndexOutOfBoundsException("Invalid aggregate output slot");
    }

    private final ItemStackHandler outputView = new ItemStackHandler(0) {
        @Override public int getSlots() {
            return outputs.values().stream().mapToInt(ItemStackHandler::getSlots).sum();
        }
        @Override public ItemStack getStackInSlot(int slot) {
            var at = outputAt(slot);
            return at.buffer.getStackInSlot(at.index);
        }
        @Override public void setStackInSlot(int slot,ItemStack stack) {
            var at = outputAt(slot);
            at.buffer.setStackInSlot(at.index,stack);
        }
        @Override public ItemStack extractItem(int slot,int amount,boolean simulate) {
            var at = outputAt(slot);
            return at.buffer.extractItem(at.index,amount,simulate);
        }
        @Override public ItemStack insertItem(int slot,ItemStack stack,boolean simulate) { return stack; }
        @Override public int getSlotLimit(int slot) {
            var at = outputAt(slot);
            return at.buffer.getSlotLimit(at.index);
        }
        @Override public boolean isItemValid(int slot,ItemStack stack) { return false; }
    };

    ResourceLocation debugProfileId() { return profileId; }
    String debugName() {
        Profile p = liveProfile();
        return p == null ? profileName : p.name();
    }
    ItemStackHandler debugOutput() { return outputView; }
    List<OreScanner.RectangularTarget> previewTargets() { return targets; }

    private FluidTank primaryTank() {
        NamedPort primary = layout == null ? null : layout.primaryFluidInput();
        return primary == null ? null : tanks.get(primary.id());
    }

    int debugValue(int index) {
        Profile p = liveProfile();
        FluidTank tank = primaryTank();
        FluidStack fluid = tank == null ? FluidStack.EMPTY : tank.getFluid();
        String status = p != null ? reason
                : CustomDrillProfiles.get(profileId) == null ? "missing" : "layout_changed";
        return switch (index) {
            case CustomDrillDebugMenu.STATUS -> CustomDrillDebugMenu.stateId(status);
            case CustomDrillDebugMenu.ENERGY -> stored;
            case CustomDrillDebugMenu.ENERGY_CAPACITY -> layout.energyCapacity();
            case CustomDrillDebugMenu.ENERGY_COST -> p == null ? 0
                    : lastProfile == p ? effectiveEnergyCost : p.energyPerTick();
            case CustomDrillDebugMenu.FLUID_ID ->
                    fluid.isEmpty() ? -1 : BuiltInRegistries.FLUID.getId(fluid.getFluid());
            case CustomDrillDebugMenu.FLUID_AMOUNT -> fluid.getAmount();
            case CustomDrillDebugMenu.FLUID_CAPACITY -> layout.fluidCapacity();
            case CustomDrillDebugMenu.PROGRESS -> p == null ? 0 : progress;
            case CustomDrillDebugMenu.CYCLE -> p == null ? 0 : p.cycleTicks();
            case CustomDrillDebugMenu.PRODUCTIVITY -> p == null ? 0
                    : lastProfile == p ? effectiveProductivity : p.productivityPercent();
            case CustomDrillDebugMenu.PRODUCTIVITY_CARRY -> productivityCarry;
            default -> 0;
        };
    }

    public Component status() {
        if (layout == null) return Component.translatableWithFallback(
                "message.ores_and_drills.custom_drill.missing", "Custom drill profile unavailable.");
        Profile p = liveProfile();
        int count = 0;
        for (var output : outputs.values())
            for (int i=0; i<output.getSlots(); i++) count += output.getStackInSlot(i).getCount();
        FluidTank tank = primaryTank();
        String status = p == null ? "offline" : reason;
        return Component.translatable(
                "message.ores_and_drills.custom_drill.status",
                profileName, Component.translatable("message.ores_and_drills.custom_drill.reason." + status),
                stored, layout.energyCapacity(), count, tank == null ? 0 : tank.getFluidAmount());
    }

    void suppressKitDrop() { noKitDrop = true; }

    void dropContents(ServerLevel level, BlockPos pos) {
        if (!noKitDrop) Block.popResource(level,pos,asKit());
        for (var output : outputs.values()) drop(level,pos,output);
        drop(level,pos,modules);
    }

    private static void drop(ServerLevel level,BlockPos pos,ItemStackHandler buffer) {
        for (int i=0; i<buffer.getSlots(); i++) {
            ItemStack stack = buffer.getStackInSlot(i);
            if (!stack.isEmpty()) Block.popResource(level,pos,stack);
            buffer.setStackInSlot(i,ItemStack.EMPTY);
        }
    }

    ItemStack asKit() {
        return profileId == null ? ItemStack.EMPTY : CustomDrillBlocks.kit(profileId,profileName);
    }

    @Override protected void saveAdditional(CompoundTag tag,HolderLookup.Provider access) {
        super.saveAdditional(tag,access);
        if (profileId == null || layout == null) return;
        saveIdentity(tag);
        tag.putInt("Energy",stored);
        tag.putInt("ProductivityCarry",productivityCarry);
        CompoundTag storedItems = new CompoundTag();
        outputs.forEach((id,buffer)->storedItems.put(id,buffer.serializeNBT(access)));
        tag.put("Outputs",storedItems);
        CompoundTag storedFluids = new CompoundTag();
        tanks.forEach((id,tank)->storedFluids.put(id,tank.writeToNBT(access,new CompoundTag())));
        tag.put("Fluids",storedFluids);
        tag.put("Modules",modules.serializeNBT(access));
    }

    private void saveIdentity(CompoundTag tag) {
        tag.putString("Profile",profileId.toString());
        tag.putString("ProfileName",profileName);
        tag.put("Layout",layout.save());
        CompoundTag sections = new CompoundTag();
        syncedExtensions.forEach((key,value)->sections.putString(key,value.toString()));
        tag.put("ProfileSections",sections);
    }

    @Override protected void loadAdditional(CompoundTag tag,HolderLookup.Provider access) {
        super.loadAdditional(tag,access);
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
        stored = Math.clamp(tag.getInt("Energy"),0,layout.energyCapacity());
        productivityCarry = Math.clamp(tag.getInt("ProductivityCarry"),0,PRODUCTIVITY_BAR-1);
        CompoundTag sections = tag.getCompound("ProfileSections");
        Map<String,JsonObject> read = new LinkedHashMap<>();
        for (String section : List.of("appearance","gui","jei")) {
            String json = sections.getString(section);
            if (json.isEmpty() || json.length() > 131_072) continue;
            try { read.put(section,GsonHelper.parse(json)); }
            catch (RuntimeException ignored) { /* do not use corrupted presentation */ }
        }
        if (identityChanged || !read.equals(syncedExtensions)) {
            syncedExtensions = Map.copyOf(read);
            try {
                appearance = CustomDrillAppearance.parse(id,layout.width(),layout.depth(),layout.height(),
                        read.getOrDefault("appearance",new JsonObject()));
            } catch (IllegalArgumentException ex) {
                appearance = CustomDrillAppearance.empty();
            }
        }
        if (tag.contains("WorkState")) reason = tag.getString("WorkState");
        if (tag.contains("Modules")) readItems(modules,tag.getCompound("Modules"),access);
        if (tag.contains("Outputs")) {
            CompoundTag buffers = tag.getCompound("Outputs");
            outputs.forEach((key,buffer)->readItems(buffer,buffers.getCompound(key),access));
        } else if (tag.contains("Output")) {
            readItems(outputs.get(layout.primaryItemOutput().id()),tag.getCompound("Output"),access);
        }
        if (tag.contains("Fluids")) {
            CompoundTag fluids = tag.getCompound("Fluids");
            tanks.forEach((key,tank)->readTank(tank,fluids.getCompound(key),access));
        } else if (tag.contains("MiningFluid") && primaryTank() != null) {
            readTank(primaryTank(),tag.getCompound("MiningFluid"),access);
        }
    }

    private static void readItems(ItemStackHandler inventory,CompoundTag data,HolderLookup.Provider access) {
        if (data.getInt("Size") == inventory.getSlots()) inventory.deserializeNBT(access,data);
    }

    private static void readTank(FluidTank tank,CompoundTag stored,HolderLookup.Provider access) {
        tank.readFromNBT(access,stored);
        if (tank.getFluidAmount() > tank.getCapacity()) {
            tank.setFluid(tank.getFluid().copyWithAmount(tank.getCapacity()));
        }
    }

    @Override public CompoundTag getUpdateTag(HolderLookup.Provider access) {
        CompoundTag tag = new CompoundTag();
        if (profileId != null && layout != null) {
            saveIdentity(tag);
            tag.putString("WorkState",reason);
        }
        return tag;
    }

    @Override public ClientboundBlockEntityDataPacket getUpdatePacket() {
        return ClientboundBlockEntityDataPacket.create(this);
    }
}
