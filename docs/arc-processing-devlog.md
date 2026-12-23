# 世界电弧加工（v4）开发与打磨日志

- **分支**：`feat/arc-processing`（基线 `alpha` @ `e88603f9`）
- **设计依据**：`C:\Project\AE2-Lightning-Tech-Reborn-docs\电弧加工` 全部 8 篇规格文档与 `arc-lab.html`（v4）

---

## 批 1：核心确定性结算引擎与规则基线测试

### 本批改动
- 新增 `com.moakiee.ae2lt.arc.engine` 纯 Java 21 确定性结算核心：
  - `ArcConstants`、`ArcAxis`（3-bit 位掩码零分配）、`ArcDirection`、`ArcPrismKind`（6 态 45° 双面反射表与 T4 锁相极化映射）
  - `ArcSchedule`（`ALWAYS / CYCLE / ONCE / PULSE` + Codec/StreamCodec）
  - `ArcProductBehavior`、`ArcPreheatSpec`、`ArcRecipeRule`（1:1 对齐 Datapack JSON Schema，含边界参数合法性校验）、`ArcBlankState`
  - `ArcBlockReason`、`ArcRayStep`、`ArcRayResult`、`ArcHit`、`ArcTransitionOutcome`
  - `ArcRecipeEvaluator`（完整实现 T1–T5 及自定义 Datapack 配方状态机，含冷起弧免冷格、过载脉冲 1–4 刻、正交多轴、两步预热/保温宽限 `maxHold=2`/冷淬失谐、T4 相变棱镜、T5 同刻三轴齐射与分步蓄轴保底）
  - `ArcRouteSelector`（Phase 2 优先级降序 → 阻力 R 升序 → 整组平局同付或同灭，零遍历顺序依赖）
  - `ArcBuiltinRules`、`ArcBoardSimulator`（Phase 0a/0b/0c → 0.5 → 1 → 2 → 3 → 4 离线 3D 确定性全管线仿真器）
- 新增 `ArcEngineRulesTest`（15 个用例覆盖三条定律、10 类边界裁决、L02/L03/L05/L06/L07/L08/L09/L10/L15/L16 精确 par 验证、三大高阶设备契约、短路保护与射线安全护栏）。

### 验证命令与真实结果
- 命令：`./gradlew test --tests com.moakiee.ae2lt.arc.ArcEngineRulesTest`
- 结果：**15/15 通过**（`BUILD SUCCESSFUL in 8s`）
  - L09：`T4 / E=38 / P=12 / scorched=0`，T4 Z 轴锁相成 `\` 棱镜并在 T4 自折烧出 T2 晶体
  - L10：`T2 / E=44 / P=36`，A+B 协同将 C 的 4 格冷隙降至 2 格触发 3×12 齐射
  - L15：T10 精确回收 `2+2+2`（`E=94 / P=25`），连续跑满 30 刻稳定回收 `5+5+5` 零短路零失谐
  - L16：T10 精确回收 `2` 枚 3D 苍穹奇点核（`E=112 / P=36 / scorched=0`）

### 发现并修复的问题
- 排查自定义 `requireSurge=true` 结合 `allowSteppedAxes=true` 的激发态温弧续热边界，将 `ArcRecipeEvaluator` 续热判断收紧为 `!anyOverlong && anyWarm`，防止超长非过载弧与温弧同刻混入时误续热。
- 编写测试期间，引擎准确捕获测试布线中的垂直 6 邻接短路与 11 格欠长问题，验证了 6 邻接短路保护与阻力选路逻辑。

### 下一步待办
- 批 2：Datapack `ae2lt:arc_processing` 配方类型与序列化、23 个电弧方块 + 方块实体 + 手持电弧分析仪 + 配置 + 伤害类型注册。
- 批 3：维度级服务端结算器 `WorldArcTickManager`（事件驱动脏标记缓存、跨区块安全、AE2 面板透弧、活塞过渡态、ME 闪电/FE/雷击供能、音效）。
- 批 4：4 套设备 GUI/Menu/Screen、网络同步、客户端世界电弧渲染、手持分析仪 HUD 与全息光路。
- 批 5：JEI / EMI / GuideME 与全部资产（blockstates / models / textures / loot_tables / recipes / tags / lang）。
- 批 6：MC 侧 GameTest 端到端集成 + 至少 6 轮反偷懒专项审查、对抗测试、10×4×4 压测与清尾。
