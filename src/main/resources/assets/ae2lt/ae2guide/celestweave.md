---
navigation:
  title: Celestweave
  icon: ae2lt:celestweave_core
  parent: devices-index.md
  position: 20
item_ids:
  - ae2lt:celestweave_oculus
  - ae2lt:celestweave_core
  - ae2lt:celestweave_conduit
  - ae2lt:celestweave_stride
  - ae2lt:module_night_vision
  - ae2lt:module_water_breathing
  - ae2lt:railgun_module_acceleration
  - ae2lt:railgun_module_range
  - ae2lt:module_compensation
  - ae2lt:module_matrix_shield
  - ae2lt:module_phase_shield
  - ae2lt:module_overload_protection
  - ae2lt:module_multidimensional_protection
  - ae2lt:module_purification
  - ae2lt:module_creative_flight
  - ae2lt:module_phase_flight
  - ae2lt:module_phase_lock
  - ae2lt:phase_lock_projection
  - ae2lt:module_dig_affinity
---

# Celestweave

<ItemGrid>
  <ItemIcon id="ae2lt:celestweave_oculus" />
  <ItemIcon id="ae2lt:celestweave_core" />
  <ItemIcon id="ae2lt:celestweave_conduit" />
  <ItemIcon id="ae2lt:celestweave_stride" />
</ItemGrid>

**Celestweave** is a four-piece modular armor set consisting of **Celestweave Oculus** (Helmet), **Celestweave Core** (Chestplate), **Celestweave Conduit** (Leggings), and **Celestweave Stride** (Boots). Install an Ultimate Overload Core and modules into each piece at the [Overload Device Workbench](devices-index.md), then configure them in the **Overload Device** menu (<KeyBind id="key.ae2lt.open_config" />).

## Energy Capacity

Each piece starts with a **10,000,000 FE** internal buffer and accepts 1 Energy Module:

| Energy Module | FE Capacity per Piece |
|---------------|----------------------:|
| None | 10,000,000 FE |
| Energy Module T1 | 1,000,000,000 FE |
| Energy Module T2 | 5,000,000,000 FE |
| Energy Module T3 | 20,000,000,000 FE |

## Modules by Piece

Each piece accepts any number of compatible modules, with one choice per exclusive group. Press <KeyBind id="key.ae2lt.open_config" /> and open **Equipment Settings → Modules**. Select a module name to expand its controls. Each eligible piece accepts one Speed, Distance and Lightning Compensation module. A single bank original can serve multiple pieces with separate settings.

| Piece | Speed | Distance | Dedicated modules |
| --- | --- | --- | --- |
| Oculus | — | — | Visual Enhancement, Life Support |
| Core | Base mining speed | Block and entity reach | Purification, Phase Lock, one shield tier |
| Conduit | Walking, sprinting and sneaking | Jump and step height | Creative Flight or Phase Flight |
| Stride | Underwater movement and swimming | Dash with <KeyBind id="key.ae2lt.dash" /> | Mining affinity |

* **Visual Enhancement** controls night vision and fog removal separately for a shared 2,000 FE/t. Turning night vision off preserves potion effects.
* **Life Support** controls water breathing, hunger, saturation and healing independently. Server healing defaults to off.
* **Movement**, mining, jump height and dash use 0.5, 1, 1.5, 2, 3 or 4 times the base value. Step height uses 0.6, 1, 1.5, 2 or 3 blocks. Dash costs 50,000 FE with a two-second cooldown. Mining affinity offsets underwater and airborne penalties and stacks with chestplate speed.
* **Reach** displays additional blocks of range for blocks and entities respectively. Choose +2 / +1, +4 / +2 or +8 / +4.
* **Flight** lets you double-tap Space to hover and use Space or Shift to rise or descend. With Elytra flight enabled, hold Space to boost while gliding. Phasing can be off, limited to creative flight or extended to gliding.
* **Purification** removes and blocks eligible harmful effects and puts out fires.

<OptionalSection modId="ad_astra">

Life Support adds personal oxygen and temperature control. Each costs 1,000 FE/t. Ambient conditions apply again when the corresponding control or helmet shuts down.

</OptionalSection>

<OptionalSection modId="mekanism">

Purification blocks radiation and clears stored dose once per second, reaching baseline in up to 60 pulses. The larger of environmental and internal healing applies, capped at 10 health per second. Every shield tier absorbs lasers and recharges the chestplate before other pieces at the server's configured efficiency.

</OptionalSection>

## Shield Costs, Undying & Substitution

* **Matrix Shield** blocks environmental damage, including Elytra collisions, and reduces ordinary damage by 80% and hard damage by 50%. All shields extinguish fire and can reflect 30% of eligible damage for 5,000 FE per point reflected.
* **Phase Shield**: On successful payment, absorbs the first **1,024 damage** of each hit, then reduces the remainder by **80%** for ordinary damage or **50%** for hard damage. It cancels all environmental damage and automatically extinguishes fire. No Matrix Shield is needed.
  * Only the first 1,024 points per hit cost **20,000 FE + 2 Extreme High Voltage Lightning** per point. Within each fixed **20-tick** window, you pay only the increase over the highest previous charge, up to **20,480,000 FE + 2,048 EHV** in total. Billing resets when the window ends.
  * For example, ordinary hits of 512, 2,048 and 1,024 in one window leave 0, 204.8 and 0 damage after shielding. You pay for 512, 512 and 0 points respectively.
* **Overload Protection**: Shield absorption and death prevention share a fixed **20-tick** billing window:
  * Standard shielding only pays the incremental difference up to the window's highest hit, capped at **2 GFE** and **1,024 EHV** per window.
  * Death prevention scales with triggers within the window, up to **20 GFE** and **16,384 EHV**.
* **Multidimensional Protection**: Requires no shield or death-prevention billing cost.
* **Lightning Compensation** on any piece covers the whole suit. It spends available EHV first, then 16 HV per missing EHV. Extra copies do not stack. Handheld equipment needs its own module.

## Phase Lock Module

Installed on the chestplate, **Phase Lock** exposes four independent controls in the **Overload Device** menu:

* **Armor Lock**: Stores your true armor in a protected private slot while displaying **Phase-Locked Projections** in the armor slots. Tampered projections are rebuilt at resource cost; if resources run out, the lock disengages and restores the real armor.
* **Flight Lock**: Preserves permitted flight states against external interruption.
* **Block External Forces**: Resists external pulls and forced displacement.
* **Block External Teleports**: Blocks external forced teleports by source.

## Player-Owned Entities

Living entities directly owned by a player can wear Celestweave armor and run supported modules:

* The server ticks armor power, Lightning billing, and supported passive/defensive modules directly on the entity—even while the owner is offline.
* Look directly at a worn owned entity within reach and press **Open Overload Device Config** (<KeyBind id="key.ae2lt.open_config" />) to configure its equipment.
* Only entity-compatible options are shown; player-input features remain exclusive to player wearers.
