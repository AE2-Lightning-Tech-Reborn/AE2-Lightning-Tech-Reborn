# Forge 1.20.1 GTL Core 更新

本次构建以 `6fd69676aa815c6873b76d8b6a486dfaef7da1db` 完整工程为基线，先重放 `core-baseline.patch` 中的规划稳定性与超时补丁，再应用 `core-increment.patch`。完整工程已成功取回。历史源码快照的 291 个生产 Java 文件与重放结果在统一换行后逐项一致。

[Thunderbolt Core Reborn](https://github.com/AE2-Lightning-Tech-Reborn/Thunderbolt-Core-Reborn) 采用 GNU LGPL 3.0。固定 JAR 内含 `META-INF/LICENSE`，作者为 MOAKIEE、CystrySU、gjmhmm8、_leng、TedXenon、MHanHanBing 和 QianChang。

## 移植内容

- 合并同次执行中相同的无限催化剂预留，全部输入取得后再归还种子，修复容器整包转换、容器返回物和部分首批补料记账。
- 按真实合成服务身份和供应目录 revision 缓存不可变目录，隔离每次请求的副产物。revision 改动、扫描中取消和并发切换网络均有回归覆盖。
- 对已接受候选去重校验，采用标签分组与超大请求精确预览捷径。FCO 对窄生产者集合采用有界扫描，对宽集合按需创建身份索引，并在联合生产与标签重路由前合并原料需求、证明短缺并裁剪无效探测。
- 回移兼容的 `BigExecutionProgram` 大数执行证书优化，并使材料 DAG 与小规模执行证书支持已规范化的容器返回物。
- 沿用 GTL 规划注入、批次准入、Radium 门禁、JDB 与规划探针接口。清理恢复基线中附带的 NeoECO 适配、注册和专属测试夹具，发行检查会拒绝含 NeoECO 内容的 JAR。

## 筛选决定

输入修复源为 `982400e6ff13d4d916a4bb539e3062c5a1d0ce31`，缓存、候选及分组源为 `39029172c3b06bccde5407e29d6c611f7ee9dd2f`，FCO 索引参考 `d4e0aee3b7f0593e2345bcc02a80478444b4160e`，大数证书源为 `64b3391d56ea409bfeb7b45f5b0d3b7f384d865a` 和 `0430a2a9b1d58cfddc95740e0413697c37e12fc7`。

联合生产前置与短缺剪枝分别取自 `c67d99a` 和 `69d4029`，适配当前 FCO 索引与计数接口，采用原有探测预算与截止条件。

本轮选择保留现有 V2 规划器结构。完整 `BigExecutionRecovery` 留待配套规划器演进。它依赖当前 GTL 基线缺少的 `findExactExecutionTemplate`、`inferExactTemplateBatch`、`findScaledExactExecutionTemplate`、`findResidualExactPlan`，直接引入无法编译。相关尝试文件已撤回。

## 构建与消费

使用 Java 17。目标为 Minecraft 1.20.1、Forge 47.3.10、AE2 15.4.10。固定坐标为 `com.moakiee.thunderbolt:thunderbolt-reborn-forge-1.20.1-gtl-upstream-20261213:2.0.4`。

AE2LT 的正常编译、测试和运行默认消费此目录的 Maven 构件，配置阶段检查 JAR 与 POM 的 SHA-256。发行 JAR 经过 Forge SRG 重混淆，包含 Mixin refmap 和嵌套 MixinExtras。显式选择其他 Core 坐标时，沿用已有选择行为。

在仓库根目录执行以下命令可重新取回完整基线、重放两个补丁、核对源码哈希并运行 Core 测试和发行构建。

```powershell
python scripts/rebuild-core-upstream.py
```

脚本默认使用 `build/core-upstream-20261213-rebuild`，也可通过 `--directory` 指定隔离目录。`manifest.json` 记录输入、源码和固定制品哈希，`validation.json` 记录实际验证结果及未执行项。

补丁及文本源码哈希按 LF 换行计算，Maven 构件按原始字节固定，目录内 Git 属性保证检出时保留制品字节。

本轮复建与发行检查产物和固定构件的 588 个文件内容逐项一致。整包 SHA-256 随 ZIP 元数据变化，固定构件采用 `manifest.json` 的哈希，逐项比较结果见 `release-verification.json`。

## 验证结果

- Core 主套件 1722 项，另有边界、生命周期、大图及冷启动任务 67 项，失败为零，主套件跳过 3 项。完整工程重新取回并重放补丁后，再次完成相同套件与 Forge 构建。
- 随后提供已核对哈希的 GTLCore 1.2.3.3-fix3 原始 JAR，JEI 订单目标契约 2 项通过，补齐主套件中因缺少该输入而跳过的一项。其余两项依赖实际 EAEP/Useless 可选制品。
- 当前 AE2LT 的 JUnit 与批量压力任务合计 1996 项，失败为零，14 项可选制品审计按原有开关跳过。新增构件契约确认实际解析的 Core 已合并同时催化剂需求、支持联合生产优化并排除 NeoECO 类。
- 早期集成构建测试共 1997 项，失败为零，跳过 14 项，Forge 构建和精确规划 JDB 源码编译通过。
- 静态验收核对 291 个历史生产源码、9 个冻结接口文件与既有结果区段。发行类文件最高版本为 Java 17，Core 发行检查与 Python 复建脚本语法检查通过。

以上为 Core 独立验证和早期集成结果。后续整合包双端与 GameTest 的实测范围见[汇总验收记录](../gtl-aggregate-20261218.md)。AE2LT 编译中既有的可选 Mixin 目标查找与弃用 API 提示记录在验收 JSON。

## 性能验证口径

`repeatedRequestsCompareRequestLocalAndRevisionedCatalogScans` 对同一三键目录连续执行 1024 次请求，比较保留的请求局部 Supplier 路径和 revision 缓存路径，断言目录枚举由 1024 次降至 1 次且查询结果相同。并发测试以四线程、十六任务、每任务六十四轮交替查询两个服务，断言每个网络只扫描一次，并验证副产物隔离。这些计数覆盖目录枚举工作量。

已接受候选的有效性去重另有计数断言。测试的运行时间随 JVM、调度和依赖缓存变化，详细结果记录采用功能断言和扫描计数。

联合生产回归断言共享原料不足时直接跳过无效规划调用，原料足够时保留可执行投影。AE2LT 构件契约通过公开规划入口验证 8 份目标仅使用一次优化探测，得到加权执行数 32，并保留 8 份库存中间产物。
