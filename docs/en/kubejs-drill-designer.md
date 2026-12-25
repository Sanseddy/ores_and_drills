# Custom drill designer for KubeJS

**English** · [Русский](../ru/kubejs-drill-designer.md)

Requires Minecraft Java 1.21.1, NeoForge, Ores and Drills and KubeJS 7.2. Pack
authors define profiles with JavaScript and standard Minecraft resources; Java
code is not required.

## Install the example

1. Copy the full example's `kubejs` folder into a separate instance. In multiplayer,
   clients need matching resources and the server needs the profile configuration.
2. Restart the game to register the example fluid, `ores_and_drills:example_steam`.
   Subsequent changes to server-side profiles use `/reload`. Reload client
   resources when changing a texture or model.
3. Open the **Steam drill** recipe. The kit stores ID `ores_and_drills:steam_demo`
   and places a 2×2×2 machine.
4. Feed steam into the lower-right rear port. Water exits on the left. Items exit
   through the front and right ports.
5. For a different steam fluid, change its ID in the port filter and in
   `resources`. This works with NeoForge fluids, including fluid steam.
   A gas or chemical with the same name is a different resource type and needs
   an adapter for the mod defining it.

## Profile fields

| Field | What it configures |
|---|---|
| `width/depth/height` | 1–7 × 1–7 × 1–4 blocks. The body occupies a physical volume and must fit inside one chunk. |
| `appearance.collision` | `solid`: full volume. `model`: static collision from Bedrock/GeckoLib cubes, as with built-in drills. Gaps remain passable and animation does not change collision each frame. |
| `appearance.model/texture/animations` | Files in `kubejs/assets/<namespace>/...`; `work_animation` and `idle_animation` choose the cycles for each state. |
| `appearance.render_type` | `solid`, `cutout` (default), `cutout_mipped` or `translucent`: selects the real GeckoLib render layer and alpha behavior for the whole model. Component `visual.render_type` overrides it by priority. See [render types](../../examples/kubejs/custom-drills/VISUALS.md#render-types). |
| `appearance.collision_model` | Server-side copy of the geo JSON at `kubejs/data/<namespace>/<path>`. Alternatively pass geometry directly in `collision_geometry`. A separate geo file is limited to 32 KiB. Collision never trusts the player's resources. |
| `appearance.effects` | `start/work/stop/break_sound` and `start/work/stop/break_particle`; `interval` sets repetition in ticks. |
| `ports` | Named `energy_in`, `fluid_in`, `fluid_out`, `items_out`, `chemical_in`, `chemical_out`, `essentia_in`, `essentia_out` and `mi_energy_in` ports. Give the side and `x,y,z` together, measured right/up/back from the lower front-left block. Fluids/chemicals/essentia use `capacity`; item outputs use `slots`; `filter` accepts an ID or `#tag` in the port's registry. Typed ports need their optional mod. |
| `energy_capacity/energy_per_tick` | Set both to 0 for an FE-free machine. If FE and `resources` are both declared, both are required. |
| `resources` | `[{tank, fluid, amount, unit:'tick'/'cycle', minimum}]`. `minimum` is the minimum reserve in the tank, not a pressure simulation. |
| `byproducts` | `[{tank, fluid, amount}]`; completed cycles send by-products to the named output tanks. A full tank blocks the cycle before cycle resources and a deposit unit are consumed. |
| `modules` | 0–6 slots, allowed families or IDs, and percentage `speed`, `energy` and `productivity` effects. IDs can refer to ordinary KubeJS-registered items. |
| `component_slots/components` | Unified removable head/module components and direct upgrades with limits, requirements, conflicts, recipe-level/height/dimension conditions, additive effects and prioritized visual/bone overrides. See [components, power and integrations](custom-drill-power-and-components.md). |
| `power` | Optional autonomous FE, Create kinetic, fluid and typed energy sources with `all`/`any` mode, optional output tanks, atomic validation and persisted fractional remainders. See [components, power and integrations](custom-drill-power-and-components.md). |
| `redstone` | `mode:'ignore'/'high'/'low'`; `comparator:'output'/'progress'/'energy'/'fluid'/'working'`. |
| `conditions` | Dimension and ore-height filters, speed by dimension (`dimension_speed_percent`) and speed by depth below the controller: `depth_rates:[{min_depth,max_depth,speed_percent}]`. |
| `gui` | Screen `width/height`, `background` PNG, `texture_width/texture_height`, `title`, `inventory_x/inventory_y`, `slots` and `widgets`. |
| `jei` | Built-in mining recipe page coordinates, PNG, text colour and decorative labels. Register a separate category only by explicitly opting in. |

### In-game screen

Define each slot as `{kind:'output'/'preview'/'module'/'head', index, x, y}`. A single
output slot shows queued stacks in order. With multiple slots, indices select
places in the shared buffer. Screen layout does not disable pipe outputs.
Preview items cannot be extracted, including by creative pick-block.
Expose every enabled module and head slot so players can take components out.

`label`, `bar` and `tank` widgets can show `status`, `progress`, `energy`,
`productivity` or `tank:<id>`. Screen coordinates are relative to the window.
`status_text` replaces per-machine status text, e.g. `fluid: "Supply steam"`
or `byproduct: "Drain the condensate tank"`. Labels and tooltips accept
`{status}`, `{percent}`, `{value}`, `{max}` and `{fluid}`. Bars and tanks
allow fill direction, colour and a PNG region using
`texture, u, v, texture_width, texture_height`. Without `gui`, older profiles
keep the standard screen, and complex machines get standard layouts with their
configured tanks and modules. Invalid layouts fall back without breaking inventory access.

### Built-in JEI category

You do not need a new tab for each drill. Configure the recipe page within
`ores_and_drills:drill_mining`. It must show **input ore, output, fluid and amount
when required, compatible drill, required tier, and recipe conditions**.
The layout changes where these appear, not whether they appear.

```js
jei: {
  layout: {
    drill: [8, 18], ore: [103, 18], result: [145, 18],
    fluid: [71, 13], notes: [3, 104],
  },
  text_color: '#404040',
  // background: 'mypack:textures/gui/drill_jei.png', // 176×156
  // labels: [{ text: 'Steam drills', x: 8, y: 76, width: 150 }],
  // category: { id: 'mypack:steam_drills', title: 'Steam drills' },
}
```

Uncommenting `category` puts these profiles into a separate category without
duplicating them in the default one. Profiles with the same category ID are
grouped together. Omitted anchors use defaults. Invalid or overlapping layouts
fall back to the standard layout. Operating values and tooltips come from
server data, not arbitrary JS descriptions.

### Items and compatibility

KubeJS can still register items through `StartupEvents.registry('item', ...)` and
define arbitrary crafts. Ores and Drills does not add a separate item registry here:
example recipes return `ores_and_drills:custom_drill` with
`minecraft:custom_data: {OresAndDrillsProfile: id}`. An arbitrary KubeJS item
does not become a placeable drill by itself; use it as an ingredient or module.

Existing profiles and machines need no renaming. Replace a placed machine after
changing dimensions, physical ports, capacities or slot counts. Textures, layout
and operating rules can be edited separately; reopen a screen that was already open.

## Check the profile

After `/reload`, check that ports rotate with the controller, the correct tank
accepts the configured fluid, item output still works, and the progress bar
fills in the intended direction. For a missing texture or malformed layout,
verify the standard screen still opens.

[JEI layout](custom-drill-jei.md) · [Models and effects](../../examples/kubejs/custom-drills/VISUALS.md)
