---
navigation:
  parent: index.md
  title: World Arc Processing
  position: 25
  icon: ae2lt:arc_discharger
---

# World Arc Processing

World Arc Processing exposes high-voltage arcs directly in 3D Minecraft space — no opaque multiblock casing, no black-box progress bars. Materials transform based purely on the **actual arc discharge events** passing through them, and formed products immediately rewrite the circuit topology on the next Arc Tick (`10 gt = 0.5s` by default).

## Three Physical Laws

1. **Ignition & Arcing**: A cold circuit can jump at most **2 cold air blocks** (`coldGap ≤ 2`). Ionized cells (hit on the previous arc tick), **T3 Phase Core** catalyst aura cells, and **T1 Ionized Alloy Blanks** do **not** count as cold air. Once ignited, a sustained arc can jump any open path length.
2. **Lowest Resistance Wins · 1 Block = 1 Energy**: Every Arc Tick, each circuit picks the open path with highest routing priority (`Arc Deflector = 1 > normal = 0`), then **lowest total resistance `R`** (`cold = 2`, `ionized / T1 alloy / T3 core = 1`, `High-Resistance Lattice = 6`). Base path energy is always **1 per block** (High-Resistance Lattice adds **0** extra energy; only an active Arc Deflector adds `+4`). Exact ties fire together and pay together — if the group exceeds peak power or stored energy, the whole group extinguishes cleanly.
3. **Three Length Tiers & Surge Pulse**:
   - **Ignition Gap**: `1–2` blocks
   - **Warm Arc**: `4–8` blocks
   - **High-Energy Long Arc**: `≥12` blocks
   - **Surge Pulse**: Arc Ticks `1–4` right after ignition render thicker with a bright white core (`⚡Surge X/4`). From tick `5` onward, the arc settles into a slim steady beam.

## Five-Tier Orthogonal Progression

| Tier | Material | Formation Condition | Topological Feedback (Next Arc Tick) |
| :---: | --- | --- | --- |
| **T1** | **Ionized Alloy** | Warm arc or longer (`L ≥ 4`); blank is `0` cold gap for static direct burn | **Conductor Bridge (`R = 1`)** — conducts 6-adjacent power to weld circuits shut |
| **T2** | **Phase Crystal** | **Surge Pulse (`1–4`)** + Long Arc (`L ≥ 12`) | **Absolute Insulator** — seals its branch so the arc hops to the next row |
| **T3** | **Phase Core** | **2 orthogonal axes** simultaneous Long Arc (`L ≥ 12`) | **Permanent Ionizing Catalyst** — self + 6 neighbors permanently `R = 1, cold = 0` |
| **T4** | **Resonant Core** | 2 ticks single-axis Warm Arc (`4–8`, hold `2` ticks) → single-axis Long Arc (`L ≥ 12`) | **Phase Prism** — polarizes along lock axis (`X→/`, `Z→\`, `Y→X↗`) |
| **T5** | **Celestial Singularity Core** | 2 ticks single-axis Warm Arc (`4–8`, hold `2` ticks) → **3D 3-axis** Long Arc (`L ≥ 12`, simultaneous or stepped within hold window) | **Singularity Insulator** — apex 3D optical product |

> **Scorched Waste & 100% Annealing**: Hitting an unpreheated T4/T5 blank with `L ≥ 12` or multiple axes turns it into an insulating **Scorched Blank** that stalls the line. Mine or annihilate it and smelt/blast it to recover **100%** of the original blank.

## Three Starter Copy-Ready Blueprints

### 1. Zero-Redstone T1 Direct Burn & Weld Gate
- Connect an **Arc Discharger** via **High-Voltage Conductors** to a Positive and Negative Electrode facing each other across **4 empty blocks**.
- Place **2+ Ionized Alloy Blanks** inside the 4-block gap (`coldGap ≤ 2`). Power the discharger (or set to **Single Pulse** and press a button) to fire immediately and forge your first T1 Ionized Alloys!
- Place a T1 blank between two separate conductive buses to weld Circuit B closed automatically on the next Arc Tick.

### 2. Three-Row Auto-Insulating T2 Crystal Line
- Build one `2`-block ignition gap with a sticky piston + **Arc Insulator** driven by an **Arc Sequencer** (close on beat 1+).
- Add three parallel `L = 12` branches containing **Phase Crystal Blanks** with `0 / 1 / 2` **High-Resistance Lattices** (`R = 24 / 28 / 32`, all costing `12` energy!).
- Beat 0 ignites on the 2-block gap; beats 1, 2, 3 fire in Surge Pulse sequentially as each formed T2 Crystal insulates its own row!

### 3. Single-Arc P-Loop T3 Phase Core (Zero Extra Power)
- Use three `45°` **Arc Prisms** (`/`, `\`) in a P-shaped loop so one `L ≥ 12` arc crosses a **Phase Core Blank** horizontally (`X`), bounces around three prisms, and crosses the **same cell** perpendicularly (`Z`) in the same Arc Tick!
- Single arcs may orthogonally self-intersect while coaxial re-entry is safely blocked.

## Survival Tools & High-Tier Devices

- **Arc Analyzer**: Craft alongside your first Discharger. Hold to see holographic rays, blocked red points, and exact delta hints (`L=11, 1 short of 12`). Right-click a Discharger/Conductor to lock; Shift+Right-click to watch up to 4 circuits; Right-click a Prism or Electrode to rotate it.
- **Arc Sequencer**: Compact redstone clock synced to global Arc Ticks (`2–16` steps, per-face output).
- **AE2 Plane Permeability**: AE2 cables, Formation Planes, and Annihilation Planes let arcs pass cleanly (`R = 2`), unlocking 6-face T5 automation.
- **High-Tier Devices** (material-heavy convenience, same physical laws):
  - **Programmable Arc Electrode**: Built-in cycle schedule without pistons; still obeys wiring, SHORT protection, and `coldGap ≤ 2`.
  - **Instant Discharge Matrix**: Adds `+48/t` peak power and `+80` energy capacity per connected block (does not increase charge rate).
  - **Arc Deflector**: Active cycles grant top routing priority (`priority = 1`) at `+4` extra energy per block traversed (cannot bypass `coldGap ≤ 2`).
