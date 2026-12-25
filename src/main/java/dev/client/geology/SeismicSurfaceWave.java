package dev.client.geology;

import dev.world.geology.station.SeismicStationBlockEntity;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.TerrainParticle;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

/** One expanding ring per station impact; vanilla interpolates its moving debris between frames. */
final class SeismicSurfaceWave {
    static final int DURATION = 10;
    private static final double MAX_DISTANCE_SQUARED = 48.0D * 48.0D;
    private final Map<SeismicStationBlockEntity, Long> consumed = new WeakHashMap<>();

    void render(SeismicStationBlockEntity station) {
        long impact = station.surfaceWaveAt();
        if (impact == Long.MIN_VALUE
                || !(station.getLevel() instanceof ClientLevel level)
                || consumed.getOrDefault(station, Long.MIN_VALUE) == impact) {
            return;
        }
        long elapsed = level.getGameTime() - impact;
        if (elapsed < 0 || elapsed >= DURATION) {
            return;
        }
        Minecraft client = Minecraft.getInstance();
        BlockPos center = station.getBlockPos();
        if (client.gameRenderer.getMainCamera().getPosition().distanceToSqr(center.getCenter())
                > MAX_DISTANCE_SQUARED) {
            return;
        }
        consumed.put(station, impact);
        BlockPos surface = center.below();
        BlockState ground = level.getBlockState(surface);
        if (ground.isAir()) {
            return;
        }
        int count =
                switch (client.options.particles().get()) {
                    case ALL -> 48;
                    case DECREASED -> 30;
                    case MINIMAL -> 16;
                };
        for (int i = 0; i < count; i++) {
            double angle = (i + 0.18D * (i % 3)) * (2.0D * Math.PI / count);
            client.particleEngine.add(
                    new Debris(level, center, surface, ground, angle, (int) elapsed));
        }
    }

    static double radius(double age) {
        double t = Math.clamp(age / DURATION, 0.0D, 1.0D);
        return 2.0D + 8.1D * (1.0D - (1.0D - t) * (1.0D - 0.25D * t));
    }

    private static final class Debris extends TerrainParticle {
        private final double centerX;
        private final double centerZ;
        private final double groundY;
        private final double dx;
        private final double dz;

        Debris(
                ClientLevel level,
                BlockPos center,
                BlockPos surface,
                BlockState ground,
                double angle,
                int elapsed) {
            super(
                    level,
                    center.getX() + 0.5D,
                    center.getY() + 0.08D,
                    center.getZ() + 0.5D,
                    0.0D,
                    0.0D,
                    0.0D,
                    ground,
                    surface);
            centerX = center.getX() + 0.5D;
            centerZ = center.getZ() + 0.5D;
            groundY = center.getY() + 0.08D;
            dx = Math.cos(angle);
            dz = Math.sin(angle);
            age = elapsed;
            lifetime = DURATION;
            hasPhysics = false;
            place(age);
            xo = x;
            yo = y;
            zo = z;
        }

        private void place(int tick) {
            double distance = radius(tick);
            double lift = 0.19D * Math.sin(Math.PI * tick / DURATION);
            setPos(centerX + dx * distance, groundY + lift, centerZ + dz * distance);
        }

        @Override
        public void tick() {
            xo = x;
            yo = y;
            zo = z;
            if (++age > lifetime) {
                remove();
            } else {
                place(age);
            }
        }

        @Override
        public float getQuadSize(float partialTick) {
            float t = Math.clamp((age - 1 + partialTick) / lifetime, 0.0F, 1.0F);
            return super.getQuadSize(partialTick) * Math.clamp((1.0F - t) * 2.5F, 0.0F, 1.0F);
        }
    }
}
