package dev.network;

import dev.config.OreGenerationMode;
import dev.world.level.levelgen.OreDepositOrePalette;
import dev.world.level.levelgen.OreDepositPaletteData;
import dev.world.level.levelgen.OreDepositStonePalette;
import dev.world.level.levelgen.OreGenerationSummary;
import dev.world.level.levelgen.OreTags;
import dev.world.level.levelgen.ReplaceOreFeaturesBiomeModifier;
import dev.world.level.storage.OreMapWorldId;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.neoforged.neoforge.event.OnDatapackSyncEvent;
import net.neoforged.neoforge.network.PacketDistributor;
import net.neoforged.neoforge.network.registration.NetworkRegistry;

public final class OreDepositPaletteSync {
    private OreDepositPaletteSync() {}

    public static void onDatapackSync(OnDatapackSyncEvent event) {
        OreTags.clearCache();
        OreDepositStonePalette.clearAvailableCache();
        OreDepositOrePalette.clearAvailableCache();
        ServerLevel level = event.getPlayerList().getServer().overworld();
        OreDepositPaletteData data = OreDepositPaletteData.get(level);
        data.refreshFromRegistries();
        List<ResourceLocation> ores = data.ores();
        OreDepositPalettePayload payload =
                new OreDepositPalettePayload(
                        data.bases(),
                        ores,
                        dropIds(level, ores),
                        OreGenerationMode.vanillaLikeGeneration());
        OreMapWorldIdPayload worldId = new OreMapWorldIdPayload(OreMapWorldId.get(level).id());
        OreGenerationSummaryPayload summary =
                new OreGenerationSummaryPayload(
                        OreGenerationSummary.entries(),
                        OreGenerationSummary.replacedFeatures(level.registryAccess()));
        OreDepositSourceHostsPayload sourceHosts =
                new OreDepositSourceHostsPayload(
                        ReplaceOreFeaturesBiomeModifier.sourceHosts(level.registryAccess(), ores));
        CustomDrillViewerPayload drillViewer = CustomDrillViewerPayload.fromProfiles(
                dev.drill.custom.CustomDrillProfiles.all());
        event.getRelevantPlayers()
                .forEach(
                        player -> {
                            if (NetworkRegistry.hasChannel(player.connection,
                                    CustomDrillViewerPayload.TYPE.id())) {
                                PacketDistributor.sendToPlayer(player, drillViewer);
                            }
                            PacketDistributor.sendToPlayer(player, worldId);
                            if (NetworkRegistry.hasChannel(
                                    player.connection, OreDepositSourceHostsPayload.TYPE.id())) {
                                PacketDistributor.sendToPlayer(player, sourceHosts);
                            }
                            PacketDistributor.sendToPlayer(player, payload);
                            PacketDistributor.sendToPlayer(player, summary);
                        });
    }

    private static List<ResourceLocation> dropIds(
            ServerLevel level, List<ResourceLocation> oreIds) {
        List<ResourceLocation> drops = new ArrayList<>(oreIds.size());
        for (ResourceLocation oreId : oreIds) {
            drops.add(dropId(level, oreId));
        }
        return List.copyOf(drops);
    }

    private static ResourceLocation dropId(ServerLevel level, ResourceLocation oreId) {
        Block block = BuiltInRegistries.BLOCK.get(oreId);
        if (block == null) {
            return BuiltInRegistries.ITEM.getKey(Items.AIR);
        }

        for (ItemStack stack :
                Block.getDrops(block.defaultBlockState(), level, BlockPos.ZERO, null)) {
            if (!stack.isEmpty()) {
                ResourceLocation itemId = BuiltInRegistries.ITEM.getKey(stack.getItem());
                if (itemId != null) {
                    return itemId;
                }
            }
        }

        ResourceLocation fallback = BuiltInRegistries.ITEM.getKey(block.asItem());
        return fallback != null ? fallback : BuiltInRegistries.ITEM.getKey(Items.AIR);
    }
}
