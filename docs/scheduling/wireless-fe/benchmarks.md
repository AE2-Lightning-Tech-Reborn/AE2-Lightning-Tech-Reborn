# 无线 FE 基准复现与实测结果

[调度总览](README.md) · [调度规则与守恒边界](dispatch.md)

验收环境：Minecraft 1.21.1、NeoForge 21.1.220、Java 21。以下对照均串行执行，所有场景通过严格 FE 守恒校验且 `ticksOver50ms = 0`。

## 8,192 规模真实 ME Drive A/B 对照

独立 JVM、真实 `appflux:fe_256m_cell` Drive（`--repeats 1 --warmup 200 --samples 400`），对比优化前 `alpha` 基线（`9aeadb7c`）：

| Scenario | 指标 | 基线 | 优化后 | 变化 |
| --- | --- | ---: | ---: | ---: |
| `active1024` | Tick Mean / P95 / P99 | 1.0642 / 1.5592 / 2.2704 ms | **0.8899 / 1.2337 / 1.7489 ms** | **-16.4% / -20.9% / -23.0%** |
| `active1024` | PostTick Mean / P95 / P99 | 0.6828 / 0.9696 / 1.1936 ms | **0.5449 / 0.7195 / 0.8909 ms** | **-20.2% / -25.8% / -25.4%** |
| `active1024` | PostTick Alloc | 217.6 KB/t | **195.3 KB/t** | **-10.2%**（剩余主要来自原版 `setChanged`） |
| `active8192`（2ms 预算） | 吞吐（`FE/t`） | 258.22M FE/t | **325.60M FE/t** | **+26.1%**（+67.4M FE/t） |
| `active8192`（2ms 预算） | 单交付端点 PostTick / Alloc | 819.8 ns · 232.7 B | **675.7 ns · 195.4 B** | **-17.6% CPU · -16.0% Alloc** |
| `saturated8192` | PostTick P95 / P99 | 0.4719 / 0.5593 ms | **0.2559 / 0.3654 ms** | **-45.8% / -34.7%** |
| `saturated8192` | `>0.4ms` 尖峰 tick / PostMean | 48/400 · 0.0971 ms（脉冲） | **3/400 · 0.1738 ms（平滑）** | **-93.8% 尖峰**（占 50ms tick 0.35%，0 GC） |
| `maxbudget8192`（全满载） | Tick Mean / P95 | 5.9600 / 6.6170 ms | **5.0027 / 5.8515 ms** | **-16.1% / -11.6%** |
| `maxbudget8192`（全满载） | PostTick Mean / P95 / P99 | 4.9845 / 5.4421 / 5.6220 ms | **4.0814 / 4.5314 / 5.0352 ms** | **-18.1% / -16.7% / -10.4%**（498 ns/端点） |
| `maxbudget8192`（全满载） | PostTick Alloc | 1,636.9 KB/t | **1,539.9 KB/t** | **-5.9%** |

`saturated8192` 中基线 8,192 台满电机器同频共振（每 20t 集中爆发 2,879 次模拟）；相位打散后平摊至每 tick 约 410 次，以约 `0.07 ms` 跨缓存行均摊换取 P95 `-45.8%`、`>0.4ms` 尖峰 `-93.8%`。

## 18 场景全路径真实服务端对照

参数：`--warmup 120 --samples 300`（`supply_normal_wakeup_64` 为 `warmup=220`）。

| Scenario | 基线 Mean / Post(ms) | 优化后 Mean / Post(ms) | 基线 Alloc(KB/t) | 优化后 Alloc(KB/t) | 关键行为变化（基线 → 优化后） |
| --- | ---: | ---: | ---: | ---: | --- |
| `controller_active_1024` | 0.8577 / 0.6168 | **0.8048 / 0.5559** | 323.25 | **312.47** | ME 往返 `9600/9600 → 600/600`（**-93.8%**） |
| `controller_active_512` | 0.5095 / 0.2845 | **0.5075 / 0.2814** | 182.21 | **177.19** | ME 往返 `4800/4800 → 300/300`（**-93.8%**） |
| `controller_mixed_1024` | 0.5732 / 0.2895 | **0.4673 / 0.2234** | 108.34 | **101.52** | Mean **-18.5%**、Post **-22.8%**、ME `2432 → 300`（**-87.7%**） |
| `controller_saturated_1024` | 0.2940 / 0.0254 | 0.3032 / 0.0369 | 32.33 | **31.73** | `Sims/t 53.76 → 51.20`（精确 `1024/20` 平摊） |
| `interface_directed_active_64` | 0.3182 / 0.0035 | 0.3690 / 0.0046 | 119.50 | 121.15 | 补齐 `EnergyEscrow` + `GuardedEnergyStorage` 守恒保护 |
| `interface_directed_saturated_64` | 0.2493 / 0.0044 | **0.2325 / 0.0037** | 46.04 | 50.80 | 无效 `Sims/t 64.00 → 3.20`（**-95.0%**），P99 `-13.9%` |
| `interface_wireless_active_256` | 0.7499 / 0.0229 | **0.6528 / 0.0226** | 129.57 | **97.10** | Mean **-12.9%**、P99 **-23.8%**、Alloc **-25.1%** |
| `interface_wireless_saturated_256` | 0.3924 / 0.0423 | 0.4335 / 0.0502 | 26.15 | **25.44** | `Sims/t 13.04 → 12.80`（精确 `256/20`） |
| `provider_wireless_active_256` | 0.3579 / 0.0041 | 0.4131 / 0.0049 | 142.98 | **118.65** | Alloc **-17.0%**，解除无条件 `URGENT` 锁死 |
| `provider_wireless_saturated_256` | 0.2968 / 0.0080 | **0.2952 / 0.0084** | 39.69 | 42.19 | `Sims/t 12.85 → 10.24`（**-20.3%**，合并后真降频） |
| `supply_normal_active_256` | 0.3301 / 0.0064 | **0.3275 / 0.0078** | 144.92 | **118.23** | Alloc **-18.4%**，25.6M FE/t 满额保持 |
| `supply_normal_no_fe_256` | 0.2565 / 0.0094 | **0.1987 / 0.0072** | 31.79 | **30.55** | Mean **-22.5%**、`Sims/t 256 → 12.8`、ME 提取 `1200 → 60`（**-95%**） |
| `supply_normal_saturated_256` | 0.2272 / 0.0087 | **0.2070 / 0.0065** | 43.28 | 45.22 | P99 **-26.5%**、零无效 `persistCellStorage()` |
| `supply_normal_wakeup_64` | 0.2243 / 0.0083 | 0.2314 / 0.0085 | 56.05 | **52.66** | 唤醒前 30t 吞吐 `33.2M → 89.6M–153.6M FE`（**2.70×–4.63×**） |
| `supply_overload_active_64` | 1.2225 / 0.0127 | **1.1698 / 0.0115** | 1115.37 | **1103.35** | Mean **-4.3%**，409.6M FE/t 满额保持 |
| `supply_overload_mixed_64` | 0.3474 / 0.0125 | 0.3693 / 0.0162 | 100.14 | **94.83** | 满电目标无效 `receiveEnergy` 归零（`268 → 256`） |
| `supply_overload_saturated_64` | 0.2819 / 0.0117 | 0.3081 / 0.0150 | 36.15 | **33.25** | 零无效 `receiveEnergy` 与零盲抽 Cell，Alloc **-8.0%** |
| `supply_overload_no_fe_64` | — | — | — | — | 64 台持续请求且无电时 ME 提取从 `19,200` 降至 `15` 次；首台假接收拒收后其余 63 台恢复供电、双倍扣费守恒、再断供票据清零 |

## 回归验证汇总

- **离线单测与微基准**（`logic.energy.*`、`logic.management.*`、`logic.provider.*`、`logic.interfaces.*`、`grid.*`）：397/397 通过。8,192 活跃时间轮从 `87.25 µs/t` 降至 `60.30 µs/t`（`-30.9%`）；4,096 混合防惊群压测活跃最低命中从 `519/600` 升至 `583/600`。
- **高级无线过载控制器无线 FE GameTest**：149/149 通过。
- **过载 ME 接口调度与感应卡供电 GameTest**：33/33 通过。
- **过载样板供应器感应卡供电 GameTest**：14/14 通过。

## 复现命令

```powershell
# 1. 离线单元测试与调度压测
.\gradlew.bat test --tests "com.moakiee.ae2lt.logic.energy.*" --tests "com.moakiee.ae2lt.logic.management.*"

# 2. 18 场景全路径真实服务端压测
python scripts/run-wireless-fe-all-paths-benchmark.py --scenarios all --warmup 120 --samples 300 --label custom

# 3. 高级无线过载控制器多规模独立 JVM 压测
python scripts/run-wireless-energy-benchmark.py --scenarios active256 active1024 active8192 saturated8192 --repeats 1 --warmup 200 --samples 400

# 4. 无线 FE 功能与边界回归 GameTest
.\gradlew.bat -I scripts/wireless-energy-test.init.gradle runGameTestServer --offline --no-configuration-cache

# 5. 过载接口供电与缓存回归 GameTest
.\gradlew.bat -Pae2ltInterfaceSchedulingGameTestsOnly=true runInterfaceIoGameTestServer --offline --no-configuration-cache

# 6. 过载样板供应器供电回归 GameTest
.\gradlew.bat -I scripts/provider-energy-output-test.init.gradle runGameTestServer --offline --no-configuration-cache
```
