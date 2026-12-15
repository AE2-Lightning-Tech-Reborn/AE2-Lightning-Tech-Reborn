# 天枢 CPU 普通样板供应器自适应倍增

[返回总览](README.md) · [CPU 调度机制](cpu-scheduling.md) · [自适应探测](adaptive-probing.md) · [基准复现与结果](benchmarks.md)

当单个天枢超算控制器开启左上角**全局自适应倍增（实验性）**开关后，该天枢 CPU（时间轮与多维主核大整数订单）在向普通 AE2 `PatternProviderLogic` 推送外部容器处理样板时，会通过局部批量适配器自动合并为按目标机器容量探测的批量推送。

## 一、局部组合适配器与解析优先级

Thunderbolt `BatchProviderResolutionCache.resolve(provider, details, jobView, localAdapter)` 在 `provider instanceof IBatchCraftingProvider` 时直接返回原生实现，因此 `OverloadedPatternProviderLogic`（含扩展版）与 `MatrixPatternStorageBlockEntity` 天然绕过局部适配器，由自身开关独立控制。

当控制器开关关闭时，天枢向 `BatchExecutor.runBatchOnly` 传 `null`（零开销）；开启时传入 [TianshuNormalProviderBatchAdapter.java](../../../src/main/java/com/moakiee/ae2lt/crafting/timewheel/TianshuNormalProviderBatchAdapter.java)（绝不注册进全局 `BatchProviderAdapters`），解析顺序为：

1. 校验 `TimeWheelJobIntegrations.isAvailable(provider)`；
2. 按原优先级遍历 Thunderbolt 全局 `BatchProviderAdapters.entries()`（MMCR / ExtendedAE Plus / Useless / NeoEco 等保持原最高优先级与各自缓存语义）；
3. 全局适配器均返回 `null` 时，交由 [NormalProviderAdaptiveBatchEngine.java](../../../src/main/java/com/moakiee/ae2lt/logic/provider/NormalProviderAdaptiveBatchEngine.java) 兜底适配普通 `PatternProviderLogic`。

## 二、资格判定与安全边界

`NormalProviderAdaptiveBatchEngine` 保守判定，任一边界不满足即退回单份推送：

- **供应器类型与宿主**：精确匹配 `provider.getClass() == PatternProviderLogic.class` 且满足 `PatternProviderLogicAccessor`（显式排除 `OverloadedPatternProviderLogic` 与未知自定义 `pushPattern` 子类），宿主位于有效 `ServerLevel` 与 `BlockPos`。
- **样板过滤**：要求 `details.supportsPushInputsToExternalInventory()`；排除 `AdvancedAECompat.isDirectional(details)`、`OverloadedProviderOnlyPatternDetails` 及 `ExecuteLoopPattern`；查询容量和实际推送时均校验当前样板列表，样板撤下或替换后旧端点立即报零容量并拒绝写入，恢复等价样板后自动恢复。
- **运行态与模式守卫**：`sendList` 非空、网格未激活、`isBusy()`、`isBlocking()`、`LockCraftingMode != NONE`、`getCraftingLockedReason() != NONE` 时均不走多份倍增；相邻目标为 `ICraftingMachine`（如分子装配室）时 `ProviderTarget.supportsBatch == false`，自动退单份。
- **极小缓冲区单份兜底**：使用 `PatternInputAcceptance.COMPLETE_BATCH` 防止污染 `sendList`。若探测返回 `partialUnderOneCopy`（目标非满但剩余空间不足以原子容纳整 1 份，例如单份 128 进 64 格单槽箱），端点直接委托一次原版 `logic.pushPattern(pattern, oneCopyTemplate)` 慢喂，防止原本可完成的配方或闭环包装样板卡单。
- **不重复扣电**：原版 `PatternProviderLogic.pushPattern` 不额外扣除供应器侧 AE，能量由 CPU 侧 `BatchExecutor`（时间轮）或 `BigProviderDispatcher`（大整数订单）按实际 `accepted` 统一扣除，引擎不调用 `PowerCostUtil.consumeRaw`。

## 三、状态生命周期与执行热路径

- **弱引用隔离**：`PatternProviderLogic` 经 Mixin 维护以控制器的 `NormalProviderAdaptiveBatchEngine` 为弱键的 `WeakHashMap`，实现控制器间端点严格隔离、卸载自动释放、不写入供应器 NBT；同一控制器的时间轮与大整数订单共享探测历史。
- **缓存失效**：关闭倍增、取消或释放后 CPU 池排空、移除控制器或重载 NBT 时，立即清理当前 tick 的解析结果与已初始化端点记录。
- **快路径优化**：
  - `ProviderNormalDispatch` 用 6 元定长数组 `targetsByDir[dir.ordinal()]` 替代动态集合；
  - 单活跃方向 + 单原料优先走 `ProviderTarget.tryPushSingleInputNativeFused`，单次解析目标面与限制并直调 `AE2NativeMachineAdapter.pushPlannedCopies`（零捕获 lambda）；
  - 多目标通过 `ProviderNormalDispatch.dispatchBatch` 均分份额并遵循 `AE2LTCommonConfig.batchCopyLimitedBlocks` 1024 上限，罕见并发溢出写入 `sendList` 并触发 `invokeSendStacksOut()`；成功后调用 `invokeOnPushPatternSuccess` 并唤醒网格 tick。

## 四、与 `BigCraftingService` 同步及控制器开关数据流

- **大整数订单同步**：[BigCraftingService.java](../../../src/main/java/com/moakiee/ae2lt/crafting/big/BigCraftingService.java) 每次派发读取 `TimeWheelCraftingCpuPool.normalProviderBatchEngine()` 传入 [BigProviderDispatcher.java](../../../src/main/java/com/moakiee/ae2lt/crafting/big/BigProviderDispatcher.java)，解析顺序保持 `Useless/NeoEco BigInteger` → 原生 `IBatchCraftingProvider` → 全局 `BatchProviderAdapters` → 天枢普通供应器引擎；不入 `adapters` 缓存，运行中热切换次 tick 生效。
- **数据流与 UI**：
  - 实体（[TianshuSupercomputerControllerBlockEntity.java](../../../src/main/java/com/moakiee/ae2lt/blockentity/TianshuSupercomputerControllerBlockEntity.java)）：`adaptiveBatchNormalProviders`（默认 `false`，NBT 键 `AdaptiveBatchNormalProviders`），切换时同步 `cpuPool` 并递增 `adapterEpoch` 立即失效跨 tick `nonBatchTasks`。
  - 菜单与网络（[TianshuSupercomputerControllerMenu.java](../../../src/main/java/com/moakiee/ae2lt/menu/TianshuSupercomputerControllerMenu.java)、[TianshuControllerActionPacket.java](../../../src/main/java/com/moakiee/ae2lt/network/TianshuControllerActionPacket.java)）：通过 `DataSlot` 与 `TOGGLE_ADAPTIVE_BATCH_NORMAL_PROVIDERS` 同步，成型前后均可切换。
  - 客户端界面（[TianshuSupercomputerControllerScreen.java](../../../src/main/java/com/moakiee/ae2lt/client/tianshu/TianshuSupercomputerControllerScreen.java)）：左上角 `SideButtonBar` 复用 `TextureToggleButton.ButtonType.ADAPTIVE_BATCH` 图标，显示中英日双态实验性提示。
