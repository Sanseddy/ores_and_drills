package dev.world.geology.exploration;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import io.netty.buffer.ByteBuf;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;

/**
 * A finished focused seismic scan. Counts of contacts are observations, never reserve estimates.
 */
public record PrecisionSurveyReport(
        BlockPos site,
        int bottom,
        int layers,
        int scanner,
        int analyzer,
        int cavities,
        boolean truncated,
        boolean legacy,
        List<Echo> echoes) {
    public static final int MAX_ECHOES = 48;
    public static final int MAX_CANDIDATES = 3;

    public record Echo(int top, int bottom, int contacts, List<BoreholeLog.Analysis> candidates) {
        static final Codec<Echo> CODEC =
                RecordCodecBuilder.create(
                        instance ->
                                instance.group(
                                                Codec.INT.fieldOf("top").forGetter(Echo::top),
                                                Codec.INT.fieldOf("bottom").forGetter(Echo::bottom),
                                                Codec.intRange(0, 8192)
                                                        .fieldOf("contacts")
                                                        .forGetter(Echo::contacts),
                                                BoreholeLog.Analysis.CODEC
                                                        .sizeLimitedListOf(MAX_CANDIDATES)
                                                        .fieldOf("candidates")
                                                        .forGetter(Echo::candidates))
                                        .apply(instance, Echo::new));

        public Echo {
            candidates = List.copyOf(candidates);
        }
    }

    public static final Codec<PrecisionSurveyReport> CODEC =
            RecordCodecBuilder.create(
                    instance ->
                            instance.group(
                                            BlockPos.CODEC
                                                    .fieldOf("site")
                                                    .forGetter(PrecisionSurveyReport::site),
                                            Codec.INT
                                                    .fieldOf("bottom")
                                                    .forGetter(PrecisionSurveyReport::bottom),
                                            Codec.intRange(0, 512)
                                                    .fieldOf("layers")
                                                    .forGetter(PrecisionSurveyReport::layers),
                                            Codec.intRange(0, 4)
                                                    .fieldOf("scanner")
                                                    .forGetter(PrecisionSurveyReport::scanner),
                                            Codec.intRange(0, 3)
                                                    .fieldOf("analyzer")
                                                    .forGetter(PrecisionSurveyReport::analyzer),
                                            Codec.intRange(0, 8192)
                                                    .fieldOf("cavities")
                                                    .forGetter(PrecisionSurveyReport::cavities),
                                            Codec.BOOL
                                                    .fieldOf("truncated")
                                                    .forGetter(PrecisionSurveyReport::truncated),
                                            Codec.BOOL
                                                    .optionalFieldOf("legacy", false)
                                                    .forGetter(PrecisionSurveyReport::legacy),
                                            Echo.CODEC
                                                    .sizeLimitedListOf(MAX_ECHOES)
                                                    .fieldOf("echoes")
                                                    .forGetter(PrecisionSurveyReport::echoes))
                                    .apply(instance, PrecisionSurveyReport::new));

    public static final StreamCodec<ByteBuf, PrecisionSurveyReport> STREAM_CODEC =
            ByteBufCodecs.fromCodec(CODEC);

    public PrecisionSurveyReport {
        site = site.immutable();
        echoes = List.copyOf(echoes);
    }

    /** Old records keep their findings but do not claim focused-scanner coverage or counts. */
    static PrecisionSurveyReport fromLegacy(BoreholeLog log) {
        var echoes =
                log.ore().isEmpty()
                        ? List.<Echo>of()
                        : List.of(
                                new Echo(
                                        log.oreTopY(),
                                        log.oreBottomY(),
                                        0,
                                        log.analysis().stream().limit(MAX_CANDIDATES).toList()));
        return new PrecisionSurveyReport(
                log.top(),
                log.bottomY(),
                Math.clamp(log.top().getY() - log.bottomY(), 0, 512),
                Math.clamp(log.level(), 0, 4),
                0,
                0,
                false,
                true,
                echoes);
    }
}
