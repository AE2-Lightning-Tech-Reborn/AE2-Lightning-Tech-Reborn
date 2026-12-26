# Upgrading a world with Pigmee content

[← Documentation](../README.md) · [简体中文](pigmee-craft.zh-CN.md)

Pigmee content moved from Lightning Tech (AE2LT) to [Pigmee Craft](https://github.com/AE2-Lightning-Tech-Reborn/Pigmee-Craft/tree/1.20). New worlds can run Lightning Tech on its own. If your world contains Pigmee items, blocks or advancements from before the split, follow these steps.

## Before loading the world

1. Stop the game or server and back up the entire world and its configuration.
2. Update Lightning Tech and install a matching version of Pigmee Craft together. For multiplayer, update the server and clients.
3. Open a copy of the world first. Check inventories, storage, placed dolls and research notes. Save and reopen the copy to verify names, orientation and advancement progress before switching to the upgraded world.

**Avoid saving the old world without Pigmee Craft installed.** Minecraft may discard entries missing from the registries. If you already saved and lost content, install both mods and restore the pre-upgrade backup.

## Which mod provides what?

| Mod | Content |
| --- | --- |
| Pigmee Craft | Pigmee variants, cores, machines, storage cells, building materials, dye recipes, wearable effects, the first-join gift, research notes, rituals and related advancements |
| Lightning Tech | Both author dolls, the Overload TNT explosion trigger, Mysterious Cell rewards, the Applied Create doll lightning easter egg and the Thunderstorm Generator, Observable Black Hole and Multidimensional Expansion advancements |

Without Pigmee Craft, Mysterious Cells cannot yield research notes. The three Lightning Tech advancements sit under Lightning Collapse Matrix. Progress for those three from development versions of Pigmee Craft does not transfer to Lightning Tech.

## How IDs change

Pigmee Craft maps the affected `ae2lt:` entries to `pigmeecraft:` and handles old recipe lookups, advancement merging, research-note material IDs and configuration migration. The standard doll now uses `pigmeecraft:pigmee_fumo`. Only Pigmee blocks convert the `ae2lt:fumo` block entity to `pigmeecraft:fumo`, preserving custom names and rotation. Lightning Tech's author dolls keep their IDs.
