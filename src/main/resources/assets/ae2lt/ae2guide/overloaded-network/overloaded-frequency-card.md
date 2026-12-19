---
navigation:
  title: Overloaded Frequency Card
  icon: ae2lt:overloaded_frequency_card
  parent: overloaded-network/overloaded-network-index.md
item_ids:
  - ae2lt:overloaded_frequency_card
---

# Overloaded Frequency Card

<ItemImage id="ae2lt:overloaded_frequency_card" scale="2" float="left" />

**Shift + right-click an Advanced Wireless Overloaded Controller** to bind its frequency. Right-click air to choose a frequency or configure automatic connections. **Shift + right-click air** clears the binding and keeps your mode and settings.

## Manual connections

Hold the card or a wireless terminal containing it. **Shift + scroll** cycles modes. Check the card tooltip for the current mode. Right-click a device or aim at it and press <KeyBind id="key.ae2lt.toggle_frequency_card_link" />.

| Mode | Action |
|---|---|
| **ME** | Toggle the ME link for the entire physical cluster containing the device, part or cable. |
| **FE** | Toggle wireless power for this device only. |
| **ME + FE** (default) | Add missing links the device supports. Once complete, use again to remove the links the card controls. |

For example, right-clicking an ME-connected machine in **ME + FE** mode adds only the missing FE supply. To remove just the power link, switch to **FE** and right-click again.

## Automatic connections on placement

Set **ME network** and **FE power** separately in the card screen. Placement ignores the manual mode. Turning off either option leaves existing links intact.

ME and FE each select a card with the corresponding option enabled. Priority runs from main hand to offhand, accessories, hotbar, backpack and terminal upgrades. A tie at the highest eligible priority skips only the affected connection. Hold the desired card to give it priority.

<OptionalSection modId="ae2wtlib">
Install the card in a compatible wireless terminal and open its settings from the terminal toolbar.
</OptionalSection>

<OptionalSection modId="curios">
Equip the card in its Curios slot to use the link shortcut and automatic placement without taking up a hotbar slot.
</OptionalSection>

<OptionalSection modId="appflux">
## Wireless FE power

Store FE in the main network to supply machines across dimensions. The card checks the clicked face first, then the other faces. Automatic placement verifies that a machine can receive and store FE. If verification fails, try a manual **FE** connection.

**Ctrl + right-click** always toggles FE alone for identical machines connected face to face in loaded chunks. Groups larger than **8,192** cancel before changes begin. An interruption during execution leaves completed changes in place.

ME interfaces and pattern providers cannot receive wireless FE from the card. Use an induction card to supply adjacent machines or an [Overloaded Power Supply](overloaded-power-supply.md) within the same dimension.
</OptionalSection>

## Troubleshooting ME links

* Check that you own the card, have frequency access and the advanced controller is online. Pending links resume when the controller reloads.
* Form multiblocks before connecting them. Targets need an ME node. Controllers cannot be targets.
* Clusters on the same frequency retain their links when merged or split. Joining clusters on different frequencies pauses conflicting links. Separate the clusters or use the matching card in **ME** mode to remove an unwanted link.
