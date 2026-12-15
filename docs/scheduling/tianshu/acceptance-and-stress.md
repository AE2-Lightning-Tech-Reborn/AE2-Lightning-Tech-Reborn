# 天枢 CPU 调度与自适应倍增验收标准与测试入口

[返回总览](README.md) · [基准复现与结果](benchmarks.md) · [供应器验收标准](../provider/acceptance.md)

适用环境：Minecraft 1.21.1 / NeoForge 21.1.220 / Java 21 / 目标 20 TPS。判定优先级：**正确性与隔离性 → 整服稳定性（TPS / MSPT）→ 吞吐与公平 → 延迟与冷启动 → 调用与内存分配**。

## 1. 正确性与隔离性（一票否决）

1. **资源守恒**：物品、流体、化学品、闭环种子与 AE 能量不得丢失、复制、重复扣减或卡死；`pushBulkForTask` 合并扣电在正常、截断、抛异常下与实际成功份数精确一致；普通供应器倍增不重复扣供应器侧 AE。
2. **无漏唤醒与死锁**：`reinject` 回滚抑制不得漏唤醒真实外部 `insert()` 到货任务；满载退避不得跳过产物回流早唤醒，也不得令周期性接收窗口或持续可接收任务饥饿。
3. **CPU 与开关隔离**：
   - 天枢控制器自适应倍增开关绝不影响原版 AE2 CPU、AdvancedAE CPU 与 NeoECO CPU；
   - 同网络多个天枢控制器独立生效，端点按控制器隔离；
   - `OverloadedPatternProviderLogic`（含扩展版）完全遵循自身开关，不受天枢开关覆盖。
4. **语义边界**：全局适配器（MMCR / ExtendedAE Plus / Useless / NeoEco）优先于天枢普通供应器适配器；`ICraftingMachine`、`LockCraftingMode != NONE`、`BlockingMode == true`、未知重写 `pushPattern` 子类退回单份；单份无法原子容纳的极小缓冲区自动退回原版单份兜底；样板撤换后旧端点立即拒绝写入。
5. **尖刺硬红线**：空闲/正常背景下单次调度引发的 `> 100 ms` 主线程 tick 数为 **0**。

## 2. 整服时间预算与 TPS 门槛（20 TPS 专用服）

同区块与背景负荷下先测停机背景均值 $B$，再测工作期指标（均值与 p99 增量各自独立排序后相减，冷启动单 tick ≤ 50 ms 且相对背景增量 ≤ 15 ms，1,200 tick 滑动 TPS 窗口每 100 tick 步进）：

| 背景均值 $B$ | 档位 | 平均增量上限 | p99 增量上限 | TPS 判定 |
|---|---|---:|---:|---|
| $B < 20\text{ ms}$ | 空闲 | ≤ 5 ms | ≤ 10 ms | 全部窗口维持 20.0 TPS |
| $20 \le B < 35\text{ ms}$ | 正常 | ≤ 4 ms | ≤ 8 ms | 全部窗口维持 20.0 TPS |
| $35 \le B < 45\text{ ms}$ | 繁忙 | ≤ 3 ms | ≤ 5 ms | 全部窗口维持 20.0 TPS |
| $45 \le B < 50\text{ ms}$ | 临界 | ≤ 2 ms | ≤ 3 ms | 优先保住 20.0 TPS，记录掉速窗口与最低 TPS |
| $B \ge 50\text{ ms}$ | 过载 | ≤ 1 ms | ≤ 2 ms | 限制新增开销，确认全部活跃任务持续推进无饥饿 |

## 3. 核心压测场景

| 编号 | 场景 | 验收重点 |
|---|---|---|
| **S1** | 1 台天枢 + 超大单 + 32–64 台原版供应器阵列（倍增关 vs 开） | 量子直通、`pushBulkForTask` 减负、普通供应器自适应倍增与单原料直达，`sendList = 0` |
| **S2** | 1 台天枢并发 48 虚拟 CPU（40 满载慢机 + 8 高速机） | 1→2→4→8 交错退避、满载 `maxFitHint == 0` 保历史、回料早唤醒，8 高速 100% 无饥饿 |
| **S3（单测）** | 512 子任务共享原料停泊（128 忙到期 + 384 停泊） | O(1) 任务轮与惰性取消、`reinject` 误唤醒为 0 |
| **S3（专用服）** | 1 台天枢 + 4 条无线产线（4×64=256 台机器，供应器投料 + 接口独立回收） | 无线批量防误伤、单机均衡无偏斜、整单回收守恒与首单冷启动预热 |
| **S4 / 混合回归** | 同网双天枢（一开一关）+ 原版 CPU + 过载供应器（独立开关）+ 阻挡/锁模式/分子装配室 + 闭环样板 + `BigCraftingService` | 隔离性、全局适配器优先、运行中热切换与 NBT 重载 |

## 4. 已落地的四层测试入口

| 层级 | 文件 | 覆盖范围 |
|---|---|---|
| L1 探测单测 | [ProviderTargetProbingTest.java](../../../src/test/java/com/moakiee/ae2lt/logic/provider/ProviderTargetProbingTest.java) | 满载保历史、非 2 的幂次单原料一步直达、多原料溢出强降、极小缓冲区标记、全有或全无鉴别、无线满载与水库尾巴 |
| L1 调度与过滤单测 | [ProductiveDispatchSchedulerTest.java](../../../src/test/java/com/moakiee/ae2lt/crafting/timewheel/ProductiveDispatchSchedulerTest.java) · [TimeWheelSchedulerOptimizationTest.java](../../../src/test/java/com/moakiee/ae2lt/crafting/timewheel/TimeWheelSchedulerOptimizationTest.java) · [TianshuNormalProviderBatchFilterTest.java](../../../src/test/java/com/moakiee/ae2lt/crafting/timewheel/TianshuNormalProviderBatchFilterTest.java) | 自适应 quantum、退避与交错周期窗口、回料早唤醒、回灌抑制、优先队列与惰性取消、`adapterEpoch` 与跨 tick 缓存、局部适配器优先级与安全边界 |
| L1/L2 压力与分配微基准 | [TimeWheelDispatchStressBenchmarkTest.java](../../../src/test/java/com/moakiee/ae2lt/crafting/timewheel/TimeWheelDispatchStressBenchmarkTest.java) | S1 高算力大单、S2 48 并发阻塞与慢机窗口、S3 512 任务共享原料停泊、中途抛异常守恒 |
| L3 真实世界 GameTest | [TianshuDispatchOptimizationGameTests.java](https://github.com/AE2-Lightning-Tech-Reborn/AE2-Lightning-Tech-Reborn/blob/alpha/src/jdb/java/com/moakiee/ae2lt/debug/TianshuDispatchOptimizationGameTests.java) · [BigMixedProviderGameTests.java](https://github.com/AE2-Lightning-Tech-Reborn/AE2-Lightning-Tech-Reborn/blob/alpha/src/jdb/java/com/moakiee/ae2lt/crafting/big/BigMixedProviderGameTests.java) · [tianshu-dispatch-test.init.gradle](https://github.com/AE2-Lightning-Tech-Reborn/AE2-Lightning-Tech-Reborn/blob/alpha/scripts/tianshu-dispatch-test.init.gradle) | 隔离、独立控制、全局优先、安全边界退单份、闭环样板极小缓冲区回退、热切换与 NBT、`BigCraftingService` 同步、以及 4 组 `tianshu_wireless_orders` 无线整单交付 |
| L4 20 TPS 专用服压测 | [TianshuDedicatedServerBenchmark.java](https://github.com/AE2-Lightning-Tech-Reborn/AE2-Lightning-Tech-Reborn/blob/alpha/src/jdb/java/com/moakiee/ae2lt/debug/TianshuDedicatedServerBenchmark.java) · [tianshu-dedicated-server-bench.init.gradle](https://github.com/AE2-Lightning-Tech-Reborn/AE2-Lightning-Tech-Reborn/blob/alpha/scripts/tianshu-dedicated-server-bench.init.gradle) | 真实 7×7×7 天枢多方块，支持 `S1`/`S2`（普通供应器）与 `S3`（4×64 无线产线）、五档背景负载、1,200 tick 滑动 TPS、`ThreadMXBean` 分配与 GC 统计 |
