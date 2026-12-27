# 接口基线与性能对照

[回归命令](README.md) · [验收标准](acceptance.md) · [压力模型](stress-model.md) · [调度实现](dispatch.md)

验收环境：Minecraft 1.21.1、NeoForge 21.1.220、Java 21。

## 功能与短窗口验收记录

接口单测 114/114（含 `-PinterfaceAcceptance=true` 4/4）、I/O GameTest 70/70、调度专项严格模式 33/33 全部通过。

| 严格验收场景 | 修复前基线 | 最终结果 |
|---|---|---|
| 普通档导入、导出单测 | 持续开放等待 29 tick，周期窗口仅命中相位 9 | 持续开放等待 28 tick，20/20 相位全命中（`missed=[]`，`maxHitWait=1529`） |
| 快速档导入、导出单测 | 持续开放等待 19 tick，周期窗口仅命中相位 19 | 持续开放等待 15 tick，20/20 相位全命中（`missed=[]`，`maxHitWait=1896`） |
| 无线时间轮短窗口 GameTest | 普通仅命中相位 13，快速仅命中相位 3（各漏 19 目标） | 两档均 20/20 相位全命中（`missed=[]`），`Sparse import` 197 + 198 批 |
| 缺频道供电与缓存失效 GameTest | 定向 10 tick 漏供 20,000,000 FE，无线 0 FE | 定向与无线均 `inactiveFe=0`，恢复频道、转向、替换与能力失效全部通过 |

**持续生产与恢复**：相邻单目标与无线 1,024 目标导入/导出四种模式切换稳态阻塞均为 0，满槽阶段吞吐 100% 且逐键守恒（200 tick 首目标转移次数：普通档导入/导出 1,809、无线导出 1,782，快速档均为 5,400）；冷启动最长分别等 12 / 13 tick，热恢复最多等 1 tick 且阻塞为 0；1,024 目标稀疏热点切换两阶段各实收 197 批（共 25,216 个石头）。

## 5 轮独立 JVM 性能对照（历史记录）

测试参数：`--runs 5 --warmup 200 --samples 1200 --max-io-p99-ms 12`，对比优化前基线（`d850eda1`）。以下两组测量覆盖目标为空或配置不匹配的冷连接。

| Profile | 指标 | 基线中位数 | 最终中位数 | 变化 |
|---|---|---:|---:|---:|
| `export-empty-1024` | 整 tick 均值 / P99（ms） | 0.470 / 1.812 | **0.335 / 0.824** | -28.7% / -54.5% |
| `export-empty-1024` | 无线 I/O 均值 / P99（ms） | 0.0937 / 1.331 | **0.0006 / 0.0040** | -99.3% / -99.7% |
| `export-mismatch-1024` | 整 tick 均值 / P99（ms） | 0.446 / 1.554 | **0.393 / 0.980** | -12.0% / -36.9% |
| `export-mismatch-1024` | 无线 I/O 均值 / P99（ms） | 0.0982 / 1.016 | **0.0456 / 0.418** | -53.6% / -58.8% |

## 复现命令

```powershell
# 独立 JVM A/B 对照（将 $baseline 设为含同一测试夹具的基线仓库绝对路径）
$baseline = Read-Host '基线仓库绝对路径'
python scripts/run-wireless-export-benchmark.py --baseline $baseline `
  --profiles export-empty-1024 export-mismatch-1024 export-continuous-256x27 `
  --runs 5 --warmup 200 --samples 1200 --max-io-p99-ms 12 `
  --output build/reports/interface-export-ab

# 共享槽公平性 GameTest 与独立公平性基准
.\gradlew.bat --offline --no-configuration-cache -I scripts/interface-export-fairness-test.init.gradle runGameTestServer
$source = Join-Path $baseline 'src/main/java/com/moakiee/ae2lt/blockentity/OverloadedInterfaceBlockEntity.java'
.\scripts\run-interface-export-fairness-benchmark.ps1 -BaselineSource $source `
  -OutputDirectory build/reports/interface-fairness-27 -Runs 5 -Keys 27
```

[对照脚本](../../../scripts/run-wireless-export-benchmark.py) 每轮交替两个版本的启动顺序，五轮后自动调用 `checkWirelessIoBenchmarkRegression`。可按改动范围追加 `import-buffered-normal-1024x27`、`1024x27`、`import-period60-1024x27`、`high-cardinality-reject`、`equal-load-*`、`export-continuous-64x27/1024x1/1024x27` 等 profile。
