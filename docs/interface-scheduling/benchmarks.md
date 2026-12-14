# 接口基线与性能对照

[回归命令](README.md) · [验收标准](acceptance.md) · [压力模型](stress-model.md) · [调度实现](dispatch.md)

验收环境：Minecraft 1.21.1、NeoForge 21.1.220、Java 21。

## 功能与短窗口验收

接口单测 114/114（含 `-PinterfaceAcceptance=true` 4/4）、I/O GameTest 70/70、调度专项严格模式 33/33 全部通过。

| 严格验收场景 | 修复前基线 | 最终结果 |
|---|---|---|
| 普通档导入、导出单测 | 持续开放等待 29 tick，周期窗口仅命中相位 9 | 持续开放等待 28 tick，20/20 相位全命中（`missed=[]`，`maxHitWait=1529`） |
| 快速档导入、导出单测 | 持续开放等待 19 tick，周期窗口仅命中相位 19 | 持续开放等待 15 tick，20/20 相位全命中（`missed=[]`，`maxHitWait=1896`） |
| 无线时间轮短窗口 GameTest | 普通仅命中相位 13，快速仅命中相位 3（各漏 19 目标） | 两档均 20/20 相位全命中（`missed=[]`），`Sparse import` 197 + 198 批 |
| 缺频道供电与缓存失效 GameTest | 定向 10 tick 漏供 20,000,000 FE，无线 0 FE | 定向与无线均 `inactiveFe=0`，恢复频道、转向、替换与能力失效全部通过 |

**持续生产与恢复**：相邻单目标与无线 1,024 目标导入/导出四种模式切换稳态阻塞均为 0，满槽阶段吞吐 100% 且逐键守恒（200 tick 首目标转移次数：普通档导入/导出 1,809、无线导出 1,782，快速档均为 5,400）；冷启动最长分别等 12 / 13 tick，热恢复最多等 1 tick 且阻塞为 0；1,024 目标稀疏热点切换两阶段各实收 197 批（共 25,216 个石头）。

## 5 轮独立 JVM 性能对照（历史记录）

测试参数：`--runs 5 --warmup 200 --samples 1200 --max-io-p99-ms 12`，对比优化前基线（`d850eda1`）。注：`export-continuous-256x27`、`import-buffered-normal-1024x27` 与 `1024x27` 为含已移除的 `BarrelBlockEntityAccessor` 原版木桶直写路径时的历史实测；`export-empty-1024` 与 `export-mismatch-1024` 不依赖木桶直写。当前版本保留冷连接配置过滤、时间轮去分配、定向供电缓存、`RunningNetworkFeFallbackMixin` 无装箱早退、无限盘摘要去重、`Object2LongLinkedOpenHashMap` 导入缓冲与通用 `plainItemKeyCache`，移除了绕过 `InvWrapper` 的木桶直写以保障 Mod 兼容性：

| Profile | 指标 | 基线中位数 | 最终中位数 | 变化 |
|---|---|---:|---:|---:|
| `export-empty-1024` | 整 tick 均值 / P99（ms） | 0.470 / 1.812 | **0.335 / 0.824** | -28.7% / -54.5% |
| `export-empty-1024` | 无线 I/O 均值 / P99（ms） | 0.0937 / 1.331 | **0.0006 / 0.0040** | -99.3% / -99.7% |
| `export-mismatch-1024` | 整 tick 均值 / P99（ms） | 0.446 / 1.554 | **0.393 / 0.980** | -12.0% / -36.9% |
| `export-mismatch-1024` | 无线 I/O 均值 / P99（ms） | 0.0982 / 1.016 | **0.0456 / 0.418** | -53.6% / -58.8% |
| `export-continuous-256x27` | 整 tick 均值 / P95 / P99（ms） | 13.397 / 15.782 / 19.862 | **4.538 / 5.876 / 8.509** | -66.1% / -62.8% / -57.2% |
| `export-continuous-256x27` | 对照差值均值 / P99（ms） | 12.938 / 16.660 | **4.148 / 7.143** | -67.9% / -57.1% |
| `export-continuous-256x27` | 无线 I/O 均值 / P99（ms） | 9.270 / 13.522 | **0.980 / 2.027** | -89.4% / -85.0% |
| `export-continuous-256x27` | GC 时间占比 / 容量 TPS | 0.305% / 20.0 | **0.140% / 20.0** | -54.1% / 持平 |
| `import-buffered-normal-1024x27` | 整 tick 均值 / P99（ms） | 25.960 / 57.377 | **15.698 / 24.186** | -39.5% / -57.8% |
| `import-buffered-normal-1024x27` | 无线 I/O 均值 / P99（ms） | 11.408 / 39.649 | **1.619 / 5.946** | -85.8% / -85.0% |
| `import-buffered-normal-1024x27` | `>50ms` 比例 / GC 占比 | 24.33% / 0.642% | **0.083% / 0.415%** | -99.7% / -35.3% |
| `1024x27` | 整 tick 均值 / P99（ms） | 42.557 / 58.407 | **15.605 / 23.205** | -63.3% / -60.3% |
| `1024x27` | 无线 I/O 均值 / P99（ms） | 29.029 / 39.091 | **2.675 / 3.915** | -90.8% / -90.0% |
| `1024x27` | GC 占比 | 1.100% | **0.383%** | -65.2% |

注：两项 `1024x27` 导入场景中，测试夹具自身每 tick 向 1,024 个木桶写入 27,648 个物品约占 ~14.0 ms 固定底噪，接口 I/O 净耗时均已压至 6 ms 以内。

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

[对照脚本](../../scripts/run-wireless-export-benchmark.py) 每轮交替两个版本的启动顺序，五轮后自动调用 `checkWirelessIoBenchmarkRegression`。可按改动范围追加 `import-buffered-normal-1024x27`、`1024x27`、`import-period60-1024x27`、`high-cardinality-reject`、`equal-load-*`、`export-continuous-64x27/1024x1/1024x27` 等 profile。历史对照见 [I/O 简化记录](../io-simplification-20261015.md) 和[无线测试移植记录](../wireless-io-alpha3-test-port.md)。

## 已验证未采纳或已移除的实验

- **`BarrelBlockEntityAccessor` 原版木桶直写绕过（已移除）**：直接读写 `BarrelBlockEntity.items` 以合并 `setChanged()` 虽可显著压低木桶基准耗时，但会跳过 `InvWrapper` 与 `Container.setItem/removeItem/canPlaceItem`，对 Mixin 拦截原版木桶的优化/审计/堆叠 Mod 存在隐性语义风险，已移除并统一回归标准 `IItemHandler` 路径。
- **冷连接能力失效监听器跳查（已回退）**：在 `ConnectionState` 上接入 NeoForge `ICapabilityInvalidationListener` 以跳过 20-tick 分片中的 `getBlockEntity` 与 `createWrapper`，`export-mismatch-1024` I/O 均值 `0.054–0.059 ms`、P99 `0.484–0.540 ms` 反而略劣于当前版本，剩余开销已由 20-tick 一次的 `getOrRefreshValidConnections` 校验主导。
- **整 tick 导入能量预检合并（已回退）**：将 `scanDirectBarrelSlots` 单桶扣费合并至整 tick 预算后，`1024x27` 无净收益且空闲对照 `ioP99` 毛刺上升（`0.901 → 2.376 ms`）。
