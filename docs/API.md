# Addon API

[← Project home](../README.md) · [简体中文](API_zh_CN.md)

This guide targets **Minecraft 1.21.1 / NeoForge** on `main`. Compile against the full AE2LT and AE2 artifacts (for example, use `compileOnly` for AE2LT), and install the mod and its dependencies in your development runtime. There is no standalone API-only JAR. For older releases or other ports, check that the target JAR contains the API you intend to use.

Use `com.moakiee.ae2lt.api.*`. Avoid implementation packages and methods marked `@Internal`. The [root package contract][contract] lists the signatures, resource IDs, and serialized names frozen on release.

## Read or write lightning

On the server, query [`AE2LTCapabilities.LIGHTNING_ENERGY_BLOCK`][capabilities] for an [`ILightningEnergyHandler`][handler]. For example, to estimate whether a machine could supply 64 units of High Voltage Lightning:

```java
var storage = level.getCapability(AE2LTCapabilities.LIGHTNING_ENERGY_BLOCK, pos, side);
if (storage != null) {
    long available = storage.extract(LightningTier.HIGH_VOLTAGE, 64L, true);
    // A dry run: nothing has been removed or reserved.
}
```

- Pass `simulate = false` to move lightning. Account for the **amount returned** by `insert` or `extract`. `getStored` is a cached snapshot; `getCapacity` may return `Long.MAX_VALUE`.
- [`LightningTier`][tier] exposes `HIGH_VOLTAGE` and `EXTREME_HIGH_VOLTAGE`, serialized as `high_voltage` and `extreme_high_voltage` respectively.
- On `main`, [registrations][registration] cover the Lightning Collector, Lightning Simulation Room, Lightning Assembly Chamber, Overload Processing Factory, Mining Factory, and Tesla Coil. `LIGHTNING_ENERGY_ITEM` is a separate capability; do not assume AE2LT items provide it.
- If your own machine is an AE2 grid host, [`LightningApi.forHost`][lightning] supplies a handler. Use `LightningApi.keyOf` when you need the AE2 resource key instead.

## Observe collection or look up an ID

| Goal | API | When to use it |
| --- | --- | --- |
| Change or cancel a capture | [`LightningCollectedEvent`][before] | Posted on `NeoForge.EVENT_BUS` after the amount is rolled but before insertion. Call `setAmount` or cancel the event. |
| Record lightning actually stored | [`LightningCaptureCompletedEvent`][after] | Posted only after a successful insertion; not cancellable. Read `getInsertedAmount()`, not the requested amount. |
| Reference a public registration | [Block entity IDs][beids] and [recipe type IDs][recipeids] | Use the `AE2LTBlockEntityIds` and `AE2LTRecipeIds` constants instead of assembling identifiers by hand. |

## Join a wireless frequency

1. **Query.** On the server thread, use [`FrequencyApi`][freq]: `getBoundFrequencyId`, `getFrequencyInfo`, `getTransmitter`, and `isValidFrequency`. `FrequencyInfo`, `TransmitterInfo`, and `FrequencySecurity` describe frequency metadata; existence, permission, and an active connection are distinct.
2. **Make a machine a receiver.** Extend `AENetworkedBlockEntity`, implement [`FrequencyBindingHost`][host], and keep one `FrequencyApi.createBinding(this)` handle. Implement `getFrequencyBindingBlockEntity`, `getFrequencyBindingAccess`, `saveFrequencyBindingChanges`, and `markFrequencyBindingForUpdate`. Forward ready, removal/revival, server tick, save/load, and main-node state changes to [`FrequencyBindingAccess`][access]. See the [frequency package example][freqpkg] for wiring.
3. **Reuse the binding screen.** Implement [`FrequencyBindingMenuHost`][menu] on an AE2 menu opened with a `MenuHostLocator`, then call `FrequencyApi.openBindingScreen(menu)` from the client button. Let the server resolve the host from the open menu; direct binding setters are not player authorization checks.

## Other integration points

- Register [collector crystal behavior][collector] or a [workbench device][workbench] by item ID during common setup, before registries freeze.
- The [Large Overload Processing Factory Extension API][largefactory] (Chinese doc) lets addons and KubeJS register custom process cores, adapt external `RecipeType`s, and add process-bound recipes with FE and HV/EHV lightning costs.
- The [wireless pattern provider contracts][providers] support addon-owned providers. A [Tianshu synthesizer][synth] or [lightning batch provider][batch] accepts individual execution steps; the caller still owns the plan, UI, and task lifecycle.
- Submit batches on the server thread. Follow the receipt's retry rules for explicit zero acceptance. If the outcome is indeterminate, do not automatically resubmit or refund. See the respective interface for receipt and nonce semantics.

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
