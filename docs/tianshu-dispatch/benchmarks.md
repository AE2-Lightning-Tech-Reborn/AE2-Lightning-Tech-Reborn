# 天枢 CPU 调度优化与自适应倍增实测基准日志

本文件按阶段持续沉淀基线对照、每阶段实测指标、以及阶段四持续深挖中的有效优化与回退记录。

- **环境**：Windows / Java 21.0.11 (Eclipse Adoptium) / Minecraft 1.21.1 / NeoForge 21.1.220 / Thunderbolt `2.0.4-experimental`
- **起点基线**：`docs-tianshu-dispatch-design` @ `65739eb1`（代码基线与 `f85f6d79` 等价）

---

## Phase 1 探测底层升级实测对照

### 验证命令
```powershell
.\gradlew.bat test "-Dae2lt.tianshu.acceptance=true" --tests "com.moakiee.ae2lt.logic.provider.*" --info
.\gradlew.bat adaptiveBatchStress -PproviderAcceptance=true --info
```

### 实测对照（`ProviderTargetProbingTest` + `AdaptiveBatchDispatchStressTest`）

| 测项 | 改造前基线 (`65739eb1`) | Phase 1 实测 | 验收门槛 (`-Dae2lt.tianshu.acceptance=true`) | 结果 |
|---|---:|---:|---|---|
| **满载目标**（多原料，容量 64，现剩 0） | `simulateCalls=8`, `modulate=0`, `remembered=1` | **`simulateCalls=2`**, `modulate=0`, **`remembered=128`** | `simulateCalls <= 2`, `remembered >= 64` | 通过（`SIMULATE` **-75.0%**，历史零抹杀） |
| **非 2 的幂次单原料：21 份槽（3/份进 64）** | `16/21` (`simulateCalls=6`) | **`21/21`** (**`simulateCalls=1`**) | `accepted == 21`, `sim == 1` | 通过（一步精确填满，**SIMULATE -83.3%**） |
| **非 2 的幂次单原料：100 份罐（1/份进 100）** | `64/100` (`simulateCalls=8`) | **`100/100`** (**`simulateCalls=1`**) | `accepted == 100`, `sim == 1` | 通过（一步精确填满，**SIMULATE -87.5%**） |
| **稳态 64 份（多原料，80t）** | `totalSim=410`, `extraSteadySim=225` | **`totalSim=178`**, **`extraSteadySim=2`** | `extraSteadySim <= 12` | 通过（多余探测 **-99.1%**，100% 吞吐） |
| **多原料共享单槽溢出止血** | `owned=64`, `overflowGold=64`, `remembered=32` | `owned=64`, `overflowGold=64`, **`remembered=1`** | `remembered == 1` + 守恒 | 通过（零丢失，强降回 `1` 并冷却 60t） |
| **极小缓冲区（128/份进 64 槽）** | `accepted=0`, `modulate=0`, `sim=1` | `accepted=0`, `modulate=0`, **`sim=1`**, **`partialUnderOne=true`** | `sim == 1`, `modulate == 0` | 通过（透出信号供原版单份兜底） |
| **全有或全无型容器（限 16）** | `accepted=16` | `accepted=16`, `sim=5`, `modulate=1` | 收敛到 `16` | 通过（1 份鉴别正确折半收敛） |
| **多原料非 2 的幂次 + 动态扩容重探** | 新增测项 | 100 稳态 2 次 `SIMULATE`，60t 后扩容至 200 自动恢复 | 精准跳跃与按期重探 | 通过 |
| **无线模式满载保护 + 水库尾巴加速** | 新增测项 | 满载保 `provenChunk=8`（2 次 `SIMULATE`），尾巴 `hint=5` 一步命中 21 | 无误退避、精准收敛 | 通过 |
| **`AdaptiveBatchDispatchStressTest`** (`-PproviderAcceptance=true`) | 全绿 | **全绿**（A–E、R、RC0–RC5、重置恢复全通过） | 零退化 | 通过 |
