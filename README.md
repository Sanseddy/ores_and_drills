# Ores & Drills

**English** · [Русский](README.ru.md)

**Author and developer:** Sanseddy  
**3D drill models:** Honey4ik (Drill 3D Artist / 3D drill modeler)

A Factorio-inspired mod for Minecraft 1.21.1 on NeoForge. Ore is stored in finite,
reserve-bearing deposits instead of ordinary veins: tiny and small deposits supply the early
game, while medium and large deposits are worked by mining drills.

## Features

### Ore deposits, locating and survey

- **Four deposit sizes.** TINY and SMALL replace ordinary ore veins and are mineable by
  pickaxe early on. MEDIUM and LARGE are 20–60 blocks across with 180,000–2,000,000 units.
  Every deposit block stores its ore and remaining reserve; a pickaxe removes one unit per
  break, and fuller blocks take longer to break.
- **World generation settings.** The **Ore Settings** button on the world creation screen
  configures every ore: enable/disable, Frequency, Size, Richness, per-dimension exclusions,
  mod priority and the **Vanilla-like** mode. Ancient debris defaults to TINY and SMALL;
  MEDIUM and LARGE can be enabled explicitly and the choice applies to newly generated
  deposits. Other ores keep all sizes enabled.
- **Ore unification.** The same material from several mods generates as one chosen ore by a
  priority list.
- **Deposit map and locating.** Seen deposits appear on JourneyMap, Xaero's World Map,
  Xaero's Minimap or FTB Chunks when those mods are installed. `/locate oredeposit <ore>
  <tiny|small|medium|large>` finds the nearest deposit without loading distant chunks.
- **Seismic survey.** A 3×3×3 survey station, geophones and a 2×2×2 Focused Seismic Station.
  Wide and detailed surveys visualize echoes as a live 3D point cloud; the focused station
  produces a digital depth report for a 4×4 column without mining blocks or dropping a core.
- **Datapacks and presets.** Deposit rules, world settings presets and drill mining recipes
  (including required fluids and conditions) are data-driven JSON.

### Industrial mining, drills and upgrades

- **Four built-in drills** mine the ore beneath and around them while leaving deposit
  blocks in place until their reserve is empty.
- **Drill manufacturing.** Craft the starter burner drill at a crafting table, then assemble
  the other drills from pixel-art components at a two-block assembly table with visible
  assembly phases and JEI/EMI recipes.
- **Upgrade modules.** Speed, efficiency and productivity modules can be installed in the
  electric drills; effects add together per type, with Factorio-inspired numbers.

| Drill | Body | Mining area | Speed, ore/s | Mines like | Power | Productivity |
|---|---|---|---:|---|---|---:|
| Burner | 2×2 | 2×2 | 0.15 | stone pickaxe | solid fuel | — |
| Electric | 3×3 | 5×5 | 0.40 | iron pickaxe | 100 FE/t, 48,000 FE buffer | — |
| Advanced | 5×5 | 13×13 | 0.75 | diamond pickaxe | 360 FE/t, 96,000 FE buffer | +20% |
| Ultimate | 7×7 | 19×19 | 2.00 | netherite pickaxe | 960 FE/t, 192,000 FE buffer | +45% |

A drill scans 9 blocks down and works its area as a funnel spreading from the center.
Productivity works as in Factorio: the bar fills with every cycle and, once full, yields a
free copy of the cycle's output without touching the deposit reserve. Advanced and Ultimate
drills have two tanks (10,000 and 20,000 mB) and side fluid ports for recipes that consume a
fluid. Output goes to an adjacent inventory or drops in front of the drill.

[Detailed machine balance](docs/en/machine-balance.md).

### Custom drills with KubeJS

KubeJS 7.2 lets pack authors define new drills as data profiles; Java coding is not needed.
A profile configures body size, coordinate-specific and face-specific ports, colors/artwork,
collision geometry, GUI layout and JEI page layout. Built-in profiles and old saves remain
compatible.

- **Unified components and direct upgrades.** Head/tip and module slot types share one
  component descriptor with limits, requirements, incompatibilities, recipe-level/height/
  dimension conditions, stackable effects and prioritized model/texture/animation/bone
  overrides. Components can also be applied directly to a placed drill; the dropped kit keeps
  those upgrades.
- **Autonomous power.** Besides FE, profiles can run from real fluid tanks (with optional
  output fluid), Create 6 kinetic rotation, Mekanism chemicals, Thaumaturge essentia/aura
  vis, or Modern Industrialization EU. `all` requires every configured source; `any` chooses
  the first valid source in a deterministic order. Power is checked atomically before
  progress or spending, outputs can back-pressure the drill, and fractional consumption
  remainders persist in NBT.
- **Optional mod integrations.** Classes for optional mods load only when the corresponding
  mod is installed. Documented, tested integrations include KubeJS, Create kinetic drives,
  Mekanism chemicals, Thaumaturge/KubeThaum essentia and aura, Modern Industrialization
  steam/diesel fluids and EU, and Ender IO / KubeJS EnderIO conduits through standard
  NeoForge capabilities. Typed sources do not create free conversion between FE, EU,
  chemicals, essentia or vis.

See [custom drills with KubeJS](docs/en/kubejs-drill-designer.md) and
[components, power and optional integrations](docs/en/custom-drill-power-and-components.md).
Runnable example profiles, addon recipes and optional conduit examples are in
[examples/kubejs/custom-drills](examples/kubejs/custom-drills/README.md).

## Compatibility and dependencies

**Required over Minecraft 1.21.1:**

- NeoForge 21.1.235 or newer (Java 21)
- [GeckoLib](https://modrinth.com/mod/geckolib) 4.9.2 or newer for drill and station models

Everything below is optional. Integrations are isolated and activate only when the matching
mod is installed; none is required to start or play the mod.

- **KubeJS 7.2:** custom drill profiles, component/direct upgrades, fluid and kinetic power,
  typed power ports, GUI/JEI layouts and example server scripts. Base drills and modules do
  not require KubeJS.
- **Create 6:** a real kinetic port joins Create shaft networks and applies the configured
  RPM curve and stress load. Without Create, kinetic kits are rejected and refunded.
- **Mekanism 10.7 + KubeJS Mekanism (optional recipe examples):** chemical input/output ports
  expose Mekanism's real chemical capability for Pressurized Tubes and filter by chemical ID
  or tag. Gases/chemicals remain distinct from NeoForge fluids.
- **Thaumaturge 1.1 + KubeThaum:** essentia input/output ports expose Thaumaturge's real
  storage capability and its conduit capability on the configured port face, so Thaumaturge
  tubes can feed the input (active suction) and drain the output (passive release) into jars
  with one-unit, simulated-first transfers. Vis power drains the local aura through its API.
  KubeThaum examples add research and Thaumaturge recipes. Thaumaturge's own dependencies are
  required for it to load.
- **Modern Industrialization 2.5:** steam and diesel are handled as standard NeoForge fluids
  on fluid power ports; the EU port uses Modern Industrialization's real energy interface in
  a separate buffer, with no FE-to-EU conversion.
- **Ender IO 8.2 / KubeJS EnderIO:** all energy, fluid and item ports use standard NeoForge
  capabilities, so Ender IO conduits connect directly. Optional examples register custom
  conduits and Alloy Smelter/Soul Binder recipes.
- **Other optional adapters already in the mod:** JEI/EMI recipe pages and EMI Ores deposit
  generation, Jade block information, map layers for JourneyMap, Xaero's World Map,
  Xaero's Minimap and FTB Chunks, single-unit block interaction for Create, Mekanism's
  Digital Miner and Just Hammers, Sable/Simulated moving structures, and Alex's Caves
  terrain deposits. They load only when those mods are present.

## Configuration and documentation

- **World creation screen → Ore Settings.** Saved in that world's `level.dat`, never carried
  to other worlds. The shared priority template in the mod config applies to new worlds.
- **Mod config** (`config/ores_and_drills-common.toml`): MEDIUM/LARGE spacing, `ignored_ores`,
  mod priority, active preset and small-deposit cave-wall placement.
- [Deposit generation](docs/en/ore-deposits.md): sizes, Vanilla-like mode, `/locate`.
- [Datapacks: deposits and presets](docs/en/ore-deposit-datapacks.md): rule and preset format.
- [Drill mining recipes](docs/en/drill-mining-recipes.md): fluids, conditions, recipe selection.
- [Drill manufacturing](docs/en/drill-assembly.md): components, assembly table and recipes.
- [Drill modules and custom profiles](docs/en/drill-modules-and-profiles.md): upgrades and KubeJS profiles.
- [KubeJS drill designer](docs/en/kubejs-drill-designer.md): GUI, models, ports and fluids.
- [Components, autonomous power and integrations](docs/en/custom-drill-power-and-components.md):
  slot/direct components, fluid/kinetic/typed power, Create, Mekanism, Thaumaturge/KubeThaum,
  Modern Industrialization and Ender IO details and limitations.
- [JEI custom drill pages](docs/en/custom-drill-jei.md): required fields and optional categories.
- [Interface diagnostics](docs/en/interface-diagnostics.md): where to find machine status.
- [Solid-ore textures](docs/en/solid-ore-models.md): supported models and limitations.
- [Machine balance](docs/en/machine-balance.md): speeds, running costs and Sable impacts.
- [Seismic survey](docs/en/seismic-survey.md): equipment, physical model, accuracy, limitations.
- [Development](docs/en/development.md): building, tests and code rules.

Generation changes apply only to new chunks; existing terrain is not rebuilt.

## Development

Requires Java 21.

```powershell
.\gradlew.bat build       # mod: build/libs/ores_and_drills-<version>.jar
.\gradlew.bat test        # unit tests
.\gradlew.bat runClient   # development client
```

```text
src/
├── main/java/dev/
│   ├── OresAndDrillsMod.java   entry point
│   ├── client/                 rendering, screens, deposit map
│   ├── command/                /locate oredeposit
│   ├── compat/                 optional integrations with other mods
│   ├── config/                 config, world settings, presets
│   ├── data/                   data generation
│   ├── drill/                  the four drills and custom profile runtime
│   ├── mixin/                  mixins into Minecraft and other mods
│   ├── network/                network payloads
│   ├── recipe/                 drill mining recipes
│   ├── registry/               block, item and other registrations
│   ├── util/                   shared math
│   └── world/                  blocks, menus, generation, storage
├── main/resources/             mod assets and data
├── main/templates/             neoforge.mods.toml template
├── test/java/                  unit tests, mirroring the main packages
└── gameTest/                   GameTests, enabled with -PcompactGameTests
```

Where new code goes:

- Game content goes into `world`: blocks in `world.block`, block entities in `world.block.entity`,
  items in `world.item`, menus in `world.inventory`. Code for a single drill lives in `drill`.
- Registration happens only in `registry/` classes, never inside game classes.
- Client-only code stays in `client/` so it never reaches a dedicated server.
- Models, blockstates, translations and textures go into `assets/ores_and_drills/`; recipes, loot
  tables, tags and biome modifiers into `data/<namespace>/`.
- Isolated math and config parsing get a unit test in the same package under `src/test/java`.

Tests, code style and generation rules are covered in [docs/en/development.md](docs/en/development.md).
