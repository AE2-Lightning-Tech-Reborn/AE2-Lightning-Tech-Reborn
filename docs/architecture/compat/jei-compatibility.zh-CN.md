# Minecraft 26.1.2 的 JEI 兼容

[← 文档目录](../../README_zh_CN.md) · [English](jei-compatibility.md)

Minecraft 26.1.2 · NeoForge · JEI 29.47.0.109

## 大数量显示与转移

[闪电模拟室分类][category]按配方输入数量构造每个候选物品栈。[数量渲染器][renderer]读取同一物品栈，在槽位上显示缩写数量。配方转移使用完整数量。

复验时打开[完美电鸣水晶配方][recipe]，对比过载奇点的输入数量、JEI 角标和悬停提示。转移配方后检查样板中的数量。修改整合包配方后，以重载后的数量为准。

[category]: ../../../src/main/java/com/moakiee/ae2lt/integration/jei/category/LightningSimulationCategory.java
[renderer]: ../../../src/main/java/com/moakiee/ae2lt/integration/jei/LargeStackJeiItemRenderer.java
[recipe]: ../../../src/main/resources/data/ae2lt/recipe/lightning_simulation/perfect_electro_chime_crystal.json
