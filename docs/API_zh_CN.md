# 附属模组开发 API

[← 返回项目首页](../README_zh_CN.md) · [English](API.md)

本文针对 **Minecraft 1.21.1 / NeoForge** 的 `main` 分支。编译时依赖完整的 AE2LT 和 AE2 构件（例如将 AE2LT 声明为 `compileOnly`），开发运行环境则需安装模组及其前置。没有可独立使用的 API-only JAR；面向旧发布版或其他移植版时，请先检查目标 JAR 是否包含你要调用的接口。

对接入口在 `com.moakiee.ae2lt.api.*`。不要依赖实现包或标为 `@Internal` 的方法。[根包契约][contract]列出了发布时冻结的签名、资源 ID 和序列化名称。

## 读写闪电

在服务端，通过 [`AE2LTCapabilities.LIGHTNING_ENERGY_BLOCK`][capabilities] 向方块查询 [`ILightningEnergyHandler`][handler]。例如要估算当前能否取出 64 单位高压闪电：

```java
var storage = level.getCapability(AE2LTCapabilities.LIGHTNING_ENERGY_BLOCK, pos, side);
if (storage != null) {
    long available = storage.extract(LightningTier.HIGH_VOLTAGE, 64L, true);
    // 仅模拟，没有扣除闪电，也没有预留这笔库存。
}
```

- 真实读写使用 `simulate = false`，按 `insert` / `extract` **实际返回的数量**记账。`getStored` 是缓存快照，`getCapacity` 可能返回 `Long.MAX_VALUE`。
- [`LightningTier`][tier] 的两档是 `HIGH_VOLTAGE` 和 `EXTREME_HIGH_VOLTAGE`；持久化名称分别为 `high_voltage` 和 `extreme_high_voltage`。
- `main` 的[注册位置][registration]涵盖闪电收集器、闪电模拟室、闪电装配室、过载处理工厂、挖掘工厂和特斯拉线圈。物品侧的 `LIGHTNING_ENERGY_ITEM` 是独立能力；不要假定本模组物品都提供它。
- 如果附属设备本身有 AE2 网络节点，可用 [`LightningApi.forHost`][lightning] 获取处理器，或用 `LightningApi.keyOf` 取得对应的 AE2 资源键。

## 监听收集与引用固定 ID

| 目的 | 入口 | 语义 |
| --- | --- | --- |
| 更改或取消收集 | [`LightningCollectedEvent`][before] | 在 `NeoForge.EVENT_BUS` 上发出：已抽取数量，但尚未写入网络。用 `setAmount` 调整或取消事件。 |
| 统计实际入网量 | [`LightningCaptureCompletedEvent`][after] | 仅在成功写入后发出，不可取消；读取 `getInsertedAmount()`，不要把请求量当成入网量。 |
| 引用已公开的注册 ID | [方块实体 ID][beids]、[配方类型 ID][recipeids] | 直接使用 `AE2LTBlockEntityIds` / `AE2LTRecipeIds` 的常量，无需手拼字符串。 |

## 接入无线频率

1. **查询。** 在服务端线程通过 [`FrequencyApi`][freq] 调用 `getBoundFrequencyId`、`getFrequencyInfo`、`getTransmitter` 或 `isValidFrequency`。`FrequencyInfo`、`TransmitterInfo` 和 `FrequencySecurity` 描述频率元数据；频率存在不等于拥有访问权限，也不等于设备已连接。
2. **把机器作为接收端。** 让继承 `AENetworkedBlockEntity` 的方块实体实现 [`FrequencyBindingHost`][host]，持有唯一的 `FrequencyApi.createBinding(this)` 句柄。实现 `getFrequencyBindingBlockEntity`、`getFrequencyBindingAccess`、`saveFrequencyBindingChanges`、`markFrequencyBindingForUpdate` 四个访问器；将就绪、移除/恢复、服务端 tick、保存/加载和主节点状态变更转发给 [`FrequencyBindingAccess`][access]。完整接线示例见[频率包说明][freqpkg]。
3. **复用绑定界面。** 菜单实现 [`FrequencyBindingMenuHost`][menu]，按 AE2 的 `MenuHostLocator` 打开菜单，再由客户端按钮调用 `FrequencyApi.openBindingScreen(menu)`。让服务端从当前菜单定位宿主，不要把直接设置频率的接口当作玩家权限检查。

## 其他接入点

- [集雷器晶体行为][collector]和[设备工作台][workbench]都按物品 ID 注册，在 common setup 阶段、注册冻结前完成。
- [大型过载处理工厂扩展 API][largefactory]支持其他模组与 KubeJS 注册自定义工艺核心、整类读取外部 `RecipeType` 以及添加带 FE 与高压／极高压闪电消耗的工艺独有配方。
- [无线样板供应器接口][providers]用于附属自己的供应器；[天枢合成器][synth]与[闪电批处理供应器][batch]用于提交独立的执行步骤，不接管调用方的计划、界面或任务生命周期。
- 批量提交应在服务端线程运行。明确拒绝且未接收时，按返回的重试条件处理；调用结果不确定时，不要自动重投或退款。具体的回执与 nonce 约束见上述接口。

[contract]: https://github.com/AE2-Lightning-Tech-Reborn/AE2-Lightning-Tech-Reborn/blob/main/src/main/java/com/moakiee/ae2lt/api/package-info.java
[capabilities]: https://github.com/AE2-Lightning-Tech-Reborn/AE2-Lightning-Tech-Reborn/blob/main/src/main/java/com/moakiee/ae2lt/api/AE2LTCapabilities.java
[handler]: https://github.com/AE2-Lightning-Tech-Reborn/AE2-Lightning-Tech-Reborn/blob/main/src/main/java/com/moakiee/ae2lt/api/lightning/ILightningEnergyHandler.java
[tier]: https://github.com/AE2-Lightning-Tech-Reborn/AE2-Lightning-Tech-Reborn/blob/main/src/main/java/com/moakiee/ae2lt/api/lightning/LightningTier.java
[registration]: https://github.com/AE2-Lightning-Tech-Reborn/AE2-Lightning-Tech-Reborn/blob/main/src/main/java/com/moakiee/ae2lt/AE2LightningTech.java
[lightning]: https://github.com/AE2-Lightning-Tech-Reborn/AE2-Lightning-Tech-Reborn/blob/main/src/main/java/com/moakiee/ae2lt/api/lightning/LightningApi.java
[before]: https://github.com/AE2-Lightning-Tech-Reborn/AE2-Lightning-Tech-Reborn/blob/main/src/main/java/com/moakiee/ae2lt/api/event/LightningCollectedEvent.java
[after]: https://github.com/AE2-Lightning-Tech-Reborn/AE2-Lightning-Tech-Reborn/blob/main/src/main/java/com/moakiee/ae2lt/api/event/LightningCaptureCompletedEvent.java
[beids]: https://github.com/AE2-Lightning-Tech-Reborn/AE2-Lightning-Tech-Reborn/blob/main/src/main/java/com/moakiee/ae2lt/api/ids/AE2LTBlockEntityIds.java
[recipeids]: https://github.com/AE2-Lightning-Tech-Reborn/AE2-Lightning-Tech-Reborn/blob/main/src/main/java/com/moakiee/ae2lt/api/ids/AE2LTRecipeIds.java
[freq]: https://github.com/AE2-Lightning-Tech-Reborn/AE2-Lightning-Tech-Reborn/blob/main/src/main/java/com/moakiee/ae2lt/api/frequency/FrequencyApi.java
[host]: https://github.com/AE2-Lightning-Tech-Reborn/AE2-Lightning-Tech-Reborn/blob/main/src/main/java/com/moakiee/ae2lt/api/frequency/FrequencyBindingHost.java
[access]: https://github.com/AE2-Lightning-Tech-Reborn/AE2-Lightning-Tech-Reborn/blob/main/src/main/java/com/moakiee/ae2lt/api/frequency/FrequencyBindingAccess.java
[freqpkg]: https://github.com/AE2-Lightning-Tech-Reborn/AE2-Lightning-Tech-Reborn/blob/main/src/main/java/com/moakiee/ae2lt/api/frequency/package-info.java
[menu]: https://github.com/AE2-Lightning-Tech-Reborn/AE2-Lightning-Tech-Reborn/blob/main/src/main/java/com/moakiee/ae2lt/api/frequency/FrequencyBindingMenuHost.java
[collector]: https://github.com/AE2-Lightning-Tech-Reborn/AE2-Lightning-Tech-Reborn/blob/main/src/main/java/com/moakiee/ae2lt/api/lightning/collector/CollectorCrystalApi.java
[workbench]: https://github.com/AE2-Lightning-Tech-Reborn/AE2-Lightning-Tech-Reborn/blob/main/src/main/java/com/moakiee/ae2lt/api/device/DeviceWorkbenchApi.java
[largefactory]: api/large-factory.zh-CN.md
[providers]: https://github.com/AE2-Lightning-Tech-Reborn/AE2-Lightning-Tech-Reborn/blob/main/src/main/java/com/moakiee/ae2lt/api/patternprovider/package-info.java
[synth]: https://github.com/AE2-Lightning-Tech-Reborn/AE2-Lightning-Tech-Reborn/blob/main/src/main/java/com/moakiee/ae2lt/api/tianshu/synthesis/TianshuSynthesizer.java
[batch]: https://github.com/AE2-Lightning-Tech-Reborn/AE2-Lightning-Tech-Reborn/blob/main/src/main/java/com/moakiee/ae2lt/api/lightning/batch/LightningBatchProvider.java
