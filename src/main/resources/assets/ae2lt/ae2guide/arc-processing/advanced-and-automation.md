---
navigation:
  parent: arc-processing/arc-index.md
  title: High-Tier Devices & AE2 Compatibility
  position: 40
  icon: ae2lt:breakdown_arc_electrode
item_ids:
  - ae2lt:arc_sensor
  - ae2lt:arc_stand
  - ae2lt:arc_breaker
  - ae2lt:breakdown_arc_electrode
  - ae2lt:instant_discharge_matrix
  - ae2lt:arc_deflector
---

# Redstone Control and Arc Length

## Measuring an arc

<RecipeFor id="ae2lt:arc_sensor" />

Replace an air cell on the path with an <ItemLink id="ae2lt:arc_sensor" />. It emits the full length of the longest arc that fired through it this beat, capped at 15, on all six faces. Without a discharge it emits 0. It has the same cold gap, resistance, afterglow and cost as air.

Readings update after settlement. An adjacent breaker or deflector responds on the next beat. Leave a gap of at least one block if you only want to monitor the line.

## Auxiliary Devices

Each device consumes [Ordered, Programmable, or Hyperdimensional Matter](../materials/matter.md), supplied via topological lattices before ignition or via formed arc blocks.

| Device | Effect |
| --- | --- |
| <ItemLink id="ae2lt:arc_breaker" /> | Power to close one branch. Otherwise it behaves like air. |
| <ItemLink id="ae2lt:instant_discharge_matrix" /> | Adds 48 peak power and 80 capacity to its circuit. Recharge stays the same. |
| <ItemLink id="ae2lt:breakdown_arc_electrode" /> | Only its own path bypasses the cold gap limit. Ignition is still beat 0. |
| <ItemLink id="ae2lt:arc_deflector" /> | Passes straight through when off. Turns 90° when powered. |

<RecipeFor id="ae2lt:arc_breaker" />

Build the last three devices in the Lightning Assembly Chamber. Right-click a deflector with the analyzer to select one of six mirrors. Turns share the six-reflection limit with prisms. Off-plane entry blocks the branch. Use a sequencer or AE2 redstone P2P for external control.

## One-lever production

Attach a matrix to a discharger. Along X, place a breakdown electrode, sensor, celestial blank, deflector, air and a nearby receiver in order. Add two ordinary 12-cell paths along Y and Z that intersect only at the blank.

Let the X path run straight until the sensor reads 4 twice in a row. Power the deflector to take a 13-cell path. Three cells on X and one each on Y and Z still glow. All three paths have resistance 23 and fire together for 37 energy. Leave the product in place and the sensor returns to zero next beat.

## Stillness Before the Storm

Start ordinary dischargers together from cold and keep them enabled. Rely on material transitions, fixed prisms and afterglow to form T5. A sensor may drive an indicator lamp. Changing the layout, swapping workpieces or using enhanced devices ends the challenge attempt without interrupting production. Online players who placed the dischargers directly processing the blank earn the advancement when the core forms.

## AE2 automation

Thin cables, <ItemLink id="ae2:formation_plane" /> and <ItemLink id="ae2:annihilation_plane" /> pass arcs like air. Keep T2 in place to block its branch and leave T4 until the last reflection. Detect the finished product before collecting the batch.

## Arc Aggregation Stand

<ItemLink id="ae2lt:arc_stand" /> Right-click to place one item, or use an empty hand to retrieve it. Automation inserts ingredients and extracts finished items. Only stands on the selected paid paths can supply a recipe. The item on display does not change arc routing.
