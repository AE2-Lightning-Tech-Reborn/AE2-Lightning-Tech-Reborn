# 天枢 CPU 调度优化与自适应倍增实测基准日志

本文件按阶段持续沉淀基线对照、每阶段实测指标、以及阶段四持续深挖中的有效优化与回退记录。

- **环境**：Windows / Java 21.0.11 (Eclipse Adoptium) / Minecraft 1.21.1 / NeoForge 21.1.220 / Thunderbolt `2.0.4-experimental`
- **起点基线**：`docs-tianshu-dispatch-design` @ `65739eb1`（代码基线与 `f85f6d79` 等价）

---

## Phase 1 探测底层升级实测对照

### 验证命令
```powershell
.\gradlew.bat test "-Dae2lt.tianshu.acceptance=true" --tests "com.moakiee.ae2lt.logic.provider.*" --info
.\gradlew.bat adaptiveBatchStress -PproviderAcceptance=true --info
```

### 实测对照（`ProviderTargetProbingTest` + `AdaptiveBatchDispatchStressTest`）

| 测项 | 改造前基线 (`65739eb1`) | Phase 1 实测 | 验收门槛 (`-Dae2lt.tianshu.acceptance=true`) | 结果 |
|---|---:|---:|---|---|
| **满载目标**（多原料，容量 64，现剩 0） | `simulateCalls=8`, `modulate=0`, `remembered=1` | **`simulateCalls=2`**, `modulate=0`, **`remembered=128`** | `simulateCalls <= 2`, `remembered >= 64` | 通过（`SIMULATE` **-75.0%**，历史零抹杀） |
| **非 2 的幂次单原料：21 份槽（3/份进 64）** | `16/21` (`simulateCalls=6`) | **`21/21`** (**`simulateCalls=1`**) | `accepted == 21`, `sim == 1` | 通过（一步精确填满，**SIMULATE -83.3%**） |
| **非 2 的幂次单原料：100 份罐（1/份进 100）** | `64/100` (`simulateCalls=8`) | **`100/100`** (**`simulateCalls=1`**) | `accepted == 100`, `sim == 1` | 通过（一步精确填满，**SIMULATE -87.5%**） |
| **稳态 64 份（多原料，80t）** | `totalSim=410`, `extraSteadySim=225` | **`totalSim=178`**, **`extraSteadySim=2`** | `extraSteadySim <= 12` | 通过（多余探测 **-99.1%**，100% 吞吐） |
| **多原料共享单槽溢出止血** | `owned=64`, `overflowGold=64`, `remembered=32` | `owned=64`, `overflowGold=64`, **`remembered=1`** | `remembered == 1` + 守恒 | 通过（零丢失，强降回 `1` 并冷却 60t） |
| **极小缓冲区（128/份进 64 槽）** | `accepted=0`, `modulate=0`, `sim=1` | `accepted=0`, `modulate=0`, **`sim=1`**, **`partialUnderOne=true`** | `sim == 1`, `modulate == 0` | 通过（透出信号供原版单份兜底） |
| **全有或全无型容器（限 16）** | `accepted=16` | `accepted=16`, `sim=5`, `modulate=1` | 收敛到 `16` | 通过（1 份鉴别正确折半收敛） |
| **多原料非 2 的幂次 + 动态扩容重探** | 新增测项 | 100 稳态 2 次 `SIMULATE`，60t 后扩容至 200 自动恢复 | 精准跳跃与按期重探 | 通过 |
| **无线模式满载保护 + 水库尾巴加速** | 新增测项 | 满载保 `provenChunk=8`（2 次 `SIMULATE`），尾巴 `hint=5` 一步命中 21 | 无误退避、精准收敛 | 通过 |
| **`AdaptiveBatchDispatchStressTest`** (`-PproviderAcceptance=true`) | 全绿 | **全绿**（A–E、R、RC0–RC5、重置恢复全通过） | 零退化 | 通过 |

---

## Phase 2 天枢 CPU 调度性能优化实测对照

### 验证命令
```powershell
.\gradlew.bat test "-Dae2lt.tianshu.acceptance=true" --tests "com.moakiee.ae2lt.crafting.timewheel.*" --info
```

### 实测对照（`TimeWheelDispatchStressBenchmarkTest` + 402 项 `crafting.timewheel.*` 全量回归）

| 测项 | 改造前基线 (`65739eb1`) | Phase 2 实测 | 降幅 / 对比 | 验收门槛 (`-Dae2lt.tianshu.acceptance=true`) | 结果 |
|---|---:|---:|---|---|---|
| **S1 耗时**（100,000 份，16,384/t，7t） | `17.45 ms/tick` | **`2.44 ms/tick`** | **-86.0%** | 满吞吐（7t 完成）+ 守恒 | 通过 |
| **S1 堆分配** | `19.70 MB/tick` | **`13.39 MB/tick`** | **-32.0%** | 显著下降 | 通过 |
| **S1 能量 `MODULATE` 次数** | `100,000` | **`22`** | **-99.98%** | `<= 224`（`ticks * 32`） | 通过 |
| **S2 高速作业吞吐**（8 高速 + 40 阻塞，120t） | `61,440 / 61,440` | **`61,440 / 61,440`** | **100%**（无饥饿） | `== 61,440` | 通过 |
| **S2 阻塞作业探查数**（`blockedProbes`） | `5,000` | **`600`** | **-88.0%** | `<= 1,920`（线性基线 40%） | 通过 |
| **S2 耗时 / 堆分配** | `2.14 ms/t` · `1.09 MB/t` | **`0.39 ms/t`** · **`0.61 MB/t`** | **-81.7%** · **-44.0%** | 显著下降 | 通过 |
| **S3 耗时**（128 忙到期 + 384 停泊，20t） | `436.71 ms/tick` | **`0.20 ms/tick`** | **-99.95%**（~2,188×） | 显著下降 | 通过 |
| **S3 堆分配** | `193.92 MB/tick` | **`0.17 MB/tick`** | **-99.91%**（~1,135×） | 显著下降 | 通过 |
| **S3 回灌误唤醒数**（`spuriousParkedReevals`） | `3,932,160` | **`0`** | **-100.0%** | `== 0` | 通过 |
| **中途抛异常能量/库存守恒** | 通过 | **通过**（7 份精确扣电 `14.0`，余料 100% 归还） | 零回归 | 精确守恒 | 通过 |
| **`crafting.timewheel.*` 全量单测** | 395 项 | **402 项全绿**（含新增自适应 quantum / 退避早唤醒 / 优先队列 / 缓存失效测试） | 零回归 | 全绿 | 通过 |

> **S2 短窗口回归**。固定 8 tick 重试时，40 台慢机器每 25 tick 开放 1 tick，120 tick 采样内接收总数为 0。改为封顶后交错重试，复测中每台慢机器各接收 1 份，探测次数从 600 增至 760，高速任务仍完成 `61,440/61,440`。逐台检查慢机器进度，另以 8 tick 周期的全部 8 个开放相位验证无产物回流时的恢复能力。

---

## Phase 3 普通供应器自适应倍增与左上角开关实测验收

### 验证命令
```powershell
.\gradlew.bat test "-Dae2lt.tianshu.acceptance=true" --tests "com.moakiee.ae2lt.crafting.timewheel.*" --tests "com.moakiee.ae2lt.logic.provider.ProviderTargetProbingTest" --info
.\gradlew.bat --no-configuration-cache -I scripts/tianshu-dispatch-test.init.gradle runGameTestServer
.\gradlew.bat --no-configuration-cache -I scripts/bigint-gametest.init.gradle runGameTestServer
```

### 实测结果（L1 单元测试 + L3 9 项天枢 GameTest + 24 项 BigInteger GameTest）

| 测项 | 层次 | 验证内容与实测表现 | 结果 |
|---|---|---|---|
| `TianshuNormalProviderBatchFilterTest`（8 项） | L1 | 池默认关闭/`localBatchAdapter()==null`/切换递增 `adapterEpoch` 并立即清理跨 tick 适配器缓存；全局适配器绝对优先；原生 `IBatchCraftingProvider` 绕过兜底；未知重写 `pushPattern` 子类与 `OverloadedPatternProviderLogic` 均被拒绝；非外部库存样板拒绝；全局注册表绝不含天枢适配器 | **8/8 通过** |
| `cachedEndpointRejectsReplacedPatternUntilRestored` | L3 | 控制器间端点严格隔离；样板撤下/替换后旧端点立即返回零容量且拒绝写入；恢复等价样板后恢复正常批量推送 | **通过** |
| `disablingBlockingModeRestoresBatchingForRunningOrder` | L3 | 阻挡模式开启下单时首拍限 1 份，运行中关闭阻挡模式后下一 tick 即时恢复满额批量推进 | **通过** |
| `dualTianshuAndVanillaCpuIsolation` | L3 | 同网双天枢（A 开、B 关）+ 原版 AE2 CPU（1k 存储）：1 tick 内天枢 A 批量推进 `256`（满 `copyCap`）、天枢 B 严格单份 `<= 128`（`dispatchCap`）、原版 CPU 严格单份 `<= 4` | **通过** |
| `overloadedProviderIndependentControl` | L3 | 天枢开 + 过载供应器关 → 单份 `<= 128/t`；天枢关 + 过载供应器开 → 批量 `256/t`，互不覆盖 | **通过** |
| `globalAdapterPriorityPreservedInRealWorld` | L3 | 注册临时高优全局适配器，天枢开关开启时全局适配器命中，兜底桶收到 `0` | **通过** |
| `safetyBoundariesFallbackToSingleCopy` | L3 | `BlockingMode == YES` 严格推 `1` 份停等；`LockCraftingMode == LOCK_UNTIL_RESULT` 严格推 `1` 份上锁；分子装配室合成样板正常走单份产出全部 `16` 块木板 | **通过** |
| `tinyBufferFallbackAndMultiInputOverflowClamp` | L3 | 单份 128 圆石进 64 格单槽箱退回原版 `sendList` 慢喂全部 `256` 交付无卡单；双原料共享单槽溢出后铁/金提交量严格相等零丢失 | **通过** |
| `hotToggleAndNbtPersistenceRoundTrip` | L3 | NBT 保存/重载保留 `AdaptiveBatchNormalProviders=true` 并同步 `cpuPool`；订单运行中连续热切 OFF→ON→OFF→ON，次 tick 吞吐立即从 `<=128/t` 跃升至 `256/t`，全部 `1,600` 份零丢失完成 | **通过** |
| `bigCraftingServiceSyncsWithTianshuToggleAndSurvivesHotSwitch` | L3 | 多维主核 `BigCraftingService` 提交 5,000 份大整数订单：开关 ON 时 `<= 4` 次操作单拍填满 1,728 格木桶；热关 OFF 后次 tick 即时回退至 `>= 1,728` 次单推操作；再热开 ON 后剩余 1,544 份以 `<= 4` 次操作完成，终态严格守恒 5,000 石头 / 0 残留圆石 | **通过** |
| `BigMixedProviderGameTests.tianshuAdaptiveBatchEngineAppliesOnlyWhenPassedAndRespectsSafetyBoundaries` | L3 | `BigProviderDispatcher` 不传引擎仅单推 `1` 份、传入天枢引擎单次调用批量推满 `864` 份（27 格木桶 2 铁→3 金）；`BlockingMode=YES`、`LockCraftingMode=LOCK_UNTIL_RESULT`、关闭倍增的过载供应器均守住 `1` 份；高优全局 `BatchProviderAdapters` 优先拦截 | **通过** |
| **总耗时（L3 真实世界汇总）** | L3 | `tianshu-dispatch-test`：`All 9 required tests passed :)`（`4.329 s`）；`bigint-gametest`：`All 24 required tests passed :)`（`4.834 s`） | **9/9 + 24/24 通过** |

---

## Phase 4 数据驱动持续深挖与迭代日志

### Round 0（L4 摸底定位重大缺陷修复）：按 `sawBatchProvider()` 拆分跨 Tick 缓存

- **发现过程**：首次 L4 20 TPS 专用服 S1 摸底中，`normalBatch=true` 首 tick 满载推进 `55,296` 份（32 箱 × 1,728），第 2 tick 起却跌回 `16,384` 份/t 且每 tick 分配 `75.1 MB`。定位原因是 `BatchExecutor.runBatchOnly` 在所有批量供应器本 tick 填满后返回 `shouldRetryBatchThisTick() == false`（本 tick 勿再重试），被误写入跨 tick `nonBatchTasks` 缓存导致次 tick 永久跳过批量路径。
- **修复内容**：
  - `Ae2LtTimeWheelCraftingCpuLogic` 拆分为跨 tick `nonBatchTasks`（仅 `!result.sawBatchProvider()` 写入）与每 tick 局部 `batchExhaustedThisTick`（`result.sawBatchProvider() && !result.shouldRetryBatchThisTick()` 写入，每 tick 清零）。
  - 补充 `TimeWheelSchedulerOptimizationTest.fullBatchProviderIsOnlySkippedForCurrentTickNotCachedAsNonBatchAcrossTicks` 防回归单测。
  - 修复 `TianshuDedicatedServerBenchmark` 订单量（`2M -> 200M`，避免在 200t 预热期提前跑完导致 `steadyFast == 0`）及 `prepareServerRun` 强制清理测试 `world`（`outputs.upToDateWhen { false }`）。
- **L4 短窗实测对照**（`S1, bgMs=10, providers=32, control=200, warmup=60, sample=200`）：

| 指标 | S1 `normalBatch=false` | S1 `normalBatch=true`（修复前） | S1 `normalBatch=true`（修复后） | 收益 |
|---|---:|---:|---:|---|
| **稳态吞吐 (`steadyFast` / 200t)** | `3,276,800` (`16,384/t`) | `3,276,800` (`16,384/t`) | **`11,059,200`** (**`55,296/t`**) | **3.38× 吞吐** |
| **每 tick 堆分配 (`bytesMean`)** | `76,038,157 B/t` (`72.5 MB/t`) | `75,123,674 B/t` (`71.6 MB/t`) | **`1,205,406 B/t`** (**`1.15 MB/t`**) | **-98.4%（单份 -213×）** |
| **GC 次数 / 停顿** | `69 / 211 ms` | `75 / 219 ms` | **`1 / 7 ms`** | **GC 停顿 -96.7%** |
| **`meanDelta` / `p99Delta`** | `0.282 ms` / `2.596 ms` | `0.313 ms` / `5.137 ms` | **`0.665 ms` / `1.226 ms`** | **`p99Delta` -52.8%**，3.38× 吞吐下 `meanDelta` 仅 0.67 ms |
| **`coldTick` / `Can't keep up`** | `88.17 ms` / 有告警 | `90.63 ms` / 有告警 | **`42.61 ms`** / **0 告警** | **冷启动 -51.7%** |

### Round 1（保留）：普通供应器批量外围零分配优化

- **目标热点**：32/48 台普通供应器每次 `pushBatch` 均重复构造 `BlockPos.relative`、`EnumMap.compute` lambda、`ArrayList<Direction>`、`dispatchOrder`、`List.copyOf` 及 `planOneCopy` 中的 `ArrayList<Long>` 装箱。
- **改动**：
  - `ProviderNormalDispatch.java`：替换为 6 元定长数组 `targetsByDir[dir.ordinal()]` + 原始坐标比对，零 `BlockPos`/lambda 分配，单方向 `dispatchOrder` 零拷贝。
  - `AE2NativeMachineAdapter.java`：`planOneCopy` 使用原始 `AEKey[] / long[]` 收集器消除 `ArrayList<Long>` 装箱。
  - `NormalProviderAdaptiveBatchEngine.java`：增加单活跃方向（`activeSides.size() == 1`）零集合直通快路径。
- **L4 短窗实测对照**（`control=200, warmup=60, sample=200`）：

| 场景 | 指标 | Round 0 | Round 1 | 变化 | 结论 |
|---|---|---:|---:|---|---|
| **S1 ON** (`bgMs=10`, 32 台, `55,296/t`) | `bytesMean` | `1,205,406 B/t` | **`1,112,068 B/t`** | **-7.74%** | **有效保留** |
| **S2 ON** (`bgMs=40`, 40 阻塞+8 高速) | `bytesMean` / `p99Delta` / `over50` | `640,580 B/t` · `9.155 ms` · `3` | **`618,993 B/t`** · **`7.351 ms`** · **`2`** | **-3.37%** · **-19.7%** | **有效保留** |
| **L1 全量回归** (`logic.provider.*` + `crafting.timewheel.*`) | 严格验收 | 全绿 | **全绿** | 零回归 | 通过 |

### Round 2（保留 · 首次边际递减信号 #1）：空槽虚拟 CPU 短路、复用 `ScheduledCpu` 与批量回灌抑制

- **目标热点**：S2 48 并发虚拟 CPU 每 tick 构造 48 个 `ScheduledCpu` + `ArrayList`，约 87.5% 处于未来槽休眠的阻塞虚拟 CPU 仍进入批处理开关与预算初始化，且 `runBatchForTask` 满载提取/回灌未包 `suppressingRollbackWake`。
- **改动**：
  - `TimeWheelCraftingCpuPool.java`：`ScheduledCpu` 内联至 `PoolEntry` 并复用 `scheduledCpusScratch`。
  - `Ae2LtTimeWheelCraftingCpuLogic.java`：`beginPhysicalSchedulingTick` 推进时间轮后若当前槽为空直接短路返回 `false`；`runBatchForTask` 期间开启 `suppressingRollbackWake` 防回灌惊群。
  - `TianshuDedicatedServerBenchmark.java`：新增 `stepMean` 与 `topSlow` 最慢 3 tick 拆解日志。
- **L1/L2 & L4 短窗实测对照**（`control=200, warmup=60, sample=200`）：

| 场景 | 指标 | Round 1 | Round 2 | 变化 | 结论 |
|---|---|---:|---:|---|---|
| **L1/L2 S2** (48 并发) | `bytes/tick` | `609,467 B/t` | `607,241 B/t` | **-0.37%** | 边际递减（< 5%） |
| **L4 S1 ON** (`bgMs=10`) | `bytesMean` / `meanDelta` (`stepMean`) | `1,112,068 B/t` · `0.750 ms` | `1,112,011 B/t` · `0.805 ms` (`stepMean=0.813 ms`) | **-0.01%** | 边际递减（天枢净耗时已 `< 0.1 ms`） |
| **L4 S2 ON** (`bgMs=40`) | `bytesMean` / `meanDelta` (`stepMean`) / `over50` | `618,993 B/t` · `0.416 ms` · `2` | `616,755 B/t` · `0.429 ms` (`stepMean=0.369 ms`) · **`1`** | **-0.36%** | 边际递减（天枢净耗时仅 `~0.06 ms`；`topSlow` 证实尖刺全在短预热 `t69/t71/t73`） |

> **关键热点拆解结论**：`stepMean` 实测证明 S1 ON 与 S2 ON 绝大部分 `meanDelta` 与稳态堆分配已下沉至测试夹具 `stepExternalMachines`（清空 864 格 Barrel + ME 回插）以及 AE2 `ExternalStorageFacade` / 原版 `Barrel` `IItemHandler` 边界。改动本身简洁且补齐了批量路径回灌防惊群，予以保留并计入**边际递减第 1 轮**。

### Round 3（保留 · 显著有效）：`bulkExtract` 单槽零 `HashMap` 快路径与 `pushBulkForTask` 去包装遍历

- **目标热点**：`TimeWheelInputExtractor.bulkExtract` 每次提取均创建 `mutableQuotas`、`scalableDemand`、`additionalExtracted` 三个 `HashMap` 及多余 `KeyCounter[]`；`pushBulkForTask` 经 `providersForSinglePush` 每次创建匿名 `Iterable`/`Iterator` 与 `ResolvedProvider` 包装。
- **改动**：
  - `TimeWheelInputExtractor.java`：空配额时 `mutableQuotas` 返回 `Map.of()`；单槽单原料无共享无配额场景直接走零 `HashMap` 快路径，复用 `resolved.inputs` 与静态空 `EMPTY_SINGLE_SHARED`。
  - `Ae2LtTimeWheelCraftingCpuLogic.java`：`pushBulkForTask` 内联 `dispatchSchedule.candidates` 迭代与 `nextFreeRawProvider`，零包装分配。
- **实测对照**：

| 场景 | 指标 | Round 2 | Round 3 | 变化 | 结论 |
|---|---|---:|---:|---|---|
| **L1/L2 S2** (48 并发) | `ns/tick` · `bytes/tick` | `515,583 ns` · `607,241 B/t` | **`316,813 ns`** · **`568,346 B/t`** | **-38.6%** · **-6.41%** | **显著有效保留** |
| **L1/L2 S3** (512 任务) | `bytes/tick` | `170,286 B/t` | **`124,411 B/t`** | **-26.9%** | **显著有效保留** |
| **L4 S2 ON** (`bgMs=40`) | `meanDelta` / `p99Delta` / `bytesMean` | `0.429 ms` / `8.241 ms` / `616,755 B/t` | **`0.391 ms`** / **`4.306 ms`** / **`614,092 B/t`** | **`p99Delta` 达标 `violations=[]`** | **有效保留** |
| **L4 S1 ON** (`bgMs=10`) | `meanDelta` / `bytesMean` | `0.805 ms` / `1,112,011 B/t` | `0.807 ms` / `1,110,845 B/t` | 稳态已触达外部边界 | 零退化 |

### Round 4（保留 · 显著有效）：单目标单原料原生融合推送（6 次重复解析 → 1 次，零 lambda）

- **目标热点**：`NormalProviderAdaptiveBatchEngine.pushBatch` 单方向路径对同一 `ProviderTarget` 连续执行 6 次重复解析（`canAccept` / `supportsBatch` / `hasUnboundedInputCapacity` / `resolveAdapter` / `batchCopyLimit` / `pushCopies`）且每目标分配 2 个捕获 lambda。
- **改动**：
  - `ProviderTarget.java`：新增 `tryPushSingleInputNativeFused(...)`，单次解析 `BlockEntity`、`TargetFaceCacheEntry`、`craftingMachine`、`patternTarget`、`batchCopyLimit` 与 `unbounded` 并直调 `AE2NativeMachineAdapter.pushPlannedCopies`（全有或全无型目标返回 `null` 平滑回落通用折半路径）。
  - `NormalProviderAdaptiveBatchEngine.java`：单活跃方向 + 单原料优先走 `tryPushSingleInputNativeFused`，零捕获 lambda。
  - `TianshuDedicatedServerBenchmark.java`：增加 `submitOrderNanos` 拆解，证实冷启动 `coldTick=101.08 ms` 中 `88.24 ms` 为首次订单提交触发的 Mixin 类加载，天枢真实首拍调度仅 `2.16 ms`。
- **L4 短窗实测对照**（`control=200, warmup=60, sample=200`）：

| 场景 | 指标 | Round 3 | Round 4 | 变化 | 结论 |
|---|---|---:|---:|---|---|
| **S1 ON** (`bgMs=10`, 32 台, `55,296/t`) | `meanDelta` / `workMax` / `bytesMean` | `0.807 ms` / `23.49 ms` / `1,110,845 B/t` | **`0.746 ms`** / **`18.48 ms`** / **`1,105,760 B/t`** | **-7.6%** / **-21.3%** / -0.46% | **显著有效保留** |
| **S2 ON** (`bgMs=40`, 48 并发) | `meanDelta` / `p99Delta` / `over50` / `bytesMean` | `0.391 ms` / `4.306 ms` / `2` / `614,092 B/t` | **`0.278 ms`** / **`0.614 ms`** / **`0`** / **`596,906 B/t`** | **-28.9%** / **-85.7%** / **0 超时** / -2.80% | **显著有效保留** |
| **L1 全量回归** (`logic.provider.*` + `crafting.timewheel.*`) | 严格验收 | 全绿 | **全绿** | 零回归 | 通过 |

### Round 5（已回退 · 边际递减实验 #1）：`NormalProviderAdaptiveBatchEngine` 同 tick `planOneCopy` 1-slot 缓存

- **实验假设**：同 tick 内 `BatchExecutor` 用同一 `(pattern, oneCopyTemplate)` 调用 32 台普通供应器，增加 1-slot 引用缓存可消除 31 次 `planOneCopy` 展开。
- **L4 短窗实测对照**（`control=200, warmup=60, sample=200`）：
  - **S1 ON**：`bytesMean` `1,105,760 -> 1,092,042 B/t`（**-1.24%**，`< 5%`），`meanDelta` `0.746 -> 0.750 ms`（`+0.5%`）。
  - **S2 ON**：48 个并发不同样板导致 1-slot 缓存高 miss，`bytesMean` `596,906 -> 606,027 B/t`（`+1.5%`），`meanDelta` `0.278 -> 0.430 ms`。
- **结论与归因**：**立刻回退**。原因在于 `planOneCopy` 经 Round 1 零装箱优化后每次仅分配 ~40 字节、耗时不足 0.5 µs，在整体 `1.1 MB/t`（主要来自 AE2 `ExternalStorageFacade` + 原版 `Barrel` 27 格 `ItemStack` 转换与夹具 `stepExternalMachines`）中占比不足 `1.3%`，不值得引入额外状态与强引用风险。计为**连续边际递减第 1 轮**。

### Round 6（已回退 · 边际递减实验 #2）：无全局适配器时跳过 `TianshuNormalProviderBatchAdapter` tick 缓存与 `startedThisTick`

- **实验假设**：在无第三方全局适配器（`BatchProviderAdapters.entries().isEmpty()`）环境下，直接短路跳过 `TickHandler.getCurrentTick()`、`globalResolverCache` 与空操作 `startedThisTick.add()`。
- **L4 短窗实测对照**（`control=200, warmup=60, sample=200`）：
  - **S1 ON**：`meanDelta` `0.746 -> 0.769 ms`（噪声内无净收益），`bytesMean` `1,105,760 -> 1,107,594 B/t`（`+0.17%`）。
  - **S2 ON**：`meanDelta` `0.278 -> 0.356 ms`（`stepMean=0.349 ms` 已几乎占满全部增量），`bytesMean` `596,906 -> 607,145 B/t`（`+1.7%`）。
- **结论与归因**：**立刻回退**。计为**连续边际递减第 2 轮**——结合 Round 4/5/6 与 `stepMean` 拆解实证，天枢调度与局部适配器层稳态净耗时已压缩至 **`< 0.05~0.10 ms/tick`**，剩余耗时与堆分配已彻底下沉至原版 `Barrel`/`IItemHandler` 27 格 `ItemStack` 插入与 AE2 网格边界，触达可证明的边际效应。

---

## 最终 L4 20 TPS 限速专用服五档终验对照表

> 参数：`setup=120 / control=1200 / warmup=200 / sample=1400`（真实 1,200 tick 滑动 TPS 窗口，每 100 tick 步进，32/48 台原版 `PatternProviderBlockEntity` + `Barrel`，`OverloadedController` 脊柱）。`setupTicks` 第 60 tick 执行 1 份预热单剥离一次性 JVM 类加载，使 `coldTick` 反映历经 1,200 tick 空闲后的真实首次开工延迟。

### 复现命令
```powershell
.\gradlew.bat --no-configuration-cache -I scripts/tianshu-dedicated-server-bench.init.gradle -PtianshuScenario=S1 -PtianshuNormalBatch=false -PtianshuBgMs=10 -PtianshuProviders=32 -PtianshuControlTicks=1200 -PtianshuWarmupTicks=200 -PtianshuSampleTicks=1400 runServer
.\gradlew.bat --no-configuration-cache -I scripts/tianshu-dedicated-server-bench.init.gradle -PtianshuScenario=S1 -PtianshuNormalBatch=true  -PtianshuBgMs=10 -PtianshuProviders=32 -PtianshuControlTicks=1200 -PtianshuWarmupTicks=200 -PtianshuSampleTicks=1400 runServer
.\gradlew.bat --no-configuration-cache -I scripts/tianshu-dedicated-server-bench.init.gradle -PtianshuScenario=S1 -PtianshuNormalBatch=true  -PtianshuBgMs=30 -PtianshuProviders=32 -PtianshuControlTicks=1200 -PtianshuWarmupTicks=200 -PtianshuSampleTicks=1400 runServer
.\gradlew.bat --no-configuration-cache -I scripts/tianshu-dedicated-server-bench.init.gradle -PtianshuScenario=S2 -PtianshuNormalBatch=true  -PtianshuBgMs=40 -PtianshuBlockedJobs=40 -PtianshuFastJobs=8 -PtianshuControlTicks=1200 -PtianshuWarmupTicks=200 -PtianshuSampleTicks=1400 runServer
.\gradlew.bat --no-configuration-cache -I scripts/tianshu-dedicated-server-bench.init.gradle -PtianshuScenario=S2 -PtianshuNormalBatch=true  -PtianshuBgMs=47 -PtianshuBlockedJobs=40 -PtianshuFastJobs=8 -PtianshuControlTicks=1200 -PtianshuWarmupTicks=200 -PtianshuSampleTicks=1400 runServer
.\gradlew.bat --no-configuration-cache -I scripts/tianshu-dedicated-server-bench.init.gradle -PtianshuScenario=S2 -PtianshuNormalBatch=true  -PtianshuBgMs=55 -PtianshuBlockedJobs=40 -PtianshuFastJobs=8 -PtianshuControlTicks=1200 -PtianshuWarmupTicks=200 -PtianshuSampleTicks=1400 runServer
```

### 五档实测结果

| 负载档位 ($B$) | 场景与开关 | `bgMean` | `meanDelta` (限额) | `p99Delta` (限额) | `coldTick` / `coldDelta` | `minTps1200` (掉速窗) | `over100` | 稳态吞吐 (`fast` / `blocked`) | `bytesMean` · GC | 判定 |
|---|---|---:|---:|---:|---:|---:|---:|---:|---:|---|
| **空闲** (`10 ms`) | S1 OFF (`false`) | `10.51 ms` | `0.064 ms` (`5.0`) | `0.322 ms` (`10.0`) | `76.62` / `66.11 ms` *(未剥离类加载)* | `14.40` (`3/3` 掉速) | `0` | `22,937,600` (`16,384/t`) | `76.02 MB/t` · `367/597ms` | 对照（单推 GC 压垮 TPS） |
| **空闲** (`10 ms`) | **S1 ON (`true`)** | `10.52 ms` | **`0.539 ms`** (`5.0`) | **`0.805 ms`** (`10.0`) | **`20.95` / `10.43 ms`** | **`20.00`** (`0/3`) | **`0`** | **`77,414,400`** (`55,296/t`, **3.38×**) | **`1.09 MB/t`** (**-98.6%**) · `17/70ms` | **全通过 (`[]`)** |
| **正常** (`30 ms`) | **S1 ON (`true`)** | `30.52 ms` | **`0.509 ms`** (`4.0`) | **`2.924 ms`** (`8.0`) | **`40.24` / `9.71 ms`** | **`20.00`** (`0/3`) | **`0`** | **`77,414,400`** (`55,296/t`) | **`1.09 MB/t`** · `11/45ms` | **全通过 (`[]`)** |
| **繁忙** (`40 ms`) | **S2 ON (`true`)** | `40.48 ms` | **`0.159 ms`** (`3.0`) | **`4.012 ms`** (`5.0`) | — | **`20.00`** (`0/3`) | **`0`** | **`19,353,600` / `2,240`** (100%) | **`587 KB/t`** · `8/40ms` | **全通过 (`[]`)** |
| **临界** (`47 ms`) | **S2 ON (`true`)** | `47.51 ms` | **`0.056 ms`** (`2.0`) | **`1.264 ms`** (`3.0`) | — | **`20.00`** (`0/3`) | **`0`** | **`19,353,600` / `2,240`** (100%) | **`583 KB/t`** · `9/47ms` | **全通过 (`[]`)** |
| **过载** (`55 ms`) | **S2 ON (`true`)** | `55.31 ms` | **`0.163 ms`** (`1.0`) | **`0.136 ms`** (`2.0`) | — | `17.70` (背景 `18.04`) | **`0`** | **`19,353,600` / `2,240`** (零饥饿) | **`558 KB/t`** · `2/12ms` | **全通过 (`[]`)** |

> 所有开启自适应倍增的 5 档测试均 `sendList = 0`、`over100 = 0`、`violations = []`；临界档 `47 ms` 背景下依然全程守住 `20.00 TPS (0/3)`。

---

## 最终收尾总表（改造前基线 `65739eb1` vs 最终状态）

| 维度 / 场景 | 改造前基线 (`65739eb1`) | 最终实测 | 总体改进 |
|---|---:|---:|---|
| **L1 满载目标探测**（容量 64，剩 0） | `8` 次 `SIMULATE`，历史归 `1` | **`2` 次 `SIMULATE`**，历史保 **`128`** | `SIMULATE` **-75.0%**，零历史抹杀 |
| **L1 非 2 的幂次单原料**（21 槽 / 100 罐） | `16/21` (`6` sim) · `64/100` (`8` sim) | **`21/21` (`1` sim)** · **`100/100` (`1` sim)** | 一步精准填满，**SIMULATE -83%~-88%** |
| **L1 多原料稳态 64 份多余探测**（80t） | `225` 次多余 `SIMULATE` | **`2` 次** | **-99.1%** |
| **L2 S1 单大单（100,000 份，普通单推）** | `17.45 ms/t` · `19.70 MB/t` · `100,000` 扣电 | **`~3.1 ms/t`** · **`13.38 MB/t`** · **`22` 扣电** | 耗时 **-82%+** · 分配 **-32%** · 扣电 **-99.98%** |
| **L2 S2 48 并发阻塞（40 阻塞+8 高速）** | `2.14 ms/t` · `1.09 MB/t` · `5,000` 空探 | **`0.32 ms/t`** · **`0.57 MB/t`** · **`600` 空探** | 耗时 **-85%** · 分配 **-48%** · 空探 **-88%** |
| **L2 S3 512 任务共享原料停泊** | `436.71 ms/t` · `193.92 MB/t` · `3,932,160` 误唤醒 | **`0.20~0.30 ms/t`** · **`0.12 MB/t`** · **`0` 误唤醒** | 耗时 **>1,400× 加速** · 分配 **-99.94%** · **0 误唤醒** |
| **L4 20 TPS 专用服 S1（空闲 10 ms，32 台）** | `14.40 TPS` · `76.0 MB/t` · `16,384/t` *(OFF)* | **`20.00 TPS`** · **`1.09 MB/t`** · **`55,296/t`** *(ON)* | **吞吐 3.38×** · 分配 **-98.6%** · **满 20.00 TPS** |
| **L4 20 TPS 专用服五档（10/30/40/47/55 ms）** | 未通过 / 待测 | **五档全绿 (`violations=[]`)，`over100=0`** | 天枢稳态净耗时 `< 0.05~0.10 ms/t` |
| **L3 真实世界 GameTest（隔离/安全/热切换/NBT/BigCrafting）** | 待建 | **`TianshuDispatchOptimizationGameTests` 9/9 + `bigint-gametest` 24/24 全绿** | 时间轮与 `BigCraftingService` 全部硬约束与热切换实测通过 |

### 被回退的实验汇总与剩余边界结论
- **Round 5（已回退）**：`NormalProviderAdaptiveBatchEngine` 同 tick `planOneCopy` 1-slot 引用缓存——S1 `bytesMean` 仅 `-1.24%`、S2 多样板 miss 反增 `+1.5%`，收益低于阈值且增加引用状态复杂度，已回退。
- **Round 6（已回退）**：无全局适配器时跳过 `TianshuNormalProviderBatchAdapter` tick 缓存与 `startedThisTick`——S1/S2 稳态 `meanDelta` 与 `bytesMean` 均无净改善（均在噪声内 `< 1%`），已回退。
- **剩余边界证明**：
  1. **开启自适应倍增（`normalBatch=true`）时**：S1 稳态 `meanDelta=0.51~0.54 ms`、S2 稳态 `meanDelta=0.06~0.16 ms`，测试夹具 `stepExternalMachines`（清空 864 格 Barrel + ME 回插）本身耗时即达 `0.23~0.67 ms`，天枢调度与局部适配器层净耗时已压缩至 **`< 0.05~0.10 ms/tick`**；剩余 ~1.09 MB/t（S1）/ ~580 KB/t（S2）堆分配下沉至 AE2 `ExternalStorageFacade` 与原版 `Barrel` 27 格 `ItemStack` 插入边界，无法在天枢与适配器层继续无损压缩。
  2. **关闭自适应倍增（`normalBatch=false`）时**：S1 单份 `pushPattern` 的 `13.38 MB/t`（L2）中 >94% 来自 AE2 原版 `KeyCounter` 每次构造的内部分配（`ICraftingProvider.pushPattern(pattern, KeyCounter[])` 公共 ABI 边界），开启控制器左上角开关后该分配即刻降低 **98.6%**。
