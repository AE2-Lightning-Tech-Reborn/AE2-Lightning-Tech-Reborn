# AE2 Lightning Tech — Forge 1.20.1 Port

[中文文档](README_zh_CN.md)

An [Applied Energistics 2](https://github.com/AppliedEnergistics/Applied-Energistics-2) addon that introduces a lightning energy system, advanced machines, and overloaded network components.

> Requires AE2 and Thunderbolt Core Reborn · Minecraft 1.20.1 · Default build: Forge 47.3.10

This branch is the maintained Forge 1.20.1 GTL port, including a compatibility layer enabled when GTLCore is loaded. The primary project targets newer Minecraft and NeoForge versions; behavior changes are ported back where the 1.20.1 APIs support them.

## Features

- Two lightning-energy tiers: High Voltage and Extreme High Voltage.
- Lightning Collector, Atmospheric Ionizer and Tesla Coil energy production.
- Lightning Assembly Chamber, Lightning Simulation Room, Overload Processing Factory and Crystal Catalyzer processing chains.
- Overload crystal growth, decay and bulk-processing progression.
- High-throughput overloaded ME controllers, interfaces, pattern providers and cables.
- Wireless pattern routing, Tianshu supercomputer automation and configurable batch dispatch.
- Physical pattern migration into the Lightning Collapse Matrix, with duplicate patterns returned to ME storage or the player's inventory.
- Overloaded interface crafting deduplication and retry cooldown, with native wrench directions and protection for adjacent devices on the same network.
- Celestweave modular armor and the electromagnetic railgun system.

## Dependencies

| Mod | Requirement |
|-----|-------------|
| Minecraft 1.20.1 | Required |
| Forge 47.1.47+ | Declared runtime minimum |
| Applied Energistics 2 15.4.10+ | Required |
| Thunderbolt Core Reborn GTL 2.0.4 to `<2.1.0` | Required |
| JEI or EMI, Jade | Optional integration |
| AdvancedAE, ExtendedAE, Applied Flux, AE2WTLib | Optional integration |
| Mekanism, Curios, Flux Networks, Polymorph | Optional integration |

Optional integrations are isolated and are not required for normal startup.

The default build uses Forge 47.3.10; the declared runtime range remains `[47.1.47,)`. Useless Mod 20.2.4.10 requires Forge 47.3.10+ and LDLib `>=1.0.52.a,<1.0.53` when used with this addon. Use that dependency profile for this optional integration instead of the default GTL LDLib baseline.

The default build resolves [Thunderbolt Core Reborn GTL](diagnostics/core-upstream-20261213/README.md) from the Maven repository included here. Gradle verifies the JAR and POM for `com.moakiee.thunderbolt:thunderbolt-reborn-forge-1.20.1-gtl-upstream-20261213:2.0.4` against their SHA-256 hashes. No local Maven publication is required. For deployment, use the matching Core JAR on both sides. See the [tested versions and checksums](diagnostics/gtl-aggregate-20261218.md).

## Build

Run the build and tests from the repository root with Java 17.

```powershell
.\gradlew.bat jarJar reobfJarJar check
```

The default build's distributable artifact is `build/libs/ae2lt-forge-1.20.1-gtl-2.1.3-beta3.jar`.
The `-slim.jar` artifact is an intermediate development artifact and must not be distributed.

Update clients and servers together for GTL network protocol `17`.

## Public API

`com.moakiee.ae2lt.api.*` is the stable surface for addon authors. It includes lightning-energy capabilities and events, frozen block-entity and recipe IDs, and the server-authoritative wireless-frequency API. Forge event subscribers should use `MinecraftForge.EVENT_BUS`.

Everything outside `com.moakiee.ae2lt.api.*` is internal and may change between minor versions.

## License

- Source code: [GNU LGPL 3.0](LICENSE)
- Textures and visual assets: [CC BY-NC-SA 3.0](LICENSE_ASSETS.md)
- Adapted or bundled code: [Third-party notices](THIRD_PARTY_NOTICES.md)

Developed by **MOAKIEE**, **CystrySU**, **gjmhmm8**, **_leng**, **TedXenon**, and **MHanHanBing**.
