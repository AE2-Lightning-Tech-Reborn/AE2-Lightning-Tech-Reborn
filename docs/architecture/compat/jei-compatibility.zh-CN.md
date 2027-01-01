# Minecraft 1.20.1 的 JEI 兼容

[← 文档目录](../../README_zh_CN.md) · [English](jei-compatibility.md)

Minecraft 1.20.1 · Forge · JEI 15.21.0.144

## 大数量显示与转移

[闪电模拟室分类][category]按配方输入数量构造每个候选物品栈。[数量渲染器][renderer]读取同一物品栈，在槽位上显示缩写数量。配方转移使用完整数量。

[客户端探针][probe]绘制三条默认配方中的四个槽位，从实际加载的配方读取预期数量：

- [水晶催化器][catalyzer]：无瑕的过载水晶母岩产出 16 个过载水晶。
- [闪电装配室][assembly]：致密包层线缆输入与过载线缆输出。
- [闪电模拟室][recipe]：完美电鸣水晶配方的过载奇点输入（数量须超过单组堆叠上限）。

每个图标只绘制一次，渲染栈、显示栈和转移栈均须保留配方数量，原版不得重复绘制角标。修改整合包配方后，以重载后的数量为准。

[category]: ../../../src/main/java/com/moakiee/ae2lt/integration/jei/category/LightningSimulationCategory.java
[renderer]: ../../../src/main/java/com/moakiee/ae2lt/integration/jei/LargeStackJeiItemRenderer.java
[probe]: ../../../src/jdb/java/com/moakiee/ae2lt/debug/JeiCompatibilityClientProbe.java
[catalyzer]: ../../../src/main/resources/data/ae2lt/recipes/crystal_catalyzer/flawless_budding_overload_crystal.json
[assembly]: ../../../src/main/resources/data/ae2lt/recipes/lightning_assembly/overloaded_cable.json
[recipe]: ../../../src/main/resources/data/ae2lt/recipes/lightning_simulation/perfect_electro_chime_crystal.json
