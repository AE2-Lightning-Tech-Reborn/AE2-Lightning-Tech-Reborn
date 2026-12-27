---
navigation:
  parent: arc-processing/arc-index.md
  title: Arc Analyzer & Troubleshooting
  position: 50
  icon: ae2lt:arc_analyzer
item_ids:
  - ae2lt:arc_analyzer
---

# Arc Analyzer & Troubleshooting

Use the <ItemLink id="ae2lt:arc_analyzer" /> whenever a circuit fails to fire, routes unexpectedly, or a blank does not transform. It reports exact physical metrics and diagnostic delta hints in real time.

<RecipeFor id="ae2lt:arc_analyzer" />

## Controls

| Action | Effect |
| --- | --- |
| **Hold in main hand or offhand** | Auto-tracks the targeted circuit, rendering **holographic paths**, **red block points**, and the top-right HUD |
| **Right-click Discharger / Conductor / Electrode** | Locks monitoring onto a single circuit |
| **Shift + Right-click Discharger / Conductor** | Adds or removes circuits in a multi-watch group (up to **4 circuits**) |
| **Shift + Right-click air** | Clears all bindings and returns to auto-follow mode |
| **Right-click <ItemLink id="ae2lt:arc_prism" />** | Cycles the prism through all 6 45° orientations |
| **Right-click <ItemLink id="ae2lt:arc_deflector" />** | Cycle the mirror. Power with redstone to turn. |

## Reading the HUD

* The HUD shows up to two paths per circuit, with fired paths first. An open, idle path costs zero.
* The direction row lists deflectors and formed T4 mirrors in path order. `E→E` means straight east and `E→N` means turning north from east.
* **Circuit Line** `[pos] E 68/80 P 24/t · Status`: Displays stored energy, peak power limit, and live state (`⚡Surge X/4`, `Steady`, `SHORTED`, etc.).
* **Ray Line** `L=12 R=24 Cold=2 Cost=12 | Status`:
  * `L` = arc length, `R` = total resistance, `Cold` = cold cells, `Cost` = energy spent this beat. An un-ionized deflector counts as one cold cell.
  * The right side displays delta hints (e.g. `-1 to Long Arc`, `Cold +2 over`) or the exact blocking cause, matching the red wireframe box in the world.
* Aim at a blank to see its **preheat progress**, **hold timer** and **qualifying axes this beat**. A T5 blank also lists the missing axes.
* For **Stillness Before the Storm**, the T5 readout shows current eligibility or the first disqualifying action, its beat and coordinates. A red outline marks the location.

## Troubleshooting Reference

| Symptom / Status | Cause | Resolution |
| --- | --- | --- |
| **Discharger shows `SHORTED`** | Two or more Dischargers share the same conductive network (including via T1 alloy blocks or Discharge Matrices) | Separate the conductive networks or isolate them with insulators |
| **`Cold Gap` exceeded** | Every open path has more than two cold cells at ignition | Reduce the cold cell count or ignite via a short path before switching branches |
| **Obstruction** | An opaque block, fluid or piston part on any candidate path stops the entire discharger | Clear the indicated cell or place an insulator before it |
| **Hot path** | A longer branch has lower resistance than a shorter alternative | Pause the longer branch with a redstone arc breaker or add a high-resistance lattice |
| **`Negative unpowered` / `Other circuit negative`** | Negative Electrode is not wired to the same Discharger as the Positive Electrode | Connect both electrodes back to the **same** Discharger with <ItemLink id="ae2lt:arc_conductor" /> |
| **`Negative wrong facing`** | Negative Electrode front face is not opposite the incoming ray | **Shift + Right-click** the electrode with an empty hand to rotate |
| **`Peak Exceeded`** | Single-tick energy cost (including tied branches) exceeds peak power (`24/t` default) | Break resistance ties with High-Resistance Lattices or add <ItemLink id="ae2lt:instant_discharge_matrix" /> |
| **`Low Energy`** | Stored energy is below the required tick cost | Check the last recharge and leave time to refill |
| **ME offline** | Connection, grid power or channel missing | Check the cable, power and channels. AE power runs the node only |
| **Low FE** | Insufficient buffer and stored FE | Supply external FE or refill Applied Flux cells. Full rate uses 12,000 FE per beat |
| **Low EHV lightning** | Too little local credit and network stock | Restock EHV lightning in ME storage. Ordinary HV lightning cannot substitute |
| **Deflector blocked** | Off-plane entry | Rotate the mirror with the analyzer and check the receiving electrode |
| **T2 blank hit with `L ≥ 12` does not form** | Circuit passed tick `4` and settled out of Surge Pulse | Extinguish the circuit for at least `1` tick and re-ignite |
| **T3 blank does not form** | Axes are not orthogonal, did not arrive on the **same Arc Tick**, or length is `< 12` | Verify perpendicular axes, same-tick arrival, and `L ≥ 12` on both rays |
| **T4 / T5 turned into Scorched waste** | Received `L ≥ 12` or multi-axis hits without completing `2` ticks of Warm Arc (`4–8`) preheat | Smelt or blast to recover **100%** of the blank, then check preheat-to-lock timing |
| **Arc keeps taking an older branch** | Ionized afterglow lowered the previous branch to `R = 1`, outcompeting a cold branch (`R = 2`) | Adjust resistance gradients, temporarily block the old branch, or disable the old branch with a redstone arc breaker |

> **Safety Note**: Living entities inside an active arc beam take electric shock damage; **dropped items are never destroyed by arcs**.
