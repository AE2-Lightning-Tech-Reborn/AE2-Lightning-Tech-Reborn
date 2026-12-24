---
navigation:
  parent: arc-processing/arc-index.md
  title: High-Tier Devices & AE2 Compatibility
  position: 40
  icon: ae2lt:programmable_arc_electrode
item_ids:
  - ae2lt:programmable_arc_electrode
  - ae2lt:instant_discharge_matrix
  - ae2lt:arc_deflector
---

# High-Tier Devices & AE2 Compatibility

Three high-tier devices expand compact scheduling, peak power capacity, and non-mechanical routing, while AE2 permeability enables unobtrusive automation.

> All three devices obey the **exact same physical laws** (`coldGap ≤ 2`, `1 block = 1 energy`, `SHORT` protection).

## 1. Programmable Arc Electrode

<ItemLink id="ae2lt:programmable_arc_electrode" /> integrates a cycle schedule directly into a Positive Electrode:

<RecipeFor id="ae2lt:programmable_arc_electrode" />

* Right-click to toggle **Always On / Cycle**, configure a `2–16` step period, and select active emission beats synchronized to the global Arc Tick.
* Inactive beats suppress emission without requiring pistons or mechanical shutters.
* Must still be wired to a Discharger, obeys `SHORT` protection and `coldGap ≤ 2`, and rotates via Shift + Right-click with an empty hand.

## 2. Instant Discharge Matrix

<ItemLink id="ae2lt:instant_discharge_matrix" /> expands a Discharger's electrical budget when wired into the same conductive network (multiple matrices stack):

<RecipeFor id="ae2lt:instant_discharge_matrix" />

* **Per Matrix**: **`+48/t`** peak power and **`+80`** energy capacity (recharge rate is unchanged).
* Three simultaneous 12-block arcs draw 36 energy. One matrix raises the peak to 72.

## 3. Arc Deflector

<RecipeFor id="ae2lt:arc_deflector" />

Right-click with the analyzer to cycle through six mirrors. Use an empty hand to select always on or a 2–16 beat cycle. Selected beats turn the arc 90° in either direction along the mirror. Other beats pass straight through. A `/` mirror turns an eastbound arc north. Off-plane entry or a missing receiver blocks that path. Deflectors and prisms share a limit of six turns per arc.

Place the deflector downstream of a T4 blank. After ignition, send two straight 4-block arcs, then turn toward a distant receiver for a 12-block arc. These three beats cost 20 energy and lock the blank on its incoming axis. Disable lower-resistance bypasses with programmable electrodes to keep the path firing.

## AE2 Cable & Plane Permeability

To support multi-axis world processing without obstructing beam paths, the following AE2 components are **permeable to arcs**:

* **AE2 thin cables**
* <ItemLink id="ae2:formation_plane" />
* <ItemLink id="ae2:annihilation_plane" />

Arcs pass cleanly through these cells at standard resistance (`R = 2`), enabling direct face-mounted block placement and product collection even along active beam axes.
