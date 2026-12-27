# 批量添加永久母岩配方

在数据包的 `data/ae2lt/tags/blocks/permanent_budding_blocks.json` 中添加不会退化的母岩或方块标签。执行 `/reload` 后，水晶催化器和大型过载处理工厂的水晶仓都能使用生成的配方。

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

服务端启动或重载数据包时，用无附魔钻石镐模拟采集一次成熟晶簇。结果保留到下次重载。无掉落或掉落多种物品时，配方禁用。

## 自定义配方

* 在 `output` 中用 `harvestBlock` 指定晶簇。用 `count` 指定固定产量，或用 `harvestMultiplier` 指定掉落倍率。两者都省略时产出 1 个。
* `requiresMatrix` 默认为 `false`。设为 `true` 时，装有矩阵的催化器优先匹配该配方，矩阵不增产。
* `minProcessTicks` 指定单机最短周期，水晶模式默认 20 tick，粉化模式默认 40 tick。

大型过载处理工厂的水晶仓自动满足矩阵要求，不受单机周期限制。

## 覆盖与禁用

自动配方 ID 为 `ae2lt:crystal_catalyzer/<母岩命名空间>/<母岩路径>`。

* 用同 ID 的 `ae2lt:crystal_catalyzer` 配方修改消耗或指定晶簇。同 ID 文件即使加载条件不成立，也会阻止自动生成。
* 其他水晶模式配方已通过物品或物品标签指定该母岩时，系统跳过生成。
* 在 KubeJS 的 `ServerEvents.recipes` 中可用 `event.remove({ id: 'ae2lt:crystal_catalyzer/example/budding_pearl' })` 移除配方。
