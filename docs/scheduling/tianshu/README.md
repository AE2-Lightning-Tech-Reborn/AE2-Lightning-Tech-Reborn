# 天枢 CPU 调度与普通供应器自适应倍增文档

适用天枢超算 CPU（时间轮与多维主核大整数订单）的运行期调度、普通样板供应器自适应倍增及底层自适应探测。验收环境为 Minecraft 1.21.1、NeoForge 21.1.220、Java 21。

关联文档：[过载样板供应器调度](../provider/README.md) · [过载 ME 接口调度](../interface/README.md) · [天枢输入分配器](../../architecture/timewheel-input-allocation.zh-CN.md)

## 文档索引

| 文档 | 内容 | 核心关联代码 |
|---|---|---|
| [天枢 CPU 调度与推送机制](cpu-scheduling.md) | 池级自适应 quantum 与 tick 维护拆分、O(1) 任务轮、回滚唤醒抑制、`pushBulkForTask` 减负、有界退避与早唤醒、无线产线防误伤与类预热 | [TimeWheelCraftingCpuPool.java](../../../src/main/java/com/moakiee/ae2lt/crafting/timewheel/TimeWheelCraftingCpuPool.java) · [ProductiveDispatchScheduler.java](../../../src/main/java/com/moakiee/ae2lt/crafting/timewheel/ProductiveDispatchScheduler.java) · [Ae2LtTimeWheelCraftingCpuLogic.java](../../../src/main/java/com/moakiee/ae2lt/crafting/timewheel/Ae2LtTimeWheelCraftingCpuLogic.java) |
| [天枢普通样板供应器自适应倍增](normal-provider-adaptive-batch.md) | 仅限天枢 CPU 的局部组合适配器、控制器左上角开关（UI/Menu/Packet/NBT）、与 `BigCraftingService` 同步、过载独立控制与安全边界 | [TianshuNormalProviderBatchAdapter.java](../../../src/main/java/com/moakiee/ae2lt/crafting/timewheel/TianshuNormalProviderBatchAdapter.java) · [NormalProviderAdaptiveBatchEngine.java](../../../src/main/java/com/moakiee/ae2lt/logic/provider/NormalProviderAdaptiveBatchEngine.java) · [TianshuSupercomputerControllerBlockEntity.java](../../../src/main/java/com/moakiee/ae2lt/blockentity/TianshuSupercomputerControllerBlockEntity.java) |
| [自适应倍增探测机制](adaptive-probing.md) | `maxFitHint` 与 1 份满载鉴别、单原料一步直达与原生融合、普通模式满载保历史/触顶抑制/溢出强降、无线模式水库尾巴加速 | [AE2NativeMachineAdapter.java](../../../src/main/java/com/moakiee/ae2lt/logic/provider/AE2NativeMachineAdapter.java) · [ProviderTarget.java](../../../src/main/java/com/moakiee/ae2lt/logic/provider/ProviderTarget.java) · [OverloadedPatternProviderLogic.java](../../../src/main/java/com/moakiee/ae2lt/logic/provider/OverloadedPatternProviderLogic.java) |
| [验收标准与测试入口](acceptance-and-stress.md) | 正确性与隔离性红线、五档 20 TPS 整服预算、S1–S4 核心场景门槛与四层测试入口 | [TimeWheelDispatchStressBenchmarkTest.java](../../../src/test/java/com/moakiee/ae2lt/crafting/timewheel/TimeWheelDispatchStressBenchmarkTest.java) · [ProviderTargetProbingTest.java](../../../src/test/java/com/moakiee/ae2lt/logic/provider/ProviderTargetProbingTest.java) · [TianshuDedicatedServerBenchmark.java](https://github.com/AE2-Lightning-Tech-Reborn/AE2-Lightning-Tech-Reborn/blob/alpha/src/jdb/java/com/moakiee/ae2lt/debug/TianshuDedicatedServerBenchmark.java) |
| [基准复现与终审结果](benchmarks.md) | 全套复现命令、L1/L2/L3 终验汇总、20 TPS 专用服普通供应器（S1/S2）与无线产线（S3）五档对照及收口边界 | [TianshuDispatchOptimizationGameTests.java](https://github.com/AE2-Lightning-Tech-Reborn/AE2-Lightning-Tech-Reborn/blob/alpha/src/jdb/java/com/moakiee/ae2lt/debug/TianshuDispatchOptimizationGameTests.java) |

## 架构边界

1. **倍增范围限定在天枢 CPU**：不注册进 Thunderbolt 全局 `BatchProviderAdapters`，不影响原版 AE2 CPU、AdvancedAE CPU 与 NeoECO CPU。
2. **开关挂在天枢超算控制器左上角**：复用左侧 `SideButtonBar`（`TextureToggleButton.ButtonType.ADAPTIVE_BATCH`），按控制器实例独立持久化（默认关闭），同时控制时间轮与多维主核 `BigCraftingService`。
3. **过载样板供应器独立控制**：`OverloadedPatternProviderLogic` 实现原生 `IBatchCraftingProvider`，在 Thunderbolt 解析最前端即短路返回，不受天枢控制器开关影响。
4. **第三方全局批量适配器优先**：天枢局部适配器先委托 `BatchProviderAdapters.entries()`（MMCR / ExtendedAE Plus / Useless / NeoEco），均未命中时才兜底适配普通 `PatternProviderLogic`。
5. **安全退单份**：原版 `BlockingMode`、任何非 `NONE` 的 `LockCraftingMode`、`ICraftingMachine`（分子装配室等）以及未知自定义 `pushPattern` 子类均退回单份推送；不修改 Thunderbolt 公共 ABI。

## 收尾验收结论

- **L1/L2 探测与调度微基准**：满载探测 `SIMULATE` 降 75% 且历史不归零，单原料非 2 的幂次一步精准填满，多原料稳态多余探测降 99.1%；时间轮 S1 耗时降 82%+ / 扣电 100,000→22，S2 耗时降 85% / 空探降 88%，S3（512 任务共享原料停泊）由 436.71 ms/t 降至 0.20–0.30 ms/t、误唤醒 3,932,160→0。
- **L3 真实世界 GameTest**：天枢调度与无线整单套件 14/14、大整数订单套件 24/24 全部通过。
- **L4 20 TPS 限速专用服**：
  - 普通供应器阵列（S1/S2 五档 10/30/40/47/55 ms）：开启倍增后 S1 吞吐 3.38×（55,296/t）、堆分配 -98.6%、空闲/正常/繁忙/临界均稳守 20.00 TPS，五档全绿（`violations=[]`，`over100=0`），天枢稳态净耗时 `< 0.05–0.10 ms/t`。
  - 无线产线联调（S3 五档 4×64=256 台机器）：10/30/40 ms 档达 100.00% 理论上限（16,384/t、20.000 TPS、0 超 50 ms），47/55 ms 档达 99.94% / 99.83% 且单机偏斜基本清零，五档 `violations=[]`、`over100=0`、`starved=0`。
