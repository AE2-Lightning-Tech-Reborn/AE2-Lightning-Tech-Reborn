# 苍穹织雷、天工与电磁炮模块整合

[← 文档目录](../../README_zh_CN.md) · [苍穹织雷](../../../src/main/resources/assets/ae2lt/ae2guide/_zh_cn/celestweave.md) · [天工](../../../src/main/resources/assets/ae2lt/ae2guide/_zh_cn/tiangong.md) · [电磁炮](../../../src/main/resources/assets/ae2lt/ae2guide/_zh_cn/electromagnetic-railgun.md)

## 1. 范围与升级

沿用现有装备工作站、相位库、G 配置页和战斗结算。六种装备按目标部位确定同一模块的安装上限和效果。

- **通用模块**按目标装备提供能力。速度和距离可用于手持装备与护甲，闪电代偿覆盖六种装备。
- **护甲模块**按用途合并。一个物品可提供多个功能，各功能可分别配置，计费和事件处理按实际生效的能力执行。
- **存档**升级前备份旧世界。本次改版不迁移退役物品、已装模块和旧相位方案。升级后重新装配并保存新方案。

## 2. 模块注册与配方

以下 ID 均省略 `ae2lt:`。模块整合阶段改名 5 种、移除 8 种、新增 2 种（净减少 6 种物品）；随后统一全部 30 种装备模块与制作材料「模块基底」的注册 ID 为 `module_<用途>`（能量模块保留 `_t1`/`_t2`/`_t3` 后缀，安装 Apotheosis 时才注册 `module_mythic_enhancement`），不保留旧 ID 别名或旧存档迁移。

### 整合变动（移除、新增与职能调整）

| 处理 | 物品 ID | 新名称或功能去向 |
| --- | --- | --- |
| 改名 | `module_speed` | 过载加速 → 速度 |
| 改名 | `module_distance` | 过载射程 → 距离 |
| 改名 | `module_compute` | 过载算力 → 算力 |
| 改名 | `module_visual_enhancement` | 夜视 → 视觉增强 |
| 改名 | `module_life_support` | 水下呼吸 → 生命维持 |
| 移除 | `railgun_module_core` | 蓄力与闪电代偿分开提供 |
| 移除 | `module_saturation` | 生命维持 |
| 移除 | `module_radiation_protection` | 净化 |
| 移除 | `module_laser_protection` | 四级防护的激光吸收与回充 |
| 移除 | `module_reflect` | 四级防护的反伤开关 |
| 移除 | `module_reach_extension` | 胸甲距离 |
| 移除 | `module_movement_assist` | 护腿速度与距离 |
| 移除 | `module_dash` | 靴子距离 |
| 新增 | `module_charge` | 蓄力模块 |
| 新增 | `module_lightning_compensation` | 闪电代偿模块 |

### 统一注册 ID 与功能键（22 项调整，9 项沿用）

护甲已有 `module_matrix_shield`、`module_phase_shield`、`module_overload_protection`、`module_multidimensional_protection`、`module_purification`、`module_phase_lock`、`module_creative_flight`、`module_phase_flight`、`module_dig_affinity` 共 9 项沿用原 ID，其余 22 项统一如下：

| 类别 | 旧 ID | 统一后 ID | 说明 |
| --- | --- | --- | --- |
| 材料 | `overload_module_base` | `module_base` | 名称简化为「模块基底」，由 `firmament_conversion/module_base.json` 产出 |
| 头盔 | `module_night_vision`、`module_water_breathing` | `module_visual_enhancement`、`module_life_support` | 功能键同步为 `visual_enhancement`、`life_support`，保留子选项名 |
| 跨装备 | `railgun_module_acceleration`、`railgun_module_range`、`module_compensation` | `module_speed`、`module_distance`、`module_lightning_compensation` | 功能与类型键同步为 `speed`、`distance`、`lightning_compensation` |
| 能量 | `energy_module_t1` / `t2` / `t3` | `module_energy_t1` / `t2` / `t3` | 沿用逐级合成与 `module_energy` 贴图 |
| 手持共用 | `railgun_module_compute`、`magnet_module`、`railgun_module_overload_execution`、`railgun_module_multidimensional_execution` | `module_compute`、`module_magnet`、`module_overload_execution`、`module_multidimensional_execution` | 去掉设备前缀，多维处决继续复用过载处决贴图 |
| 电磁炮 | `railgun_module_charge`、`railgun_module_ehv_beam` | `module_charge`、`module_ehv_beam` | 仅可实装到独立电磁炮，极高压光束可经相位库投影至天工炮形态 |
| 天工与形态 | `constant_mining_module`、`trident_form_module`、`mace_form_module`、`railgun_form_module` | `module_constant_mining`、`module_trident_form`、`module_mace_form`、`module_railgun_form` | 形态模块保留对应形态前缀 |
| 相位与强化 | `phase_module`、`enchantment_module`、`mythic_module` | `module_phase`、`module_enchantment`、`module_mythic_enhancement` | 仅同步物品注册 ID 与资源名，不改变数据组件键 |

蓄力和闪电代偿分别在闪电装配室合成，电磁炮形态使用蓄力模块作为原料。净化和矩阵护盾各有两份配方，按 Mekanism 加载状态选择其中一份。安装 Mekanism 后才加载享辐进度，图标使用净化模块，触发条件为实际通过辐射回血。

## 3. 通用模块与安装上限

表中括号为单件装备的安装上限。空缺部位拒绝安装，也不投影该能力。

| 装备 | 速度 | 距离 | 闪电代偿 |
| --- | --- | --- | --- |
| 天工 | 近战攻速、炮形态蓄力速度（2） | 炮形态射程（2） | 炮形态自身（1） |
| 电磁炮 | 蓄力速度（2） | 射程（2） | 本炮（1） |
| 瞳 · 头盔 | — | — | 全套护甲（1） |
| 心 · 胸甲 | 基础挖掘速度（1） | 方块和实体交互距离（1） | 全套护甲（1） |
| 径 · 护腿 | 行走、奔跑、潜行速度（1） | 跳跃高度、自动上坡高度（1） | 全套护甲（1） |
| 阶 · 靴子 | 水下移动、游泳速度（1） | 按键冲刺与距离（1） | 全套护甲（1） |

天工允许实装距离模块。切换到非电磁炮形态时保留安装记录，暂停射程与炮用代偿。天工近战攻速与电磁炮蓄力继续用各自的计算规则。算力、处决、磁力、能量、附魔、神化和相位模块沿用当前适配范围和互斥规则。

### 装配、投影与下单

1. **按目标确定上限。** 用模块物品、目标装备和槽位共同判断能否安装、上限、互斥组及可用能力。实体工作站与相位投影使用同一判断。结构核心、相位绑定和原件归属仍由各存储入口检查。
2. **按物品确定相位库容量。** 同一通用模块可存数量取所有适用装备上限的最大值。方案中每件装备的需求先按该装备上限校验，跨装备、跨方案汇总时相同物品取最大需求，再扣除库内可用数量。
3. **原件与投影分离。** 投影只写生效数据。切换方案、离手、断开绑定、缺件或卸下相位模块时重算能力。可取出的数量只来自实装库存或相位库。保留相位模块与实体功能模块互斥、结构核心常驻的规则。
4. **配置按装备保存。** 同一原件投影到多件装备时，各自独立保存功能开关和档位。G 页按当前部位显示选项，切换方案后按目标部位重新校验。重新保存快照时按互斥组跳过当前生效的同组替代模块，保留原方案声明的档位；实际投影与下单仍按档位判断是否满足。服务端拒绝越界数量、错误部位和非法档位。

**验算示例**　天工和电磁炮各需 2 枚速度模块，胸甲、护腿、靴子各需 1 枚。空库下单 2 枚，已有 1 枚时只补 1 枚。库内有 2 枚时，五件装备依次生效 2、2、1、1、1 枚。单独请求胸甲安装 2 枚应被拒绝。切换方案或解除投影后，库内仍为 2 枚。

## 4. 结构核心、蓄力与闪电代偿

| 条件 | 决定的行为 |
| --- | --- |
| 装入极限过载核心 `ultimate_overload_core` | 满足装备结构要求。原有 ME 绑定、能量与闪电检查继续执行 |
| 独立电磁炮装入 1 枚蓄力模块 | 解锁三档蓄力。没有蓄力模块时，仍可按原有条件使用持续光束 |
| 天工拥有电磁炮形态模块 | 该形态内置蓄力。无需再装蓄力模块，不能从形态中拆出一枚实体蓄力模块 |
| 有生效的闪电代偿模块 | 先用极高压闪电（EHV），缺口按每 1 EHV 消耗 16 高压闪电（HV）补足 |

护甲从四个部位汇总一次代偿能力，多件同时启用仍为 16∶1。天工与独立电磁炮各取自身生效能力，不能借用护甲代偿。代偿不解锁蓄力，蓄力也不自动提供代偿。

例如需要 5 EHV，网络只有 3 EHV 时，启用代偿应扣 3 EHV 和 32 HV。只有 31 HV 时本次支付失败，不得留下部分扣款。保留进档差额计费、已完成档位与开火时机规则。

## 5. 护甲行为与 G 页

### 瞳 · 视觉增强与生命维持

- **视觉增强**保留当前除雾实现，增加独立夜视开关，默认两项开启。只开除雾时不授予夜视，失明和黑暗仍按原有规则遮挡视野。关闭功能时保留来自药水或其他来源的夜视。
- **生命维持**分别控制水下呼吸、补充饥饿值、补充饱和度与常规回血。服务器通过 `lifeSupportHealingIntervalTicks` 设置回血间隔，每次恢复 1 点生命，默认 0 表示关闭。安装 Ad Astra 后，头盔才提供个人供氧和温控。卸载后隐藏这两项，方案保留开关值，其余功能照常工作。

### 心 · 净化与防护

净化拦截新施加的可净化负面效果，激活时清除已有同类效果并自动灭火。直接伤害交由护盾结算。安装 Mekanism 时，净化阻止新增辐射剂量和辐射伤害，同时处理环境辐射与体内剂量。

每 20 tick 读取一次当前体内剂量，将高于本底的部分按剩余次数均摊，连续运行最多 60 次（1,200 tick）降到本底。离开辐射区后继续净化，满血时仍清除剂量。每次按实际清除量计算回血，与当秒环境辐射回血取较大值，上限 10 点生命（5 颗心）。同一秒只结算一次回血。

四级防护保持互斥和现有优先级。将鞘翅撞墙 `minecraft:fly_into_wall` 纳入环境伤害，保留各级自动灭火。表中减伤以满足该级支付条件为前提。

| 防护 | 伤害结算 | 保留的计费规则 |
| --- | --- | --- |
| 矩阵护盾 | 环境全免，普通减免 80%，硬伤害减免 50% | 按实际抵扣量与连击规则收费 |
| 相位护盾 | 先抵扣 1,024 点，余量套用矩阵规则 | 仅前 1,024 点计费，20 tick 内按最高单击补差 |
| 过载防护 | 全额抵扣并提供免死 | 保留护盾与免死共用窗口、死亡递增费用 |
| 多维防护 | 全额抵扣并提供免死 | 防护和免死无需 FE 与闪电 |

四级防护均支持反伤，安装 Mekanism 后还可吸收激光。

- **反伤**在 G 页独立开关。沿用符合条件的攻击来源、30% 比例、每点反伤 5,000 FE 与防递归规则。一次攻击最多反伤一次，反伤支付失败不撤销已生效的防护。
- **激光吸收**在光束命中阶段吸收全部激光，按实际吸收的焦耳换算 FE，再乘服务器配置 `shieldLaserRecoveryPercent` 指定的回充比例，四级共用，默认 100%。先充胸甲，再分给其他部位。满电时溢出耗散，同一束光不重复触发伤害回调充电。

### 径、阶与胸甲的移动配置

| 配置 | 档位与生效条件 |
| --- | --- |
| 胸甲挖掘、护腿行走／奔跑／潜行、靴子普通水下／游泳 | 分项设置 0.5、1、1.5、2、3、4 倍，默认 1 倍。游泳、水下移动与地面加速按姿态选一项 |
| 胸甲交互距离 | 沿用 `ReachDistanceOption`，方块额外增加 2／4／8 格，对应实体增加 1／2／4 格 |
| 护腿跳跃与上坡 | 主动跳跃高度使用倍率档位，自动上坡独立选择 0.6、1、1.5、2、3 格 |
| 靴子冲刺 | G 页独立开关与距离倍率，默认 V 键触发。保留 40 tick 冷却与每次 50,000 FE 费用，倍率调整水平冲量 |

保留护腿飞行互斥组、鞘翅开关、悬停、推进与相位飞行模式。靴子挖掘适应分别处理水下和空中惩罚，可与胸甲基础挖掘速度叠加。停机、卸下装备或切换方案后移除对应属性修饰符。相位锁定时，冲刺扣费与冷却写入实际护甲。

## 6. 代码入口

以下类均位于 `com.moakiee.ae2lt` 及其子包。

| 部分 | 主要入口 | 实现要点 |
| --- | --- | --- |
| 装配判断 | `device/module/OverloadDeviceModuleItem`、`CelestweaveArmorState`、`RailgunModuleStorage`、`TiangongModuleStorage` | 明确设备、槽位与数量参数，区分单件装备上限和库内上限，按实际设备与槽位计算能力 |
| 投影与配置 | `tiangong/PhaseProjection`、`PhaseStorage`、`PhaseResolver`、`OrderDemand`、`PhaseRows` | 保留需求取最大值的逻辑，分别校验库容量和单件需求；校验 G 页配置、互斥组、降阶重存与缺件提示 |
| 蓄力与闪电代偿 | `RailgunModuleEntries`、`RailgunChargeService`、`RailgunFireService`、`RailgunPayment`、`ArmorLightningService` | 结构检查保留 `RailgunStructuralCore.hasCore`；分别判断形态可用、允许蓄力和代偿比例，炮形态直接提供蓄力能力 |
| 速度与距离 | `RailgunModuleItem`、`ArmorMovementAssistService`、`DashSubmodule`、`DashPacket` | 保留天工共享模块识别；按部位选择属性、设置与费用，通过 `CelestweaveEquipmentAccess` 取实际装备 |
| 护甲能力与计费 | `ArmorCapabilityCollector`、`ArmorEnergyService`、`CelestweaveArmorUtilityHandler`、`CelestweaveArmorDamageHandler`、`ArmorMitigationRules` | 为每个生效功能收集其自身能力；统一处理被动费用、触发费用和按次效果 |
| 可选联动与资源 | `MekanismArmorIntegration`、`AE2LTCommonConfig`、`AE2LightningTech`、`ModItems` | 通过 `EquipmentIntegrations` 控制事件、能力和配置，使用 NeoForge 加载条件筛选配方、进度与激光 Mixin |

护甲能力收集和耗能服务使用相同的部位、开关与穿戴者条件。夜视和除雾共用一笔费用，补食和饱和共用另一笔费用。同一模块跨部位独立生效，闪电代偿按整套护甲汇总一次。

## 7. 验收用例

| 场景 | 操作与预期 |
| --- | --- |
| 实装和相位库 | 分别通过工作站和投影验证第 3 节的数量示例。移走一枚原件后，手持装备只获得一枚效果，单件护甲仍获得一枚。补回后恢复且不复制原件 |
| 切换与持久化 | 给护腿和靴子设置不同倍率，保存两个方案，切换、重登并解除绑定。配置互不覆盖，原件数量守恒，解除绑定后无残留属性 |
| 蓄力与代偿 | 分别测试无模块、仅蓄力、仅代偿、两者齐全。验证第 4 节的 32 HV 成功与 31 HV 失败用例，再验证天工切换形态与护甲代偿隔离 |
| 视觉与生命维持 | 逐一测试夜视和除雾四种组合、外部夜视、失明和黑暗。分别关闭补食、补饱和及回血，核对实际效果和 FE 差额 |
| 辐射 | 满血、受伤、离开辐射区及环境与体内剂量并存时，检查本底、1,200 tick 上限和每秒单次回血。停机时停止处理 |
| 护盾 | 逐级验证撞墙、火焰、普通与硬伤害。相位护盾受 2,048 点普通伤害时剩余约 204.8 点，计费基数为 1,024。验证连击窗口、免死、反伤开关及双方反伤不递归 |
| 激光 | 测试空电、胸甲满电、全套满电与回充效率为 0 的场景。吸收率保持 100%，总回充不超过折算后的可用能量 |
| 移动与锁定 | 验证陆地、水下、游泳、飞行切换，叠加挖掘适应。锁定护甲后冲刺一次只扣 50,000 FE，冷却期间再次触发不扣费 |
| 资源与联动 | 新建世界检查 JEI、配方、进度、创造栏及缺件名称。检查新模块贴图、配方互斥和联动选项。分别验证无联动、仅 Mekanism、仅 Ad Astra、双联动的客户端和专用服务端 |

### 测试入口

在仓库根目录运行。联动检查将 `equipmentIntegration` 分别设为 `none`、`mekanism`、`ad_astra`、`both`。客户端截图输出到 `build/reports/equipment/<组合名>/`。

```powershell
.\gradlew.bat test
.\gradlew.bat runTiangongGameTestServer
.\gradlew.bat -I scripts/railgun-beam-test.init.gradle runGameTestServer
.\gradlew.bat -I scripts/owned-entity-armor-test.init.gradle runGameTestServer
.\gradlew.bat -I scripts/vision-flight-options-test.init.gradle runGameTestServer
.\gradlew.bat -I scripts/equipment-integration-test.init.gradle -PequipmentIntegration=both runGameTestServer runClient --no-configuration-cache
```

## 8. 护甲运行费用

| 功能 | 消耗 | 计费条件 |
| --- | --- | --- |
| 夜视和除雾 | 2,000 FE/t | 至少一项启用 |
| 水下呼吸 | 2,000 FE/t | 功能启用 |
| 补食和饱和 | 1,200 FE/t | 玩家处于生存或冒险模式，至少一项启用 |
| 常规回血 | 5,000 FE/次 | 间隔大于 0 且实际回血 |
| 个人供氧与温控 | 各 1,000 FE/t | 已安装 Ad Astra，按开关独立计费 |
| 反伤 | 5,000 FE/点 | 按反弹伤害计费 |
| 冲刺 | 50,000 FE/次 | 冷却结束后触发，基础水平冲量为 1.8，乘以所选距离倍率 |
