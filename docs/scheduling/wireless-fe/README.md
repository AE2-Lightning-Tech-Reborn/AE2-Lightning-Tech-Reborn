# 无线 FE 供电调度与性能文档

[← 文档目录](../../README_zh_CN.md)

适用过载供电仪（`NORMAL` / `OVERLOAD`）、过载 ME 接口感应卡（无线与定向）、过载样板供应器感应卡（无线）及高级无线过载控制器的无线 FE 供电路径。本分支运行环境为 Minecraft 26.1.2、NeoForge 26.1.2.126、Java 25。

关联文档：[过载 ME 接口调度](../interface/README.md) · [过载样板供应器调度](../provider/README.md)

## 文档索引

| 文档 | 内容 | 核心关联代码 |
| --- | --- | --- |
| [调度规则与守恒边界](dispatch.md) | 四类设备执行路径、共享退避与相位策略、OVERLOAD 票据与断供回收、控制器自适应批处理、FE 守恒与按需持久化 | [WirelessEnergyBackoff.java](../../../src/main/java/com/moakiee/ae2lt/logic/energy/WirelessEnergyBackoff.java) · [WirelessEnergyDistributor.java](../../../src/main/java/com/moakiee/ae2lt/logic/energy/WirelessEnergyDistributor.java) · [DirectedEnergyDispatcher.java](../../../src/main/java/com/moakiee/ae2lt/logic/energy/DirectedEnergyDispatcher.java) · [OverloadedPowerSupplyLogic.java](../../../src/main/java/com/moakiee/ae2lt/logic/energy/OverloadedPowerSupplyLogic.java) · [WirelessEnergyEndpoints.java](../../../src/main/java/com/moakiee/ae2lt/logic/energy/WirelessEnergyEndpoints.java) |
| [基准复现与实测结果](benchmarks.md) | 8,192 规模真实 ME Drive A/B 对照、18 场景全路径实测、回归验证与复现命令 | [WirelessFeSchedulingStressTest.java](../../../src/test/java/com/moakiee/ae2lt/logic/energy/WirelessFeSchedulingStressTest.java) · [WirelessFeAllPathsBenchmarkGameTests.java](../../../src/jdb/java/com/moakiee/ae2lt/logic/energy/WirelessFeAllPathsBenchmarkGameTests.java) · [run-wireless-fe-all-paths-benchmark.py](../../../scripts/run-wireless-fe-all-paths-benchmark.py) |
| 玩家指南 | 过载供电仪与无线配电网络使用说明 | [过载供电仪](../../../src/main/resources/assets/ae2lt/ae2guide/_zh_cn/overloaded-network/overloaded-power-supply.md) · [无线网络](../../../src/main/resources/assets/ae2lt/ae2guide/_zh_cn/overloaded-network/wireless-network.md) |
