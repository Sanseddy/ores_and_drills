package dev.drill.custom;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.util.List;
import net.minecraft.resources.ResourceLocation;

/**
 * Data-only client snapshot, installed before recipe viewers consume the recipe synchronization.
 */
public final class CustomDrillViewerCatalog {
    private static volatile List<Entry> entries = List.of();

    private CustomDrillViewerCatalog() {}

    public record Entry(
            ResourceLocation id,
            String name,
            int level,
            ResourceLocation tool,
            int fluidCapacity,
            int energyPerTick,
            int cycleTicks,
            String presentation,
            String costs) {
        public JsonObject jei() {
            return parseObject(presentation);
        }

        public JsonObject economics() {
            return parseObject(costs);
        }

        private static JsonObject parseObject(String json) {
            if (json.isEmpty()) return new JsonObject();
            try {
                var parsed = JsonParser.parseString(json);
                return parsed.isJsonObject() ? parsed.getAsJsonObject() : new JsonObject();
            } catch (RuntimeException ignored) {
                return new JsonObject();
            }
        }
    }

    public static List<Entry> entries() {
        return entries;
    }

    public static void accept(List<Entry> received) {
        entries = List.copyOf(received);
    }

    public static void clear() {
        entries = List.of();
    }
}
