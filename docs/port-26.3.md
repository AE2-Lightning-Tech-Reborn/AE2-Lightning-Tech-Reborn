# AE2 Lightning Tech：Minecraft 26.3

## 构建与安装

本地目录 `ae2lt` 和 `thunderbolt` 应位于同一父目录。使用 **JDK 25**：

```powershell
Set-Location 'E:\Minecraft Project\thunderbolt'
.\gradlew.bat --no-configuration-cache check jar
Set-Location '..\ae2lt'
.\gradlew.bat --no-configuration-cache check jar
```

AE2LT 默认读取同级 Thunderbolt 的成品；其他目录布局可传 `-Pthunderbolt_local_jar=<完整 JAR 路径>`。两个项目的输出均在各自的 `build/libs`。首次构建需联网，已有缓存时可加 `--offline`。

客户端和服务端均安装 `ae2lt-2.1.4-beta4+26.3.jar`、`thunderbolt-2.0.3+26.3.jar`，以及 Minecraft 26.3 对应的 AE2 和 GuideME。实际验证版本：NeoForge **26.3.0.118**、AE2 **26.3.2-alpha**、GuideME **26.3.7-alpha**。AE2WTLib **26.3.2-beta** 的 API 已嵌入 AE2LT；其完整模组不是启动必需依赖。不应搭配旧 Minecraft 的同名 JAR。

## 移植范围

以已有 26.1.2 平台实现为起点，对照 1.21.1 `main` 的 `f1a5844b` 和本地未提交的合成报告改动。保留了从合成报告打开无线样板终端的按钮、双语提示和服务端处理。此次适配涉及物品组件、配方注册与数据包、传输事务、菜单与网络消息、界面渲染和 AE2 Mixin。T3 样板仓使用正确的方块实体类型；终端广播不会在客户端读取仅服务端可用的库存快照。

## 2026-11-29 验证范围

| 检查 | 结果 |
| --- | --- |
| `check jar` | 1,641 项通过，4 项缺少可选 EAEP 实物 JAR 的检查跳过 |
| `-Pae2ltPureMixinMode=true pureMixinTests` | 35 项通过 |
| 最小依赖独立 GameTest 服务端 | 两份成品 JAR、AE2 与 GuideME；只用嵌入的 WTLib API。两个必需测试通过，包括默认测试和成品联测。 |

成品联测实际放置 T3 方块并检查方块实体；确认带标签的闪电转化配方已加载；以 T3 物品为 AE2 键对 `2^150 + 123` 做 Thunderbolt 索引存储 NBT 往返。用 NeoForge 测试连接的服务端玩家使用频率卡、右击天枢闭环样板仓，检查两者实际创建的菜单，并确认三条设备管理消息的编解码器按正确方向注册。测试没有连接图形客户端。

无线接口的额外世界回归用 `-Pae2ltWirelessPortGameTest runWirelessPortGameTestServer` 单独运行。本次共 44 项，42 项通过、2 项未达原性能门槛。FAST 冷产物第 5 相位实测等待 19 tick（上限 6），256 目标转换场景连续阻塞 12 次（上限 5）；两项均与 1.21.1 [已记录的冷启动限制](wireless-io-alpha3-test-port.md) 相同。本次未提高门槛，也未通过缩短空闲轮询换取指标。

## 未验收的范围

- 没有启动图形客户端：菜单在服务端能打开，不等于按钮位置、输入、HUD、特效、JEI 界面和渲染已验收。没有验证整份旧存档升级。
- 开发环境解析了 JEI 31.23.0.131、Curios 17.0.2+26.3、Jade 26.3.5。服务端能启动不代表这些联动的客户端操作全部可用。
- AdvancedAE、ExtendedAE/ExtendedAE Plus、Applied Flux、Mekanism、Industrial Foregoing/Titanium 等未用 26.3 实物模组完成联调。旧版 `compileOnly` API 不代表支持；部分机器输出适配器及需要外部 API 的测试未参与 26.3 默认构建。
- EMI、Useless Mod 全能样板桥和旧 NeoECO FastPath 适配器未作为本次支持内容打包。
