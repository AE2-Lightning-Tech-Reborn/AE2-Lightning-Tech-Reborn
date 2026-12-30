# 电弧加工一期开发记录

开发基线为 `alpha` 的 `c9a182bf`，Minecraft 1.21.1、NeoForge 21.1.220、Java 21。下文保留一期历史验收记录。后续实现见[大过载自动配方](automatic-factory.md)和[电弧方块介质](media.md)，现已不再限于手动整单。

## P0　基线（1cd340c0）

- `./gradlew.bat test --tests 'com.moakiee.ae2lt.arc.*'` 原有 47 项通过。增加 `ArcBuiltinContractTest.normalFailureAndEmptyBeats` 后 48 项通过。
- `./gradlew.bat runArcGameTestServer -Pae2ltArcTestsOnly=true` 原有 35 项通过。包括时序器、单电路整组付费、传感器、折射自交、静极生雷和机械干预。
- `stepArcTick` 每电路调用一次 `selectAndPay`，仅汇总 `firedPaths` 上的命中。旧实现批量写回。模拟器、介质、分析仪、挑战和查看器使用全局阈值或按输出反推介质，需要随数据切换。

| 工件 | 成型条件 | 失败与空拍 |
| --- | --- | --- |
| T1 | 至少 4 格 | 短弧或空拍保持原样 |
| T2 | 至少 12 格且命中弧过载 | 普通弧、短弧或空拍保持原样 |
| T3 | 至少两轴同拍各 12 格以上 | 缺轴或空拍不记轴 |
| T4 | 连续两拍单轴 4～8 格后至少一轴 12 格以上 | 冷态长弧或多轴失谐，空拍断预热，激发后可等两拍 |
| T5 | 同样预热后同拍三轴各 12 格以上 | 同 T4，分拍长弧只消耗宽限 |

## P1　定义与协议（61f099d9）

`ArcProgramCodec` 将一步配方和状态机编译为不可变定义。网络传递有长度上限的声明，接收端使用相同校验。显式空目标可往返，旧字段、错误引用和非法保温组合拒绝加载。`ArcCatalog` 按主工件分组检查冲突、注册表与回调。正式加载器在 P3 一起切换。

`ArcProgramCodecTest` 覆盖声明与网络往返、混合字段、材料形状和非法引用。电弧单测 50 项通过。

## P2　按拍匹配

`ArcMatcher.select` 对每条转移分别寻找最小合法误差，先筛门槛，再按精度、优先级和声明顺序选择赢家。`ArcMatchPlan` 保存选中的当拍命中、分配、计数和排除原因。提交时只允许复核原赢家的等精度分配。`ArcProgress` 分别保存状态宽限和每条转移的轴、长度、过载与年龄。

`ArcMatcherTest` 覆盖上下限、同轴不同长度、三轴乱序、MSE 边界、换分支、空拍、自循环、独立蓄轴与显式零宽限。电弧单测 54 项通过。

## P3　世界接入与五份数据迁移

正式加载器和模拟器读取相同的 T1～T5 声明。每个电路仍只选路和付费一次。服务端按打包坐标升序复核工件、推进状态、写回方块与挑战记录，最后发布视觉和传感器。普通固体与活塞部件只关闭本支路，液体、含水方块与高压电弧导体阻断整组。T1 免冷格随方块注册。

进度存档增加格式版本、定义版本和逐转移蓄轴。旧热量记录单独丢弃，触媒索引原样保留。数据包可引用普通方块，静默替换无法由邻居通知完整覆盖，因此在区块成功换块后清除对应进度与待处理项。

电弧单测 55 项通过。服务端首次运行发现 `sensorFeedbackTurnsOnlyNextBeat` 和 `ae2PlanesAndTransparentBlocksCountAsAir` 仍要求石头触发整组异物阻断。更新为无可用支路并核对零费用后，36 项 GameTest 全部通过。新增 `silentReplacementInvalidatesWork`，更新支路、活塞、液体与导体对照测试。

## P4　支架与材料分配

`ae2lt:arc_stand` 的库存随方块实体保存，渲染只读同步的物品。当前按一期验收使用单件库存，自动化只取成品。支架配方、最终槽数和堆叠量待定。支架本身作为工件时，其原料从辅料快照中排除。

`ArcMaterials` 按命中路径、列和坐标做二分匹配。`ArcMaterialLedger` 拍初收集整条已付费路径，提交时核对方块实体、库存修订号、数量和占用。原物保留可共享，替换或消耗的位置下一拍才重新开放。

电弧单测 57 项通过。`ArcMaterialsTest` 检查限制列、跨路径同长命中与自交去重。服务端 37 项 GameTest 通过。`paidPathSharesOneStandAndOnlyOneWorkpieceWins` 通过真实电极、两个工件和下游支架验证单次扣费、争料、自动取料和补料。

## P5　KubeJS 桥接与双时钟

编译与运行使用同版 KubeJS 2101.7.2-build.348、Rhino 2101.2.7-build.81。可选插件注册 `ArcEvents.onTick`、`ArcEvents.onCommit` 和 `event.recipes.ae2lt.arc(input)`。定义、函数和工件进度分开保存，重载替换回调。脚本轮次使用独立版本，回调过期后禁止转化。

结算刻根据本拍付费路径逐件更新、匹配和提交。间隔刻仅更新受弧且绑定逐刻回调的工件，复用固定的上一拍摘要。提交前预留自动材料，显式按轴转化即时生效，返回 `false` 保留逐刻更新并断计，返回 `null` 重置本轮。

测试脚本在 `src/jdb/fixtures/arc-processing.js` 和 `arc-oscillation.js`。原示例的 `energyStorage` 方向参数传 `null` 会触发 Rhino 的集合转换异常，测试替身显式传入六个方向。

电弧单测 57 项通过。带 KubeJS 和 `-Pae2ltNoKjsForTest=true` 各通过 40 项 GameTest。无脚本环境明确禁用了 TNT 和强制跳转两份命名回调配方。带脚本环境的实测包括以下项目。

- `scriptedHeatFollowsGameTimeAndPaidBeats` 检查 20 刻两次提交、上拍长度、31 刻成型、移除弧源后停在 4 次更新、显式转化后拒绝提交。
- `namedHooksForceRepairAndTntFallback` 检查强制跳转、空拍断计和连续错三拍移除 TNT。
- `oscillatingCoreChargesAfterFourHits` 检查 6、12、6、12 的充电序列、容量上限和停弧后的六面输出。Rhino 下使用显式判空和逐方向函数调用，避免可选链丢失 Java 方法接收者以及循环中重复写入同一面。六台接收设备连续 5 刻各收到 5,000 RF。

## P6　工厂与目录

专用工艺 `ae2lt:arc_processing` 由电弧工艺核心授权。首枚核心暂在基础过载工艺消耗 256 个苍穹奇点核制作，使用原工厂最低费用规则。额外材料和独立费用另待定价。五个本体整单各随源配方登记，脚本和数据共用 `arc_order/<命名空间>/<路径>/<序号>`。客户端按批接收服务端筛选后的定义，末批到达时替换整份目录。工厂执行和展示共用显式清单，不遍历状态机。

124 项电弧及工厂单测、42 项带脚本 GameTest 通过。`factoryOrdersAreExplicitStableAndBounded` 检查数量、费用、ID 与缺省行为。`factoryRequiresArcCoreAndExactReturns` 检查核心模式、255/256/512 个 T5、脚本双整单、漏报钻石返还。`reloadDropsOldOrdersAndBindings` 在独立 RecipeManager 上替换数据，检查旧绑定失效、整单撤销和世界配方保留。

## P7　查看器与诊断

JEI、EMI 读取生效目录，按终点分组、按步骤分页。展示每组范围与最佳值、MSE、优先级、过载、拍数、状态宽限、蓄轴宽限及两行支架材料。带回调的配方只展示显式工厂整单。工厂页沿用原有核心槽。分析仪显示当前状态、分支编号和分数、连续拍、轴、支架缺料位置与冲突，详情在截止坐标旁显示阻挡方块。

124 项单测和 42 项 GameTest 通过。包括 `ArcAnalyzerTraceTest` 的状态、分支、支架位置与挑战记录封包往返。客户端实际查询和重载记录见 P8。

## P8　游戏入口与回归

- `ArcAcceptanceTest` 补齐连续计数、列对齐、历史路径、分支评分、状态与蓄轴宽限。电弧与工厂定向单测合计 130 项通过。
- `ArcProcessingGameTests` 与 `ArcFactoryGameTests` 在 NeoForge 服务端首轮跑通 54 项。包括单拍三轴、断弧、回调返回、交叉路径查料、同拍爆炸、活塞推拉、区块自然卸载、工厂工艺仓装卸及实际 AE2 样板执行。测试替身采用原版方块及物品，震荡核心和限流接收器由 KubeJS 启动脚本注册。
- `ArcViewerClientProbe` 通过真实客户端进入独立平坦世界，手持分析仪查看 T5 及待取金锭的支架。分别通过 EMI、JEI 的产物索引查到成品、失谐废块、支架金锭和循环配方铁块，打开金锭对应的世界加工页。两次均在脚本副本将两条整单改为 `.no_factory()` 后执行游戏内 `/reload`，工厂条目从 7 变为 5，世界页维持 15 页。探针退出时恢复副本。
- 实测发现支架取料不应打断邻近工件的逐刻回调，已将取料取消进度和方块替换失效分开。导体断开时按所属电路撤销受影响的路径。分析仪新增支架物品、待取状态和上一拍有效弧信息。
- 测试脚本与额外数据放在 `src/jdb`，只在电弧验收运行中启用。客户端运行目录为 `build/arc-client-emi` 和 `build/arc-client-jei`。

### 复现命令

```powershell
.\gradlew.bat test
.\gradlew.bat test --tests 'com.moakiee.ae2lt.arc.*' --tests 'com.moakiee.ae2lt.machine.largeoverload.*' --tests 'com.moakiee.ae2lt.recipe.LargeFactoryRecipeContractTest'
.\gradlew.bat runArcGameTestServer -Pae2ltArcTestsOnly=true
.\gradlew.bat runArcGameTestServer -Pae2ltArcTestsOnly=true -Pae2ltNoKjsForTest=true
.\gradlew.bat runClient -Pae2ltArcTestsOnly=true -Pae2ltArcClientProbe=true
.\gradlew.bat runClient -Pae2ltArcTestsOnly=true -Pae2ltArcClientProbe=true -Pae2ltJeiOnlyForTest=true
```

客户端以 `Arc QA PASS` 判定成功。服务端 `arc_test/settlement` 会故意返回未声明的目标，预期出现一次限频错误。去掉 KubeJS 和 Rhino 时，缺少回调的配方按 ID 停用，脚本专用测试跳过其脚本断言。

### P8 复测与修复

- 单独执行 `.\gradlew.bat test`，共 2,087 项，2,082 项通过，5 项跳过，零失败。跳过项来自 `EaepActualJarContractTest` 和 `AutoLoopEdgeCasesTest`。电弧 64 项、大型工厂 64 项、工厂配方契约 2 项均通过。
- `ArcPerformanceBenchmarkTest` 与游戏服务端并行运行时出现过 0.540 ms/拍，超过 0.5 ms/拍阈值。按需创建蓄轴表，复用有序命中列表，省去无材料和无历史命中的流处理。全仓单独复测中，80 条弧、每拍 160 个相位核心的模拟器用例测得 0.257 ms/拍，P95 为 0.347 ms，堆增量 0 KB。性能断言保持原值。
- `temporaryObstructionStillDisqualifies` 曾复现活塞瞬时切路后仍授予挑战。服务端现按已观察格的实际方块替换记录干预，正常相变由原写入标记豁免。玩家放石使用模拟玩家的原版物品放置入口，脚本造石和活塞推石在同一条支路复测。
- `unloadedWorkPausesWithoutForcingChunks` 在远处区块自然卸载后观察 32 刻，工件不推进、不强载。重新加载后只推进一拍。更换支架物品单独取消该格进度。
- 分析仪封包用连续拍、目标拍、蓄轴年龄与宽限传递状态。复测覆盖待取料、冷坯、方块产物和支架产物反查。手动脚本整单在查看器中带授权核心，脚本不发布普通世界页。
- `arc_test/clock` 同时覆盖省略 `next` 和显式空目标，两种形式各跑六拍。冲突脚本 `chiseled_tuff_bricks` 同时调用两种工厂模式，预期报配置错误并禁用。无脚本环境停用 `history`、`clock`、`tnt`、`settlement` 和 `repair` 五份命名回调配方。
- EMI 客户端重载后，通过方块交互打开独立工艺仓，点击第一格取出电弧工艺核心。核对客户端和集成服务器的仓位为空、光标持有核心。完整多方块的授权变化由服务端 `coreHatchControlsActualPatterns` 验证。
- `executeAndWithdrawBothVariants` 在同一台工厂插入两条相同投入的 AE2 处理样板，各交付对应晶体、一份废铜和投入的钻石块。撤销两条整单后，仓内样板保留，两条绑定均失效。
- `pistonRoundTripClearsWork` 先用铁锭、金锭完成一次转移，再用黏性活塞推走并收回工件。两处进度均清空，原支架只留下转化的铜锭。无脚本配置用本体工件检查推拉失效。
- `oscillatorObeysReceiverRatesAndCapacity` 在错拍后逐刻核对两个接收器的用量。64 刻合计释放 80,000 RF，余量 400,000 RF。拆下负载后完成一轮只充至 480,000 RF。

### 尚待定稿的参数

支架暂按每架一件验收，合成、解锁阶段和最终容量待定。基础过载工厂制作每枚电弧工艺核心消耗 256 个 T5 成品。本体整单暂沿用原工厂 1 HV 最低收费。额外造价和独立加工费待定。

## 一期逐项验收

按《电弧加工魔改与配方状态机》第 7 节一期表顺序编号。结果按各行的行为判定，多项测试可共同覆盖一行。工厂自动推导属于后续阶段。

最终服务端回归在安装 KubeJS 和移除 KubeJS 与 Rhino 两种配置下各通过 57 项必测。脚本行为以第一轮为准，第二轮验证无脚本启动、相关配方停用和本体运行。第 33、35 项用不同路径顺序和同坐标重复命中测试材料分配。物理自交另由 `t3PhaseCoreSelfIntersectionAndPermanentCatalystAura` 验证，未在客户端逐一搭建旋转、镜像与三次自交布局。第 67 项分开验证客户端脚本重载、服务端配方替换和插有两条样板的工厂撤销登记。

| 序号 | 用例 | 结果 | 测试与证据 |
| ---: | --- | --- | --- |
| 1 | 三轴齐射，20 刻提交两次 | 通过 | `heatPausesAcrossUnpaidBeatAndNullCancelsTask` |
| 2 | 第 4 刻前撤掉弧源 | 通过 | `scriptedHeatFollowsGameTimeAndPaidBeats` |
| 3 | 返回 null 后撤销活动任务 | 通过 | `heatPausesAcrossUnpaidBeatAndNullCancelsTask` |
| 4 | 邻格、未入选路径、拒付与余辉 | 通过 | `heatPausesAcrossUnpaidBeatAndNullCancelsTask`、`onlyForeignBlocksStopTheEntireCircuit` |
| 5 | 错长、缺料和计拍中仅更新 | 通过 | `heatPausesAcrossUnpaidBeatAndNullCancelsTask` |
| 6 | 连续空两拍只提交一次 | 通过 | `scriptDecisionsRespectReservedMaterials` |
| 7 | 8、8、空、8 的热量曲线 | 通过 | `heatPausesAcrossUnpaidBeatAndNullCancelsTask` |
| 8 | 持续加热，第 31 刻成型 | 通过 | `scriptedHeatFollowsGameTimeAndPaidBeats` |
| 9 | 拒绝后保留热量 22 | 通过 | `scriptDecisionsRespectReservedMaterials` |
| 10 | 连续三拍被拒后从 1 重计 | 通过 | `scriptDecisionsRespectReservedMaterials` |
| 11 | 预热后重置，释放预留 | 通过 | `scriptDecisionsRespectReservedMaterials` |
| 12 | 逐刻与提交分别清空脚本状态 | 通过 | `scriptDecisionsRespectReservedMaterials` |
| 13 | 显式转化后重置 | 通过 | `scriptDecisionsRespectReservedMaterials`、`newStandOutputWaitsUntilNextBeat` |
| 14 | 震荡核心断弧后重计 | 通过 | `oscillatingCoreChargesAfterFourHits` |
| 15 | 清空脚本状态后保留上拍命中 | 通过 | `oscillatingCoreChargesAfterFourHits`、`oscillatorObeysReceiverRatesAndCapacity` |
| 16 | 兜底、空拍、合格的快照 | 通过 | `fallbackIdleAndRegularSnapshots` |
| 17 | 先供能与先引爆两种顺序 | 通过 | `explosionCannotResurrectEarlierOrPendingWork` |
| 18 | 下一拍才允许使用新产物 | 通过 | `newStandOutputWaitsUntilNextBeat` |
| 19 | T1 免冷格与两道连续工序 | 通过 | `t1StaticDirectBurn_alloyBlanksAreColdGapExempt_formedAlloyCountsColdGap`、`emptyTargetsEndEachRoundAndChainStartsFresh` |
| 20 | 分布在 X 和 Z 上的材料 | 通过 | `scriptChoosesUnionOrIndividualAxis` |
| 21 | 两轴各一套，只转化 Z | 通过 | `scriptChoosesUnionOrIndividualAxis` |
| 22 | 两工件争用一次显式转化 | 通过 | `scriptedHeatFollowsGameTimeAndPaidBeats` |
| 23 | 空架、绝缘物品、钻石的弧路 | 通过 | `newStandOutputWaitsUntilNextBeat` |
| 24 | 玩家放置、脚本生成及活塞推石，挑战失格 | 通过 | `sameStoneOnlyClosesItsBranch`、`temporaryObstructionStillDisqualifies` |
| 25 | 世界石头作为工件，台面石头透弧 | 通过 | `newStandOutputWaitsUntilNextBeat` |
| 26 | 自定义工件推回原处 | 通过 | `pistonRoundTripClearsWork`、`silentReplacementInvalidatesWork` |
| 27 | 四拍充电与六面连续放电 | 通过 | `oscillatingCoreChargesAfterFourHits` |
| 28 | 两面分别接收 1,000 与 250 RF/t | 通过 | `oscillatorObeysReceiverRatesAndCapacity` |
| 29 | 400,000 RF 加一次充电封顶 | 通过 | `oscillatorObeysReceiverRatesAndCapacity` |
| 30 | 单值弧长与闭区间 | 通过 | `lengthsAndUnorderedAxes` |
| 31 | 两行末尾对齐与全消耗 | 通过 | `columnsAlignFromEndRegardlessOfPathOrder` |
| 32 | 材料形状、长度和引用错误 | 通过 | `rejectsMixedFieldsBadShapesAndReferences` |
| 33 | 改变路径和列顺序 | 通过 | `columnsAlignFromEndRegardlessOfPathOrder`、`scriptChoosesUnionOrIndividualAxis` |
| 34 | 等长路径只取有料一条 | 通过 | `equalLengthsCanOnlyDrawFromSelectedPaidPath` |
| 35 | 三次自交同一支架 | 通过 | `columnsAlignFromEndRegardlessOfPathOrder` |
| 36 | 多分支硬条件、分数与优先级 | 通过 | `minimumBeforeThresholdAndScoredBeforePriority` |
| 37 | MSE 两端、越界与等值 | 通过 | `minimumBeforeThresholdAndScoredBeforePriority`、`noWorsePairingCanRescueMinimumScore` |
| 38 | 最小值不合格时拒绝次优配轴 | 通过 | `noWorsePairingCanRescueMinimumScore` |
| 39 | TNT 错错对错 | 通过 | `namedHooksForceRepairAndTntFallback`、`resetAndFallbackRestartCounts` |
| 40 | TNT 断弧后连错三拍 | 通过 | `namedHooksForceRepairAndTntFallback` |
| 41 | 省略目标与显式空目标 | 通过 | `emptyTargetsEndEachRoundAndChainStartsFresh` |
| 42 | 默认目标、结束、拒绝、重置 | 通过 | `scriptDecisionsRespectReservedMaterials` |
| 43 | 脚本替换与同拍爆炸 | 通过 | `scriptDecisionsRespectReservedMaterials`、`explosionCannotResurrectEarlierOrPendingWork` |
| 44 | 只给实体充电，清空脚本状态 | 通过 | `oscillatingCoreChargesAfterFourHits` |
| 45 | 抢料失败或拒绝均不转兜底 | 通过 | `scriptDecisionsRespectReservedMaterials` |
| 46 | 带料强制跳转后下一拍再判定 | 通过 | `scriptDecisionsRespectReservedMaterials`、`namedHooksForceRepairAndTntFallback` |
| 47 | 强制目标无直达、缺料和未声明 | 通过 | `scriptDecisionsRespectReservedMaterials`、`namedHooksForceRepairAndTntFallback` |
| 48 | 取消自动扣料，同时保留两组原料 | 通过 | `scriptDecisionsRespectReservedMaterials` |
| 49 | 显式转化与取消自动扣料并存 | 通过 | `scriptDecisionsRespectReservedMaterials` |
| 50 | 覆盖默认目标输出成品 | 通过 | `scriptDecisionsRespectReservedMaterials` |
| 51 | 缺失回调、异常、无返回值及非法目标 | 通过 | `conflictingInputsAndMissingHooksDisableOnlyTheirOwners`、`scriptDecisionsRespectReservedMaterials`、无脚本服务端 |
| 52 | 负值、逆序及无最佳值的 MSE 门槛 | 通过 | `rejectsInvalidThresholdsHoldsAndMissingLengths` |
| 53 | 计拍期间撤掉材料 | 通过 | `historicalPathsAndWithdrawnMaterialsCannotPay` |
| 54 | 争抢最后一件料，补料后再做 | 通过 | `paidPathSharesOneStandAndOnlyOneWorkpieceWins`、`scriptDecisionsRespectReservedMaterials` |
| 55 | 相变下一拍改变介质 | 通过 | `t2PhaseCrystalFormsOnlyDuringSurgeLongArcAndBecomesInsulator`、`t4FirmamentArcPreheatLockPolarizationAndColdScorch` |
| 56 | 一步配方缺长度或混入旧字段 | 通过 | `rejectsInvalidThresholdsHoldsAndMissingLengths`、`rejectsMixedFieldsBadShapesAndReferences` |
| 57 | T5 双轴再单轴、齐射或冷却 | 通过 | `celestialRequiresAllThreeOnOnePaidBeat` |
| 58 | 省略蓄轴、显式 0 与 2 | 通过 | `simultaneousVersusStoredAndGraceWindows` |
| 59 | 独立 2、5 拍蓄轴与默认状态宽限 | 通过 | `simultaneousVersusStoredAndGraceWindows` |
| 60 | 覆盖状态宽限与非法空值 | 通过 | `simultaneousVersusStoredAndGraceWindows`、`rejectsMixedFieldsBadShapesAndReferences` |
| 61 | 重复 X 超时，只清蓄轴 | 通过 | `simultaneousVersusStoredAndGraceWindows` |
| 62 | 历史路径不能供料 | 通过 | `historicalPathsAndWithdrawnMaterialsCannotPay` |
| 63 | 非法蓄轴组合 | 通过 | `rejectsInvalidThresholdsHoldsAndMissingLengths` |
| 64 | 核心消耗 255、256、512 个 T5 | 通过 | `factoryRequiresArcCoreAndExactReturns`、`coreHatchControlsActualPatterns` |
| 65 | 装入、执行、取出与绑定失效 | 通过 | `coreHatchControlsActualPatterns`、`ArcViewerClientProbe` |
| 66 | 一步与带回路配方未登记工厂 | 通过 | `ArcViewerClientProbe`、`factoryOrdersAreExplicitStableAndBounded` |
| 67 | 两条整单改为禁用 | 通过 | `ArcViewerClientProbe`、`reloadDropsOldOrdersAndBindings`、`executeAndWithdrawBothVariants` |
| 68 | 相同投入区分两个相位及废铜 | 通过 | `manualVariantsValidateAllOutputs`、`executeAndWithdrawBothVariants` |
| 69 | 同时声明禁用和整单 | 通过 | `emptyTargetsEndEachRoundAndChainStartsFresh`、`rejectsMixedFieldsBadShapesAndReferences` |
| 70 | 缺钻石、漏报副产物与催化剂返还 | 通过 | `manualVariantsValidateAllOutputs`、`factoryRequiresArcCoreAndExactReturns`、`executeAndWithdrawBothVariants` |
