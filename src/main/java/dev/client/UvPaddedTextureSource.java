package dev.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.OresAndDrillsMod;
import java.io.IOException;
import java.util.Arrays;
import java.util.List;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.atlas.SpriteSource;
import net.minecraft.client.renderer.texture.atlas.SpriteSourceType;
import net.minecraft.client.resources.metadata.animation.FrameSize;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceMetadata;
import org.slf4j.Logger;

/** Extrudes UV islands at resource load, leaving the editable PNG clear outside its UVs. */
public record UvPaddedTextureSource(
        ResourceLocation resource, int width, int height, int tileSize, List<List<Integer>> used)
        implements SpriteSource {
    private static final Logger LOGGER = LogUtils.getLogger();
    public static final ResourceLocation ID =
            ResourceLocation.fromNamespaceAndPath(OresAndDrillsMod.MOD_ID, "uv_padded");
    private static final MapCodec<UvPaddedTextureSource> CODEC =
            RecordCodecBuilder.mapCodec(
                    instance ->
                            instance.group(
                                            ResourceLocation.CODEC
                                                    .fieldOf("resource")
                                                    .forGetter(UvPaddedTextureSource::resource),
                                            Codec.intRange(1, 1024)
                                                    .fieldOf("width")
                                                    .forGetter(UvPaddedTextureSource::width),
                                            Codec.intRange(1, 1024)
                                                    .fieldOf("height")
                                                    .forGetter(UvPaddedTextureSource::height),
                                            Codec.intRange(1, 64)
                                                    .fieldOf("tile_size")
                                                    .forGetter(UvPaddedTextureSource::tileSize),
                                            Codec.INT
                                                    .listOf()
                                                    .listOf()
                                                    .fieldOf("used")
                                                    .forGetter(UvPaddedTextureSource::used))
                                    .apply(instance, UvPaddedTextureSource::new));
    public static final SpriteSourceType TYPE = new SpriteSourceType(CODEC);

    @Override
    public SpriteSourceType type() {
        return TYPE;
    }

    @Override
    public void run(ResourceManager resources, Output output) {
        resources
                .getResource(TEXTURE_ID_CONVERTER.idToFile(resource))
                .ifPresent(image -> output.add(resource, loader -> load(image)));
    }

    private SpriteContents load(Resource source) {
        try (var stream = source.open()) {
            NativeImage image = NativeImage.read(stream);
            try {
                pad(image);
                return new SpriteContents(
                        resource,
                        new FrameSize(image.getWidth(), image.getHeight()),
                        image,
                        ResourceMetadata.EMPTY);
            } catch (RuntimeException failure) {
                image.close();
                throw failure;
            }
        } catch (IOException | RuntimeException failure) {
            LOGGER.warn("Could not load UV atlas {}", resource, failure);
            return null;
        }
    }

    private void pad(NativeImage image) {
        int w = image.getWidth();
        int h = image.getHeight();
        int scale = w / width;
        if (scale < 1
                || scale > 4
                || w != scale * width
                || h != scale * height
                || w > 1024
                || h > 1024
                || used.size() > 4096) {
            return; // A resource pack can supply a pre-padded atlas of its own.
        }
        boolean[] mask = new boolean[w * h];
        for (List<Integer> rect : used) {
            if (rect.size() != 4) return;
            int x = rect.get(0), y = rect.get(1), rw = rect.get(2), rh = rect.get(3);
            if (x < 0 || y < 0 || rw < 1 || rh < 1 || x > width - rw || y > height - rh) return;
            for (int v = y * scale; v < (y + rh) * scale; v++) {
                Arrays.fill(mask, v * w + x * scale, v * w + (x + rw) * scale, true);
            }
        }
        int[] nearest = nearestSamples(mask, w, h, tileSize * scale);
        for (int i = 0; i < nearest.length; i++) {
            int source = nearest[i];
            if (source >= 0 && source != i) {
                image.setPixelRGBA(i % w, i / w, image.getPixelRGBA(source % w, source / w));
            }
        }
    }

    /** All declared texels, including intentionally transparent ones, remain untouched. */
    static int[] nearestSamples(boolean[] mask, int width, int height, int tileSize) {
        int[] nearest = new int[mask.length];
        int[] queue = new int[mask.length];
        Arrays.fill(nearest, -1);
        int tail = 0;
        for (int i = 0; i < nearest.length; i++) {
            if (mask[i]) {
                nearest[i] = i;
                queue[tail++] = i;
            }
        }
        for (int head = 0; head < tail; head++) {
            int i = queue[head];
            int x = i % width, y = i / width;
            if (x > 0 && x % tileSize != 0) tail = visit(nearest, queue, tail, i, i - 1);
            if (x + 1 < width && (x + 1) % tileSize != 0)
                tail = visit(nearest, queue, tail, i, i + 1);
            if (y > 0 && y % tileSize != 0) tail = visit(nearest, queue, tail, i, i - width);
            if (y + 1 < height && (y + 1) % tileSize != 0)
                tail = visit(nearest, queue, tail, i, i + width);
        }
        return nearest;
    }

    private static int visit(int[] nearest, int[] queue, int tail, int current, int next) {
        if (nearest[next] != -1) return tail;
        nearest[next] = nearest[current];
        queue[tail] = next;
        return tail + 1;
    }
}
