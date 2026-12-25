---
navigation:
  parent: arc-processing/arc-index.md
  title: 材料阶梯与折弧光学
  position: 30
  icon: ae2lt:arc_prism
item_ids:
  - ae2lt:arc_prism
  - ae2lt:phase_crystal_blank
  - ae2lt:phase_crystal_block
  - ae2lt:phase_core_blank
  - ae2lt:phase_core_block
  - ae2lt:firmament_arc_blank
  - ae2lt:firmament_arc_core_block
  - ae2lt:scorched_firmament_arc_blank
  - ae2lt:celestial_blank
  - ae2lt:celestial_singularity_core_block
  - ae2lt:scorched_celestial_blank
---

# 材料阶梯与折弧光学

本节完整列出折弧棱镜的光学法则，以及 T2–T5 各档材料的精准成型条件、热态预热机制与失谐退火规则。

## 折弧棱镜与光学法则

<ItemLink id="ae2lt:arc_prism" /> 可在三维空间中将电弧原地偏折 **90°**，用于折叠长弧空间或调整入射轴向。

<RecipeFor id="ae2lt:arc_prism" />

* **切换朝向**：手持 <ItemLink id="ae2lt:arc_analyzer" /> 右键棱镜，可在 6 种 45° 朝向间循环切换。
* **折射上限**：单道电弧最多连续经过 **6 次**折射，超出会被阻断。
* **侧面阻断**：来弧必须位于棱镜对应的折射平面内；从垂直方向撞击棱镜侧面会直接阻断光路。
* **自交规则**：同一道电弧经棱镜折返后，**允许从正交方向再次穿过自己经过过的格子**；但若沿同一轴线原路撞回已走过的格子（同轴自环），会被引擎安全阻断。

| 符号 | 折射平面 | 折射映射（双向可逆） | 垂直阻断方向 |
| :---: | :---: | --- | --- |
| `/` | 水平 XZ | 东 ↔ 北，西 ↔ 南 | 上、下 |
| `\` | 水平 XZ | 东 ↔ 南，西 ↔ 北 | 上、下 |
| `X↗` | 竖直 XY | 东 ↔ 上，西 ↔ 下 | 北、南 |
| `X↘` | 竖直 XY | 东 ↔ 下，西 ↔ 上 | 北、南 |
| `Z↗` | 竖直 ZY | 南 ↔ 上，北 ↔ 下 | 东、西 |
| `Z↘` | 竖直 ZY | 南 ↔ 下，北 ↔ 上 | 东、西 |

---

## T2：相位结晶块

<RecipeFor id="ae2lt:phase_crystal_blank" />

* **成型条件**：**过载脉冲（第 1～4 刻）** + **高能长弧（`L ≥ 12`）**。
* **物理特性**：成型后的 <ItemLink id="ae2lt:phase_crystal_block" /> 立刻成为**绝对绝缘体**，阻断所在支路。
* **设计要点**：配合阻力梯度或并联支路，成品的自绝缘特性可使后续电弧自动改道。

---

## T3：相位核心块

<RecipeFor id="ae2lt:phase_core_blank" />

* **成型条件**：**同一电弧刻内**，至少 **2 个互相正交的轴向**（如 X+Z、X+Y 或 Z+Y）均以 **`L ≥ 12`** 的高能长弧击中同一块 <ItemLink id="ae2lt:phase_core_blank" />（不要求过载脉冲）。
* **物理特性**：成型后的 <ItemLink id="ae2lt:phase_core_block" /> 是**永久电离触媒**——自身及上下左右前后 6 个紧邻格永久保持 **`R = 1`** 且 **`0` 冷空气**。
* **设计要点**：除多路电路同拍正交交汇外，也可利用棱镜的「允许正交自交」规则，使单道长弧从两个垂直方向先后穿过同一目标格。

---

## T4 & T5：两阶段热态预热与锁相机制

<ItemLink id="ae2lt:firmament_arc_blank" /> 与 <ItemLink id="ae2lt:celestial_blank" /> 拥有内部热态，必须先温和预热、再高能锁相：

1. **阶段 A — 温弧预热**：用**单轴温弧（`L = 4–8` 格）**连续击中 **2 拍**。
   * 仅打 1 拍就中断时，预热进度归零。
   * 满 2 拍后粗坯进入**激发态**，并获得 **2 拍保温窗口**。
   * 保温窗口内若再次受到合法温弧击中，保温倒计时会刷新回满；超时冷却后退回冷态。
2. **阶段 B — 高能长弧锁相**：在激发态保温窗口内切换为 **`L ≥ 12`** 高能长弧完成锁相。

### T4：穹弧核心

<RecipeFor id="ae2lt:firmament_arc_blank" />

* **锁相条件**：激发态下受到任意**单轴 `L ≥ 12`** 长弧击中一次即成型为 <ItemLink id="ae2lt:firmament_arc_core_block" />。
* **成品极化规律**：成品是一块**相变折弧棱镜**，其朝向由锁相轴决定——**X 轴 → `/`**、**Z 轴 → `\`**、**Y 轴 → `X↗`**。

### T5：天体奇点核心

<RecipeFor id="ae2lt:celestial_blank" />

* **锁相条件**：激发态下需要集齐 **X、Y、Z 全部三个正交轴**的 `L ≥ 12` 长弧击中。
* **两种合法蓄轴方式**：
  * **同刻齐射**：在激发态同一拍同时从 X、Y、Z 三轴击中，立刻成型。
  * **分步蓄轴**：在保温窗口内逐轴击中尚未点亮的正交轴——**每成功蓄入一个新轴向，保温窗口都会自动刷新回满**，直到三轴集齐瞬间成型为 <ItemLink id="ae2lt:celestial_singularity_core_block" />。

---

## 失谐废块与 100% 退火复原

在**冷态**（尚未完成 2 拍温弧预热）下，如果 <ItemLink id="ae2lt:firmament_arc_blank" /> 或 <ItemLink id="ae2lt:celestial_blank" /> 遭到 `L ≥ 12` 长弧或多轴击中，会立即冷淬为 <ItemLink id="ae2lt:scorched_firmament_arc_blank" /> 或 <ItemLink id="ae2lt:scorched_celestial_blank" />：

* 失谐废块表现为**永久绝缘体**，会卡停当前光路以提示时序异常。
* 将失谐废块挖下后放进熔炉或高炉烧制，即可 **100% 退火还原为原粗坯**，不会造成任何原料永久损失。
