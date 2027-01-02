# AE2 Lightning Tech Reborn documentation

[← Project home](../README.md) · [简体中文](README_zh_CN.md)

## Players and modpack authors

- **Upgrading a world** — Read the [Pigmee Craft migration guide](migration/pigmee-craft.md) before opening an old world with Pigmee content.
- **In-game guide** — [Getting started](../src/main/resources/assets/ae2lt/ae2guide/getting-started.md) · [Arc processing](../src/main/resources/assets/ae2lt/ae2guide/arc-processing/getting-started.md) · [Large Overload Processing Factory](../src/main/resources/assets/ae2lt/ae2guide/machines/large-overload-factory.md) · [Tianshu Supercomputer](../src/main/resources/assets/ae2lt/ae2guide/tianshu/tianshu-index.md) · [Full guide](../src/main/resources/assets/ae2lt/ae2guide/index.md)
- **Version history** — The [changelog](../CHANGELOG.md) covers recent versions in Chinese.

## Addons and scripts

This branch targets Minecraft 1.21.1 on NeoForge.

| Task | Guide |
| --- | --- |
| Transfer lightning, handle capture events, bind wireless frequencies or submit batches | [Addon API](API.md) |
| Register process cores, import recipe types or add custom recipes with Java or KubeJS | [Large Overload Processing Factory API](api/large-factory.md) |

## Architecture and integrations

The implementation and performance notes below are in Chinese, with an English edition of the JEI compatibility guide.

| Area | Implementation and testing |
| --- | --- |
| Arc processing | [Discharger energy costs](architecture/arc/energy.md) · [Deflectors and path selection](architecture/arc/deflector.md) · [Block media tags](architecture/arc/media.md) · [Automatic factory orders](architecture/arc/automatic-factory.md) |
| Machines and multiblocks | [Large factory](architecture/machines/large-factory.md) · [Reaction Chamber reuse and derived processor recipes](architecture/machines/overload-factory-recipes.md) · [Projection and automatic construction](architecture/machines/preview-and-build.md) |
| Equipment and modules | [Equipment module consolidation](architecture/equipment/module-consolidation.md) |
| Tianshu terminals | [Workstations and Ctrl refill](architecture/tianshu/workstation.md) · [Upload aliases and undo](architecture/tianshu/upload-aliases.md) · [Pattern migration](architecture/tianshu/pattern-migration.md) |
| Tianshu crafting | [Input allocation](architecture/tianshu/input-allocation.md) · [Same-tick matrix returns](architecture/tianshu/matrix-returns.md) |
| Integrations | [JEI compatibility (English)](architecture/compat/jei-compatibility.md) · [JEI wireless supply](architecture/compat/jei-wireless-supply.md) · [MEST panels](architecture/compat/mest-tianshu.md) · [Tiangong and Apotheosis](architecture/compat/tiangong-apotheosis.md) |

## Scheduling and performance

| Module | Acceptance criteria | Commands and historical results |
| --- | --- | --- |
| [Overloaded ME Interface](scheduling/interface/README.md) | [Transfers, restocking and power](scheduling/interface/acceptance.md) | [Interface benchmarks](scheduling/interface/benchmarks.md) |
| [Overloaded Pattern Provider](scheduling/provider/README.md) | [Throughput, latency and fairness](scheduling/provider/acceptance.md) | [Provider benchmarks](scheduling/provider/benchmarks.md) |
| [Tianshu CPU](scheduling/tianshu/README.md) | [Scheduling and batch probing](scheduling/tianshu/acceptance-and-stress.md) | [Tianshu benchmarks](scheduling/tianshu/benchmarks.md) |
| [Wireless FE power](scheduling/wireless-fe/README.md) | [Dispatch rules and conservation](scheduling/wireless-fe/dispatch.md) | [Wireless FE benchmarks](scheduling/wireless-fe/benchmarks.md) |
