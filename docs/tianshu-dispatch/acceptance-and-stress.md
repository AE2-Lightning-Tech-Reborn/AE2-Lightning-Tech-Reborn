# 天枢 CPU 调度优化与自适应倍增验收标准与服务器压测指南

本标准对齐仓库既有整服验收体系（[docs/provider-scheduling/acceptance.md](../provider-scheduling/acceptance.md)），适用环境为 **Minecraft 1.21.1 / NeoForge 21.1.220 / Java 21 / 目标 20 TPS**。

排查与判定严格按以下优先级执行：**正确性与隔离性 → 整服稳定性（TPS / MSPT）→ 吞吐与公平 → 延迟与冷启动 → 物理调用与内存分配**。所有适用的硬指标全部通过才算合格；未实测项目必须标为“待测”。

---

## 1. 正确性与隔离性（一票否决）

出现以下任一情况直接判失败，不论性能提升多少：

1. **资源守恒**：物品、流体、化学品、闭环种子与 AE 能量不得丢失、复制、重复扣减或卡死不归还；`pushBulkForTask` 合并扣电在正常、截断、抛异常三种路径下与实际成功份数精确一致。
2. **无漏唤醒与死锁**：`reinject` 抑制误唤醒不得导致任何真实外部 `insert()` 到货任务漏唤醒；满载有界退避（`1 -> 2 -> 4 -> 8`）不得跳过回料早唤醒，也不得令持续可接收任务饥饿。
3. **CPU 隔离性**：
   - 天枢控制器自适应倍增开关**绝不影响**原版 AE2 CPU、AdvancedAE CPU、NeoECO CPU；
   - 同网络内多个天枢控制器各自独立生效，互不串扰；
   - `OverloadedPatternProviderLogic`（含扩展版）完全遵循自身 `adaptiveBatchEnabled` 开关，不受天枢控制器开关覆盖。
4. **第三方与原版语义边界**：
   - 全局适配器（MMCR / ExtendedAE Plus / Useless / NeoEco）始终优先于天枢普通供应器适配器；
   - `ICraftingMachine`（分子装配室等）、`LockCraftingMode != NONE`、`BlockingMode == true`、未知重写 `pushPattern` 的第三方子类均自动退回单份推送；
   - 普通供应器 `sendList` 不得因自适应探测被塞满锁死；单份 `COMPLETE_BATCH` 无法容纳的极小缓冲区仍能退回原版兜底而不卡单。
5. **尖刺硬红线**：在空闲/正常背景负载下，单次天枢调度或探测引发的 `> 100 ms` 主线程 tick 数必须为 **0**。

---

## 2. 整服时间预算与 TPS 门槛（20 TPS 专用服）

参照 [ProviderDedicatedServerBenchmark.java](../../src/jdb/java/com/moakiee/ae2lt/debug/ProviderDedicatedServerBenchmark.java)，先在相同区块、AE 网络、机器与背景负荷下暂停天枢工作负载测背景平均 MSPT（记为 $B$），再开启工作负载测工作期指标（所有新增耗时口径均含调度、输入分配、供应器探测、网格扣电与产物回网）：

| 背景平均 MSPT ($B$) | 负载档位 | 平均新增 MSPT 上限 | p99 增量上限 | TPS 判定（1,200 tick 滑动窗口，每 100 tick 步进） |
|---|---|---:|---:|---|
| $B < 20$ | 空闲 | $\le 5\text{ ms}$ | $\le 10\text{ ms}$ | 全部窗口维持 **20.0 TPS** |
| $20 \le B < 35$ | 正常 | $\le 4\text{ ms}$ | $\le 8\text{ ms}$ | 全部窗口维持 **20.0 TPS** |
| $35 \le B < 45$ | 繁忙 | $\le 3\text{ ms}$ | $\le 5\text{ ms}$ | 全部窗口维持 **20.0 TPS**，无效探测显著下降 |
| $45 \le B < 50$ | 临界 | $\le 2\text{ ms}$ | $\le 3\text{ ms}$ | 优先保住 20.0 TPS，记录掉速窗口数与最低 TPS |
| $B \ge 50$ | 过载 | $\le 1\text{ ms}$ | $\le 2\text{ ms}$ | 限制新增开销，确认全部活跃虚拟 CPU 持续推进无饥饿 |

统计口径约束：
- `平均新增 = 工作期平均 MSPT - 背景平均 MSPT`；`p99 增量 = 工作期 p99 MSPT - 背景 p99 MSPT`（两组各自排序取第 99 百分位，禁止跨 JVM 逐 tick 相减）。
- 空闲/正常背景下，首次开工整服单 tick $\le 50\text{ ms}$，相对背景平均新增 $\le 15\text{ ms}$；预热期单独记录，不得混入稳态均值掩盖冷启动峰值。

---

## 3. 核心压测场景与分项验收指标

在 20 TPS 专用服与 GameTest / 微基准中必须覆盖以下 **4 类核心天枢压力场景**：

| 编号 | 场景配置 | 验收重点 | 硬性验收指标（候选 vs 基线） |
|---|---|---|---|
| **S1：高算力大单 + 普通供应器阵列** | 1 台天枢（过载/多维主核，16,384 并发）+ 1 个超大订单（$\ge 100,000$ 份）+ 64 台原版 `PatternProvider` 接大容量箱子/高速机器；对比“天枢倍增关”与“天枢倍增开” | 量子直通、`pushBulkForTask` 减负、普通供应器自适应倍增与单原料直达 | ① **倍增关**：吞吐 $\ge$ 基线 100%，`meanDelta` 下降 $\ge 25\%$，每 tick 堆分配下降 $\ge 30\%$；<br>② **倍增开**：吞吐 $\ge$ 基线 100%，物理 `push` / `IItemHandler` 调用次数下降 $\ge 80\%$，`meanDelta` 下降 $\ge 50\%$，原版供应器 `sendList` 积压为 0 |
| **S2：高并发多作业 + 满载慢速机器** | 1 台天枢同时跑 **48 个虚拟 CPU 作业**，其中 40 个挂在满载/慢速机器（每 20~40 tick 才腾出少量空间），8 个挂在高速正常机器 | 有界指数退避（`1->2->4->8`）、Discovery 探测收敛、满载 `maxFitHint == 0` 保护与回料早唤醒 | ① 8 个高速作业吞吐 $\ge 99\%$（不被 40 个阻塞作业拖慢或饿死）；<br>② 满载目标的 `SIMULATE` 次数较基线下降 $\ge 75\%$，且 `rememberedChunk` 不掉回 `1`；<br>③ 高速/慢速作业回料早唤醒首份延迟 p99 $\le 2\text{ tick}$；<br>④ 40 个阻塞作业带来的稳态 `meanDelta` 下降 $\ge 60\%$ |
| **S3：深层复杂合成树 + 共享原料停泊** | 1 个含 **512+ 子任务**的多层 DAG 订单（含共享基础原料、模糊替代原料与 200+ 同时到期/停泊任务） | $O(1)$ `pollDueTask` / `unscheduleTask`、抑制 `reinject` 回灌误唤醒 | ① `reinject` 触发的无效停泊任务唤醒次数 = **0**；<br>② 复杂树全单完成 tick 数 $\le$ 基线（零吞吐损失）；<br>③ 峰值单 tick 调度耗时（`p99` / `max`）下降 $\ge 40\%$ |
| **S4：混合产线综合回归** | 同网共存：天枢 A（倍增开）+ 天枢 B（倍增关）+ 原版 AE2 CPU + 16 台原版供应器（含阻挡/锁模式各 2 台、分子装配室 2 台）+ 8 台过载供应器（4 开 4 关）+ 闭环自动合成 + 过载模糊输出 | 全局隔离、过载独立控制、运行中热切换开关与长稳态稳定性 | ① 全部物品/种子/输出 100% 守恒；<br>② 仅天枢 A 对无锁无阻挡的普通外部容器供应器走倍增，其余严格退单份或按自身开关执行；<br>③ 运行中反复切换天枢 A 开关 20 次无丢料、无异常、无卡单 |

---

## 4. 四层测试怎么写（落地结构与实现规范）

按“快反馈 → 隔离定位 → 真实世界 → 整服压测”拆成四层，日常开发跑 L1~L3，合入/发版前跑 L4。

### Layer 1：纯 JVM 单元测试（确定性状态机与不变量）

放在 `src/test/java/com/moakiee/ae2lt/`，无需启动 Minecraft 世界，几秒跑完，要求每个核心状态转移都有独立用例：

| 建议测试类 | 位置 | 必写测试点 |
|---|---|---|
| `ProductiveDispatchSchedulerTest`（扩展既有） | `crafting/timewheel/` | ① 单活跃候选直通一次性拿满 `remaining`；② 多活跃候选自适应 quantum 公平分配、无饥饿；③ 0 进展立即退出不空转 |
| `TimeWheelSchedulerOptimizationTest` | `crafting/timewheel/` | ① `pollDueTask` 普通任务 $O(1)$ 顺序 + `preferredTask` 置顶与原行为等价；② 含 `IPrioritizedCraftingTask` 时严格按优先级/顺序调度；③ `unscheduleTask` 惰性失效不丢任务、不重复执行；④ `reinject` 回滚期间停泊任务唤醒计数为 `0`，真实 `insert` 到货立即唤醒；⑤ 连续忙拒收按 `1->2->4->8` 退避，成功推送或产物回流立刻清零；⑥ `pushBulkForTask` 批量扣电在正常/能源不足/中途抛异常下精确一致；⑦ `adapterEpoch` 变更立即失效跨 tick `nonBatchTasks` |
| `ProviderTargetProbingTest` | `logic/provider/` | ① `maxFitHint == 0` 满载时仅触发 2 次单原料 `SIMULATE`，且 `rememberedChunk` 保持 `64` 不归 `1`；② 非 2 的幂次容量（21、100、1728）单原料 1 步命中、多原料 1 次 `hint` 回跳命中；③ 全有或全无型模拟容器经 1 份鉴别正确折半收敛；④ 多原料共享 1 个空格不走单原料快路径、不塞爆 `sendList`；⑤ 触顶抑制在 `GROWTH_REPROBE_INTERVAL` 内不打末尾必败探测，扩容后按期恢复探测 |
| `TianshuNormalProviderBatchFilterTest` | `crafting/timewheel/` | ① 组合适配器优先命中全局 `BatchProviderAdapters`；② `OverloadedPatternProviderLogic` 原生跳过；③ 未知重写 `pushPattern` 子类被拒绝；④ `LockCraftingMode` / `BlockingMode` / `ICraftingMachine` 自动退单份；⑤ 开关关闭时局部适配器为 `null` |

### Layer 2：纯 JVM 微基准与堆分配审计（量化算法级收益）

参考 [DispatchCostBenchmarkTest.java](../../src/test/java/com/moakiee/ae2lt/logic/provider/DispatchCostBenchmarkTest.java) 与 [AdaptiveBatchDispatchStressTest.java](../../src/test/java/com/moakiee/ae2lt/logic/provider/AdaptiveBatchDispatchStressTest.java)：

- 新增 `TimeWheelDispatchCostBenchmarkTest`（`src/test/java/com/moakiee/ae2lt/crafting/timewheel/`，通过 Gradle 系统属性如 `-Dae2lt.timewheel.bench=true` 开关触发，默认快速冒烟不拖慢普通 `./gradlew test`）：
  - 用确定性假 `CraftingService` + 假 `IEnergyService` + 模拟 `ICraftingProvider` 跑 S1、S2、S3 的纯逻辑压测（各 2,000~5,000 tick，预热 500 tick）；
  - 使用 `((com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean()).getCurrentThreadAllocatedBytes()` 采集每 tick 分配字节数；
  - 打印结构化单行指标：`scenario`, `ticks`, `meanUs`, `p99Us`, `maxUs`, `allocBytesPerTick`, `pushCalls`, `simulateCalls`, `spuriousWakes`, `completedCopies`。
- **Phase 1 额外回归**：运行既有 `AdaptiveBatchDispatchStressTest`（`-PproviderAcceptance=true`），确保 A–E、R、RC0–RC5 与 5,000 tick 公平性门槛全绿，且非 2 的幂次容量调用比下降。

### Layer 3：真实游戏环境 GameTest（端到端正确性与 UI/热切换）

放在 `src/jdb/java/com/moakiee/ae2lt/debug/`，配独立 `scripts/tianshu-dispatch-test.init.gradle`（遵循仓库现有 `scripts/*-test.init.gradle` 惯例）：

- 新增 `TianshuDispatchOptimizationGameTests.java`：
  - 真实搭出成型天枢超算（控制器 + 端口 + 算力核心）、ME 驱动器、原版 `PatternProviderBlockEntity`、过载 `OverloadedPatternProviderBlockEntity`、普通箱子/漏斗/分子装配室；
  - **功能与隔离用例**：
    1. S4 混合产线全量验证（双天枢一开一关 + 原版 CPU + 过载供应器独立控制 + 阻挡/锁模式/分子装配室退单份）；
    2. 控制器左上角开关同步、NBT 存档重载保留、订单运行中动态热切换；
    3. 极小缓冲区单份兜底不卡单；
    4. 同 JVM 冷启动（`coldTick`）与闲置 60 tick 后二次开工（`warmTick`）耗时与额外等待 tick 记录。
  - **既有回归必跑**：天枢闭环测试、`GlobalBatchAdaptersGameTests`、`ProviderSchedulingGameTests`、`BigMixedProviderGameTests`。

### Layer 4：20 TPS 限速专用服整服压测（最终合入/发版验收）

直接复刻 [ProviderDedicatedServerBenchmark.java](../../src/jdb/java/com/moakiee/ae2lt/debug/ProviderDedicatedServerBenchmark.java) 和 `scripts/provider-dedicated-server-bench.init.gradle` 的成熟框架，新增：
- `src/jdb/java/com/moakiee/ae2lt/debug/TianshuDedicatedServerBenchmark.java`
- `scripts/tianshu-dedicated-server-bench.init.gradle`

#### 压测夹具写法要点
1. **开关与参数**（全通过 JVM `-D` 属性注入，方便自动化脚本批量跑对照）：
   - `-Dae2lt.tianshu.dedicatedBench=true`
   - `-Dae2lt.tianshu.scenario=S1|S2|S3|S4`
   - `-Dae2lt.tianshu.normalBatch=true|false`（控制天枢左上角开关）
   - `-Dae2lt.tianshu.bgMs=10|30|40|47|55`（五档背景负载）
   - `-Dae2lt.tianshu.setupTicks=120`、`-Dae2lt.tianshu.controlTicks=1200`、`-Dae2lt.tianshu.warmupTicks=200`、`-Dae2lt.tianshu.sampleTicks=5000`
2. **背景负载注入**：
   - 在 `ServerTickEvent.Pre`（`EventPriority.HIGHEST`）中用忙等消耗 `bgNanos`（模拟真实服实体/区块/模组背景负载），与 `ProviderDedicatedServerBenchmark` 保持完全一致。
3. **强制加载区块与自动回网模拟**：
   - 在 `ServerStartedEvent` 强制加载测试区块，按 `scenario` 搭建真实天枢多方块、ME 网络、供应器与目标容器；
   - 在 `ServerTickEvent.Post` 按固定随机种子（`SplittableRandom(20261213L + targetIndex)`）模拟外部机器匀速/变速加工并将产物回插入 ME 存储，确保基线与候选面对**完全同一份加工事件流**。
4. **必采集指标（每轮结束输出标准化汇总行）**：
   - **背景与工作期 MSPT**：`bgMean`, `bgP99`, `workMean`, `workP95`, `workP99`, `workMax`, `meanDelta`, `p99Delta`, `over50`, `over100`；
   - **TPS 窗口**：`minWindowTps`, `windowsBelow20`, `longestDropTicks`（1,200 tick 墙钟窗口、每 100 tick 步进）；
   - **吞吐与延迟**：`completedCopies`, `plannedCopies`, `throughputRatio`, `firstDispatchP99Tick`, `returnP99Tick`, `starvedCpus`；
   - **调用与内存**：`providerPushCalls`, `targetSimulateCalls`, `allocBytesPerTick`（`ThreadMXBean`）、`gcCount`, `gcPauseMs`；
   - **守恒校验**：结束时断言 `ME库存 + CPU库存 + 机器库存 == 初始总投入 + 理论总产出`（任何偏差直接 `System.exit(1)` 判失败）。

## 5. 已落地的测试入口、运行命令与改造前基线实测

以下测试与 20 TPS 专用服压测夹具已随本分支提交，默认模式下断言正确性/资源守恒并输出结构化指标；优化落地后传 `-Dae2lt.tianshu.acceptance=true` 即可开启严格验收门槛。

### 已落地文件

| 层级 | 文件 | 覆盖范围 |
|---|---|---|
| L1 探测基线与验收 | [ProviderTargetProbingTest.java](../../src/test/java/com/moakiee/ae2lt/logic/provider/ProviderTargetProbingTest.java) | 满载折半风暴与历史留存、非 2 的幂次单原料（21 份槽 / 100 份罐）、多原料共享单槽溢出守恒、全有或全无容器、稳态 64 份末尾探测统计 |
| L1 调度与过滤单测 | [TimeWheelSchedulerOptimizationTest.java](../../src/test/java/com/moakiee/ae2lt/crafting/timewheel/TimeWheelSchedulerOptimizationTest.java) · [TianshuNormalProviderBatchFilterTest.java](../../src/test/java/com/moakiee/ae2lt/crafting/timewheel/TianshuNormalProviderBatchFilterTest.java) | 1→2→4→8 退避与回料早唤醒、回灌抑制 vs 真实到货唤醒、优先队列与惰性取消、`adapterEpoch` 失效、局部适配器优先级与安全边界过滤 |
| L1/L2 调度压力与分配 | [TimeWheelDispatchStressBenchmarkTest.java](../../src/test/java/com/moakiee/ae2lt/crafting/timewheel/TimeWheelDispatchStressBenchmarkTest.java) | S1 高算力单大单（100,000 份）、S2 48 并发虚拟 CPU（40 阻塞 + 8 高速）、S3 512 任务共享原料回灌惊群、中途抛异常的能量与库存守恒 |
| L3 真实世界 GameTest | [TianshuDispatchOptimizationGameTests.java](../../src/jdb/java/com/moakiee/ae2lt/debug/TianshuDispatchOptimizationGameTests.java) · [tianshu-dispatch-test.init.gradle](../../scripts/tianshu-dispatch-test.init.gradle) | 双天枢与原版 AE2 CPU 隔离、过载供应器独立控制、全局适配器优先、阻挡/锁模式/分子装配室退单份、极小缓冲区单份兜底、多原料共享单槽溢出止血、运行中热切换与 NBT 重载 |
| L4 20 TPS 专用服压测 | [TianshuDedicatedServerBenchmark.java](../../src/jdb/java/com/moakiee/ae2lt/debug/TianshuDedicatedServerBenchmark.java) · [tianshu-dedicated-server-bench.init.gradle](../../scripts/tianshu-dedicated-server-bench.init.gradle) | 真实 7×7×7 成型天枢多方块 + `OverloadedController` + 原版 `PatternProviderBlockEntity` 阵列 + `Barrel` 目标，支持 `-PtianshuNormalBatch=true|false` 开关对照、五档背景负载（10/30/40/47/55 ms）+ 1,200 tick 滑动 TPS + `ThreadMXBean` 堆分配 + GC 停顿统计 |

### 运行命令

```powershell
# 1. 运行探测与调度压力基线测试（默认通过并打印基线指标）
.\gradlew.bat test --tests "com.moakiee.ae2lt.logic.provider.ProviderTargetProbingTest" --tests "com.moakiee.ae2lt.crafting.timewheel.TimeWheelDispatchStressBenchmarkTest" --info

# 2. Phase 1/2 优化落地后，开启严格验收门槛
.\gradlew.bat test -Dae2lt.tianshu.acceptance=true --tests "com.moakiee.ae2lt.logic.provider.ProviderTargetProbingTest" --tests "com.moakiee.ae2lt.crafting.timewheel.TimeWheelDispatchStressBenchmarkTest" --info

# 3. 运行真实世界 L3 GameTest（隔离/过载独立/全局优先/边界退单份/极小缓冲区/溢出止血/热切换与 NBT）
.\gradlew.bat --no-configuration-cache -I scripts/tianshu-dispatch-test.init.gradle runGameTestServer

# 4. 校验专用服压测夹具编译
.\gradlew.bat compileJdbJava

# 5. 运行 20 TPS 限速专用服压测（示例：S1 关/开 空闲档 10 ms / S2 繁忙档 40 ms）
.\gradlew.bat --no-configuration-cache -I scripts/tianshu-dedicated-server-bench.init.gradle -PtianshuScenario=S1 -PtianshuNormalBatch=false -PtianshuBgMs=10 -PtianshuProviders=32 runServer
.\gradlew.bat --no-configuration-cache -I scripts/tianshu-dedicated-server-bench.init.gradle -PtianshuScenario=S1 -PtianshuNormalBatch=true -PtianshuBgMs=10 -PtianshuProviders=32 runServer
.\gradlew.bat --no-configuration-cache -I scripts/tianshu-dedicated-server-bench.init.gradle -PtianshuScenario=S2 -PtianshuNormalBatch=true -PtianshuBgMs=40 -PtianshuBlockedJobs=40 -PtianshuFastJobs=8 runServer
```

### 改造前基线实测（2026-12-13，基线 `f85f6d79`）

在当前未优化代码上实测上述 L1/L2 套件，记录对比基线如下（专用服 L4 实测留待优化前后成对 5 轮交替采样）：

| 测项 | 实测基线结果 | 暴露的瓶颈与目标方向 |
|---|---|---|
| **S1**（100,000 份，16,384/t） | `ticks=7`，**`17.45 ms/tick`**，**`19.70 MB/tick`**，`energyModulates=100,000` | 逐份扣电、逐份 `cloneSingleCopy`、`quantum=32` 切片与冗余 `scaledInputs` |
| **S2**（48 并发：40 阻塞 + 8 高速，120t） | `fast=61,440/61,440`，`blockedAccepted=200`，**`blockedProbes=5,000`**，**`2.14 ms/tick`**，`1.09 MB/tick` | 满载固定 1-tick 轮询，探测/成功比达 25× |
| **S3**（128 忙到期 + 384 共享原料停泊，20t） | **`436.71 ms/tick`**，**`193.92 MB/tick`**，**`spuriousParkedReevals=3,932,160`** | **`reinject` 触发惊群误唤醒** + `unscheduleTask` 全 64 槽扫描 + `pollDueTask` 双遍历 |
| **Probing 满载目标**（容量 64，当前 0） | **`simulateCalls=8`**，`modulateCalls=0`，**`rememberedAfterFull=1`** | 满载同 tick 折半 8 次并将已学 `64` 清回 `1` |
| **Probing 非 2 的幂次单原料**（21 份槽 / 100 份罐） | 首访 `16/21`（6 次 `SIMULATE`）、`64/100`（8 次 `SIMULATE`） | 丢弃 `SIMULATE` 精确容量，单原料未一步填满 |
| **Probing 稳态 64 份**（80t） | `totalSim=410`，**`extraSteadySim=225`** | 普通模式缺少触顶抑制，稳态每 tick 末尾多撞 3 次失败探测 |

---

#### 最终验收执行纪律（防噪声误判）
- **5 对独立 JVM 交替对照**：每个重点场景（至少 S1 关/开、S2、S3）在相同硬件与相同 JVM 参数下，交替启动“基线 JVM / 候选 JVM”各 5 轮（共 10 进程），每轮稳态采样 $\ge 5,000$ tick。
- **五档背景分档**：以实测 `bgMean` ($B$) 分档，跨档两轮禁止横向比较。
- **反平均主义**：汇报中位数与极值范围（min~max），同时单独列出单轮失败次数；**单轮硬指标（正确性、守恒、20 TPS、over100 == 0）失败不可用中位数抵消**。
- **验收报告沉淀**：实测完成后，在该目录下补充 `benchmarks.md`（参照 [docs/provider-scheduling/benchmarks.md](../provider-scheduling/benchmarks.md)），记录精确 commit SHA、复现命令、5 对对照原始表与结论。
