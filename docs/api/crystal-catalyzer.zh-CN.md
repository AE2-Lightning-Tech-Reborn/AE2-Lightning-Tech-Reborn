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

成熟晶簇必须只掉落一种物品。每块母岩每轮基础产出 16 个，默认消耗 1,000 mB 水和 1 次高压闪电，`energyPerCycle` 为 `100000`。

## 覆盖与禁用

自动配方 ID 为 `ae2lt:crystal_catalyzer/<母岩命名空间>/<母岩路径>`。

* 用同 ID 的 `ae2lt:crystal_catalyzer` 配方修改消耗或指定晶簇。同 ID 文件即使加载条件不成立，也会阻止自动生成。
* 其他水晶模式配方已通过物品或物品标签指定该母岩时，系统跳过生成。
* 在 KubeJS 的 `ServerEvents.recipes` 中可用 `event.remove({ id: 'ae2lt:crystal_catalyzer/example/budding_pearl' })` 移除配方。
