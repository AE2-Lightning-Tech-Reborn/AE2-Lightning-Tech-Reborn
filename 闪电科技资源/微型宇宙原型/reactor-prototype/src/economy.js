// 外部多轮经济循环与转化器模型：
// - 分级支撑（T0–T4）与一次性增强件（6件）样本制作配方
// - 转化器：普通来源首轮开放；3 类稀有来源按台、按类别安装 1–4 级速率升级件（不改兑换单价，有严格产率上限）
// - 多轮自循环执行器：扣支撑/增强件样本 → 真实跑完单轮规则核 → 结算资源点与样本入账外部库存

import { runStrategy } from './runner.js';
import { RULES } from './params.js';
import { plan, STRATEGIES } from './strategies.js';
import {
  AUTOMATION_CORE_RECIPE,
  STRATEGY_CARDS,
  strategyCardById,
  deepFreeze,
  compileBrowserScript,
  runSandboxScript,
  utf8ByteLength,
} from './automation.js';

export const SAMPLE_KEYS = [
  '凝聚样本',
  '恒星样本',
  '星系样本',
  '视界样本',
  '寂灭样本',
  '余烬样本',
  '孤态样本',
];

// 外部配方：分级支撑每轮消耗一套（T0 无需样本，首轮可用）
export const SUPPORT_RECIPES = Object.freeze({
  0: Object.freeze({}),
  1: Object.freeze({ 凝聚样本: 60n }),
  2: Object.freeze({ 恒星样本: 120n }),
  3: Object.freeze({ 星系样本: 180n }),
  4: Object.freeze({ 视界样本: 200n }),
});

// 外部配方：一次性增强件每轮消耗
export const AUGMENT_RECIPES = Object.freeze({
  precharge: Object.freeze({ 凝聚样本: 25n }),
  primer: Object.freeze({ 凝聚样本: 35n }),
  superconduct: Object.freeze({ 恒星样本: 45n }),
  overclock_core: Object.freeze({ 恒星样本: 50n }),
  fourth_slot: Object.freeze({ 星系样本: 60n }),
  chaos_module: Object.freeze({ 寂灭样本: 20n, 余烬样本: 20n, 孤态样本: 20n }),
});

// 转化器来源与 0–4 级速率上限（单位：个/秒），单价（点/个）不随升级变化
export const CONVERTER_SOURCES = Object.freeze({
  common_ore: Object.freeze({
    id: 'common_ore',
    name: '常规矿物',
    rare: false,
    unitPrice: 500n,
    rates: [64], // 首轮直接开放
    upgradeCosts: [],
  }),
  rare_alloy: Object.freeze({
    id: 'rare_alloy',
    name: '稀有合金',
    rare: true,
    unitPrice: 50_000n,
    rates: [0, 0.5, 2, 8, 24], // Lv0 禁止，Lv4 硬上限 24/s
    upgradeCosts: [
      { 凝聚样本: 80n },
      { 恒星样本: 100n },
      { 星系样本: 140n },
      { 视界样本: 160n, 寂灭样本: 30n },
    ],
  }),
  exotic_crystal: Object.freeze({
    id: 'exotic_crystal',
    name: '异质晶体',
    rare: true,
    unitPrice: 500_000n,
    rates: [0, 0.2, 1, 4, 12],
    upgradeCosts: [
      { 凝聚样本: 100n },
      { 恒星样本: 120n },
      { 星系样本: 160n },
      { 视界样本: 180n, 余烬样本: 30n },
    ],
  }),
  singularity_core: Object.freeze({
    id: 'singularity_core',
    name: '奇点核心',
    rare: true,
    unitPrice: 5_000_000n,
    rates: [0, 0.05, 0.25, 1, 4],
    upgradeCosts: [
      { 凝聚样本: 120n },
      { 恒星样本: 150n },
      { 星系样本: 200n },
      { 视界样本: 240n, 孤态样本: 30n },
    ],
  }),
});

export function createEconomy({ converters = 1 } = {}) {
  const samples = {};
  for (const k of SAMPLE_KEYS) samples[k] = 0n;
  const convList = [];
  for (let i = 0; i < converters; i++) {
    convList.push({
      id: `conv-${i + 1}`,
      levels: { rare_alloy: 0, exotic_crystal: 0, singularity_core: 0 },
      produced: { common_ore: 0n, rare_alloy: 0n, exotic_crystal: 0n, singularity_core: 0n },
    });
  }
  return {
    points: 0n,
    samples,
    converters: convList,
    automationCore: false,
    strategyCards: [],
    runs: [],
  };
}

// 制作并安装自动化核心（外部持久设备，结算后保留；自带基础托管策略卡，玩家自写脚本不受限）
export function craftAutomationCore(econ) {
  if (econ.automationCore) throw new Error('自动化核心已安装，无需重复制作');
  spendSamples(econ, AUTOMATION_CORE_RECIPE);
  econ.automationCore = true;
  if (!econ.strategyCards.includes('basic_assist')) econ.strategyCards.push('basic_assist');
  return { installed: true, unlocked: ['basic_assist'], cost: AUTOMATION_CORE_RECIPE };
}

// 制作并插入指定策略卡（逐级解锁内置脚本源码与托管能力，安装后保留）
export function craftStrategyCard(econ, cardId) {
  const card = strategyCardById(cardId);
  if (!card) throw new Error(`策略卡不存在：${cardId}`);
  if (!econ.automationCore) throw new Error('请先制作并安装自动化核心');
  if (econ.strategyCards.includes(cardId)) throw new Error(`策略卡“${card.name}”已安装`);
  spendSamples(econ, card.cost);
  econ.strategyCards.push(cardId);
  return { id: card.id, name: card.name, cost: card.cost };
}

// 生成面向 planRun 轮间回调的只读外部经济快照（样本以 Number 暴露便于脚本直接判断，同时附精确字符串）
export function createEconomySnapshot(econ) {
  const samples = {};
  for (const k of SAMPLE_KEYS) samples[k] = Number(econ.samples[k] ?? 0n);
  return deepFreeze({
    points: Number(econ.points),
    pointsExact: econ.points.toString(),
    samples,
    automationCore: Boolean(econ.automationCore),
    strategyCards: [...(econ.strategyCards ?? [])],
    runsCount: econ.runs.length,
    converters: econ.converters.map((c) => ({
      id: c.id,
      levels: { ...c.levels },
    })),
  });
}

// 将单轮结算收据计入外部经济账本
export function creditRunToEconomy(econ, receipt, meta = {}) {
  econ.points += receipt.points;
  const gainedName = receipt.sampleName;
  const gainedCount = receipt.samples;
  if (gainedName && gainedCount > 0n) {
    econ.samples[gainedName] = (econ.samples[gainedName] ?? 0n) + gainedCount;
  }
  const record = {
    label: meta.label ?? 'run',
    Q0: meta.Q0 ?? Number(receipt.matter.Q0) / Number(RULES.NQ),
    supportTier: receipt.supportTier,
    augments: [...(receipt.augments ?? [])],
    challenge: receipt.challenge ?? null,
    cost: meta.cost ?? {},
    seconds: receipt.seconds,
    recovery: receipt.recovery,
    era: receipt.era,
    points: receipt.points,
    sampleName: gainedName,
    samplesGained: gainedCount,
    timedOut: Boolean(meta.timedOut),
  };
  econ.runs.push(record);
  return record;
}

export function canAfford(econ, recipe) {
  for (const [k, need] of Object.entries(recipe)) {
    if ((econ.samples[k] ?? 0n) < BigInt(need)) return false;
  }
  return true;
}

export function spendSamples(econ, recipe) {
  if (!canAfford(econ, recipe)) {
    const missing = Object.entries(recipe)
      .filter(([k, need]) => (econ.samples[k] ?? 0n) < BigInt(need))
      .map(([k, need]) => `${k}(缺 ${BigInt(need) - (econ.samples[k] ?? 0n)})`);
    throw new Error(`样本不足：${missing.join('、')}`);
  }
  for (const [k, need] of Object.entries(recipe)) {
    econ.samples[k] -= BigInt(need);
  }
}

export function mergeRecipes(...recipes) {
  const out = {};
  for (const r of recipes) {
    if (!r) continue;
    for (const [k, v] of Object.entries(r)) {
      out[k] = (out[k] ?? 0n) + BigInt(v);
    }
  }
  return out;
}

export function runCostRecipe({ supportTier = 0, supportCount = 1, augments = [] }) {
  const baseSup = SUPPORT_RECIPES[supportTier] ?? {};
  const supScaled = {};
  for (const [k, v] of Object.entries(baseSup)) supScaled[k] = v * BigInt(supportCount);
  const augCosts = augments.map((id) => AUGMENT_RECIPES[id] ?? {});
  return mergeRecipes(supScaled, ...augCosts);
}

// 为指定转化器的指定稀有来源安装下一级速率升级件（按台按类独立安装）
export function upgradeConverter(econ, converterIdx, sourceId) {
  const conv = econ.converters[converterIdx];
  const src = CONVERTER_SOURCES[sourceId];
  if (!conv) throw new Error('转化器不存在');
  if (!src || !src.rare) throw new Error('该来源无需速率升级');
  const curLv = conv.levels[sourceId] ?? 0;
  if (curLv >= src.upgradeCosts.length) throw new Error('已达最高速率等级');
  const cost = src.upgradeCosts[curLv];
  spendSamples(econ, cost);
  conv.levels[sourceId] = curLv + 1;
  return { level: conv.levels[sourceId], rate: src.rates[conv.levels[sourceId]], cost };
}

// 按转化器当前等级与时间窗口把资源点兑换成实物（受速率硬上限约束，单价不随等级变化）
export function convertPoints(econ, converterIdx, sourceId, seconds) {
  const conv = econ.converters[converterIdx];
  const src = CONVERTER_SOURCES[sourceId];
  if (!conv || !src) throw new Error('转化器或来源不存在');
  if (!(seconds > 0)) throw new Error('时长必须为正');
  const lv = src.rare ? (conv.levels[sourceId] ?? 0) : 0;
  const rate = src.rates[lv];
  if (!(rate > 0)) throw new Error(`${src.name} 尚未安装 1 级速率升级件，暂未开放`);
  const maxByRate = BigInt(Math.floor(rate * seconds));
  const maxByPoints = econ.points / src.unitPrice;
  const count = maxByRate < maxByPoints ? maxByRate : maxByPoints;
  const spent = count * src.unitPrice;
  econ.points -= spent;
  conv.produced[sourceId] += count;
  return { count, spent, rate, unitPrice: src.unitPrice };
}

// 执行一轮完整的经济周目：先扣除外部支撑与增强件样本，再跑规则核，最后将资源点与样本入账
export function executeEconomicRun(
  econ,
  {
    label = 'run',
    Q0,
    supportTier = 0,
    supportCount = 1,
    augments = [],
    challenge = null,
    seed = null,
    power = 1,
    strategy,
    rules = RULES,
    maxSeconds = 6 * 3600,
  },
) {
  const cost = runCostRecipe({ supportTier, supportCount, augments });
  spendSamples(econ, cost);
  const out = runStrategy({ Q0, supportTier, supportCount, augments, challenge, seed, power, strategy, rules, maxSeconds });
  return creditRunToEconomy(econ, out.receipt, { label, Q0, cost, timedOut: out.timedOut });
}

// 全链路多轮自循环模拟：从首轮 T0 裸装一路打到 T4 终局 + 三类挑战 + 混沌模组 + 转化器满级升级
export function simulateFullProgression(rules = RULES) {
  const econ = createEconomy({ converters: 1 });
  const steps = [];
  const run = (cfg) => {
    const rec = executeEconomicRun(econ, { ...cfg, rules });
    steps.push(rec);
    return rec;
  };

  // 1. 首轮 T0 裸装：产出首批凝聚样本
  run({ label: '首轮 T0 凝聚开荒', Q0: 1e6, supportTier: 0, strategy: STRATEGIES.tutorial() });
  // 2. T1 凝聚常规轮（带预充）：验证凝聚样本净正自给并积累样本升级转化器 Lv1
  run({
    label: 'T1 凝聚常规轮',
    Q0: 1e7,
    supportTier: 1,
    augments: ['precharge'],
    strategy: plan({ laws: ['resonate'], over: 3, struct: { nucleus: 0.15 }, matureX: 3, dissolveTiming: 'before', blankShare: 0.15, sampleTier: 0 }),
  });
  // 3. T1 冲恒星时代：带出首批恒星样本
  run({
    label: 'T1 恒星样本开荒',
    Q0: 5e7,
    supportTier: 1,
    augments: ['primer'],
    strategy: plan({
      laws: ['conserve', 'selfexc', 'crystal'],
      struct: { cloud: 0.05, nucleus: 0.3, halo: 0.3 },
      collapseWhen: 'first',
      targetEra: 2,
      stars: { main: 0.04 },
      matureX: 15,
      blankShare: 0.15,
      sampleTier: 1,
    }),
  });
  // 4. T2 冲星系时代：用恒星样本造 T2 支撑，带出星系样本
  run({
    label: 'T2 星系样本开荒',
    Q0: 2e9,
    supportTier: 2,
    augments: ['superconduct', 'primer'],
    strategy: plan({
      laws: ['conserve', 'selfexc', 'crystal'],
      struct: { cloud: 0.05, nucleus: 0.2, halo: 0.2 },
      collapseWhen: 'first',
      targetEra: 3,
      stars: { dwarf: 0.05 },
      galaxy: { feeder: 0.05, relay: 0.05, anchor: 0.05 },
      matureX: 25,
      blankShare: 0.15,
      sampleTier: 2,
    }),
  });
  // 5. T3 冲视界时代：用星系样本造 T3 支撑，带出视界样本
  run({
    label: 'T3 视界样本开荒',
    Q0: 5e11,
    supportTier: 3,
    augments: ['superconduct', 'fourth_slot', 'primer'],
    strategy: plan({
      laws: ['conserve', 'selfexc', 'crystal', 'resonate'],
      struct: { cloud: 0.05, nucleus: 0.2, halo: 0.2 },
      collapseWhen: 'first',
      targetEra: 4,
      stars: { dwarf: 0.05 },
      galaxy: { feeder: 0.05, relay: 0.05, anchor: 0.05 },
      horizonSeed: 0.025,
      horizonMode: 1,
      matureX: 28,
      blankShare: 0.15,
      sampleTier: 3,
    }),
  });
  // 6–8. 三类挑战宇宙（T1 支撑）：收集三种特殊样本（寂灭/余烬/孤态）
  run({
    label: '挑战 · 无星宇宙',
    Q0: 5e7,
    supportTier: 1,
    augments: ['primer'],
    challenge: 'starless',
    strategy: plan({ laws: ['conserve', 'resonate', 'crystal'], struct: { cloud: 0.05, nucleus: 0.3, halo: 0.3 }, collapseWhen: 'first', targetEra: 1, matureX: 8, blankShare: 0.15, sampleTier: 'special' }),
  });
  run({
    label: '挑战 · 高熵宇宙',
    Q0: 5e7,
    supportTier: 1,
    augments: ['precharge', 'superconduct'],
    challenge: 'highEntropy',
    strategy: plan({ laws: ['conserve', 'resonate'], over: 3, struct: { nucleus: 0.15 }, collapseWhen: 'first', targetEra: 1, matureX: 4, blankShare: 0.15, sampleTier: 'special' }),
  });
  run({
    label: '挑战 · 单次宇宙',
    Q0: 5e7,
    supportTier: 1,
    augments: ['primer'],
    challenge: 'singleShot',
    strategy: plan({ laws: [], over: 1, struct: { nucleus: 0.25, halo: 0.25 }, targetEra: 1, matureX: 6, blankShare: 0.15, sampleTier: 'special' }),
  });
  // 9. T4 终局周目（装入用三种特殊样本合成的混沌模组 + 超导 + 裂变，主序星高速冲视界）
  run({
    label: 'T4 终局混沌视界轮',
    Q0: 1.6e13,
    supportTier: 4,
    augments: ['superconduct', 'overclock_core', 'chaos_module'],
    seed: 'alpha-42',
    maxSeconds: 8 * 3600,
    strategy: plan({
      laws: ['conserve', 'selfexc', 'crystal'],
      struct: { cloud: 0.05, nucleus: 0.2, halo: 0.2 },
      collapseWhen: 'first',
      targetEra: 4,
      stars: { dwarf: 0.08 },
      galaxy: { feeder: 0.05, relay: 0.05, anchor: 0.05 },
      horizonSeed: 0.025,
      horizonMode: 2,
      matureX: 28,
      blankShare: 0.1,
      sampleTier: 3,
    }),
  });

  // 10. 制作自动化核心并逐级解锁全部 4 张付费策略卡（共 5 级内置脚本）
  craftAutomationCore(econ);
  for (const card of STRATEGY_CARDS) {
    if (!card.requiresCoreOnly) craftStrategyCard(econ, card.id);
  }

  // 11. 升级转化器稀有合金至满级（Lv 1→4）并兑换 600 秒产出
  for (let lv = 1; lv <= 4; lv++) upgradeConverter(econ, 0, 'rare_alloy');
  const convOut = convertPoints(econ, 0, 'rare_alloy', 600);

  return { econ, steps, convOut };
}

// 浏览器/跨环境连续多轮脚本调度器（使用纯 JS 沙盘编译器，驱动 planRun + onTick 对接外部经济）
export function runMultiRunSandbox({
  econ,
  code,
  maxRuns = 3,
  maxSecondsPerRun = 4 * 3600,
  memoryLimitBytes = 64 * 1024,
  decideEveryTicks = 4,
  rules = RULES,
}) {
  if (!econ) throw new Error('必须提供外部经济状态');
  if (!econ.automationCore) throw new Error('请先安装自动化核心，再运行连续自动脚本');
  const compiled = compileBrowserScript(code);
  if (!compiled.invokePlan) throw new Error('脚本未定义 planRun(econ, lastReport, memory) 函数');

  const reports = [];
  let planMemoryJson = '{}';
  let planMemory = {};
  let lastReport = null;
  let stopReason = '达到最大轮数上限';

  for (let i = 0; i < maxRuns; i++) {
    const econSnap = createEconomySnapshot(econ);
    const safeReport = lastReport
      ? Object.freeze({
          ...lastReport,
          points: Number(lastReport.points),
          pointsExact: lastReport.points.toString(),
          samples: Number(lastReport.samples),
        })
      : null;

    let planCfg = null;
    try {
      planCfg = compiled.invokePlan(econSnap, safeReport, planMemory);
      const serialized = JSON.stringify(planMemory);
      if (serialized === undefined || utf8ByteLength(serialized) > memoryLimitBytes) {
        throw new Error(`planRun memory 超出上限（${memoryLimitBytes} 字节）`);
      }
      planMemoryJson = serialized;
    } catch (err) {
      planMemory = JSON.parse(planMemoryJson);
      stopReason = `planRun 异常：${err?.message ?? err}`;
      break;
    }

    if (!planCfg || planCfg === false || planCfg.stop === true) {
      stopReason = '脚本主动停止';
      break;
    }

    const supportTier = planCfg.supportTier ?? 0;
    const supportCount = planCfg.supportCount ?? 1;
    const augments = Array.isArray(planCfg.augments) ? [...planCfg.augments] : [];
    const cost = runCostRecipe({ supportTier, supportCount, augments });
    if (!canAfford(econ, cost)) {
      stopReason = '外部样本不足，自动停机';
      break;
    }
    spendSamples(econ, cost);

    const out = runSandboxScript({
      onTick: (snap, quotes, mem) => compiled.invokeTick(snap, quotes, mem),
      label: planCfg.label ?? `自动轮 #${i + 1}`,
      Q0: planCfg.Q0 ?? 1e6,
      K: planCfg.K ?? null,
      supportTier,
      supportCount,
      augments,
      challenge: planCfg.challenge ?? null,
      seed: planCfg.seed ?? null,
      power: planCfg.power ?? 1,
      powerPriorities: planCfg.powerPriorities ?? null,
      rules,
      maxSeconds: planCfg.maxSeconds ?? maxSecondsPerRun,
      memoryLimitBytes,
      decideEveryTicks,
    });
    creditRunToEconomy(econ, out.receipt, {
      label: out.report.label,
      Q0: out.report.Q0,
      cost,
      timedOut: out.timedOut,
    });
    reports.push(out.report);
    lastReport = out.report;
  }

  return { econ, reports, runsCompleted: reports.length, stopReason };
}

