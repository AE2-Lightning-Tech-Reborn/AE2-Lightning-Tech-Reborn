# 过载 ME 接口压力模型

[优化入口](README.md) · [验收标准](acceptance.md) · [基准命令与结果](benchmarks.md)

## 工作负载

| 模型 | 目标和时间安排 | 主要观察量 | 测试入口 |
|---|---|---|---|
| 冷库存 | 单目标，前 500 tick 拒收或无产出，随后持续开放或每 20 tick 开放 1 tick | 首次成功、空探测次数、成功后截止时间 | `coldInventoryFindsPeriodicWindow` |
| 无线瞬时产出 | 20 个目标各占一个相位，产物只保留 1 tick | 成功目标数、逐相位遗漏、最终入网量 | `normalImportFindsOneTickOutputs`、`fastImportFindsOneTickOutputs` |
| 热点转移 | 1,024 个目标、同一时刻仅一个工作，首尾各生产 200 tick | 首批等待、稳态阻塞、切换后实收批数 | `oneHotTargetKeepsUpAcrossColdFleetHandoff` |
| 变速与停工 | 256 个目标经历连续、空闲、脉冲、短突发、周期生产和复工 | 单次脉冲排空时间、逐目标吞吐、最长等待 | `fastImport256Transitions` |
| 收发档位切换 | 相邻 1 台或无线 1,024 台，每台 27 槽，普通 → 快速 → 普通 | 首目标转移次数、满槽生产能力和逐键守恒 | [OverloadedInterfaceModeGameTests](../../../src/jdb/java/com/moakiee/ae2lt/blockentity/OverloadedInterfaceModeGameTests.java) |
| 竞争补货 | 相邻或无线 64、256 台，多个键竞争同一输入槽 | 各键最长等待、各目标吞吐、最终溢出 | [OverloadedInterfaceExportFairnessGameTests](https://github.com/AE2-Lightning-Tech-Reborn/AE2-Lightning-Tech-Reborn/blob/alpha/src/jdb/java/com/moakiee/ae2lt/blockentity/OverloadedInterfaceExportFairnessGameTests.java) |

## 持续开放与瞬时开放

[接口单测](../../../src/test/java/com/moakiee/ae2lt/blockentity/OverloadedInterfaceTransferCadenceTest.java) 分别驱动导入的 `CooldownTracker` 和导出的 `ExportTransferState`。两档速度、两个方向每组执行一次持续开放和 20 次单相位模拟，每次重建状态。`[500, 10000)` 内仅 `tick % 20 == phase` 时开放，每个相位有 475 次机会，首次成功后结束该次模拟。

[无线导入 GameTest](https://github.com/AE2-Lightning-Tech-Reborn/AE2-Lightning-Tech-Reborn/blob/alpha/src/jdb/java/com/moakiee/ae2lt/blockentity/WirelessWindowGameTests.java) 在 `[500, 2500)` 每 tick 向对应目标放入 1 个石头，下一 tick 撤回未取走的产物。每个目标最多有 100 次机会，首次成功后停产。单测与网格的计时起点不同，按遗漏数比较两者。定位漏探时同时记录计划到期时间和实际访问时间，检查相位是否在入轮前已固定。

快速档采用每 5 次冷探测插入一次 19 tick 的有界错峰（而非每次均缩至 19 tick 的 ~5.3% 增幅），在约 1% 冷轮询增幅内覆盖全部 20 个相位。

## 变速、冷启动与恢复

[无线变速测试](../../../src/jdb/java/com/moakiee/ae2lt/blockentity/WirelessInterfaceGameTests.java) 在 `[40,80)` 持续生产，第 160 tick 单次产出，`[180,184)` 连续突发，第 220～280 tick 每 20 tick 产出一次，`[300,380)` 复工。第 420 tick 结算。单次脉冲会留在目标内等待取走，与仅保留 1 tick 的瞬时产出分开统计。

两个持续生产阶段分别从第 61、321 tick 起计稳态，按目标取最低吞吐，要求 ≥99%。单次脉冲排空和产物最长等待均 ≤21 tick。保留冷启动阻塞原始计数，避免将热恢复等待和首次发现目标的成本混在一起。

## 共享输入槽和网络背压

共享槽基础回归覆盖稀疏补货、持续补货和采矿工厂加工。独立公平性基准默认 256 台、27 个键、每次消耗 512 个，预热 200 tick，采样 1,200 tick。最慢目标和最差窗口吞吐均须 ≥99%，最长等待上限为 `键数 × (floor(4096 / 每次消耗量) + 10)` tick。用 3 个键复跑可检查较少资源竞争时是否仍按键轮转。

背压场景分别选择大量不同键拒收、全量恢复、部分恢复和持续负载。记录目标产出、实际抽取、主动缓冲剩余量和 ME 入网量。结合[热恢复测试](../../../src/jdb/java/com/moakiee/ae2lt/blockentity/OverloadedInterfaceImportRecoveryGameTests.java)检查缓冲入网后，已活跃的机器能否立即恢复工作。
