package dev.network;

import dev.OresAndDrillsMod;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

/** Starts a focused survey through the player's current station menu. */
public record SeismicFocusPayload(int containerId, int preset, String ore)
        implements CustomPacketPayload {
    public static final Type<SeismicFocusPayload> TYPE =
            new Type<>(
                    ResourceLocation.fromNamespaceAndPath(
                            OresAndDrillsMod.MOD_ID, "seismic_focus"));

    public static final StreamCodec<RegistryFriendlyByteBuf, SeismicFocusPayload> STREAM_CODEC =
            StreamCodec.of(
                    (buffer, payload) -> {
                        buffer.writeVarInt(payload.containerId());
                        buffer.writeVarInt(payload.preset());
                        buffer.writeUtf(payload.ore());
                    },
                    buffer ->
                            new SeismicFocusPayload(
                                    buffer.readVarInt(), buffer.readVarInt(), buffer.readUtf()));

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
