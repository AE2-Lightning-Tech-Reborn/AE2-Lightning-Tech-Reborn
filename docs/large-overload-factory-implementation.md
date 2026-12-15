# 大型过载处理工厂：本代独立实现与验证

本代在 LT Reborn 内实现可建造、可加工的大型工厂，通用多方块框架留到下一代。复用已有 TB 批量派发接口和 LT 延迟回传协议，没有新增 TB 框架或公共仓室 API。

## 已实现功能

- 固定 3×3×3、四个水平朝向、背面全部九个功能位；12 框架、4 固定外壳、控制器和中央处理核心。结构成员独占，核心或成员更换、控制器转向或相关区块卸载立即关闭加工入口。扫描不加载未知区块。
- T1–T4 处理核心；36 槽普通样板仓、144 槽四页扩展样板仓、各 36 槽的水晶仓与工艺核心仓及可选 FE 能源仓。多个加工仓独立选择 CPU／被动模式，各占一个 ME 频道，仅从背面朝外一侧连接，互不桥接网络。工艺核心仓、能源仓不占频道。
- 最终生效的过载处理与 AdvancedAE 反应室目录为基础目录；八种工艺核心分别开放 LT 模拟室、装配室、催化器，NeoECO 集成工作站，Crystal Science 聚合／粉碎／蚀刻及 ExtendedAE 水晶装配。按配方类型授权，保留源配方 ID，不向 RecipeManager 注入借用配方。
- 普通样板在首次真实执行时核对实际输入、组件、流体、完整多产物和源操作倍率；重叠材料条件使用容量匹配，不逐个展开大数量。配方／标签重载、工艺权限和原模组能量换算变化会使缓存失效。
- 水晶仓通过常驻催化材料生成独立虚拟样板，配方所需流体仍须供应，催化材料留在仓内。仓室、配方 ID 和输入输出相同时，移动催化材料或重载配方后，已有订单可继续派发。执行时重新核对催化条件与费用。条目可单独禁用，不沿用单方块催化器的矩阵倍增。
- 同步执行先实际支付、提交归属，再回传产物。时间轮／天枢接入已有 DeferredCraftingProvider 协议，排队产物在 CPU 提交派发后交付；其他 CPU 的产物延后通过原网络回流。被动模式先真实提取一份样板原料再绑定与扩批，首份只结算一次。
- 界面使用 AE2 原生菜单、生成背景、状态面板、槽位和工具栏。控制器直接显示状态、核心、处理额度、FE 储量、供电策略与结构提示；仓室每页 36 槽，显示条目／待返还数，并提供分页、模式、供电与恢复胶囊操作。右上角 AE2 问号／错误图标保留完整状态提示。样板槽复用 AE2 `RestrictedInputSlot.PROVIDER_PATTERN`，显示对应产物，存取的仍是真实样板。结构预览、重新扫描和背包搭建仅位于控制器；建造调用实际方块放置流程并遵守权限／取消事件。
- 12 种结构部件、8 种工艺核心、恢复胶囊、合成／掉落／模型、中／英／日文文本及游戏内指南均已接入。可选模组工艺核心的合成配方带对应加载条件。

## 当前整机模型与近期迁移更新（`feat/large-overload-factory-v2`）

### 成型整机（2026-12-15）

灰白装甲围住正面和两侧的内凹观察窗。上下电极之间的悬浮晶核分为七层，中央一层向四面展开。各级处理核心共用这一外观。加工时晶面出现十字高光，左右电极与晶核之间闪动电弧。正面内嵌 34×12 像素横屏，左侧显示 LT 标识与进度条，右侧显示粉色波形。顶盖设有闪电标志和两条内嵌导管。背面上部为两组散热片和中央供能管，底排三个接口用于标示接入面。实际可安装仓室的位置仍覆盖背面九格。

成型后，任一普通样板仓、扩展样板仓或水晶仓的 AE2 节点处于活动状态时，横屏常亮。控制器沿用加工仓的 `isActive()` 判定，节点需要供电和可用频道。仅接入 FE 能源仓不会点亮屏幕。

模型和贴图分别位于 `assets/ae2lt/{models,textures}/block/large_overload_factory/`。12 种结构方块继续使用各自的单块贴图。

| 图层 | 贴图 | 渲染方式 |
| --- | --- | --- |
| 装甲与机械结构 | `chassis.png` | 三态共用，`cutout` |
| 三面观察窗 | `glass.png` | 三态共用，`translucent` |
| 断网 | `flux_idle.png` | 屏幕熄灭，所有部件随环境光变化 |
| 联网待机 | `flux_idle.png` | 仅横屏满亮，波形和进度条静止 |
| 工作部件 | `flux_active.png` | `cutout`，方块光和天空光均为 15，关闭面着色和环境光遮蔽 |

`factory_off.json` 和 `factory_on.json` 使用 `neoforge:composite` 静态烘焙。`factory_standby.json` 继承断网模型，通过 `visibility` 切换暗屏和常亮屏，同一时刻仅渲染一个屏幕面。装甲、玻璃、晶核和仪表共用每方块 16×16 的像素密度，盒体端点和 UV 边界均落在整像素上。局部坐标范围为 `[-16, -16, -16]` 至 `[32, 32, 32]`，以 `corner` 为原点先平移 `[0, 0, 1]` 再按控制器朝向旋转。工作时由 `flux_active.png.mcmeta` 驱动晶核、导管和仪表动画，每帧 2 tick，16 帧循环，关闭插值。连续 40 tick 无加工后，动画停止并恢复静态待机画面。控制器检测到最后一个加工仓离线时熄屏，重新联网后保持待机，直到下次加工。

`LargeFactoryModelTest` 检查盒体边界、同向共面重叠、三态表面一致性和 UV 像素对齐。`runLargeFactoryClient -Pae2ltLargeFactoryTestsOnly=true` 在 `factory-model-validation.json` 中记录四向三态的烘焙边界、分层面数、满亮面数和帧数，并逐顶点检查光照。运行目录 `run-large-factory-client/screenshots/` 下的 `factory-{front,rear}-{idle,active}-{day,night}.png` 可用于对照断网与工作外观。`factory-front-standby-{day,night}.png` 展示联网待机，`factory-front-standby-{return,next}.png` 记录加工结束后连续两次采样，`factory-front-disconnected.png` 记录再次断网后的熄屏效果。另有工作态侧视、俯视与晶核近景。

### 近期迁移更新

- **加工条目管理与行为修复**（`660bb7ef`）：加工仓界面新增条目视图切换按钮，可逐项启停样板或水晶催化虚拟条目；修复 `CrystalHarvestRecipes` 重载缓存未联动失效、空输入/输出配方过滤、能源尘处理及苍穹模式外部 FE 容量应为 0 等问题。
- **新版多方块交互预览适配**：
  - 复用 `develop` 的新版 `InteractiveMultiblockPreview` / `MultiblockCamera` / `MultiblockPartsPanel` / `MultiblockPreviewControls`，针对 3×3×3 且控制器位于北面（`Z = 0`）的大型工厂适配默认正面视角（`defaultYaw = 142°`，保持天枢 `42°` 与矩阵 `-42°` 不变）、平面图单格上限（`tile <= 30`）及控制器顶边橙线标记，普通路线与苍穹专用路线零退化。
  - 在预览标题栏右上角提供世界投影图标按钮（仅支持投影的大型工厂结构显示），EMI/JEI 通过准星目标或玩家前方锚点切换投影；`LargeFactoryPreviewScreen` 锚定当前控制器坐标并增加底部「世界投影」按钮、与 EMI 一致的视口拖拽防误选机制及槽位物品悬停提示。
  - 清理 `LargeFactoryProjection` 中 `TextureAtlas.LOCATION_BLOCKS` 与 `BlockState.rotate(Rotation)` 两处弃用 API 调用，并补齐 `en_us` / `zh_cn` / `ja_jp` 的预览与大型工厂本地化词条。
  - 核对 GuideME 装配结构 `ae2guide/assets/assemblies/large_overload_factory.snbt`（3×3×3，12 框架、4 固定外壳、正面控制器、中心 T1 核心、背面 5 种功能仓 + 4 外壳），与 `LargeFactoryStructure` 一致。
- **高造价终极配方体系**：
  - 移除根目录 20 份廉价工作台占位配方，改为接入本模组高阶机器（过载处理工厂 2 份 + 闪电装配室 18 份），全数经由 `LargeFactoryRecipeContractTest` 校验合法性、单格堆叠上限、无循环依赖、无输入集冲突与可选模组加载条件。

| 部件 / 工艺核心 | 合成机器 | 核心材料摘要 | 能量 (FE) | 闪电 (EHV) |
| --- | --- | --- | ---: | ---: |
| 大型工厂外壳 (×2) | 过载处理工厂 | 过载机械框架×4、天枢/矩阵外壳各×2、过载合金板×8、基础拓扑晶格×4 | 16M | 32 |
| 大型工厂约束框架 (×2) | 过载处理工厂 | 矩阵约束框架×4、过载机械框架×4、过载合金板×8、致密拓扑晶格×1、苍穹合金锭×4、过载水晶块×8 | 24M | 64 |
| 工厂控制器 | 闪电装配室 | 框架×4、外壳×4、过载处理工厂×8、过载控制器×2、天枢/矩阵控制器各×1、纠缠晶格×2、坍缩矩阵×4 | 64M | 512 |
| 样板仓 (36 槽) | 闪电装配室 | 外壳×2、过载供应器×4、矩阵样板仓 T2×2、过载处理器×64、过载奇点×16、致密晶格×4、终极核心×2 | 32M | 256 |
| 扩展样板仓 (144 槽) | 闪电装配室 | 样板仓×4、扩展过载供应器×4、矩阵样板仓 T3×2、纠缠晶格×2、坍缩矩阵×2、苍穹合金锭×16、超导线×8 | 64M | 512 |
| 水晶仓 | 闪电装配室 | 外壳×2、水晶催化器×8、完美电鸣水晶×1、致密晶格×4、终极核心×4、过载水晶块×64、苍穹精华×8 | 40M | 256 |
| 工艺核心仓 | 闪电装配室 | 外壳×2、过载接口×4、天枢/矩阵端口各×2、纠缠晶格×2、坍缩矩阵×2、苍穹合金锭×16 | 48M | 384 |
| 能源输入仓 | 闪电装配室 | 外壳×2、特斯拉线圈×4、过载线缆×64、致密能源元件×64、致密晶格×4、终极核心×4、超导线×8 | 40M | 256 |
| 处理核心 T1 | 闪电装配室 | 过载处理工厂×16、坍缩矩阵×8、终极核心×16、纠缠晶格×4、机械框架×64、苍穹合金锭×32、苍穹精华×16、奇点×64 | 96M | 1,024 |
| 处理核心 T2 | 闪电装配室 | T1 核心×2、天枢/矩阵量子主核心各×1、坍缩矩阵×24、纠缠晶格×16、大容量闪电组件×4、苍穹合金锭×128、超导线×32、模块基板×16 | 128M | 4,096 |
| 处理核心 T3 | 闪电装配室 | T2 核心×2、天枢/矩阵过载主核心各×1、超维晶格×2、坍缩矩阵×64、高级无线过载控制器×2、超导线×128、浮空物质×32、机械框架×512 | 256M | 16,384 |
| 处理核心 T4 | 闪电装配室 | T3 核心×4、天枢/矩阵过载主核心各×4、超维晶格×16、坍缩矩阵×256、完美电鸣水晶×64、超导线×512、苍穹合金锭×1024、浮空物质×128 | 640M | 65,536 |
| 8 种工艺核心 | 闪电装配室 | 对应源机器×16 + 坍缩矩阵×4(装配×8) + 纠缠晶格×2(×4) + 终极核心×8(×16) + 苍穹与过载高阶料；5 种联动核心保留 `neoforge:mod_loaded` | 64M–96M | 512–1,024 |

- **深度测试与实机核验修复**：
  - 修复 `LargeFactoryWorkBudget` 将全局上限除以「全部已加载工厂数（含空闲工厂）」导致的误限流缺陷（此前在多批次共加载 ≥ 65 台工厂时，单台工作工厂即使全服预算充裕也被压到 7 次/tick，导致 `eachEnergyAndProductionMutationDirtiesOnlyAuthoritativeResourceData` 失败）：改为按各工作类型上一 tick／本 tick 的实际活跃竞争工厂数分配公平份额，并仅在活跃竞争数超过全局上限时启用轮转；补充 `LargeFactoryWorkBudgetTest`。
  - 修复 `LargeFactoryMenu` / `LargeFactoryScreen` 条目视图（`entriesView`）仅在客户端切换导致服务端槽位仍可被 Shift 点击写入的同步缺陷：新增 `ENTRIES_VIEW` 服务端按钮同步并在 `ae2MenuShiftClickCannotReadOrMergeIntoHiddenPages` 补入服务端回归断言。
  - 更新隔离客户端探针 `LargeFactoryClientProbe` 以适配新版预览标题栏投影按钮坐标、支持空目录自动创建平坦创造测试存档，并校验全部 12 种结构方块与 9 种物品（8 工艺核心 + 恢复胶囊）独立贴图及四朝向 × 两态整机烘焙模型。
  - 验证结果：全量 JUnit 全部通过，39/39 大型工厂服务器 GameTest 全部通过（含 69/69 闪电装配真实 `RecipeManager` 配方适配），隔离客户端 `factory-client-result.txt` 为 PASS，并逐张核查昼夜正反面自发光、12 方块材质陈列、控制器/扩展仓 720p Scale 3/条目视图 UI、新版 3D 预览、世界投影与红框错位提示及 EMI 结构页截图。
- **代码审查与 Mixin 热路径修复**：
  - 修复 `LargeFactoryWorkBudget` 因全局上限提前返回导致 `activeLastTick[kind] > SERVER_LIMIT[kind]` 永不成立、高并发轮转防饥饿未触发的缺陷：通过 `FactorySlot.seenMask` 记录每 tick 唯一请求工厂数，并补充 24 台并发扫描全覆盖轮转断言。
  - 在 `LargeFactoryWorld` 的 `ServerStoppedEvent` 中清理 `LargeFactoryWorkBudget` 与 `LargeFactoryRecipes` 的静态单元素缓存，消除停服/切存档后的强引用泄漏。
  - 移除 `LargeFactoryChunkChangeMixin`（不再钩住原版 `LevelChunk#setBlockState`）：由于 3×3×3 结构全 27 格均为实心本模组方块（无内部空气格），改为由全部 5 类结构方块（`LargeFactoryPartBlock` / `LargeFactoryControllerBlock` / `LargeFactoryAuxBlock` / `LargeFactoryHatchBlock` / `FirmamentConversionCoreBlock`）在原生 `onPlace` / `onRemove` / `neighborChanged` 及 NeoForge `BlockEvent.BreakEvent` 中同步撤销门禁或触发未成型重扫；`LargeFactoryStructureOwnership.chunks` 保持 `Long2ObjectOpenHashMap`。全量大型工厂单元测试与 39/39 真实服务器 GameTest 全部通过。
  - 修复 `LargeFactoryScreen.installedProcessCores()` 未去重计数导致放入重复工艺核心时显示超过 `/ 8` 的问题。
  - 修复未成型控制器放置处理核心后仍显示「无处理核心」的问题：`LargeFactoryControllerBlockEntity.displayCore()` 在未成型且目标格位已加载时直接读取正后方核心方块；重排控制器与仓室界面图标列（中心 `x=18`）、文字左对齐基线（`x=28`）与嵌入式储能条边框，并将新版预览标题栏的世界投影按钮调整为与尺寸徽章等高齐平的 `12×12` 居中方形图标按钮。
  - 完善界面边框、留白与结构诊断反馈：移除运行时拼贴背景与逐槽绘制，改用两张专属 AE2 原生风格静态 GUI 贴图——`textures/guis/large_overload_controller.png`（`176×228`，左侧 `142×100` 六行状态卡 + 右侧 `18×100` 独立能量卡与 `6×72` 修长充能槽 + 标准 AE2 闭合边框玩家背包/快捷栏）及 `textures/guis/large_overload_hatch.png`（`176×226`，标准 AE2 闭合边框 9×4 样板/催化/核心槽 + `162×14` 状态栏凹槽 + 标准玩家背包/快捷栏）；控制器点击「重检」时同步执行完整 27 格扫描，在聊天框输出具体错误／缺失坐标与缺少部件汇总，并通过 `LargeFactoryProjection` 在世界中穿墙透视高亮错误（红框）与缺失（橙框）方块 12 秒（同步扩展 `LargeFactoryStatusPacket` 问题列表上限至 16 条，并补齐中／英／日三语诊断词条）。
- **GuideME 游戏内指南重写与索引补齐**：
  - 按模组统一排版规范重写中英文 `ae2guide/machines/large-overload-factory.md`，引入 `<ItemImage>`、`<ItemGrid>`、`<ItemLink>` 与 `<OptionalSection>` 按已装联动模组动态呈现可选工艺核心，面向玩家措辞去除内部实现术语（如“同 tick 连锁”“账本”“签名”等）并保持专业克制的手册风格。
  - 在中英文 `ae2guide/machines/machines-index.md` 速查表及 `ae2guide/index.md` 加工机器导航中补齐大型过载处理工厂入口。
- **三语本地化精简与术语统一**：
  - 清理 `zh_cn` / `en_us` / `ja_jp` 中 6 个零引用废弃词条（`factory_status`、`pending`、`recover_count`、`previous`、`next`、`energy`），将中文「雷电模拟/装配工艺核心」统一为「闪电模拟/装配工艺核心」，移除样板仓／扩展样板仓名称的槽数后缀与「创造模式免费」等冗余文案，并将核心与速率显示统一为玩家向表述；同步补全 `large_overload_factory.snbt` 的 `palette` 定义并修复 GuideME 中 `firmament_conversion_core` 无绑定页面的死链。

## 严重问题专项审计与修复（`feat/large-overload-factory-v2`）

围绕刷物/吞物、苍穹隔离、多方块跨区块生命周期、网络供电缓存、权限与网络包安全、高并发性能/内存泄漏六个维度展开专项审计，按问题类别分批修复并补入回归测试：

### 批次 1：执行事务防刷物、双精度能量精度与异常样板/配方容错
- **根因 1（P0 — 回调撤销条目导致提交后 NPE 与刷物）**：`LargeFactoryExecutor.executeActiveCore` / `execute` 在 ME 提取闪电或能量触发外部回调后，未重新校验 `entry` 仍在线、启用、绑定未变更、未进入 `patternIndexing()` 且主/被动模式一致；且主动路径在提交点（已扣 FE、写入 `account.resources` 产物）之后才调用 `entry.boundIdString()`，被动路径在提交前调用 `hasCatalyst(entry.bound())`，若回调期间清除了绑定将抛出 `NullPointerException`——主动路径会导致产物已入账而 CPU 因异常未扣原料（刷物）并崩服。
  - **修复**：新增 `LargeFactoryHatchBlockEntity.isExecutableEntry(...)` 在提交点前统一重验条目归属/启用/绑定/索引态/模式/权限/催化条件；提交前即安全捕获 `recipeId`（`Entry.boundIdString(recipe)`），被动路径改用本地 `recipe` 引用而非可为空的 `entry.bound()`。
- **根因 2（P0 — T4 大批量及残留 AE 精度卡单 / 误判崩溃）**：残留 `account.energyCreditAE > 1e-6` 与大批量 `neededAE` 相减后在 IEEE-754 向偶舍入下可出现 `credit + (needed - credit) < needed` 导致 `payment_changed` 死循环；大批量 `shortfall` 的 `1 ULP` 可大于硬编码容差 `1e-7`，多能源元件累加舍入上浮会直接抛出 `Invalid ME energy receipt` 崩溃；`transferAccount` 回注能量时未校验 `injectPower` 非有限或越界回执。
  - **修复**：`LargeFactoryExecutor.shortfallToReach` 在 `credit + shortfall < needed` 时做 ULP 向上补齐（不引入免费供电）；提取/回注容差改为 `energyTolerance(amount) = Math.max(1e-6, Math.ulp(amount) * 4.0)`，回注后钳位不超过 `before` 并校验有限性。
- **根因 3（P1 — 空产物样板与损坏源配方崩服）**：`Entry` 构造未校验 `outputs` 非空与 `getPrimaryOutput() != null`，损坏样板在打开菜单同步或匹配时触发越界/NPE；`LargeFactoryRecipes.get` 遍历基础过载/反应室目录时缺少异常隔离与空流体备选检查，单条异常配方会导致全服目录构建崩服。
  - **修复**：`Entry` 构造拒绝空产物或空主产物样板（由 `decodeSlot` 捕获为 `invalid_pattern`）；`LargeFactoryRecipes.get` 对基础与联动配方转换均加异常隔离并跳过空输入/空输出/无有效流体的坏配方。
- **新增回归测试**：`LargeFactoryExecutorTest`（空产物拒绝、IEEE-754 半 ULP 补齐、T4 大额容差边界）；`LargeFactoryGameTests.callbackRevokingEntryDuringPaymentCannotCommitOrDupe`、`residualFractionalEnergyCreditCompletesWithoutRoundingStall`。

### 批次 2：工艺核心/苍穹模式缓存脏读与重绑一致性
- **根因 1（P1 — 并发改槽与权限变更保留旧绑定，以及 `knownProcess` 死代码阻断替代工艺回退）**：`LargeFactoryHatchBlockEntity.refreshPatternWork` 在 `dirtyPatterns` 与 `accessChanged` 同 tick 触发（或分片索引进行中权限变更）时跳过清绑快路径，直接复用 `previousSlots` 中带过期 `bound`/`status`/`searchCursor` 的条目；此外原快路径内 `if (!sameCatalog) entry.knownProcess = null;` 为恒假死代码，导致切换苍穹/普通核心或移除工艺核心后，若同一产物在其他已授权工艺中存在合法配方，仍因旧 `knownProcess` 永久卡在 `process_locked` 无法发布。
  - **修复**：`refreshPatterns` / `refreshPatternWork` / `getAvailablePatterns` 改为直接比对 `controller.capabilityVersion()`；新增 `resetBindingForAccess` 在快路径与 `previousSlots` 复用前统一清空绑定并重置游标，仅在无其他已授权且产物匹配的配方候选时保留 `knownProcess` 并显示 `process_locked`，否则放行重绑。
- **根因 2（P1 — `bindRecipe` 原绑定失效后未归零 `searchCursor`）**：当 `entry.bound != null` 且 `actual.equals(entry.signature)` 但当前权限或催化不再满足时，原 `if (!actual.equals(entry.signature))` 未触发，导致从旧 `searchCursor` 继续遍历并跳过前置合法配方候选（例如从 `FIRMAMENT` 切回 `OVERLOAD` 时跳过索引 0 的过载配方）。
  - **修复**：改为 `if (!actual.equals(entry.signature) || entry.bound != null)`，清空失效绑定并归零 `searchCursor` 后从头匹配；同时在仓室发生复制账户 ID 冲突（`account() == null`）时上报 `identity_conflict` 状态而非误显 `ready`。
- **新增回归测试**：`LargeFactoryGameTests.concurrentAccessAndSlotChangeClearsStaleBindingAndRebindsFallback`（模拟工艺核心同 tick 撤除+改槽清绑校验，以及苍穹↔普通核心热切共享产物回退重绑）。

### 批次 3：跨区块生命周期、活塞/孤立视觉态自愈与静态缓存/工作配额防泄漏
- **根因 1（P0 — 跨区块卸载重入写块、孤立 `FORMED=true` 永久隐身与苍穹核心交互锁死）**：`LargeFactoryControllerBlockEntity` 未区分 `onChunkUnloaded()` 与真拆机 `setRemoved()`，区块卸载时 `suspend()` 直接对正在卸载的区块调用 `level.setBlock`，且跳过已卸载区块中的成员方块；当跨区块控制器被拆除后重加载另一侧区块，成员长期残留 `FORMED=true` 隐身，且 `FirmamentConversionCoreBlock` 仅凭 `FORMED` 拦截右键与塞料导致星舰苍穹核心永久无法交互；成型态无 BE 部件被活塞推走或以 `formed=true` 放置后同样永久隐身。此外相邻重叠工厂 B 处于 `overlap` 时，若先成型工厂 A 在 B 范围外解体，B 不会收到 `requestScan()`。
  - **修复**：控制器区分 `onChunkUnloaded()` 与 `setRemoved()`，旋转朝向时立即清理旧 `builder`；`suspend(ChunkPos unloadingChunk)` 绝不对正在卸载或未加载的区块调用 `setBlock`，改为登记至 `LargeFactoryWorld.pendingVisualClears`，待对应区块重新加载后的 `LevelTickEvent.Post` 确认无归属再安全复位 `FORMED=false`；部件/仓室/苍穹核心 `onPlace` 对非视觉切换且无归属的 `FORMED=true` 立即复位，`FirmamentConversionCoreBlock` 交互改为以 `be.isOwnedByLargeFactory()` 为准并自愈残留 `FORMED`；`LargeFactoryWorld` 在归属释放时自动唤醒覆盖区块内等待中的相邻重叠控制器。
- **根因 2（P0/P1 — 停服/卸载后强引用泄漏与 `LargeFactoryWorkBudget.slots` 无界增长）**：`setRemoved()`、`suspend()`、`clearUnclaimedVisuals()` 调用 `LargeFactoryWorld.get(level)` 和 `LargeFactoryWorkBudget.unregister(level, id)`（其内部调用 `meter(level)`），在 `LevelEvent.Unload` / `ServerStoppedEvent` 之后反向重新创建并强引用已卸载的 `Level` / `MinecraftServer`；未成型仓室使用 `accountId` 进入 `LargeFactoryWorkBudget.Meter.slots` 却永不注销，导致持续泄漏且跳过超载轮转；`LargeFactoryRecipes` 静态 `lastManager` 强引用与无同步访问 `WeakHashMap` 存在跨存档泄漏与多线程风险；`LargeFactoryWorld.remove` 全表扫描 `candidates` 在批量卸载时呈 O(N²)。
  - **修复**：`LargeFactoryWorld` 改为记录每台控制器的候选区块键实现 O(1) 移除，所有卸载/拆除/只读路径改用 `getIfPresent` / `removeIfPresent`，停服时清空 `WORLDS`；`LargeFactoryWorkBudget.unregister` 改用 `meterIfPresent`，`clearCache()` 同步清空 `METERS`，未注册仓室迁入换 tick 自动清空的 `transientSlots` 并参与超载轮转；`LargeFactoryRecipes` 改为 `synchronized` + `WeakReference<RecipeManager>`。
- **新增回归测试**：`LargeFactoryWorkBudgetTest.unboundTransientIdsDoNotLeakAcrossTicksAndRespectOverloadedRotation`；`LargeFactoryGameTests.orphanedFormedVisualsSelfHealOnPlacementAndFirmamentInteraction`、`overlappingFactoryAutomaticallyFormsWhenOwnerBreaksOutsideItsFootprint`。

### 批次 4：菜单权限/跨领地校验、恢复胶囊交互修复与网络包/自动搭建防护
- **根因 1（P0/P1 — 旁观者与跨领地越权配置/盗取恢复胶囊，及伪造按钮跨宿主执行）**：`LargeFactoryMenu.openController` 在经由相邻成型外壳/框架打开控制器菜单时未检查 `PlayerWorldActions.mayInteract(player, level, controllerPos)`，且改用 `get` 而非 `getIfPresent`；`clickMenuButton` 未拦截旁观者、未校验 `PlayerWorldActions.mayConfigure`，也未对 `POWER` 同步校验控制器所在坐标权限，导致跨区块领地边界可越权开关控制器供电、修改仓室模式或通过 `RECOVER` 盗取待返还账本资源；此外 `BUILD` / `SCAN` 未限定宿主必须为控制器、`TOGGLE_ENTRY` 未检查上界，且 `broadcastChanges` 在宿主已被移除后访问 `host.getLevel().getGameTime()` 会触发 NPE。
  - **修复**：`LargeFactoryMenu.open` / `openController` / `stillValid` / 槽位 `mayPickup` 统一拦截旁观者并校验 `isLoaded`；`openController` 改用 `getIfPresent` 并校验控制器坐标 `mayInteract`；`clickMenuButton` 对所有写操作按钮校验 `PlayerWorldActions.mayConfigure`（`POWER` 双检仓室与控制器坐标），严格限定 `BUILD` / `SCAN` 仅控制器宿主可用；`broadcastChanges` 增加 `host.isRemoved() || host.getLevel() == null` 与 `budget() != null` 保护；`diagnose` 增加同 tick 去重防刷包扫块与聊天刷屏，`startBuild` 与共享 `MultiblockAutoBuilder.tick` 增加 `!isAlive() || isSpectator() || !mayBuild` 中止检查；`LargeFactoryStatusPacket.handle` 增加 `context.player() != null` 判空。
- **根因 2（P1 — 恢复胶囊直接右击加工仓被方块界面吞没且缺少权限校验）**：`LargeFactoryRecoveryItem` 仅覆写 `useOn` 未覆写 `onItemUseFirst`，玩家按提示直接右击联网加工仓时被 `LargeFactoryHatchBlock.useWithoutItem` 提前消费并打开 GUI，导致不潜行无法赎回胶囊；同时未校验旁观者与 `PlayerWorldActions.mayInteract`。
  - **修复**：覆写 `onItemUseFirst` 与 `useOn` 统一走 `tryRecover`，直接右击加工仓即可按权限校验并赎回账本包裹，拒绝旁观者与受保护领地的越权赎回。
- **新增回归测试**：`LargeFactoryGameTests.menuAndRecoveryRejectSpectatorsProtectedClaimsAndCrossHostButtons`（覆盖旁观者拒止、跨宿主伪造 `BUILD`/`SCAN` 拦截、跨领地 `openController`/`POWER`/`MODE`/`RECOVER` 拦截、恢复胶囊 `onItemUseFirst` 受保护拒止与正常赎回、以及拆块后 `broadcastChanges` 防 NPE）。

## MSPT / TPS 深度性能优化与边际效应收口（`feat/large-overload-factory-v2`）

以 `582e9a29` 为基线（新增 `idle_formed` 阶段与 `ThreadMXBean` 精确分配统计），围绕整服 MSPT、20 TPS 稳定性与单 tick 分配压力实施三轮优化；未削弱资源归属守恒、实际扣费回执、防刷/溢出检查与结构失效门禁：

- **Round 1（冷启动、世界索引、空闲态与被动调度）**：
  - `LargeFactoryRecipes` 增加单元素 `(lastManager, lastSnapshot)` 快路径及 `isCurrent(...)` 零集合校验，并将 `convert` 的配方类型映射改为预建 `IdentityHashMap<RecipeType<?>, Process>`，减少冷启动与每 tick 目录判定分配。
  - `LargeFactoryWorld` 将区块候选索引由 `Map<ChunkPos, Set>` 改为原始 `Long2ObjectOpenHashMap<Set>`（消除方块变更时的 `ChunkPos` 分配），`endTick` 改为仅调度待唤醒的 `pendingEndTick` 集合并复用 `endTickScratch`，空闲态完全零 `endTick` 开销。
  - `LargeFactoryControllerBlockEntity` / `LargeFactoryHatchBlockEntity` 缓存 `passiveHatches`、通过 `hasRetained()` 跳过空账户的 `flushRetained()`、在无被动仓时完全跳过被动调度与 `endTick` 唤醒，并在全厂连续资源短缺（`missing_lightning` / `missing_energy` / `work_budget` / `return_blocked`）时提前止步。
- **Round 2（主动热路径零分配快路径）**：
  - `LargeFactoryHatchBlockEntity.Entry` 预缓存单输出键量、已绑定单输入键量与 `boundIdString()`（消除每次提交调用 `ResourceLocation.toString()` 的字符串分配）；仓室可用量提示由 `HashMap<AEKey, Long>` 改为 FastUtil `Object2LongOpenHashMap<AEKey>`（消除 `Long` 装箱）。
  - `LargeFactoryOperationBudget` 增加基本类型 `tryReserveExact` / `commitPrimitive` / `releasePrimitive`，`LargeFactoryLightningCost` 增加基本类型 `planExtreme` / `planHigh`（均补充直接单测，保留原公共 API 与全部不变量）。
  - `LargeFactoryHatchBlockEntity.pushBatchWork` 与 `LargeFactoryExecutor.executeActiveCore` 为已绑定单输入/单输出主动派发提供零 `Map.of` / `Quote` / `Optional` / `Payment` / `Reservation` / `scale()` 快路径，仍完整保留 ME 模拟后重验、先实扣再提交、账本先标脏后回传与拒收留存。
- **Round 3（被动与回流分配清理）**：
  - `LargeFactoryPassive` 合并重复 `readyController()` 检查、批量提取改为就地乘法（省去 `LargeFactoryAmounts.scale` 中间 Map）、失败退出前检查 `hasRetained()`；`LargeFactoryExecutor` 单键被动提交免去 `LinkedHashMap` 与双份 `scale()` 分配；`transferAccount` 单键回流免去 `List.copyOf` 分配。
- **渲染端核查**：成型态与未成型态均采用静态烘焙区块模型，无自定义 `BlockEntityRenderer`；`LargeFactoryProjection.render` 在未开启世界投影时首行 O(1) 短路返回，无每帧渲染负担。

### 前后基准对照（同环境：16 台工厂 = 8 T1 + 8 T4 无限，2,304 样板，32,768 无关网络键；基线 2 轮均值 → 最终 3 轮均值）

**原生自动调度（`LargeFactoryNativeTimingTests`，96 tick 预热 + 64 tick 采样）**：

| 场景 | 档位 | 单台均值：前 → 后（μs） | P99：前 → 后（μs） | 服务端线程分配/tick：前 → 后（B） |
| --- | --- | ---: | ---: | ---: |
| `cold_formation` | T1 / T4 | 504.80 → 360.08 (-28.7%) / 235.53 → 324.36 | 2496.3 → 3605.3 / 905.6 → 5163.9 | 928,856 → 684,209 (**-26.3%**) |
| `cold_pattern_publication` | T1 / T4 | 16.00 → 13.71 (**-14.3%**) / 11.80 → 11.39 | 196.4 → 129.2 (**-34.2%**) / 174.0 → 120.6 (**-30.7%**) | 137,332 → 145,555 |
| `idle_formed` | T1 / T4 | 1.08 → **0.68 (-36.4%)** / 0.99 → **0.62 (-37.8%)** | 3.25 → **1.97 (-39.5%)** / 3.45 → **1.63 (-52.7%)** | 62,470 → 56,496 (**-9.6%**) |
| `missing_inputs` | T1 / T4 | 1.84 → **1.45 (-21.3%)** / 1.16 → **0.97 (-16.5%)** | 19.65 → 23.43 / 10.30 → 20.73 | 56,085 → 51,490 (**-8.2%**) |
| `missing_fe` | T1 / T4 | 1.56 → **0.94 (-39.6%)** / 1.54 → **1.06 (-31.2%)** | 33.20 → **13.53 (-59.2%)** / 40.55 → 34.10 (-15.9%) | 48,104 → 46,121 (**-4.1%**) |
| `full_output` | T1 / T4 | 1.14 → **0.86 (-24.9%)** / 0.94 → **0.67 (-28.2%)** | 6.80 → 6.47 / 4.40 → 3.53 (-19.7%) | 52,143 → 50,752 (**-2.7%**) |
| `continuous_completions` | T1 / T4 | 18.06 → 24.75 / 0.72 → 1.16（冷 JVM 抖动，见下注） | 66.30 → 96.87 / 7.80 → 12.20 | 82,339 → 74,051 (**-10.1%**) |
| `recovered` | T1 / T4 | 15.10 → 17.25 / 1.03 → 1.14 | 66.05 → 63.60 / 14.15 → 19.07 | 56,744 → 53,085 (**-6.4%**) |

> 注：全量测试末尾充分预热后的 `LargeFactoryPerformanceTests`（16 台 × 64 次调用/tick）中，`continuous_completions` 增量 MSPT 由 `0.623 ms → 0.544 ms`（**-12.7%**，64 次调用 `38.63 → 33.62 μs`）；`NativeTimingTests` 在刚启动的冷 JVM 上首先运行，受 C2 并行编译抢占影响存在跨轮时钟波动，因此以确定性的每 tick 分配量（`continuous_completions` 稳定降 **-10.1%**）与多轮均值联合判定。

**主动时间轮 CPU（`LargeFactoryActiveTimingTests`，96 tick 预热 + 64 tick 采样）**：

| 场景 | 档位 | 工厂整 tick 均值：前 → 后（μs） | 工厂 P99：前 → 后（μs） | 供应器回调均值：前 → 后（μs） | 每任务分配：前 → 后（B/job） |
| --- | --- | ---: | ---: | ---: | ---: |
| `one_batch_per_tick` | T1 / T4 | 13.83 → 15.55 / 12.90 → 13.01 | 52.90 → 61.27 / 48.70 → 58.37 | 12.33 → 14.29 / 11.82 → 12.20 | 14,197 → **13,085 (-7.8%)** |
| `two_stage_0t_chain` | T1 / T4 | 26.47 → **15.70 (-40.7%)** / 18.97 → **12.89 (-32.0%)** | 79.70 → **43.43 (-45.5%)** / 64.95 → **42.77 (-34.2%)** | 12.43 → **7.30 (-41.3%)** / 8.93 → **6.07 (-32.0%)** | 39,815 → **37,660 (-5.4%)**（GC 15→0 ms） |
| `32_small_jobs_per_tick` | T1 / T4 | 77.36 → **55.82 (-27.8%)** / 76.47 → **56.60 (-26.0%)** | 206.10 → **105.10 (-49.0%)** / 214.95 → **117.43 (-45.4%)** | 2.36 → **1.71 (-27.5%)** / 2.35 → **1.74 (-25.7%)** | 10,437 → **10,032 (-3.9%)** |

### 边际效应收口边界

- **空闲与受阻态已接近物理下限**：16 台满配工厂（2,304 样板、32,768 网络键）在空闲、缺料、缺电、输出阻塞状态下总耗时仅 **`0.010–0.023 ms/tick`**（不足 20 TPS 50 ms 预算的 0.05%），进一步微调已无整服 MSPT 意义。
- **高频主动热路径的剩余瓶颈已完全转移至外部框架**：`32_small_jobs_per_tick` 单次供应器回调已压至 **`1.71–1.74 μs`**，工厂总耗时（`55.8–56.6 μs`）仅占整次 `TimeWheelCraftingCPU` 执行（`425–427 μs`）的 **~13%**；剩余 **~87%** 的时间与 `~10 KiB/job` 分配均位于 Thunderbolt 时间轮、AE2 `CraftingService` 与 `MEStorage` 外部提取/插入链路内。
- **Round 2 → Round 3 已进入边际收敛区**：Round 3 在被动分配上再降 9.0%，但在高频主动 `B/job` 仅微降 0.3%（`10,066 → 10,032 B/job`），单次时钟差已低于 JVM 抖动下限。继续压榨（如跳过 ME 调用后的二次结构/权限校验、取消回传前账本落盘或跨 tick 缓存 ME 余额）将触碰资源守恒与防刷红线或显著增加维护复杂度，故在此正式收口。

## 整机模型、主机贴图与界面（2026-11-15 历史记录）

正式资源位于 `assets/ae2lt/{models,textures}/block/large_overload_factory/`，以 `design/large_overload_factory/redesign_2026-11-15/` 的确认稿为准。三面独立凹入玻璃、齐平窗框、顶部内陷槽、实体线缆、左右加宽散热片和背面线缆接口均保留。

成型控制器通过 `neoforge:composite` 烘焙到区块模型，其他成员隐藏单块模型；拆除后恢复。没有增加逐帧重画整机的方块实体渲染器。导出以中央核心为原点，正式模型在旋转前使用 `translation: [0, 0, 1]`、`origin: corner`，平移单位为方块，使整机对齐前中部控制器。四向状态分别引用开机／停机模型。成型成员不阻挡窗内光照，前下方控制台所在框架的交互会打开所属控制器。

真实加工完成时记录运行状态，控制器 tick 统一更新视觉标志；40 tick 无新操作后停机。仅 `formed`／`working` 的视觉切换不撤销结构归属，朝向、实体部件或内部空气变化仍立即撤销执行权限。独立发光面使用 NeoForge 满亮数据并关闭方向阴影／AO；宽屏 16 帧、每帧 2 tick。这里提供夜间材质自发光，不额外改变周围方块的光照等级。

未成型主机使用完整的 16×16 控制面板，侧面、顶面与底面复用 LT 既有金属素材；外壳方块也改用完整金属面。旧水晶与框架零件图集带透明空白，不再直接铺到这两个方块的完整面上。物品模型继承修正后的主机模型。

控制器界面为 176×212，仓室为 176×218，九列物品槽两侧保留标准边距。仓室状态与条目／待返还数合为一行，完整信息保留在提示中。背景与图标来自 AE2，储能条复用现有组件；720p、GUI 缩放 3 时也为 EMI 底部搜索栏留出快捷栏空间。AE2 19.2.17 的 `Icon.VALID` 对应未绘制的粉色占位格，正常状态使用实际存在的 `Icon.HELP`，异常使用 `Icon.INVALID`。

构建继续使用仓库声明的 Thunderbolt 2.0.2，对应源码提交 `11b1501b535c74312ba32aa7278507a84e68ccf9`。该提交在 `build/factory-dependency/thunderbolt-2.0.2/` 隔离构建并发布到 Maven Local，没有改动项目依赖版本，也没有用不同 API 的 2.0.3 替代。

本轮 45 项大型工厂 JUnit 通过，最终 39 项原生服务器 GameTest 全部通过，生产 JAR 构建成功。已有 GameTest 补充检查成型成员隐藏、拆除恢复、真实加工点亮与停机超时；目录缓存检查等待受工作预算限制的索引发布，并同时断言替换时立即撤销旧样板与发布后仍不接受旧引用。

隔离客户端 `run-large-factory-client/factory-client-result.txt` 为 PASS。实际检查了单块主机与物品栏图标、从前下方框架打开主机菜单、144 槽产物图标与翻页、模式切换、缺结构界面、中文缩放 2／3 和 720p 下 EMI 搜索栏与快捷栏的间距。`factory-model-validation.json` 记录四朝向主机／物品模型的六个完整面，以及四朝向 × 两状态整机的边界、913 个面、189 个发光面和 16／1 帧屏幕。

已查看整机正反面、昼夜和单块主机的真实游戏截图；相邻宽屏截图显示波形与进度亮段变化。截图夹具调用生产运行状态入口，实际配方加工及状态切换另由服务器 GameTest 检查。最终截图收录在 `design/large_overload_factory/integration_2026-11-15/`；JAR、完整截图与原始记录已移到仓库外归档。

为避免并行构建重写正在运行的类文件，本次最终验证使用本地初始化脚本隔离编译输出、生成元数据和项目缓存。脚本随验证记录归档，构建缓存与专用测试存档在提交前清理。没有替换其他整合包中的安装文件。

## 已确认数值与配置

普通配置位于 `largeOverloadFactory`。默认值如下，FE 容量与成本倍率可调整；水晶仓与工艺核心仓固定 36 槽，旧 9 槽存档保留原物品并扩容。`operationsPerTick = 0` 表示无限，仍受每笔资源数量范围、FE、闪电及服务器工作预算约束；已经保存的自定义操作次数配置不会被新默认值覆盖。各档不再设置每 tick 加工耗电或 FE 输入上限，旧 `energyPerTick` 配置已移除。

| 核心 | 每 tick 源操作 | 每 tick 加工耗电上限 | 外部 FE 缓冲 |
| --- | ---: | ---: | ---: |
| T1 | 1,024 | 不限 | 167,772,160 |
| T2 | 16,384 | 不限 | 671,088,640 |
| T3 | 262,144 | 不限 | 2,684,354,560 |
| T4 | 无限 | 不限 | 10,737,418,240 |

- 普通 FE 成本默认是源配方总 FE 的 2 倍，实际供电不足仍拒绝加工。操作次数与外部 FE 缓冲由整机共享；能源仓可在同 tick 多次补充，直到缓冲满。NeoForge FE 接口单次调用仍使用 `int`，不形成整机每 tick 输入配额；单笔加工总费用保留 `long` 溢出保护。
- NeoECO 与 Crystal Science 原生配方能量为 AE，先转换为 FE。NeoECO 与 ExtendedAE 还计入原机使用的 AE2 配置能耗倍率；Crystal Science 按原机的 `PowerMultiplier.ONE` 换算。ExtendedAE 原机固定 200 进度 × 10 AE，按此总成本换算。
- 所有普通源操作至少支付 1 高压，保留更高的原配方闪电成本。内置单向 4 高压补足 1 极高压，可混合支付；极高压不能反向替代高压。
- 默认先用外部 FE 缓冲，再由当前仓室所属 ME 网络补足；“仅外部 FE”停止新的网络取电。已扣取的能量余额仍归原账户持有。
- 天然星舰苍穹核心可原地替代中央核心，仅接受苍穹转换配方。整机固定 1,024 次源操作/tick、加工 FE 为零，每次 1 极高压或 4 高压；四倍样板最多执行 256 份/tick。成型前要求旧库存和任务为空，成型后阻止原核心的手工与自动化输入，不重新抽取战利品。

## 归属、恢复与调度

每个仓室拥有独立 SavedData 资源账户，控制器的外部 FE 也保存在权威账本。方块和胶囊只保存账户标识，不携带第二份可花费资源。付款仅记录真实回执；中途缺料、费用变化、结构失效或同步拆除留下的已扣资源进入待回流账户。成功事务记录序号、源配方、源操作数和实际 FE／闪电支付。

待回流资源以外部 ME 节点的持久锚点定位原网络，换接新网络不会自动带走旧资源。玩家可导出恢复胶囊并对目标加工仓使用，显式选择新去向；部分插入保留余量，复制胶囊不能重复领取。拆除有资源的仓室或有电的控制器也导出胶囊。普通世界保存／恢复语义适用，不宣称跨独立 ME 存储与世界文件具有数据库级崩溃原子性。

AE2 注册供应器时只读取仓室已发布的样板列表。仓室在库存、模式或权限变化后更新列表并通知 AE2，避免在注册过程中重复挂载同一个供应器。

每轮调度最多访问每个被动仓 4 次。连续检查 3 个条目都没有产出时，仓室可用第 4 次访问重试上次成功的样板，保留其他条目的轮询位置。未检查完的条目在下一 tick 继续，所有仓室都完成一轮且没有产出后，工厂等待 100 tick 再检查。加工完成可以在同一 tick 唤醒各仓，额度耗尽时延至下一 tick。所有仓室共享整机操作额度，所有维度共享服务器工作预算。

| 每物理 tick 工作类型 | 单工厂上限 | 全服务器上限 |
| --- | ---: | ---: |
| 加工派发 | 64 | 512 |
| 配方候选匹配 | 64 | 512 |
| 网络模拟／提取／回流／能量调用 | 256 | 4,096 |
| 结构扫描片（每片最多 32 个位置） | 1 | 16 |
| 样板解码 | 4 | 128 |
| 自动建造放置 | 16 | 1,024 |

## 取消 FE/t 上限回归（2026-10-08）

各档的 `energyPerTick` 配置、同 tick 收电／耗电计数、主动报价／提交和被动入口的 FE 吞吐门槛已移除。配方双倍 FE 成本、闪电费用、核心操作次数、实际供电与外部缓冲容量仍参与校验；单笔总费用在乘法前限制到可表示的 `long` 范围。

完整 JUnit 1,530 项：1,526 通过、4 跳过；37 项 GameTest 全通过。新增 T1–T4 各档真实能源仓同 tick 灌满、重复补电、两批高耗电加工、缺电拒绝及 ME 补足测试；另有被动高耗电加工与缺电时不重复提取样本的测试。`Long.MAX_VALUE` 请求与闪电供应用于检查报价的费用溢出保护。测试配方每次收费 2,000,000 FE，四档每批分别完成 83／335／1,342／5,368 次并核对实际账本。测试配方仅位于 `jdb` 资源，不进入生产 JAR。

## 3×3×3 与 AE2 界面回归（2026-10-08）

完整 JUnit 运行 1,530 项：1,526 通过、4 跳过、无失败；32 项真实服务器 GameTest 全通过，生产 JAR 构建成功。新增测试覆盖 144 槽隐藏页不能通过 Shift 点击取出或合并物品，以及水晶仓／工艺核心仓从旧 9 槽存档扩容后保留物品、第 36 槽保存重载。小型结构完成扫描只需 27 格，结构破坏回归同时检查即时失效与下一次扫描结果。

隔离客户端中的 T1、T4 各自通过真实 AE2 CPU 合成 8 个过载合金板，再被动加工 24 个：每种输入从 512 变为 0，高压闪电从 256 变为 224，各 32 个产物全部进入实体存储元件。CPU 阶段禁用网络 FE，核对每台实际支出 16,000,000 FE；完成后资源账户为空。

实际界面操作验证了 144 槽翻页、第四页样板取放、模式／供电策略切换，水晶仓与工艺核心仓第 36 槽取放，核心仓关闭重开后物品保留。右上角闪电状态与精简后的仓室工具栏在游戏中检查。Shift 点击的隐藏页保护由服务器 GameTest 验证，未将 macOS 输入自动化的修饰键操作当作游戏实测结果。

以下为此前版本的验证与性能记录；性能数值未作为本次 3×3×3 布局的新测量结果。

## 验证结果（2026-10-07）

Java 21 编译与生产 JAR 构建成功，46 项 JUnit 及 25 项真实服务器 GameTest 全部通过。GameTest 额外配方和客户端探针仅存在于 `jdb` 源集，不进入生产 JAR。

JUnit 覆盖分片扫描读次数／跨片卸载、四向结构／卸载、独占绑定、过期令牌、权限、闪电与溢出边界、BigInteger 对照、每 tick 预留／提交／重配、完整多产物匹配、重叠材料、流体组件、数量上限、无限额度下的累计溢出和模式切换守恒，以及苍穹原有战利品约束。

整机 GameTest 覆盖真实方块／BE／AE 节点、不同仓室网络隔离、空气变更和旧 FE Capability 失效、四倍样板按源操作支付、真实被动首份与 AE2 存储总线取料、付款部分回执、付款回调内拆除、催化虚拟流体样板、权限移除、苍穹 1,024 次额度与四产物、ME／外部供电策略、原网络恢复、账本 NBT 与复制标识、重载撤销、144 槽保存与掉落、建造取消事件，以及真实时间轮 CPU 在同物理 tick 完成两级依赖链，持续完成唤醒、已绑定配方缺电时不重新取样、缓存与部分实际材料回执守恒、扫描期间已读位置被破坏，以及 T4 一批完成 2,000,000 次源操作、按实付费并在闪电耗尽时拒绝继续加工。

服务器测试加载 NeoECO AE 21.2.0、AE2 Crystal Science 1.2.1、LDLib2 2.2.41 和工程依赖的 ExtendedAE。最终 RecipeManager 与适配目录逐项核对：模拟 17/17、装配 55/55、催化 17/17、NeoECO 32/32、聚合 77/77、粉碎 33/33、蚀刻 10/10、水晶装配 43/43、苍穹 5/5（包括测试夹具）。额外核对原生 AE 成本转换与全产物，不以 JSON serializer 名称代替运行时类型。

客户端真实启动并生成截图：中文 T4“无限”控制器、144 槽第一页／第二页、模式 C2S 切换、状态 S2C、缺结构提示、GUI 缩放 2／3 及 720p 均通过。使用隔离测试目录，未更改用户正常游戏配置。带 NeoECO／Crystal Science／LDLib2 的客户端使用工程已有 EMI，通过临时运行配置排除 JEI 及其附属集成。LDLib2 2.2.41 要求 JEI ≥19.51.0.417，工程原有 19.27.0.336 不兼容；本地新版 JEI 又要求 NeoForge ≥21.1.238。没有升级或绕过这些依赖版本检查，项目依赖配置未改动。本轮不宣称这个旧 NeoForge 客户端上已验证三者与 JEI 同时加载。

苍穹正例为可重复夹具：只替代星舰位置发现结果，结构、权限、支付、预算和产出均走生产代码；另有星舰外拒绝成型测试。没有将该结果描述为完整天然星舰探索实测。

## 性能优化与实测

本轮复用 `TransferPollSchedule` 的实际回执学习，缺货／预算未轮到不训练更慢的回流周期。空闲快退、每物理 tick 按键缓存可用量、单次报价复用、目录按产物索引、已绑定材料签名复用，以及控制器／账本缓存减少重复查询。缓存只作数量提示，实际提取回执仍决定资源归属；外部同 tick 新到货可能在下一 tick 才被发现，自身回流会撤销对应提示，不枚举整个 ME 库存。

闪电可付次数通过不等式 `h*n + 4*max(e*n - E, 0) <= H` 直接求上界，普通输入采用数量相等关系校验，只有重叠材料选择保留有界流量匹配；没有按实际制作次数循环。首次实际取样仍保留，后续相同签名直接计算整批并实际取料。3,000 组随机 BigInteger 对照检查上界及下一次操作不可支付。

结构每 tick 最多检查 32 个位置，扫描中变化立即废弃已有进度；缺失材料随同一次扫描计数。样板分 tick 解码，完成后只发布一次，避免逐片重建 AE2 目录；发布同步查询有重入保护，配方／标签重载重新解码。扫描和解码每片使用约 15μs 的协作式时间片，单个外部调用不可中断，这不是硬耗时上限。

### 正常自动调度

16 台真实方块工厂（8 台 T1、8 台无限档 T4），每台 144 个样板，共 2,304 个样板和 32,768 种无关库存键。加工输入与闪电另行提供。使用自动调度，不显式循环调用 `passiveStep`，不反射暂停调度。各稳定场景预热 96 tick，再记录 64 tick，每档 512 个完整单台 tick 样本。连续产量断言检查唤醒没有退回空闲轮询。

统计汇总单台控制器 tick、全部加工仓 tick、同 tick 收尾入口，包含同步发起的 ME 调用；不包含 AE2 共享服务自身 tick、客户端或整个服务器 MSPT。计时器仅在测试安装接收器后启用。库存由存储夹具提供真实提取／插入回执，另有真实 AE2 存储总线用例；这些数字不是任意第三方存储的耗时保证。

| 场景 | 核心 | 平均 μs | P99 μs | 最大 μs | >50μs / 512 |
| --- | --- | ---: | ---: | ---: | ---: |
| 缺料 | T1 | 0.94 | 11.67 | 63.67 | 1 |
| 缺料 | T4 无限 | 0.87 | 11.09 | 27.92 | 0 |
| 持续加工 | T1 | 13.40 | 57.50 | 212.17 | 7 |
| 持续加工 | T4 无限 | 17.84 | 56.67 | 153.58 | 6 |
| 缺闪电 | T1 | 1.08 | 15.79 | 213.83 | 1 |
| 缺闪电 | T4 无限 | 0.52 | 7.21 | 9.67 | 0 |
| 缺 FE | T1 | 0.72 | 15.46 | 103.67 | 1 |
| 缺 FE | T4 无限 | 0.39 | 5.29 | 6.54 | 0 |
| 输出阻塞 | T1 | 0.54 | 2.12 | 24.25 | 0 |
| 输出阻塞 | T4 无限 | 0.47 | 1.42 | 6.92 | 0 |
| 恢复生产 | T1 | 10.15 | 29.71 | 203.29 | 2 |
| 恢复生产 | T4 无限 | 12.96 | 27.04 | 76.50 | 1 |

首次成型、全局配方目录第一次使用及样板初始化单独记录，不计入上述预热后指标：

| 冷启动场景 | 核心 | 单台 tick 平均 μs | 最大 μs |
| --- | --- | ---: | ---: |
| 首次成型及目录初始化 | T1 | 193.42 | 24366.96 |
| 首次成型及目录初始化 | T4 无限 | 34.40 | 573.58 |
| 首次 144 槽样板索引 | T1 | 28.34 | 4599.33 |
| 首次 144 槽样板索引 | T4 无限 | 14.70 | 422.88 |

**尚未达到“任何情况单台低于 50μs”。** 正常连续加工平均低于该目标，但 P99、最大值和初始化仍有超标。首次目录建立、样板解码／发布、实际 ME 回调均可能超过单片时间；JVM 编译、GC 和操作系统调度也不受本工厂代码硬实时控制。没有把预热平均值、工作次数配额或 15μs 协作片描述成最坏耗时保证。原始文件保留全部场景的 P95、P99、最大值、过线次数，以及含切换阶段的最大值。

### 64 次重复调用压力场景

另保留每台每 tick 显式调用 64 次、16 台、预热 5 tick、采样 32 tick 的测试；在样板索引完成后测量，与正常自动 tick 分开：

| 场景 | 每台 64 次平均 μs | 每台 64 次最大 μs | 全组实际库存调用 |
| --- | ---: | ---: | ---: |
| 缺料 | 8.94 | 61.21 | 512 |
| 输出阻塞 | 2.15 | 146.58 | 0 |
| 持续加工 | 12.36 | 42.21 | 3,296 |

缺料场景的实际库存查询由原来的 32,768 次降为 512 次。原旧基线 T1 配额不同，因此不把持续加工耗时变化全部归因于算法。所有正常及压力场景全量库存枚举均为 0。本轮各场景采样期进程 GC 时间最大 10 ms。原始统计分别为 `run-large-factory-gametest/large-factory-native-timing.json` 和 `large-factory-performance.json`。

### 主动加工补测：真实时间轮 CPU

上一节正常自动调度数据来自被动模式。主动补测使用真实 `TimeWheelCraftingCPU` 执行逻辑和 AE2 工厂供应器，手动驱动 CPU tick，输入为预先构造的合法计划，不包括合成规划器耗时。16 台工厂、2,304 个已发布样板、32,768 种无关网络键，每场景预热 96 tick 后测量 64 tick，每档 512 个单台 tick 样本。没有改动生产代码，也没有把该结果泛化为普通 AE2 CPU 或天枢 CPU 的总耗时。

每 tick 一次大批量：T1 实做 1,024 次源操作，T4 实做 1,048,576 次。两级依赖链：T1 实做 1,023 次源操作，T4 实做 3,145,728 次，均在同 tick 完成。32 小任务场景：每台每 tick 独立提交并完成 32 个单次源操作任务，总计 32 次源操作。逐台逐 tick 断言真实材料、闪电扣除、最终产物和空账本，确保计时期间发生了实际加工。

以下为**工厂自身整 tick**（CPU 主动调用、控制器、各加工仓及收尾），不是单次调用耗时：

| 场景 | 核心 | 平均 μs | P99 μs | 最大 μs | >50μs / 512 |
| --- | --- | ---: | ---: | ---: | ---: |
| 一次大批量 | T1 | 11.75 | 55.50 | 137.50 | 7 |
| 一次大批量 | T4 无限 | 10.08 | 26.96 | 141.29 | 2 |
| 两级 0t 链 | T1 | 13.56 | 33.25 | 63.92 | 4 |
| 两级 0t 链 | T4 无限 | 12.86 | 30.54 | 38.29 | 0 |
| 32 个小任务 | T1 | 119.27 | 121.21 | 17825.29 | 512 |
| 32 个小任务 | T4 无限 | 84.56 | 129.92 | 173.21 | 512 |

CPU 执行耗时另行记录，已经包含其中调用工厂的时间，不能再与上表相加：

| 场景 | 核心 | CPU 执行平均 μs/tick | 计划提交平均 μs/tick |
| --- | --- | ---: | ---: |
| 一次大批量 | T1 | 32.87 | 7.71 |
| 一次大批量 | T4 无限 | 27.50 | 5.36 |
| 两级 0t 链 | T1 | 38.48 | 5.44 |
| 两级 0t 链 | T4 无限 | 36.70 | 5.55 |
| 32 个小任务 | T1 | 281.51 | 43.12 |
| 32 个小任务 | T4 无限 | 245.54 | 40.47 |

主动模式也未达到任何情况 <50μs：独立派发次数会累加固定开销，32 小任务场景全部样本超线。本次进程 GC 时间分别为 13／0／29 ms，保留了 T1 多任务样本中的 17.83 ms 尖峰，没有剔除。一次测量不能作为跨机器、跨存储实现的延迟保证。原始统计 `run-large-factory-gametest/large-factory-active-timing.json` 还包含单次供应器回调分布、首次绑定阶段最大值及全部过线次数。

## 复现入口与基线

- LT alpha 基线：`5e1baeca9ec9a70929d834c1e2129362fdb06f88`。
- TB alpha 验证依赖：`ac04c10f1a09cd5c2cef3655dd623ca681a2d54f`，未修改源码，使用 Java 21 隔离构建，class major 65。避免本机同版本被 Java 25 产物覆盖的 Maven 缓存；没有发布或覆盖 Maven 本地依赖。
- 单元测试：`test --tests 'com.moakiee.ae2lt.machine.largeoverload.*' --tests 'com.moakiee.ae2lt.machine.firmament.*' --tests 'com.moakiee.ae2lt.blockentity.FirmamentNaturalLootOutputContractTest'`。
- 整机服务器：`runLargeFactoryGameTestServer -Pae2ltLargeFactoryTestsOnly=true`。可选适配验证通过现有 `-Pae2ltJdbProbeMods=<平台路径分隔符连接的模组 JAR>` 注入上述 NeoECO／Crystal Science／LDLib2。
- 客户端：`runLargeFactoryClient -Pae2ltLargeFactoryTestsOnly=true`。自动探针结果写入 `run-large-factory-client/factory-client-result.txt`，截图写入该目录的 `screenshots`。

本功能通过 `feat/large-overload-factory` 功能分支交付，未合入 alpha。通用框架、通用仓室 API 及其其他机器仍保留至下一代。

### 功能分支发布前兼容复验

功能分支已合入 LT alpha `8081cccb21afb72d6e024881ef3627226ca8f9d9` 的上游更新，使用 TB alpha `11b1501b535c74312ba32aa7278507a84e68ccf9` 对应的 Thunderbolt 2.0.2，Java 21 构建。46 项单元测试、含 NeoECO／Crystal Science／LDLib2 的 25 项整机测试再次通过，JAR 构建成功。上文性能表保留原测量基线，不将新依赖复验冒充同一次采样。

### 主动小任务热点优化（2026-10-07）

在功能分支已发布的 `8f545912` 上修复，沿用 Thunderbolt 2.0.2：

- 只有一个任务、一个输入槽时，无竞争输入槽需要分配，直接保留原生实抽和保留库存视图；多槽和多任务仍使用完整分配器，没有跨任务缓存库存或配额。
- 单产物通过兼容的 `OutputSink` 默认重载回传；时间轮暂存一个键和数量，出现第二种产物才建立 `KeyCounter`。拒收、溢出、回调重入和异常恢复仍保留原所有权语义。
- 单键输入与一倍缩放减少 Map 复制；主动事务的空账本直接采用输出金额作为提交快照。被动库存的扣除、真实闪电回执和提交前校验保持有效。
- 归属检查通过原有可撤销令牌直接验证，省去重复世界索引查询。世界卸载时先撤销全部令牌，避免旧引用在卸载后继续工作。

完整单测 1,525 项、0 失败、4 跳过；补充世界卸载处理后，5 项结构归属测试再次通过。含可选模组的整机测试 26 项通过，包含新增的单产物 sink 拒收后保留、阻止重付并仅交付一次的验证。

相同依赖、原生自动 tick、96 tick 预热、64 tick 采样、每档512样本的32小任务场景：

| 核心 | 工厂平均：优化前 → 后 μs/tick | 优化后 P99 μs | 优化后最大 μs | CPU 执行平均：优化前 → 后 μs/tick |
| --- | ---: | ---: | ---: | ---: |
| T1 | 48.86 → 35.77 | 64.04 | 136.50 | 191.89 → 150.45 |
| T4 无限 | 48.68 → 35.46 | 60.42 | 113.29 | 192.21 → 181.38 |

CPU 计时包含工厂调用，不能相加。T4 CPU 均值包含本轮18.07ms尖峰；工厂自身没有该尖峰。初次候选运行工厂均值34–35μs，最终运行约35.5μs，不挑选最优轮次。

另用相同 JFR 参数进行“候选 → 8f545912 基线 → 最终候选”交替对照，每轮预热512 tick、采样4096 tick，32小任务场景各实际完成2,097,152次独立任务。关闭正常计时接收器，使用线程分配计数器统计 CPU 执行范围，排除计划提交和断言。

最终对照：每次任务分配从 20.40KiB 降至 9.82KiB，减少 51.9%；CPU 执行累计时间从 10.549s 降至 5.579s，减少 47.1%。这是带剖析器的指定负载对照，不是整服 MSPT 或所有输入配方的保证。

任何情况低于50μs的目标仍未达到：正常32小任务的工厂P99仍为60–64μs。实际扣费、库存所有权、配方权限和结构失效检查没有以性能目标为由取消。

## 2026-10-08：样板匹配与派发复杂度

本轮以功能分支 `069c2083` 为基线，继续使用 TB 2.0.2。

- 样板条目归属由 `entries.contains` 的 O(P) 扫描改为目录内索引加对象身份检查，热路径为 O(1)。索引在目录发布时一次建立；撤回期间目录为空，保留条目在压缩后获得新索引，同位置的新条目和其他仓口条目不能冒用旧索引。
- 参照过载供应器 `OverloadedProviderPatternCatalog` 的对象身份前置缓存：同一个执行样板首次按工厂原有定义语义查找，随后用弱身份键直接找到当前条目。目录发布、禁用/启用、模式和权限变更清空缓存；不缓存实时 busy、容量或付款结果。测试验证同一个执行对象查询 1,000 次只读取一次定义。定义查表原本已是哈希查询，这部分减少重复解析/比较，不宣称再次降低其大 O 复杂度。
- 请求只有一份时，保留已经原生实抽的输入，不再聚合额外需求、模拟额外库存或建立扩批回滚表。实物持有计数器与每份模板保持独立，部分分派、拒绝退款、共享种子和容器回执仍走原有所有权规则。
- 普通非包装样板的批量资格检查不再建立防循环集合；进入包装链后才创建，闭环限制和循环包装拒绝语义保留。无配额时也不再建立空可变表。

对照刻意把一份石头的目标样板从首槽移到第 143 槽（零基索引 142），第二级链式样板仍在最后一槽。16 台工厂（8 T1 + 8 T4）各 144 个样板，共 2,304 样板、32,768 无关库存键；每台每 tick 32 个独立小任务。原生计时每台预热 96 tick、采样 64 tick，每档 512 个样本。所有输入、闪电、产物、空账本、任务完成和无全库枚举均由驱动核对。

| 场景 | 档位 | 工厂均值，前 → 后（μs） | 修复后 P99（μs） | 修复后最大（μs） |
| --- | --- | ---: | ---: | ---: |
| 一批/tick | T1 | 8.59 → 7.17 | 31.17 | 79.62 |
| 一批/tick | T4_unlimited | 7.33 → 7.65 | 36.62 | 280.46 |
| 两级 0t 链 | T1 | 10.56 → 8.73 | 29.21 | 53.25 |
| 两级 0t 链 | T4_unlimited | 10.23 → 8.63 | 23.04 | 65.21 |
| 32 小任务/tick | T1 | 37.96 → 38.22 | 82.46 | 105.29 |
| 32 小任务/tick | T4_unlimited | 37.31 → 37.60 | 66.62 | 87.04 |

32 小任务的工厂自身均值本轮没有进一步下降；CPU 执行计时（含工厂）T1 为 146.05 → 153.30 μs，T4 为 143.05 → 134.20 μs，也不据此宣称所有档位普通 tick 都变快。保留所有尖峰，不满足“任何情况单台低于 50 μs”。

独立 JFR 对照使用同一驱动、Java 21、3G 堆、512 tick 预热和 4,096 tick 采样，每版本完成 2,097,152 个小任务。精确分配字节由 ThreadMXBean 记录，计时仅包围 `tickCraftingLogic`，排除提交计划、断言和世界 tick，并包含工厂与回执；JFR 采样和全服务器 MSPT 不是同一指标。

| 指标 | 069c2083 | 本轮修复 |
| --- | ---: | ---: |
| 执行总耗时 | 5.480 s | 5.154 s（减少 5.9%） |
| 每任务分配 | 9.71 KiB | 8.20 KiB（减少 15.6%） |

验证：全量 JUnit 1,530 项、0 失败、0 错误、4 跳过；28 项必需 GameTest 全过；前后两个 JFR 驱动和两个末尾样板普通计时驱动全部完成。新增回归覆盖条目撤销/跨仓口/目录压缩、身份缓存禁用与替换失效、循环包装、单份模板与实物计数隔离、竞争模糊输入、共享种子/容器退款与提交。生产 JAR 保持 Java 21，未打入测试夹具。

原始对照、仅保留性能事件的 JFR、驱动和校验和位于工作区 `outputs/large-overload-factory-complexity-20261007`。

## 2026-10-08：工厂检查、报价、付款与提交

本轮以功能分支 `4b54a5e2` 为基线，依赖保持 Thunderbolt 2.0.2。

- 加工仓绑定时确认位置与机器 ID，随后保存现有结构的可撤销归属令牌。调用时只检查当前令牌身份和有效性，替代重复的成员表查询；拆除、区块/世界卸载及重新成型均使旧令牌失效。
- 一次执行内复用已取得的控制器、账本与网络引用，合并重复就绪检查。报价访问 ME 后、实付款后和提交前仍验证原端点、网络、结构版本与权限，未跨任务缓存 busy、容量、库存或付款结果。
- 一份请求不再遍历输入/输出执行批量乘法上界检查，已验证的正 long 数量乘以一不会溢出；多份请求继续检查。能量余额在同一段纯计算中只读取一次，外部回调后仍重新读取。
- 外部 FE、预付 AE、产物与提交序号仅保存在独立账本 SavedData 中，因此收能、付款与账本提交继续即时 `setDirty`，但不再额外请求区块保存和比较器更新。方块 NBT 中的样板、模式、身份和配置变更仍在各自修改位置保存，菜单继续读取实时数据同步。

新增整机回归验证：每次资源变更在产物回调前就标脏；中途清除脏标记后下一次提交仍正确标脏；连续八次加工扣费准确、方块 NBT 未变，账本序列化后 FE 与提交序号精确恢复且已交付产物不再出现；伪造归属、结构撤销和重新成型均不能复用旧令牌。全部 JUnit 1,530 项中 1,526 通过、4 跳过、0 失败/错误；含可选模组的 30 项必需 GameTest 全部通过。

本轮原生主动对照增加预热和采样长度：同一驱动、16 台工厂、每台 144 样板、32,768 无关库存键，目标样板在索引 142；前后都预热 1,024 tick 并采样 1,024 tick，每档每场景 8,192 个单台样本。这个较充分预热的基线不能直接与上一节的短预热数值相减。逐 tick 核对真实输入、闪电、产物、空账本和完成状态；工厂计时包括原生控制器/仓口/收尾与主动调用，CPU 执行计时已包含工厂，两者不能相加。

| 场景 | 档位 | 工厂均值，前 → 后（μs） | 优化后 P99（μs） | 优化后最大（μs） | >50μs / 8192 | CPU 均值，前 → 后（μs） |
| --- | --- | ---: | ---: | ---: | ---: | ---: |
| 一批/tick | T1 | 2.45 → 2.04 | 5.75 | 63.46 | 1 | 9.01 → 10.11 |
| 一批/tick | T4_unlimited | 2.38 → 2.43 | 3.79 | 4252.46 | 2 | 8.92 → 9.69 |
| 两级 0t 链 | T1 | 2.75 → 1.62 | 3.54 | 34.92 | 0 | 12.45 → 10.85 |
| 两级 0t 链 | T4_unlimited | 3.10 → 2.19 | 3.08 | 4961.21 | 1 | 12.66 → 10.93 |
| 32 小任务/tick | T1 | 25.94 → 15.65 | 21.25 | 3142.75 | 3 | 83.32 → 69.54 |
| 32 小任务/tick | T4_unlimited | 26.49 → 15.27 | 21.54 | 58.00 | 1 | 84.55 → 69.63 |

32 小任务的工厂平均耗时减少约 40–42%，P99 降至约 21μs。保留了所有尖峰，包括 T1 的 3.143ms 和 T4 两级链的 4.961ms，因此仍未满足“任何情况低于 50μs”。一次大批量场景的整体 CPU 均值本轮略高，不宣称所有指标均改善。

另以相同长时间 CPU 剖析驱动执行 16,777,216 个小任务：4,096 tick 预热、32,768 tick 采样、Java 21、3G 堆，仅手动驱动 `tickCraftingLogic`，不含计划提交、规划、断言或世界 tick。基线取自紧接本轮之前对 `4b54a5e2` 的热点诊断，候选驱动只有 JFR 输出路径不同；没有重跑该长基线。累计执行段 42.539s → 30.636s，减少 28.0%；每任务精确分配 8,251.90 → 7,871.79 字节，减少 4.6%。这是指定负载的带剖析器对照，不是整服 MSPT。

JFR 只记录执行采样、原生方法采样与 GC 暂停，不包含环境或进程参数事件。有效 CPU Java 栈采样为基线 349 个、候选 135 个，其中工厂 139 → 46 个，占各自样本 39.8% → 34.1%；样本较少，只能辅助定位，不能将各方法比例当成精确计时或直接相减计算加速。ThreadMXBean 总分配字节为独立精确计数，此轮没有采集分配栈。最终生产 JAR 为 Java 21，未打入测试夹具。

原始计时、JFR、驱动、全部 JUnit XML、配套 LT/TB JAR 与校验和位于工作区 `outputs/large-overload-factory-transactions-20261008`。
