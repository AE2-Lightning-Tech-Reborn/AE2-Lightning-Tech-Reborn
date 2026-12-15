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

**大型过载处理工厂**是固定 **3×3×3** 的同步 **0t** 多方块加工设备，可作为大后期主力产线替代成排单方块机器。中央核心决定整机共享的操作额度与用途（普通过载加工或苍穹转换专用），背面九格自由安装功能仓室。

## 结构与搭建

控制器位于正面中心，中央核心紧贴控制器正后方，整个背面 3×3 均为功能仓位（支持四个水平朝向）。

<GameScene zoom="5" background="transparent" interactive={true}>
  <ImportStructure src="../assets/assemblies/large_overload_factory.snbt" />
  <DiamondAnnotation pos="1.5 1.5 0.5" color="#85f29e">控制器</DiamondAnnotation>
  <DiamondAnnotation pos="1.5 1.5 2.5" color="#f2d37a">背面 3×3 功能仓位</DiamondAnnotation>
  <IsometricCamera yaw="215" pitch="25" />
</GameScene>

| 结构部件 | 数量 | 说明 |
|----------|-----:|------|
| <ItemLink id="ae2lt:large_overload_frame" /> | 12 | 正面外圈及中层四角 |
| <ItemLink id="ae2lt:large_overload_casing" /> | 4 | 中层上下左右固定位 |
| <ItemLink id="ae2lt:large_overload_controller" /> | 1 | 正面中心 |
| 中央核心 | 1 | 控制器正后方：T1–T4 处理核心或原位苍穹转换核心 |
| 背面功能位 | 9 | 自由填入功能仓室或外壳 |

* **成型条件**：普通模式至少需要 **1 个样板仓或水晶仓**，最多 **1 个工艺核心仓**；例如装 1 工艺核心仓 + 1 能源仓 + 7 扩展样板仓可提供 **1,008 个样板槽**。
* **结构预览与投影**：点击控制器的**预览**（或在 JEI/EMI 查看结构）可旋转、分层查看建造图；点击顶栏投影按钮可在世界内投射半透明缺块与红框错块提示。
* **背包搭建**：控制器界面支持从背包分批自动补齐框架与外壳（创造模式无需材料），中央核心与背面仓室由玩家自行放置。

## 功能仓室与模式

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
| <ItemLink id="ae2lt:large_overload_expanded_pattern_hatch" /> | 144 槽（4 页） | 1 | 大容量样板仓，全部 4 页同步发布（翻页支持点击或滚轮） |
| <ItemLink id="ae2lt:large_overload_crystal_hatch" /> | 36 槽 | 1 | 放入常驻催化材料，自动生成虚拟催化样板（不消耗常驻材料，仍需真实流体） |
| <ItemLink id="ae2lt:large_overload_process_core_hatch" /> | 36 槽 | 0 | 放入工艺核心解锁额外配方族，每厂限 1 个，重复核心不叠加速率 |
| <ItemLink id="ae2lt:large_overload_energy_hatch" /> | — | 0 | 可选外部 FE 输入口，多仓共享整机 FE 缓冲且无每 tick 输入上限 |

* **独立网络**：加工仓仅从背面朝外一侧连接 ME，互不桥接；各仓可接入不同 ME 网络，各自从所属网络取料、扣闪电、补电与回流。
* **按单 / 被动模式**：每个加工仓可独立切换。**按单加工**向 ME CPU 发布样板；**被动生产**撤回 CPU 样板并定期从本仓网络主动取料加工（空闲约每 5 秒检查，完成后可在同 tick 连锁唤醒）。
* **条目管理**：加工仓左侧工具栏可切换至**条目视图**，点击单行随时启用或停用指定样板／虚拟催化条目。

## 核心档位、供能与闪电

<ItemGrid>
  <ItemIcon id="ae2lt:large_overload_core_t1" />
  <ItemIcon id="ae2lt:large_overload_core_t2" />
  <ItemIcon id="ae2lt:large_overload_core_t3" />
  <ItemIcon id="ae2lt:large_overload_core_t4" />
</ItemGrid>

| 处理核心 | 每 tick 源操作上限 | 外部 FE 缓冲 |
|----------|-------------------:|-------------:|
| <ItemLink id="ae2lt:large_overload_core_t1" /> | 1,024 | 167,772,160 FE |
| <ItemLink id="ae2lt:large_overload_core_t2" /> | 16,384 | 671,088,640 FE |
| <ItemLink id="ae2lt:large_overload_core_t3" /> | 262,144 | 2,684,354,560 FE |
| <ItemLink id="ae2lt:large_overload_core_t4" /> | 无限 | 10,737,418,240 FE |

* **按源操作计费**：倍增样板按实际包含的源配方次数消耗操作额度与资源（例如 4 倍样板计 4 次源操作）。
* **FE 供能策略**：普通模式 FE 消耗为**源配方总 FE 的 2 倍**，不限制每 tick 耗电但须足额支付。默认优先消耗外部 FE 缓冲，不足部分由工作仓所属 ME 网络自动补足；可在界面切为**仅外部 FE**。
* **闪电成本与代偿**：普通源操作每次至少支付 **1 高压闪电**（源配方更高则按源配方）。需要极高压闪电时内置 **4 高压 → 1 极高压** 单向代偿并支持混合支付，无需额外矩阵；极高压不可反向支付高压。

## 配方目录与工艺核心

普通 T1–T4 工厂无需工艺核心即可直接运行最终生效的[过载处理工厂](overload-processing-factory.md)配方。加工样板在**首次真实执行**时校验实际输入签名与全部产物；配方／标签重载或移除工艺核心后会自动失效。

| 工艺核心 | 解锁配方族 |
|----------|------------|
| <ItemLink id="ae2lt:large_factory_simulation_process_core" /> | [闪电模拟室](lightning-simulation-chamber.md) |
| <ItemLink id="ae2lt:large_factory_assembly_process_core" /> | [闪电装配室](lightning-assembly-chamber.md) |
| <ItemLink id="ae2lt:large_factory_catalyzer_process_core" /> | [水晶催化器](crystal-catalyzer.md)（配合水晶仓常驻材料使用） |

<OptionalSection modId="advanced_ae">
* **AdvancedAE**：已安装时，反应仓兼容配方会自动并入普通工厂的基础目录，无需工艺核心。
</OptionalSection>

<OptionalSection modId="neoecoae">
* **NeoECO AE**：放入 <ItemLink id="ae2lt:large_factory_integrated_workstation_process_core" /> 解锁集成工作站配方。
</OptionalSection>

<OptionalSection modId="ae2cs">
* **AE2 Crystal Science**：分别放入 <ItemLink id="ae2lt:large_factory_crystal_aggregator_process_core" />、<ItemLink id="ae2lt:large_factory_crystal_pulverizer_process_core" />、<ItemLink id="ae2lt:large_factory_circuit_etcher_process_core" /> 解锁晶体聚合、晶体粉碎与电路蚀刻配方。
</OptionalSection>

<OptionalSection modId="extendedae">
* **ExtendedAE**：放入 <ItemLink id="ae2lt:large_factory_crystal_assembler_process_core" /> 解锁水晶装配器配方。
</OptionalSection>

## 苍穹转换专用成型

在末地星舰中，可直接围绕天然 <ItemLink id="ae2lt:firmament_conversion_core" /> **原地搭建**相同 3×3×3 结构（需先清空其库存与进行中任务，且至少安装 1 个样板仓）：

* **专用范围**：仅接受苍穹转换配方，忽略工艺核心仓与水晶仓。
* **固定规格**：整机固定 **1,024 次源操作/tick**，**加工 FE 为零**，每次源操作消耗 **1 极高压闪电**（支持 4 高压代偿）。
* **独占接管**：成型期间停用原单机交互与自动输入，且成型或重建不会重新抽取星舰天然战利品。

## 合成路线与资源恢复

* **大后期装配**：外壳与约束框架在[过载处理工厂](overload-processing-factory.md)中压制；控制器、功能仓、T1–T4 核心与工艺核心均在[闪电装配室](lightning-assembly-chamber.md)中消耗极高压闪电装配。装入**闪电装配工艺核心**后，可用现有大型工厂同步加速更高阶核心的制备。
* **同 tick 连锁**：搭配[天枢超算](../tianshu/tianshu-index.md)或时间轮 CPU 时，产物可在同一 tick 内直接交回并推进后续步骤；普通 CPU 则在下一 tick 通过仓室 ME 网络回流。
* **资源恢复胶囊**：网络满存储、断网、换网或拆除持有资源的仓室／带电控制器时，资源安全留存于账本并可导出 <ItemLink id="ae2lt:large_factory_recovery_capsule" />。手持胶囊右击任意联网加工仓即可将资源转入该网络，未写入部分保留在原胶囊中，复制胶囊不会复制资源。
