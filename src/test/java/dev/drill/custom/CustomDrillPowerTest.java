package dev.drill.custom;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

import com.google.gson.JsonParser;
import dev.drill.custom.CustomDrillPower.ExtraSource;
import dev.drill.custom.CustomDrillPower.ExtraType;
import dev.drill.custom.CustomDrillPower.Requirement;
import dev.drill.custom.CustomDrillProfiles.Connector;
import dev.drill.custom.CustomDrillProfiles.Layout;
import dev.drill.custom.CustomDrillProfiles.Port;
import dev.drill.custom.CustomDrillRuntime.Filter;
import dev.drill.custom.CustomDrillRuntime.NamedPort;
import dev.drill.custom.CustomDrillRuntime.PortType;
import dev.drill.custom.CustomDrillRuntime.Unit;
import java.util.List;
import org.junit.jupiter.api.Test;

class CustomDrillPowerTest {
    private static final int W = 1, D = 1, H = 2;

    private static List<NamedPort> ports() {
        return List.of(
                new NamedPort(
                        "power",
                        PortType.ENERGY_IN,
                        Connector.centered(Port.BACK, W, D, H),
                        0,
                        null),
                new NamedPort(
                        "fuel",
                        PortType.FLUID_IN,
                        Connector.centered(Port.BACK, W, D, H),
                        1000,
                        Filter.parse("minecraft:lava")),
                new NamedPort(
                        "exhaust",
                        PortType.FLUID_OUT,
                        Connector.centered(Port.LEFT, W, D, H),
                        1000,
                        Filter.parse("minecraft:water")),
                new NamedPort(
                        "chem",
                        PortType.CHEMICAL_IN,
                        Connector.centered(Port.RIGHT, W, D, H),
                        8000,
                        Filter.parse("#mekanism:chemical/gases")),
                new NamedPort(
                        "chem_out",
                        PortType.CHEMICAL_OUT,
                        Connector.centered(Port.FRONT, W, D, H),
                        4000,
                        null),
                new NamedPort(
                        "ess",
                        PortType.ESSENTIA_IN,
                        Connector.centered(Port.BOTTOM, W, D, H),
                        64,
                        Filter.parse("thaumaturge:ignis")),
                new NamedPort(
                        "ess_out",
                        PortType.ESSENTIA_OUT,
                        Connector.centered(Port.TOP, W, D, H),
                        64,
                        null),
                new NamedPort(
                        "eu",
                        PortType.MI_ENERGY_IN,
                        Connector.centered(Port.LEFT, W, D, H),
                        1_000_000,
                        null),
                new NamedPort(
                        "items",
                        PortType.ITEMS_OUT,
                        Connector.centered(Port.FRONT, W, D, H),
                        9,
                        null));
    }

    private static Layout layout() {
        var ports = ports();
        Connector energy = ports.getFirst().connector();
        Connector fluid = ports.get(1).connector();
        Connector items = ports.get(8).connector();
        return new Layout(W, D, H, 32_000, 1000, energy, fluid, items, ports, 0, 0);
    }

    @Test
    void legacyProfilesKeepAutomaticFeRequirement() {
        var layout = layout();
        var ports = ports();
        var none = CustomDrillPower.parse(new com.google.gson.JsonObject(), layout, ports, 0);
        assertFalse(none.fe());
        assertEquals(0, none.sourceCount());
        var fe = CustomDrillPower.parse(new com.google.gson.JsonObject(), layout, ports, 12);
        assertTrue(fe.fe());
        assertEquals(1, fe.sourceCount());
        assertFalse(fe.hasKinetic());
        assertFalse(fe.hasExternalPower());
    }

    @Test
    void kineticCurveAndLengthParseAndInterpolateRealRpm() {
        var root =
                JsonParser.parseString(
                                """
{"power":{"mode":"all","fe":false,"kinetic":{
  "side":"top","min_rpm":16,"nominal_rpm":64,"min_speed_percent":20,
  "speed_curve":[{"rpm":16,"percent":20},{"rpm":32,"percent":60},
                 {"rpm":64,"percent":100}],
  "load_su":8,"shaft_length":0.5}}}
""")
                        .getAsJsonObject();
        var settings = CustomDrillPower.parse(root, layout(), ports(), 0);
        assertEquals(Requirement.ALL, settings.requirement());
        assertNotNull(settings.kinetic());
        assertEquals(8.0D, settings.kinetic().shaftLengthPx());
        assertEquals(16.0D, settings.kinetic().minRpm());
        assertEquals(64.0D, settings.kinetic().nominalRpm());
        assertEquals(0.0D, settings.kinetic().speedPercent(8.0D));
        assertEquals(20.0D, settings.kinetic().speedPercent(16.0D));
        assertEquals(60.0D, settings.kinetic().speedPercent(32.0D));
        assertEquals(100.0D, settings.kinetic().speedPercent(64.0D));
        assertEquals(100.0D, settings.kinetic().speedPercent(256.0D));

        var linear =
                JsonParser.parseString(
                                """
{"power":{"mode":"all","fe":false,"kinetic":{
  "side":"top","min_rpm":16,"nominal_rpm":80,"load_su":8,"shaft_length_px":0}}}
""")
                        .getAsJsonObject();
        var slow = CustomDrillPower.parse(linear, layout(), ports(), 0).kinetic();
        assertEquals(20.0D, slow.speedPercent(16.0D));
        assertEquals(60.0D, slow.speedPercent(48.0D));
        assertEquals(100.0D, slow.speedPercent(80.0D));
        assertEquals(0.0D, slow.shaftLengthPx());

        assertThrows(
                IllegalArgumentException.class,
                () ->
                        CustomDrillPower.parse(
                                JsonParser.parseString(
                                                """
{"power":{"fe":false,"kinetic":{
  "side":"bottom","min_rpm":16,"nominal_rpm":64,"load_su":8}}}
""")
                                        .getAsJsonObject(),
                                layout(),
                                ports(),
                                0));
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        CustomDrillPower.parse(
                                JsonParser.parseString(
                                                """
{"power":{"fe":false,"kinetic":{
  "side":"top","min_rpm":16,"nominal_rpm":64,"load_su":8,
  "speed_curve":[{"rpm":32,"percent":50},{"rpm":64,"percent":100}]}}}
""")
                                        .getAsJsonObject(),
                                layout(),
                                ports(),
                                0));
    }

    @Test
    void parsesFluidChemicalEssentiaVisAndEuSourcesWithDeterministicOrder() {
        var root =
                JsonParser.parseString(
                                """
{"power":{
  "mode":"any","fe":false,
  "kinetic":{"side":"top","min_rpm":16,"nominal_rpm":64,"load_su":8},
  "fluids":[{"tank":"fuel","fluid":"minecraft:lava","amount":5,"unit":"tick",
    "minimum":10,"output":{"tank":"exhaust","fluid":"minecraft:water","amount":3}}],
  "sources":[
    {"id":"chem","type":"chemical","tank":"chem","chemical":"mekanism:hydrogen",
     "amount":2,"unit":"cycle","minimum":4},
    {"id":"ess","type":"essentia","tank":"ess","aspect":"thaumaturge:ignis",
     "amount":3,"unit":"tick","minimum":6},
    {"id":"vis","type":"vis","amount":0.5,"unit":"cycle","minimum":1},
    {"id":"eu","type":"mi_eu","tank":"eu","amount":100,"unit":"tick","minimum":50}
  ]}}
""")
                        .getAsJsonObject();
        var settings = CustomDrillPower.parse(root, layout(), ports(), 0);
        assertEquals(Requirement.ANY, settings.requirement());
        assertEquals(1, settings.fluids().size());
        assertEquals(Unit.TICK, settings.fluids().getFirst().unit());
        assertEquals(3, settings.fluids().getFirst().outputAmount());
        assertEquals(4, settings.extras().size());
        assertEquals(6, settings.sourceCount());
        ExtraSource chem = settings.extras().get(0);
        ExtraSource ess = settings.extras().get(1);
        ExtraSource vis = settings.extras().get(2);
        ExtraSource eu = settings.extras().get(3);
        assertEquals(ExtraType.CHEMICAL, chem.type());
        assertEquals("chem", chem.tank());
        assertEquals("mekanism:hydrogen", chem.filter().id().toString());
        assertEquals(2, chem.intAmount());
        assertEquals(ExtraType.ESSENTIA, ess.type());
        assertEquals(3, ess.intAmount());
        assertEquals(ExtraType.VIS, vis.type());
        assertEquals(0.5D, vis.amount());
        assertEquals(ExtraType.MI_EU, eu.type());
        assertEquals(100, eu.intAmount());

        assertThrows(
                IllegalArgumentException.class,
                () ->
                        CustomDrillPower.parse(
                                JsonParser.parseString(
                                                """
{"power":{"fe":false,"sources":[
  {"id":"a","type":"chemical","tank":"chem","chemical":"mekanism:hydrogen","amount":2},
  {"id":"b","type":"chemical","tank":"chem","chemical":"mekanism:oxygen","amount":2}
]}}
""")
                                        .getAsJsonObject(),
                                layout(),
                                ports(),
                                0));
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        CustomDrillPower.parse(
                                JsonParser.parseString(
                                                """
{"power":{"fe":false,"sources":[
  {"id":"vis","type":"vis","tank":"fuel","amount":1}
]}}
""")
                                        .getAsJsonObject(),
                                layout(),
                                ports(),
                                0));
        assertThrows(
                IllegalArgumentException.class,
                () ->
                        CustomDrillPower.parse(
                                JsonParser.parseString(
                                                """
{"power":{"fe":false,"sources":[
  {"id":"chem","type":"chemical","tank":"ess","chemical":"mekanism:hydrogen","amount":1}
]}}
""")
                                        .getAsJsonObject(),
                                layout(),
                                ports(),
                                0));
    }
}
