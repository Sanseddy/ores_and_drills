package dev.client.ore;

import com.mojang.blaze3d.platform.NativeImage;
import dev.OresAndDrillsMod;
import dev.client.ore.speck.ArgbImage;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.block.model.BakedQuad;
import net.minecraft.client.renderer.texture.MissingTextureAtlasSprite;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.core.Direction;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.jetbrains.annotations.Nullable;

/** Reads the actual blockstate model, including rotated blockstates and composite layers. */
final class OreBakedFaces {
    private final Map<Block, Map<Direction, List<Layer>>> blocks = new HashMap<>();
    private final Map<TextureAtlasSprite, ArgbImage> textures = new HashMap<>();
    private final Map<List<Layer>, ArgbImage> surfaces = new HashMap<>();

    record Layer(TextureAtlasSprite sprite, int tint, OreFaceOrientation orientation) {
        ResourceLocation texture() {
            return sprite.contents().name();
        }
    }

    Map<Direction, List<Layer>> layers(Block block) {
        return blocks.computeIfAbsent(block, OreBakedFaces::readModel);
    }

    ArgbImage surface(List<Layer> layers) {
        return surfaces.computeIfAbsent(layers, this::compose);
    }

    private ArgbImage compose(List<Layer> layers) {
        Layer first = layers.getFirst();
        ArgbImage surface = image(first);
        for (int index = 1; index < layers.size(); index++) {
            surface = surface.over(image(layers.get(index)));
        }
        return surface;
    }

    private ArgbImage image(Layer layer) {
        ArgbImage sprite = textures.computeIfAbsent(layer.sprite(), OreBakedFaces::readSprite);
        return layer.orientation().apply(sprite).tinted(layer.tint());
    }

    private static Map<Direction, List<Layer>> readModel(Block block) {
        Minecraft minecraft = Minecraft.getInstance();
        BlockState state = block.defaultBlockState();
        BakedModel model = minecraft.getBlockRenderer().getBlockModel(state);
        if (model == minecraft.getModelManager().getMissingModel()) {
            return Map.of();
        }

        Map<Direction, Set<Layer>> faces = new EnumMap<>(Direction.class);
        Map<Integer, Integer> tints = new HashMap<>();
        try {
            for (Direction side : Direction.values()) {
                collect(model, block, state, side, faces, tints);
            }
            // Some models emit visible sides through the unculled quad list.
            collect(model, block, state, null, faces, tints);
        } catch (RuntimeException exception) {
            OresAndDrillsMod.LOGGER.debug(
                    "Ore deposit: could not read model faces for {}", block, exception);
            return Map.of();
        }

        Map<Direction, List<Layer>> result = new EnumMap<>(Direction.class);
        faces.forEach((face, layers) -> result.put(face, List.copyOf(layers)));
        return result;
    }

    private static void collect(
            BakedModel model,
            Block block,
            BlockState state,
            @Nullable Direction side,
            Map<Direction, Set<Layer>> faces,
            Map<Integer, Integer> tints) {
        for (BakedQuad quad :
                model.getQuads(state, side, RandomSource.create(42L), ModelData.EMPTY, null)) {
            TextureAtlasSprite sprite = quad.getSprite();
            if (sprite.contents().name().equals(MissingTextureAtlasSprite.getLocation())) {
                continue;
            }
            int tint =
                    tints.computeIfAbsent(
                            quad.getTintIndex(), index -> OreModelLayers.blockTint(block, index));
            faces.computeIfAbsent(quad.getDirection(), ignored -> new LinkedHashSet<>())
                    .add(new Layer(sprite, tint, OreQuadUv.orientation(quad)));
        }
    }

    private static ArgbImage readSprite(TextureAtlasSprite sprite) {
        var contents = sprite.contents();
        NativeImage image = contents.getOriginalImage();
        int width = contents.width();
        int height = contents.height();
        int[] pixels = new int[width * height];
        for (int y = 0; y < height; y++) {
            for (int x = 0; x < width; x++) {
                int abgr = image.getPixelRGBA(x, y);
                pixels[y * width + x] = OreSpeckLibrary.abgrToArgb(abgr);
            }
        }
        return new ArgbImage(width, height, pixels);
    }
}
