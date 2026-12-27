ArcEvents.onCommit('ae2lt:arc_repair', (state, arc, block) => {
    if (!arc.matched || !block.level) throw Error('Missing block or match')
    return { next: 'repair' }
})

ServerEvents.recipes(event => {
    event.recipes.ae2lt.arc('minecraft:polished_andesite')
        .no_factory()
        .onTick((state, arc) => {
            if (arc.matched !== null || arc.hits.length === 0) throw Error('Invalid tick')
            return { ticks: (state ? state.ticks : 0) + 1, commits: state ? state.commits : 0,
                previous: arc.last === null ? 0 : arc.last.hits[0].length }
        })
        .onCommit((state, arc, block) => {
            if (!block.level || arc.matched !== null) throw Error('Invalid commit')
            if (state.ticks >= 31) return { output: 'minecraft:diamond_block' }
            state.commits++
            return { state: state }
        })
    event.recipes.ae2lt.arc('minecraft:polished_diorite')
        .factory({inputs: ['minecraft:polished_diorite', 'minecraft:iron_ingot', 'minecraft:diamond'],
            outputs: ['minecraft:gold_ingot', 'minecraft:diamond'], energy: 240000, highVoltage: 1})
        .factory({inputs: ['minecraft:polished_diorite', '2x minecraft:iron_ingot'],
            outputs: ['minecraft:copper_ingot'], highVoltage: 2})
        .onCommit((state, arc) => {
            const inputs = ['minecraft:iron_ingot']
            const axis = arc.testIngredients(inputs)[0]
            if (axis) arc.convertIngredients([inputs, ['minecraft:gold_ingot']], axis)
            return false
        })
})

const oscillationEnergy = Java.loadClass(
    'net.neoforged.neoforge.capabilities.Capabilities$EnergyStorage'
).BLOCK
const coreId = 'kubejs:oscillation_core'
const pattern = [6, 12, 6, 12]
const outputPerFace = 1000

ServerEvents.recipes(event => {
    event.recipes.ae2lt.arc(coreId)
        .no_factory()
        .onCommit((state, arc, block) => {
            const step = arc.last === null ? 0 : (state ?? 0)
            if (arc.hits.length !== 1 || arc.hits[0].length !== pattern[step]) {
                return { state: null }
            }
            if (step + 1 < pattern.length) return { state: step + 1 }

            const storage = block.entity?.attachments.get('rf')
            if (!storage) return false
            storage.addEnergy(240000, false)
            return { state: null }
        })
})

BlockEvents.blockEntityTick(coreId, event => {
    const block = event.block
    const core = block.entity
    const storage = core?.attachments.get('rf')
    if (!storage) return

    const push = face => {
        const offer = Math.min(outputPerFace, storage.getEnergyStored())
        if (offer <= 0) return
        const pos = block.pos.relative(face)
        if (!block.level.isLoaded(pos)) return
        const target = block.level.getCapability(oscillationEnergy, pos, face.getOpposite())
        if (!target || !target.canReceive() || target === storage) return
        const accepted = Math.max(0, Math.min(offer, target.receiveEnergy(offer, false)))
        if (accepted > 0) {
            storage.setEnergyStored(storage.getEnergyStored() - accepted)
            core.setChanged()
        }
    }
    for (let i = 0; i < 6; i++) push(Direction.VALUES[i])
})

ArcEvents.onCommit('ae2lt:arc_tnt', (state, arc, block) => {
    if (arc.matched !== false || !block.level.removeBlock(block.pos, false)) return {}
    block.explode({ strength: 1, mode: 'tnt' })
    return null
})
