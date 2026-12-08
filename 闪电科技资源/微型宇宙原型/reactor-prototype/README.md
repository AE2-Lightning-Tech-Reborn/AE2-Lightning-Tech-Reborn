# 奇点里的宇宙：完整闭环原型（v1.3.0）

规则版本 `1.3.0`：完整实现原初、凝聚、恒星、星系、视界五个时代、精确 BigInt 单堆与全集群质量账本、动态供电与暂停、分级支撑 T0–T4、一次性增强件、三类挑战宇宙与特殊样本、确定性混沌模块、受控玩家脚本沙箱、外部多轮经济与转化器升级、双堆协同，以及免服务器单文件试玩网页。

设计依据：[核心概念](../方案/增量游戏核心概念-微型宇宙.md)、[原初与凝聚时代](../方案/增量游戏内容设计-原初与凝聚时代.md)、[恒星至视界与跨轮系统](../方案/增量游戏内容设计-恒星至视界与跨轮系统.md)、[外部经济与多堆协同](../方案/增量游戏内容设计-外部经济与多堆协同.md)。

## 试玩界面

直接用浏览器打开 `web/reactor.html`，不需要本地服务器。

- 创生页支持选择投入物质、自由利用率或分级支撑（T0–T4）、最多 3 件一次性增强件、可选混沌种子与普通/挑战宇宙架构。
- 运行页保留首轮 7 步引导（教学轮 ~10.6 分钟），支持动态供电满足率（100%/50%/0% 断电冻结）、暂停与五时代全部 9 个面板。
- 改了 `src` 或 `web/app.js`、`web/style.css` 之后，运行 `node scripts/build-web.js` 重新生成。

## 运行

需要 Node 18 以上，无第三方依赖。

```text
node test/core.test.js      # 规则核，35 项（五时代、支撑、增强件、挑战、混沌）
node test/script.test.js    # 玩家脚本协议与 VM 隔离沙箱，3 项
node test/economy.test.js   # 外部多轮经济循环与转化器速率升级，3 项
node test/cluster.test.js   # 动态供电、2^(N-1) 耗电、双堆付费支援与物质传输，5 项
node test/web.test.js       # 界面逻辑，9 项
node test/bundle.test.js    # 单文件版本冒烟测试，3 项

node src/cli.js run --q 1e9 --k 1.25 --strategy horizon
node src/cli.js compare-eras --q 1e9 --k 1.25
node src/cli.js economy
node src/cli.js cluster --q 1e7 --k 1.25 --budget 2
node src/cli.js script --file <path> --q 1e6 --k 1.25
node scripts/winners.js U6         # 前两时代全 8 条件无偏扫描（支持 U4/U5/U6）
node scripts/scan-endgame.js       # 高时代 × 26 种增强件配装全组合扫描（1,456 组）
```

测试请按上面的方式逐个直接运行。`node --test` 会另起子进程，在受限沙箱里可能报 `spawn EPERM`。

## 文件

| 文件 | 内容 |
| --- | --- |
| `src/params.js` | 全五时代、跨轮成长与标定样本转化率参数表（`1.3.0`） |
| `src/core.js` | 规则核：五时代、动态供电/暂停、支撑、增强件、挑战、混沌、跨堆对账与结算 |
| `src/advisor.js` | 装置性价比建议，供策略、脚本报价与界面代买共用 |
| `src/strategies.js` | 通用规划器 `plan()` 与各时代代表策略 |
| `src/runner.js` | 单堆策略运行器与事件记录 |
| `src/script-api.js` | 玩家脚本冻结快照、只读报价 API 与隔离 `node:vm` 沙箱执行器 |
| `src/economy.js` | 外部支撑/增强件样本配方、转化器稀有来源 1–4 级速率升级与全链路多轮模拟 |
| `src/cluster.js` | 多堆 `2^(N-1)` 功耗调度、慢堆付费实时支援、精确守恒物质传输与双堆五情景对照 |
| `src/cli.js` | 命令行：`run`、`sweep`、`script`、`compare-eras`、`economy`、`cluster` |
| `web/app.js`、`web/style.css`、`web/reactor.html` | 五时代与动态供电单文件试玩界面 |
| `scripts/compare.js`、`scripts/winners.js`、`scripts/scan-endgame.js` | 打法比较、U4–U6 无偏扫描与高时代增强件全组合扫描 |
| `test/` | 六组自动化测试，共 58 项 |
| `reports/` | [U5-报告](reports/U5-报告.md) · [U6-报告](reports/U6-报告.md) · [V1.0-全时代验证报告](reports/V1.0-全时代验证报告.md) · [V1.3-完整闭环验证报告](reports/V1.3-完整闭环验证报告.md) |

## 动作列表

| 时代 / 阶段 | 动作 | 说明 |
| --- | --- | --- |
| 运行控制 | `setPower`、`setPaused` | 动态供电满足率 `0–1`（不加速，0% 内部冻结）；暂停不计入运行数 `N` |
| 原初 | `strike`、`setAuto`、`buyDevice`、`mature`、`collapse` | 击发、自动击发、买装置、成熟度、坍缩换规律 |
| 凝聚 | `form`、`dissolve`、`buyFlux`、`setExtract`、`setEmergency` | 凝聚/溶解结构、常规抽取与兜底抽取 |
| 跃迁 | `ascend` | 时代跃迁：凝聚 → 恒星 → 星系 → 视界（不占规律槽） |
| 恒星 | `igniteStar`、`quenchStar` | 点燃/熄灭三档恒星（`dwarf` / `main` / `giant`） |
| 星系 | `buildNode`、`dismantleNode` | 建/拆三类星系节点（`feeder` / `relay` / `anchor`） |
| 视界 | `formHorizon`、`setHorizon`、`devour`、`evaporateHorizon` | 黑洞种子、3 档动态吸积、终极吞噬与蒸发收尾 |
| 结算 | `settle` | 最终结算，可选 `sampleTier`（`0..3` 普通样本或 `'special'` 挑战特殊样本） |
