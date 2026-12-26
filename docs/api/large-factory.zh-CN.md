# 大型过载处理工厂扩展 API 指南

[← 附属模组开发 API](../API_zh_CN.md) · [English](large-factory.md) · [工厂搭建与操作](../../src/main/resources/assets/ae2lt/ae2guide/_zh_cn/machines/large-overload-factory.md)

本文说明如何通过 `com.moakiee.ae2lt.api.largefactory` 为**大型过载处理工厂**接入自定义工艺核心、整类外部 `RecipeType` 以及工艺独有配方。接口同时支持 **Java 附属模组** 与 **KubeJS 脚本**。

---

## 核心概念

- **工艺 ID（`processId`）**：以 `Identifier` 标识的一类加工权限，例如 `myaddon:quantum_forge`。
- **工艺核心（Process Core）**：绑定到指定 `processId` 的物品（或匹配谓词）。将对应物品放入工厂背面的**工艺核心仓**后即解锁该工艺；同种工艺核心在仓内自动去重，控制器与工艺核心仓界面的 `工艺核心：已装 / 总数` 计数会自动纳入新注册的核心。
- **基础工艺（Base Process）**：无需装入工艺核心，T1–T4 核心默认即可加工。
- **苍穹模式限制**：苍穹核心只允许执行 `ae2lt:firmament_conversion`，不会继承自定义基础工艺或工艺核心。
- **能量与闪电消耗**：
  - `energy` 为单次操作基础 FE，实际执行时会乘以配置中的 `largeOverloadFactory.energyMultiplier`。
  - 每条配方都支持消耗**高压闪电（`highVoltage`）**、**极高压闪电（`extremeHighVoltage`）**或两者混合消耗；若都未设置（均为 0），默认单次消耗 `1` 单位高压闪电。极高压闪电自动支持工厂现有的 `4 高压 → 1 极高压` 单向代偿。

---

## 一、Java 附属模组接入

### 1. 注册工艺核心 + 整类 `RecipeType` 读取

在 `FMLCommonSetupEvent`（双端均执行）中注册工艺核心与配方类型适配器：

```java
import com.moakiee.ae2lt.api.largefactory.LargeFactoryApi;
import com.moakiee.ae2lt.api.largefactory.LargeFactoryRecipeDefinition;
import net.minecraft.resources.Identifier;
import net.neoforged.fml.event.lifecycle.FMLCommonSetupEvent;

public static void onCommonSetup(FMLCommonSetupEvent event) {
    event.enqueueWork(() -> {
        var processId = Identifier.fromNamespaceAndPath("myaddon", "alloy_smelting");
        var coreItemId = Identifier.fromNamespaceAndPath("myaddon", "alloy_process_core");
        var recipeTypeId = Identifier.fromNamespaceAndPath("myaddon", "alloy_smelting");

        // 1. 注册工艺核心（按物品 ID 延迟解析，也可传 ItemLike 或 Predicate<ItemStack>）
        LargeFactoryApi.registerProcessCore(processId, coreItemId);

        // 2. 整类读取指定 RecipeType
        LargeFactoryApi.registerRecipeType(processId, recipeTypeId, (holder, manager) -> {
            if (!(holder.value() instanceof MyAlloyRecipe recipe)) {
                return null; // 返回 null 表示跳过该条配方
            }
            return LargeFactoryRecipeDefinition.builder(holder.id())
                    .itemInput(recipe.firstInput(), recipe.firstCount())
                    .itemInput(recipe.secondInput(), recipe.secondCount())
                    .itemOutput(recipe.outputStack())
                    .energy(recipe.energyCost())
                    .highVoltage(2)           // 可选：高压闪电消耗
                    .extremeHighVoltage(1)    // 可选：极高压闪电消耗（支持与高压混合）
                    .build();
        });
    });
}
```

对于常见的原版/衍生配方类型，可以直接使用内置快捷适配器：

```java
// 适配 AbstractCookingRecipe（熔炉 / 高炉 / 烟熏炉等）
LargeFactoryApi.registerCookingRecipeType("myaddon:smelting", "minecraft:smelting", 2_000, 1, 0);

// 适配 SingleItemRecipe（切石机等）
LargeFactoryApi.registerSingleItemRecipeType("myaddon:cutting", "minecraft:stonecutting", 1_000);
```

### 2. 注册工艺核心 + 独有配方

若不需要单独定义 Minecraft `RecipeType`，也可以直接把专属配方绑定到某个已注册的 `processId` 下：

```java
var processId = Identifier.fromNamespaceAndPath("myaddon", "quantum_forge");
LargeFactoryApi.registerProcessCore(processId, Identifier.fromNamespaceAndPath("myaddon", "quantum_core"));

LargeFactoryApi.addRecipe(
        processId,
        Identifier.fromNamespaceAndPath("myaddon", "quantum_ingot"),
        builder -> builder
                .itemInput("minecraft:netherite_ingot", 2)
                .itemTagInput("c:gems/diamond", 4)
                .fluidInput("minecraft:lava", 1000)
                .itemOutput("myaddon:quantum_ingot", 1)
                .energy(50_000)
                .highVoltage(4)
                .extremeHighVoltage(2));
```

---

## 二、KubeJS 接入

> **生命周期与多人联机要点**：
> - `registerProcessCore` 必须在 `startup_scripts`（双端执行）中注册，否则客户端工艺核心仓无法拖放校验。
> - **独立服务器多人联机**下，客户端不会运行 `server_scripts`。若希望联机客户端的 **JEI / EMI** 也能完整显示自定义的整类适配器与独有配方，请将 `registerRecipeType` 与 `addRecipe` 一并写在 `startup_scripts` 中；仅在单人或只需服务端热重载调试时，再放到 `server_scripts` 配合 `clearCustomRecipes` 使用。

### 1. `kubejs/startup_scripts/large_factory_cores.js`

```js
const LargeFactoryApi = Java.loadClass('com.moakiee.ae2lt.api.largefactory.LargeFactoryApi')

StartupEvents.registry('item', event => {
    event.create('kubejs:smelting_process_core').maxStackSize(1).displayName('熔炼工艺核心')
    event.create('kubejs:quantum_process_core').maxStackSize(1).displayName('量子锻造工艺核心')
})

StartupEvents.postInit(event => {
    // 方式 1：自定义工艺核心 + 整类读取原版熔炉（2000 FE + 1 高压闪电）
    LargeFactoryApi.registerProcessCore('kubejs:smelting', 'kubejs:smelting_process_core')
    LargeFactoryApi.registerCookingRecipeType('kubejs:smelting', 'minecraft:smelting', 2000, 1, 0)

    // 方式 2：自定义工艺核心（独有配方放在 server_scripts 中以便 /reload 热更新）
    LargeFactoryApi.registerProcessCore('kubejs:quantum_forge', 'kubejs:quantum_process_core')
})
```

### 2. `kubejs/server_scripts/large_factory_recipes.js`

```js
const LargeFactoryApi = Java.loadClass('com.moakiee.ae2lt.api.largefactory.LargeFactoryApi')

ServerEvents.recipes(event => {
    // 热重载前先清空上次注册的自定义配方
    LargeFactoryApi.clearCustomRecipes('kubejs:quantum_forge')

    LargeFactoryApi.addRecipe('kubejs:quantum_forge', 'kubejs:coal_to_diamond', b => {
        b.itemInput('minecraft:coal_block', 8)
         .fluidInput('minecraft:lava', 500)
         .itemOutput('minecraft:diamond', 2)
         .energy(40000)
         .highVoltage(2)
         .extremeHighVoltage(1)
    })

    // 也支持按档位字符串设置闪电（'high_voltage' / 'extreme_high_voltage'）
    LargeFactoryApi.addRecipe('kubejs:quantum_forge', 'kubejs:star_synthesis', b => {
        b.itemInput('minecraft:netherite_ingot', 1)
         .itemTagInput('c:gems/amethyst', 16)
         .itemOutput('minecraft:nether_star', 1)
         .energy(200000)
         .lightning('extreme_high_voltage', 4)
    })
})
```

---

## 三、API 速查

| 类 / 方法 | 说明 |
| --- | --- |
| `LargeFactoryApi.registerProcessCore(processId, coreItemId / item / predicate)` | 注册需要工艺核心解锁的工艺 |
| `LargeFactoryApi.registerBaseProcess(processId)` | 注册 T1–T4 默认解锁的基础工艺 |
| `LargeFactoryApi.unregisterProcess(processId)` | 注销外部注册的工艺及其适配器与配方（内置工艺不可注销） |
| `LargeFactoryApi.registerRecipeType(processId, recipeTypeId, adapter)` | 整类导入指定 `RecipeType` 的全部配方 |
| `LargeFactoryApi.registerCookingRecipeType(...)` | 快捷导入 `AbstractCookingRecipe` 类配方 |
| `LargeFactoryApi.registerSingleItemRecipeType(...)` | 快捷导入 `SingleItemRecipe` 类配方 |
| `LargeFactoryApi.unregisterRecipeType(processId, recipeTypeId)` | 移除已注册的 `RecipeType` 适配器 |
| `LargeFactoryApi.addRecipe(processId, recipeId, builder -> ...)` | 为指定工艺添加独有配方（同 ID 覆盖） |
| `LargeFactoryApi.removeRecipe(processId, recipeId)` / `clearCustomRecipes(processId)` | 移除单条或清空某工艺下全部独有配方 |
| `LargeFactoryRecipeDefinition.Builder` | 支持 `itemInput` / `itemTagInput` / `fluidInput` / `fluidTagInput` / `itemOutput` / `fluidOutput` / `energy` / `highVoltage` / `extremeHighVoltage` / `lightning` |

### 注意事项

- 运行时支持最多 **32 种输入** 与 **8 种输出**，单种数量支持正 `long`（无 64 堆叠限制）。
- JEI / EMI 独立「大型过载处理工厂」页面主布局展示 3×3 输入（9 格）与 2×2 输出（4 格）；超出时，EMI 会动态向下扩展 AE2 槽位行完整展示，JEI 会保留全部搜索索引并在角标与悬停提示中列出其余项。
- 水晶催化仓（`CRYSTAL_HATCH`）仅服务内置的 `ae2lt:crystal_catalyzer` 配方，扩展 API 统一面向加工样板执行，不对外拓展催化仓虚拟样板。
- 字符串 ID（物品 / 流体 / Tag）在工厂构建配方索引时**延迟解析**，若引用的物品或流体在当前环境中不存在，该条配方会被安全跳过并输出日志警告，不会导致崩溃。
- 内置的 11 种工艺 ID 不能被覆盖或注销，但可以向已有工艺追加额外的 `RecipeType` 适配器或自定义配方。
