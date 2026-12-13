# 供应器无线推送周期窗口验收

[复现命令](README.md) · [调度规则](dispatch.md) · [压力模型](stress-model.md)

[ProviderSchedulingTest.wirelessFindsPeriodicWindow](../../src/test/java/com/moakiee/ae2lt/logic/provider/ProviderSchedulingTest.java) 每 tick 调用实际无线调度器的 `prepare` 和单份或批量推送入口。只有一台目标，关闭时返回 `SOFT_FAIL`。批量路径请求 64 份，剩余量首次减少即记为成功。

每种配置用全新的调度状态运行一次持续开放和 20 次单相位模拟。前 500 tick 拒收，随后在 `[500, 10000)` 内仅 `tick % 20 == phase` 时接收，每个相位有 475 次机会。到第一次成功或观测期结束时停止。

## 2026-12-14 基线与修复前后对照

基线生产代码 `20122e9f`。下表等待时间从第 500 tick 起算。修复后 8 组全部命中 20/20 相位（`missed=[]`），持续开放均在 40 tick 内恢复。

| 投料方式 | 速度 | 请求 | 基线持续等待 / 命中相位 | 修复后持续等待（tick） | 修复后命中相位 | 修复后最长相位等待（tick） |
|---|---|---|---:|---:|---|---:|
| 逐台 | 普通 | 单份、批量 | 33 / 仅相位 13 | 24 | 20/20（`missed=[]`） | 765 |
| 逐台 | 快速 | 单份、批量 | 33 / 仅相位 12、13 | 24 | 20/20（`missed=[]`） | 765 |
| 均分 | 普通 | 单份 | 9 / 仅相位 9 | 1 | 20/20（`missed=[]`） | 742 |
| 均分 | 快速 | 单份 | 4 / 仅相位 4、14 | 3 | 20/20（`missed=[]`） | 373 |
| 均分 | 普通、快速 | 批量 | 26 / 仅相位 6 | 30 | 20/20（`missed=[]`） | 771 |

验收结果：`-PproviderWindowAcceptance=true` 8/8 通过，`-PproviderAcceptance=true` 供应器单测 227/227、512 目标批量压力模型 `adaptiveBatchStress` 12/12 全部通过。

## 实现要点与边界

1. 逐台模式 `ConnectionState.onPushFail` 保留二分搜索字段 `cooldown` 不变，仅在达到 `COOLDOWN_MAX (40)` 时将下次到期时间改为 `gameTick + 39`，以 `gcd(39, 20) = 1` 在 780 tick 内遍历全部 mod 20 相位。
2. 均分单份 `recordRejection` 在 `Penalty` 中维护冷态上限计数：普通档达 40 tick 用 39 tick，快速档达 10 tick 每 4 次插入一次 9 tick（每 39 tick 前移 1 相位，空探增幅 2.56%），成功时清零。
3. 均分批量 `batchRetryAfter` 仅对 `!batchCadence.hasSuccess(connection, pattern)` 的无成功冷目标在退避达到 40+ tick 时钳至 39 tick；已有成功记录的慢机与 Model E 保持原始 `MAX_COVERAGE_TICKS = 100` 间隔，不触发 100-tick 窗口调用比回退。
