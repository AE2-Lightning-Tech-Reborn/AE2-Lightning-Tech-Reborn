---
navigation:
  parent: arc-processing/arc-index.md
  title: 高阶设备与 AE2 兼容
  position: 40
  icon: ae2lt:programmable_arc_electrode
item_ids:
  - ae2lt:programmable_arc_electrode
  - ae2lt:instant_discharge_matrix
  - ae2lt:arc_deflector
---

# 高阶设备与 AE2 兼容特性

当基础电路和机械节拍已经不能满足紧凑布线或高并发需求时，可以引入以下三台高阶设备与 AE2 透弧特性。

> 三台高阶设备依然**严格服从相同的三条物理定律**（冷起弧 `≤ 2`、1 格 = 1 能、短路保护），只用来优化占地、峰值上限与路由切换方式。

## 1. 可编程电弧电极

<ItemLink id="ae2lt:programmable_arc_electrode" /> 是自带周期排程的正极发射端：

<RecipeFor id="ae2lt:programmable_arc_electrode" />

* 右键打开界面可切换**常开 / 周期循环**，设置 `2–16` 拍周期并勾选允许发射的拍位（与全局电弧刻同步）。
* 未勾选的拍位不会发射电弧，可直接替代机械活塞做分拍启闭。
* 仍须通过导线连回放电器、受短路保护且服从冷起弧 `≤ 2`；空手潜行右键可旋转朝向。

## 2. 瞬时放电矩阵

<ItemLink id="ae2lt:instant_discharge_matrix" /> 是挂接在放电器同一导电网络上的电容扩容块（可多台叠加）：

<RecipeFor id="ae2lt:instant_discharge_matrix" />

* **每台加成**：峰值上限 **`+48/t`**、储能上限 **`+80`**（不改变每拍回充速率）。
* 三条 12 格弧齐射需要 36 点峰值，加装一台矩阵即可支持。

## 3. 电弧偏转器

<RecipeFor id="ae2lt:arc_deflector" />

用分析仪右键切换六种镜面，空手右键设置常开或 2～16 拍周期。选中拍按镜面双向折转 90°，其余拍直行。例如镜面为 `/` 时，向东入射的弧转向北方。入射垂直于折射平面或转弯后找不到正确的负极时，该路径受阻。每条弧与固定棱镜共用 6 次折射上限。

将偏转器放在 T4 粗坯下游。电路起弧后，先直行两拍，各走 4 格，再转向远端负极走 12 格。三拍共耗 20 点，粗坯按入射轴锁相。用可编程电极关闭低阻旁路，确保加工路径能连续放电。

## AE2 面板与线缆透弧特性

为了兼容三维多轴加工空间的自动摆料与收料，AE2 的以下组件对高压电弧**完全透明**：

* **AE2 细线缆**
* <ItemLink id="ae2:formation_plane" />（ME 成型面板）
* <ItemLink id="ae2:annihilation_plane" />（ME 破坏面板）

电弧穿过这些格位时不会被阻断，仅按普通空气格（`R = 2`）结算。因此即使目标粗坯的多个方向都布有光路，依然可以贴面接入 ME 面板进行自动换料与产物分拣。
