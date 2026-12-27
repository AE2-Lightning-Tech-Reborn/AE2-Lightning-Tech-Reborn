---
navigation:
  title: Crystal Catalyzer
  icon: ae2lt:crystal_catalyzer
  parent: machines/machines-index.md
item_ids:
  - ae2lt:crystal_catalyzer
---

# Crystal Catalyzer

<Row>
  <BlockImage id="ae2lt:crystal_catalyzer" scale="4" />
</Row>

Insert a catalyst, select **Crystal** or **Dust** mode, and supply the fluid, FE and Lightning the recipe requires. Catalysts are reusable and also work in the Crystal Hatch of a [Large Overload Processing Factory](large-overload-factory.md).

## Capacity and Output

| Catalyst Slot | Output Slot | Fluid Tank | Energy Buffer |
|---------------|-------------|------------|---------------|
| 256 | 16,384 | 16,000 mB | 1,000,000 FE |

Each complete set of catalysts runs one batch in parallel. Output slot capacity limits the number of batches. Processing pauses if the remaining space is too small. A <ItemLink id="ae2lt:lightning_collapse_matrix" /> gives **8×** output on recipes where it is optional.

* **Permanent budding blocks** normally take at least 2 seconds per cycle. Each yields four times the drops from mining its mature cluster with an unenchanted diamond pickaxe.
* **GeOre budding blocks** require a matrix and take at least 8 seconds per cycle. Each produces 4 shards. The matrix grants no extra output. Removing it pauses processing.

Each cycle uses one recipe’s worth of fluid and Lightning, regardless of batch count. The recipe sets the FE cost and cycle time.

## Automation

Choose an output side and enable auto-eject. Install a <ItemLink id="ae2:redstone_card" /> to ignore redstone or run with or without a signal. A redstone pause preserves progress and keeps auto-eject active.

<OptionalSection modId="appflux">
The Catalyzer can draw FE automatically from a connected ME network.
</OptionalSection>
