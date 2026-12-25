package dev.drill.custom;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import dev.drill.custom.CustomDrillGeometry.Offset;
import dev.drill.custom.CustomDrillProfiles.Connector;
import dev.drill.custom.CustomDrillProfiles.Port;
import dev.world.item.DrillModuleItem;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.ItemStack;
import net.neoforged.neoforge.fluids.FluidStack;

public final class CustomDrillRuntime {
    public enum PortType {
        ENERGY_IN,
        FLUID_IN,
        FLUID_OUT,
        ITEMS_OUT,
        CHEMICAL_IN,
        CHEMICAL_OUT,
        ESSENTIA_IN,
        ESSENTIA_OUT,
        MI_ENERGY_IN;

        public boolean externalStorage() {
            return this == CHEMICAL_IN
                    || this == CHEMICAL_OUT
                    || this == ESSENTIA_IN
                    || this == ESSENTIA_OUT
                    || this == MI_ENERGY_IN;
        }
    }

    public record Filter(ResourceLocation id, boolean tag) {
        static Filter parse(String input) {
            if (input.isEmpty()) return null;
            boolean tag = input.startsWith("#");
            ResourceLocation id = ResourceLocation.tryParse(tag ? input.substring(1) : input);
            if (id == null) throw new IllegalArgumentException("Invalid filter: " + input);
            return new Filter(id, tag);
        }

        public boolean matches(FluidStack fluid) {
            return !fluid.isEmpty()
                    && (tag
                            ? fluid.is(TagKey.create(Registries.FLUID, id))
                            : id.equals(BuiltInRegistries.FLUID.getKey(fluid.getFluid())));
        }

        public boolean matches(ItemStack item) {
            return !item.isEmpty()
                    && (tag
                            ? item.is(TagKey.create(Registries.ITEM, id))
                            : id.equals(BuiltInRegistries.ITEM.getKey(item.getItem())));
        }

        @Override
        public String toString() {
            return (tag ? "#" : "") + id;
        }
    }

    /**
     * Capacity means mB for fluids and slot count for items. Energy shares the layout FE buffer.
     */
    public record NamedPort(
            String id, PortType type, Connector connector, int capacity, Filter filter) {
        public NamedPort {
            int capacityLimit = type == PortType.MI_ENERGY_IN ? 1_000_000_000 : 64_000;
            if (!id.matches("[a-z][a-z0-9_]{0,31}")
                    || type == null
                    || connector == null
                    || capacity < 0
                    || capacity > capacityLimit
                    || type == PortType.ENERGY_IN && (capacity != 0 || filter != null)
                    || type == PortType.MI_ENERGY_IN && (capacity < 1 || filter != null)
                    || type == PortType.ITEMS_OUT && (capacity < 1 || capacity > 27)
                    || (type == PortType.FLUID_IN
                                    || type == PortType.FLUID_OUT
                                    || type == PortType.CHEMICAL_IN
                                    || type == PortType.CHEMICAL_OUT
                                    || type == PortType.ESSENTIA_IN
                                    || type == PortType.ESSENTIA_OUT)
                            && capacity == 0) {
                throw new IllegalArgumentException("Invalid named port " + id);
            }
        }

        public boolean fluid() {
            return type == PortType.FLUID_IN || type == PortType.FLUID_OUT;
        }
    }

    public enum Unit {
        TICK,
        CYCLE
    }

    public record FluidUse(String tank, Filter fluid, int amount, Unit unit, int minimum) {}

    public record FluidProduct(String tank, ResourceLocation fluid, int amount) {}

    public enum RedstoneMode {
        IGNORE,
        HIGH,
        LOW
    }

    public enum ComparatorMode {
        OUTPUT,
        PROGRESS,
        ENERGY,
        FLUID,
        WORKING
    }

    public record Redstone(RedstoneMode mode, ComparatorMode comparator) {}

    public record DepthRate(int minDepth, int maxDepth, int speedPercent) {}

    public record Conditions(
            Set<ResourceLocation> dimensions,
            int minY,
            int maxY,
            List<DepthRate> depthRates,
            Map<ResourceLocation, Integer> dimensionSpeedPercent) {
        boolean allowsDimension(ResourceLocation id) {
            return dimensions.isEmpty() || dimensions.contains(id);
        }

        boolean allowsTarget(BlockPos pos) {
            return pos.getY() >= minY && pos.getY() <= maxY;
        }

        int speedAt(ResourceLocation dimension, int depth) {
            int value = dimensionSpeedPercent.getOrDefault(dimension, 100);
            for (DepthRate rate : depthRates) {
                if (depth >= rate.minDepth && depth <= rate.maxDepth)
                    return Math.clamp(value * rate.speedPercent / 100, 20, 400);
            }
            return value;
        }
    }

    public record Effects(int speed, int energy, int productivity) {
        static final Effects NONE = new Effects(0, 0, 0);

        Effects add(Effects other) {
            return new Effects(
                    speed + other.speed, energy + other.energy, productivity + other.productivity);
        }
    }

    public record Modules(int slots, Set<String> allow, Map<ResourceLocation, Effects> overrides) {
        public Effects effect(ItemStack stack) {
            if (stack.isEmpty() || slots == 0) return null;
            ResourceLocation id = BuiltInRegistries.ITEM.getKey(stack.getItem());
            Effects custom = overrides.get(id);
            if (stack.getItem() instanceof DrillModuleItem module) {
                var grade = module.grade();
                String family = grade.id.substring(0, grade.id.indexOf("_"));
                if (!allow.isEmpty()
                        && !allow.contains(family)
                        && !allow.contains(grade.id)
                        && !allow.contains(id.toString())) return null;
                return custom == null
                        ? new Effects(grade.speed, grade.energy, grade.productivity)
                        : custom;
            }
            return custom != null && (allow.isEmpty() || allow.contains(id.toString()))
                    ? custom
                    : null;
        }
    }

    public record Options(
            List<FluidUse> resources,
            List<FluidProduct> byproducts,
            Modules modules,
            Redstone redstone,
            Conditions conditions) {
        static Options parse(JsonObject root, List<NamedPort> ports, Modules modules) {
            Map<String, NamedPort> byId = new LinkedHashMap<>();
            ports.forEach(port -> byId.put(port.id, port));
            List<FluidUse> resources = new ArrayList<>();
            for (JsonElement def : array(root, "resources", 16)) {
                JsonObject o = object(def, "resources");
                keys(o, "tank", "fluid", "amount", "unit", "minimum");
                String tank = string(o, "tank", "", 32);
                NamedPort port = byId.get(tank);
                if (port == null || port.type != PortType.FLUID_IN)
                    throw new IllegalArgumentException(
                            "Resource requires a named fluid input: " + tank);
                Filter filter = Filter.parse(string(o, "fluid", "", 160));
                if (filter == null)
                    throw new IllegalArgumentException("Resource needs a fluid id or #tag");
                int amount = number(o, "amount", -1, 1, port.capacity);
                resources.add(
                        new FluidUse(
                                tank,
                                filter,
                                amount,
                                enumValue(Unit.class, o, "unit", Unit.CYCLE),
                                number(o, "minimum", amount, amount, port.capacity)));
            }
            List<FluidProduct> byproducts = new ArrayList<>();
            var usedOutputs = new HashSet<String>();
            for (JsonElement def : array(root, "byproducts", 8)) {
                JsonObject o = object(def, "byproducts");
                keys(o, "tank", "fluid", "amount");
                String tank = string(o, "tank", "", 32);
                NamedPort port = byId.get(tank);
                if (port == null || port.type != PortType.FLUID_OUT || !usedOutputs.add(tank))
                    throw new IllegalArgumentException(
                            "Byproduct needs its own named fluid output: " + tank);
                ResourceLocation id = resource(string(o, "fluid", "", 160), "byproduct fluid");
                if (!BuiltInRegistries.FLUID.containsKey(id)
                        || new FluidStack(BuiltInRegistries.FLUID.get(id), 1).isEmpty())
                    throw new IllegalArgumentException("Unknown byproduct fluid " + id);
                FluidStack sample = new FluidStack(BuiltInRegistries.FLUID.get(id), 1);
                if (port.filter != null && !port.filter.tag && !port.filter.matches(sample))
                    throw new IllegalArgumentException(
                            "Byproduct does not match output filter " + tank);
                byproducts.add(
                        new FluidProduct(tank, id, number(o, "amount", -1, 1, port.capacity)));
            }
            Map<String, Integer> totals = new LinkedHashMap<>();
            for (FluidUse use : resources) {
                int total = totals.merge(use.tank, use.amount, Integer::sum);
                if (total > byId.get(use.tank).capacity)
                    throw new IllegalArgumentException(
                            "Combined resource costs exceed tank " + use.tank);
            }
            JsonObject logic = section(root, "redstone");
            keys(logic, "mode", "comparator");
            Redstone redstone =
                    new Redstone(
                            enumValue(RedstoneMode.class, logic, "mode", RedstoneMode.IGNORE),
                            enumValue(
                                    ComparatorMode.class,
                                    logic,
                                    "comparator",
                                    ComparatorMode.OUTPUT));
            JsonObject limits = section(root, "conditions");
            keys(limits, "dimensions", "min_y", "max_y", "depth_rates", "dimension_speed_percent");
            Set<ResourceLocation> dimensions = new HashSet<>();
            for (JsonElement dim : array(limits, "dimensions", 32))
                dimensions.add(resource(primitiveString(dim, "dimension", 160), "dimension"));
            int minY = number(limits, "min_y", -2048, -2048, 2048);
            int maxY = number(limits, "max_y", 2048, minY, 2048);
            List<DepthRate> rates = new ArrayList<>();
            for (JsonElement def : array(limits, "depth_rates", 16)) {
                JsonObject o = object(def, "depth_rates");
                keys(o, "min_depth", "max_depth", "speed_percent");
                int min = number(o, "min_depth", 0, 0, 2048);
                int max = number(o, "max_depth", 2048, min, 2048);
                if (rates.stream().anyMatch(rate -> min <= rate.maxDepth && max >= rate.minDepth))
                    throw new IllegalArgumentException("Depth-speed ranges must not overlap");
                rates.add(new DepthRate(min, max, number(o, "speed_percent", 100, 20, 400)));
            }
            JsonObject dimensionRates = section(limits, "dimension_speed_percent");
            if (dimensionRates.size() > 32)
                throw new IllegalArgumentException("Too many dimension speed limits");
            Map<ResourceLocation, Integer> dimensionMultipliers = new LinkedHashMap<>();
            for (String id : dimensionRates.keySet()) {
                ResourceLocation dim = resource(id, "dimension");
                if (!dimensions.isEmpty() && !dimensions.contains(dim))
                    throw new IllegalArgumentException(
                            "Speed configured for a disabled dimension " + id);
                dimensionMultipliers.put(dim, number(dimensionRates, id, -1, 20, 400));
            }
            return new Options(
                    List.copyOf(resources),
                    List.copyOf(byproducts),
                    modules,
                    redstone,
                    new Conditions(
                            Set.copyOf(dimensions),
                            minY,
                            maxY,
                            List.copyOf(rates),
                            Map.copyOf(dimensionMultipliers)));
        }
    }

    static Modules modules(JsonObject root) {
        JsonObject o = section(root, "modules");
        keys(o, "slots", "allow", "effects");
        Set<String> allowed = new HashSet<>();
        for (JsonElement value : array(o, "allow", 32)) {
            String name = primitiveString(value, "module type", 160);
            if (!Set.of("speed", "efficiency", "productivity").contains(name)
                    && java.util.Arrays.stream(DrillModuleItem.Grade.values())
                            .noneMatch(g -> g.id.equals(name))
                    && !name.contains(":"))
                throw new IllegalArgumentException("Unknown module allowance " + name);
            allowed.add(name);
        }
        Map<ResourceLocation, Effects> effects = new LinkedHashMap<>();
        JsonObject e = section(o, "effects");
        if (e.size() > 32) throw new IllegalArgumentException("Too many module overrides");
        for (var entry : e.entrySet()) {
            String key = entry.getKey();
            ResourceLocation id =
                    resource(key.contains(":") ? key : "ores_and_drills:" + key, "module");
            JsonObject grade = object(entry.getValue(), "module effects");
            keys(grade, "speed", "energy", "productivity");
            DrillModuleItem existing =
                    BuiltInRegistries.ITEM.get(id) instanceof DrillModuleItem d ? d : null;
            effects.put(
                    id,
                    new Effects(
                            number(
                                    grade,
                                    "speed",
                                    existing == null ? 0 : existing.grade().speed,
                                    -90,
                                    300),
                            number(
                                    grade,
                                    "energy",
                                    existing == null ? 0 : existing.grade().energy,
                                    -90,
                                    300),
                            number(
                                    grade,
                                    "productivity",
                                    existing == null ? 0 : existing.grade().productivity,
                                    0,
                                    400)));
        }
        return new Modules(number(o, "slots", 0, 0, 6), Set.copyOf(allowed), Map.copyOf(effects));
    }

    static List<NamedPort> namedPorts(
            JsonObject ports,
            int w,
            int d,
            int h,
            int energy,
            int fluidCapacity,
            Connector energyIn,
            Connector fluidIn,
            Connector itemsOut) {
        List<NamedPort> list = new ArrayList<>();
        if (ports.size() > 16) throw new IllegalArgumentException("Too many ports");
        for (var entry : ports.entrySet()) {
            String id = entry.getKey();
            if (Set.of("energy", "fluid", "items").contains(id)
                    && (!entry.getValue().isJsonObject()
                            || !entry.getValue().getAsJsonObject().has("type"))) continue;
            JsonObject o = object(entry.getValue(), "Named port " + id);
            keys(o, "type", "side", "x", "y", "z", "capacity", "slots", "filter");
            PortType type = enumValue(PortType.class, o, "type", null);
            if (type == null) throw new IllegalArgumentException("Port " + id + " needs type");
            Port side = enumValue(Port.class, o, "side", null);
            int x = number(o, "x", -1, 0, w - 1),
                    y = number(o, "y", -1, 0, h - 1),
                    z = number(o, "z", -1, 0, d - 1);
            Connector c = new Connector(side, new Offset(x, y, z));
            if (!c.liesOnFace(w, d, h))
                throw new IllegalArgumentException("Port " + id + " must lie on its selected face");
            int capacity =
                    switch (type) {
                        case ENERGY_IN -> 0;
                        case MI_ENERGY_IN -> number(o, "capacity", 1_000_000, 1, 1_000_000_000);
                        case FLUID_IN,
                                        FLUID_OUT,
                                        CHEMICAL_IN,
                                        CHEMICAL_OUT,
                                        ESSENTIA_IN,
                                        ESSENTIA_OUT ->
                                number(o, "capacity", 8000, 1, 64000);
                        case ITEMS_OUT -> number(o, "slots", 9, 1, 27);
                    };
            Filter filter = Filter.parse(string(o, "filter", "", 160));
            if (energy == 0 && type == PortType.ENERGY_IN)
                throw new IllegalArgumentException(
                        "Energy port configured on a drill without any FE capacity");
            list.add(new NamedPort(id, type, c, capacity, filter));
        }
        if (energy > 0
                && (legacy(ports, "energy")
                        || list.stream().noneMatch(p -> p.type == PortType.ENERGY_IN)))
            list.add(new NamedPort("energy", PortType.ENERGY_IN, energyIn, 0, null));
        if (fluidCapacity > 0
                && (legacy(ports, "fluid")
                        || list.stream().noneMatch(p -> p.type == PortType.FLUID_IN)))
            list.add(new NamedPort("fluid", PortType.FLUID_IN, fluidIn, fluidCapacity, null));
        if (legacy(ports, "items") || list.stream().noneMatch(p -> p.type == PortType.ITEMS_OUT))
            list.add(new NamedPort("items", PortType.ITEMS_OUT, itemsOut, 9, null));
        return List.copyOf(list);
    }

    static boolean legacy(JsonObject ports, String name) {
        JsonElement element = ports.get(name);
        return element != null
                && (!element.isJsonObject() || !element.getAsJsonObject().has("type"));
    }

    static JsonObject section(JsonObject o, String key) {
        return o.has(key) ? object(o.get(key), key) : new JsonObject();
    }

    private static JsonObject object(JsonElement e, String label) {
        if (e == null || !e.isJsonObject())
            throw new IllegalArgumentException(label + " must be an object");
        return e.getAsJsonObject();
    }

    private static JsonArray array(JsonObject o, String key, int limit) {
        if (!o.has(key)) return new JsonArray();
        JsonElement e = o.get(key);
        if (!e.isJsonArray() || e.getAsJsonArray().size() > limit)
            throw new IllegalArgumentException(
                    key + " must be an array of at most " + limit + " entries");
        return e.getAsJsonArray();
    }

    private static void keys(JsonObject o, String... allowed) {
        if (!Set.of(allowed).containsAll(o.keySet()))
            throw new IllegalArgumentException("Unknown option in " + o.keySet());
    }

    private static int number(JsonObject o, String key, int fallback, int min, int max) {
        JsonElement e = o.get(key);
        if (e != null && (!(e instanceof JsonPrimitive p) || !p.isNumber()))
            throw new IllegalArgumentException(key + " must be an integer");
        int value = e == null ? fallback : e.getAsBigDecimal().intValueExact();
        if (value < min || value > max) throw new IllegalArgumentException(key + " outside range");
        return value;
    }

    private static String string(JsonObject o, String key, String fallback, int limit) {
        return o.has(key) ? primitiveString(o.get(key), key, limit) : fallback;
    }

    private static String primitiveString(JsonElement o, String key, int limit) {
        if (!(o instanceof JsonPrimitive p) || !p.isString() || p.getAsString().length() > limit)
            throw new IllegalArgumentException(key + " must be a short string");
        return p.getAsString();
    }

    private static ResourceLocation resource(String raw, String key) {
        ResourceLocation id = ResourceLocation.tryParse(raw);
        if (id == null) throw new IllegalArgumentException("Invalid " + key + ": " + raw);
        return id;
    }

    private static <T extends Enum<T>> T enumValue(
            Class<T> type, JsonObject o, String key, T fallback) {
        return o.has(key)
                ? Enum.valueOf(type, string(o, key, "", 40).toUpperCase(Locale.ROOT))
                : fallback;
    }
}
