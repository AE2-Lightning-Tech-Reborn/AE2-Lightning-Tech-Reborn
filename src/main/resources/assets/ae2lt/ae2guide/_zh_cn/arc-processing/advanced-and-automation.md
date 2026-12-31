---
navigation:
  parent: arc-processing/arc-index.md
  title: 高阶设备与 AE2 兼容
  position: 40
  icon: ae2lt:breakdown_arc_electrode
item_ids:
  - ae2lt:arc_sensor
  - ae2lt:arc_stand
  - ae2lt:arc_breaker
  - ae2lt:breakdown_arc_electrode
  - ae2lt:instant_discharge_matrix
  - ae2lt:arc_deflector
---

# 红石控制与弧长反馈

## 读取弧长

<RecipeFor id="ae2lt:arc_sensor" />

将 <ItemLink id="ae2lt:arc_sensor" /> 放在弧路中的一格空气上。只要电弧穿过本体，六面就会输出整条弧的长度，最高为 15。同拍多弧取最长一条，未放电时输出 0。传感器和空气的冷格、阻力、余辉与耗能相同。

读数在本拍结算后更新。紧贴传感器的断弧器或偏转器会在下一拍响应。只想观察时，和控制块之间至少留一格。

## 辅助设备

四种设备分别消耗[有序、可编程或超维物质](../materials/matter.md)，可在首次放电前走晶格制料，也可由电弧成品制料。

| 设备 | 用途 |
| --- | --- |
| <ItemLink id="ae2lt:arc_breaker" /> | 通电截止本支路，断电等同空气 |
| <ItemLink id="ae2lt:instant_discharge_matrix" /> | 接入导电网后每块增加 48 峰值和 80 容量，回充不变 |
| <ItemLink id="ae2lt:breakdown_arc_electrode" /> | 仅自身发出的路径免冷格限制，点火仍为第 0 拍 |
| <ItemLink id="ae2lt:arc_deflector" /> | 无信号直行，有信号按镜面折转 90° |

<RecipeFor id="ae2lt:arc_breaker" />

后三种设备在闪电装配室制造。用分析仪右键偏转器切换六种镜面。转向与固定棱镜共用六次折射上限，侧撞仍会阻断。需要定时切换时，可接步进红石器或 AE2 红石 P2P。

## 单拉杆加工

在一台放电器上接入一块矩阵。沿 X 轴布置击穿电极、传感器、苍穹粗坯、偏转器、空气和近端负极。另两条普通正极支路沿 Y、Z 轴各走 12 格，只在工件处交叉。

先让 X 路直行，连续两拍读到 4 后，再给偏转器通电，改走一条 13 格长弧。此时 X 路有三格余辉，另两路各有一格，三路阻力都是 23，同拍消耗 37 点。成品留在原位时，下一拍传感器归零。

## 静极生雷

从冷态同时启动普通放电器，保持使能，靠材料相变、固定棱镜和余辉完成 T5。传感器可以接指示灯。中途改路、收补工件或使用增强设备会使本轮挑战失格，仍可正常加工。成型时，直接加工该粗坯的放电器放置者在线即可获得进度。

## AE2 自动化

细线缆、<ItemLink id="ae2:formation_plane" /> 和 <ItemLink id="ae2:annihilation_plane" /> 按空气透弧。自动化时让 T2 保持封路，等 T4 完成最后一次折射后再收料。用成品检测确认本轮完成。

## 电弧聚合支架

<ItemLink id="ae2lt:arc_stand" /> 手持物品右键放入一件，空手右键取回。管道可送入原料、抽取成品。只有本拍选中且已付费的弧路上的支架能供料。台面物品不改变弧路。
