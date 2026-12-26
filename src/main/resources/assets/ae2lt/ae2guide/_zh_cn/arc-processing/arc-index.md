---
navigation:
  parent: index.md
  title: 世界电弧加工
  position: 25
  icon: ae2lt:arc_discharger
---

# 世界电弧加工

<ItemGrid>
  <ItemIcon id="ae2lt:arc_discharger" />
  <ItemIcon id="ae2lt:arc_conductor" />
  <ItemIcon id="ae2lt:arc_positive_electrode" />
  <ItemIcon id="ae2lt:arc_negative_electrode" />
  <ItemIcon id="ae2lt:arc_prism" />
  <ItemIcon id="ae2lt:arc_sequencer" />
  <ItemIcon id="ae2lt:arc_analyzer" />
  <ItemIcon id="ae2lt:ionized_alloy_block" />
  <ItemIcon id="ae2lt:phase_crystal_block" />
  <ItemIcon id="ae2lt:phase_core_block" />
  <ItemIcon id="ae2lt:firmament_arc_core_block" />
  <ItemIcon id="ae2lt:celestial_singularity_core_block" />
</ItemGrid>

**世界电弧加工**没有封闭机器外壳，也没有内部进度条——高压电弧直接在 Minecraft 的三维空气中传播，把摆进光路的**粗坯方块**按它实际经历的放电条件转化为对应相变成品。

这一体系的核心特点是**拓扑反馈**：粗坯在某一电弧刻（默认每 `0.5 秒` 一拍）成型后，下一拍就会立刻作为导体、绝缘体、永久电离触媒或折弧棱镜直接参与电路运算，改变后续电弧的通断与走向。

> **使用建议**：搭建电路前建议先制作 <ItemLink id="ae2lt:arc_analyzer" />。持握该工具即可实时显示全息光路、弧长、总阻力、冷空气格数以及目标粗坯缺失的成型条件。

## 章节导航

<SubPages />

## 五档相变材料总览

各档材料的成型条件与成品在世界中的物理特性如下：

| 档位 | 目标成品 | 成型条件 | 成品在世界中的物理特性 |
| :---: | --- | --- | --- |
| **T1** | <ItemLink id="ae2lt:ionized_alloy_block" /> | 弧长 `L ≥ 4`（温弧及以上）；其粗坯不算冷空气 | **金属导体桥（`R = 1`）** — 6 邻格导电且低阻透弧 |
| **T2** | <ItemLink id="ae2lt:phase_crystal_block" /> | **过载脉冲（1～4 刻）** + 高能长弧（`L ≥ 12`） | **绝对绝缘体** — 永久阻断经过它的电弧光路 |
| **T3** | <ItemLink id="ae2lt:phase_core_block" /> | **正交双轴**同刻高能长弧（`L ≥ 12`） | **永久电离触媒** — 自身及 6 邻格永久 `R = 1`、`0` 冷空气 |
| **T4** | <ItemLink id="ae2lt:firmament_arc_core_block" /> | 单轴温弧（`4–8`）预热 `2` 拍 → 单轴长弧（`L ≥ 12`）锁相 | **相变折弧棱镜** — 依锁相轴极化为 90° 偏折棱镜（`X→/`、`Z→\`、`Y→X↗`） |
| **T5** | <ItemLink id="ae2lt:celestial_singularity_core_block" /> | 单轴温弧（`4–8`）预热 `2` 拍 → **同拍 X / Y / Z 三轴**长弧（`L ≥ 12`）锁相 | **奇点绝缘体** — 终局高阶相变产物 |
