---
navigation:
  title: 水晶催化器
  icon: ae2lt:crystal_catalyzer
  parent: machines/machines-index.md
item_ids:
  - ae2lt:crystal_catalyzer
---

# 水晶催化器

<Row>
  <BlockImage id="ae2lt:crystal_catalyzer" scale="4" />
</Row>

**水晶催化器**在不消耗催化剂的前提下，利用流体与能量持续增殖水晶或水晶粉；后期亦可接入[大型过载处理工厂](large-overload-factory.md)的水晶仓集中运行。

## 槽位与容量

| 属性 | 数值与说明 |
|------|------------|
| 催化剂槽上限 | 256（加工中不会消耗） |
| 输出槽上限 | 16,384 |
| 流体槽与适用流体 | 16,000 mB，按配方要求供液（常见为水，部分模组配方需专用流体） |
| 能源与闪电 | 内置 1,000,000 FE；消耗配方指定的 FE 与闪电 |
| 矩阵槽 | 1 枚 <ItemLink id="ae2lt:lightning_collapse_matrix" />，使单轮产出 **×8** |
| 加工周期 | 依配方而定（常见水晶路线最低约 20 tick，粉化路线约 40 tick） |
| 产出量 | 配方基础产量 × 并行数 ×（安装矩阵时 ×8） |
| 升级槽 | 1 张 AE2 <ItemLink id="ae2:redstone_card" /> |

## 工作机制

* **模式切换**：界面可在**水晶**模式与**粉化**模式之间切换，两种模式共享催化剂槽、流体槽与输出槽。催化剂在整个催化过程中**不会被消耗**。
* **并行与消耗**：锁定配方时，并行数按「槽内催化剂数量 ÷ 配方所需催化剂数量」向下取整，并受输出槽总容量限制。无论并行数多高，每轮仍**只消耗配方指定的单份流体与闪电**；FE 与时长遵循配方定义。输出空间不足时会暂停当前轮次。
* **母岩增产路线**：放入无瑕的过载水晶母岩、无瑕的赛特斯石英母岩等不退化母岩时，基础产量为 16（实际结果按成熟晶簇的采集掉落动态解析；若数据包修改导致多种不同产物或无掉落，则无法匹配配方）。以默认 20 tick 的无瑕母岩配方为例：
  * 1 枚母岩无矩阵：每轮产出 **16** 个。
  * 1 枚母岩加矩阵：每轮产出 **128** 个。
  * 128 枚母岩加矩阵：每轮产出 **16,384** 个（需保持输出及时抽取以维持 20 TPS 下的理论速率）。
* **红石与自动化**：支持配置输出面与自动弹出。安装红石卡后提供忽略、有信号、无信号三档；红石暂停时保留进度，已完成产物仍可通过自动弹出离开。

<OptionalSection modId="appflux">
### 网络 FE 补能

安装 Applied Flux 后，水晶催化器在接入存有 FE 的 ME 网络时，除了外部 FE 线缆供电外，也会自动从网络补充内部 1,000,000 FE 缓存。
</OptionalSection>

<OptionalSection modId="oritech">
### Oritech 专用流体配方

安装 Oritech 后，部分催化配方（如**辐水晶块**、**铀晶体**）要求 Oritech 专用流体而非水，具体所需流体类型与用量请以配方查看器为准。
</OptionalSection>

<OptionalSection modId="justdirethings">
### Just Dire Things 专用流体配方

安装 Just Dire Things 后，时间水晶相关催化配方需要专用流体而非水，请参照配方查看器通入对应流体。
</OptionalSection>
