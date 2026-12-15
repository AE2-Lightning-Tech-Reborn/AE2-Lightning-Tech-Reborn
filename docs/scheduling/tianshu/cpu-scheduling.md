# 天枢 CPU 调度与推送机制

[返回总览](README.md) · [普通供应器自适应倍增](normal-provider-adaptive-batch.md) · [自适应探测](adaptive-probing.md) · [基准复现与结果](benchmarks.md)

作用范围限定在 AE2LT 侧 `crafting.timewheel` 包，不修改 Thunderbolt 核心源码或原版 AE2 `CraftingCpuLogic`，同时保持 `ExecutionInputAllocator`、闭环种子账本（`LoopSeedLedgerBook`）与 `OverloadCpuStateManager` 的安全不变量。

## 一、池级自适应 Quantum 与每 Tick 维护拆分

- **自适应 Quantum（[ProductiveDispatchScheduler.java](../../../src/main/java/com/moakiee/ae2lt/crafting/timewheel/ProductiveDispatchScheduler.java)）**：`TimeWheelCraftingCpuPool` 使用 `runAdaptive(total, 32, 512, ...)`。Discovery 阶段每台活跃虚拟 CPU 仍先试探 1 次以防新作业饥饿；Round-Robin 阶段若仅 1 个活跃候选则一次性直通吃满剩余预算，多候选按 `clamp(remaining / activeCount, 32, 512)` 公平分配。
- **零分配复用（[TimeWheelCraftingCpuPool.java](../../../src/main/java/com/moakiee/ae2lt/crafting/timewheel/TimeWheelCraftingCpuPool.java)）**：`ScheduledCpu` 内联至 `PoolEntry` 并复用 `scheduledCpusScratch`，同时维护 `adapterEpoch` 供控制器开关热切换时失效任务缓存。
- **每 Tick 维护拆分（[Ae2LtTimeWheelCraftingCpuLogic.java](../../../src/main/java/com/moakiee/ae2lt/crafting/timewheel/Ae2LtTimeWheelCraftingCpuLogic.java)）**：
  - `beginPhysicalSchedulingTick(now)`：同一 tick 仅执行一次前置交付维护（`resolvePendingLoad` / `flush*` / `recoverTerminal`）与 `prepareScheduler()`；若当前时间轮槽为空直接短路返回 `false`。
  - `dispatchPhysicalQuantum(...)`：同 tick 多次回访直接进入 `executeCraftingBudgeted`。
  - `finishPhysicalSchedulingTick()`：tick 末尾统一执行 `carryOverDueTasks()` 与 `endStatusChangeBatch()`。

## 二、O(1) 时间轮选取与惰性取消

- **普通/优先任务分离**：作业加载时统计 `prioritizedTaskCount`（是否含 `IPrioritizedCraftingTask`）。普通订单（`prioritizedTaskCount == 0`）直接优先返回 `preferredTask` 或 `pollFirst()`（O(1)）；含闭环/显式优先级任务的订单对当前槽懒迁移至按 `CraftingTaskPriorities` 排序的 `PriorityQueue`（O(log B)），保持同 order 闭环拆分公平语义。
- **惰性取消**：`TaskProgress` 内联记录 `queueSlot`，`unscheduleTask` 仅更新票据，出队时 O(1) 跳过过期项，消除全 64 槽线性扫描。

## 三、回滚唤醒抑制与平滑预取窗口

- **`suppressingRollbackWake` 作用域**：包裹 `bulkExtract` 失败回滚以及 `pushBulkForTask` / `pushFastPathForTask` / `pushOnePattern` / `runBatchForTask` 的余料 `reinject`。回滚期间 `onInventoryChange` 仍实时同步 `materialReadiness.familyStock`、`inputAllocator` 与 `postChange`，但跳过 `wakeSchedulerForReturnedInput`，避免提取回灌（净库存变化 ≤ 0）触发同原料族停泊任务惊群；真实外部 `insert` 到货仍立即唤醒。
- **普通推送平滑预取**：`TaskProgress.ordinaryBulkCap` 初始为 64，全额推完时倍增并同 tick 续推，部分或零推进时收缩至 `max(1, dispatched * 2)`，减少满载普通供应器的过度提取与回灌。

## 四、`pushBulkForTask` 与 `TimeWheelInputExtractor` 减负

- **合并扣电与记账**：`pushBulkForTask` 循环内仅累计 `dispatched`，退出后的 `finally` 统一执行单次 `extractAEPower(powerOne * dispatched, MODULATE)` 与 `markDispatched`，在正常、能量截断与中途抛异常下保持能量和库存精确守恒。
- **按需构造与零 HashMap 快路径（[TimeWheelInputExtractor.java](../../../src/main/java/com/moakiee/ae2lt/crafting/timewheel/allocation/TimeWheelInputExtractor.java)）**：`bulkExtract` 按 `buildScaledInputs` 开关跳过非批量路径的 `scaledInputs` 分配；空配额返回 `Map.of()`，单槽单原料无共享场景走零 `HashMap` 快路径；`BulkResult` 预展扁平数组消除两层 `KeyCounter` 迭代；`pushBulkForTask` 内联候选供应器迭代消除包装分配。

## 五、有界退避、交错窗口与回料早唤醒

- **有界指数退避与交错窗口**：`TaskProgress.busyBackoffTicks` 对供应器全忙或全拒收按 `1 → 2 → 4 → 8` 退避（缺料走停泊、缺电走 4 tick 重试）。达上限 8 tick 后，每两次重试按组号二进制中 1 的个数奇偶交替选择 8 或 7 tick，避免错过固定相位周期开放的慢机器。
- **零吞吐损失重置**：任意成功推送立即清零退避与组号；作业预建 `tasksByOutputPrimary` 索引，外部 `insert()` 扣减 `waitingFor` 时立即将对应产出任务清零退避并拉回当前槽。
- **Discovery 限流**：`maxOps == 1` 的 Discovery 阶段将 `probeBudget` 收敛至 `clamp(dueCount, 64, 256)`。

## 六、跨 Tick 缓存、无线产线防误伤与首单预热

- **拆分非批量与本 Tick 饱和缓存**：跨 tick `nonBatchTasks` 绑定 `providerRevision + adapterEpoch + overloadedToggleEpoch`，且仅在 `!result.sawBatchProvider()` 时写入（启用普通供应器倍增后不永久跳过动态模式变化的普通供应器）；当 `result.sawBatchProvider() && !result.shouldRetryBatchThisTick()` 时只记入每 tick 清零的 `batchExhaustedThisTick`，避免已饱和的批量/无线供应器落入 `pushBulkForTask` 单份重推而误触发 5 tick 拒收退避。
- **无线批量唤醒对齐**：新增 `earliestBatchedWirelessDelay` 结合 `DispatchFairnessScheduler` 的 O(1) `nextWakeTick` 对齐无线供应器下一次唤醒 tick；`CraftingDispatch` 仅在遇到 `DeferredCraftingProvider` 或访问延迟输出槽时惰性激活。
- **首单冷启动预热**：`TimeWheelCraftingCpuPool` 构造时调用 `Ae2LtTimeWheelCraftingCpuLogic.preloadSubmitClasses()`，提前完成热路径类初始化、`SecureRandom` 预热及零副作用 2-task `TimeWheelJob` / `LambdaMetafactory` 引导，消除首单提交 30–70 ms 的一次性尖刺。
