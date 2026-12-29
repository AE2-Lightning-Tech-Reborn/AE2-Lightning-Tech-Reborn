---
navigation:
  parent: arc-processing/arc-index.md
  title: Core Physics & Routing
  position: 20
  icon: ae2lt:arc_high_resistance_lattice
item_ids:
  - ae2lt:arc_insulator
  - ae2lt:arc_high_resistance_lattice
  - ae2lt:arc_sequencer
---

# Core Physics & Routing

World Arc Processing is fully deterministic and governed by **4 physical rules**.

## 1. Global Arc Tick

All arc circuits evaluate synchronously on a single global clock advancing once every **`10 gt` (`0.5s` = `5` redstone ticks)** by default.

<ItemLink id="ae2lt:arc_sequencer" /> provides a compact redstone clock locked to this global Arc Tick:
* Click the mode button to switch between **Always On**, **Cycle** and **Pulse Cycle**. Both cycle modes share the same `2–16` step pattern. Enable output faces independently.
* **Cycle** holds the signal for each selected step. **Pulse Cycle** emits strength 15 for `1 gt` (one game tick) at the start of each selected step. Adjacent selected steps give separate pulses without cutting the previous step short.
* A directly connected breaker or deflector sees the pulse on that Arc Tick. A repeater at minimum delay stretches the pulse to `2 gt` but also delays it by `2 gt`, too late for that Arc Tick.
* The **amber frame** marks the live global Arc Tick cursor so multiple sequencers remain synchronized without drift.

<RecipeFor id="ae2lt:arc_sequencer" />

## 2. Cold Ignition vs. Sustained Arcing

* **Cold ignition** applies if the circuit did not fire on the previous beat. An ordinary electrode allows up to two cold cells.
* **Sustained arcing** lets a circuit that fired on the previous beat switch to an open branch with more than two cold cells.

Ionized cells do not count as cold. Arc afterglow lasts one beat. The permanent field of a <ItemLink id="ae2lt:phase_core_block" /> covers the core and the six cells that share a face with it. **Arc Prisms, Firmament Arc Cores and High-Resistance Lattices** leave no afterglow and are unaffected by the field.

Pistons cannot move devices, insulators, lattices, products or scorched blocks. Moving a blank clears its progress. A formed Phase Crystal closes its branch. A new Firmament Arc Core starts reflecting on the next beat.

**Transparent blocks count as air.** Ordinary blocks that do not fully occlude the view, such as glass and panes, count toward length, cold gap, resistance and energy cost just like air. The same applies to cells containing AE2 cables, Formation Planes or Annihilation Planes. The block in front of a plane is evaluated separately, so blanks and products retain their own behavior.

**Foreign obstructions** stop the entire discharger. Opaque blocks such as stone, fluids (including waterlogged blocks), pistons and piston heads on any candidate path prevent firing even if another path is open. Unlike AE2 cables, high-voltage arc conductors also obstruct the arc. Clear the obstruction to restart cold. Insulators, insulating products, scorched blocks and powered breakers close only their own branches.

<RecipeFor id="ae2lt:arc_insulator" />

## 3. Resistance Routing & Energy Budget

Each beat, the discharger traces the available paths and picks the lowest total resistance. Only the path from a breakdown electrode bypasses the cold gap limit. Turning the beam does not change a deflector's resistance.

Arrows show how ionization changes each value.

| Cell Type | Resistance `R` | Cold Cells |
| --- | :---: | :---: |
| Air, transparent blocks, AE2 cables and planes, deflectors, T2–T5 blanks | 2 → 1 | 1 → 0 |
| T1 <ItemLink id="ae2lt:ionized_alloy_blank" /> | 2 → 1 | 0 |
| T1 Ionized Alloy Block | 1 | 1 → 0 |
| T3 Phase Core Block | 1 | 0 |
| 45° Arc Prism, T4 Firmament Arc Core | **2** | **1** |
| <ItemLink id="ae2lt:arc_high_resistance_lattice" /> | **6** | **1** |

* Each fired path costs one energy per block, including lattices and deflectors.
* **Tie-Firing & All-or-Nothing Budget**: Paths tied for lowest total resistance fire **simultaneously** and sum their energy costs. If the combined cost exceeds peak power (default `24/t`) or stored energy, the entire tied group extinguishes rather than firing partially. High-Resistance Lattices can create controlled resistance gradients to prevent unintended ties.

<RecipeFor id="ae2lt:arc_high_resistance_lattice" />

## 4. Length Tiers & Surge Pulse (`1–4` Ticks)

The arc must reach the negative electrode within 32 steps from the positive electrode. Arc length `L` counts the blocks between the electrodes, including turns and excluding both endpoints. The maximum length is 31 blocks.

| Length Range | Tier | Role |
| :---: | --- | --- |
| `1–2` blocks | **Ignition Gap** | Satisfies cold ignition to establish a sustained circuit |
| `4–8` blocks | **Warm Arc** | Forms T1; sole valid preheat range for T4 and T5 |
| `≥ 12` blocks | **High-Energy Long Arc** | Required for T2, T3, and final lock-in of T4 and T5 |

**Surge Pulse**:
* The tick a circuit ignites from cold is tick `0`; the following **ticks `1–4`** form the Surge Pulse window (rendered thicker with a bright white core, HUD `Surge X/4`).
* From tick `5` onward, the arc settles into a slim **steady** beam without surge properties.
* To trigger a new Surge Pulse, extinguish the circuit for at least `1` Arc Tick before re-igniting.
