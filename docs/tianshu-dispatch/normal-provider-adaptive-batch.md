# 天枢 CPU 普通样板供应器自适应倍增设计

## 目标与约束

本功能在**天枢超算 CPU** 调度普通样板供应器（原版 AE2 `PatternProviderLogic` 及其受支持常规子类）执行外部容器型处理样板时，提供可选的**自适应倍增（Adaptive Batch）**能力：将逐份 `pushPattern` 合并为按目标机器容量自适应探测的批量插入，减少供应器调用次数与主线程开销。

核心约束：
1. **仅限天枢 CPU 生效**：不向 Thunderbolt 全局注册表 `BatchProviderAdapters` 写入该适配器，不影响原版 AE2 CPU、AdvancedAE CPU 或 NeoECO CPU。
2. **开关位于天枢超算控制器 GUI 左上角**：挂在天枢控制器左侧工具栏（`SideButtonBar`），按单个天枢超算控制器实例独立存储与生效，默认关闭（兼容既有存档与玩家预期）。
3. **过载样板供应器由自身开关独立控制**：`OverloadedPatternProviderLogic`（含扩展过载样板供应器）继续完全遵循其自身的 `adaptiveBatchEnabled` 开关，不受天枢控制器开关影响。
4. **底层探测依赖**：本功能复用 `ProviderTarget` + `AE2NativeMachineAdapter`；建议配合 [adaptive-probing.md](adaptive-probing.md) 中的探测升级（`maxFitHint`、单原料一步直达、满载不抹历史与触顶抑制）落地，避免普通供应器满载时产生折半探测风暴。

---

## 为什么不在 CPU 侧直接倍增 `pushPattern`

AE2 `ICraftingProvider.pushPattern(IPatternDetails, KeyCounter[])` 的协议语义是严格单份：
- `ICraftingMachine`（分子装配室等）与第三方自定义 `ICraftingProvider` 按单次调用执行 1 份配方，直接传入缩放后的 `KeyCounter[]` 会造成吞料或卡单。
- 原版 `PatternProviderLogic.pushPattern` 在部分原料可插入时就会接收整份并把剩余压入 `sendList` 导致供应器 `isBusy()` 锁死，无法支撑“满载即干净拒收并回退”的自适应探测。

因此正确做法是：**在天枢 CPU 的批量分发阶段，通过局部 `BatchProviderAdapter` 接管符合安全条件的普通 `PatternProviderLogic`**，复用 AE2LT 的 `ProviderTarget` + `AE2NativeMachineAdapter` + `ProviderNormalDispatch` 原子批量插入引擎。

---

## 架构设计

### 一、Thunderbolt 局部适配器解析规则与组合包装

核实 Thunderbolt `BatchProviderResolutionCache.resolve(provider, details, jobView, localAdapter)` 的实现：
1. 若 `provider instanceof IBatchCraftingProvider`，最先直接返回该原生实现——因此 **`OverloadedPatternProviderLogic`、`MatrixPatternStorageBlockEntity` 等原生批量供应器天然绕过局部适配器**，其自身开关与逻辑 100% 不受干扰。
2. 若 `localAdapter != null`，Thunderbolt 会**跳过**全局 `BatchProviderAdapters.entries()`，仅调用 `localAdapter`。

据此，当且仅当控制器开启自适应倍增时，天枢 CPU 向 `BatchExecutor.runBatchOnly(..., localAdapter)` 传入一个**组合适配器 `TianshuCompositeBatchProviderAdapter`**，内部解析顺序为：

```text
provider (已由 Thunderbolt 排除 IBatchCraftingProvider 原生实现)
  ├─ 1. 先按优先级遍历 Thunderbolt 全局 BatchProviderAdapters.entries()
  │      (MMCR / ExtendedAE Plus / Useless / NeoEco 等保持原最高优先级与缓存语义)
  └─ 2. 全局适配器全部返回 null 时，尝试 TianshuNormalProviderBatchResolver
         (满足全部安全边界条件，返回绑定该 PatternProviderLogic 的自适应批量 Endpoint)
```

- 控制器开关**关闭**时，天枢 CPU 直接传 `null`，走 Thunderbolt 原生快路径，零额外开销。
- `TianshuCompositeBatchProviderAdapter` 实现 `BatchProviderAdapter`（不直接对外宣称跨 tick 缓存，避免覆盖内部非 `BatchProviderResolver` 全局适配器的语义），内部参照 `BigProviderDispatcher.resolve` 维护各 `BatchProviderResolver` 自己的每 tick / 跨 tick 缓存及 `beginDispatchTick(tick)` 调用。

### 二、普通供应器适配边界与资格判定

`TianshuNormalProviderBatchResolver` 宁可保守退回单推，绝不破坏第三方供应器语义：

1. **供应器类与宿主过滤**：
   - 必须是 `PatternProviderLogic` 且满足 `PatternProviderLogicAccessor`；
   - 显式排除 `OverloadedPatternProviderLogic`；
   - **严格类检查（防止绕过自定义 `pushPattern`）**：
     - 默认允许精确类 `provider.getClass() == PatternProviderLogic.class`（覆盖原版 AE2 方块/面板样板供应器，以及直接复用原版 `PatternProviderLogic` 实例的附属供应器）；
     - 若需覆盖 ExtendedAE / AdvancedAE 等常见供应器子类，在编码时核实其 `pushPattern` 是否无自定义副作用后再列入显式白名单；未知重写 `pushPattern` 的第三方子类一律跳过。
   - 宿主必须位于有效 `ServerLevel` 且拥有有效 `BlockPos`（方块实体与线缆面板均通过 `host.getBlockEntity()` 取位置与世界）。
2. **样板与目标过滤**：
   - `details != null && details.supportsPushInputsToExternalInventory()`；
   - 排除 `AdvancedAECompat.isDirectional(details)` 方向性样板；
   - 排除 `OverloadedProviderOnlyPatternDetails` 与需要实际种子追踪的 `ExecuteLoopPattern`；
   - 目标面若是 `ICraftingMachine`（如分子装配室），`ProviderTarget.supportsBatch` 为 `false`，不走多份倍增。
3. **供应器运行状态与模式守卫**：
   - `sendList` 非空、网格节点未激活、`isBusy()`、或 `getCraftingLockedReason() != LockCraftingMode.NONE` 时：`getBatchCapacity` 返回 `0L`。
   - **锁合成模式（`LockCraftingMode`）**：`logic.getConfigManager().getSetting(Settings.LOCK_CRAFTING_MODE) != LockCraftingMode.NONE` 时禁用多份倍增（退回原版单推，保留“发 1 份即上锁等解锁”的原语义）。
   - **阻挡模式（`BlockingMode`）**：`logic.isBlocking()` 为 `true` 时默认禁用多份倍增（退回原版单推），避免改变玩家用阻挡模式控单份的预期。
4. **单份小容量机器兜底兼容与多原料溢出止血**：
   - 自适应批量使用 `PatternInputAcceptance.COMPLETE_BATCH`（全原料 `SIMULATE >= scaled` 才插入，杜绝污染 `sendList`）。
   - **极小缓冲区单份必退原版**：若目标非满但连 1 份都无法一次性 `COMPLETE_BATCH` 塞入（典型如单份配方需 128 个圆石而机器单格上限 64，表现为 `0 < simulated < amounts[i]`），`Endpoint.pushBatch` 不得仅返回 `maxCraft` 让 `BatchExecutor` 拉黑该供应器，而应**直接委托一次原版 `logic.pushPattern(pattern, oneCopyTemplate)`（`VANILLA_SINGLE_COPY`）**，成功则返回 `maxCraft - 1`，确保原本原版能靠 `sendList` 慢喂跑通的配方 100% 不卡单。
   - **多原料溢出止血**：不在热路径额外枚举 `IItemHandler` 槽位；若因共享空格或模组容器 `SIMULATE` 偏差触发 `overflow`，由底层 `ProviderTarget` 立即强降 `rememberedChunk = 1` 并冷却扩探（详见 [adaptive-probing.md](adaptive-probing.md)）。

### 三、自适应倍增执行与状态生命周期

每个被适配的 `PatternProviderLogic` 对应一个轻量 `NormalProviderAdaptiveState`，由天枢局部适配器通过 `WeakIdentityMaps` 按 `PatternProviderLogic` 实例弱引用持有（不写入原版供应器 NBT，方块破坏或区块卸载后自动回收）：

- **内部成员**：
  - `ProviderNormalDispatch normalDispatch`：管理 6 个方向上的 `ProviderTarget` 与轮询游标 `cursor`；
  - 样板列表变更检测（记录上次 `accessor.getPatterns()` 内容或版本）：供应器增删样板时自动调用 `normalDispatch.patternsChanged()` 清理历史。
- **单次 `pushBatch(pattern, oneCopyTemplate, maxCraft)` 流程**：
  1. 复核 `sendList.isEmpty()`、`mainNode.isActive()`、`!isBlocking()`、`lockMode == NONE`、`getCraftingLockedReason() == NONE`。
  2. 通过 `accessor.invokeGetActiveSides()` 与 `normalDispatch.dispatchOrder(...)` 获取轮询方向顺序。
  3. 对每个方向解析 `ProviderTarget`，检查 `target.canAccept(level, pattern, actionSource)`；若所有目标 `supportsBatch == false`，返回 `maxCraft` 退回单推。
  4. 调用 `AE2NativeMachineAdapter.planOneCopy(pattern, oneCopyTemplate)` 预展单份外部输入。
  5. 调用 `normalDispatch.dispatchBatch(targets, maxCraft, ...)` 按目标数均分 `share`，对每个目标执行 `target.pushPattern(...)`（继承 `AE2LTCommonConfig.batchCopyLimitedBlocks` 单目标 1024 上限规则与 [adaptive-probing.md](adaptive-probing.md) 探测逻辑）：
     - `pushChunk` 经 `AE2NativeMachineAdapter.pushPlannedCopies(..., PatternInputAcceptance.COMPLETE_BATCH)` 原子校验与插入；
     - 若发生极端并发导致的少量溢出，写入 `accessor.invokeAddToSendList(...)` 并触发 `setSendDirection` + `invokeSendStacksOut()` 安全吐出；
     - 成功接收 $\ge 1$ 份后调用 `accessor.invokeOnPushPatternSuccess(pattern)` 并唤醒网格 tick（`grid.getTickManager().alertDevice(mainNode)`）。
  6. 返回 `remaining`，由 `BatchExecutor` 按实际 `accepted = maxCraft - remaining` 精确记账 `waitingFor`、任务计数与 AE 能量。
- **与 `TimeWheelJobIntegrations` 的一致性**：
  - 在 `TianshuCompositeBatchProviderAdapter` 判定前检查 `integrations.isAvailable(provider)`，避免把策略禁用的供应器纳入天枢批量派发。

### 四、与 `BigCraftingService`（多维主核大整数订单）的同步

`TianshuSupercomputerControllerBlockEntity` 同时持有 `cpuPool`（时间轮）和 `bigCrafting`（大整数精确订单），二者现已完全同步受控于同一控制器左上角开关：
- `TimeWheelCraftingCpuPool.normalProviderBatchEngine()` 在开关开启时返回当前控制器的 `NormalProviderAdaptiveBatchEngine` 实例，关闭时返回 `null`。
- `BigCraftingService.dispatchStreaming(...)` 每次派发时读取该引擎并传入 `BigProviderDispatcher.dispatch(...)`：
  - 解析优先级保持：`UselessBigIntegerCompat` / `NeoEcoBigIntegerCompat` → 原生 `IBatchCraftingProvider`（含过载样板供应器）→ Thunderbolt 全局 `BatchProviderAdapters.entries()` → `NormalProviderAdaptiveBatchEngine` 兜底。
  - `BigProviderDispatcher.adapters` 仅缓存全局 `BatchProviderResolver`，不缓存天枢兜底引擎，控制器开关热切换在下一 tick 即时生效。

---

## 天枢控制器左上角开关设计与数据流

### 1. 数据持有与持久化（`TianshuSupercomputerControllerBlockEntity`）

- 新增字段：
  - `private boolean adaptiveBatchNormalProviders = false;`（默认 `false`）
  - NBT 键：`private static final String TAG_ADAPTIVE_BATCH_NORMAL_PROVIDERS = "AdaptiveBatchNormalProviders";`
- 持久化：在 `saveAdditional` / `loadAdditional` 中读写该字段（与 `TAG_FAST_PLANNING`、`TAG_CPU_PRIORITY` 同级）。
- 切换与联动：
  - `public boolean isAdaptiveBatchNormalProvidersEnabled()`
  - `public void toggleAdaptiveBatchNormalProviders()`：翻转字段 -> 同步给 `cpuPool.setNormalProviderAdaptiveBatchEnabled(enabled)` -> 递增 `cpuPool` 的 `adapterEpoch`（使运行中作业的跨 tick `nonBatchTasks` 缓存立即失效，下一 tick 生效）-> `setChanged()`。
  - `loadAdditional` 与 `applyPendingProfile` 同步该开关到 `cpuPool`。

### 2. Menu 与服务端-客户端同步（`TianshuSupercomputerControllerMenu`）

- 新增 `private final DataSlot adaptiveBatchNormalProviders = DataSlot.standalone();`
- `writeExtraData` / `readExtraData` 尾部追加 `boolean` 读写；
- `syncFromHost()` 与 `addSlots()` 注册该 `DataSlot`；
- 暴露 `public boolean isAdaptiveBatchNormalProvidersEnabled()`。

### 3. 网络包动作（`TianshuControllerActionPacket`）

- `Action` 枚举新增 `TOGGLE_ADAPTIVE_BATCH_NORMAL_PROVIDERS`；
- `handleOnServer` 校验 token / 距离 / 菜单归属后调用 `controller.toggleAdaptiveBatchNormalProviders()`（成型前后均可预设/切换）。

### 4. 客户端左上角按钮（`TianshuSupercomputerControllerScreen`）

- 在 `init()` 中通过 `addToSideBar(...)`（`MultiblockControllerScreen` 的左上角 `SideButtonBar`）添加开关按钮：
  - 复用现有图标 `TextureToggleButton.ButtonType.ADAPTIVE_BATCH`（`adaptive_batch_off` / `adaptive_batch_on`）；
  - 点击发送 `sendAction(TianshuControllerActionPacket.Action.TOGGLE_ADAPTIVE_BATCH_NORMAL_PROVIDERS)`；
  - 在 `containerTick()` 中同步 `adaptiveBatchButton.setState(menu.isAdaptiveBatchNormalProvidersEnabled())`；
  - 开关态 Tooltip 清晰交代范围与边界：
    - 开：`普通供应器自适应倍增：开` + 灰字说明“仅对此天枢 CPU 推送的普通样板供应器生效；过载样板供应器仍由自身开关独立控制；锁合成/阻挡模式下自动退回单份”。
    - 关：`普通供应器自适应倍增：关` + 灰字说明“普通样板供应器按原版每次发送一份”。

---

## 变更文件清单（规划）

| 模块 | 文件 | 改动说明 |
|---|---|---|
| 适配器与状态 | 新增 `crafting/timewheel/TianshuNormalProviderBatchAdapter.java` | 组合全局 `BatchProviderAdapters` + 普通 `PatternProviderLogic` 自适应批量实现与弱引用状态 |
| 天枢 CPU 池 | `crafting/timewheel/TimeWheelCraftingCpuPool.java`、`TimeWheelCraftingCpuHost.java` | 持有开关状态、局部组合适配器实例与 `adapterEpoch` |
| 天枢 CPU 逻辑 | `crafting/timewheel/Ae2LtTimeWheelCraftingCpuLogic.java` | `runBatchForTask` 按开关传入局部适配器或 `null`；监听 `adapterEpoch` 失效非批量缓存 |
| 控制器实体 | `blockentity/TianshuSupercomputerControllerBlockEntity.java` | 新增字段、NBT 持久化、`toggleAdaptiveBatchNormalProviders()` |
| 菜单与网络 | `menu/TianshuSupercomputerControllerMenu.java`、`network/TianshuControllerActionPacket.java` | `DataSlot` 同步 + 切换 Action |
| 客户端界面 | `client/tianshu/TianshuSupercomputerControllerScreen.java` | 左上角 `SideButtonBar` 增加自适应倍增开关按钮与状态刷新 |
| 本地化 | `lang/zh_cn.json`、`lang/en_us.json` | 按钮标题与开关态提示文案 |

---

## 验收与回归矩阵

1. **CPU 隔离性**：同网络并存天枢 CPU 与原版 AE2 CPU，开启天枢控制器开关后，仅天枢 CPU 对原版样板供应器走自适应倍增，原版 AE2 CPU 仍走单份 `pushPattern`；两个天枢控制器一开一关互不串扰。
2. **过载供应器独立控制**：
   - 天枢开关**开** + 过载供应器自身开关**关** → 该过载供应器仍按单份推送；
   - 天枢开关**关** + 过载供应器自身开关**开** → 该过载供应器仍按自身开关批量推送。
3. **全局适配器优先级**：开启天枢开关时，MMCR / ExtendedAE Plus / Useless / NeoEco 等全局已适配供应器仍优先命中其专用适配器。
4. **安全边界**：分子装配室（`ICraftingMachine`）、开启 `LockCraftingMode`、开启 `BlockingMode` 的原版供应器均自动退回单份；目标箱子容量不足时原子 `SIMULATE` 干净拒绝，不污染 `sendList`；极小缓冲区单份兜底不卡单。
5. **UI / 持久化 / 运行中热切换**：点击控制器左上角开关状态同步正确、重进存档保留 NBT，订单运行中反复切换开关下一 tick 生效且不丢料、不卡单。

---

## 落地状态与实现取舍（Phase 3 已完成）

- **已落地文件**：
  - `src/main/java/com/moakiee/ae2lt/logic/provider/NormalProviderAdaptiveBatchEngine.java`：封装普通 `PatternProviderLogic` 的严格资格过滤（精确类 `PatternProviderLogic.class`、排除 `OverloadedPatternProviderLogic`、阻挡/锁合成模式直接返回 `null` 退回单推、非外部库存/方向性/过载专属/`ExecuteLoopPattern` 跳过）、`WeakIdentityMaps.weakKeys()` 弱引用状态与样板变更指纹检测、复用 Phase 1 `ProviderTarget` 探测（单原料直达 / `maxFitHint` / 触顶抑制 / 多原料溢出强降回 `1`），并落实极小缓冲区单份必退原版 `logic.pushPattern` 兜底。
  - `src/main/java/com/moakiee/ae2lt/crafting/timewheel/TianshuNormalProviderBatchAdapter.java`：天枢局部组合适配器（绝不注册进全局 `BatchProviderAdapters`），按“原生 `IBatchCraftingProvider` → 全局 `BatchProviderAdapters.entries()` → `NormalProviderAdaptiveBatchEngine`”顺序解析，并注入 `integrations::isAvailable` 过滤器。
  - `TimeWheelCraftingCpuPool.java` & `Ae2LtTimeWheelCraftingCpuLogic.java`：池级持有 `normalProviderAdaptiveBatchEnabled`（默认 `false`）与惰性局部适配器，开关关闭传 `null` 零开销，切换时递增 `adapterEpoch` 立即失效跨 tick `nonBatchTasks` 缓存。
  - `TianshuSupercomputerControllerBlockEntity.java` / `TianshuSupercomputerControllerMenu.java` / `TianshuControllerActionPacket.java` / `TianshuSupercomputerControllerScreen.java` / `zh_cn.json` / `en_us.json`：落地控制器 NBT `AdaptiveBatchNormalProviders` 持久化、Menu `DataSlot` 同步、`TOGGLE_ADAPTIVE_BATCH_NORMAL_PROVIDERS` 网络包、控制器 GUI 左上角 `SideButtonBar` 按钮（复用 `TextureToggleButton.ButtonType.ADAPTIVE_BATCH`）与中英文双态 Tooltip。
  - `BigCraftingService.java` / `BigProviderDispatcher.java`：多维主核大整数订单同步读取 `TimeWheelCraftingCpuPool.normalProviderBatchEngine()` 作为普通供应器兜底适配，不入 `adapters` 缓存，热切换即时生效，并保留原生 `IBatchCraftingProvider` / `NeoEcoBigIntegerCompat` / `UselessBigIntegerCompat` / 全局 `BatchProviderAdapters` 的更高优先级。
  - 兼容修复：`AdvancedAECompat.isLoaded()` 补充 `ModList.get() == null` 防御，避免无 FML 单测触发 NPE。
- **关键实现核实**：
  - 原版 `PatternProviderLogic.pushPattern` 不额外扣除供应器侧传输 AE，能量由 CPU 侧 Thunderbolt `BatchExecutor`（时间轮）或 `BigProviderDispatcher`（大整数订单）按实际 `accepted` 统一扣除，因此 `NormalProviderAdaptiveBatchEngine` 绝不重复调用 `PowerCostUtil.consumeRaw`，保证能量 100% 守恒。
- **验证覆盖**：
  - L1 单元测试：`TianshuNormalProviderBatchFilterTest`（7 项全绿）
  - L3 真实世界 GameTest：`TianshuDispatchOptimizationGameTests`（7 项全绿，含 `bigCraftingServiceSyncsWithTianshuToggleAndSurvivesHotSwitch`）与 `bigint-gametest`（24 项全绿，含 `BigMixedProviderGameTests.tianshuAdaptiveBatchEngineAppliesOnlyWhenPassedAndRespectsSafetyBoundaries`），详见 [benchmarks.md](benchmarks.md#phase-3-普通供应器自适应倍增与左上角开关实测验收)。
