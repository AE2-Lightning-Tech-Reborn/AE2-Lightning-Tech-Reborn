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
            if (arc.last !== null && (arc.last.matched !== null || arc.last.last !== undefined ||
                arc.last.testIngredients !== undefined || arc.last.convertIngredients !== undefined ||
                arc.last.hits.length !== 1)) throw Error('Invalid oscillation history')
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

ArcEvents.onTick('ae2lt:arc_heat', state => {
    if (!state || state.mode === 'clear') return null
    state.heat += 2
    return state
})

ArcEvents.onCommit('ae2lt:arc_idle', (state, arc) => {
    if (arc.matched !== null || arc.hits.length !== 0 || state.heat !== 20) throw Error('Idle clock')
    return { state: { idle: true } }
})

ArcEvents.onCommit('ae2lt:arc_unmatched', (state, arc) => {
    if (arc.matched !== false || state.mode !== 'short') throw Error('Unexpected fallback')
    return {}
})

ArcEvents.onCommit('ae2lt:arc_decision', (state, arc, block) => {
    if (!arc.matched || arc.testIngredients(['minecraft:iron_ingot']).length !== 0) throw Error('Reservation')
    if (state === null) return { state: null }
    switch (state.mode) {
        case 'reject': return false
        case 'error': throw Error('Test callback error')
        case 'undefined': return
        case 'reset': return null
        case 'finish': return { next: null }
        case 'skip': return { next: 'quench', consume: false }
        case 'jumpNoDiamond':
        case 'jump': return { next: 'quench' }
        case 'invalid': return { next: 'undeclared' }
        case 'replace': block.set('minecraft:obsidian'); return {}
        case 'badOutput': return { output: 'minecraft:glass' }
        case 'output': return { next: null, output: 'minecraft:glass' }
        case 'convert':
        case 'convertReset':
            if (!arc.convertIngredients([['minecraft:diamond'], ['minecraft:emerald']], 'x')) throw Error('Convert')
            if (state.mode === 'convertReset') return null
            return { next: 'repair', consume: false }
        default: return {}
    }
})

ServerEvents.recipes(event => {
    let commits = 0
    event.recipes.ae2lt.arc('minecraft:polished_deepslate')
        .onTick((state, arc) => {
            if (state === null) commits = 0
            return { heat: (state ? state.heat : 0) + 2, commits: commits, previous: arc.last !== null,
                hits: arc.hits.length, oldHits: arc.last === null ? 0 : arc.last.hits.length }
        })
        .onCommit(() => {
            commits++
            return false
        })
    event.recipes.ae2lt.arc('minecraft:smooth_basalt')
        .onTick(state => (state || 0) + 1)
        .onCommit(() => null)
})

ArcEvents.onCommit('ae2lt:arc_history', (state, arc) => {
    if (state === null && arc.matched === false && arc.last === null) return { state: 1 }
    if (state === 1 && arc.matched === null && arc.last.matched === false) return { state: 2 }
    if (state === 2 && arc.matched === true && arc.last === null) return { state: 3 }
    throw Error('Unexpected arc history')
})

ServerEvents.recipes(event => {
    event.recipes.ae2lt.arc('minecraft:chiseled_polished_blackstone')
        .onCommit((state, arc) => {
            const ingredients = ['minecraft:iron_ingot', 'minecraft:gold_ingot']
            const rows = [ingredients, ['minecraft:emerald', 'minecraft:diamond']]
            const axes = arc.testIngredients(ingredients)
            if (axes.length === 1 && axes[0] === 'all') {
                if (arc.convertIngredients(rows, 'x')) throw Error('Cross-axis borrowing')
                if (!arc.convertIngredients(rows, 'all')) throw Error('Missing union')
            } else if (axes.length === 2 && axes[0] === 'x' && axes[1] === 'z') {
                if (!arc.convertIngredients(rows, 'z')) throw Error('Missing Z')
            } else throw Error('Unexpected axes ' + axes)
            return false
        })
})

ServerEvents.recipes(event => {
    event.recipes.ae2lt.arc('minecraft:chiseled_deepslate')
        .onCommit((state, arc, block) => {
            const sink = block.level.getCapability(oscillationEnergy, block.pos.above(), Direction.DOWN)
            if (!sink || !arc.convertIngredients([['minecraft:iron_ingot'], []], 'x')) return false
            sink.receiveEnergy(250, false)
            return null
        })
    event.recipes.ae2lt.arc('minecraft:gilded_blackstone')
        .onCommit((state, arc, block) => {
            block.level.removeBlock(block.pos.west(), false)
            block.level.removeBlock(block.pos.east(), false)
            block.level.removeBlock(block.pos, false)
            block.explode({ strength: 0.25, mode: 'tnt' })
            return null
        })
})

ArcEvents.onTick('ae2lt:arc_clock', (state, arc) => {
    if (state === null && arc.last !== null) throw Error('Stale history at start')
    return state === null ? 1 : state + 1
})
ArcEvents.onCommit('ae2lt:arc_clock', (state, arc, block) => {
    if (state !== 3 || !arc.last || !arc.last.matched) throw Error('Round did not start cleanly')
    const sink = block.level.getCapability(oscillationEnergy, block.pos.above(), Direction.DOWN)
    if (sink) sink.receiveEnergy(250, false)
    return {}
})

ServerEvents.recipes(event => {
    event.recipes.ae2lt.arc('minecraft:chiseled_tuff')
        .onCommit(() => ({ output: 'minecraft:stone' }))
    event.recipes.ae2lt.arc('minecraft:waxed_weathered_cut_copper')
        .onCommit(() => ({ output: 'minecraft:waxed_cut_copper' }))
    event.recipes.ae2lt.arc('minecraft:chiseled_tuff_bricks')
        .no_factory()
        .factory({ inputs: ['minecraft:clay'], outputs: ['minecraft:iron_block'] })
        .onCommit(() => false)
})
