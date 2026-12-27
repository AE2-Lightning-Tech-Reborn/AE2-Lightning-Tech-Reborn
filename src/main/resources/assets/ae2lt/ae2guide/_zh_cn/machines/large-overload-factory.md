---
navigation:
  title: 大型过载处理工厂
  icon: ae2lt:large_overload_controller
  parent: machines/machines-index.md
  position: 80
item_ids:
  - ae2lt:large_overload_controller
  - ae2lt:large_overload_frame
  - ae2lt:large_overload_casing
  - ae2lt:large_overload_core_t1
  - ae2lt:large_overload_core_t2
  - ae2lt:large_overload_core_t3
  - ae2lt:large_overload_core_t4
  - ae2lt:large_overload_pattern_hatch
  - ae2lt:large_overload_expanded_pattern_hatch
  - ae2lt:large_overload_crystal_hatch
  - ae2lt:large_overload_process_core_hatch
  - ae2lt:large_overload_energy_hatch
  - ae2lt:large_factory_recovery_capsule
  - ae2lt:large_factory_simulation_process_core
  - ae2lt:large_factory_assembly_process_core
  - ae2lt:large_factory_catalyzer_process_core
  - ae2lt:large_factory_integrated_workstation_process_core
  - ae2lt:large_factory_crystal_aggregator_process_core
  - ae2lt:large_factory_crystal_pulverizer_process_core
  - ae2lt:large_factory_crystal_infuser_process_core
  - ae2lt:large_factory_pulse_centrifuge_process_core
  - ae2lt:large_factory_resonating_aggregator_factory_process_core
  - ae2lt:large_factory_crystal_assembler_process_core
---

# 大型过载处理工厂

<ItemImage id="ae2lt:large_overload_controller" scale="2" float="left" />

**大型过载处理工厂**是固定 **3×3×3** 的多方块加工设备，能够在原料、能源与闪电满足时瞬时完成整批加工，用于大后期集中承载大规模产线。中央核心决定整机共享的处理上限与运行模式（普通过载加工或苍穹转换专用），背面九格用于自由装配功能仓室。

T1 工厂可以走晶格或电弧路线。升级到 T2 或扩展工艺种类时，两条产线都要用到。

## 结构与搭建

控制器位于正面正中，中央核心紧贴控制器正后方，整个背面 3×3 均为功能仓位（支持四个水平朝向）。

<GameScene zoom="5" background="transparent" interactive={true}>
  <ImportStructure src="../assets/assemblies/large_overload_factory.snbt" />
  <DiamondAnnotation pos="1.5 1.5 0.5" color="#85f29e">控制器</DiamondAnnotation>
  <DiamondAnnotation pos="1.5 1.5 2.5" color="#f2d37a">背面 3×3 功能仓位</DiamondAnnotation>
  <IsometricCamera yaw="215" pitch="25" />
</GameScene>

| 结构部件 | 数量 | 位置说明 |
|----------|-----:|----------|
| <ItemLink id="ae2lt:large_overload_frame" /> | 12 | 正面外圈及中层四角 |
| <ItemLink id="ae2lt:large_overload_casing" /> | 4 | 中层上下左右固定位 |
| <ItemLink id="ae2lt:large_overload_controller" /> | 1 | 正面中心 |
| 中央核心 | 1 | 控制器正后方：T1–T4 处理核心或星舰苍穹转换核心 |
| 背面功能位 | 9 | 自由安装功能仓室或外壳 |

* **成型要求**：普通模式需至少 **1 个样板仓或水晶仓**、最多 **1 个工艺核心仓**（例如 1 工艺核心仓、1 能源仓与 7 扩展样板仓可提供 **1,008 个样板槽**）。多台工厂不可共用方块且须整机位于已加载区块；成型后右击任意框架或外壳可直开控制器。
* **结构预览与重检**：控制器界面提供**结构预览**（旋转、分层与世界投影）与**重检结构**（聊天栏提示错误坐标并高亮问题方块）。
* **自动搭建**：点击**自动搭建**消耗背包中的框架与外壳补齐空气格位（不替换已有方块）；核心与背面仓室需手动放置。

## 功能仓室与运行模式

<ItemGrid>
  <ItemIcon id="ae2lt:large_overload_pattern_hatch" />
  <ItemIcon id="ae2lt:large_overload_expanded_pattern_hatch" />
  <ItemIcon id="ae2lt:large_overload_crystal_hatch" />
  <ItemIcon id="ae2lt:large_overload_process_core_hatch" />
  <ItemIcon id="ae2lt:large_overload_energy_hatch" />
</ItemGrid>

| 仓室 | 容量 | ME 频道 | 用途 |
|------|-----:|--------:|------|
| <ItemLink id="ae2lt:large_overload_pattern_hatch" /> | 36 槽 | 1 | 存放编码加工样板（不支持合成样板） |
| <ItemLink id="ae2lt:large_overload_expanded_pattern_hatch" /> | 144 槽（4 页） | 1 | 4 页同时生效，支持点击或滚轮翻页 |
| <ItemLink id="ae2lt:large_overload_crystal_hatch" /> | 36 槽 | 1 | 配合水晶催化工艺核心，放 1 枚催化剂即可提供对应配方（不消耗、堆叠不增产、上限 256 项，流体仍须供应） |
| <ItemLink id="ae2lt:large_overload_process_core_hatch" /> | 36 槽 | 0 | 放入工艺核心解锁配方类别，每厂限 1 个，同种不可重复放入 |
| <ItemLink id="ae2lt:large_overload_energy_hatch" /> | — | 0 | 可选外部 FE 输入口，多仓共享缓冲且无速率上限 |

* **独立连网**：加工仓仅背面朝外接入 ME 且互不互通（各占 1 频道、待机 4 AE/t）；可分接不同网络，各自完成扣料、扣电、闪电与回流。
* **按单加工 / 被动生产**：各仓独立切换。**按单加工**响应 ME 合成；**被动生产**直接消耗网络原料持续加工，不向合成 CPU 暴露样板。
* **加工条目**：左侧工具栏切换至**加工条目**可逐项启停，悬停查看匹配状态、折算次数及单次能耗与闪电。

## 核心档位、供能与闪电

<ItemGrid>
  <ItemIcon id="ae2lt:large_overload_core_t1" />
  <ItemIcon id="ae2lt:large_overload_core_t2" />
  <ItemIcon id="ae2lt:large_overload_core_t3" />
  <ItemIcon id="ae2lt:large_overload_core_t4" />
</ItemGrid>

| 处理核心 | 每 tick 处理上限 | 外部 FE 缓冲 |
|----------|-----------------:|-------------:|
| <ItemLink id="ae2lt:large_overload_core_t1" /> | 1,024 次 | 167,772,160 FE |
| <ItemLink id="ae2lt:large_overload_core_t2" /> | 16,384 次 | 671,088,640 FE |
| <ItemLink id="ae2lt:large_overload_core_t3" /> | 262,144 次 | 2,684,354,560 FE |
| <ItemLink id="ae2lt:large_overload_core_t4" /> | 无上限 | 10,737,418,240 FE |

* **倍增样板计费**：多倍样板按实际对应的原配方次数扣除处理上限、FE 与闪电（如 4 倍样板计 4 次）。
* **供能方式**：普通模式默认消耗**原配方总 FE 的 2 倍**（无功率上限，须足额支付），优先消耗外部 FE 缓冲，不足由所属 ME 网络补足；可在控制器或已成型仓室切换为**仅外部 FE**。
* **闪电成本与替代**：每次原配方至少消耗 **1 高压闪电**（原值更高按原值计）。需极高压闪电时内置 **4 高压 → 1 极高压** 单向代偿与混合支付，无需坍缩矩阵。

## 配方支持与工艺核心

普通 T1–T4 工厂默认支持[过载处理工厂](overload-processing-factory.md)的全部配方。样板首次执行时核对实际输入与全部产物（含副产物与流体，须按同一整数倍匹配），移出对应工艺核心后相关配方停止生效。

| 工艺核心 | 额外开放的配方类别 |
|----------|--------------------|
| <ItemLink id="ae2lt:large_factory_simulation_process_core" /> | [闪电模拟室](lightning-simulation-chamber.md) |
| <ItemLink id="ae2lt:large_factory_assembly_process_core" /> | [闪电装配室](lightning-assembly-chamber.md) |
| <ItemLink id="ae2lt:large_factory_catalyzer_process_core" /> | [水晶催化器](crystal-catalyzer.md)（配合水晶仓） |

<OptionalSection modId="advanced_ae">
* **AdvancedAE**：兼容的反应仓配方自动归入普通工厂的基础范围，无需工艺核心。
</OptionalSection>

<OptionalSection modId="neoecoae">
* **NeoECO AE**：放入 <ItemLink id="ae2lt:large_factory_integrated_workstation_process_core" /> 开放集成工作站配方。
</OptionalSection>

<OptionalSection modId="ae2cs">
* 安装 **AE2 Crystal Science** 后，<ItemLink id="ae2lt:large_factory_crystal_aggregator_process_core" /> 解锁晶体聚合配方，<ItemLink id="ae2lt:large_factory_crystal_pulverizer_process_core" /> 解锁晶体粉碎配方。
* 水晶科技提供对应配方时，**晶体注能工艺核心**和**脉冲离心工艺核心**分别解锁晶体注能和脉冲离心。谐振晶能聚合工厂有独立配方时，才会出现**谐振晶能聚合工艺核心**。配方所需的流体也要写入样板。
</OptionalSection>

<OptionalSection modId="extendedae">
* **ExtendedAE**：放入 <ItemLink id="ae2lt:large_factory_crystal_assembler_process_core" /> 开放水晶装配器配方。
</OptionalSection>

## 苍穹转换专用成型

在末地星舰范围内，围绕已清空的天然**苍穹转换核心**原地搭建 3×3×3 结构，且背面至少装配 1 个样板仓（脱离星舰无法成型）：

* **专用范围**：仅支持苍穹转换配方；工艺核心仓、水晶仓与能源输入仓均不生效，背面仅需样板仓与外壳。
* **固定规格**：每 tick **1,024 次**处理上限，**0 加工 FE**，每次消耗 **1 极高压闪电**（支持 4 高压代偿）。
* **运行状态**：成型期间核心独立加工与自动输入暂停，拆除后恢复；不影响星舰自然奖励。

## 产物交付与资源恢复

* **产物交付**：接入[天枢超算](../tianshu/tianshu-index.md)等高速合成设备时产物直接衔接下一步；常规合成 CPU 经所属 ME 网络收回。
* **资源恢复胶囊**：存储满或断网时未交付资源暂留仓内并待原网络恢复后自动回流（期间暂停接单）。换网后防混料不自动回流，可点仓室左侧**取出恢复胶囊**导出；拆除带滞留资源的仓室或带电控制器时亦会掉落 <ItemLink id="ae2lt:large_factory_recovery_capsule" />（外部 FE 换算为 AE 存入）。手持胶囊右击联网加工仓即可退回，余量保留，复制无效。
