# 过载 ME 接口调度与性能文档

适用过载 ME 接口的相邻与无线收发、过滤、合成补货与感应卡供电路径。验收环境为 Minecraft 1.21.1、NeoForge 21.1.220、Java 21。

## 文档索引

| 文档 | 内容 | 关联代码 |
|---|---|---|
| [收发与补货规则](dispatch.md) | 相邻与无线、时间轮、普通与快速档、库存预测、半程审计、原生木桶批量路径与合成补货 | [OverloadedInterfaceBlockEntity.java](../../src/main/java/com/moakiee/ae2lt/blockentity/OverloadedInterfaceBlockEntity.java) |
| [机器适配与资源归属](machine-adaptation.md) | 自动扫描和指定面、物品与流体、被动输入、拆机和感应卡供电缓存 | [NormalInterfaceTargetPolicy.java](../../src/main/java/com/moakiee/ae2lt/logic/interfaces/NormalInterfaceTargetPolicy.java) |
| [压力模型](stress-model.md) | 短窗口、热点切换、256 目标变速、1,024 目标收发、共享输入槽和背压 | [WirelessInterfaceGameTests.java](../../src/jdb/java/com/moakiee/ae2lt/blockentity/WirelessInterfaceGameTests.java) |
| [验收标准](acceptance.md) | 资源正确性、响应时间、空探测次数、最差吞吐和整服性能门槛 | [build.gradle](../../build.gradle) |
| [基准复现与实测结果](benchmarks.md) | 回归与严格验收命令、短窗口结果、5 轮独立 JVM 性能对照与收口边界 | [run-wireless-export-benchmark.py](../../scripts/run-wireless-export-benchmark.py) |
| 玩家指南 | 配置槽、无限供给、过滤、速度档与感应卡 | [过载 ME 接口](../../src/main/resources/assets/ae2lt/ae2guide/_zh_cn/overloaded-network/overloaded-interface.md) |

## 收尾验收结论

- **正确性与边界**：接口单测 114/114（含 `-PinterfaceAcceptance=true` 4/4 短窗口严格单测）、I/O GameTest 70/70、调度专项严格模式 33/33 全部通过。冷态上限后有界错峰（普通档 79 tick、快速档每 5 次冷探测插入 19 tick）使两档双方向单测与无线时间轮 GameTest 均命中 20/20 相位（`missed=[]`）；`tickEnergyTransfer` 与 `tickNormalEnergy` 补齐 `getMainNode().isActive()` 校验并接入带 `ICapabilityInvalidationListener` 的定向供电缓存后，定向与无线缺频道均 `inactiveFe=0` 且恢复频道后重新供电。
- **冷连接与热路径性能**：经冷连接配置过滤、时间轮去分配、原生木桶批量读写（单次 `setChanged()` + 跨目标批量导出 + 单桶批量导入扣费）、无装箱导入缓冲与接口级普通物品键规范化缓存优化后，5 轮独立 JVM 对照中：
  - `export-empty-1024` 无线 I/O 均值 / P99 降至 **0.0006 / 0.0040 ms**（**-99.3% / -99.7%**）；
  - `export-mismatch-1024` 无线 I/O 均值 / P99 降至 **0.0456 / 0.418 ms**（**-53.6% / -58.8%**）；
  - `export-continuous-256x27` 无线 I/O 均值 / P99 降至 **0.980 / 2.027 ms**（**-89.4% / -85.0%**）；
  - `1024x27` 导入无线 I/O 均值 / P99 降至 **2.675 / 3.915 ms**（**-90.8% / -90.0%**，GC 占比降 **65.2%**）。
- **边际收口**：针对冷连接 `ICapabilityInvalidationListener` 跳查与整 tick 导入能量预检的两轮进一步深挖实验无净正收益，已回退未保留。

## 回归与严格验收命令

```powershell
# 单元测试与短窗口严格单测
.\gradlew.bat --offline test --rerun --tests 'com.moakiee.ae2lt.logic.interfaces.*' --tests 'com.moakiee.ae2lt.blockentity.*Interface*'
.\gradlew.bat --offline test --rerun '-PinterfaceAcceptance=true' --tests '*coldInventoryFindsPeriodicWindow'

# 真实世界 GameTest（共用运行目录，按顺序执行）
.\gradlew.bat --offline --no-configuration-cache '-Pae2ltInterfaceIoGameTestsOnly=true' runInterfaceIoGameTestServer
.\gradlew.bat --offline --no-configuration-cache '-Pae2ltInterfaceSchedulingGameTestsOnly=true' '-PinterfaceAcceptance=true' runInterfaceIoGameTestServer
```
