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

<ItemImage id="ae2lt:large_overload_controller" scale="2" float="left" />

The **Large Overload Processing Factory** is a fixed **3×3×3** synchronous **0-tick** multiblock designed to replace banks of single-block machines in the endgame. Its central core sets both the shared throughput budget and mode (ordinary processing or dedicated Firmament conversion), while the nine rear slots hold functional hatches.

## Structure & Construction

Place the Controller in the center of the front face and the central core directly behind it. The entire 3×3 rear face provides nine hatch slots (all four horizontal facings are supported).

<GameScene zoom="5" background="transparent" interactive={true}>
  <ImportStructure src="../assets/assemblies/large_overload_factory.snbt" />
  <DiamondAnnotation pos="1.5 1.5 0.5" color="#85f29e">Controller</DiamondAnnotation>
  <DiamondAnnotation pos="1.5 1.5 2.5" color="#f2d37a">Rear 3×3 Hatch Face</DiamondAnnotation>
  <IsometricCamera yaw="215" pitch="25" />
</GameScene>

| Component | Count | Placement |
|-----------|------:|-----------|
| <ItemLink id="ae2lt:large_overload_frame" /> | 12 | Front rim and middle-layer corners |
| <ItemLink id="ae2lt:large_overload_casing" /> | 4 | Middle-layer top, bottom, left, and right |
| <ItemLink id="ae2lt:large_overload_controller" /> | 1 | Center of the front face |
| Central Core | 1 | Directly behind the Controller (T1–T4 Core or in-place Firmament Core) |
| Rear Hatch Slots | 9 | Any combination of functional hatches or casings |

* **Formation Rules**: Ordinary factories require at least **1 Pattern or Crystal Hatch** and allow at most **1 Process Core Hatch**. For example, 1 Process Core Hatch + 1 Energy Hatch + 7 Expanded Pattern Hatches provide **1,008 pattern slots**.
* **Preview & World Projection**: Click **Preview** in the Controller (or inspect the structure in JEI/EMI) to rotate and slice by layer. Toggle the header projection button to display translucent missing blocks and red outlines on misplaced blocks in-world.
* **Inventory Build**: The Controller can fill empty frame and casing slots directly from your inventory (free in Creative mode). Place the central core and rear hatches yourself.

## Hatches & Modes

<ItemGrid>
  <ItemIcon id="ae2lt:large_overload_pattern_hatch" />
  <ItemIcon id="ae2lt:large_overload_expanded_pattern_hatch" />
  <ItemIcon id="ae2lt:large_overload_crystal_hatch" />
  <ItemIcon id="ae2lt:large_overload_process_core_hatch" />
  <ItemIcon id="ae2lt:large_overload_energy_hatch" />
</ItemGrid>

| Hatch | Slots | ME Channels | Role |
|-------|------:|------------:|------|
| <ItemLink id="ae2lt:large_overload_pattern_hatch" /> | 36 | 1 | Stores encoded processing patterns |
| <ItemLink id="ae2lt:large_overload_expanded_pattern_hatch" /> | 144 (4 pages) | 1 | High-capacity pattern hatch; all 4 pages publish together (click or scroll to flip) |
| <ItemLink id="ae2lt:large_overload_crystal_hatch" /> | 36 | 1 | Holds resident catalysts to publish virtual catalysis patterns (catalyst not consumed; fluids still required) |
| <ItemLink id="ae2lt:large_overload_process_core_hatch" /> | 36 | 0 | Holds Process Cores to unlock extra recipe families (max 1 per factory; duplicates do not stack speed) |
| <ItemLink id="ae2lt:large_overload_energy_hatch" /> | — | 0 | Optional external FE input sharing the factory FE buffer with no per-tick input cap |

* **Isolated Networks**: Processing hatches connect to ME only through their outward rear face and never bridge networks. Each hatch can belong to a separate ME network for its ingredients, Lightning, ME energy top-up, and returns.
* **On-Demand vs. Passive**: Each processing hatch toggles independently. **On demand** publishes patterns to ME CPUs; **Passive** withdraws from CPUs and crafts directly from its own network (checks roughly every 5 seconds while idle and wakes on completions).
* **Entry Toggle**: Switch to the **Entries view** on the left toolbar to enable or disable individual patterns or virtual catalyst entries.

## Processing Cores, Power & Lightning

<ItemGrid>
  <ItemIcon id="ae2lt:large_overload_core_t1" />
  <ItemIcon id="ae2lt:large_overload_core_t2" />
  <ItemIcon id="ae2lt:large_overload_core_t3" />
  <ItemIcon id="ae2lt:large_overload_core_t4" />
</ItemGrid>

| Processing Core | Source Ops / tick | External FE Buffer |
|-----------------|------------------:|-------------------:|
| <ItemLink id="ae2lt:large_overload_core_t1" /> | 1,024 | 167,772,160 FE |
| <ItemLink id="ae2lt:large_overload_core_t2" /> | 16,384 | 671,088,640 FE |
| <ItemLink id="ae2lt:large_overload_core_t3" /> | 262,144 | 2,684,354,560 FE |
| <ItemLink id="ae2lt:large_overload_core_t4" /> | Unlimited | 10,737,418,240 FE |

* **Source-Operation Billing**: Multiplied patterns consume operations and costs by their true source-recipe count (a 4× pattern counts as 4 source operations).
* **FE Power Policy**: Ordinary mode charges **2× the source recipe's total FE** with no per-tick FE cap, provided full payment is available. External buffered FE is spent first and any shortage is drawn from the working hatch's ME network unless switched to **External FE only**.
* **Lightning & Substitution**: Every ordinary source operation costs at least **1 HV Lightning** (higher native costs are preserved). EHV costs include built-in **4 HV → 1 EHV** one-way and mixed substitution with no matrix needed; EHV cannot substitute for HV.

## Recipe Catalog & Process Cores

Ordinary T1–T4 factories run final [Overload Processing Factory](overload-processing-factory.md) recipes out of the box. Patterns are validated against real inputs and **all outputs** on first execution; recipe/tag reloads or removing a Process Core invalidate existing bindings.

| Process Core | Unlocked Recipe Family |
|--------------|------------------------|
| <ItemLink id="ae2lt:large_factory_simulation_process_core" /> | [Lightning Simulation Room](lightning-simulation-chamber.md) |
| <ItemLink id="ae2lt:large_factory_assembly_process_core" /> | [Lightning Assembly Chamber](lightning-assembly-chamber.md) |
| <ItemLink id="ae2lt:large_factory_catalyzer_process_core" /> | [Crystal Catalyzer](crystal-catalyzer.md) (via resident catalysts in a Crystal Hatch) |

<OptionalSection modId="advanced_ae">
* **AdvancedAE**: Compatible Reaction Chamber recipes are automatically included in the base ordinary catalog with no Process Core required.
</OptionalSection>

<OptionalSection modId="neoecoae">
* **NeoECO AE**: Insert <ItemLink id="ae2lt:large_factory_integrated_workstation_process_core" /> to unlock Integrated Working Station recipes.
</OptionalSection>

<OptionalSection modId="ae2cs">
* **AE2 Crystal Science**: Insert <ItemLink id="ae2lt:large_factory_crystal_aggregator_process_core" />, <ItemLink id="ae2lt:large_factory_crystal_pulverizer_process_core" />, or <ItemLink id="ae2lt:large_factory_circuit_etcher_process_core" /> for Crystal Aggregator, Crystal Pulverizer, and Circuit Etcher recipes.
</OptionalSection>

<OptionalSection modId="extendedae">
* **ExtendedAE**: Insert <ItemLink id="ae2lt:large_factory_crystal_assembler_process_core" /> to unlock Crystal Assembler recipes.
</OptionalSection>

## Firmament Formation

Inside an End starship, build the same 3×3×3 structure **in place** around a natural <ItemLink id="ae2lt:firmament_conversion_core" /> (empty its inventory and active job first, and install at least 1 Pattern Hatch):

* **Dedicated Scope**: Accepts Firmament Conversion recipes only; Process Core and Crystal Hatches are inactive.
* **Fixed Budget & Cost**: **1,024 source operations/tick**, **0 processing FE**, and **1 EHV Lightning** per operation (4 HV substitution supported).
* **Exclusive Ownership**: Original single-block interaction and automation are disabled while formed; formation never rerolls natural starship loot.

## Progression & Resource Recovery

* **Endgame Assembly**: Casings and Frames are made in the [Overload Processing Factory](overload-processing-factory.md); the Controller, hatches, T1–T4 cores, and Process Cores are assembled in the [Lightning Assembly Chamber](lightning-assembly-chamber.md) with EHV Lightning. Installing a **Lightning Assembly Process Core** lets an existing factory synchronously accelerate higher-tier core assembly.
* **Same-Tick Chaining**: With a [Tianshu Supercomputer](../tianshu/tianshu-index.md) or Time Wheel CPU, outputs hand back immediately after dispatch for same-tick chains; standard CPUs receive outputs via the hatch's ME network on the next tick.
* **Recovery Capsule**: When storage fills, a network changes, or a loaded hatch / energized Controller is broken, owned resources stay safe in the ledger and export into a <ItemLink id="ae2lt:large_factory_recovery_capsule" />. Right-click any active processing hatch with the capsule to return its contents to that network; partial leftovers remain in the capsule, and copying a capsule never duplicates resources.
