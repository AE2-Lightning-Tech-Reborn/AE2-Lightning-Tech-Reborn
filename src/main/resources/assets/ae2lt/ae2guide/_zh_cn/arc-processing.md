---
navigation:
  parent: index.md
  title: 世界电弧加工
  position: 25
  icon: ae2lt:arc_discharger
item_ids:
  - ae2lt:arc_discharger
  - ae2lt:arc_conductor
  - ae2lt:arc_positive_electrode
  - ae2lt:arc_negative_electrode
  - ae2lt:arc_insulator
  - ae2lt:arc_prism
  - ae2lt:arc_high_resistance_lattice
  - ae2lt:arc_sequencer
  - ae2lt:arc_analyzer
  - ae2lt:programmable_arc_electrode
  - ae2lt:arc_deflector
  - ae2lt:instant_discharge_matrix
  - ae2lt:ionized_alloy_blank
  - ae2lt:ionized_alloy_block
  - ae2lt:phase_crystal_blank
  - ae2lt:phase_crystal_block
  - ae2lt:phase_core_blank
  - ae2lt:phase_core_block
  - ae2lt:resonant_blank
  - ae2lt:resonant_core_block
  - ae2lt:scorched_resonant_blank
  - ae2lt:celestial_blank
  - ae2lt:celestial_singularity_core_block
  - ae2lt:scorched_celestial_blank
---

# 世界电弧加工

<ItemGrid>
  <ItemIcon id="ae2lt:arc_discharger" />
  <ItemIcon id="ae2lt:arc_conductor" />
  <ItemIcon id="ae2lt:arc_positive_electrode" />
  <ItemIcon id="ae2lt:arc_negative_electrode" />
  <ItemIcon id="ae2lt:arc_insulator" />
  <ItemIcon id="ae2lt:arc_prism" />
  <ItemIcon id="ae2lt:arc_high_resistance_lattice" />
  <ItemIcon id="ae2lt:arc_sequencer" />
  <ItemIcon id="ae2lt:arc_analyzer" />
  <ItemIcon id="ae2lt:programmable_arc_electrode" />
  <ItemIcon id="ae2lt:arc_deflector" />
  <ItemIcon id="ae2lt:instant_discharge_matrix" />
</ItemGrid>

**世界电弧加工**把高压电弧直接摊开在 Minecraft 的三维空间里：没有黑箱多方块外壳，也没有机器进度条，材料只看在三维世界中真实经历的**高压电弧放电履历**，且成品会在**下一电弧刻**（默认每 `10 gt = 0.5 秒` 一拍）立刻改写电路的通断、电离场与折射光路。

## 一分钟看懂：三条物理定律

1. **击穿与拉弧**：冷电路点火最多跳过 **2 格冷空气**（`冷格 ≤ 2`）。上一刻被击中过的热空气（电离余辉）、<ItemLink id="ae2lt:phase_core_block" /> 自身及 6 邻格、以及 <ItemLink id="ae2lt:ionized_alloy_blank" /> 均**不算冷空气**。点着后进入持续拉弧态，可顺畅跳击任意长度的畅通支路。
2. **阻力选路 · 1 格 = 1 能**：每电弧刻优先选经过激活 <ItemLink id="ae2lt:arc_deflector" /> 的高优先路径（`priority = 1 > 0`），其次选**总阻力 `R` 最小**的路径（冷格 `2`、热/T1合金/T3核心 `1`、<ItemLink id="ae2lt:arc_high_resistance_lattice" /> `6`）。基础能耗一律 **1 格 = 1 能**（高阻晶格**不加**额外耗能；仅激活偏转器额外 `+4`）。等阻平局并列齐射，付不起整组能耗则全组熄弧。
3. **三档弧长 & 过载脉冲**：
   - **起弧短隙**：`1–2` 格
   - **温弧**：`4–8` 格
   - **高能长弧**：`≥12` 格
   - **过载脉冲**：点火后的 **第 1～4 电弧刻** 电弧加粗泛亮白芯（`⚡过载 X/4`），第 5 刻起回落为稳态细弧。

## 五档材料一图流

<ItemGrid>
  <ItemIcon id="ae2lt:ionized_alloy_blank" />
  <ItemIcon id="ae2lt:ionized_alloy_block" />
  <ItemIcon id="ae2lt:phase_crystal_blank" />
  <ItemIcon id="ae2lt:phase_crystal_block" />
  <ItemIcon id="ae2lt:phase_core_blank" />
  <ItemIcon id="ae2lt:phase_core_block" />
  <ItemIcon id="ae2lt:resonant_blank" />
  <ItemIcon id="ae2lt:resonant_core_block" />
  <ItemIcon id="ae2lt:scorched_resonant_blank" />
  <ItemIcon id="ae2lt:celestial_blank" />
  <ItemIcon id="ae2lt:celestial_singularity_core_block" />
  <ItemIcon id="ae2lt:scorched_celestial_blank" />
</ItemGrid>

| 档位 | 材料 | 成型条件 | 成品如何改写下一刻电路 |
| :---: | --- | --- | --- |
| **T1** | <ItemLink id="ae2lt:ionized_alloy_block" /> | 温弧及以上（`L ≥ 4`）；<ItemLink id="ae2lt:ionized_alloy_blank" /> `0` 冷格可零红石静态直烧 | **金属导体 + 低阻桥（`R = 1`）** — 原地焊通相邻断电电路 |
| **T2** | <ItemLink id="ae2lt:phase_crystal_block" /> | **过载脉冲（1～4 刻）** + 高能长弧（`L ≥ 12`） | **绝对绝缘体** — 自动封死当前支路，逼电弧跳向下一排 |
| **T3** | <ItemLink id="ae2lt:phase_core_block" /> | **正交双轴** 同刻高能长弧（`L ≥ 12`） | **永久电离触媒** — 自身与 6 邻格永久 `R = 1`、`0` 冷格 |
| **T4** | <ItemLink id="ae2lt:resonant_core_block" /> | 温弧（`4–8`）单轴预热 2 刻（保温 2 刻）→ 单轴长弧（`L ≥ 12`）锁相 | **相变折弧棱镜** — 沿锁相轴 90° 偏折（`X→/`、`Z→\`、`Y→X↗`） |
| **T5** | <ItemLink id="ae2lt:celestial_singularity_core_block" /> | 温弧（`4–8`）单轴预热 2 刻（保温 2 刻）→ **3D 三轴** 长弧锁相（同刻最快，亦可在保温窗内分步蓄轴集齐） | **奇点绝缘体** — 立体光学终极产物 |

> **失谐废块与 100% 退火复原**：未预热的 <ItemLink id="ae2lt:resonant_blank" /> 或 <ItemLink id="ae2lt:celestial_blank" /> 遭 `L ≥ 12` 长弧或多轴轰击会冷淬为永久绝缘的 <ItemLink id="ae2lt:scorched_resonant_blank" /> / <ItemLink id="ae2lt:scorched_celestial_blank" /> 卡停光路；挖下或由 <ItemLink id="ae2:annihilation_plane" /> 回收后，放进熔炉或高炉即可 **100% 退火还原为原粗坯**，零原料永久损失。

## 三套最小可抄生存蓝图

### 1. 零红石开荒直烧 & 合金焊闸
- 用 <ItemLink id="ae2lt:arc_conductor" /> 将 <ItemLink id="ae2lt:arc_discharger" /> 连至相距 **4 格**相对摆放的 <ItemLink id="ae2lt:arc_positive_electrode" /> 与 <ItemLink id="ae2lt:arc_negative_electrode" />。
- 在 4 格空隙里摆入 **至少 2 块 <ItemLink id="ae2lt:ionized_alloy_blank" />**（冷空气格数降至 `≤ 2`）。给放电器通电（或切换为**单次脉冲**模式按一下按钮）即可静态直烧出第一批 <ItemLink id="ae2lt:ionized_alloy_block" />！
- 把 T1 粗坯夹在电路 B 的断口处，烧成合金的下一刻便会自动焊通电路 B 合闸。

### 2. 三排高阻自绝缘 T2 晶体线
- 做一对 `2` 格起弧短隙，旁放粘性活塞 + <ItemLink id="ae2lt:arc_insulator" />，用 <ItemLink id="ae2lt:arc_sequencer" /> 在第 1 拍起封堵短隙。
- 并联 3 条 `L = 12` 支路放入 <ItemLink id="ae2lt:phase_crystal_blank" />，分别嵌入 `0 / 1 / 2` 块 <ItemLink id="ae2lt:arc_high_resistance_lattice" />（阻力 `24 / 28 / 32`，能耗全部只要 `12`！）。
- 第 0 拍短隙点火，第 1、2、3 拍过载脉冲依次烧穿三排，每烧出一块 <ItemLink id="ae2lt:phase_crystal_block" /> 自动绝缘跳排！

### 3. 三棱镜单弧自交 T3 相位核心
- 用 3 块 45° <ItemLink id="ae2lt:arc_prism" /> 折出 P 字回环，让同一道 `L ≥ 12` 电弧先沿 `X` 轴穿过 <ItemLink id="ae2lt:phase_core_blank" />，绕三块棱镜拐回后同刻沿 `Z` 轴正交穿过**同一个粗坯**，单路低峰值即可一次产出 <ItemLink id="ae2lt:phase_core_block" />！

## 生存工具与三大高阶设备

- <ItemLink id="ae2lt:arc_analyzer" />：零门槛入门必备工具。手持即在世界内叠全息光路与红色阻断点，右上角直接报差值（如 `L=11，还差 1 格达到高能长弧`）。右键放电器/导体单路锁定；潜行右键追加最多 4 路同看；潜行右键空气清空；右键 <ItemLink id="ae2lt:arc_prism" /> 直接切换朝向（电极则空手潜行右键旋转）。
- <ItemLink id="ae2lt:arc_sequencer" />：对齐全局电弧刻的紧凑节拍红石方块（2–16 拍周期 + 六面独立输出开关）。
- **AE2 面板透弧**：AE2 细线缆、<ItemLink id="ae2:formation_plane" /> 与 <ItemLink id="ae2:annihilation_plane" /> 均允许电弧穿透（按普通格 `R = 2` 计），解开 T5 六面光路贴面死锁。
- **三大重料高阶设备**（服从完全相同的三条物理定律，用海量材料换省心）：
  - <ItemLink id="ae2lt:programmable_arc_electrode" />：内置周期启闭发射端，省掉机械活塞占格，仍须导线连通、受短路保护且服从冷格 `≤ 2`。
  - <ItemLink id="ae2lt:instant_discharge_matrix" />：每台连通至正常放电器提供 `+48/t` 峰值上限与 `+80` 储能上限（不增加回充速率）。
  - <ItemLink id="ae2lt:arc_deflector" />：激活拍赋予经过路径最高路由优先级（`priority = 1`），每次经过额外消耗 `+4` 能量，无法绕过冷起弧。
