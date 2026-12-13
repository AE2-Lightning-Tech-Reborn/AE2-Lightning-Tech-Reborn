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

> **注（S2 同步步长现象记录）**：S2 合成压测夹具中 `blockedAllowThisTick = (t % 25 == 0)` 仅开放单个 tick，40 个阻塞任务自 tick 1 同步退避至最大步长 8（探测于 tick `16, 24, 32, ...`）恰好与 25 的倍数错位 1 tick，因此单测里 `blockedAccepted = 0`；真实世界机器空槽为持续状态且配合产物回流早唤醒，将在 Phase 3 GameTest 与 Phase 4 20 TPS 专用服中实测端到端吞吐。

---

## Phase 3 普通供应器自适应倍增与左上角开关实测验收

### 验证命令
```powershell
.\gradlew.bat test "-Dae2lt.tianshu.acceptance=true" --tests "com.moakiee.ae2lt.crafting.timewheel.*" --tests "com.moakiee.ae2lt.logic.provider.ProviderTargetProbingTest" --info
.\gradlew.bat --no-configuration-cache -I scripts/tianshu-dispatch-test.init.gradle runGameTestServer
```

### 实测结果（L1 417 项 + L3 6 项真实世界 GameTest）

| 测项 | 层次 | 验证内容与实测表现 | 结果 |
|---|---|---|---|
| `TianshuNormalProviderBatchFilterTest`（7 项） | L1 | 池默认关闭/`localBatchAdapter()==null`/切换递增 `adapterEpoch`；全局适配器绝对优先；原生 `IBatchCraftingProvider` 绕过兜底；未知重写 `pushPattern` 子类与 `OverloadedPatternProviderLogic` 均被拒绝；非外部库存样板拒绝；全局注册表绝不含天枢适配器 | **7/7 通过** |
| `dualTianshuAndVanillaCpuIsolation` | L3 | 同网双天枢（A 开、B 关）+ 原版 AE2 CPU（1k 存储）：1 tick 内天枢 A 批量推进 `256`（满 `copyCap`）、天枢 B 严格单份 `<= 128`（`dispatchCap`）、原版 CPU 严格单份 `<= 4` | **通过** |
| `overloadedProviderIndependentControl` | L3 | 天枢开 + 过载供应器关 → 单份 `<= 128/t`；天枢关 + 过载供应器开 → 批量 `256/t`，互不覆盖 | **通过** |
| `globalAdapterPriorityPreservedInRealWorld` | L3 | 注册临时高优全局适配器，天枢开关开启时全局适配器命中，兜底桶收到 `0` | **通过** |
| `safetyBoundariesFallbackToSingleCopy` | L3 | `BlockingMode == YES` 严格推 `1` 份停等；`LockCraftingMode == LOCK_UNTIL_RESULT` 严格推 `1` 份上锁；分子装配室合成样板正常走单份产出全部 `16` 块木板 | **通过** |
| `tinyBufferFallbackAndMultiInputOverflowClamp` | L3 | 单份 128 圆石进 64 格单槽箱退回原版 `sendList` 慢喂全部 `256` 交付无卡单；双原料共享单槽溢出后铁/金提交量严格相等零丢失 | **通过** |
| `hotToggleAndNbtPersistenceRoundTrip` | L3 | NBT 保存/重载保留 `AdaptiveBatchNormalProviders=true` 并同步 `cpuPool`；订单运行中连续热切 OFF→ON→OFF→ON，次 tick 吞吐立即从 `<=128/t` 跃升至 `256/t`，全部 `1,600` 份零丢失完成 | **通过** |
| **总耗时（L3 6 项真实世界）** | L3 | `All 6 required tests passed :)`（`3.520 s`） | **6/6 通过** |
