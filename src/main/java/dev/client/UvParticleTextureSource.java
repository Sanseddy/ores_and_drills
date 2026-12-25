package dev.client;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import dev.OresAndDrillsMod;
import java.io.IOException;
import net.minecraft.client.renderer.texture.SpriteContents;
import net.minecraft.client.renderer.texture.atlas.SpriteSource;
import net.minecraft.client.renderer.texture.atlas.SpriteSourceType;
import net.minecraft.client.resources.metadata.animation.FrameSize;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.Resource;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceMetadata;
import org.slf4j.Logger;

/** Builds a particle sprite from visible texels of a machine atlas at resource reload. */
public record UvParticleTextureSource(
        ResourceLocation resource,
        ResourceLocation sprite,
        int atlasWidth,
        int atlasHeight,
        int x,
        int y,
        int size)
        implements SpriteSource {
    private static final Logger LOGGER = LogUtils.getLogger();
    private static final int PARTICLE_SIZE = 16;
    public static final ResourceLocation ID =
            ResourceLocation.fromNamespaceAndPath(OresAndDrillsMod.MOD_ID, "uv_particle");
    private static final MapCodec<UvParticleTextureSource> CODEC =
            RecordCodecBuilder.mapCodec(
                    instance ->
                            instance.group(
                                            ResourceLocation.CODEC
                                                    .fieldOf("resource")
                                                    .forGetter(UvParticleTextureSource::resource),
                                            ResourceLocation.CODEC
                                                    .fieldOf("sprite")
                                                    .forGetter(UvParticleTextureSource::sprite),
                                            Codec.intRange(1, 8192)
                                                    .fieldOf("atlas_width")
                                                    .forGetter(UvParticleTextureSource::atlasWidth),
                                            Codec.intRange(1, 8192)
                                                    .fieldOf("atlas_height")
                                                    .forGetter(
                                                            UvParticleTextureSource::atlasHeight),
                                            Codec.intRange(0, 8191)
                                                    .fieldOf("x")
                                                    .forGetter(UvParticleTextureSource::x),
                                            Codec.intRange(0, 8191)
                                                    .fieldOf("y")
                                                    .forGetter(UvParticleTextureSource::y),
                                            Codec.intRange(1, 8192)
                                                    .fieldOf("size")
                                                    .forGetter(UvParticleTextureSource::size))
                                    .apply(instance, UvParticleTextureSource::new));
    public static final SpriteSourceType TYPE = new SpriteSourceType(CODEC);

    @Override
    public SpriteSourceType type() {
        return TYPE;
    }

    @Override
    public void run(ResourceManager resources, Output output) {
        if (x > atlasWidth - size || y > atlasHeight - size) {
            LOGGER.warn("Invalid particle region {} from {}", sprite, resource);
            return;
        }
        resources
                .getResource(TEXTURE_ID_CONVERTER.idToFile(resource))
                .ifPresent(image -> output.add(sprite, loader -> load(image)));
    }

    private SpriteContents load(Resource resourceFile) {
        try (var stream = resourceFile.open();
                NativeImage atlas = NativeImage.read(stream)) {
            int[] columns = samples(x, size, atlasWidth, atlas.getWidth());
            int[] rows = samples(y, size, atlasHeight, atlas.getHeight());
            var image = new NativeImage(PARTICLE_SIZE, PARTICLE_SIZE, false);
            try {
                for (int row = 0; row < PARTICLE_SIZE; row++) {
                    for (int col = 0; col < PARTICLE_SIZE; col++) {
                        image.setPixelRGBA(col, row, atlas.getPixelRGBA(columns[col], rows[row]));
                    }
                }
                return new SpriteContents(
                        sprite,
                        new FrameSize(PARTICLE_SIZE, PARTICLE_SIZE),
                        image,
                        ResourceMetadata.EMPTY);
            } catch (RuntimeException failure) {
                image.close();
                throw failure;
            }
        } catch (IOException | RuntimeException failure) {
            LOGGER.warn("Could not load particle {} from {}", sprite, resource, failure);
            return null;
        }
    }

    static int[] samples(int start, int span, int nominalLength, int actualLength) {
        int[] result = new int[PARTICLE_SIZE];
        long denominator = 2L * PARTICLE_SIZE * nominalLength;
        for (int i = 0; i < PARTICLE_SIZE; i++) {
            long center = (2L * PARTICLE_SIZE * start + (2L * i + 1) * span) * actualLength;
            result[i] = (int) (center / denominator);
        }
        return result;
    }
}
