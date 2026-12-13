# 天枢 CPU 调度与推送性能优化设计

## 目标与范围

本文档针对天枢超算 CPU（`TimeWheelCraftingCpuPool` + `Ae2LtTimeWheelCraftingCpuLogic`）下单后的运行期调度与推送热路径，在不降低有效合成吞吐、不破坏 AE2 / 闭环种子 / 过载模糊输出 / 输入分配器语义的前提下，降低服务器主线程 CPU 耗时（MSPT）与 GC 压力。

- **作用范围**：仅限 AE2LT 侧 `crafting.timewheel` 包内调度与推送逻辑，不修改 Thunderbolt 核心源码或原版 AE2 `CraftingCpuLogic`。
- **非目标**：
  - 不改变规划阶段（Planner）与 `ICraftingPlan` 结构。
  - 不放宽 `ExecutionInputAllocator`、闭环种子账本（`LoopSeedLedgerBook`）或 `OverloadCpuStateManager` 的安全不变量。
  - 普通 `PatternProviderLogic` 的自适应倍增见 [normal-provider-adaptive-batch.md](normal-provider-adaptive-batch.md)；底层探测算法升级见 [adaptive-probing.md](adaptive-probing.md)。

---

## 当前调度链路与瓶颈定位

每 tick 由 AE2 `CraftingService` 经 Thunderbolt 触发 `TimeWheelCraftingCpuPool.tickCraftingLogic`：

```text
TimeWheelCraftingCpuPool.tickCraftingLogicGuarded
  └─ ProductiveDispatchScheduler.run(budget <= 16384, quantum = 32)
       ├─ Discovery: 每个虚拟 CPU 试探 allowance = 1
       └─ Round-Robin: 活跃虚拟 CPU 按 quantum = 32 反复回访
            └─ Ae2LtTimeWheelCraftingCpuLogic.tickCraftingLogicGuarded
                 ├─ 每轮重跑：resolvePendingLoad / flushDirect / flushRequester / flushRetained / recoverTerminal
                 └─ executeCraftingBudgeted
                      ├─ pollDueTask (当前槽双遍历线扫)
                      ├─ new CraftingDispatch
                      ├─ L1 pushFastPathForTask
                      ├─ L2 runBatchForTask -> BatchExecutor.runBatchOnly
                      ├─ L3 pushBulkForTask (一次性大额提取 -> 逐份 clone/push/扣电 -> 剩余回灌)
                      └─ L4 pushOnePattern
```

当前实现存在 6 个明确的性能瓶颈：

1. **固定 `quantum = 32` 导致高算力单/少作业频繁重入**：`ComputeTier.OVERLOAD` / `MULTIDIMENSIONAL` 的 `dispatchCap` 为 `16,384`，而 `TimeWheelCraftingCpuPool.PRODUCTIVE_DISPATCH_QUANTUM = 32`。池内只有 1 个活跃虚拟 CPU 时，单 tick 仍被切成最多 `512` 次回访；每次回访重复进入 `tickCraftingLogicGuarded`，重跑前置交付维护、状态通知批处理开关（`beginStatusChangeBatch` / `endStatusChangeBatch`）以及 `bulkExtract` / 供应器扫描。
2. **`pollDueTask` 双遍历线扫与 `unscheduleTask` 全轮扫描**：`pollDueTask` 对 `taskWheel[wheelCursor]` 先扫一遍找优先级最高/偏好任务，再扫一遍 `iterator.remove()`；且 `scheduleTask(..., 0)` 用 `addLast` 放队尾，导致 `preferredTask` 也被迫次次全槽扫描。大合成树同时到期 $B$ 个任务时，单 tick 退化为 $O(M \cdot B)$。`unscheduleTask` 在唤醒时扫全 64 个槽位。
3. **`pushBulkForTask` 过度提取 + `reinject` 触发惊群唤醒**：`pushBulkForTask` 按 `min(task.value, maxCopies)` 一次性从 CPU 库存提取原料；当普通供应器实际已满（`isBusy() == false` 但 `pushPattern` 拒收）或仅接少量份数时，`finally` 中 `TimeWheelInputExtractor.reinject` 会将大量未推送原料插回 `inventory`。该 `insert` 触发 `onInventoryChange -> wakeSchedulerForReturnedInput`，把同原料族下所有已停泊（parked）的缺料任务全部误唤醒、拆槽、重算 `materialReadiness.missing` 再重新停泊，同时频繁失效 `familyStock` 与 `ExecutionInputAllocator` 缓存。
4. **`pushBulkForTask` 逐份冗余计算与短命对象分配**：
   - 每次 `pushPattern` 成功都调用 `energyService.extractAEPower(powerOne, MODULATE)` 和 `TimeWheelInputExtractor.markDispatched(result, 1)`。
   - `TimeWheelInputExtractor.bulkExtract` 为 `pushBulkForTask` 构建并维护 `result.scaledInputs`，但普通推送路径只使用 `cloneSingleCopy`，从不读取 `scaledInputs`。
   - 高吞吐下逐份 `cloneSingleCopy` 经两层 `KeyCounter` 迭代构造新 `KeyCounter[]`，产生大量短命对象。
5. **满载/阻塞供应器固定 1-tick 空转轮询**：供应器全忙或下游库存已满时，`pushBulkForTask` 与 `pushOnePattern` 固定按 `delay = 1` 重新入轮。对于慢速加工或满载机器，每 tick 都会拉起任务并对相邻机器触发真实的 `BlockCapability` / `IItemHandler.insertItem(SIMULATE)` 探测。
6. **跨 tick 重复探查 `BatchExecutor` 与空轮询分配 `CraftingDispatch`**：`nonBatchTasksThisTick` 每 tick 清空，纯普通供应器任务每 tick 首次访问仍要进入 `BatchExecutor.runBatchOnly` 扫描全部候选；`executeCraftingBudgeted` 每次循环无论是否涉及 `DeferredCraftingProvider` 都实例化 `CraftingDispatch` 及闭包。

---

## 优化方案设计

### 一、池级调度：拆分每 Tick 维护与自适应 Quantum

涉及类：`TimeWheelCraftingCpuPool`、`ProductiveDispatchScheduler`、`Ae2LtTimeWheelCraftingCpuLogic`

1. **单候选直通 + 自适应 Quantum**：
   - 在 `ProductiveDispatchScheduler.run` 中：
     - Discovery 阶段保持不变（每个虚拟 CPU 至多拿 1 次成功分发并触发维护），保证新任务与低负载任务不饿死。
     - Round-Robin 阶段：
       - 若 `productive.size() == 1`，直接令 `allowance = remaining`，一次打满该虚拟 CPU 的有效预算，消除 512 次切片重入。
       - 若 `productive.size() > 1`，令 `allowance = Math.clamp(remaining / productive.size(), BASE_QUANTUM, MAX_QUANTUM)`（建议 `BASE_QUANTUM = 32`、`MAX_QUANTUM = 512`），在多作业公平性与低重入开销间取得平衡。
   - 保留 `TimeWheelCraftingCpuPool.rotateSchedulingOrder()` 与 `remainingCopies` 逐虚拟 CPU 限额语义不变。
2. **拆离每 Tick 一次性维护**：
   - 在 `Ae2LtTimeWheelCraftingCpuLogic` 区分两个阶段：
     - `beginPhysicalSchedulingTick(long now)`（同一 `now` 仅执行一次）：`resolvePendingLoad()`、`flushDirectOutputRemainders()`、`flushPendingRequesterOutputs()`、`flushUnusedRetainedFinalOutputs()`、`recoverTerminalFinalOutputFromInventory()`、重置 tick 局部状态、执行 `prepareScheduler()` 推进时间轮。
     - `dispatchPhysicalQuantum(...)`（同 tick 内可被池多次回访）：直接检查作业存活/未挂起/未完成，进入 `executeCraftingBudgeted`。
     - `finishPhysicalSchedulingTick()`：统一做 `carryOverDueTasks()`、`endStatusChangeBatch()`（把整个物理 tick 的状态变化通知合并到 tick 末尾刷一次，而非每次 quantum 刷一次）。
   - 若某次分发通过同步回调（如 `DeferredCraftingProvider` 或 `requester`）导致 `job` 状态变更或取消，在 `dispatchPhysicalQuantum` 入口保留轻量状态守卫与终态检查。

### 二、时间轮任务选取与取消：$O(B) \to O(1)$

涉及类：`Ae2LtTimeWheelCraftingCpuLogic`

1. **普通任务 $O(1)$ 快路径 + 优先任务分离**：
   - 作业加载/提交时统计当前是否包含 `IPrioritizedCraftingTask`（即 `prioritizedTaskCount > 0`）。
   - **当 `prioritizedTaskCount == 0`（绝大多数普通订单）**：
     - 所有任务 `CraftingTaskPriorities.compare` 均为 0，只需维护 `preferredTask`（若它位于当前到期槽，优先直接返回）+ `taskWheel[wheelCursor].pollFirst()`，完全消除双遍历线扫。
     - 当 `scheduleTask(details, 0)` 重新入当前槽且 `details == preferredTask` 时直接 `addFirst(details)`，否则 `addLast(details)`。
   - **当 `prioritizedTaskCount > 0`（含闭环/显式优先级任务）**：
     - 当前槽到期集合改用按 `CraftingTaskPriorities` 排序的 `PriorityQueue<IPatternDetails>`（或仅对 `wheelCursor` 槽在推进时懒迁移入堆），使 `pollDueTask` 降为 $O(\log B)$。
2. **`unscheduleTask` 槽位索引与惰性失效**：
   - 将 `queuedTasks` 改为记录任务所在槽与代际号（`IdentityHashMap<IPatternDetails, QueueTicket>` 或紧凑 `int` 编码），`unscheduleTask` 仅递增/移除票据，出队时 $O(1)$ 跳过过期项，彻底消除全 64 槽及单槽线性扫描删除。

### 三、抑制 `reinject` 误唤醒与预取窗口控制

涉及类：`Ae2LtTimeWheelCraftingCpuLogic`、`TimeWheelInputExtractor`

1. **回滚期间抑制误唤醒**：
   - 在 `Ae2LtTimeWheelCraftingCpuLogic` 增加 `private boolean suppressingRollbackWake;`：
     - `bulkExtract` 失败回滚、`pushBulkForTask` / `pushFastPathForTask` / `pushOnePattern` 推送未完成后的 `reinject` 均在 `suppressingRollbackWake = true` 作用域内执行。
     - `onInventoryChange(what)` 仍照常失效 `materialReadiness.familyStock` 与通知 `job.inputAllocator.onInventoryChange(what)`、`postChange(what)`（保证库存与分配器一致性），但当 `suppressingRollbackWake == true` 时**不调用 `wakeSchedulerForReturnedInput(what)`**。
   - 正确性依据：一次提取 + 回滚结束后，每个 key 的净变化 $\Delta \le 0$；此前因现货不足而停泊的任务不可能因库存减少或不变而变为齐料，因此跳过唤醒不会造成漏唤醒或死锁。
2. **普通推送的平滑预取上限（仅作用于 `pushBulkForTask`）**：
   - 为每个 `TaskProgress` 增加 `int ordinaryBulkCap`（初始建议 `64`）：
     - 若本次抽取量全部推完（`dispatched == actual` 且仍有预算），下一次加倍（`min(maxCopies, ordinaryBulkCap * 2)`）且本 tick `delay = 0` 继续推。
     - 若本次只推了一小部分或 0 份（`dispatched < actual`），收缩为 `Math.max(1, dispatched * 2)`。
   - 避免面对满载或慢速普通供应器时每 tick 抽数千份再回灌数千份。

### 四、`pushBulkForTask` 热路径减负与轻量化提取

涉及类：`Ae2LtTimeWheelCraftingCpuLogic`、`TimeWheelInputExtractor`

1. **批量化能量扣减与记账**：
   - `pushBulkForTask` 在 `while` 循环内仅累计 `dispatched`，不再逐份调用 `energyService.extractAEPower(powerOne, MODULATE)` 和 `markDispatched(result, 1)`。
   - 在循环退出后的 `finally` 中（`if (dispatched > 0)`），一次执行 `energyService.extractAEPower(powerOne * dispatched, MODULATE)` 与 `markDispatched(result, dispatched)`。
2. **按需构造 `scaledInputs` 与扁平模板克隆**：
   - 为 `TimeWheelInputExtractor.bulkExtract` 增加布尔参数 `buildScaledInputs`（`pushBulkForTask` 和 `pushFastPathForTask` 传 `false`，仅需要向 Thunderbolt `BatchExecutor` 导出 `BulkResult` 时传 `true`）。
   - 在 `BulkResult` 内预生成扁平单份数组（`int[] slotIndices, AEKey[] keys, long[] amounts`），`cloneSingleCopy` 直接按数组填 `KeyCounter[]`，避免逐槽嵌套迭代 `KeyCounter`。

### 五、满载/拒收任务的有界指数退避与回料早唤醒

涉及类：`Ae2LtTimeWheelCraftingCpuLogic`

1. **退避状态**：
   - 在 `TaskProgress` 上维护 `byte busyBackoffTicks`（序列 `0 -> 1 -> 2 -> 4 -> 8`，上限 `MAX_BUSY_BACKOFF_TICKS = 8`）。
   - 仅对**供应器全忙或全部拒收**（`RETRY_SOON`、`pushBulkForTask` 的 `dispatched == 0` 且非缺电、以及 `runBatchForTask` 推进 0 份进入忙等待）递增退避并作为 `delayTicks`；缺料仍走 `tasksParkedByMissingKey`，缺电仍走 `RETRY_DELAY_TICKS = 4`。
2. **保证零吞吐损失的重置与早唤醒规则**：
   - **任意成功立刻清零**：只要该任务在任一路径成功推送 $\ge 1$ 份，`busyBackoffTicks = 0`。
   - **产物回流早唤醒**：作业初始化时构建 `outputPrimary -> Set<IPatternDetails>` 索引。当 `insert()` 收到产物 `what` 并实际扣减 `waitingFor` 时，将产出该 key 且 `busyBackoffTicks > 0` 的任务清零退避并拉回当前槽。
   - **低延迟兜底**：退避上限封顶 8 tick（0.4s）。
3. **Discovery 阶段 Probe 预算收敛**：
   - Discovery 阶段（`maxOps == 1`）将 `probeBudget` 收敛为 `Math.min(Math.max(dueCount, 64), 256)`，避免数十个全阻塞大单在 Discovery 阶段每 tick 合计空探数万次。

### 六、跨 Tick 缓存非批量任务 + 复用 `CraftingDispatch`

涉及类：`Ae2LtTimeWheelCraftingCpuLogic`、`TimeWheelCraftingCpuPool`

1. **绑定 `providerRevision` 与本地开关代际的跨 Tick `nonBatchTasks` 缓存**：
   - 记录 `cachedProviderRevision`（来自 `CraftingProviderRevision.thunderbolt$getCraftingProviderRevision()`）与 `cachedPoolAdapterEpoch`（来自天枢控制器切换自适应倍增开关时自增的代际号）。
   - 仅当 `providerRevision` 变化、`adapterEpoch` 变化、或作业切换时清空 `nonBatchTasks`。
   - **兼容兜底**：若某任务候选供应器集合中存在 `OverloadedPatternProviderLogic`（其 `adaptiveBatchEnabled` 支持单方块动态切换），该任务不进跨 tick 缓存，或由 `OverloadedPatternProviderBlockEntity.setAdaptiveBatchEnabled` 触发修订通知。
2. **惰性激活 `CraftingDispatch`**：
   - 仅在遇到 `DeferredCraftingProvider` 或 `runBatchForTask` 实际访问 `deferredOutputSink()` 时激活延迟输出缓冲，避免普通循环每轮分配 `CraftingDispatch` 与捕获 lambda。

---

## 与其他子系统的交互边界

- **闭环与种子保护**：`prioritizedTaskCount > 0` 时保留 `CraftingTaskPriorities` 严格排序与非 `preferredTask` 轮转规则，不破坏同 order 闭环拆分子任务的公平分配。
- **输入分配器（`ExecutionInputAllocator`）**：抑制 `reinject` 误唤醒时**不抑制** `inputAllocator.onInventoryChange`，增量图始终反映真实库存。
- **天枢自适应倍增开关**：控制器切换普通供应器自适应倍增开关时递增 `adapterEpoch`，触发第六节 `nonBatchTasks` 缓存失效，下一 tick 立即切路径。

---

## 验收与压测计划

### 单元测试（JUnit）
1. **调度公平性与吞吐守恒**：单活跃 CPU 在高预算（16,384）下验证 1 次直通完成全部预算；多活跃 CPU 验证总消耗不超过池预算且无饥饿。
2. **`pollDueTask` / 惰性取消等价性**：对比普通任务 FIFO + `preferredTask`、闭环优先级任务、唤醒取消重排与原行为完全等价。
3. **`reinject` 抑制误唤醒**：构造共享原料 + 满载供应器 + 停泊缺料任务，验证 `pushBulkForTask` 拒收回灌期间不触发停泊任务唤醒，且外部真实 `insert` 到货时立即唤醒。
4. **有界退避与早唤醒**：验证连续拒收按 `1 -> 2 -> 4 -> 8` 退避，任意成功推送或对应产物 `insert` 回流后立即归零并在下一拍恢复。
5. **批量扣电一致性**：验证正常推进、能量上限截断、推送中途抛异常三种场景下总扣电量与已成功推送份数精确一致。

### GameTest / 服务端基准压测
对比优化前后的 MSPT、Young GC 分配率与端到端完成 tick 数，覆盖 4 类典型场景：
1. **高算力单大单 + 普通供应器阵列**（验证量子直通 + `pushBulkForTask` 减负）。
2. **多虚拟 CPU（32~64 并发）且多数阻塞在慢速机器**（验证退避 + Discovery 探测收敛）。
3. **复杂合成树（500+ 子任务）含共享原料与停泊任务**（验证 $O(1)$ `pollDueTask` 与抑制回灌惊群）。
4. **闭环自动合成 + 过载模糊输出回归测试**（验证零功能回归）。

---

## 落地状态与实现取舍（Phase 2 已完成）

- **已落地文件**：
  - `ProductiveDispatchScheduler.java`：新增 `runAdaptive(total, baseQuantum, maxQuantum, candidates, worker)`（单活跃候选直接吃满剩余预算，多活跃候选按 `clamp(remaining / activeCount, 32, 512)` 公平分配）；保留旧 4 参数 `run(...)` 以保持既有固定 quantum 单测契约。
  - `TimeWheelCraftingCpuPool.java`：切换至 `ProductiveDispatchScheduler.runAdaptive`（`32..512`），消除每 tick 冗余 `List.copyOf(activeCpus.values())`，并预留 `adapterEpoch` / `bumpAdapterEpoch()` 供 Phase 3 开关热切换使用。
  - `Ae2LtTimeWheelCraftingCpuLogic.java`：
    1. 拆离 `beginPhysicalSchedulingTick(now)` 与 `dispatchPhysicalQuantum(...)`，每 tick 仅执行一次前置交付维护与 `prepareScheduler`，并将 `beginStatusChangeBatch`/`endStatusChangeBatch` 合并到整个物理 tick 末尾；
    2. `TaskProgress` 内联 `queueSlot` 实现 $O(1)$ 惰性 `unscheduleTask`，普通订单 `pollDueTask` 降至 $O(1)$ + `preferredTask` 直取，含 `IPrioritizedCraftingTask` 订单使用当前槽懒迁移 `PriorityQueue` 降至 $O(\log B)$；
    3. 新增 `suppressingRollbackWake` 作用域，包裹 `pushBulkForTask` / `pushFastPathForTask` / `pushOnePattern` 的提取回滚与 `reinject`，彻底消除回灌误唤醒，同时保留 `materialReadiness` 与 `inputAllocator` 实时同步；新增 `ordinaryBulkCap`（初始 64）平滑预取窗口；
    4. `pushBulkForTask` 将能量 `MODULATE` 扣减、记账与产物注册合并至 `finally` 一次完成（确保正常/截断/中途抛异常下能量与库存 100% 守恒）；
    5. 新增 `busyBackoffTicks`（`1 -> 2 -> 4 -> 8`）有界指数退避、`tasksByOutputPrimary` 产物回流早唤醒，以及 Discovery 阶段（`maxOps == 1`）`probeBudget` 收敛至 `[64, 256]`；
    6. 新增跨 tick `nonBatchTasks` 缓存，同时绑定 `CraftingProviderRevision`、池级 `adapterEpoch` 与 `OverloadedPatternProviderLogic.adaptiveBatchToggleEpoch()`（在 `OverloadedPatternProviderBlockEntity.setAdaptiveBatchEnabled` 递增，零热路径开销感知过载供应器动态切换）；**严格按 `BatchRunResult.sawBatchProvider()` 拆分**：仅当 `!result.sawBatchProvider()` 时写入跨 tick `nonBatchTasks`，而当 `result.sawBatchProvider() && !result.shouldRetryBatchThisTick()`（本 tick 批量供应器已推满/暂忙）时仅写入每 tick 局部 `batchExhaustedThisTick`，避免次 tick 退回单份推送；`CraftingDispatch` 改为按需惰性激活。
  - `TimeWheelInputExtractor.java`：`bulkExtract` 新增 `buildScaledInputs` 开关（普通与快路径传 `false` 跳过冗余 `scaledInputs` 构造）；`BulkResult` 预展扁平数组 `flatSingle*` / `flatScalable*` / `flatShared*`，`cloneSingleCopy`、`reinject`、`markDispatched` 消除两层 `KeyCounter` 迭代。
  - 测试：`ProductiveDispatchSchedulerTest` 新增 3 条 `runAdaptive` 用例；新增 `TimeWheelSchedulerOptimizationTest` 验证 1→2→4→8 退避、产物回流早唤醒、回灌抑制 vs 真实到货唤醒、优先任务顺序与惰性取消、`adapterEpoch` 缓存失效。
- **实测对照**：详见 [benchmarks.md](benchmarks.md#phase-2-天枢-cpu-调度性能优化实测对照)。
