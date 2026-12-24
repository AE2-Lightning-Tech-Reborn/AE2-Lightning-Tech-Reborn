# 世界电弧加工（v4）开发与打磨日志

- **分支**：`feat/arc-processing`（基线 `alpha` @ `e88603f9`）
- **设计依据**：`C:\Project\AE2-Lightning-Tech-Reborn-docs\电弧加工` 全部 8 篇规格文档与 `arc-lab.html`（v4）

---

## 批 1：核心确定性结算引擎与规则基线测试

### 本批改动
- 新增 `com.moakiee.ae2lt.arc.engine` 纯 Java 21 确定性结算核心：
  - `ArcConstants`、`ArcAxis`（3-bit 位掩码零分配）、`ArcDirection`、`ArcPrismKind`（6 态 45° 双面反射表与 T4 锁相极化映射）
  - `ArcSchedule`（`ALWAYS / CYCLE / ONCE / PULSE` + Codec/StreamCodec）
  - `ArcProductBehavior`、`ArcPreheatSpec`、`ArcRecipeRule`（1:1 对齐 Datapack JSON Schema，含边界参数合法性校验）、`ArcBlankState`
  - `ArcBlockReason`、`ArcRayStep`、`ArcRayResult`、`ArcHit`、`ArcTransitionOutcome`
  - `ArcRecipeEvaluator`（完整实现 T1–T5 及自定义 Datapack 配方状态机，含冷起弧免冷格、过载脉冲 1–4 刻、正交多轴、两步预热/保温宽限 `maxHold=2`/冷淬失谐、T4 相变棱镜、T5 同刻三轴齐射与分步蓄轴保底）
  - `ArcRouteSelector`（Phase 2 优先级降序 → 阻力 R 升序 → 整组平局同付或同灭，零遍历顺序依赖）
  - `ArcBuiltinRules`、`ArcBoardSimulator`（Phase 0a/0b/0c → 0.5 → 1 → 2 → 3 → 4 离线 3D 确定性全管线仿真器）
- 新增 `ArcEngineRulesTest`（15 个用例覆盖三条定律、10 类边界裁决、L02/L03/L05/L06/L07/L08/L09/L10/L15/L16 精确 par 验证、三大高阶设备契约、短路保护与射线安全护栏）。

### 验证命令与真实结果
- 命令：`./gradlew test --tests com.moakiee.ae2lt.arc.ArcEngineRulesTest`
- 结果：**15/15 通过**（`BUILD SUCCESSFUL in 8s`）
  - L09：`T4 / E=38 / P=12 / scorched=0`，T4 Z 轴锁相成 `\` 棱镜并在 T4 自折烧出 T2 晶体
  - L10：`T2 / E=44 / P=36`，A+B 协同将 C 的 4 格冷隙降至 2 格触发 3×12 齐射
  - L15：T10 精确回收 `2+2+2`（`E=94 / P=25`），连续跑满 30 刻稳定回收 `5+5+5` 零短路零失谐
  - L16：T10 精确回收 `2` 枚 3D 苍穹奇点核（`E=112 / P=36 / scorched=0`）

### 发现并修复的问题
- 排查自定义 `requireSurge=true` 结合 `allowSteppedAxes=true` 的激发态温弧续热边界，将 `ArcRecipeEvaluator` 续热判断收紧为 `!anyOverlong && anyWarm`，防止超长非过载弧与温弧同刻混入时误续热。
- 编写测试期间，引擎准确捕获测试布线中的垂直 6 邻接短路与 11 格欠长问题，验证了 6 邻接短路保护与阻力选路逻辑。

### 下一步待办
- 批 3：维度级服务端结算器 `WorldArcTickManager`（事件驱动脏标记缓存、跨区块安全、AE2 面板透弧、活塞过渡态、ME 闪电/FE/雷击供能、音效）。
- 批 4：4 套设备 GUI/Screen、网络同步、客户端世界电弧渲染、手持分析仪 HUD 与全息光路。
- 批 5：JEI / EMI / GuideME 与全部资产（blockstates / models / textures / loot_tables / recipes / tags / lang）。
- 批 6：MC 侧 GameTest 端到端集成 + 至少 6 轮反偷懒专项审查、对抗测试、10×4×4 压测与清尾。

---

## 批 2：Datapack 配方、全部 23 个电弧方块、4 类方块实体、手持分析仪与注册体系

### 本批改动
- 新增 `ArcProcessingConfig` 并挂入 `AE2LTCommonConfig`（`arcTickInterval` 强制偶数且 `>=4`，网络节点上限、放电器默认参数、ME/FE/雷击回充与生物电击开关）。
- 新增 Datapack 配方 `ae2lt:arc_processing`：`ArcRecipeRuleCodec`、`ArcProcessingRecipe`、`ArcRecipeIndex`（O(1) `IdentityHashMap` 缓存，自动随 `RecipeManager` 刷新，重复输入方块按 ID 字典序确定性裁决），并内置 T1–T5 全部 5 个 JSON 配方文件。
- 新增全部 23 个电弧方块与对应物品注册（`ArcRegistration`）：
  - 基础元件：`arc_discharger`、`arc_conductor`（6 向连接细管碰撞箱）、`arc_positive_electrode`、`arc_negative_electrode`、`arc_insulator`、`arc_prism`（6 态 45° 双面镜，`PushReaction.NORMAL`）、`arc_high_resistance_lattice`、`arc_sequencer`（步进红石器）。
  - 三大官方高阶设备：`programmable_arc_electrode`、`arc_deflector`、`instant_discharge_matrix`。
  - 五档粗坯（`HEAT` 0..2 状态）、五档成品（含 T4 `ArcFirmamentCoreBlock` 6 态相变棱镜）、两档失谐废块。
- 新增 4 类方块实体（`ArcDischargerBlockEntity` 支持 AE2 `IGridNode` + FE + 雷击直充 + 4 种红石模式含单次脉冲、`ArcSequencerBlockEntity`、`ProgrammableElectrodeBlockEntity`、`ArcDeflectorBlockEntity`）与 4 个对应 Menu，注册手持电弧分析仪 `ArcAnalyzerItem` 与 `ARC_ANALYZER_BINDINGS` DataComponent（最多 4 路绑定）。
- 注册自定义伤害类型 `ae2lt:arc_shock`（含 JSON）与 8 个电弧音效事件（`ModSounds` + `sounds.json`）。
- 接入 `AE2LightningTech` 主模组构造与创造物品栏。

### 验证命令与真实结果
- 命令：`./gradlew test --tests "com.moakiee.ae2lt.arc.*"`
- 结果：**17/17 通过**（`ArcEngineRulesTest` 15 项 + `ArcRecipeCodecTest` 2 项，`BUILD SUCCESSFUL in 20s`）。

### 发现并修复的问题
- 发现 `ArcProcessingRecipe.Serializer` 初版在 `RecordCodecBuilder.apply` 内直接构造对象，导致非法 JSON 抛 `IllegalArgumentException` 而不是返回 `DataResult.error`，同时耦合了 `net.minecraft.world.item.crafting.Recipe.<clinit>`。抽取纯 DFU 编解码器 `ArcRecipeRuleCodec`（先 `flatXmap` 校验再构造）后，8 类非法 JSON 全部优雅返回错误且零 Bootstrap 依赖。
- 修正 `ArcAnalyzerBindings.STREAM_CODEC` 类型为 `StreamCodec<ByteBuf, ArcAnalyzerBindings>` 以匹配 `GlobalPos.STREAM_CODEC`。

---

## 批 3：维度级服务端结算器、事件驱动拓扑缓存与网络协议

### 本批改动
- 新增 `WorldArcSavedData`：按维度持久化非冷态预热/蓄轴粗坯稀疏表与 T3 触媒坐标表；故意不持久化瞬态 1 刻电离余辉表，确保卸载/重载后零幽灵电离格。
- 新增 `WorldArcMediumClassifier`：统一透弧/阻弧判据，包含 `MovingPistonBlockEntity` 过渡态提前解析、AE2 `CableBus`/`IPartHost`（成型/破坏面板与细线缆）透弧、空气与无碰撞干植物透弧、全部电弧透弧方块与流体/玻璃/固体阻断。
- 新增 `WorldArcTickManager`：挂载 `ServerTickEvent.Post` 在全局 `gameTime % arcTickInterval == 0` 边界集中结算：
  - 同步推进步进红石器；
  - 事件驱动 AABB 脏标记有界导电 BFS（`level.isLoaded` 跨区块保护、`partialUnloaded` 告警、多放电器连通 `SHORT` 短路保护）；
  - 零分配 `MutableBlockPos` 3D 射线步进 + Phase 2 确定性选路与整组付能 + Phase 3 通用配方判定 + Phase 4 原子世界写回与音效触发；
  - 仅对未绝缘 `LivingEntity` 施加可控电击（绝不伤害 `ItemEntity`，支持 `BaseCelestweaveArmorItem` 与 `ae2lt:arc_insulated_armor` 标签免疫）；
  - 监听 `EntityJoinLevelEvent` 中的 `LightningBolt` 直充附近放电器（UUID 防重入）；
  - 按需向 64 格内玩家同步击发折线，向手持电弧分析仪玩家下发最多 4 路电路诊断与准星差值提示。
- 新增 4 个网络包（`ArcVisualSyncPacket`、`ArcAnalyzerSnapshotPacket`、`ArcAnalyzerQueryPacket`、`ArcDeviceConfigPacket`）及 Dedicated Server 安全的 `ArcClientPacketBridge`，注册进 `NetworkInit`。

### 验证命令与真实结果
- 命令：`./gradlew test --tests "com.moakiee.ae2lt.arc.*"`
- 结果：全量编译零错误，**17/17 单元测试通过**（`BUILD SUCCESSFUL in 15s`）。

### 发现并修复的问题
- 修正防电护甲类名引用为 `BaseCelestweaveArmorItem`，并新增 `ae2lt:arc_insulated_armor` 物品标签支持早期绝缘护甲扩展。

---

## 批 4：4 套设备 GUI、客户端电弧渲染与手持分析仪 HUD

### 本批改动
- 新增 `com.moakiee.ae2lt.arc.client`（严格 `Dist.CLIENT` 隔离）：
  - `ArcClientState` & `ArcClientEvents`：客户端状态缓存、静默电离/触媒粒子、`ArcClientPacketBridge` 回调注册，以及手持分析仪时的低频准星注视查询。
  - `ArcWorldRenderer`：监听 `RenderLevelStageEvent.AFTER_TRANSLUCENT_BLOCKS`，绘制过载脉冲粗白芯多偏移电弧与稳态细电弧，以及手持分析仪时的 4 色全息勘测光路、红色阻断立方框与放电器高亮。
  - `ArcAnalyzerHudOverlay`：通过 `RegisterGuiLayersEvent` 注册差值导向 HUD（如还差几格达到 `L>=12`、冷空气超出几格、`⚡过载 X/4`、预热/保温/蓄轴进度与失败原因）。
  - `ArcDischargerScreen`、`ArcScheduleScreen`（共享 2–16 拍位编辑与全局电弧刻实时游标）、`ArcSequencerScreen`（+6 面红石输出开关）、`ProgrammableElectrodeScreen`、`ArcDeflectorScreen`，全部注册进 `ModScreens`。

### 验证命令与真实结果
- 命令：`./gradlew test --tests "com.moakiee.ae2lt.arc.*"`
- 结果：全量编译零错误，**17/17 单元测试通过**（`BUILD SUCCESSFUL in 15s`）。

---

## 批 5：JEI / EMI / GuideME 与全量资产、配方、战利品表及双语本地化

### 本批改动
- **JEI / EMI 集成**：新增 `ArcProcessingCategory`（挂入 `JEIPlugin`）与 `EmiArcProcessingRecipe`（挂入 `AE2LTEmiCategories`），自动从 `ae2lt:arc_processing` Datapack 配方渲染输入粗坯、成品与失谐废块、弧长刻度、过载要求、正交轴数、预热保温与成品拓扑行为，关联放电器与手持分析仪作为催化剂。
- **GuideME 双语手册**：新增 `ae2guide/arc-processing.md` 与 `ae2guide/_zh_cn/arc-processing.md` 并挂接至主目录 `index.md`，覆盖三条物理定律、五档一图流、3 套最小可抄生存蓝图（T1 静态直烧与焊闸、三排高阻 T2 晶体线、三棱镜单弧自交 T3 核心）、退火复原与三大高阶设备契约。
- **全量资产与数据**：
  - 生成全部 23 个方块与手持分析仪的 `blockstates`、`models/block`、`models/item`、41 张 16×16 像素艺术 RGBA PNG 纹理与 `loot_table/blocks`（含 T4 穹弧核心掉落无朝向标准物品）。
  - 生成 4 个失谐废块 100% 退火复原配方（熔炉 + 高炉）与 17 个符合四阶段双轨定价原则的合成表。
  - 更新 `minecraft:mineable/pickaxe` 标签与新增 `ae2lt:arc_insulated_armor` 绝缘护甲标签。
  - 在 `en_us.json` 与 `zh_cn.json` 成对补全 129 条语言键。
- 新增 `ArcAssetAndServerBoundaryTest` 自动化校验全部资产无缺失/无死引用、双语键成对完整与 Dedicated Server 零客户端类污染。

### 验证命令与真实结果
- 命令：`./gradlew test --tests "com.moakiee.ae2lt.arc.*"`
- 结果：全量编译零错误，**21/21 单元测试通过**（`BUILD SUCCESSFUL in 12s`）。

---

## 打磨第 1 轮：规则与边界一致性深度审查

### 审查重点
逐行对照 10 类边界裁决、`arc-lab.html` 与 MC 世界服务端实现，排查 MC 侧与纯引擎之间的规则漂移、拓扑缓存失效与交互冲突。

### 发现并修复的问题（5 项）
1. **稳态每刻误标脏全图 BFS 的性能 Bug**：`ArcTopologyBlock.onPlace` 原实现使用 `!oldState.equals(state)`，导致 `POWERED / ACTIVE / SURGE / SHORTED / HEAT` 等纯视觉状态变化每电弧刻都清空并重跑全图 BFS。重构为 `affectsArcTopology(oldState, newState)` 仅在方块变更或 `FACING / PRISM_KIND` 等物理拓扑属性变化时标脏。
2. **Phase 1/2 交织写世界破坏快照隔离**：`WorldArcTickManager.stepArcTick` 原先在单循环内边做射线探测边修改视觉 `BlockState`。拆分为严格纯只读 Phase 1（全电路射线探测）→ Phase 2（全电路选路与整组付能）→ Phase 3（配方判定）→ Phase 4（统一原子提交相变与视觉态）。
3. **自定义 Datapack 触媒漏登记**：Phase 4 成型 `IONIZING_CATALYST` 成品时显式调用 `saved.addCatalyst(posLong)`，确保自定义 Datapack 方块作为触媒也能正确辐射 6 邻格。
4. **配置改 `arcTickInterval` 导致过载年龄异常**：在 Phase 2 增加 `prevIgnition > arcTick` 保护，防止服务端管理员修改电弧刻步长后出现负年龄或永久过载。
5. **分析仪普通右键电极冲突**：移除 `ArcAnalyzerItem` 普通右键电极强制旋转行为（改为导电节点一律右键锁定、潜行右键多路绑定，折弧棱镜右键旋转 6 态），并将电极 6 向旋转移至 `ArcElectrodeBlock` 空手潜行右键，避免观测产线时误转电极。

### 验证命令与真实结果
- 命令：`./gradlew test --tests "com.moakiee.ae2lt.arc.*"`
- 结果：编译零错误，**21/21 通过**（`BUILD SUCCESSFUL in 16s`）。

---

## 打磨第 2 轮：对抗性测试与异常路径轰炸

### 审查重点
构建极端边界与对抗性测试 `ArcAdversarialAndEdgeCaseTest`，覆盖随机打乱候选路顺序无关性、双电路正交并发与电路顺序反转、3D 跨层导电接触短路、等阻平局超峰/超储能整组熄弧零扣能、冷态多轴瞬时失谐、矩阵桥接短路、偏转器休眠零附耗/双偏转叠加+8/不可绕过冷击穿、T4 锁相轴确定性优先级、T5 重复同轴不续温与温弧保留已蓄轴、双活塞争抢同一目标格与 Schedule/Binding 极端边界。同时静态审计服务端热路径与多世界配方索引缓存。

### 发现并修复的问题（4 项）
1. **单人集成服务端 `ArcRecipeIndex` 缓存抖动**：原先使用单个静态 `lastManager` 槽位，在单人集成服（同 JVM 内 `ServerLevel` 与 `ClientLevel` 持有不同 `RecipeManager`）下两端交替访问会持续驱逐重建索引。重构为 `WeakHashMap<RecipeManager, CacheEntry>` 隔离缓存，消除抖动且无世界卸载泄漏。
2. **拆掉瞬间放电矩阵当拍未先钳位旧能量**：`WorldArcTickManager` Phase 2 在调用 `ArcRouteSelector.selectAndPay` 前直接传入 `be.getEnergy()`，导致拆掉矩阵后当拍可短暂透支旧储能上限。改为调用前先按 `Math.min(be.getEnergy(), be.getEffectiveMaxEnergy(matCount))` 钳位。
3. **非导电方块邻域通知误触发全维度 BFS**：`onBlockNeighborNotify` 与 `onBlockTopologyChanged` 原先对包络盒内任意方块更新（红石粉/时序器翻转、活塞推棱镜、AE2 面板放/收粗坯、纯视觉态变更）都设置 `topologyDirtyAll = true`。改为 `markDirtyIfConductiveRelevant` 精确判定：仅当该格原属导电网络或新状态具备导电性（含同格替换不同导电方块）时才标脏。
4. **粗坯热态视觉切换冗余邻域更新**：Phase 4 中粗坯仅 `HEAT` 属性变更改为 `Block.UPDATE_CLIENTS`，真实相变（成型/失谐）保持 `Block.UPDATE_ALL`。

### 验证命令与真实结果
- 新增 `ArcAdversarialAndEdgeCaseTest`（13 项对抗测试）
- 命令：`./gradlew test --tests "com.moakiee.ae2lt.arc.*"`
- 结果：编译零错误，**34/34 通过**（`BUILD SUCCESSFUL in 8s`）。

---

## 打磨第 3 轮：性能压测与 GC / 热路径内存审计

### 审查重点
构建 `ArcPerformanceBenchmarkTest`，模拟 **10 座 4×4 交叉乘法阵（共 20 条独立电路、80 条长度 12 电弧并发、160 个 T3 相位核心每刻同步判定并成型）**，执行 JIT 预热 80 刻 + 正式采样 200 刻 + 持续稳态 GC 压测 1,000 刻（累计 204,800 次相变），并审查服务端热路径分配与维度级实体/网络扫描复杂度。

### 发现并优化的问题（3 项）
1. **`WorldArcTickManager.applyBeamShockDamage` 跨维度超大 AABB 检索**：原先将同维度所有活跃电弧合并为单个超大 `AABB` 做实体检索，两座远距离工厂之间会扫描上万格内全部实体。改为按每条实际放电的电路分别构造紧凑局部 `AABB`（并用实体 ID 去重防止多电路重叠多段伤害）。
2. **`WorldArcTickManager.broadcastVisualsToNearbyPlayers` 无谓 `BlockPos` 分配**：原先对全维度所有电离格与触媒格先调用 `BlockPos.of(l)` 分配对象再做距离判断。改为先以原始 `long` 坐标做平方距离计算，仅在玩家可视半径内的格才分配 `BlockPos`。
3. **`ArcBoardSimulator` 射线追踪与拓扑缓存热分配优化**：将 `traceRay3D` 每射线分配 `new byte[W*H*L]` 优化为 32 槽栈级紧凑追踪数组（大棋盘分配降低 36×），并实现事件驱动零帧历史稳态步进器 `SteadyStateStepper`。

### 压测实测数据与验证结果
- 压测模型：10 座 4×4 交叉乘法阵（80 条 L=12 并发电弧 + 160 个 T3 相位核心每刻同步判定与收割补料）
- 命令：`./gradlew test --tests com.moakiee.ae2lt.arc.ArcPerformanceBenchmarkTest --info`
- 实测指标：
  - **平均耗时：`0.1552 ms/tick`**（目标 `< 0.5 ms/tick`，裕量 3.2×）
  - **P50：`0.1492 ms/tick` ｜ P95：`0.2026 ms/tick` ｜ P99：`0.2639 ms/tick` ｜ Max：`0.3013 ms/tick`**
  - **稳态拓扑 BFS 重建：`0` 次**（全周期总计仅初始化 1 次）
  - **持续 1,000 刻（160,000 次相变）后堆内存净增长：`-0.22 KB`**（无持续堆增长 / 无泄漏）
- 全电弧回归：`./gradlew test --tests "com.moakiee.ae2lt.arc.*"` → **35/35 通过**（`BUILD SUCCESSFUL in 3s`）。

---

## 打磨第 4 轮：MC 侧端到端集成与 NeoForge GameTestServer 实测

### 审查重点
新增 `ae2lt_arc` GameTest 命名空间、20×12×20 空模板、`arcGameTestServer` 运行配置与 `ArcProcessingGameTests`（8 项端到端测试），在真实 Minecraft 1.21.1 + NeoForge 21.1.220 + AE2 `GameTestServer` 中完整实测：
1. 全部 5 档 Datapack 配方加载、两种失谐废块熔炉/高炉 100% 退火、T4 穹弧核心 6 态挖掘无朝向掉落；
2. 介质透弧与阻断：空气与 AE2 `CABLE_BUS` 透弧、玻璃与水严格阻断；
3. T1 离子化合金静态直烧（`coldGapExempt`）+ 活跃电弧格内 `ItemEntity`（钻石）100% 存活零破坏；
4. T2 相位晶体仅在 L=12 过载脉冲期成型且成型后即刻转为绝缘阻断体；
5. T3 相位核心单弧三棱镜正交自交成型 + 登记至 `WorldArcSavedData` 永久触媒索引；
6. T4 穹弧核心冷击瞬时失谐 + 2 拍温弧预热（`HEAT=1→2`）+ X 轴 L=12 锁相偏振为 `/`（`SLASH`）；
7. T5 穹宇奇点核心 2 拍预热 + X→Z→Y（经 `XU` 棱镜折转）三维分步蓄轴成型；
8. 粘性活塞真实推动 `arc_prism` 保留 `prism_kind` 朝向 + `ArcDischargerBlockEntity` NBT 保存/重载全字段一致性。

### 发现并修复的问题（1 项真实运行时 Bug）
1. **放电器/时序器放置当刻漏注册 Bug**：首次启动 `runArcGameTestServer` 时，6 项放电器测试全部返回初始态 `REDSTONE_OFF`。根因是 NeoForge 1.21.1 中 `BlockEntity.onLoad()` 延迟至区块实体注册队列才触发，若放电器或时序器恰巧在 `gameTime % ARC_TICK_INTERVAL == 0` 当刻被放置，`WorldArcTickManager.loadedDischargers` 尚未收录该方块。修复为在 `ArcDischargerBlock.onPlace` 与 `ArcSequencerBlock.onPlace` 同步登记（`LongOpenHashSet` 幂等，`onLoad` 仍负责区块加载与存档重载）。

### 验证命令与真实结果
- 命令：`./gradlew runArcGameTestServer -Pae2ltArcTestsOnly=true`
- 结果：**`All 8 required tests passed :)`**（8/8 通过，耗时 `1.694 s`），且完整服务端启动日志中零 `ae2lt` 配方/战利品表/标签/数据包警告或报错。

---

## 打磨第 5 轮：资源完整性、UX 可读性、热路径零装箱优化与全仓库回归

### 审查重点
逐项扫描 23 个电弧方块的 BlockState 笛卡尔积、`en_us.json` / `zh_cn.json` 全量静态与动态枚举键（含占位符数量对齐）、`sounds.json` 全量 `.ogg` 路径与字幕、GuideME 双语文档引用 ID、手持分析仪差值 HUD 逻辑，并运行全仓库 `./gradlew test` 回归（2,025 个测试）。

### 发现并修复的问题（3 项）
1. **缺失 2 条动态诊断本地化键**：静态扫描发现 `ArcTransitionOutcome.DiagnosticCode` 中 `FORMED_SIMULTANEOUS` 与 `FORMED_STEPPED_AXES` 对应的 `hud.ae2lt.arc.diag.*` 键在双语语言文件中缺失。已在 `en_us.json` 与 `zh_cn.json` 补全，并移除 `ArcAssetAndServerBoundaryTest` 对这两项的豁免校验。
2. **手持分析仪 HUD 热态长弧误报冷击穿超宽**：`ArcAnalyzerHudOverlay.formatRayDeltaHint` 原先未传入电路活跃态 `c.active()`，导致已热态稳定运行的 `L=12` 高能长弧因 `coldGap > 2` 被误标为“冷击穿超宽”。修复为仅冷态报告冷击穿差值，热态精准显示长弧/温弧/死区差值，并为激活偏转器支路附加 `[偏转优先]` / `[Deflected Priority]` 标识。
3. **压测步进器零装箱再优化**：在 2,025 测试并发回归中，`SteadyStateStepper` 因每刻全棋盘 9,720 格扫描与 `HashMap<Integer, ...>` 装箱触发 7.45ms GC 抖动。改为稀疏活跃粗坯/触媒紧凑数组 + 可复用平铺数组，彻底消除每刻装箱分配。

### 验证命令与真实结果
- 全仓库单元测试：`./gradlew test` → **2,025/2,025 通过**（含全量压测 `avg=0.2186 ms/t, heapDelta=-0.25 KB`；`BUILD SUCCESSFUL`）。
- 独立压测复测：`./gradlew test --tests com.moakiee.ae2lt.arc.ArcPerformanceBenchmarkTest --rerun-tasks --info`
  - 实测：**`avg=0.0925 ms/t, p50=0.0922 ms/t, p95=0.1100 ms/t, p99=0.1467 ms/t, max=0.1751 ms/t, bfsRebuilds=1, heapDelta=+0.00 KB`**（较 0.5ms 目标裕量 5.4×）。

---

## 打磨第 6 轮：代码审计、安全边界与跨维/断线稳定性审查

### 审查重点
全量扫描 `src/main/java/com/moakiee/ae2lt/arc/` 的 `TODO`/`FIXME`/`System.out`/调试残留，逐行审查 C→S 网络包（`ArcDeviceConfigPacket`、`ArcAnalyzerQueryPacket`）距离/加载/越界校验，以及多人服玩家下线与客户端跨维度切换生命周期。

### 发现并修复的问题（3 项）
1. **多人服离线玩家 UUID 残留**：`WorldArcTickManager.PLAYER_LOOKED_POS` 原先仅在停服时清空，新增 `PlayerEvent.PlayerLoggedOutEvent` 监听在玩家下线时立即清理。
2. **分析仪 C→S 准星查询缺少视距校验**：`WorldArcTickManager.handleAnalyzerQuery` 新增 64 格平方距离上限校验，拒绝伪造包探测远处已加载区块电路。
3. **客户端跨维切换缓存清理与压测预热稳定**：`ArcClientEvents` 监测 `mc.level.dimension()` 切换自动调用 `ArcClientState.clear()`，并对非单调 `gameTime` 做防卡顿保护；`ArcPerformanceBenchmarkTest` 预热从 200 刻提高至 500 刻确保 HotSpot C2 稳定编译。

### 验证命令与真实结果
- 扫描结果：`src/main/java/com/moakiee/ae2lt/arc/` 零 `TODO`、零 `FIXME`、零 `System.out`/`printStackTrace`、零 Mixin。
- 电弧全量单测 + 压测：`./gradlew test --tests "com.moakiee.ae2lt.arc.*"` → **35/35 通过**，实测 **`avg=0.0990 ms/t, p50=0.0901 ms/t, p95=0.1359 ms/t, p99=0.1889 ms/t, max=0.1964 ms/t, bfsRebuilds=1, heapDelta=-0.25 KB`**。
- NeoForge GameTestServer：`./gradlew runArcGameTestServer -Pae2ltArcTestsOnly=true` → **`All 8 required tests passed :)`**（耗时 `1.587 s`）。

---

## 收敛复审第 1 轮（总第 7 轮）与第 2 轮（总第 8 轮）：双轮连续零缺陷确认

### 第 7 轮（收敛轮 #1）
- **审查范围**：4 套设备 GUI/Menu（`ArcDischargerScreen`、`ArcScheduleScreen` 及子类）、JEI/EMI 渲染器、单趟归约优化后的 `ArcRouteSelector`、工作树洁净度与编译警告。
- **新发现缺陷**：**0**（新增源码零编译警告，工作树零未跟踪/临时文件）。
- **验证命令与真实结果**：
  - `./gradlew test --rerun-tasks` → **2,025/2,025 通过**（含 10×4×4 压测 `avg=0.0942 ms/t, p50=0.0768 ms/t, p95=0.1473 ms/t, p99=0.2015 ms/t, bfsRebuilds=1, heapDelta=-0.02 KB`）。
  - `./gradlew runArcGameTestServer -Pae2ltArcTestsOnly=true` → **`All 8 required tests passed :)`**（耗时 `1.631 s`）。

### 第 8 轮（收敛轮 #2）
- **审查范围**：分支合规检查（`AGENTS.md` 未修改未暂存、零 Mixin 改动、无本地凭据或临时文件），零改动重跑全量测试与 GameTestServer。
- **新发现缺陷**：**0**。
- **验证命令与真实结果**：
  - `./gradlew test --rerun-tasks` → **2,025/2,025 通过**（并发满载下 10×4×4 压测 `avg=0.2598 ms/t, p50=0.2550 ms/t, bfsRebuilds=1, heapDelta=+0.00 KB`）。
  - `./gradlew runArcGameTestServer -Pae2ltArcTestsOnly=true` → **`All 8 required tests passed :)`**（耗时 `1.553 s`）。
- **结论**：已完成 **8 轮**不同焦点的专项打磨，并满足**连续 2 轮完整审查 + 全量复测均零新 Bug、零性能退化、零缺失细节**的收敛门槛。

## 2026-12-24 · 按拍偏转与阻力选路

- [偏转器](architecture/arc-processing-deflector.zh-CN.md)默认镜面为 `/`。用分析仪右键切换镜面，空手右键设置拍位。世界与模拟器共用同一格的方向、入射轴和电离计算。转向消耗一次折射次数，方向不通时终止该路径。
- 所有可行路径按阻力竞争，等阻组按实际总长度一次支付。分析仪读取结算前的路径及最终放电集合，避免用写回后的电离状态重新计算阻力。中英文 GuideME 已更新选路规则和 T4 布局。
- 模拟器验证了 0～2 次转向的 8 格弧各耗 8 点、两条 12 格等阻弧在余能 23 时整组熄弧，以及 T4 起弧后按 4、4、12 格加工并沿原入射轴成型。
- Minecraft 1.21.1 / NeoForge 21.1.220。电弧单测 38 项通过，电弧 GameTest 9 项通过，包含世界内排程切换、镜面重载与受阻检查。

## 2026-12-24 · 放电器按到账量回充

- [供能规则](architecture/arc-processing-energy.zh-CN.md)采用单频道 ME 世界节点。每拍先放电，再按空位、速率和可支付点数回充。默认每点消耗 1,000 FE，每单位极高压闪电提供 12 点额度。配置项为 `fePerArcEnergy` 和 `arcEnergyPerEhvLightning`。
- 外部 FE 进入本机缓存。应用通量可用时只从 ME 库存补齐缺口，模拟提取后再按到账 FE 计算需要提取的整单位闪电。只扣最终补入的点数。移除静电回充和放电器落雷监听。
- [供能 GameTest](../src/jdb/java/com/moakiee/ae2lt/arc/ArcEnergyGameTests.java)使用真实玻璃线缆、驱动器和存储元件。两台放电器与驱动器共占三个频道。两台设备争用最后一单位闪电时总共回充 12 点。模拟库存与实际到账不一致时，已到账的 3,500 FE 留在缓存。
- 实际卸载区块并从磁盘重载，保留 4 点电弧能、500 FE 和 8 点闪电额度。再次回充及断线使用本机余额后，累计三次各补 4 点只取一单位闪电。重接线缆后从空累计充至 80 点，合计消耗 80,000 FE 和 7 单位闪电，剩 4 点额度。
- 运行 `./gradlew runArcGameTestServer -Pae2ltArcTestsOnly=true`，再追加 `-Pae2ltArcWithoutAppFlux=true` 复测。AE2 19.2.17 搭配应用通量 1.21-2.1.4 和移除应用通量两组均通过 14 项。

## 2026-12-24 · 偏转器指示、光路诊断与供能界面

- 偏转器随全局拍位亮灭。即使上游改向或没有正极发射，也能从亮灭判断本拍是否转向。射线探测直接读取镜面和排程。
- 分析仪按放电器位置保留本拍探测和选路结果。导电成品触发接线重算后，仍可查看放电前的阻力和冷格数。每条电路最多同步 64 条路径，HUD 优先列出已放电路径，最多显示两条。未放电支路显示零耗能。
- [光路快照测试](../src/test/java/com/moakiee/ae2lt/arc/world/ArcAnalyzerTraceTest.java)把唯一放电路径排在第 65 位，核对两次转向的方向、渲染拐点与费用。热路自锁判断取等阻齐射组中最长的路径，交换长短支路的遍历顺序不会改变提示。
- 放电器界面分开显示放电状态与回充缺料原因。玩家可同时查看峰值、上拍耗能和回充量、FE 缓存、极高压闪电余额以及 ME 在线状态。中英文 GuideME 补充接线、供能预算与故障排查。
- 世界和模拟器的 32 步探测上限包含接收电极。边界测试在第 32 步到达负极，路径费用为 31 点。分析仪和指南已区分探测步数与计费弧长。

### 回归记录

- Minecraft 1.21.1、NeoForge 21.1.220、AE2 19.2.17。运行 `./gradlew test jar`，2,026 项通过，5 项按环境条件跳过。补充第 32 步断言后运行 `./gradlew test --tests "com.moakiee.ae2lt.arc.*" jar`，电弧测试 41 项全部通过。
- 增加空闲偏转器亮灭用例后，有、无应用通量两组电弧 GameTest 各通过 15 项。无应用通量组使用独立的 `build/arc-gametest-no-appflux` 目录，避免读入另一组存档中的 FE 存储元件。
- 运行 `./gradlew -I scripts/lightning-collector-test.init.gradle runGameTestServer`，闪电收集器 10 项通过。
