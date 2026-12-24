---
navigation:
  parent: arc-processing/arc-index.md
  title: 基础电路与接线规范
  position: 10
  icon: ae2lt:arc_discharger
item_ids:
  - ae2lt:arc_discharger
  - ae2lt:arc_conductor
  - ae2lt:arc_positive_electrode
  - ae2lt:arc_negative_electrode
  - ae2lt:ionized_alloy_blank
  - ae2lt:ionized_alloy_block
---

# 基础电路与接线规范

本节介绍组成一条合法电弧电路所需的最小组件、正确接线规则，以及放电器的供电与红石模式。

## 最小闭合回路示意

拖动下方 3D 视图可旋转观察基础电路的接线关系（仅展示 `2` 格基础气隙的连通方式）：

<GameScene zoom="5" background="transparent" interactive={true}>
  <ImportStructure src="../assets/assemblies/arc_basic_circuit.snbt" />
  <DiamondAnnotation pos="1.5 0.5 0.5" color="#f2d37a">高压放电器</DiamondAnnotation>
  <DiamondAnnotation pos="0.5 0.5 2.5" color="#ff8a7a">正极（朝东发射 →）</DiamondAnnotation>
  <DiamondAnnotation pos="3.5 0.5 2.5" color="#80c6ff">负极（朝西接收 ←）</DiamondAnnotation>
  <BoxAnnotation min="1 0 2" max="3 1 3" color="#85f29e" alwaysOnTop={true}>气隙（冷起弧上限 2 格冷空气）</BoxAnnotation>
  <IsometricCamera yaw="210" pitch="32" />
</GameScene>

接线时必须遵守 **4 条基本规则**：

1. **正负极必须连回同一台放电器**：只把导线接到正极而让负极悬空，或把负极接到另一台放电器上，都无法构成有效回路。
2. **正负极必须正对光路**：正极从发射面发出电弧，负极只有接收面正对来弧方向才能成功接弧；**空手潜行右键电极**可原地旋转朝向。
3. **同一导电网禁止出现 2 台及以上放电器**：一旦两台 <ItemLink id="ae2lt:arc_discharger" /> 通过导线、电极、放电矩阵或 <ItemLink id="ae2lt:ionized_alloy_block" /> 彼此连通，网络会立刻进入 **`SHORT` 短路锁死**状态并停止放电，拆断多余连接即可恢复。
4. **电极不可紧贴**：正负极紧挨在一起（气隙 `L = 0`）无法起弧，中间至少留 `1` 格。

## 核心基础组件

* <ItemLink id="ae2lt:arc_discharger" /> — 电路的电源与储能核心
* <ItemLink id="ae2lt:arc_conductor" /> — 将放电器与各电极连成同一导电网络
* <ItemLink id="ae2lt:arc_positive_electrode" /> — 电弧发射端（按朝向沿直线发射）
* <ItemLink id="ae2lt:arc_negative_electrode" /> — 电弧接收端（接收面须正对来弧）

<Row>
  <RecipeFor id="ae2lt:arc_discharger" />
  <RecipeFor id="ae2lt:arc_conductor" />
</Row>
<Row>
  <RecipeFor id="ae2lt:arc_positive_electrode" />
  <RecipeFor id="ae2lt:arc_negative_electrode" />
</Row>

## 放电器参数与红石模式

右键打开 <ItemLink id="ae2lt:arc_discharger" /> 界面，左侧边栏可切换红石模式，主面板实时显示储能、峰限与状态：

* **默认电气参数**：储能上限 `80`、单拍峰值上限 `24/t`、每拍回充 `+12/t`。
* **充能途径**：优先消耗接入的 ME 网络高压闪电或外部 FE 电能，同时具备基础静电回充；被世界雷击命中时会直接补充大量电弧能量。
* **四种红石模式**：
  * **高电平开启**（默认）：有红石信号时工作。
  * **低电平开启**：无红石信号时工作。
  * **常开**：忽略红石持续工作。
  * **单次脉冲**：检测到一次红石上升沿后，自动执行 `1 拍点火 + 4 拍过载` 并停机，适合手动点烧与调试。

## 首批起步材料：T1 电离合金

<RecipeFor id="ae2lt:ionized_alloy_blank" />

* <ItemLink id="ae2lt:ionized_alloy_blank" /> 的特殊之处在于它**不算冷空气**（冷格记为 `0`），只需要 **`L ≥ 4`**（温弧及以上）的电弧穿过即可成型为 <ItemLink id="ae2lt:ionized_alloy_block" />。
* 成型后的 <ItemLink id="ae2lt:ionized_alloy_block" /> 会同时具备**低阻透弧（`R = 1`）**与**6 邻格导电**两种物理特性——这意味着它可以像导线一样把相邻的断电回路直接连通起来。
