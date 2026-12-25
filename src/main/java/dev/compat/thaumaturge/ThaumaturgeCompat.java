package dev.compat.thaumaturge;

import com.leclowndu93150.thaumaturge.api.aspect.AspectInstance;
import com.leclowndu93150.thaumaturge.api.aspect.AspectList;
import com.leclowndu93150.thaumaturge.api.aspect.IAspect;
import com.leclowndu93150.thaumaturge.api.aura.AuraHelper;
import com.leclowndu93150.thaumaturge.api.essentia.EssentiaCapabilities;
import com.leclowndu93150.thaumaturge.api.essentia.EssentiaPull;
import com.leclowndu93150.thaumaturge.api.essentia.IEssentiaConduit;
import com.leclowndu93150.thaumaturge.api.essentia.IEssentiaStorage;
import com.leclowndu93150.thaumaturge.content.essentia.flow.EssentiaFlowHandler;
import dev.drill.custom.CustomDrillBlocks;
import dev.drill.custom.CustomDrillEntity;
import dev.drill.custom.CustomDrillExternal;
import dev.drill.custom.CustomDrillRuntime.Filter;
import dev.drill.custom.CustomDrillRuntime.NamedPort;
import dev.drill.custom.CustomDrillRuntime.PortType;
import java.util.Optional;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceKey;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.level.Level;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;

/** Optional Thaumaturge aura and essentia capability adapter. */
public final class ThaumaturgeCompat {
    private static final int INTAKE_SUCTION = 128;

    private ThaumaturgeCompat() {}

    public static CustomDrillExternal.Tank createTank(
            NamedPort port, Supplier<HolderLookup.Provider> registries) {
        return createTank(port, registries, () -> {});
    }

    public static CustomDrillExternal.Tank createTank(
            NamedPort port,
            Supplier<HolderLookup.Provider> registries,
            @Nullable Runnable onChanged) {
        return new EssentiaTank(port, registries, onChanged == null ? () -> {} : onChanged);
    }

    public static void registerCapabilities(
            RegisterCapabilitiesEvent event, net.minecraft.world.level.block.Block... blocks) {
        event.registerBlock(
                EssentiaCapabilities.STORAGE,
                (level, pos, state, be, side) -> {
                    var core = CustomDrillBlocks.getEntity(level, pos, state);
                    Object view =
                            core == null
                                    ? null
                                    : core.externalCapabilityAt(
                                            state, side, CustomDrillExternal.Kind.ESSENTIA);
                    return view instanceof IEssentiaStorage storage ? storage : null;
                },
                blocks);
        EssentiaCapabilities.registerConduitBlock(
                event,
                (level, pos, state, be, side) -> {
                    if (side == null) return null;
                    var core = CustomDrillBlocks.getEntity(level, pos, state);
                    if (core == null) return null;
                    Object view =
                            core.externalCapabilityAt(
                                    state, side, CustomDrillExternal.Kind.ESSENTIA);
                    return view instanceof EssentiaTank tank ? tank.conduit(side) : null;
                },
                blocks);
    }

    public static void tick(ServerLevel level, CustomDrillEntity drill) {
        if (level.getGameTime() % 5L != 0L) return;
        var layout = drill.layout();
        if (layout == null) return;
        var state = drill.getBlockState();
        Direction front = state.getValue(CustomDrillBlocks.FACING);
        for (NamedPort port : layout.ports()) {
            if (port.type() != PortType.ESSENTIA_IN) continue;
            BlockPos pos = CustomDrillBlocks.portCell(drill.getBlockPos(), front, port.connector());
            Direction face = port.connector().side().worldSide(front);
            IEssentiaConduit own = level.getCapability(EssentiaCapabilities.CONDUIT, pos, face);
            if (own instanceof EssentiaConduit conduit) conduit.pullFromNeighbour(level, pos);
        }
    }

    public static float availableVis(Level level, BlockPos pos) {
        return AuraHelper.getVis(level, pos);
    }

    public static float drainVis(Level level, BlockPos pos, float amount) {
        return AuraHelper.drainVis(level, pos, amount, false);
    }

    private static final class EssentiaTank implements CustomDrillExternal.Tank, IEssentiaStorage {
        private final NamedPort port;
        private final boolean input;
        private final Supplier<HolderLookup.Provider> registries;
        private final Runnable onChanged;
        private final EssentiaConduit[] conduits = new EssentiaConduit[Direction.values().length];
        @Nullable private ResourceLocation aspectId;
        private int amount;
        private long revision;

        EssentiaTank(
                NamedPort port, Supplier<HolderLookup.Provider> registries, Runnable onChanged) {
            this.port = port;
            this.input = port.type() == PortType.ESSENTIA_IN;
            this.registries = registries;
            this.onChanged = onChanged;
        }

        EssentiaConduit conduit(Direction side) {
            int index = side.ordinal();
            EssentiaConduit view = conduits[index];
            if (view == null) {
                view = new EssentiaConduit(this, side);
                conduits[index] = view;
            }
            return view;
        }

        @Nullable
        private Holder.Reference<IAspect> holder(@Nullable ResourceLocation id) {
            if (id == null) return null;
            HolderLookup.Provider access = registries.get();
            if (access == null) return null;
            Optional<? extends Holder.Reference<IAspect>> found =
                    access.lookup(IAspect.REGISTRY_KEY)
                            .flatMap(
                                    lookup ->
                                            lookup.get(
                                                    ResourceKey.create(IAspect.REGISTRY_KEY, id)));
            return found.orElse(null);
        }

        private static ResourceLocation idOf(Holder<IAspect> holder) {
            return holder.unwrapKey().map(ResourceKey::location).orElse(null);
        }

        private static boolean matchesFilter(
                Holder<IAspect> holder, ResourceLocation id, Filter filter) {
            if (filter == null) return true;
            if (filter.tag()) return holder.is(TagKey.create(IAspect.REGISTRY_KEY, filter.id()));
            return filter.id().equals(id);
        }

        private boolean acceptsHolder(Holder<IAspect> holder) {
            ResourceLocation id = idOf(holder);
            return id != null && matchesFilter(holder, id, port.filter());
        }

        private boolean portAccepts(ResourceLocation id) {
            Holder.Reference<IAspect> holder = holder(id);
            return holder != null && matchesFilter(holder, id, port.filter());
        }

        private boolean canTake(ResourceLocation id) {
            return aspectId == null || aspectId.equals(id);
        }

        private boolean hasRoom() {
            return amount < port.capacity();
        }

        @Nullable
        private Holder<IAspect> heldHolder() {
            return aspectId == null || amount <= 0 ? null : holder(aspectId);
        }

        @Override
        public boolean available() {
            return true;
        }

        @Override
        public long capacity() {
            return port.capacity();
        }

        @Override
        public long amount() {
            return amount;
        }

        @Nullable
        @Override
        public ResourceLocation contentId() {
            return aspectId;
        }

        @Override
        public boolean matches(Filter filter) {
            Holder.Reference<IAspect> holder = holder(aspectId);
            return holder != null && amount > 0 && matchesFilter(holder, aspectId, filter);
        }

        @Override
        public boolean accepts(ResourceLocation id) {
            return portAccepts(id);
        }

        @Override
        public long insert(ResourceLocation id, long amount, boolean simulate) {
            if (amount <= 0 || id == null || !portAccepts(id)) return 0;
            Holder.Reference<IAspect> holder = holder(id);
            if (holder == null) return 0;
            if (aspectId != null && !aspectId.equals(id)) return 0;
            int accepted = (int) Math.min(amount, Math.max(0, port.capacity() - this.amount));
            if (!simulate && accepted > 0) {
                aspectId = id;
                this.amount += accepted;
                revision++;
                onChanged.run();
            }
            return accepted;
        }

        @Override
        public long extract(ResourceLocation id, long amount, boolean simulate) {
            if (amount <= 0 || aspectId == null || this.amount <= 0) return 0;
            if (id != null && !id.equals(aspectId)) return 0;
            int taken = (int) Math.min(amount, this.amount);
            if (!simulate && taken > 0) {
                this.amount -= taken;
                if (this.amount <= 0) aspectId = null;
                revision++;
                onChanged.run();
            }
            return taken;
        }

        @Override
        public Object capabilityView() {
            return this;
        }

        @Override
        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            if (aspectId != null && amount > 0) {
                tag.putString("Aspect", aspectId.toString());
                tag.putInt("Amount", amount);
            }
            return tag;
        }

        @Override
        public void load(CompoundTag tag) {
            aspectId = ResourceLocation.tryParse(tag.getString("Aspect"));
            int stored = tag.getInt("Amount");
            amount = aspectId == null || stored <= 0 ? 0 : Math.min(port.capacity(), stored);
            if (amount == 0) aspectId = null;
            revision++;
        }

        @Override
        public AspectList contents() {
            if (aspectId == null || amount <= 0) return AspectList.EMPTY;
            Holder.Reference<IAspect> holder = holder(aspectId);
            return holder == null
                    ? AspectList.EMPTY
                    : AspectList.of(new AspectInstance(holder, amount));
        }

        @Override
        public int amount(Holder<IAspect> aspect) {
            if (aspectId == null || amount <= 0 || aspect == null) return 0;
            return aspectId.equals(idOf(aspect)) ? amount : 0;
        }

        @Override
        public int insert(Holder<IAspect> aspect, int amount, boolean simulate) {
            if (!input || aspect == null || amount <= 0 || !acceptsHolder(aspect)) return 0;
            ResourceLocation id = idOf(aspect);
            if (id == null) return 0;
            return (int) insert(id, amount, simulate);
        }

        @Override
        public int extract(Holder<IAspect> aspect, int amount, boolean simulate) {
            if (input || aspect == null || amount <= 0 || aspectId == null) return 0;
            if (!aspectId.equals(idOf(aspect))) return 0;
            return (int) extract(aspectId, amount, simulate);
        }

        @Override
        public long contentRevision() {
            return revision;
        }
    }

    /**
     * Sided conduit view over one essentia tank. Input ports follow the native active-intake
     * contract (pull/suction and one-unit extraction from an adjacent conduit); output ports follow
     * the native passive-source contract (release/extract only). All mutating calls are simulated
     * before they commit and never change the authoritative tank in simulation.
     */
    private static final class EssentiaConduit implements IEssentiaConduit {
        private final EssentiaTank tank;
        private final Direction face;

        EssentiaConduit(EssentiaTank tank, Direction face) {
            this.tank = tank;
            this.face = face;
        }

        @Override
        public int insert(Holder<IAspect> aspect, int amount, Direction side, boolean simulate) {
            if (amount <= 0 || side != face || aspect == null || !tank.input) return 0;
            ResourceLocation id = EssentiaTank.idOf(aspect);
            if (id == null) return 0;
            return (int) Math.min(Integer.MAX_VALUE, tank.insert(id, amount, simulate));
        }

        @Override
        public int extract(Holder<IAspect> aspect, int amount, Direction side, boolean simulate) {
            if (amount <= 0 || side != face || aspect == null || tank.input) return 0;
            ResourceLocation id = EssentiaTank.idOf(aspect);
            if (id == null) return 0;
            return (int) Math.min(Integer.MAX_VALUE, tank.extract(id, amount, simulate));
        }

        @Nullable
        @Override
        public Holder<IAspect> heldAspect(@Nullable Direction side) {
            return side == face ? tank.heldHolder() : null;
        }

        @Override
        public int heldAmount(@Nullable Direction side) {
            return side == face ? tank.amount : 0;
        }

        @Override
        public EssentiaPull pull(@Nullable Direction side) {
            if (side != face || !tank.input || !tank.hasRoom()) return EssentiaPull.NONE;
            Holder<IAspect> wanted = null;
            if (tank.aspectId != null) {
                if (!tank.portAccepts(tank.aspectId)) return EssentiaPull.NONE;
                wanted = tank.holder(tank.aspectId);
                if (wanted == null) return EssentiaPull.NONE;
            } else {
                Filter filter = tank.port.filter();
                if (filter != null && !filter.tag()) {
                    wanted = tank.holder(filter.id());
                    if (wanted == null) return EssentiaPull.NONE;
                }
            }
            return wanted == null
                    ? EssentiaPull.any(INTAKE_SUCTION)
                    : EssentiaPull.of(wanted, INTAKE_SUCTION);
        }

        @Override
        public int pullThreshold() {
            return 0;
        }

        @Override
        public boolean releasesOn(Direction side) {
            return side == face && !tank.input;
        }

        @Override
        public boolean receivesOn(Direction side) {
            return side == face && tank.input;
        }

        @Override
        public boolean connectsOn(Direction side) {
            return side == face;
        }

        @Override
        public int roomFor(Holder<IAspect> aspect, Direction side) {
            if (side != face || aspect == null || !tank.input) return 0;
            ResourceLocation id = EssentiaTank.idOf(aspect);
            if (id == null || !tank.portAccepts(id) || !tank.canTake(id)) return 0;
            return (int)
                    Math.min(
                            Integer.MAX_VALUE,
                            Math.max(0L, (long) tank.port.capacity() - tank.amount));
        }

        void pullFromNeighbour(ServerLevel level, BlockPos pos) {
            if (!tank.input) return;
            EssentiaPull own = pull(face);
            int suction = own.strength();
            if (suction <= 0) return;
            Direction neighborFace = face.getOpposite();
            IEssentiaConduit source =
                    EssentiaFlowHandler.conduit(level, pos.relative(face), neighborFace);
            if (source == null
                    || !source.connectsOn(neighborFace)
                    || !source.releasesOn(neighborFace)) return;
            if (source.pull(neighborFace).strength() >= suction || suction < source.pullThreshold())
                return;
            Holder<IAspect> offered = source.heldAspect(neighborFace);
            if (offered == null || source.heldAmount(neighborFace) < 1) return;
            Holder<IAspect> wanted = own.aspect();
            if (wanted != null && !wanted.equals(offered)) return;
            ResourceLocation id = EssentiaTank.idOf(offered);
            if (id == null || !tank.portAccepts(id) || !tank.canTake(id)) return;
            if (source.extract(offered, 1, neighborFace, true) < 1) return;
            if (tank.insert(id, 1, true) < 1) return;
            int taken = source.extract(offered, 1, neighborFace, false);
            if (taken < 1) return;
            long inserted = tank.insert(id, taken, false);
            if (inserted < taken) {
                source.insert(offered, (int) (taken - inserted), neighborFace, false);
            }
        }
    }
}
