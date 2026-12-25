package dev.client.geology;

import com.mojang.blaze3d.vertex.PoseStack;
import dev.OresAndDrillsMod;
import dev.registry.ModBlocks;
import dev.world.geology.exploration.ExplorationDrillBlock;
import dev.world.geology.exploration.ExplorationDrillBlockEntity;
import dev.world.geology.exploration.PrecisionSeismicStroke;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.Sheets;
import net.minecraft.client.renderer.block.ModelBlockRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderer;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.resources.model.BakedModel;
import net.minecraft.client.resources.model.BlockModelRotation;
import net.minecraft.client.resources.model.ModelResourceLocation;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.neoforged.neoforge.client.model.data.ModelData;
import org.joml.Quaternionf;
import org.joml.Vector3f;

/** Adds only the moving emitter to the precision station; the rest is chunk-baked. */
public final class PrecisionSeismicEmitterRenderer
        implements BlockEntityRenderer<ExplorationDrillBlockEntity> {
    public static final ModelResourceLocation EMITTER_MODEL =
            ModelResourceLocation.standalone(
                    ResourceLocation.fromNamespaceAndPath(
                            OresAndDrillsMod.MOD_ID, "block/precision_seismic_emitter"));

    public static final ModelResourceLocation PISTON_MODEL =
            ModelResourceLocation.standalone(
                    ResourceLocation.fromNamespaceAndPath(
                            OresAndDrillsMod.MOD_ID, "block/precision_seismic_piston_extension"));

    // Match JSON blockstate rotations using Minecraft's own negative-Y implementation.
    private static final Quaternionf NORTH = rotation(BlockModelRotation.X0_Y180);
    private static final Quaternionf EAST = rotation(BlockModelRotation.X0_Y270);
    private static final Quaternionf WEST = rotation(BlockModelRotation.X0_Y90);

    private static final double PISTON_MOUNT = 9.0D / 16.0D;
    private static final float EXTENSION_MODEL_HEIGHT = 3.0F / 16.0F;
    private static final float[] SUPPORT_PROBES = {0.72F, 1.28F};
    private static final double RETURN_TICKS = 6.0;

    private final ModelBlockRenderer models;
    // Entries exist only while striking or settling. Unloaded controllers are weak keys.
    // NeoForge can call shouldRenderOffScreen from chunk compilation; only render accesses this
    // map.
    private final Map<ExplorationDrillBlockEntity, Motion> moving = new WeakHashMap<>();

    public PrecisionSeismicEmitterRenderer(BlockEntityRendererProvider.Context context) {
        this.models = context.getBlockRenderDispatcher().getModelRenderer();
    }

    private static Quaternionf rotation(BlockModelRotation rotation) {
        return rotation.getRotation().getLeftRotation();
    }

    private static boolean isPrecisionStation(BlockState state) {
        return state.getBlock() instanceof ExplorationDrillBlock
                && state.getValue(ExplorationDrillBlock.BODY);
    }

    @Override
    public void render(
            ExplorationDrillBlockEntity controller,
            float partialTick,
            PoseStack pose,
            MultiBufferSource buffers,
            int packedLight,
            int packedOverlay) {
        BlockState state = controller.getBlockState();
        var level = controller.getLevel();
        if (level == null || !isPrecisionStation(state)) {
            moving.remove(controller);
            return;
        }

        // Resolve through the active model registry so resource reloads never keep stale sprites.
        var modelManager = Minecraft.getInstance().getModelManager();
        BakedModel model = modelManager.getModel(EMITTER_MODEL);
        if (model == modelManager.getMissingModel()) {
            return;
        }

        double ticks = level.getGameTime() + (double) partialTick;
        Direction facing = state.getValue(ExplorationDrillBlock.FACING);
        Quaternionf rotation = facingRotation(facing);
        double drop =
                depth(
                        controller,
                        state.getValue(ExplorationDrillBlock.ACTIVE),
                        ticks,
                        level,
                        rotation);
        pose.pushPose();
        try {
            // The authored model shares the 2x2 body's local origin, not its centroid.
            pose.translate(0.5, 0, 0.5);
            if (rotation != null) {
                pose.mulPose(rotation);
            }
            pose.translate(-0.5, 0, -0.5);
            var vertices = buffers.getBuffer(Sheets.cutoutBlockSheet());
            BakedModel piston = modelManager.getModel(PISTON_MODEL);
            if (drop > 1.0E-4D && piston != modelManager.getMissingModel()) {
                pose.pushPose();
                try {
                    // Its upper end stays in the casing as the contact shoe moves down.
                    pose.translate(0, PISTON_MOUNT - drop, 0);
                    pose.scale(1.0F, (float) drop / EXTENSION_MODEL_HEIGHT, 1.0F);
                    models.renderModel(
                            pose.last(),
                            vertices,
                            null,
                            piston,
                            1,
                            1,
                            1,
                            packedLight,
                            packedOverlay,
                            ModelData.EMPTY,
                            null);
                } finally {
                    pose.popPose();
                }
            }
            pose.translate(0, -drop, 0);
            models.renderModel(
                    pose.last(),
                    vertices,
                    null,
                    model,
                    1,
                    1,
                    1,
                    packedLight,
                    packedOverlay,
                    ModelData.EMPTY,
                    null);
        } finally {
            pose.popPose();
        }
    }

    @Override
    public boolean shouldRenderOffScreen(ExplorationDrillBlockEntity controller) {
        // A visible neighboring section can contain part of the 2x2 body when the
        // origin section is occluded. The finite AABB below still handles frustum culling.
        return isPrecisionStation(controller.getBlockState());
    }

    @Override
    public AABB getRenderBoundingBox(ExplorationDrillBlockEntity controller) {
        BlockState state = controller.getBlockState();
        if (!isPrecisionStation(state)) {
            return new AABB(controller.getBlockPos());
        }
        return ModBlocks.EXPLORATION_STRUCTURE
                .bounds(controller.getBlockPos(), state.getValue(ExplorationDrillBlock.FACING))
                .expandTowards(0, -0.5D, 0)
                .inflate(0.125);
    }

    private static Quaternionf facingRotation(Direction facing) {
        return switch (facing) {
            case NORTH -> NORTH;
            case EAST -> EAST;
            case WEST -> WEST;
            default -> null;
        };
    }

    private record Ground(double y, BlockState state) {}

    private static Ground findGround(Level level, BlockPos origin, Quaternionf rotation) {
        Ground support = null;
        var probe = new Vector3f();
        for (float x : SUPPORT_PROBES) {
            for (float z : SUPPORT_PROBES) {
                probe.set(x - 0.5F, 0, z - 0.5F);
                if (rotation != null) probe.rotate(rotation);
                double wx = origin.getX() + 0.5D + probe.x;
                double wz = origin.getZ() + 0.5D + probe.z;
                BlockPos floor = BlockPos.containing(wx, origin.getY() - 0.1D, wz);
                if (!level.hasChunkAt(floor)) continue;
                BlockState state = level.getBlockState(floor);
                var shape = state.getCollisionShape(level, floor);
                double top = shape.max(Direction.Axis.Y, wx - floor.getX(), wz - floor.getZ());
                if (Double.isFinite(top)
                        && top >= 0.5D
                        && (support == null || top - 1.0D > support.y())) {
                    support = new Ground(top - 1.0D, state);
                }
            }
        }
        return support;
    }

    private static void impactDust(
            Level level, BlockPos origin, Quaternionf rotation, Ground ground) {
        var client = Minecraft.getInstance();
        var center = new Vector3f(0.5F, 0, 0.5F);
        if (rotation != null) center.rotate(rotation);
        double x = origin.getX() + 0.5D + center.x;
        double y = origin.getY() + ground.y() + 0.04D;
        double z = origin.getZ() + 0.5D + center.z;
        if (client.gameRenderer.getMainCamera().getPosition().distanceToSqr(x, y, z) > 1024.0D) {
            return;
        }
        int count =
                switch (client.options.particles().get()) {
                    case ALL -> 18;
                    case DECREASED -> 10;
                    case MINIMAL -> 4;
                };
        var particle = new BlockParticleOption(ParticleTypes.BLOCK, ground.state());
        var random = level.random;
        for (int i = 0; i < count; i++) {
            double angle = (i + random.nextDouble() * 0.8D) * (2.0D * Math.PI / count);
            double dx = Math.cos(angle), dz = Math.sin(angle);
            double ring = 0.45D + random.nextDouble() * 0.20D;
            var debris =
                    client.particleEngine.createParticle(
                            particle, x + dx * ring, y, z + dz * ring, 0, 0, 0);
            if (debris != null) {
                double speed = 0.06D + random.nextDouble() * 0.11D;
                debris.setParticleSpeed(
                        dx * speed, 0.10D + random.nextDouble() * 0.08D, dz * speed);
                debris.setLifetime(8 + random.nextInt(8));
                debris.scale(0.82F);
            }
        }
    }

    private double depth(
            ExplorationDrillBlockEntity controller,
            boolean active,
            double ticks,
            Level level,
            Quaternionf rotation) {
        Motion motion = moving.get(controller);
        if (motion != null && ticks < motion.sampled) {
            moving.remove(controller);
            motion = null;
        }
        if (motion == null) {
            if (!active) {
                return 0.0;
            }
            motion = new Motion(ticks);
            moving.put(controller, motion);
        }
        if (motion.active != active) {
            motion.origin = motion.depth;
            motion.since = ticks;
            motion.active = active;
        }
        motion.sampled = ticks;
        double elapsed = ticks - motion.since;
        if (active) {
            long start = controller.visualStroke();
            double phase = start == Long.MIN_VALUE ? Double.POSITIVE_INFINITY : ticks - start;
            if (motion.stroke != start) {
                motion.stroke = start;
                motion.ground = findGround(level, controller.getBlockPos(), rotation);
                motion.travel =
                        PrecisionSeismicStroke.travelTo(
                                motion.ground == null ? 0.0D : motion.ground.y());
                motion.dustEmitted = false;
            }
            double blend = PrecisionSeismicStroke.ease(elapsed / 2.0);
            motion.depth =
                    motion.origin * (1.0 - blend)
                            + motion.travel * PrecisionSeismicStroke.fraction(phase) * blend;
            if (motion.ground != null) {
                if (!motion.dustEmitted
                        && phase >= PrecisionSeismicStroke.CONTACT
                        && phase < PrecisionSeismicStroke.CONTACT + 1.0D) {
                    impactDust(level, controller.getBlockPos(), rotation, motion.ground);
                    motion.dustEmitted = true;
                }
                motion.depth = Math.max(0.0D, motion.depth - PrecisionSeismicStroke.recoil(phase));
            }
        } else {
            double t = elapsed / RETURN_TICKS;
            if (t >= 1.0 || motion.origin <= 0.0) {
                moving.remove(controller);
                return 0.0;
            }
            // Smooth, monotonic damped return; the emitter never overshoots above rest.
            double remaining = 1.0 - PrecisionSeismicStroke.ease(t);
            motion.depth = motion.origin * remaining * remaining;
        }
        return motion.depth;
    }

    private static final class Motion {
        private boolean active = true;
        private double since;
        private double sampled;
        private double depth;
        private double origin;
        private long stroke = Long.MIN_VALUE;
        private Ground ground;
        private boolean dustEmitted;
        private double travel = PrecisionSeismicStroke.REST_SOLE;

        private Motion(double ticks) {
            since = sampled = ticks;
        }
    }
}
