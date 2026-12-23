# AE2 Lightning Tech：Minecraft 26.1.2

Minecraft 26.1.2 版本使用 Java 25 和 NeoForge 26.1.2.126。客户端与服务端安装 `ae2lt-2.2.0-alpha.2+26.1.2.jar`、`thunderbolt-2.1.0-alpha.2+26.1.2.jar`，以及对应版本的 AE2 和 GuideME。

## 依赖与构建

| 依赖 | 版本 |
| --- | --- |
| AE2 | 26.1.14-beta |
| GuideME | 26.1.17-beta |
| AE2WTLib API | 26.1.1-beta，嵌入成品 JAR |
| JEI | 29.47.0.109 |
| Curios | 15.0.0+26.1.2 |

LT 默认读取同级 `Thunderbolt-Core-Reborn/build/libs` 中的 Core JAR。其他目录布局可传 `-Pthunderbolt_local_jar=<完整 JAR 路径>`。先构建 Core，再构建 LT；Mekanism 原生源码和本地 Maven 安装步骤见[构建说明](build-native.zh-CN.md)。

Mekanism 联动按上游 `26.1` 分支的 `4718860a0c98598cf1b34e9f631b24eaa7c7ff47` 构建，使用原生资源容器和激光事务接口。安装 Mekanism 后启用机器输出、激光充能和护甲防护联动。AdvancedAE 联动使用 26.1.7 的原生配方和 CPU 接口。

## 原生接口

- 对外物品、流体和能量能力使用 `ResourceHandler`、`EnergyHandler` 与 `TransactionContext`。机器内部库存通过共享事务桥暴露；回滚保留库存和能量，根事务提交后应用变更。
- 方块实体使用 `ValueInput`、`ValueOutput` 保存数据；配方、样板、批量执行和工厂目录使用目标版本的组件及序列化接口。
- 客户端渲染按状态提取与提交阶段执行，搜索和铁砧编辑框按实际焦点管理输入法。
- JEI 无线补料注入原生 `RecipeTransferService`；样板目录和多方块预览使用当前 JEI API。
- 工厂借用 AdvancedAE 的原始反应配方并保持原始 ID，配方重载后使用最新来源。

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
