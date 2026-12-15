# 过载样板供应器调度与性能文档

适用普通版与扩展版过载样板供应器。验收环境为 Minecraft 1.21.1、NeoForge 21.1.220、Java 21。

## 文档索引

| 文档 | 内容 | 关联代码 |
|---|---|---|
| [调度与回收规则](dispatch.md) | 相邻/无线、普通/快速、均分与机器并行数、冷态错峰、软预算、AUTO 回收与缓存刷新规则 | [OverloadedPatternProviderLogic.java](../../../src/main/java/com/moakiee/ae2lt/logic/provider/OverloadedPatternProviderLogic.java) |
| [机器适配说明](machine-adaptation.md) | Mekanism、Industrial Foregoing 侧面权限、输入保护与回收补偿边界 | [ProviderOutputRecoveryGameTests.java](https://github.com/AE2-Lightning-Tech-Reborn/AE2-Lightning-Tech-Reborn/blob/alpha/src/jdb/java/com/moakiee/ae2lt/logic/provider/ProviderOutputRecoveryGameTests.java) |
| [压力模型与门槛](stress-model.md) | 512 目标自适应批量模型（A–E、R、RC0–RC5）、吞吐、调用比与公平性断言 | [AdaptiveBatchDispatchStressTest.java](../../../src/test/java/com/moakiee/ae2lt/logic/provider/AdaptiveBatchDispatchStressTest.java) |
| [整服性能验收标准](acceptance.md) | 五档背景负载预算、吞吐、延迟、冷启动与最终验收口径 | [ProviderSchedulingGameTests.java](https://github.com/AE2-Lightning-Tech-Reborn/AE2-Lightning-Tech-Reborn/blob/alpha/src/jdb/java/com/moakiee/ae2lt/debug/ProviderSchedulingGameTests.java) |
| [基准复现与终审结果](benchmarks.md) | 全套复现命令、5 对独立 JVM 交替对照、全规模矩阵、20 TPS 专用服实测与无线短窗口验收 | [ProviderDedicatedServerBenchmark.java](https://github.com/AE2-Lightning-Tech-Reborn/AE2-Lightning-Tech-Reborn/blob/alpha/src/jdb/java/com/moakiee/ae2lt/debug/ProviderDedicatedServerBenchmark.java) |
| 玩家指南 | 游戏内设置与连接说明 | [普通版](../../../src/main/resources/assets/ae2lt/ae2guide/_zh_cn/overloaded-network/overloaded-pattern-provider.md) · [扩展版](../../../src/main/resources/assets/ae2lt/ae2guide/_zh_cn/overloaded-network/extended-overloaded-pattern-provider.md) |

## 收尾验收结论

- **正确性与周期短窗口**：修复停工/短单空档误学与无线冷退避周期短窗口相位锁死，多 CPU 多样板短单首份等待 p99 降至 ≤1 tick，`4 × 64` 同 JVM 复工 `warmExtraTicks` 降至 0；无线逐台/均分 × 单份/批量 × 普通/快速共 8 组在 `-PproviderWindowAcceptance=true` 下 8/8 命中 20/20 相位且持续开放 ≤40 tick 恢复；`logic.provider.*`（`-PproviderAcceptance=true`）227/227、`adaptiveBatchStress` 12/12、28 项机器适配与 4 项过滤回收全通过。
- **整服耗时与分配**：统一目标面缓存、预规划输入数组、合并 `saveChanges()` 并消除复工惊群后，`4 × 64` 5 对独立 JVM 对照中位数 `meanDelta` 由 6.040 降至 **4.745 ms**（-21.4%）、`p99Delta` 降至 **5.313 ms**（-24.4%）、`coldTick` 由 147.09 降至 **42.11 ms**（-71.4%）、`warmDelta` 降至 **8.231 ms**（5/5 ≤15 ms）、分配降 **27.6%**；`1 × 1` 至 `16 × 64` 全规模矩阵 10/10 通过，`64 × 16` 与 `1 × 1,024` 由基线 0/5 断供提升至 4/5 满载通过（耗时降 23%–27%、分配降 22%–24%）。
- **20 TPS 限速专用服**：`4 × 64`（256 目标）在空闲/正常/繁忙/临界四档背景（9.2–46.4 ms）均维持 **20.0 TPS**，五档全程 `over100 = 0`、`starved = 0`，过载档（54.0 ms）平滑限流至 54.61% 吞吐且极差 1.13×。
- **已知边界与取舍**：
  1. 新 JVM 首次启动的 `coldDelta`（4×64 中位数 41.7 ms）受冷 JVM 解释执行与首次能力路由底噪限制；同 JVM 复工 `warmDelta` 已稳定在 8.23 ms。
  2. 20 TPS 专用服高背景档位下，`ProviderDispatchBudget` 优先保住 20.0 TPS 与较高产线吞吐（繁忙 93.6%、临界 76.0%、过载 54.6%），对应 `meanDelta` 高于纯预算表 0.78–1.93 ms。
  3. 多副产物直接槽位扫描实验经实测收益 <1%（剩余 ~96% 分配位于 `InvWrapper` 与 `ExternalStorageFacade` 边界），已回退未保留。
