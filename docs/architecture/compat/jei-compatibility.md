# JEI compatibility on Minecraft 1.20.1

[← Documentation](../../README.md) · [简体中文](jei-compatibility.zh-CN.md)

Minecraft 1.20.1 · Forge · JEI 15.21.0.144

## Oversized ingredients

The [Lightning Simulation Room category][category] builds each candidate stack with the input count from the recipe. The [count renderer][renderer] abbreviates the displayed amount while the stack keeps the full count for transfer.

Open the [Perfect Electro-Chime Crystal recipe][recipe] in JEI. Compare the Overload Singularity count with the overlay, tooltip and transferred pattern. If a data pack changes the recipe, repeat the check using the reloaded count.

[category]: ../../../src/main/java/com/moakiee/ae2lt/integration/jei/category/LightningSimulationCategory.java
[renderer]: ../../../src/main/java/com/moakiee/ae2lt/integration/jei/LargeStackJeiItemRenderer.java
[recipe]: ../../../src/main/resources/data/ae2lt/recipes/lightning_simulation/perfect_electro_chime_crystal.json
