package dev.client.worldcreation;

import dev.OresAndDrillsMod;
import dev.client.config.ConfigDiagnostics;
import dev.config.OreGenerationMode;
import dev.config.OreOverrides;
import dev.config.OreVeinSizes;
import dev.config.OreWorldDisabledOres;
import dev.config.OreWorldSettingsApplier;
import dev.world.level.levelgen.OreSpawnDimensions;
import dev.world.level.levelgen.OreTags;
import dev.world.level.levelgen.OreUnifier;
import dev.world.level.levelgen.ReplaceOreFeaturesBiomeModifier;
import dev.world.level.storage.WorldPriorityDraft;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.gui.components.Button;
import net.minecraft.client.gui.components.Checkbox;
import net.minecraft.client.gui.components.Tooltip;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.worldselection.CreateWorldScreen;
import net.minecraft.client.gui.screens.worldselection.WorldCreationContext;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.block.Block;

/**
 * Factorio-style ore generation settings editor, opened from a button injected onto
 * CreateWorldScreen.
 */
public final class OreDepositSettingsScreen extends Screen {
    private static final int MARGIN = 20;
    private static final int CORNER_MARGIN = 8;
    private static final String KEY = "gui.ores_and_drills.ore_settings.";

    private final Screen parent;

    private OreOverrideList oreOverrideList;
    private int canonicalOresCount;
    private boolean worldgenAvailable;
    private boolean worldgenScanReady;

    /** Unsaved edits kept while the mod priorities screen is open; returning rebuilds every row. */
    private PendingEdits pending;

    private Optional<List<String>> localPriorities;

    private record PendingEdits(
            Set<ResourceLocation> disabled,
            Map<ResourceLocation, OreOverrides.OreOverride> overrides,
            Set<String> dimensionDisabled,
            List<String> veinSizeOverrides) {}

    /** Survives init() rebuilds (resize, mod priorities screen) like the list's pending edits. */
    private boolean vanillaLikeGeneration = OreGenerationMode.vanillaLikeGeneration();

    public OreDepositSettingsScreen(Screen parent) {
        super(Component.translatable("gui.ores_and_drills.ore_settings.title"));
        this.parent = parent;
        localPriorities =
                parent instanceof WorldPriorityDraft draft
                        ? draft.oresAndDrills$localPriorities()
                        : Optional.empty();
    }

    @Override
    protected void init() {
        int listY = MARGIN + 32;
        int buttonY = this.height - 28;
        Component mode = Component.translatable(KEY + "vanilla_like");
        int checkboxWidth = Math.max(24, this.width - 2 * CORNER_MARGIN);
        Checkbox vanillaLikeCheckbox =
                Checkbox.builder(
                                Component.literal(
                                        ConfigDiagnostics.clip(
                                                this.font, mode, checkboxWidth - 24)),
                                this.font)
                        .selected(vanillaLikeGeneration)
                        .onValueChange((checkbox, value) -> vanillaLikeGeneration = value)
                        .tooltip(
                                Tooltip.create(
                                        mode.copy()
                                                .append("\n")
                                                .append(
                                                        Component.translatable(
                                                                KEY + "vanilla_like.tooltip"))))
                        .build();
        int fitButtons = 3 * ConfigDiagnostics.footerWidth(width, 3) + 10;
        boolean wrapControls = fitButtons + 8 + vanillaLikeCheckbox.getWidth() > width - 16;
        int checkY =
                wrapControls
                        ? buttonY - vanillaLikeCheckbox.getHeight() - 6
                        : buttonY + (20 - vanillaLikeCheckbox.getHeight()) / 2;
        int buttonWidth = ConfigDiagnostics.footerWidth(width, 3);
        int rowX =
                wrapControls
                        ? ConfigDiagnostics.footerX(width, 3, 0)
                        : Math.max(
                                CORNER_MARGIN,
                                Math.min(
                                        ConfigDiagnostics.footerX(width, 3, 0),
                                        width
                                                - CORNER_MARGIN
                                                - vanillaLikeCheckbox.getWidth()
                                                - 8
                                                - fitButtons));
        vanillaLikeCheckbox.setPosition(
                wrapControls
                        ? CORNER_MARGIN
                        : width - CORNER_MARGIN - vanillaLikeCheckbox.getWidth(),
                checkY);
        int footerTop = wrapControls ? checkY : buttonY;
        int listHeight = Math.max(1, footerTop - listY - 8);

        worldgenAvailable = parent instanceof CreateWorldScreen;
        worldgenScanReady = scanOreSpawnDimensions();
        List<String> previewOrder = localPriorities.orElseGet(OreUnifier::templatePriorities);
        List<Block> canonicalOres = canonicalOreBlocks(previewOrder);
        PendingEdits visibleDraft = pending == null ? null : rebindDraft(pending, canonicalOres);

        canonicalOresCount = canonicalOres.size();
        double scroll = oreOverrideList == null ? 0.0D : oreOverrideList.getScrollAmount();
        // Edits are stored per ore member, so they still apply when a priority change picks another
        // member of the same material as its canonical row.
        oreOverrideList =
                addRenderableWidget(
                        new OreOverrideList(
                                this.minecraft,
                                this.width,
                                listHeight,
                                listY,
                                canonicalOres,
                                visibleDraft != null
                                        ? visibleDraft.overrides()
                                        : configuredOverrides(canonicalOres),
                                visibleDraft != null
                                        ? visibleDraft.disabled()
                                        : configuredDisabled(canonicalOres),
                                visibleDraft != null ? visibleDraft.dimensionDisabled() : null,
                                visibleDraft != null ? visibleDraft.veinSizeOverrides() : null,
                                previewOrder));

        oreOverrideList.setScrollAmount(scroll);
        addRenderableWidget(
                Button.builder(
                                Component.translatable(
                                        "gui.ores_and_drills.mod_priorities.world_button"),
                                button -> openModPriorities())
                        .bounds(rowX, buttonY, buttonWidth, 20)
                        .build());
        addRenderableWidget(
                Button.builder(
                                Component.translatable("gui.ores_and_drills.ore_settings.done"),
                                button -> onDone())
                        .bounds(rowX + buttonWidth + 5, buttonY, buttonWidth, 20)
                        .build());
        addRenderableWidget(
                Button.builder(
                                Component.translatable("gui.ores_and_drills.ore_settings.cancel"),
                                button -> onClose())
                        .bounds(rowX + (buttonWidth + 5) * 2, buttonY, buttonWidth, 20)
                        .build());
        addRenderableWidget(vanillaLikeCheckbox);
    }

    private void openModPriorities() {
        capturePending();
        this.minecraft.setScreen(
                ModPrioritiesScreen.forWorld(
                        this,
                        localPriorities.orElseGet(OreUnifier::templatePriorities),
                        order -> localPriorities = Optional.of(List.copyOf(order))));
    }

    @Override
    public void resize(net.minecraft.client.Minecraft minecraft, int width, int height) {
        // Resizing re-runs init(); without this the rebuilt list would drop unsaved edits.
        capturePending();
        super.resize(minecraft, width, height);
    }

    private void capturePending() {
        if (oreOverrideList == null) return;
        Map<ResourceLocation, OreOverrides.OreOverride> overrides = new LinkedHashMap<>();
        for (String entry : oreOverrideList.collectOverrides()) {
            String[] parts = entry.split("\\|");
            ResourceLocation id = parts.length == 4 ? ResourceLocation.tryParse(parts[0]) : null;
            if (id == null) continue;
            try {
                overrides.put(
                        id,
                        new OreOverrides.OreOverride(
                                Float.parseFloat(parts[1]),
                                Float.parseFloat(parts[2]),
                                Float.parseFloat(parts[3])));
            } catch (NumberFormatException ignored) {
                // collectOverrides only writes numbers; skip anything unexpected.
            }
        }
        pending =
                new PendingEdits(
                        oreOverrideList.collectDisabled(),
                        overrides,
                        new LinkedHashSet<>(oreOverrideList.collectDimensionOverrides()),
                        List.copyOf(oreOverrideList.collectVeinSizeOverrides()));
    }

    /**
     * This walks every biome's (simulated) generation settings and reflects into arbitrary
     * third-party {@code FeatureConfiguration} classes to find ore data — inherently fragile, since
     * some mods back a feature's size with a lazy supplier tied to their own config (e.g.
     * Mekanism's {@code CachedIntValue}), which throws if read before that config is loaded (as it
     * isn't yet, here on the create-world screen). Inner call sites already guard against that
     * specific case, but this outer guard exists so that no unanticipated exception from any mod's
     * worldgen data can ever crash the game just from opening this screen — worst case, the per-ore
     * dimension/rarity hints are simply unavailable for this session.
     */
    private boolean scanOreSpawnDimensions() {
        if (!(parent instanceof CreateWorldScreen createWorldScreen)) {
            return false;
        }

        try {
            WorldCreationContext settings = createWorldScreen.getUiState().getSettings();
            OreSpawnDimensions.scanOriginalPlacedFeatures(
                    settings.worldgenLoadContext(),
                    settings.selectedDimensions().bake(settings.datapackDimensions()).dimensions());
            return true;
        } catch (RuntimeException exception) {
            OresAndDrillsMod.LOGGER.debug(
                    "Ore deposits: failed to scan ore worldgen data for the settings screen",
                    exception);
            return false;
        }
    }

    private static List<Block> canonicalOreBlocks(List<String> previewOrder) {
        return OreUnifier.previewCanonicalSources(List.copyOf(OreTags.oreBlocks()), previewOrder)
                .stream()
                .filter(block -> !ReplaceOreFeaturesBiomeModifier.isOreIgnored(block))
                .sorted(Comparator.comparing(OreUnifier::materialKeyFor))
                .toList();
    }

    /** A priority change can replace the displayed block ID without changing its material. */
    private static PendingEdits rebindDraft(PendingEdits draft, List<Block> canonicalOres) {
        Map<String, OreOverrides.OreOverride> overridesByMaterial = new LinkedHashMap<>();
        draft.overrides()
                .forEach((id, edit) -> overridesByMaterial.putIfAbsent(oreMaterial(id), edit));
        Set<String> disabledMaterials = new LinkedHashSet<>();
        draft.disabled().forEach(id -> disabledMaterials.add(oreMaterial(id)));
        Map<String, Set<String>> dimensionsByMaterial = new LinkedHashMap<>();
        for (String entry : draft.dimensionDisabled()) {
            int split = entry.indexOf('|');
            ResourceLocation id =
                    split < 0 ? null : ResourceLocation.tryParse(entry.substring(0, split));
            if (id != null) {
                dimensionsByMaterial
                        .computeIfAbsent(oreMaterial(id), key -> new LinkedHashSet<>())
                        .add(entry.substring(split + 1));
            }
        }
        Map<String, Integer> veinSizesByMaterial = new LinkedHashMap<>();
        for (String entry : draft.veinSizeOverrides()) {
            int split = entry.indexOf('|');
            if (split <= 0 || split != entry.lastIndexOf('|')) continue;
            ResourceLocation id = ResourceLocation.tryParse(entry.substring(0, split));
            if (id == null) continue;
            int mask;
            try {
                mask = Integer.parseInt(entry.substring(split + 1));
            } catch (NumberFormatException ignored) {
                continue;
            }
            mask &= OreVeinSizes.ALL;
            veinSizesByMaterial.merge(oreMaterial(id), mask, (left, right) -> left & right);
        }
        Map<ResourceLocation, OreOverrides.OreOverride> overrides = new LinkedHashMap<>();
        Set<ResourceLocation> disabled = new LinkedHashSet<>();
        Set<String> dimensions = new LinkedHashSet<>();
        Set<String> veinSizes = new LinkedHashSet<>();
        for (Block block : canonicalOres) {
            ResourceLocation id = BuiltInRegistries.BLOCK.getKey(block);
            if (id == null) continue;
            String material = oreMaterial(id);
            var edit = draft.overrides().getOrDefault(id, overridesByMaterial.get(material));
            if (edit != null) overrides.put(id, edit);
            if (disabledMaterials.contains(material)) disabled.add(id);
            for (String dimension : dimensionsByMaterial.getOrDefault(material, Set.of())) {
                dimensions.add(id + "|" + dimension);
            }
            Integer materialMask = veinSizesByMaterial.get(material);
            if (materialMask != null) {
                int mask = materialMask & OreVeinSizes.ALL;
                if (mask != OreVeinSizes.defaultMask(id)) veinSizes.add(id + "|" + mask);
            }
        }
        return new PendingEdits(disabled, overrides, dimensions, List.copyOf(veinSizes));
    }

    private static String oreMaterial(ResourceLocation id) {
        String material = OreUnifier.materialKeyFor(id);
        return material.isEmpty() ? id.toString() : material;
    }

    private static Map<ResourceLocation, OreOverrides.OreOverride> configuredOverrides(
            List<Block> blocks) {
        Map<ResourceLocation, OreOverrides.OreOverride> overrides = new LinkedHashMap<>();
        for (Block block : blocks) {
            ResourceLocation id = BuiltInRegistries.BLOCK.getKey(block);
            if (id == null) {
                continue;
            }

            OreOverrides.lookupConfigured(block).ifPresent(override -> overrides.put(id, override));
        }
        return overrides;
    }

    /** Ores already switched off for the world being created (empty for a fresh world). */
    private static Set<ResourceLocation> configuredDisabled(List<Block> blocks) {
        Set<ResourceLocation> disabled = new LinkedHashSet<>();
        for (Block block : blocks) {
            ResourceLocation id = BuiltInRegistries.BLOCK.getKey(block);
            if (id != null && OreWorldDisabledOres.isDisabled(block)) {
                disabled.add(id);
            }
        }
        return disabled;
    }

    private void onDone() {
        Set<ResourceLocation> disabled = oreOverrideList.collectDisabled();
        List<String> overrides = oreOverrideList.collectOverrides();
        List<String> dimensionOverrides = oreOverrideList.collectDimensionOverrides();
        List<String> sizeOverrides = oreOverrideList.collectVeinSizeOverrides();
        OreWorldSettingsApplier.applyOreWorldSettings(
                disabled, overrides, dimensionOverrides, vanillaLikeGeneration, sizeOverrides);
        if (parent instanceof WorldPriorityDraft draft) {
            localPriorities.ifPresent(draft::oresAndDrills$setLocalPriorities);
        }
        this.minecraft.setScreen(parent);
    }

    @Override
    public void onClose() {
        this.minecraft.setScreen(parent);
    }

    @Override
    public void render(GuiGraphics guiGraphics, int mouseX, int mouseY, float partialTick) {
        super.render(guiGraphics, mouseX, mouseY, partialTick);

        // The world-creation blur and widget backgrounds render below this final foreground pass.
        guiGraphics.pose().pushPose();
        guiGraphics.pose().translate(0.0F, 0.0F, 300.0F);
        int headerHeight = MARGIN + 32;
        int titleY = (headerHeight - this.font.lineHeight) / 2;
        ConfigDiagnostics.title(guiGraphics, this.font, this.title, this.width, titleY);
        guiGraphics.pose().popPose();
    }
}
