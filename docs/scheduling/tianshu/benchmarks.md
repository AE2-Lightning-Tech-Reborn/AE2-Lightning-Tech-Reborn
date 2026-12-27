# 天枢调度与自适应倍增基准复现与实测结果

[返回总览](README.md) · [验收标准与测试入口](acceptance-and-stress.md) · [CPU 调度机制](cpu-scheduling.md)

测试环境：Minecraft 1.21.1、NeoForge 21.1.220、Java 21。以下命令均在仓库根目录 PowerShell 执行。

专用服 S1、S2 测量普通 AE2 样板供应器的单份推送。S3 使用过载样板供应器的自适应批量推送和过载 ME 接口的独立回收。

## 复现命令

```powershell
# 1. L1/L2 探测与天枢时间轮严格验收单测
.\gradlew.bat --offline test --rerun '-PtianshuAcceptance=true' `
  --tests 'com.moakiee.ae2lt.logic.provider.*' `
  --tests 'com.moakiee.ae2lt.crafting.timewheel.*'
.\gradlew.bat --offline adaptiveBatchStress --rerun '-PproviderAcceptance=true'

# 2. L3 真实世界 GameTest（天枢调度 + 无线整单交付 + 大整数订单）
.\gradlew.bat --offline --no-configuration-cache -I scripts/tianshu-dispatch-test.init.gradle runGameTestServer
.\gradlew.bat --offline --no-configuration-cache -I scripts/bigint-gametest.init.gradle runGameTestServer

# 3. L4 20 TPS 限速专用服五档压测（S1/S2 普通供应器阵列）
.\gradlew.bat --offline --no-configuration-cache -I scripts/tianshu-dedicated-server-bench.init.gradle -PtianshuScenario=S1 -PtianshuBgMs=10 -PtianshuProviders=32 -PtianshuControlTicks=1200 -PtianshuWarmupTicks=200 -PtianshuSampleTicks=1400 runServer
.\gradlew.bat --offline --no-configuration-cache -I scripts/tianshu-dedicated-server-bench.init.gradle -PtianshuScenario=S1 -PtianshuBgMs=30 -PtianshuProviders=32 -PtianshuControlTicks=1200 -PtianshuWarmupTicks=200 -PtianshuSampleTicks=1400 runServer
.\gradlew.bat --offline --no-configuration-cache -I scripts/tianshu-dedicated-server-bench.init.gradle -PtianshuScenario=S2 -PtianshuBgMs=40 -PtianshuBlockedJobs=40 -PtianshuFastJobs=8 -PtianshuControlTicks=1200 -PtianshuWarmupTicks=200 -PtianshuSampleTicks=1400 runServer
.\gradlew.bat --offline --no-configuration-cache -I scripts/tianshu-dedicated-server-bench.init.gradle -PtianshuScenario=S2 -PtianshuBgMs=47 -PtianshuBlockedJobs=40 -PtianshuFastJobs=8 -PtianshuControlTicks=1200 -PtianshuWarmupTicks=200 -PtianshuSampleTicks=1400 runServer
.\gradlew.bat --offline --no-configuration-cache -I scripts/tianshu-dedicated-server-bench.init.gradle -PtianshuScenario=S2 -PtianshuBgMs=55 -PtianshuBlockedJobs=40 -PtianshuFastJobs=8 -PtianshuControlTicks=1200 -PtianshuWarmupTicks=200 -PtianshuSampleTicks=1400 runServer

# 4. L4 20 TPS 限速专用服五档压测（S3 无线产线联调：4×64=256 台机器，供应器投料 + 接口独立回收）
foreach ($load in 10, 30, 40, 47, 55) {
    .\gradlew.bat --offline --console=plain --no-configuration-cache `
      -I scripts/tianshu-dedicated-server-bench.init.gradle `
      '-PtianshuScenario=S3' `
      '-PtianshuProviders=4' '-PtianshuTargets=64' "-PtianshuBgMs=$load" `
      '-PtianshuSetupTicks=120' '-PtianshuControlTicks=1200' `
      '-PtianshuWarmupTicks=200' '-PtianshuSampleTicks=1400' runServer
}
```

（注：专用服压测脚本使用 `127.0.0.1:25598` 并自动写入 `eula=true`，需在已接受 Minecraft 服务端 EULA 的环境运行。）

## 探测、调度与 GameTest 实测记录（L1–L3）

| 维度 / 场景 | 优化前基线 | 最终实测 | 总体变化 |
|---|---:|---:|---|
| **L1 满载目标探测**（容量 64，剩 0） | 8 次 `SIMULATE`，历史归 1 | **2 次 `SIMULATE`**，历史保 **128** | `SIMULATE` **-75.0%**，保留历史批量 |
| **L1 非 2 的幂次单原料**（21 槽 / 100 罐） | 16/21（6 sim）· 64/100（8 sim） | **21/21（1 sim）** · **100/100（1 sim）** | 一步精准填满，`SIMULATE` **-83%~-88%** |
| **L1 多原料稳态 64 份多余探测**（80t） | 225 次 | **2 次** | **-99.1%** |
| **L2 S1 单大单**（100,000 份，普通单推） | 17.45 ms/t · 19.70 MB/t · 100,000 扣电 | **~3.1 ms/t** · **13.38 MB/t** · **22 扣电** | 耗时 **-82%+** · 分配 **-32%** · 扣电 **-99.98%** |
| **L2 S2 48 并发阻塞**（40 慢机 + 8 高速） | 2.14 ms/t · 1.09 MB/t · 5,000 空探 | **0.32 ms/t** · **0.57 MB/t** · **600 空探**（含交错窗口 760） | 耗时 **-85%** · 分配 **-48%** · 空探 **-88%** |
| **L2 S3 512 任务共享原料停泊** | 436.71 ms/t · 193.92 MB/t · 3,932,160 误唤醒 | **0.20–0.30 ms/t** · **0.12 MB/t** · **0 误唤醒** | **>1,400× 加速** · 分配 **-99.94%** · **0 误唤醒** |
| **L3 真实世界 GameTest** | — | **`tianshu-dispatch-test` 13/13**（含 4 组无线整单交付）+ **`bigint-gametest` 24/24** | 过载开关、注册适配器、订单优先级、旧 NBT 状态与无线回收通过 |

## 专用服无线产线五档负载实测（S3）

1 台天枢 + 4 条产线（每条 1 台无线均分快速过载供应器 + 1 台快速过载接口独立回收 + 64 台木桶模拟机器，共 256 台机器，理论整线上限 16,384 份/tick），未做预热单以真实检验首单提交延迟：

每档负载使用独立 JVM。

| 背景（ms） | 工作 TPS | 整线份/tick（基线 → 最终） | 最慢 / 最快单机 | 机内原料 / 产物 | 平均 / P99 增量（ms） | 首 tick / 提交 / 冷增量（ms） | `over50` / `over100` | `violations` |
|---:|---:|---:|---:|---:|---:|---:|---:|---|
| 10 | 20.000 | 16,384.00 → **16,384.00** | 64.00 / 64.00 | 16,384 / 0 | 0.411 / 2.894 | 18.545 / 4.93 / 8.191 | 0 / 0 | 空 |
| 30 | 20.000 | 16,382.99 → **16,384.00** | 64.00 / 64.00 | 16,384 / 0 | 0.396 / 2.438 | 39.225 / 5.17 / 8.849 | 0 / 0 | 空 |
| 40 | 20.000 | 6,134.77 → **16,384.00**（+167.1%） | 64.00 / 64.00 | 16,384 / 0 | 0.400 / 2.588 | 49.329 / 5.10 / 8.957 | 0 / 0 | 空 |
| 47 | 20.000 | 6,810.29 → **16,373.85**（+140.4%） | 63.91 / 64.00 | 16,384 / 0 | 0.330 / 0.031 | 53.200 / 5.22 / 5.752 | 15 / 0 | 空 |
| 55 | 17.681 | 15,580.89 → **16,356.21**（+5.0%） | 63.86 / 63.95 | 16,384 / 0 | 0.376 / 0.306 | 61.003 / 4.90 / 5.711 | 1,400 / 0 | 空 |

10/30/40 ms 档达 100.00% 理论上限且 0 次超 50 ms，47/55 ms 档达 99.94% / 99.83%，五档 `violations=[]`、`over100=0`、`starved=0`。
