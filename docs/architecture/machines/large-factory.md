# 大型过载处理工厂

[← 文档目录](../../README_zh_CN.md) · [工厂扩展 API](../../api/large-factory.zh-CN.md) · [反应仓配方复用](overload-factory-recipes.md)

大型过载处理工厂是固定 `3×3×3`、支持四个水平朝向的多方块瞬时批量加工设备，复用既有批量派发接口与 `DeferredCraftingProvider` 延迟回传协议。

## 结构与生命周期

- **结构布局**：正面中心为控制器，正后方为中央处理核心（T1–T4 或天然星舰苍穹转换核心），周围由 12 个约束框架与 4 个固定外壳围合，整个背面 `3×3`（9 格）自由安装功能仓室或外壳。
- **成型要求**：普通模式至少需要 1 个加工仓（样板仓 / 扩展样板仓 / 水晶仓），最多 1 个工艺核心仓；苍穹专用模式围绕末地星舰天然苍穹转换核心原地成型，至少需要 1 个样板仓（工艺核心仓与水晶仓不生效），且成型前核心内库存与任务必须为空。
- **归属与失效门禁**：结构成员独占归属，扫描不加载未知区块。控制器、框架、外壳、仓室与苍穹核心通过方块原生生命周期回调（`onPlace` / `onRemove` / `neighborChanged`）与 `BlockEvent.BreakEvent` 同步撤销执行门禁。
- **跨区块卸载与视觉自愈**：控制器区分区块卸载与真实拆除；卸载时不对正在卸载或未加载区块写块，改为在 `LargeFactoryWorld` 登记延迟视觉清理，待对应区块重新加载后确认无归属再复位 `FORMED=false`。相邻重叠待成型工厂在占位工厂解体后自动唤醒重扫。
- **预览、投影与自动搭建**：接入共享多方块基础设施（见 [投影与自动搭建](preview-and-build.md)），支持结构预览、世界投影、聊天诊断 + 12 秒穿墙高亮及背包自动补齐框架与外壳。

## 核心档位、仓室与配置

配置位于 `AE2LTCommonConfig` 的 `largeOverloadFactory` 段，FE 容量与成本倍率可调；`operationsPerTick = 0` 表示无每 tick 源操作数上限（仍受单笔数量范围、FE、闪电及服务器工作预算约束）。

| 处理核心 | 每 tick 源操作上限 | 外部 FE 缓冲 |
| --- | ---: | ---: |
| T1 | 1,024 | 167,772,160 |
| T2 | 16,384 | 671,088,640 |
| T3 | 262,144 | 2,684,354,560 |
| T4 | 无限 (`0`) | 10,737,418,240 |
| 苍穹转换核心（专用） | 1,024 | 0（不消耗加工 FE） |

- **仓室规格**：普通样板仓（36 槽，1 频道）、扩展样板仓（144 槽 / 4 页，1 频道）、水晶仓（36 槽，1 频道）、工艺核心仓（36 槽，0 频道）、能源输入仓（0 频道，无输入速率上限）。加工仓仅从背面朝外一侧连接 ME 网络且互不桥接，各仓可独立选择「按单加工」或「被动生产」，并支持在条目视图中逐项启停。
- **能量与闪电计费**：
  - 普通模式默认消耗源配方总 FE 的 2 倍，无单 tick 功率上限，但须足额支付；默认优先使用整机外部 FE 缓冲，不足时由对应仓室所在 ME 网络补足，可切换为「仅外部 FE」。
  - NeoECO、Crystal Science 与 ExtendedAE 原生 AE 配方按各原机换算规则折算为 FE。
  - 普通模式按源配方的闪电类型和数量计费，未指定消耗时每次收取 1 高压闪电；苍穹模式每次消耗 1 极高压闪电。内置单向 `4 HV → 1 EHV` 替代与混合支付（不可反向替代）。
  - 倍增样板按实际对应的源操作次数计费。

## 配方目录、工艺核心与合成状态

- **基础目录**：普通 T1–T4 工厂无需工艺核心即可运行过载处理工厂及 AdvancedAE 兼容反应仓配方；苍穹模式仅接受苍穹转换配方。
- **工艺核心**按配方类型授权，保留源配方 ID。闪电模拟、闪电装配和水晶催化由本体提供。NeoECO 的集成工作站、AE2 Crystal Science 的晶体聚合与晶体粉碎、ExtendedAE 的水晶装配各自在加载对应模组时注册。附属也可通过工厂 API添加工艺。
- **样板与水晶仓匹配**：普通样板按完整原料、组件、流体与全部产物校验工艺候选与回退，权限或配方重载后自动清旧绑定并重索引；水晶仓根据常驻催化材料生成虚拟样板（不消耗催化材料，流体仍须供应，重载或移动催化材料后可保持既有订单延续）。
- **部件配方**见[配方目录](../../../src/main/resources/data/ae2lt/recipe)。[LargeFactoryRecipeContractTest](../../../src/test/java/com/moakiee/ae2lt/recipe/LargeFactoryRecipeContractTest.java) 校验处理核心的材料与能耗，以及联动工艺核心的模组加载条件。

## 执行语义、账本归属与工作预算

- **权威账本与防刷守恒**：每个加工仓与控制器在独立 `SavedData`（`LargeFactoryLedger`）中维护资源账户；方块与恢复胶囊仅存账户 ID，不携带第二份可花费资源。执行时先校验权限、结构归属与催化条件，取得真实扣费回执后再提交归属与回传产物。
- **交付与恢复**：主动模式接入 `DeferredCraftingProvider`（天枢/时间轮可直连后续步骤，常规 CPU 经原网络回流）；待回流资源绑定原 ME 节点持久锚点，断网、换网或拆除带资源仓室/带电控制器时可通过恢复胶囊显式导出并在目标联网加工仓赎回。
- **被动调度与服务器预算**：每轮调度最多访问每个被动仓 4 次，全部无产出后退避 100 tick；所有工厂共享全服每物理 tick 工作预算，超载时按活跃竞争工厂轮转防饥饿：

| 每物理 tick 工作类型 | 单工厂上限 | 全服务器上限 |
| --- | ---: | ---: |
| 加工派发 | 64 | 512 |
| 配方候选匹配 | 64 | 512 |
| 网络模拟 / 提取 / 回流 / 能量调用 | 256 | 4,096 |
| 结构扫描片（每片最多 32 格） | 1 | 16 |
| 样板解码 | 4 | 128 |
| 自动建造放置 | 16 | 1,024 |

## 整机模型、界面与渲染

- **整机静态烘焙**：成型态由控制器通过 `neoforge:composite` 静态烘焙三态模型（`factory_off` 断网、`factory_standby` 联网待机、`factory_on` 工作中），其余成员隐藏单块模型，无自定义 `BlockEntityRenderer`。
- **联网待机与工作动画**：任一加工仓 AE2 节点在线且有频道时点亮正面横屏；加工时 `flux_active.png.mcmeta` 驱动晶核、导管与仪表 16 帧（2 tick/帧）动画，连续 40 tick 无新加工恢复静态待机。
- **界面与权限**：控制器与仓室使用专属 AE2 风格静态 GUI 贴图（`large_overload_controller.png` / `large_overload_hatch.png`）；菜单打开、按钮写操作、自动搭建与恢复胶囊赎回统一校验旁观者与 `PlayerWorldActions` 领地权限。

## 测试入口

- 单元测试：`./gradlew test --tests 'com.moakiee.ae2lt.machine.largeoverload.*' --tests 'com.moakiee.ae2lt.recipe.LargeFactoryRecipeContractTest' --tests 'com.moakiee.ae2lt.logic.multiblock.*'`
- 服务端 GameTest：`./gradlew runLargeFactoryGameTestServer -Pae2ltLargeFactoryTestsOnly=true`
- 客户端实机探针：`./gradlew runLargeFactoryClient -Pae2ltLargeFactoryTestsOnly=true`、`./gradlew runSharedMultiblockClient`
