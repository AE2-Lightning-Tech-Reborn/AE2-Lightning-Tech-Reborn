# 接口基线与性能对照

[回归命令](README.md) · [验收标准](acceptance.md) · [压力模型](stress-model.md) · [调度实现](dispatch.md)

## 2026-12-14 功能基线

生产代码 `20122e9f`，Minecraft 1.21.1、NeoForge 21.1.220、Java 21。接口单测 114/114，接口 I/O GameTest 70/70，调度专项默认 32/32，严格 29/32。两套 GameTest 复用部分无线导入用例，分别统计。

| 严格验收场景 | 本次结果 | 修复目标 |
|---|---|---|
| 普通档导入、导出单测 | 持续开放等待 29 tick，周期窗口仅命中相位 9 | 两组各 20/20 |
| 快速档导入、导出单测 | 持续开放等待 19 tick，周期窗口仅命中相位 19 | 两组各 20/20 |
| 无线时间轮短窗口 | 普通只命中相位 13，快速只命中相位 3。两档均有 19 个目标始终没有交付 | 两档各 20/20 |
| 缺频道时的供电 | 10 tick 内定向接收端累积 20,000,000 FE，无线为 0 FE。两种模式恢复频道后均重新供电 | 两种模式缺频道时均为 0 FE |

## 持续生产与恢复

| 场景 | 普通档 200 tick 首目标转移次数 | 快速档 200 tick 首目标转移次数 |
|---|---:|---:|
| 相邻单目标导入、导出 | 1,809 | 5,400 |
| 无线 1,024 目标导入 | 1,809 | 5,400 |
| 无线 1,024 目标导出 | 1,782 | 5,400 |

四种模式切换测试的稳态阻塞均为 0，满槽生产或消耗阶段吞吐均为 100%，逐键守恒。导入恢复测试中，相邻和无线冷启动最长分别等 12、13 tick，热恢复均最多等 1 tick，热恢复阻塞为 0。

稀疏负载中，1,024 台机器的热点从首台切换到末台，两个 200 tick 阶段各收到 197 批，合计 25,216 个石头全部入网。这个用例检查持续产出时能否跟上生产，不测整服耗时。

## 性能对照

在候选版根目录执行，将 `$baseline` 设为含同一测试夹具的基线根目录，`--output` 使用新目录。先跑空配置、类型不匹配和连续供料，分别检查空闲扫描、无效匹配和有效转移成本。

```powershell
$baseline = Read-Host '基线仓库绝对路径'
python scripts/run-wireless-export-benchmark.py --baseline $baseline `
  --profiles export-empty-1024 export-mismatch-1024 export-continuous-256x27 `
  --runs 5 --warmup 200 --samples 1200 --max-io-p99-ms 12 `
  --output build/reports/interface-export-ab
```

[对照脚本](../../scripts/run-wireless-export-benchmark.py) 每轮交替两个版本的启动顺序。五轮后自动调用 `checkWirelessIoBenchmarkRegression`，查看 `manifest.json` 和各场景的 `comparison.log`。示例显式采用 Gradle 默认 I/O P99 门槛 12 ms，Python 脚本省略该参数时为 4 ms。`--runs 1` 适合检查夹具和报告生成，正式比较需要 5 轮。

| 改动 | 建议追加的 profile 或测试 |
|---|---|
| 普通档预测和快速档吞吐 | `import-buffered-normal-1024x27`、`1024x27`、`import-period60-1024x27` |
| 背压与恢复 | `high-cardinality-reject`、`equal-load-recovery`、`equal-load-partial-recovery`、`equal-load-sustained` |
| 目标规模和资源数量 | `export-continuous-64x27`、`export-continuous-1024x1`、`export-continuous-1024x27` |
| 共享槽轮转 | `./gradlew.bat --offline --no-configuration-cache -I scripts/interface-export-fairness-test.init.gradle runGameTestServer` |

独立公平性基准使用[专用脚本](../../scripts/run-interface-export-fairness-benchmark.ps1)，从基线目录读取同名方块实体源码，`-Keys` 支持 3 和 27。运行前将 `$baseline` 设为基线仓库根目录。

```powershell
$source = Join-Path $baseline 'src/main/java/com/moakiee/ae2lt/blockentity/OverloadedInterfaceBlockEntity.java'
.\scripts\run-interface-export-fairness-benchmark.ps1 -BaselineSource $source `
  -OutputDirectory build/reports/interface-fairness-27 -Runs 5 -Keys 27
```

历史对照见 [I/O 简化记录](../io-simplification-20261015.md) 和[无线测试移植记录](../wireless-io-alpha3-test-port.md)。下一轮评估优化收益时用同一夹具重新采集两版数据。
