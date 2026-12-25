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
      texture: 'ores_drills_example:textures/block/steam_drill.png',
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

  // Unified components: one head (tip) slot and two module slots. Head/tip and module
  // definitions can also be applied directly as permanent upgrades (mode: 'apply').
  drill('ores_and_drills:component_demo', {
    name: 'Component drill',
    width: 2, depth: 2, height: 2,
    scan_depth: 9, mining_margin: 1, cycle_ticks: 40,
    tool_tier: 'iron', recipe_level: 2, productivity_percent: 0,
    energy_capacity: 32000, energy_per_tick: 30,
    ports: {
      power: { type: 'energy_in', side: 'back', x: 0, y: 0, z: 1 },
      cargo: { type: 'items_out', side: 'front', x: 1, y: 0, z: 0, slots: 3 },
    },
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
        visual: {
          priority: 20,
          texture: 'ores_drills_example:textures/block/component_drill_gear.png',
          animation_speed: 1.25,
        },
        tooltip: 'Gear module: -10% FE/t',
      },
      yield_module: {
        item: 'minecraft:gold_ingot', slot: 'module', max_installed: 1,
        requires: ['gear_module'], incompatible: ['coolant_core'],
        effects: { speed: -5, productivity: 10 },
        tooltip: 'Yield module: +10% productivity (needs Gear module)',
      },
      coolant_core: {
        item: 'minecraft:copper_ingot', mode: 'apply', max_installed: 1,
        incompatible: ['gear_module'], effects: { energy: -15 },
        tooltip: 'Coolant core: -15% FE/t',
      },
      overclock_core: {
        item: 'minecraft:redstone', mode: 'apply', max_installed: 2,
        effects: { speed: 7, energy: 8 },
        conditions: { dimensions: ['minecraft:overworld'], min_y: -64, max_y: 120 },
        visual: {
          priority: 30,
          texture: 'ores_drills_example:textures/block/component_drill_overclock.png',
        },
        tooltip: 'Overclock core: +7% speed, +8% FE/t (twice max)',
      },
    },
    appearance: {
      collision: 'solid',
      model: 'ores_drills_example:geo/steam_drill.geo.json',
      texture: 'ores_drills_example:textures/block/component_drill_frame.png',
      working_texture: 'ores_drills_example:textures/block/component_drill_frame_working.png',
      animations: 'ores_drills_example:animations/steam_drill.animation.json',
      work_animation: 'animation.ores_drills_example.work',
      idle_animation: 'animation.ores_drills_example.idle',
    },
  }, {
    pattern: ['D D', 'FHF', ' A '],
    key: {
      D: { item: 'minecraft:diamond' },
      F: { item: 'ores_and_drills:drill_frame' },
      H: { item: 'ores_and_drills:drill_head' },
      A: { item: 'minecraft:amethyst_shard' },
    },
    unlock: 'ores_and_drills:drill_head',
  })

  // Render types: appearance.render_type applies to the whole GeckoLib model and
  // visual.render_type can override it per component. Alpha blending works only
  // with translucent; solid ignores alpha, cutout/cutout_mipped discard alpha < 0.1.
  drill('ores_and_drills:render_type_demo', {
    name: 'Render type drill',
    width: 2, depth: 2, height: 2, scan_depth: 9, mining_margin: 1,
    cycle_ticks: 40, tool_tier: 'iron', recipe_level: 2, productivity_percent: 0,
    energy_capacity: 32000, energy_per_tick: 30,
    ports: {
      power: { type: 'energy_in', side: 'back', x: 0, y: 0, z: 1 },
      cargo: { type: 'items_out', side: 'front', x: 1, y: 0, z: 0, slots: 3 },
    },
    component_slots: { head: 1 },
    components: {
      solid_head: {
        item: 'minecraft:diamond', slot: 'head', max_installed: 1,
        visual: {
          priority: 10, render_type: 'solid',
          texture: 'ores_drills_example:textures/block/render_type_solid.png',
        },
        tooltip: 'Solid head: opaque, no alpha cutout',
      },
      cutout_head: {
        item: 'minecraft:emerald', slot: 'head', max_installed: 1,
        visual: {
          priority: 10, render_type: 'cutout',
          texture: 'ores_drills_example:textures/block/render_type_cutout.png',
        },
        tooltip: 'Cutout head: discard alpha < 0.1',
      },
      translucent_head: {
        item: 'minecraft:amethyst_shard', slot: 'head', max_installed: 1,
        visual: {
          priority: 10, render_type: 'translucent',
          texture: 'ores_drills_example:textures/block/render_type_translucent.png',
        },
        tooltip: 'Translucent head: sorted alpha blending',
      },
      mipped_head: {
        item: 'minecraft:iron_ingot', slot: 'head', max_installed: 1,
        visual: {
          priority: 10, render_type: 'cutout_mipped',
          texture: 'ores_drills_example:textures/block/render_type_cutout.png',
        },
        tooltip: 'Mipped head: mipmapped cutout',
      },
    },
    appearance: {
      collision: 'solid',
      render_type: 'cutout_mipped',
      model: 'ores_drills_example:geo/steam_drill.geo.json',
      texture: 'ores_drills_example:textures/block/render_type_cutout.png',
    },
  }, {
    pattern: [' G ', 'FHF', ' R '],
    key: {
      G: { item: 'minecraft:glass' },
      F: { item: 'ores_and_drills:drill_frame' },
      H: { item: 'ores_and_drills:drill_head' },
      R: { item: 'minecraft:redstone' },
    },
    unlock: 'ores_and_drills:drill_head',
  })

  // Fluid power is independent from mining-recipe fluids. ANY tries sources in order;
  // ALL requires and validates every listed tank and output before spending anything.
  drill('ores_and_drills:fluid_power_demo', {
    name: 'Lava tap drill',
    width: 2, depth: 2, height: 2,
    scan_depth: 9, mining_margin: 1, cycle_ticks: 30,
    tool_tier: 'iron', recipe_level: 2, productivity_percent: 0,
    energy_capacity: 0, energy_per_tick: 0,
    ports: {
      fuel_a: { type: 'fluid_in', side: 'back', x: 0, y: 0, z: 1, capacity: 4000, filter: 'minecraft:lava' },
      fuel_b: { type: 'fluid_in', side: 'left', x: 0, y: 0, z: 1, capacity: 4000, filter: 'ores_and_drills:example_steam' },
      exhaust: { type: 'fluid_out', side: 'right', x: 1, y: 0, z: 1, capacity: 2000, filter: 'minecraft:water' },
      cargo: { type: 'items_out', side: 'front', x: 1, y: 0, z: 0, slots: 3 },
    },
    component_slots: { module: 2 },
    components: {
      fuel_saver: {
        item: 'minecraft:gold_nugget', slot: 'module', max_installed: 1,
        effects: { fuel: -25 }, tooltip: 'Fuel saver: -25% fluid power use',
      },
    },
    power: {
      mode: 'any', fe: false,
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
    },
  }, {
    pattern: [' L ', 'FHF', ' M '],
    key: {
      L: { item: 'minecraft:lava_bucket' },
      F: { item: 'ores_and_drills:drill_frame' },
      H: { item: 'ores_and_drills:drill_head' },
      M: { item: 'ores_and_drills:fluid_manifold' },
    },
    unlock: 'ores_and_drills:fluid_manifold',
  })

  // Optional Create 6 kinetic drive. The port cell must be a non-origin body cell on
  // the chosen face; speed scales between min_rpm and nominal_rpm; stress uses load_su.
  if (Platform.isLoaded('create')) {
    drill('ores_and_drills:kinetic_demo', {
      name: 'Waterwheel drill',
      width: 2, depth: 2, height: 2,
      scan_depth: 9, mining_margin: 1, cycle_ticks: 40,
      tool_tier: 'iron', recipe_level: 2, productivity_percent: 0,
      energy_capacity: 0, energy_per_tick: 0,
      ports: {
        cargo: { type: 'items_out', side: 'front', x: 1, y: 0, z: 0, slots: 3 },
      },
      power: {
        mode: 'all', fe: false,
        kinetic: {
          side: 'top', x: 0, y: 1, z: 0,
          min_rpm: 16, nominal_rpm: 64, min_speed_percent: 25,
          speed_curve: [{ rpm: 16, percent: 25 }, { rpm: 32, percent: 60 }, { rpm: 64, percent: 100 }],
          load_su: 8, shaft_length_px: 12,
        },
      },
    }, {
      pattern: [' S ', 'FHF', ' M '],
      key: {
        S: { item: 'create:shaft' },
        F: { item: 'ores_and_drills:drill_frame' },
        H: { item: 'ores_and_drills:drill_head' },
        M: { item: 'ores_and_drills:mechanical_drive' },
      },
      unlock: 'ores_and_drills:mechanical_drive',
    })
  }

  // Optional typed power profiles. They only exist when the matching mod is installed.
  if (Platform.isLoaded('mekanism')) {
    drill('ores_and_drills:chemical_demo', {
      name: 'Chlorine chemical drill',
      width: 1, depth: 1, height: 2,
      scan_depth: 9, mining_margin: 1, cycle_ticks: 30,
      tool_tier: 'iron', recipe_level: 2, productivity_percent: 0,
      energy_capacity: 0, energy_per_tick: 0,
      ports: {
        chem: { type: 'chemical_in', side: 'back', x: 0, y: 0, z: 0, capacity: 4000, filter: '#mekanism:gaseous' },
        exhaust: { type: 'chemical_out', side: 'left', x: 0, y: 0, z: 0, capacity: 1000 },
        cargo: { type: 'items_out', side: 'front', x: 0, y: 0, z: 0, slots: 3 },
      },
      power: {
        mode: 'all', fe: false,
        sources: [{
          id: 'chlorine', type: 'chemical', tank: 'chem', chemical: 'mekanism:chlorine',
          amount: 2, unit: 'tick', minimum: 10,
          output: { tank: 'exhaust', chemical: 'mekanism:hydrogen_chloride', amount: 1 },
        }],
      },
    })
  }

  // essentia_demo: Thaumaturge tubes connect to the configured back (essentia_in, filter
  // thaumaturge:ignis) and left (essentia_out) port faces. Put a jar under each tube.
  if (Platform.isLoaded('thaumaturge')) {
    drill('ores_and_drills:essentia_demo', {
      name: 'Ignis essentia drill',
      width: 1, depth: 1, height: 2,
      scan_depth: 9, mining_margin: 1, cycle_ticks: 30,
      tool_tier: 'iron', recipe_level: 2, productivity_percent: 0,
      energy_capacity: 0, energy_per_tick: 0,
      ports: {
        essentia: { type: 'essentia_in', side: 'back', x: 0, y: 0, z: 0, capacity: 64, filter: 'thaumaturge:ignis' },
        exhaust: { type: 'essentia_out', side: 'left', x: 0, y: 0, z: 0, capacity: 16 },
        cargo: { type: 'items_out', side: 'front', x: 0, y: 0, z: 0, slots: 3 },
      },
      power: {
        mode: 'all', fe: false,
        sources: [{
          id: 'ignis', type: 'essentia', tank: 'essentia', essentia: 'thaumaturge:ignis',
          amount: 2, unit: 'cycle', minimum: 4,
          output: { tank: 'exhaust', aspect: 'thaumaturge:ignis', amount: 1 },
        }],
      },
    })
    drill('ores_and_drills:vis_demo', {
      name: 'Ambient vis drill',
      width: 1, depth: 1, height: 2,
      scan_depth: 9, mining_margin: 1, cycle_ticks: 30,
      tool_tier: 'iron', recipe_level: 2, productivity_percent: 0,
      energy_capacity: 0, energy_per_tick: 0,
      ports: {
        cargo: { type: 'items_out', side: 'front', x: 0, y: 0, z: 0, slots: 3 },
      },
      power: {
        mode: 'all', fe: false,
        sources: [{ id: 'ambient', type: 'vis', amount: 0.5, unit: 'cycle', minimum: 1 }],
      },
    })
  }

  if (Platform.isLoaded('modern_industrialization')) {
    drill('ores_and_drills:mi_eu_demo', {
      name: 'LV EU drill',
      width: 1, depth: 1, height: 2,
      scan_depth: 9, mining_margin: 1, cycle_ticks: 30,
      tool_tier: 'iron', recipe_level: 2, productivity_percent: 0,
      energy_capacity: 0, energy_per_tick: 0,
      ports: {
        eu: { type: 'mi_energy_in', side: 'back', x: 0, y: 0, z: 0, capacity: 100000 },
        cargo: { type: 'items_out', side: 'front', x: 0, y: 0, z: 0, slots: 3 },
      },
      power: {
        mode: 'all', fe: false,
        sources: [{ id: 'lv', type: 'mi_eu', tank: 'eu', amount: 64, unit: 'tick', minimum: 64 }],
      },
    })
    drill('ores_and_drills:mi_fluids_demo', {
      name: 'MI steam or diesel drill',
      width: 2, depth: 2, height: 2,
      scan_depth: 9, mining_margin: 1, cycle_ticks: 30,
      tool_tier: 'iron', recipe_level: 2, productivity_percent: 0,
      energy_capacity: 0, energy_per_tick: 0,
      ports: {
        steam: { type: 'fluid_in', side: 'back', x: 0, y: 0, z: 1, capacity: 4000, filter: 'modern_industrialization:steam' },
        diesel: { type: 'fluid_in', side: 'left', x: 0, y: 0, z: 1, capacity: 2000, filter: 'modern_industrialization:diesel' },
        cargo: { type: 'items_out', side: 'front', x: 1, y: 0, z: 0, slots: 3 },
      },
      power: {
        mode: 'any', fe: false,
        fluids: [
          { tank: 'steam', fluid: 'modern_industrialization:steam', amount: 16, unit: 'tick', minimum: 32 },
          { tank: 'diesel', fluid: 'modern_industrialization:diesel', amount: 2, unit: 'tick', minimum: 4 },
        ],
      },
    })
  }

})
