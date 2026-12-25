# Custom drill models, collision and effects

**English** · [Русский](VISUALS.ru.md)

This is an example `appearance` block for a 2×2×2 profile. Add it to the
configuration passed to `drill(id, config, craft)` in a KubeJS server script.

```js
appearance: {
  model: 'ores_drills_example:geo/steam_drill.geo.json',
  texture: 'ores_drills_example:textures/block/steam_drill.png',
  animations: 'ores_drills_example:animations/steam_drill.animation.json',
  render_type: 'cutout_mipped',
  work_animation: 'animation.ores_drills_example.work',
  idle_animation: 'animation.ores_drills_example.idle',
  collision: 'model',
  collision_model: 'ores_drills_example:geo/steam_drill.geo.json',
  effects: {
    start_sound: 'minecraft:block.piston.extend',
    work_particle: 'minecraft:smoke',
    stop_sound: 'minecraft:block.piston.contract',
    interval: 16,
  },
},
```

- The example ships an opaque 16×16 PNG at
  `kubejs/assets/ores_drills_example/textures/block/steam_drill.png`. The component
  demo also ships opaque `component_drill_frame.png`, `component_drill_frame_working.png`,
  `component_drill_ember.png`, `component_drill_gear.png` and
  `component_drill_overclock.png`; replace them with your own artwork. Use an opaque
  block-style texture rather than a dark item icon with transparent holes: GeckoLib maps
  the PNG onto the model faces and a mostly transparent icon makes the drill look dark
  and see-through. The profile can set `working_texture` to show a different opaque
  texture while mining, and component `visual.texture` overrides change it visibly as
  components are installed.
- The client loads the visible geometry, texture and motion from
  `kubejs/assets/<namespace>/...`. `work_animation` plays while mining; otherwise
  the idle animation plays if configured. Clients need the resources.
- With `collision: 'model'`, the server reads `collision_model` from
  `kubejs/data/<namespace>/...`, not from client assets. The two example geo
  files use the same shape. You can also pass a Bedrock geometry object directly
  in `collision_geometry`. Use a single geometry, stay within the claimed
  body dimensions and the voxelization budget. The model origin sits at floor
  level, centred in the rectangular body. Players approach the controller's front.
- With `collision: 'solid'`, collision fills the full body even if the artwork
  has gaps. Model collision uses the static pose; it is not recalculated as the
  drill animates. Both modes reserve every cell of the body at placement.
- Set a sound and optional particle type for starting
  (`start_sound`/`start_particle`), working (`work_sound`/`work_particle`),
  stopping (`stop_sound`/`stop_particle`) and breaking
  (`break_sound`/`break_particle`). The `interval` is in ticks and only
  affects repeating work effects.

## Render types

`appearance.render_type` selects the actual render layer for the whole GeckoLib model.
The default is `cutout`, so existing profiles without this field keep their previous look.
A component can override the field through `visual.render_type` using the same field-level
priority rules as texture/model overrides: the highest-priority active component that
specifies `render_type` wins, and removing it restores the next value or the base.

| Value | Render layer (Minecraft 1.21.1 / NeoForge / GeckoLib 4.9.2) | What it does |
|---|---|---|
| `solid` | `RenderType.entitySolid(texture)` | Opaque, no alpha test or blending, back-face culling. Transparent pixels are not cut out; use fully opaque textures. |
| `cutout` (default) | `RenderType.entityCutoutNoCull(texture)` | Hard cutout at alpha 0.1, no blending, double-sided. Matches the historical GeckoLib default. |
| `cutout_mipped` | `NeoForgeRenderTypes.getEntityCutoutMipped(texture)` (`rendertype_entity_smooth_cutout` with a mipmapped texture) | Hard cutout at alpha 0.1, no blending, back-face culling, mipmapped texture. Thin cutout edges can fade at distance; this needs Mipmap Levels above 0 in video settings to have an effect. |
| `translucent` | `RenderType.entityTranslucent(texture)` | Alpha blending, upload sorting, double-sided. Pixels below alpha 0.1 are still discarded by the vanilla shader; pixels at or above 0.1 blend using texture alpha. |

- One mode applies to the entire model and its working texture; GeckoLib does not
  expose a per-bone layer. Pixels with texture alpha below 0.1 are discarded in
  `cutout`, `cutout_mipped` and `translucent`; `solid` ignores alpha.
- Translucent models are uploaded in the translucent layer after opaque geometry, so
  the world behind them is visible through semi-transparent panes. Overlapping
  semi-transparent faces inside one GeckoLib model can still sort imperfectly; split
  the artwork into non-overlapping surfaces where possible.
- `render_type` is validated while profiles load. Unknown values, non-strings and a
  base `appearance.render_type` without `model` and `texture` reject the profile; an
  invalid component value rejects the component definition. The selected mode is
  included in block-entity synchronization (`ResolvedVisual.RenderType`) and component
  resolution, so installing, removing, `/reload` and loading a saved drill update it
  on clients.
- This setting changes rendering only. Collision and selection hitboxes still come
  from `collision` / `collision_model`. Body cells never occlude neighboring floor,
  wall or ceiling faces, even when the GeckoLib body is hidden, cut out or translucent.

Base profile and component override example (also in `ores_and_drills:render_type_demo`,
with the `render_type_*.png` textures):

```js
appearance: {
  model: 'ores_drills_example:geo/steam_drill.geo.json',
  texture: 'ores_drills_example:textures/block/render_type_cutout.png',
  render_type: 'cutout_mipped',
  collision: 'solid',
},
components: {
  glass_head: {
    item: 'minecraft:amethyst_shard', slot: 'head', max_installed: 1,
    visual: {
      priority: 10,
      render_type: 'translucent',
      texture: 'ores_drills_example:textures/block/render_type_translucent.png',
    },
  },
},
```

The example ships `render_type_solid.png` (opaque), `render_type_cutout.png`
(hard transparent panes) and `render_type_translucent.png` (semi-transparent cyan
panes) so each mode is visible in a test world: `solid` hides the background,
`cutout` removes the panes, and `translucent` blends the background through them.

## Check in a test world

Place the machine facing all four directions and check actual gaps, ports
and the work animation. An empty-looking cell is still reserved by the body.
After changing the physical model, replace machines already placed in the world.
See the [profile designer](../../../docs/en/kubejs-drill-designer.md).
