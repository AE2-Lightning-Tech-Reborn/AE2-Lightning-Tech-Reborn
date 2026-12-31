# AE2 Lightning Tech 变更日志

## 未发布 · Unreleased

### 装备模块整合

**升级前请备份旧世界。** 本次不转换退役物品、已装模块和旧相位方案。请重新装配装备并保存新方案。

- 天工、电磁炮和护甲共享速度、距离与闪电代偿模块。相位库按同一物品的最大需求备货，各部位独立保存开关和档位。
- 独立电磁炮的蓄力与闪电代偿分开安装。天工炮形态内置蓄力。两种模块都可在闪电装配室合成。
- 头盔整合视觉增强和生命维持，四级护盾均可独立开关反伤。安装 Ad Astra 后可开启个人供氧和温控。移除模组后保留这两项设置，头盔方案仍可应用。
- 安装 Mekanism 后，净化可处理辐射，四级护盾可吸收激光并回充。净化和矩阵护盾会切换到对应的联动配方。

### Equipment modules

**Back up existing worlds before upgrading.** Retired items, installed modules and old phase presets are not migrated. Refit your equipment and save new presets.

- Tiangong, railguns and armor share Speed, Distance and Lightning Compensation modules. The bank stores the highest demand per item. Each piece keeps its own settings.
- Railguns now use separate Charge and Lightning Compensation modules. Tiangong has built-in charging in Railgun form. Craft both modules in the Lightning Assembly Chamber.
- Helmets combine vision and life support options. All four shield tiers can toggle reflection independently. Ad Astra adds personal oxygen and temperature controls. Helmet presets keep both settings and remain usable if Ad Astra is removed.
- With Mekanism installed, Purification clears radiation and shields absorb lasers to recharge armor. Purification and Matrix Shield use their Mekanism recipes when available.

### 已移除的物品 ID · Removed item IDs

- `ae2lt:railgun_module_core`
- `ae2lt:module_saturation`
- `ae2lt:module_radiation_protection`
- `ae2lt:module_laser_protection`
- `ae2lt:module_reflect`
- `ae2lt:module_reach_extension`
- `ae2lt:module_movement_assist`
- `ae2lt:module_dash`

## 3.0.0-pre-alpha.1 — NeoForge 1.21.1

### 中文

相较于 `2.2.0-alpha.3`，本次新增世界电弧加工，重做科技树与多项合成配方，并为天枢终端加入自动补货和经验管理。

**升级提示**　请同时更新 Thunderbolt Core 至 `2.1.0`。建议先备份存档，升级后检查闪电存储、量子和过载设备的合成样板。部分新增方块和物品仍使用占位材质。

#### 世界电弧加工与科技树

- 在世界中搭建电路，用棱镜和偏转器控制弧路，让粗坯在不同弧长、脉冲和交汇条件下成型。最高阶的苍穹奇点核需要三轴长弧在同一拍交汇。
- 手持电弧分析仪可查看实际弧路和缺失的成型条件。步进红石器支持 1 游戏刻脉冲。新增「静极生雷」挑战及 GuideME 分章指南，JEI 和 EMI 可查电弧配方。
- 新增有序物质、可编程物质和超维物质。可用拓扑晶格批量生产，也可用电弧成品在工作台合成，两条路线的产物可以混用。
- I–V 级闪电存储组件改为在工作台合成，移除原有的雷击转化和闪电模拟室配方。

#### 天枢终端与自动化

- 无线天枢终端可按背包槽位自动补入或存回物品和流体，精确匹配的物品缺货时可自动下单合成。规则保存在终端上，离线也能编辑。经验可按等级上下限自动存取。
- 过载 ME 接口和过载样板供应器可安装真空卡，在指定范围内收集掉落物和经验。智能过载过滤元件支持组合多层条件，可从背包或 JEI 选取样品，按 ID、标签和 NBT 筛选。
- 合成状态界面会区分「等待材料」和「等待发料」，点击等待发料的条目可定位供应器。优化了终端查询超大库存时的性能。

#### 设备与修复

- 特斯拉线圈最多可装 8 枚闪电坍缩矩阵，满配时每批最多产出 64 单位极高压闪电。ME 网络暂时放不下的产物会保留在线圈中，待有空间后继续交付。
- 水晶催化器和大型过载处理工厂支持更多永久母岩及 GeOre 配方。安装 AE2 Crystal Science 后，大型工厂新增晶体注能、脉冲离心和谐振晶能聚合三种工艺核心。移除电路蚀刻工艺核心。
- 天工和电磁炮按每件装备独立保存配置。修复闪电转化材料和产物可能被雷击或火焰烧毁的问题。

### English

Since `2.2.0-alpha.3`, we've added World Arc Processing, reworked progression and crafting recipes, and brought automatic restocking and XP management to Tianshu terminals.

**Upgrade notes**

Back up your world before updating. Install Thunderbolt Core `2.1.0` alongside this release, then review your crafting patterns for lightning storage, quantum equipment, and overload machines. **Some new blocks and items still use placeholder textures.**

#### World Arc Processing and progression

- Build circuits in the world and use prisms and deflectors to steer arcs through blanks. Arc length, pulse timing, and where the arcs intersect determine what forms. The top-tier Celestial Singularity Core requires long arcs along all three axes to meet on the same beat.
- Hold the Arc Analyzer to see the actual arc path and any unmet processing requirements. The Arc Sequencer supports one-tick pulses. Try the new “Stillness Before the Storm” challenge, read the new GuideME chapters, or browse arc recipes in JEI and EMI.
- Produce Ordered Matter, Programmable Matter, and Hyperdimensional Matter in bulk with Topological Lattices or craft them at a crafting table using finished arc products. Both routes yield interchangeable materials.
- Lightning Storage Components I–V now use crafting table recipes. The old lightning strike and Lightning Simulation Room recipes have been removed.

#### Tianshu terminals and automation

- Wireless Tianshu terminals can restock items and fluids in specific inventory slots and return excess stock to the ME network. Exact item matches can trigger autocrafting when supplies run low. Rules are stored on the terminal and can be edited offline. Set upper and lower XP levels to deposit and withdraw XP automatically.
- Install a Vacuum Card in an Overloaded ME Interface or Overloaded Pattern Provider to collect drops and XP within a configurable area. The Smart Overloaded Filter Component supports nested conditions. Pick samples from your inventory or JEI to filter by ID, tags, or NBT.
- The crafting status screen now distinguishes “Waiting for inputs” from “Waiting for dispatch”. Click an entry waiting for dispatch to locate its provider. Terminals also look up very large item counts faster.

#### Machines and fixes

- The Tesla Coil now accepts up to eight Lightning Collapse Matrices. With all eight installed, it can produce up to 64 units of Extreme High Voltage Lightning per batch. If ME storage fills up, the coil holds the remaining output until space becomes available.
- The Crystal Catalyzer and Large Overload Processing Factory support more permanent budding blocks and GeOre recipes. With AE2 Crystal Science installed, the factory gains three new Process Cores for Crystal Infusion, Pulse Centrifugation, and Resonating Crystal Aggregation. The Circuit Etching Process Core has been removed.
- Each Tiangong and Electromagnetic Railgun now saves its own settings. Fixed a bug that could destroy lightning transformation ingredients and products when struck by lightning or exposed to fire.

## 2.2.0-alpha.3 — NeoForge 1.21.1

对比版本：`2.2.0-alpha.2`

- 新增磁力模块，支持天工与电磁炮配置独立的拾取与 ME 双过滤，兼容 FTB 连锁挖掘与神化掉落并保留 ME 优先；天工与电磁炮共用近战强化、处决与能量模块。
- 神话模块新增苍穹升阶（苍穹神髓与独立苍穹品质），扩展词缀强度档位与八孔宝石，支持兼容效果双镶嵌；至高与恶意符石支持独立安装（支持多枚恶意、至高免除额外占位，兼容旧存档）。
- 实装与相位投影支持将本体附魔转为装备专属虚拟书并独立封存神化强化，拆卸时分别还原；优化 G 键配置页与组合勾选，拆分工作站模块库存与管理视图，统一模块折叠开关并保留关闭时的参数，附魔与神话页支持循环筛选与分区排序，修复切换形态时页签丢失的问题。
- 修复自动补货模组在天枢样板编码终端编码时额外扣除空白样板的问题。

依赖 Thunderbolt Core `2.1.0-alpha.3`（NeoForge 1.21.1）。

## 2.2.0-alpha.2 — NeoForge 1.21.1

对比版本：`2.2.0-alpha`

- 天枢“CPU 算法选择”支持切换 TB v2 与 TB v3 规划器；移除天枢普通供应器自适应倍增。
- 新增实验性的天工与相位装备系统，重做过载装备工作站（装配、相位库、缺件备料核算与 ME 批量下单）及配置轮盘（支持呼出动效、快捷键绑定与剪贴板导入导出），补充天工 GuideME 指南并适配神化（Apotheosis）词缀与宝石显示；为天工及大型过载处理工厂控制器添加实验性标识。
- 统一工作站与通用界面为 AE2 原生风格，界面文字跟随 AE2 资源包调色板。
- 新增苍穹合金与过载合金方块及金属粒；补齐雷电模拟室世界转化与紧凑装配产物配方，JEI 支持将多方块材料索引为输入。
- 苍穹织雷新增夜视除雾与鞘翅飞行开关；无线过载控制器默认按需将网络 FE 转为 AE；频率卡分离 ME/FE 自动连接与手动模式，新增无线频率超级管理员命令；新增创造猪咪彩蛋。
- 修复新版 JEI（19.71+）配方大数角标与原生数量重叠、电磁炮范围处决/连锁目标/开火扣费时机与光束瞄准、相位锁行走时方块推拉与爆炸击退、远程打开装备工作站缺少返回按钮等问题，并提升与其他模组的兼容性。

依赖 Thunderbolt Core `2.1.0-alpha.2`（NeoForge 1.21.1）。

## 2.1.4-beta4 — NeoForge 1.21.1

对比版本：`2.1.4-beta3`

- 接入 MMCR 原生批量样板发配，按实时配方与空闲执行通道容量直接提交批量。
- 对明确声明无限输入容量的目标跳过探针翻倍，直接发配当前可支付的批量，并保留阻挡与单次批量限制。
- 完善闪电模拟室后期合成配方与苍穹采集升级产线。
- 修复频率卡终端连接与石英纤维网络隔离，补齐天枢闭环样板仓界面。
- 兼容 Inventory Essentials，避免其整理操作干扰 AE2 仓储槽位。
- 修复过载接口配置库存读取递归，并保留替换库存的限制。
- 修复天枢万象模式标签图标触发的客户端崩溃。

继续依赖 Thunderbolt Core 2.0.3（NeoForge 1.21.1）。

## 2.1.4-beta3 — NeoForge 1.21.1

对比版本：`2.1.4-beta2`

- 天枢一键迁移支持样板磁盘内的合成配方，覆盖磁盘供应器方块与部件、批处理装配室及 ECO F 系列样板总线；按磁盘 API 消耗空白样板，保留磁盘并在拒收时回滚。
- 修复天枢编码自动上传时的界面闪烁，保留当前编码界面的连续操作。
- 修复闪电过载接口缺失 ME 存储能力导致存储总线无法正常连接子网的问题。
- 精简矩阵样板迁移按钮提示，并完善磁盘迁移及矩阵仓库路由回归场景。

继续依赖 Thunderbolt Core 2.0.3（NeoForge 1.21.1）；封包供应器可继续使用 1.2.4-beta2。

## 2.1.4-beta2

对比版本：2.1.4-beta

- 修复 AppliedFlux 等附属重复注册升级栏时，打开闪电科技／封包供应器界面可能因 `Duplicate id: upgrades` 断开连接的问题。
- 合并共享升级栏中的槽位和兼容升级提示，避免重复槽位；兼容重复工具箱面板，同时保留其他控件的重复 ID 检查。
- 修正天枢、矩阵、苍穹织雷与电磁轨道炮指南的中英文物品索引，让每个物品跳转到唯一主页面。
- 增加 AE2 19.2.18、AppliedFlux 2.1.7 的有／无可选模组回归配置，以及五种供应器的界面测试场景。
- 继续依赖 Thunderbolt Core 2.0.3；与封包供应器 1.2.4-beta2 配套更新。

## 2.1.4-beta

对比版本：2.1.3

- 新增矩阵 T3 样板仓，单仓 288 槽、50 仓共 14,400 槽，支持 T2 原位升级并保留样板；各仓独立发布样板和接单，端口按仓浏览与同步。
- 特斯拉线圈和水晶催化器增加 AE2 红石卡控制，支持忽略、有信号工作、无信号工作，暂停时保留加工进度。
- 修复 Mekanism 流体与化学品自动回收保护，避免回收机器输入储罐中的资源。
- 修复与 MBD2／LDLib 共用时，异步保存 AE 节点触发 `Server thread required` 异常并持续刷日志的问题。
- 修复 Mekanism Extras 等机器名称颜色动态变化导致天枢样板上传失败的问题，有线、无线终端均适用，保留上传撤回与真实目标变更校验。
- 天枢上传支持 ExtendedAE Plus 超级与终极矩阵；安装 Apothic Attributes 时可用漂浮物质酿造漂浮药水。
- 统一过载合金锭通用标签，改善界面文字对比度和无线终端按钮布局，统一机器输出配置界面。
- 继续依赖 Thunderbolt Core 2.0.3。

## 2.1.3

对比版本：2.1.2

- 过载 IO 端口按实际转移的资源数量计算 AE 耗电，空闲功耗调整为 1 AE/t，并同步更新指南说明。
- 修复机器升级或 FE 能力暂时失效时无线供电绑定丢失的问题，完善能力刷新、延迟复核及失效目标清理。
- 修复 Omni Upgrades 与 Productive Bees Genesis 同时安装时的加载顺序循环。
- 向附属公开供应器分页、翻页按钮及材质工具栏组件，统一扩展界面的交互行为。
- 配套 Thunderbolt Core 2.0.3，LTPP 1.2.3 使用本版新增的共享供应器 API。

## 2.1.2

对比版本：2.1.2-beta4（2026-10-20 发布）

- 新增无线 FE 供电和持久化能量记账，完善自动接入、供电分配及失败回存；未安装 Applied Flux 时保留 AE 网络功能，并提供相应的高级无线控制器配方。
- 新增网络管理页面，集中查看 ME 设备、FE 供电记录和频率连接，支持搜索分组、设备定位及受权限控制的远程菜单。
- 过载频率卡支持批量连接和建造手杖放置接入，完善频率、成员、权限及供电开关的界面操作。
- 无线过载控制器为已绑定网络的无线终端提供同维度覆盖，高级版本支持跨维度覆盖；相关网络与绑定锚点仍需保持加载。
- 完善天枢上传别名、JEI／EMI 配方来源选择、唯一匹配自动上传及样板撤回，修复右键上传操作被界面拦截的问题。
- 统一扩展数量请求的合成路由，尊重玩家选择的规划算法，并补齐大数合成确认报告的字节统计。
- 新增机器适配开关，完善 Mekanism 与工业先锋的物品、流体自动回收保护；优化接口导出和无线供电调度。
- 修复夜视闪烁、自由相机受相位锁影响、过载 IO 升级槽重叠、水晶科技谐振终端崩溃及部分可选模组加载冲突；补齐过载水晶标签和催化器实际掉落匹配。
- 兼容新旧 JEI 转移接口和多方块布局；取消 LDLib2 强制依赖，恢复 NeoForge 21.1.220 起的兼容范围。
- 配套依赖更新为 Thunderbolt Core 2.0.3；安装 AdvancedAE 时要求 1.6.7-1.21.1 或更新版本。

## 2.1.2-beta4

对比版本：`2.1.2-beta3`

**本次扩展天枢大数合成与无线 JEI 补料，完善 ECO 互通、任务回料和过载接口调度。**

### 新增

- **天枢大数订单支持混合供应器**：在矩阵合成之外接入普通加工供应器，以及 ECO FX、Useless 的精确数量接口；按目标能力选择交接方式。
- 穿着猪咪装备时，可通过粉色闪电区分天然闪电。

### 改进

- **无线 JEI 支持补料与自动合成**：完善可用按钮、请求数量和现代配方传输上下文的兼容，支持原生无线终端与天枢终端的相应操作。
- 改进普通时间轮与大数订单的派发、缺料唤醒和候选筛选，统一重入保护与每 tick 的工作预算。
- 改进过载接口导出的公平调度，减少多个目标或材料之间的长期饥饿。

### 修复

- 修复天枢与 ECO 工作单元在普通回退、后续单份派发和取消订单时的任务归属与回收交接，确保产物返回原订单。
- 修复 ECO 过载样板的产物认领、双账扣减、存档恢复和结束清理，保留 ECO 自身的智能翻倍规则。
- 修复大数终端的库存数量显示与排序，并修复多维合成计划报告字节数始终为零的问题；CPU 仍保持零字节预留。
- 修复相位锁定时关闭飞行惯性不生效，以及护甲能量 HUD 丢失的问题。
- 修复天枢合成网格右键被隐藏的铁砧编辑界面拦截、库存维持未按配置数量请求，以及过载 IO 重读空槽后矩阵加成残留的问题。
- Mekanism 自动回收仅暴露配置为产物输出的槽位，避免提取输入、辅助与能源槽内的物品。

### 调整

- 天枢超算在空场地自动搭建时，默认将端口放置在顶部。
- 闪电与天枢互通优先使用 long 数量；仅在数量超限且目标支持精确协议时使用大数交接。
- 依赖 Thunderbolt Core `2.0.3-beta3`；ECO 互通建议配套 NeoECOAE `21.2.9`。

## 2.1.2-beta3

- 修复相位锁定误拦截 Tweakerge 等灵魂出窍相机移动的问题，本体的抗外力保护继续生效。
- 修复合成重新规划使用虚高库存的问题，按实际可提取数量修正缺料条目的库存。
- 支持将独立无线天枢合成终端、无线天枢样板编码终端放入 Curios 饰品栏。
- 修复 Inventory Profiles Next 干扰天枢合成终端中键操作的问题。
- 更新挖掘工厂模型、贴图与排料按钮图标，修正挖掘工厂朝向和定向过载接口上下贴图。
- 完善天枢终端中英文指南及各配置界面的帮助入口。
- 改善相位护甲命令处理的性能分析归属，并清理未使用代码。
- 保留 2.1.2-beta2 的天枢 CPU 满仓产物保留及“无法存储”状态修复。

## 2.1.2-beta2

- 修复天枢 CPU 在网络存储空间不足时的产物保留、合成状态显示和“无法存储”提示，存储空间恢复后继续回存。
- 修复时间轮批量加工的容量预检查与原料回滚，避免超额扣料，并恢复单份加工回退。
- 修复过载样板供应器错误接收 FE 能源的问题。
- 改善水晶催化器在 JEI / EMI 中的配方展示、产物说明和催化物提示。
- 更新挖掘工厂、过载 IO 端口的中英文指南及相关提示。
- 新增挖掘工厂、过载 IO 端口和过载合金砧。
- 新增彩虹猪咪、染料基底，以及 16 色猪咪素板、框板和对应台阶。
- 改善天枢计算页面 UI、材料显示和操作布局。
- 改善闭环合成、补料处理、机器充电和大批量加工体验。
- 改善过载接口的方向显示、无线传输和材料回收。
- 改善合成规划的库存利用、路线选择和计算效率。
- 改善电磁炮、相位锁及配方查看器、背包整理模组的兼容性。
- 修复万象合金炉批量派发重复降频的问题。
- Thunderbolt 依赖更新至 2.0.3-beta2，请同步更新。

## 2.1.2-beta

- 新增挖掘工厂、过载 IO 端口和过载合金砧。
- 新增彩虹猪咪、染料基底，以及 16 色猪咪素板、框板和对应台阶。
- 改善天枢计算页面 UI、材料显示和操作布局。
- 改善闭环合成、补料处理、机器充电和大批量加工体验。
- 改善过载接口的方向显示、无线传输和材料回收。
- 改善合成规划的库存利用、路线选择和计算效率。
- 改善电磁炮、相位锁及配方查看器、背包整理模组的兼容性。
- 修复万象合金炉批量派发重复降频的问题。

## 2.1.1

- 合入 Alpha 阶段的过载 IO、采矿工厂、护甲系统和天枢终端改进。
- 修复时间轮合成、批量配方计数、无线合成终端绑定及失败上传后编码样板保留问题。
- 修复终端充电、存储元件同步、相位锁控制和 3×3×3 范围闪电收集问题。
- 更新中文与英文指南、EMI 集成和相关资源名称。
- Thunderbolt 依赖更新至 2.0.1。
