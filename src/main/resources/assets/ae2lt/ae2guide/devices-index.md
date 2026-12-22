---
navigation:
  title: Overload Devices
  icon: ae2lt:overload_device_workbench
  parent: index.md
  position: 50
item_ids:
  - ae2lt:overload_device_workbench
  - ae2lt:phase_device_workbench
---

# Overload Devices & Workbenches

<ItemGrid>
  <ItemIcon id="ae2lt:overload_device_workbench" />
  <ItemIcon id="ae2lt:phase_device_workbench" />
</ItemGrid>

The **Overload Device Workbench** and **Phase Device Workbench** are the assembly, network-binding, and module-management stations for the [Electromagnetic Railgun](electromagnetic-railgun.md), [Celestweave](celestweave.md) armor, and [Tiangong](tiangong.md).

## Available Devices

* [Electromagnetic Railgun](electromagnetic-railgun.md) — a ranged weapon with beam fire, charged shots, chain arcs, and tactical modules
* [Celestweave](celestweave.md) — a modular armor set for movement, defense, and utility effects
* [Tiangong](tiangong.md) — an unbreakable multi-form modular tool with exact mining-time control, enchantment modules, and phase bank sharing

## Workbench Tiers

* **Overload Device Workbench**: Provides the **Assembly** view for installing/uninstalling physical modules, managing internal module storage (Enchantment / Mythic modules), and upgrading modules. It can uninstall a Phase Module, but cannot install one or manage a phase bank.
* **Phase Device Workbench**: Upgraded workbench retaining all assembly features while adding **Phase Bank** and **Missing Parts** tabs to install <ItemLink id="ae2lt:phase_module" />, share stored originals across linked gear, and request missing craftable modules from the ME network.

## Assembly

1. Place the workbench on an ME network and keep its chunk loaded.
2. Insert an overload device to bind it to that ME network automatically (the bottom-left 2×2 armor slots mirror your equipped armor and support `Shift + Click` swapping).
3. Install 1 <ItemLink id="ae2lt:ultimate_overload_core" /> in the core slot (required per piece; cores are not stored or shared in phase banks; uninstall all modules before removing the core).
4. Put compatible modules into the module input slot to install 1 every 20 ticks. Click the remove button to uninstall 1 or `Shift + Click` to uninstall the stack. Modules with internal storage can be opened via **Manage**, double-click, or empty-hand right-click (or placed directly in the device slot for standalone management).

## Phase Bank & Projection

* **Linking & Exclusivity**: <ItemLink id="ae2lt:phase_module" /> can only be installed in a Phase Device Workbench (keeps the Ultimate Overload Core, mutually exclusive with other physical modules). Linked gear projects modules from the bank without copying or consuming originals.
* **Bank Scope**: When the workbench's ME network has an Overloaded Frequency, the phase bank is shared by that frequency (members can use it; owners and admins manage originals). Otherwise, the bank belongs to that workbench (persisting when broken and replaced).
* **Storage & Projection Rules**: Each bank holds up to 128 slots, capping each module type at the single-piece installation limit. Stackable modules automatically project up to the lower of the gear limit and bank stock; mutually exclusive upgrade groups automatically project the highest available tier.
* **Missing Parts Ordering**: The **Missing Parts** tab calculates shortages for selected phases and submits ME crafting jobs for checked craftable modules (crafting only; finished items must still be installed or stored).

## Energy and Network

Each FE-powered device has its own FE buffer and can receive FE directly. If Applied Flux FE storage is available in the bound ME network, devices can also refill from that network.

Combat and armor modules may consume **High Voltage Lightning** or **Extreme High Voltage Lightning** from the same bound network. Keep enough Lightning stored before relying on active modules.

## Equipment Settings & Phase Wheel

* **Equipment Settings** (<KeyBind id="key.ae2lt.open_config" />, default `G`): Unified configuration UI for held or worn Tiangong, Celestweave armor, and Electromagnetic Railgun. Looking at an owned entity wearing Celestweave opens its entity-specific configuration UI.
* **Tiangong and Phase Wheel** (<KeyBind id="key.ae2lt.phase_wheel" />, default `X`): Tap to return Tiangong to Auto form; hold for 5 ticks to open the radial wheel for forms and named phases.
