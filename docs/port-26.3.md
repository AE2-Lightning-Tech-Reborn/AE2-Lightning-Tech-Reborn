# AE2 Lightning Tech：Minecraft 26.3

Minecraft 26.3 版本使用 Java 25 和 NeoForge 26.3.0.119。客户端与服务端安装 `ae2lt-2.1.6-beta+26.3.jar`、`thunderbolt-2.0.5-beta+26.3.jar`，以及对应版本的 AE2 和 GuideME。

## 依赖与构建

| 依赖 | 版本 |
| --- | --- |
| AE2 | 26.3.3-alpha |
| GuideME | 26.3.7-alpha |
| AE2WTLib API | 26.3.2-beta，嵌入成品 JAR |
| JEI | 31.25.0.136 |
| Curios | 17.0.2+26.3 |

LT 默认读取同级 `Thunderbolt-Core-Reborn/build/libs` 中的 Core JAR。其他目录布局可传 `-Pthunderbolt_local_jar=<完整 JAR 路径>`。先构建 Core，再构建 LT；Mekanism 原生源码和本地 Maven 安装步骤见[构建说明](build-native.zh-CN.md)。

Mekanism 联动按上游 `26.3` 分支的 `03ddc82a27eece35f8201f2d90f888614316ecfd` 构建，使用原生资源容器和激光事务接口。游戏中安装 Mekanism 后启用机器输出、激光充能和护甲防护联动。

## 原生接口

- 对外物品、流体和能量能力使用 `ResourceHandler`、`EnergyHandler` 与 `TransactionContext`。机器内部的模拟接口通过共享事务桥暴露；回滚保留库存和能量，根事务提交后应用变更。
- 方块实体使用 `ValueInput`、`ValueOutput` 保存数据；大型工厂的工艺核心仓读取旧 `Items` 数据并保持当前槽位容量。
- 客户端渲染按状态提取与提交阶段执行，键盘输入使用 26.3 的事件字段。
- JEI 无线补料注入 `mezz.jei.library.recipes.RecipeTransferManager`；样板目录与多方块预览使用当前 JEI API。
- Applied Flux 指南位于 `appflux_guide` 可选资源包中，随联动启用。

## 回归入口

在 LT 目录执行常规检查，再分别运行 Mixin、批量调度及原生世界测试：

```powershell
.\gradlew.bat check jar
.\gradlew.bat -Pae2ltPureMixinMode=true pureMixinTests
.\gradlew.bat -Pae2ltAdaptiveBatchMode=true test
.\gradlew.bat -Pae2ltAlphaPortGameTest runAlphaPortGameTestServer
.\gradlew.bat -I scripts/alpha-sync-test.init.gradle runGameTestServer
```

客户端渲染与目录探针使用 `-Pae2ltFumoRenderClientProbe runFumoRenderClient`，输入法、上传窗口布局与核心 GPU 管线探针使用 `-Pae2ltTianshuImeClientProbe runTianshuImeClient`。通过 `-Pae2ltJdbProbeMods=<JAR 路径>` 加载需要联调的原生模组。
