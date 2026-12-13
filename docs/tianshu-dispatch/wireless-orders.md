# 天枢无线产线联调与专用服基线

[天枢调度总览](README.md) · [供应器独立验收](../provider-scheduling/README.md) · [接口独立验收](../interface-scheduling/README.md)

2026-12-14，生产代码 `20122e9f`，Minecraft 1.21.1、NeoForge 21.1.220、Java 21。天枢下单，过载样板供应器无线投料，模拟机器按 1∶1 加工，过载 ME 接口独立回收。供应器开启自身倍增并关闭回收，接口关闭导出，只导入产物。有限订单检查完整交付，持续大单测量整线在不同背景负载下的吞吐和耗时。

## 整单交付

```powershell
.\gradlew.bat --offline --no-configuration-cache -I scripts/tianshu-dispatch-test.init.gradle runGameTestServer
.\gradlew.bat --offline --no-configuration-cache -I scripts/bigint-gametest.init.gradle runGameTestServer
.\gradlew.bat --offline test --rerun '-PtianshuAcceptance=true' --tests 'com.moakiee.ae2lt.crafting.timewheel.*'
```

[无线订单 GameTest](../../src/jdb/java/com/moakiee/ae2lt/debug/TianshuDispatchOptimizationGameTests.java) 使用独立批次 `tianshu_wireless_orders`，两台机器上面收料、下面出料。天枢套件连续三轮 14/14 通过，大整数合成 24/24 通过，时间轮单测 416/416 通过。

| 供料模式 | 速度 | 两台机器收到的原料 | 投料峰值（份/tick） | 最终 ME 实收 |
|---|---|---:|---:|---:|
| 逐台 | 普通、快速 | 1,664 + 385 | 256 | 2,049 |
| 均分 | 普通、快速 | 1,025 + 1,024 | 256 | 2,049 |

1. 第 45 tick 存入 2,049 个铁锭并提交等量金锭订单。第 46 tick 确认已开始且仍有余量，开启天枢全局自适应倍增。
2. 逐 tick 检查两台机器的铁锭数量不减少，合计投料不超过主核上限，峰值超过单份并行度。
3. 第 100 tick 检查两台机器都收到原料，实际投料和 CPU 等待产物均为 2,049。均分模式下两台差值最多为 1。将机器内原料按 1∶1 转换为产物。
4. 第 230 tick 检查 ME 有 2,049 个金锭、零铁锭，两台机器清空，等待量为 0，活动 CPU 列表为空。

## 五档专用服压测

在已接受 Minecraft 服务端 EULA 的环境运行。[启动脚本](../../scripts/tianshu-dedicated-server-bench.init.gradle) 写入 `eula=true`，使用 `127.0.0.1:25598`，每档在 `build/tianshu-wireless-bench` 下新建独立世界。专用服 `S3` 指无线产线，时间轮单测中的 `S3` 指共享原料停泊。

```powershell
foreach ($load in 10, 30, 40, 47, 55) {
    .\gradlew.bat --offline --console=plain --no-configuration-cache `
      -I scripts/tianshu-dedicated-server-bench.init.gradle `
      '-PtianshuScenario=S3' '-PtianshuNormalBatch=true' `
      '-PtianshuProviders=4' '-PtianshuTargets=64' "-PtianshuBgMs=$load" `
      '-PtianshuSetupTicks=120' '-PtianshuControlTicks=1200' `
      '-PtianshuWarmupTicks=200' '-PtianshuSampleTicks=1400' runServer
    if ($LASTEXITCODE -ne 0) { throw "S3 failed at $load ms" }
}
```

[专用服夹具](../../src/jdb/java/com/moakiee/ae2lt/debug/TianshuDedicatedServerBenchmark.java) 使用 1 台天枢和 4 条产线。每条线提交 2 亿份独立订单，配 1 台无线均分快速供应器、1 台快速接口和 64 台模拟机器。每台机器用木桶第 0 槽加工，其他槽填满，每 tick 最多把 64 份原料替换为等量产物。产物未取走时下一批无法进入，整线理论上限为 16,384 份/tick。

每档建网 120 tick，保持设备在线、无订单运行 1,200 tick 作为对照，再下单预热 200 tick，正式采样 1,400 tick。每档独立 JVM 各运行一次。取控制台 `TIANSHU_WIRELESS` 与 `TIANSHU_DEDICATED_BENCH` 两行，保留同一次采样中的吞吐与耗时。

### 吞吐与回收

| 背景（ms） | 对照 TPS | 工作 TPS | 整线份/tick | 最慢 / 最快单机份/tick | 累计加工 | 推算已回收 | 待回收 | 机内原料 / 产物 |
|---:|---:|---:|---:|---:|---:|---:|---:|---:|
| 10 | 20.00 | 20.000 | 16,384.00 | 64.00 / 64.00 | 26,145,920 | 26,129,536 | 16,384 | 16,384 / 0 |
| 30 | 20.00 | 20.000 | 16,382.99 | 63.95 / 64.00 | 26,142,720 | 26,126,336 | 16,384 | 16,384 / 0 |
| 40 | 20.00 | 20.000 | 6,134.77 | 4.02 / 64.00 | 9,561,838 | 9,542,702 | 19,136 | 7,744 / 8,640 |
| 47 | 20.00 | 20.000 | 6,810.29 | 4.02 / 64.00 | 10,603,040 | 10,589,856 | 13,184 | 6,592 / 7,424 |
| 55 | 18.02 | 17.385 | 15,580.89 | 3.52 / 63.95 | 23,968,748 | 23,940,844 | 27,904 | 15,744 / 192 |

整线和单机吞吐只计稳态，累计加工包括预热。结束时四单仍在运行。`pending` 等于 CPU 等待产物总量减去机内未加工原料，`returned` 等于累计加工减去 `pending`。这是按一进一出推算的在途快照，不能把 `pending` 全部算成接口缓冲。有限订单测试直接读取最终 ME 实收量。

### 整服耗时与分配

下表时间单位为 ms。平均与 P99 增量分别用工作值减去对照期同一指标。工作时间包含模拟机器本身的处理开销。

| 背景 | 对照平均 / P99 | 工作平均 / P95 / P99 | 平均 / P99 增量 | 稳态峰值 | 超 50 ms 次数 | 服务端线程 B/tick | GC 次数 / 累计 ms |
|---:|---:|---:|---:|---:|---:|---:|---:|
| 10 | 10.385 / 11.218 | 10.693 / 10.864 / 13.028 | 0.308 / 1.810 | 15.849 | 0 | 712,257 | 7 / 27 |
| 30 | 30.310 / 30.727 | 30.715 / 30.908 / 32.562 | 0.405 / 1.834 | 38.393 | 0 | 702,007 | 9 / 36 |
| 40 | 40.489 / 41.184 | 40.695 / 41.179 / 42.451 | 0.207 / 1.267 | 56.242 | 1 | 455,263 | 6 / 15 |
| 47 | 47.431 / 49.929 | 47.547 / 47.694 / 49.510 | 0.116 / −0.419 | 51.558 | 4 | 410,058 | 5 / 18 |
| 55 | 55.375 / 55.887 | 56.040 / 56.525 / 56.734 | 0.664 / 0.847 | 66.147 | 1,400 | 606,822 | 9 / 36 |

### 冷启动和判定

`S3` 在对照前没有预提交订单，首个工作 tick 包含首次提交和类加载成本。按对照均值选档，分界为 20、35、45、50 ms。对照低于 35 ms 时要求首 tick ≤50 ms、冷启动增量 ≤15 ms。对照低于 45 ms 时，1,200 tick 滑窗每 100 tick 检查一次，TPS 四舍五入到一位小数须达到 20。

| 背景（ms） | 平均 / P99 增量上限（ms） | 首 tick（ms） | 提交耗时（ms） | 冷启动增量（ms） | `violations` |
|---:|---:|---:|---:|---:|---|
| 10 | 5 / 10 | 48.728 | 34.68 | 38.343 | `coldDelta` |
| 30 | 4 / 8 | 62.562 | 31.69 | 32.253 | `coldTick`、`coldDelta` |
| 40 | 3 / 5 | 117.323 | 75.58 | 76.834 | 空 |
| 47 | 2 / 3 | 82.178 | 34.24 | 34.747 | 空 |
| 55 | 1 / 2 | 121.127 | 64.47 | 65.752 | 空 |

五档稳态均没有超过 100 ms 的 tick。`violations` 由报告输出，Gradle 正常退出仅表示采样完成。`starved` 只检查是否存在整段稳态零加工的机器。40、47 ms 档虽保持 20 TPS，最慢机器每 tick 仅加工 4.02 份，整线分别达到理论上限的 37.4% 和 41.6%。55 ms 档整线吞吐回升，最慢机器进一步降至 3.52 份/tick。

下一轮先重复 30、40、47、55 ms 档，按产线记录天枢实际投料、供应器访问与拒收次数、机器内产物滞留时长和接口回收间隔。对照相同机器数下的独立收发测试，定位哪个环节先出现等待。各档只有一次观测，当前数据足以确定复测重点，尚不能归因到单个模块。
