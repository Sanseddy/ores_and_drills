// KubeJS 7.2 / Minecraft 1.21.1 / NeoForge.
// Install as kubejs/server_scripts/ores_and_drills_custom_drills.js, then run /reload.
// Copy a drill(...) call and give it a unique namespace:path to add another machine.
// Block coordinates start at 0,0,0 at the controller: x right, y up, z back.
// Ports can be a side name (default center) or { side, x, y, z } on the chosen face.
// Recipe level and tool tier filter the same mining recipes used by regular drills.

ServerEvents.generateData('after_mods', event => {
  const seen = new Set()

  function drill(id, config, craft) {
    if (!/^[a-z0-9_.-]+:[a-z0-9_][a-z0-9_./-]*$/.test(id) || id.includes('..') || id.endsWith('/')) {
      throw new Error('Invalid custom drill ID: ' + id)
    }
    if (seen.has(id)) {
      throw new Error('Duplicate custom drill ID: ' + id)
    }
    seen.add(id)
    const parts = id.split(':')
    event.json(parts[0] + ':custom_drills/' + parts[1] + '.json', config)
    if (craft) {
      const recipePath = 'configured_drills/' + parts[1]
      const recipeId = parts[0] + ':' + recipePath
      event.json(parts[0] + ':recipe/' + recipePath + '.json', {
        type: 'minecraft:crafting_shaped',
        category: 'misc',
        pattern: craft.pattern,
        key: craft.key,
        result: {
          id: 'ores_and_drills:custom_drill',
          count: 1,
          components: {
            'minecraft:custom_data': { OresAndDrillsProfile: id },
            'minecraft:custom_name': JSON.stringify({ text: config.name || id, italic: false }),
          },
        },
      })
      if (craft.unlock) {
        event.json(parts[0] + ':advancement/recipes/misc/' + recipePath + '.json', {
          parent: 'minecraft:recipes/root',
          criteria: {
            has_part: { trigger: 'minecraft:inventory_changed', conditions: { items: [{ items: craft.unlock }] } },
            has_recipe: { trigger: 'minecraft:recipe_unlocked', conditions: { recipe: recipeId } },
          },
          requirements: [['has_part', 'has_recipe']],
          rewards: { recipes: [recipeId] },
        })
      }
    }
  }

  drill('ores_and_drills:compact', {
    scan_depth: 9,
    tool_tier: 'iron',
    recipe_level: 2,
    productivity_percent: 0,
    name: 'Compact drill',
    width: 2,
    depth: 2,
    height: 2,
    mining_margin: 1,
    cycle_ticks: 60,
    energy_capacity: 32000,
    energy_per_tick: 60,
    fluid_capacity: 0,
    ports: { energy: 'back', items: 'front' },
  }, {
    pattern: ['IRI', 'FHF', 'ICI'],
    key: {
      I: { item: 'minecraft:iron_ingot' },
      R: { item: 'minecraft:redstone' },
      F: { item: 'ores_and_drills:drill_frame' },
      H: { item: 'ores_and_drills:drill_head' },
      C: { item: 'ores_and_drills:precision_control' },
    },
    unlock: 'ores_and_drills:drill_head',
  })

  drill('ores_and_drills:wide', {
    scan_depth: 9,
    tool_tier: 'diamond',
    recipe_level: 3,
    productivity_percent: 20,
    name: 'Wide assay drill',
    width: 5,
    depth: 3,
    height: 2,
    mining_margin: 2,
    cycle_ticks: 35,
    energy_capacity: 64000,
    energy_per_tick: 160,
    fluid_capacity: 8000,
    ports: {
      energy: { side: 'back', x: 2, y: 0, z: 2 },
      fluid:  { side: 'left', x: 0, y: 0, z: 1 },
      items:  { side: 'front', x: 2, y: 0, z: 0 },
    },
  }, {
    pattern: ['IRI', 'FMF', 'CHC'],
    key: {
      I: { item: 'minecraft:iron_ingot' },
      R: { item: 'minecraft:redstone' },
      F: { item: 'ores_and_drills:drill_frame' },
      M: { item: 'ores_and_drills:fluid_manifold' },
      H: { item: 'ores_and_drills:reinforced_drill_head' },
      C: { item: 'ores_and_drills:electric_motor' },
    },
    unlock: 'ores_and_drills:reinforced_drill_head',
  })

  // The startup script defines the demo steam as a normal NeoForge fluid.
  // Change these IDs to the real steam fluid and its pipes in your pack.
  const steam = 'ores_and_drills:example_steam'
  drill('ores_and_drills:steam_demo', {
    name: 'Steam drill',
    width: 2, depth: 2, height: 2,
    scan_depth: 10, mining_margin: 1, cycle_ticks: 40,
    tool_tier: 'iron', recipe_level: 2, productivity_percent: 0,
    energy_capacity: 0, energy_per_tick: 0,
    ports: {
      steam: { type: 'fluid_in', side: 'back', x: 1, y: 0, z: 1, capacity: 4000, filter: steam },
      condensate: { type: 'fluid_out', side: 'left', x: 0, y: 0, z: 1, capacity: 3000, filter: 'minecraft:water' },
      ore: { type: 'items_out', side: 'front', x: 1, y: 0, z: 0, slots: 3 },
      spare: { type: 'items_out', side: 'right', x: 1, y: 0, z: 1, slots: 3 },
    },
    resources: [{ tank: 'steam', fluid: steam, amount: 250, unit: 'cycle', minimum: 500 }],
    byproducts: [{ tank: 'condensate', fluid: 'minecraft:water', amount: 150 }],
    modules: {
      slots: 2, allow: ['speed', 'minecraft:amethyst_shard'],
      effects: { 'minecraft:amethyst_shard': { speed: 15, energy: 0, productivity: 0 } },
    },
    redstone: { mode: 'ignore', comparator: 'progress' },
    conditions: {
      dimensions: ['minecraft:overworld'],
      min_y: -64, max_y: 120,
      depth_rates: [{ min_depth: 5, max_depth: 10, speed_percent: 75 }],
    },
    appearance: {
      collision: 'model', collision_model: 'ores_drills_example:geo/steam_drill.geo.json',
      model: 'ores_drills_example:geo/steam_drill.geo.json',
      texture: 'ores_and_drills:textures/item/drill_frame_side.png',
      animations: 'ores_drills_example:animations/steam_drill.animation.json',
      work_animation: 'animation.ores_drills_example.work',
      idle_animation: 'animation.ores_drills_example.idle',
      effects: {
        start_sound: 'minecraft:block.piston.extend', stop_sound: 'minecraft:block.piston.contract',
        work_particle: 'minecraft:cloud', interval: 12,
      },
    },
    gui: {
      width: 176, height: 194, title: 'Steam drill / condensate',
      inventory_x: 8, inventory_y: 112,
      status_text: { mining: 'Extracting ore', fluid: 'Add steam', byproduct: 'Drain condensate' },
      slots: [
        { kind: 'output', index: 0, x: 144, y: 40 },
        { kind: 'preview', index: 0, x: 120, y: 40 },
        { kind: 'module', index: 0, x: 120, y: 69 },
        { kind: 'module', index: 1, x: 144, y: 69 },
      ],
      widgets: [
        { kind: 'label', binding: 'status', text: '{status}', x: 8, y: 18, width: 158 },
        { kind: 'bar', binding: 'progress', tooltip: 'Cycle: {percent}', x: 8, y: 31, width: 154, height: 5, color: 4763488 },
        { kind: 'label', text: 'Steam input', x: 8, y: 43, width: 100 },
        { kind: 'tank', binding: 'steam', tooltip: '{fluid}: {value}/{max} mB', x: 8, y: 54, width: 90, height: 8, direction: 'right' },
        { kind: 'label', text: 'Condensate', x: 8, y: 67, width: 100 },
        { kind: 'tank', binding: 'condensate', tooltip: '{fluid}: {value}/{max} mB', x: 8, y: 80, width: 90, height: 8, direction: 'right' },
      ],
    },
    jei: { layout: { ore: [103, 18], result: [145, 18], fluid: [71, 13], drill: [8, 18], notes: [3, 104] } },
  }, {
    pattern: [' S ', 'FHF', ' M '],
    key: {
      S: { item: 'minecraft:copper_block' },
      F: { item: 'ores_and_drills:drill_frame' },
      H: { item: 'ores_and_drills:drill_head' },
      M: { item: 'ores_and_drills:fluid_manifold' },
    },
    unlock: 'ores_and_drills:fluid_manifold',
  })

})
