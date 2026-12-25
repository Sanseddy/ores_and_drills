package dev.drill.custom;

import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import dev.OresAndDrillsMod;
import dev.drill.custom.CustomDrillGeometry.Offset;
import dev.drill.custom.CustomDrillRuntime.NamedPort;
import dev.drill.custom.CustomDrillRuntime.PortType;
import dev.world.block.MiningDrillTier;
import dev.world.block.entity.drill.OreScanner;
import java.io.IOException;
import java.io.Reader;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.Direction;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.nbt.ListTag;
import net.minecraft.nbt.Tag;
import net.minecraft.resources.ResourceLocation;
import net.minecraft.server.packs.resources.ResourceManager;
import net.minecraft.server.packs.resources.ResourceManagerReloadListener;
import net.minecraft.util.GsonHelper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.neoforged.neoforge.event.AddReloadListenerEvent;
import net.neoforged.neoforge.event.server.ServerStoppedEvent;

/** Server-owned immutable definitions; no dynamic game-registry mutations. */
public final class CustomDrillProfiles implements ResourceManagerReloadListener {
    private static final String DIRECTORY = "custom_drills";
    private static final int MAX_FILE_CHARS = 65_536;
    private static final int MAX_PROFILES = 256;
    private static volatile Map<ResourceLocation, Profile> profiles = Map.of();

    public enum Port {
        FRONT,
        BACK,
        LEFT,
        RIGHT,
        TOP,
        BOTTOM;

        public Direction worldSide(Direction front) {
            return switch (this) {
                case FRONT -> front;
                case BACK -> front.getOpposite();
                case LEFT -> front.getCounterClockWise();
                case RIGHT -> front.getClockWise();
                case TOP -> Direction.UP;
                case BOTTOM -> Direction.DOWN;
            };
        }
    }

    /** One facing and one exact cell, both relative to the drill controller. */
    public record Connector(Port side, Offset cell) {
        static Connector centered(Port side, int w, int d, int h) {
            return new Connector(side, CustomDrillGeometry.port(w, d, h, side.ordinal()));
        }

        boolean liesOnFace(int w, int d, int h) {
            return side != null
                    && cell != null
                    && CustomDrillGeometry.onFace(w, d, h, side.ordinal(), cell);
        }

        boolean isBottomAt(int x, int y, int z) {
            return side == Port.BOTTOM && cell.x() == x && cell.y() == y && cell.z() == z;
        }

        private void save(CompoundTag tag, String key) {
            tag.putString(key, side.name());
            tag.putIntArray(key + "Cell", new int[] {cell.x(), cell.y(), cell.z()});
        }

        private static Connector load(CompoundTag tag, String key, int w, int d, int h) {
            Port side = Port.valueOf(tag.getString(key));
            if (!tag.contains(key + "Cell")) return centered(side, w, d, h);
            int[] axes = tag.getIntArray(key + "Cell");
            if (axes.length != 3)
                throw new IllegalArgumentException("Invalid saved " + key + " cell");
            return new Connector(side, new Offset(axes[0], axes[1], axes[2]));
        }
    }

    /** Fields that cannot change underneath placed parts, tanks, or cached pipes. */
    public record Layout(
            int width,
            int depth,
            int height,
            int energyCapacity,
            int fluidCapacity,
            Connector energyIn,
            Connector fluidIn,
            Connector itemsOut,
            List<NamedPort> ports,
            int moduleSlots,
            int headSlots) {
        public Layout {
            if (!CustomDrillGeometry.supportsBody(width, depth, height)
                    || energyCapacity < 0
                    || energyCapacity > 10_000_000
                    || fluidCapacity < 0
                    || fluidCapacity > 64_000
                    || energyIn == null
                    || fluidIn == null
                    || itemsOut == null
                    || moduleSlots < 0
                    || moduleSlots > 6
                    || headSlots < 0
                    || headSlots > 6
                    || ports.size() > 19) {
                throw new IllegalArgumentException("Invalid body, capacity or port layout");
            }
            if (!energyIn.liesOnFace(width, depth, height)
                    || !fluidIn.liesOnFace(width, depth, height)
                    || !itemsOut.liesOnFace(width, depth, height))
                throw new IllegalArgumentException(
                        "A legacy port does not lie on its selected face");
            ports = List.copyOf(ports);
            int outputs =
                    ports.stream()
                            .filter(p -> p.type() == PortType.ITEMS_OUT)
                            .mapToInt(NamedPort::capacity)
                            .sum();
            if (outputs < 1 || outputs > 128 || ports.stream().filter(NamedPort::fluid).count() > 8)
                throw new IllegalArgumentException(
                        "Expected 1..128 cargo slots and at most eight tanks");
            Set<String> names = new HashSet<>();
            Set<Connector> fluids = new HashSet<>(),
                    items = new HashSet<>(),
                    power = new HashSet<>();
            for (NamedPort port : ports) {
                var group =
                        port.fluid() ? fluids : port.type() == PortType.ITEMS_OUT ? items : power;
                if (!names.add(port.id())
                        || !group.add(port.connector())
                        || !port.connector().liesOnFace(width, depth, height))
                    throw new IllegalArgumentException("Duplicate or invalid port: " + port.id());
            }
        }

        public Layout(
                int w,
                int d,
                int h,
                int energyCapacity,
                int fluidCapacity,
                Connector energy,
                Connector fluid,
                Connector items) {
            this(
                    w,
                    d,
                    h,
                    energyCapacity,
                    fluidCapacity,
                    energy,
                    fluid,
                    items,
                    CustomDrillRuntime.namedPorts(
                            new JsonObject(),
                            w,
                            d,
                            h,
                            energyCapacity,
                            fluidCapacity,
                            energy,
                            fluid,
                            items),
                    0,
                    0);
        }

        public Layout(
                int w,
                int d,
                int h,
                int energyCapacity,
                int fluidCapacity,
                Connector energy,
                Connector fluid,
                Connector items,
                List<NamedPort> ports,
                int moduleSlots) {
            this(
                    w,
                    d,
                    h,
                    energyCapacity,
                    fluidCapacity,
                    energy,
                    fluid,
                    items,
                    ports,
                    moduleSlots,
                    0);
        }

        public List<Connector> connectors() {
            return ports.stream().map(NamedPort::connector).distinct().toList();
        }

        public boolean isBottomPort(int x, int y, int z) {
            return ports.stream().anyMatch(port -> port.connector().isBottomAt(x, y, z));
        }

        public NamedPort primaryFluidInput() {
            return ports.stream()
                    .filter(p -> p.type() == PortType.FLUID_IN)
                    .findFirst()
                    .orElse(null);
        }

        public NamedPort primaryItemOutput() {
            return ports.stream()
                    .filter(p -> p.type() == PortType.ITEMS_OUT)
                    .findFirst()
                    .orElseThrow();
        }

        public CompoundTag save() {
            CompoundTag t = new CompoundTag();
            t.putInt("Width", width);
            t.putInt("Depth", depth);
            t.putInt("Height", height);
            t.putInt("EnergyCapacity", energyCapacity);
            t.putInt("FluidCapacity", fluidCapacity);
            energyIn.save(t, "EnergyIn");
            fluidIn.save(t, "FluidIn");
            itemsOut.save(t, "ItemsOut");
            ListTag list = new ListTag();
            for (NamedPort port : ports) {
                CompoundTag p = new CompoundTag();
                p.putString("Id", port.id());
                p.putString("Type", port.type().name());
                p.putInt("Capacity", port.capacity());
                port.connector().save(p, "Port");
                if (port.filter() != null) p.putString("Filter", port.filter().toString());
                list.add(p);
            }
            t.put("Ports", list);
            t.putInt("Modules", moduleSlots);
            t.putInt("Heads", headSlots);
            return t;
        }

        static Layout load(CompoundTag t) {
            int w = t.getInt("Width"), d = t.getInt("Depth"), h = t.getInt("Height");
            int e = t.getInt("EnergyCapacity"), f = t.getInt("FluidCapacity");
            Connector power = Connector.load(t, "EnergyIn", w, d, h);
            Connector liquid = Connector.load(t, "FluidIn", w, d, h);
            Connector item = Connector.load(t, "ItemsOut", w, d, h);
            if (!t.contains("Ports", Tag.TAG_LIST))
                return new Layout(w, d, h, e, f, power, liquid, item);
            ListTag raw = t.getList("Ports", Tag.TAG_COMPOUND);
            if (raw.size() > 19) throw new IllegalArgumentException("Too many saved ports");
            List<NamedPort> ports = new ArrayList<>();
            for (Tag n : raw) {
                CompoundTag p = (CompoundTag) n;
                ports.add(
                        new NamedPort(
                                p.getString("Id"),
                                PortType.valueOf(p.getString("Type")),
                                Connector.load(p, "Port", w, d, h),
                                p.getInt("Capacity"),
                                CustomDrillRuntime.Filter.parse(p.getString("Filter"))));
            }
            return new Layout(
                    w,
                    d,
                    h,
                    e,
                    f,
                    power,
                    liquid,
                    item,
                    ports,
                    t.getInt("Modules"),
                    Math.clamp(t.getInt("Heads"), 0, 6));
        }
    }

    public record Profile(
            ResourceLocation id,
            String name,
            Layout layout,
            int margin,
            int scanDepth,
            int cycleTicks,
            int productivityPercent,
            int energyPerTick,
            MiningDrillTier tier,
            CustomDrillRuntime.Options options,
            CustomDrillAppearance appearance,
            Map<String, JsonObject> extensions,
            CustomDrillComponents.Definitions components,
            CustomDrillPower.Settings power) {
        public Profile {
            Map<String, JsonObject> copied = new LinkedHashMap<>();
            extensions.forEach((key, value) -> copied.put(key, value.deepCopy()));
            extensions = Map.copyOf(copied);
        }

        public JsonObject extension(String key) {
            JsonObject source = extensions.get(key);
            return source == null ? new JsonObject() : source.deepCopy();
        }

        @Override
        public Map<String, JsonObject> extensions() {
            Map<String, JsonObject> copied = new LinkedHashMap<>();
            extensions.forEach((key, value) -> copied.put(key, value.deepCopy()));
            return Map.copyOf(copied);
        }
    }

    private CustomDrillProfiles() {}

    public static void registerReload(AddReloadListenerEvent event) {
        event.addListener(new CustomDrillProfiles());
    }

    public static void clearOnStop(ServerStoppedEvent event) {
        profiles = Map.of();
    }

    public static Profile get(ResourceLocation id) {
        return id == null ? null : profiles.get(id);
    }

    public static Map<ResourceLocation, Profile> all() {
        return profiles;
    }

    @Override
    public void onResourceManagerReload(ResourceManager resourceManager) {
        reload(resourceManager);
    }

    static void reload(ResourceManager resourceManager) {
        Map<ResourceLocation, Profile> loaded = new LinkedHashMap<>();
        var files = resourceManager.listResources(DIRECTORY, id -> id.getPath().endsWith(".json"));
        for (ResourceLocation file : files.keySet().stream().sorted().toList()) {
            if (loaded.size() >= MAX_PROFILES) {
                OresAndDrillsMod.LOGGER.warn(
                        "Custom drills: stopped after {} valid profiles", MAX_PROFILES);
                break;
            }
            String path = file.getPath();
            if (path.length() <= DIRECTORY.length() + 6) continue;
            ResourceLocation id =
                    ResourceLocation.fromNamespaceAndPath(
                            file.getNamespace(),
                            path.substring(DIRECTORY.length() + 1, path.length() - 5));
            try (Reader reader = files.get(file).openAsReader()) {
                char[] buffer = new char[MAX_FILE_CHARS + 1];
                int size = 0;
                for (int n;
                        size < buffer.length
                                && (n = reader.read(buffer, size, buffer.length - size)) > 0; ) {
                    size += n;
                }
                if (size > MAX_FILE_CHARS)
                    throw new IllegalArgumentException("Definition exceeds 65536 characters");
                JsonObject json = GsonHelper.parse(new String(buffer, 0, size));
                if (json.has("appearance"))
                    CustomDrillAppearance.resolveGeometry(
                            resourceManager, GsonHelper.getAsJsonObject(json, "appearance"));
                loaded.put(id, parse(id, json));
            } catch (IOException | RuntimeException e) {
                OresAndDrillsMod.LOGGER.warn(
                        "Custom drill profile {} ignored: {}", id, e.getMessage());
            }
        }
        profiles = Map.copyOf(loaded);
        OresAndDrillsMod.LOGGER.info("Custom drills: loaded {} profiles", loaded.size());
    }

    private static Profile parse(ResourceLocation id, JsonObject o) {
        Set<String> allowed =
                Set.of(
                        "name",
                        "width",
                        "depth",
                        "height",
                        "mining_margin",
                        "scan_depth",
                        "cycle_ticks",
                        "productivity_percent",
                        "recipe_level",
                        "tool_tier",
                        "energy_capacity",
                        "energy_per_tick",
                        "fluid_capacity",
                        "ports",
                        "resources",
                        "byproducts",
                        "modules",
                        "component_slots",
                        "components",
                        "power",
                        "redstone",
                        "conditions",
                        "appearance",
                        "gui",
                        "jei");
        if (!allowed.containsAll(o.keySet()))
            throw new IllegalArgumentException("Unknown profile field");
        String name = string(o, "name", id.toString(), 80);
        if (name.isBlank()) throw new IllegalArgumentException("Name is empty");
        int width = number(o, "width", 3, 1, 7);
        int depth = number(o, "depth", 3, 1, 7);
        int height = number(o, "height", 2, 1, 4);
        int margin = number(o, "mining_margin", 1, 0, 6);
        int scanDepth = number(o, "scan_depth", OreScanner.SCAN_DEPTH, 1, 16);
        int cycle = number(o, "cycle_ticks", 40, 1, 72_000);
        int prod = number(o, "productivity_percent", 0, 0, 400);
        int recipeLevel = number(o, "recipe_level", 3, 1, 100);
        int capacity = number(o, "energy_capacity", 32_000, 0, 10_000_000);
        int energy = number(o, "energy_per_tick", Math.min(80, capacity), 0, capacity);
        int fluid = number(o, "fluid_capacity", 0, 0, 64_000);
        JsonObject ports =
                o.has("ports") ? GsonHelper.getAsJsonObject(o, "ports") : new JsonObject();
        Connector power = port(ports, "energy", Port.BACK, width, depth, height);
        Connector liquid = port(ports, "fluid", Port.LEFT, width, depth, height);
        Connector output = port(ports, "items", Port.FRONT, width, depth, height);
        var modules = CustomDrillRuntime.modules(o);
        List<NamedPort> named =
                CustomDrillRuntime.namedPorts(
                        ports, width, depth, height, capacity, fluid, power, liquid, output);
        power =
                named.stream()
                        .filter(p -> p.type() == PortType.ENERGY_IN)
                        .map(NamedPort::connector)
                        .findFirst()
                        .orElse(power);
        liquid =
                named.stream()
                        .filter(p -> p.type() == PortType.FLUID_IN)
                        .map(NamedPort::connector)
                        .findFirst()
                        .orElse(liquid);
        output =
                named.stream()
                        .filter(p -> p.type() == PortType.ITEMS_OUT)
                        .map(NamedPort::connector)
                        .findFirst()
                        .orElse(output);
        int primaryFluidCapacity =
                named.stream()
                        .filter(p -> p.type() == PortType.FLUID_IN)
                        .findFirst()
                        .map(NamedPort::capacity)
                        .orElse(0);
        Map<String, JsonObject> extensions = new LinkedHashMap<>();
        for (String key : List.of("appearance", "gui", "jei")) {
            if (o.has(key)) extensions.put(key, GsonHelper.getAsJsonObject(o, key));
        }
        CustomDrillAppearance appearance =
                CustomDrillAppearance.parse(
                        id,
                        width,
                        depth,
                        height,
                        extensions.getOrDefault("appearance", new JsonObject()));
        CustomDrillComponents.Definitions components =
                CustomDrillComponents.parse(o, modules.slots(), appearance);
        Layout layout =
                new Layout(
                        width,
                        depth,
                        height,
                        capacity,
                        primaryFluidCapacity,
                        power,
                        liquid,
                        output,
                        named,
                        components.slots().moduleSlots(),
                        components.slots().headSlots());
        CustomDrillPower.Settings powerSettings = CustomDrillPower.parse(o, layout, named, energy);
        var runtime = CustomDrillRuntime.Options.parse(o, named, modules);
        ItemStack tool =
                switch (string(o, "tool_tier", "diamond", 12)) {
                    case "any" -> ItemStack.EMPTY;
                    case "wood" -> new ItemStack(Items.WOODEN_PICKAXE);
                    case "stone" -> new ItemStack(Items.STONE_PICKAXE);
                    case "iron" -> new ItemStack(Items.IRON_PICKAXE);
                    case "diamond" -> new ItemStack(Items.DIAMOND_PICKAXE);
                    case "netherite" -> new ItemStack(Items.NETHERITE_PICKAXE);
                    default -> throw new IllegalArgumentException("Unknown tool_tier");
                };
        MiningDrillTier tier = new MiningDrillTier(width, cycle, 1, tool, margin, recipeLevel);
        return new Profile(
                id,
                name,
                layout,
                margin,
                scanDepth,
                cycle,
                prod,
                energy,
                tier,
                runtime,
                appearance,
                extensions,
                components,
                powerSettings);
    }

    private static String string(JsonObject o, String key, String fallback, int limit) {
        if (!o.has(key)) return fallback;
        if (!(o.get(key) instanceof JsonPrimitive p) || !p.isString())
            throw new IllegalArgumentException(key + " must be a string");
        String s = p.getAsString();
        if (s.length() > limit || s.chars().anyMatch(Character::isISOControl))
            throw new IllegalArgumentException("Invalid " + key);
        return s;
    }

    private static int number(JsonObject o, String key, int fallback, int min, int max) {
        int value = fallback;
        if (o.has(key)) {
            if (!(o.get(key) instanceof JsonPrimitive p) || !p.isNumber())
                throw new IllegalArgumentException(key + " must be an integer");
            value = p.getAsBigDecimal().intValueExact();
        }
        if (value < min || value > max) throw new IllegalArgumentException(key + " outside range");
        return value;
    }

    private static Connector port(JsonObject o, String key, Port fallback, int w, int d, int h) {
        JsonElement element = o.get(key);
        if (element == null || element.isJsonObject() && element.getAsJsonObject().has("type"))
            return Connector.centered(fallback, w, d, h);
        try {
            if (element.isJsonPrimitive() && element.getAsJsonPrimitive().isString()) {
                Port side =
                        Port.valueOf(string(o, key, fallback.name(), 8).toUpperCase(Locale.ROOT));
                return Connector.centered(side, w, d, h);
            }
            if (!element.isJsonObject())
                throw new IllegalArgumentException("Expected a side or an object");
            JsonObject def = element.getAsJsonObject();
            if (!def.keySet().equals(Set.of("side", "x", "y", "z"))) {
                throw new IllegalArgumentException("Expected exactly side, x, y and z");
            }
            Port side = Port.valueOf(string(def, "side", "", 8).toUpperCase(Locale.ROOT));
            var cell =
                    new Offset(
                            number(def, "x", -1, 0, w - 1),
                            number(def, "y", -1, 0, h - 1),
                            number(def, "z", -1, 0, d - 1));
            return new Connector(side, cell);
        } catch (IllegalArgumentException | ArithmeticException e) {
            throw new IllegalArgumentException("ports." + key + ": " + e.getMessage(), e);
        }
    }
}
