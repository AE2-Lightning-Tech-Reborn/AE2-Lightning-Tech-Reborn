# AE2 闪电科技 — Forge 1.20.1 移植版

[English](README.md)

这是 [Applied Energistics 2](https://github.com/AppliedEnergistics/Applied-Energistics-2) 的附属模组，添加闪电能源、进阶机器和过载 ME 网络组件。

> 必需依赖 AE2 与雷电核心：重生 · Minecraft 1.20.1 · 默认构建：Forge 47.3.10

本分支是持续维护的 Forge 1.20.1 GTL 移植，包含按 GTLCore 是否加载启用的兼容层。主项目面向更新的 Minecraft 与 NeoForge；在 1.20.1 API 能支持的范围内，本分支会同步其行为修复和功能改进。

## 主要内容

- 高压闪电与极高压闪电两级能源。
- 闪电收集器、大气电离仪和特斯拉线圈能源链。
- 闪电装配室、闪电模拟室、过载处理工厂和水晶催化器加工链。
- 过载水晶生长、衰变和批量加工体系。
- 高吞吐的过载 ME 控制器、接口、样板供应器与线缆。
- 无线样板路由、天枢超级计算机自动化和可配置批量调度。
- 闪电坍缩矩阵实体样板迁移，重复样板返还 ME 存储或玩家背包。
- 过载接口合成去重与失败冷却、原生扳手方向设置及同网络相邻设备保护。
- 苍穹织雷模块化护甲与电磁炮系统。

## 依赖

| 模组 | 要求 |
|------|------|
| Minecraft 1.20.1 | 必需 |
| Forge 47.1.47+ | 声明的运行下限 |
| Applied Energistics 2 15.4.10+ | 必需 |
| 雷电核心：重生 GTL 2.0.4 至 `<2.1.0` | 必需 |
| JEI 或 EMI、Jade | 可选联动 |
| AdvancedAE、ExtendedAE、Applied Flux、AE2WTLib | 可选联动 |
| Mekanism、Curios、Flux Networks、Polymorph | 可选联动 |

所有可选联动均已隔离，不安装时不应影响正常启动。

默认使用 Forge 47.3.10 构建，声明的运行范围保留 `[47.1.47,)`。搭配 Useless Mod 20.2.4.10 时，需使用 Forge 47.3.10+ 和 LDLib `>=1.0.52.a,<1.0.53`，不要沿用默认 GTL 的 LDLib 基线。

默认构建从仓库内的 Maven 目录读取[雷电核心 GTL](diagnostics/core-upstream-20261213/README.md)，坐标为 `com.moakiee.thunderbolt:thunderbolt-reborn-forge-1.20.1-gtl-upstream-20261213:2.0.4`。Gradle 会校验 JAR 和 POM 的 SHA-256，无需手动发布到本地 Maven 仓库。客户端和专服请安装同一份配套核心，具体版本和校验值见[双端验收记录](diagnostics/gtl-aggregate-20261218.md)。

## 构建

请使用 Java 17 在仓库根目录构建并运行测试。

```powershell
.\gradlew.bat jarJar reobfJarJar check
```

默认构建的可发布制品位于 `build/libs/ae2lt-forge-1.20.1-gtl-2.1.3-beta3.jar`。
带 `-slim.jar` 后缀的是开发中间制品，不应对外发布。

该构建使用 GTL 网络协议 `17`，客户端与服务端需同时更新。

## 公开 API

`com.moakiee.ae2lt.api.*` 是提供给附属模组作者的稳定接口，包括闪电能源 capability 与事件、固定的方块实体和配方 ID，以及服务器权威的无线频率 API。Forge 事件订阅应使用 `MinecraftForge.EVENT_BUS`。

该包之外的实现均视为内部接口，可能在小版本更新时变化。

## 许可证

- 源代码：[GNU LGPL 3.0](LICENSE)
- 材质与视觉资源：[CC BY-NC-SA 3.0](LICENSE_ASSETS.md)
- 改编或内置代码：[第三方声明](THIRD_PARTY_NOTICES.md)

开发者：**MOAKIEE**、**CystrySU**、**gjmhmm8**、**_leng**、**TedXenon**、**MHanHanBing**。
