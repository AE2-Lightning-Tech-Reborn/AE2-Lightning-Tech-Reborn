---
navigation:
  title: Tesla Coil
  icon: ae2lt:tesla_coil
  parent: lightning/lightning-index.md
item_ids:
  - ae2lt:tesla_coil
---

# Tesla Coil

<ItemImage id="ae2lt:tesla_coil" scale="2" float="left" />

The **Tesla Coil** is a two-block-tall ME networked machine that actively manufactures High Voltage Lightning or steps it up into Extreme High Voltage Lightning, writing the output directly into ME storage. It operates independently of in-world strikes captured by the [Lightning Collector](lightning-collector.md).

## Operating Modes

| Mode | Cost per Unit | Duration | Output | Requirement |
|------|--------------------|---------:|--------|-------------|
| **High Voltage** | Overload Crystal Dust ×2 + 25,000 FE | 5 ticks | 1 High Voltage Lightning | Connected to an ME network with HV storage space |
| **Extreme High Voltage** | 8 High Voltage Lightning + 500,000 FE | 5 ticks | 1 Extreme High Voltage Lightning | 1–8 <ItemLink id="ae2lt:lightning_collapse_matrix" /> in the matrix slot and EHV storage space in ME |

## Batch size and voltage step-up

HV batches depend on dust and free ME space. EHV batches can produce up to the square of the installed matrix count, limited by available HV, output space and the FE buffer per tick. Eight reusable matrices allow 64 EHV per batch for 512 HV and 32,000,000 FE at the default costs. Sustained operation needs 6,400,000 FE/t.

The coil locks the batch and costs at startup and pays over five active ticks. Mode changes and extra matrices apply next batch. Removing too many matrices pauses the batch until the installed count can support it again. The coil checks inputs and space again at completion. If ME accepts only part of the output, the coil carries the balance through dismantling and resumes delivery when placed.

## Power Supply

The Tesla Coil holds a **16,000,000 FE** internal buffer. External FE transfer is accepted up to the requested amount and remaining buffer space without an artificial per-tick intake cap.

<OptionalSection modId="appflux">
With Applied Flux installed, the Tesla Coil can also recharge its internal buffer directly from FE stored in the connected ME network when available.
</OptionalSection>

## Redstone Control

The single upgrade slot accepts an AE2 <ItemLink id="ae2:redstone_card" />, and both the upper and lower halves read redstone signals:

* Pausing preserves the locked mode, batch size, and progress until resumed.
* When automated with an ME Level Emitter watching Lightning stock, note that batches complete as a whole, so the final stored amount may slightly overshoot the emitter threshold.
