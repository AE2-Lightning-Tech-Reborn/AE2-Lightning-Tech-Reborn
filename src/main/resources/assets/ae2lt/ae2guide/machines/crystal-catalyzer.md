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

The **Crystal Catalyzer** continuously duplicates crystals or crystal dust using fluid and power without consuming the catalyst; late-game setups can also run catalysis via a [Large Overload Processing Factory](large-overload-factory.md)'s Crystal Hatch.

## Slots and Capacity

| Property | Value |
|----------|-------|
| Catalyst Slot Limit | 256 (never consumed) |
| Output Slot Limit | 16,384 |
| Fluid Tank & Fluids | 16,000 mB; uses the recipe's fluid (usually Water, or mod-specific fluids) |
| Energy & Lightning | 1,000,000 FE buffer; consumes recipe FE and Lightning |
| Matrix Slot | 1 <ItemLink id="ae2lt:lightning_collapse_matrix" /> for **8×** output |
| Cycle Duration | Defined by recipe (~20 ticks min for common Crystal recipes, ~40 ticks for Dust) |
| Output per Cycle | Base output × parallel count × (8 if Matrix installed) |
| Upgrade Slot | 1 AE2 <ItemLink id="ae2:redstone_card" /> |

## Crystal Catalyzer Mechanics

* **Modes**: Toggle between **Crystal** and **Dust** modes in the UI; both share the catalyst slot, fluid tank, and output slot. The catalyst is **never consumed**.
* **Parallelism & Costs**: Parallel count equals `floor(catalysts / required catalysts)`, capped by output slot capacity. Regardless of parallelism, each cycle pays only **one single share of fluid and Lightning**, while FE and duration come from the recipe. Processing pauses if output space is full.
* **Budding Block Routes**: Non-degrading budding blocks such as Flawless Budding Overload Crystal and Flawless Budding Certus Quartz yield a base output of 16 (resolved dynamically from the mature cluster loot table; datapack changes producing multiple distinct items or empty drops invalidate the recipe). On a default 20-tick Flawless Budding recipe:
  * 1 block without Matrix: **16** per cycle.
  * 1 block with Matrix: **128** per cycle.
  * 128 blocks with Matrix: **16,384** per cycle (requires continuous output extraction to sustain throughput at 20 TPS).
* Eligible variants include GeOre budding blocks, AE2 Crystal Science budding rocks, active Create Crystal Industry budding blocks, tier 4 Data Crystal and fully budding Lattra. Budding Diamond GeOre yields 16 Diamond GeOre Shards per base cycle. ExtendedAE’s fully entroized budding block still decays. Use the AE2 Crystal Science Entro budding rock instead.
* **Redstone & Automation**: Supports side export configuration and auto-eject. With a Redstone Card installed, pausing preserves progress while finished outputs can still auto-export.

<OptionalSection modId="appflux">
### Network FE Refill

With Applied Flux installed, the Crystal Catalyzer can automatically refill its 1,000,000 FE internal buffer from FE stored in the connected ME network in addition to external FE cables.
</OptionalSection>

<OptionalSection modId="oritech">
### Oritech Fluid Recipes

With Oritech installed, specific catalyst recipes (such as Fluxite Block and Uranium Crystal) require dedicated Oritech fluids rather than Water; check your recipe viewer for the exact fluid and amount.
</OptionalSection>

<OptionalSection modId="justdirethings">
### Just Dire Things Fluid Recipe

With Just Dire Things installed, Time Crystal catalyst recipes require a dedicated fluid rather than Water; check your recipe viewer for exact fluid requirements.
</OptionalSection>
