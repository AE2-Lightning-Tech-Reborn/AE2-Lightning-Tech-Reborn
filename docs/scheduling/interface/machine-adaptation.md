# 过载 ME 接口机器适配与资源归属

[调度总览](README.md) · [收发规则](dispatch.md) · [回归标准](acceptance.md)

## 相邻扫描和指定面

[NormalInterfaceTargetPolicy](../../../src/main/java/com/moakiee/ae2lt/logic/interfaces/NormalInterfaceTargetPolicy.java) 先查交互面的网格节点。这个面没有节点时才继续检查其他面。盘驱正面能访问存储元件，接网面却可能在背面，只查正面会漏掉同网保护。

| 目标 | 自动相邻 | 扳手定向或无线绑定 |
|---|---|---|
| 普通箱子、储罐、普通同网机器 | 按目标面能力交互 | 只访问指定面 |
| 同网且注册 `IStorageProvider` 的设备 | 跳过，包括通过服务注册的第三方设备 | 按指定面能力交互 |
| 同网 ME 接口和样板供应器 | 跳过，防止自动循环搬运 | 按指定面能力交互 |
| 不同网格的设备 | 按当前网格归属和目标能力判断 | 只访问指定面 |

显式选择指定面后仍要遵守该面暴露的能力和插入、抽取权限。切换方向、拆分或合并网格时，以当前节点归属为准。[相邻目标测试](https://github.com/AE2-Lightning-Tech-Reborn/AE2-Lightning-Tech-Reborn/blob/alpha/src/jdb/java/com/moakiee/ae2lt/blockentity/OverloadedInterfaceWiredTargetGameTests.java) 包含盘驱正面、网格拆分、同网普通机器、存储服务、流体和无线绑定盘驱用例。

## 物品、流体与过滤

- 主动导入排除供给配置中的资源。精确过滤可预先按类型取键，模糊或反向过滤仍要在运行时匹配。所有候选都被排除时，已有缓冲仍需入网，其他导出任务继续运行。
- 物品有槽位能力时按实际槽位抽取。缓存键用于识别物品，数量从当前库存读取。普通档根据可见槽位容量估算补货间隔，输出专用槽不能计入可用输入容量。
- 流体和其他资源走对应的外部存储包装器。目标没有暴露可观察容量时，以实际接收量为依据。比较模拟与实际写入结果，实际少收的部分进入主动缓冲。
- 无限配置去掉该槽的目标量上限。实际供给仍受 ME 库存、目标容量和可用能源限制。多种物品共享一个输入槽时，按资源键核对让位和实际消耗。

对应回归见[过滤与收发测试](../../../src/jdb/java/com/moakiee/ae2lt/blockentity/OverloadedInterfaceIoGameTests.java)和[共享槽公平性测试](https://github.com/AE2-Lightning-Tech-Reborn/AE2-Lightning-Tech-Reborn/blob/alpha/src/jdb/java/com/moakiee/ae2lt/blockentity/OverloadedInterfaceExportFairnessGameTests.java)。

## 缓冲与拆机

| 来源 | 接管时点 | 满仓、保存和拆机 |
|---|---|---|
| 主动导入 | 从目标实际抽取后 | 拒收部分留在主动缓冲，世界存档保存。拆机通过 `addImportBufferDrops` 调用各资源键的 `addDrops` |
| 主动导出差额 | ME 已提取但目标未全部接收 | 差额归主动缓冲，按实际余量重试入网 |
| 机器弹出或管道推入 | 外部实际写入被动缓冲时扣能一次 | 拒收或部分接收时保留余额。拆机物品携带被动缓冲，重新放置后继续提交。内存卡只复制配置 |

[BufferedInterfaceInput](../../../src/main/java/com/moakiee/ae2lt/logic/interfaces/BufferedInterfaceInput.java) 最多保存 1,024 个键，每种资源类型合计 36 KiB，物品合计 294,912 个。模拟写入不占容量，提交入网期间拒绝重入。关闭主动收发、无线连接数降至零后仍能提交已接管的输入。GUI 手动存入直接走网络路径。回归见[被动输入测试](../../../src/jdb/java/com/moakiee/ae2lt/blockentity/OverloadedInterfacePassiveInputGameTests.java)。

## 感应卡与频道变化

FE 使用独立供电路径，主动收发跳过 FE 类型。相邻自动使用 Applied Flux 相邻供电，扳手定向由 `tickNormalEnergy` 解析指定面，无线由 [WirelessEnergyDistributor](../../../src/main/java/com/moakiee/ae2lt/logic/energy/WirelessEnergyDistributor.java) 处理绑定目标。

`tickEnergyTransfer` 与 `tickNormalEnergy` 均在解析和发送前校验感应卡、FE 键、网格引用与 `mainNode.isActive()`，确保缺频道时定向与无线路径均停止供电，恢复频道后重新供电。[频道恢复测试](https://github.com/AE2-Lightning-Tech-Reborn/AE2-Lightning-Tech-Reborn/blob/alpha/src/jdb/java/com/moakiee/ae2lt/debug/InterfaceEnergyRoutingGameTests.java) 覆盖撤销频道、恢复频道以及定向供电缓存的转向、机器替换、移卡和能力失效回归。

定向路径通过 [DirectedEnergyDispatcher](../../../src/main/java/com/moakiee/ae2lt/logic/energy/DirectedEnergyDispatcher.java) 复用带 `ICapabilityInvalidationListener` 的能力缓存，并在转向、目标变更或能力失效时重新解析；退避与守恒托管规则见[无线 FE 供电调度](../wireless-fe/README.md)。
