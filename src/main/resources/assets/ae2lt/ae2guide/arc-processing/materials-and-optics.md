---
navigation:
  parent: arc-processing/arc-index.md
  title: Materials & Prism Optics
  position: 30
  icon: ae2lt:arc_prism
item_ids:
  - ae2lt:arc_prism
  - ae2lt:phase_crystal_blank
  - ae2lt:phase_crystal_block
  - ae2lt:phase_core_blank
  - ae2lt:phase_core_block
  - ae2lt:firmament_arc_blank
  - ae2lt:firmament_arc_core_block
  - ae2lt:scorched_firmament_arc_blank
  - ae2lt:celestial_blank
  - ae2lt:celestial_singularity_core_block
  - ae2lt:scorched_celestial_blank
---

# Materials & Prism Optics

This section documents Arc Prism optical rules alongside the exact transformation, preheat, and annealing rules for Tiers T2 through T5.

## Arc Prism Optics

<ItemLink id="ae2lt:arc_prism" /> redirects an arc by **90°** in 3D space to fold path length or change beam axis.

<RecipeFor id="ae2lt:arc_prism" />

* **Orientation**: Right-click an Arc Prism with an <ItemLink id="ae2lt:arc_analyzer" /> to cycle through all 6 45° orientations.
* **Bounce Limit**: Up to **6 reflections** per arc; exceeding this limit blocks the ray.
* **Side Blocking**: Rays entering perpendicular to the prism's mirror plane are blocked.
* **Self-Intersection**: A single arc is **permitted to cross a previously visited cell along an orthogonal axis**, while coaxial re-entry along the same axis is blocked as a self-loop.

| Symbol | Mirror Plane | Reflection Mapping (Bidirectional) | Blocked Directions |
| :---: | :---: | --- | --- |
| `/` | Horizontal XZ | East ↔ North, West ↔ South | Up, Down |
| `\` | Horizontal XZ | East ↔ South, West ↔ North | Up, Down |
| `X↗` | Vertical XY | East ↔ Up, West ↔ Down | North, South |
| `X↘` | Vertical XY | East ↔ Down, West ↔ Up | North, South |
| `Z↗` | Vertical ZY | South ↔ Up, North ↔ Down | East, West |
| `Z↘` | Vertical ZY | South ↔ Down, North ↔ Up | East, West |

---

## T2: Phase Crystal Block

<RecipeFor id="ae2lt:phase_crystal_blank" />

* **Condition**: **Surge Pulse (ticks `1–4`)** + **High-Energy Long Arc (`L ≥ 12`)**.
* **Behavior**: Forms into an **absolute insulator**, blocking subsequent arcs along that branch.
* **Design Note**: Combined with parallel branches and resistance gradients, self-insulation allows arcs to step across branches automatically.

---

## T3: Phase Core Block

<RecipeFor id="ae2lt:phase_core_blank" />

* **Condition**: At least **2 orthogonal axes** (such as X+Z, X+Y, or Z+Y) hitting the same <ItemLink id="ae2lt:phase_core_blank" /> on the **same Arc Tick**, each with **`L ≥ 12`** (Surge Pulse is not required).
* **Behavior**: Acts as a **permanent ionizing catalyst** — self and all 6 direct neighbors permanently stay **`R = 1`** and **`0` cold air**.
* **Design Note**: Orthogonal axes may come from separate synchronized circuits or from a single prism-folded arc exploiting orthogonal self-intersection.

---

## T4 & T5: Two-Stage Preheat & Lock-In

<ItemLink id="ae2lt:firmament_arc_blank" /> and <ItemLink id="ae2lt:celestial_blank" /> track internal thermal state and require gentle preheating before high-energy lock-in:

1. **Stage A — Warm Preheat**: Strike with a **single-axis Warm Arc (`L = 4–8`)** for **2 consecutive ticks**.
   * Interrupting after 1 tick resets preheat progress to `0`.
   * Completing 2 ticks enters the **Excited** state with a **2-tick hold window**.
   * Additional Warm Arc hits during the hold window refresh the timer; letting the window expire cools the blank back to cold.
2. **Stage B — High-Energy Lock-In**: Strike with **`L ≥ 12`** during the Excited hold window.

### T4: Firmament Arc Core

<RecipeFor id="ae2lt:firmament_arc_blank" />

* **Lock-In**: A single **`L ≥ 12`** hit along any one axis during the Excited window forms <ItemLink id="ae2lt:firmament_arc_core_block" />.
* **Polarization**: The formed block acts as a **Phase Prism** oriented by its lock-in axis — **`X → /`**, **`Z → \`**, **`Y → X↗`**.

### T5: Celestial Singularity Core Block

<RecipeFor id="ae2lt:celestial_blank" />

* **Lock-In**: Requires **`L ≥ 12`** hits along all **3 orthogonal axes (X, Y, and Z)** while Excited.
* **Two Lock-In Modes**:
  * **Simultaneous**: Hit X, Y, and Z on the same Arc Tick for immediate formation.
  * **Stepped Axes**: Lock unrecorded orthogonal axes across consecutive ticks within the hold window — **each newly locked axis refreshes the hold timer** until all 3 axes are complete.

---

## Scorched Waste & 100% Annealing

Striking a **cold** (unpreheated) <ItemLink id="ae2lt:firmament_arc_blank" /> or <ItemLink id="ae2lt:celestial_blank" /> with a `L ≥ 12` arc or multiple simultaneous axes cold-quenches it into <ItemLink id="ae2lt:scorched_firmament_arc_blank" /> or <ItemLink id="ae2lt:scorched_celestial_blank" />:

* Scorched blocks are **permanent insulators** that halt the affected beam to signal a timing error.
* Smelting or blasting a scorched block recovers **100%** of the original blank with no permanent material loss.
