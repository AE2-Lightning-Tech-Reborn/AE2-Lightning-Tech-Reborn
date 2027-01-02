# AE2 闪电科技文档

[← 项目首页](../README_zh_CN.md) · [English](README.md)

## 玩家与整合包作者

- **升级旧存档**　如果世界里已有猪咪内容，首次加载前请先看[猪咪工艺迁移指南](migration/pigmee-craft.zh-CN.md)。
- **游戏内指南**　[快速入门](../src/main/resources/assets/ae2lt/ae2guide/_zh_cn/getting-started.md) · [电弧加工](../src/main/resources/assets/ae2lt/ae2guide/_zh_cn/arc-processing/getting-started.md) · [大型过载处理工厂](../src/main/resources/assets/ae2lt/ae2guide/_zh_cn/machines/large-overload-factory.md) · [天枢超算](../src/main/resources/assets/ae2lt/ae2guide/_zh_cn/tianshu/tianshu-index.md) · [完整目录](../src/main/resources/assets/ae2lt/ae2guide/_zh_cn/index.md)
- **版本变更**　[变更日志](../CHANGELOG.md)涵盖近期版本。

## 附属开发与脚本

本分支面向 Minecraft 26.1.2 / NeoForge。

| 任务 | 参考文档 |
| --- | --- |
| 读写闪电、监听收集事件、绑定无线频率或提交批处理 | [附属模组开发 API](API_zh_CN.md) |
| 用 Java 或 KubeJS 注册工艺核心、导入配方类型或添加独有配方 | [大型过载处理工厂扩展 API](api/large-factory.zh-CN.md) |

## 架构与联动

| 模块 | 实现与验证 |
| --- | --- |
| 世界电弧加工 | [放电器供能与计费](architecture/arc/energy.md) · [偏转器与选路](architecture/arc/deflector.md) · [电弧方块介质](architecture/arc/media.md) · [大过载自动配方](architecture/arc/automatic-factory.md) |
| 工厂与多方块 | [大型过载处理工厂](architecture/machines/large-factory.md) · [反应仓配方复用与处理器配方推导](architecture/machines/overload-factory-recipes.md) · [投影与自动搭建](architecture/machines/preview-and-build.md) |
| 装备与模块 | [苍穹织雷、天工与电磁炮模块整合](architecture/equipment/module-consolidation.md) |
| 天枢终端 | [工作台与 Ctrl 补料](architecture/tianshu/workstation.md) · [上传别名与撤回](architecture/tianshu/upload-aliases.md) · [样板迁移](architecture/tianshu/pattern-migration.md) |
| 天枢合成 | [动态输入分配](architecture/tianshu/input-allocation.md) · [矩阵同 tick 回传](architecture/tianshu/matrix-returns.md) |
| 模组联动 | [JEI 版本兼容](architecture/compat/jei-compatibility.zh-CN.md) · [JEI 无线取料](architecture/compat/jei-wireless-supply.md) · [MEST 天枢面板](architecture/compat/mest-tianshu.md) · [天工与神化](architecture/compat/tiangong-apotheosis.md) |

## 调度与性能

| 模块 | 验收标准 | 复现命令与历史数据 |
| --- | --- | --- |
| [过载 ME 接口](scheduling/interface/README.md) | [收发、补货与供电](scheduling/interface/acceptance.md) | [接口基准](scheduling/interface/benchmarks.md) |
| [过载样板供应器](scheduling/provider/README.md) | [吞吐、延迟与公平性](scheduling/provider/acceptance.md) | [供应器基准](scheduling/provider/benchmarks.md) |
| [天枢 CPU](scheduling/tianshu/README.md) | [任务调度与批量探测](scheduling/tianshu/acceptance-and-stress.md) | [天枢基准](scheduling/tianshu/benchmarks.md) |
| [无线 FE 供电调度](scheduling/wireless-fe/README.md) | [调度规则与守恒边界](scheduling/wireless-fe/dispatch.md) | [无线 FE 基准](scheduling/wireless-fe/benchmarks.md) |
