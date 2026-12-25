package dev.client.ore;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import com.mojang.blaze3d.platform.NativeImage;
import dev.OresAndDrillsMod;
import dev.client.ore.speck.ArgbImage;
import dev.client.ore.speck.OreSpeckAnalysis;
import dev.client.ore.speck.OreSpeckLayout;
import dev.registry.ModBlockTags;
import dev.world.level.levelgen.OreDepositOrePalette;
import dev.world.level.levelgen.OreDepositStonePalette;
import dev.world.level.levelgen.OreVisualStages;
import java.io.IOException;
import java.io.InputStream;
import java.io.Reader;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.world.level.block.Block;
import org.jetbrains.annotations.Nullable;

/**
 * Turns an ore block into its speck layout: reads the ore's own block texture, identifies the host
 * rock it was painted on, removes its palette and plans every fill state from the remaining specks.
 * Layouts are cached by ore and resolution and cleared on resource reload.
 */
final class OreSpeckLibrary {
    private static final ResourceLocation STONE_TEXTURE =
            ResourceLocation.withDefaultNamespace("block/stone");

    /** Common hosts, available even before the world's block tags arrive. */
    private static final List<ResourceLocation> HOST_TEXTURES =
            List.of(
                    STONE_TEXTURE,
                    ResourceLocation.withDefaultNamespace("block/deepslate"),
                    ResourceLocation.withDefaultNamespace("block/netherrack"),
                    ResourceLocation.withDefaultNamespace("block/end_stone"),
                    ResourceLocation.withDefaultNamespace("block/tuff"),
                    ResourceLocation.withDefaultNamespace("block/granite"),
                    ResourceLocation.withDefaultNamespace("block/diorite"),
                    ResourceLocation.withDefaultNamespace("block/andesite"),
                    ResourceLocation.withDefaultNamespace("block/calcite"),
                    ResourceLocation.withDefaultNamespace("block/blackstone"),
                    ResourceLocation.withDefaultNamespace("block/basalt_side"),
                    ResourceLocation.withDefaultNamespace("block/smooth_basalt"),
                    ResourceLocation.withDefaultNamespace("block/sandstone"),
                    ResourceLocation.withDefaultNamespace("block/gravel"));

    private static final List<String> BLOCK_TEXTURE_KEYS =
            List.of("all", "side", "particle", "texture", "north", "end", "top");

    /**
     * Highest generated sprite resolution. Every pre-stitched slot has this size, so the atlas
     * grows with its square: 32 already takes four times the memory of 16.
     */
    static final int MAXIMUM_RESOLUTION = 32;

    private static final Map<Key, List<OreSpeckLayout>> CACHE = new ConcurrentHashMap<>();
    private static volatile Map<ResourceLocation, ArgbImage> hostImages;

    private OreSpeckLibrary() {}

    static void clearCache() {
        CACHE.clear();
        hostImages = null;
    }

    /**
     * The resolution of the active resource packs, read from their stone texture: 16 for
     * vanilla-sized packs, 32 for 32x packs, capped at {@link #MAXIMUM_RESOLUTION}. Specks are
     * generated on this grid so they line up with the pixels of the rock they are drawn on.
     */
    static int resolutionFor(ResourceManager resourceManager) {
        ArgbImage stone = readImage(resourceManager, STONE_TEXTURE);
        int frame = stone == null ? OreSpeckAnalysis.GRID : Math.min(stone.width(), stone.height());
        int resolution = OreSpeckAnalysis.GRID;
        while (resolution * 2 <= Math.min(frame, MAXIMUM_RESOLUTION)) {
            resolution *= 2;
        }
        return resolution;
    }

    /**
     * {@code variants} different arrangements of the same detected specks; the ore is analyzed only
     * once.
     */
    static List<OreSpeckLayout> layoutsFor(
            ResourceManager resourceManager,
            @Nullable ResourceLocation oreId,
            int variants,
            int resolution) {
        if (oreId == null) {
            return Collections.nCopies(
                    variants, OreSpeckLayout.plan(OreSpeckAnalysis.empty(resolution), 0L, 1.0D));
        }
        return CACHE.computeIfAbsent(
                new Key(oreId, variants, resolution), key -> buildLayouts(resourceManager, key));
    }

    static FaceLayouts bakedLayoutsFor(
            ResourceManager resources,
            @Nullable Block ore,
            int resolution,
            OreBakedFaces models,
            int spillStart,
            int spillAvailable) {
        ResourceLocation oreId = ore == null ? null : BuiltInRegistries.BLOCK.getKey(ore);
        int variants = OreFaceSlots.variantCount(resolution);
        Map<Direction, List<OreBakedFaces.Layer>> oreFaces =
                ore == null ? Map.of() : models.layers(ore);
        if (oreFaces.isEmpty()) {
            List<OreSpeckLayout> layouts = layoutsFor(resources, oreId, variants, resolution);
            OreFaceSlots slots =
                    OreFaceSlots.uniform(layouts.getFirst().hasProceduralOpening())
                            .withSpill(variants, spillStart, spillAvailable);
            int count = slots.layoutCount(variants);
            return new FaceLayouts(
                    count == variants ? layouts : layoutsFor(resources, oreId, count, resolution),
                    slots);
        }

        List<ResourceLocation> hostIds = OreDepositOrePalette.sourceHostIds(oreId);
        List<Map<Direction, List<OreBakedFaces.Layer>>> hostFaces =
                hostIds.stream()
                        .filter(BuiltInRegistries.BLOCK::containsKey)
                        .map(BuiltInRegistries.BLOCK::get)
                        .map(models::layers)
                        .filter(faces -> !faces.isEmpty())
                        .toList();
        Map<ResourceLocation, ArgbImage> legacyHosts =
                hostFaces.isEmpty()
                        ? (hostIds.isEmpty()
                                ? hostImages(resources)
                                : hostImages(resources, hostIds, hostImages(resources)))
                        : Map.of();

        Map<FaceTextures, Integer> groups = new LinkedHashMap<>();
        List<OreSpeckAnalysis> analyses = new ArrayList<>();
        List<Integer> faceGroups = new ArrayList<>();
        boolean forcedSolid = ore != null && ore.defaultBlockState().is(ModBlockTags.SOLID_ORES);
        for (Direction face : Direction.values()) {
            FaceTextures textures =
                    new FaceTextures(
                            oreFaces.getOrDefault(face, List.of()),
                            hostFaces.stream()
                                    .map(host -> host.getOrDefault(face, List.of()))
                                    .filter(layers -> !layers.isEmpty())
                                    .distinct()
                                    .toList());
            Integer group = groups.get(textures);
            if (group == null) {
                group = analyses.size();
                groups.put(textures, group);
                analyses.add(analyzeFace(textures, legacyHosts, models, resolution, forcedSolid));
            }
            faceGroups.add(group);
        }

        OreFaceSlots.FaceAnalyses selected = OreFaceSlots.resolve(faceGroups, analyses);
        List<OreSpeckAnalysis> selectedGroups = selected.groups();
        OreFaceSlots slots = selected.slots().withSpill(variants, spillStart, spillAvailable);
        int count = slots.layoutCount(variants);
        List<List<OreSpeckLayout>> connected = new ArrayList<>(selectedGroups.size());
        int connectedMask = 0;
        for (int group = 0; group < selectedGroups.size(); group++) {
            // A partial bank must not wrap into an incompatible tile at an atlas limit.
            int available = 1 + (count - 1 - group) / selectedGroups.size();
            List<OreSpeckLayout> tiles =
                    available == OreFaceSlots.SOLID_VARIANTS
                            ? OreSpeckLayout.connectedVariants(
                                    selectedGroups.get(group), seedFor(oreId, group))
                            : List.of();
            if (!tiles.isEmpty()) connectedMask |= 1 << group;
            connected.add(tiles);
        }
        slots = slots.withConnectedGroups(connectedMask);
        List<OreSpeckLayout> layouts = new ArrayList<>(count);
        for (int variant = 0; variant < count; variant++) {
            int group = variant % selectedGroups.size();
            int pattern = variant / selectedGroups.size();
            List<OreSpeckLayout> tiles = connected.get(group);
            layouts.add(
                    tiles.isEmpty()
                            ? OreSpeckLayout.planVariant(
                                    selectedGroups.get(group),
                                    seedFor(oreId, variant),
                                    OreVisualStages.maximumFillFactor(),
                                    pattern)
                            : tiles.get(pattern));
        }
        OresAndDrillsMod.LOGGER.debug(
                "Ore deposit: {} uses {} model face groups ({} procedural)",
                oreId,
                selectedGroups.size(),
                slots.proceduralGroups().stream().filter(Boolean::booleanValue).count());
        return new FaceLayouts(List.copyOf(layouts), slots);
    }

    private static OreSpeckAnalysis analyzeFace(
            FaceTextures textures,
            Map<ResourceLocation, ArgbImage> legacyHosts,
            OreBakedFaces models,
            int resolution,
            boolean forcedSolid) {
        List<OreBakedFaces.Layer> oreLayers =
                forcedSolid
                        ? textures.ore()
                        : textures.ore().stream()
                                .filter(
                                        layer ->
                                                !legacyHosts.containsKey(layer.texture())
                                                        && textures.host().stream()
                                                                .noneMatch(
                                                                        host ->
                                                                                host.contains(
                                                                                        layer)))
                                .toList();
        if (oreLayers.isEmpty()) {
            return OreSpeckAnalysis.empty(resolution);
        }

        OreFaceProjection.Surface ore = models.projectedSurface(oreLayers);
        if (forcedSolid) return OreSpeckAnalysis.solidSurface(ore.image(), resolution);
        List<ArgbImage> hosts = textures.host().stream().map(models::surface).toList();
        if (hosts.isEmpty()) {
            hosts = List.copyOf(legacyHosts.values());
        }
        ArgbImage host = OreSpeckAnalysis.pickHost(ore.image(), hosts, resolution);
        if (host == null && hosts.size() == 1) host = hosts.getFirst();
        return OreSpeckAnalysis.analyze(ore.image(), host, resolution, ore.opaqueOnGeometry());
    }

    record FaceLayouts(List<OreSpeckLayout> layouts, OreFaceSlots slots) {}

    private record FaceTextures(
            List<OreBakedFaces.Layer> ore, List<List<OreBakedFaces.Layer>> host) {}

    private static List<OreSpeckLayout> buildLayouts(ResourceManager resourceManager, Key key) {
        ResourceLocation oreId = key.oreId();
        Map<ResourceLocation, ArgbImage> hosts = hostImages(resourceManager);
        List<ResourceLocation> spawnBlocks = OreDepositOrePalette.sourceHostIds(oreId);
        Map<ResourceLocation, ArgbImage> spawnHosts =
                hostImages(resourceManager, spawnBlocks, hosts);
        Iterable<ArgbImage> candidatesForHost =
                spawnHosts.isEmpty() ? hosts.values() : spawnHosts.values();
        ArgbImage preferredHost =
                spawnBlocks.size() == 1 && !spawnHosts.isEmpty()
                        ? spawnHosts.values().iterator().next()
                        : null;

        // A model can reference several textures: a resource pack may draw the ore as a stone layer
        // plus a transparent overlay, or give the ore different faces. Prefer the overlay, then
        // the texture with the most detected ore pixels, then the first solid ore surface.
        // Tinted layers are read in the color the game draws them with, and stacked ore layers (a
        // pattern plus a secondary layer, as material-based mods draw ores) are also tried
        // together, as they appear in the world.
        Block textureOre =
                BuiltInRegistries.BLOCK.containsKey(oreId)
                        ? BuiltInRegistries.BLOCK.get(oreId)
                        : null;
        List<OreModelLayers.Layer> modelLayers = new ArrayList<>();
        for (ResourceLocation modelId : blockStateModels(resourceManager, oreId)) {
            modelLayers.addAll(OreModelLayers.layers(resourceManager, modelId));
        }
        Map<ResourceLocation, Integer> tintIndices = OreModelLayers.tintIndices(modelLayers);
        List<ResourceLocation> layerTextures = OreModelLayers.textures(modelLayers);
        Set<ResourceLocation> candidates =
                new LinkedHashSet<>(blockTextures(resourceManager, oreId));
        candidates.addAll(layerTextures);

        OreSpeckAnalysis analysis = OreSpeckAnalysis.empty(key.resolution());
        String oreTexture = null;
        Map<ResourceLocation, ArgbImage> oreLayers = new LinkedHashMap<>();
        for (ResourceLocation candidate : candidates) {
            if (hosts.containsKey(candidate) || spawnHosts.containsKey(candidate)) {
                continue;
            }
            ArgbImage image = readImage(resourceManager, candidate);
            if (image == null) {
                continue;
            }
            Integer tintIndex = tintIndices.get(candidate);
            if (tintIndex != null && textureOre != null) {
                image = image.tinted(OreModelLayers.blockTint(textureOre, tintIndex));
            }
            if (layerTextures.contains(candidate)) {
                oreLayers.put(candidate, image);
            }
            OreSpeckAnalysis candidateAnalysis =
                    analyze(image, preferredHost, candidatesForHost, key.resolution());
            if (isBetter(candidateAnalysis, analysis)) {
                analysis = candidateAnalysis;
                oreTexture = candidate.toString();
            }
        }
        if (oreLayers.size() > 1) {
            ArgbImage stacked = null;
            for (ArgbImage layer : oreLayers.values()) {
                stacked = stacked == null ? layer : stacked.over(layer);
            }
            OreSpeckAnalysis stackedAnalysis =
                    analyze(stacked, preferredHost, candidatesForHost, key.resolution());
            if (isBetter(stackedAnalysis, analysis)) {
                analysis = stackedAnalysis;
                oreTexture = "stacked " + oreLayers.keySet();
            }
        }
        OresAndDrillsMod.LOGGER.debug(
                "Ore deposit: {} (texture {}) -> {}", oreId, oreTexture, analysis.summary());
        List<OreSpeckLayout> layouts = new ArrayList<>(key.variants());
        for (int variant = 0; variant < key.variants(); variant++) {
            layouts.add(
                    OreSpeckLayout.planVariant(
                            analysis,
                            seedFor(key.oreId(), variant),
                            OreVisualStages.maximumFillFactor(),
                            variant));
        }
        return List.copyOf(layouts);
    }

    private static OreSpeckAnalysis analyze(
            ArgbImage image,
            @Nullable ArgbImage preferredHost,
            Iterable<ArgbImage> hosts,
            int resolution) {
        ArgbImage host = OreSpeckAnalysis.pickHost(image, hosts, resolution);
        return OreSpeckAnalysis.analyze(image, host == null ? preferredHost : host, resolution);
    }

    private static boolean isBetter(OreSpeckAnalysis candidate, OreSpeckAnalysis current) {
        if (current.source() == OreSpeckAnalysis.Source.NONE) {
            return candidate.source() != OreSpeckAnalysis.Source.NONE;
        }
        if (candidate.total() == 0) {
            return false;
        }
        if (current.total() == 0) {
            return true;
        }
        boolean candidateOverlay = candidate.source() == OreSpeckAnalysis.Source.OVERLAY;
        boolean currentOverlay = current.source() == OreSpeckAnalysis.Source.OVERLAY;
        if (candidateOverlay != currentOverlay) {
            return candidateOverlay;
        }
        return candidate.totalPixels() > current.totalPixels();
    }

    /**
     * Stable across sessions and worlds, so a given variant of an ore always gets the same
     * arrangement, while the variants of one ore differ from each other.
     */
    private static long seedFor(ResourceLocation oreId, int variant) {
        long hash = oreId.toString().hashCode() * 31L + variant;
        hash = (hash ^ (hash >>> 33)) * 0xFF51AFD7ED558CCDL;
        hash = (hash ^ (hash >>> 33)) * 0xC4CEB9FE1A85EC53L;
        return hash ^ (hash >>> 33);
    }

    private static Map<ResourceLocation, ArgbImage> hostImages(ResourceManager resourceManager) {
        Map<ResourceLocation, ArgbImage> images = hostImages;
        if (images == null) {
            Set<ResourceLocation> textures = new LinkedHashSet<>(HOST_TEXTURES);
            for (var holder :
                    BuiltInRegistries.BLOCK.getTagOrEmpty(OreDepositStonePalette.STONES)) {
                ResourceLocation blockId = BuiltInRegistries.BLOCK.getKey(holder.value());
                textures.addAll(blockTextures(resourceManager, blockId));
            }

            Map<ResourceLocation, ArgbImage> loaded = new LinkedHashMap<>();
            for (ResourceLocation texture : textures) {
                ArgbImage image = readImage(resourceManager, texture);
                if (image != null) {
                    loaded.put(texture, image);
                }
            }
            images = Collections.unmodifiableMap(loaded);
            hostImages = images;
        }
        return images;
    }

    private static Map<ResourceLocation, ArgbImage> hostImages(
            ResourceManager resourceManager,
            List<ResourceLocation> blocks,
            Map<ResourceLocation, ArgbImage> knownImages) {
        Map<ResourceLocation, ArgbImage> images = new LinkedHashMap<>();
        for (ResourceLocation block : blocks) {
            for (ResourceLocation texture : blockTextures(resourceManager, block)) {
                if (images.containsKey(texture)) {
                    continue;
                }
                ArgbImage image = knownImages.get(texture);
                if (image == null) {
                    image = readImage(resourceManager, texture);
                }
                if (image != null) {
                    images.put(texture, image);
                }
            }
        }
        return images;
    }

    /**
     * Textures of the ore block's own model (via its blockstate), then the conventional texture
     * path.
     */
    private static List<ResourceLocation> blockTextures(
            ResourceManager resourceManager, ResourceLocation blockId) {
        Set<ResourceLocation> textures = new LinkedHashSet<>();
        for (ResourceLocation modelId : blockStateModels(resourceManager, blockId)) {
            textures.addAll(
                    OreDepositOreColors.texturesFromModel(
                            resourceManager, modelId, BLOCK_TEXTURE_KEYS));
        }
        textures.add(
                ResourceLocation.fromNamespaceAndPath(
                        blockId.getNamespace(), "block/" + blockId.getPath()));
        return new ArrayList<>(textures);
    }

    private static List<ResourceLocation> blockStateModels(
            ResourceManager resourceManager, ResourceLocation blockId) {
        ResourceLocation path =
                ResourceLocation.fromNamespaceAndPath(
                        blockId.getNamespace(), "blockstates/" + blockId.getPath() + ".json");
        Optional<Resource> resource = resourceManager.getResource(path);
        if (resource.isEmpty()) {
            return List.of();
        }

        List<ResourceLocation> models = new ArrayList<>();
        try (Reader reader = resource.get().openAsReader()) {
            JsonObject root = JsonParser.parseReader(reader).getAsJsonObject();
            if (root.has("variants") && root.get("variants").isJsonObject()) {
                for (Map.Entry<String, JsonElement> variant :
                        root.getAsJsonObject("variants").entrySet()) {
                    addModel(variant.getValue(), blockId.getNamespace(), models);
                }
            }
            if (root.has("multipart") && root.get("multipart").isJsonArray()) {
                for (JsonElement part : root.getAsJsonArray("multipart")) {
                    if (part.isJsonObject() && part.getAsJsonObject().has("apply")) {
                        addModel(
                                part.getAsJsonObject().get("apply"),
                                blockId.getNamespace(),
                                models);
                    }
                }
            }
        } catch (IOException | RuntimeException exception) {
            OresAndDrillsMod.LOGGER.debug(
                    "Ore deposit: failed to read blockstate {}", path, exception);
        }
        return models;
    }

    private static void addModel(
            JsonElement element, String defaultNamespace, List<ResourceLocation> models) {
        JsonElement first =
                element.isJsonArray() && !element.getAsJsonArray().isEmpty()
                        ? element.getAsJsonArray().get(0)
                        : element;
        if (!first.isJsonObject() || !first.getAsJsonObject().has("model")) {
            return;
        }
        String model = first.getAsJsonObject().get("model").getAsString();
        ResourceLocation modelId =
                model.indexOf(':') >= 0
                        ? ResourceLocation.tryParse(model)
                        : ResourceLocation.fromNamespaceAndPath(defaultNamespace, model);
        if (modelId != null && !models.contains(modelId)) {
            models.add(modelId);
        }
    }

    @Nullable
    static ArgbImage readImage(ResourceManager resourceManager, ResourceLocation textureId) {
        ResourceLocation path =
                ResourceLocation.fromNamespaceAndPath(
                        textureId.getNamespace(), "textures/" + textureId.getPath() + ".png");
        Optional<Resource> resource = resourceManager.getResource(path);
        if (resource.isEmpty()) {
            return null;
        }

        try (InputStream stream = resource.get().open();
                NativeImage image = NativeImage.read(stream)) {
            int width = image.getWidth();
            int height = image.getHeight();
            int[] pixels = new int[width * height];
            for (int y = 0; y < height; y++) {
                for (int x = 0; x < width; x++) {
                    pixels[y * width + x] = abgrToArgb(image.getPixelRGBA(x, y));
                }
            }
            return new ArgbImage(width, height, pixels);
        } catch (IOException | RuntimeException exception) {
            OresAndDrillsMod.LOGGER.debug(
                    "Ore deposit: failed to read texture {}", path, exception);
            return null;
        }
    }

    static NativeImage toNativeImage(ArgbImage image) {
        NativeImage result = new NativeImage(image.width(), image.height(), false);
        for (int y = 0; y < image.height(); y++) {
            for (int x = 0; x < image.width(); x++) {
                result.setPixelRGBA(x, y, abgrToArgb(image.get(x, y)));
            }
        }
        return result;
    }

    /** Swapping red and blue is its own inverse, so this converts in both directions. */
    static int abgrToArgb(int color) {
        return (color & 0xFF00FF00) | ((color & 0xFF) << 16) | ((color >> 16) & 0xFF);
    }

    private record Key(ResourceLocation oreId, int variants, int resolution) {
        Key {
            Objects.requireNonNull(oreId);
        }
    }
}
