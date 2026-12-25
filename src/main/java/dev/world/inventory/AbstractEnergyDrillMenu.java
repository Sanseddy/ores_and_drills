package dev.world.inventory;

import dev.util.ProgressMath;
import dev.world.block.DrillStructure;
import dev.world.block.entity.AbstractEnergyDrillBlockEntity;
import dev.world.block.entity.drill.DrillModuleMath;
import dev.world.block.entity.drill.ProductivityBonus;
import dev.world.item.DrillModuleItem;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.ClickType;
import net.minecraft.world.inventory.ContainerLevelAccess;
import net.minecraft.world.inventory.DataSlot;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.fluids.FluidStack;

public abstract class AbstractEnergyDrillMenu extends AbstractContainerMenu {
    private static final int ENERGY_ITEM_SLOT = 0;
    private static final int OUTPUT_SLOT = 1;

    public static final int OPEN_MODULE_PANEL = 40;
    public static final int CLOSE_MODULE_PANEL = 41;
    // The electric drill families share the same 176px base width.
    public static final int MODULE_SLOT_X = 183;
    public static final int MODULE_SLOT_Y = 39;
    private boolean modulesOpen;

    private final ContainerLevelAccess access;
    private final int energyMenuSlot;
    private final int outputMenuSlot;
    private final int previewSlotCount;
    private final int moduleMenuStart;
    private final int playerInventoryStart;
    private final int playerInventoryEnd;
    private final int hotbarStart;
    private final int hotbarEnd;
    private static final int BASE_SPEED_DATA_INDEX = 14;
    private final int[] clientData = new int[15];

    /** Exact slot geometry paired with the original electric-drill backgrounds. */
    protected record StockSlots(
            int columns,
            int rows,
            int outputX,
            int outputY,
            int previewX,
            int previewY,
            int energyX,
            int energyY,
            int inventoryY,
            int hotbarY) {
        public int previewCount() {
            return columns * rows;
        }
    }

    protected static final StockSlots ELECTRIC_I_SLOTS =
            new StockSlots(2, 3, 134, 74, 134, 18, 8, 74, 106, 164);
    protected static final StockSlots ELECTRIC_II_SLOTS =
            new StockSlots(2, 4, 134, 92, 134, 18, 8, 92, 124, 182);

    protected AbstractEnergyDrillMenu(
            MenuType<?> type, int id, Inventory inventory, int scanGridSize, StockSlots layout) {
        this(
                type,
                id,
                inventory,
                scanGridSize,
                layout.columns(),
                layout.rows(),
                layout.outputX(),
                layout.outputY(),
                layout.previewX(),
                layout.previewY(),
                18,
                18,
                false,
                layout.energyX(),
                layout.energyY(),
                layout.inventoryY(),
                layout.hotbarY());
    }

    protected AbstractEnergyDrillMenu(
            MenuType<?> type,
            int id,
            Inventory inventory,
            ContainerLevelAccess access,
            Container output,
            Container preview,
            AbstractEnergyDrillBlockEntity drill,
            StockSlots layout) {
        this(
                type,
                id,
                inventory,
                access,
                output,
                preview,
                drill,
                layout.columns(),
                layout.rows(),
                layout.outputX(),
                layout.outputY(),
                layout.previewX(),
                layout.previewY(),
                18,
                18,
                false,
                layout.energyX(),
                layout.energyY(),
                layout.inventoryY(),
                layout.hotbarY());
    }

    /**
     * Same native container geometry for custom profiles, without unsupported item inputs/modules.
     */
    protected AbstractEnergyDrillMenu(
            MenuType<?> type,
            int id,
            Inventory inventory,
            Container output,
            Container preview,
            StockSlots layout) {
        this(
                type,
                id,
                inventory,
                ContainerLevelAccess.NULL,
                output,
                preview,
                null,
                layout.columns(),
                layout.rows(),
                layout.outputX(),
                layout.outputY(),
                layout.previewX(),
                layout.previewY(),
                18,
                18,
                false,
                -1,
                -1,
                layout.inventoryY(),
                layout.hotbarY(),
                false);
    }

    protected AbstractEnergyDrillMenu(
            MenuType<?> type,
            int containerId,
            Inventory playerInventory,
            int gridSize,
            int outputSlotX,
            int outputSlotY,
            int previewOriginX,
            int previewOriginY,
            int playerInventoryY) {
        this(
                type,
                containerId,
                playerInventory,
                gridSize,
                gridSize,
                gridSize,
                outputSlotX,
                outputSlotY,
                previewOriginX,
                previewOriginY,
                playerInventoryY,
                playerInventoryY + 58);
    }

    protected AbstractEnergyDrillMenu(
            MenuType<?> type,
            int containerId,
            Inventory playerInventory,
            int scanGridSize,
            int previewColumns,
            int previewRows,
            int outputSlotX,
            int outputSlotY,
            int previewOriginX,
            int previewOriginY,
            int playerInventoryY,
            int hotbarY) {
        this(
                type,
                containerId,
                playerInventory,
                scanGridSize,
                previewColumns,
                previewRows,
                outputSlotX,
                outputSlotY,
                previewOriginX,
                previewOriginY,
                18,
                18,
                false,
                playerInventoryY,
                hotbarY);
    }

    protected AbstractEnergyDrillMenu(
            MenuType<?> type,
            int containerId,
            Inventory playerInventory,
            int scanGridSize,
            int previewColumns,
            int previewRows,
            int outputSlotX,
            int outputSlotY,
            int previewOriginX,
            int previewOriginY,
            int previewStepX,
            int previewStepY,
            boolean previewColumnMajor,
            int playerInventoryY,
            int hotbarY) {
        this(
                type,
                containerId,
                playerInventory,
                scanGridSize,
                previewColumns,
                previewRows,
                outputSlotX,
                outputSlotY,
                previewOriginX,
                previewOriginY,
                previewStepX,
                previewStepY,
                previewColumnMajor,
                -1,
                -1,
                playerInventoryY,
                hotbarY);
    }

    protected AbstractEnergyDrillMenu(
            MenuType<?> type,
            int containerId,
            Inventory playerInventory,
            int scanGridSize,
            int previewColumns,
            int previewRows,
            int outputSlotX,
            int outputSlotY,
            int previewOriginX,
            int previewOriginY,
            int previewStepX,
            int previewStepY,
            boolean previewColumnMajor,
            int energySlotX,
            int energySlotY,
            int playerInventoryY,
            int hotbarY) {
        this(
                type,
                containerId,
                playerInventory,
                ContainerLevelAccess.NULL,
                new SimpleContainer(
                        AbstractEnergyDrillBlockEntity.FIRST_MODULE_SLOT
                                + DrillModuleItem.SLOT_COUNT),
                new SimpleContainer(scanGridSize * scanGridSize),
                null,
                previewColumns,
                previewRows,
                outputSlotX,
                outputSlotY,
                previewOriginX,
                previewOriginY,
                previewStepX,
                previewStepY,
                previewColumnMajor,
                energySlotX,
                energySlotY,
                playerInventoryY,
                hotbarY);
    }

    protected AbstractEnergyDrillMenu(
            MenuType<?> type,
            int containerId,
            Inventory playerInventory,
            ContainerLevelAccess access,
            Container outputContainer,
            Container previewContainer,
            AbstractEnergyDrillBlockEntity blockEntity,
            int gridSize,
            int outputSlotX,
            int outputSlotY,
            int previewOriginX,
            int previewOriginY,
            int playerInventoryY) {
        this(
                type,
                containerId,
                playerInventory,
                access,
                outputContainer,
                previewContainer,
                blockEntity,
                gridSize,
                gridSize,
                outputSlotX,
                outputSlotY,
                previewOriginX,
                previewOriginY,
                playerInventoryY,
                playerInventoryY + 58);
    }

    protected AbstractEnergyDrillMenu(
            MenuType<?> type,
            int containerId,
            Inventory playerInventory,
            ContainerLevelAccess access,
            Container outputContainer,
            Container previewContainer,
            AbstractEnergyDrillBlockEntity blockEntity,
            int previewColumns,
            int previewRows,
            int outputSlotX,
            int outputSlotY,
            int previewOriginX,
            int previewOriginY,
            int playerInventoryY,
            int hotbarY) {
        this(
                type,
                containerId,
                playerInventory,
                access,
                outputContainer,
                previewContainer,
                blockEntity,
                previewColumns,
                previewRows,
                outputSlotX,
                outputSlotY,
                previewOriginX,
                previewOriginY,
                18,
                18,
                false,
                playerInventoryY,
                hotbarY);
    }

    protected AbstractEnergyDrillMenu(
            MenuType<?> type,
            int containerId,
            Inventory playerInventory,
            ContainerLevelAccess access,
            Container outputContainer,
            Container previewContainer,
            AbstractEnergyDrillBlockEntity blockEntity,
            int previewColumns,
            int previewRows,
            int outputSlotX,
            int outputSlotY,
            int previewOriginX,
            int previewOriginY,
            int previewStepX,
            int previewStepY,
            boolean previewColumnMajor,
            int playerInventoryY,
            int hotbarY) {
        this(
                type,
                containerId,
                playerInventory,
                access,
                outputContainer,
                previewContainer,
                blockEntity,
                previewColumns,
                previewRows,
                outputSlotX,
                outputSlotY,
                previewOriginX,
                previewOriginY,
                previewStepX,
                previewStepY,
                previewColumnMajor,
                -1,
                -1,
                playerInventoryY,
                hotbarY);
    }

    protected AbstractEnergyDrillMenu(
            MenuType<?> type,
            int containerId,
            Inventory playerInventory,
            ContainerLevelAccess access,
            Container outputContainer,
            Container previewContainer,
            AbstractEnergyDrillBlockEntity blockEntity,
            int previewColumns,
            int previewRows,
            int outputSlotX,
            int outputSlotY,
            int previewOriginX,
            int previewOriginY,
            int previewStepX,
            int previewStepY,
            boolean previewColumnMajor,
            int energySlotX,
            int energySlotY,
            int playerInventoryY,
            int hotbarY) {
        this(
                type,
                containerId,
                playerInventory,
                access,
                outputContainer,
                previewContainer,
                blockEntity,
                previewColumns,
                previewRows,
                outputSlotX,
                outputSlotY,
                previewOriginX,
                previewOriginY,
                previewStepX,
                previewStepY,
                previewColumnMajor,
                energySlotX,
                energySlotY,
                playerInventoryY,
                hotbarY,
                true);
    }

    private AbstractEnergyDrillMenu(
            MenuType<?> type,
            int containerId,
            Inventory playerInventory,
            ContainerLevelAccess access,
            Container outputContainer,
            Container previewContainer,
            AbstractEnergyDrillBlockEntity blockEntity,
            int previewColumns,
            int previewRows,
            int outputSlotX,
            int outputSlotY,
            int previewOriginX,
            int previewOriginY,
            int previewStepX,
            int previewStepY,
            boolean previewColumnMajor,
            int energySlotX,
            int energySlotY,
            int playerInventoryY,
            int hotbarY,
            boolean stockMenu) {
        super(type, containerId);
        this.access = access;
        this.previewSlotCount = previewColumns * previewRows;

        this.energyMenuSlot = energySlotX >= 0 && energySlotY >= 0 ? slots.size() : -1;
        if (energyMenuSlot >= 0) {
            addSlot(
                    new EnergyItemSlot(
                            outputContainer, ENERGY_ITEM_SLOT, energySlotX, energySlotY));
        }

        this.outputMenuSlot = slots.size();
        addSlot(new OutputSlot(outputContainer, OUTPUT_SLOT, outputSlotX, outputSlotY));

        for (int row = 0; row < previewRows; row++) {
            for (int column = 0; column < previewColumns; column++) {
                int slot =
                        previewColumnMajor
                                ? column * previewRows + row
                                : row * previewColumns + column;
                addSlot(
                        new PreviewSlot(
                                previewContainer,
                                slot,
                                previewOriginX + column * previewStepX,
                                previewOriginY + row * previewStepY));
            }
        }

        this.moduleMenuStart = slots.size();
        for (int i = 0; stockMenu && i < DrillModuleItem.SLOT_COUNT; i++) {
            addSlot(
                    new ModuleSlot(
                            outputContainer,
                            AbstractEnergyDrillBlockEntity.FIRST_MODULE_SLOT + i,
                            MODULE_SLOT_X + i * 18,
                            MODULE_SLOT_Y));
        }

        if (stockMenu) addDrillDataSlots(blockEntity);

        this.playerInventoryStart = slots.size();
        for (int row = 0; row < 3; row++) {
            for (int column = 0; column < 9; column++) {
                addSlot(
                        new Slot(
                                playerInventory,
                                column + row * 9 + 9,
                                8 + column * 18,
                                playerInventoryY + row * 18));
            }
        }

        this.playerInventoryEnd = slots.size();
        this.hotbarStart = slots.size();
        for (int column = 0; column < 9; column++) {
            addSlot(new Slot(playerInventory, column, 8 + column * 18, hotbarY));
        }
        this.hotbarEnd = slots.size();
    }

    public boolean areModulesOpen() {
        return getModuleSlotCount() > 0 && modulesOpen;
    }

    public boolean isModuleSlot(int index) {
        return index >= moduleMenuStart && index < playerInventoryStart;
    }

    @Override
    public boolean clickMenuButton(Player player, int action) {
        if (action != OPEN_MODULE_PANEL && action != CLOSE_MODULE_PANEL) {
            return super.clickMenuButton(player, action);
        }
        if (getModuleSlotCount() == 0 || !stillValid(player)) return false;
        // This is per open container, not shared by players and not persisted in the drill.
        modulesOpen = action == OPEN_MODULE_PANEL;
        return true;
    }

    @Override
    public void clicked(int index, int button, ClickType type, Player player) {
        if (!areModulesOpen() && isModuleSlot(index)) return;
        super.clicked(index, button, type, player);
    }

    @Override
    public ItemStack quickMoveStack(Player player, int index) {
        ItemStack result = ItemStack.EMPTY;
        int previewStart = outputMenuSlot + 1;
        int previewEnd = previewStart + previewSlotCount;
        if (index < 0
                || index >= slots.size()
                || index >= previewStart && index < previewEnd
                || !areModulesOpen() && isModuleSlot(index)) {
            return result;
        }

        Slot slot = slots.get(index);

        if (slot.hasItem()) {
            ItemStack stack = slot.getItem();
            result = stack.copy();

            if (index == outputMenuSlot) {
                if (!moveItemStackTo(stack, playerInventoryStart, hotbarEnd, true)) {
                    return ItemStack.EMPTY;
                }
            } else if (index == energyMenuSlot || isModuleSlot(index)) {
                if (!moveItemStackTo(stack, playerInventoryStart, hotbarEnd, true)) {
                    return ItemStack.EMPTY;
                }
            } else if (areModulesOpen() && DrillModuleItem.accepts(stack)) {
                if (!moveItemStackTo(stack, moduleMenuStart, playerInventoryStart, false)) {
                    return ItemStack.EMPTY;
                }
            } else if (energyMenuSlot >= 0 && isEnergyItem(stack)) {
                if (!moveItemStackTo(stack, energyMenuSlot, energyMenuSlot + 1, false)) {
                    return ItemStack.EMPTY;
                }
            } else if (index < hotbarStart) {
                if (!moveItemStackTo(stack, hotbarStart, hotbarEnd, false)) {
                    return ItemStack.EMPTY;
                }
            } else if (!moveItemStackTo(stack, playerInventoryStart, playerInventoryEnd, false)) {
                return ItemStack.EMPTY;
            }

            if (stack.isEmpty()) {
                slot.setByPlayer(ItemStack.EMPTY);
            } else {
                slot.setChanged();
            }
        }

        return result;
    }

    @Override
    public boolean stillValid(Player player) {
        return DrillMenuValidity.stillValid(
                access, player, blockForValidation(), structureForValidation());
    }

    public void handleFluidTankClick(ServerPlayer player, int tank) {
        if (tank < 0 || !stillValid(player)) return;
        ItemStack carried = getCarried();
        if (carried.isEmpty()) {
            return;
        }

        access.execute(
                (level, pos) -> {
                    if (level.getBlockEntity(pos)
                            instanceof AbstractEnergyDrillBlockEntity energyDrill) {
                        ItemStack result =
                                energyDrill.interactWithFluidContainerItem(carried, player, tank);
                        if (!ItemStack.matches(result, carried)) {
                            setCarried(result);
                        }
                    }
                });
    }

    protected abstract net.minecraft.world.level.block.Block blockForValidation();

    protected abstract DrillStructure structureForValidation();

    public boolean supportsProductivityModules() {
        return DrillModuleItem.supportsProductivity(blockForValidation());
    }

    public int getModuleSlotCount() {
        return DrillModuleItem.SLOT_COUNT;
    }

    public int getModuleSpeedPercent() {
        return moduleEffect(DrillModuleItem.GradeEffect.SPEED);
    }

    public int getModuleEnergyPercent() {
        return DrillModuleMath.effectiveEnergyBonus(
                moduleEffect(DrillModuleItem.GradeEffect.ENERGY));
    }

    private int moduleEffect(DrillModuleItem.GradeEffect effect) {
        if (getModuleSlotCount() == 0) return 0;
        return DrillModuleItem.effect(
                slots.get(moduleMenuStart).container,
                AbstractEnergyDrillBlockEntity.FIRST_MODULE_SLOT,
                effect,
                supportsProductivityModules());
    }

    public int getMiningProgress() {
        return clientData[2];
    }

    public int getMiningDuration() {
        return clientData[3];
    }

    public Slot outputSlot() {
        return getSlot(outputMenuSlot);
    }

    public ItemStack getOutputStack() {
        return outputSlot().getItem().copy();
    }

    public int getEnergyProgressHeight(int barSize) {
        return ProgressMath.scaled(clientData[0], clientData[1], barSize);
    }

    public int getEnergyStored() {
        return clientData[0];
    }

    public int getEnergyCapacity() {
        return clientData[1];
    }

    public int getMiningProgressHeight(int barSize) {
        return ProgressMath.scaled(clientData[2], clientData[3], barSize);
    }

    public int getMiningProgressWidth(int barSize) {
        return ProgressMath.scaled(clientData[2], clientData[3], barSize);
    }

    public int getMiningProgressPercent() {
        return ProgressMath.percent(clientData[2], clientData[3]);
    }

    public int getFluidProgressHeight(int tank, int barSize) {
        int dataIndex = tank == 0 ? 4 : 6;
        return ProgressMath.scaled(clientData[dataIndex], clientData[dataIndex + 1], barSize);
    }

    public int getFluidAmount(int tank) {
        return clientData[tank == 0 ? 4 : 6];
    }

    public int getFluidCapacity(int tank) {
        return clientData[tank == 0 ? 5 : 7];
    }

    public int getProductivityProgressWidth(int barSize) {
        int visible =
                ProductivityBonus.visibleProgress(
                        clientData[8], clientData[9], clientData[2], clientData[3]);
        return ProgressMath.scaled(visible, ProductivityBonus.FULL_BAR, barSize);
    }

    public int getProductivityProgressPercent() {
        return ProductivityBonus.visiblePercent(
                clientData[8], clientData[9], clientData[2], clientData[3]);
    }

    public int getProductivityPercent() {
        return clientData[9];
    }

    /** Bonus copies of the result the current cycle adds when it finishes. */
    public int getPendingBonusCycles() {
        return ProductivityBonus.pendingBonusCycles(clientData[8], clientData[9]);
    }

    public int getAnimationFrame() {
        return clientData[12];
    }

    public FluidStack getFluidForRender(int tank) {
        int dataIndex = tank == 0 ? 4 : 6;
        int amount = clientData[dataIndex];
        int fluidId = clientData[tank == 0 ? 10 : 11];
        if (amount <= 0 || fluidId < 0) {
            return FluidStack.EMPTY;
        }

        Fluid fluid = BuiltInRegistries.FLUID.byId(fluidId);
        return fluid == Fluids.EMPTY ? FluidStack.EMPTY : new FluidStack(fluid, amount);
    }

    private void addDrillDataSlots(AbstractEnergyDrillBlockEntity blockEntity) {
        if (blockEntity == null) {
            for (int i = 0; i < clientData.length; i++) {
                addDataSlot(DataSlot.shared(clientData, i));
            }
            return;
        }

        addDataSlot(
                new DataSlot() {
                    @Override
                    public int get() {
                        return blockEntity.getEnergyStored();
                    }

                    @Override
                    public void set(int value) {
                        clientData[0] = value;
                    }
                });
        addDataSlot(
                new DataSlot() {
                    @Override
                    public int get() {
                        return blockEntity.getEnergyCapacity();
                    }

                    @Override
                    public void set(int value) {
                        clientData[1] = value;
                    }
                });
        addDataSlot(
                new DataSlot() {
                    @Override
                    public int get() {
                        return blockEntity.getMiningProgress();
                    }

                    @Override
                    public void set(int value) {
                        blockEntity.setMiningProgress(value);
                        clientData[2] = value;
                    }
                });
        addDataSlot(
                new DataSlot() {
                    @Override
                    public int get() {
                        return blockEntity.getMiningDuration();
                    }

                    @Override
                    public void set(int value) {
                        clientData[3] = value;
                    }
                });
        addDataSlot(
                new DataSlot() {
                    @Override
                    public int get() {
                        return blockEntity.getFluidAmount(0);
                    }

                    @Override
                    public void set(int value) {
                        clientData[4] = value;
                    }
                });
        addDataSlot(
                new DataSlot() {
                    @Override
                    public int get() {
                        return blockEntity.getFluidCapacity(0);
                    }

                    @Override
                    public void set(int value) {
                        clientData[5] = value;
                    }
                });
        addDataSlot(
                new DataSlot() {
                    @Override
                    public int get() {
                        return blockEntity.getFluidAmount(1);
                    }

                    @Override
                    public void set(int value) {
                        clientData[6] = value;
                    }
                });
        addDataSlot(
                new DataSlot() {
                    @Override
                    public int get() {
                        return blockEntity.getFluidCapacity(1);
                    }

                    @Override
                    public void set(int value) {
                        clientData[7] = value;
                    }
                });
        addDataSlot(
                new DataSlot() {
                    @Override
                    public int get() {
                        return blockEntity.getProductivityProgress();
                    }

                    @Override
                    public void set(int value) {
                        clientData[8] = value;
                    }
                });
        addDataSlot(
                new DataSlot() {
                    @Override
                    public int get() {
                        return blockEntity.getProductivityPercent();
                    }

                    @Override
                    public void set(int value) {
                        clientData[9] = value;
                    }
                });
        addDataSlot(
                new DataSlot() {
                    @Override
                    public int get() {
                        return fluidId(blockEntity, 0);
                    }

                    @Override
                    public void set(int value) {
                        clientData[10] = value;
                    }
                });
        addDataSlot(
                new DataSlot() {
                    @Override
                    public int get() {
                        return fluidId(blockEntity, 1);
                    }

                    @Override
                    public void set(int value) {
                        clientData[11] = value;
                    }
                });
        addDataSlot(
                new DataSlot() {
                    @Override
                    public int get() {
                        return blockEntity.getGuiAnimationFrame();
                    }

                    @Override
                    public void set(int value) {
                        clientData[12] = value;
                    }
                });
        addDataSlot(
                new DataSlot() {
                    @Override
                    public int get() {
                        return blockEntity.getWorkStatusId();
                    }

                    @Override
                    public void set(int value) {
                        clientData[13] = value;
                    }
                });
        addDataSlot(
                new DataSlot() {
                    @Override
                    public int get() {
                        return blockEntity.getBaseMiningSpeedMilli();
                    }

                    @Override
                    public void set(int value) {
                        clientData[BASE_SPEED_DATA_INDEX] = value;
                    }
                });
    }

    public boolean supportsTankContainerClick() {
        return true;
    }

    /** Optional tooltip content for a drill whose block entity differs from the built-in drills. */
    public List<Component> getUiDiagnostics() {
        return List.of();
    }

    public int getWorkStatusId() {
        return clientData[13];
    }

    public double getBaseMiningSpeed() {
        return clientData[BASE_SPEED_DATA_INDEX] / 1000.0D;
    }

    public int getSpeedBonusPercent() {
        return getModuleSpeedPercent();
    }

    /** Actual long-run ores per second after speed modules, matching the mining tick formula. */
    public double getMiningSpeed() {
        long multiplier = Math.max(20L, 100L + getSpeedBonusPercent());
        return getBaseMiningSpeed() * multiplier / 100.0D;
    }

    private static int fluidId(AbstractEnergyDrillBlockEntity blockEntity, int tank) {
        FluidStack fluid = blockEntity.getFluidForRender(tank);
        return fluid.isEmpty() ? -1 : BuiltInRegistries.FLUID.getId(fluid.getFluid());
    }

    private static boolean isEnergyItem(ItemStack stack) {
        return !stack.isEmpty() && stack.getCapability(Capabilities.EnergyStorage.ITEM) != null;
    }

    private final class ModuleSlot extends Slot {
        ModuleSlot(Container container, int slot, int x, int y) {
            super(container, slot, x, y);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return areModulesOpen()
                    && DrillModuleItem.accepts(stack, supportsProductivityModules());
        }

        @Override
        public boolean mayPickup(Player player) {
            return areModulesOpen();
        }

        @Override
        public boolean isActive() {
            return areModulesOpen();
        }

        @Override
        public int getMaxStackSize() {
            return 1;
        }
    }

    private static class EnergyItemSlot extends Slot {
        EnergyItemSlot(Container container, int slot, int x, int y) {
            super(container, slot, x, y);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return isEnergyItem(stack);
        }
    }

    private static class OutputSlot extends Slot {
        OutputSlot(Container container, int slot, int x, int y) {
            super(container, slot, x, y);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return false;
        }
    }

    private static class PreviewSlot extends Slot {
        PreviewSlot(Container container, int slot, int x, int y) {
            super(container, slot, x, y);
        }

        @Override
        public boolean mayPlace(ItemStack stack) {
            return false;
        }

        @Override
        public boolean mayPickup(Player player) {
            return false;
        }

        @Override
        public boolean isHighlightable() {
            return false;
        }
    }
}
