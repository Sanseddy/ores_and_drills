package dev.drill.custom;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import dev.drill.custom.CustomDrillProfiles.Connector;
import dev.drill.custom.CustomDrillProfiles.Layout;
import dev.drill.custom.CustomDrillProfiles.Port;
import dev.drill.custom.CustomDrillRuntime.Filter;
import dev.drill.custom.CustomDrillRuntime.NamedPort;
import dev.drill.custom.CustomDrillRuntime.PortType;
import dev.drill.custom.CustomDrillRuntime.Unit;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import javax.annotation.Nullable;
import net.minecraft.resources.ResourceLocation;

/**
 * Optional autonomous power sources for KubeJS drills: FE, Create kinetic rotation and fluid fuel.
 * A legacy profile without {@code power} keeps the old behavior: FE is required when {@code
 * energy_per_tick > 0}; resources remain independent recipe/fuel costs.
 */
public final class CustomDrillPower {
    private CustomDrillPower() {}

    public enum Requirement {
        ALL,
        ANY;

        static Requirement parse(String raw) {
            return switch (raw.toLowerCase(Locale.ROOT)) {
                case "all" -> ALL;
                case "any" -> ANY;
                default ->
                        throw new IllegalArgumentException("power requirement must be all or any");
            };
        }
    }

    public record RpmPoint(double rpm, int speedPercent) {}

    public record Kinetic(
            Connector port,
            double minRpm,
            double nominalRpm,
            double minSpeedPercent,
            List<RpmPoint> curve,
            double loadSu,
            double shaftLengthPx) {
        public Kinetic {
            curve = curve == null ? List.of() : List.copyOf(curve);
        }

        /** Speed multiplier percent for an actual network RPM; zero below the minimum. */
        public double speedPercent(double actualRpm) {
            double rpm = Math.abs(actualRpm);
            if (rpm + 1.0e-6D < minRpm) return 0.0D;
            if (!curve.isEmpty()) {
                if (rpm <= curve.getFirst().rpm()) return curve.getFirst().speedPercent();
                for (int i = 1; i < curve.size(); i++) {
                    RpmPoint left = curve.get(i - 1), right = curve.get(i);
                    if (rpm <= right.rpm()) {
                        double span = right.rpm() - left.rpm();
                        if (span <= 0.0D) return right.speedPercent();
                        double t = (rpm - left.rpm()) / span;
                        return left.speedPercent()
                                + (right.speedPercent() - left.speedPercent()) * t;
                    }
                }
                return curve.getLast().speedPercent();
            }
            if (rpm >= nominalRpm || nominalRpm <= minRpm) return 100.0D;
            double t = (rpm - minRpm) / (nominalRpm - minRpm);
            return minSpeedPercent + (100.0D - minSpeedPercent) * t;
        }

        public double shaftLengthBlocks() {
            return shaftLengthPx / 16.0D;
        }
    }

    public record FluidSource(
            String tank,
            Filter fluid,
            int amount,
            Unit unit,
            int minimum,
            String outputTank,
            ResourceLocation outputFluid,
            int outputAmount) {
        public boolean hasOutput() {
            return outputTank != null;
        }
    }

    public enum ExtraType {
        CHEMICAL,
        ESSENTIA,
        VIS,
        MI_EU;

        static ExtraType parse(String raw) {
            return switch (raw.toLowerCase(Locale.ROOT)) {
                case "chemical" -> CHEMICAL;
                case "essentia" -> ESSENTIA;
                case "vis" -> VIS;
                case "mi_eu", "eu", "mi_energy" -> MI_EU;
                default -> throw new IllegalArgumentException("Unknown power source type: " + raw);
            };
        }
    }

    /** Typed non-FE sources: Mekanism chemicals, Thaumaturge essentia/vis and MI EU. */
    public record ExtraSource(
            String id,
            ExtraType type,
            @Nullable String tank,
            @Nullable Filter filter,
            double amount,
            Unit unit,
            double minimum,
            @Nullable String outputTank,
            @Nullable ResourceLocation outputId,
            double outputAmount) {
        public boolean hasOutput() {
            return outputTank != null;
        }

        public int intAmount() {
            return (int) Math.round(amount);
        }

        public int intMinimum() {
            return (int) Math.round(minimum);
        }

        public int intOutputAmount() {
            return (int) Math.round(outputAmount);
        }
    }

    public record Settings(
            boolean fe,
            Kinetic kinetic,
            List<FluidSource> fluids,
            Requirement requirement,
            List<ExtraSource> extras) {
        public Settings {
            fluids = fluids == null ? List.of() : List.copyOf(fluids);
            requirement = requirement == null ? Requirement.ALL : requirement;
            extras = extras == null ? List.of() : List.copyOf(extras);
        }

        public Settings(
                boolean fe, Kinetic kinetic, List<FluidSource> fluids, Requirement requirement) {
            this(fe, kinetic, fluids, requirement, List.of());
        }

        public static final Settings LEGACY_NONE =
                new Settings(false, null, List.of(), Requirement.ALL);

        public boolean hasKinetic() {
            return kinetic != null;
        }

        public boolean hasFluidPower() {
            return !fluids.isEmpty();
        }

        public boolean hasExternalPower() {
            return !extras.isEmpty();
        }

        public int sourceCount() {
            return (fe ? 1 : 0) + (kinetic != null ? 1 : 0) + fluids.size() + extras.size();
        }
    }

    public static Settings parse(
            JsonObject root, Layout layout, List<NamedPort> ports, int energyPerTick) {
        boolean legacyFe = energyPerTick > 0;
        if (!root.has("power")) {
            return new Settings(legacyFe, null, List.of(), Requirement.ALL);
        }
        JsonObject o = object(root.get("power"), "power");
        keys(o, "mode", "require", "fe", "kinetic", "fluids", "fluid", "sources");
        if (o.has("mode") && o.has("require"))
            throw new IllegalArgumentException("power.mode and power.require cannot both be set");
        Requirement requirement = Requirement.ALL;
        if (o.has("mode")) requirement = Requirement.parse(string(o, "mode", "all", 8));
        if (o.has("require")) requirement = Requirement.parse(string(o, "require", "all", 8));
        boolean fe = bool(o, "fe", legacyFe);
        if (fe && energyPerTick <= 0)
            throw new IllegalArgumentException("power.fe requires energy_per_tick > 0");
        Kinetic kinetic = null;
        if (o.has("kinetic"))
            kinetic = parseKinetic(object(o.get("kinetic"), "power.kinetic"), layout);
        List<FluidSource> fluids = new ArrayList<>();
        Map<String, NamedPort> byId = new java.util.LinkedHashMap<>();
        for (NamedPort port : ports) byId.put(port.id(), port);
        if (o.has("fluids") && o.has("fluid"))
            throw new IllegalArgumentException("Use either power.fluids or power.fluid");
        JsonElement fluidElement = o.has("fluids") ? o.get("fluids") : o.get("fluid");
        if (fluidElement != null) {
            if (fluidElement.isJsonObject()) {
                fluids.add(parseFluidSource(fluidElement.getAsJsonObject(), byId));
            } else if (fluidElement.isJsonArray()) {
                JsonArray array = fluidElement.getAsJsonArray();
                if (array.size() > 4)
                    throw new IllegalArgumentException(
                            "At most four fluid power sources are supported");
                for (JsonElement entry : array)
                    fluids.add(parseFluidSource(object(entry, "power.fluids entry"), byId));
            } else {
                throw new IllegalArgumentException("power.fluids must be an array or object");
            }
        }
        List<ExtraSource> extras = new ArrayList<>();
        if (o.has("sources")) {
            if (!o.get("sources").isJsonArray())
                throw new IllegalArgumentException("power.sources must be an array");
            JsonArray array = o.get("sources").getAsJsonArray();
            if (array.size() > 8)
                throw new IllegalArgumentException(
                        "At most eight extra power sources are supported");
            Set<String> ids = new HashSet<>();
            int index = 0;
            for (JsonElement entry : array) {
                JsonObject source = object(entry, "power.sources entry");
                ExtraSource parsed = parseExtraSource(source, byId, index++);
                if (!ids.add(parsed.id()))
                    throw new IllegalArgumentException("Duplicate power source id: " + parsed.id());
                extras.add(parsed);
            }
        }
        Set<String> tanks = new HashSet<>(), outputs = new HashSet<>();
        for (FluidSource source : fluids) {
            if (!tanks.add(source.tank()))
                throw new IllegalArgumentException("Duplicate fluid power tank: " + source.tank());
            if (source.hasOutput() && !outputs.add(source.outputTank()))
                throw new IllegalArgumentException(
                        "Duplicate fluid power output tank: " + source.outputTank());
        }
        for (ExtraSource source : extras) {
            if (source.tank() != null && !tanks.add(source.tank()))
                throw new IllegalArgumentException("Duplicate power tank: " + source.tank());
            if (source.hasOutput() && !outputs.add(source.outputTank()))
                throw new IllegalArgumentException(
                        "Duplicate power output tank: " + source.outputTank());
        }
        for (FluidSource source : fluids)
            if (source.hasOutput() && tanks.contains(source.outputTank()))
                throw new IllegalArgumentException(
                        "Fluid power output tank cannot also be a fuel input");
        for (ExtraSource source : extras)
            if (source.hasOutput() && tanks.contains(source.outputTank()))
                throw new IllegalArgumentException(
                        "Power output tank cannot also be an input tank");
        return new Settings(fe, kinetic, fluids, requirement, extras);
    }

    private static ExtraSource parseExtraSource(
            JsonObject o, Map<String, NamedPort> ports, int index) {
        keys(
                o,
                "id",
                "type",
                "tank",
                "chemical",
                "essentia",
                "aspect",
                "amount",
                "unit",
                "minimum",
                "output_tank",
                "output_chemical",
                "output_essentia",
                "output_aspect",
                "output_amount",
                "output");
        ExtraType type = ExtraType.parse(requireString(o, "type", 16));
        String id = string(o, "id", "", 24);
        if (id.isEmpty()) id = type.name().toLowerCase(Locale.ROOT) + "_" + index;
        if (!id.matches("[a-z][a-z0-9_]{0,23}"))
            throw new IllegalArgumentException("Invalid power source id: " + id);
        Unit unit = Unit.valueOf(string(o, "unit", "cycle", 8).toUpperCase(Locale.ROOT));
        if (type == ExtraType.VIS) {
            if (o.has("tank")
                    || o.has("chemical")
                    || o.has("essentia")
                    || o.has("aspect")
                    || o.has("output_tank")
                    || o.has("output_chemical")
                    || o.has("output_essentia")
                    || o.has("output_aspect")
                    || o.has("output_amount")
                    || o.has("output"))
                throw new IllegalArgumentException("Vis power source has no tank or output");
            double amount = decimal(o, "amount", -1.0D, 0.01D, 1_000_000.0D);
            if (!o.has("amount")) throw new IllegalArgumentException("Vis source needs amount");
            double minimum = decimal(o, "minimum", amount, 0.0D, 1_000_000.0D);
            return new ExtraSource(id, type, null, null, amount, unit, minimum, null, null, 0.0D);
        }
        String tank = requireString(o, "tank", 32);
        PortType expectedInput =
                switch (type) {
                    case CHEMICAL -> PortType.CHEMICAL_IN;
                    case ESSENTIA -> PortType.ESSENTIA_IN;
                    case MI_EU -> PortType.MI_ENERGY_IN;
                    default -> throw new IllegalStateException();
                };
        NamedPort port = ports.get(tank);
        if (port == null || port.type() != expectedInput)
            throw new IllegalArgumentException(
                    "Power source "
                            + id
                            + " needs a named "
                            + expectedInput.name().toLowerCase(Locale.ROOT)
                            + " port: "
                            + tank);
        Filter filter = null;
        if (type == ExtraType.CHEMICAL) {
            if (o.has("essentia") || o.has("aspect"))
                throw new IllegalArgumentException("Chemical source cannot set essentia/aspect");
            filter = Filter.parse(requireString(o, "chemical", 160));
        } else if (type == ExtraType.ESSENTIA) {
            if (o.has("chemical"))
                throw new IllegalArgumentException("Essentia source cannot set chemical");
            if (o.has("essentia") && o.has("aspect"))
                throw new IllegalArgumentException("Use either essentia or aspect filter");
            String raw =
                    o.has("essentia")
                            ? requireString(o, "essentia", 160)
                            : requireString(o, "aspect", 160);
            filter = Filter.parse(raw);
        } else if (o.has("chemical") || o.has("essentia") || o.has("aspect")) {
            throw new IllegalArgumentException("EU power source has no chemical filter");
        }
        if (filter == null && type != ExtraType.MI_EU)
            throw new IllegalArgumentException("Power source " + id + " needs a filter");
        int amount = integer(o, "amount", -1, 1, port.capacity());
        if (!o.has("amount")) throw new IllegalArgumentException("Power source needs amount");
        int minimum = integer(o, "minimum", amount, 0, port.capacity());
        String outputTank = null;
        ResourceLocation outputId = null;
        int outputAmount = 0;
        boolean flatOutput =
                o.has("output_tank")
                        || o.has("output_chemical")
                        || o.has("output_essentia")
                        || o.has("output_aspect")
                        || o.has("output_amount");
        if (o.has("output") && flatOutput)
            throw new IllegalArgumentException("Use either output or output_* fields");
        if (o.has("output")) {
            JsonObject out = object(o.get("output"), "power.sources.output");
            keys(out, "tank", "chemical", "essentia", "aspect", "amount");
            if (type == ExtraType.MI_EU)
                throw new IllegalArgumentException("EU power source has no output");
            outputTank = requireString(out, "tank", 32);
            String rawId =
                    type == ExtraType.CHEMICAL
                            ? requireString(out, "chemical", 160)
                            : out.has("essentia")
                                    ? requireString(out, "essentia", 160)
                                    : requireString(out, "aspect", 160);
            outputId = resource(rawId, "power output");
            outputAmount = integer(out, "amount", -1, 1, 64_000);
            if (!out.has("amount")) throw new IllegalArgumentException("Power output needs amount");
        } else if (flatOutput) {
            if (type == ExtraType.MI_EU)
                throw new IllegalArgumentException("EU power source has no output");
            if (!(o.has("output_tank") && o.has("output_amount")))
                throw new IllegalArgumentException(
                        "Power output needs output_tank and output_amount");
            outputTank = requireString(o, "output_tank", 32);
            if (type == ExtraType.CHEMICAL) {
                outputId = resource(requireString(o, "output_chemical", 160), "output_chemical");
            } else {
                if (o.has("output_essentia") && o.has("output_aspect"))
                    throw new IllegalArgumentException(
                            "Use either output_essentia or output_aspect");
                String raw =
                        o.has("output_essentia")
                                ? requireString(o, "output_essentia", 160)
                                : requireString(o, "output_aspect", 160);
                outputId = resource(raw, "output_essentia");
            }
            outputAmount = integer(o, "output_amount", -1, 1, 64_000);
        }
        if (outputTank != null) {
            NamedPort outPort = ports.get(outputTank);
            PortType expectedOutput =
                    type == ExtraType.CHEMICAL ? PortType.CHEMICAL_OUT : PortType.ESSENTIA_OUT;
            if (outPort == null || outPort.type() != expectedOutput)
                throw new IllegalArgumentException(
                        "Power output needs a named "
                                + expectedOutput.name().toLowerCase(Locale.ROOT)
                                + " port: "
                                + outputTank);
            if (outputAmount > outPort.capacity())
                throw new IllegalArgumentException("Power output exceeds tank capacity");
            if (outPort.filter() != null) {
                boolean tagMatch = outPort.filter().tag() && outputId != null;
                if (!tagMatch && outputId != null && !outPort.filter().id().equals(outputId))
                    throw new IllegalArgumentException("Power output does not match port filter");
            }
        }
        return new ExtraSource(
                id, type, tank, filter, amount, unit, minimum, outputTank, outputId, outputAmount);
    }

    private static Kinetic parseKinetic(JsonObject o, Layout layout) {
        keys(
                o,
                "side",
                "x",
                "y",
                "z",
                "min_rpm",
                "nominal_rpm",
                "min_speed_percent",
                "speed_curve",
                "rpm_curve",
                "load_su",
                "shaft_length_px",
                "shaft_length");
        Port side = Port.valueOf(requireString(o, "side", 8).toUpperCase(Locale.ROOT));
        Connector connector;
        boolean anyCell = o.has("x") || o.has("y") || o.has("z");
        if (anyCell) {
            if (!(o.has("x") && o.has("y") && o.has("z")))
                throw new IllegalArgumentException("kinetic x, y and z must be set together");
            int x = integer(o, "x", 0, 0, layout.width() - 1);
            int y = integer(o, "y", 0, 0, layout.height() - 1);
            int z = integer(o, "z", 0, 0, layout.depth() - 1);
            connector = new Connector(side, new CustomDrillGeometry.Offset(x, y, z));
        } else {
            connector = Connector.centered(side, layout.width(), layout.depth(), layout.height());
        }
        if (!connector.liesOnFace(layout.width(), layout.depth(), layout.height()))
            throw new IllegalArgumentException("kinetic port must lie on its selected face");
        var cell = connector.cell();
        if (cell.x() == 0 && cell.y() == 0 && cell.z() == 0)
            throw new IllegalArgumentException(
                    "kinetic port must use a body cell other than the controller origin");
        double minRpm = decimal(o, "min_rpm", -1.0D, 0.01D, 65_536.0D);
        if (!o.has("min_rpm")) throw new IllegalArgumentException("kinetic.min_rpm is required");
        double nominalRpm = decimal(o, "nominal_rpm", minRpm, minRpm, 65_536.0D);
        double minSpeed = decimal(o, "min_speed_percent", 20.0D, 0.0D, 100.0D);
        if (o.has("speed_curve") && o.has("rpm_curve"))
            throw new IllegalArgumentException("Use either speed_curve or rpm_curve");
        JsonElement curveElement = o.has("speed_curve") ? o.get("speed_curve") : o.get("rpm_curve");
        List<RpmPoint> curve = new ArrayList<>();
        if (curveElement != null) {
            if (!curveElement.isJsonArray())
                throw new IllegalArgumentException("speed_curve must be an array");
            JsonArray array = curveElement.getAsJsonArray();
            if (array.size() < 2 || array.size() > 16)
                throw new IllegalArgumentException("speed_curve needs 2..16 points");
            double previousRpm = Double.NEGATIVE_INFINITY;
            int previousPercent = Integer.MIN_VALUE;
            for (JsonElement element : array) {
                JsonObject point = object(element, "speed_curve point");
                keys(point, "rpm", "percent");
                double rpm = decimal(point, "rpm", -1.0D, 0.01D, 65_536.0D);
                if (!point.has("rpm"))
                    throw new IllegalArgumentException("speed_curve point needs rpm");
                if (rpm <= previousRpm)
                    throw new IllegalArgumentException("speed_curve rpm must strictly increase");
                int percent = integer(point, "percent", -1, 0, 400);
                if (!point.has("percent"))
                    throw new IllegalArgumentException("speed_curve point needs percent");
                if (percent < previousPercent)
                    throw new IllegalArgumentException("speed_curve percent must not decrease");
                previousRpm = rpm;
                previousPercent = percent;
                curve.add(new RpmPoint(rpm, percent));
            }
            if (curve.getFirst().rpm() > minRpm + 1.0e-6D
                    || curve.getLast().rpm() + 1.0e-6D < nominalRpm)
                throw new IllegalArgumentException(
                        "speed_curve must cover min_rpm through nominal_rpm");
        }
        double loadSu = decimal(o, "load_su", 8.0D, 0.01D, 100_000.0D);
        if (o.has("shaft_length_px") && o.has("shaft_length"))
            throw new IllegalArgumentException("Use either shaft_length_px or shaft_length");
        double lengthPx;
        if (o.has("shaft_length_px")) {
            lengthPx = decimal(o, "shaft_length_px", 16.0D, 0.0D, 64.0D);
        } else if (o.has("shaft_length")) {
            lengthPx = decimal(o, "shaft_length", 1.0D, 0.0D, 4.0D) * 16.0D;
        } else {
            lengthPx = 16.0D;
        }
        return new Kinetic(connector, minRpm, nominalRpm, minSpeed, curve, loadSu, lengthPx);
    }

    private static FluidSource parseFluidSource(JsonObject o, Map<String, NamedPort> ports) {
        keys(
                o,
                "tank",
                "fluid",
                "amount",
                "unit",
                "minimum",
                "output_tank",
                "output_fluid",
                "output_amount",
                "output");
        String tank = requireString(o, "tank", 32);
        NamedPort port = ports.get(tank);
        if (port == null || port.type() != PortType.FLUID_IN)
            throw new IllegalArgumentException(
                    "Fluid power requires a named fluid_in port: " + tank);
        Filter filter = Filter.parse(requireString(o, "fluid", 160));
        if (filter == null)
            throw new IllegalArgumentException("Fluid power needs a fluid id or #tag");
        int amount = integer(o, "amount", -1, 1, port.capacity());
        if (!o.has("amount")) throw new IllegalArgumentException("Fluid power needs amount");
        Unit unit = Unit.valueOf(string(o, "unit", "cycle", 8).toUpperCase(Locale.ROOT));
        int minimum = integer(o, "minimum", amount, 0, port.capacity());
        String outputTank = null;
        ResourceLocation outputFluid = null;
        int outputAmount = 0;
        boolean flatOutput =
                o.has("output_tank") || o.has("output_fluid") || o.has("output_amount");
        if (flatOutput && o.has("output"))
            throw new IllegalArgumentException("Use either output or output_* fields");
        if (o.has("output")) {
            JsonObject out = object(o.get("output"), "power.fluids.output");
            keys(out, "tank", "fluid", "amount");
            outputTank = requireString(out, "tank", 32);
            outputFluid = resource(requireString(out, "fluid", 160), "output_fluid");
            outputAmount = integer(out, "amount", -1, 1, 64_000);
            if (!out.has("amount"))
                throw new IllegalArgumentException("Fluid power output needs amount");
        } else if (flatOutput) {
            if (!(o.has("output_tank") && o.has("output_fluid") && o.has("output_amount")))
                throw new IllegalArgumentException(
                        "output_tank, output_fluid and output_amount must be set together");
            outputTank = requireString(o, "output_tank", 32);
            outputFluid = resource(requireString(o, "output_fluid", 160), "output_fluid");
            outputAmount = integer(o, "output_amount", -1, 1, 64_000);
        }
        if (outputTank != null) {
            NamedPort outPort = ports.get(outputTank);
            if (outPort == null || outPort.type() != PortType.FLUID_OUT)
                throw new IllegalArgumentException(
                        "Fluid power output needs a named fluid_out port: " + outputTank);
            if (outputAmount > outPort.capacity())
                throw new IllegalArgumentException("Fluid power output exceeds tank capacity");
            if (outPort.filter() != null
                    && !outPort.filter().tag()
                    && !outPort.filter().id().equals(outputFluid))
                throw new IllegalArgumentException(
                        "Fluid power output does not match output port filter: " + outputTank);
        }
        return new FluidSource(
                tank, filter, amount, unit, minimum, outputTank, outputFluid, outputAmount);
    }

    private static String requireString(JsonObject o, String key, int limit) {
        if (!o.has(key)) throw new IllegalArgumentException(key + " is required");
        return string(o, key, "", limit);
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

    private static boolean bool(JsonObject o, String key, boolean fallback) {
        if (!o.has(key)) return fallback;
        if (!(o.get(key) instanceof JsonPrimitive p) || !p.isBoolean())
            throw new IllegalArgumentException(key + " must be a boolean");
        return p.getAsBoolean();
    }

    private static int integer(JsonObject o, String key, int fallback, int min, int max) {
        if (!o.has(key)) return fallback;
        if (!(o.get(key) instanceof JsonPrimitive p) || !p.isNumber())
            throw new IllegalArgumentException(key + " must be a number");
        int value;
        try {
            value = p.getAsBigDecimal().intValueExact();
        } catch (ArithmeticException exception) {
            throw new IllegalArgumentException(key + " must be an integer");
        }
        if (value < min || value > max)
            throw new IllegalArgumentException(key + " outside " + min + ".." + max);
        return value;
    }

    private static double decimal(
            JsonObject o, String key, double fallback, double min, double max) {
        if (!o.has(key)) return fallback;
        if (!(o.get(key) instanceof JsonPrimitive p) || !p.isNumber())
            throw new IllegalArgumentException(key + " must be a number");
        double value = p.getAsDouble();
        if (!Double.isFinite(value) || value < min || value > max)
            throw new IllegalArgumentException(key + " outside " + min + ".." + max);
        return value;
    }

    private static ResourceLocation resource(String raw, String label) {
        ResourceLocation id = ResourceLocation.tryParse(raw);
        if (id == null
                || raw.isEmpty()
                || id.getPath().length() > 160
                || id.getPath().contains(".."))
            throw new IllegalArgumentException("Invalid " + label + ": " + raw);
        return id;
    }

    private static JsonObject object(JsonElement e, String label) {
        if (e == null || !e.isJsonObject())
            throw new IllegalArgumentException(label + " must be an object");
        return e.getAsJsonObject();
    }

    private static void keys(JsonObject o, String... allowed) {
        Set<String> set = Set.of(allowed);
        if (!set.containsAll(o.keySet()))
            throw new IllegalArgumentException("Unknown option in " + o.keySet());
    }
}
