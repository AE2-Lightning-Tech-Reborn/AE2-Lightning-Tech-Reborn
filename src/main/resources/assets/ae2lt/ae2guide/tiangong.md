---
navigation:
  title: Tiangong
  icon: ae2lt:tiangong
  parent: devices-index.md
  position: 30
item_ids:
  - ae2lt:tiangong
  - ae2lt:phase_module
  - ae2lt:enchantment_module
  - ae2lt:constant_mining_module
  - ae2lt:trident_form_module
  - ae2lt:mace_form_module
  - ae2lt:railgun_form_module
---

# Tiangong

<ItemImage id="ae2lt:tiangong" scale="2" float="left" />

**Tiangong** is an unbreakable multi-form modular tool supporting automatic/fixed forms, exact mining-time control, enchantment modules, and shared phase banks. Install 1 <ItemLink id="ae2lt:ultimate_overload_core" /> in an [Overload Device Workbench](devices-index.md) before use; Railgun form also requires an ME network binding.

## Forms

* **Base Forms**: Auto, Pickaxe, Axe, Shovel, Hoe, Shears, Sword, and Wrench. Fixed forms inherit the corresponding tool's mining rules, attributes, and right-click interactions; Wrench form applies to AE2 devices only.
* **Auto Form**: Matches mining and right-click interactions according to the enabled list and priority order in **Equipment Settings**. By default, Pickaxe, Axe, Shovel, Hoe, and Sword are enabled for mining, and Axe, Hoe, and Shovel for right-click; Shears and Wrench start disabled.
* **Module-Unlocked Forms**:
  * **Trident Form** (requires <ItemLink id="ae2lt:trident_form_module" />): Throws a non-pickup phase projection carrying active enchantments (excluding Loyalty) while the tool stays in hand; Riptide works normally.
  * **Mace Form** (requires <ItemLink id="ae2lt:mace_form_module" />): Uses standard mace attacks and smash bonuses.
  * **Railgun Form** (requires <ItemLink id="ae2lt:railgun_form_module" />): Uses the [Electromagnetic Railgun](electromagnetic-railgun.md) beam, charging, and energy mechanics; includes built-in Overload Core functionality, though an Ultimate Overload Core is still required.

Tiangong retains its form appearance when unequipped; projected enchantments and modules from a phase bank are suspended while not held.

## Mining Time

For valid breakable blocks, break time is calculated in whole ticks (zero-hardness blocks follow vanilla behavior):

`max(1, ceil(30 × hardness × a) + b)`

* **Hardness Factor `a`**: Defaults to `0.1`, step `0.001`, maximum `1`. Active Efficiency level `L > 0` (including active gem bonuses) lowers the minimum to `1 / (9 + L² + 1)` rounded to 3 decimal places (minimum `0.001`), without altering your current setting. Installing a <ItemLink id="ae2lt:constant_mining_module" /> unlocks `a = 0`.
* **Fixed Extra Time `b`**: Integer `0–200` ticks.
* **Auto Form Fallback**: When mining forms are enabled, blocks with no dedicated efficient tool and no required tool tag also follow this formula without changing drops.

## Available Modules

Tiangong accepts two Compute and two Acceleration modules, and one of each other compatible module. Linking it to a [Phase Device Workbench](devices-index.md) with a <ItemLink id="ae2lt:phase_module" /> switches it to phase-bank projection. Melee modules do not require Railgun form.

| Module | Effect |
|--------|--------|
| **Constant Mining Module** | Lowers the minimum hardness factor `a` to `0` |
| **Trident Form Module** | Unlocks Trident form |
| **Mace Form Module** | Unlocks Mace form |
| **Railgun Form Module** | Unlocks Railgun form (includes Overload Core functionality) |
| **Overload Compute Module** | Up to +16 melee damage per module, in steps of 1 |
| **Overload Acceleration Module** | Up to +5.0 melee speed per module, in steps of 0.1 |
| **Overload / Multidimensional Execution Module** | Exclusive. Sets base melee damage to 300 / ∞ respectively. A bank with both projects Multidimensional |
| **Energy Module** | One tier at a time: T1 / T2 / T3 provide 100M / 500M / 2,000M FE |
| **Magnet Module** | Collects this device's own drops with separate pickup and ME filters |
| **Enchantment Module** | Stores enchanted books and toggles individual enchantments in **Equipment Settings** |
| **Phase Module** | Links to a Phase Device Workbench bank; mutually exclusive with other physical modules (keeps the Ultimate Overload Core) |

### Melee and Execution

Expand Compute or Acceleration in **Equipment Settings → Modules**. Click the number to enter a bonus or use the arrows to adjust it. Phases save both switches and values. Railgun form uses the same modules for chaining and charging instead of adding melee bonuses to shots.

Turning execution off retains base damage: **332** with Overload and two maxed Compute modules, or maximum finite float damage through normal direct hits with Multidimensional. Execution mode is shared with Railgun form. Melee execution only affects the directly hit living target, not sweeps, thrown tridents or secondary damage.

* **Overload** tracks health across healing in normal and forced modes. Percentage mode instead adds ordinary damage at the highest charge tier's rate (20% of max health by default). Each activation costs **20M FE**. With the default 1M FE buffer, install and charge an energy module first. Low power does not remove base damage.
* **Multidimensional** triggers death immediately. Forced mode also removes non-player targets. No extra FE or percentage mode.

### Magnet Filters

Expand Magnet and edit the pickup and ME filters. Click a sample in your inventory, then a virtual slot; right-click to clear. Each 27-slot list matches item types and has its own allow/deny mode. Copy and swap change only slot contents. Both lists default to empty deny lists and are stored on the device.

Rejected pickups stay on the ground. In ME-first mode, rejected ME items and network overflow go to inventory; excess stays on the ground. The magnet does not collect unrelated drops or XP.

### Enchantment Module

* Tiangong cannot be enchanted via Enchanting Tables, Anvil book combining, or Grindstones (Anvils still allow renaming or clearing custom names with an empty right slot).
* Open the module in a workbench to store or withdraw whole enchanted books (128-slot capacity; books are not merged or upgraded; duplicate enchantments use the highest stored level; conflicting enchantments may coexist in storage).
* All forms share one enchantment selection. Enchantments incompatible with the active form pause automatically and resume when switching back; Railgun form supports **Looting** only.

<OptionalSection modId="apotheosis">
### Mythic Enhancement Module (Apotheosis)

With Apotheosis installed, Tiangong, Celestweave armor, and the standalone Electromagnetic Railgun can install or project a <ItemLink id="ae2lt:mythic_module" />:

* **Firmament Ascension**: Spend 64 Firmament Marrow in the workbench's Manage tab at any upgrade level. Ascension is permanent, keeps your settings and sets base strength to 100%. Firmament grants 8 stat, 5 basic effect and 3 ability slots, with up to 16 Malice sigils. Normal affix strength has 10 ranks. Make each Marrow in the Lightning Assembly Chamber from 64 Godforged Pearls, 64 Firmament Superconducting Wires, 4 Lightning Collapse Matrices, 1 Perfect Gem of Breach and 2 Entangled Topological Lattices.
* **Sockets & Gems**: Mythic has 4 sockets and stores 4 ordinary or 1 unique gem per type and purity. Firmament has 8 sockets and stores 8 ordinary or 2 unique gems per type and purity. Mythic allows one unique gem per type across purities. Firmament allows two for attributes, enchantments, damage reduction, durability, Mage Slayer, drop conversion and frozen drops. Other effects still allow one. For example, two Verdant Ruin gems work on a sword, but only one provides area mining on a pickaxe. Each damage reduction applies to the remaining damage.
* **Enhancement & Sigils**: Upgrade module strength at a workbench from 20% to 100% in 20% steps, costing **64 Sigils of Enhancement** and **600 experience levels** per step. At full strength, install either sigil first. You can install multiple **Sigils of Malice**. Each lets you select one active level-dependent affix in G to boost to 2.0 for one extra affix slot. A single **Sigil of Supremacy** raises affixes set to the highest rank to 1.5 and removes the extra slot cost of all Malice boosts.
* **Category & Protection**: Fixed forms map to their vanilla tool loot categories, Auto uses the highest-priority enabled tool category, and Railgun form maps to melee; incompatible gems and affixes pause automatically. Tiangong and the Railgun are blocked from Apotheosis Reforging, Augmenting, Salvaging, and Smithing recipes.
</OptionalSection>

## Controls & Quick Switching

* **Equipment Settings** (<KeyBind id="key.ae2lt.open_config" />, default `G`): Configure forms and priorities, mining parameters, modules, enchantments, mythic options, phase presets (up to 16 named presets, optionally saving Tiangong's form), groups, and clipboard share codes.
* **Tiangong and Phase Wheel** (<KeyBind id="key.ae2lt.phase_wheel" />, default `X`):
  * **Tap**: Return Tiangong to Auto form.
  * **Hold (5 ticks)**: Open the split radial wheel. The upper outer ring selects forms; the lower outer ring selects named phases (scroll while pointing in the lower half to flip pages). The upper center returns to Auto form; the lower center restores the current custom setup. Release to confirm.
  * **Partial Apply**: Hold `Shift` while releasing on a named phase to apply available parts when items are missing, without overwriting the saved preset requirements.
* **Equipment Shortcuts**: Up to 8 shortcut slots (`key.ae2lt.phase_slot_1`–`key.ae2lt.phase_slot_8`) can be bound individually in Controls.
