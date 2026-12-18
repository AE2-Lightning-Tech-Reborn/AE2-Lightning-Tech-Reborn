# GTL 三组汇总验收（2026-12-18）

在 Forge 1.20.1 GTL 上合并客户端交互、雷电核心规划、过载 IO 与采矿回归改动后，使用同一组发行包验证两套 fix8 环境。

## 正式制品

使用 Temurin 17.0.20、Minecraft 1.20.1、AE2 15.4.10。双端联测使用 GTLCore 1.2.3.0-fix8。构建采用 Gradle 8.8 和项目默认的 Forge 47.3.10。

| 文件 | SHA-256 |
| --- | --- |
| `ae2lt-forge-1.20.1-gtl-2.1.3-beta3.jar` | `d7ae427ff95d1c3e3d6a5aed0361a55e370b9d7b1e4ffc1210ee9578042558c7` |
| `thunderbolt-gtl-2.0.4.jar` | `8670fe8183f3d8ae4db69c27cce4be5663a3e46df6707b33c0a5172f23d0edb8` |

AE2LT 的 `jarJar` 发行文件与 `reobfJarJar/output.jar` 哈希一致。与此前单项客户端测试使用的候选包逐条比较，只有清单的构建时间不同。Core 取自本仓库 [固定 Maven 制品](core-upstream-20261213/README.md)，按运行清单命名。本轮复用锁定的 Core，未重新编译它。双端安装前逐项核对模组哈希。两份发行包的元数据、JSON、类文件版本和 ZIP 条目检查通过。AE2LT 中唯一命中排除项的类是基线已有的 `BatchProviderAdapterContext`，负责跳过被排除的适配器。

## 本轮实测

| 环境 | 结果 | 实际覆盖 |
| --- | --- | --- |
| 默认 `check` | 1,988 通过，14 跳过，0 失败，0 错误 | 348 份 JUnit XML，共 2,002 项。10 项可选 API 审计和 4 项 EAEP 实包契约未启用 |
| 47.3.10 开发专服 | 135/135 和 16/16 通过 | `backport` 与大数规划套件分别启动，均正常保存世界。过载与采矿回归的 `ae2lt-common.toml` 可解析 |
| 47.3.10／fix8 正式双端 | 6/6 通过 | 使用[精简清单](gtl-aggregate-20261218/fix8-47.3.10-mods-sha256.json)。登录、目标回执、有线提交、草稿上下文、撤销和无线提交通过，双端退出码均为 0 |
| 47.4.16／fix8 正式双端 | 4 次登录成功，3 轮完成全部 6 项，1 轮因已有库存中止 | 使用[完整清单](gtl-aggregate-20261218/fullpack-47.4.16-mods-sha256.json)。客户端 101 个 JAR，专服 97 个。KubeJS 启动、客户端、服务端脚本分别加载 11/11、7/7、22/22 |
| 47.4.16／fix8 诊断专服 | 97/97 通过 | 采矿 34、过载 IO 47、大数流水线 6、混合供应器 10。逐项核对源码方法名与 97 条唯一成功结果，关服保存完成 |

双端天枢场景仅额外使用清单内独立的 `tianshu-flow-probe.jar` 驱动真实客户端和专服。两端的提交、撤销、再提交回执编号均为 1、2、3。测试只绑定本机回环地址。两套 Forge 的用例存在重叠，数量分别列出。

过载 IO 回归覆盖分区过滤、模糊匹配去重、六槽轮转、断电续扫和超额数量分批填充。采矿重载测试在 AE2 更换网格后将测试电芯重新接入，验证第 4 刻资源和产出不变，第 5 刻只结算一次。

## 初次失败和复测

- 47.3.10 首轮缺少测试用 `options.txt`，客户端在首次辅助功能引导页超时，未发起登录。恢复既有配置 `onboardAccessibility:false` 等设置后，按原 200 秒预算通过。
- 47.4.16 首次 Quick Play 在新世界通过。首次重启原世界后，主菜单登录成功，有线提交已返回成功，专服的 `CandidateProbe.uploaded` 固定检查第 0 槽而失败，随后关服，客户端等待下一阶段超时。探针退出码为 0，结果按失败记录。
- 读取关服后的存档并在下一次启动用 `data get block` 核对，第 0 槽保留首轮无线提交的桦木样板，新提交的橡木样板在第 1 槽。新放入的存储元件有 8 张空白样板，编码后剩 7 张。探针还要求撤销后供应器为空，重跑前应准备独立的空供应器。
- 在第二个新世界从主菜单登录，原断言全部通过。再重启首个世界，将完整测试装置平移 10 格并确认原位置已空，使用原隔离副本的离线测试身份重新 Quick Play，原断言全部通过。存档复核确认移走的两张样板仍在，新供应器有一张桦木样板。四轮专服均正常保存。没有调整登录超时或业务断言。
- 本轮两次 Quick Play、两次主菜单登录均未复现此前的握手超时。前三轮将离线 UUID 与角色名匹配，最后一轮复用了原测试 UUID。历史超时原因仍未确定，未修改网络代码。

## 复验边界

- 正式服默认不自动注册开发 GameTest。专项运行在独立副本中，保留正式 AE2LT 的 5,076 个原条目，追加 26 个测试类及结构条目，测试包 SHA-256 为 `6abb9ff0384253c7ce8ea767091d3cffb754ac73fb9655282f1b4e40940a0bed`。使用 `src/jdb` 的 `MiningFactoryGameTests`、`OverloadedIOPortGameTests`、`BigIntegerPipelineGameTests` 和 `BigMixedProviderGameTests`，沿用仓库 `PlanningOptimizationQaMod` 的服务端 tick 驱动方式。测试包不随正式双包交付。
- 先前的 47.3.10 开发客户端已验证 GUI 缩放及资源重载、JEI 和 EMI 多方块页面、相位飞行与轨道炮音画。同一客户端断线重连曾通过，也曾复跑超时。本轮正式包验证了登录与天枢交互，没有重跑全部客户端场景。47.4.16 清单未安装 EMI。
- 47.4.16 仍有两条 WCWT 配方解析失败和 JEI 的 InfinityCell 重复注册提示。47.3.10 精简清单缺少部分整合包物品和流体。上述结果限于列出的用例。

## 仓库复验命令

使用 Java 17 和新的运行目录，依次执行以下命令。

```powershell
.\gradlew.bat --no-build-cache jarJar reobfJarJar check
.\gradlew.bat -I scripts/gtl-regression-test.init.gradle -Pae2ltRegressionSuite=backport -Pae2ltRegressionDirectory=build/backport18 runGameTestServer
.\gradlew.bat -I scripts/bigint-gametest.init.gradle runGameTestServer
```

本轮本地使用已缓存依赖，启用 Gradle 离线模式。整合包双端及额外的 97 项专项需要隔离运行环境，上述三条命令只覆盖仓库构建及开发环境回归。
