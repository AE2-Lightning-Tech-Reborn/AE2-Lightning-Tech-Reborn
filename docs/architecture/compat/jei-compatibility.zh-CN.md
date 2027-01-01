# Minecraft 1.21.1 的 JEI 兼容

[← 文档目录](../../README_zh_CN.md) · [English](jei-compatibility.md)

## 配方转移

[`TianshuPatternTransferHandler`][handler] 包装有线和无线天枢终端注册的通用处理器，负责记录配方来源、识别闭环、选择别名来源，以及在 Alt 转移成功后编码样板。

JEI 19.52 之前使用旧版转移接口。[`JeiTransferContextBridge`][bridge] 延迟解析 `IRecipeTransferContext`，让旧版客户端也能加载。部分补料只改写请求槽位和最大数量，原转移 ID、完成回调及其余上下文方法继续转发。[无线取料](jei-wireless-supply.md)包装当前生效的处理器，兼容其他模组注册的处理器。运行时只启用与已安装版本对应的注入点。

## 渲染与交互

- [转移按钮][button]　用静态 `@WrapOperation` 包装 `onPress(IJeiUserInput)` 和 `transferRecipe(boolean, boolean)` 中的调用。通过 `try/finally` 保存和恢复当前分类，兼容嵌套转移和异常退出。JEI 19.70.0.464 在 `onPress` 中将局部槽 0 复用为布尔值，在该返回点注入实例回调会生成无效的 `aload_0`。
- [数量角标][count]　从 JEI 19.71 起，自定义槽位渲染器也会收到物品装饰。使用 `LargeStackJeiItemRenderer` 时，仅向 JEI 的 `ItemStackDecorator` 传入数量为 1 的副本。其他装饰器和配方转移仍读取完整数量。
- [多方块布局][layout]　仅在方法入口调整闪电科技的结构配方。两个显式描述符分别匹配旧版高度与间距参数和新版 `ImmutableSize2i` 参数。

## 客户端回归

在 `build/jei-compat-client/saves/JeiQA` 准备一次性测试世界，并在该游戏目录完成首次启动设置。使用 Java 21 在仓库根目录执行以下命令。

```sh
./gradlew --no-configuration-cache \
  -I scripts/jei-compatibility-client-test.init.gradle \
  -PjeiCompatJar=/path/to/jei.jar runClient
```

可用 `-Pneo_version=<版本>` 指定兼容的 NeoForge 版本。JEI 需要 Mezz Config 时，追加 `-Pae2ltJdbProbeMods=/path/to/mezz_config.jar`。

以下版本组合覆盖新旧转移接口，以及 JEI 19.71 引入物品装饰器前后的数量渲染。

| JEI | NeoForge | Mezz Config |
| --- | --- | --- |
| 19.27.0.336 | 21.1.220 | 无需安装 |
| 19.70.0.469 和 19.76.1.484 | 21.1.262 | 0.7.4 |
| 19.76.1.484 | 21.1.268 | 0.7.1 |

[客户端探针][probe]绘制 JEI 加载的三条配方中的四个槽位，从实际加载的配方读取预期数量。按当前[水晶催化器默认配方][catalyzer]，无瑕的过载水晶母岩产出 16 个过载水晶。闪电装配室检查[过载线缆配方][assembly]的致密包层线缆输入和过载线缆输出。闪电模拟室检查[完美电鸣水晶配方][recipe]的过载奇点输入，其数量须超过单组堆叠上限。每个图标只绘制一次，渲染栈、显示栈和转移栈均须保留配方数量，原版不得重复绘制角标。

探针还检查分类浏览、模拟与实际转移、临时数据清理、返回终端及服务端输入和输出槽。结果写入 `build/jei-compat-client/jei-compatibility-probe.txt`。

[handler]: ../../../src/main/java/com/moakiee/ae2lt/integration/jei/TianshuPatternTransferHandler.java
[bridge]: ../../../src/main/java/com/moakiee/ae2lt/client/compat/JeiTransferContextBridge.java
[button]: ../../../src/main/java/com/moakiee/ae2lt/mixin/recipeviewer/jei/JeiRecipeTransferButtonControllerMixin.java
[count]: ../../../src/main/java/com/moakiee/ae2lt/mixin/recipeviewer/jei/JeiItemCountMixin.java
[layout]: ../../../src/main/java/com/moakiee/ae2lt/mixin/recipeviewer/jei/JeiMultiblockLayoutMixin.java
[probe]: ../../../src/jdb/java/com/moakiee/ae2lt/debug/JeiCompatibilityClientProbe.java
[catalyzer]: ../../../src/main/resources/data/ae2lt/recipe/crystal_catalyzer/flawless_budding_overload_crystal.json
[assembly]: ../../../src/main/resources/data/ae2lt/recipe/lightning_assembly/overloaded_cable.json
[recipe]: ../../../src/main/resources/data/ae2lt/recipe/lightning_simulation/perfect_electro_chime_crystal.json
