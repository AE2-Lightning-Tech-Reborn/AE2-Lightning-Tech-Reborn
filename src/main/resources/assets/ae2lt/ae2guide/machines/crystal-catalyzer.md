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

Each set of catalysts runs one batch in parallel without increasing fluid or Lightning costs. Output capacity limits the batch count. Processing pauses if the output won’t fit.

Install a <ItemLink id="ae2lt:lightning_collapse_matrix" /> for **8×** output. Recipes that require the matrix get no bonus and pause if you remove it.

## Automation

Choose an output side and enable auto-eject. Install a <ItemLink id="ae2:redstone_card" /> to ignore redstone or run with or without a signal. A redstone pause preserves progress and keeps auto-eject active.

<OptionalSection modId="appflux">
The Catalyzer can draw FE automatically from a connected ME network.
</OptionalSection>
