# 自适应倍增探测算法升级设计

## 背景与目标

当前 AE2LT 在 `ProviderTarget` 中存在两套自适应批量探测实现：
- **普通相邻模式**（`ProviderTarget.pushPattern`，[ProviderTarget.java:424-505](../../src/main/java/com/moakiee/ae2lt/logic/provider/ProviderTarget.java)）：仅记录单个 `rememberedChunk`，无锁顶、无满载保护。
- **无线模式**（`ProviderTarget.pushPatternStep`，[ProviderTarget.java:601-1012](../../src/main/java/com/moakiee/ae2lt/logic/provider/ProviderTarget.java) + `WirelessBatchCadence`）：具备 `provenChunk`、锁顶、水库模式（`H, H, tail`）与节拍器。

随着天枢 CPU 普通样板供应器自适应倍增接入普通模式路径（[normal-provider-adaptive-batch.md](normal-provider-adaptive-batch.md)），普通模式探测的高频 `SIMULATE` 浪费与历史抹杀问题会被放大。本文档设计一套低风险的探测升级方案，同时惠及过载样板供应器普通模式、天枢普通供应器倍增，以及无线模式的尾巴收敛速度。

---

## 现有探测的 5 个核心痛点

1. **丢弃了 `SIMULATE` 已算出的精确容量**：`AE2NativeMachineAdapter.pushPlannedCopies` 调用 `target.insert(keys[i], scaled, Actionable.SIMULATE)` 已经得到精确可接收数量 `simulated`，却在 `simulated < scaled` 时直接丢弃并返回 `PushResult.REJECTED`，迫使上层盲目用 `copies / 2` 或多 tick 二分去猜。
2. **普通模式满载产生“折半风暴”并抹杀历史记忆**：`rememberedChunk = 64` 时，只要某 tick 目标机器正好满载，`pushPattern` 会在同 tick 内连续执行 `64 -> 32 -> 16 -> 8 -> 4 -> 2 -> 1` 共 7 次全原料 `SIMULATE`，最后还调用 `rememberBatchChunk(pattern, 1)` 将学到的 `64` 清回 `1`，下一 tick 被迫从 `1` 重新爬坡。
3. **普通模式无触顶抑制，稳态必多撞一次失败探测**：`pushPattern` 推完 `rememberedChunk` 后，只要 `ownedCopies < maxCopies` 就会再试一次 `nextChunk = ownedCopies` 直到撞墙才 `break`；面对非 2 的幂次容量（如单槽 64 / 每份 3 个 = 21 份）还会出现 `16 -> 剩余 5 -> 下 tick 16 失败折半到 8` 的长期锯齿震荡。
4. **单原料与多原料未区分**：单原料配方不存在“多原料独立 `SIMULATE` 争抢同一个空格”的问题，却被迫走同一套盲猜探测。
5. **`BATCH_HISTORY_TTL = 100` tick（5 秒）偏短**：慢速配方（100~400 tick）或间歇下单容易反复过期清零并触发 `batchHistoryDirty` 写盘。

---

## 升级方案设计

### 一、透出 `SIMULATE` 容量提示 `maxFitHint`

涉及类：`PushResult`、`AE2NativeMachineAdapter`、`ProviderTarget`、`OverloadedPatternProviderLogic`

1. **扩展结果类型**：
   - 在 `PushResult` 与 `ProviderTarget.BatchChunk` 增加 `int maxFitHint`（约定：`-1` 表示无容量提示 / 未知；`0` 表示已确认当前连 1 份都装不下；`> 0` 表示本次探测证明目标当前至多能装 `maxFitHint` 份，且严格 `< requestedCopies`）。
2. **`AE2NativeMachineAdapter.pushPlannedCopies` 计算 `maxFitHint`**：
   - 校验阶段遍历原料 `i = 0 .. count - 1`：
     - `long simulated = target.insert(keys[i], scaled, Actionable.SIMULATE);`
     - 若 `simulated >= scaled`，继续下一原料。
     - 若 `0 < simulated < scaled`：
       - 计算 `long fit = simulated / amounts[i]`；
       - 若 `fit == 0`（例如目标仅剩 2 格空位，但 1 份需 3 个），说明当前物理剩余空间已不足 1 份，直接返回 `PushResult.rejectedWithHint(0)`。
       - 若 `fit > 0`，记录下界提示 `hint = Math.min(hint, fit)`；**可选择继续或直接早停返回 `PushResult.rejectedWithHint((int) fit)`**（直接早停只需再试一次 `fit`，省去后续原料的多余 `SIMULATE`）。
     - 若 `simulated == 0`：
       - 存在两种可能：① 目标真的已满（占 99% 情况）；② 目标是“全有或全无型”容器，仅因 `copies` 太大返回 `0`，实际能接小份数。
       - **1 份快速鉴别**：当 `copies > 1` 时，仅对该失败原料 `keys[i]` 追加一次 `target.insert(keys[i], amounts[i], Actionable.SIMULATE)`：
         - 若 `< amounts[i]`：**100% 证明当前连 1 份都放不下**，返回 `PushResult.rejectedWithHint(0)`！
         - 若 `>= amounts[i]`：确认为全有或全无型目标，返回 `PushResult.REJECTED`（`hint = -1`），交回上层走折半回退。
   - 效果：容量 64 的机器满载时，从 **7 次全原料 `SIMULATE`** 直接降为 **2 次单原料 `SIMULATE`**，且明确告诉上层“是满载，不是缩容”。

### 二、单原料配方一步直达快路径（`baseInputs.keys().length == 1`）

涉及类：`AE2NativeMachineAdapter`、`ProviderTarget`

- **适用条件**：`inputAcceptance == PatternInputAcceptance.COMPLETE_BATCH`、`baseInputs.keys().length == 1`、目标 `supportsBatch == true`、非 `ICraftingMachine`、非受阻挡状态。
- **执行流程**：
  1. 计算安全上界 `long cappedCopies = Math.min(maxCopies, Math.min(targetCopyLimit, Long.MAX_VALUE / Math.max(1L, amount0)))`（同时受电网可支付份数约束 `PowerCostUtil.maxAffordableCopies`，若单次 `SIMULATE` 需防极端模组容器溢出，可对非 `unbounded` 目标设温和上界如 `Math.min(cappedCopies, 65_536)` 或保留多轮循环）。
  2. 执行 1 次 `long sim = target.insert(key0, amount0 * cappedCopies, Actionable.SIMULATE)`。
  3. 计算 `long fit = sim / amount0`：
     - `fit > 0`：直接执行 1 次 `MODULATE(key0, amount0 * fit)`，单步精确填满（非 2 的幂次容量如 21、100、1728 均 1 步精准命中，0 失败探测、0 锯齿震荡）。
     - `fit == 0 && sim == 0 && cappedCopies > 1`：用 1 份 `SIMULATE` 鉴别是否为“全有或全无型”容器；若是则退回常规折半探测，否则直接确认已满返回 `0`。
- **安全边界**：因为只有 1 种输入 key，不存在“多原料共享同一空格导致先插 A 占满、后插 B 进 `sendList`”的风险；若 `MODULATE` 意外少于 `SIMULATE`（极罕见竞态），现有溢出逻辑仍照常把差额写入 `overflow` / `sendList`，绝不丢料。

### 三、多原料普通模式探测升级（`ProviderTarget.pushPattern`）

涉及类：`ProviderTarget`

在保留多原料渐进探测（防止多原料同时看中同一空格把大批量塞进 `overflow`）的前提下，升级 `pushPattern` 的状态转移：

1. **利用 `maxFitHint` 短路与精准跳跃**：
   - `chunk.maxFitHint() == 0`：目标确认已满，**直接 `break` 退出，绝不折半、绝不修改 `rememberedChunk`**。
   - `chunk.maxFitHint() > 0 && chunk.maxFitHint() < chunkCopies`：下一步直接设 `nextChunk = chunk.maxFitHint()`（不再傻等 `chunkCopies / 2` 猜多轮），且只在单次调用内最多跟进 1~2 次提示跳跃，防止异常容器导致死循环。
   - `chunk.maxFitHint() < 0`（全有或全无型目标）：保留原有 `chunkCopies / 2` 折半逻辑。
2. **补齐触顶抑制（`cappedUntilTick`）与溢出强降止血**：
   - 为普通模式每个 `(target, pattern)` 维护轻量结构 `NormalBatchState`（替代裸 `Integer`）：
     - `int rememberedChunk = 1`
     - `boolean growthCapped`
     - `long nextGrowthProbeTick`
   - 当某次调用中已成功推完 `rememberedChunk`、后续扩探被拒（或经 `hint` 恰好塞满且剩余已无法再接）时，置 `growthCapped = true` 并设置 `nextGrowthProbeTick = gameTick + GROWTH_REPROBE_INTERVAL`（建议 `60` tick）。
   - 在 `growthCapped && gameTick < nextGrowthProbeTick` 期间：推完 `rememberedChunk`（或 `hint` 补满）后直接结束本次调用，**不再每次末尾白撞一次注定失败的 `SIMULATE`**；到达 `nextGrowthProbeTick` 后自动允许再向上探一次，及时感知机器升级/容器扩容。
   - **溢出强降止血（零热路径开销）**：若多原料推送在 `MODULATE` 阶段发生部分溢出（`!chunk.fullyInserted()` / `!overflow.isEmpty()`，典型原因包括无过滤容器多原料争抢最后一个空格或模组容器 `SIMULATE` 与 `MODULATE` 行为不一致），**不按 `chunkCopies / 2` 软回退，而是立刻将 `rememberedChunk` 强降为 `1`、置 `growthCapped = true` 并冷却 `OVERFLOW_REPROBE_COOLDOWN`（建议 `60` tick）**，避免下一 tick 继续把大块塞爆 `sendList`。明确**不在常规热路径额外枚举 `IItemHandler` 槽位**，仅在真实发生溢出时做零成本惩罚止血。
3. **区分“真满载”与“非满但装不下整 1 份”**：
   - 在 `AE2NativeMachineAdapter.pushPlannedCopies` 中，若第 `i` 个原料满足 `0 < simulated < amounts[i]`（即 `fit == 0` 且 `simulated > 0`），说明目标并非全满，而是剩余空间不足以原子塞入整 1 份（例如单份需求 128 个物品但机器单格上限 64）。
   - 结果通过明确标记（如 `partialUnderOneCopy = true` 或区分 `hint == 0` 的细分状态）透出给上层，供天枢普通供应器适配器决定是否退回一次原版 `VANILLA_SINGLE_COPY` 兜底，避免原本原版能靠 `sendList` 慢喂的配方在开启倍增后卡单。
4. **历史记忆持久化兼容性**：
   - `AdaptiveBatchSnapshot` 继续兼容原有 `rememberedChunk` 字段；`growthCapped` 与 `nextGrowthProbeTick` 为纯运行期加速状态，无需改动现有存档格式。

### 四、无线模式探测微调（`ProviderTarget.pushPatternStep`）

无线模式现有状态机（`provenChunk` + `reservoirMode` + `WirelessBatchCadence`）已很成熟，保持主结构不动，仅做两处低风险增强：

1. **消费 `maxFitHint` 加速水库尾巴收敛**：
   - 在 `pushSameTickRamp` 首块 `H` 被拒且 `chunk.maxFitHint() == 0` 时，确认为机器真满而非容量缩水，不进入 `backingOff` 折半（仅通知节拍器失败退避）。
   - 在 `pushReservoirRamp` 探索 `tail` 失败时，若 `0 < chunk.maxFitHint() < attemptedTail`，直接用 `maxFitHint` 收紧 `reservoirTailUpperExclusive = Math.min(upper, hint + 1)` 并将下次候选跳向 `hint`，把跨多 tick 的二分收敛压缩到 1~2 次。
2. **放宽空闲过期时间**：
   - 评估将 `BATCH_HISTORY_TTL` 从 `100` tick 放宽到 `400~600` tick（20~30 秒），减少慢速机器刚学完容量就过期重置与反复标记 `batchHistoryDirty` 的开销（需回归验证既有 `ProviderSchedulingGameTests` 中依赖 TTL 过期的测试用例是否写死 100 tick，若有则按配置/常数对齐测试）。

---

## 安全边界与注意事项

- **多原料共享空格保护**：单原料直达快路径**严格限定 `baseInputs.keys().length == 1`**；多原料配方（`count >= 2`）继续受 `rememberedChunk` / 渐进倍增与 `COMPLETE_BATCH` 约束；平时不枚举底层 `IItemHandler` 槽位，一旦发生 `overflow` 则立即强降 `rememberedChunk = 1` 并冷却扩探，防止反复塞爆 `sendList`。
- **极小缓冲区单份兜底**：`0 < simulated < amounts[i]` 必须与“目标全满（`simulated == 0`）”区分透出，确保依赖原版 `sendList` 慢喂的超大单份配方不会因 `COMPLETE_BATCH` 卡单。
- **全有或全无型模组容器**：凡是 `simulated == 0` 且 `copies > 1` 的情况，必须经 1 份 `SIMULATE` 鉴别，确保这类容器不会误判为“已满”，仍能平滑退化到折半探测找到真实容量。
- **单次调用探测上限**：为防止异常第三方 `IItemHandler` 每次返回前后矛盾的 `simulated` 造成循环，`pushPattern` 中 `hint` 跳跃应严格要求 `nextChunk < chunkCopies`（单调递减），确保单次调用必然在有限步内终止。
- **电网能量一致性**：单原料直达快路径在 `MODULATE` 前必须按最终 `fit` 校核电网能量（`PowerCostUtil.maxAffordableCopies`），不超额扣电。

---

## 验证计划

1. **单元测试（`ProviderTarget` / `AE2NativeMachineAdapter`）**：
   - 满载目标（容量 64，当前剩余 0）：验证普通模式单次访问仅触发 2 次 `SIMULATE`，且 `rememberedChunk` 仍保持 `64`（不被清回 `1`）。
   - 非 2 的幂次容量（单槽 64、每份需 3 个 → 上限 21 份；以及容量 100 份）：验证单原料 1 步命中 `21` / `100`，多原料经 `maxFitHint` 1 次回跳即命中且无锯齿震荡。
   - 全有或全无型模拟容器（`copies > 16` 时 `SIMULATE` 返回 `0`，`copies <= 16` 返回全额）：验证 1 份鉴别能正确识别并折半收敛到 `16`。
   - 多原料共享 1 个空格的普通箱子：验证不走单原料快路径，不产生大规模 `sendList` 溢出。
   - 触顶抑制：验证稳态持续喂料时跳过末尾必败探测，且容器动态扩容后在 `GROWTH_REPROBE_INTERVAL` 内恢复扩探。
2. **既有回归压测**：
   - 运行 `AdaptiveBatchDispatchStressTest`（`-PproviderAcceptance=true`）与 `ProviderSchedulingGameTests`，确认过载供应器无线与普通模式所有既有验收指标不退化。

---

## 落地状态与实现取舍（Phase 1 已完成）

- **已落地文件**：
  - `PushResult.java`：新增 `maxFitHint`（`-1` 未知 / `0` 满载 / `> 0` 容量提示）与 `partialUnderOneCopy`（区分 `0 < simulated < amount[i]` 与全满 `simulated == 0`），保留双参数构造器向后兼容。
  - `AE2NativeMachineAdapter.java`：`pushPlannedCopies` 新增 `maxFitHint` 计算、1 份满载鉴别（`simulated == 0 && copies > 1` 仅追加 1 次单份 `SIMULATE` 识别全有或全无型容器）、`partialUnderOneCopy` 透出，以及单原料一步直达快路径 `pushSingleInputDirect`。
  - `ProviderTarget.java`：普通模式替换为 `NormalBatchState`（满载 `maxFitHint == 0` 保留历史不折半、单原料直达 + 全有或全无降级、`maxFitHint` 精准跳跃、稳态触顶抑制 `NORMAL_GROWTH_REPROBE_INTERVAL = 60` tick、部分溢出强降 `rememberedChunk = 1` + `NORMAL_OVERFLOW_REPROBE_COOLDOWN = 60` tick）；无线模式在 `pushSameTickRamp` / `pushReservoirRamp` 消费 `maxFitHint == 0` 避免误退避，并在水库尾巴搜索消费 `maxFitHint` 收紧上界与跳转。
  - `OverloadedPatternProviderLogic.java`：普通模式接入 `singleInputDirect` 与 `PowerCostUtil.maxAffordableCopies` 能量钳位，普通/无线模式统一经 `BatchChunk.fromPushResult` 透传容量提示。
- **相对初稿的明确取舍**：
  - **无线 `BATCH_HISTORY_TTL` 保持 `100` tick**：既有持久化过期测试 `ProviderTargetTest.expiredBatchQueriesMarkPersistenceDirtyWithoutRepeatedChanges` 强约束了 100 tick 过期契约，保留该值确保既有无线测试与持久化语义零破坏。
  - **溢出策略演进**：`ProviderTargetTest` 中原有两条假定溢出后保留/折半 `rememberedChunk` 的断言已按强降止血底线同步更新为强降回 `1` 并冷却扩探。
  - **测试基建**：`build.gradle` 的 `test` 任务已补充透传 `-Dae2lt.tianshu.acceptance`（及 `-PtianshuAcceptance`）至测试 JVM。
- **实测对照**：详见 [benchmarks.md](benchmarks.md#phase-1-探测底层升级实测对照)。
