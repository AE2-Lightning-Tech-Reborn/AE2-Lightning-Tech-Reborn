# 收发与补货的调度规则

[优化入口](README.md) · [机器适配](machine-adaptation.md) · [压力模型](stress-model.md) · [验收标准](acceptance.md)

## 两条执行路径

[OverloadedInterfaceLogic](../../src/main/java/com/moakiee/ae2lt/logic/interfaces/OverloadedInterfaceLogic.java) 注册 AE2 网格 Tick，[OverloadedInterfaceTickDecider](../../src/main/java/com/moakiee/ae2lt/logic/interfaces/OverloadedInterfaceTickDecider.java) 根据工作量选择 1～5 tick 的调用间隔。节点未激活时返回 `IDLE`。有收发、待提交缓冲或实际合成工作时返回 `URGENT`。仅安装合成卡时返回 `SLOWER`，其余空闲状态保留 `IDLE` 轮询，接收没有变更通知的外部状态变化。

[OverloadedInterfaceBlockEntity](../../src/main/java/com/moakiee/ae2lt/blockentity/OverloadedInterfaceBlockEntity.java) 的 `tickGridItemIo` 先提交被动输入，再进入相邻或无线收发。主动缓冲在新一轮收发前尝试入网。网格 Tick 完成收发后检查合成补货。方块实体的服务端 Tick 独立维护连接和感应卡供电。

| 连接方式 | 收发和目标选择 | 能源路径 |
|---|---|---|
| 相邻自动 | 按六面选择可用目标，跳过同网受保护设备 | Applied Flux 相邻供电 |
| 相邻定向 | 扳手指定单面，方向变化清除相邻状态并唤醒 | `tickNormalEnergy` 解析指定面的能力 |
| 无线 | 最多 1,024 个目标面，连接由维度、坐标、绑定面标识 | `WirelessEnergyDistributor` 只处理绑定目标 |

36 个配置槽共享导出 `OFF/AUTO` 和导入 `OFF/AUTO/EJECT` 设置。仅无线 `EJECT` 注册远程弹出端口。关闭主动收发或删除所有无线连接后，已接管的缓冲仍需提交。相邻待机功耗为 5，无线为 `10 + 连接数`，快速档乘 1.5。

## 到期任务与缓存

无线 `refreshIOWheel` 按 20 tick 分片刷新目标，`pollIOWheel` 处理 128 槽时间轮。调度项按连接内置 `IdentityHashMap` 区分资源类型和方向（空导出配置早退，导出仅注册配置命中的资源类型）。到期后重新确认连接和包装器，执行 `runExtract` 或 `runExport`，再按截止时间入轮。网络背压时导入项进入 `importBackpressureWaiters`，解锁后回到到期列表。相邻路径直接检查截止时间。

缓存的物品键只用于识别资源，每次转移读取实时库存。槽位键和流速预算最多缓存 4,096 槽；无组件补丁的普通物品通过接口级 `plainItemKeyCache` 复用规范化 `AEItemKey`，配合 `Object2LongLinkedOpenHashMap` 导入缓冲实现 O(1) 无装箱累加。`ImportScanBuffer` 在重入时使用独立计数器，避免内层扫描清空外层快照。替换机器、改变能力或配置时检查包装器和计划是否更新。

## 轮询与批量预测

| 观察结果 | 后续行为 |
|---|---|
| 连续转移成功 | `CooldownTracker.onSuccess` 安排下一 tick。普通档可用 `StockBudget` 重新计算批量间隔 |
| 成功后观察到空仓或满仓 | 100 tick 活跃学习期内，按最近三个有效间隔的中位数预测下一次检查，单次停顿不会直接成为长期周期；`onFail` 附带受限半程审计（最多 2 次指数退避，提前命中即收敛），避免预热抖动导致慢周期自确认锁死 |
| 长期空仓或拒收 | `onFail` 从 1 tick 起增加，普通档每次加 8、上限 80，快速档每次加 2、上限 20。达到上限后采用有界错峰：普通档按 79 tick 步进，快速档每 5 次冷探测插入一次 19 tick，在 ~1% 空探增幅内遍历全部 mod 20 相位 |
| ME 缺货或电力不足 | 导出 `unavailable` 清除容量和流速预测。断供时长不能作为目标消耗速度的样本 |

普通档按槽位观察物品导入，导出按资源键保留 `ExportTransferState`。`StockBudget` 用转移量除以经过的 tick 数，取相邻两次流速的较大值作为安全流速。下次访问间隔为 `clamp(floor(容量 / (2 × 安全流速)), 1, 80)`。首次观察、间隔达到 100 tick、转移受限或一次耗尽容量时，下一 tick 重新观察。

## 收发、背压和补货

- **主动导入**。`hasAutoImportWork` 检查精确过滤计划。排除已经配置为供给的资源。精确过滤可按类型取键，模糊或反向过滤保留动态判断。物品槽路径读取实际抽取量，其他存储走包装器。接管后进入持久缓冲。
- **导出**。`runExport` 按目标和类型取得 [InterfaceExportPlan](../../src/main/java/com/moakiee/ae2lt/blockentity/InterfaceExportPlan.java)。存在无限物品配置且有多个不同键时，重复键共用轮转顺序，组内保留槽序。共享输入槽依据消耗进度让位。实际写入少于从 ME 提取的数量时，差额进入主动缓冲。快速档唯一有界物品键的原生木桶导出通过 `flushBatchedBarrelExports` 跨目标合并 ME 提取、按精确能量单次扣费并每桶每 tick 仅触发一次 `setChanged()`；原生木桶导入亦通过 `scanDirectBarrelSlots` 单桶合并扣费与 `setChanged()`。
- **主动缓冲**。常规提交间隔 5 tick，初始切片 16,384 个键。有进展且存在未访问尾部时可连续提交，无拒收的续片可扩大。按资源类型累计，完整一轮拒收才锁定该类型 20 tick，有进展即可提前解除。检查吞吐时同时跟踪网络、目标和缓冲总量。
- **被动输入**。[BufferedInterfaceInput](../../src/main/java/com/moakiee/ae2lt/logic/interfaces/BufferedInterfaceInput.java) 最多容纳 1,024 个键，每种类型共享 `36 × 1024 × 每字节数量` 的空间。模拟不占空间，实际接管时扣能一次，按位置错开 5 tick 周期，每轮最多 128 个键。世界存档保存两种缓冲，拆机物品携带被动缓冲，内存卡复制配置。
- **合成补货**。[OverloadedInterfaceCrafting](../../src/main/java/com/moakiee/ae2lt/logic/interfaces/OverloadedInterfaceCrafting.java) 合并同键需求，扣除网络库存与在途数量。覆盖量为零时，取有限目标总量与无限槽启动量 `1024 × 每字节数量` 的较大值。失败重试间隔为 100 tick。

## 从现象定位调度状态

| 现象 | 首先核对 | 区分原因 |
|---|---|---|
| 定期产出始终取不到 | 记录 `cooldownUntil % 20` 与实际执行 tick | 若截止时间已错峰但访问仍在同一相位，继续查时间轮入队和网格调用间隔 |
| 导出缺货恢复后等待过长 | 分开记录 `rejected` 与 `unavailable` | 机器已满、ME 缺货、能源不足对下一轮预测的影响不同 |
| 网络恢复后只有部分目标工作 | 查看主动缓冲剩余键和 `importBackpressureWaiters` | 先核对该类型是否已解锁，再查等待目标是否回到到期列表 |
| 总吞吐正常但某种物料长期收不到 | 逐目标、逐键记录最近成功时间 | 分开检查共享槽让位和同键重复配置的顺序 |
