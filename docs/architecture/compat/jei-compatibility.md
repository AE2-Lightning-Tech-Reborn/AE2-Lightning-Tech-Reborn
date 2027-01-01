# JEI compatibility on Minecraft 1.21.1

[← Documentation](../../README.md) · [简体中文](jei-compatibility.zh-CN.md)

## Recipe transfer

[`TianshuPatternTransferHandler`][handler] wraps the universal handlers registered for wired and wireless Tianshu terminals. It captures recipe metadata, discovers closed loops, handles alias selection and encodes patterns after a successful Alt transfer.

JEI versions before 19.52 use the legacy transfer path. [`JeiTransferContextBridge`][bridge] resolves `IRecipeTransferContext` lazily so older clients can load. A partial refill overrides the requested slots and maximum amount while forwarding the original transfer ID, callback and other context methods. [Wireless supply](jei-wireless-supply.md) wraps the active handler, including handlers registered by other mods. Only the hook for the installed transfer path runs.

## Rendering and input hooks

- [Transfer button][button] — Static `@WrapOperation` handlers wrap calls in `onPress(IJeiUserInput)` and `transferRecipe(boolean, boolean)`. They scope the displayed category with `try/finally` so nested transfers and exceptions restore the previous metadata. JEI 19.70.0.464 reuses local slot 0 for a boolean in `onPress`. An instance callback at that return would emit an invalid `aload_0`.
- [Stack count][count] — Since JEI 19.71, custom slot renderers also receive item decorations. For `LargeStackJeiItemRenderer`, only JEI's `ItemStackDecorator` sees a single-item copy. Other decorators and recipe transfer retain the full count.
- [Multiblock layout][layout] — The hook adjusts only LT structure recipes at method entry. Two explicit descriptors cover the legacy height and padding arguments and the newer `ImmutableSize2i` parameter.

## Client regression

Prepare a disposable world in `build/jei-compat-client/saves/JeiQA` and complete first-launch setup in that game directory. Run from the repository root with Java 21.

```sh
./gradlew --no-configuration-cache \
  -I scripts/jei-compatibility-client-test.init.gradle \
  -PjeiCompatJar=/path/to/jei.jar runClient
```

Select a compatible NeoForge version with `-Pneo_version=<version>`. If the JEI build requires Mezz Config, add `-Pae2ltJdbProbeMods=/path/to/mezz_config.jar`.

Use these combinations to cover both transfer APIs and the change to item decorations in JEI 19.71.

| JEI | NeoForge | Mezz Config |
| --- | --- | --- |
| 19.27.0.336 | 21.1.220 | Not required |
| 19.70.0.469 and 19.76.1.484 | 21.1.262 | 0.7.4 |
| 19.76.1.484 | 21.1.268 | 0.7.1 |

The [probe][probe] draws four slots and reads the expected counts from recipes loaded by JEI. With the current default [Crystal Catalyzer recipe][catalyzer], a Flawless Budding Overload Crystal yields 16 Overload Crystals. The probe also checks the covered dense cable input and [Overloaded Cable][assembly] output in Lightning Assembly, and the Overload Singularity input for the [Perfect Electro Chime Crystal][recipe]. The last input must exceed one stack. Each icon must render once at the recipe count, without a second vanilla count. The displayed and transfer stacks must retain their full counts.

The probe also checks category browsing, simulated and real transfers, metadata cleanup, return to the terminal and the server's input and output slots. Results appear in `build/jei-compat-client/jei-compatibility-probe.txt`.

[handler]: ../../../src/main/java/com/moakiee/ae2lt/integration/jei/TianshuPatternTransferHandler.java
[bridge]: ../../../src/main/java/com/moakiee/ae2lt/client/compat/JeiTransferContextBridge.java
[button]: ../../../src/main/java/com/moakiee/ae2lt/mixin/recipeviewer/jei/JeiRecipeTransferButtonControllerMixin.java
[count]: ../../../src/main/java/com/moakiee/ae2lt/mixin/recipeviewer/jei/JeiItemCountMixin.java
[layout]: ../../../src/main/java/com/moakiee/ae2lt/mixin/recipeviewer/jei/JeiMultiblockLayoutMixin.java
[probe]: ../../../src/jdb/java/com/moakiee/ae2lt/debug/JeiCompatibilityClientProbe.java
[catalyzer]: ../../../src/main/resources/data/ae2lt/recipe/crystal_catalyzer/flawless_budding_overload_crystal.json
[assembly]: ../../../src/main/resources/data/ae2lt/recipe/lightning_assembly/overloaded_cable.json
[recipe]: ../../../src/main/resources/data/ae2lt/recipe/lightning_simulation/perfect_electro_chime_crystal.json
