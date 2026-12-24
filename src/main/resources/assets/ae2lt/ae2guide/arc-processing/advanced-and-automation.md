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
* Supports firing multiple concurrent Long Arcs or paths traversing multiple active Deflectors beyond the default `24/t` ceiling.
* Acts as a conductive node — do not use it to bridge two separate Dischargers.

## 3. Arc Deflector

<ItemLink id="ae2lt:arc_deflector" /> sits directly inside an arc path to override routing priority on scheduled beats:

<RecipeFor id="ae2lt:arc_deflector" />

* Right-click to configure its cycle period and active beats.
* On **active beats**, any open path traversing the Deflector gains **top routing priority (`priority = 1 > 0`)**, superseding lower-resistance paths.
* **Cost & Limit**: Adds **`+4` energy** per active Deflector traversed and **cannot bypass `coldGap ≤ 2`** cold ignition.

## AE2 Cable & Plane Permeability

To support multi-axis world processing without obstructing beam paths, the following AE2 components are **permeable to arcs**:

* **AE2 thin cables**
* <ItemLink id="ae2:formation_plane" />
* <ItemLink id="ae2:annihilation_plane" />

Arcs pass cleanly through these cells at standard resistance (`R = 2`), enabling direct face-mounted block placement and product collection even along active beam axes.
