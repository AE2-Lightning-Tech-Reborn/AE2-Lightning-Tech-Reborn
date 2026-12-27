# 批量添加永久母岩配方

在数据包的 `data/ae2lt/tags/block/permanent_budding_blocks.json` 中添加不会退化的母岩或方块标签。执行 `/reload` 后，水晶催化器和大型过载处理工厂的水晶仓都能使用生成的配方。

```json
{
  "replace": false,
  "values": [
    { "id": "#example:permanent_geodes", "required": false },
    { "id": "example:budding_pearl", "required": false }
  ]
}
```

## 晶簇匹配

母岩须有对应的方块物品。系统按以下命名规则在同一命名空间查找成熟晶簇，找不到时跳过。

| 母岩 | 成熟晶簇 |
| --- | --- |
| `budding_pearl` 或 `pearl_budding` | `pearl_cluster` |
| `pearl_budding_rock` 或 `pearl_mother_rock` | `pearl_crystal_cluster` |

服务端在启动和重载数据包时，用无附魔钻石镐模拟采集一次成熟晶簇。合并相同物品的掉落，若无掉落或产物不唯一则禁用配方。随机掉落的结果保留到下次重载。每轮默认消耗 1,000 mB 水、1 次高压闪电和 100,000 FE。

| 母岩 | 单机最低周期 | 每块基础产量 | 闪电坍缩矩阵 |
| --- | --- | --- | --- |
| GeOre | 160 tick（8 秒） | 固定 4 个碎片 | 必需，不额外增产 |
| 其他永久母岩 | 40 tick（2 秒） | 采集数量 ×4 | 可选，安装后 ×8 |

## 自定义配方

* 在 `output` 中搭配 `harvestBlock` 使用 `count` 指定固定产量，或用 `harvestMultiplier` 指定采集倍率。两者只能选一个，都省略时固定产出 1 个。
* `requiresMatrix` 默认为 `false`。设为 `true` 后，矩阵只作为加工条件，保留并行。单机装有矩阵时优先选择满足条件的矩阵专属配方，取出矩阵会暂停该轮。
* `minProcessTicks` 指定单机最低加工刻数。省略时沿用模式下限，水晶模式为 20 tick，粉化模式为 40 tick。

大型过载处理工厂的水晶仓直接满足矩阵要求，按工厂原有的主动样板或被动批量规则结算，不受单机周期限制。

## 覆盖与禁用

自动配方 ID 为 `ae2lt:crystal_catalyzer/<母岩命名空间>/<母岩路径>`。

* 用同 ID 的 `ae2lt:crystal_catalyzer` 配方修改消耗或指定晶簇。同 ID 文件即使加载条件不成立，也会阻止自动生成。
* 其他水晶模式配方已通过物品或物品标签指定该母岩时，系统跳过生成。
* 在 KubeJS 的 `ServerEvents.recipes` 中可用 `event.remove({ id: 'ae2lt:crystal_catalyzer/example/budding_pearl' })` 移除配方。
