package dev.compat.create;

import com.mojang.blaze3d.vertex.PoseStack;
import com.simibubi.create.content.kinetics.base.KineticBlockEntityRenderer;
import dev.drill.custom.CustomDrillBlocks;
import dev.drill.custom.CustomDrillEntity;
import net.createmod.catnip.render.SuperByteBuffer;
import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;

/** Renders the real network-driven shaft with a configurable visual length clip. */
public final class CustomDrillKineticPortRenderer
        extends KineticBlockEntityRenderer<CustomDrillKineticPortEntity> {
    public CustomDrillKineticPortRenderer(BlockEntityRendererProvider.Context context) {
        super(context);
    }

    @Override
    protected BlockState getRenderedBlockState(CustomDrillKineticPortEntity be) {
        return KineticBlockEntityRenderer.shaft(
                be.getBlockState().getValue(CustomDrillKineticPortBlock.OUTWARD).getAxis());
    }

    @Override
    protected void renderSafe(
            CustomDrillKineticPortEntity be,
            float partialTick,
            PoseStack poseStack,
            MultiBufferSource bufferSource,
            int light,
            int overlay) {
        CustomDrillEntity core =
                CustomDrillBlocks.getEntity(be.getLevel(), be.getBlockPos(), be.getBlockState());
        if (core == null) return;
        double lengthPx = core.kineticShaftLengthPx();
        if (lengthPx <= 0.01D) return;
        Direction outward = be.getBlockState().getValue(CustomDrillKineticPortBlock.OUTWARD);
        float factor = (float) (lengthPx / 16.0D);
        poseStack.pushPose();
        try {
            switch (outward) {
                case UP -> {
                    poseStack.translate(0.0F, 1.0F, 0.0F);
                    poseStack.scale(1.0F, factor, 1.0F);
                }
                case DOWN -> {
                    poseStack.scale(1.0F, factor, 1.0F);
                    poseStack.translate(0.0F, -1.0F, 0.0F);
                }
                case EAST -> {
                    poseStack.translate(1.0F, 0.0F, 0.0F);
                    poseStack.scale(factor, 1.0F, 1.0F);
                }
                case WEST -> {
                    poseStack.scale(factor, 1.0F, 1.0F);
                    poseStack.translate(-1.0F, 0.0F, 0.0F);
                }
                case SOUTH -> {
                    poseStack.translate(0.0F, 0.0F, 1.0F);
                    poseStack.scale(1.0F, 1.0F, factor);
                }
                case NORTH -> {
                    poseStack.scale(1.0F, 1.0F, factor);
                    poseStack.translate(0.0F, 0.0F, -1.0F);
                }
            }
            BlockState rendered = getRenderedBlockState(be);
            SuperByteBuffer buffer = getRotatedModel(be, rendered);
            renderRotatingBuffer(
                    be,
                    buffer,
                    poseStack,
                    bufferSource.getBuffer(getRenderType(be, rendered)),
                    light);
        } finally {
            poseStack.popPose();
        }
    }

    @Override
    public AABB getRenderBoundingBox(CustomDrillKineticPortEntity be) {
        double length = 0.0D;
        CustomDrillEntity core =
                CustomDrillBlocks.getEntity(be.getLevel(), be.getBlockPos(), be.getBlockState());
        if (core != null) length = core.kineticShaftLengthPx() / 16.0D;
        Direction outward = be.getBlockState().getValue(CustomDrillKineticPortBlock.OUTWARD);
        return new AABB(be.getBlockPos())
                .expandTowards(
                        outward.getStepX() * length,
                        outward.getStepY() * length,
                        outward.getStepZ() * length)
                .inflate(0.05D);
    }
}
