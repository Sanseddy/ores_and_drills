package dev.compat.mekanism;

import dev.drill.custom.CustomDrillBlocks;
import dev.drill.custom.CustomDrillExternal;
import dev.drill.custom.CustomDrillRuntime.Filter;
import dev.drill.custom.CustomDrillRuntime.NamedPort;
import dev.drill.custom.CustomDrillRuntime.PortType;
import javax.annotation.Nullable;
import mekanism.api.Action;
import mekanism.api.MekanismAPI;
import mekanism.api.chemical.Chemical;
import mekanism.api.chemical.ChemicalStack;
import mekanism.api.chemical.IChemicalHandler;
import mekanism.common.capabilities.Capabilities;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.neoforged.neoforge.capabilities.RegisterCapabilitiesEvent;

/** Optional Mekanism chemical capability adapter. Loaded only when Mekanism is present. */
public final class MekanismCompat {
    private MekanismCompat() {}

    public static CustomDrillExternal.Tank createTank(NamedPort port) {
        return new ChemicalTank(port);
    }

    public static void registerCapabilities(
            RegisterCapabilitiesEvent event, net.minecraft.world.level.block.Block... blocks) {
        event.registerBlock(
                Capabilities.CHEMICAL.block(),
                (level, pos, state, be, side) -> {
                    var core = CustomDrillBlocks.getEntity(level, pos, state);
                    Object view =
                            core == null
                                    ? null
                                    : core.externalCapabilityAt(
                                            state, side, CustomDrillExternal.Kind.CHEMICAL);
                    return view instanceof IChemicalHandler handler ? handler : null;
                },
                blocks);
    }

    private static final class ChemicalTank implements CustomDrillExternal.Tank, IChemicalHandler {
        private final NamedPort port;
        private final boolean input;
        @Nullable private ResourceLocation chemicalId;
        private long amount;

        ChemicalTank(NamedPort port) {
            this.port = port;
            this.input = port.type() == PortType.CHEMICAL_IN;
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
            return chemicalId;
        }

        @Nullable
        private Chemical chemical() {
            if (chemicalId == null || !MekanismAPI.CHEMICAL_REGISTRY.containsKey(chemicalId))
                return null;
            Chemical chemical = MekanismAPI.CHEMICAL_REGISTRY.get(chemicalId);
            return chemical == null || chemical == MekanismAPI.EMPTY_CHEMICAL ? null : chemical;
        }

        private boolean portAccepts(ResourceLocation id) {
            Chemical chemical = MekanismAPI.CHEMICAL_REGISTRY.get(id);
            if (chemical == null || chemical == MekanismAPI.EMPTY_CHEMICAL) return false;
            Filter filter = port.filter();
            if (filter == null) return true;
            if (filter.tag())
                return chemical.is(TagKey.create(MekanismAPI.CHEMICAL_REGISTRY_NAME, filter.id()));
            return filter.id().equals(id);
        }

        @Override
        public boolean accepts(ResourceLocation id) {
            return portAccepts(id);
        }

        @Override
        public boolean matches(Filter filter) {
            if (chemicalId == null || amount <= 0) return false;
            Chemical chemical = chemical();
            if (chemical == null) return false;
            if (filter.tag())
                return chemical.is(TagKey.create(MekanismAPI.CHEMICAL_REGISTRY_NAME, filter.id()));
            return filter.id().equals(chemicalId);
        }

        @Override
        public long insert(ResourceLocation id, long amount, boolean simulate) {
            if (amount <= 0 || !portAccepts(id)) return 0;
            if (chemicalId != null && !chemicalId.equals(id)) return 0;
            long accepted = Math.min(amount, Math.max(0, port.capacity() - this.amount));
            if (!simulate && accepted > 0) {
                chemicalId = id;
                this.amount += accepted;
            }
            return accepted;
        }

        @Override
        public long extract(ResourceLocation id, long amount, boolean simulate) {
            if (amount <= 0 || chemicalId == null || this.amount <= 0) return 0;
            if (id != null && !id.equals(chemicalId)) return 0;
            long taken = Math.min(amount, this.amount);
            if (!simulate) {
                this.amount -= taken;
                if (this.amount <= 0) chemicalId = null;
            }
            return taken;
        }

        @Override
        @Nullable
        public Object capabilityView() {
            return this;
        }

        @Override
        public CompoundTag save() {
            CompoundTag tag = new CompoundTag();
            if (chemicalId != null && amount > 0) {
                tag.putString("Chemical", chemicalId.toString());
                tag.putLong("Amount", amount);
            }
            return tag;
        }

        @Override
        public void load(CompoundTag tag) {
            amount = 0;
            chemicalId = null;
            ResourceLocation id = ResourceLocation.tryParse(tag.getString("Chemical"));
            long stored = tag.getLong("Amount");
            if (id == null || stored <= 0 || !MekanismAPI.CHEMICAL_REGISTRY.containsKey(id)) return;
            Chemical chemical = MekanismAPI.CHEMICAL_REGISTRY.get(id);
            if (chemical == null || chemical == MekanismAPI.EMPTY_CHEMICAL) return;
            chemicalId = id;
            amount = Math.min(port.capacity(), stored);
        }

        private ChemicalStack stack() {
            if (chemicalId == null || amount <= 0) return ChemicalStack.EMPTY;
            Chemical chemical = chemical();
            return chemical == null ? ChemicalStack.EMPTY : new ChemicalStack(chemical, amount);
        }

        @Override
        public int getChemicalTanks() {
            return 1;
        }

        @Override
        public ChemicalStack getChemicalInTank(int tank) {
            return tank == 0 ? stack().copy() : ChemicalStack.EMPTY;
        }

        @Override
        public void setChemicalInTank(int tank, ChemicalStack stack) {
            if (tank != 0) return;
            if (stack == null || stack.isEmpty()) {
                chemicalId = null;
                amount = 0;
                return;
            }
            ResourceLocation id = stack.getTypeRegistryName();
            chemicalId = id;
            amount = Math.min(port.capacity(), stack.getAmount());
        }

        @Override
        public long getChemicalTankCapacity(int tank) {
            return tank == 0 ? port.capacity() : 0;
        }

        @Override
        public boolean isValid(int tank, ChemicalStack stack) {
            if (tank != 0 || stack == null || stack.isEmpty()) return false;
            ResourceLocation id = stack.getTypeRegistryName();
            if (id == null || !portAccepts(id)) return false;
            return chemicalId == null || chemicalId.equals(id);
        }

        @Override
        public ChemicalStack insertChemical(int tank, ChemicalStack stack, Action action) {
            if (tank != 0 || stack == null || stack.isEmpty() || !input) return stack;
            ResourceLocation id = stack.getTypeRegistryName();
            if (id == null) return stack;
            long accepted = insert(id, stack.getAmount(), action.simulate());
            return accepted >= stack.getAmount()
                    ? ChemicalStack.EMPTY
                    : stack.copyWithAmount(stack.getAmount() - accepted);
        }

        @Override
        public ChemicalStack extractChemical(int tank, long amount, Action action) {
            if (tank != 0 || input) return ChemicalStack.EMPTY;
            ChemicalStack before = stack();
            if (before.isEmpty()) return ChemicalStack.EMPTY;
            long taken = extract(before.getTypeRegistryName(), amount, action.simulate());
            return taken <= 0 ? ChemicalStack.EMPTY : before.copyWithAmount(taken);
        }
    }
}
