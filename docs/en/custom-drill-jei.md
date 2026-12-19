# Custom drill pages in JEI

**English** · [Русский](../ru/custom-drill-jei.md)

A KubeJS profile can restyle its own recipe page in the built-in Drill Mining category.
Unless you set `jei.category`, no new category is created. This does not replace the
pages of built-in drills. JEI distinguishes different custom-drill profile IDs even
when they use the same item.

Add a `jei` field to the server-side profile object:

```js
jei: {
  layout: {
    ore: [110, 36],
    result: [145, 36],
    fluid: [70, 8],
    drill: [8, 8],
    notes: [3, 104],
  },
  background: 'mypack:textures/gui/steam_drill_jei.png',
  text_color: '#404040',
  labels: [{ text: 'Steam drill', x: 8, y: 76, width: 140 }],
}
```

- The page is 176×156. Put an optional background of the same size in
  `kubejs/assets/mypack/textures/gui/steam_drill_jei.png` or in a client resource pack.
  A missing texture falls back to the default background.
- `ore`, `result`, `fluid`, `drill` and `notes` are upper-left coordinates. Item slots
  are 16×16, the recipe tank is 14×54, and the notes region is 170×44. Omitted
  positions keep their defaults. Overlap, invalid sizes and out-of-bounds positions
  fall back to the default layout rather than hiding required information.
- The ore, output, compatible drill, required fluid when applicable, required level
  and recipe conditions remain visible. FE usage, profile properties, fluids and
  by-products come from the actual configuration. Hover over the notes area for details.
- Up to six decorative `labels` are allowed. Each uses its configured width and
  is 10 pixels tall. Labels cannot overlap the required areas.

To opt into a separate category, add this to the same object:

```js
category: { id: 'mypack:steam_mining', title: 'Steam mining' },
```

Profiles with that ID share one category and no longer duplicate their recipes in
the built-in category. The JEI ID is `ores_and_drills:custom_drills/mypack/steam_mining`.
JEI registers categories when the client loads recipes. After changing an ID,
reconnect to the world if JEI has not picked it up. The category does not change
mining recipes or the operation of the drill.

To verify, compare a built-in drill and a profile. By default, both should appear
in the built-in category and be searchable by input and output. JEI layout is
independent of the drill's in-game screen. See the [profile designer](kubejs-drill-designer.md).
