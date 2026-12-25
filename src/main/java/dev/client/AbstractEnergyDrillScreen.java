package dev.client;

import dev.OresAndDrillsMod;
import dev.client.drill.CustomDrillInfoOptions;
import dev.client.drill.CustomDrillInfoPanel;
import dev.client.drill.DrillDiagnostics;
import dev.client.geology.VanillaUi;
import dev.client.geology.layout.Rect;
import dev.drill.custom.CustomDrillDebugMenu;
import dev.network.FluidTankClickPayload;
import dev.world.block.entity.AbstractDrillBlockEntity;
import dev.world.inventory.AbstractEnergyDrillMenu;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.client.renderer.texture.TextureAtlas;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.material.Fluids;
import net.neoforged.neoforge.capabilities.Capabilities;
import net.neoforged.neoforge.client.extensions.common.IClientFluidTypeExtensions;
import net.neoforged.neoforge.fluids.FluidStack;
import net.neoforged.neoforge.network.PacketDistributor;

public abstract class AbstractEnergyDrillScreen
        extends AbstractContainerScreen<AbstractEnergyDrillMenu> {
    private static final int FLUID_TILE_SIZE = 16;
    private static final int MODULE_PANEL_WIDTH = 70;
    private static final int MODULE_PANEL_Y = 22;
    private static final int MODULE_PANEL_HEIGHT = 72;
    private static final int MODULE_BUTTON_Y = 4;
    private static final int MODULE_BUTTON_WIDTH = 13;
    private static final int MODULE_BUTTON_HEIGHT = 12;
    private static final int MODULE_BUTTON_FROM_RIGHT = 17;
    private Button modulesButton;
    private DrillDiagnostics.HoverHint diagnosticHint;
    private CustomDrillInfoPanel infoPanel;
    private int infoMouseButton = -1;
    private static final int FLUID_TANK_INSET = 0;
    private static final int WATER_TINT = 0xFF3F76E4;
    private static final ResourceLocation DRILL_ICON_TEXTURE =
            ResourceLocation.fromNamespaceAndPath(
                    OresAndDrillsMod.MOD_ID, "textures/gui/drill_gui.png");
    private static final int DRILL_ICON_WIDTH = 46;
    private static final int DRILL_ICON_HEIGHT = 66;
    private static final int DRILL_ICON_SHEET_HEIGHT =
            DRILL_ICON_HEIGHT * AbstractDrillBlockEntity.GUI_ANIMATION_FRAME_COUNT;
    private static final String ENERGY_TOOLTIP_KEY = "tooltip.ores_and_drills.mining_drill.energy";
    private static final String MINING_PROGRESS_TOOLTIP_KEY =
            "tooltip.ores_and_drills.mining_drill.progress";
    private static final String PRODUCTIVITY_TOOLTIP_KEY =
            "tooltip.ores_and_drills.mining_drill.productivity_bar";
    private static final String FLUID_EMPTY_TOOLTIP_KEY =
            "tooltip.ores_and_drills.mining_drill.fluid_empty";
    private static final String FLUID_AMOUNT_TOOLTIP_KEY =
            "tooltip.ores_and_drills.mining_drill.fluid_amount";

    private final ResourceLocation texture;
    private final ResourceLocation energyProgressTexture;
    private final int energyProgressX;
    private final int energyProgressY;
    private final int energyProgressWidth;
    private final int energyProgressHeight;
    private final ResourceLocation miningProgressTexture;
    private final int miningProgressX;
    private final int miningProgressY;
    private final int miningProgressWidth;
    private final int miningProgressHeight;
    private final boolean horizontalMiningProgress;
    private final ResourceLocation productivityProgressTexture;
    private final int productivityProgressX;
    private final int productivityProgressY;
    private final int productivityProgressWidth;
    private final int productivityProgressHeight;
    private final int firstFluidTankX;
    private final int firstFluidTankY;
    private final int secondFluidTankX;
    private final int secondFluidTankY;
    private final int fluidTankWidth;
    private final int fluidTankHeight;
    private final int textureWidth;
    private final int textureHeight;
    private final int playerInventoryLabelY;
    private final int drillIconX;
    private final int drillIconY;
    private final int mainWidth;

    protected AbstractEnergyDrillScreen(
            AbstractEnergyDrillMenu menu,
            Inventory playerInventory,
            Component title,
            ResourceLocation texture,
            int guiWidth,
            int guiHeight,
            ResourceLocation energyProgressTexture,
            int energyProgressX,
            int energyProgressY,
            int energyProgressSize,
            ResourceLocation miningProgressTexture,
            int miningProgressX,
            int miningProgressY,
            int miningProgressWidth,
            int miningProgressHeight,
            int textureWidth,
            int textureHeight,
            int playerInventoryLabelY) {
        this(
                menu,
                playerInventory,
                title,
                texture,
                guiWidth,
                guiHeight,
                energyProgressTexture,
                energyProgressX,
                energyProgressY,
                energyProgressSize,
                energyProgressSize,
                miningProgressTexture,
                miningProgressX,
                miningProgressY,
                miningProgressWidth,
                miningProgressHeight,
                false,
                null,
                0,
                0,
                0,
                0,
                -1,
                -1,
                -1,
                -1,
                0,
                0,
                -1,
                -1,
                textureWidth,
                textureHeight,
                playerInventoryLabelY);
    }

    protected AbstractEnergyDrillScreen(
            AbstractEnergyDrillMenu menu,
            Inventory playerInventory,
            Component title,
            ResourceLocation texture,
            int guiWidth,
            int guiHeight,
            ResourceLocation energyProgressTexture,
            int energyProgressX,
            int energyProgressY,
            int energyProgressWidth,
            int energyProgressHeight,
            ResourceLocation miningProgressTexture,
            int miningProgressX,
            int miningProgressY,
            int miningProgressWidth,
            int miningProgressHeight,
            int textureWidth,
            int textureHeight,
            int playerInventoryLabelY,
            int drillIconX,
            int drillIconY) {
        this(
                menu,
                playerInventory,
                title,
                texture,
                guiWidth,
                guiHeight,
                energyProgressTexture,
                energyProgressX,
                energyProgressY,
                energyProgressWidth,
                energyProgressHeight,
                miningProgressTexture,
                miningProgressX,
                miningProgressY,
                miningProgressWidth,
                miningProgressHeight,
                false,
                null,
                0,
                0,
                0,
                0,
                -1,
                -1,
                -1,
                -1,
                0,
                0,
                drillIconX,
                drillIconY,
                textureWidth,
                textureHeight,
                playerInventoryLabelY);
    }

    protected AbstractEnergyDrillScreen(
            AbstractEnergyDrillMenu menu,
            Inventory playerInventory,
            Component title,
            ResourceLocation texture,
            int guiWidth,
            int guiHeight,
            ResourceLocation energyProgressTexture,
            int energyProgressX,
            int energyProgressY,
            int energyProgressWidth,
            int energyProgressHeight,
            ResourceLocation miningProgressTexture,
            int miningProgressX,
            int miningProgressY,
            int miningProgressWidth,
            int miningProgressHeight,
            boolean horizontalMiningProgress,
            ResourceLocation productivityProgressTexture,
            int productivityProgressX,
            int productivityProgressY,
            int productivityProgressWidth,
            int productivityProgressHeight,
            int firstFluidTankX,
            int firstFluidTankY,
            int secondFluidTankX,
            int secondFluidTankY,
            int fluidTankWidth,
            int fluidTankHeight,
            int drillIconX,
            int drillIconY,
            int textureWidth,
            int textureHeight,
            int playerInventoryLabelY) {
        super(menu, playerInventory, title);
        mainWidth = guiWidth;
        imageWidth = guiWidth;
        imageHeight = guiHeight;
        this.texture = texture;
        this.energyProgressTexture = energyProgressTexture;
        this.energyProgressX = energyProgressX;
        this.energyProgressY = energyProgressY;
        this.energyProgressWidth = energyProgressWidth;
        this.energyProgressHeight = energyProgressHeight;
        this.miningProgressTexture = miningProgressTexture;
        this.miningProgressX = miningProgressX;
        this.miningProgressY = miningProgressY;
        this.miningProgressWidth = miningProgressWidth;
        this.miningProgressHeight = miningProgressHeight;
        this.horizontalMiningProgress = horizontalMiningProgress;
        this.productivityProgressTexture = productivityProgressTexture;
        this.productivityProgressX = productivityProgressX;
        this.productivityProgressY = productivityProgressY;
        this.productivityProgressWidth = productivityProgressWidth;
        this.productivityProgressHeight = productivityProgressHeight;
        this.firstFluidTankX = firstFluidTankX;
        this.firstFluidTankY = firstFluidTankY;
        this.secondFluidTankX = secondFluidTankX;
        this.secondFluidTankY = secondFluidTankY;
        this.fluidTankWidth = fluidTankWidth;
        this.fluidTankHeight = fluidTankHeight;
        this.drillIconX = drillIconX;
        this.drillIconY = drillIconY;
        this.textureWidth = textureWidth;
        this.textureHeight = textureHeight;
        this.playerInventoryLabelY = playerInventoryLabelY;
    }

    @Override
    protected void init() {
        super.init();
        if (menu.getModuleSlotCount() > 0) {
            // Centre the base UI, not the combined widths: toggling never repositions slots.
            // If a narrow window cannot fit the panel on the right, reserve its width here,
            // once during layout, instead of shifting the inventory when the tab opens.
            leftPos = Math.max(0, Math.min(leftPos, width - mainWidth - MODULE_PANEL_WIDTH));
            modulesButton =
                    addRenderableWidget(
                            new ModuleIconButton(
                                    leftPos + mainWidth - MODULE_BUTTON_FROM_RIGHT,
                                    topPos + MODULE_BUTTON_Y));
            updateModulesButton();
        }
        diagnosticHint =
                addRenderableOnly(
                        DrillDiagnostics.atInventoryLabel(
                                leftPos + mainWidth,
                                topPos + playerInventoryLabelY,
                                title,
                                this::diagnostics));
        infoPanel = null;
        infoMouseButton = -1;
        if (menu instanceof CustomDrillDebugMenu) {
            addRenderableWidget(
                    Button.builder(
                                    CustomDrillInfoPanel.label("button"),
                                    button ->
                                            infoPanel =
                                                    new CustomDrillInfoPanel(font, width, height))
                            .bounds(
                                    leftPos + mainWidth - 68,
                                    topPos + playerInventoryLabelY - 5,
                                    48,
                                    14)
                            .build());
        }
    }

    private Component moduleButtonText() {
        return menu.areModulesOpen()
                ? DrillDiagnostics.label("modules_close", "Hide upgrades")
                : DrillDiagnostics.label("modules_open", "Show upgrades");
    }

    private void updateModulesButton() {
        Component action = moduleButtonText();
        modulesButton.setMessage(action);
        modulesButton.setTooltip(Tooltip.create(action));
    }

    private final class ModuleIconButton extends Button {
        ModuleIconButton(int x, int y) {
            super(
                    x,
                    y,
                    MODULE_BUTTON_WIDTH,
                    MODULE_BUTTON_HEIGHT,
                    moduleButtonText(),
                    button -> toggleModules(),
                    DEFAULT_NARRATION);
        }

        @Override
        protected void renderWidget(GuiGraphics graphics, int mouseX, int mouseY, float delta) {
            int x = getX();
            int y = getY();
            int w = getWidth();
            int h = getHeight();
            boolean open = menu.areModulesOpen();
            boolean highlight = isHoveredOrFocused();
            graphics.fill(x, y, x + w, y + h, highlight ? 0xFFE7E7E7 : 0xFF333333);
            graphics.fill(
                    x + 1,
                    y + 1,
                    x + w - 1,
                    y + h - 1,
                    open ? 0xFF496254 : highlight ? 0xFF777777 : 0xFF5A5A5A);
            graphics.fill(x + 1, y + 1, x + w - 2, y + 2, 0xFFAAAAAA);
            int center = x + w / 2;
            int color = open ? 0xFFB7F5CB : 0xFFF0F0F0;
            // Two pixel chevrons, both pointing up. Do not rely on font glyph rotation.
            for (int level = 0; level < 2; level++) {
                int peak = y + 2 + level * 4;
                for (int offset = 0; offset < 4; offset++) {
                    int py = peak + offset;
                    graphics.fill(center - offset, py, center - offset + 1, py + 1, color);
                    if (offset > 0)
                        graphics.fill(center + offset, py, center + offset + 1, py + 1, color);
                }
            }
        }
    }

    private void toggleModules() {
        if (minecraft == null || minecraft.player == null || minecraft.gameMode == null) return;
        int button =
                menu.areModulesOpen()
                        ? AbstractEnergyDrillMenu.CLOSE_MODULE_PANEL
                        : AbstractEnergyDrillMenu.OPEN_MODULE_PANEL;
        if (menu.clickMenuButton(minecraft.player, button)) {
            minecraft.gameMode.handleInventoryButtonClick(menu.containerId, button);
            updateModulesButton();
        }
    }

    /** EMI and JEI need only the open panel outside the main window. */
    public List<Rect2i> upgradeExclusionAreas() {
        if (!menu.areModulesOpen()) return List.of();
        return List.of(
                new Rect2i(
                        leftPos + mainWidth,
                        topPos + MODULE_PANEL_Y,
                        MODULE_PANEL_WIDTH,
                        MODULE_PANEL_HEIGHT));
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        if (menu instanceof CustomDrillDebugMenu) {
            diagnosticHint.visible = infoPanel == null && CustomDrillInfoOptions.hasVisibleRows();
        }
        if (infoPanel != null) {
            super.render(guiGraphics, -10000, -10000, partialTick);
            infoPanel.render(guiGraphics, font, mouseX, mouseY, partialTick);
            return;
        }
        super.render(guiGraphics, mouseX, mouseY, partialTick);
        if (!renderBarTooltip(guiGraphics, mouseX, mouseY)) {
            renderTooltip(guiGraphics, mouseX, mouseY);
        }
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (infoPanel != null) {
            infoMouseButton = button;
            if (infoPanel.click(mouseX, mouseY, button)) {
                infoPanel = null;
            }
            return true;
        }
        if (button == 0 && menu.supportsTankContainerClick()) {
            int tank = tankAt(mouseX, mouseY);
            if (tank >= 0 && canHoldFluid(menu.getCarried())) {
                PacketDistributor.sendToServer(new FluidTankClickPayload(menu.containerId, tank));
                return true;
            }
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseReleased(double mouseX, double mouseY, int button) {
        if (infoMouseButton == button) {
            infoMouseButton = -1;
            return true;
        }
        return infoPanel != null || super.mouseReleased(mouseX, mouseY, button);
    }

    @Override
    public boolean mouseDragged(double x, double y, int button, double dx, double dy) {
        return infoPanel != null || super.mouseDragged(x, y, button, dx, dy);
    }

    @Override
    public boolean keyPressed(int key, int scancode, int modifiers) {
        if (infoPanel == null) {
            return super.keyPressed(key, scancode, modifiers);
        }
        if (infoPanel.keyPressed(key, scancode, modifiers)) {
            infoPanel = null;
        }
        return true;
    }

    @Override
    protected boolean hasClickedOutside(
            double mouseX, double mouseY, int guiLeft, int guiTop, int button) {
        for (Rect2i area : upgradeExclusionAreas()) {
            if (mouseX >= area.getX()
                    && mouseX < area.getX() + area.getWidth()
                    && mouseY >= area.getY()
                    && mouseY < area.getY() + area.getHeight()) return false;
        }
        return super.hasClickedOutside(mouseX, mouseY, guiLeft, guiTop, button);
    }

    private int tankAt(double mouseX, double mouseY) {
        for (int tank = 0; tank < 2; tank++) {
            int x = tank == 0 ? firstFluidTankX : secondFluidTankX;
            int y = tank == 0 ? firstFluidTankY : secondFluidTankY;
            if (menu.getFluidCapacity(tank) > 0
                    && x >= 0
                    && y >= 0
                    && mouseX >= leftPos + x
                    && mouseX < leftPos + x + fluidTankWidth
                    && mouseY >= topPos + y
                    && mouseY < topPos + y + fluidTankHeight) {
                return tank;
            }
        }
        return -1;
    }

    private static boolean canHoldFluid(ItemStack stack) {
        return stack.getCount() == 1
                && (stack.is(Items.BUCKET)
                        || stack.getCapability(Capabilities.FluidHandler.ITEM) != null);
    }

    /** A tank's fluid and its area in screen coordinates. */
    public record HoveredFluid(FluidStack fluid, int x, int y, int width, int height) {}

    /**
     * The fluid of the tank under the mouse, so recipe viewers can look it up with the recipe/usage
     * keys.
     */
    public Optional<HoveredFluid> fluidUnderMouse(double mouseX, double mouseY) {
        int tank = tankAt(mouseX, mouseY);
        if (tank < 0) {
            return Optional.empty();
        }
        FluidStack fluid = menu.getFluidForRender(tank);
        return fluid.isEmpty()
                ? Optional.empty()
                : Optional.of(
                        new HoveredFluid(
                                fluid,
                                leftPos + (tank == 0 ? firstFluidTankX : secondFluidTankX),
                                topPos + (tank == 0 ? firstFluidTankY : secondFluidTankY),
                                fluidTankWidth,
                                fluidTankHeight));
    }

    @Override
    protected void renderBg(GuiGraphics guiGraphics, float partialTick, int mouseX, int mouseY) {
        guiGraphics.blit(
                texture,
                leftPos,
                topPos,
                0,
                0,
                mainWidth,
                imageHeight,
                textureWidth,
                textureHeight);
        renderModulePanel(guiGraphics);

        int energyHeight = menu.getEnergyProgressHeight(energyProgressHeight);
        if (energyHeight > 0) {
            blitVerticalProgress(
                    guiGraphics,
                    energyProgressTexture,
                    energyProgressX,
                    energyProgressY,
                    energyProgressWidth,
                    energyProgressHeight,
                    energyHeight);
        }

        renderFluidTank(guiGraphics, 0, firstFluidTankX, firstFluidTankY);
        renderFluidTank(guiGraphics, 1, secondFluidTankX, secondFluidTankY);

        if (horizontalMiningProgress) {
            int miningWidth = menu.getMiningProgressWidth(miningProgressWidth);
            if (miningWidth > 0) {
                guiGraphics.blit(
                        miningProgressTexture,
                        leftPos + miningProgressX,
                        topPos + miningProgressY,
                        0,
                        0,
                        miningWidth,
                        miningProgressHeight,
                        miningProgressWidth,
                        miningProgressHeight);
            }
        } else {
            int miningHeight = menu.getMiningProgressHeight(miningProgressHeight);
            if (miningHeight > 0) {
                blitVerticalProgress(
                        guiGraphics,
                        miningProgressTexture,
                        miningProgressX,
                        miningProgressY,
                        miningProgressWidth,
                        miningProgressHeight,
                        miningHeight);
            }
        }

        if (productivityProgressTexture != null) {
            int productivityWidth = menu.getProductivityProgressWidth(productivityProgressWidth);
            if (productivityWidth > 0) {
                guiGraphics.blit(
                        productivityProgressTexture,
                        leftPos + productivityProgressX,
                        topPos + productivityProgressY,
                        0,
                        0,
                        productivityWidth,
                        productivityProgressHeight,
                        productivityProgressWidth,
                        productivityProgressHeight);
            }
        }

        renderDrillIcon(guiGraphics);
    }

    private void renderModulePanel(GuiGraphics graphics) {
        if (!menu.areModulesOpen()) return;
        int x = leftPos + mainWidth;
        int y = topPos + MODULE_PANEL_Y;
        VanillaUi.panel(graphics, new Rect(x, y, MODULE_PANEL_WIDTH, MODULE_PANEL_HEIGHT));
        Component heading = DrillDiagnostics.label("modules_title", "Upgrades");
        graphics.drawString(font, heading, x + 7, y + 6, VanillaUi.TEXT, false);
        for (var slot : menu.slots) {
            if (menu.isModuleSlot(slot.index)) {
                VanillaUi.inset(
                        graphics, new Rect(leftPos + slot.x, topPos + slot.y, 16, 16), 0xFF8B8B8B);
            }
        }
        drawModuleStat(
                graphics,
                x,
                y + 37,
                DrillDiagnostics.label("modules_speed", "Speed"),
                menu.getModuleSpeedPercent());
        drawModuleStat(
                graphics, x, y + 48, Component.literal("FE/t"), menu.getModuleEnergyPercent());
        if (menu.supportsProductivityModules()) {
            drawModuleStat(
                    graphics,
                    x,
                    y + 59,
                    DrillDiagnostics.label("modules_yield", "Yield"),
                    menu.getProductivityPercent());
        }
    }

    private void drawModuleStat(GuiGraphics g, int x, int y, Component label, int percent) {
        String value = signed(percent) + "%";
        int right = x + MODULE_PANEL_WIDTH - 6 - font.width(value);
        int start = x + 7;
        String fit = font.plainSubstrByWidth(label.getString(), Math.max(0, right - start - 3));
        g.drawString(font, fit, start, y, VanillaUi.TEXT, false);
        g.drawString(font, value, right, y, VanillaUi.TEXT_ACCENT, false);
    }

    private List<Component> diagnostics() {
        if (menu instanceof CustomDrillDebugMenu debug) {
            return CustomDrillInfoOptions.lines(debug::getUiDiagnostic);
        }
        List<Component> special = menu.getUiDiagnostics();
        if (!special.isEmpty()) return special;
        List<Component> lines = new ArrayList<>();
        lines.add(DrillDiagnostics.status(menu.getWorkStatusId(), false));
        if (menu.getModuleSlotCount() > 0) {
            lines.add(DrillDiagnostics.speed(menu.getMiningSpeed(), menu.getSpeedBonusPercent()));
        }
        lines.add(DrillDiagnostics.productivity(menu.getProductivityPercent()));
        return lines;
    }

    private static String signed(int value) {
        return value > 0 ? "+" + value : Integer.toString(value);
    }

    private void renderDrillIcon(GuiGraphics guiGraphics) {
        if (drillIconX < 0 || drillIconY < 0) {
            return;
        }

        int frame =
                Math.clamp(
                        menu.getAnimationFrame(),
                        0,
                        AbstractDrillBlockEntity.GUI_ANIMATION_FRAME_COUNT - 1);
        guiGraphics.blit(
                DRILL_ICON_TEXTURE,
                leftPos + drillIconX,
                topPos + drillIconY,
                0,
                frame * DRILL_ICON_HEIGHT,
                DRILL_ICON_WIDTH,
                DRILL_ICON_HEIGHT,
                DRILL_ICON_WIDTH,
                DRILL_ICON_SHEET_HEIGHT);
    }

    private void blitVerticalProgress(
            GuiGraphics guiGraphics,
            ResourceLocation progressTexture,
            int x,
            int y,
            int width,
            int height,
            int progressHeight) {
        int offset = height - progressHeight;
        guiGraphics.blit(
                progressTexture,
                leftPos + x,
                topPos + y + offset,
                0,
                offset,
                width,
                progressHeight,
                width,
                height);
    }

    private void renderFluidTank(GuiGraphics guiGraphics, int tank, int x, int y) {
        if (x < 0 || y < 0 || fluidTankWidth <= 0 || fluidTankHeight <= 0) {
            return;
        }

        int innerWidth = Math.max(0, fluidTankWidth - FLUID_TANK_INSET * 2);
        int innerHeight = Math.max(0, fluidTankHeight - FLUID_TANK_INSET * 2);
        int fluidHeight = menu.getFluidProgressHeight(tank, innerHeight);
        if (fluidHeight > 0) {
            int offset = innerHeight - fluidHeight;
            FluidStack fluid = menu.getFluidForRender(tank);
            if (!fluid.isEmpty()) {
                renderFluid(
                        guiGraphics,
                        fluid,
                        leftPos + x + FLUID_TANK_INSET,
                        topPos + y + FLUID_TANK_INSET + offset,
                        innerWidth,
                        fluidHeight);
            }
        }
    }

    private void renderFluid(
            GuiGraphics guiGraphics, FluidStack fluid, int x, int y, int width, int height) {
        IClientFluidTypeExtensions extensions = IClientFluidTypeExtensions.of(fluid.getFluid());
        ResourceLocation stillTexture = extensions.getStillTexture(fluid);
        TextureAtlasSprite sprite =
                Minecraft.getInstance()
                        .getTextureAtlas(TextureAtlas.LOCATION_BLOCKS)
                        .apply(stillTexture);
        int tint =
                fluid.is(Fluids.WATER) || fluid.is(Fluids.FLOWING_WATER)
                        ? WATER_TINT
                        : extensions.getTintColor(fluid);
        float alpha = ((tint >> 24) & 0xFF) / 255.0F;
        float red = ((tint >> 16) & 0xFF) / 255.0F;
        float green = ((tint >> 8) & 0xFF) / 255.0F;
        float blue = (tint & 0xFF) / 255.0F;
        if (alpha <= 0.0F) {
            alpha = 1.0F;
        }

        guiGraphics.setColor(red, green, blue, alpha);
        for (int drawY = 0; drawY < height; drawY += FLUID_TILE_SIZE) {
            int tileHeight = Math.min(FLUID_TILE_SIZE, height - drawY);
            for (int drawX = 0; drawX < width; drawX += FLUID_TILE_SIZE) {
                int tileWidth = Math.min(FLUID_TILE_SIZE, width - drawX);
                guiGraphics.blit(x + drawX, y + drawY, 0, tileWidth, tileHeight, sprite);
            }
        }
        guiGraphics.setColor(1.0F, 1.0F, 1.0F, 1.0F);
    }

    private boolean renderBarTooltip(GuiGraphics guiGraphics, int mouseX, int mouseY) {
        if (isHovering(
                energyProgressX,
                energyProgressY,
                energyProgressWidth,
                energyProgressHeight,
                mouseX,
                mouseY)) {
            guiGraphics.renderTooltip(
                    font,
                    plainTooltip(
                            Component.translatable(
                                    ENERGY_TOOLTIP_KEY,
                                    menu.getEnergyStored(),
                                    menu.getEnergyCapacity())),
                    mouseX,
                    mouseY);
            return true;
        }

        int tank = tankAt(mouseX, mouseY);
        if (tank >= 0) {
            renderFluidTooltip(guiGraphics, mouseX, mouseY, tank);
            return true;
        }

        if (isHovering(
                miningProgressX,
                miningProgressY,
                miningProgressWidth,
                miningProgressHeight,
                mouseX,
                mouseY)) {
            guiGraphics.renderTooltip(
                    font,
                    plainTooltip(
                            Component.translatable(
                                    MINING_PROGRESS_TOOLTIP_KEY, menu.getMiningProgressPercent())),
                    mouseX,
                    mouseY);
            return true;
        }

        boolean baseProductivityBar =
                productivityProgressTexture != null
                        && isHovering(
                                productivityProgressX,
                                productivityProgressY,
                                productivityProgressWidth,
                                productivityProgressHeight,
                                mouseX,
                                mouseY);
        if (baseProductivityBar) {
            guiGraphics.renderComponentTooltip(font, productivityTooltip(), mouseX, mouseY);
            return true;
        }
        if (menu.areModulesOpen()
                && hoveredSlot != null
                && menu.isModuleSlot(hoveredSlot.index)
                && !hoveredSlot.hasItem()
                && menu.getCarried().isEmpty()) {
            guiGraphics.renderTooltip(
                    font,
                    menu.supportsProductivityModules()
                            ? DrillDiagnostics.label(
                                    "module_slot", "Speed, efficiency or productivity module")
                            : DrillDiagnostics.label(
                                    "module_slot_basic", "Speed or efficiency module"),
                    mouseX,
                    mouseY);
            return true;
        }
        return false;
    }

    private List<Component> productivityTooltip() {
        List<Component> lines = new ArrayList<>(4);
        lines.add(
                plainTooltip(
                        Component.translatable(
                                PRODUCTIVITY_TOOLTIP_KEY, menu.getProductivityProgressPercent())));
        lines.add(
                plainTooltip(
                                Component.translatable(
                                        PRODUCTIVITY_TOOLTIP_KEY + ".rate",
                                        menu.getProductivityPercent()))
                        .withStyle(ChatFormatting.GRAY));
        return lines;
    }

    private void renderFluidTooltip(GuiGraphics guiGraphics, int mouseX, int mouseY, int tank) {
        FluidStack fluid = menu.getFluidForRender(tank);
        Component name =
                fluid.isEmpty()
                        ? plainTooltip(Component.translatable(FLUID_EMPTY_TOOLTIP_KEY))
                        : fluid.getHoverName().copy().withStyle(style -> style.withItalic(false));
        guiGraphics.renderTooltip(
                font,
                java.util.List.of(
                        name,
                        plainTooltip(
                                Component.translatable(
                                        FLUID_AMOUNT_TOOLTIP_KEY,
                                        menu.getFluidAmount(tank),
                                        menu.getFluidCapacity(tank)))),
                java.util.Optional.empty(),
                mouseX,
                mouseY);
    }

    private static MutableComponent plainTooltip(MutableComponent component) {
        return component.withStyle(style -> style.withItalic(false));
    }

    @Override
    protected void renderLabels(GuiGraphics guiGraphics, int mouseX, int mouseY) {
        int titleWidth =
                modulesButton == null ? mainWidth - 16 : mainWidth - MODULE_BUTTON_FROM_RIGHT - 11;
        DrillDiagnostics.drawTitle(guiGraphics, font, title, titleWidth);
        guiGraphics.drawString(
                font, playerInventoryTitle, 8, playerInventoryLabelY, 0x404040, false);
    }
}
