package dev.client.worldcreation;

import dev.config.OreDimensionOverrides;
import dev.config.OreOverrides;
import dev.config.OreVeinSizes;
import dev.world.level.levelgen.OreDepositTier;
import dev.world.level.levelgen.OreSpawnDimensions;
import dev.world.level.levelgen.OreUnifier;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.narration.NarrationElementOutput;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;
import net.neoforged.fml.ModList;

/**
 * Scrollable, Excel-style table grouped by mod namespace. Each material row groups
 * stone/deepslate/nether variants via {@link OreUnifier#materialKeyFor(Block)} and exposes one
 * enabled toggle plus 3 generation sliders.
 */
public final class OreOverrideList extends ContainerObjectSelectionList<OreOverrideList.Entry> {
    public static final int ROW_HEIGHT = 24;
    public static final int TABLE_X_OFFSET = -8;
    private static final int SCROLLBAR_GAP = 4;
    private static final int HEADER_HEIGHT = 24;
    private static final int DIMENSION_LINE_HEIGHT = 10;
    private static final int ROW_VERTICAL_PADDING = 6;
    private static final int HEADER_BACKGROUND = 0x80202020;
    private static final int HEADER_BORDER = 0x60FFFFFF;
    private static final int HEADER_TEXT = 0xD0D0D0;
    private static final int CATEGORY_BACKGROUND = 0x60303030;
    private static final int CATEGORY_BACKGROUND_HOVERED = 0x80505050;
    private static final int CATEGORY_TEXT = 0xFFE0E0E0;
    private static final int MAX_TABLE_WIDTH = 720;
    private static final int ROW_HORIZONTAL_RESERVE = 28;
    private static final int MIN_LABEL_WIDTH = 72;
    private static final int MAX_LABEL_WIDTH = 190;
    private static final int MIN_DIMENSION_WIDTH = 40;
    private static final int MAX_DIMENSION_WIDTH = 90;
    private static final int MIN_VEIN_SIZE_WIDTH = 34;
    private static final int MAX_VEIN_SIZE_WIDTH = 96;
    private static final int MAX_SLIDER_WIDTH = 110;
    private static final int MIN_SLIDER_WIDTH = 22;
    private static final int MIN_FALLBACK_LABEL_WIDTH = 42;
    private static final int MIN_FALLBACK_COLUMN_WIDTH = 24;
    private static final int VEIN_CELL_BOX_SIZE = 12;
    private static final int VEIN_CELL_BOX_GAP = 2;
    private static final int VEIN_CELL_MIN_WIDTH =
            4 * VEIN_CELL_BOX_SIZE + 3 * VEIN_CELL_BOX_GAP + 22;
    private static final int VEIN_MENU_OPTION_HEIGHT = 18;
    private static final int VEIN_MENU_PADDING = 2;
    private static final int VEIN_MENU_MIN_WIDTH = 140;
    private static final int SLIDER_GAP = 0;
    private static final double MULTIPLIER_MIN = 0.1D;
    private static final double MULTIPLIER_MAX = 5.0D;
    private static final int ROW_BACKGROUND_EVEN = 0x20FFFFFF;
    private static final int ROW_BACKGROUND_ODD = 0x10FFFFFF;
    private static final int ROW_BORDER = 0x40FFFFFF;
    private static final int ENABLED_TOGGLE_SIZE = 14;
    private static final int CHECKBOX_COLUMN_WIDTH = 20;
    private static final int SLIDER_INSET = 1;

    private final int rowWidth;
    private final int labelWidth;
    private final int dimensionWidth;
    private final int veinSizeWidth;
    private final int sliderWidth;
    private final List<ModGroup> groups = new ArrayList<>();
    private final SquareToggle masterToggle = new SquareToggle(0, 0, true);
    private OreRow openDimensionRow;
    private OreRow openVeinSizeRow;

    /**
     * Unsaved "ore|dimension" pairs carried over a screen rebuild; null reads the stored overrides.
     */
    private final Set<String> pendingDimensionDisabled;

    /**
     * Unsaved "ore|mask" size overrides carried over a screen rebuild; null reads the stored
     * overrides.
     */
    private final Map<ResourceLocation, Integer> pendingVeinSizes;

    public OreOverrideList(
            Minecraft minecraft,
            int width,
            int height,
            int y,
            List<Block> canonicalOres,
            Map<ResourceLocation, OreOverrides.OreOverride> initial,
            Set<ResourceLocation> initialDisabled) {
        this(
                minecraft,
                width,
                height,
                y,
                canonicalOres,
                initial,
                initialDisabled,
                null,
                null,
                null);
    }

    public OreOverrideList(
            Minecraft minecraft,
            int width,
            int height,
            int y,
            List<Block> canonicalOres,
            Map<ResourceLocation, OreOverrides.OreOverride> initial,
            Set<ResourceLocation> initialDisabled,
            Set<String> pendingDimensionDisabled,
            List<String> previewOrder) {
        this(
                minecraft,
                width,
                height,
                y,
                canonicalOres,
                initial,
                initialDisabled,
                pendingDimensionDisabled,
                null,
                previewOrder);
    }

    public OreOverrideList(
            Minecraft minecraft,
            int width,
            int height,
            int y,
            List<Block> canonicalOres,
            Map<ResourceLocation, OreOverrides.OreOverride> initial,
            Set<ResourceLocation> initialDisabled,
            Set<String> pendingDimensionDisabled,
            List<String> pendingVeinSizeOverrides,
            List<String> previewOrder) {
        super(minecraft, width, height, y, rowHeightFor(canonicalOres));
        this.pendingDimensionDisabled = pendingDimensionDisabled;
        this.pendingVeinSizes = parsePendingVeinSizes(pendingVeinSizeOverrides);
        setRenderHeader(true, HEADER_HEIGHT);
        int targetRowWidth =
                Math.min(MAX_TABLE_WIDTH, Math.max(0, width - ROW_HORIZONTAL_RESERVE));
        int labelWidth =
                Math.min(
                        MAX_LABEL_WIDTH,
                        Math.max(MIN_LABEL_WIDTH, targetRowWidth * 30 / 100));
        int dimensionWidth =
                Math.min(
                        MAX_DIMENSION_WIDTH,
                        Math.max(MIN_DIMENSION_WIDTH, targetRowWidth * 16 / 100));
        int veinSizeWidth =
                Math.min(
                        MAX_VEIN_SIZE_WIDTH,
                        Math.max(MIN_VEIN_SIZE_WIDTH, targetRowWidth * 14 / 100));
        int sliderWidth =
                Math.min(
                        MAX_SLIDER_WIDTH,
                        Math.max(
                                0,
                                (targetRowWidth
                                                - CHECKBOX_COLUMN_WIDTH
                                                - labelWidth
                                                - dimensionWidth
                                                - veinSizeWidth
                                                - 2 * SLIDER_GAP)
                                        / 3));
        int rowWidth =
                CHECKBOX_COLUMN_WIDTH
                        + labelWidth
                        + dimensionWidth
                        + veinSizeWidth
                        + 3 * sliderWidth
                        + 2 * SLIDER_GAP;
        // Very narrow screens can still overflow the preferred minimums; shrink the flexible
        // columns before the row can pass the viewport or its scrollbar.
        while (rowWidth > targetRowWidth) {
            if (sliderWidth > MIN_SLIDER_WIDTH) {
                sliderWidth--;
                rowWidth -= 3;
            } else if (labelWidth > MIN_FALLBACK_LABEL_WIDTH) {
                labelWidth--;
                rowWidth--;
            } else if (dimensionWidth > MIN_FALLBACK_COLUMN_WIDTH) {
                dimensionWidth--;
                rowWidth--;
            } else if (veinSizeWidth > MIN_FALLBACK_COLUMN_WIDTH) {
                veinSizeWidth--;
                rowWidth--;
            } else if (sliderWidth > 0) {
                sliderWidth--;
                rowWidth -= 3;
            } else {
                break;
            }
        }
        this.labelWidth = labelWidth;
        this.dimensionWidth = dimensionWidth;
        this.veinSizeWidth = veinSizeWidth;
        this.sliderWidth = sliderWidth;
        this.rowWidth = rowWidth;

        Map<String, List<ResourceLocation>> byMaterial = new LinkedHashMap<>();
        for (Block block : canonicalOres) {
            ResourceLocation id = BuiltInRegistries.BLOCK.getKey(block);
            if (id == null) {
                continue;
            }

            String material = OreUnifier.materialKeyFor(block);
            byMaterial
                    .computeIfAbsent(
                            material.isEmpty() ? id.getPath() : material,
                            ignored -> new ArrayList<>())
                    .add(id);
        }

        List<MaterialRowData> materials = new ArrayList<>();
        for (Map.Entry<String, List<ResourceLocation>> entry : byMaterial.entrySet()) {
            String material = entry.getKey();
            List<ResourceLocation> members = List.copyOf(entry.getValue());
            ResourceLocation preferred = preferredDisplayMember(material, members);
            ResourceLocation categoryId = preferred != null ? preferred : members.getFirst();
            OreOverrides.OreOverride existing = firstNonDefault(members, initial);
            boolean enabled = members.stream().noneMatch(initialDisabled::contains);
            materials.add(
                    new MaterialRowData(
                            material,
                            categoryId.getNamespace(),
                            members,
                            displayName(material, members),
                            dimensionInfo(members),
                            existing,
                            enabled,
                            bestPriorityRank(members, previewOrder),
                            rarityRank(material, members)));
        }

        materials.sort(
                Comparator.comparingInt(MaterialRowData::modPriorityRank)
                        .thenComparing(MaterialRowData::namespace)
                        .thenComparingInt(MaterialRowData::rarityRank)
                        .thenComparing(MaterialRowData::material));

        Map<String, ModGroup> byNamespace = new LinkedHashMap<>();
        for (MaterialRowData material : materials) {
            ModGroup group = byNamespace.computeIfAbsent(material.namespace(), ModGroup::new);
            group.rows.add(new OreRow(material));
        }

        groups.addAll(byNamespace.values());
        rebuildEntries();
    }

    private void rebuildEntries() {
        double scroll = getScrollAmount();
        clearEntries();
        for (ModGroup group : groups) {
            addEntry(new CategoryRow(group));
            if (group.expanded) {
                for (OreRow row : group.rows) {
                    addEntry(row);
                }
            }
        }
        setScrollAmount(scroll);
    }

    /**
     * Sorts material rows by the same mod-priority order OreUnifier uses to pick canonical ores.
     */
    private static int bestPriorityRank(List<ResourceLocation> members, List<String> previewOrder) {
        int best = Integer.MAX_VALUE;
        for (ResourceLocation member : members) {
            Block block = BuiltInRegistries.BLOCK.get(member);
            if (block != null) {
                int rank = previewOrder == null ? OreUnifier.modPriorityRank(block)
                        : previewOrder.indexOf(member.getNamespace());
                best = Math.min(best, rank < 0 ? Integer.MAX_VALUE / 2 : rank);
            }
        }
        return best;
    }

    private static OreOverrides.OreOverride firstNonDefault(
            List<ResourceLocation> members,
            Map<ResourceLocation, OreOverrides.OreOverride> initial) {
        for (ResourceLocation member : members) {
            OreOverrides.OreOverride override = initial.get(member);
            if (override != null) {
                return override;
            }
        }
        return OreOverrides.DEFAULT;
    }

    private static int rarityRank(String material, List<ResourceLocation> members) {
        String text = (material + " " + members).toLowerCase(Locale.ROOT);
        if (containsAny(text, "coal", "copper", "iron")) {
            return 0;
        }
        if (containsAny(
                text,
                "tin",
                "zinc",
                "lead",
                "aluminum",
                "aluminium",
                "nickel",
                "sulfur",
                "fluorite",
                "apatite")) {
            return 1;
        }
        if (containsAny(
                text, "gold", "redstone", "lapis", "quartz", "osmium", "silver", "cinnabar")) {
            return 2;
        }
        if (containsAny(
                text,
                "diamond",
                "emerald",
                "uranium",
                "uraninite",
                "ancient_debris",
                "platinum",
                "iridium")) {
            return 3;
        }
        return 1;
    }

    private static boolean containsAny(String value, String... needles) {
        for (String needle : needles) {
            if (value.contains(needle)) {
                return true;
            }
        }
        return false;
    }

    private static int rowHeightFor(List<Block> canonicalOres) {
        Map<String, List<ResourceLocation>> byMaterial = new LinkedHashMap<>();
        for (Block block : canonicalOres) {
            ResourceLocation id = BuiltInRegistries.BLOCK.getKey(block);
            if (id == null) {
                continue;
            }

            String material = OreUnifier.materialKeyFor(block);
            byMaterial
                    .computeIfAbsent(
                            material.isEmpty() ? id.getPath() : material,
                            ignored -> new ArrayList<>())
                    .add(id);
        }

        int maxDimensions = 1;
        for (List<ResourceLocation> members : byMaterial.values()) {
            maxDimensions = Math.max(maxDimensions, dimensionKeys(members).size());
        }
        return Math.max(ROW_HEIGHT, ROW_VERTICAL_PADDING + maxDimensions * DIMENSION_LINE_HEIGHT);
    }

    @Override
    public int getRowWidth() {
        return rowWidth;
    }

    @Override
    public int getRowLeft() {
        return super.getRowLeft() + TABLE_X_OFFSET;
    }

    @Override
    protected int getScrollbarPosition() {
        // Vanilla anchors the scrollbar to the list's un-shifted row bounds, so it doesn't follow
        // our TABLE_X_OFFSET and can end up past the widget's right edge (invisible) on a
        // narrow/high-GUI-scale screen. Deriving it from our own getRowRight() keeps it glued to
        // the table, and clamping keeps it on-screen either way.
        return Math.min(getRowRight() + SCROLLBAR_GAP, getX() + getWidth() - SCROLLBAR_WIDTH);
    }

    public int labelWidth() {
        return labelWidth;
    }

    public int dimensionWidth() {
        return dimensionWidth;
    }

    public int veinSizeWidth() {
        return veinSizeWidth;
    }

    public int sliderWidth() {
        return sliderWidth;
    }

    public int sliderGap() {
        return SLIDER_GAP;
    }

    public int frequencyColumnX(int rowLeft) {
        return veinSizeColumnX(rowLeft) + veinSizeWidth;
    }

    public int veinSizeColumnX(int rowLeft) {
        return dimensionColumnX(rowLeft) + dimensionWidth;
    }

    public int dimensionColumnX(int rowLeft) {
        return labelColumnX(rowLeft) + labelWidth;
    }

    public int checkboxColumnX(int rowLeft) {
        return rowLeft;
    }

    public int labelColumnX(int rowLeft) {
        return rowLeft + CHECKBOX_COLUMN_WIDTH;
    }

    public int sizeColumnX(int rowLeft) {
        return frequencyColumnX(rowLeft) + sliderWidth + SLIDER_GAP;
    }

    public int richnessColumnX(int rowLeft) {
        return sizeColumnX(rowLeft) + sliderWidth + SLIDER_GAP;
    }

    @Override
    public void renderWidget(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.renderWidget(guiGraphics, mouseX, mouseY, partialTick);
        renderStickyHeader(guiGraphics, mouseX, mouseY, partialTick);
        renderDimensionMenu(guiGraphics, mouseX, mouseY);
        renderVeinSizeMenu(guiGraphics, mouseX, mouseY);
        renderHeaderTooltip(guiGraphics, mouseX, mouseY);
    }

    @Override
    public boolean mouseClicked(double mouseX, double mouseY, int button) {
        if (button == 0 && openDimensionRow != null) {
            int option = dimensionMenuOptionAt(openDimensionRow, mouseX, mouseY);
            if (option >= 0) {
                openDimensionRow.toggleDimension(option);
                return true;
            }
            if (!openDimensionRow.isDimensionCell(mouseX, mouseY)) {
                openDimensionRow = null;
            }
        }
        if (button == 0 && openVeinSizeRow != null) {
            int option = veinSizeMenuOptionAt(openVeinSizeRow, mouseX, mouseY);
            if (option >= 0) {
                openVeinSizeRow.toggleVeinSize(OreDepositTier.fromIndex(option).orElseThrow());
                return true;
            }
            if (!openVeinSizeRow.isVeinSizeCell(mouseX, mouseY)) {
                openVeinSizeRow = null;
            }
        }
        if (button == 0 && isMasterToggleHit(mouseX, mouseY)) {
            toggleAllEnabled();
            return true;
        }
        if (isWithinHeaderBounds(mouseX, mouseY)) {
            // The sticky header is a render-only overlay: rows scrolled up past it are only hidden
            // by a scissor in renderListItems, not actually removed, so without this guard a click
            // here would fall through to whatever row is currently scrolled underneath instead of
            // hitting nothing.
            return true;
        }
        return super.mouseClicked(mouseX, mouseY, button);
    }

    private void renderDimensionMenu(GuiGraphics graphics, int mouseX, int mouseY) {
        OreRow row = openDimensionRow;
        if (row == null || row.dimensionInfo.options().size() < 2) return;
        int x = dimensionColumnX(row.lastLeft);
        int y = dimensionMenuY(row);
        int width = Math.max(dimensionWidth, 120);
        int height = row.dimensionInfo.options().size() * 18 + 4;
        graphics.pose().pushPose();
        graphics.pose().translate(0.0F, 0.0F, 400.0F);
        graphics.fill(x, y, x + width, y + height, 0xF0101010);
        graphics.renderOutline(x, y, width, height, 0xFFE0E0E0);
        for (int i = 0; i < row.dimensionInfo.options().size(); i++) {
            int optionY = y + 2 + i * 18;
            boolean hovered =
                    mouseX >= x && mouseX < x + width && mouseY >= optionY && mouseY < optionY + 18;
            if (hovered) graphics.fill(x + 1, optionY, x + width - 1, optionY + 18, 0x60404040);
            DimensionOption option = row.dimensionInfo.options().get(i);
            boolean enabled = row.dimensionEnabled.get(option.id());
            renderSquareToggle(graphics, x + 3, optionY + 2, enabled, hovered);
            drawScrollingLabel(
                    graphics, option.label(), x + 21, optionY + 5, width - 25, 0xFFFFFFFF);
        }
        graphics.pose().popPose();
    }

    private static void renderSquareToggle(
            GuiGraphics graphics, int x, int y, boolean selected, boolean hovered) {
        renderSquareToggle(graphics, x, y, selected, hovered, false);
    }

    private static void renderSquareToggle(
            GuiGraphics graphics,
            int x,
            int y,
            boolean selected,
            boolean hovered,
            boolean disabled) {
        int size = ENABLED_TOGGLE_SIZE;
        int borderWidth = 2;
        int border = disabled ? 0xFF666666 : hovered ? 0xFFFFFFFF : 0xFFE0E0E0;
        graphics.fill(x, y, x + size, y + borderWidth, border);
        graphics.fill(x, y + size - borderWidth, x + size, y + size, border);
        graphics.fill(x, y + borderWidth, x + borderWidth, y + size - borderWidth, border);
        graphics.fill(
                x + size - borderWidth, y + borderWidth, x + size, y + size - borderWidth, border);
        if (selected && !disabled) {
            graphics.fill(x + 4, y + 4, x + size - 4, y + size - 4, 0x80E0E0E0);
        }
    }

    private void renderVeinSizeMenu(GuiGraphics graphics, int mouseX, int mouseY) {
        OreRow row = openVeinSizeRow;
        if (row == null) return;
        int x = veinSizeMenuX(row);
        int y = veinSizeMenuY(row);
        int width = veinSizeMenuWidth();
        int height = veinSizeMenuHeight();
        graphics.pose().pushPose();
        graphics.pose().translate(0.0F, 0.0F, 400.0F);
        graphics.fill(x, y, x + width, y + height, 0xF0101010);
        graphics.renderOutline(x, y, width, height, 0xFFE0E0E0);
        for (OreDepositTier tier : OreDepositTier.values()) {
            int optionY = y + VEIN_MENU_PADDING + tier.index() * VEIN_MENU_OPTION_HEIGHT;
            boolean allowed = row.isVeinSizeAllowed(tier);
            boolean hovered =
                    allowed
                            && mouseX >= x
                            && mouseX < x + width
                            && mouseY >= optionY
                            && mouseY < optionY + VEIN_MENU_OPTION_HEIGHT;
            if (hovered) {
                graphics.fill(
                        x + 1, optionY, x + width - 1, optionY + VEIN_MENU_OPTION_HEIGHT, 0x60404040);
            }
            boolean enabled = row.isVeinSizeEnabled(tier);
            renderSquareToggle(graphics, x + 3, optionY + 2, enabled, hovered, !allowed);
            Component label =
                    Component.translatable(
                            "gui.ores_and_drills.ore_settings.vein_size."
                                    + tier.serializedName());
            drawScrollingLabel(
                    graphics,
                    label,
                    x + 21,
                    optionY + 5,
                    width - 25,
                    allowed ? 0xFFFFFFFF : 0xFF777777);
        }
        graphics.pose().popPose();
    }

    private int veinSizeMenuOptionAt(OreRow row, double mouseX, double mouseY) {
        int x = veinSizeMenuX(row);
        int y = veinSizeMenuY(row);
        int width = veinSizeMenuWidth();
        int height = veinSizeMenuHeight();
        if (mouseX < x || mouseX >= x + width || mouseY < y || mouseY >= y + height) return -1;
        if (mouseY < y + VEIN_MENU_PADDING) return -1;
        int option = ((int) mouseY - y - VEIN_MENU_PADDING) / VEIN_MENU_OPTION_HEIGHT;
        return option >= 0 && option < OreDepositTier.values().length ? option : -1;
    }

    private int veinSizeMenuY(OreRow row) {
        int height = veinSizeMenuHeight();
        int below = row.lastTop + row.lastHeight;
        int preferred = below + height <= getY() + this.height ? below : row.lastTop - height;
        int minY = getY() + HEADER_HEIGHT;
        int maxY = getY() + this.height - height;
        if (maxY < minY) return Math.max(getY(), Math.min(preferred, getY()));
        return Math.max(minY, Math.min(preferred, maxY));
    }

    private int veinSizeMenuX(OreRow row) {
        int width = veinSizeMenuWidth();
        int preferred = veinSizeColumnX(row.lastLeft);
        int minX = getX() + 2;
        int maxX = getX() + getWidth() - width - 2;
        return Math.max(minX, Math.min(preferred, Math.max(minX, maxX)));
    }

    private int veinSizeMenuWidth() {
        return Math.max(veinSizeWidth, VEIN_MENU_MIN_WIDTH);
    }

    private int veinSizeMenuHeight() {
        return OreDepositTier.values().length * VEIN_MENU_OPTION_HEIGHT + 2 * VEIN_MENU_PADDING;
    }

    private int dimensionMenuOptionAt(OreRow row, double mouseX, double mouseY) {
        int x = dimensionColumnX(row.lastLeft);
        int y = dimensionMenuY(row);
        int width = Math.max(dimensionWidth, 120);
        if (mouseX < x || mouseX >= x + width || mouseY < y) return -1;
        int option = ((int) mouseY - y - 2) / 18;
        return option >= 0 && option < row.dimensionInfo.options().size() ? option : -1;
    }

    private int dimensionMenuY(OreRow row) {
        int height = row.dimensionInfo.options().size() * 18 + 4;
        int below = row.lastTop + row.lastHeight;
        return below + height <= getY() + this.height ? below : row.lastTop - height;
    }

    private boolean isMasterToggleHit(double mouseX, double mouseY) {
        int x = masterToggleX();
        int y = masterToggleY();
        return mouseX >= x
                && mouseX < x + ENABLED_TOGGLE_SIZE
                && mouseY >= y
                && mouseY < y + ENABLED_TOGGLE_SIZE;
    }

    private boolean isWithinHeaderBounds(double mouseX, double mouseY) {
        int rowLeft = getRowLeft();
        int rowRight = rowLeft + getRowWidth();
        return mouseX >= rowLeft
                && mouseX < rowRight
                && mouseY >= getY()
                && mouseY < getY() + HEADER_HEIGHT;
    }

    private int masterToggleX() {
        return checkboxColumnX(getRowLeft()) + (CHECKBOX_COLUMN_WIDTH - ENABLED_TOGGLE_SIZE) / 2;
    }

    private int masterToggleY() {
        return getY() + (HEADER_HEIGHT - ENABLED_TOGGLE_SIZE) / 2;
    }

    private void toggleAllEnabled() {
        boolean newState = !anyRowEnabled();
        for (ModGroup group : groups) {
            for (OreRow row : group.rows) {
                row.enabledToggle.setSelected(newState);
            }
        }
    }

    /**
     * The header toggle shows "on" whenever at least one ore is enabled, and "off" only when every
     * ore is disabled.
     */
    private boolean anyRowEnabled() {
        for (ModGroup group : groups) {
            for (OreRow row : group.rows) {
                if (row.enabledToggle.selected()) {
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    protected void renderListItems(
            GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        // Rows scrolled up past the sticky header are only hidden by the scissor below, not
        // actually removed — the entry underneath the header still gets a render(..., mouseX,
        // mouseY, ...) call with the real cursor position, so its hover highlight / slider tooltip
        // would otherwise render right through the header. Feeding an off-screen position while the
        // cursor is over the header makes every row (and its child widgets) correctly compute
        // isHovered = false for this pass.
        if (isWithinHeaderBounds(mouseX, mouseY)) {
            mouseX = -1;
            mouseY = -1;
        }

        guiGraphics.enableScissor(
                getX(), getY() + HEADER_HEIGHT + 1, getX() + getWidth(), getY() + height);
        super.renderListItems(guiGraphics, mouseX, mouseY, partialTick);
        guiGraphics.disableScissor();
    }

    private void renderStickyHeader(
            GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        int rowLeft = getRowLeft();
        int headerY = getY();
        int headerBottom = headerY + HEADER_HEIGHT;
        int rowRight = rowLeft + getRowWidth();
        int labelX = labelColumnX(rowLeft);
        int dimensionX = dimensionColumnX(rowLeft);
        int veinSizeX = veinSizeColumnX(rowLeft);
        int frequencyX = frequencyColumnX(rowLeft);
        int sizeX = sizeColumnX(rowLeft);
        int richnessX = richnessColumnX(rowLeft);

        guiGraphics.fill(rowLeft, headerY, rowRight, headerBottom, HEADER_BACKGROUND);
        guiGraphics.hLine(rowLeft, rowRight, headerY, HEADER_BORDER);
        guiGraphics.hLine(rowLeft, rowRight, headerBottom, HEADER_BORDER);
        guiGraphics.vLine(rowLeft, headerY, headerBottom, HEADER_BORDER);
        guiGraphics.vLine(labelX, headerY, headerBottom, HEADER_BORDER);
        guiGraphics.vLine(dimensionX, headerY, headerBottom, HEADER_BORDER);
        guiGraphics.vLine(veinSizeX, headerY, headerBottom, HEADER_BORDER);
        guiGraphics.vLine(frequencyX, headerY, headerBottom, HEADER_BORDER);
        guiGraphics.vLine(sizeX - SLIDER_GAP / 2, headerY, headerBottom, HEADER_BORDER);
        guiGraphics.vLine(richnessX - SLIDER_GAP / 2, headerY, headerBottom, HEADER_BORDER);
        guiGraphics.vLine(rowRight, headerY, headerBottom, HEADER_BORDER);

        masterToggle.setSelected(anyRowEnabled());
        masterToggle.setX(masterToggleX());
        masterToggle.setY(masterToggleY());
        masterToggle.render(guiGraphics, mouseX, mouseY, partialTick);

        int textY = headerY + 9;
        Font font = Minecraft.getInstance().font;
        for (HeaderCell cell : headerCells(rowLeft)) {
            guiGraphics.drawString(
                    font,
                    fit(cell.label(), Math.max(0, cell.width() - 8)),
                    cell.x() + 4,
                    textY,
                    HEADER_TEXT);
        }
    }

    private List<HeaderCell> headerCells(int rowLeft) {
        return List.of(
                new HeaderCell(
                        Component.translatable(
                                "gui.ores_and_drills.ore_settings.column_ore"),
                        labelColumnX(rowLeft),
                        labelWidth),
                new HeaderCell(
                        Component.translatable(
                                "gui.ores_and_drills.ore_settings.column_dimension"),
                        dimensionColumnX(rowLeft),
                        dimensionWidth),
                new HeaderCell(
                        Component.translatable(
                                "gui.ores_and_drills.ore_settings.column_vein_sizes"),
                        veinSizeColumnX(rowLeft),
                        veinSizeWidth),
                new HeaderCell(
                        Component.translatable(
                                "gui.ores_and_drills.ore_settings.column_frequency"),
                        frequencyColumnX(rowLeft),
                        sliderWidth),
                new HeaderCell(
                        Component.translatable(
                                "gui.ores_and_drills.ore_settings.column_size"),
                        sizeColumnX(rowLeft),
                        sliderWidth),
                new HeaderCell(
                        Component.translatable(
                                "gui.ores_and_drills.ore_settings.column_richness"),
                        richnessColumnX(rowLeft),
                        sliderWidth));
    }

    private void renderHeaderTooltip(GuiGraphics graphics, int mouseX, int mouseY) {
        if (mouseY < getY() || mouseY >= getY() + HEADER_HEIGHT) {
            return;
        }
        Font font = Minecraft.getInstance().font;
        for (HeaderCell cell : headerCells(getRowLeft())) {
            if (mouseX < cell.x() || mouseX >= cell.x() + cell.width()) {
                continue;
            }
            if (font.width(cell.label()) > Math.max(0, cell.width() - 8)) {
                graphics.renderTooltip(font, cell.label(), mouseX, mouseY);
            }
            return;
        }
    }

    /** Every member block id of a material row whose toggle got disabled. */
    public Set<ResourceLocation> collectDisabled() {
        Set<ResourceLocation> result = new LinkedHashSet<>();
        for (ModGroup group : groups) {
            for (OreRow row : group.rows) {
                if (!row.enabledToggle.selected()) {
                    result.addAll(row.members);
                }
            }
        }
        return result;
    }

    /**
     * Serializes the editable per-material sliders for persistence in the new world's level.dat.
     */
    public List<String> collectOverrides() {
        List<String> result = new ArrayList<>();
        for (ModGroup group : groups) {
            for (OreRow row : group.rows) {
                double frequency = row.frequencySlider.multiplier();
                double size = row.sizeSlider.multiplier();
                double richness = row.richnessSlider.multiplier();
                if (frequency == 1.0D && size == 1.0D && richness == 1.0D) {
                    continue;
                }
                for (ResourceLocation member : row.members) {
                    result.add(member + "|" + frequency + "|" + size + "|" + richness);
                }
            }
        }
        return result;
    }

    /** Ore/dimension pairs disabled through the dimension popup. */
    public List<String> collectDimensionOverrides() {
        List<String> result = new ArrayList<>();
        for (ModGroup group : groups) {
            for (OreRow row : group.rows) {
                row.dimensionEnabled.forEach(
                        (dimension, enabled) -> {
                            if (!enabled) {
                                for (ResourceLocation member : row.members)
                                    result.add(member + "|" + dimension);
                            }
                        });
            }
        }
        return result;
    }

    /**
     * Explicit per-ore vein-size masks that differ from the ore's allowed default. A cleared mask
     * is written as {@code ore|0} so it stays distinct from an absent override.
     */
    public List<String> collectVeinSizeOverrides() {
        List<String> result = new ArrayList<>();
        for (ModGroup group : groups) {
            for (OreRow row : group.rows) {
                for (ResourceLocation member : row.members) {
                    int allowed = OreVeinSizes.allowedMask(member);
                    int mask = row.veinSizeMask(member) & allowed & OreVeinSizes.ALL;
                    if (mask != allowed) {
                        result.add(member + "|" + mask);
                    }
                }
            }
        }
        return result;
    }

    private static Map<ResourceLocation, Integer> parsePendingVeinSizes(List<String> encoded) {
        if (encoded == null) return null;
        Map<ResourceLocation, Integer> parsed = new LinkedHashMap<>();
        for (String entry : encoded) {
            if (entry == null) continue;
            int split = entry.indexOf('|');
            if (split <= 0 || split != entry.lastIndexOf('|')) continue;
            ResourceLocation id = ResourceLocation.tryParse(entry.substring(0, split));
            if (id == null) continue;
            try {
                parsed.put(id, Integer.parseInt(entry.substring(split + 1)));
            } catch (NumberFormatException ignored) {
                // Malformed pending entries fall back to the default mask.
            }
        }
        return Map.copyOf(parsed);
    }

    public abstract static class Entry extends ContainerObjectSelectionList.Entry<Entry> {}

    private final class CategoryRow extends Entry {
        private final ModGroup group;

        private CategoryRow(ModGroup group) {
            this.group = group;
        }

        @Override
        public void render(
                GuiGraphics guiGraphics,
                int index,
                int top,
                int left,
                int width,
                int height,
                int mouseX,
                int mouseY,
                boolean hovering,
                float partialTick) {
            int rowWidth = getRowWidth();
            guiGraphics.fill(
                    left,
                    top,
                    left + rowWidth,
                    top + height,
                    hovering ? CATEGORY_BACKGROUND_HOVERED : CATEGORY_BACKGROUND);
            guiGraphics.hLine(left, left + rowWidth, top + height - 1, ROW_BORDER);
            String arrow = group.expanded ? " \u25be" : " \u25b8";
            guiGraphics.drawString(
                    Minecraft.getInstance().font,
                    group.displayName.copy().append(arrow),
                    left + 6,
                    centeredTextY(top, height),
                    CATEGORY_TEXT);
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (button != 0) {
                return false;
            }

            group.expanded = !group.expanded;
            rebuildEntries();
            return true;
        }

        @Override
        public List<? extends GuiEventListener> children() {
            return List.of();
        }

        @Override
        public List<? extends NarratableEntry> narratables() {
            return List.of();
        }
    }

    private final class OreRow extends Entry {
        private final Component label;
        private final DimensionInfo dimensionInfo;
        private final List<ResourceLocation> members;
        private final Map<ResourceLocation, Boolean> dimensionEnabled = new LinkedHashMap<>();
        private final Map<ResourceLocation, Integer> veinSizeMasks = new LinkedHashMap<>();
        private final int allowedVeinSizeBits;
        private final SquareToggle enabledToggle;
        private final MultiplierSlider frequencySlider;
        private final MultiplierSlider sizeSlider;
        private final MultiplierSlider richnessSlider;
        private int lastLeft;
        private int lastTop;
        private int lastHeight;

        private OreRow(MaterialRowData data) {
            this.label = data.label();
            this.dimensionInfo = data.dimensionInfo();
            this.members = data.members();
            for (DimensionOption option : dimensionInfo.options()) {
                boolean enabled =
                        members.stream()
                                .noneMatch(
                                        member ->
                                                pendingDimensionDisabled != null
                                                        ? pendingDimensionDisabled.contains(
                                                                member + "|" + option.id())
                                                        : OreDimensionOverrides.isDisabled(
                                                                member, option.id()));
                dimensionEnabled.put(option.id(), enabled);
            }
            int allowedVeinBits = OreVeinSizes.ALL;
            for (ResourceLocation member : members) {
                int allowed = OreVeinSizes.allowedMask(member);
                allowedVeinBits &= allowed;
                int mask =
                        pendingVeinSizes != null
                                ? pendingVeinSizes.getOrDefault(member, allowed)
                                : OreVeinSizes.configuredMask(member);
                veinSizeMasks.put(member, mask & allowed & OreVeinSizes.ALL);
            }
            this.allowedVeinSizeBits = allowedVeinBits & OreVeinSizes.ALL;
            this.enabledToggle = new SquareToggle(0, 0, data.enabled());
            int widgetWidth = sliderWidth - SLIDER_INSET * 2 - 1;
            this.frequencySlider =
                    new MultiplierSlider(
                            0,
                            0,
                            widgetWidth,
                            20,
                            null,
                            MULTIPLIER_MIN,
                            MULTIPLIER_MAX,
                            data.override().frequency());
            this.sizeSlider =
                    new MultiplierSlider(
                            0,
                            0,
                            widgetWidth,
                            20,
                            null,
                            MULTIPLIER_MIN,
                            MULTIPLIER_MAX,
                            data.override().size());
            this.richnessSlider =
                    new MultiplierSlider(
                            0,
                            0,
                            widgetWidth,
                            20,
                            null,
                            MULTIPLIER_MIN,
                            MULTIPLIER_MAX,
                            data.override().richness());
        }

        @Override
        public void render(
                GuiGraphics guiGraphics,
                int index,
                int top,
                int left,
                int width,
                int height,
                int mouseX,
                int mouseY,
                boolean hovering,
                float partialTick) {
            this.lastLeft = left;
            this.lastTop = top;
            this.lastHeight = height;
            int rowWidth = getRowWidth();
            int labelColumnLeft = labelColumnX(left);
            guiGraphics.fill(
                    left,
                    top,
                    left + rowWidth,
                    top + height,
                    index % 2 == 0 ? ROW_BACKGROUND_EVEN : ROW_BACKGROUND_ODD);
            guiGraphics.hLine(left, left + rowWidth, top + height - 1, ROW_BORDER);
            guiGraphics.vLine(labelColumnLeft, top, top + height - 1, ROW_BORDER);
            guiGraphics.vLine(dimensionColumnX(left), top, top + height - 1, ROW_BORDER);
            guiGraphics.vLine(veinSizeColumnX(left), top, top + height - 1, ROW_BORDER);
            guiGraphics.vLine(frequencyColumnX(left), top, top + height - 1, ROW_BORDER);
            guiGraphics.vLine(
                    sizeColumnX(left) - SLIDER_GAP / 2, top, top + height - 1, ROW_BORDER);
            guiGraphics.vLine(
                    richnessColumnX(left) - SLIDER_GAP / 2, top, top + height - 1, ROW_BORDER);

            enabledToggle.setX(
                    checkboxColumnX(left) + (CHECKBOX_COLUMN_WIDTH - ENABLED_TOGGLE_SIZE) / 2);
            enabledToggle.setY(top + (height - enabledToggle.getHeight()) / 2);
            enabledToggle.render(guiGraphics, mouseX, mouseY, partialTick);

            int labelX = labelColumnLeft + 4;
            guiGraphics.drawString(
                    Minecraft.getInstance().font,
                    fit(label, dimensionColumnX(left) - labelX - 4),
                    labelX,
                    centeredTextY(top, height),
                    0xFFFFFF);
            renderDimensionLabels(guiGraphics, dimensionColumnX(left) + 4, top, height);
            renderVeinSizeCell(guiGraphics, veinSizeColumnX(left), top, height);

            int sliderY = top + (height - 20) / 2;
            frequencySlider.setX(frequencyColumnX(left) + SLIDER_INSET + 1);
            frequencySlider.setY(sliderY);
            sizeSlider.setX(sizeColumnX(left) + SLIDER_INSET + 1);
            sizeSlider.setY(sliderY);
            richnessSlider.setX(richnessColumnX(left) + SLIDER_INSET + 1);
            richnessSlider.setY(sliderY);

            frequencySlider.render(guiGraphics, mouseX, mouseY, partialTick);
            sizeSlider.render(guiGraphics, mouseX, mouseY, partialTick);
            richnessSlider.render(guiGraphics, mouseX, mouseY, partialTick);
        }

        @Override
        public boolean mouseClicked(double mouseX, double mouseY, int button) {
            if (button == 0
                    && dimensionInfo.options().size() > 1
                    && isDimensionCell(mouseX, mouseY)) {
                openDimensionRow = openDimensionRow == this ? null : this;
                if (openDimensionRow == this) openVeinSizeRow = null;
                return true;
            }
            if (button == 0 && isVeinSizeCell(mouseX, mouseY)) {
                openVeinSizeRow = openVeinSizeRow == this ? null : this;
                if (openVeinSizeRow == this) openDimensionRow = null;
                return true;
            }
            return super.mouseClicked(mouseX, mouseY, button);
        }

        private boolean isDimensionCell(double mouseX, double mouseY) {
            int x = dimensionColumnX(lastLeft);
            return mouseX >= x
                    && mouseX < x + dimensionWidth
                    && mouseY >= lastTop
                    && mouseY < lastTop + lastHeight;
        }

        private boolean isVeinSizeCell(double mouseX, double mouseY) {
            int x = veinSizeColumnX(lastLeft);
            return mouseX >= x
                    && mouseX < x + veinSizeWidth
                    && mouseY >= lastTop
                    && mouseY < lastTop + lastHeight;
        }

        private void toggleDimension(int index) {
            ResourceLocation dimension = dimensionInfo.options().get(index).id();
            dimensionEnabled.computeIfPresent(dimension, (ignored, enabled) -> !enabled);
        }

        private int veinSizeMask(ResourceLocation member) {
            return veinSizeMasks.getOrDefault(member, OreVeinSizes.allowedMask(member))
                    & OreVeinSizes.allowedMask(member)
                    & OreVeinSizes.ALL;
        }

        private int visibleVeinSizeMask() {
            int mask = OreVeinSizes.ALL;
            for (int memberMask : veinSizeMasks.values()) {
                mask &= memberMask;
            }
            return mask & allowedVeinSizeBits;
        }

        private boolean isVeinSizeAllowed(OreDepositTier tier) {
            return (allowedVeinSizeBits & (1 << tier.index())) != 0;
        }

        private boolean isVeinSizeEnabled(OreDepositTier tier) {
            return (visibleVeinSizeMask() & (1 << tier.index())) != 0;
        }

        private void toggleVeinSize(OreDepositTier tier) {
            int bit = 1 << tier.index();
            if ((allowedVeinSizeBits & bit) == 0) return;
            boolean enabled = (visibleVeinSizeMask() & bit) == 0;
            for (Map.Entry<ResourceLocation, Integer> entry : veinSizeMasks.entrySet()) {
                int allowed = OreVeinSizes.allowedMask(entry.getKey());
                int mask = entry.getValue() & allowed;
                mask = enabled ? mask | bit : mask & ~bit;
                entry.setValue(mask & allowed & OreVeinSizes.ALL);
            }
        }

        private void renderVeinSizeCell(GuiGraphics guiGraphics, int columnX, int top, int height) {
            int mask = visibleVeinSizeMask();
            if (veinSizeWidth < VEIN_CELL_MIN_WIDTH) {
                renderCompactVeinSizeCell(guiGraphics, columnX, top, height, mask);
                return;
            }
            int box = VEIN_CELL_BOX_SIZE;
            int gap = VEIN_CELL_BOX_GAP;
            int startX = columnX + 4;
            int startY = top + (height - box) / 2;
            int boxesWidth = 0;
            for (OreDepositTier tier : OreDepositTier.values()) {
                int bit = 1 << tier.index();
                int boxX = startX + tier.index() * (box + gap);
                boolean allowed = (allowedVeinSizeBits & bit) != 0;
                boolean enabled = allowed && (mask & bit) != 0;
                renderMiniSquareToggle(guiGraphics, boxX, startY, box, enabled, allowed);
                boxesWidth = boxX + box - startX;
            }
            String arrow = openVeinSizeRow == this ? "▾" : "▸";
            float scale = 1.5F;
            int arrowWidth = Minecraft.getInstance().font.width(arrow);
            float arrowX =
                    Math.min(
                            columnX + veinSizeWidth - 4.0F - arrowWidth * scale,
                            startX + boxesWidth + 4.0F);
            float arrowY =
                    top
                            + height / 2.0F
                            - Minecraft.getInstance().font.lineHeight * scale / 2.0F;
            guiGraphics.pose().pushPose();
            guiGraphics.pose().translate(arrowX, arrowY, 0.0F);
            guiGraphics.pose().scale(scale, scale, 1.0F);
            guiGraphics.drawString(
                    Minecraft.getInstance().font, arrow, 0, 0, 0xFFFFFFFF, false);
            guiGraphics.pose().popPose();
        }

        private void renderCompactVeinSizeCell(
                GuiGraphics guiGraphics, int columnX, int top, int height, int mask) {
            Font font = Minecraft.getInstance().font;
            int enabled = Integer.bitCount(mask);
            int allowed = Integer.bitCount(allowedVeinSizeBits);
            Component count = Component.literal(enabled + "/" + allowed);
            int textX = columnX + 3;
            int textY = top + (height - font.lineHeight) / 2;
            int color = enabled == 0 ? 0xFFA0A0A0 : 0xFFFFFFFF;
            guiGraphics.drawString(font, count, textX, textY, color);
            String arrow = openVeinSizeRow == this ? "▾" : "▸";
            float scale = 1.25F;
            int arrowWidth = font.width(arrow);
            float arrowX = columnX + veinSizeWidth - 2.0F - arrowWidth * scale;
            if (arrowX >= textX + font.width(count) + 1.0F) {
                float arrowY = top + height / 2.0F - font.lineHeight * scale / 2.0F;
                guiGraphics.pose().pushPose();
                guiGraphics.pose().translate(arrowX, arrowY, 0.0F);
                guiGraphics.pose().scale(scale, scale, 1.0F);
                guiGraphics.drawString(font, arrow, 0, 0, 0xFFFFFFFF, false);
                guiGraphics.pose().popPose();
            }
        }

        private static void renderMiniSquareToggle(
                GuiGraphics graphics, int x, int y, int size, boolean selected, boolean allowed) {
            int border = allowed ? 0xFFE0E0E0 : 0xFF666666;
            int borderWidth = 2;
            graphics.fill(x, y, x + size, y + borderWidth, border);
            graphics.fill(x, y + size - borderWidth, x + size, y + size, border);
            graphics.fill(x, y + borderWidth, x + borderWidth, y + size - borderWidth, border);
            graphics.fill(
                    x + size - borderWidth,
                    y + borderWidth,
                    x + size,
                    y + size - borderWidth,
                    border);
            if (selected) {
                graphics.fill(
                        x + borderWidth,
                        y + borderWidth,
                        x + size - borderWidth,
                        y + size - borderWidth,
                        0x80E0E0E0);
            }
        }

        @Override
        public List<? extends GuiEventListener> children() {
            return List.of(enabledToggle, frequencySlider, sizeSlider, richnessSlider);
        }

        @Override
        public List<? extends NarratableEntry> narratables() {
            return List.of(enabledToggle, frequencySlider, sizeSlider, richnessSlider);
        }

        private void renderDimensionLabels(GuiGraphics guiGraphics, int x, int top, int height) {
            List<DimensionOption> options = dimensionInfo.options();
            int totalHeight = options.size() * DIMENSION_LINE_HEIGHT;
            int y = top + Math.max(2, (height - totalHeight) / 2);
            for (DimensionOption option : options) {
                int color =
                        dimensionEnabled.getOrDefault(option.id(), true) ? 0xD0D0D0 : 0xFF777777;
                int labelWidth = options.size() > 1 ? dimensionWidth - 25 : dimensionWidth - 8;
                drawScrollingLabel(guiGraphics, option.label(), x, y, labelWidth, color);
                y += DIMENSION_LINE_HEIGHT;
            }
            if (options.size() > 1) {
                String arrow = openDimensionRow == this ? "▾" : "▸";
                float scale = 1.5F;
                int arrowWidth = Minecraft.getInstance().font.width(arrow);
                float arrowX = x + dimensionWidth - 10.0F - arrowWidth * scale / 2.0F;
                float arrowY =
                        top
                                + height / 2.0F
                                - Minecraft.getInstance().font.lineHeight * scale / 2.0F;
                guiGraphics.pose().pushPose();
                guiGraphics.pose().translate(arrowX, arrowY, 0.0F);
                guiGraphics.pose().scale(scale, scale, 1.0F);
                guiGraphics.drawString(
                        Minecraft.getInstance().font, arrow, 0, 0, 0xFFFFFFFF, false);
                guiGraphics.pose().popPose();
            }
        }
    }

    private static final class SquareToggle extends AbstractWidget {
        private boolean selected;

        private SquareToggle(int x, int y, boolean selected) {
            super(x, y, ENABLED_TOGGLE_SIZE, ENABLED_TOGGLE_SIZE, Component.empty());
            this.selected = selected;
        }

        private boolean selected() {
            return selected;
        }

        private void setSelected(boolean selected) {
            this.selected = selected;
        }

        @Override
        public void onClick(double mouseX, double mouseY, int button) {
            selected = !selected;
        }

        @Override
        protected void renderWidget(
                GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
            int x = getX();
            int y = getY();
            int border = 0xFFE0E0E0;
            int fill = selected ? 0x80E0E0E0 : 0x00000000;
            int hoverBorder = 0xFFFFFFFF;
            int color = isHovered() ? hoverBorder : border;
            int borderWidth = 2;

            guiGraphics.fill(x, y, x + width, y + borderWidth, color);
            guiGraphics.fill(x, y + height - borderWidth, x + width, y + height, color);
            guiGraphics.fill(x, y + borderWidth, x + borderWidth, y + height - borderWidth, color);
            guiGraphics.fill(
                    x + width - borderWidth,
                    y + borderWidth,
                    x + width,
                    y + height - borderWidth,
                    color);
            if (selected) {
                guiGraphics.fill(x + 4, y + 4, x + width - 4, y + height - 4, fill);
            }
        }

        @Override
        protected void updateWidgetNarration(NarrationElementOutput narrationElementOutput) {
            defaultButtonNarrationText(narrationElementOutput);
        }
    }

    private static Component displayName(String material, List<ResourceLocation> members) {
        ResourceLocation preferred = preferredDisplayMember(material, members);
        if (preferred != null) {
            Block block = BuiltInRegistries.BLOCK.get(preferred);
            String fallback = humanizeOrePath(preferred.getPath());
            String resolved =
                    Language.getInstance().getOrDefault(block.getDescriptionId(), fallback);
            return Component.literal(stripBaseVariantName(resolved));
        }
        return Component.literal(humanizeMaterial(material) + " Ore");
    }

    private static DimensionInfo dimensionInfo(List<ResourceLocation> members) {
        Set<ResourceLocation> keys = dimensionKeys(members);
        List<DimensionOption> parts = new ArrayList<>();
        keys.stream()
                .sorted(
                        Comparator.comparingInt(OreOverrideList::dimensionSortRank)
                                .thenComparing(ResourceLocation::toString))
                .map(id -> new DimensionOption(id, dimensionName(id)))
                .forEach(parts::add);
        if (parts.isEmpty()) {
            parts.add(
                    new DimensionOption(
                            ResourceLocation.fromNamespaceAndPath("ores_and_drills", "unknown"),
                            Component.literal("-")));
        }
        return new DimensionInfo(List.copyOf(parts));
    }

    private static Set<ResourceLocation> dimensionKeys(List<ResourceLocation> members) {
        Set<ResourceLocation> observed = OreSpawnDimensions.dimensionIdsFor(members);
        if (!observed.isEmpty()) {
            return observed;
        }

        Set<ResourceLocation> tagged = new LinkedHashSet<>();
        for (ResourceLocation member : members) {
            Block block = BuiltInRegistries.BLOCK.get(member);
            block.builtInRegistryHolder()
                    .tags()
                    .forEach(tag -> dimensionFromGroundTag(tag.location()).ifPresent(tagged::add));
        }
        return Set.copyOf(tagged);
    }

    private static Optional<ResourceLocation> dimensionFromGroundTag(ResourceLocation tagId) {
        String namespace = tagId.getNamespace();
        if ((!namespace.equals("c") && !namespace.equals("forge") && !namespace.equals("neoforge"))
                || !tagId.getPath().startsWith("ores_in_ground/")) {
            return Optional.empty();
        }

        String ground = tagId.getPath().substring("ores_in_ground/".length());
        return switch (ground) {
            case "stone", "deepslate" ->
                    Optional.of(ResourceLocation.withDefaultNamespace("overworld"));
            case "netherrack" -> Optional.of(ResourceLocation.withDefaultNamespace("the_nether"));
            case "end_stone" -> Optional.of(ResourceLocation.withDefaultNamespace("the_end"));
            default -> Optional.empty();
        };
    }

    private static Component dimensionName(ResourceLocation dimensionId) {
        String translationKey =
                "dimension."
                        + dimensionId.getNamespace()
                        + "."
                        + dimensionId.getPath().replace('/', '.');
        return Component.translatableWithFallback(translationKey, dimensionId.toString());
    }

    private static int dimensionSortRank(ResourceLocation dimensionId) {
        if (!dimensionId.getNamespace().equals("minecraft")) {
            return 3;
        }
        return switch (dimensionId.getPath()) {
            case "overworld" -> 0;
            case "the_nether" -> 1;
            case "the_end" -> 2;
            default -> 3;
        };
    }

    /**
     * Draws a left-aligned label at {@code (x, y)}. A label wider than {@code maxWidth} scrolls
     * back and forth inside that width, like vanilla button captions, so the full name can be read
     * instead of an ellipsis.
     */
    private static void drawScrollingLabel(
            GuiGraphics graphics, Component text, int x, int y, int maxWidth, int color) {
        Font font = Minecraft.getInstance().font;
        if (font.width(text) <= maxWidth) {
            graphics.drawString(font, text, x, y, color);
            return;
        }
        // Vanilla places the text at (minY + maxY - 9) / 2 + 1; these bounds put it exactly on y
        // and keep the shadow inside the scissor.
        AbstractWidget.renderScrollingString(
                graphics, font, text, x, y - 2, x + Math.max(0, maxWidth), y + 9, color);
    }

    private static Component fit(Component component, int maxWidth) {
        Minecraft minecraft = Minecraft.getInstance();
        String text = component.getString();
        if (minecraft.font.width(text) <= maxWidth) {
            return component;
        }
        return Component.literal(
                minecraft.font.plainSubstrByWidth(
                                text, Math.max(0, maxWidth - minecraft.font.width("...")))
                        + "...");
    }

    private static int centeredTextY(int top, int height) {
        return top + (height - Minecraft.getInstance().font.lineHeight) / 2;
    }

    private static String humanizeOrePath(String path) {
        String value = path.toLowerCase(Locale.ROOT);
        value = stripPrefix(value, "deepslate_");
        value = stripPrefix(value, "nether_");
        value = stripPrefix(value, "end_stone_");
        value = stripPrefix(value, "end_");
        return humanizeMaterial(value);
    }

    private static String stripBaseVariantName(String name) {
        String result = name.trim();
        String lower = result.toLowerCase(Locale.ROOT);
        if (lower.startsWith("deepslate ")) {
            result = result.substring("deepslate ".length());
        } else if (lower.startsWith("nether ")) {
            result = result.substring("nether ".length());
        } else if (lower.startsWith("end stone ")) {
            result = result.substring("end stone ".length());
        } else if (lower.startsWith("end ")) {
            result = result.substring("end ".length());
        } else if (lower.startsWith("глубинносланцевая ")) {
            result = result.substring("глубинносланцевая ".length());
        } else if (lower.startsWith("глубинносланцевый ")) {
            result = result.substring("глубинносланцевый ".length());
        } else if (lower.startsWith("незер-")) {
            result = result.substring("незер-".length());
        } else if (lower.startsWith("незерская ")) {
            result = result.substring("незерская ".length());
        } else if (lower.startsWith("эндская ")) {
            result = result.substring("эндская ".length());
        } else if (lower.startsWith("эндерняковая ")) {
            result = result.substring("эндерняковая ".length());
        }
        if (result.isEmpty()) {
            return name;
        }
        return Character.toUpperCase(result.charAt(0)) + result.substring(1);
    }

    private static ResourceLocation preferredDisplayMember(
            String material, List<ResourceLocation> members) {
        ResourceLocation fallback = null;
        for (ResourceLocation member : members) {
            String path = member.getPath();
            if (path.equals(material + "_ore") || path.equals("ore_" + material)) {
                return member;
            }
            if (fallback == null && !isBaseNamedVariant(path)) {
                fallback = member;
            }
        }
        return fallback != null ? fallback : members.isEmpty() ? null : members.getFirst();
    }

    private static boolean isBaseNamedVariant(String path) {
        return path.contains("deepslate")
                || path.contains("netherrack")
                || path.startsWith("nether_")
                || path.startsWith("end_")
                || path.startsWith("end_stone_");
    }

    private static String humanizeMaterial(String material) {
        String[] parts = material.replace('-', '_').split("_");
        StringBuilder result = new StringBuilder();
        for (String part : parts) {
            if (part.isEmpty()) {
                continue;
            }
            if (!result.isEmpty()) {
                result.append(' ');
            }
            result.append(Character.toUpperCase(part.charAt(0)));
            if (part.length() > 1) {
                result.append(part.substring(1));
            }
        }
        return result.isEmpty() ? material : result.toString();
    }

    private static String stripPrefix(String value, String prefix) {
        return value.startsWith(prefix) ? value.substring(prefix.length()) : value;
    }

    private static final class ModGroup {
        private final String namespace;
        private final Component displayName;
        private final List<OreRow> rows = new ArrayList<>();
        private boolean expanded = true;

        private ModGroup(String namespace) {
            this.namespace = namespace;
            this.displayName = Component.literal(modDisplayName(namespace));
        }
    }

    private static String modDisplayName(String namespace) {
        return ModList.get()
                .getModContainerById(namespace)
                .map(container -> container.getModInfo().getDisplayName())
                .filter(name -> !name.isBlank())
                .orElse(namespace);
    }

    private record MaterialRowData(
            String material,
            String namespace,
            List<ResourceLocation> members,
            Component label,
            DimensionInfo dimensionInfo,
            OreOverrides.OreOverride override,
            boolean enabled,
            int modPriorityRank,
            int rarityRank) {}

    private record HeaderCell(Component label, int x, int width) {}

    private record DimensionOption(ResourceLocation id, Component label) {}

    private record DimensionInfo(List<DimensionOption> options) {}
}
