# 天枢 CPU 调度优化与普通供应器自适应倍增设计

本目录沉淀天枢超算 CPU 下单后调度优化、普通样板供应器自适应倍增（限定天枢 CPU）以及底层自适应探测升级的完整设计，供后续开发与交接直接落地。

- **基线分支**：`experiment/auto-closed-loop`（Minecraft 1.21.1 / NeoForge 21.1.220 / Java 21 / Thunderbolt `2.0.4-experimental`）
- **关联现状文档**：过载供应器现有调度与压测基线见 [docs/provider-scheduling/README.md](../provider-scheduling/README.md)；天枢输入分配器见 [docs/timewheel-input-allocation.zh-CN.md](../timewheel-input-allocation.zh-CN.md)。

## 文档索引

| 文档 | 内容 | 核心关联代码 |
|---|---|---|
| [天枢 CPU 调度与推送性能优化](cpu-scheduling.md) | 池级自适应 quantum 与 tick 维护拆分、$O(1)$ 任务轮选取/取消、抑制 `reinject` 误唤醒、`pushBulkForTask` 减负、满载有界退避 + 早唤醒、跨 tick 非批量缓存 | [TimeWheelCraftingCpuPool.java](../../src/main/java/com/moakiee/ae2lt/crafting/timewheel/TimeWheelCraftingCpuPool.java) · [ProductiveDispatchScheduler.java](../../src/main/java/com/moakiee/ae2lt/crafting/timewheel/ProductiveDispatchScheduler.java) · [Ae2LtTimeWheelCraftingCpuLogic.java](../../src/main/java/com/moakiee/ae2lt/crafting/timewheel/Ae2LtTimeWheelCraftingCpuLogic.java) |
| [天枢普通样板供应器自适应倍增](normal-provider-adaptive-batch.md) | 仅限天枢 CPU 的局部组合适配器、天枢控制器左上角开关（UI/Menu/Packet/NBT）、过载供应器独立控制、兼容边界与验收用例 | [TianshuSupercomputerControllerBlockEntity.java](../../src/main/java/com/moakiee/ae2lt/blockentity/TianshuSupercomputerControllerBlockEntity.java) · [TianshuSupercomputerControllerScreen.java](../../src/main/java/com/moakiee/ae2lt/client/tianshu/TianshuSupercomputerControllerScreen.java) · [TianshuControllerActionPacket.java](../../src/main/java/com/moakiee/ae2lt/network/TianshuControllerActionPacket.java) |
| [自适应倍增探测算法升级](adaptive-probing.md) | 透出 `SIMULATE` 精确容量提示 `maxFitHint`、单原料配方一步直达、普通模式满载不抹历史 + 触顶抑制、无线模式水库尾巴加速收敛 | [AE2NativeMachineAdapter.java](../../src/main/java/com/moakiee/ae2lt/logic/provider/AE2NativeMachineAdapter.java) · [ProviderTarget.java](../../src/main/java/com/moakiee/ae2lt/logic/provider/ProviderTarget.java) · [OverloadedPatternProviderLogic.java](../../src/main/java/com/moakiee/ae2lt/logic/provider/OverloadedPatternProviderLogic.java) |
| [验收标准与服务器压测指南](acceptance-and-stress.md) | 正确性一票否决、五档 20 TPS 整服时间预算、S1–S4 核心压测场景门槛、已落地的四层测试入口与改造前实测基线 | [TimeWheelDispatchStressBenchmarkTest.java](../../src/test/java/com/moakiee/ae2lt/crafting/timewheel/TimeWheelDispatchStressBenchmarkTest.java) · [ProviderTargetProbingTest.java](../../src/test/java/com/moakiee/ae2lt/logic/provider/ProviderTargetProbingTest.java) · [TianshuDedicatedServerBenchmark.java](../../src/jdb/java/com/moakiee/ae2lt/debug/TianshuDedicatedServerBenchmark.java) |
| [阶段实测与迭代基准日志](benchmarks.md) | 各阶段及阶段四持续优化的基线对照、命令、有效收益与回退实验记录 | — |

## 已敲定的产品与架构决策

1. **倍增作用范围限定在天枢 CPU**：不注册进 Thunderbolt 全局 `BatchProviderAdapters`，不影响原版 AE2 CPU、AdvancedAE CPU 与 NeoECO CPU。
2. **开关放在天枢超算控制器左上角**：复用控制器界面左侧 `SideButtonBar`（`TextureToggleButton.ButtonType.ADAPTIVE_BATCH`），按单个天枢控制器实例独立持久化，默认关闭。
3. **过载样板供应器由自身开关独立控制**：`OverloadedPatternProviderLogic` 实现原生 `IBatchCraftingProvider`，在 Thunderbolt 解析最前端即短路返回，其 `adaptiveBatchEnabled` 不受天枢控制器开关影响。
4. **保持第三方全局批量适配器优先**：天枢局部适配器采用组合包装，先委托 `BatchProviderAdapters.entries()`（MMCR / ExtendedAE Plus / Useless / NeoEco），均未命中时才兜底适配普通 `PatternProviderLogic`。
5. **不修改 Thunderbolt 源码或公共 ABI**：全部改造收敛在 AE2LT 仓内。

## 建议实施顺序（交接路线）

三部分解耦，建议按依赖关系分 3 个独立阶段开发与验证：

1. **Phase 1 — 探测底层升级（[adaptive-probing.md](adaptive-probing.md)）** — **已完成**
   - 已落地 `maxFitHint` + 1 份满载鉴别 + `partialUnderOneCopy` 透出、单原料一步直达、普通模式满载保历史 + 触顶抑制 + 溢出强降回 `1` 并冷却扩探、无线模式满载保护与水库尾巴加速；`ProviderTargetProbingTest`（`-Dae2lt.tianshu.acceptance=true`）、`logic.provider.*` 与 `adaptiveBatchStress`（`-PproviderAcceptance=true`）全绿，详见 [benchmarks.md](benchmarks.md#phase-1-探测底层升级实测对照)。
2. **Phase 2 — 天枢 CPU 调度性能优化（[cpu-scheduling.md](cpu-scheduling.md)）** — **已完成**
   - 已落地池级自适应 quantum（单候选直通 + 多候选 `32..512`）、每 tick 一次性维护拆分、$O(1)$ `pollDueTask` / 惰性 `unscheduleTask`、抑制 `reinject` 回灌误唤醒 + 平滑预取窗口、`pushBulkForTask` 批量扣电与按需扁平提取、满载有界退避（`1->2->4->8`）+ 产物回流早唤醒、跨 tick 非批量缓存（绑定 `providerRevision + adapterEpoch + overloadedToggleEpoch`）与 `CraftingDispatch` 惰性激活；402 项 `crafting.timewheel.*` 与 `-Dae2lt.tianshu.acceptance=true` 全部通过（S3 `436.71 -> 0.20 ms/t`、误唤醒 `3,932,160 -> 0`、S1 `17.45 -> 2.44 ms/t`、扣电 `100,000 -> 22`、S2 空探 `5,000 -> 600`），详见 [benchmarks.md](benchmarks.md#phase-2-天枢-cpu-调度性能优化实测对照)。
3. **Phase 3 — 天枢普通供应器自适应倍增与控制器开关（[normal-provider-adaptive-batch.md](normal-provider-adaptive-batch.md)）** — **已完成**
   - 已落地 `NormalProviderAdaptiveBatchEngine` + 天枢局部组合适配器 `TianshuNormalProviderBatchAdapter`（不进全局注册表、全局适配器优先、原版供应器不重复扣电、极小缓冲区单份退回原版、多原料溢出强降止血）、控制器左上角 `SideButtonBar` 开关（NBT/Menu/Packet/Screen + 中英文本地化）；L1（417 项含 `TianshuNormalProviderBatchFilterTest`）与 L3 真实世界 `TianshuDispatchOptimizationGameTests`（6/6）全绿，详见 [benchmarks.md](benchmarks.md#phase-3-普通供应器自适应倍增与左上角开关实测验收)。
4. **Phase 4 — 数据驱动持续深挖与 20 TPS 五档终验（[benchmarks.md](benchmarks.md#phase-4-数据驱动持续深挖与迭代日志)）** — **已完成（触达边际效应）**
   - Round 0：修复 `sawBatchProvider()` 跨 tick 缓存误判（L4 S1 吞吐 `3.38×`、分配 `-98.4%`、GC `-96.7%`）；
   - Round 1~4：落地普通供应器单方向零分配快路径 + `planOneCopy` 零装箱、空槽虚拟 CPU 短路 + 复用 `ScheduledCpu` + 批量回灌抑制、`bulkExtract` 单槽零 `HashMap` 快路径 + `pushBulkForTask` 去包装遍历、以及单目标单原料原生融合推送（S2 `meanDelta -28.9%` / `p99Delta -85.7%`）；
   - Round 5~6：连续两轮热点实验呈现边际递减并按纪律回退；完整 20 TPS 限速专用服五档背景负载（`10 / 30 / 40 / 47 / 55 ms`，1,200t 滑动 TPS 窗口）全部 **`violations=[]`**（空闲/正常/繁忙/临界均稳守 `20.00 TPS`，`over100 == 0`，天枢稳态净耗时 `< 0.05~0.10 ms/t`）。

## 实施前可二次确认的细节

- **阻挡模式默认策略**：文档默认“原版 `BlockingMode` 开启时禁用多份倍增，退回单份推送”，以防改变玩家用阻挡模式控单份的习惯；若后续希望放开，可作为独立配置项扩展。
- **多维主核 `BigCraftingService`**：一期优先覆盖时间轮 `TimeWheelCraftingCpuPool`；若希望大整数精确订单在同一控制器下行为完全一致，Phase 3 可顺带让 `BigProviderDispatcher.resolve` 在开关开启时复用同一套 `TianshuNormalProviderBatchResolver`。
