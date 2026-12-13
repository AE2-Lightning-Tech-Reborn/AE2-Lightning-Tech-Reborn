# 过载 ME 接口调度与性能文档

下一轮先修两个已复现的问题。冷库存轮询会错过周期性短窗口，定向接口在失去频道后仍会供电。两项修复都保留普通档的批量预测和快速档的响应能力。

生产代码基线为 `20122e9f`。在包含本目录和新增测试的版本上，用仓库根目录的 PowerShell 执行以下命令。环境为 Minecraft 1.21.1、NeoForge 21.1.220、Java 21，Gradle 依赖已缓存。

## 文档索引

| 文档 | 内容 | 关联代码 |
|---|---|---|
| [收发与补货规则](dispatch.md) | 相邻与无线、时间轮、普通与快速档、库存预测、导出轮转和合成补货 | [OverloadedInterfaceBlockEntity.java](../../src/main/java/com/moakiee/ae2lt/blockentity/OverloadedInterfaceBlockEntity.java) |
| [机器适配与资源归属](machine-adaptation.md) | 自动扫描和指定面、物品与流体、被动输入、拆机和感应卡供电 | [NormalInterfaceTargetPolicy.java](../../src/main/java/com/moakiee/ae2lt/logic/interfaces/NormalInterfaceTargetPolicy.java) |
| [压力模型](stress-model.md) | 短窗口、热点切换、256 目标变速、1,024 目标收发、共享输入槽和背压 | [WirelessInterfaceGameTests.java](../../src/jdb/java/com/moakiee/ae2lt/blockentity/WirelessInterfaceGameTests.java) |
| [验收标准](acceptance.md) | 资源正确性、响应时间、空探测次数、最差吞吐和整服性能门槛 | [build.gradle](../../build.gradle) |
| [基准复现与实测结果](benchmarks.md) | 严格失败明细、持续生产基线、独立 JVM 对照和性能报告 | [run-wireless-export-benchmark.py](../../scripts/run-wireless-export-benchmark.py) |
| 玩家指南 | 配置槽、无限供给、过滤、速度档与感应卡 | [过载 ME 接口](../../src/main/resources/assets/ae2lt/ae2guide/_zh_cn/overloaded-network/overloaded-interface.md) |

## 2026-12-14 验收结论

接口单测 114/114、I/O GameTest 70/70、调度专项默认 32/32 通过。1,024 目标持续收发时，普通档以约三分之一的转移次数维持满槽吞吐。短窗口下两档都只命中 1/20 相位。定向接口失去频道后，接收端 10 tick 内仍收到 20,000,000 FE。

## 先复现

```powershell
.\gradlew.bat --offline test --rerun '-PinterfaceAcceptance=true' --tests '*coldInventoryFindsPeriodicWindow'

.\gradlew.bat --offline --no-configuration-cache '-Pae2ltInterfaceSchedulingGameTestsOnly=true' `
  '-PinterfaceAcceptance=true' runInterfaceIoGameTestServer
```

两条命令独立运行。第一条基线上 4 组失败，第二条 32 项中 3 项失败。JUnit 的 `missed` 见 `build/test-results/test/TEST-*.xml`。GameTest 的 `Transient output`、`Sparse import` 和 `Interface channel recovery` 见 `run-gametest/interface-io/logs/latest.log`。下一次启动服务端会轮换日志。

## 修改顺序

| 优先级 | 从哪里改 | 通过条件 |
|---|---|---|
| 1. 导入和导出 | [OverloadedInterfaceBlockEntity](../../src/main/java/com/moakiee/ae2lt/blockentity/OverloadedInterfaceBlockEntity.java) 的 `CooldownTracker.onFail` 和 `ExportTransferState.rejected` | 两档、两个方向的 4 组单测均 `missed=[]`，两项无线导入 GameTest 也命中 20/20 相位。普通和快速档最大探测间隔保持 80 和 20 tick |
| 2. 定向供电 | 同一文件的 `tickEnergyTransfer`、`tickNormalEnergy`，对照[无线分配器](../../src/main/java/com/moakiee/ae2lt/logic/energy/WirelessEnergyDistributor.java) 的节点活动检查 | 定向和无线都满足 `inactiveFe=0`，恢复频道后再次供电，未绑定的相邻目标不获电 |
| 3. 冷连接成本 | `refreshIOWheel`、`pollIOWheel`、`ConnectionState.resolveWrappers` 和导出配置检查 | 对比空配置、类型不匹配和连续生产的探测次数与耗时，同时保持热点切换和库存守恒测试通过 |

接口有独立的 `CooldownTracker`。先试有界错峰，让冷轮询逐步覆盖不同相位。普通档在 2,000 tick 的服务端观测期内按 80 tick 间隔约有 25 次机会，必须覆盖 20 个相位。快速档需要同时控制空探测次数。供电先修正节点状态检查，再单独评估能力缓存复用。

## 每次修改后的回归

```powershell
.\gradlew.bat --offline test --rerun `
  --tests 'com.moakiee.ae2lt.logic.interfaces.*' --tests 'com.moakiee.ae2lt.blockentity.*Interface*'
.\gradlew.bat --offline --no-configuration-cache '-Pae2ltInterfaceIoGameTestsOnly=true' runInterfaceIoGameTestServer
.\gradlew.bat --offline --no-configuration-cache '-Pae2ltInterfaceSchedulingGameTestsOnly=true' runInterfaceIoGameTestServer
```

默认回归检查持续开放后的恢复、冷轮询预算、物料守恒和恢复供电。两个 GameTest 入口共用运行目录，按顺序执行。修复后再跑对应的严格命令，确认短窗口零遗漏、定向缺频道时零输出。
