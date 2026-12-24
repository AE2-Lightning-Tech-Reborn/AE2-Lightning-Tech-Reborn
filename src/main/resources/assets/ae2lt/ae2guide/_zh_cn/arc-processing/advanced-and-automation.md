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
* 适用于需要同拍并发多条长弧，或路径叠加了多个偏转器而超出默认 `24/t` 峰限的场景。
* 同样属于导电节点，注意不要借它把两台不同放电器连通在一起，否则会触发 `SHORT` 短路锁死。

## 3. 电弧偏转器

<ItemLink id="ae2lt:arc_deflector" /> 摆放在光路中，用于按拍动态改写选路优先级：

<RecipeFor id="ae2lt:arc_deflector" />

* 右键打开界面配置周期与激活拍位。
* 在**激活拍**中，任何经过该偏转器的畅通路径都会获得**最高路由优先级（`priority = 1 > 0`）**，无视总阻力优先胜出。
* **代价与约束**：每经过 1 格激活偏转器额外消耗 **`+4` 能量**；且**无法绕过冷起弧（`冷格 ≤ 2`）**限制。

## AE2 面板与线缆透弧特性

为了兼容三维多轴加工空间的自动摆料与收料，AE2 的以下组件对高压电弧**完全透明**：

* **AE2 细线缆**
* <ItemLink id="ae2:formation_plane" />（ME 成型面板）
* <ItemLink id="ae2:annihilation_plane" />（ME 破坏面板）

电弧穿过这些格位时不会被阻断，仅按普通空气格（`R = 2`）结算。因此即使目标粗坯的多个方向都布有光路，依然可以贴面接入 ME 面板进行自动换料与产物分拣。
