package dev.compat.jei;

import dev.OresAndDrillsMod;
import dev.client.AbstractEnergyDrillScreen;
import dev.compat.DrillRecipePages;
import dev.compat.RecipeViewerOres;
import dev.drill.custom.CustomDrillBlocks;
import dev.drill.custom.CustomDrillViewerCatalog;
import dev.drill.custom.CustomDrillViewerCatalog.Entry;
import dev.recipe.DrillMiningCondition;
import dev.recipe.DrillMiningRecipe;
import dev.recipe.DrillMiningRecipes;
import dev.registry.ModBlocks;
import dev.world.block.entity.AbstractDrillBlockEntity;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import mezz.jei.api.IModPlugin;
import mezz.jei.api.JeiPlugin;
import mezz.jei.api.gui.builder.IClickableIngredientFactory;
import mezz.jei.api.gui.builder.IRecipeLayoutBuilder;
import mezz.jei.api.gui.builder.ITooltipBuilder;
import mezz.jei.api.gui.drawable.IDrawable;
import mezz.jei.api.gui.handlers.IGuiContainerHandler;
import mezz.jei.api.gui.ingredient.IRecipeSlotsView;
import mezz.jei.api.helpers.IGuiHelper;
import mezz.jei.api.ingredients.subtypes.ISubtypeInterpreter;
import mezz.jei.api.ingredients.subtypes.UidContext;
import mezz.jei.api.neoforge.NeoForgeTypes;
import mezz.jei.api.recipe.IFocusGroup;
import mezz.jei.api.recipe.IRecipeManager;
import mezz.jei.api.recipe.RecipeIngredientRole;
import mezz.jei.api.recipe.RecipeType;
import mezz.jei.api.recipe.category.IRecipeCategory;
import mezz.jei.api.registration.IGuiHandlerRegistration;
import mezz.jei.api.registration.IRecipeCategoryRegistration;
import mezz.jei.api.registration.IRecipeRegistration;
import mezz.jei.api.registration.ISubtypeRegistration;
import mezz.jei.api.runtime.IClickableIngredient;
import mezz.jei.api.runtime.IJeiRuntime;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphics;
import net.minecraft.client.renderer.Rect2i;
import net.minecraft.core.HolderSet;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.RecipeManager;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.fluids.FluidStack;
import org.jetbrains.annotations.Nullable;

@JeiPlugin
public final class DrillMiningJeiPlugin implements IModPlugin {
    private static final RecipeType<Page> TYPE =
            RecipeType.create("ores_and_drills", "drill_mining", Page.class);
    private static final int MAX_CUSTOM_CATEGORIES = 32;
    private static final int MAX_VIEWER_PAGES = 20_000;

    private final Map<ResourceLocation, RecipeType<Page>> authorCategories = new LinkedHashMap<>();
    private List<ConfiguredDrill> configured = List.of();

    private record ConfiguredDrill(
            Entry entry, CustomDrillJeiLayout layout, CustomDrillJeiCosts costs) {}

    private record Page(
            DrillMiningRecipe recipe,
            @Nullable ConfiguredDrill drill,
            @Nullable ResourceLocation id) {}

    private static final ResourceLocation DRILL_JEI =
            ResourceLocation.fromNamespaceAndPath(
                    "ores_and_drills", "textures/gui/jei/drill_jei.png");
    private static final ResourceLocation DRILL_ICON =
            ResourceLocation.fromNamespaceAndPath("ores_and_drills", "textures/gui/drill_gui.png");
    private static final ResourceLocation MINING_PROGRESS =
            ResourceLocation.fromNamespaceAndPath("ores_and_drills", "textures/gui/progress_2.png");

    @Override
    public ResourceLocation getPluginUid() {
        return ResourceLocation.fromNamespaceAndPath("ores_and_drills", "drill_mining");
    }

    @Override
    public void registerItemSubtypes(ISubtypeRegistration registration) {
        registration.registerSubtypeInterpreter(
                ModBlocks.CUSTOM_DRILL_ITEM.get(),
                new ISubtypeInterpreter<ItemStack>() {
                    @Override
                    public Object getSubtypeData(ItemStack stack, UidContext context) {
                        ResourceLocation id = CustomDrillBlocks.profileId(stack);
                        return id == null ? "" : id.toString();
                    }

                    @Override
                    public String getLegacyStringSubtypeInfo(ItemStack stack, UidContext context) {
                        return getSubtypeData(stack, context).toString();
                    }
                });
    }

    @Override
    public void registerCategories(IRecipeCategoryRegistration registration) {
        IGuiHelper gui = registration.getJeiHelpers().getGuiHelper();
        authorCategories.clear();
        List<ConfiguredDrill> definitions = new ArrayList<>();
        for (Entry entry : CustomDrillViewerCatalog.entries()) {
            CustomDrillJeiCosts costs = CustomDrillJeiCosts.read(entry);
            if (costs == null) {
                OresAndDrillsMod.LOGGER.warn("JEI: invalid or oversized costs for {}", entry.id());
                continue;
            }
            definitions.add(new ConfiguredDrill(entry, CustomDrillJeiLayout.read(entry), costs));
        }
        configured = List.copyOf(definitions);
        List<IRecipeCategory<?>> customCategories = new ArrayList<>();
        for (ConfiguredDrill drill : configured) {
            var id = drill.layout.category();
            if (id == null || authorCategories.containsKey(id)) continue;
            if (authorCategories.size() >= MAX_CUSTOM_CATEGORIES) {
                OresAndDrillsMod.LOGGER.warn(
                        "JEI: too many custom drill categories; {} uses the original category",
                        drill.entry.id());
                continue;
            }
            var type = new RecipeType<>(id, Page.class);
            authorCategories.put(id, type);
            customCategories.add(
                    new Category(
                            gui,
                            type,
                            Component.literal(drill.layout.categoryTitle()),
                            CustomDrillBlocks.kit(drill.entry.id(), drill.entry.name()),
                            true));
        }
        boolean hasSharedRows =
                configured.stream()
                        .anyMatch(
                                drill ->
                                        drill.layout.category() == null
                                                || !authorCategories.containsKey(
                                                        drill.layout.category()));
        registration.addRecipeCategories(
                new Category(
                        gui,
                        TYPE,
                        Component.translatable("recipe.ores_and_drills.drill_mining"),
                        new ItemStack(ModBlocks.ADVANCED_MINING_DRILL_ITEM.get()),
                        hasSharedRows));
        registration.addRecipeCategories(customCategories.toArray(IRecipeCategory[]::new));
    }

    @Override
    public void registerRecipes(IRecipeRegistration registration) {
        RecipeManager manager = DrillRecipePages.clientRecipes();
        if (manager == null) {
            OresAndDrillsMod.LOGGER.warn(
                    "JEI: no client recipe manager, drill recipes not registered");
            return;
        }
        List<DrillMiningRecipe> stock = DrillRecipePages.pages(manager);
        Map<RecipeType<Page>, List<Page>> all = new LinkedHashMap<>();
        List<Page> original = new ArrayList<>();
        all.put(TYPE, original);
        for (DrillMiningRecipe recipe : stock) original.add(new Page(recipe, null, null));
        Map<Block, DrillMiningRecipe> winners = new IdentityHashMap<>();
        for (var holder : DrillMiningRecipes.ordered(manager)) {
            holder.value().input().forEach(ore -> winners.putIfAbsent(ore.value(), holder.value()));
        }
        int count = 0;
        outer:
        for (ConfiguredDrill drill : configured) {
            var id = drill.layout.category();
            RecipeType<Page> type = id == null ? TYPE : authorCategories.getOrDefault(id, TYPE);
            List<Page> rows = all.computeIfAbsent(type, ignored -> new ArrayList<>());
            ItemStack tool = new ItemStack(BuiltInRegistries.ITEM.get(drill.entry.tool()));
            for (int i = 0; i < stock.size(); i++) {
                if (count >= MAX_VIEWER_PAGES) {
                    OresAndDrillsMod.LOGGER.warn("JEI: reached the custom drill recipe page limit");
                    break outer;
                }
                DrillMiningRecipe page = stock.get(i);
                if (!drill.costs.canShow(page)) continue;
                var ores =
                        page.input().stream()
                                .filter(
                                        ore -> {
                                            var baseline = winners.get(ore.value());
                                            var state = ore.value().defaultBlockState();
                                            return baseline != null
                                                    && baseline.minimumDrillTier()
                                                            <= drill.entry.level()
                                                    && (tool.isEmpty()
                                                            || !state.requiresCorrectToolForDrops()
                                                            || tool.isCorrectToolForDrops(state));
                                        })
                                .toList();
                if (ores.isEmpty()) continue;
                int minimum =
                        ores.stream()
                                .map(ore -> winners.get(ore.value()))
                                .mapToInt(DrillMiningRecipe::minimumDrillTier)
                                .min()
                                .orElseThrow();
                ResourceLocation recipeId =
                        ResourceLocation.fromNamespaceAndPath(
                                drill.entry.id().getNamespace(),
                                "custom_drill/" + drill.entry.id().getPath() + "/" + i);
                rows.add(
                        new Page(
                                new DrillMiningRecipe(
                                        HolderSet.direct(ores),
                                        page.fluid(),
                                        minimum,
                                        page.conditions(),
                                        page.priority(),
                                        page.result()),
                                drill,
                                recipeId));
                count++;
            }
        }
        OresAndDrillsMod.LOGGER.info(
                "JEI: {} stock and {} custom drill pages", stock.size(), count);
        all.forEach(registration::addRecipes);
    }

    /**
     * JEI's built-in "Block Tags"/"Item Tags" categories (minecraft:tag_recipes/*) list every tag
     * an ore belongs to, which buries the drill recipe behind pages of tag dumps. Tag recipes
     * containing any ore are hidden so an ore's recipe view only shows meaningful categories.
     */
    @Override
    public void onRuntimeAvailable(IJeiRuntime runtime) {
        RecipeManager manager = DrillRecipePages.clientRecipes();
        if (manager == null) {
            OresAndDrillsMod.LOGGER.warn(
                    "JEI: no client recipe manager, ore tag recipes not hidden");
            return;
        }
        // JEI's tag recipe class is internal, so the tag is read through its public getTag()
        // accessor. Looking the recipes up by item focus does not find them.
        Set<TagKey<?>> oreTags = RecipeViewerOres.tags(RecipeViewerOres.blocks(manager));
        if (oreTags.isEmpty()) {
            OresAndDrillsMod.LOGGER.warn("JEI: no ore tags found, ore tag recipes not hidden");
            return;
        }

        IRecipeManager recipes = runtime.getRecipeManager();
        int hidden =
                recipes.createRecipeCategoryLookup()
                        .includeHidden()
                        .get()
                        .map(IRecipeCategory::getRecipeType)
                        .filter(type -> type.getUid().getPath().startsWith("tag_recipes/"))
                        .mapToInt(type -> hideTagRecipes(recipes, type, oreTags))
                        .sum();
        OresAndDrillsMod.LOGGER.info("Hid {} JEI tag recipes containing ores", hidden);
    }

    private static <T> int hideTagRecipes(
            IRecipeManager recipes, RecipeType<T> type, Set<TagKey<?>> oreTags) {
        List<T> hidden =
                recipes.createRecipeLookup(type)
                        .get()
                        .filter(recipe -> oreTags.contains(tagOf(recipe)))
                        .toList();
        if (!hidden.isEmpty()) recipes.hideRecipes(type, hidden);
        return hidden.size();
    }

    private static TagKey<?> tagOf(Object recipe) {
        try {
            return recipe.getClass().getMethod("getTag").invoke(recipe) instanceof TagKey<?> tag
                    ? tag
                    : null;
        } catch (ReflectiveOperationException e) {
            return null;
        }
    }

    @Override
    public void registerGuiHandlers(IGuiHandlerRegistration registration) {
        // Lets the recipe (R) and usage (U) keys work on the fluid in a drill tank, not only on
        // items.
        registration.addGuiContainerHandler(
                AbstractEnergyDrillScreen.class,
                new IGuiContainerHandler<>() {
                    @Override
                    public List<Rect2i> getGuiExtraAreas(AbstractEnergyDrillScreen screen) {
                        return screen.upgradeExclusionAreas();
                    }

                    @Override
                    public Optional<? extends IClickableIngredient<?>>
                            getClickableIngredientUnderMouse(
                                    IClickableIngredientFactory factory,
                                    AbstractEnergyDrillScreen screen,
                                    double mouseX,
                                    double mouseY) {
                        return screen.fluidUnderMouse(mouseX, mouseY)
                                .flatMap(
                                        tank ->
                                                factory.createBuilder(
                                                                NeoForgeTypes.FLUID_STACK,
                                                                tank.fluid())
                                                        .buildWithArea(
                                                                tank.x(),
                                                                tank.y(),
                                                                tank.width(),
                                                                tank.height()));
                    }
                });
    }

    // No category-wide catalysts: they would list every drill on every page. Each page carries
    // catalyst slots with only the drills able to mine it, which also drive the "Uses" (U) lookup
    // on a drill.

    private static final class Category implements IRecipeCategory<Page> {
        private final RecipeType<Page> type;
        private final Component title;
        private final IDrawable icon;
        private final boolean fullSize;

        Category(
                IGuiHelper gui,
                RecipeType<Page> type,
                Component title,
                ItemStack icon,
                boolean fullSize) {
            this.type = type;
            this.title = title;
            this.icon = gui.createDrawableItemStack(icon);
            this.fullSize = fullSize;
        }

        @Override
        public RecipeType<Page> getRecipeType() {
            return type;
        }

        @Override
        public Component getTitle() {
            return title;
        }

        @Override
        public IDrawable getIcon() {
            return icon;
        }

        @Override
        public int getWidth() {
            return fullSize ? CustomDrillJeiLayout.WIDTH : 142;
        }

        @Override
        public int getHeight() {
            return fullSize ? CustomDrillJeiLayout.HEIGHT : 127;
        }

        @Override
        @Nullable
        public ResourceLocation getRegistryName(Page page) {
            return page.id;
        }

        @Override
        public void setRecipe(IRecipeLayoutBuilder builder, Page page, IFocusGroup focuses) {
            DrillMiningRecipe recipe = page.recipe;
            var custom = page.drill;
            int dx = fullSize ? (CustomDrillJeiLayout.WIDTH - 142) / 2 : 0;
            int dy = fullSize ? (CustomDrillJeiLayout.HEIGHT - 127) / 2 : 0;
            int oreX = custom == null ? 107 + dx : custom.layout.ore().x();
            int oreY = custom == null ? 1 + dy : custom.layout.ore().y();
            int resultX = custom == null ? 107 + dx : custom.layout.result().x();
            int resultY = custom == null ? 75 + dy : custom.layout.result().y();
            var ore =
                    builder.addSlot(RecipeIngredientRole.INPUT, oreX, oreY)
                            .addItemStacks(DrillRecipePages.ores(recipe));
            var result =
                    builder.addSlot(RecipeIngredientRole.OUTPUT, resultX, resultY)
                            .addItemStack(DrillRecipePages.output(recipe));
            if (custom != null) {
                ore.setStandardSlotBackground();
                result.setStandardSlotBackground();
            }
            builder.addInvisibleIngredients(RecipeIngredientRole.OUTPUT)
                    .addItemStacks(DrillRecipePages.ores(recipe));
            recipe.fluid()
                    .ifPresent(
                            fluid -> {
                                int x = custom == null ? 1 + dx : custom.layout.fluid().x();
                                int y = custom == null ? 1 + dy : custom.layout.fluid().y();
                                int height = custom == null ? 90 : CustomDrillJeiLayout.FLUID_H;
                                var slot =
                                        builder.addSlot(RecipeIngredientRole.INPUT, x, y)
                                                .setFluidRenderer(
                                                        Math.max(1, fluid.amount()),
                                                        false,
                                                        14,
                                                        height);
                                if (fluid.hasSameNamedAlternatives()
                                        && !fluid.displayStacks().isEmpty()) {
                                    Component name =
                                            fluid.displayStacks().getFirst().getHoverName();
                                    slot.addRichTooltipCallback(
                                            (view, tooltip) ->
                                                    tooltip.add(
                                                            Component.translatable(
                                                                    "recipe.ores_and_drills.any_fluid",
                                                                    name)));
                                }
                                for (FluidStack stack : fluid.displayStacks())
                                    slot.addFluidStack(
                                            stack.getFluid(),
                                            stack.getAmount(),
                                            stack.getComponentsPatch());
                            });
            if (custom == null) {
                List<ItemStack> drills = DrillRecipePages.drills(recipe);
                for (int i = 0; i < drills.size(); i++) {
                    builder.addSlot(RecipeIngredientRole.CATALYST, 1 + dx + i * 18, 97 + dy)
                            .addItemStack(drills.get(i))
                            .setStandardSlotBackground();
                }
            } else {
                builder.addSlot(
                                RecipeIngredientRole.CATALYST,
                                custom.layout.drill().x(),
                                custom.layout.drill().y())
                        .addItemStack(CustomDrillBlocks.kit(custom.entry.id(), custom.entry.name()))
                        .setStandardSlotBackground();
                custom.costs.indexFluids(builder);
            }
        }

        @Override
        public void draw(
                Page page, IRecipeSlotsView slots, GuiGraphics gui, double mouseX, double mouseY) {
            var font = Minecraft.getInstance().font;
            DrillMiningRecipe recipe = page.recipe;
            var custom = page.drill;
            if (custom == null) {
                int dx = fullSize ? (CustomDrillJeiLayout.WIDTH - 142) / 2 : 0;
                int dy = fullSize ? (CustomDrillJeiLayout.HEIGHT - 127) / 2 : 0;
                gui.blit(DRILL_JEI, dx, dy, 0, 0, 142, 92, 256, 256);
                int frame =
                        (int)
                                ((net.minecraft.Util.getMillis() / 100L)
                                        % AbstractDrillBlockEntity.GUI_ANIMATION_FRAME_COUNT);
                gui.blit(DRILL_ICON, 45 + dx, 3 + dy, 0, frame * 66, 46, 66, 46, 330);
                gui.blit(MINING_PROGRESS, 37 + dx, 77 + dy, 0, 0, 64, 3, 64, 3);
                List<Component> lines = DrillRecipePages.infoLines(recipe);
                for (int i = 0; i < lines.size(); i++) {
                    gui.drawString(
                            font,
                            lines.get(i),
                            1 + dx,
                            DrillRecipePages.infoTop(recipe) + dy + i * 11,
                            0x404040,
                            false);
                }
                return;
            }
            var layout = custom.layout;
            if (layout.background() != null
                    && Minecraft.getInstance()
                            .getResourceManager()
                            .getResource(layout.background())
                            .isPresent()) {
                gui.blit(
                        layout.background(),
                        0,
                        0,
                        0,
                        0,
                        getWidth(),
                        getHeight(),
                        getWidth(),
                        getHeight());
            } else {
                gui.fill(0, 0, getWidth(), getHeight(), 0xFFD8D8D8);
                gui.fill(0, layout.notes().y() - 3, getWidth(), layout.notes().y() - 2, 0xFF8C8C8C);
            }
            if (recipe.fluid().isPresent()) {
                int x = layout.fluid().x(), y = layout.fluid().y();
                gui.fill(
                        x - 1,
                        y - 1,
                        x + CustomDrillJeiLayout.FLUID_W + 1,
                        y + CustomDrillJeiLayout.FLUID_H + 1,
                        0xFF747474);
                gui.fill(
                        x,
                        y,
                        x + CustomDrillJeiLayout.FLUID_W,
                        y + CustomDrillJeiLayout.FLUID_H,
                        0xFF282828);
            }
            int rgb = layout.textColor();
            int lightness =
                    ((rgb >> 16) & 255) * 299 + ((rgb >> 8) & 255) * 587 + (rgb & 255) * 114;
            int panel = lightness >= 128_000 ? 0xFF202020 : 0xFFE6E6E6;
            gui.fill(
                    layout.notes().x(),
                    layout.notes().y(),
                    layout.notes().x() + CustomDrillJeiLayout.NOTES_W,
                    layout.notes().y() + CustomDrillJeiLayout.NOTES_H,
                    panel);
            for (var label : layout.labels()) {
                gui.drawString(
                        font,
                        font.plainSubstrByWidth(label.text(), label.width()),
                        label.at().x(),
                        label.at().y(),
                        layout.textColor(),
                        false);
            }
            List<Component> summary =
                    List.of(
                            Component.literal(custom.entry.name()),
                            Component.translatableWithFallback(
                                    "recipe.ores_and_drills.custom.tier_time",
                                    "Min. tier %s | %s ticks",
                                    recipe.minimumDrillTier(),
                                    custom.entry.cycleTicks()),
                            Component.translatableWithFallback(
                                    "recipe.ores_and_drills.custom.cost",
                                    "%s FE/t | %s machine fluids",
                                    custom.entry.energyPerTick(),
                                    custom.costs.uses().size()),
                            Component.translatableWithFallback(
                                    "recipe.ores_and_drills.custom.details",
                                    "Conditions and resource details: hover here"));
            for (int i = 0; i < summary.size(); i++) {
                gui.drawString(
                        font,
                        font.plainSubstrByWidth(
                                summary.get(i).getString(), CustomDrillJeiLayout.NOTES_W),
                        layout.notes().x(),
                        layout.notes().y() + i * 10,
                        layout.textColor(),
                        false);
            }
        }

        @Override
        public void getTooltip(
                ITooltipBuilder out,
                Page page,
                IRecipeSlotsView slots,
                double mouseX,
                double mouseY) {
            if (page.drill == null || !page.drill.layout.hasNotes(mouseX, mouseY)) return;
            var custom = page.drill;
            out.add(Component.literal(custom.entry.name()));
            out.add(
                    Component.translatableWithFallback(
                            "recipe.ores_and_drills.custom.tier_tool",
                            "Required drill tier: %s | tool: %s",
                            page.recipe.minimumDrillTier(),
                            custom.entry.tool().equals(ResourceLocation.withDefaultNamespace("air"))
                                    ? Component.translatableWithFallback(
                                            "recipe.ores_and_drills.custom.any_tool", "any")
                                    : new ItemStack(BuiltInRegistries.ITEM.get(custom.entry.tool()))
                                            .getHoverName()));
            page.recipe
                    .fluid()
                    .ifPresent(
                            fluid ->
                                    out.add(
                                            Component.translatableWithFallback(
                                                    "recipe.ores_and_drills.custom.mining_fluid",
                                                    "Ore recipe fluid: %s mB per cycle",
                                                    fluid.amount())));
            for (DrillMiningCondition condition : page.recipe.conditions()) {
                out.add(
                        switch (condition) {
                            case DrillMiningCondition.Dimension d ->
                                    Component.literal("Dimension: " + d.dimension());
                            case DrillMiningCondition.Height h ->
                                    Component.literal("Ore Y: " + h.min() + " to " + h.max());
                            case DrillMiningCondition.Biome b ->
                                    Component.literal("Biome: #" + b.tag());
                            case DrillMiningCondition.Redstone r ->
                                    Component.literal("Redstone: " + (r.powered() ? "on" : "off"));
                            default -> Component.literal(condition.type().toString());
                        });
            }
            for (Component line : custom.costs.details()) out.add(line);
        }
    }
}
