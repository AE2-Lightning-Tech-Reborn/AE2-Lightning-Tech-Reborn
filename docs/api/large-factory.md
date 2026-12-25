# Large Overload Processing Factory API

[← Addon API](../API.md) · [简体中文](large-factory.zh-CN.md) · [Building and operating the factory](../../src/main/resources/assets/ae2lt/ae2guide/machines/large-overload-factory.md)

Register a process with [`LargeFactoryApi`][api], then attach a custom recipe or import an existing `RecipeType`. Java addons and KubeJS scripts use the same API.

## Choose how to unlock a process

- **Process core** — Bind a process ID to an item ID, `ItemLike` or `Predicate<ItemStack>` with `registerProcessCore`. Install the item in the rear Process Core Hatch to unlock it. Each process counts once.
- **Base process** — Call `registerBaseProcess` to make the process available to T1–T4 Processing Cores without an extra item.
- **Built-in process** — You can add adapters and recipes to a registered process. Built-in IDs are reserved and cannot be replaced or removed. Integration cores depend on the corresponding mods, so check `isRegisteredProcess` first. A Firmament Conversion Core runs only `ae2lt:firmament_conversion`.

## Java addons

### Import a recipe type

Subscribe to `FMLCommonSetupEvent` on the mod event bus and register on both the client and server. Your addon supplies `MyAlloyRecipe` and the example items. The factory calls the [adapter][adapter] for each recipe. Return `null` to skip unsupported recipes.

```java
import com.moakiee.ae2lt.api.largefactory.LargeFactoryApi;
import com.moakiee.ae2lt.api.largefactory.LargeFactoryRecipeDefinition;
import net.minecraft.resources.ResourceLocation;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;

public static void onCommonSetup(FMLCommonSetupEvent event) {
    event.enqueueWork(() -> {
        var processId = ResourceLocation.fromNamespaceAndPath("myaddon", "alloy_smelting");
        var coreItemId = ResourceLocation.fromNamespaceAndPath("myaddon", "alloy_process_core");
        var recipeTypeId = ResourceLocation.fromNamespaceAndPath("myaddon", "alloy_smelting");

        LargeFactoryApi.registerProcessCore(processId, coreItemId);

        LargeFactoryApi.registerRecipeType(processId, recipeTypeId, (holder, manager) -> {
            if (!(holder.value() instanceof MyAlloyRecipe recipe)) {
                return null;
            }
            return LargeFactoryRecipeDefinition.builder(holder.id())
                    .itemInput(recipe.firstInput(), recipe.firstCount())
                    .itemInput(recipe.secondInput(), recipe.secondCount())
                    .itemOutput(recipe.outputStack())
                    .energy(recipe.energyCost())
                    .highVoltage(2)
                    .extremeHighVoltage(1)
                    .build();
        });
    });
}
```

Built-in adapters handle `AbstractCookingRecipe` and `SingleItemRecipe`. The following example registers two base processes inside the same `enqueueWork` callback.

```java
LargeFactoryApi.registerBaseProcess("myaddon:smelting");
LargeFactoryApi.registerCookingRecipeType("myaddon:smelting", "minecraft:smelting", 2_000, 1, 0);

LargeFactoryApi.registerBaseProcess("myaddon:cutting");
LargeFactoryApi.registerSingleItemRecipeType("myaddon:cutting", "minecraft:stonecutting", 1_000);
```

### Add a custom recipe

Call `addRecipe` during the same setup phase to define a recipe without creating a Minecraft recipe type. This example uses the addon's quantum core and quantum ingot.

```java
var processId = ResourceLocation.fromNamespaceAndPath("myaddon", "quantum_forge");
LargeFactoryApi.registerProcessCore(processId, ResourceLocation.fromNamespaceAndPath("myaddon", "quantum_core"));

LargeFactoryApi.addRecipe(
        processId,
        ResourceLocation.fromNamespaceAndPath("myaddon", "quantum_ingot"),
        builder -> builder
                .itemInput("minecraft:netherite_ingot", 2)
                .itemTagInput("c:gems/diamond", 4)
                .fluidInput("minecraft:lava", 1000)
                .itemOutput("myaddon:quantum_ingot", 1)
                .energy(50_000)
                .highVoltage(4)
                .extremeHighVoltage(2));
```

## KubeJS

### Register on both sides

Install `kubejs/startup_scripts/large_factory_cores.js` on the client and server and restart both. The Process Core Hatch validates items on both sides. Multiplayer clients also need local recipe and adapter registrations for JEI and EMI.

```js
const Factory = Java.loadClass('com.moakiee.ae2lt.api.largefactory.LargeFactoryApi')

StartupEvents.registry('item', event => {
    event.create('kubejs:smelting_process_core').maxStackSize(1)
    event.create('kubejs:quantum_process_core').maxStackSize(1)
})

StartupEvents.postInit(event => {
    Factory.registerProcessCore('kubejs:smelting', 'kubejs:smelting_process_core')
    Factory.registerCookingRecipeType('kubejs:smelting', 'minecraft:smelting', 2000, 1, 0)

    Factory.registerProcessCore('kubejs:quantum_forge', 'kubejs:quantum_process_core')
    Factory.addRecipe('kubejs:quantum_forge', 'kubejs:coal_to_diamond', b => {
        b.itemInput('minecraft:coal_block', 8)
         .fluidInput('minecraft:lava', 500)
         .itemOutput('minecraft:diamond', 2)
         .energy(40000)
         .highVoltage(2)
         .extremeHighVoltage(1)
    })
})
```

### Reload recipes on the server

For testing, keep the core registrations in the startup script, remove its `coal_to_diamond` call and put the following in `kubejs/server_scripts/large_factory_recipes.js`. Each `/reload` clears **all custom recipes for this process** before adding the new one. Only clear processes you control. Multiplayer clients do not run server scripts.

```js
const Factory = Java.loadClass('com.moakiee.ae2lt.api.largefactory.LargeFactoryApi')

ServerEvents.recipes(event => {
    Factory.clearCustomRecipes('kubejs:quantum_forge')
    Factory.addRecipe('kubejs:quantum_forge', 'kubejs:star_synthesis', b => {
        b.itemInput('minecraft:netherite_ingot', 1)
         .itemTagInput('c:gems/amethyst', 16)
         .itemOutput('minecraft:nether_star', 1)
         .energy(200000)
         .lightning('extreme_high_voltage', 4)
    })
})
```

## Recipe limits and costs

- The [recipe builder][builder] requires 1–32 inputs and 1–8 outputs with positive `long` amounts. Use `itemInput`, `itemTagInput`, `fluidInput` or `fluidTagInput` for inputs and `itemOutput` or `fluidOutput` for outputs. The index resolves string item and fluid IDs at build time, skipping recipes with missing entries and logging a warning.
- Each ordinary operation costs `energy × largeOverloadFactory.energyMultiplier` FE (default multiplier 2). Combine `highVoltage` (HV) and `extremeHighVoltage` (EHV) as needed. If both are zero, the factory charges 1 HV. Each missing EHV can be paid with 4 HV. EHV cannot cover an HV cost. Firmament mode always charges 0 FE and 1 EHV.
- At the default multiplier, `coal_to_diamond` costs 80,000 FE plus 2 HV and 1 EHV. With no EHV available it costs 6 HV in total alongside the FE.
- Use processing patterns for extension recipes. The Crystal Hatch generates virtual patterns only for built-in crystal catalysis. The main viewer layout shows 9 inputs and 4 outputs. EMI adds rows for extra entries. JEI indexes them for search and shows a badge and tooltip.

## Query and update registrations

| `LargeFactoryApi` methods | Use |
| --- | --- |
| `registeredProcesses`, `isRegisteredProcess` | List or check registered processes |
| `isProcessCore`, `registeredProcessCoreCount` | Test an item stack or count registered process cores |
| `registerRecipeType`, `unregisterRecipeType` | Replace or remove an adapter for a process and recipe type |
| `addRecipe`, `removeRecipe`, `clearCustomRecipes` | Set or remove a recipe by process and recipe ID, or clear all custom recipes for one process |
| `unregisterProcess` | Remove an external process and its adapters and custom recipes |

[api]: ../../src/main/java/com/moakiee/ae2lt/api/largefactory/LargeFactoryApi.java
[adapter]: ../../src/main/java/com/moakiee/ae2lt/api/largefactory/LargeFactoryRecipeAdapter.java
[builder]: ../../src/main/java/com/moakiee/ae2lt/api/largefactory/LargeFactoryRecipeDefinition.java
