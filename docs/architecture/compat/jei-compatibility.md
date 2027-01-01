# JEI compatibility on Minecraft 1.20.1

[← Documentation](../../README.md) · [简体中文](jei-compatibility.zh-CN.md)

Minecraft 1.20.1 · Forge · JEI 15.21.0.144

## Oversized ingredients

The [Lightning Simulation Room category][category] builds each candidate stack with the input count from the recipe. The [count renderer][renderer] abbreviates the displayed amount while the stack keeps the full count for transfer.

The [probe][probe] draws four slots and reads the expected counts from the loaded default recipes:

- [Crystal Catalyzer][catalyzer]: a Flawless Budding Overload Crystal yields 16 Overload Crystals.
- [Lightning Assembly][assembly]: covered dense cable input and Overloaded Cable output.
- [Lightning Simulation][recipe]: Overload Singularity input for the Perfect Electro-Chime Crystal (must exceed one stack).

Each icon must render once at the recipe count without a second vanilla count. The displayed and transfer stacks must retain their full counts. If a data pack changes a recipe, repeat the check using the reloaded count.

[category]: ../../../src/main/java/com/moakiee/ae2lt/integration/jei/category/LightningSimulationCategory.java
[renderer]: ../../../src/main/java/com/moakiee/ae2lt/integration/jei/LargeStackJeiItemRenderer.java
[probe]: ../../../src/jdb/java/com/moakiee/ae2lt/debug/JeiCompatibilityClientProbe.java
[catalyzer]: ../../../src/main/resources/data/ae2lt/recipes/crystal_catalyzer/flawless_budding_overload_crystal.json
[assembly]: ../../../src/main/resources/data/ae2lt/recipes/lightning_assembly/overloaded_cable.json
[recipe]: ../../../src/main/resources/data/ae2lt/recipes/lightning_simulation/perfect_electro_chime_crystal.json
