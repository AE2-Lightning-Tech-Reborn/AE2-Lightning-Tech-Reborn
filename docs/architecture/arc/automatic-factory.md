# 大型过载处理工厂：自动接入电弧配方

[← 文档目录](../../README_zh_CN.md) · [电弧方块介质](media.md) · [大型过载处理工厂](../machines/large-factory.md)

服务端构建或重载电弧配方目录时计算固定整单。插入样板、下单或查看 JEI / EMI 时不搜索状态机。执行仍需装入电弧工艺核心，不改变工厂的权限、倍增、耗能和闪电结算。工厂不在世界放电，不触发「静极生雷」。

| 配方声明 | 工厂行为 |
| --- | --- |
| 普通一步配方或纯数据状态机，未声明工厂模式 | 自动推导可达的非循环整单 |
| `factory: [...]` 或 `.factory(spec)` | 只使用显式整单，不再自动追加；可用于脚本配方 |
| `no_factory: true` 或 `.no_factory()` | 静默关闭，不进行试算，与手动登记互斥 |
| 依赖运行时回调，未指定工厂模式 | 不执行脚本猜产物，不接入工厂，记录原因 |

本体五份配方已有显式整单，仍只生产指定成品，不会额外登记失谐终点。对自定义方块，自动整单使用方块对应的物品；没有物品形式时请手动登记。特殊电弧介质用[方块标签](media.md)声明，不是配方字段。

## 例：中间件复用、催化物返还和去环

```json
{
  "type": "ae2lt:arc_processing",
  "input_block": "minecraft:clay",
  "state_machine": {
    "initial": "raw",
    "states": {
      "raw": {"transitions": [
        {"length_groups": [[6]], "ingredients": [["minecraft:gold_block", "minecraft:diamond_block"], ["minecraft:iron_ingot", "minecraft:diamond_block"]], "next": "warm"}
      ]},
      "warm": {"transitions": [
        {"length_groups": [[4, 4]], "ingredients": [["minecraft:coal"], ["minecraft:charcoal"]], "next": "warm"},
        {"length_groups": [[8, 8]], "ticks": 2, "ingredients": [["minecraft:iron_ingot", "minecraft:copper_block", "minecraft:diamond_block"], ["minecraft:copper_ingot", "minecraft:diamond_block"]], "next": "light"},
        {"length_groups": [[12]], "ingredients": [["minecraft:iron_ingot", "minecraft:copper_block", "minecraft:diamond_block"], ["minecraft:copper_ingot", "minecraft:diamond_block"]], "next": "dark"}
      ]}
    },
    "results": {"light": "minecraft:prismarine", "dark": "minecraft:dark_prismarine"}
  }
}
```

两张样板都输入黏土块、金块、铜块、钻石块各一。输出分别为海晶石或暗海晶石，另各有铜锭和原钻石块。中间铁锭由前一步提供，保留的钻石块只投入一次；两拍不重复扣料。煤炭变木炭的自循环仍可在世界执行，不属于任一工厂整单。需要固定循环次数时，显式登记含完整投入和产出的整单。

## 求解和限制

`ArcFactoryPlanner` 从初态开始，沿各路线分别记录已到访状态。只跳过回到本路线已有状态的边，不删除环内的其他出口。`next: null` 不是产物。每步先凑齐全部输入，再放入本步产物，缺料计入外部投入，最后剩余的物品全部交付。按物品及数量合并最终账单；同状态只有物料相同且历史差异不影响可走后续路线时才合并。

`ArcFactoryWitness` 在最多三个轴上构造候选命中和支架分配，用世界加工的 `ArcMatcher` 验证转移能否胜出，不按每个 `ticks` 重复展开。考虑分支竞争、过载、MSE、同拍和跨拍、空拍及兜底；判断的是配方规则，不验证玩家的具体电网。不会把历史轴上的物品拿到当前拍。自动整单沿用工厂默认费用。

配置位于公用配置 `arcProcessing.automaticFactory`。调整后重载配方目录。每份源配方独立计数：

| 键 | 默认值 | 作用 |
| --- | ---: | --- |
| `ordersPerRecipe` | 32 | 所有终点合计的不同整单数 |
| `recordsPerState` | 32 | 同一中间状态的不同路线记录数 |
| `transitionAttempts` | 16384 | 从记录尝试的转移数，包括回边及未获选的边 |
| `trialSteps` | 65536 | 全部路线共享的内部试算步数，包括失败和回溯 |

刚好达到上限可以完成。超限、没有合法出口或整单无法表示时，整份源配方不发布自动条目，不保留部分结果或旧绑定，世界加工仍可用。单份工厂整单最多 32 种输入、8 种输出。检查服务端日志和查看器世界页的工厂提示，按需改用手动登记。客户端采用服务端同步的目录和失败原因，联机双方需要相同版本的 `arc_catalog_v2` 协议。
