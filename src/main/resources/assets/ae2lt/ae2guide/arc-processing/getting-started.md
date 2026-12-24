---
navigation:
  parent: arc-processing/arc-index.md
  title: Basic Circuits & Wiring
  position: 10
  icon: ae2lt:arc_discharger
item_ids:
  - ae2lt:arc_discharger
  - ae2lt:arc_conductor
  - ae2lt:arc_positive_electrode
  - ae2lt:arc_negative_electrode
  - ae2lt:ionized_alloy_blank
  - ae2lt:ionized_alloy_block
---

# Basic Circuits & Wiring

This section covers the minimal components required for a valid arc circuit, mandatory wiring rules, and Discharger power and redstone modes.

## Minimal Closed-Loop Wiring

Rotate the 3D diagram below to inspect how a Discharger connects to both electrodes across a basic `2`-block spark gap:

<GameScene zoom="5" background="transparent" interactive={true}>
  <ImportStructure src="../assets/assemblies/arc_basic_circuit.snbt" />
  <DiamondAnnotation pos="1.5 0.5 0.5" color="#f2d37a">Arc Discharger</DiamondAnnotation>
  <DiamondAnnotation pos="0.5 0.5 2.5" color="#ff8a7a">Positive Electrode (facing East →)</DiamondAnnotation>
  <DiamondAnnotation pos="3.5 0.5 2.5" color="#80c6ff">Negative Electrode (facing West ←)</DiamondAnnotation>
  <BoxAnnotation min="1 0 2" max="3 1 3" color="#85f29e" alwaysOnTop={true}>Spark gap (cold ignition limit: 2 cold blocks)</BoxAnnotation>
  <IsometricCamera yaw="210" pitch="32" />
</GameScene>

Observe these **4 wiring rules**:

1. **Both electrodes must connect to the same Discharger**: Leaving a Negative Electrode unwired or connecting it to a different Discharger prevents a closed circuit.
2. **Electrodes must face the beam**: The Positive Electrode emits forward, and the Negative Electrode only accepts rays hitting its front face. **Shift + Right-click an electrode with an empty hand** to rotate it in place.
3. **Never connect two Dischargers to the same conductive network**: Linking two or more <ItemLink id="ae2lt:arc_discharger" /> blocks via conductors, electrodes, discharge matrices, or <ItemLink id="ae2lt:ionized_alloy_block" /> triggers **`SHORT` lockout** until the bridge is broken.
4. **Zero-length gap is invalid**: Directly touching electrodes (`L = 0`) cannot form an arc; leave at least `1` block between them.

## Core Components

* <ItemLink id="ae2lt:arc_discharger" /> — Energy reservoir and discharge controller
* <ItemLink id="ae2lt:arc_conductor" /> — Connects the Discharger and electrodes into a single conductive network
* <ItemLink id="ae2lt:arc_positive_electrode" /> — Emits an arc along its facing direction
* <ItemLink id="ae2lt:arc_negative_electrode" /> — Receives an incoming arc on its facing side

<Row>
  <RecipeFor id="ae2lt:arc_discharger" />
  <RecipeFor id="ae2lt:arc_conductor" />
</Row>
<Row>
  <RecipeFor id="ae2lt:arc_positive_electrode" />
  <RecipeFor id="ae2lt:arc_negative_electrode" />
</Row>

## Discharger Parameters & Redstone Modes

Right-click an <ItemLink id="ae2lt:arc_discharger" /> to view its energy bar, peak limit, and left-side redstone mode toggle:

* **Default Ratings**: Capacity `80`, peak power `24/t`, recharge `+12/t` per Arc Tick.
* **Recharging**: Draws from connected ME High-Voltage Lightning or external FE when available, alongside base electrostatic recharge; world lightning strikes directly refill arc energy.
* **Redstone Modes**:
  * **Active High** (default): Operates while powered by redstone.
  * **Active Low**: Operates without redstone.
  * **Always On**: Ignores redstone.
  * **Single Pulse**: On a redstone rising edge, executes `1 ignition tick + 4 surge ticks` and stops.

## Entry Material: T1 Ionized Alloy

<RecipeFor id="ae2lt:ionized_alloy_blank" />

* <ItemLink id="ae2lt:ionized_alloy_blank" /> counts as **`0` cold air** and transforms into <ItemLink id="ae2lt:ionized_alloy_block" /> when traversed by any arc of length **`L ≥ 4`**.
* Formed <ItemLink id="ae2lt:ionized_alloy_block" /> acts simultaneously as a **low-resistance bridge (`R = 1`)** and a **6-adjacent conductor**, capable of closing adjacent power gaps.
