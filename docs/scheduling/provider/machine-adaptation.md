# 供应器机器适配模式

> [优化入口](README.md) · [当前测试命令与结果](benchmarks.md)。下文列出适配开发时检查的依赖版本。

高级设置中的机器适配开关默认开启，同时控制 Mekanism 物品槽、流体罐、化学品罐保护和 Industrial Foregoing（工业先锋）的物品/流体回收保护。仅作用于 AUTO 周期回收和投料前回收。关闭后仍执行通用 AUTO 回收。正常投料、EJECT、原生 MEStorage 优先级及第三方 MachineAdapter 原接口保持原行为。

## 设置与兼容

- `MachineAdaptationEnabled` 随供应器保存。旧存档缺字段时开启，包括复用对象重读旧 NBT。
- 设置变更通知逻辑重排轮询，持久化并发送方块更新。服务端菜单 action 修改设置，`GuiSync(22012)` 同步界面，方块流也包含该字段。
- 记忆卡复制开/关。旧卡没有字段时按现有部分复制惯例保留目标值。
- 两个供应器访问同一目标且开关不同，包装缓存也按开关状态刷新，不能串用。
- Titanium 是 compileOnly 可选依赖。运行时只有同时装有 Industrial Foregoing 与 Titanium 才进入其适配类。不把依赖或 GameTest 打进发布 jar。

## 真实依赖调查

适配开发时检查过这些依赖的字节码。Minecraft 1.21.1、NeoForge 21.1.262、Industrial Foregoing `1.21-3.6.39`（Curse 文件 8370717）、Titanium `4.0.50`（8760562），Mekanism `1.21.1-10.7.19.85`，Thunderbolt `2.0.3-beta3`。测试另装 Mekanism Extras 和 More Machine 1.4.0（8659501），实际执行无限加压反应工厂案例。

Titanium `FluidTankComponent` 的 `Type` 是 GUI 大小，`Action` 才限制注入/抽取。默认 `BOTH`，并不代表产物。`MultiTankCapabilityHandler.drain` 逐罐寻找第一个可抽取罐。同种流体同时位于输入和产物罐时，可能先抽到输入。

以下组件说明了为什么要区分罐的用途。

- `DissolutionChamberTile` 的 `input_fluid` 未设置 Action，沿用 BOTH。`output_fluid` 明确 DRAIN。
- `LatexProcessingUnitTile` 的 `latex`、`water` 都沿用 BOTH。
- `EnchantmentApplicatorTile` 的工作用 essence 罐沿用 BOTH。
- `AnimalRancherTile` 的 `fluid_output` 也沿用 BOTH，但它确实是产物，必须单独允许。
- Titanium 物品组件也没有统一的“产物”枚举。例如矿物激光基座镜片槽允许抽取（默认侧面关闭，可在机器侧面配置中打开）。不能因为可抽取就视为产物。

## 流体边界

对 IF `ActiveTile` 的已知 Titanium 罐元数据，只允许 Action.DRAIN，以及核对过的动物饲养机 `fluid_output` BOTH 特例。FILL/NONE 和其他不明确的 BOTH 不参与 AUTO 回收。同种流体按罐身份选择，不按流体 key 过滤后再交给总罐抽取。

每次操作重新检查世界实际暴露的侧面能力。只有机器继承未经覆盖的 ActiveTile 流体入口、该能力恰好是 Titanium 标准 MultiTankCapabilityHandler，且与机器该面的原生 handler 是同一对象，才按已验证的组件语义访问产物罐。同时检查实时 FaceMode。缺失能力、不同的权限包装器或自定义实现会对该已识别机器的流体回收关闭访问。绝不改用无面能力，不使用 `drainForced`/`fillForced`。

没有 IF 命名空间、没有 ActiveTile/罐元数据的目标使用通用回收。无法识别用途的 BOTH 罐被保留在机器内，可通过关闭适配恢复通用回收。

## 物品边界

通过具体机器 ID 与核对过的组件名表识别产物。表见 `IndustrialForegoingOutputItemHandler`。常规机器只允许 `output` 组件，另允许污水堆肥机的 `fertilizer`、附魔分类机的 `noEnchanted`/`enchanted`、附魔提取机的两个明确产物组件。只含原料、种子、工作物品或充能物品的已识别机器没有允许的产物组件。

每次操作取当前侧面的 MultiInvCapabilityHandler，由其 `getFromSlot` 定位组件，再委托该实际能力执行操作。因此保留机器的插入/抽取谓词、侧面开关和即时槽位变化，补偿也不能写入输入/镜片槽。

**未列入表的机器保留通用物品回收。** 例如石料工厂 `material_stonework_factory` 的中间阶段可成为配置后的终点，不能只把 `inventoryFour` 当产物。已识别机器若换成无法识别组件的能力包装器，则其专项物品视图为空，避免绕过包装器权限。原生 MEStorage 或第三方专用适配器仍走原有权威接口，不由此包装重新解释。

## Mekanism 流体与化学品边界

Mekanism 的 `setupIOConfig(type, tank, side)` 会把同一个罐同时登记为 INPUT、OUTPUT 和 INPUT_OUTPUT。锇压缩机、冶金灌注机、压缩/灌注工厂的副化学品罐（即界面上的“额外”储罐）就是这样，罐本身也允许外部抽取。只有物品保护时，appmek 的化学品存储视图会在 AUTO 回收中把它抽空。

`MekanismOutputRoles` 要求产物罐登记在 OUTPUT/OUTPUT_1/OUTPUT_2 中，不在 EXTRA 中，且不在任何“禁止外部抽取”的 INPUT/INPUT_1/INPUT_2 中。`alwaysAllow` 的双向罐（回旋式气液转换机、化学品储罐方块）仍按原行为可回收。

- `MekanismOutputFluidHandler` 通过侧面能力 `IExtendedFluidHandler` 按罐下标抽取流体，跳过含有同种流体的输入罐。侧面缺少该能力时停止从这台机器回收流体。
- `MekanismOutputChemicalStorage` 无需在编译时依赖 appmek。它按 key 类型 `appmek:chemical` 与化学品注册名匹配，经 Mekanism 化学品面能力按罐下标抽取/补偿。

GameTest `adjacentReturnPreservesCompressorSecondaryChemical`、`wirelessReturnPreservesInfuserInfusionChemical` 验证副化学品保留，关闭适配后恢复通用回收。`provider-mekanism-return-test.init.gradle` 因此在运行时保留 Applied Mekanistics。

## 回收回归检查

用[机器适配测试脚本](https://github.com/AE2-Lightning-Tech-Reborn/AE2-Lightning-Tech-Reborn/blob/alpha/scripts/provider-machine-adaptation-test.init.gradle)运行[复现命令](benchmarks.md)。重点检查以下情况。

- 相邻和无线两条路径分别切换过滤与机器适配。同 tick 两台供应器的开关不同时，缓存按各自配置生效。
- 输入与产物同种、多个产物槽或同种罐、禁用侧面、切换组合 I/O 时，核对原料、辅助槽与产物数量。空闲检查可能已退避至 128 tick，切换后还需计入缓存入网时间。
- 满网、断电、接收端模拟成功但实际拒收时，先按合法路径退回机器。仍有剩余的产物进入可存档的待回网缓存。恢复供电或重载后核对总量，防止重复解锁。
- 关闭主动回收或切到 EJECT 后，检查机器库存没有被主动抽走。未知机器回退到通用能力时，侧面暴露的工作物料也可能被抽取。
