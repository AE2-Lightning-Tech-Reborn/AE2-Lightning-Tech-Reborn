# 电弧方块介质

[← 文档目录](../../README_zh_CN.md) · [大过载自动配方](automatic-factory.md) · [偏转器与选路](deflector.md)

在数据包 `data/ae2lt/tags/blocks/arc/` 下添加原生方块标签。例如 `conductor_bridge.json`：

```json
{"replace": false, "values": ["minecraft:purple_concrete", "example:arc_alloy"]}
```

将示例 ID 换成已注册的方块，执行 `/reload`。同目录下的文件名及效果：

| 文件 | 作用 |
| --- | --- |
| `conductor_bridge.json` | 像 T1 成品一样接通六面导电网络，透弧电阻 1，未电离时仍计一冷格。 |
| `ionizing_catalyst.json` | 像 T3 一样电离自身和六个面邻格，不接通导线。 |
| `insulator.json` | 只阻断经过本格的支路，玻璃等非实心方块也可用。 |
| `phase_prism.json` | 像 T4 一样折射，撞到镜面侧边时阻断。 |
| `cold_gap_exempt.json` | 仅对生效的主工件免计本格冷格，不减电阻、弧长或材料。 |

相变镜优先读取原生电弧 `prism_kind` 属性；普通柱形方块（如 `minecraft:purpur_pillar`）读取 `axis`，X、Z、Y 分别对应 `slash`、`backslash`、`xu`。加工成型时按 T4 的长弧锁轴规则写入可用属性；无上述属性固定为 `slash`（向东入射转北）。

内置设备与流体保留原规则。生效的 JSON 或脚本主工件优先于成品介质；普通方块的前四种标签应互斥，冲突时依次取绝缘、相变镜、触媒、导电桥。标签不作用于支架里的物品，也不是配方字段。正常成型从下一拍起改变弧路。
