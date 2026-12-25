package dev.network;

import com.google.gson.JsonArray;
import com.google.gson.JsonObject;
import dev.OresAndDrillsMod;
import dev.drill.custom.CustomDrillProfiles.Profile;
import dev.drill.custom.CustomDrillRuntime.PortType;
import dev.drill.custom.CustomDrillViewerCatalog.Entry;
import io.netty.handler.codec.DecoderException;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.world.item.Items;

/** Profile names, eligibility, and layout instructions only; never executable client code. */
public record CustomDrillViewerPayload(List<Entry> entries) implements CustomPacketPayload {
    private static final int LIMIT = 256;
    private static final int PRESENTATION_LIMIT = 1024;
    private static final int COST_LIMIT = 2048;
    public static final Type<CustomDrillViewerPayload> TYPE =
            new Type<>(
                    ResourceLocation.fromNamespaceAndPath(
                            OresAndDrillsMod.MOD_ID, "custom_drill_viewer"));
    public static final StreamCodec<RegistryFriendlyByteBuf, CustomDrillViewerPayload>
            STREAM_CODEC =
                    StreamCodec.of(CustomDrillViewerPayload::write, CustomDrillViewerPayload::read);

    public CustomDrillViewerPayload {
        entries = List.copyOf(entries);
        if (entries.size() > LIMIT)
            throw new IllegalArgumentException("Too many drill viewer profiles");
    }

    private static void write(RegistryFriendlyByteBuf out, CustomDrillViewerPayload packet) {
        out.writeVarInt(packet.entries.size());
        for (Entry entry : packet.entries) {
            out.writeResourceLocation(entry.id());
            out.writeUtf(entry.name(), 80);
            out.writeVarInt(entry.level());
            out.writeResourceLocation(entry.tool());
            out.writeVarInt(entry.fluidCapacity());
            out.writeVarInt(entry.energyPerTick());
            out.writeVarInt(entry.cycleTicks());
            out.writeUtf(entry.presentation(), PRESENTATION_LIMIT);
            out.writeUtf(entry.costs(), COST_LIMIT);
        }
    }

    private static CustomDrillViewerPayload read(RegistryFriendlyByteBuf in) {
        int count = in.readVarInt();
        if (count < 0 || count > LIMIT)
            throw new DecoderException("Invalid drill viewer profile count");
        List<Entry> entries = new ArrayList<>(count);
        for (int i = 0; i < count; i++) {
            entries.add(
                    new Entry(
                            in.readResourceLocation(),
                            in.readUtf(80),
                            in.readVarInt(),
                            in.readResourceLocation(),
                            in.readVarInt(),
                            in.readVarInt(),
                            in.readVarInt(),
                            in.readUtf(PRESENTATION_LIMIT),
                            in.readUtf(COST_LIMIT)));
        }
        return new CustomDrillViewerPayload(entries);
    }

    public static CustomDrillViewerPayload fromProfiles(Map<ResourceLocation, Profile> profiles) {
        List<Entry> entries =
                profiles.values().stream()
                        .sorted(Comparator.comparing(profile -> profile.id().toString()))
                        .limit(LIMIT)
                        .map(
                                profile -> {
                                    var tool = profile.tier().representativeTool();
                                    String presentation = profile.extension("jei").toString();
                                    if (presentation.getBytes(StandardCharsets.UTF_8).length
                                            > PRESENTATION_LIMIT) {
                                        OresAndDrillsMod.LOGGER.warn(
                                                "Custom drill {} ignores an oversized JEI declaration",
                                                profile.id());
                                        presentation = "";
                                    }
                                    return new Entry(
                                            profile.id(),
                                            profile.name(),
                                            profile.tier().recipeLevel(),
                                            BuiltInRegistries.ITEM.getKey(
                                                    tool.isEmpty() ? Items.AIR : tool.getItem()),
                                            profile.layout().fluidCapacity(),
                                            profile.energyPerTick(),
                                            profile.cycleTicks(),
                                            presentation,
                                            costs(profile));
                                })
                        .toList();
        return new CustomDrillViewerPayload(entries);
    }

    private static String costs(Profile profile) {
        JsonObject source = new JsonObject();
        JsonArray tanks = new JsonArray(), fluid = new JsonArray(), products = new JsonArray();
        JsonArray dimensions = new JsonArray(), rates = new JsonArray();
        JsonObject dimensionRates = new JsonObject();
        profile.layout()
                .ports()
                .forEach(
                        port -> {
                            if (port.type() != PortType.FLUID_IN) return;
                            JsonObject data = new JsonObject();
                            data.addProperty("id", port.id());
                            data.addProperty("capacity", port.capacity());
                            if (port.filter() != null)
                                data.addProperty("filter", port.filter().toString());
                            tanks.add(data);
                        });
        profile.options()
                .resources()
                .forEach(
                        cost -> {
                            JsonObject data = new JsonObject();
                            data.addProperty("tank", cost.tank());
                            if (cost.fluid() != null)
                                data.addProperty("filter", cost.fluid().toString());
                            data.addProperty("amount", cost.amount());
                            data.addProperty("unit", cost.unit().name());
                            data.addProperty("minimum", cost.minimum());
                            fluid.add(data);
                        });
        profile.options()
                .byproducts()
                .forEach(
                        product -> {
                            JsonObject data = new JsonObject();
                            data.addProperty("tank", product.tank());
                            data.addProperty("id", product.fluid().toString());
                            data.addProperty("amount", product.amount());
                            products.add(data);
                        });
        var conditions = profile.options().conditions();
        conditions.dimensions().stream().sorted().forEach(id -> dimensions.add(id.toString()));
        conditions
                .depthRates()
                .forEach(
                        rate -> {
                            JsonArray row = new JsonArray();
                            row.add(rate.minDepth());
                            row.add(rate.maxDepth());
                            row.add(rate.speedPercent());
                            rates.add(row);
                        });
        source.add("tanks", tanks);
        source.add("fluid", fluid);
        source.add("products", products);
        source.add("dimensions", dimensions);
        source.add("rates", rates);
        conditions.dimensionSpeedPercent().entrySet().stream()
                .sorted(Map.Entry.comparingByKey())
                .forEach(
                        entry ->
                                dimensionRates.addProperty(
                                        entry.getKey().toString(), entry.getValue()));
        source.add("dimension_rates", dimensionRates);
        source.addProperty("min_y", conditions.minY());
        source.addProperty("max_y", conditions.maxY());
        source.addProperty("redstone", profile.options().redstone().mode().name());
        String value = source.toString();
        if (value.getBytes(StandardCharsets.UTF_8).length > COST_LIMIT) {
            OresAndDrillsMod.LOGGER.warn(
                    "Custom drill {} has too much data for a JEI page", profile.id());
            return "{\"overflow\":true}";
        }
        return value;
    }

    @Override
    public Type<CustomDrillViewerPayload> type() {
        return TYPE;
    }
}
