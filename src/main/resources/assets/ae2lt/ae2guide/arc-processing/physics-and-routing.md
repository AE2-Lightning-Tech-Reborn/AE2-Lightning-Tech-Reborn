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
* Configure a `2–16` step cycle, toggle active beats, and enable per-face redstone outputs.
* The **amber frame** marks the live global Arc Tick cursor so multiple sequencers and programmable devices remain synchronized without drift.

<RecipeFor id="ae2lt:arc_sequencer" />

## 2. Cold Ignition vs. Sustained Arcing

* **Cold Ignition (circuit did not fire on the previous tick)**: A candidate path may contain at most **2 cold air blocks** (`coldGap ≤ 2`).
* **Sustained Arcing (circuit fired on the previous tick)**: While uninterrupted, the circuit ignores the `coldGap ≤ 2` restriction and may jump to any open branch on the same circuit up to the maximum length (`32` blocks).
* **Cells exempt from cold-air count (`cold = 0`)**:
  1. Cells ionized by an arc on the immediately preceding Arc Tick (1-tick afterglow).
  2. <ItemLink id="ae2lt:ionized_alloy_blank" /> (T1 blank).
  3. <ItemLink id="ae2lt:phase_core_block" /> (T3 product) and its **6 direct neighbors** (permanent ionization).

> **Design Principle**: <ItemLink id="ae2lt:arc_insulator" /> is a movable absolute insulator compatible with sticky pistons. Igniting a circuit on a short path and dynamically altering branch connectivity enables sustained arcs to transition onto longer paths.

<RecipeFor id="ae2lt:arc_insulator" />

## 3. Resistance Routing & Energy Budget

A single circuit may host multiple electrode pairs. Each Arc Tick, the Discharger evaluates all open paths using two tiers of selection:

1. **Routing Priority**: Paths passing through an active <ItemLink id="ae2lt:arc_deflector" /> (`priority = 1`) take precedence over standard paths (`priority = 0`).
2. **Lowest Total Resistance `R`**:

| Cell Type | Resistance `R` | Base Energy Cost |
| --- | :---: | :---: |
| Air, blanks, prisms, AE2 cables & planes | **2** | 1 |
| Ionized air, T1 Ionized Alloy, T3 Catalyst & 6 neighbors | **1** | 1 |
| <ItemLink id="ae2lt:arc_high_resistance_lattice" /> | **6** | **Still 1** |

* **Energy Rule**: Base energy equals path length `L` (**1 block = 1 energy**). <ItemLink id="ae2lt:arc_high_resistance_lattice" /> raises resistance by `+4` with **zero additional energy cost**; only an active Arc Deflector adds `+4` energy per traversed block.
* **Tie-Firing & All-or-Nothing Budget**: Paths tied for lowest total resistance fire **simultaneously** and sum their energy costs. If the combined cost exceeds peak power (default `24/t`) or stored energy, the entire tied group extinguishes rather than firing partially. High-Resistance Lattices can create controlled resistance gradients to prevent unintended ties.

<RecipeFor id="ae2lt:arc_high_resistance_lattice" />

## 4. Length Tiers & Surge Pulse (`1–4` Ticks)

Arc length `L` is the number of blocks traversed between Positive and Negative Electrodes (excluding both electrodes; maximum `32`):

| Length Range | Tier | Role |
| :---: | --- | --- |
| `1–2` blocks | **Ignition Gap** | Satisfies cold ignition to establish a sustained circuit |
| `4–8` blocks | **Warm Arc** | Forms T1; sole valid preheat range for T4 and T5 |
| `≥ 12` blocks | **High-Energy Long Arc** | Required for T2, T3, and final lock-in of T4 and T5 |

**Surge Pulse**:
* The tick a circuit ignites from cold is tick `0`; the following **ticks `1–4`** form the Surge Pulse window (rendered thicker with a bright white core, HUD `⚡Surge X/4`).
* From tick `5` onward, the arc settles into a slim **steady** beam without surge properties.
* To trigger a new Surge Pulse, extinguish the circuit for at least `1` Arc Tick before re-igniting.
