# 过载样板供应器调度与性能文档

适用普通版与扩展版过载样板供应器。验收环境为 Minecraft 1.21.1、NeoForge 21.1.220、Java 21。

## 2026-12-14 无线推送短窗口修复结论

基线 `20122e9f` 下，目标持续拒收 500 tick 后每 20 tick 开放 1 tick 时，逐台和均分的单份、批量、普通、快速共 8 组各只能命中 1～2 个相位。现已在 [ProviderWirelessDispatch](../../src/main/java/com/moakiee/ae2lt/logic/provider/ProviderWirelessDispatch.java) 与 [WirelessBatchCadence](../../src/main/java/com/moakiee/ae2lt/logic/provider/WirelessBatchCadence.java) 中对冷态退避上限加入有界错峰：
- 逐台模式 `ConnectionState.onPushFail`：达上限 40 tick 时改用 39 tick（`gcd(39, 20) = 1`）。
- 均分单份 `recordRejection`：普通档达 40 tick 用 39 tick；快速档达 10 tick 每 4 次插入一次 9 tick（空探增幅 2.56%）。
- 均分批量 `batchRetryAfter`：仅对无成功记录（`!hasSuccess`）的纯冷目标在退避达 40+ tick 时钳至 39 tick，不干扰活跃慢机与 Model E 的 `MAX_COVERAGE_TICKS = 100` 批量学习与调用预算。

三条严格验收全部通过：`wirelessFindsPeriodicWindow`（`-PproviderWindowAcceptance=true`）8/8 全命中 20/20 相位且持续开放 1–30 tick 恢复（≤40 tick），`com.moakiee.ae2lt.logic.provider.*`（`-PproviderAcceptance=true`）227/227 通过，`adaptiveBatchStress`（`-PproviderAcceptance=true`）12/12 通过。详见[各模式实测与验收方法](periodic-window.md)。

```powershell
.\gradlew.bat --offline test --rerun '-PproviderWindowAcceptance=true' --tests '*wirelessFindsPeriodicWindow'
.\gradlew.bat --offline test --rerun '-PproviderAcceptance=true' --tests 'com.moakiee.ae2lt.logic.provider.*'
.\gradlew.bat --offline adaptiveBatchStress --rerun '-PproviderAcceptance=true'
```

## 文档索引

| 文档 | 内容 | 关联代码 |
|---|---|---|
| [调度与回收规则](dispatch.md) | 相邻/无线、普通/快速、均分与机器并行数、软预算、AUTO 回收与缓存刷新规则 | [OverloadedPatternProviderLogic.java](../../src/main/java/com/moakiee/ae2lt/logic/provider/OverloadedPatternProviderLogic.java) |
| [机器适配说明](machine-adaptation.md) | Mekanism、Industrial Foregoing 侧面权限、输入保护与回收补偿边界 | [ProviderOutputRecoveryGameTests.java](../../src/jdb/java/com/moakiee/ae2lt/logic/provider/ProviderOutputRecoveryGameTests.java) |
| [压力模型与门槛](stress-model.md) | 512 目标自适应批量模型（A–E、R、RC0–RC5）、吞吐、调用比与公平性断言 | [AdaptiveBatchDispatchStressTest.java](../../src/test/java/com/moakiee/ae2lt/logic/provider/AdaptiveBatchDispatchStressTest.java) |
| [整服性能验收标准](acceptance.md) | 五档背景负载预算、吞吐、延迟、冷启动与最终验收口径 | [ProviderSchedulingGameTests.java](../../src/jdb/java/com/moakiee/ae2lt/debug/ProviderSchedulingGameTests.java) |
| [基准复现与终审结果](benchmarks.md) | 全套复现命令、5 对独立 JVM 交替对照、全规模矩阵与 20 TPS 专用服实测 | [ProviderDedicatedServerBenchmark.java](../../src/jdb/java/com/moakiee/ae2lt/debug/ProviderDedicatedServerBenchmark.java) |
| 玩家指南 | 游戏内设置与连接说明 | [普通版](../../src/main/resources/assets/ae2lt/ae2guide/_zh_cn/overloaded-network/overloaded-pattern-provider.md) · [扩展版](../../src/main/resources/assets/ae2lt/ae2guide/_zh_cn/overloaded-network/extended-overloaded-pattern-provider.md) |

## 2026-12-13 调度优化收尾结论

- **正确性与响应**：修复停工/短单空档误学，多 CPU 多样板短单首份等待 p99 由 82 tick 降至 ≤1 tick，`4 × 64` 同 JVM 复工 `warmExtraTicks` 由 132 降至 0；`adaptiveBatchStress -PproviderAcceptance=true`（12/12）、`ProviderSchedulingTest -PproviderAcceptance=true`、1,711 项单测、28 项机器适配与 4 项过滤回收全通过。
- **整服耗时与分配**：统一目标面缓存、预规划输入数组、合并 `saveChanges()` 并消除复工惊群后，`4 × 64` 5 对独立 JVM 对照中位数 `meanDelta` 由 6.040 降至 **4.745 ms**（-21.4%）、`p99Delta` 降至 **5.313 ms**（-24.4%）、`coldTick` 由 147.09 降至 **42.11 ms**（-71.4%）、`warmDelta` 降至 **8.231 ms**（5/5 ≤15 ms）、分配降 **27.6%**；`1 × 1` 至 `16 × 64` 全规模矩阵 10/10 通过，`64 × 16` 与 `1 × 1,024` 由基线 0/5 断供提升至 4/5 满载通过（耗时降 23%–27%、分配降 22%–24%）。
- **20 TPS 限速专用服**：`4 × 64`（256 目标）在空闲/正常/繁忙/临界四档背景（9.2–46.4 ms）均维持 **20.0 TPS**，五档全程 `over100 = 0`、`starved = 0`，过载档（54.0 ms）平滑限流至 54.61% 吞吐且极差 1.13×。
- **已知边界与取舍**：
  1. 新 JVM 首次启动的 `coldDelta`（4×64 中位数 41.7 ms）受冷 JVM 解释执行与首次能力路由底噪限制；同 JVM 复工 `warmDelta` 已稳定在 8.23 ms。
  2. 20 TPS 专用服高背景档位下，`ProviderDispatchBudget` 优先保住 20.0 TPS 与较高产线吞吐（繁忙 93.6%、临界 76.0%、过载 54.6%），对应 `meanDelta` 高于纯预算表 0.78–1.93 ms。
  3. 多副产物直接槽位扫描实验经实测收益 <1%（剩余 ~96% 分配位于 `InvWrapper` 与 `ExternalStorageFacade` 边界），已回退未保留。
