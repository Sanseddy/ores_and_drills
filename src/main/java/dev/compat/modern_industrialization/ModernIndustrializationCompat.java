package dev.compat.modern_industrialization;

import dev.drill.custom.CustomDrillBlocks;
import dev.drill.custom.CustomDrillExternal;
import dev.drill.custom.CustomDrillRuntime.Filter;
import dev.drill.custom.CustomDrillRuntime.NamedPort;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import javax.annotation.Nullable;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.capabilities.BlockCapability;
import net.neoforged.neoforge.capabilities.IBlockCapabilityProvider;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;

/**
 * Optional Modern Industrialization EU storage adapter. Uses reflection so no hard dependency or FE
 * conversion is introduced; EU and FE remain separate buffers.
 */
public final class ModernIndustrializationCompat {
    private static final Class<?> STORAGE_CLASS;
    private static final BlockCapability<?, Direction> SIDED;

    static {
        try {
            Class<?> api = Class.forName("aztech.modern_industrialization.api.energy.EnergyApi");
            Field sided = api.getField("SIDED");
            SIDED = (BlockCapability<?, Direction>) sided.get(null);
            STORAGE_CLASS =
                    Class.forName("aztech.modern_industrialization.api.energy.MIEnergyStorage");
        } catch (ReflectiveOperationException | ClassCastException exception) {
            throw new ExceptionInInitializerError(exception);
        }
    }

    private ModernIndustrializationCompat() {}

    public static CustomDrillExternal.Tank createTank(NamedPort port) {
        return new MiEnergyTank(port.capacity());
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static void registerCapabilities(
            RegisterCapabilitiesEvent event, net.minecraft.world.level.block.Block... blocks) {
        IBlockCapabilityProvider provider =
                new IBlockCapabilityProvider() {
                    @Override
                    @Nullable
                    public Object getCapability(
                            Level level,
                            BlockPos pos,
                            BlockState state,
                            @Nullable BlockEntity be,
                            @Nullable Object side) {
                        var core = CustomDrillBlocks.getEntity(level, pos, state);
                        Object view =
                                core == null
                                        ? null
                                        : core.externalCapabilityAt(
                                                state,
                                                side instanceof Direction direction
                                                        ? direction
                                                        : null,
                                                CustomDrillExternal.Kind.MI_EU);
                        return view != null && STORAGE_CLASS.isInstance(view) ? view : null;
                    }
                };
        event.registerBlock((BlockCapability) SIDED, provider, blocks);
    }

    private static final class MiEnergyTank implements CustomDrillExternal.Tank {
        private final long capacity;
        private long amount;
        @Nullable private Object view;

        MiEnergyTank(long capacity) {
            this.capacity = capacity;
        }

        @Override
        public boolean available() {
            return true;
        }

        @Override
        public long capacity() {
            return capacity;
        }

        @Override
        public long amount() {
            return amount;
        }

        @Override
        public ResourceLocation contentId() {
            return amount > 0 ? CustomDrillExternal.EU_ID : null;
        }

        @Override
        public boolean accepts(ResourceLocation id) {
            return CustomDrillExternal.EU_ID.equals(id);
        }

        @Override
        public boolean matches(Filter filter) {
            return amount > 0;
        }

        @Override
        public long insert(ResourceLocation id, long amount, boolean simulate) {
            if (amount <= 0 || !accepts(id)) return 0;
            long accepted = Math.min(amount, Math.max(0, capacity - this.amount));
            if (!simulate && accepted > 0) this.amount += accepted;
            return accepted;
        }

        @Override
        public long extract(ResourceLocation id, long amount, boolean simulate) {
            if (amount <= 0 || amount <= 0 || !accepts(id)) return 0;
            long taken = Math.min(amount, this.amount);
            if (!simulate) this.amount -= taken;
            return taken;
        }

        @Override
        public Object capabilityView() {
            if (view == null)
                view =
                        Proxy.newProxyInstance(
                                STORAGE_CLASS.getClassLoader(),
                                new Class<?>[] {STORAGE_CLASS},
                                new EnergyHandler());
            return view;
        }

        @Override
        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            tag.putLong("EU", amount);
            return tag;
        }

        @Override
        public void load(CompoundTag tag) {
            amount = Math.clamp(tag.getLong("EU"), 0L, capacity);
        }

        private final class EnergyHandler implements InvocationHandler {
            @Override
            public Object invoke(Object proxy, Method method, Object[] args) {
                return switch (method.getName()) {
                    case "canConnect" -> Boolean.TRUE;
                    case "canReceive" -> Boolean.TRUE;
                    case "canExtract" -> Boolean.FALSE;
                    case "receive" ->
                            insert(
                                    CustomDrillExternal.EU_ID,
                                    ((Number) args[0]).longValue(),
                                    (Boolean) args[1]);
                    case "extract" -> 0L;
                    case "getAmount" -> amount;
                    case "getCapacity" -> capacity;
                    case "receiveEnergy" ->
                            (int)
                                    Math.min(
                                            Integer.MAX_VALUE,
                                            insert(
                                                    CustomDrillExternal.EU_ID,
                                                    ((Number) args[0]).intValue(),
                                                    (Boolean) args[1]));
                    case "extractEnergy" -> 0;
                    case "getEnergyStored" -> (int) Math.min(Integer.MAX_VALUE, amount);
                    case "getMaxEnergyStored" -> (int) Math.min(Integer.MAX_VALUE, capacity);
                    case "equals" -> proxy == args[0];
                    case "hashCode" -> System.identityHashCode(proxy);
                    case "toString" -> "CustomDrillEU[" + amount + "/" + capacity + "]";
                    default -> {
                        if (method.isDefault()) {
                            try {
                                yield InvocationHandler.invokeDefault(proxy, method, args);
                            } catch (Throwable ignored) {
                                // fall through to neutral default
                            }
                        }
                        Class<?> type = method.getReturnType();
                        if (type == boolean.class) yield Boolean.FALSE;
                        if (type == int.class) yield 0;
                        if (type == long.class) yield 0L;
                        if (type == float.class) yield 0.0F;
                        if (type == double.class) yield 0.0D;
                        yield null;
                    }
                };
            }
        }
    }
}
