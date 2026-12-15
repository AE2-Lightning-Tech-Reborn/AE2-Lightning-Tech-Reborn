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

The **Large Overload Processing Factory** is a fixed **3×3×3** multiblock processor that completes batches instantaneously whenever ingredients, power, and Lightning are available, consolidating late-game production lines into a single structure. Its central core sets both the shared throughput limit and operating mode (ordinary processing or dedicated Firmament conversion), while the nine rear slots accept functional hatches.

## Structure & Construction

Place the Controller in the center of the front face with the central core directly behind it. The entire 3×3 rear face serves as nine hatch slots (all four horizontal facings are supported).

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
| Central Core | 1 | Directly behind the Controller (T1–T4 Core or starship Firmament Core) |
| Rear Hatch Slots | 9 | Functional hatches or casings |

* **Formation Requirements**: Ordinary factories require at least **1 Pattern or Crystal Hatch** and allow at most **1 Process Core Hatch**. For example, 1 Process Core Hatch, 1 Energy Hatch, and 7 Expanded Pattern Hatches provide **1,008 pattern slots**.
* **Structure Preview & Projection**: Click **Preview** in the Controller (or inspect the structure in your recipe viewer) to rotate and view layer by layer. Toggle the header projection button to show translucent missing blocks and red outlines around misplaced blocks in-world.
* **Inventory Build**: The Controller can automatically place frames and casings from your inventory (free in Creative mode). Place the central core and rear hatches manually.

## Hatches & Operating Modes

<ItemGrid>
  <ItemIcon id="ae2lt:large_overload_pattern_hatch" />
  <ItemIcon id="ae2lt:large_overload_expanded_pattern_hatch" />
  <ItemIcon id="ae2lt:large_overload_crystal_hatch" />
  <ItemIcon id="ae2lt:large_overload_process_core_hatch" />
  <ItemIcon id="ae2lt:large_overload_energy_hatch" />
</ItemGrid>

| Hatch | Capacity | ME Channels | Role |
|-------|---------:|------------:|------|
| <ItemLink id="ae2lt:large_overload_pattern_hatch" /> | 36 slots | 1 | Holds encoded processing patterns |
| <ItemLink id="ae2lt:large_overload_expanded_pattern_hatch" /> | 144 slots (4 pages) | 1 | High-capacity pattern hatch; all 4 pages remain active (click or scroll to turn pages) |
| <ItemLink id="ae2lt:large_overload_crystal_hatch" /> | 36 slots | 1 | Holds catalysts to expose matching catalysis recipes automatically (catalysts are not consumed; required fluids still apply) |
| <ItemLink id="ae2lt:large_overload_process_core_hatch" /> | 36 slots | 0 | Holds Process Cores to unlock additional recipe categories (max 1 per factory; duplicates do not stack speed) |
| <ItemLink id="ae2lt:large_overload_energy_hatch" /> | — | 0 | Optional external FE input sharing the factory buffer with no input rate cap |

* **Independent Networking**: Processing hatches connect to ME only through their outward rear face and never bridge networks. Each hatch may connect to a different ME network for its ingredients, Lightning, ME power top-up, and returned outputs.
* **On-Demand vs. Passive**: Each processing hatch toggles independently. **On demand** fulfills ME crafting requests; **Passive** withdraws from crafting CPUs and continuously processes directly from its own network whenever materials are available.
* **Entry Control**: Switch to the **Entries view** on the left toolbar to enable or disable individual patterns or catalysis entries.

## Processing Cores, Power & Lightning

<ItemGrid>
  <ItemIcon id="ae2lt:large_overload_core_t1" />
  <ItemIcon id="ae2lt:large_overload_core_t2" />
  <ItemIcon id="ae2lt:large_overload_core_t3" />
  <ItemIcon id="ae2lt:large_overload_core_t4" />
</ItemGrid>

| Processing Core | Max Operations / tick | External FE Buffer |
|-----------------|----------------------:|-------------------:|
| <ItemLink id="ae2lt:large_overload_core_t1" /> | 1,024 | 167,772,160 FE |
| <ItemLink id="ae2lt:large_overload_core_t2" /> | 16,384 | 671,088,640 FE |
| <ItemLink id="ae2lt:large_overload_core_t3" /> | 262,144 | 2,684,354,560 FE |
| <ItemLink id="ae2lt:large_overload_core_t4" /> | Unlimited | 10,737,418,240 FE |

* **Scaled Pattern Billing**: Multiplied processing patterns consume operation limits, FE, and Lightning according to their underlying base recipe count (a 4× pattern counts as 4 operations).
* **Power Supply**: Ordinary mode costs **2× the base recipe's total FE** with no per-tick power limit, provided the full cost can be paid. External buffered FE is used first, with any shortage drawn from the working hatch's ME network unless switched to **External FE only**.
* **Lightning & Substitution**: Every ordinary recipe operation costs at least **1 HV Lightning** (higher base costs are preserved). Recipes requiring EHV Lightning include built-in **4 HV → 1 EHV** substitution and mixed payment with no collapse matrix required; EHV cannot substitute for HV.

## Supported Recipes & Process Cores

Ordinary T1–T4 factories run all [Overload Processing Factory](overload-processing-factory.md) recipes without any Process Core. Processing patterns are verified against actual inputs and complete outputs on first use; removing a Process Core disables its recipe category.

| Process Core | Unlocked Recipe Category |
|--------------|--------------------------|
| <ItemLink id="ae2lt:large_factory_simulation_process_core" /> | [Lightning Simulation Room](lightning-simulation-chamber.md) |
| <ItemLink id="ae2lt:large_factory_assembly_process_core" /> | [Lightning Assembly Chamber](lightning-assembly-chamber.md) |
| <ItemLink id="ae2lt:large_factory_catalyzer_process_core" /> | [Crystal Catalyzer](crystal-catalyzer.md) (paired with catalysts in a Crystal Hatch) |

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

Inside an End starship, build the same 3×3×3 structure **in place** around a natural <ItemLink id="ae2lt:firmament_conversion_core" /> (empty its inventory and finish any active process first, and install at least 1 Pattern Hatch):

* **Dedicated Scope**: Accepts Firmament Conversion recipes only; Process Core and Crystal Hatches are inactive.
* **Fixed Specification**: **1,024 operations/tick**, **0 processing FE**, and **1 EHV Lightning** per operation (4 HV substitution supported).
* **Core Behavior**: While formed, the core's standalone processing and external automation are paused, resuming once dismantled; forming or rebuilding never resets natural starship rewards.

## Progression & Resource Recovery

* **Manufacturing**: Casings and Frames are produced in the [Overload Processing Factory](overload-processing-factory.md); the Controller, hatches, T1–T4 cores, and Process Cores are assembled in the [Lightning Assembly Chamber](lightning-assembly-chamber.md) with EHV Lightning. Installing a **Lightning Assembly Process Core** allows an existing factory to accelerate higher-tier core assembly.
* **Output Delivery**: When paired with high-speed crafting systems such as the [Tianshu Supercomputer](../tianshu/tianshu-index.md), outputs feed directly into subsequent crafting steps; standard crafting CPUs receive outputs back through the hatch's ME network.
* **Recovery Capsule**: If network storage fills, connectivity drops, networks change, or a hatch with held items / energized Controller is broken, those resources are preserved and exported via a <ItemLink id="ae2lt:large_factory_recovery_capsule" />. Right-click any connected processing hatch with the capsule to return its contents to that network; any uninserted remainder stays in the capsule, and copying a capsule never duplicates resources.
