# 过载样板供应器调度与性能文档

[← 文档目录](../../README_zh_CN.md)

适用普通版与扩展版过载样板供应器。验收环境为 Minecraft 1.21.1、NeoForge 21.1.220、Java 21。

## 文档索引

| 文档 | 内容 | 关联代码 |
|---|---|---|
| [调度与回收规则](dispatch.md) | 相邻/无线、普通/快速、均分与机器并行数、冷态错峰、软预算、AUTO 回收与缓存刷新规则 | [OverloadedPatternProviderLogic.java](../../../src/main/java/com/moakiee/ae2lt/logic/provider/OverloadedPatternProviderLogic.java) |
| [机器适配说明](machine-adaptation.md) | Mekanism、Industrial Foregoing 侧面权限、输入保护与回收补偿边界 | [ProviderOutputRecoveryGameTests.java](https://github.com/AE2-Lightning-Tech-Reborn/AE2-Lightning-Tech-Reborn/blob/alpha/src/jdb/java/com/moakiee/ae2lt/logic/provider/ProviderOutputRecoveryGameTests.java) |
| [压力模型与门槛](stress-model.md) | 512 目标自适应批量模型（A–E、R、RC0–RC5）、吞吐、调用比与公平性断言 | [AdaptiveBatchDispatchStressTest.java](../../../src/test/java/com/moakiee/ae2lt/logic/provider/AdaptiveBatchDispatchStressTest.java) |
| [整服性能验收标准](acceptance.md) | 五档背景负载预算、吞吐、延迟、冷启动与最终验收口径 | [ProviderSchedulingGameTests.java](https://github.com/AE2-Lightning-Tech-Reborn/AE2-Lightning-Tech-Reborn/blob/alpha/src/jdb/java/com/moakiee/ae2lt/debug/ProviderSchedulingGameTests.java) |
| [基准复现与终审结果](benchmarks.md) | 全套复现命令、5 对独立 JVM 交替对照、全规模矩阵、20 TPS 专用服实测与无线短窗口验收 | [ProviderDedicatedServerBenchmark.java](https://github.com/AE2-Lightning-Tech-Reborn/AE2-Lightning-Tech-Reborn/blob/alpha/src/jdb/java/com/moakiee/ae2lt/debug/ProviderDedicatedServerBenchmark.java) |
| 玩家指南 | 游戏内设置与连接说明 | [普通版](../../../src/main/resources/assets/ae2lt/ae2guide/_zh_cn/overloaded-network/overloaded-pattern-provider.md) · [扩展版](../../../src/main/resources/assets/ae2lt/ae2guide/_zh_cn/overloaded-network/extended-overloaded-pattern-provider.md) |
