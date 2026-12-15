# 自适应倍增探测机制

[返回总览](README.md) · [CPU 调度机制](cpu-scheduling.md) · [普通供应器自适应倍增](normal-provider-adaptive-batch.md) · [基准复现与结果](benchmarks.md)

本机制统一服务于过载样板供应器普通/无线模式以及天枢普通样板供应器自适应倍增，核心实现位于 [PushResult.java](../../../src/main/java/com/moakiee/ae2lt/logic/provider/PushResult.java)、[AE2NativeMachineAdapter.java](../../../src/main/java/com/moakiee/ae2lt/logic/provider/AE2NativeMachineAdapter.java)、[ProviderTarget.java](../../../src/main/java/com/moakiee/ae2lt/logic/provider/ProviderTarget.java) 与 [OverloadedPatternProviderLogic.java](../../../src/main/java/com/moakiee/ae2lt/logic/provider/OverloadedPatternProviderLogic.java)。

## 一、透出精确容量提示 `maxFitHint` 与 `partialUnderOneCopy`

- `PushResult` 与 `ProviderTarget.BatchChunk` 携带 `maxFitHint`（`-1` 未知、`0` 确认连 1 份都装不下、`> 0` 当前至多可装份数）和 `partialUnderOneCopy`（区分 `0 < simulated < amount[i]` 与全满 `simulated == 0`）。
- `AE2NativeMachineAdapter.pushPlannedCopies` 校验原料时：
  - `0 < simulated < scaled`：按 `fit = simulated / amounts[i]` 立刻返回精确 `maxFitHint`（`fit == 0` 时同时标记 `partialUnderOneCopy = true`，供天枢普通供应器适配器退回原版单份 `sendList` 兜底）。
  - `simulated == 0 && copies > 1`：仅对该失败原料追加 1 次单份 `SIMULATE` 鉴别；若 `< amounts[i]` 则确认目标已满返回 `maxFitHint = 0`（将满载探测从多轮折半压至 2 次单原料 `SIMULATE`），若 `>= amounts[i]` 则识别为“全有或全无型”容器返回 `hint = -1` 交回折半探测。
- `planOneCopy` 使用原始 `AEKey[] / long[]` 收集器消除装箱分配。

## 二、单原料一步直达与原生融合路径

- 适用条件：`PatternInputAcceptance.COMPLETE_BATCH`、`baseInputs.keys().length == 1`、`supportsBatch == true`、非 `ICraftingMachine`、非阻挡。
- `AE2NativeMachineAdapter.pushSingleInputDirect` 按电网可支付份数与目标上限钳位后，1 次 `SIMULATE` 算出精确 `fit = sim / amount0` 并直接 1 次 `MODULATE` 填满（非 2 的幂次容量如 21、100、1728 均一步命中）；遇全有或全无型容器经 1 份鉴别后平滑回落常规折半。
- 天枢普通供应器单活跃方向 + 单原料进一步走 `ProviderTarget.tryPushSingleInputNativeFused`，单次解析 `BlockEntity` / 缓存面 / 限制并直调原生适配器，消除重复解析与捕获 lambda。

## 三、多原料普通模式状态机（`NormalBatchState`）

多原料配方（`count >= 2`）继续保留渐进探测与 `COMPLETE_BATCH` 约束，防止多原料争抢最后空格塞爆 `sendList`：

1. **满载保历史与精准跳跃**：`maxFitHint == 0` 直接退出且不修改 `rememberedChunk`；`0 < maxFitHint < chunkCopies` 单调跳跃至 `maxFitHint`（受单次调用步数保护，防异常 `IItemHandler` 死循环）；`maxFitHint < 0` 保留折半回退。
2. **稳态触顶抑制**：推完 `rememberedChunk` 后后续扩探被拒时置 `growthCapped = true`，在 `NORMAL_GROWTH_REPROBE_INTERVAL = 60` tick 内跳过末尾必败探测，到期后自动恢复扩探以感知容器扩容。
3. **溢出强降止血**：常规热路径不枚举底层 `IItemHandler` 槽位；仅当 `MODULATE` 实际发生部分溢出时立即将 `rememberedChunk` 强降至 `1` 并冷却扩探 `NORMAL_OVERFLOW_REPROBE_COOLDOWN = 60` tick，余料安全进 `sendList` 零丢失。
4. **存档兼容**：`AdaptiveBatchSnapshot` 沿用原有 `rememberedChunk` 字段，触顶与冷却态仅存运行期。

## 四、无线模式探测增强

- `pushSameTickRamp` 首块被拒且 `maxFitHint == 0` 时确认为真满载，不进入 `backingOff` 折半。
- `pushReservoirRamp` 探索 `tail` 失败且收到 `0 < maxFitHint < attemptedTail` 时，直接收紧 `reservoirTailUpperExclusive` 并向 `hint` 跳跃。
- `BATCH_HISTORY_TTL` 保持 `100` tick，维持既有无线持久化过期契约不变。
