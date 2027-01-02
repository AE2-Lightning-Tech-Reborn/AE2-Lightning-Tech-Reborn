# 无线 FE 调度架构分析与优化记录

[← 文档总览](../../README_zh_CN.md)

本专题记录 **过载供电仪（Overloaded Power Supply）**、**过载 ME 接口感应卡（Overloaded ME Interface + Induction Card）**、**过载样板供应器感应卡（Overloaded Pattern Provider + Induction Card）** 与 **高级无线过载控制器无线 FE（Advanced Wireless Overloaded Controller / `WirelessEnergyEndpoints`）** 的调度路径审计、统一/差异策略评估、压测模型、分批优化与实测对比。

测试环境：Minecraft 1.21.1、NeoForge 21.1.220、Java 21。

---

## 一、四类设备的实际调度路径核查

四类设备并非完全走同一套调度器，而是**共享最底层的批派发函数（`WirelessEnergyDistributor.dispatchNormalBatch` / `simulateNormalDemand`）**，在上层驱动、缓存、遥测与退避策略上分为两套半实现：

| 设备与模式 | 驱动入口 | 目标能力缓存 | 调度器与退避（优化前） | ME 批次策略 |
| --- | --- | --- | --- | --- |
| **过载供电仪 — NORMAL** | `IGridTickable`（每 tick 固定返回 `URGENT`） | `WirelessEnergyDistributor.BlockEnergyTargetCache`（AppFlux `EnergyCapCache` + NeoForge 失效监听，支持 FE / Mekanism / GrandPower / FluxNetworks） | 单 BE 独立 32 槽 `IntWheelSlot`；成功减半/减 1（需 24 tick 爬坡回 1t），失败线性 `+1`（需 19 次 / 190t 休眠），**缺电时写死下一 tick 不退避** | 单 BE 每 tick 一次 `beginMemoryBatch` → `dispatchNormalBatch` → `endBatch` → `endTick`（有电芯时每 tick 无条件 `persist`） |
| **过载供电仪 — OVERLOAD** | `IGridTickable`（有票据返回 `URGENT`，否则 `SLOWER`） | 复用 `WirelessEnergyDistributor` 缓存 | 哨兵每 5t 扫一遍空闲目标 + 20t 票据 + 64 次乐观连发；每 tick 预解析全部目标，哨兵和刚满目标直接乐观抽 Cell 再退回 | `BufferedMEStorage` 直接抽 Cell + 20t lookahead 补货 → `endTick` |
| **过载接口 — 无线感应卡** | `BlockEntity.serverTick` | 与过载供电仪 NORMAL **完全共用 `WirelessEnergyDistributor`** | 同过载供电仪 NORMAL | 同过载供电仪 NORMAL |
| **过载接口 — 普通模式定向感应卡** | `BlockEntity.serverTick` → `tickNormalEnergy` | `DirectedEnergyCache`（AppFlux `EnergyCapCache` + 失效监听） | **无任何退避**，每 tick 无条件 `simulateReceive` | 直接 `WirelessEnergyAPI.sendToTarget`，无 `EnergyEscrow` 托管 |
| **过载接口 — 普通模式全向感应卡** | AppFlux 原生 `EnergyTicker`（由 `EnergyTickerMixin` 过滤） | AppFlux `EnergyCapCache` | AppFlux 原生 1..20 自适应冷却 | AppFlux 原生单次发送 |
| **过载样板供应器 — 无线感应卡** | `IGridTickable`（`shouldTickWirelessEnergyNow()` 恒 `true`，**把整个样板供应器锁死在每 1t `URGENT` 唤醒**） | 与过载供电仪 NORMAL **完全共用 `WirelessEnergyDistributor`** | 同过载供电仪 NORMAL | 同过载供电仪 NORMAL |
| **高级无线过载控制器 — 无线 FE** | `ServerTickEvent.Post` 统一驱动全局单例 `WirelessEnergyEndpoints` | 每端点 `BlockCapabilityCache<IEnergyStorage, Direction>` + `ICapabilityInvalidationListener` | 全局 `WirelessEnergySchedule`（32 槽 `ArrayDeque` + `ready` FIFO 队列）+ 2.0ms 软时间预算；成功/等待立即回 `1t`，空闲线性 `+1` 至 `20t` | 固定 `BATCH_SIZE = 32` 切批，每批按频率执行 `maintenanceReserveFe` + ME `SIMULATE` + `MODULATE` + `endBatch` |

---

## 二、供电策略全方位评估：哪些统一，哪些保留差异

结合玩家真实使用场景、规模上限、吞吐诉求与安全边界，结论是：**底层策略与安全契约高度统一，上层按场景保留合理差异**，不强行合并成单一黑盒。

### 1. 应该统一的部分

1. **自适应退避与即时唤醒策略（`WirelessEnergyBackoff`）**
   - 过载供电仪 NORMAL、过载接口（无线与定向）、过载样板供应器（无线）、高级无线过载控制器统一使用“活跃/等待立即归 1t + 空闲/满电/缺电温和指数退避（`1→2→3→4→6→9→13→20`）+ 能力失效即时唤醒”。
   - 兼顾短周期机器（前 4 tick 逐 tick 探测），同时把满电收敛从 19 次 / 190t 压缩到 8 次 / 57t，消除冷启动 24t 爬坡欠供、消除缺电满载空转、缓解高并发混合负载下满电目标挤占时间预算。
2. **零分配遥测热路径（`PowerTelemetry` 缓存句柄）**
   - 把 `WirelessEnergyEndpoints` 已验证的 `(sourceMeters, key, meter)` 缓存机制推广到 `WirelessEnergyDistributor`、过载供电仪 OVERLOAD 与过载接口定向模式，淘汰热路径上的 `DeviceLocation.of(node)`、注册表查询、字符串拼接与 `WeakHashMap` 查找。
3. **FE 守恒与按需持久化（`EnergyEscrow` + `BufferedMEStorage`）**
   - 过载接口普通模式定向供电接入 `EnergyEscrow` 托管，消除外部接收器部分接收或异常时的丢电风险。
   - `BufferedMEStorage` 引入 `cellDirty` 脏标记，空闲/满电 tick 零 `FluxCellInventory.persist()`、零区块标脏。
4. **批派发内核零分配复用**
   - `WirelessEnergyDistributor` 与 `WirelessEnergyEndpoints` 复用 `NormalBatch` 实例，消除每批/每 tick 匿名内部类分配。

### 2. 应该保留的场景差异

| 维度 | 局部 BE 调度（供电仪 / 接口 / 样板供应器） | 过载供电仪 OVERLOAD 模式 | 全局配电网（高级无线过载控制器） |
| --- | --- | --- | --- |
| **定位与规模** | 单台 1–64 目标，同维有限距，产线附带或局部集中供电 | 专攻 Mekanism/大过载等超高耗能单机（2× 耗电换 64× 单 tick 连发） | 全服最高 8,192 跨维端点，多玩家多频率批量配电 |
| **调度结构** | 局部 32 槽 `IntWheelSlot`（原始 `int[]`）+ 随空载降频的 `IGridTickable`，零装箱且不被全服其他玩家抢占预算 | 独立票据 + 轻量哨兵探测 + 基于历史吞吐的自适应预提 + 快速退票 | 全局 `WirelessEnergyWorkBudget` 软预算 + FIFO 防饿死队列 + `FAULTED` 异常隔离 + `reserveFe`/`maintenanceReserveFe` 保护主网不断电 |
| **能量能力接口** | 保留 `AppFluxAccess`（支持 Mekanism / GrandPower / FluxNetworks `long` 接口与 FE） | 同左，发挥超 `int` 极限吞吐优势 | 保留原生 `BlockCapabilityCache<IEnergyStorage>`，维持既有自动准入与 `Integer.MAX_VALUE` 边界契约 |

---

## 三、优化前基线压测数据（Batch 0）

### 3.1 离线调度微基准（`WirelessFeSchedulingStressTest`）

| 压测项 | 指标 | 基线值 |
| --- | --- | --- |
| `FE_STRESS_SCHEDULE_8192_ACTIVE` | 8192 活跃端点推进+重排均值 | `87.25 µs/tick`（`10.65 ns/entry`） |
| `FE_STRESS_SCHEDULE_MIXED` | 4096 端点（512 活跃 + 3584 满电，预算 1024/t，600t） | `minActiveVisits = 519/600`（活跃丢 13.5% 吞吐），`idleVisits = 139,792`，`27.59 µs/tick` |
| `FE_STRESS_ESCROW` | 200,000 次提取/托管/结算 | `8.87 ms`，`dirtyCalls = 600,001` |

### 3.2 17 场景真实 Minecraft GameTestServer 全路径基线（`warmup=120, samples=300`；唤醒场景 `warmup=220`）

所有 17 个场景均通过严格 FE 守恒断言：

| Scenario | Mean(ms) | P95(ms) | P99(ms) | Post(ms) | Alloc(KB/t) | FE/t | Sims/t | Recv/t | ME(sim/ext/ins) | Wake30(FE) |
| --- | ---: | ---: | ---: | ---: | ---: | ---: | ---: | ---: | --- | ---: |
| `controller_active_1024` | 0.8577 | 1.0739 | 1.1688 | 0.6168 | 323.25 | 102,400,000 | 1024.00 | 1024.00 | 9600/9600/0 | — |
| `controller_active_512` | 0.5095 | 0.6151 | 0.8669 | 0.2845 | 182.21 | 51,200,000 | 512.00 | 512.00 | 4800/4800/0 | — |
| `controller_mixed_1024` | 0.5732 | 1.0434 | 1.1826 | 0.2895 | 108.34 | 25,600,000 | 296.96 | 256.00 | 2432/2432/0 | — |
| `controller_saturated_1024` | 0.2940 | 0.4258 | 0.5336 | 0.0254 | 32.33 | 0 | 53.76 | 0.00 | 0/0/0 | — |
| `interface_directed_active_64` | 0.3182 | 0.3953 | 0.4791 | 0.0035 | 119.50 | 6,400,000 | 64.00 | 64.00 | 0/19200/0 | — |
| `interface_directed_saturated_64` | 0.2493 | 0.3141 | 0.4305 | 0.0044 | 46.04 | 0 | 64.00 | 0.00 | 0/0/0 | — |
| `interface_wireless_active_256` | 0.7499 | 1.2812 | 2.0321 | 0.0229 | 129.57 | 25,600,000 | 256.00 | 256.00 | 0/1200/0 | — |
| `interface_wireless_saturated_256` | 0.3924 | 0.5879 | 0.7063 | 0.0423 | 26.15 | 0 | 13.04 | 0.00 | 0/0/0 | — |
| `provider_wireless_active_256` | 0.3579 | 0.4348 | 0.5617 | 0.0041 | 142.98 | 25,600,000 | 256.00 | 256.00 | 0/1200/0 | — |
| `provider_wireless_saturated_256` | 0.2968 | 0.3548 | 0.5488 | 0.0080 | 39.69 | 0 | 12.85 | 0.00 | 0/0/0 | — |
| `supply_normal_active_256` | 0.3301 | 0.3839 | 0.4921 | 0.0064 | 144.92 | 25,600,000 | 256.00 | 256.00 | 0/60/0 | — |
| `supply_normal_no_fe_256` | 0.2565 | 0.3308 | 0.4948 | 0.0094 | 31.79 | 0 | 256.00 | 0.00 | 0/1200/0 | — |
| `supply_normal_saturated_256` | 0.2272 | 0.2871 | 0.4812 | 0.0087 | 43.28 | 0 | 12.91 | 0.00 | 0/0/0 | — |
| `supply_normal_wakeup_64` | 0.2243 | 0.2916 | 0.4121 | 0.0083 | 56.05 | 5,808,000 | 58.08 | 58.08 | 0/22/0 | 33,200,000 |
| `supply_overload_active_64` | 1.2225 | 1.3602 | 1.4608 | 0.0127 | 1115.37 | 409,600,000 | 0.05 | 4096.00 | 0/16/0 | — |
| `supply_overload_mixed_64` | 0.3474 | 0.4583 | 0.7790 | 0.0125 | 100.14 | 25,600,000 | 0.05 | 268.00 | 0/16/0 | — |
| `supply_overload_saturated_64` | 0.2819 | 0.4365 | 0.5774 | 0.0117 | 36.15 | 0 | 0.65 | 0.00 | 0/0/0 | — |

基线暴露的关键量化问题：
- `controller_active_1024` 每 tick 做 **32 次 ME SIMULATE + 32 次 ME EXTRACT**（300t 共 9,600/9,600 次），PostTick 占 0.6168 ms、分配 323.25 KB/t。
- `supply_normal_wakeup_64` 休眠唤醒后前 30 tick 仅交付 **33.2M FE**（24t 龟速爬坡严重欠供）。
- `supply_normal_no_fe_256` 断电时每 tick **256.00 次满载空转**、300t 触发 1,200 次无效 ME 提取。
- `interface_directed_saturated_64` 满电时每 tick **64.00 次无退避轮询**；活跃态分配高达 119.50 KB/t（~1.87 KB/次）。
- `supply_normal_saturated_256` 带 Flux Cell 满电分配 **43.28 KB/t**（高于无电芯接口的 26.15 KB/t，源自每 tick 无条件 `persistCellStorage()`）。
- `supply_overload_mixed_64` 60 台满电机器每 tick 被哨兵白白执行 **12.00 次 `receiveEnergy`**（`268 - 256 = 12`），伴随乐观抽 Cell 与退回。

---

## 四、分批优化记录与实测对照

### Batch 1：电芯按需持久化与全路径零分配遥测

- **改动要点**：
  - `BufferedMEStorage` 新增 `cellDirty` 脏标记，仅在真正对 Flux Cell 执行非零 `MODULATE` 读写后才于 `endTick()` 触发 `cellPersistCallback`，消除空闲/满电时每秒 20 次 `FluxCellInventory.persist()` 与区块标脏；生命周期清理 `flushAll()` 仍保守触发持久化。
  - `PowerTelemetry` 新增按节点缓存的 `kindForNode()` 与 `NODE_META`（`WeakHashMap`），`AppFluxBridge` 提供包内无重复遥测的快速转发方法。
  - `WirelessEnergyDistributor`、`OverloadedPowerSupplyLogic`（OVERLOAD 模式）与 `OverloadedInterfaceBlockEntity.DirectedEnergyCache` 均接入缓存的 `(sourceMeters, key, meter)` 遥测句柄（复用 `PowerTelemetry.live(meter, serverTick)` 的 1200-tick 过期窗口契约），消除热路径 `DeviceLocation.of(node)`、注册表查询、字符串拼接与 `WeakHashMap` 查表。
- **关键实测对比（`baseline-v1` → `batch1-telemetry-persist`）**：

| Scenario | 基线 Alloc(KB/t) | Batch 1 Alloc(KB/t) | 变化 | 基线 Mean(ms) | Batch 1 Mean(ms) | 备注 |
| --- | ---: | ---: | ---: | ---: | ---: | --- |
| `interface_wireless_active_256` | 129.57 | **95.17** | **-26.6%** | 0.7499 | **0.6798** | 消除 256 次/t 慢路径遥测 |
| `provider_wireless_active_256` | 142.98 | **115.17** | **-19.4%** | 0.3579 | **0.3560** | 消除 256 次/t 慢路径遥测 |
| `supply_normal_active_256` | 144.92 | **118.06** | **-18.5%** | 0.3301 | **0.3190** | 消除 256 次/t 慢路径遥测 |
| `supply_normal_wakeup_64` | 56.05 | **48.81** | **-12.9%** | 0.2243 | **0.2176** | 消除慢路径遥测 |
| `supply_overload_mixed_64` | 100.14 | **97.01** | -3.1% | 0.3474 | **0.3173** | P99 `0.7790 → 0.5498 ms`（-29.4%） |
| `supply_overload_active_64` | 1115.37 | **1102.71** | -1.1% | 1.2225 | 1.2384 | 剩余分配主要来自目标机器每调用一次 `setChanged()` |
| `supply_normal_saturated_256` | 43.28 | 43.22 | 0% | 0.2272 | **0.2184** | 彻底消除每秒 20 次无意义 `saveChanges()` 标脏区块 |

- **验证**：`logic.energy.*` + `logic.management.*` 单元测试通过；17 场景真实服务端压测全部通过且严格 FE 守恒。

> 注：`batch1` 压测期间因与并行编译进程竞争 CPU，`controller_active_1024` 出现一次偶发 CPU 波动；后续批次均严格串行运行压测以保证延迟对比纯净。

### Batch 2：共享自适应退避、分发器空槽快路径与定向接口安全退避化

- **改动要点**：
  - 新增共享退避策略 `WirelessEnergyBackoff`：活跃/有效供电立即归 `1t`（0 冷启动爬坡），空闲/阻塞/断电按 `1→2→3→4→6→9→14→20` 温和指数退避（7 步收敛，前 4t 保持逐 tick 细腻探测）。
  - 升级 `WirelessEnergyDistributor`：引入 32-bit `activeSlotMask` + 基于 `gameTime` 的多步精确时间推进 + O(1) 空槽快路径（空槽跳过代理与 `endTick`）+ `ticksUntilNextDue()` 位运算查询；复用 `ReusableNormalBatch` 消除每 tick 匿名对象分配；修复 `noEnergy` 不退避导致的断电满载空转；能力失效时即时重置目标延迟为 `1t`。
  - `OverloadedPowerSupplyLogic`（NORMAL 模式）与 `OverloadedPatternProviderLogic`（无线感应卡）解除无条件 `URGENT` 锁死，仅在有工作或 `ticksUntilNextDue() <= 1` 时保持 `URGENT`，并修复供电仪降频下 `revalidation` 周期检查。
  - 抽出独立的 `DirectedEnergyDispatcher` 接管过载接口普通模式定向供电，补齐 `EnergyEscrow` + `GuardedEnergyStorage` + `BufferedMEStorage` 守恒托管、共享退避与事件即时唤醒。
- **关键实测对比（`baseline-v1` → `batch2-distributor-backoff`）**：

| Scenario | 指标 | 基线 | Batch 2 | 变化 |
| --- | --- | ---: | ---: | ---: |
| `supply_normal_wakeup_64` | 唤醒前 30t 吞吐 (`Wake30`) | 33,200,000 FE | **134,400,000 FE** | **+304.8% (4.05×)** |
| `supply_normal_wakeup_64` | 300t 平均吞吐 | 5,808,000 FE/t | **6,208,000 FE/t** | **+6.9%** |
| `supply_normal_no_fe_256` | 无效 `Sims/t` / Mean / P99 | 256.00 / 0.2565ms / 0.4948ms | **12.80 / 0.2120ms / 0.3035ms** | **-95.0% / -17.3% / -38.7%** |
| `interface_directed_saturated_64` | 无效 `Sims/t` / Alloc | 64.00 / 46.04 KB/t | **3.20 / 41.33 KB/t** | **-95.0% / -10.2%** |
| `supply_normal_saturated_256` | Mean / P99 / Alloc | 0.2272ms / 0.4812ms / 43.28 KB/t | **0.2048ms / 0.3440ms / 40.43 KB/t** | **-9.9% / -28.5% / -6.6%** |
| `interface_wireless_active_256` | Mean / P99 / Alloc | 0.7499ms / 2.0321ms / 129.57 KB/t | **0.6838ms / 1.3564ms / 95.12 KB/t** | **-8.8% / -33.2% / -26.6%** |
| `provider_wireless_active_256` | Alloc(KB/t) | 142.98 | **109.20** | **-23.6%** |
| `supply_normal_active_256` | Mean / P99 / Alloc | 0.3301ms / 0.4921ms / 144.92 KB/t | **0.3139ms / 0.4500ms / 115.71 KB/t** | **-4.9% / -8.6% / -20.2%** |

- **数据暴露的后续深挖点**：
  1. 64 个满电目标分散占据全部 20 个槽位，导致 `ticksUntilNextDue()` 恒为 1、满电供电仪/样板供应器无法真正进入 `SLOWER` 降频 → 后续引入“深度休眠定时器合并（Timer Coalescing）+ 跨 BE 相位错峰”。
  2. `supply_normal_no_fe_256` 虽然 `Sims/t` 已降 95%，但每 tick 仍有 3–4 个槽位触发 1 次失败的 ME `extract`（300t 共 1,200 次）→ 后续引入分发器级 ME 缺电退避窗口。

### Batch 3：过载供电仪 OVERLOAD 模式深度重构

- **改动要点**：
  - `OverloadedPowerSupplyLogic` OVERLOAD 模式取消每 tick 全量预解析 64 目标，改为按需解析（仅对持票据或到期探测目标解析能力）。
  - 哨兵探测由盲抽 Cell 的 `receiveEnergy(..., 1)` 改为轻量只读 `simulateNormalDemand` + `WirelessEnergyBackoff`（1..20t），命中需求后直接签发票据并在同 tick 进入全速 64× 派发；全满电非到期 tick 直接跳过 `prepareTick`/`endTick`。
  - 持票据目标连续 2 次无输出快速撤票（不再白等 20t 反复抽空 Cell）；首次零输出后下一 tick 先轻量 `simulate` 确认再决定提取。
  - `AppFluxAccess.sendToTargetRepeatedOptimistic` 增加基于历史单次上限（`callCapHint`）的自适应预提与扩容探测：首调用探 `min(maxFe, 2×hint)`、锁定单机真实上限后剩余 63 次精准消耗同一笔提取，避免每次循环把整个 Cell 在 `escrow` 间来回倒腾。
- **关键实测对比（`baseline-v1` → `batch3-overload-refactor`）**：

| Scenario | 指标 | 基线 | Batch 3 | 变化 |
| --- | --- | ---: | ---: | ---: |
| `supply_overload_mixed_64` | 满电目标无效 `Recv/t` | 12.00（`268 - 256`） | **0.00（`256.00`）** | **-100%** |
| `supply_overload_mixed_64` | Mean / P99 / Alloc | 0.3474ms / 0.7790ms / 100.14 KB/t | **0.2939ms / 0.5691ms / 89.12 KB/t** | **-15.4% / -26.9% / -11.0%** |
| `supply_overload_saturated_64` | Alloc(KB/t) / Recv/t | 36.15 / 0.00 | **27.81 / 0.00** | **-23.1%** |
| `supply_overload_active_64` | 吞吐 / Mean / Alloc | 409.6M FE/t / 1.2225ms / 1115.37 KB/t | **409.6M FE/t / 1.2149ms / 1099.35 KB/t** | 吞吐 100% 保持，Alloc -1.4% |

### Batch 4：高级无线过载控制器（`WirelessEnergyEndpoints` + `WirelessEnergySchedule`）批处理与调度优化

- **改动要点**：
  - `WirelessEnergySchedule.advance()` 在 `ready` 队列为空时 O(1) 交换时间轮槽引用（非空时用 `addAll` 块拷贝），避免稳态 tick 逐元素搬运。
  - `WirelessEnergyEndpoints` 将固定 `BATCH_SIZE = 32` 改为自适应批量（`32 → 256`）：快速目标批量翻倍放大，遇到慢回调或逼近时间预算立即收缩，保留逐目标时间预算守卫与慢回调单次中断契约。
  - 跨 tick 复用 `DispatchContext`（含 `BufferedMEStorage` / `GuardedEnergyStorage` / `IActionSource` / `PowerTelemetry` 表），闲置 100t 或失效自动淘汰；直接复用 `DispatchContext` 实现 `NormalBatch` 消除每批匿名对象分配。
  - 同 tick 对 `maintenanceReserveFe()` 做安全记忆化（绑定 tick、拓扑版本、控制器开关与 AE 存量四重校验）；同 tick 缓存最近维度 `ServerLevel`；合并同 tick `setDirty()`；取消 `resolvePending()` 中对 `level.isLoaded()` 的冗余二次区块查表；接入共享 `WirelessEnergyBackoff` 与能力失效即时重置延迟。
- **关键实测对比（`baseline-v1` → `batch4-controller-adaptive`）**：

| Scenario | 指标 | 基线 | Batch 4 | 变化 |
| --- | --- | ---: | ---: | ---: |
| `controller_active_1024` | ME 往返 (`sim/ext`) / Alloc | 9,600 / 9,600 · 323.25 KB/t | **1,200 / 1,200 · 313.00 KB/t** | **-87.5% (8× 减少)** · -3.2% |
| `controller_active_512` | ME 往返 (`sim/ext`) / Alloc | 4,800 / 4,800 · 182.21 KB/t | **600 / 600 · 175.50 KB/t** | **-87.5% (8× 减少)** · -3.7% |
| `controller_mixed_1024` | ME 往返 / Mean / P99 / Post | 2,432 / 0.5732ms / 1.1826ms / 0.2895ms | **300 / 0.5029ms / 0.8121ms / 0.2512ms** | **-87.7% / -12.3% / -31.3% / -13.2%** |
| `controller_saturated_1024` | Sims/t / Alloc | 53.76 / 32.33 KB/t | **51.20 / 30.74 KB/t** | 精确 `1024/20` · -4.9% |
| 离线 4096 混合压测 | 活跃最低命中 / 空闲探次 | 519/600 · 139,792 | **529/600 · 121,866** | 仍存在批量同时退避的惊群共振（待 Batch 5 解决） |

- **验证**：`logic.energy.*` + `logic.management.*` 单元测试通过；17 场景压测全员守恒；**149/149 无线 FE 功能与边界 GameTest 一次全通过**。

### Batch 5：防惊群相位打散、局部 BE 定时器合并、ME 缺电整机退避与热点去冗余

- **改动要点**：
  - `WirelessEnergyBackoff.alignedPhaseSteps(tick, targetPhase)` 统一两个对立场景的 20-tick 相位对齐原语：
    - `WirelessEnergyDistributor` 传入每 BE 错峰相位 `coalescePhase`，让同 BE 内进入 20t 深度休眠的满电目标聚簇到单槽，使满电过载供电仪与过载样板供应器真正进入 `IGridTickable.SLOWER` 降频休眠，同时跨 BE 错峰不共振；
    - `WirelessEnergyEndpoints` 传入每端点坐标哈希相位 `spreadSeed`，让大集群批量绑定的满电端点 100% 均匀平摊到全部 20 个相位，消除惊群共振。
  - `WirelessEnergyDistributor` 新增分发器级 ME 缺电退避窗口（`networkEmptyDelay` / `networkEmptyUntilGameTime`），ME 断电时跳过整机模拟与 ME 提取，同时暴露给 `ticksUntilNextDue()` 让 `IGridTickable` 同步降频。
  - `WirelessEnergyEndpoints` 将 `contexts` 改为 fastutil `Int2ObjectOpenHashMap` 消除装箱，引入同批频率/权限/区块快查缓存，改为按有效 `pendingCount` 计批（避免满电跳过端点将活跃批切碎），并在 `WirelessFrequency` / `WirelessFrequencyManager` 引入权限状态版本号，配合 `FullChunkStatus.FULL` 消除 `resolvePending()` 中的重复区块与权限哈希查找。
- **关键实测对比（`baseline-v1` → `batch5`）**：

| Scenario | 指标 | 基线 | Batch 5 | 变化 |
| --- | --- | ---: | ---: | ---: |
| 离线 8192 活跃时间轮 | 均值 / 单条目耗时 | 87.25 µs/t · 10.65 ns | **60.30 µs/t · 7.36 ns** | **-30.9%** |
| 离线 4096 混合防惊群 | 活跃最低命中 / 活跃总交付 | 519/600 · 265,740 | **583/600 · 298,496** | **+64t (+12.3% 活跃吞吐)** |
| `supply_normal_no_fe_256` | ME 提取 / 无效 `Sims/t` / Mean | 1,200 / 256.00 / 0.2565ms | **60 / 12.80 / 0.2142ms** | **-95.0% / -95.0% / -16.5%** |
| `supply_normal_wakeup_64` | 唤醒前 30t 吞吐 (`Wake30`) | 33,200,000 FE | **153,600,000 FE** | **+362.7% (4.63×)** |
| `supply_normal_saturated_256` | `Sims/t` / Alloc | 12.91 / 43.28 KB/t | **10.67 / 35.98 KB/t** | **-17.4% / -16.9%**（真降频） |
| `supply_normal_active_256` | Alloc(KB/t) | 144.92 | **107.53** | **-25.8%** |
| `controller_active_1024` | Mean / Post / Alloc / ME | 0.8577ms / 0.6168ms / 323.25 KB / 9600 | **0.7734ms / 0.5267ms / 307.90 KB / 1200** | **-9.8% / -14.6% / -4.7% / -87.5%** |
| `controller_active_512` | Mean / P99 / Post / ME | 0.5095ms / 0.8669ms / 0.2845ms / 4800 | **0.4666ms / 0.6329ms / 0.2521ms / 600** | **-8.4% / -27.0% / -11.4% / -87.5%** |
| `controller_mixed_1024` | Mean / Post / Alloc / ME | 0.5732ms / 0.2895ms / 108.34 KB / 2432 | **0.4888ms / 0.2249ms / 95.89 KB / 300** | **-14.7% / -22.3% / -11.5% / -87.7%** |
| `controller_saturated_1024` | Alloc(KB/t) | 32.33 | **27.32** | **-15.5%** |

- **验证**：79/79 单元测试通过；17 场景压测全员守恒；**149/149 无线 FE 功能与边界 GameTest 全通过**。

### Batch 6：8,192 级尾批精准预算、活 BE 句柄缓存与边际效应验证

- **触发原因**：在 8,192 规模真实 `fe_256m_cell` Drive 压测（`active8192` vs `maxbudget8192`）中发现：全量 `maxbudget8192` 仅耗 `516 ns/端点`，而 2.0ms 预算的 `active8192` 却耗 `729 ns/端点`（吞吐仅 `301.9M FE/t`），根因在于尾批过规划（逼近 2ms 时仍起满 256 批，派发截断后白做模拟与 ME 退款，并把 `adaptiveBatchSize` 打回小批量造成下 tick 锯齿爬坡）。
- **改动要点**：
  - `WirelessEnergyEndpoints` 引入单端点耗时滑动均值（`emaNanosPerEndpoint`）驱动的尾批精准限幅（`budgetCap`）：剩余预算不足 4 端点时提前收口不启必废尾批；正常触顶预算不再把 `adaptiveBatchSize` 打回 32；上限放宽至 `MAX_BATCH_SIZE = 512`。
  - `Endpoint` 缓存受失效监听保护的活 `LevelChunk`/`BlockEntity` 句柄（校验 `!be.isRemoved()` + `FullChunkStatus.FULL`），并对非 `IPartHost` 普通机器跳过重复 `excludedVisit`，对非网关类型跳过重复 `isBackfeed`；无延迟目标时跳过 `requeue` 双遍扫描。
- **8,192 规模真实 Drive 压测对比（Batch 5 → Batch 6，`warmup=200, samples=400`）**：

| Scenario | 指标 | Batch 5 | Batch 6 | 变化 |
| --- | --- | ---: | ---: | ---: |
| `active1024` | 整 tick Mean / Post Mean / Post P99 | 1.1412ms / 0.7660ms / 1.2580ms | **0.8899ms / 0.5449ms / 0.8909ms** | **-22.0% / -28.9% / -29.2%** |
| `active8192` (2ms 预算) | 吞吐 (`FE/t`) / Post P95 / Post P99 | 301.9M / 2.5082ms / 2.8063ms | **325.6M / 2.3332ms / 2.4977ms** | **+7.9% / -7.0% / -11.0%** |
| `saturated8192` | 整 tick Mean / Post Mean / Post P95 | 1.0806ms / 0.1988ms / 0.3228ms | **0.9974ms / 0.1738ms / 0.2559ms** | **-7.7% / -12.6% / -20.7%** |
| `maxbudget8192` (8192 满载) | 整 tick Mean / Post Mean | 5.1692ms / 4.2328ms (`516 ns/端点`) | **5.0027ms / 4.0814ms (`498 ns/端点`)** | **-3.2% / -3.6%** |

- **边际效应判断**：
  - `maxbudget8192` 单端点总耗时已降至 `498 ns`，其中约 `200–250 ns` 与全部 `~189 B/端点` 分配均来自目标机器原版 `BlockEntity.setChanged()` 内部的 `updateNeighbourForOutputSignal()`；无线 FE 调度框架自身稳态内存分配已趋近 **0 B/端点**。
  - `saturated8192`（8,192 台满电机器）PostTick 仅占 `0.1738 ms`（占 50ms tick 的 **0.35%**）、每 tick 仅分配 `4.4 KB`、0 GC。
  - 继续微调时钟检查或弱化托管校验不仅收益低于 2–3%，还会侵蚀慢回调与异常守恒安全边界，因此确认达到最优边际拐点。

---

## 五、终版全量 A/B 对照（优化前 vs 优化后）

### 5.1 8,192 规模真实 ME Drive 黄金 A/B 对照（`alpha` `9aeadb7c` vs 终版 `15c3c958`）

同机串行、独立 JVM、真实 `appflux:fe_256m_cell` Drive，参数一致（`--repeats 1 --warmup 200 --samples 400`），所有场景严格通过 FE 守恒与 0 超时 tick（`ticksOver50ms = 0`）：

| Scenario | 指标 | `alpha` (`9aeadb7c`) | 终版 (`15c3c958`) | 变化 |
| --- | --- | ---: | ---: | ---: |
| `active1024` | Tick Mean / P95 / P99 | 1.0642 / 1.5592 / 2.2704 ms | **0.8899 / 1.2337 / 1.7489 ms** | **-16.4% / -20.9% / -23.0%** |
| `active1024` | PostTick Mean / P95 / P99 | 0.6828 / 0.9696 / 1.1936 ms | **0.5449 / 0.7195 / 0.8909 ms** | **-20.2% / -25.8% / -25.4%** |
| `active1024` | PostTick Alloc | 217.6 KB/t | **195.3 KB/t** | **-10.2%**（剩余为原版 `setChanged`） |
| `active8192` (2ms 预算) | 吞吐 (`FE/t`) | 258.22M FE/t | **325.60M FE/t** | **+26.1%（+67.4M FE/t）** |
| `active8192` (2ms 预算) | 单交付端点 PostTick 耗时 / 分配 | 819.8 ns · 232.7 B | **675.7 ns · 195.4 B** | **-17.6% CPU · -16.0% Alloc** |
| `saturated8192` | PostTick P95 / P99 | 0.4719 / 0.5593 ms | **0.2559 / 0.3654 ms** | **-45.8% / -34.7%** |
| `saturated8192` | `>0.4ms` 尖峰 tick 数 / PostMean | 48/400 · 0.0971 ms（脉冲） | **3/400 · 0.1738 ms（平滑）** | **-93.8% 尖峰**（0.35% tick 占比，0 GC） |
| `maxbudget8192` (全 8192 满载) | Tick Mean / P95 | 5.9600 / 6.6170 ms | **5.0027 / 5.8515 ms** | **-16.1% / -11.6%**（省 0.96 ms/t） |
| `maxbudget8192` (全 8192 满载) | PostTick Mean / P95 / P99 | 4.9845 / 5.4421 / 5.6220 ms | **4.0814 / 4.5314 / 5.0352 ms** | **-18.1% / -16.7% / -10.4%**（498 ns/端点） |
| `maxbudget8192` (全 8192 满载) | PostTick Alloc | 1,636.9 KB/t | **1,539.9 KB/t** | **-5.9%**（省 97 KB/t） |

> 关于 `saturated8192` 的均值与尾延迟权衡：`alpha` 中 8,192 台满电机器以 20 tick 周期同频共振（16t 几乎空转、3–4t 集中爆发 2,879 次模拟，产生 48 次 `>0.4ms` 尖峰，但顺序扫描受益于硬件预取故均值为 `0.0971ms`）；终版通过逐坐标哈希相位打散将其完全平摊到 20 个相位（每 tick 恒定约 410 次），虽带来约 `0.07ms` 跨缓存行摊销，但彻底消除了 20t 惊群突刺（P95 **-45.8%**、`>0.4ms` 尖峰 **-93.8%**），总开销仅占 50ms tick 的 **0.35%**。

### 5.2 17 场景全路径真实服务端终版对照（`baseline-v1` → `final-batch6`）

| Scenario | 基线 Mean / Post(ms) | 终版 Mean / Post(ms) | 基线 Alloc(KB/t) | 终版 Alloc(KB/t) | 核心行为指标变化（基线 → 终版） |
| --- | ---: | ---: | ---: | ---: | --- |
| `controller_active_1024` | 0.8577 / 0.6168 | **0.8048 / 0.5559** | 323.25 | **312.47** | ME 往返 `9600/9600 → 600/600`（**-93.8%，16× 减少**） |
| `controller_active_512` | 0.5095 / 0.2845 | **0.5075 / 0.2814** | 182.21 | **177.19** | ME 往返 `4800/4800 → 300/300`（**-93.8%**；含 1 次 5ms GC 触发预算安全退回 `meIns=1` 且严格守恒） |
| `controller_mixed_1024` | 0.5732 / 0.2895 | **0.4673 / 0.2234** | 108.34 | **101.52** | Mean **-18.5%**、Post **-22.8%**、ME `2432 → 300`（**-87.7%**） |
| `controller_saturated_1024` | 0.2940 / 0.0254 | 0.3032 / 0.0369 | 32.33 | **31.73** | `Sims/t 53.76 → 51.20`（精确 1024/20 均匀平摊） |
| `interface_directed_active_64` | 0.3182 / 0.0035 | 0.3690 / 0.0046 | 119.50 | 121.15 | 补齐 `EnergyEscrow` + `GuardedEnergyStorage` FE 守恒保护（本轮含 1 次 6ms GC） |
| `interface_directed_saturated_64` | 0.2493 / 0.0044 | **0.2325 / 0.0037** | 46.04 | 50.80 | 无效 `Sims/t 64.00 → 3.20`（**-95.0%**），P99 `-13.9%` |
| `interface_wireless_active_256` | 0.7499 / 0.0229 | **0.6528 / 0.0226** | 129.57 | **97.10** | Mean **-12.9%**、P99 **-23.8%**、Alloc **-25.1%** |
| `interface_wireless_saturated_256` | 0.3924 / 0.0423 | 0.4335 / 0.0502 | 26.15 | **25.44** | `Sims/t 13.04 → 12.80`（精确 256/20），Alloc `-2.7%` |
| `provider_wireless_active_256` | 0.3579 / 0.0041 | 0.4131 / 0.0049 | 142.98 | **118.65** | Alloc **-17.0%**，解除 `IGridTickable` 无条件 `URGENT` 锁死 |
| `provider_wireless_saturated_256` | 0.2968 / 0.0080 | **0.2952 / 0.0084** | 39.69 | 42.19 | `Sims/t 12.85 → 10.24`（**-20.3%**，合并后真降频） |
| `supply_normal_active_256` | 0.3301 / 0.0064 | **0.3275 / 0.0078** | 144.92 | **118.23** | Alloc **-18.4%**，吞吐 100% 保持（25.6M FE/t） |
| `supply_normal_no_fe_256` | 0.2565 / 0.0094 | **0.1987 / 0.0072** | 31.79 | **30.55** | Mean **-22.5%**、P99 **-35.5%**、`Sims/t 256 → 12.8`（**-95%**）、ME 提取 `1200 → 60`（**-95%**） |
| `supply_normal_saturated_256` | 0.2272 / 0.0087 | **0.2070 / 0.0065** | 43.28 | 45.22 | P99 **-26.5%**、`Sims/t 12.91 → 10.88`，零无效 `persistCellStorage()` |
| `supply_normal_wakeup_64` | 0.2243 / 0.0083 | 0.2314 / 0.0085 | 56.05 | **52.66** | `Wake30 33.2M → 89.6M–153.6M FE`（**2.70×–4.63×**；合并相位理论期望 `128M`，最差亦 `64M`） |
| `supply_overload_active_64` | 1.2225 / 0.0127 | **1.1698 / 0.0115** | 1115.37 | **1103.35** | Mean **-4.3%**，409.6M FE/t 满额吞吐保持 |
| `supply_overload_mixed_64` | 0.3474 / 0.0125 | 0.3693 / 0.0162 | 100.14 | **94.83** | 满电目标无效 `receiveEnergy` 归零（`268 → 256`，**-100%**），Alloc **-5.3%** |
| `supply_overload_saturated_64` | 0.2819 / 0.0117 | 0.3081 / 0.0150 | 36.15 | **33.25** | 零无效 `receiveEnergy` / 零盲抽 Cell，Alloc **-8.0%** |

---

## 六、全量回归验证记录

以下回归均在终版代码上串行执行并通过（0 失败、0 FE 守恒偏差）：

1. **离线单元测试与调度压测**（`logic.energy.*`、`logic.management.*`、`logic.provider.*`、`logic.interfaces.*`、`grid.*`）：**397/397 通过**（含 `WirelessFeSchedulingStressTest` 时间轮、退避、防惊群相位覆盖与 `EnergyEscrow` 压测）。
2. **高级无线过载控制器无线 FE 功能与边界 GameTest**（`scripts/wireless-energy-test.init.gradle`）：**149/149 通过**。
3. **过载 ME 接口调度与感应卡供电 GameTest**（`runInterfaceIoGameTestServer`，`-Pae2ltInterfaceSchedulingGameTestsOnly=true -PinterfaceAcceptance=true`）：**33/33 通过**。
4. **过载样板供应器感应卡供电 GameTest**（`scripts/provider-energy-output-test.init.gradle`）：**14/14 通过**。
5. **真实服务端全路径与极限规模压测**：17 场景全路径（`final-batch6`）+ 4 场景 8,192 真实 Drive 压测全部通过。

---

### 补充回归 · OVERLOAD 断供与恢复

在上述 17 个场景之外，新增 `supply_overload_no_fe_64`。一台供电仪连接 64 台持续请求 FE 的机器，电芯和 ME 网络均为空。只有实际交付才会发放或续期票据。确认目标有需求、尝试补电后仍取不到 FE 时，供电仪结束本轮遍历。若本轮没有交付，则撤销活跃票据，由 AE2 将重试间隔逐步延长至 20 tick。

预热 120 tick、采样 300 tick，ME 提取尝试从 19,200 次降至 15 次。采样结束后让首台机器模拟接收但实际拒收，向网络补入其余 63 台机器一轮所需的 FE。测试检查后续机器恢复供电、双倍扣费守恒，以及再次断供后票据清零。

## 七、复现命令

```powershell
# 1. 离线单元测试与调度压测
.\gradlew.bat test --tests "com.moakiee.ae2lt.logic.energy.*" --tests "com.moakiee.ae2lt.logic.management.*"

# 2. 18 场景全路径真实服务端压测
python scripts/run-wireless-fe-all-paths-benchmark.py --scenarios all --warmup 120 --samples 300 --label custom

# 3. 无线 FE 功能与边界回归 GameTest
.\gradlew.bat -I scripts/wireless-energy-test.init.gradle runGameTestServer --offline --no-configuration-cache

# 4. 过载接口供电与缓存回归 GameTest
.\gradlew.bat -Pae2ltInterfaceSchedulingGameTestsOnly=true runInterfaceIoGameTestServer --offline --no-configuration-cache

# 5. 过载样板供应器供电回归 GameTest
.\gradlew.bat -I scripts/provider-energy-output-test.init.gradle runGameTestServer --offline --no-configuration-cache

# 6. 高级无线过载控制器独立 JVM 多规模压测
python scripts/run-wireless-energy-benchmark.py --scenarios active256 active1024 active8192 saturated8192 --repeats 1 --warmup 200 --samples 400
```
