# 奇点里的宇宙：完整玩法原型（v1.0.0）

规则版本 `1.0.0`：完整实现原初、凝聚、恒星、星系、视界五个时代，精确 BigInt 质量账本、固定 tick、分级支撑 T0–T4、一次性增强件、三类挑战宇宙与特殊样本、确定性混沌模块、受控玩家脚本沙箱，以及免服务器单文件试玩网页。

设计依据：[核心概念](../方案/增量游戏核心概念-微型宇宙.md)、[内容设计：原初与凝聚时代](../方案/增量游戏内容设计-原初与凝聚时代.md)、[内容设计：恒星至视界与跨轮系统](../方案/增量游戏内容设计-恒星至视界与跨轮系统.md)、[整体玩法方案](../方案/增量游戏整体玩法方案.md)。

## 试玩界面

直接用浏览器打开 `web/reactor.html`，不需要本地服务器。

- 创生页支持选择投入物质、自由利用率或分级支撑（T0–T4）、最多 3 件一次性增强件、可选混沌种子与普通/挑战宇宙架构。
- 第一轮分 7 步逐步放出面板（教学轮 ~10.6 分钟），每步只有一个目标；打完一轮后下一轮开局即显示全部面板；到达恒星/星系/视界时代后自动展开对应高阶面板。
- 改了 `src` 或 `web/app.js`、`web/style.css` 之后，运行 `node scripts/build-web.js` 重新生成。
- 调试用地址参数：`reactor.html?q=1e9&eta=0.8&all=1&speed=20` 直接开一轮并显示全部 9 个面板。

## 运行

需要 Node 18 以上，无第三方依赖。

```text
node test/core.test.js      # 规则核，35 项（覆盖五时代、支撑、增强件、挑战、混沌）
node test/script.test.js    # 玩家脚本协议与 VM 隔离沙箱，3 项
node test/web.test.js       # 界面逻辑，9 项（含首轮教学轮与五时代/挑战交互）
node test/bundle.test.js    # 单文件版本冒烟测试，3 项

node src/cli.js run --q 1e9 --k 1.25 --strategy horizon
node src/cli.js run --q 1.6e13 --support 4 --augments superconduct,primer,overclock_core --strategy horizon
node src/cli.js compare-eras --q 1e9 --k 1.25
node src/cli.js script --file <path> --q 1e6 --k 1.25
node src/cli.js sweep
node scripts/compare.js 1e6 1.25
node scripts/winners.js U6         # 支持 U4 / U5 / U6 同空间无偏扫描
```

测试请按上面的方式逐个直接运行。`node --test` 会另起子进程，在受限沙箱里可能报 `spawn EPERM`。

## 文件

| 文件 | 内容 |
| --- | --- |
| `src/params.js` | 全五时代与跨轮规则参数表（`1.0.0`） |
| `src/core.js` | 规则核：状态、五时代动作校验与推进、分级支撑、增强件、挑战、混沌、对账与结算 |
| `src/advisor.js` | 装置性价比建议，供策略、脚本报价与界面代买共用 |
| `src/strategies.js` | 通用规划器 `plan()` 与内置代表策略（含 `stellarDwarf`/`stellarGiant`/`galactic`/`horizon`） |
| `src/runner.js` | 策略运行器与事件记录 |
| `src/script-api.js` | 玩家脚本冻结快照、只读报价 API 与隔离 `node:vm` 沙箱执行器（含超时与 `memory` 回滚） |
| `src/cli.js` | 命令行：`run`、`sweep`、`script`、`compare-eras` |
| `web/app.js`、`web/style.css` | 五时代与创生配置试玩界面：纯函数渲染 + 薄 DOM 绑定 |
| `web/reactor.html` | 打包好的单文件版本，由 `scripts/build-web.js` 生成 |
| `scripts/compare.js`、`scripts/winners.js` | 打法比较与 U4/U5/U6 同空间扫描 |
| `test/` | 规则核、脚本沙箱、界面逻辑、单文件版本四组测试，共 50 项 |
| `reports/` | [U5-报告.md](reports/U5-报告.md) · [U6-报告.md](reports/U6-报告.md) · [V1.0-全时代验证报告.md](reports/V1.0-全时代验证报告.md) |

## 约定

- 质量用 BigInt，最小单位 `10^-9 Q`，任何时刻 `投入 = 弥散 + 凝聚结构 + 恒星 + 星系网络 + 视界黑洞 + 抽取口占用 + 已抽取 + 样本胚 + 散失`。
- 规则核不读时钟、不调用 `Math.random()`、不碰文件和网络；启用混沌模块时仅使用确定性种子 PRNG，同种子 100% 复现。
- 手动界面、内置策略与玩家脚本共用同一套动作协议（`act` / `step`），被拒动作不改变任何状态。

## 动作列表

| 时代 / 阶段 | 动作 | 说明 |
| --- | --- | --- |
| 原初 | `strike`、`setAuto`、`buyDevice`、`mature`、`collapse` | 击发、自动击发、买装置、投入成熟度、坍缩换规律 |
| 凝聚 | `form`、`dissolve`、`buyFlux`、`setExtract`、`setEmergency` | 凝聚/溶解结构（需势+质量损耗）、常规抽取与兜底抽取 |
| 跃迁 | `ascend` | 时代跃迁：凝聚 → 恒星 → 星系 → 视界（不占规律槽） |
| 恒星 | `igniteStar`、`quenchStar` | 点燃/熄灭三档恒星（`dwarf` / `main` / `giant`） |
| 星系 | `buildNode`、`dismantleNode` | 建/拆三类星系网络节点（`feeder` / `relay` / `anchor`） |
| 视界 | `formHorizon`、`setHorizon`、`devour`、`evaporateHorizon` | 凝成黑洞、3 档动态吸积、终极吞噬与蒸发收尾 |
| 结算 | `settle` | 最终结算，可选 `sampleTier`（`0..3` 普通样本或 `'special'` 挑战特殊样本） |
