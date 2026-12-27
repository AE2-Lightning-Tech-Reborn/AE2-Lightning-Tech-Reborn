---
navigation:
  title: 水晶催化器
  icon: ae2lt:crystal_catalyzer
  parent: machines/machines-index.md
item_ids:
  - ae2lt:crystal_catalyzer
---

# 水晶催化器

<Row>
  <BlockImage id="ae2lt:crystal_catalyzer" scale="4" />
</Row>

放入催化剂，选择**水晶**或**粉化**模式，再按配方供应流体、FE 和闪电。催化剂可重复使用，也可放入[大型过载处理工厂](large-overload-factory.md)的水晶仓。

## 容量与产量

| 催化剂槽 | 输出槽 | 流体槽 | 储能 |
|----------|--------|--------|------|
| 256 | 16,384 | 16,000 mB | 1,000,000 FE |

每凑齐一组配方所需的催化剂，就能并行加工一份。并行数受输出槽容量限制，剩余空间不足时暂停加工。普通配方装入 <ItemLink id="ae2lt:lightning_collapse_matrix" /> 后产量提高到 **8 倍**。

* **普通永久母岩**每轮至少 2 秒，每块的基础产量为无附魔钻石镐采集成熟晶簇的掉落数量 ×4。
* **GeOre 母岩**必须装入矩阵，每轮至少 8 秒，每块固定产出 4 个碎片。矩阵不额外增产，取出后暂停加工。

每轮只消耗一份流体和闪电，耗电量和加工时间由配方决定。

## 自动化

设置输出面并开启自动弹出。安装 <ItemLink id="ae2:redstone_card" /> 后，可选择忽略红石信号、有信号时运行或无信号时运行。红石暂停时保留进度，成品仍可自动输出。

<OptionalSection modId="appflux">
接入 ME 网络后，催化器可自动从网络补充 FE。
</OptionalSection>
