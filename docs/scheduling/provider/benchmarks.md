# 供应器基准复现与终审结果

[返回总览](README.md) · [验收标准](acceptance.md) · [压力模型](stress-model.md) · [调度规则](dispatch.md)

测试环境：Minecraft 1.21.1、NeoForge 21.1.220、Java 21。以下命令均在仓库根目录用 PowerShell 执行。

## 复现命令

```powershell
# 1. 行为单测、无线周期窗口验收、512 目标压力测试与调度微基准
.\gradlew.bat test --tests "com.moakiee.ae2lt.logic.provider.*"
.\gradlew.bat test --tests "com.moakiee.ae2lt.logic.provider.ProviderSchedulingTest" -PproviderAcceptance=true --rerun
.\gradlew.bat test --tests "*wirelessFindsPeriodicWindow" -PproviderWindowAcceptance=true --rerun
.\gradlew.bat adaptiveBatchStress -PproviderAcceptance=true --rerun
.\gradlew.bat --no-configuration-cache -I scripts/runtime-cost-audit.init.gradle runProviderCostAudit

# 2. 真实服务端调度 GameTest（基础回归 / 严格 5,000t 验收 / 独立回收对照）
.\gradlew.bat --no-configuration-cache -I scripts/provider-scheduling-test.init.gradle -PproviderGroups=4 -PproviderTargets=256 runGameTestServer
.\gradlew.bat --no-configuration-cache -I scripts/provider-scheduling-test.init.gradle -PproviderAcceptance=true -PproviderGroups=4 -PproviderTargets=256 runGameTestServer
.\gradlew.bat --no-configuration-cache -I scripts/provider-scheduling-test.init.gradle -PproviderReturnBench=true runGameTestServer

# 3. 机器适配回归与 20 TPS 限速专用服五档背景负载
.\gradlew.bat --no-configuration-cache -I scripts/provider-machine-adaptation-test.init.gradle runGameTestServer
.\gradlew.bat --no-configuration-cache -I scripts/provider-dedicated-server-bench.init.gradle -PproviderBgMs=8.5 runServer
```

**夹具参数说明：**
- 调度夹具（[ProviderSchedulingGameTests.java](https://github.com/AE2-Lightning-Tech-Reborn/AE2-Lightning-Tech-Reborn/blob/alpha/src/jdb/java/com/moakiee/ae2lt/debug/ProviderSchedulingGameTests.java)）支持 `providerGroups ∈ {1, 4, 16, 64}`、`providerTargets ∈ [1, 1024]`（须整除组数）、`providerFast`（默认 `true`）、`providerFiltered`（默认 `true`）与 `providerAcceptance`（默认 `false`）。基础模式跑 200 预热 + 600 稳态 + 60 闲置 + 40 同 JVM 复工；严格模式增加 5,000 tick 停机背景对照并将稳态延长至 5,000 tick，输出 `PROVIDER_BENCH` 与 `PROVIDER_TIME`。
- 独立回收对照（[ProviderReturnBenchGameTests.java](https://github.com/AE2-Lightning-Tech-Reborn/AE2-Lightning-Tech-Reborn/blob/alpha/src/jdb/java/com/moakiee/ae2lt/debug/ProviderReturnBenchGameTests.java)）在独立 JVM 中用同一组 32 个 27 槽木桶依次测 `single_filtered`、`single_unfiltered`（26 空槽）和 `multi_byproduct_filler`（2 产物 + 19 槽未列杂物 + 2 台慢机），输出 `PROVIDER_RETURN_BENCH`。
- 专用服夹具（[ProviderDedicatedServerBenchmark.java](https://github.com/AE2-Lightning-Tech-Reborn/AE2-Lightning-Tech-Reborn/blob/alpha/src/jdb/java/com/moakiee/ae2lt/debug/ProviderDedicatedServerBenchmark.java)）在 20 TPS 限速服务器下以 `providerBgMs` 注入五档背景耗时，测 1,200 tick 滑动墙钟 TPS、净增量与单机公平性。

## 2026-12-13 终审验收结果

以下为基线 `4b515163`（调度代码等同 `3fab19f9`）与最终优化版本（`ff2c72a5` / `91370669`）的同机实测结果。各组交替对照均列**中位数（最小–最大范围）**与**逐轮通过数**。

### 1. 5 对独立 JVM 交替对照（`B1, C1 … B5, C5`）

**`4 × 64` 快速、严格过滤（`-PproviderAcceptance=true`，5,000t 对照 + 200t 预热 + 5,000t 稳态 + 60t 闲置 + 40t 同 JVM 复工）：**

| 指标（门槛） | 基线 `4b515163`（5 轮） | 最终版（5 轮） | 变化 |
|---|---:|---:|---|
| `meanDelta`（≤5.0 ms） | 6.040 (5.930–6.404) [0/5] | **4.745 (4.415–4.768) [5/5]** | **-21.4%** |
| `p99Delta`（≤10.0 ms） | 7.028 (6.982–7.285) [5/5] | **5.313 (4.999–5.558) [5/5]** | **-24.4%** |
| `coldTick`（≤50.0 ms） | 147.086 (135.921–150.051) [0/5] | **42.106 (29.073–43.466) [5/5]** | **-71.4%** |
| `coldDispatch`（ms） | 141.518 (131.349–142.932) | **35.139 (24.329–39.104)** | **-75.2%** |
| `coldDelta`（≤15.0 ms） | 146.712 (135.516–149.638) [0/5] | 41.722 (28.694–43.044) [0/5] | -71.6%（冷 JVM 解释底噪） |
| `warmTick` / `warmDelta`（ms） | 20.220 / 19.808 (16.654–21.422) | **8.617 / 8.231 (7.038–10.774) [5/5 ≤15]** | **-58.4%** |
| `warmExtraTicks` | 129 (128–132) | **0 (0–1)** | 消除闲置误学拖尾 |
| `extraTicks`（≤5） | 7 (6–7) [0/5] | **5 (2–6) [4/5]** | 中位数达标 |
| `bytesMean`（B/tick） | 968,828 (946,873–990,063) | **701,728 (701,649–734,643)** | **-27.6%** |
| `peak`（≤100 ms） | 147.086 (135.921–150.051) [0/5] | 101.336 (52.947–127.363) [2/5] | 3 轮出现单次稳态 GC 停顿 |

- 全部 10 轮均 `missedCycles = 0`、`steadyCompleted = 81,920,000/81,920,000`、`returnP99 = 1`、`tail = [2,2,2,2]`、`warmTail = [2,2,2,2]`、`firstWaitMax ≤ 1`。

**1,024 目标大集群（`64 × 16` 与 `1 × 1,024` 快速，600t 稳态 + 同 JVM 复工）：**

| 场景 | 指标 | 基线 `4b515163`（5 轮） | 最终版（5 轮） | 变化 |
|---|---|---:|---:|---|
| `64 × 16` | 通过轮数 / `missedCycles` | **0 / 5**，16,078 (11,350–28,315) | **4 / 5**，**0 (0–2)** | 1 轮因单次 268 ms GC 缺 2 组次 |
| `64 × 16` | `mean` / `p99`（ms） | 27.107 / 31.796 | **20.917 / 24.126** | **-22.8% / -24.1%** |
| `64 × 16` | `coldDispatch` / `warmupMax`（ms） | 78.006 / 97.141 | **15.118 / 53.735** | **-80.6% / -44.7%** |
| `64 × 16` | `warmTick`（ms）/ `warmExtra` | 未完成 wave1 | **11.811 (11.556–12.121) / 1** | 5/5 <15 ms |
| `64 × 16` | `extraTicks` / `bytesMean` | 151 / 3,564,711 B/t | **13 (11–18) / 2,718,877 B/t** | 5/5 ≤20 / **-23.7%** |
| `1 × 1,024` | 通过轮数 / `missedCycles` | **0 / 5**，557 (480–575) | **4 / 5**，**0 (0–1)** | 1 轮因单次 159 ms GC 缺 1 次 |
| `1 × 1,024` | `mean` / `p99`（ms） | 26.716 / 30.194 | **19.579 / 22.894** | **-26.7% / -24.2%** |
| `1 × 1,024` | `coldDispatch` / `warmupMax`（ms） | 59.721 / 65.073 | **13.880 / 42.622** | **-76.8% / 5/5 `warmupOver50=0`** |
| `1 × 1,024` | `warmTick`（ms）/ `warmExtra` | 39.282 / 151 | **31.814 / 2 (2–2)** | 复工拖尾 151 → 2 |
| `1 × 1,024` | `extraTicks` / `bytesMean` | 127 / 3,388,986 B/t | **13 (12–15) / 2,652,962 B/t** | 5/5 ≤20 / **-21.7%** |

**独立回收对照（`-PproviderReturnBench=true`，5 对均 5/5 通过）：**

| 场景 | 指标 | 基线 `4b515163`（5 轮） | 最终版（5 轮） | 变化 |
|---|---|---:|---:|---|
| `single_filtered` | `dispatchMean` / `tickMean`（ms） | 0.335 / 1.254 | **0.263 / 1.034** | -21.5% / -17.5% |
| `single_filtered` | `bytesMean`（B/tick） | 17,529 (17,493–17,625) | **14,968 (12,460–15,106)** | **-14.6%** |
| `single_unfiltered` | `dispatchMean` / `tickMean`（ms） | 0.241 / 1.200 | **0.149 / 0.981** | -38.2% / -18.3% |
| `single_unfiltered` | `bytesMean`（B/tick） | 15,207 (15,172–15,588) | **12,904 (10,370–12,914)** | **-15.1%** |
| `multi_byproduct_filler` | `dispatchMean` / `tickMean`（ms） | 0.427 / 1.575 | **0.308 / 1.162** | -27.9% / -26.2% |
| `multi_byproduct_filler` | `bytesMean`（B/tick） | 36,729 (36,463–37,126) | **29,698 (25,064–29,768)** | **-19.1%** |

### 2. 全规模矩阵（600t 稳态 + 同 JVM 复工）

| 场景 | 结果 | `mean` / `p99`（ms） | `coldDispatch` / `warmTick`（ms） | `extra` / `warmExtra` | `bytesMean`（B/t） | `returnP99` / `tail` |
|---|---|---:|---:|---:|---:|---|
| `1 × 1` 快速 | PASS | 0.825 / 1.813 | 8.063 / 1.139 | 0 / 0 | 4,086 | 1 / [2] |
| `1 × 6` 快速 | PASS | 0.464 / 1.555 | 7.981 / 1.442 | 0 / 0 | 15,003 | 1 / [2] |
| `1 × 6` 普通 | PASS | 0.815 / 1.956 | 13.079 / 2.793 | 1 / 0 | 14,926 | 1 / [4] |
| `1 × 16` 快速 | PASS | 0.808 / 2.160 | 14.580 / 2.161 | 1 / 0 | 39,698 | 1 / [2] |
| `1 × 64` 快速 | PASS | 1.427 / 3.381 | 11.738 / 5.232 | 1 / 0 | 167,369 | 1 / [2] |
| `1 × 64` 普通 | PASS | 1.610 / 3.123 | 18.173 / 4.803 | 1 / 0 | 164,060 | 1 / [4] |
| `1 × 64` 快速无过滤 | PASS | 1.222 / 3.531 | 12.178 / 3.078 | 1 / 0 | 172,123 | 1 / [2] |
| `1 × 256` 快速 | PASS | 5.450 / 6.973 | 15.214 / 11.405 | 2 / 0 | 713,020 | 1 / [4] |
| `1 × 512` 快速 | PASS | 9.490 / 11.671 | 12.202 / 18.414 | 3 / 1 | 1,333,089 | 1 / [8] |
| `16 × 64` 快速 | PASS | 19.520 / 23.223 | 16.160 / 11.237 | 16 / 1 | 2,705,502 | 1 / 全部 2 |

- 10 / 10 全部 `missedCycles = 0`、`firstWaitMax ≤ 1`，且 `1 × 1` 至 `1 × 512` 全程 `over50 = 0`、`warmupOver50 = 0`。

### 3. 20 TPS 限速专用服五档背景负载（`4 × 64` 快速，256 目标）

每档 120t 稳定 + 1,200t 背景对照 + 200t 预热 + 1,400t 稳态，滑动 1,200t 墙钟 TPS 窗口每 100t 移动一次：

| 档位（实测背景 B） | `controlTps` | 工作 `mean` / `p99` / `max`（ms） | `meanDelta`（上限） | `p99Delta`（上限） | `over50` / `over100` | `minTps1200`（<20 窗口） | 稳态吞吐 | 最慢/最快单机（饥饿） | `coldTick` / `coldDelta` | 未达标项 |
|---|---:|---|---:|---:|---:|---:|---:|---|---:|---|
| 空闲（9.215 ms） | 20.00 | 14.178 / 15.791 / 52.650 | **4.962** (≤5) | **5.820** (≤10) | 1 / **0** | **20.00** (0/3) | **100.00%** | 89,600 / 89,600 (0) | 65.441 / 56.226 | `coldTick`, `coldDelta` |
| 正常（29.201 ms） | 20.00 | 33.982 / 35.438 / 59.762 | 4.781 (≤4) | **5.426** (≤8) | 7 / **0** | **20.00** (0/3) | **100.00%** | 89,600 / 89,600 (0) | 90.567 / 61.366 | `meanDelta`, `coldTick`, `coldDelta` |
| 繁忙（39.228 ms） | 20.00 | 43.920 / 44.810 / 73.000 | 4.692 (≤3) | **4.807** (≤5) | 7 / **0** | **20.00** (0/3) | **93.59%** | 79,296 / 86,208 (0) | 99.771 / 60.542 | `meanDelta` |
| 临界（46.357 ms） | 20.00 | 49.995 / 51.436 / 53.343 | 3.638 (≤2) | **1.303** (≤3) | 786 / **0** | **19.95** (0/3) | **75.98%** | 63,552 / 70,208 (0) | 96.992 / 50.635 | `meanDelta` |
| 过载（54.007 ms） | 18.46 | 56.932 / 57.739 / 65.675 | 2.926 (≤1) | 3.181 (≤2) | 1400 / **0** | 17.52 (3/3) | **54.61%** | 45,248 / 51,264 (0) | 96.078 / 42.071 | `meanDelta`, `p99Delta` |

- 五档全程 `over100 = 0`、`starved = 0`；空闲、正常、繁忙、临界均守住 **20.0 TPS**；高负载软预算限流下 256 台机器极差仅 **1.09×–1.13×**。正常/繁忙/临界/过载 `meanDelta` 略超净增量表，原因是 `ProviderDispatchBudget` 在 45 ms（90%）前优先保吞吐，临界/过载发配预算（`target/12`、`target/25`）叠加网格与回收约占 0.8 ms。

### 4. 512 目标压力套件、单测与微基准汇总

- `adaptiveBatchStress -PproviderAcceptance=true`：**12 / 12 全通过**（RC1 普通 100.00% / 快速 99.02%，RC3 均 100.00%，RC5 均 100.00%；5,000t 模型 A–E 吞吐 100%，D 调用比两档均为 380.27%，R 吞吐普通 90.08% / 快速 99.70%）。
- `test -PproviderAcceptance=true`：**全仓库 1,711 项通过**（含短单首份 p99 ≤1/2 tick、错峰提速与 4 供应器模拟时钟降载恢复）。
- `provider-machine-adaptation-test`：**28 / 28 通过**；`provider-return-filter-test`：**4 / 4 通过**。
- `runProviderCostAudit`：`return-snapshot` 0.0 B/call、`return-sweep` 0.00 B/tick、`dispatch-cost` 0.52 B/visit、`patternHashCalls = 0`。

### 5. 无线推送周期短窗口验收（2026-12-14）

[ProviderSchedulingTest.wirelessFindsPeriodicWindow](../../../src/test/java/com/moakiee/ae2lt/logic/provider/ProviderSchedulingTest.java) 对单目标先持续拒收 500 tick，随后在 `[500, 10000)` 仅 `tick % 20 == phase` 开放（另测持续开放恢复），覆盖逐台/均分 × 普通/快速 × 单份/批量共 8 组：

| 投料方式 | 速度 | 请求 | 基线持续等待 / 命中相位 | 修复后持续等待（tick） | 修复后命中相位 | 修复后最长相位等待（tick） |
|---|---|---|---:|---:|---|---:|
| 逐台 | 普通 | 单份、批量 | 33 / 仅相位 13 | 24 | 20/20（`missed=[]`） | 765 |
| 逐台 | 快速 | 单份、批量 | 33 / 仅相位 12、13 | 24 | 20/20（`missed=[]`） | 765 |
| 均分 | 普通 | 单份 | 9 / 仅相位 9 | 1 | 20/20（`missed=[]`） | 742 |
| 均分 | 快速 | 单份 | 4 / 仅相位 4、14 | 3 | 20/20（`missed=[]`） | 373 |
| 均分 | 普通、快速 | 批量 | 26 / 仅相位 6 | 30 | 20/20（`missed=[]`） | 771 |

`-PproviderWindowAcceptance=true` 8/8 通过，`-PproviderAcceptance=true` 供应器单测 227/227 与 `adaptiveBatchStress` 12/12 全部通过。

## 已验证未采纳的实验

- **多副产物直接槽位扫描（已回退）**：在 `AllowedOutputFilter` 中预建 `Item` 身份索引并跳过 `KeyCounter` / `SIMULATE` 直接按槽位提取。实测 `multi_byproduct_filler` 分配仅 24,590 → 24,503 B/tick（-0.35%）、耗时反而略升（0.191 → 0.231 ms），`4 × 64` 仅降 3.2%。剩余约 96% 分配来自原版/NeoForge `InvWrapper`（`ItemStack` 拷贝）与 AE2 `ExternalStorageFacade` 物理边界，收益落入边际区间，未保留代码。
