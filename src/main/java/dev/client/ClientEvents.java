package dev.client;

import com.mojang.blaze3d.platform.InputConstants;
import dev.OresAndDrillsMod;
import dev.client.geology.PrecisionSeismicEmitterRenderer;
import dev.client.geology.lidar.LidarClientCache;
import dev.client.geology.lidar.LidarShaders;
import dev.client.map.OreMapIntegrations;
import dev.client.map.OreMapMarkers;
import dev.client.ore.OreDepositBakedModel;
import dev.client.ore.OreSpeckTextureSource;
import dev.drill.AdvancedMiningDrill;
import dev.drill.BurnerMiningDrill;
import dev.drill.ElectricMiningDrill;
import dev.drill.UltimateMiningDrill;
import dev.registry.ModBlockEntities;
import dev.registry.ModBlocks;
import dev.registry.ModMenuTypes;
import dev.world.level.levelgen.OreDepositOrePalette;
import java.io.IOException;
import java.util.Map;
import net.minecraft.client.KeyMapping;
import net.minecraft.client.renderer.ItemBlockRenderTypes;
import net.minecraft.client.renderer.RenderType;
import net.neoforged.api.distmarker.Dist;
import net.neoforged.bus.api.SubscribeEvent;
import net.neoforged.fml.common.EventBusSubscriber;
import net.neoforged.fml.event.lifecycle.FMLClientSetupEvent;
import net.neoforged.neoforge.client.event.ClientPlayerNetworkEvent;
import net.neoforged.neoforge.client.event.ClientTickEvent;
import net.neoforged.neoforge.client.event.EntityRenderersEvent;
import net.neoforged.neoforge.client.event.ModelEvent;
import net.neoforged.neoforge.client.event.RegisterKeyMappingsEvent;
import net.neoforged.neoforge.client.event.RegisterMenuScreensEvent;
import net.neoforged.neoforge.client.event.RegisterShadersEvent;
import net.neoforged.neoforge.client.event.RegisterSpriteSourceTypesEvent;
import net.neoforged.neoforge.client.event.ScreenEvent;
import org.lwjgl.glfw.GLFW;

@EventBusSubscriber(modid = OresAndDrillsMod.MOD_ID, value = Dist.CLIENT)
public final class ClientEvents {
    private static volatile int appliedOrePaletteRevision;
    private static final KeyMapping TOGGLE_ORE_MAP =
            new KeyMapping(
                    "key.ores_and_drills.toggle_ore_map",
                    InputConstants.Type.KEYSYM,
                    GLFW.GLFW_KEY_O,
                    "key.categories.ores_and_drills");

    private ClientEvents() {}

    @SubscribeEvent
    public static void registerRenderers(EntityRenderersEvent.RegisterRenderers event) {
        event.registerBlockEntityRenderer(
                ModBlockEntities.CUSTOM_DRILL.get(),
                context -> new dev.client.drill.CustomDrillGeoRenderer());
        if (dev.drill.custom.CustomDrillKinetics.available()) {
            dev.compat.create.CreateKineticClientCompat.registerRenderer(event);
        }
        event.registerBlockEntityRenderer(
                dev.registry.ModAssembly.BLOCK_ENTITY.get(),
                dev.client.assembly.AssemblyRenderer::new);
        event.registerBlockEntityRenderer(
                ModBlockEntities.BURNER_MINING_DRILL.get(),
                context -> new BurnerMiningDrill.Renderer());
        event.registerBlockEntityRenderer(
                ModBlockEntities.ELECTRIC_MINING_DRILL.get(),
                context -> new ElectricMiningDrill.Renderer());
        event.registerBlockEntityRenderer(
                ModBlockEntities.ADVANCED_MINING_DRILL.get(),
                context -> new AdvancedMiningDrill.Renderer());
        event.registerBlockEntityRenderer(
                ModBlockEntities.ULTIMATE_MINING_DRILL.get(),
                context -> new UltimateMiningDrill.Renderer());
        event.registerBlockEntityRenderer(
                ModBlockEntities.SEISMIC_STATION.get(),
                context -> new dev.client.geology.SeismicStationRenderer());
        event.registerBlockEntityRenderer(
                ModBlockEntities.EXPLORATION_DRILL.get(), PrecisionSeismicEmitterRenderer::new);
    }

    @SubscribeEvent
    public static void registerAdditionalModels(ModelEvent.RegisterAdditional event) {
        event.register(PrecisionSeismicEmitterRenderer.EMITTER_MODEL);
        event.register(PrecisionSeismicEmitterRenderer.PISTON_MODEL);
    }

    @SubscribeEvent
    public static void registerScreens(RegisterMenuScreensEvent event) {
        event.register(
                dev.registry.ModAssembly.MENU.get(), dev.client.assembly.AssemblyScreen::new);
        event.register(ModMenuTypes.BURNER_MINING_DRILL.get(), BurnerMiningDrill.Screen::new);
        event.<dev.world.inventory.AbstractEnergyDrillMenu, AbstractEnergyDrillScreen>register(
                ModMenuTypes.CUSTOM_DRILL_DEBUG.get(),
                (menu, inventory, title) ->
                        ((dev.drill.custom.CustomDrillDebugMenu) menu).hasTankLayout()
                                ? new AdvancedMiningDrill.Screen(menu, inventory, title)
                                : new ElectricMiningDrill.Screen(menu, inventory, title));
        event.register(
                ModMenuTypes.CUSTOM_DRILL_LAYOUT.get(),
                dev.client.drill.CustomDrillLayoutScreen::new);
        event.register(ModMenuTypes.ELECTRIC_MINING_DRILL.get(), ElectricMiningDrill.Screen::new);
        event.register(ModMenuTypes.ADVANCED_MINING_DRILL.get(), AdvancedMiningDrill.Screen::new);
        event.register(ModMenuTypes.ULTIMATE_MINING_DRILL.get(), UltimateMiningDrill.Screen::new);
        event.register(
                ModMenuTypes.SEISMIC_STATION.get(), dev.client.geology.SeismicStationScreen::new);
        event.register(
                ModMenuTypes.EXPLORATION_DRILL.get(),
                dev.client.geology.ExplorationDrillScreen::new);
    }

    @SubscribeEvent
    public static void registerKeyMappings(RegisterKeyMappingsEvent event) {
        event.register(TOGGLE_ORE_MAP);
    }

    @SubscribeEvent
    public static void registerSpriteSourceTypes(RegisterSpriteSourceTypesEvent event) {
        event.register(OreSpeckTextureSource.ID, OreSpeckTextureSource.TYPE);
        event.register(UvPaddedTextureSource.ID, UvPaddedTextureSource.TYPE);
        event.register(UvParticleTextureSource.ID, UvParticleTextureSource.TYPE);
        OresAndDrillsMod.LOGGER.debug(
                "Ore deposit: registered sprite source type {}", OreSpeckTextureSource.ID);
    }

    @SubscribeEvent
    public static void clientSetup(FMLClientSetupEvent event) {
        event.enqueueWork(
                () -> {
                    // Fallback for renderers that consult the legacy block-layer table. The baked
                    // model also supplies a translucent composite pass, while this opaque pass
                    // keeps depth/selection sane.
                    ItemBlockRenderTypes.setRenderLayer(
                            ModBlocks.ORE_DEPOSIT.get(), RenderType.solid());
                    ItemBlockRenderTypes.setRenderLayer(
                            ModBlocks.EXHAUSTED_ORE_DEPOSIT.get(), RenderType.solid());
                    OreMapIntegrations.init();
                });
    }

    @SubscribeEvent
    public static void registerShaders(RegisterShadersEvent event) throws IOException {
        LidarShaders.register(event);
    }

    @SubscribeEvent
    public static void onLoggingOut(ClientPlayerNetworkEvent.LoggingOut event) {
        OreMapMarkers.flush();
        LidarClientCache.clear();
        dev.drill.custom.CustomDrillViewerCatalog.clear();
        OreDepositOrePalette.applyClientSourceHosts(Map.of());
    }

    @SubscribeEvent
    public static void modifyBakedModels(ModelEvent.ModifyBakingResult event) {
        OreDepositBakedModel.replaceModels(event);
    }

    @SubscribeEvent
    public static void onModelsBaked(ModelEvent.BakingCompleted event) {
        // The next client tick can read the newly baked source models.
        appliedOrePaletteRevision = 0;
    }

    /**
     * Regenerates pre-stitched ore speck sprites once the server supplies the world's ore palette.
     */
    @SubscribeEvent
    public static void onClientTick(ClientTickEvent.Post event) {
        LidarClientCache.tick();
        OreMapIntegrations.tick();
        while (TOGGLE_ORE_MAP.consumeClick()) {
            OreMapMarkers.toggle();
        }

        int revision = OreDepositOrePalette.clientRevision();
        if (revision <= 0 || revision == appliedOrePaletteRevision) {
            return;
        }

        if (OreSpeckTextureSource.applySyncedPalette()) {
            appliedOrePaletteRevision = revision;
            OresAndDrillsMod.LOGGER.debug(
                    "Ore deposit: applied synchronized ore palette revision {} without a"
                            + " resource reload",
                    revision);
        }
    }

    @SubscribeEvent
    public static void renderOreMap(ScreenEvent.Render.Post event) {
        OreMapIntegrations.renderScreen(
                event.getScreen(), event.getGuiGraphics(), event.getMouseX(), event.getMouseY());
    }

    @SubscribeEvent
    public static void clickOreMapButton(ScreenEvent.MouseButtonPressed.Pre event) {
        if (OreMapIntegrations.click(
                event.getScreen(), event.getMouseX(), event.getMouseY(), event.getButton())) {
            event.setCanceled(true);
        }
    }
}
