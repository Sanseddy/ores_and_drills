package dev.drill.custom;

import dev.compat.mekanism.MekanismCompat;
import dev.compat.modern_industrialization.ModernIndustrializationCompat;
import dev.compat.thaumaturge.ThaumaturgeCompat;
import dev.drill.custom.CustomDrillRuntime.Filter;
import dev.drill.custom.CustomDrillRuntime.NamedPort;
import dev.drill.custom.CustomDrillRuntime.PortType;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import javax.annotation.Nullable;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.neoforged.fml.ModList;

/**
 * Soft bridge to optional typed storage APIs (Mekanism chemicals, Thaumaturge essentia, Modern
 * Industrialization EU). The main drill never links an optional mod class when it is absent.
 */
public final class CustomDrillExternal {
    private static final boolean MEKANISM = ModList.get().isLoaded("mekanism");
    private static final boolean THAUMATURGE = ModList.get().isLoaded("thaumaturge");
    private static final boolean MODERN_INDUSTRIALIZATION =
            ModList.get().isLoaded("modern_industrialization");
    public static final ResourceLocation EU_ID =
            ResourceLocation.fromNamespaceAndPath("ores_and_drills", "mi_eu");

    public enum Kind {
        CHEMICAL,
        ESSENTIA,
        MI_EU
    }

    /** One server-owned typed port buffer. Names are generic; optional mods supply the codec. */
    public interface Tank {
        boolean available();

        long capacity();

        long amount();

        @Nullable
        ResourceLocation contentId();

        /** Whether this tank's current content satisfies the configured filter. */
        boolean matches(Filter filter);

        /** Whether a typed value can enter this buffer (internal or capability direction). */
        boolean accepts(ResourceLocation id);

        long insert(ResourceLocation id, long amount, boolean simulate);

        long extract(ResourceLocation id, long amount, boolean simulate);

        /** Native capability object (IChemicalHandler, IEssentiaStorage or MIEnergyStorage). */
        @Nullable
        Object capabilityView();

        CompoundTag save();

        void load(CompoundTag tag);
    }

    private CustomDrillExternal() {}

    public static boolean available(Kind kind) {
        return switch (kind) {
            case CHEMICAL -> MEKANISM;
            case ESSENTIA -> THAUMATURGE;
            case MI_EU -> MODERN_INDUSTRIALIZATION;
        };
    }

    @Nullable
    public static Kind kind(PortType type) {
        return switch (type) {
            case CHEMICAL_IN, CHEMICAL_OUT -> Kind.CHEMICAL;
            case ESSENTIA_IN, ESSENTIA_OUT -> Kind.ESSENTIA;
            case MI_ENERGY_IN -> Kind.MI_EU;
            default -> null;
        };
    }

    public static boolean inputPort(PortType type) {
        return type == PortType.CHEMICAL_IN
                || type == PortType.ESSENTIA_IN
                || type == PortType.MI_ENERGY_IN;
    }

    public static void tick(ServerLevel level, CustomDrillEntity drill) {
        if (THAUMATURGE) ThaumaturgeCompat.tick(level, drill);
    }

    public static Tank create(NamedPort port, Supplier<HolderLookup.Provider> registries) {
        return create(port, registries, () -> {});
    }

    public static Tank create(
            NamedPort port,
            Supplier<HolderLookup.Provider> registries,
            @Nullable Runnable onChanged) {
        Runnable changed = onChanged == null ? () -> {} : onChanged;
        return switch (port.type()) {
            case CHEMICAL_IN, CHEMICAL_OUT ->
                    MEKANISM
                            ? MekanismCompat.createTank(port)
                            : new UnavailableTank(port.capacity());
            case ESSENTIA_IN, ESSENTIA_OUT ->
                    THAUMATURGE
                            ? ThaumaturgeCompat.createTank(port, registries, changed)
                            : new UnavailableTank(port.capacity());
            case MI_ENERGY_IN ->
                    MODERN_INDUSTRIALIZATION
                            ? ModernIndustrializationCompat.createTank(port)
                            : new UnavailableTank(port.capacity());
            default -> new UnavailableTank(port.capacity());
        };
    }

    public static void registerCapabilities(
            net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent event) {
        List<net.minecraft.world.level.block.Block> blocks = new ArrayList<>();
        blocks.add(dev.registry.ModBlocks.CUSTOM_DRILL.get());
        blocks.add(dev.registry.ModBlocks.CUSTOM_DRILL_PART.get());
        net.minecraft.world.level.block.Block kinetic = CustomDrillKinetics.portBlock();
        if (kinetic != null) blocks.add(kinetic);
        var array = blocks.toArray(net.minecraft.world.level.block.Block[]::new);
        if (MEKANISM) MekanismCompat.registerCapabilities(event, array);
        if (THAUMATURGE) ThaumaturgeCompat.registerCapabilities(event, array);
        if (MODERN_INDUSTRIALIZATION)
            ModernIndustrializationCompat.registerCapabilities(event, array);
    }

    public static boolean visAvailable() {
        return THAUMATURGE;
    }

    public static float visAt(
            net.minecraft.world.level.Level level, net.minecraft.core.BlockPos pos) {
        return THAUMATURGE ? ThaumaturgeCompat.availableVis(level, pos) : 0.0F;
    }

    public static float drainVis(
            net.minecraft.world.level.Level level, net.minecraft.core.BlockPos pos, float amount) {
        return THAUMATURGE ? ThaumaturgeCompat.drainVis(level, pos, amount) : 0.0F;
    }

    public static final class UnavailableTank implements Tank {
        private final long capacity;
        private long amount;

        public UnavailableTank(long capacity) {
            this.capacity = capacity;
        }

        @Override
        public boolean available() {
            return false;
        }

        @Override
        public long capacity() {
            return capacity;
        }

        @Override
        public long amount() {
            return 0;
        }

        @Nullable
        @Override
        public ResourceLocation contentId() {
            return null;
        }

        @Override
        public boolean matches(Filter filter) {
            return false;
        }

        @Override
        public boolean accepts(ResourceLocation id) {
            return false;
        }

        @Override
        public long insert(ResourceLocation id, long amount, boolean simulate) {
            return 0;
        }

        @Override
        public long extract(ResourceLocation id, long amount, boolean simulate) {
            return 0;
        }

        @Nullable
        @Override
        public Object capabilityView() {
            return null;
        }

        @Override
        public CompoundTag save() {
            return new CompoundTag();
        }

        @Override
        public void load(CompoundTag tag) {}
    }
}
