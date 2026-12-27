# AE2 Lightning Tech 变更日志

## 3.0.0-pre-alpha.1 — Forge 1.20.1

### 中文

相较于 `2.2.0-alpha.4`，本次新增世界电弧加工，重做科技树与多项合成配方，并加入真空卡、智能过载过滤元件与合成状态定位功能。

**升级提示**　请同时更新 Thunderbolt Core 至 `2.1.0`（Forge 1.20.1）。建议先备份存档，升级后检查闪电存储、量子和过载设备的合成样板。部分新增方块和物品仍使用占位材质。

#### 世界电弧加工与科技树

- 在世界中搭建电路，用棱镜和偏转器控制弧路，让粗坯在不同弧长、脉冲和交汇条件下成型。最高阶的苍穹奇点核需要三轴长弧在同一拍交汇。
- 手持电弧分析仪可查看实际弧路和缺失的成型条件。步进红石器支持 1 游戏刻脉冲。新增「静极生雷」挑战及 GuideME 分章指南，JEI 和 EMI 可查电弧配方。
- 新增有序物质、可编程物质和超维物质。可用拓扑晶格批量生产，也可用电弧成品在工作台合成，两条路线的产物可以混用。
- I–V 级闪电存储组件改为在工作台合成，移除原有的雷击转化和闪电模拟室配方。

#### 自动化与终端

- 过载 ME 接口和过载样板供应器可安装真空卡，在指定范围内收集掉落物，并将经验球转为液态经验存入 ME 网络。
- 智能过载过滤元件支持组合多层条件，可从背包选取样品或直接从 JEI 拖放，按 ID、标签和 NBT 筛选。
- 合成状态界面会区分「等待材料」和「等待发料」，点击等待发料的条目可定位供应器。优化了终端查询超大库存时的性能。

#### 设备与修复

- 特斯拉线圈最多可装 8 枚闪电坍缩矩阵，满配时每批最多产出 64 单位极高压闪电。ME 网络暂时放不下的产物会保留在线圈中，待有空间后继续交付。
- 水晶催化器和大型过载处理工厂支持更多永久母岩及 GeOre 配方。安装 AE2 Crystal Science 后，大型工厂新增晶体注能、脉冲离心和谐振晶能聚合三种工艺核心。移除电路蚀刻工艺核心。
- 天工和电磁炮按每件装备独立保存配置。
- 修复过载样板供应器回收扣费、大气电离仪待机电量预留，以及闪电转化材料和产物可能被雷击或火焰烧毁的问题。

### English

Since `2.2.0-alpha.4`, we've added World Arc Processing, reworked progression and crafting recipes, and introduced the Vacuum Card, Smart Overloaded Filter Component, and provider locator in the crafting status screen.

**Upgrade notes**

Back up your world before updating. Install Thunderbolt Core `2.1.0` (Forge 1.20.1) alongside this release, then review your crafting patterns for lightning storage, quantum equipment, and overload machines. **Some new blocks and items still use placeholder textures.**

#### World Arc Processing and progression

- Build circuits in the world and use prisms and deflectors to steer arcs through blanks. Arc length, pulse timing, and where the arcs intersect determine what forms. The top-tier Celestial Singularity Core requires long arcs along all three axes to meet on the same beat.
- Hold the Arc Analyzer to see the actual arc path and any unmet processing requirements. The Arc Sequencer supports one-tick pulses. Try the new “Stillness Before the Storm” challenge, read the new GuideME chapters, or browse arc recipes in JEI and EMI.
- Produce Ordered Matter, Programmable Matter, and Hyperdimensional Matter in bulk with Topological Lattices or craft them at a crafting table using finished arc products. Both routes yield interchangeable materials.
- Lightning Storage Components I–V now use crafting table recipes. The old lightning strike and Lightning Simulation Room recipes have been removed.

#### Automation and terminals

- Install a Vacuum Card in an Overloaded ME Interface or Overloaded Pattern Provider to collect drops and convert XP orbs into Liquid Experience in the ME network within a configurable area.
- The Smart Overloaded Filter Component supports nested conditions. Pick samples from your inventory or drag from JEI to filter by ID, tags, or NBT.
- The crafting status screen now distinguishes “Waiting for inputs” from “Waiting for dispatch”. Click an entry waiting for dispatch to locate its provider. Terminals also look up very large item counts faster.

#### Machines and fixes

- The Tesla Coil now accepts up to eight Lightning Collapse Matrices. With all eight installed, it can produce up to 64 units of Extreme High Voltage Lightning per batch. If ME storage fills up, the coil holds the remaining output until space becomes available.
- The Crystal Catalyzer and Large Overload Processing Factory support more permanent budding blocks and GeOre recipes. With AE2 Crystal Science installed, the factory gains three new Process Cores for Crystal Infusion, Pulse Centrifugation, and Resonating Crystal Aggregation. The Circuit Etching Process Core has been removed.
- Each Tiangong and Electromagnetic Railgun now saves its own settings.
- Fixed Overloaded Pattern Provider return energy deductions, Atmospheric Ionizer standby power reservation, and a bug that could destroy lightning transformation ingredients and products when struck by lightning or exposed to fire.

## 2.2.0-alpha.4 — Forge 1.20.1

对比版本：`1.20.1-2.2.0-alpha.3`

- 移植磁力模块，支持天工与电磁炮配置独立的拾取与 ME 双过滤，兼容 FTB 连锁挖掘与神化掉落并保留 ME 优先；天工与电磁炮共用近战强化、处决与能量模块。
- 移植神话模块苍穹升阶（苍穹神髓与独立苍穹品质）、十档词缀强度、八孔宝石与兼容效果双镶嵌，以及至高与恶意符石独立安装。
- 移植装备附魔与神化强化封存、G 键配置页分组多选、工作站模块库存与管理拆分、统一模块折叠开关，以及附魔与神话列表筛选排序。
- 修复自动补货模组在天枢样板编码终端编码时额外扣除空白样板的问题，以及天工 GuideME 指南索引漏项。

依赖 Thunderbolt Core `2.1.0-alpha.3`（Forge 1.20.1）。

## 2.2.0-alpha.3 — Forge 1.20.1

对比版本：`1.20.1-2.2.0-alpha.2`

- 天枢“CPU 算法选择”支持切换 TB v2 与 TB v3 规划器；移除天枢普通供应器自适应倍增。
- 移植实验性的天工与相位装备系统，统一过载装备工作站（装配、相位库、缺件备料核算与按模块分组配置）与相枢轮盘动效，补充天工 GuideME 指南并适配 Apotheosis 7 强化数据、宝石图标与当前形态加成；为天工和大型过载处理工厂控制器添加实验性标识。
- 将 UI 纹理与配色重绘为 1.20.1 原版 MC 风格，界面文字跟随 AE2 资源包调色板。
- 新增苍穹合金与过载合金方块及金属粒；补齐雷电模拟室世界转化配方，JEI 支持将多方块材料索引为输入。
- 苍穹织雷新增夜视除雾与鞘翅飞行开关；无线过载控制器默认按需将网络 FE 转为 AE；频率卡分离 ME/FE 自动连接与手动模式，新增无线频率超级管理员命令。
- 修复新版 JEI（15.75+）配方大数角标与原生数量重叠、电磁炮范围处决/连锁目标与开火扣费时机、相位锁行走时方块推拉与爆炸击退、远程打开装备工作站缺少返回按钮、设备中枢配置项标签溢出与相枢工作台模型加载等问题，并提升与其他模组的兼容性。

依赖 Thunderbolt Core `2.1.0-alpha.2`（Forge 1.20.1）。

## 2.1.4 — Forge 1.20.1

对比版本：`1.20.1-2.1.3`

- 新增矩阵 T3 样板仓：单仓 288 槽、50 仓共 14,400 槽，支持使用致密拓扑晶格从 T2 原位升级并保留样板；各仓独立发布样板与接收合成请求，端口按仓浏览和同步。
- 特斯拉线圈与普通水晶催化器支持 AE2 红石卡，可选择忽略红石、有信号工作、无信号工作；暂停时保留加工进度。
- 安装 Apotheosis 并注册漂浮药水时，可用浮游物质将粗制药水酿造为漂浮药水，兼容普通、喷溅和滞留药水。
- 完善 Applied Mekanistics 气体、灌注、颜料和浆液输入，以及过载接口子网存储能力；修复 Mekanism 流体和化学品自动回收误取输入储罐的问题。
- 修复供应器共享升级面板、天枢上传界面和动态目标名称匹配，改善样板管理交互。
- 修复矩阵与天枢核心特效在控制器移出视野、跨渲染区段或关闭自定义着色器时消失，以及跨区块拆除后外观残留的问题。
- 兼容异步 AE 节点序列化，完善过载合金通用材料标签及相关配方。

依赖 Thunderbolt Core 2.0.5（Forge 1.20.1）。封包供应器建议配套 1.2.2-beta3。

## 2.1.3 — Forge 1.20.1

对比版本：1.20.1-2.1.2

- 过载 IO 端口按实际转移的资源数量计算 AE 耗电，空闲功耗调整为 1 AE/t，并同步更新指南说明。
- 修复机器原位升级、更换方块实体或刷新 FE 能力时无线供电绑定丢失的问题；为短暂缺失的 FE 能力提供延迟复核，并在明确移除目标时清理连接。
- 完善无线供电在区块加载、卸载及回调期间的绑定校验，避免继续向失效的目标输送能量。
- 兼容异步 AE 节点序列化：只导出已有能量归属，保留主线程账本约束与同 tick 拆分、合并预算。
- 依赖 Thunderbolt Core 2.0.4 的 Forge 1.20.1 版本，修复 Lithium 衍生模组的 NBT 复制兼容问题。

## 2.1.2 — Forge 1.20.1

对比版本：1.20.1-2.1.2-beta2（2026-10-11 发布）

- 新增无线 FE 供电、网络管理、设备定位、远程菜单和持久化能量记账；频率卡支持批量连接及建造手杖放置接入。
- 无线过载控制器支持同维度无线终端覆盖，高级版本支持跨维度覆盖，沿用网络与绑定锚点的加载要求。
- 新增天枢上传别名管理、配方来源选择、自动匹配上传和服务端校验的样板撤回。
- 扩展天枢精确大数订单对普通供应器的支持，完善 NeoECO、Useless 的任务交接、产物结算和回收；修复库存维持未按配置数量请求的问题。
- 改善 JEI 无线补料与缺料自动合成，适配新旧转移、收藏及多方块布局接口；新增 Useless 万象合金炉样板草稿和转移支持。
- 优化过载接口导出公平性、供应器派发和无限盘摘要，完善 Mekanism 与工业先锋输出回收保护。
- 修复相位锁 HUD、飞行惯性、自由相机、夜视和 IO 槽位重载问题，以及移动包装器引起的字节码校验崩溃。
- 天枢空场地自动搭建默认使用顶部端口；穿戴猪咪装备时以粉色闪电区分天然闪电；补齐水晶标签、实际掉落匹配、控制器条件配方及 Omni Upgrades 交互兼容。
- 配套依赖更新为 Thunderbolt Core 2.0.3 的 Forge 1.20.1 版本。
