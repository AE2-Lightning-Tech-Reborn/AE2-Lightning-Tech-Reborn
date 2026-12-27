# 天枢样板迁移

[← 文档目录](../../README_zh_CN.md) · [迁移测试](../../../src/test/java/com/moakiee/ae2lt/logic/craft/migration/PatternMigrationTest.java)

Minecraft 1.21.1 / NeoForge。控制器侧栏的“升级样板仓”下面和端口样板管理界面均有“一键迁移样板”。两个入口查看同一控制器的任务与结果。悬停按钮显示扫描计数和未迁移原因，运行时点击“停止迁移”保留已完成的转移。

## 行为

- 移动同网已加载、活动来源的实体编码样板及样板磁盘内配方，仅接收 `IMolecularAssemblerSupportedPattern`。不迁移处理样板、闭环样板或解码失败的样板。
- 支持样板磁盘供应器（方块及部件）、批处理装配室和 ECO F 系列样板总线内的磁盘。每取出一张磁盘配方，按磁盘 API 规则从 ME 扣取一张空白样板；缺少空白样板时保留原配方，补充后可再次迁移。磁盘本身留在原设备中。目标拒收时原配方回滚至原磁盘行并退还空白样板，无法回滚时实体样板进入控制器恢复槽。
- 完整物品定义参与去重，忽略数量，保留组件及编码设置。同产物但不同编码设置的样板分别保留。
- 重复样板保持原编码状态，先送 ME 的已确认库存，余量送操作者背包。两处都满则留在源槽。目标满后继续回收重复样板。
- 初始 CPU 忙碌时拒绝启动；运行期间出现合成或已知设备待输出时等待，空闲后继续。关闭菜单继续；操作者离线、目标卸载、结构或网络变化时中止。
- 同一网络互斥；ECO 存在时共享其迁移锁。可选 API 不匹配的来源会跳过并计入未适配统计，ECO 锁本身不可用则拒绝启动。
- 扫描集合冻结在开始时的节点 epoch，新接入设备留到下一次迁移。查询具体机器类及节点，包括已经加载的跨维度节点，不加载新区块。

## 顺序与实现

1. EAE 装配矩阵、EAEP 普通/超级/终极矩阵的底层核心、ECO F 系列实体样板总线。
2. 其他天枢样板仓、原生分子装配器的专用样板槽和批处理装配室的磁盘。批处理装配室检查工作队列、元件缓冲和待返回产物，不能用表示接单容量的 `isBusy()` 代替。
3. 原生及继承 `PatternProviderLogicHost` 的方块/部件供应器；样板磁盘供应器读取实际磁盘，不读取其派生样板镜像。
4. 其他 `PatternContainer`：仅接受能确认原生实体库存且没有未知合成执行服务的来源，其他视图报告未适配。

同层按已有可靠缓存提示、维度、位置、部件面排序，以 32 槽轮询。首先分片检查各层设备的执行状态，不解码样板。发现当前优先层后即可处理其库存，不等待低优先层的库存扫描。EAEP 聚合视图以底层核心去重，只访问实际开放范围；ECO 使用 `getPatternSlotInventory()` 迁移实体样板，再通过磁盘 API 为同一库存建立独立且可回滚的磁盘行视图，不直接提取未知的合成终端视图。EAE 独立扩展装配器没有实体样板槽，仅检查执行状态。

磁盘适配通过可选反射调用 `PatternDiskApi.terminalView()`，沿用其单行 guard 的取出/恢复协议及空白样板记账。每次转移保留同一个 guard，不能用普通 `extractItem()` 加 `insertItem()` 代替：前者的拆分取出不保留恢复记录，后者是上传路径。磁盘行在任务期间固定，删除后的磁盘索引由磁盘 API 重排；不迁移供应器中可被重新生成的镜像副本。

`MatrixPatternMigration` 持有任务、目标完整仓库索引及结果；`PatternMigrationTransfer` 负责单实体托管、接收回执、原槽回滚。所有操作在服务端线程执行。请求校验菜单、容器编号、位置和访问有效性。样板目录通知按 owner 合并，物理写入与保存标记同步执行。

退款过滤作用于模拟和实际插入。AE2 挂载表记录库存的实际提供者，仅允许元件宿主和明确指向原版箱子、木桶、潜影盒的存储总线；未知提供者和其他落点使用背包兜底。过滤离开调用范围后立即解除。

原槽恢复失败时，未交付的实体保存在控制器恢复槽并终止任务。重新打开授权菜单优先送还，恢复槽未清空前禁止新任务；拆除控制器正常掉落。恢复槽写入 NBT；扫描进度及结果仅在内存中，重启后不续跑。没有跨模组、跨区块崩溃事务日志。

## 预算与验证

默认每网每 tick 2 ms 协作式预算，最多检查 256 槽、主动解码 64 张；服务器共享 4 ms，网络轮转授权。节点发现、目标索引、来源活动检查、转移和批次回调耗时都计入实际切片。第三方同步方法及原生供应器的完整目录刷新不能被安全抢占，可能超预算；状态快照记录 `lastSliceNanos` 和 `budgetHits`。

验证入口：

```powershell
.\gradlew.bat test --tests '*PatternMigrationTest' --console=plain
.\gradlew.bat -Pae2ltPatternMigrationTestsOnly=true runPatternMigrationGameTestServer --console=plain
.\gradlew.bat -Pae2ltPatternMigrationTestsOnly=true -Pae2ltPatternMigrationTestNamespaces=ae2lt_migration_disk runPatternMigrationGameTestServer --console=plain
.\gradlew.bat -Pae2ltPatternMigrationTestsOnly=true runPatternMigrationClient --console=plain
.\gradlew.bat test jar --console=plain
```

先运行服务端测试；客户端入口首次运行时仅复制服务端测试世界的 level.dat，创建独立的 `MigrationQA` 测试世界，不覆盖已有世界。测试代码与空结构模板属于 `jdb`，不进入正式 JAR。混网测试可通过 `-Pae2ltJdbProbeMods` 提供 EAEP、ECO、LDLib2 和磁盘模组 JAR。

磁盘回归重点检查相邻行连续迁移、原行删除、处理样板保留、重复样板回收、空白样板扣除与拒收回滚。ECO 的实体槽和磁盘行应分别验证。

十万槽压力场景含 99,998 张处理样板和两张合成样板。原生供应器重建完整目录时单次切片曾达到 0.5–1.83 秒。检查 `lastSliceNanos` 和 `budgetHits` 时，应把同步刷新计入切片耗时。
