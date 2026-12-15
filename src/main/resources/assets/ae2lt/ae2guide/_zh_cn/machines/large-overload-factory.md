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
  - ae2lt:large_factory_circuit_etcher_process_core
  - ae2lt:large_factory_crystal_assembler_process_core
---

# 大型过载处理工厂

<ItemImage id="ae2lt:large_overload_controller" scale="2" float="left" />

**大型过载处理工厂**是固定 **3×3×3** 的多方块加工设备，能够在原料、能源与闪电满足时瞬时完成整批加工，用于大后期集中承载大规模产线。中央核心决定整机共享的处理上限与运行模式（普通过载加工或苍穹转换专用），背面九格用于自由装配功能仓室。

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

* **成型要求**：普通模式至少需要 **1 个样板仓或水晶仓**，最多 **1 个工艺核心仓**。例如装配 1 个工艺核心仓、1 个能源输入仓与 7 个扩展样板仓，可提供 **1,008 个样板槽**。
* **结构预览与投影**：在控制器界面点击**预览**（或在配方查看器中查看结构）可旋转与分层浏览；点击顶栏投影按钮可在世界内以半透明与红框标示缺失或错放的方块。
* **背包搭建**：控制器界面支持消耗背包中的框架与外壳自动补齐结构（创造模式不消耗材料）；中央核心与背面仓室需手动放置。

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
| <ItemLink id="ae2lt:large_overload_pattern_hatch" /> | 36 槽 | 1 | 存放编码加工样板 |
| <ItemLink id="ae2lt:large_overload_expanded_pattern_hatch" /> | 144 槽（4 页） | 1 | 大容量样板仓，全部 4 页均可生效（支持点击或滚轮翻页） |
| <ItemLink id="ae2lt:large_overload_crystal_hatch" /> | 36 槽 | 1 | 放入催化材料即可自动提供对应催化配方（材料不消耗，配方所需流体仍须供应） |
| <ItemLink id="ae2lt:large_overload_process_core_hatch" /> | 36 槽 | 0 | 放入工艺核心以开放对应配方类别，每厂限 1 个，重复核心不叠加效率 |
| <ItemLink id="ae2lt:large_overload_energy_hatch" /> | — | 0 | 可选的外部 FE 输入口，多仓共享整机 FE 缓冲且无输入速率上限 |

* **独立连网**：加工仓仅从背面朝外一侧连接 ME 线缆且互不互通；各仓可分别接入不同的 ME 网络，原料提取、闪电扣除、ME 补能与产物回流均在各自所属网络内完成。
* **按单加工 / 被动生产**：每个加工仓可独立切换模式。**按单加工**响应 ME 合成请求；**被动生产**不向合成 CPU 暴露样板，而是直接从所属网络提取原料持续加工。
* **条目启停**：在加工仓左侧工具栏切换至**条目视图**，可逐项启用或停用单个样板或催化配方。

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

* **倍增样板计费**：若单张加工样板编码了多倍原配方，执行时将按实际对应的原配方次数扣除处理上限、FE 与闪电（例如 4 倍样板计 4 次）。
* **供能方式**：普通模式消耗**原配方总 FE 的 2 倍**，单次处理无功率上限，但须足额支付。默认优先使用外部 FE 缓冲，不足时由对应仓室所在的 ME 网络自动补足；可在界面切换为**仅外部 FE**。
* **闪电成本与替代**：普通模式每次原配方至少消耗 **1 高压闪电**（原配方需求更高时按原值结算）。需要极高压闪电时内置 **4 高压闪电替代 1 极高压闪电** 机制并支持混合支付，无需额外安装坍缩矩阵；极高压闪电不可反向替代高压闪电。

## 配方支持与工艺核心

普通 T1–T4 工厂无需工艺核心即可直接加工[过载处理工厂](overload-processing-factory.md)的全部配方。加工样板在首次执行时核对实际原料与全部产物，移出对应工艺核心后相关配方将停止执行。

| 工艺核心 | 额外开放的配方类别 |
|----------|--------------------|
| <ItemLink id="ae2lt:large_factory_simulation_process_core" /> | [闪电模拟室](lightning-simulation-chamber.md) |
| <ItemLink id="ae2lt:large_factory_assembly_process_core" /> | [闪电装配室](lightning-assembly-chamber.md) |
| <ItemLink id="ae2lt:large_factory_catalyzer_process_core" /> | [水晶催化器](crystal-catalyzer.md)（配合水晶仓内的催化材料运行） |

<OptionalSection modId="advanced_ae">
* **AdvancedAE**：兼容的反应仓配方自动归入普通工厂的基础范围，无需工艺核心。
</OptionalSection>

<OptionalSection modId="neoecoae">
* **NeoECO AE**：放入 <ItemLink id="ae2lt:large_factory_integrated_workstation_process_core" /> 开放集成工作站配方。
</OptionalSection>

<OptionalSection modId="ae2cs">
* **AE2 Crystal Science**：分别放入 <ItemLink id="ae2lt:large_factory_crystal_aggregator_process_core" />、<ItemLink id="ae2lt:large_factory_crystal_pulverizer_process_core" />、<ItemLink id="ae2lt:large_factory_circuit_etcher_process_core" /> 开放晶体聚合、晶体粉碎与电路蚀刻配方。
</OptionalSection>

<OptionalSection modId="extendedae">
* **ExtendedAE**：放入 <ItemLink id="ae2lt:large_factory_crystal_assembler_process_core" /> 开放水晶装配器配方。
</OptionalSection>

## 苍穹转换专用成型

在末地星舰内，可围绕天然的 <ItemLink id="ae2lt:firmament_conversion_core" /> **原地搭建** 3×3×3 结构（搭建前须清空核心内物品与未完成的加工，且背面至少装配 1 个样板仓）：

* **专用范围**：仅支持苍穹转换配方，工艺核心仓与水晶仓不生效。
* **固定规格**：整机固定每 tick **1,024 次**处理上限，**不消耗加工 FE**，每次消耗 **1 极高压闪电**（同样支持 4 高压闪电替代）。
* **运行状态**：成型期间原核心的独立加工与自动输入暂停，拆除结构后恢复原状；成型或重建不会重置星舰自然奖励。

## 制作路线与资源恢复

* **制作方式**：外壳与约束框架在[过载处理工厂](overload-processing-factory.md)中压制；控制器、五种功能仓、T1–T4 核心与工艺核心均在[闪电装配室](lightning-assembly-chamber.md)中消耗极高压闪电装配。装入**闪电装配工艺核心**后，可用已成型的大型工厂加速更高阶核心的装配。
* **产物交付**：配合[天枢超算](../tianshu/tianshu-index.md)等高速合成设备时，产物可直接衔接到后续合成步骤；常规合成 CPU 则经由仓室所属的 ME 网络收回产物。
* **资源恢复胶囊**：当网络存储已满、断网、换网，或拆除存有未交付资源的仓室与带电控制器时，资源不会丢失，可通过 <ItemLink id="ae2lt:large_factory_recovery_capsule" /> 导出。手持胶囊右击任意联网加工仓即可将资源退回该网络；未能一次写入的余量保留在胶囊中，复制胶囊不会增加资源。
