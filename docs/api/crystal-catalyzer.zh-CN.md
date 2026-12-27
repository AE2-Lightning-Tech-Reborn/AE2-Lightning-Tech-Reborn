# 批量接入水晶催化器

LT 在服务端加载配方时为永久母岩生成水晶模式配方。水晶催化器和大型过载处理工厂的水晶仓共用这些配方。修改数据包后执行 `/reload` 即可。

## 内置支持范围

LT 按清单接入母岩。继承原版紫水晶类、名称带有 `budding` 或加入通用母岩标签，都不会单独触发注册。

| 来源 | 接入范围 |
| --- | --- |
| 原版、AE2、LT | 紫水晶母岩、无瑕赛特斯石英母岩、无瑕过载水晶母岩 |
| 水晶科技 | 8 种常规母岩，另有恩特罗、红石、盈能福鲁伊克斯 3 种按联动条件启用 |
| 机械动力：晶簇工业 | 水晶科技生长仓支持的 15 种活性母岩，排除 `create_crystal_industry:fluix_budding` |
| Applied Generators、Neo ECO、ExtendedAE Plus、Data Energistics | 分别接入无暇的余烬石英、无瑕的盈能水晶、无暇的莱卓罗水晶、充盈数据水晶（4 级）母岩 |
| GeOre | 引用 `#geore:budding_geore` 整组母岩 |

ExtendedAE 的恩特罗母岩在满级仍会退化。安装对应模组后，可使用水晶科技的 `ae2cs:entro_budding_rock` 催化 `extendedae:entro_cluster` 的采集产物。Just Dire Things 的时间水晶保留专用流体配方。

## 用一个方块标签接入整组母岩

在数据包中创建 `data/ae2lt/tags/block/permanent_budding_blocks.json`。下面的示例同时引用第三方的整组方块标签和一块独立母岩。将 `example` 和示例路径换成实际 ID。

```json
{
  "replace": false,
  "values": [
    { "id": "#example:permanent_geodes", "required": false },
    { "id": "example:budding_pearl", "required": false }
  ]
}
```

LT 自带的 GeOre 兼容使用相同方法，引用了可选的 `#geore:budding_geore`。保留 `"replace": false` 可以与它合并。请只引用确认不会退化的母岩。通用标签 `#c:budding_blocks` 也包含有瑕和损坏的母岩，无法从标签判断是否会退化。

## 命名与掉落

母岩必须有对应的方块物品。LT 按下表在同一命名空间寻找成熟晶簇，找不到就跳过。名称中的 `pearl` 可以换成其他材料名。

| 母岩 | 成熟晶簇 |
| --- | --- |
| `budding_pearl` | `pearl_cluster` |
| `pearl_budding` | `pearl_cluster` |
| `pearl_budding_rock` | `pearl_crystal_cluster` |
| `pearl_mother_rock` | `pearl_crystal_cluster` |

每块母岩每轮基础产出 16 个，物品种类按成熟晶簇的实际采集掉落决定。例如 `geore:budding_diamond` 对应 `geore:diamond_cluster`，默认产出 16 个 `geore:diamond_shard`。若采集没有掉落或同时掉落多种物品，配方不可用。默认每轮消耗 1,000 mB 水、1 次高压闪电，`energyPerCycle` 为 `100000`。

## 覆盖与禁用

自动配方 ID 为 `ae2lt:crystal_catalyzer/<母岩命名空间>/<母岩路径>`。要改变成本、指定其他命名空间的晶簇或使用自定义原料条件，可以直接用同 ID 的 `ae2lt:crystal_catalyzer` 配方覆盖。带有禁用条件的同 ID 文件也会阻止自动生成。已有其他 ID 的水晶模式配方通过普通物品或物品标签覆盖该母岩时，LT 也会跳过它。

自动配方在 KubeJS 的配方事件之前生成。例如，以下服务端脚本只禁用钻石母岩的自动配方。

```js
ServerEvents.recipes(event => {
  event.remove({ id: 'ae2lt:crystal_catalyzer/geore/budding_diamond' })
})
```
