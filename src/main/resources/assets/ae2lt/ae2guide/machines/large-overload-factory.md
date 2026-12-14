---
navigation:
  title: Large Overload Processing Factory
  icon: ae2lt:large_overload_controller
  parent: machines/machines-index.md
  position: 80
item_ids:
  - ae2lt:large_overload_controller
  - ae2lt:large_overload_frame
  - ae2lt:large_overload_casing
  - ae2lt:large_overload_core_t1
  - ae2lt:large_overload_core_t2
  - ae2lt:large_overload_core_t3
  - ae2lt:large_overload_core_t4
  - ae2lt:large_overload_pattern_hatch
  - ae2lt:large_overload_expanded_pattern_hatch
  - ae2lt:large_overload_crystal_hatch
  - ae2lt:large_overload_process_core_hatch
  - ae2lt:large_overload_energy_hatch
  - ae2lt:large_factory_recovery_capsule
  - ae2lt:large_factory_simulation_process_core
  - ae2lt:large_factory_assembly_process_core
  - ae2lt:large_factory_catalyzer_process_core
  - ae2lt:large_factory_integrated_workstation_process_core
  - ae2lt:large_factory_crystal_aggregator_process_core
  - ae2lt:large_factory_crystal_pulverizer_process_core
  - ae2lt:large_factory_circuit_etcher_process_core
  - ae2lt:large_factory_crystal_assembler_process_core
---

# Large Overload Processing Factory

This fixed **3 × 3 × 3** factory executes processing recipes synchronously. The central processing core sets one operation budget shared by every hatch. A processing pattern that represents four source recipes uses four operations and pays four recipe costs.

## Acquisition & Progression

All factory blocks and process cores are endgame industrial assemblies rather than crafting-table recipes:

* **Casings & Constraint Frames** are manufactured in the **Overload Processing Factory** from Overload Machine Frames, Tianshu/Matrix structural components, Topological Lattices, and Firmament Alloy.
* **Controller, Hatches, Processing Cores (T1–T4) & Process Cores** are assembled in the **Lightning Assembly Chamber** using Extreme High Voltage Lightning.
* **T1 → T4 Core Escalation:** T1 consolidates Overload Processing Factories, Lightning Collapse Matrices, Entangled Topological Lattices, and Firmament materials; T2 integrates Tianshu & Matter Warping Matrix Quantum Main Cores; T3–T4 demand Overload Main Cores, Hyperdimensional Topological Lattices, Firmament Superconducting Wire, and Floating Matter.
* **Process Cores** condense 16 source machines of the corresponding family into a single unlock module (optional-mod cores load automatically when their mod is installed). Once an **Assembly Process Core** is installed, a T1–T3 factory can synchronously accelerate higher-tier core assembly itself.

## Construction

Place the Controller in the center of the front face. The factory extends one block to each side, one above and below, and two blocks behind it. Place the processing core one block directly behind the Controller. The complete rear face contains the nine hatch positions.

<GameScene zoom="5" background="transparent" interactive={true}>
  <ImportStructure src="../assets/assemblies/large_overload_factory.snbt" />
  <DiamondAnnotation pos="1.5 1.5 0.5" color="#85f29e">Controller</DiamondAnnotation>
  <DiamondAnnotation pos="1.5 1.5 2.5" color="#f2d37a">Rear 3 × 3 hatch area</DiamondAnnotation>
  <IsometricCamera yaw="215" pitch="25" />
</GameScene>

| Part | Required |
| --- | ---: |
| Frame, on the front and middle layer | 12 |
| Fixed casing | 4 |
| Controller | 1 |
| Central processing core | 1 |
| Rear hatch positions, filled with hatches or casing | 9 |

At least one Pattern Hatch or Crystal Hatch is required. A factory may have several processing hatches, but only **one Process Core Hatch**. Each hatch occupies one of the nine rear positions. A layout with one process hatch, one energy hatch and seven expanded pattern hatches holds **1,008 patterns**.

The Controller's **Preview** opens the same interactive structure page as EMI and JEI, with rotation, zoom, layers, materials and alternatives. The projection button shows translucent missing blocks and red outlines around incorrect blocks; accepted blocks are hidden. Controller previews anchor to that controller, while recipe pages use the targeted controller or the outside of the targeted block. Click again to disable the projection. **Inventory building** fills empty frame and casing cells through normal placement checks; creative mode requires no materials. Place the core and functional hatches yourself. Hatch menus have 36 slots per page: left-click the page button for the next page, right-click for the previous page, or use the mouse wheel.

## Hatches and networks

* **Pattern Hatch:** 36 encoded processing patterns.
* **Expanded Pattern Hatch:** 144 patterns over four pages. All pages remain available to crafting CPUs.
* **Crystal Hatch:** 36 resident catalyst slots. Inserting a catalyst exposes its crystal or dust recipes as virtual processing patterns. Their real fluid inputs remain required; the resident catalyst is not consumed. Processing hatches also provide an entries view toggle to enable or disable individual pattern or virtual catalyst entries.
* **Process Core Hatch:** 36 slots. Process cores unlock recipe families; duplicates do not increase throughput.
* **Energy Hatch:** optional FE input. Multiple energy hatches share the central core's FE buffer. Input is limited by available buffer space, with no factory-wide FE-per-tick cap.

Each processing hatch uses **one ME channel** and connects only on its rear outward face. It can use its own ME network. Its materials, Lightning, automatic ME energy and ordinary returns use that same network. Process Core and Energy Hatches have no ME nodes or channels. Nine processing hatches on one network require sufficient channel capacity.

Each processing hatch has two mutually exclusive modes. **CPU mode** publishes its enabled patterns. **Passive mode** withdraws them from CPUs and crafts when its own network has materials. Passive mode extracts a real first sample before recipe matching, counts that sample once, and expands the batch within the shared budget. Idle checks occur about every five seconds; successful work can wake further work in the same tick.

## Recipe families

Ordinary T1–T4 factories support the final Overload Processing and AdvancedAE Reaction Chamber recipe catalogues without unlock items. This includes compatible recipes already added to those catalogues.

| Process core | Additional source recipes |
| --- | --- |
| Simulation | LT Lightning Simulation Chamber |
| Assembly | LT Lightning Assembly Chamber |
| Catalyzer | LT Crystal Catalyzer, through resident catalysts in a Crystal Hatch |
| Integrated Workstation | NeoECO AE integrated working station |
| Crystal Aggregator | AE2 Crystal Science crystal aggregator |
| Crystal Pulverizer | AE2 Crystal Science crystal pulverizer |
| Circuit Etcher | AE2 Crystal Science circuit etcher |
| Crystal Assembler | ExtendedAE crystal assembler |

Insert ordinary processing patterns as usual. The factory validates the actual input signature and **every output** on the first execution. Merely inserting a pattern does not prove that its recipe is supported. Recipe/tag reloads invalidate bindings; removing a process core stops its recipes. Already produced items remain recoverable.

## Throughput and costs

Default ordinary core budgets are **1,024 / 16,384 / 262,144 / unlimited source operations per tick** for T1–T4. Actual batches also require FE, Lightning, input availability and server work budget. Ordinary FE cost is **twice the source recipe's total FE**. There is **no per-tick processing FE cap** at any tier; every operation must still be paid in full. Operation budgets, the FE cost multiplier and buffer capacity are configurable under `largeOverloadFactory` in the common config. Set `operationsPerTick = 0` to remove the source-operation cap; resource costs and server work budgets still apply.

Every ordinary source operation costs at least **one High Voltage Lightning**. A higher native Lightning cost is preserved. A recipe requiring EHV can substitute **four HV for one EHV**, including mixed EHV/HV payments. This is built in: no substitution matrix is required. EHV cannot pay an HV requirement.

By default the factory spends external buffered FE first, then withdraws only the shortage from the working hatch's ME energy service. **External FE only** disables new automatic ME energy withdrawals. The ME network itself must still be powered.

## Firmament formation

A natural **Firmament Conversion Core inside its starship** can replace the central processing core. Build around it in place. Empty its original inventory and finish its old job before formation. This mode requires a Pattern Hatch and supports **only Firmament Conversion recipes**.

Its limit is **1,024 source operations per tick**, shared by all hatches. Each operation costs **one EHV**, or four HV through substitution, and no processing FE. A full 1,024-operation tick therefore costs 1,024 EHV or 4,096 HV. The core's original manual processing and automation are disabled while the factory owns it; formation does not reroll its natural loot.

## Returns and recovery

Time Wheel and Tianshu CPUs can receive queued outputs after committing their dispatch, enabling same-tick chains. Other CPUs receive products through the hatch's ME network on a later tick. Synchronous processing does not mean unlimited server work: exhausted budgets continue on later ticks.

If storage is full, a network changes or a structure breaks, already owned materials and products remain in a saved resource account. Automatic returns require the original external network anchor. Breaking a hatch with retained resources or an energized Controller preserves owned resources in a recovery capsule. Use the capsule on an active processing hatch to explicitly return those resources to that network. Partial returns remain in the same capsule. Copying a capsule does not copy its resources.

Structure checks and initial indexing of many patterns are spread over multiple ticks. Formation requires a complete valid scan; patterns are published together after indexing finishes.
