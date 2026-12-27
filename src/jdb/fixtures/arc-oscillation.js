StartupEvents.registry('block', event => {
    event.create('kubejs:oscillation_core')
        .displayName('震荡核心')
        .texture('minecraft:block/redstone_block')
        .hardness(4)
        .blockEntity(entity => {
            entity.energyStorage('rf', ['up', 'down', 'north', 'south', 'west', 'east'], 480000, 0, 0, 0)
            entity.serverTicking()
        })
    event.create('kubejs:arc_receiver')
        .texture('minecraft:block/copper_block')
        .blockEntity(entity => {
            entity.energyStorage('rf', ['up', 'down', 'north', 'south', 'west', 'east'], 480000, 250, 0, 0)
        })
})
