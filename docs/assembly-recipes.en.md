# Assembly Table recipes

**English** · [Русский](assembly-recipes.ru.md)

For Ores and Drills on Minecraft 1.21.1 / NeoForge. Both methods add recipes
to the Assembly Table itself, not just the recipe viewer. Data packs do not require KubeJS.

## KubeJS 7.2

Copy [the example script](../examples/kubejs/assembly-recipes/kubejs/server_scripts/assembly_recipes.js)
into your pack's `kubejs/server_scripts/`. Replace the IDs as needed and run
`/reload`. On a server, you need permission to run that command.

```js
ServerEvents.recipes(event => {
    event.remove({id: 'ores_and_drills:efficiency_module_1'})

    event.recipes.ores_and_drills.drill_assembly(
        '2x ores_and_drills:iron_rod',
        ['3x minecraft:iron_ingot', '2x #c:ingots/copper'],
        80
    ).id('kubejs:assembly/iron_rod_alt')
})
```

The arguments are the output, the ordered list of slot ingredients and the
duration in ticks. Ingredients can be item IDs or `#namespace:tag` tags.
Remove recipes by **recipe ID**, not by output ID: the motor's recipe ID is
`ores_and_drills:assembly/electric_motor`, but its item ID is `ores_and_drills:electric_motor`.
To remove all recipes for this table only, call
`event.remove({type: 'ores_and_drills:drill_assembly'})` **before** adding your recipes.

## Data pack

Copy the [example data pack](../examples/datapacks/assembly-recipes/) with its
`pack.mcmeta` into `saves/<world>/datapacks/` or the server world's `datapacks/`
directory. Enable it and run `/reload`. If the table was open, close and reopen it.

To add a recipe, create `data/<your_namespace>/recipe/<name>.json`:

```json
{
  "type": "ores_and_drills:drill_assembly",
  "parts": [
    {"ingredient": {"tag": "c:ingots/copper"}, "count": 3},
    {"ingredient": {"item": "minecraft:iron_ingot"}}
  ],
  "result": {"id": "ores_and_drills:iron_rod", "count": 2},
  "duration": 80
}
```

To remove a built-in recipe, filter its path in the higher-priority pack's
`pack.mcmeta`. For `ores_and_drills:speed_module_1`, the namespace is
`ores_and_drills` and the path is `recipe/speed_module_1.json`. The filter
uses regular expressions:

```json
{
  "pack": {"pack_format": 48, "description": "Custom Assembly Table recipes"},
  "filter": {
    "block": [
      {"namespace": "ores_and_drills", "path": "^recipe/speed_module_1\\.json$"}
    ]
  }
}
```

To replace the recipe, provide a complete JSON at
`data/ores_and_drills/recipe/speed_module_1.json`. A filter does not hide recipes
from its own or higher-priority packs. The KubeJS and data pack examples remove
different recipes and can be used together. Give each new recipe a unique ID.

## Limits

- Use 1–6 ingredients, in slot order.
- A component may request 1–64 items, up to that item's maximum stack size.
  Omitting its `count` means 1.
- Duration is 20–12,000 ticks. At 20 TPS, 80 ticks is 4 seconds.
- The output must fit in one stack.
- In KubeJS, remove the original recipe before adding a replacement.
- Keep a data pack in its own folder or ZIP; do not copy it into the mod's files.

## Troubleshooting overrides

If `/reload` does not change the result, check the recipe ID and data pack
priority, then reopen the table. Removing one recipe leaves other recipes
with the same output in place. The table remembers the selected recipe ID;
sorting the list does not change it.

[Player guide](en/drill-assembly.md) · [Mining recipes](en/drill-mining-recipes.md)
