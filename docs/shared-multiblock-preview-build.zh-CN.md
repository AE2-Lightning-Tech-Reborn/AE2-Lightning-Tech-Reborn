# 通用多方块预览、世界投影与自动搭建抽离说明

## 目标与覆盖范围

将原绑定于大型过载处理工厂的多方块预览界面、世界蓝图投影与穿墙诊断高亮，以及矩阵 / 天枢超算 / 大型工厂三套分散的自动搭建逻辑，抽离为全模组共享基础设施：

- **天枢物质扭曲矩阵**（`7×11×7`，基准朝向 `EAST`，控制器局部坐标 `(0, 5, 3)`）
- **天枢超算**（`7×7×7`，基准朝向 `WEST`，控制器局部坐标 `(6, 0, 3)`）
- **大型过载处理工厂 / 苍穹专用版**（`3×3×3`，基准朝向 `NORTH`，控制器局部坐标 `(1, 1, 0)`）

## 公共坐标与自动搭建（`com.moakiee.ae2lt.logic.multiblock`）

- `MultiblockOrientation`：统一所有多方块的水平右手旋转公式与自由放置朝向计算；客户端世界投影与服务端自动搭建共用同一套数学约定。
- `MultiblockAutoBuilder<T>`：统一服务端渐进式自动搭建会话状态机，封装玩家有效性检查、区块加载检查、基于 `PlayerWorldActions.placeBlock` 的防破坏保护事件与回滚、生存扣材 / 创造免耗、放置音效、以及完成/受阻/缺材回调。
  - `Policy.STEP_BY_STEP`：矩阵与天枢超算使用（逐格有序搭建、受阻或中途缺材立即中止）。
  - `Policy.BATCH_BEST_EFFORT`：大型过载处理工厂使用（每 tick 最多 16 格，接入 `LargeFactoryWorkBudget` 预算，按背包已有材料尽量补齐框架与外壳）。
- `MultiblockAutoBuildSupport`：统一自下而上（由控制器向外扩展）的搭建排序、背包物品计数/消耗、缺材/受阻坐标格式化与放置音效。
- `MatrixControllerBlockEntity`、`TianshuSupercomputerControllerBlockEntity` 与 `LargeFactoryBuilder` 均已迁移至该共享引擎。

## 通用世界投影、诊断高亮与预览界面（`com.moakiee.ae2lt.client.multiblock`）

- `MultiblockProjectionSpec` / `MultiblockProjectionRegistry`：将每个 `MultiblockStructureRecipe` 绑定到对应控制器方块、`FACING` 属性、模板基准朝向与放置朝向策略；后续新多方块只需追加注册即可接入。
- `MultiblockWorldProjection`：
  - 直接投射整套多方块结构，已放置且合法的格自动隐藏，全部完成后自动关闭；无搭建进展 30 秒后自动关闭（放置正确方块自动顺延 30 秒）。
  - 在 `AFTER_LEVEL` 阶段使用无深度写入的 `Ae2ltRenderTypes.multiblockGhost()` 并将每个虚影块居中微缩 `0.996f`，消除共面 Z-fighting 与半透明深度打架闪烁；激活时一次性预计算旋转后的世界坐标与 `BlockState`，虚影与错放红框分两遍提交。
  - 区分必填缺失（青蓝虚影）、可选留空（如矩阵 `PATTERN_BAY` 合法留空不误报）、可选示例位（未放置任意同类方块前淡色提示）与错放方块（红色线框）。
  - JEI/EMI 准星触发时：瞄准对应控制器直接吸附其坐标与朝向；自由落点自动按 `controller.y` 向上抬升，确保最底层贴合地面且沿玩家视线向前展开。
- `MultiblockIssueHighlighter` 与 `MultiblockIssueHighlightPacket`：提供全模组通用的穿墙脉冲线框高亮，矩阵、天枢超算与大型过载处理工厂的「重检结构」按钮统一支持聊天诊断 + 12 秒世界内高亮。
- `MultiblockPreviewScreen`：通用独立预览弹窗，底部提供「世界投影」「自动搭建」「返回」。
- 三类控制器左侧栏统一前 3 个操作按钮顺序、像素图标与三语本地化文案：「自动搭建（`quick_build.png`）」「结构预览（`structure_preview.png`）」「重检结构（`structure_scan.png`）」。
- 原 `LargeFactoryProjection` 与 `LargeFactoryPreviewScreen` 已移除。

## 自动化验证

- 单元测试 `MultiblockSharedLogicTest`：覆盖三套 Scanner 四向坐标等价、自由投影贴地与前向展开、可选空气与示例位分类及搭建排序。
- 服务端测试 `runLargeFactoryGameTestServer`：39/39 通过（验证共享 `MultiblockAutoBuilder` 驱动下的生存/创造搭建、防破坏事件拦截与预算控制）。
- 客户端实机探针 `SharedMultiblockClientProbe`（`runSharedMultiblockClient`）：串联验证矩阵、天枢超算与大型过载处理工厂的统一预览/搭建/重检按钮、通用预览弹窗、整套世界投影、错放红框、重检高亮与共享自动搭建。

