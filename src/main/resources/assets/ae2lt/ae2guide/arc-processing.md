---
navigation:
  parent: index.md
  title: World Arc Processing
  position: 25
  icon: ae2lt:arc_discharger
item_ids:
  - ae2lt:arc_discharger
  - ae2lt:arc_conductor
  - ae2lt:arc_positive_electrode
  - ae2lt:arc_negative_electrode
  - ae2lt:arc_insulator
  - ae2lt:arc_prism
  - ae2lt:arc_high_resistance_lattice
  - ae2lt:arc_sequencer
  - ae2lt:arc_analyzer
  - ae2lt:programmable_arc_electrode
  - ae2lt:arc_deflector
  - ae2lt:instant_discharge_matrix
  - ae2lt:ionized_alloy_blank
  - ae2lt:ionized_alloy_block
  - ae2lt:phase_crystal_blank
  - ae2lt:phase_crystal_block
  - ae2lt:phase_core_blank
  - ae2lt:phase_core_block
  - ae2lt:resonant_blank
  - ae2lt:resonant_core_block
  - ae2lt:scorched_resonant_blank
  - ae2lt:celestial_blank
  - ae2lt:celestial_singularity_core_block
  - ae2lt:scorched_celestial_blank
---

# World Arc Processing

<ItemGrid>
  <ItemIcon id="ae2lt:arc_discharger" />
  <ItemIcon id="ae2lt:arc_conductor" />
  <ItemIcon id="ae2lt:arc_positive_electrode" />
  <ItemIcon id="ae2lt:arc_negative_electrode" />
  <ItemIcon id="ae2lt:arc_insulator" />
  <ItemIcon id="ae2lt:arc_prism" />
  <ItemIcon id="ae2lt:arc_high_resistance_lattice" />
  <ItemIcon id="ae2lt:arc_sequencer" />
  <ItemIcon id="ae2lt:arc_analyzer" />
  <ItemIcon id="ae2lt:programmable_arc_electrode" />
  <ItemIcon id="ae2lt:arc_deflector" />
  <ItemIcon id="ae2lt:instant_discharge_matrix" />
</ItemGrid>

World Arc Processing exposes high-voltage arcs directly in 3D Minecraft space — no opaque multiblock casing, no black-box progress bars. Materials transform based purely on the **actual arc discharge events** passing through them, and formed products immediately rewrite the circuit topology on the next Arc Tick (`10 gt = 0.5s` by default).

## Three Physical Laws

1. **Ignition & Arcing**: A cold circuit can jump at most **2 cold air blocks** (`coldGap ≤ 2`). Ionized cells (hit on the previous arc tick), <ItemLink id="ae2lt:phase_core_block" /> catalyst aura cells, and <ItemLink id="ae2lt:ionized_alloy_blank" /> do **not** count as cold air. Once ignited, a sustained arc can jump any open path length.
2. **Lowest Resistance Wins · 1 Block = 1 Energy**: Every Arc Tick, each circuit picks the open path with highest routing priority (<ItemLink id="ae2lt:arc_deflector" /> `= 1 > normal = 0`), then **lowest total resistance `R`** (`cold = 2`, `ionized / T1 alloy / T3 core = 1`, <ItemLink id="ae2lt:arc_high_resistance_lattice" /> `= 6`). Base path energy is always **1 per block** (High-Resistance Lattice adds **0** extra energy; only an active Arc Deflector adds `+4`). Exact ties fire together and pay together — if the group exceeds peak power or stored energy, the whole group extinguishes cleanly.
3. **Three Length Tiers & Surge Pulse**:
   - **Ignition Gap**: `1–2` blocks
   - **Warm Arc**: `4–8` blocks
   - **High-Energy Long Arc**: `≥12` blocks
   - **Surge Pulse**: Arc Ticks `1–4` right after ignition render thicker with a bright white core (`⚡Surge X/4`). From tick `5` onward, the arc settles into a slim steady beam.

## Five-Tier Orthogonal Progression

<ItemGrid>
  <ItemIcon id="ae2lt:ionized_alloy_blank" />
  <ItemIcon id="ae2lt:ionized_alloy_block" />
  <ItemIcon id="ae2lt:phase_crystal_blank" />
  <ItemIcon id="ae2lt:phase_crystal_block" />
  <ItemIcon id="ae2lt:phase_core_blank" />
  <ItemIcon id="ae2lt:phase_core_block" />
  <ItemIcon id="ae2lt:resonant_blank" />
  <ItemIcon id="ae2lt:resonant_core_block" />
  <ItemIcon id="ae2lt:scorched_resonant_blank" />
  <ItemIcon id="ae2lt:celestial_blank" />
  <ItemIcon id="ae2lt:celestial_singularity_core_block" />
  <ItemIcon id="ae2lt:scorched_celestial_blank" />
</ItemGrid>

| Tier | Material | Formation Condition | Topological Feedback (Next Arc Tick) |
| :---: | --- | --- | --- |
| **T1** | <ItemLink id="ae2lt:ionized_alloy_block" /> | Warm arc or longer (`L ≥ 4`); <ItemLink id="ae2lt:ionized_alloy_blank" /> is `0` cold gap for static direct burn | **Conductor Bridge (`R = 1`)** — conducts 6-adjacent power to weld circuits shut |
| **T2** | <ItemLink id="ae2lt:phase_crystal_block" /> | **Surge Pulse (`1–4`)** + Long Arc (`L ≥ 12`) | **Absolute Insulator** — seals its branch so the arc hops to the next row |
| **T3** | <ItemLink id="ae2lt:phase_core_block" /> | **2 orthogonal axes** simultaneous Long Arc (`L ≥ 12`) | **Permanent Ionizing Catalyst** — self + 6 neighbors permanently `R = 1, cold = 0` |
| **T4** | <ItemLink id="ae2lt:resonant_core_block" /> | 2 ticks single-axis Warm Arc (`4–8`, hold `2` ticks) → single-axis Long Arc (`L ≥ 12`) | **Phase Prism** — polarizes along lock axis (`X→/`, `Z→\`, `Y→X↗`) |
| **T5** | <ItemLink id="ae2lt:celestial_singularity_core_block" /> | 2 ticks single-axis Warm Arc (`4–8`, hold `2` ticks) → **3D 3-axis** Long Arc (`L ≥ 12`, simultaneous or stepped within hold window) | **Singularity Insulator** — apex 3D optical product |

> **Scorched Waste & 100% Annealing**: Hitting an unpreheated <ItemLink id="ae2lt:resonant_blank" /> or <ItemLink id="ae2lt:celestial_blank" /> with `L ≥ 12` or multiple axes turns it into an insulating <ItemLink id="ae2lt:scorched_resonant_blank" /> / <ItemLink id="ae2lt:scorched_celestial_blank" /> that stalls the line. Mine or annihilate it with <ItemLink id="ae2:annihilation_plane" /> and smelt/blast it to recover **100%** of the original blank.

## Three Starter Copy-Ready Blueprints

### 1. Zero-Redstone T1 Direct Burn & Weld Gate
- Connect an <ItemLink id="ae2lt:arc_discharger" /> via <ItemLink id="ae2lt:arc_conductor" /> to an <ItemLink id="ae2lt:arc_positive_electrode" /> and <ItemLink id="ae2lt:arc_negative_electrode" /> facing each other across **4 empty blocks**.
- Place **2+ <ItemLink id="ae2lt:ionized_alloy_blank" />** inside the 4-block gap (`coldGap ≤ 2`). Power the discharger (or set to **Single Pulse** and press a button) to fire immediately and forge your first <ItemLink id="ae2lt:ionized_alloy_block" />!
- Place a T1 blank between two separate conductive buses to weld Circuit B closed automatically on the next Arc Tick.

### 2. Three-Row Auto-Insulating T2 Crystal Line
- Build one `2`-block ignition gap with a sticky piston + <ItemLink id="ae2lt:arc_insulator" /> driven by an <ItemLink id="ae2lt:arc_sequencer" /> (close on beat 1+).
- Add three parallel `L = 12` branches containing <ItemLink id="ae2lt:phase_crystal_blank" /> with `0 / 1 / 2` <ItemLink id="ae2lt:arc_high_resistance_lattice" /> (`R = 24 / 28 / 32`, all costing `12` energy!).
- Beat 0 ignites on the 2-block gap; beats 1, 2, 3 fire in Surge Pulse sequentially as each formed <ItemLink id="ae2lt:phase_crystal_block" /> insulates its own row!

### 3. Single-Arc P-Loop T3 Phase Core (Zero Extra Power)
- Use three `45°` <ItemLink id="ae2lt:arc_prism" /> (`/`, `\`) in a P-shaped loop so one `L ≥ 12` arc crosses a <ItemLink id="ae2lt:phase_core_blank" /> horizontally (`X`), bounces around three prisms, and crosses the **same cell** perpendicularly (`Z`) in the same Arc Tick!
- Single arcs may orthogonally self-intersect while coaxial re-entry is safely blocked.

## Survival Tools & High-Tier Devices

- <ItemLink id="ae2lt:arc_analyzer" />: Craft alongside your first Discharger. Hold to see holographic rays, blocked red points, and exact delta hints (`L=11, 1 short of 12`). Right-click a Discharger/Conductor to lock; Shift+Right-click to watch up to 4 circuits; Right-click an <ItemLink id="ae2lt:arc_prism" /> to rotate it (Shift+Right-click an Electrode with an empty hand to rotate).
- <ItemLink id="ae2lt:arc_sequencer" />: Compact redstone clock synced to global Arc Ticks (`2–16` steps, per-face output).
- **AE2 Plane Permeability**: AE2 cables, <ItemLink id="ae2:formation_plane" />, and <ItemLink id="ae2:annihilation_plane" /> let arcs pass cleanly (`R = 2`), unlocking 6-face T5 automation.
- **High-Tier Devices** (material-heavy convenience, same physical laws):
  - <ItemLink id="ae2lt:programmable_arc_electrode" />: Built-in cycle schedule without pistons; still obeys wiring, SHORT protection, and `coldGap ≤ 2`.
  - <ItemLink id="ae2lt:instant_discharge_matrix" />: Adds `+48/t` peak power and `+80` energy capacity per connected block (does not increase charge rate).
  - <ItemLink id="ae2lt:arc_deflector" />: Active cycles grant top routing priority (`priority = 1`) at `+4` extra energy per block traversed (cannot bypass `coldGap ≤ 2`).
