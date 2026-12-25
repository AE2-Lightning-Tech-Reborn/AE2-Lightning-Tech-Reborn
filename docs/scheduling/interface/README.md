# 过载 ME 接口调度与性能文档

[← 文档目录](../../README_zh_CN.md)

适用过载 ME 接口的相邻与无线收发、过滤、合成补货与感应卡供电路径。验收环境为 Minecraft 1.21.1、NeoForge 21.1.220、Java 21。

## 文档索引

| 文档 | 内容 | 关联代码 |
|---|---|---|
| [收发与补货规则](dispatch.md) | 相邻与无线、时间轮、普通与快速档、库存预测、半程审计、槽键缓存与合成补货 | [OverloadedInterfaceBlockEntity.java](../../../src/main/java/com/moakiee/ae2lt/blockentity/OverloadedInterfaceBlockEntity.java) |
| [机器适配与资源归属](machine-adaptation.md) | 自动扫描和指定面、物品与流体、被动输入、拆机和感应卡供电缓存 | [NormalInterfaceTargetPolicy.java](../../../src/main/java/com/moakiee/ae2lt/logic/interfaces/NormalInterfaceTargetPolicy.java) |
| [压力模型](stress-model.md) | 短窗口、热点切换、256 目标变速、1,024 目标收发、共享输入槽和背压 | [WirelessInterfaceGameTests.java](../../../src/jdb/java/com/moakiee/ae2lt/blockentity/WirelessInterfaceGameTests.java) |
| [验收标准](acceptance.md) | 资源正确性、响应时间、空探测次数、最差吞吐和整服性能门槛 | [build.gradle](../../../build.gradle) |
| [基准复现与实测结果](benchmarks.md) | 回归与严格验收命令、短窗口结果、5 轮独立 JVM 性能对照 | [run-wireless-export-benchmark.py](../../../scripts/run-wireless-export-benchmark.py) |
| 玩家指南 | 配置槽、无限供给、过滤、速度档与感应卡 | [过载 ME 接口](../../../src/main/resources/assets/ae2lt/ae2guide/_zh_cn/overloaded-network/overloaded-interface.md) |

## 回归与严格验收命令

```powershell
# 单元测试与短窗口严格单测
.\gradlew.bat --offline test --rerun --tests 'com.moakiee.ae2lt.logic.interfaces.*' --tests 'com.moakiee.ae2lt.blockentity.*Interface*'
.\gradlew.bat --offline test --rerun '-PinterfaceAcceptance=true' --tests '*coldInventoryFindsPeriodicWindow'

# 真实世界 GameTest（共用运行目录，按顺序执行）
.\gradlew.bat --offline --no-configuration-cache '-Pae2ltInterfaceIoGameTestsOnly=true' runInterfaceIoGameTestServer
.\gradlew.bat --offline --no-configuration-cache '-Pae2ltInterfaceSchedulingGameTestsOnly=true' '-PinterfaceAcceptance=true' runInterfaceIoGameTestServer
```
