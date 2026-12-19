# Drill manufacturing

**English** · [Русский](../ru/drill-assembly.md)

The assembly table manufactures electric drills and geophysical instruments. Existing machines keep their dimensions, models, ports and placement rules.

| Equipment | Manufacture | Main components |
|---|---|---|
| Burner drill | Crafting table | Frame, mechanical drive, drill head, furnace and iron; no electrical materials. |
| Electric I | Assembly table, 10 s | Two frames, one motor, two drill heads, six copper ingots and two redstone. |
| Electric II | Assembly table, 20 s | Five frames, two motors, two reinforced heads, a fluid manifold, precision control and eight iron ingots. |
| Electric III | Assembly table, 32 s | Ten frames, four motors, four reinforced heads, two manifolds, three controls and three netherite ingots. |
| Wide seismic station | Assembly table, 12 s | Three frames, one motor, copper, redstone, two amethyst shards and a comparator. |
| Focused seismic station | Assembly table, 17 s | Three frames, two motors, precision control, four amethyst shards and three glass blocks. No drill head. |

See [Machine balance](machine-balance.md) for running costs, rates and compatibility.

Make the frame, mechanical drive and ordinary head at a crafting table. Make the assembly table
from a frame, iron and planks. The table makes motors, diamond-tipped heads, fluid manifolds
and precision controls as intermediate assemblies. Advanced machines reuse these components;
none of the recipes consume a previously built drill. No additional energy infrastructure is
needed to operate this manual assembly fixture.

Use the assembly table, not a regular crafting table, for all nine electric drill modules and
both survey upgrades (seismic upgrade module and cave analyzer). Standard drill modules take 5,
7.5 and 10 seconds at tiers I, II and III. A seismic upgrade takes 7 seconds and a cave analyzer
takes 8 seconds. Tier I modules use basic materials. Tier II consumes its Tier I module and precision control; Tier III consumes its Tier II module and a dedicated component. Select the module in the table's scrollable recipe list or look it up
under drill assembly in JEI or EMI.

The table occupies **two adjacent blocks (2 × 1 × 1)**. Placement reserves both cells and spends
one item. Both halves open the same inventory; breaking either removes the whole table and drops
one table item plus its contents. Pistons cannot separate the halves. The visual model is split at
the block boundary so both chunks render their own geometry.

Common materials use NeoForge `c:` convention tags: iron/copper/gold/netherite ingots,
iron nuggets, redstone dust, diamond/quartz gems and colorless glass blocks.
Wood uses `minecraft:planks`. Vanilla functional parts, such as pistons and comparators,
remain explicit ingredients. Every required tag has vanilla entries through NeoForge.

Iron rod: two vertically arranged iron ingots produce two rods. The drill head uses three ingots and two rods (`c:rods/iron`).

## Operating the table

1. Right-click the table and choose a blueprint by clicking its icon in the left column. Scroll the three visible slots with the top/bottom arrows or the mouse wheel. Block results are listed first, followed by component items.
2. Put the indicated counts into the ingredient slots. Empty fixtures show cycling ghost ingredients at 40% opacity;
   hover for the ingredient name and required count. Shift-click sends items to matching fixtures.
3. Leave unused fixtures empty and clear space in the output slot. Press **Assemble**.
4. The frame, installation and alignment/test phases appear in the interface. Actual components
   and then the resulting machine also appear on the worktop.
5. Take the finished output. Each button press produces one batch.

The empty output slot also shows a translucent result preview. Actual inserted materials and
the finished output render at full opacity; names and required counts remain readable.

Closing the interface does not stop assembly. Unloading the chunk or restarting the server
preserves progress and contents. Cancelling, selecting another blueprint or changing any inventory
slot stops the batch without spending its inputs. Breaking the table drops its inventory separately
from the table itself. Completion validates and consumes the ingredients on the server exactly once.
JEI and EMI both show the assembly recipes, counts, duration and table workstation.

The screen uses vanilla container styling: a light-gray beveled frame, recessed slots,
native Minecraft buttons and a filling progress arrow. Required counts,
ingredient tooltips and the three-part progress bar remain available. The recipe selector is integrated into the left side of the 196 × 215 panel. The editable texture source is
[`drill_assembly.png`](../../src/main/resources/assets/ores_and_drills/textures/gui/drill_assembly.png).

## Datapack recipes

Assembly recipes use `ores_and_drills:drill_assembly`. `parts` is an ordered list of 1–6
counted ingredients; list entry zero belongs in fixture 1. Counts must be 1–64, and the
duration must be 20–12000 ticks. The result must fit in one normal item stack.

```json
{
  "type": "ores_and_drills:drill_assembly",
  "parts": [
    {"ingredient": {"item": "ores_and_drills:mechanical_drive"}, "count": 1},
    {"ingredient": {"tag": "c:ingots/copper"}, "count": 8},
    {"ingredient": {"tag": "c:ingots/iron"}, "count": 4},
    {"ingredient": {"tag": "c:dusts/redstone"}, "count": 2}
  ],
  "result": {"id": "ores_and_drills:electric_motor", "count": 1},
  "duration": 120
}
```

Recipes and their vanilla recipe-book unlocks are generated by `AssemblyRecipeProvider`.
Run `gradlew.bat runData` after changing the production chain and include the changed JSON files.
The focused station uses the assembly recipe type and retains the legacy recipe ID `ores_and_drills:exploration_drill`.
This changes crafting progression in existing worlds, without converting placed machines or saves.
This feature does not change world generation or the format of existing drill block entities.
An old single-block assembly table expands automatically into the free cell to its right, preserving
its inventory, progress and front orientation. If that cell is occupied, the old table waits without
overwriting anything; clear the cell or break and replace the table. Its save data now records width 2.

## Art sources and checks

The runtime model is defined in [assembly table model](../../src/main/resources/assets/ores_and_drills/models/block/drill_assembly_table.json).
Its 29 cuboids follow the [Minecraft Style Guide](https://www.blockbench.net/wiki/guides/minecraft-style-guide/):
simple geometry, deliberate pixel clusters and one texture pixel per model unit.
The 128 × 128 table atlas is painted in Aseprite against its actual per-face UV islands.
Blockbench MCP `check_model` reports zero UV, missing-texture or coplanar issues.

All seven components are **flat 16 × 16 item sprites**, painted in Aseprite with a consistent
top-left light source, cold blue-gray steel, orange copper and 6–13 colors per item.
The current sprites follow the user's latest seven-component reference: frontal mechanical forms,
an ink-navy 1px contour, separate steel gears, copper windings and a green control board.
They use `minecraft:item/generated`; the old component geometry and atlases have been removed.
During assembly the supplied components lie flat on the worktop. The repository contains [runtime item sprites](../../src/main/resources/assets/ores_and_drills/textures/item).

Verification: `gradlew.bat spotlessApply spotlessCheck build runGameTestServer -PcompactGameTests
--console=plain`. `AssemblyGameTests` covers recipe availability and tags, JSON/network round trips,
counted consumption, single-batch concurrency, cancellation, blocked output, persistence, placement
in four directions, shared menus, blocked second cells, creative drops, cross-chunk cleanup and legacy expansion.

## Adding and removing recipes

KubeJS 7.2 can create this recipe type with `event.recipes.ores_and_drills.drill_assembly`
and remove individual recipes by ID with `event.remove`. Datapacks add a new ID, override an
existing ID, or filter a recipe from a lower-priority pack through `pack.mcmeta`.
See [working examples and pack priority notes (Russian)](../assembly-recipes.ru.md).
