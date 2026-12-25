package dev.network;

import dev.OresAndDrillsMod;
import dev.world.geology.exploration.PrecisionSurveyReport;
import net.minecraft.core.BlockPos;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** The latest completed survey of the drill in the player's currently open menu. */
public record ExplorationReportPayload(
        int containerId, BlockPos owner, PrecisionSurveyReport report)
        implements CustomPacketPayload {
    public static final Type<ExplorationReportPayload> TYPE =
            new Type<>(
                    ResourceLocation.fromNamespaceAndPath(
                            OresAndDrillsMod.MOD_ID, "precision_seismic_report"));
    public static final StreamCodec<RegistryFriendlyByteBuf, ExplorationReportPayload>
            STREAM_CODEC =
                    StreamCodec.of(
                            (buf, value) -> {
                                buf.writeVarInt(value.containerId());
                                buf.writeBlockPos(value.owner());
                                PrecisionSurveyReport.STREAM_CODEC.encode(buf, value.report());
                            },
                            buf ->
                                    new ExplorationReportPayload(
                                            buf.readVarInt(),
                                            buf.readBlockPos(),
                                            PrecisionSurveyReport.STREAM_CODEC.decode(buf)));

    @Override
    public Type<ExplorationReportPayload> type() {
        return TYPE;
    }
}
