# 已实现设计归档

[← 文档首页](../README.md)

本目录保存已在 `AE2-Lightning-Tech-Reborn`（`alpha` 分支，核对基线 `3.0.0-pre-alpha.1` / `06ce9d1c`）或配套仓库 `Pigmee-Craft` 中落地的功能设计文档。归档文档保留设计阶段的历史推导与交互原型，**现行行为、参数与扩展接口请以对应实现仓库的源码与文档为准**。

## 归档清单

| 归档主题 | 设计入口 | 落地位置 / 版本 | 实现摘要与关键演进 | 现行参考 |
| --- | --- | --- | --- | --- |
| **无线过载控制器网络覆盖** | [设计方案](无线过载控制器网络覆盖/设计方案.md) | `AE2LT` `2.1.2` | 普通版同维无限覆盖、高级版跨维无限覆盖，网络级覆盖判定接入原版 AE2、天枢及 AE2WTLib 无线终端。 | `AE2LT`：`logic/wireless/ControllerWirelessCoverage.java` |
| **无线过载控制器能源** | [设计方案](无线过载控制器能源/设计方案.md) | `AE2LT` `2.1.2`、`2.2.0-alpha.2` | 运行期 Applied Flux FE→AE 自动兜底、频率卡绑定 FE 机器无线供电与自动绑定小额探测准入、持久化能量记账。 | `AE2LT`：`logic/energy/WirelessAeFallback.java`、`WirelessEnergyAdmissions.java`、`WirelessEnergyDistributor.java` |
| **大型过载处理工厂** | [设计目录](大型过载处理工厂/设计目录.md) | `AE2LT` `2.2.0-alpha.2`、`3.0.0-pre-alpha.1` | 普通 T1–T4 与末地星舰苍穹专用双模式、背面 9 仓位、0t 与被动调度、权威账本与恢复胶囊。结构在实现时收敛为 `3×3×3` 静态烘焙整机，并接入共享投影与自动搭建；联动工艺核心已扩展至 AE2 Crystal Science 等模组。 | `AE2LT`：`docs/architecture/machines/large-factory.md`、`docs/api/large-factory.zh-CN.md` |
| **相位装备工作站** | [设计方案](相位装备工作站/设计方案.md) | `AE2LT` `2.2.0-alpha.2`、`2.2.0-alpha.3`、`alpha` | 共享模块／附魔书／宝石库、单件装备相位模块投影、统一配置轮盘、16 命名相位、剪贴板导入导出及缺件 ME 批量下单。后续在 `feat/equipment-module-consolidation` 完成模块整合与上限统一。 | `AE2LT`：`docs/architecture/equipment/module-consolidation.md`、`tiangong/Phase*.java` |
| **多功能工具「天工」** | [设计方案](多功能工具/设计方案.md) | `AE2LT` `2.2.0-alpha.2`、`2.2.0-alpha.3`、`alpha` | 天工本体、恒时采掘、磁力模块、三叉戟／重锤／电磁炮形态模块、附魔模块与神化（Apotheosis）词缀／苍穹升阶／宝石系统均已落地，并与苍穹织雷、电磁炮完成模块整合。 | `AE2LT`：`docs/architecture/equipment/module-consolidation.md`、`docs/architecture/compat/tiangong-apotheosis.md`、`tiangong/` |
| **世界电弧加工** | [设计目录](电弧加工/设计目录.md) | `AE2LT` `3.0.0-pre-alpha.1` | 世界电弧单刻物理引擎、全套基础与高阶设备（含电弧聚合支架、传感器、断弧器、偏转器、瞬时放电矩阵）、T1–T5 粗坯与成品、电弧分析仪、「静极生雷」挑战进度、JSON/KubeJS 配方状态机及大型过载处理工厂自动配方推导均已落地。尚未实现的**世界交互与材料增产提案**已拆出保留在 [电弧世界交互与材料增产](../电弧世界交互与材料增产/世界交互与材料增产提案.md)。 | `AE2LT`：`docs/architecture/arc/`、`arc/` |
| **四阶段科技树与配方重设计** | [设计方案](科技树与配方重设计/设计方案.md) | `AE2LT` `3.0.0-pre-alpha.1` | 引入有序／可编程／超维物质及晶格／电弧双路线制备、工作台合成 I–V 级闪电存储组件（移除旧雷击转化与闪电模拟室配方）、奇点减负与拓扑晶格调优、全模组四阶段配方重整。 | `AE2LT`：`CHANGELOG.md`、`ProgressionRecipeContractTest.java` |
| **天枢合成终端与真空卡** | [设计方案](天枢合成终端与真空卡/设计方案.md) · [智能过滤元件](天枢合成终端与真空卡/过载过滤元件.md) · [合成任务诊断](天枢合成终端与真空卡/合成任务诊断.md) | `AE2LT` `3.0.0-pre-alpha.1` | 普通无线终端及通用终端天枢升级配方、液态经验与经验管理、背包自动补货／存回／缺货自动合成、过载合金砧连续同名、真空卡、智能过载过滤元件，以及合成状态区分「等待材料」与「等待发料」并支持定位样板供应器。 | `AE2LT`：`logic/tianshu/terminal/`、`item/VacuumCardItem.java`、`item/SmartFilterItem.java` |
| **猪咪远程工作站** | [实现设计](猪咪远程工作站/实现设计.md) | `Pigmee-Craft` `feat/pigmee-workstation` / `feat/pigmee-workstation-1.20` | 原设计面向 AE2LT，后随猪咪内容独立拆出并在 `Pigmee-Craft` 仓库实现（含玩家代理、第一人称遥控、HTTP 作业接口、MCP 独立发行包、租约续期与人工接管等）。 | `Pigmee-Craft`：`feat/pigmee-workstation`、`feat/pigmee-workstation-1.20` |

## 说明

- 未实现的后续扩展仍维护在仓库根目录的活跃设计区，例如[电弧世界交互与材料增产](../电弧世界交互与材料增产/世界交互与材料增产提案.md)、[过载相位锁定](../过载相位锁定/设计方案.md)（当前仅存在普通相位锁定）、[相位夜视](../相位夜视/设计方案.md)（当前仅存在普通视觉增强）及[通用多方块框架](../通用多方块框架/设计总览.md)（当前仅抽取了轻量的投影与自动搭建公共层）。
- 本目录内保留原设计稿与离线原型（如 `arc-lab.html`、`arc-routing.html`、`电弧加工魔改与配方状态机.html`），不再同步更新实现细节。
