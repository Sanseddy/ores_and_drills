// Optional addon examples for Ores and Drills custom profiles.
// Every block is guarded with Platform.isLoaded so this file is safe without these mods.
// Install as kubejs/server_scripts/ores_and_drills_addon_examples.js and run /reload.

if (Platform.isLoaded('enderio')) {
  EnderIOEvents.conduits(event => {
    event.registerEnergyConduit('ore_flux_conduit', 'Ore Flux Conduit', 4096)
    event.registerFluidConduit('ore_fluid_conduit', 'Ore Fluid Conduit', 500)
    event.registerItemConduit('ore_item_conduit', 'Ore Item Conduit', 16, 5)
    if (Platform.isLoaded('mekanism')) {
      event.registerChemicalConduit('ore_chemical_conduit', 'Ore Chemical Conduit', 2000)
    }
  })
}

if (Platform.isLoaded('kubethaum')) {
  ThaumaturgeEvents.research(event => {
    event.create('ores_and_drills:drill_metallurgy')
      .category('thaumaturge:alchemy')
      .title('Drill Metallurgy')
      .icon('ores_and_drills:precision_control')
      .position(8, 6)
      .stage(stage => {
        stage.text('Bring one iron ingot to study drill alloys.')
        stage.obtain('minecraft:iron_ingot', 1)
      })
      .stage(stage => {
        stage.text('You can now inscribe a crucible recipe that supports drill parts.')
        stage.recipe('ores_and_drills:thaumaturge_crucible_example')
      })
  })
}

ServerEvents.recipes(event => {
  if (Platform.isLoaded('enderio')) {
    event.recipes.enderio
      .alloy_smelting(
        'ores_and_drills:precision_control',
        ['minecraft:iron_ingot', 'minecraft:redstone'],
        3000,
        1.0
      )
      .id('ores_and_drills:enderio_alloy_example')
    event.recipes.enderio
      .soul_binding(
        'ores_and_drills:mechanical_drive',
        'ores_and_drills:precision_control',
        5000,
        2
      )
      .entityType('minecraft:zombie')
      .id('ores_and_drills:enderio_soul_binding_example')
  }

  if (Platform.isLoaded('mekanism')) {
    // Chemical stack strings use "<amount>x <chemical-id>".
    event.recipes.mekanism
      .chemical_infusing(
        '1000x mekanism:hydrogen_chloride',
        '500x mekanism:hydrogen',
        '500x mekanism:chlorine'
      )
      .id('ores_and_drills:mekanism_infusing_example')
    event.recipes.mekanism
      .crushing('2x minecraft:redstone', 'minecraft:redstone_block')
      .id('ores_and_drills:mekanism_crushing_example')
  }

  if (Platform.isLoaded('thaumaturge') && Platform.isLoaded('kubethaum')) {
    event.recipes.thaumaturge
      .crucible(
        'minecraft:gold_ingot',
        'minecraft:iron_ingot',
        { 'thaumaturge:ignis': 4 }
      )
      .id('ores_and_drills:thaumaturge_crucible_example')
      .research('thaumaturge:metallurgy')
    event.recipes.thaumaturge
      .infusion(
        'ores_and_drills:precision_control',
        'minecraft:gold_ingot',
        ['minecraft:redstone', 'minecraft:amethyst_shard'],
        { 'thaumaturge:ignis': 8, 'thaumaturge:ordo': 4 }
      )
      .instability(2)
      .id('ores_and_drills:thaumaturge_infusion_example')
  }

  if (Platform.isLoaded('modern_industrialization')) {
    event.recipes.modern_industrialization.assembler(8, 100)
      .itemIn('2x minecraft:iron_ingot')
      .itemIn('1x minecraft:redstone')
      .itemOut('ores_and_drills:precision_control')
      .id('ores_and_drills:mi_assembler_example')
  }
})
