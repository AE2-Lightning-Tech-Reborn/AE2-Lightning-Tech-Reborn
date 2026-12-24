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

* **Formation Requirements**: Ordinary mode requires at least **1 Pattern or Crystal Hatch** and at most **1 Process Core Hatch** (e.g. 1 Process Core Hatch, 1 Energy Hatch, and 7 Expanded Pattern Hatches yield **1,008 pattern slots**). Factories cannot share blocks and must stay fully chunk-loaded; once formed, right-clicking any frame or casing opens the Controller.
* **Preview & Recheck**: The Controller provides **Structure Preview** (rotation, layers, and in-world projection) and **Recheck Structure** (prints problem coordinates in chat and highlights misplaced or missing blocks in-world).
* **Auto Build**: Click **Auto Build** to fill air slots with frames and casings from your inventory without replacing existing blocks; place the core and rear hatches manually.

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
| <ItemLink id="ae2lt:large_overload_pattern_hatch" /> | 36 slots | 1 | Holds encoded processing patterns (crafting patterns unsupported) |
| <ItemLink id="ae2lt:large_overload_expanded_pattern_hatch" /> | 144 slots (4 pages) | 1 | All 4 pages stay active; click or scroll to turn pages |
| <ItemLink id="ae2lt:large_overload_crystal_hatch" /> | 36 slots | 1 | Pairs with the Crystal Catalyzer Process Core; 1 catalyst exposes its recipes (unconsumed, stacking does not scale output, 256 entries/hatch, fluids still required) |
| <ItemLink id="ae2lt:large_overload_process_core_hatch" /> | 36 slots | 0 | Unlocks extra recipe categories; max 1 per factory, duplicate cores disallowed |
| <ItemLink id="ae2lt:large_overload_energy_hatch" /> | — | 0 | Optional external FE input sharing the factory buffer with no rate cap |

* **Independent Networking**: Processing hatches connect to ME only on their outward rear face and never bridge networks (1 channel, 4 AE/t idle). Each hatch can join a separate network for inputs, power, Lightning, and outputs.
* **On-Demand vs. Passive**: Toggled per hatch. **On demand** fulfills ME crafting requests; **Passive** runs continuously from network stock without exposing patterns to CPUs.
* **Entries**: Switch to **Entries** on the left toolbar to toggle individual entries and hover for match status, scaled count, FE, and Lightning costs.

## Crystal catalysis

Install the Crystal Catalyzer Process Core in the Process Core Hatch and leave a catalyst in the Crystal Hatch. One portion equals the base output of the small catalyzer. T1 through T4 process up to **32, 64, 128 and 256 portions** per batch. Each batch uses one factory operation and pays the recipe’s fluid and Lightning costs once, with the factory multiplier applied to FE.

On demand, ME uses available stock first and rounds the shortfall up to whole portions. The last batch makes only the portions needed and costs a full batch. With Flawless Budding Overload Crystal and no stock, a request for 513 crystals takes 33 portions. T1 uses two buckets of water in two batches. T2 uses one bucket in one batch. Both produce 528 crystals and return the extra 15 to ME.

Passive production runs full batches directly from ME storage. Switching modes or changing the core preserves products awaiting delivery.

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

* **Scaled Pattern Billing**: Multiplied patterns consume operation limits, FE, and Lightning by their base recipe count (e.g. 4× counts as 4).
* **Power Supply**: Ordinary mode defaults to **2× base recipe FE** (no rate cap, must be paid in full), using external FE first and topping up from the hatch's ME network; switch to **External FE only** from the Controller or any formed hatch.
* **Lightning & Substitution**: Costs at least **1 HV Lightning** per operation (higher base costs apply). Built-in **4 HV → 1 EHV** one-way substitution and mixed payment require no collapse matrix.

## Supported Recipes & Process Cores

Ordinary T1–T4 factories run all [Overload Processing Factory](overload-processing-factory.md) recipes by default. Patterns are verified on first use against actual inputs and complete outputs (including byproducts and fluids at the same whole multiple); removing a Process Core disables its category.

| Process Core | Unlocked Recipe Category |
|--------------|--------------------------|
| <ItemLink id="ae2lt:large_factory_simulation_process_core" /> | [Lightning Simulation Room](lightning-simulation-chamber.md) |
| <ItemLink id="ae2lt:large_factory_assembly_process_core" /> | [Lightning Assembly Chamber](lightning-assembly-chamber.md) |
| <ItemLink id="ae2lt:large_factory_catalyzer_process_core" /> | [Crystal Catalyzer](crystal-catalyzer.md) (with Crystal Hatch) |

<OptionalSection modId="advanced_ae">
* **AdvancedAE**: Compatible Reaction Chamber recipes are automatically included in the base ordinary catalog with no Process Core required.
</OptionalSection>

<OptionalSection modId="neoecoae">
* **NeoECO AE**: Insert <ItemLink id="ae2lt:large_factory_integrated_workstation_process_core" /> to unlock Integrated Working Station recipes.
</OptionalSection>

<OptionalSection modId="ae2cs">
* With **AE2 Crystal Science** installed, insert <ItemLink id="ae2lt:large_factory_crystal_aggregator_process_core" /> for Crystal Aggregator recipes or <ItemLink id="ae2lt:large_factory_crystal_pulverizer_process_core" /> for Crystal Pulverizer recipes.
</OptionalSection>

<OptionalSection modId="extendedae">
* **ExtendedAE**: Insert <ItemLink id="ae2lt:large_factory_crystal_assembler_process_core" /> to unlock Crystal Assembler recipes.
</OptionalSection>

## Firmament Formation

Inside an End starship's bounds, build the 3×3×3 structure **in place** around an emptied natural **Firmament Conversion Core** with at least 1 Pattern Hatch on the rear face (cores outside a starship cannot form):

* **Dedicated Scope**: Firmament Conversion recipes only; Process Core, Crystal, and Energy Hatches are inactive, so only Pattern Hatches and Casings are needed.
* **Fixed Specification**: **1,024 operations/tick**, **0 processing FE**, and **1 EHV Lightning** per operation (4 HV substitution supported).
* **Core Behavior**: Standalone processing and external I/O pause while formed and resume once dismantled; starship rewards are unaffected.

## Output Delivery & Resource Recovery

* **Output Delivery**: Feeds subsequent crafting steps directly when paired with high-speed systems like the [Tianshu Supercomputer](../tianshu/tianshu-index.md); standard CPUs receive outputs via the hatch's ME network.
* **Recovery Capsule**: If storage fills or connectivity drops, undelivered resources stay in the hatch and auto-return once the original network recovers (pausing new work until cleared). Switching networks blocks auto-return to prevent mixing—click **Export recovery** on the hatch toolbar to extract them. Breaking a hatch with held resources or an energized Controller also drops a <ItemLink id="ae2lt:large_factory_recovery_capsule" /> (external FE is converted to AE). Right-click any connected hatch to return contents; leftovers remain in the capsule, and copying never duplicates resources.
