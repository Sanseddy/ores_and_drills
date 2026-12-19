// Ores & Drills - Assembly Table, Minecraft 1.21.1 / KubeJS 7.2.
ServerEvents.recipes(event => {
    // Remove one built-in Assembly Table recipe by its full recipe ID.
    event.remove({id: 'ores_and_drills:efficiency_module_1'})

    // Output, ordered counted parts, duration in ticks. 20 ticks = 1 second.
    event.recipes.ores_and_drills.drill_assembly(
        '2x ores_and_drills:iron_rod',
        ['3x minecraft:iron_ingot', '2x #c:ingots/copper'],
        80
    ).id('kubejs:assembly/iron_rod_alt')
})
