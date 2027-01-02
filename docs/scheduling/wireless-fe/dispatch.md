# 无线 FE 调度规则与守恒边界

[调度总览](README.md) · [基准复现与结果](benchmarks.md)

## 四类设备的执行路径

四类无线与定向 FE 供电设备共享底层的批派发原语、退避策略、FE 守恒托管与零分配遥测，在上层调度结构上按场景保留合理差异。

| 设备与模式 | 驱动入口 | 目标能力缓存 | 调度器与批处理 |
| --- | --- | --- | --- |
| **过载供电仪 — NORMAL** | `IGridTickable`（随到期时间自动降频至 `SLOWER`） | `WirelessEnergyDistributor`（AppFlux `EnergyCapCache` + NeoForge 失效监听，使用原生 `EnergyHandler` / FluxNetworks 能力） | 单 BE 32 槽位掩码时间轮 + 共享退避 + 同机相位合并 + ME 缺电退避 |
| **过载供电仪 — OVERLOAD** | `IGridTickable`（有活跃票据 `URGENT`，整轮无交付退票降频至 20t） | 复用 `WirelessEnergyDistributor`（按需解析） | 轻量哨兵探测 + 交付续期票据 + 自适应预提 64× 连发 + 断供早停退票 |
| **过载 ME 接口 — 无线感应卡** | `BlockEntity.serverTick` | 共用 `WirelessEnergyDistributor` | 同过载供电仪 NORMAL |
| **过载 ME 接口 — 定向感应卡** | `BlockEntity.serverTick` → `tickNormalEnergy` | `DirectedEnergyDispatcher`（AppFlux `EnergyCapCache` + 失效监听） | 单目标共享退避 + `EnergyEscrow` / `GuardedEnergyStorage` / `BufferedMEStorage` 托管 |
| **过载 ME 接口 — 全向感应卡** | AppFlux 原生 `EnergyTicker`（由 `EnergyTickerMixin` 过滤） | AppFlux `EnergyCapCache` | AppFlux 原生 1..20 自适应冷却 |
| **过载样板供应器 — 无线感应卡** | `IGridTickable`（仅到期或有业务时 `URGENT`） | 共用 `WirelessEnergyDistributor` | 同过载供电仪 NORMAL |
| **高级无线过载控制器 — 无线 FE** | `ServerTickEvent.Post` 驱动全局单例 `WirelessEnergyEndpoints` | 原生 `BlockCapabilityCache<EnergyHandler, Direction>` + 失效监听 + 活 `LevelChunk`/`BlockEntity` 句柄缓存 | 全局 32 槽时间轮 + `ready` FIFO + 2.0 ms 软预算 + 自适应批量（`32..512`）+ 尾批精准限幅 |

## 共享基础契约

1. **自适应退避与即时唤醒**（[WirelessEnergyBackoff.java](../../../src/main/java/com/moakiee/ae2lt/logic/energy/WirelessEnergyBackoff.java)）。活跃交付或预算延后立即归 `1t`，消除冷启动爬坡欠供；空闲、满电、阻塞或断电时前 4 tick 保持逐 tick 探测，随后温和指数退避至 20 tick（`1 → 2 → 3 → 4 → 6 → 9 → 14 → 20`）；能力失效事件即时重置延迟为 `1t`。
2. **双模 20-tick 相位对齐**（`alignedPhaseSteps`）。
   - 局部 BE 分发器传入每台 BE 的错峰相位 `coalescePhase`，使同机深度休眠目标聚簇到单槽，让满电供电仪与样板供应器真正进入 `IGridTickable.SLOWER` 降频，同时跨 BE 错峰不共振。
   - 全局控制器传入每端点坐标哈希相位 `spreadSeed`，将批量绑定的数千台满电端点均匀打散到全部 20 个相位，消除 20t 惊群尖峰。
3. **FE 守恒与按需持久化**（[EnergyEscrow.java](../../../src/main/java/com/moakiee/ae2lt/logic/energy/EnergyEscrow.java) · [BufferedMEStorage.java](../../../src/main/java/com/moakiee/ae2lt/logic/energy/BufferedMEStorage.java)）。所有无线与定向派发均经 `EnergyEscrow` + `GuardedEnergyStorage` 托管，外部机器部分接收、拒收或抛异常时不丢电不刷电。`BufferedMEStorage` 通过 `cellDirty` 脏标记按需持久化 Flux Cell，空闲或满电 tick 零 `persist()`、零区块标脏；生命周期清理 `flushAll()` 仍保守持久化。
4. **零分配热路径**（[PowerTelemetry.java](../../../src/main/java/com/moakiee/ae2lt/logic/management/PowerTelemetry.java)）。分发器、OVERLOAD 模式、定向接口与全局控制器统一缓存 `(sourceMeters, key, meter)` 遥测句柄（沿用 1,200-tick 过期契约），并复用 `NormalBatch` 实例，消除热路径上的位置构造、注册表查询与匿名内部类分配。

## 三类场景的专属规则

### 局部 BE 分发器（供电仪 NORMAL / 接口 / 样板供应器）

- 维护 32-bit `activeSlotMask` 时间轮，按 `gameTime` 精确推进多步；空槽 O(1) 跳过代理与 `endTick`，并通过 `ticksUntilNextDue()` 告知 `IGridTickable` 降频。
- ME 网络断电时启用分发器级缺电退避窗口（`networkEmptyDelay` / `networkEmptyUntilGameTime`），跳过整机模拟与重复 ME 提取，并同步暴露给 `ticksUntilNextDue()`。
- `AppFluxAccess` 通过事务式 `EnergyHandler` 访问原生 FE 能力，并保留 FluxNetworks 的 `long` 能量接口。

### 过载供电仪 OVERLOAD 模式

- 面向超高耗能单机（每 tick 最多 64 次连发，2× 耗电），要求已安装电芯；每 tick 仅按需解析持票据或到期哨兵目标。
- 哨兵探测采用只读 `simulateNormalDemand` 与共享退避，命中需求后同 tick 进入全速连发；**只有实际交付 FE 才会发放或续期票据**。
- 持票据目标连续 2 次零输出快速撤票；首次零输出后下一 tick 先轻量模拟再决定提取。
- 确认目标有需求但补电后仍取不到 FE 时，立即结束本轮遍历；若整轮无实际交付，撤销活跃票据并由 AE2 将重试间隔逐步拉长至 20 tick，避免断供时逐台空抽。
- `AppFluxAccess.sendToTargetRepeatedOptimistic` 根据历史单次接收上限 `callCapHint` 自适应预提（首调用探 `min(maxFe, 2×hint)`），锁定真实单次上限后剩余连发共享同一笔提取。

### 全局配电网（高级无线过载控制器）

- 面向全服最高 8,192 跨维端点，由 [WirelessEnergyWorkBudget.java](../../../src/main/java/com/moakiee/ae2lt/logic/energy/WirelessEnergyWorkBudget.java) 施加 2.0 ms 软时间预算，辅以 `ready` FIFO 防饿死、`FAULTED` 异常隔离及 `reserveFe` / `maintenanceReserveFe` 主网保底。
- [WirelessEnergySchedule.java](../../../src/main/java/com/moakiee/ae2lt/logic/energy/WirelessEnergySchedule.java) 在 `ready` 队列为空时 O(1) 交换时间轮槽引用。
- 批量大小在 `32..512` 之间自适应调节，并结合单端点滑动耗时 `emaNanosPerEndpoint` 对尾批做精准限幅（剩余预算不足 4 端点时提前收口），避免逼近预算时启废批造成无效模拟与退款。
- 跨 tick 复用 `DispatchContext`（闲置 100t 自动回收），以 `Int2ObjectOpenHashMap` 避免装箱；同 tick 记忆化 `maintenanceReserveFe`（四重状态校验）、缓存最近 `ServerLevel` 并合并 `setDirty()`。
- 结合 `WirelessFrequency` / `WirelessFrequencyManager` 权限版本号与受失效监听保护的活 `LevelChunk`/`BlockEntity` 句柄（校验 `!be.isRemoved()` 与 `FullChunkStatus.FULL`），跳过普通非 `IPartHost` 与非网关目标的冗余检查。
