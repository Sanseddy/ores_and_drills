# Custom drill components, autonomous power and optional integrations

**English** · [Русский](../ru/custom-drill-power-and-components.md)

This page covers the advanced fields of a [KubeJS drill profile](kubejs-drill-designer.md).
The example profiles are in
[`examples/kubejs/custom-drills`](../../examples/kubejs/custom-drills/README.md).

## Unified components

A component is a reusable descriptor that can be installed either in a removable slot
or directly on the placed drill. Head/tip slots and module slots are distinct slot
types; both use the same effects, limits, conditions and visual merge rules.

```js
component_slots: { head: 1, module: 2 },
components: {
  ember_tip: {
    item: 'minecraft:diamond', slot: 'head', max_installed: 1,
    effects: { speed: 15, energy: 5 },
    visual: {
      priority: 10,
      texture: 'ores_drills_example:textures/block/component_drill_ember.png',
      bones: [{ bone: 'boring_head', scale: [1.08, 1.08, 1.08] }],
    },
    tooltip: 'Ember tip: +15% speed, +5% FE/t',
  },
  gear_module: {
    item: 'minecraft:amethyst_shard', slot: 'module', max_installed: 1,
    effects: { energy: -10 },
    tooltip: 'Gear module: -10% FE/t',
  },
  yield_module: {
    item: 'minecraft:gold_ingot', slot: 'module',
    requires: ['gear_module'], incompatible: ['coolant_core'],
    effects: { speed: -5, productivity: 10 },
    tooltip: 'Yield module: needs Gear module',
  },
  overclock_core: {
    item: 'minecraft:redstone', mode: 'apply', max_installed: 2,
    effects: { speed: 7, energy: 8 },
    conditions: { dimensions: ['minecraft:overworld'], min_y: -64, max_y: 120 },
    visual: { priority: 30, texture: 'ores_drills_example:textures/block/component_drill_overclock.png' },
    tooltip: 'Overclock core: two can be applied',
  },
}
```

- `component_slots` accepts `head` (alias `tip`) and `module`, each 0–6. Without
  `component_slots`, only legacy module slots exist. `modules.slots` must not conflict
  with `component_slots.module`.
- Each component key is `[a-z0-9_]{1,32}`. `item` must be unique inside one profile.
- `mode` defaults to `slot`; `slot` defaults to `module`. A `slot` component belongs
  in a matching head or module slot. `mode: 'apply'` components are permanent direct
  upgrades applied by right-clicking the controller or any owned body cell with the
  item; a direct component must omit `slot`.
- `max_installed` defaults to 1 (maximum 64) and counts copies across matching slots.
  Direct components count against the same definition limit.
- `requires` and `incompatible` name other component keys. Install validation checks
  requirements and conflicts before accepting an item or consuming a direct upgrade.
  If stored components later lose a requirement (for example after removing a module
  or editing a profile), resolution deactivates affected components deterministically;
  installed slot items are never deleted or auto-converted.
- `min_recipe_level` / `max_recipe_level` (1–100) and `conditions.dimensions`,
  `min_y`, `max_y` limit where/when a component is eligible. Ineligible components
  remain installed but inactive.
- `effects` are additive percentage deltas: `speed`, `energy`, `fuel`, `productivity`
  and `kinetic_load`. Each copy contributes its full values. Ranges are −90…300 for
  speed/energy/fuel/kinetic_load and −90…400 for productivity.
- `visual` is a partial patch. Supported fields: `priority` (−1000…1000), `model`,
  `texture`, `working_texture`, `render_type` (`solid`/`cutout`/`cutout_mipped`/
  `translucent`), `animations`, `work_animation`, `idle_animation`,
  `startup_animation`, `stop_animation`, `animation_speed` (0.1…10) and `bones`
  (up to 32). Each bone can set `hide`, `scale`, `translate` and `rotate` (number or
  `[x, y, z]`; rotation is in degrees, translation in model pixels). Animation names
  require a matching animation file from the component or base appearance.
  `render_type` selects the real GeckoLib render layer for the whole model, follows the
  same per-field priority as other visual fields, and is synchronized and persisted;
  see [render types](../../examples/kubejs/custom-drills/VISUALS.md#render-types) for
  the exact alpha, blending and culling behavior of each mode.
- `tooltip` is shown on the component row and synchronized to clients. Legacy
  `modules` remain supported in module slots and their effects are added to component
  effects; component definitions take precedence if an item is listed in both.

Resolution is deterministic. Groups are read from sorted direct keys, then head slots,
module slots and legacy modules; copies are capped at `max_installed`. Eligibility and
pairwise incompatibilities are applied, then unsatisfied requirements are removed to a
fixed point. For each visual field the highest `priority` wins; equal priorities use
the lexical component key. Bones are resolved independently per bone, then sorted by
name. Missing or invalid client model/texture resources fall back to the base
appearance or the normal block model.

Installing a direct component consumes one item on the server. Its count is stored in
block entity NBT as `DirectComponents` and in the dropped kit's `CUSTOM_DATA`; placing
that kit restores the direct upgrades. Slot components are dropped as ordinary items
on dismantling. Legacy profiles, old saves and kits continue to load; layouts with
different slot counts require replacing a placed drill.

## Autonomous fluid power

Autonomous power is optional. A profile without `power` keeps the legacy behavior:
FE is required when `energy_per_tick > 0`; `resources` remain recipe fluids.

```js
power: {
  mode: 'any', // or 'require': 'any'; default: 'all'
  fe: false,
  fluids: [
    {
      tank: 'fuel_a', fluid: 'minecraft:lava',
      amount: 8, unit: 'tick', minimum: 16,
      output: { tank: 'exhaust', fluid: 'minecraft:water', amount: 2 },
    },
    {
      tank: 'fuel_b', fluid: 'ores_and_drills:example_steam',
      amount: 10, unit: 'tick', minimum: 20,
    },
  ],
}
```

- `fe` defaults to `energy_per_tick > 0`; `fe: true` requires a positive
  `energy_per_tick`. `mode` or `require` selects `all` (default) or `any`.
- `fluids` accepts up to four sources (or `fluid` for one object). A source uses a
  named `fluid_in` port, an exact fluid ID or `#tag`, `amount` in mB, `unit`
  (`tick` or `cycle`), optional `minimum` reserve (defaults to `amount`) and optional
  output on a distinct `fluid_out` port (object form above or `output_tank`,
  `output_fluid`, `output_amount`).
- Input and output tanks must be distinct, and an output tank cannot also be an input
  tank. Input port filters still apply when filling through the standard fluid
  capability; output port filters still apply when producing byproducts.

## Kinetic power (optional Create 6)

With Create installed, a profile can use real rotation instead of FE or fluids:

```js
power: {
  mode: 'all', fe: false,
  kinetic: {
    side: 'top', x: 0, y: 1, z: 0,
    min_rpm: 16, nominal_rpm: 64,
    min_speed_percent: 25,
    speed_curve: [{ rpm: 16, percent: 25 }, { rpm: 32, percent: 60 }, { rpm: 64, percent: 100 }],
    load_su: 8,
    shaft_length_px: 12, // or shaft_length: 0.75 (blocks)
  },
}
```

- `side` and `x,y,z` choose an exact body cell on that face; the controller origin
  `(0,0,0)` is not allowed. `side` names `front/back/left/right/top/bottom` relative to the
  facing and the cell rotates with the drill.
- `min_rpm` is required. `nominal_rpm` defaults to `min_rpm`. `min_speed_percent`
  defaults to 20. A `speed_curve` (or `rpm_curve`) has 2–16 points with strictly
  increasing RPM and non-decreasing percent, covering `min_rpm` through `nominal_rpm`.
  Without a curve, speed interpolates linearly from `min_speed_percent` at `min_rpm`
  to 100% at `nominal_rpm`; at or above nominal it is 100%.
- `load_su` (default 8) is the stress units requested from the Create network.
  `shaft_length_px` (0–64, default 16) or `shaft_length` (0–4 blocks, multiplied by
  16) sets only the visible shaft length; 0 hides the shaft, values are clipped to
  the model-space length, and clipping never changes stress or network behavior.
- The port is a real Create `KineticBlockEntity` block at the configured body cell.
  Rotation comes only from a live, non-overloaded network; missing, stopped,
  overloaded or below-minimum-RPM networks stop the drill with `kinetic_missing`,
  `kinetic_stopped`, `kinetic_overloaded` or `kinetic_slow`.
- Create is not a dependency. Without Create the profile still loads, but placing its
  kit is rejected and the kit is refunded.

## Combined mode and atomic billing

For `mode: 'all'` every configured source is required: FE, kinetic rotation, every
fluid source and every extra source must validate before any progress, item removal
or resource consumption. For `mode: 'any'` sources are tried in this order: FE,
kinetic, fluid sources in listed order, then extra sources in listed order. The first
valid source wins; a full output or missing source lets the next alternative run.

Charging uses `unit: 'tick'` every working tick and `unit: 'cycle'` when a mining
cycle completes. A non-charging tick still checks minimum reserves and output space,
so a disabled source stalls before progress instead of silently running unpaid.

- Fluids, chemicals, essentia and vis use `100 + fuel` percent (clamped 10–400%).
  FE and Modern Industrialization EU use `100 + energy` (clamped 20–400%); for FE the
  per-tick cost is rounded up, for EU the same fixed-point rules below apply.
- Consumption is fractional: `numerator = amount * percent + remainder`,
  `debit = floor(numerator / 100)`, `nextRemainder = numerator % 100`. Remainders
  (0–99) are persisted in `FluidPowerRemainders` under the tank or `x:<source-id>` key,
  including across save/load and `/reload`.
- An optional source output is delivered on each charged tick (or at cycle completion
  for cycle sources) after the source debit succeeds. A full output tank fails with
  `power_output` before any input is drained. Multiple required sources are checked
  together, then all input debits and outputs are committed only when the ore removal
  or progress increment succeeds.
- Recipe `resources` and `byproducts` remain separate from power. A complete cycle
  still requires the recipe fluid and space for byproducts and outputs; wasted or
  stalled ticks consume no power.

## Typed optional sources

`power.sources` adds up to eight typed sources. Each port is an isolated server-owned
buffer with its own capacity, optional filter and NBT persistence; no mod-specific
class is loaded unless its mod is present.

| Type (`type`) | Required port (`tank`) | Filter field | Optional output | Billing |
|---|---|---|---|---|
| `chemical` | `chemical_in` | `chemical` (ID or `#tag`) | `chemical_out` | Mekanism `IChemicalHandler` |
| `essentia` | `essentia_in` | `essentia` or `aspect` | `essentia_out` | Thaumaturge `IEssentiaStorage` |
| `vis` | none | none | none | local aura at controller |
| `mi_eu` (aliases `eu`, `mi_energy`) | `mi_energy_in` | none | not allowed | Modern Industrialization `EnergyApi.SIDED` |

```js
power: {
  mode: 'all', fe: false,
  sources: [{
    id: 'chlorine', type: 'chemical', tank: 'chem',
    chemical: 'mekanism:chlorine', amount: 2, unit: 'tick', minimum: 10,
    output: { tank: 'exhaust', chemical: 'mekanism:hydrogen_chloride', amount: 1 },
  }],
}
```

- **Mekanism** — `chemical_in` and `chemical_out` ports expose Mekanism's real
  chemical capability (`Capabilities.CHEMICAL`) so Pressurized Tubes and other
  Mekanism chemical handlers can connect. Filters match chemical IDs or chemical
  tags (`#mekanism:gaseous`). Gas, fluid and item names are different registries;
  the drill does not convert between them. Without Mekanism, chemical ports and
  sources stay disabled (`chemical` reason) and no Mekanism class is loaded.
- **Thaumaturge / KubeThaum** — `essentia_in` and `essentia_out` ports expose the real
  `EssentiaCapabilities.STORAGE` handler, plus Thaumaturge's
  `EssentiaCapabilities.CONDUIT` (and its legacy `TRANSPORT` view) on the configured port
  face only. Thaumaturge tubes therefore connect directly beside the port cell: the input
  port behaves like a native active consumer (suction 128 while it has room and accepts
  the filtered aspect, pulling one unit every 5 ticks from an adjacent releasing tube and
  accepting insertion from that face only), while the output port behaves like a native
  passive source (`pull` is `NONE`, `releasesOn` is true, `receivesOn` is false, extraction
  only, one unit at a time). Unconfigured faces expose no capability. Tubes move real
  essentia: jars and other essentia blocks attach to a tube, not directly to the port
  block. Every transfer simulates first and rolls back when the tank is full or the aspect
  does not match, so conduits never create, duplicate or convert essentia; a full input
  tank stops suction, while a full output tank stalls the drill with `power_output` before
  payment and resumes once a tube drains it. Essentia filters accept IDs or tags, and
  `aspect` is an alias for `essentia`. A `vis` source reads and drains the real aura at
  the controller through `AuraHelper.getVis` / `AuraHelper.drainVis`; it needs at least
  `max(minimum, cost)` available and never fabricates vis. Without Thaumaturge both
  port types and vis sources stall (`essentia` / `vis`) and no Thaumaturge class is
  loaded. KubeThaum supplies research and recipe examples; research scripts are applied
  when the world reopens (run `/kubethaum check` first), while recipes use `/reload`.
  The drill does not create aura, essentia or research, and recipe/vis scripts are not
  validated by the check command.
- **Modern Industrialization** — steam and diesel are ordinary NeoForge fluids, so
  standard `fluid_in` ports and `power.fluids` work with IDs such as
  `modern_industrialization:steam` and `modern_industrialization:diesel`. An
  `mi_energy_in` port exposes Modern Industrialization's `EnergyApi.SIDED`
  `MIEnergyStorage` interface and receives EU into a separate buffer. It is not an FE
  port: the two buffers never convert into each other, and MI's own FE/EU conversion
  configuration still applies only to MI's own interfaces. Without Modern
  Industrialization the port and EU source stay disabled (`mi_energy`).
- **Ender IO / KubeJS EnderIO** — no special capability registration is needed: all
  eight energy, fluid and item ports use standard NeoForge capabilities, so Ender IO's
  Energy, Fluid and Item conduits (and `KubeJS EnderIO` custom conduits) can connect
  to them. The optional example script registers custom energy, fluid, item and
  chemical conduits and adds Alloy Smelter and Soul Binder recipes. Custom conduit IDs
  have no namespace; provide matching textures under
  `kubejs/assets/enderio/textures/block/conduit/<id>.png` and
  `kubejs/assets/enderio/textures/conduit_icon/<id>.png`. Without Ender IO the drill
  and its standard ports work normally and no Ender IO class is loaded.

## Examples and verification

Copy the `kubejs` folder from [`examples/kubejs/custom-drills`](../../examples/kubejs/custom-drills/README.md)
into an instance. `ores_and_drills_custom_drills.js` generates the standalone profiles
(components, fluid power, optional Create kinetic, optional typed profiles);
`ores_and_drills_addon_examples.js` is guarded by `Platform.isLoaded` and adds the
optional recipe/research/conduit demonstrations. With Thaumaturge installed,
`ores_and_drills:essentia_demo` connects `essentia_in` (filtered to
`thaumaturge:ignis`) and `essentia_out` to real Thaumaturge tubes, so players can feed
it from a jar through a tube and collect the output in a second jar; `vis_demo` draws
its power from the ambient aura. The custom fluid
`ores_and_drills:example_steam` is defined in the startup script, so restart once
after installing; subsequent profile edits use `/reload`.

When updating a placed drill, changing dimensions, ports, capacities or slot counts
requires replacing the machine. Changing component definitions, effects, visuals,
power sources or conditions updates through `/reload` without resetting an unfinished
cycle or stored productivity when the physical layout and `cycle_ticks` are unchanged.
World reload restarts an unfinished cycle as before but preserves energy, fluids,
outputs, productivity progress, component items, direct counts and power remainders.
