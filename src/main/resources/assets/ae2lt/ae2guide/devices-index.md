---
navigation:
  title: Overload Devices
  icon: ae2lt:overload_device_workbench
  parent: index.md
  position: 55
item_ids:
  - ae2lt:overload_device_workbench
  - ae2lt:phase_device_workbench
---

# Overload Devices & Workbenches

<ItemGrid>
  <ItemIcon id="ae2lt:overload_device_workbench" />
  <ItemIcon id="ae2lt:phase_device_workbench" />
</ItemGrid>

The **Overload Device Workbench** and **Phase Device Workbench** are the assembly, network-binding, and module-management stations for [Celestweave](celestweave.md) armor, the [Electromagnetic Railgun](electromagnetic-railgun.md), and [Tiangong](tiangong.md).

<SubPages />

## Workbench Tiers

* **Overload Device Workbench**: Provides the **Assembly** view for installing/uninstalling physical modules, managing internal module storage (Enchantment / Mythic modules), and upgrading modules. It can uninstall a Phase Module, but cannot install one or manage a phase bank.
* **Phase Device Workbench**: Upgraded workbench retaining all assembly features while adding **Phase Bank** and **Missing Parts** tabs to install <ItemLink id="ae2lt:phase_module" />, share stored originals across linked gear, and request missing craftable modules from the ME network.

## Assembly & Network Binding

1. **Connect to ME**: Place the workbench on the ME network supplying Lightning (and optionally FE), and keep its chunk loaded.
2. **Bind Device**: Inserting Celestweave armor, an Electromagnetic Railgun, or Tiangong records the workbench's dimension and coordinates as its network anchor. The bottom-left 2×2 armor slots mirror your equipped armor and support `Shift + Click` swapping.
3. **Install Core**: Insert 1 <ItemLink id="ae2lt:ultimate_overload_core" /> into the core slot. Every piece requires its own core (cores are not stored or shared in phase banks); uninstall all modules before removing the core.
4. **Install & Uninstall Modules**:
   * Modules placed in the module input slot install at **1 module per 20 ticks (1 second)**.
   * Click the remove button on an installed module to uninstall 1, or **`Shift + Click`** to uninstall the entire stack. For modules with internal storage, click **Manage**, double-click, or empty-hand right-click to open their contents (or place the module directly into the device slot for standalone management).

## Phase Bank & Projection

* **Linking & Exclusivity**: <ItemLink id="ae2lt:phase_module" /> can only be installed in a Phase Device Workbench. It keeps the Ultimate Overload Core but is mutually exclusive with other physical modules. Linked gear projects modules from the bank without copying or consuming originals.
* **Bank Scope**: When the workbench's ME network has an Overloaded Frequency, the phase bank is shared by that frequency (members can use it; owners and admins manage originals). Otherwise, the bank belongs to that workbench (persisting when broken and replaced).
* **Storage & Projection Rules**: Each bank holds up to 128 slots, capping each module type at the single-piece installation limit. Stackable modules automatically project up to the lower of the gear limit and bank stock; mutually exclusive upgrade groups automatically project the highest available tier (Energy, Protection, Flight, Execution).
* **Missing Parts Ordering**: The **Missing Parts** tab calculates shortages for selected phases and submits ME crafting jobs for checked craftable modules (crafting only; finished items must still be installed or stored).

## Recharging

Each FE-powered Overload Device carries its own internal FE buffer and can be charged directly in external FE chargers.

<OptionalSection modId="appflux">
With Applied Flux installed, network-bound devices can also recharge automatically from FE stored in their bound ME network.
</OptionalSection>

## Equipment Settings & Phase Wheel

* **Equipment Settings** (<KeyBind id="key.ae2lt.open_config" />, default `G`): Unified configuration UI for held or worn Tiangong, Celestweave armor, and Electromagnetic Railgun—covering forms, mining, modules, enchantments, mythic options, phase presets (up to 16), groups, and share codes. Looking at an owned entity wearing Celestweave opens its entity-specific configuration UI.
* **Tiangong and Phase Wheel** (<KeyBind id="key.ae2lt.phase_wheel" />, default `X`): Tap to return Tiangong to Auto form; hold for 5 ticks to open the radial wheel for forms and named phases.

### Troubleshooting Order

If a module or weapon mode does not activate, verify in order:

1. **Equipped & Enabled**: The piece is equipped (or held in mainhand) and the module is enabled in **Equipment Settings**.
2. **Core Installed**: An **Ultimate Overload Core** is installed.
3. **Bound Network & Phase Bank**: The bound workbench chunk is loaded and the ME network is online with required Lightning; if using a Phase Module, ensure the required originals are in the linked phase bank.
4. **Energy**: The device has sufficient FE in its buffer.
