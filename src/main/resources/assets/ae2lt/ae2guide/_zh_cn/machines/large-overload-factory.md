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

固定 **3 × 3 × 3** 的多方块加工设备，可同步执行配方。中央处理核心决定整台工厂共享的吞吐预算。一个样板若编码了四次源配方，就消耗四次操作额度并支付四份成本。

## 获取与科技路线

大型过载处理工厂的全部部件与工艺核心均属于大后期工业装配产物，不再通过普通工作台合成：

* **外壳与约束框架**：在**过载处理工厂**中由过载机械框架、天枢／矩阵结构件、拓扑晶格与苍穹合金压制而成。
* **控制器、五种功能仓、T1–T4 处理核心与 8 种工艺核心**：在**闪电装配室**中消耗极高压闪电装配。
* **T1 → T4 阶梯演进**：T1 整合单方块过载处理工厂、闪电坍缩矩阵、纠缠拓扑晶格与苍穹材料；T2 引入天枢与物质扭曲矩阵的量子主核心；T3–T4 进一步需要双系过载主核心、超维拓扑晶格、苍穹超导线与浮空物质。
* **工艺核心**：将 16 台对应源机器与高阶过载材料浓缩为单枚解锁核心（联动模组核心在对应模组加载时自动启用）。装配出**雷电装配工艺核心**后，可用现有大型工厂同步加速高阶核心的制备。

## 建造

控制器位于正面中心。结构向左右、上下各延伸一格，向控制器背后延伸两格。中央处理核心紧贴控制器正后方一格；整个背面九格均为功能仓位。

<GameScene zoom="5" background="transparent" interactive={true}>
  <ImportStructure src="../assets/assemblies/large_overload_factory.snbt" />
  <DiamondAnnotation pos="1.5 1.5 0.5" color="#85f29e">控制器</DiamondAnnotation>
  <DiamondAnnotation pos="1.5 1.5 2.5" color="#f2d37a">背面 3 × 3 功能仓区</DiamondAnnotation>
  <IsometricCamera yaw="215" pitch="25" />
</GameScene>

| 部件 | 数量 |
| --- | ---: |
| 正面及中层框架 | 12 |
| 固定外壳 | 4 |
| 控制器 | 1 |
| 中央处理核心 | 1 |
| 背面功能位，放仓室或外壳 | 9 |

普通工厂至少需要一个样板仓或水晶仓，可以放多个加工仓，但最多只能有**一个工艺核心仓**。所有仓室各占一个背面功能位。例如一个工艺核心仓、一个能源仓和七个扩展样板仓，共可放 **1,008 个样板**。

控制器的**预览**打开与 EMI／JEI 共用的交互式结构页面，支持旋转、缩放、分层和材料／替换方块说明。预览顶部的投影按钮切换世界内投影：缺少的方块显示半透明模型，放错的方块显示红色边框，正确部件自动隐藏。控制器预览以当前控制器为锚点；EMI／JEI 页面以准星指向的控制器或目标方块外侧为锚点。再次点击可关闭投影。**背包搭建**分批消耗玩家背包中的框架与外壳，仅填充空位并遵守放置检查；创造模式无需材料。处理核心和需要的仓室自行放置。样板仓每页 36 槽；翻页按钮左键下一页、右键上一页，也支持滚轮。

## 仓室与网络

* **样板仓：**36 个编码加工样板槽。
* **扩展样板仓：**144 槽，分四页；所有页都参与 CPU 样板发布。
* **水晶仓：**36 个常驻催化材料槽。放入催化材料后，自动发布对应水晶／粉末配方的虚拟加工样板。真实流体仍是样板输入，常驻材料不消耗。各加工仓均提供条目视图切换按钮，可按条单独启停样板或虚拟催化条目。
* **工艺核心仓：**36 槽。工艺核心解锁配方类别，重复放入不增加吞吐。
* **能源仓：**可选 FE 输入。多个能源仓共享处理核心的 FE 缓冲；输入仅受缓冲剩余空间限制，没有整机每 tick FE 输入配额。

每个加工仓独立占用**一个 ME 频道**，只从背面朝外的一侧接网，可以分别连接不同的 ME 网络。该仓的材料、闪电、自动 ME 供能和普通回流均属于同一个网络。工艺核心仓、能源仓没有 ME 节点，也不占频道。同网接九个加工仓时，需要保证频道容量足够。

每个加工仓可独立切换两种互斥模式。**CPU 模式**发布启用的样板；**被动模式**撤回 CPU 样板，并从本仓网络主动取料。被动加工先真正提取一份样板原料，再验证配方，随后按共享预算扩批；首份材料只结算一次。空闲约每五秒唤醒，成功加工还可在同 tick 内唤醒后续工作。

## 配方解锁

普通 T1–T4 工厂默认支持最终生效的过载处理配方和 AdvancedAE 反应室配方，包括已经加入这两个目录的兼容配方。

| 工艺核心 | 额外开放的源配方 |
| --- | --- |
| 模拟室 | LT 闪电模拟室 |
| 装配室 | LT 闪电装配室 |
| 催化器 | LT 水晶催化器，通过水晶仓的常驻材料运行 |
| 集成工作站 | NeoECO AE 集成工作站 |
| 水晶聚合 | AE2 Crystal Science 水晶聚合器 |
| 水晶粉碎 | AE2 Crystal Science 水晶粉碎器 |
| 电路蚀刻 | AE2 Crystal Science 电路蚀刻器 |
| 水晶装配 | ExtendedAE 水晶装配器 |

普通加工样板照常插入。首次执行时，工厂检查真实输入签名和**全部产物**，仅仅插入样板不代表其配方已经匹配。配方／标签重载会使旧绑定失效，移走工艺核心会停止对应配方；已经生成的真实产物仍可恢复。

## 吞吐、供能与闪电

T1–T4 默认分别为每 tick **1,024／16,384／262,144／无限次源操作**。实际批量还受 FE、闪电、原料及服务器工作预算约束。普通模式 FE 成本为**源配方总 FE 的两倍**。所有档位均**不限制每 tick 加工耗电量**，每次加工仍须足额付费。操作次数、FE 成本倍率及缓冲容量，可在通用配置的 `largeOverloadFactory` 中调整。`operationsPerTick = 0` 表示不限制源操作次数，仍需支付全部资源成本并遵守服务器工作预算。

所有普通源操作至少收取**一个高压闪电**；源配方更高的闪电成本保留。需要极高压时，内置**四个高压补一个极高压**，也可混合支付极高压和高压，无须再安装坍缩矩阵。极高压不能反向支付高压需求。

默认优先消耗外部 FE 缓冲，再从正在工作的仓室所在 ME 网络补足缺额。**仅外部 FE**关闭新的自动 ME 取电。ME 网络自身仍需正常供能。

## 苍穹成型

星舰内天然存在的**苍穹转换核心**可以替代中央处理核心。围绕原地核心建造，先清空其原有库存并结束旧任务。此模式必须有样板仓，**只支持苍穹转换配方**。

整台工厂固定共享每 tick **1,024 次源操作**，每次支付**一个极高压**或代偿的四个高压，加工 FE 为零。满额一 tick 因而收取 1,024 极高压或 4,096 高压。成型后原核心的手工加工和自动化输入关闭，成型本身不会重新抽取天然战利品。

## 回传与恢复

时间轮和天枢 CPU 可在提交本次派发后接收排队的产物，实现同 tick 连锁。其他 CPU 的产物通过仓室 ME 网络延后回流。同步加工仍受服务器工作预算约束，预算耗尽后续到之后的 tick。

网络存储满、网络改变或结构失效时，已经由工厂持有的材料与产物保存在资源账本中，自动回流需要原来的外部网络锚点。拆除有资源的仓室或有电的控制器会留下恢复胶囊。手持胶囊对一个联网可用的加工仓使用，即明确将资源退入该网络；未退完的仍留在原胶囊中。复制胶囊不会复制其资源。

结构检查和大量样板的初次解析会分摊到多个 tick。结构完整检查通过后才成型；样板索引完成后统一向 ME 网络发布。
