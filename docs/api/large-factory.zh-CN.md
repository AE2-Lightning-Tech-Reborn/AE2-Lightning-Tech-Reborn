# 大型过载处理工厂扩展 API

[← 附属模组开发 API](../API_zh_CN.md) · [English](large-factory.md) · [工厂搭建与操作](../../src/main/resources/assets/ae2lt/ae2guide/_zh_cn/machines/large-overload-factory.md)

通过 [`LargeFactoryApi`][api] 注册工艺，再为它添加独有配方或导入已有的 `RecipeType`。Java 附属和 KubeJS 脚本共用这套接口。

## 选择解锁方式

- **工艺核心**　用 `registerProcessCore` 将工艺 ID 绑定到物品 ID、`ItemLike` 或 `Predicate<ItemStack>`。把核心装入工厂背面的工艺核心仓即可解锁。同一工艺只计一次。
- **基础工艺**　用 `registerBaseProcess` 注册，T1–T4 处理核心无需额外物品即可使用。
- **内置工艺**　可追加适配器和配方。内置 ID 保留，不能覆盖或注销。联动工艺核心随对应模组加载，追加前用 `isRegisteredProcess` 检查。苍穹转换核心只能运行 `ae2lt:firmament_conversion`。

## Java 附属

### 导入配方类型

在模组事件总线上监听 `FMLCommonSetupEvent`，在客户端与服务端执行相同的注册。示例中的 `MyAlloyRecipe` 和物品由附属提供。工厂逐条调用[适配器][adapter]，返回 `null` 可跳过不支持的配方。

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

熔炼类（`AbstractCookingRecipe`）和切石类（`SingleItemRecipe`）可直接使用内置适配器。以下示例在同一个 `enqueueWork` 回调中注册两种基础工艺。

```java
LargeFactoryApi.registerBaseProcess("myaddon:smelting");
LargeFactoryApi.registerCookingRecipeType("myaddon:smelting", "minecraft:smelting", 2_000, 1, 0);

LargeFactoryApi.registerBaseProcess("myaddon:cutting");
LargeFactoryApi.registerSingleItemRecipeType("myaddon:cutting", "minecraft:stonecutting", 1_000);
```

### 添加独有配方

在同一注册阶段调用 `addRecipe`，无需新建 Minecraft 配方类型。以下示例使用附属提供的量子核心和量子锭。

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

### 双端注册

把 `kubejs/startup_scripts/large_factory_cores.js` 同步到客户端和服务端，重启两端。工艺核心仓在两端校验物品，联机客户端的 JEI 和 EMI 也需要本地注册的适配器与配方。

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

### 服务端热重载

调试时，保留启动脚本中的核心注册，移除其中的 `coal_to_diamond` 调用，再将下例放入 `kubejs/server_scripts/large_factory_recipes.js`。`/reload` 会清空该工艺的**全部独有配方**再添加新配方，请仅对自己管理的工艺使用。联机客户端不执行服务端脚本。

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

## 配方限制与计费

- [配方构建器][builder]要求 1–32 项输入、1–8 项输出，数量为正 `long`。输入可用 `itemInput`、`itemTagInput`、`fluidInput`、`fluidTagInput`，输出可用 `itemOutput`、`fluidOutput`。建立索引时解析字符串物品和流体 ID，缺失时跳过该配方并记录警告。
- 普通模式每次操作消耗 `energy × largeOverloadFactory.energyMultiplier` FE（默认倍率 2）。`highVoltage` 和 `extremeHighVoltage` 可混用，两项均为零时收取 1 单位高压闪电。每缺 1 单位极高压闪电可用 4 单位高压补足，反向不可替代。苍穹模式固定消耗 0 FE 和 1 单位极高压闪电。
- 以 `coal_to_diamond` 为例，默认消耗 80,000 FE、2 高压和 1 极高压。没有极高压时，共需 6 高压。
- 扩展配方使用加工样板。水晶仓的虚拟样板仅用于内置水晶催化配方。查看器主布局显示 9 项输入与 4 项输出，EMI 为其余项增加行，JEI 保留搜索索引并显示角标和提示。

## 查询与修改

| `LargeFactoryApi` 方法 | 用途 |
| --- | --- |
| `registeredProcesses`、`isRegisteredProcess` | 列出或检查已注册工艺 |
| `isProcessCore`、`registeredProcessCoreCount` | 检查物品或查询已注册的工艺核心总数 |
| `registerRecipeType`、`unregisterRecipeType` | 按工艺和配方类型替换或移除适配器 |
| `addRecipe`、`removeRecipe`、`clearCustomRecipes` | 按工艺和配方 ID 写入或移除配方，或清空该工艺的独有配方 |
| `unregisterProcess` | 注销外部工艺及其适配器和独有配方 |

[api]: ../../src/main/java/com/moakiee/ae2lt/api/largefactory/LargeFactoryApi.java
[adapter]: ../../src/main/java/com/moakiee/ae2lt/api/largefactory/LargeFactoryRecipeAdapter.java
[builder]: ../../src/main/java/com/moakiee/ae2lt/api/largefactory/LargeFactoryRecipeDefinition.java
