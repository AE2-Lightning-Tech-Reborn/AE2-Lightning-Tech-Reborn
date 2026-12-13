# 供应器无线推送周期窗口验收

[复现命令](README.md) · [调度规则](dispatch.md) · [压力模型](stress-model.md)

[ProviderSchedulingTest.wirelessFindsPeriodicWindow](../../src/test/java/com/moakiee/ae2lt/logic/provider/ProviderSchedulingTest.java) 每 tick 调用实际无线调度器的 `prepare` 和单份或批量推送入口。只有一台目标，关闭时返回 `SOFT_FAIL`。批量路径请求 64 份，剩余量首次减少即记为成功。

每种配置用全新的调度状态运行一次持续开放和 20 次单相位模拟。前 500 tick 拒收，随后在 `[500, 10000)` 内仅 `tick % 20 == phase` 时接收，每个相位有 475 次机会。到第一次成功或观测期结束时停止。

## 2026-12-14 基线

生产代码 `20122e9f`。下表等待时间从第 500 tick 起算。单份和批量相同的结果合并展示。

| 投料方式 | 速度 | 请求 | 持续开放等待（tick） | 命中相位 | 已命中相位最长等待（tick） |
|---|---|---|---:|---|---:|
| 逐台 | 普通 | 单份、批量 | 33 | 13 | 33 |
| 逐台 | 快速 | 单份、批量 | 33 | 12、13 | 232 |
| 均分 | 普通 | 单份 | 9 | 9 | 9 |
| 均分 | 快速 | 单份 | 4 | 4、14 | 14 |
| 均分 | 普通、快速 | 批量 | 26 | 6 | 26 |

默认检查要求持续开放后 40 tick 内取得进展，且至少命中一个周期相位。`-PproviderWindowAcceptance=true` 要求每组全部命中，基线 8 组均失败。查看 `build/test-results/test/TEST-com.moakiee.ae2lt.logic.provider.ProviderSchedulingTest.xml` 的 `missed`，再比较 `maxHitWait`。后者只统计已命中的相位。另一个开关 `-PproviderAcceptance=true` 沿用既有吞吐和公平性门槛，供应器单测 227/227、512 目标批量压力模型 12/12 通过。

## 排查次序

1. 逐台模式先看 `ConnectionState.onPushFail` 和再次进入就绪队列的时间。区分单目标冷却、样板拒收记录和快速档提前探测。
2. 均分模式对照 `recordRejection` 与 `dispatchFairBatch` 的失败分支。快速单份命中两个相位，快速批量只命中一个，需分别检查两条路径。
3. 对照每个相位的首次成功等待和失败探测次数。固定退避上限若为 20 的倍数，会重复访问同一相位。检查错峰是否被外层截止时间覆盖，再复跑多目标和多订单回归。
