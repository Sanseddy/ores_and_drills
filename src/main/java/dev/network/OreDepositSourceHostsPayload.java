package dev.network;

import dev.OresAndDrillsMod;
import dev.world.level.levelgen.OreDepositOrePalette;
import dev.world.level.levelgen.OreDepositStonePalette;
import io.netty.buffer.ByteBuf;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;

public record OreDepositSourceHostsPayload(Map<ResourceLocation, List<ResourceLocation>> hosts)
        implements CustomPacketPayload {
    public static final Type<OreDepositSourceHostsPayload> TYPE =
            new Type<>(
                    ResourceLocation.fromNamespaceAndPath(
                            OresAndDrillsMod.MOD_ID, "ore_deposit_source_hosts"));
    private static final StreamCodec<ByteBuf, Map<ResourceLocation, List<ResourceLocation>>>
            HOSTS_CODEC =
                    ByteBufCodecs.map(
                            HashMap<ResourceLocation, List<ResourceLocation>>::new,
                            ResourceLocation.STREAM_CODEC,
                            ResourceLocation.STREAM_CODEC.apply(
                                    ByteBufCodecs.list(OreDepositStonePalette.MAX_BASES)),
                            OreDepositOrePalette.MAX_ORES);
    public static final StreamCodec<ByteBuf, OreDepositSourceHostsPayload> STREAM_CODEC =
            HOSTS_CODEC.map(OreDepositSourceHostsPayload::new, OreDepositSourceHostsPayload::hosts);

    public OreDepositSourceHostsPayload {
        hosts =
                hosts.entrySet().stream()
                        .collect(
                                Collectors.toUnmodifiableMap(
                                        Map.Entry::getKey, entry -> List.copyOf(entry.getValue())));
    }

    @Override
    public Type<? extends CustomPacketPayload> type() {
        return TYPE;
    }
}
