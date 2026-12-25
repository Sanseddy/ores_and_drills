# Drill modules and custom profiles

**English** · [Русский](../ru/drill-modules-and-profiles.md)

## Modules for electric drills

All modules are crafted at the [Assembly Table](drill-assembly.md), not at a
crafting table. Assembly takes 4 s for tier I, 6 s for tier II and 8 s for tier III.

Each built-in electric drill has three module slots. The solid-fuel drill has none.
Productivity works only on electric drills II and III. Speed and efficiency work
on all three electric drills. Effects of the same type add together, and different
types can be mixed. The mechanics and values take inspiration from the
[Factorio 1.1.110 prototypes](https://github.com/wube/factorio-data/blob/1.1.110/base/prototypes/item.lua).
The art and recipes are specific to Ores and Drills.

| Module | I | II | III |
|---|---|---|---|
| Speed | +20% speed, +50% FE/t | +30%, +60% | +50%, +70% |
| Productivity | +4% output, −5% speed, +40% FE/t | +6%, −10%, +60% | +10%, −15%, +80% |
| Efficiency | −30% FE/t | −40% | −50% |

Energy never falls below 20% of base consumption. Bonus ore consumes neither
additional reserves nor another dose of fluid. The precision control unlocks
tier I upgrades; tiers II and III require the preceding module tier. Pollution
effects are omitted because the mod has no pollution mechanic.

## Custom drills through KubeJS

> [Advanced designer: steam, models, collision, GUI and JEI](kubejs-drill-designer.md) ·
> [Components, autonomous power and optional integrations](custom-drill-power-and-components.md)

You need Minecraft 1.21.1, NeoForge, Ores and Drills and KubeJS 7.2. The example
was checked against the development instance's `kubejs-neoforge-2101.7.2-build.368`
API. Built-in drills and modules do not depend on KubeJS.

1. Put `ores_and_drills_custom_drills.js` in the instance or server's
   [`kubejs/server_scripts`](https://kubejs.com/wiki/folder-structure/server-scripts/).
   If using the example bundle, extract its folder structure at the instance root.
2. Run `/reload`.
3. Craft the drill at a regular crafting table. A drill head unlocks Compact Drill;
   a reinforced drill head unlocks Wide Assay Drill.
4. To define a drill, copy a `drill(...)` call and give it a unique ID, such as
   `my_pack:deep_drill`. Adjust the profile and recipe, then run `/reload`.
   Players do not need operator permissions to craft it.

Use distinct crafting recipes for each drill. Identical patterns and ingredients can conflict.

```js
drill('my_pack:deep_drill', {
  name: 'Deep drill',
  width: 5, depth: 3, height: 2,
  mining_margin: 2, scan_depth: 9,
  cycle_ticks: 35, productivity_percent: 20,
  recipe_level: 3, tool_tier: 'diamond',
  energy_capacity: 64000, energy_per_tick: 160, fluid_capacity: 8000,
  ports: {
    energy: { side: 'back',  x: 4, y: 1, z: 2 },
    fluid:  { side: 'left',  x: 0, y: 1, z: 1 },
    items:  { side: 'front', x: 3, y: 0, z: 0 },
  },
}, {
  pattern: ['IRI', 'FHF', 'ICI'],
  key: {
    I: { item: 'minecraft:iron_ingot' },
    R: { item: 'minecraft:repeater' },
    F: { item: 'ores_and_drills:drill_frame' },
    H: { item: 'ores_and_drills:reinforced_drill_head' },
    C: { item: 'ores_and_drills:precision_control' },
  },
  unlock: 'ores_and_drills:reinforced_drill_head',
})
```

- **Body:** `width` runs right, `depth` runs back, and `height` runs up relative
  to the front. Clear the full volume, support every base cell and fit the whole body
  in one chunk. Width and depth are 1–7 blocks; height is 1–4.
- **Search:** `mining_margin` adds 0–6 blocks on each side.
  `scan_depth` searches 1–16 blocks below the drill. `tool_tier` limits the ores
  the drill can mine; `recipe_level` is checked by mining recipes.
- **Performance:** `cycle_ticks` is the duration of one cycle in ticks.
  `productivity_percent` is the percentage of bonus output.
- **Ports:** `energy` receives FE, `fluid` receives fluid when
  `fluid_capacity` is positive, and `items` outputs mined ore. Give each port
  `{ side, x, y, z }`. Coordinates start at the controller on the lower
  front-left. `x` runs right, `y` up and `z` back. The cell must be part of the
  body and on the selected outside face: front/back require `z = 0` /
  `z = depth - 1`; left/right require `x = 0` / `x = width - 1`; bottom/top
  require `y = 0` / `y = height - 1`. All ports rotate with the drill.
  The short form `energy: 'back'` still uses the default centre cell.
- **Resources:** [Mining recipes](drill-mining-recipes.md), not the ports, determine
  eligible ores, fluid consumption and output. Dry recipes do not need a filled tank.

Right-click the drill to open the standard electric screen: tier I for no tank,
tier II for a tank. Ore previews and one output slot appear on the right.
Take the output from that slot or Shift-right-click the output port with an empty
hand. Remaining stacks stay in the internal buffer and appear in order.
The **i** tooltip shows port coordinates, FE use and profile details. Tanks are
displayed only when configured. Energy and fluid enter through the configured ports.

Replace an already placed machine after changing its dimensions, port sides or
coordinates, or capacities. The saved block does not rebuild itself. Other settings
apply on `/reload`. Unfinished cycles restart on world reload; stored energy,
fluid, output and accrued productivity are kept. Invalid profiles are rejected
with a message in the server log.

KubeJS supplies profiles through `ServerEvents.generateData`; the mod's shared
controller handles mining. Adding profiles does not require Java, a manually
assembled data pack or a restart. Legacy JSON profiles still load; supplied
examples use JS. Profiles share one item and block type. If `appearance` is
omitted, the standard appearance is used.

The built-in drill tooltip does not copy data or repeat all rows from the main
screen. The custom drill's **Rows** button toggles individual fields.
See [interface diagnostics](interface-diagnostics.md).

Run the same mod version on client and server; the protocol for interacting with
tanks has changed. The double up-chevron in the upper-right opens **Upgrades**.
Closed upgrade slots cannot receive modules, but installed modules remain active.
The **i** tooltip sits on the right, just above the **Inventory** label.
