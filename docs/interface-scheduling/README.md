# 过载 ME 接口调度与性能文档

冷库存周期短窗口漏探与定向缺频道供电已完成修复，普通档的批量预测和快速档响应能力保持不变；后续聚焦冷连接与热路径成本优化。

生产代码基线为 `20122e9f`。在仓库根目录的 PowerShell 执行以下命令。环境为 Minecraft 1.21.1、NeoForge 21.1.220、Java 21，Gradle 依赖已缓存。

## 文档索引

| 文档 | 内容 | 关联代码 |
|---|---|---|
| [收发与补货规则](dispatch.md) | 相邻与无线、时间轮、普通与快速档、库存预测、导出轮转和合成补货 | [OverloadedInterfaceBlockEntity.java](../../src/main/java/com/moakiee/ae2lt/blockentity/OverloadedInterfaceBlockEntity.java) |
| [机器适配与资源归属](machine-adaptation.md) | 自动扫描和指定面、物品与流体、被动输入、拆机和感应卡供电 | [NormalInterfaceTargetPolicy.java](../../src/main/java/com/moakiee/ae2lt/logic/interfaces/NormalInterfaceTargetPolicy.java) |
| [压力模型](stress-model.md) | 短窗口、热点切换、256 目标变速、1,024 目标收发、共享输入槽和背压 | [WirelessInterfaceGameTests.java](../../src/jdb/java/com/moakiee/ae2lt/blockentity/WirelessInterfaceGameTests.java) |
| [验收标准](acceptance.md) | 资源正确性、响应时间、空探测次数、最差吞吐和整服性能门槛 | [build.gradle](../../build.gradle) |
| [基准复现与实测结果](benchmarks.md) | 严格验收结果、持续生产基线、独立 JVM 对照和性能报告 | [run-wireless-export-benchmark.py](../../scripts/run-wireless-export-benchmark.py) |
| 玩家指南 | 配置槽、无限供给、过滤、速度档与感应卡 | [过载 ME 接口](../../src/main/resources/assets/ae2lt/ae2guide/_zh_cn/overloaded-network/overloaded-interface.md) |

## 2026-12-14 验收结论

接口单测 114/114（含 `-PinterfaceAcceptance=true` 4/4 短窗口严格单测）、I/O GameTest 70/70、调度专项严格模式 32/32 全部通过。冷态上限后有界错峰（普通档 79 tick、快速档每 5 次冷探测插入 19 tick）使两档、双方向单测与两档无线时间轮 GameTest 均命中 20/20 相位（`missed=[]`）；`tickEnergyTransfer` 与 `tickNormalEnergy` 补齐 `getMainNode().isActive()` 检查后，定向与无线缺频道均 `inactiveFe=0` 且恢复频道后重新供电。

## 严格验收命令

```powershell
.\gradlew.bat --offline test --rerun '-PinterfaceAcceptance=true' --tests '*coldInventoryFindsPeriodicWindow'

.\gradlew.bat --offline --no-configuration-cache '-Pae2ltInterfaceSchedulingGameTestsOnly=true' `
  '-PinterfaceAcceptance=true' runInterfaceIoGameTestServer
```

两条命令独立运行。JUnit 的 `missed` 见 `build/test-results/test/TEST-*.xml`，GameTest 的 `Transient output`、`Sparse import` 和 `Interface channel recovery` 见 `run-gametest/interface-io/logs/latest.log`。下一次启动服务端会轮换日志。

## 修改顺序与进展

| 优先级 | 改动位置 | 状态与通过条件 |
|---|---|---|
| 1. 导入和导出短窗口 | [OverloadedInterfaceBlockEntity](../../src/main/java/com/moakiee/ae2lt/blockentity/OverloadedInterfaceBlockEntity.java) 的 `CooldownTracker.onFail`（`ExportTransferState.rejected` 共用） | **已完成**：4 组单测与两档无线时间轮 GameTest 均 `missed=[]`（20/20），持续恢复 28/15 tick（≤80/20），冷轮询增幅 ~1% 不超预算 |
| 2. 定向缺频道供电 | 同一文件的 `tickEnergyTransfer`、`tickNormalEnergy`，对照[无线分配器](../../src/main/java/com/moakiee/ae2lt/logic/energy/WirelessEnergyDistributor.java) 补充 `isActive()` | **已完成**：定向与无线均满足 `inactiveFe=0`，恢复频道后重新供电，未绑定的相邻目标不获电 |
| 3. 冷连接与热路径成本 | `refreshIOWheel`、`pollIOWheel`、`ConnectionState.resolveWrappers`、导出配置检查、原生木桶单次 `setChanged()`、批量收发、规范化槽键与定向供电缓存 | **已完成（触达边际效应）**：Round 1–4 经 5 轮独立 JVM 正式对照保留；`export-empty-1024` I/O P99 降 99.7%，`export-mismatch-1024` 降 58.8%，`export-continuous-256x27` I/O 均值降至 0.980 ms（-89.4%，P99 2.027 ms），`1024x27` 导入 I/O 均值降至 2.675 ms（-90.8%，P99 3.915 ms）；Round 5–6 连续两轮深挖无净正收益已回退 |

## 每次修改后的回归

```powershell
.\gradlew.bat --offline test --rerun `
  --tests 'com.moakiee.ae2lt.logic.interfaces.*' --tests 'com.moakiee.ae2lt.blockentity.*Interface*'
.\gradlew.bat --offline --no-configuration-cache '-Pae2ltInterfaceIoGameTestsOnly=true' runInterfaceIoGameTestServer
.\gradlew.bat --offline --no-configuration-cache '-Pae2ltInterfaceSchedulingGameTestsOnly=true' runInterfaceIoGameTestServer
```

默认回归检查持续开放后的恢复、冷轮询预算、物料守恒和恢复供电。两个 GameTest 入口共用运行目录，按顺序执行。修复后再跑对应的严格命令，确认短窗口零遗漏、定向缺频道时零输出。
