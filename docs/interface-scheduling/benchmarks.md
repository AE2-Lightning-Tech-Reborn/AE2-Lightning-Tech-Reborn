# 接口基线与性能对照

[回归命令](README.md) · [验收标准](acceptance.md) · [压力模型](stress-model.md) · [调度实现](dispatch.md)

## 2026-12-14 功能基线与 Part 1 修复结果

基线生产代码 `20122e9f`，Minecraft 1.21.1、NeoForge 21.1.220、Java 21。修复后接口单测 114/114（含 `-PinterfaceAcceptance=true` 4/4），接口 I/O GameTest 70/70，调度专项严格模式 32/32 全部通过。两套 GameTest 复用部分无线导入用例，分别统计。

| 严格验收场景 | 基线结果（`20122e9f`） | 修复后实测结果 |
|---|---|---|
| 普通档导入、导出单测 | 持续开放等待 29 tick，周期窗口仅命中相位 9 | 持续开放等待 28 tick，20/20 相位全命中（`missed=[]`，`maxHitWait=1529`） |
| 快速档导入、导出单测 | 持续开放等待 19 tick，周期窗口仅命中相位 19 | 持续开放等待 15 tick，20/20 相位全命中（`missed=[]`，`maxHitWait=1896`） |
| 无线时间轮短窗口 GameTest | 普通只命中相位 13，快速只命中相位 3（各漏 19 目标） | 两档均 20/20 相位全命中（`missed=[]`），`Sparse import` 197 + 198 批 |
| 缺频道时的供电 GameTest | 定向 10 tick 漏供 20,000,000 FE，无线 0 FE | 定向与无线均 `inactiveFe=0`，恢复频道后均重新供电 |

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

历史对照见 [I/O 简化记录](../io-simplification-20261015.md) 和[无线测试移植记录](../wireless-io-alpha3-test-port.md)。

## 2026-12-14 Part 3 优化实测（5 轮独立 JVM 对照基线 `d850eda1`）

### Round 1：冷连接过滤、时间轮去分配、原生木桶批量 `setChanged()` 与定向供电缓存

主要改动：
- `OverloadedInterfaceLogic` 配置变更回调实时失效 `exportConfigCache`，消除每 tick 36 槽 hash 重算；空导出配置时 `hasGridItemIoWork` 早退并降入 `IDLE`。
- 导出类型按配置过滤（`export-mismatch` 零时间轮条目）；`ConnectionState.resolveWrappers` 按需构建目标 `AEKeyType` 的 wrapper、复用 `IdentityHashMap`，且热路径在 BE 有效且未过期时跳过 `level.getBlockEntity`。
- 以 `ConnectionState` 内 `IdentityHashMap` 替代全局 `ioEntries` Map，消除每 tick `IoEntryKey` 分配；`resolveTargetLevel` 同维直返并消除热循环内 lambda 分配。
- 通过 `BarrelBlockEntityAccessor` 对严格匹配的原生 `BarrelBlockEntity` + `InvWrapper`（`lootTable == null`）执行直接 `NonNullList` 读写并合并为每木桶每 tick 单次 `setChanged()`。
- `tickNormalEnergy` 复用带 `ICapabilityInvalidationListener` 的定向供电缓存，并在 `InterfaceEnergyRoutingGameTests` 新增转向、替换、移卡与能力失效回归（33/33 严格通过）。

5 轮独立 JVM 正式对照结果（`--warmup 200 --samples 1200 --max-io-p99-ms 12`，三项均 `PASS / MEASURABLE_IMPROVEMENT`）：

| Profile | 指标 | 基线中位数（`d850eda1`） | Round 1 中位数 | 变化 |
|---|---|---:|---:|---:|
| `export-empty-1024` | 整 tick 均值 / P99（ms） | 0.457 / 1.851 | **0.342 / 0.863** | -25.0% / -53.4% |
| `export-empty-1024` | 无线 I/O 均值 / P99（ms） | 0.0929 / 1.319 | **0.0006 / 0.0042** | -99.3% / -99.7% |
| `export-mismatch-1024` | 整 tick 均值 / P99（ms） | 0.482 / 1.598 | **0.393 / 1.030** | -18.5% / -35.6% |
| `export-mismatch-1024` | 无线 I/O 均值 / P99（ms） | 0.1009 / 1.056 | **0.0461 / 0.413** | -54.3% / -60.9% |
| `export-continuous-256x27` | 整 tick 均值 / P95 / P99（ms） | 13.039 / 15.646 / 19.732 | **6.198 / 7.484 / 11.940** | -52.5% / -52.2% / -39.5% |
| `export-continuous-256x27` | 对照差值均值 / P99（ms） | 12.641 / 16.690 | **5.735 / 8.826** | -54.6% / -47.1% |
| `export-continuous-256x27` | 无线 I/O 均值 / P99（ms） | 9.094 / 13.537 | **2.418 / 3.613** | -73.4% / -73.3% |
| `export-continuous-256x27` | GC 时间占比 / 容量 TPS | 0.298% / 20.0 | **0.172% / 20.0** | -42.5% / 持平 |

回归验证：接口单测 114/114（含严格短窗口）、I/O GameTest 70/70、严格调度 GameTest 33/33 全部通过。

### Round 2：跨目标批量原生木桶导出、`RunningNetworkFeFallbackMixin` 无装箱早退与无限盘摘要去重

主要改动：
- `RunningNetworkFeFallbackMixin.ae2lt$supplementRunningGrid`：当 AE 供电已满足请求（`amount <= original`）时直接早退，消除每次 `extractAEPower` 的 `ThreadLocal` 查询与 `Double.valueOf` 装箱。
- `InfiniteStorageCellItem.writeSummary`：摘要未变化时跳过冗余 `DataComponent` 写入。
- `OverloadedInterfaceBlockEntity.flushBatchedBarrelExports`：`FAST` 模式且配置为唯一有界物品键时，以 27-bit 槽位掩码规划跨目标无冲突需求（全满木桶单次预扫早退），按精确逐项 `PowerCostUtil.cost` 合并单次 AE 能量检查/扣费（缺电自动回退逐桶逻辑），按键合并 `me.extract`（256× → 1×），并拆分为短小辅助方法保障预热期即完成 C2 编译。

5 轮独立 JVM 正式对照结果（`--warmup 200 --samples 1200 --max-io-p99-ms 12`，对照基线 `d850eda1`，三项均 `PASS / MEASURABLE_IMPROVEMENT`）：

| Profile | 指标 | 基线中位数（`d850eda1`） | Round 1 中位数 | Round 2 中位数 | 相对基线变化 |
|---|---|---:|---:|---:|---:|
| `export-empty-1024` | 整 tick 均值 / P99（ms） | 0.470 / 1.812 | 0.342 / 0.863 | **0.335 / 0.824** | -28.7% / -54.5% |
| `export-empty-1024` | 无线 I/O 均值 / P99（ms） | 0.0937 / 1.331 | 0.0006 / 0.0042 | **0.0006 / 0.0040** | -99.3% / -99.7% |
| `export-mismatch-1024` | 整 tick 均值 / P99（ms） | 0.446 / 1.554 | 0.393 / 1.030 | **0.393 / 0.980** | -12.0% / -36.9% |
| `export-mismatch-1024` | 无线 I/O 均值 / P99（ms） | 0.0982 / 1.016 | 0.0461 / 0.413 | **0.0456 / 0.418** | -53.6% / -58.8% |
| `export-continuous-256x27` | 整 tick 均值 / P95 / P99（ms） | 13.397 / 15.782 / 19.862 | 6.198 / 7.484 / 11.940 | **4.538 / 5.876 / 8.509** | -66.1% / -62.8% / -57.2% |
| `export-continuous-256x27` | 对照差值均值 / P99（ms） | 12.938 / 16.660 | 5.735 / 8.826 | **4.148 / 7.143** | -67.9% / -57.1% |
| `export-continuous-256x27` | 无线 I/O 均值 / P99（ms） | 9.270 / 13.522 | 2.418 / 3.613 | **0.980 / 2.027** | -89.4% / -85.0% |
| `export-continuous-256x27` | GC 时间占比 / 容量 TPS | 0.305% / 20.0 | 0.172% / 20.0 | **0.140% / 20.0** | -54.1% / 持平 |

回归验证：接口单测 114/114（含严格短窗口）、I/O GameTest 70/70（1.592 min）、严格调度 GameTest 33/33 全部通过。

### Round 3：无装箱导入缓冲、无组件补丁槽键快路径与原生木桶批量导入扣费

主要改动：
- `importBuffer` 底层替换为 fastutil `Object2LongLinkedOpenHashMap<AEKey>`（保持 `Map<AEKey, Long>` 契约），`addToImportBuffer` 改用单次无装箱 `addTo` 并在已存在键时跳过冗余 `onBuffered`。
- `ImportSlotKeyCache.keyForSlot` 增加 `slotItems` + `slotPlainItem` + `stack.isComponentsPatchEmpty()` O(1) 快路径，对普通物品免除 `PatchedDataComponentMap.equals`。
- `scanDirectBarrelSlots` 增加单桶批量 AE 能量检查与单次扣费（缺电自动回退逐槽逻辑），将导出黑名单与无过滤快路径外提到槽循环外。

5 轮独立 JVM 正式对照结果（`--warmup 200 --samples 1200 --max-io-p99-ms 12`，对照基线 `d850eda1`，两项导入均判定 `MEASURABLE_IMPROVEMENT`）：

| Profile | 指标 | 基线中位数（`d850eda1`） | Round 3 中位数 | 相对基线变化 |
|---|---|---:|---:|---:|
| `1024x27` | 整 tick 均值 / P95 / P99（ms） | 45.618 / 53.012 / 57.572 | **17.373 / 20.406 / 25.867** | -61.9% / -61.5% / -55.1% |
| `1024x27` | 无线 I/O 均值 / P99（ms） | 31.343 / 39.870 | **3.398 / 4.745** | -89.2% / -88.1% |
| `1024x27` | `>50ms` 比例 / GC 占比 | 17.83% / 1.197% | **0.083% / 0.427%** | -99.5% / -64.3% |
| `import-buffered-normal-1024x27` | 整 tick 均值 / P95 / P99（ms） | 25.960 / 53.013 / 57.377 | **15.698 / 21.046 / 24.186** | -39.5% / -60.3% / -57.8% |
| `import-buffered-normal-1024x27` | 无线 I/O 均值 / P99（ms） | 11.408 / 39.649 | **1.619 / 5.946** | -85.8% / -85.0% |
| `import-buffered-normal-1024x27` | `>50ms` 比例 / GC 占比 | 24.33% / 0.642% | **0.083% / 0.415%** | -99.7% / -35.3% |

（注：两项 1,024×27 导入场景中，测试夹具自身每 tick 向 1,024 个木桶写入 27,648 个物品约占 ~14.0 ms 固定底噪，因此相对空闲对照的绝对差值 `adjustedMean`/`adjustedP99` 物理下界高于 10/15 ms，但接口 I/O 本身均已压至 6 ms 以内且全部 7 项指标大幅改善。）

回归验证：接口单测 114/114（含严格短窗口）、I/O GameTest 70/70（1.578 min）、严格调度 GameTest 33/33 全部通过。

### Round 4：接口级普通物品键规范化缓存（消除 1,024 目标 `AEItemKey.equals`）

主要改动：
- 在 `OverloadedInterfaceBlockEntity` 新增 `plainItemKeyCache`（`Reference2ObjectOpenHashMap<Item, AEItemKey>`，上限 4,096），`ImportSlotKeyCache.keyForSlot` 对无组件补丁的普通物品复用同一 canonical `AEItemKey` 实例，使 `importBuffer.addTo` 命中指针相等 O(1) 快路径，免除 27,648 次/tick 的 `AEItemKey.equals` → `PatchedDataComponentMap.equals`。

5 轮独立 JVM 正式对照结果（`1024x27`，对照基线 `d850eda1`，`MEASURABLE_IMPROVEMENT`）：

| Profile | 指标 | 基线中位数 | Round 3 中位数 | Round 4 中位数 | 相对 Round 3 / 基线变化 |
|---|---|---:|---:|---:|---:|
| `1024x27` | 整 tick 均值 / P99（ms） | 42.557 / 58.407 | 17.373 / 25.867 | **15.605 / 23.205** | -10.2% / -63.3%（均值） |
| `1024x27` | 无线 I/O 均值 / P99（ms） | 29.029 / 39.091 | 3.398 / 4.745 | **2.675 / 3.915** | **-21.3%** / **-90.8%**（均值） |
| `1024x27` | GC 占比 | 1.100% | 0.427% | **0.383%** | -10.3% / -65.2% |

### 回退实验与边际效应收口边界（Round 5–6）

- **Round 5（已回退）**：在 `ConnectionState` 上接入 NeoForge `ICapabilityInvalidationListener`，未失效时跳过 20-tick 分片中的 `getBlockEntity` 与 `createWrapper`。`export-mismatch-1024` 快筛 I/O 均值 `0.054–0.059 ms`、P99 `0.484–0.540 ms`，较 Round 2（`0.0456 ms` / `0.418 ms`）无正收益——剩余开销已由每 20 tick 一次的 `getOrRefreshValidConnections` 校验主导。
- **Round 6（已回退）**：将 `scanDirectBarrelSlots` 每桶单次 AE 能量检查/扣费进一步合并至整 tick 预算。`1024x27` 快筛相对基线占比（10.75%）未优于 Round 4（9.21%），且空闲对照因提前能量探测增加 `ioP99` 毛刺（`0.901 → 2.376 ms`）。
- **边际效应边界**：连续两轮对主要剩余热点的深挖均无净正收益，确认收口。当前剩余开销主要由原版物理与外部契约下限决定：`export-continuous-256x27` 剩余 `0.980 ms`（256 次原生木桶比较器 `setChanged()` + 6,912 次 `ItemStack` 构建 + 27 次 ME 提取），`1024x27` 剩余 `2.675 ms`（1,024 次原生木桶 `setChanged()` + 27,648 次槽位遍历），`export-empty-1024` 已压至 `0.0006 ms`。
