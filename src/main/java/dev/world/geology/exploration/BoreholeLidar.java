package dev.world.geology.exploration;

import dev.world.geology.CaveAnalyzer;
import dev.world.geology.SurveyTarget;
import dev.world.geology.lidar.LidarCoverage;
import dev.world.geology.lidar.LidarExtraction;
import dev.world.geology.lidar.LidarMap;
import dev.world.geology.lidar.LidarMapStorage;
import dev.world.geology.lidar.LidarObject;
import dev.world.geology.lidar.LidarSample;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;

/** Narrow seismic returns. Old map samples still decode, but new scans never emit core samples. */
final class BoreholeLidar {
    static final int MAXIMUM_SAMPLES = 16_000;
    private LidarMap map = new LidarMap(MAXIMUM_SAMPLES, 64);
    private Runnable onChange = () -> {};

    LidarMap map() {
        return map;
    }

    void onChange(Runnable listener) {
        onChange = listener;
        map.onChange(listener);
    }

    void load(CompoundTag tag) {
        try {
            map = LidarMapStorage.load(tag, MAXIMUM_SAMPLES, 64);
        } catch (RuntimeException invalid) {
            map = new LidarMap(MAXIMUM_SAMPLES, 64);
        }
        map.onChange(onChange);
    }

    void start() {
        map.clear();
    }

    void layer(
            BlockPos site,
            Direction rear,
            int y,
            FocusedSeismicScan.Reading reading,
            int analyzer,
            long time) {
        BlockPos second = FocusedSeismicScan.cell(site, rear, 0, y, 1);
        float centreX = (site.getX() + second.getX() + 1) * 0.5F;
        float centreZ = (site.getZ() + second.getZ() + 1) * 0.5F;
        List<LidarSample> samples = new ArrayList<>();
        int count = reading.oreContacts().values().stream().mapToInt(Integer::intValue).sum();
        if (count > 0) {
            samples.add(
                    new LidarSample(
                            LidarSample.Kind.ANOMALY,
                            centreX,
                            y + 0.5F,
                            centreZ,
                            1.6F,
                            0.45F,
                            Math.min(1F, 0.4F + count / 16F),
                            0xD4A553,
                            0,
                            0));
        }
        for (FocusedSeismicScan.Cavity cavity : reading.cavities()) {
            var pos = cavity.pos();
            samples.add(
                    new LidarSample(
                            LidarSample.Kind.CAVE,
                            pos.getX() + 0.5F,
                            pos.getY() + 0.5F,
                            pos.getZ() + 0.5F,
                            0.28F,
                            0.25F,
                            0.75F,
                            LidarExtraction.caveColor(cavity.fill()),
                            0,
                            LidarExtraction.caveFlags(cavity.fill())));
        }
        if (!samples.isEmpty()) map.add(samples, time);
        if (Math.floorMod(y, 8) == 0) coverage(site, rear, y, analyzer, time);
    }

    void finish(
            BlockPos site,
            Direction rear,
            int bottom,
            int scanner,
            int analyzer,
            long time,
            List<PrecisionSurveyReport.Echo> bands) {
        BlockPos second = FocusedSeismicScan.cell(site, rear, 0, bottom, 1);
        float x = (site.getX() + second.getX() + 1) * 0.5F;
        float z = (site.getZ() + second.getZ() + 1) * 0.5F;
        for (var band : bands) {
            var candidates =
                    band.candidates().stream()
                            .map(
                                    a ->
                                            new SurveyTarget.Candidate(
                                                    dev.world.geology.ore.OreIdentification.Source
                                                            .ORE,
                                                    a.category() < 0
                                                            ? null
                                                            : dev.world.geology.ore.OreTraits
                                                                    .Category.values()[
                                                                    a.category()],
                                                    a.oreId(),
                                                    a.probability()))
                            .toList();
            map.putObject(
                    new LidarObject(
                            0,
                            LidarObject.Kind.TARGET,
                            x,
                            (band.top() + band.bottom() + 1) * 0.5F,
                            z,
                            4F,
                            band.top() - band.bottom() + 1F,
                            4F,
                            0F,
                            1.5F,
                            0.5F,
                            Math.min(16, 5 + band.contacts() * 0.1F),
                            0.8F,
                            SurveyTarget.Detail.OUTLINE.ordinal(),
                            scanner,
                            -1,
                            0F,
                            0,
                            0,
                            0,
                            1,
                            time,
                            candidates),
                    0L);
        }
        if (bottom < site.getY()) coverage(site, rear, bottom, analyzer, time);
    }

    private void coverage(BlockPos site, Direction rear, int bottom, int analyzer, long time) {
        BlockPos second = FocusedSeismicScan.cell(site, rear, 0, bottom, 1);
        map.addCoverage(
                new LidarCoverage(
                        (site.getX() + second.getX() + 1) * 0.5F,
                        (site.getZ() + second.getZ() + 1) * 0.5F,
                        2.83F,
                        site.getY(),
                        bottom,
                        CaveAnalyzer.installed(analyzer),
                        analyzer,
                        time));
    }
}
