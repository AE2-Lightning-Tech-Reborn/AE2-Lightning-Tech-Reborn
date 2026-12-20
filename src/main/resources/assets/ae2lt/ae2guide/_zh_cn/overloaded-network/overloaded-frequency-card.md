---
navigation:
  title: 过载频率卡
  icon: ae2lt:overloaded_frequency_card
  parent: overloaded-network/overloaded-network-index.md
item_ids:
  - ae2lt:overloaded_frequency_card
---

# 过载频率卡

<ItemImage id="ae2lt:overloaded_frequency_card" scale="2" float="left" />

手持卡片，**Shift + 右键高级无线过载控制器**绑定频率。右键空气可选择频率、设置放置时的自动连接。**Shift + 右键空气**清除绑定，保留手动模式和自动开关。

## 手动连接

手持卡片或装有卡片的无线终端，按住 **Shift** 滚动滚轮切换模式。物品提示显示当前模式。右键设备或对准设备按 <KeyBind id="key.ae2lt.toggle_frequency_card_link" /> 执行。

| 模式 | 作用范围 |
|---|---|
| **ME** | 切换设备、部件或线缆所在物理簇的 ME 连接 |
| **FE** | 只切换目标设备的无线供电 |
| **ME + FE**（默认） | 补齐设备支持的连接。全部接入后，再次操作会断开卡片可解除的连接 |

例如，机器已接入 ME，尚未供电。在 **ME + FE** 模式下右键只会补上 FE。要单独关闭供电，切到 **FE** 再右键。

## 放置时自动连接

在卡片界面分别开启 **ME 网络**和 **FE 供电**。手动模式不影响放置。关闭开关会保留已有连接。

同时携带多张卡时，ME 和 FE 各自从开启对应开关的卡中选取。优先顺序为主手、副手、饰品、快捷栏、背包、终端升级槽。同一优先级有多张候选卡时，仅跳过有冲突的那一项。手持目标卡可指定优先使用的频率。

<OptionalSection modId="ae2wtlib">
卡片装入兼容无线终端的升级槽后，可从终端侧栏打开卡片设置。
</OptionalSection>

<OptionalSection modId="curios">
将卡片放入 Curios 饰品槽，可使用连接快捷键和放置自动连接。
</OptionalSection>

<OptionalSection modId="appflux">
## 无线 FE 供电

在主网中储存 FE，即可跨维度供电。卡片优先检查点击面，再查其他面。自动连接会验证机器能否接收和储存 FE。若验证未通过，可切到 **FE** 手动连接。

**Ctrl + 右键**始终只切换批量供电。范围为已加载区块内通过面相邻的同类机器，最多 **8,192** 台。超限会取消操作，执行中断时保留已完成的变更。

ME 接口和样板供应器不能作为无线 FE 输入端。向相邻机器输出 FE 可使用感应卡，或使用同维度的[过载供电仪](overloaded-power-supply.md)。
</OptionalSection>

## ME 连接排查

* 确认卡片属于自己、可访问该频率，且高级无线过载控制器在线。控制器重新加载后，等待中的连接会自动恢复。
* 多方块需先成形并提供 ME 节点。控制器本身不能作为目标。
* 同频物理簇合并或拆分后会自动整理连接。不同频率的簇被线缆接通时，冲突连接会暂停。拆开线缆，或切到 **ME** 用对应频率的卡解除多余连接。
