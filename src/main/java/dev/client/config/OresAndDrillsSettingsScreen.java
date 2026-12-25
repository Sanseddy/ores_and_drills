package dev.client.config;

import dev.OresAndDrillsMod;
import dev.client.worldcreation.ModPrioritiesScreen;
import dev.config.ConfigReloader;
import dev.config.OreDepositConfig;
import dev.config.OreSettingsPresetManager;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.function.Consumer;
import java.util.function.IntConsumer;
import net.minecraft.ChatFormatting;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.AbstractWidget;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.ContainerObjectSelectionList;
import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.client.gui.components.EditBox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.components.events.GuiEventListener;
import net.minecraft.client.gui.narration.NarratableEntry;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.neoforge.common.ModConfigSpec;

/**
 * The mod's own config screen (mod list "Config" button). Edits are held here and written to the
 * common config together on "Done"; "Cancel" discards all of them, including mod priorities and
 * excluded ores.
 */
public final class OresAndDrillsSettingsScreen extends Screen {
    private static final int MARGIN = 20;
    private static final int ROW_HEIGHT = 24;
    private static final int WIDGET_WIDTH = 150;
    private static final String KEY = "gui.ores_and_drills.settings.";

    private final Screen parent;
    private final Values values;
    private SettingsList list;
    private Button done;
    private int widgetWidth;
    private String minSpacingText;
    private String maxSpacingText;

    /** Pending edits; survives init() so resizing and sub-screens keep them. */
    private static final class Values {
        int minSpacing;
        int maxSpacing;
        double growth;
        double maxMultiplier;
        List<String> ignoredOres;
        List<String> modPriorities;
        String preset;
        OreDepositConfig.SmallDepositPlacement smallPlacement;

        static Values current() {
            Values values = new Values();
            values.minSpacing = get(OreDepositConfig.MIN_LARGE_DEPOSIT_SPACING);
            values.maxSpacing = get(OreDepositConfig.MAX_LARGE_DEPOSIT_SPACING);
            values.growth = get(OreDepositConfig.ORE_MINING_EXPONENTIAL_GROWTH);
            values.maxMultiplier = get(OreDepositConfig.ORE_MINING_MAX_EXPONENTIAL_MULTIPLIER);
            values.ignoredOres = List.copyOf(get(OreDepositConfig.IGNORED_ORES));
            values.modPriorities = List.copyOf(get(OreDepositConfig.MOD_PRIORITIES));
            values.preset = get(OreDepositConfig.ACTIVE_PRESET);
            values.smallPlacement = get(OreDepositConfig.SMALL_DEPOSIT_PLACEMENT);
            return values;
        }

        static Values defaults() {
            Values values = new Values();
            values.minSpacing = OreDepositConfig.MIN_LARGE_DEPOSIT_SPACING.getDefault();
            values.maxSpacing = OreDepositConfig.MAX_LARGE_DEPOSIT_SPACING.getDefault();
            values.growth = OreDepositConfig.ORE_MINING_EXPONENTIAL_GROWTH.getDefault();
            values.maxMultiplier =
                    OreDepositConfig.ORE_MINING_MAX_EXPONENTIAL_MULTIPLIER.getDefault();
            values.ignoredOres = List.copyOf(OreDepositConfig.IGNORED_ORES.getDefault());
            values.modPriorities = List.copyOf(OreDepositConfig.MOD_PRIORITIES.getDefault());
            values.preset = OreDepositConfig.ACTIVE_PRESET.getDefault();
            values.smallPlacement = OreDepositConfig.SMALL_DEPOSIT_PLACEMENT.getDefault();
            return values;
        }

        private static <T> T get(ModConfigSpec.ConfigValue<T> value) {
            try {
                return value.get();
            } catch (IllegalStateException exception) {
                return value.getDefault();
            }
        }
    }

    public OresAndDrillsSettingsScreen(Screen parent) {
        super(Component.translatable(KEY + "title"));
        this.parent = parent;
        this.values = Values.current();
        resetSpacingText();
    }

    @Override
    protected void init() {
        int listY = MARGIN + 16;
        widgetWidth = Math.max(60, Math.min(WIDGET_WIDTH, (this.width - 40) / 2));
        double scroll = list == null ? 0.0D : list.getScrollAmount();
        list =
                addRenderableWidget(
                        new SettingsList(
                                this.minecraft,
                                this.width,
                                Math.max(48, this.height - listY - 36),
                                listY));
        populate();
        list.setScrollAmount(scroll);

        int buttonY = this.height - 28;
        addRenderableWidget(
                Button.builder(
                                Component.translatable(KEY + "reset"),
                                button -> {
                                    Values defaults = Values.defaults();
                                    copy(defaults, values);
                                    resetSpacingText();
                                    rebuildWidgets();
                                })
                        .bounds(
                                ConfigDiagnostics.footerX(width, 3, 0),
                                buttonY,
                                ConfigDiagnostics.footerWidth(width, 3),
                                20)
                        .build());
        done =
                addRenderableWidget(
                        Button.builder(
                                        Component.translatable(
                                                "gui.ores_and_drills.ore_settings.done"),
                                        button -> onDone())
                                .bounds(
                                        ConfigDiagnostics.footerX(width, 3, 1),
                                        buttonY,
                                        ConfigDiagnostics.footerWidth(width, 3),
                                        20)
                                .build());
        addRenderableWidget(
                Button.builder(
                                Component.translatable("gui.ores_and_drills.ore_settings.cancel"),
                                button -> onClose())
                        .bounds(
                                ConfigDiagnostics.footerX(width, 3, 2),
                                buttonY,
                                ConfigDiagnostics.footerWidth(width, 3),
                                20)
                        .build());
        refreshSaveState();
    }

    private void resetSpacingText() {
        minSpacingText = Integer.toString(values.minSpacing);
        maxSpacingText = Integer.toString(values.maxSpacing);
    }

    private boolean draftValid() {
        int min = OreDepositConfig.MIN_LARGE_DEPOSIT_SPACING_LIMIT;
        int max = OreDepositConfig.MAX_LARGE_DEPOSIT_SPACING_LIMIT;
        return validInteger(minSpacingText, min, max)
                && validInteger(maxSpacingText, min, max)
                && presetId(values.preset) != null;
    }

    private void refreshSaveState() {
        if (done != null) done.active = draftValid();
    }

    private void populate() {
        int min = OreDepositConfig.MIN_LARGE_DEPOSIT_SPACING_LIMIT;
        int max = OreDepositConfig.MAX_LARGE_DEPOSIT_SPACING_LIMIT;

        list.section("deposits");
        list.setting(
                "min_spacing",
                integerBox(
                        minSpacingText,
                        min,
                        max,
                        text -> minSpacingText = text,
                        value -> values.minSpacing = value));
        list.setting(
                "max_spacing",
                integerBox(
                        maxSpacingText,
                        min,
                        max,
                        text -> maxSpacingText = text,
                        value -> values.maxSpacing = value));
        list.setting(
                "small_placement",
                CycleButton.<OreDepositConfig.SmallDepositPlacement>builder(
                                placement ->
                                        Component.translatable(
                                                KEY
                                                        + "small_placement."
                                                        + placement
                                                                .name()
                                                                .toLowerCase(Locale.ROOT)))
                        .withValues(OreDepositConfig.SmallDepositPlacement.values())
                        .withInitialValue(values.smallPlacement)
                        .displayOnlyValue()
                        .create(
                                0,
                                0,
                                widgetWidth,
                                20,
                                Component.empty(),
                                (button, value) -> values.smallPlacement = value));

        list.section("mining");
        list.setting(
                "growth",
                new RangeSlider(
                        widgetWidth,
                        0.0D,
                        1.0D,
                        0.01D,
                        values.growth,
                        value -> Component.literal(String.format(Locale.ROOT, "%.2f", value)),
                        value -> values.growth = value));
        list.setting(
                "max_multiplier",
                new RangeSlider(
                        widgetWidth,
                        1.0D,
                        100.0D,
                        0.5D,
                        values.maxMultiplier,
                        value -> Component.literal(String.format(Locale.ROOT, "×%.1f", value)),
                        value -> values.maxMultiplier = value));

        list.section("generation");
        list.setting("preset", presetWidget());
        list.setting(
                "ignored_ores",
                Button.builder(
                                Component.translatable(KEY + "edit", values.ignoredOres.size()),
                                button ->
                                        this.minecraft.setScreen(
                                                new StringListScreen(
                                                        this,
                                                        Component.translatable(
                                                                KEY + "ignored_ores"),
                                                        Component.translatable(
                                                                KEY + "ignored_ores.hint"),
                                                        values.ignoredOres,
                                                        OresAndDrillsSettingsScreen::isBlockOrTagId,
                                                        edited ->
                                                                values.ignoredOres =
                                                                        List.copyOf(edited))))
                        .size(widgetWidth, 20)
                        .build());
        list.setting(
                "mod_priorities",
                Button.builder(
                                Component.translatable(KEY + "configure"),
                                button ->
                                        this.minecraft.setScreen(
                                                new ModPrioritiesScreen(
                                                        this,
                                                        values.modPriorities,
                                                        edited ->
                                                                values.modPriorities =
                                                                        List.copyOf(edited))))
                        .size(widgetWidth, 20)
                        .build());
    }

    /**
     * A typed whole number; out-of-range or non-numeric text turns red and keeps the last valid
     * value.
     */
    private static boolean validInteger(String text, int min, int max) {
        try {
            int value = Integer.parseInt(text);
            return value >= min && value <= max;
        } catch (NumberFormatException exception) {
            return false;
        }
    }

    private EditBox integerBox(
            String initial, int min, int max, Consumer<String> onDraft, IntConsumer onValid) {
        EditBox box = new EditBox(this.font, 0, 0, widgetWidth, 20, Component.empty());
        box.setMaxLength(String.valueOf(max).length());
        box.setFilter(text -> text.chars().allMatch(Character::isDigit));
        box.setValue(initial);
        box.setTextColor(validInteger(initial, min, max) ? 0xE0E0E0 : 0xFF5555);
        box.setResponder(
                text -> {
                    boolean valid = validInteger(text, min, max);
                    box.setTextColor(valid ? 0xE0E0E0 : 0xFF5555);
                    onDraft.accept(text);
                    if (valid) onValid.accept(Integer.parseInt(text));
                    refreshSaveState();
                });
        return box;
    }

    /**
     * Presets come from datapacks, so outside a world the list may be unknown; then the id is typed
     * in.
     */
    private AbstractWidget presetWidget() {
        Set<ResourceLocation> known =
                new LinkedHashSet<>(OreSettingsPresetManager.presets().keySet());
        ResourceLocation current = presetId(values.preset);
        if (current != null) known.add(current);
        if (known.size() > 1 && current != null) {
            return CycleButton.<ResourceLocation>builder(id -> Component.literal(id.toString()))
                    .withValues(List.copyOf(known))
                    .withInitialValue(current)
                    .displayOnlyValue()
                    .create(
                            0,
                            0,
                            widgetWidth,
                            20,
                            Component.empty(),
                            (button, value) -> {
                                values.preset = value.toString();
                                refreshSaveState();
                            });
        }
        EditBox box = new EditBox(this.font, 0, 0, widgetWidth, 20, Component.empty());
        box.setMaxLength(256);
        box.setValue(values.preset);
        box.setTextColor(presetId(values.preset) != null ? 0xE0E0E0 : 0xFF5555);
        box.setResponder(
                text -> {
                    values.preset = text.trim();
                    box.setTextColor(presetId(values.preset) != null ? 0xE0E0E0 : 0xFF5555);
                    refreshSaveState();
                });
        return box;
    }

    private static ResourceLocation presetId(String text) {
        ResourceLocation id = ResourceLocation.tryParse(text);
        return id != null && !id.getPath().isEmpty() ? id : null;
    }

    private static boolean isBlockOrTagId(String id) {
        String location = id.startsWith("#") ? id.substring(1) : id;
        return presetId(location) != null;
    }

    private static void copy(Values from, Values to) {
        to.minSpacing = from.minSpacing;
        to.maxSpacing = from.maxSpacing;
        to.growth = from.growth;
        to.maxMultiplier = from.maxMultiplier;
        to.ignoredOres = from.ignoredOres;
        to.modPriorities = from.modPriorities;
        to.preset = from.preset;
        to.smallPlacement = from.smallPlacement;
    }

    private void onDone() {
        if (!draftValid()) return;
        OreDepositConfig.MIN_LARGE_DEPOSIT_SPACING.set(
                Math.min(values.minSpacing, values.maxSpacing));
        OreDepositConfig.MAX_LARGE_DEPOSIT_SPACING.set(
                Math.max(values.minSpacing, values.maxSpacing));
        OreDepositConfig.ORE_MINING_EXPONENTIAL_GROWTH.set(values.growth);
        OreDepositConfig.ORE_MINING_MAX_EXPONENTIAL_MULTIPLIER.set(values.maxMultiplier);
        OreDepositConfig.IGNORED_ORES.set(values.ignoredOres);
        OreDepositConfig.MOD_PRIORITIES.set(values.modPriorities);
        OreDepositConfig.SMALL_DEPOSIT_PLACEMENT.set(values.smallPlacement);
        OreDepositConfig.ACTIVE_PRESET.set(values.preset);
        OreDepositConfig.SPEC.save();
        ConfigReloader.reload();
        OresAndDrillsMod.LOGGER.debug("Ores & Drills: settings saved from the config screen");
        this.minecraft.setScreen(parent);
    }

    @Override
    public void onClose() {
        this.minecraft.setScreen(parent);
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.render(guiGraphics, mouseX, mouseY, partialTick);
        ConfigDiagnostics.title(guiGraphics, this.font, this.title, this.width, MARGIN - 6);
    }

    private final class SettingsList extends ContainerObjectSelectionList<SettingsList.Row> {
        SettingsList(Minecraft minecraft, int width, int height, int y) {
            super(minecraft, width, height, y, ROW_HEIGHT);
        }

        void section(String key) {
            addEntry(new SectionRow(Component.translatable(KEY + "section." + key)));
        }

        void setting(String key, AbstractWidget widget) {
            Component description = Component.translatable(KEY + key + ".tooltip");
            widget.setTooltip(Tooltip.create(description));
            addEntry(new SettingRow(Component.translatable(KEY + key), description, widget));
        }

        @Override
        public int getRowWidth() {
            return Math.min(420, this.width - 40);
        }

        abstract class Row extends ContainerObjectSelectionList.Entry<Row> {}

        private final class SectionRow extends Row {
            private final Component title;

            SectionRow(Component title) {
                this.title = title.copy().withStyle(ChatFormatting.BOLD, ChatFormatting.YELLOW);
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
                var font = Minecraft.getInstance().font;
                int textY = top + height - font.lineHeight - 3;
                guiGraphics.drawString(font, title, left, textY, 0xFFFFFF);
                guiGraphics.hLine(left, left + width, top + height - 1, 0x60FFFFFF);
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

        private final class SettingRow extends Row {
            private final Component label;
            private final Component description;
            private final AbstractWidget widget;

            SettingRow(Component label, Component description, AbstractWidget widget) {
                this.label = label;
                this.description = description;
                this.widget = widget;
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
                var font = Minecraft.getInstance().font;
                int labelWidth = width - widgetWidth - 8;
                String text = ConfigDiagnostics.clip(font, label, labelWidth);
                int textY = top + (height - font.lineHeight) / 2;
                guiGraphics.drawString(font, text, left, textY, 0xE0E0E0);
                if (hovering && mouseX < left + labelWidth) {
                    // The label explains the setting too, not only the widget's own tooltip.
                    setTooltipForNextRenderPass(
                            font.split(
                                    label.copy()
                                            .append("\n")
                                            .append(
                                                    description
                                                            .copy()
                                                            .withStyle(ChatFormatting.GRAY)),
                                    260));
                }
                widget.setPosition(left + width - widgetWidth, top + (height - 20) / 2);
                widget.render(guiGraphics, mouseX, mouseY, partialTick);
            }

            @Override
            public List<? extends GuiEventListener> children() {
                return List.of(widget);
            }

            @Override
            public List<? extends NarratableEntry> narratables() {
                return List.of(widget);
            }
        }
    }
}
