# 奇点里的宇宙：完整闭环原型（v1.4.0）

规则版本 `1.4.0`：完整实现原初、凝聚、恒星、星系、视界五个时代、精确 BigInt 单堆与全集群质量账本、动态供电/5 域分结构供电优先级与暂停、分级支撑 T0–T4、一次性增强件、三类挑战宇宙与特殊样本、确定性混沌模块、自动化核心与 5 级策略卡逐级解锁、两级回调（`onTick`/`planRun`）受控玩家脚本沙箱与策略报告、外部多轮经济与转化器升级、双堆协同，以及免服务器单文件四视图全功能工作台。

设计依据：[核心概念](../方案/增量游戏核心概念-微型宇宙.md)、[原初与凝聚时代](../方案/增量游戏内容设计-原初与凝聚时代.md)、[恒星至视界与跨轮系统](../方案/增量游戏内容设计-恒星至视界与跨轮系统.md)、[外部经济与多堆协同](../方案/增量游戏内容设计-外部经济与多堆协同.md)、[规格-U11](../方案/规格-U11-供电优先级、自动化核心与全功能工作台.md)。

## 试玩与全功能工作台界面

直接用浏览器打开 `web/reactor.html`，不需要本地服务器。

- **微型宇宙视图**：创生页支持“自由沙盒 / 外部经济账本”双模式、投入物质、自由利用率或分级支撑（T0–T4）、最多 3 件一次性增强件、可选混沌种子与普通/挑战宇宙架构；运行页保留首轮 7 步引导（教学轮 ~10.6 分钟），支持动态供电满足率（100%/50%/25%/0%）、5 耗电域 `P1–P5` 分结构优先级调度、暂停与五时代全部 9 个面板。
- **外部经济与转化器视图**：管理累计资源点与 7 种样本库存、制作自动化核心与 5 张策略卡、升级转化器稀有来源 Lv 1–4 并兑换资源、一键模拟 T0→T4 全链路自循环。
- **脚本与沙盘视图**：浏览内置策略卡阶梯（未解锁严格隐藏源码）、查看/复制已解锁源码、编辑自定义 `onTick`/`planRun` 脚本、无界面全速沙盘试跑与三策略报告对比、挂载脚本托管运行堆以及 `planRun` 多轮连续调度。
- **双堆协同视图**：调整供电预算、观察 `2^(N-1)` 耗电倍率与单堆暂停不计 `N`、开关慢堆付费实时支援、执行精确守恒跨堆物质传输并运行双堆五情景对照。
- 改了 `src` 或 `web/app.js`、`web/style.css` 之后，运行 `node scripts/build-web.js` 重新生成。

## 运行

需要 Node 18 以上，无第三方依赖。

```text
node test/core.test.js      # 规则核，36 项（五时代、支撑、增强件、挑战、混沌、供电优先级）
node test/script.test.js    # 玩家脚本协议、onTick/planRun 多轮调度与 VM 隔离沙箱，7 项
node test/economy.test.js   # 外部多轮经济、自动化核心/策略卡解锁与转化器升级，4 项
node test/cluster.test.js   # 动态供电、2^(N-1) 耗电、双堆付费支援与物质传输，5 项
node test/web.test.js       # 四视图工作台界面逻辑，10 项
node test/bundle.test.js    # 单文件版本离线冒烟测试，4 项

node src/cli.js run --q 1e9 --k 1.25 --strategy horizon
node src/cli.js compare-eras --q 1e9 --k 1.25
node src/cli.js sandbox --q 1e6 --k 1.25
node src/cli.js economy
node src/cli.js cluster --q 1e7 --k 1.25 --budget 2
node src/cli.js script --file <path> --q 1e6 --k 1.25 [--multi --runs 3]
node scripts/winners.js U6         # 前两时代全 8 条件无偏扫描（支持 U4/U5/U6）
node scripts/scan-endgame.js       # 高时代 × 26 种增强件配装全组合扫描（1,456 组）
```

测试请按上面的方式逐个直接运行。`node --test` 会另起子进程，在受限沙箱里可能报 `spawn EPERM`。

## 文件

| 文件 | 内容 |
| --- | --- |
| `src/params.js` | 全五时代、供电域、跨轮成长与标定样本转化率参数表（`1.4.0`） |
| `src/core.js` | 规则核：五时代、动态供电与 5 域优先级、暂停、支撑、增强件、挑战、混沌、跨堆对账与结算 |
| `src/advisor.js` | 装置性价比建议，供策略、脚本报价与界面代买共用 |
| `src/strategies.js` | 通用规划器 `plan()` 与各时代代表策略 |
| `src/runner.js` | 单堆策略运行器与事件记录 |
| `src/automation.js` | 平台无关自动化核心/5 级策略卡库、只读快照与报价、标准策略报告、跨环境沙盘执行器 |
| `src/script-api.js` | Node 端 `node:vm` 隔离沙箱、`onTick`/`planRun` 连续多轮调度与无界面沙盘批量对比 |
| `src/economy.js` | 外部支撑/增强件/核心/策略卡配方、转化器稀有来源 1–4 级速率升级与全链路多轮模拟 |
| `src/cluster.js` | 多堆 `2^(N-1)` 功耗调度、慢堆付费实时支援、精确守恒物质传输与双堆五情景对照 |
| `src/cli.js` | 命令行：`run`、`sweep`、`script`、`sandbox`、`compare-eras`、`economy`、`cluster` |
| `web/app.js`、`web/style.css`、`web/reactor.html` | 单文件四视图全功能工作台（微型宇宙 / 外部经济 / 脚本沙盘 / 双堆协同） |
| `scripts/compare.js`、`scripts/winners.js`、`scripts/scan-endgame.js` | 打法比较、U4–U6 无偏扫描与高时代增强件全组合扫描 |
| `test/` | 六组自动化测试，共 66 项 |
| `reports/` | [U5-报告](reports/U5-报告.md) · [U6-报告](reports/U6-报告.md) · [V1.0-全时代验证报告](reports/V1.0-全时代验证报告.md) · [V1.3-完整闭环验证报告](reports/V1.3-完整闭环验证报告.md) · [V1.4-完整玩法方案验收报告](reports/V1.4-完整玩法方案验收报告.md) |

## 动作列表

| 时代 / 阶段 | 动作 | 说明 |
| --- | --- | --- |
| 运行控制 | `setPower`、`setPriority`、`setPaused` | 动态供电满足率 `0–1`（不加速，0% 内部冻结）；5 耗电域 `1–5` 级优先级调度；暂停不计入运行数 `N` |
| 原初 | `strike`、`setAuto`、`buyDevice`、`mature`、`collapse` | 击发、自动击发、买装置、成熟度、坍缩换规律 |
| 凝聚 | `form`、`dissolve`、`buyFlux`、`setExtract`、`setEmergency` | 凝聚/溶解结构、常规抽取与兜底抽取 |
| 跃迁 | `ascend` | 时代跃迁：凝聚 → 恒星 → 星系 → 视界（不占规律槽） |
| 恒星 | `igniteStar`、`quenchStar` | 点燃/熄灭三档恒星（`dwarf` / `main` / `giant`） |
| 星系 | `buildNode`、`dismantleNode` | 建/拆三类星系节点（`feeder` / `relay` / `anchor`） |
| 视界 | `formHorizon`、`setHorizon`、`devour`、`evaporateHorizon` | 黑洞种子、3 档动态吸积、终极吞噬与蒸发收尾 |
| 结算 | `settle` | 最终结算，可选 `sampleTier`（`0..3` 普通样本或 `'special'` 挑战特殊样本） |
