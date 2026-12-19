# Custom drill models, collision and effects

**English** · [Русский](VISUALS.ru.md)

This is an example `appearance` block for a 2×2×2 profile. Add it to the
configuration passed to `drill(id, config, craft)` in a KubeJS server script.

```js
appearance: {
  model: 'ores_drills_example:geo/steam_drill.geo.json',
  texture: 'ores_drills_example:textures/block/steam_drill.png',
  animations: 'ores_drills_example:animations/steam_drill.animation.json',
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

- Supply your own PNG at `kubejs/assets/ores_drills_example/textures/block/steam_drill.png`.
  If an older example points to `drill_frame_side.png`, update the path; that PNG is no longer bundled.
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

## Check in a test world

Place the machine facing all four directions and check actual gaps, ports
and the work animation. An empty-looking cell is still reserved by the body.
After changing the physical model, replace machines already placed in the world.
See the [profile designer](../../../docs/en/kubejs-drill-designer.md).
