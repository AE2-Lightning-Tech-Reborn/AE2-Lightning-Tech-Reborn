# 天枢调度与自适应倍增基准复现与终审结果

[返回总览](README.md) · [验收标准与测试入口](acceptance-and-stress.md) · [CPU 调度机制](cpu-scheduling.md)

测试环境：Minecraft 1.21.1、NeoForge 21.1.220、Java 21。以下命令均在仓库根目录 PowerShell 执行。

## 复现命令

```powershell
# 1. L1/L2 探测与天枢时间轮严格验收单测
.\gradlew.bat --offline test --rerun '-PtianshuAcceptance=true' `
  --tests 'com.moakiee.ae2lt.logic.provider.*' `
  --tests 'com.moakiee.ae2lt.crafting.timewheel.*'
.\gradlew.bat --offline adaptiveBatchStress --rerun '-PproviderAcceptance=true'

# 2. L3 真实世界 GameTest（天枢调度 + 无线整单交付 14 项 + 大整数订单 24 项）
.\gradlew.bat --offline --no-configuration-cache -I scripts/tianshu-dispatch-test.init.gradle runGameTestServer
.\gradlew.bat --offline --no-configuration-cache -I scripts/bigint-gametest.init.gradle runGameTestServer

# 3. L4 20 TPS 限速专用服五档压测（S1/S2 普通供应器阵列）
.\gradlew.bat --offline --no-configuration-cache -I scripts/tianshu-dedicated-server-bench.init.gradle -PtianshuScenario=S1 -PtianshuNormalBatch=false -PtianshuBgMs=10 -PtianshuProviders=32 -PtianshuControlTicks=1200 -PtianshuWarmupTicks=200 -PtianshuSampleTicks=1400 runServer
.\gradlew.bat --offline --no-configuration-cache -I scripts/tianshu-dedicated-server-bench.init.gradle -PtianshuScenario=S1 -PtianshuNormalBatch=true  -PtianshuBgMs=10 -PtianshuProviders=32 -PtianshuControlTicks=1200 -PtianshuWarmupTicks=200 -PtianshuSampleTicks=1400 runServer
.\gradlew.bat --offline --no-configuration-cache -I scripts/tianshu-dedicated-server-bench.init.gradle -PtianshuScenario=S1 -PtianshuNormalBatch=true  -PtianshuBgMs=30 -PtianshuProviders=32 -PtianshuControlTicks=1200 -PtianshuWarmupTicks=200 -PtianshuSampleTicks=1400 runServer
.\gradlew.bat --offline --no-configuration-cache -I scripts/tianshu-dedicated-server-bench.init.gradle -PtianshuScenario=S2 -PtianshuNormalBatch=true  -PtianshuBgMs=40 -PtianshuBlockedJobs=40 -PtianshuFastJobs=8 -PtianshuControlTicks=1200 -PtianshuWarmupTicks=200 -PtianshuSampleTicks=1400 runServer
.\gradlew.bat --offline --no-configuration-cache -I scripts/tianshu-dedicated-server-bench.init.gradle -PtianshuScenario=S2 -PtianshuNormalBatch=true  -PtianshuBgMs=47 -PtianshuBlockedJobs=40 -PtianshuFastJobs=8 -PtianshuControlTicks=1200 -PtianshuWarmupTicks=200 -PtianshuSampleTicks=1400 runServer
.\gradlew.bat --offline --no-configuration-cache -I scripts/tianshu-dedicated-server-bench.init.gradle -PtianshuScenario=S2 -PtianshuNormalBatch=true  -PtianshuBgMs=55 -PtianshuBlockedJobs=40 -PtianshuFastJobs=8 -PtianshuControlTicks=1200 -PtianshuWarmupTicks=200 -PtianshuSampleTicks=1400 runServer

# 4. L4 20 TPS 限速专用服五档压测（S3 无线产线联调：4×64=256 台机器，供应器投料 + 接口独立回收）
foreach ($load in 10, 30, 40, 47, 55) {
    .\gradlew.bat --offline --console=plain --no-configuration-cache `
      -I scripts/tianshu-dedicated-server-bench.init.gradle `
      '-PtianshuScenario=S3' '-PtianshuNormalBatch=true' `
      '-PtianshuProviders=4' '-PtianshuTargets=64' "-PtianshuBgMs=$load" `
      '-PtianshuSetupTicks=120' '-PtianshuControlTicks=1200' `
      '-PtianshuWarmupTicks=200' '-PtianshuSampleTicks=1400' runServer
}
```

（注：专用服压测脚本使用 `127.0.0.1:25598` 并自动写入 `eula=true`，需在已接受 Minecraft 服务端 EULA 的环境运行。）

## 1. L1/L2/L3 终验汇总（优化前基线 vs 最终状态）

| 维度 / 场景 | 优化前基线 | 最终实测 | 总体变化 |
|---|---:|---:|---|
| **L1 满载目标探测**（容量 64，剩 0） | 8 次 `SIMULATE`，历史归 1 | **2 次 `SIMULATE`**，历史保 **128** | `SIMULATE` **-75.0%**，零历史抹杀 |
| **L1 非 2 的幂次单原料**（21 槽 / 100 罐） | 16/21（6 sim）· 64/100（8 sim） | **21/21（1 sim）** · **100/100（1 sim）** | 一步精准填满，`SIMULATE` **-83%~-88%** |
| **L1 多原料稳态 64 份多余探测**（80t） | 225 次 | **2 次** | **-99.1%** |
| **L2 S1 单大单**（100,000 份，普通单推） | 17.45 ms/t · 19.70 MB/t · 100,000 扣电 | **~3.1 ms/t** · **13.38 MB/t** · **22 扣电** | 耗时 **-82%+** · 分配 **-32%** · 扣电 **-99.98%** |
| **L2 S2 48 并发阻塞**（40 慢机 + 8 高速） | 2.14 ms/t · 1.09 MB/t · 5,000 空探 | **0.32 ms/t** · **0.57 MB/t** · **600 空探**（含交错窗口 760） | 耗时 **-85%** · 分配 **-48%** · 空探 **-88%** |
| **L2 S3 512 任务共享原料停泊** | 436.71 ms/t · 193.92 MB/t · 3,932,160 误唤醒 | **0.20–0.30 ms/t** · **0.12 MB/t** · **0 误唤醒** | **>1,400× 加速** · 分配 **-99.94%** · **0 误唤醒** |
| **L3 真实世界 GameTest** | — | **`tianshu-dispatch-test` 14/14**（含 4 组无线整单 2,049 交付）+ **`bigint-gametest` 24/24** | 隔离、热切换、NBT、闭环单份兜底与无线回收全绿 |

## 2. L4 20 TPS 专用服五档终验：普通供应器阵列（S1 / S2）

参数：`setup=120 / control=1200 / warmup=200 / sample=1400`（32/48 台原版 `PatternProviderBlockEntity` + `Barrel`，`OverloadedController` 脊柱；第 60 tick 预热 1 份剥离一次性类加载）：

| 负载档位 ($B$) | 场景与开关 | `bgMean` | `meanDelta`（限额） | `p99Delta`（限额） | `coldTick` / `coldDelta` | `minTps1200`（掉速窗） | `over100` | 稳态吞吐（`fast` / `blocked`） | `bytesMean` · GC | 判定 |
|---|---|---:|---:|---:|---:|---:|---:|---:|---:|---|
| 空闲（10 ms） | S1 OFF（对照） | 10.51 ms | 0.064 ms（5.0） | 0.322 ms（10.0） | 76.62 / 66.11 ms | 14.40（3/3 掉速） | 0 | 22,937,600（16,384/t） | 76.02 MB/t · 367/597ms | 单推 GC 压垮 TPS |
| 空闲（10 ms） | **S1 ON** | 10.52 ms | **0.539 ms**（5.0） | **0.805 ms**（10.0） | **20.95 / 10.43 ms** | **20.00**（0/3） | **0** | **77,414,400**（55,296/t，**3.38×**） | **1.09 MB/t**（**-98.6%**）· 17/70ms | **全通过（`[]`）** |
| 正常（30 ms） | **S1 ON** | 30.52 ms | **0.509 ms**（4.0） | **2.924 ms**（8.0） | **40.24 / 9.71 ms** | **20.00**（0/3） | **0** | **77,414,400**（55,296/t） | **1.09 MB/t** · 11/45ms | **全通过（`[]`）** |
| 繁忙（40 ms） | **S2 ON** | 40.48 ms | **0.159 ms**（3.0） | **4.012 ms**（5.0） | — | **20.00**（0/3） | **0** | **19,353,600 / 2,240**（100%） | **587 KB/t** · 8/40ms | **全通过（`[]`）** |
| 临界（47 ms） | **S2 ON** | 47.51 ms | **0.056 ms**（2.0） | **1.264 ms**（3.0） | — | **20.00**（0/3） | **0** | **19,353,600 / 2,240**（100%） | **583 KB/t** · 9/47ms | **全通过（`[]`）** |
| 过载（55 ms） | **S2 ON** | 55.31 ms | **0.163 ms**（1.0） | **0.136 ms**（2.0） | — | 17.70（背景 18.04） | **0** | **19,353,600 / 2,240**（零饥饿） | **558 KB/t** · 2/12ms | **全通过（`[]`）** |

全部开启倍增的五档均 `sendList = 0`、`over100 = 0`、`violations = []`。

## 3. L4 20 TPS 专用服五档终验：无线产线联调（S3）

1 台天枢 + 4 条产线（每条 1 台无线均分快速过载供应器 + 1 台快速过载接口独立回收 + 64 台木桶模拟机器，共 256 台机器，理论整线上限 16,384 份/tick），未做预热单以真实检验首单提交延迟：

修复四个根因（避免饱和批量无线供应器落入单份重推并按 `nextWakeTick` 对齐唤醒、`TransferCadence.reanchorAfterGap` 在短空窗按实测速率收紧 `fullInterval`、接口 `CooldownTracker` 慢周期受限半程审计、`preloadSubmitClasses` 提前预热首单类加载与 Lambda）后，每档独立 JVM 实测对照：

| 背景（ms） | 工作 TPS | 整线份/tick（基线 → 最终） | 最慢 / 最快单机 | 机内原料 / 产物 | 平均 / P99 增量（ms） | 首 tick / 提交 / 冷增量（ms） | `over50` / `over100` | `violations` |
|---:|---:|---:|---:|---:|---:|---:|---:|---|
| 10 | 20.000 | 16,384.00 → **16,384.00** | 64.00 / 64.00 | 16,384 / 0 | 0.411 / 2.894 | 18.545 / 4.93 / 8.191 | 0 / 0 | 空 |
| 30 | 20.000 | 16,382.99 → **16,384.00** | 64.00 / 64.00 | 16,384 / 0 | 0.396 / 2.438 | 39.225 / 5.17 / 8.849 | 0 / 0 | 空 |
| 40 | 20.000 | 6,134.77 → **16,384.00**（+167.1%） | 64.00 / 64.00 | 16,384 / 0 | 0.400 / 2.588 | 49.329 / 5.10 / 8.957 | 0 / 0 | 空 |
| 47 | 20.000 | 6,810.29 → **16,373.85**（+140.4%） | 63.91 / 64.00 | 16,384 / 0 | 0.330 / 0.031 | 53.200 / 5.22 / 5.752 | 15 / 0 | 空 |
| 55 | 17.681 | 15,580.89 → **16,356.21**（+5.0%） | 63.86 / 63.95 | 16,384 / 0 | 0.376 / 0.306 | 61.003 / 4.90 / 5.711 | 1,400 / 0 | 空 |

10/30/40 ms 档达 100.00% 理论上限且 0 次超 50 ms，47/55 ms 档达 99.94% / 99.83%，五档 `violations=[]`、`over100=0`、`starved=0`。

## 已验证未采纳的实验与收口边界

- **同 tick `planOneCopy` 1-slot 引用缓存（已回退）**：S1 `bytesMean` 仅 -1.24%、S2 多样板 miss 反增 +1.5%，收益不足以抵消引用状态复杂度。
- **无全局适配器时跳过 `TianshuNormalProviderBatchAdapter` tick 缓存（已回退）**：S1/S2 稳态 `meanDelta` 与 `bytesMean` 均在噪声内（<1%）无净改善。
- **物理边际边界**：
  1. 普通供应器倍增开启时，扣除夹具 `stepExternalMachines`（0.23–0.67 ms）后天枢调度与局部适配器层净耗时已压至 **< 0.05–0.10 ms/tick**；剩余 ~1.09 MB/t（S1）/ ~580 KB/t（S2）分配下沉至 AE2 `ExternalStorageFacade` 与原版 `Barrel` 27 格 `ItemStack` 插入边界。
  2. 256 台机器无线全速产线扣除模拟机器夹具（~0.12 ms/t）后净业务均值增量仅约 **0.21–0.29 ms/tick**。
  3. 倍增关闭时单份 `pushPattern` 的分配中 >94% 来自 AE2 原版 `ICraftingProvider.pushPattern(pattern, KeyCounter[])` 公共 ABI 边界，开启开关后分配降低 98.6%。
