# 天枢 CPU 调度与自适应探测文档

[← 文档目录](../../README_zh_CN.md)

适用天枢超算 CPU（时间轮与多维主核大整数订单）的运行期调度和过载样板供应器自适应探测。普通 AE2 样板供应器由原有单份推送路径处理。验收环境为 Minecraft 1.21.1、NeoForge 21.1.220、Java 21。

关联文档：[过载样板供应器调度](../provider/README.md) · [过载 ME 接口调度](../interface/README.md) · [天枢输入分配器](../../architecture/tianshu/input-allocation.md)

## 文档索引

| 文档 | 内容 | 核心关联代码 |
|---|---|---|
| [天枢 CPU 调度与推送机制](cpu-scheduling.md) | 池级自适应 quantum 与 tick 维护拆分、O(1) 任务轮、回滚唤醒抑制、`pushBulkForTask` 减负、有界退避与早唤醒、无线产线防误伤与类预热 | [TimeWheelCraftingCpuPool.java](../../../src/main/java/com/moakiee/ae2lt/crafting/timewheel/TimeWheelCraftingCpuPool.java) · [ProductiveDispatchScheduler.java](../../../src/main/java/com/moakiee/ae2lt/crafting/timewheel/ProductiveDispatchScheduler.java) · [Ae2LtTimeWheelCraftingCpuLogic.java](../../../src/main/java/com/moakiee/ae2lt/crafting/timewheel/Ae2LtTimeWheelCraftingCpuLogic.java) |
| [自适应倍增探测机制](adaptive-probing.md) | `maxFitHint` 与 1 份满载鉴别、单原料一步直达与原生融合、普通模式满载保历史/触顶抑制/溢出强降、无线模式水库尾巴加速 | [AE2NativeMachineAdapter.java](../../../src/main/java/com/moakiee/ae2lt/logic/provider/AE2NativeMachineAdapter.java) · [ProviderTarget.java](../../../src/main/java/com/moakiee/ae2lt/logic/provider/ProviderTarget.java) · [OverloadedPatternProviderLogic.java](../../../src/main/java/com/moakiee/ae2lt/logic/provider/OverloadedPatternProviderLogic.java) |
| [验收标准与测试入口](acceptance-and-stress.md) | 正确性与隔离性红线、五档 20 TPS 整服预算、S1–S4 核心场景门槛与四层测试入口 | [TimeWheelDispatchStressBenchmarkTest.java](../../../src/test/java/com/moakiee/ae2lt/crafting/timewheel/TimeWheelDispatchStressBenchmarkTest.java) · [ProviderTargetProbingTest.java](../../../src/test/java/com/moakiee/ae2lt/logic/provider/ProviderTargetProbingTest.java) · [TianshuDedicatedServerBenchmark.java](https://github.com/AE2-Lightning-Tech-Reborn/AE2-Lightning-Tech-Reborn/blob/alpha/src/jdb/java/com/moakiee/ae2lt/debug/TianshuDedicatedServerBenchmark.java) |
| [基准复现与终审结果](benchmarks.md) | 全套复现命令、L1/L2/L3 终验汇总、20 TPS 专用服普通供应器（S1/S2）与无线产线（S3）五档对照及收口边界 | [TianshuDispatchOptimizationGameTests.java](https://github.com/AE2-Lightning-Tech-Reborn/AE2-Lightning-Tech-Reborn/blob/alpha/src/jdb/java/com/moakiee/ae2lt/debug/TianshuDispatchOptimizationGameTests.java) |

## 架构边界

1. **普通供应器**：天枢不再为普通 AE2 `PatternProviderLogic` 提供自适应批量兜底，继续走单份推送路径。
2. **第三方适配器**：时间轮和大整数订单仍查询 Thunderbolt 注册的 `BatchProviderAdapters`，由各附属适配器决定是否匹配供应器。
3. **过载样板供应器**：`OverloadedPatternProviderLogic` 实现原生 `IBatchCraftingProvider`，新放置的供应器默认开启，并保留每台供应器独立关闭能力；已有存档保留写入的开关值，缺少旧字段时按原默认关闭读取。
4. **安全边界**：不修改 Thunderbolt 公共 ABI；过载供应器继续遵守自身的阻挡、锁定与机器接收能力判定。
