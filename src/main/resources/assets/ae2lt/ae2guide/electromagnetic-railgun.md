---
navigation:
  title: Electromagnetic Railgun
  icon: ae2lt:electromagnetic_railgun
  parent: devices-index.md
  position: 10
item_ids:
  - ae2lt:electromagnetic_railgun
  - ae2lt:railgun_module_charge
  - ae2lt:module_compensation
  - ae2lt:railgun_module_compute
  - ae2lt:railgun_module_acceleration
  - ae2lt:railgun_module_ehv_beam
  - ae2lt:railgun_module_range
  - ae2lt:railgun_module_overload_execution
  - ae2lt:railgun_module_multidimensional_execution
  - ae2lt:energy_module_t1
  - ae2lt:energy_module_t2
  - ae2lt:energy_module_t3
---

# Electromagnetic Railgun

<ItemImage id="ae2lt:electromagnetic_railgun" scale="2" float="left" />

The **Electromagnetic Railgun** is a network-bound modular weapon offering continuous beam fire and three-tier charged shots. Bind it to an ME network and install an <ItemLink id="ae2lt:ultimate_overload_core" /> in the [Overload Device Workbench](devices-index.md) before firing.

## Core Requirements

* **Ultimate Overload Core (Base Requirement)**: Required to operate the weapon and fire the **standard continuous beam** (hold Attack in mainhand).
* **Charge Module** unlocks three charge tiers. Hold Use to charge and release to fire. The continuous beam works independently.
* **Lightning Compensation Module** spends available EHV first and uses 16 HV per missing EHV. If the combined supply is insufficient, neither is spent.

## Firing Modes & Default Values

> Values below are base defaults; actual combat output depends on installed modules, server configuration, and target defenses. Base range is **64 blocks**.

### Continuous Beam (Hold Attack)

| Beam Mode | Default Per Pulse (Every 2 Ticks) | Lightning Cost | Requirement |
|-----------|----------------------------------:|----------------|-------------|
| **Standard Beam** | 20 base damage · 400 FE | 1 High Voltage prepaid per 8 consecutive pulses | Ultimate Overload Core installed |
| **EHV Beam** | 200 base damage · 4,000 FE | 16 Extreme High Voltage per pulse | **Extreme High Voltage Beam Module** installed and toggled on in **Equipment Settings** (uses Lightning Compensation if available) |

Releasing and pressing Attack starts a new payment cycle.

### Charged Shots (Hold Use, Release to Fire)

Charging draws continuous FE while holding. Impacts include splash damage, recoil, thunderstorm bonuses, and electromagnetic stun (**wearing a full Celestweave armor set eliminates charged-shot recoil**):

| Charge Tier | Base Charge Time | Default Base Damage | Cumulative Tier Cost (plus charging drain) |
|-------------|-----------------:|--------------------:|-----------|
| **EHV1** | 10 ticks | 100 | 8,000 FE + 32 EHV Lightning |
| **EHV2** | 24 ticks | 300 | 40,000 FE + 96 EHV Lightning |
| **EHV3** | 40 ticks | 600 | 200,000 FE + 256 EHV Lightning |

Tiers charge only the difference on upgrade, with no extra fee on release or refund on cancel. If resources run short, the last paid tier is kept (or charging stops before EHV1).

## Damage & Execution Range

* **Chains**: Jump only between living targets (excluding armor stands) and never carry execution. Max jump distance is 16 blocks for beams and 20 / 26 / 32 blocks by charge tier (+4 blocks in open-sky thunderstorms).
* **Charged Splash**: 5.5 / 8 / 12-block radius by tier, hitting non-living entities such as end crystals, vehicles, and item frames. When disabled, full-charge direct hits still emit a 10-block pulse (+1.5 blocks per Compute Module).
* **Full-Charge Execution**: Triggers on direct hits, or within **6 blocks** of impact (including vertical distance) when splash is enabled. Only Forced Death removes surviving non-living entities (e.g. end crystals); percentage damage requires targets with health.

## Energy Capacity & Modules

Base capacity is **1,000,000 FE**, expanding to **100,000,000**, **500,000,000**, or **2,000,000,000 FE** with Energy Module T1, T2, or T3.

| Module | Max | Effect |
|--------|----:|--------|
| **Charge Module** | 1 | Unlocks all three charge tiers |
| **Lightning Compensation Module** | 1 | Uses 16 HV per missing EHV |
| **Extreme High Voltage Beam Module** | 1 | Enables EHV Beam toggle in **Equipment Settings** |
| **Compute Module** | 2 | Enhances chaining and targeting behavior |
| **Speed Module** | 2 | Reduces charge duration |
| **Distance Module** | 2 | Extends effective range beyond the 64-block base |
| **Magnet Module** | 1 | Collects only this device's drops with the same pickup and ME filters as [Tiangong](tiangong.md) |
| **Overload Execution / Multidimensional Execution Module** | Exclusive (1 of 2) | Select execution mode in **Equipment Settings**: **Overload Execution** in Percentage mode adds **5% / 10% / 20%** max-HP bonus damage across EHV1/EHV2/EHV3 (subject to standard damage resolution and extra FE); **Multidimensional Execution** has no percentage tiers, upgrades execution behavior, and preserves original firing costs |
| **Enchantment Module** | 1 | Stores enchanted books and toggles individual enchantments (**Looting** only for Railgun); once installed, blocks Enchanting Tables, Anvil book combining, and Grindstones (Anvil renaming with an empty right slot still works) |
| **Phase Module** | 1 | Links to a [Phase Device Workbench](devices-index.md) bank to project shared modules, enchantments, and upgrades; mutually exclusive with other physical modules (keeps the Ultimate Overload Core) |

<OptionalSection modId="apotheosis">
### Mythic Enhancement (Apotheosis)

With Apotheosis installed, both the standalone Railgun and Tiangong's Railgun form support the <ItemLink id="ae2lt:mythic_module" /> (mapped to the melee loot category):

* Supports compatible gems and raycast-integrated affixes: **attack damage attributes (Violent / Murderous)**, **Executing**, and **Telepathic** (requires mainhand).
* Blocked from Apotheosis Reforging, Augmenting, Salvaging, and Smithing recipes. See [Tiangong](tiangong.md) for module enhancement and sigil rules.
</OptionalSection>

## Tiangong Railgun Form

Installing a <ItemLink id="ae2lt:railgun_form_module" /> on [Tiangong](tiangong.md) unlocks Railgun form using the same beam, charging, recoil, and energy mechanics:

* The form includes all three charge tiers. Tiangong still needs an Ultimate Overload Core and an ME network binding.
* The FE buffer, network binding, and firing toggles remain stored on Tiangong itself.
* Tiangong directly accepts Compute, Speed, Distance, Lightning Compensation, Execution, Magnet and Energy modules. Distance and Lightning Compensation apply only in Railgun form. EHV Beam requires phase-bank projection.

## Configuration & Safety Toggles

Damage multipliers, PvP rules, terrain destruction, and chaining limits are governed jointly by **server configuration** and your local switches inside **Equipment Settings** (<KeyBind id="key.ae2lt.open_config" />). Beams, charged impacts, chaining, and execution each evaluate their own range and cost rules independently.
