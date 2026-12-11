// 自动化核心、策略卡逐级解锁、内置脚本库、只读快照/报价、策略报告与跨环境沙盘执行器
// 本模块不依赖任何 Node 专属 API，可同时运行于 Node 与免服务器单文件浏览器原型。

import {
  createRun,
  step,
  assertLedger,
  toQ,
  era,
  income,
  starIncome,
  totalIncome,
  maturity,
  grade,
  maxCharge,
  autoAvailable,
  collapseNeed,
  ascendNeed,
  devicePrice,
  fluxCap,
  galaxyStatus,
  horizonRate,
  lawSlots,
  powerDemands,
  powerAllocation,
  quote,
} from './core.js';
import { RULES, KINDS, STAR_TIERS, GALAXY_NODES } from './params.js';
import { devicePurchase } from './advisor.js';

export const AUTOMATION_CORE_RECIPE = Object.freeze({ 凝聚样本: 40n });

export const STRATEGY_CARDS = Object.freeze([
  Object.freeze({
    id: 'basic_assist',
    tier: 0,
    name: '基础托管',
    cost: Object.freeze({}),
    requiresCoreOnly: true,
    summary: '自动击发、按性价比购买装置并投入成熟度；不自动坍缩或结算',
    defaultParams: Object.freeze({ targetMaturity: 2, strikeLevel: 1 }),
  }),
  Object.freeze({
    id: 'condense_cycle',
    tier: 1,
    name: '凝聚循环',
    cost: Object.freeze({ 凝聚样本: 60n }),
    requiresCoreOnly: false,
    summary: '自动执行坍缩选律、凝聚暗晕、建抽取口并结算凝聚样本',
    defaultParams: Object.freeze({ law: 'resonate', haloFrac: 0.15, matureX: 4, blankShare: 0.15, sampleTier: 0 }),
  }),
  Object.freeze({
    id: 'stellar_cycle',
    tier: 2,
    name: '恒星循环',
    cost: Object.freeze({ 恒星样本: 80n }),
    requiresCoreOnly: false,
    summary: '自动推进至恒星时代、点燃指定档位恒星并收束结算恒星样本',
    defaultParams: Object.freeze({ starTier: 'main', starFrac: 0.04, matureX: 14, blankShare: 0.15, sampleTier: 1 }),
  }),
  Object.freeze({
    id: 'galaxy_cycle',
    tier: 3,
    name: '星系循环',
    cost: Object.freeze({ 星系样本: 100n }),
    requiresCoreOnly: false,
    summary: '自动推进至星系时代均衡建网，并附带 planRun 多轮连续备料重开',
    defaultParams: Object.freeze({ starFrac: 0.05, nodeFrac: 0.05, matureX: 24, blankShare: 0.15, sampleTier: 2, repeatRuns: 2 }),
  }),
  Object.freeze({
    id: 'horizon_full',
    tier: 4,
    name: '视界整轮托管',
    cost: Object.freeze({ 视界样本: 120n }),
    requiresCoreOnly: false,
    summary: '全五时代黑洞收束、终极吞噬蒸发与终局多轮自动调度',
    defaultParams: Object.freeze({ horizonMode: 1, matureX: 28, blankShare: 0.1, sampleTier: 3, repeatRuns: 2 }),
  }),
]);

export function strategyCardById(id) {
  return STRATEGY_CARDS.find((c) => c.id === id) ?? null;
}

export function utf8ByteLength(str) {
  let bytes = 0;
  for (let i = 0; i < str.length; i++) {
    const code = str.charCodeAt(i);
    if (code < 0x80) bytes += 1;
    else if (code < 0x800) bytes += 2;
    else if (code >= 0xd800 && code <= 0xdbff && i + 1 < str.length) {
      bytes += 4;
      i += 1;
    } else bytes += 3;
  }
  return bytes;
}

export function deepFreeze(obj) {
  if (!obj || typeof obj !== 'object') return obj;
  Object.freeze(obj);
  for (const v of Object.values(obj)) deepFreeze(v);
  return obj;
}

// 生成面向玩家脚本的只读冻结快照（不包含内部可变引用）
export function createSnapshot(st) {
  const R = st.R;
  const struct = {};
  for (const k of KINDS) struct[k] = toQ(R, st.struct[k]);
  const stars = {};
  for (const t of STAR_TIERS) stars[t] = toQ(R, st.stars[t]);
  const galaxy = {};
  for (const n of GALAXY_NODES) galaxy[n] = toQ(R, st.galaxy[n]);

  return deepFreeze({
    rulesVersion: R.version,
    t: st.t,
    seconds: st.t * R.dt,
    era: era(st),
    settled: st.settled,
    Q0: toQ(R, st.Q0),
    K: st.K,
    power: st.power,
    powerPriorities: { ...st.powerPriorities },
    powerAllocation: { ...powerAllocation(st) },
    supportTier: st.supportTier,
    augments: [...st.augments],
    challenge: st.challenge,
    seed: st.seed,
    chaos: st.chaos ? { ...st.chaos } : null,
    free: toQ(R, st.free),
    struct,
    stars,
    galaxy,
    horizon: toQ(R, st.horizon),
    embedded: toQ(R, st.embedded),
    settledQ: toQ(R, st.settledQ),
    blank: toQ(R, st.blank),
    loss: toQ(R, st.loss),
    phi: st.phi,
    phiEra: st.phiEra,
    income: income(st),
    starIncome: starIncome(st),
    totalIncome: totalIncome(st),
    charge: st.charge,
    maxCharge: maxCharge(st),
    heat: st.heat,
    excited: st.excited,
    excitedFree: st.excitedFree,
    excitedStruct: st.excitedStruct,
    devices: [...st.devices],
    auto: { ...st.auto },
    autoAvailable: autoAvailable(st),
    maturity: maturity(st),
    grade: grade(st),
    laws: [...st.laws],
    lawSlots: lawSlots(st),
    heavy: st.heavy,
    cohesion: st.cohesion,
    galaxyStatus: { ...galaxyStatus(st) },
    thr: st.thr,
    extracting: st.extracting,
    blankShare: st.blankShare,
    horizonMode: st.horizonMode,
    horizonRate: horizonRate(st),
    emergency: st.emergency,
    lastRejection: st.lastRejection ? { t: st.lastRejection.t, reason: st.lastRejection.reason } : null,
  });
}

// 生成不暴露内部 state 引用的只读报价 API
export function createQuoteApi(st) {
  return Object.freeze({
    matureTo: (x) => quote.matureTo(st, x),
    devicePrice: (kind, count = 1) => devicePrice(st, kind, count),
    collapseNeed: () => collapseNeed(st),
    ascendNeed: () => {
      const r = ascendNeed(st);
      return r ? Object.freeze({ ...r }) : null;
    },
    formPhi: (amount) => quote.formPhi(st, amount),
    formLoss: () => quote.formLoss(st),
    dissolveLoss: () => quote.dissolveLoss(st),
    starPhi: (tier, amount) => quote.starPhi(st, tier, amount),
    galaxyPhi: (node, amount) => quote.galaxyPhi(st, node, amount),
    horizonPhi: (amount) => quote.horizonPhi(st, amount),
    horizonRate: (mode = st.horizonMode) => horizonRate(st, mode),
    fluxCap: () => fluxCap(st),
    fluxMatterPerUnit: () => quote.fluxMatterPerUnit(st),
    powerDemands: () => Object.freeze({ ...powerDemands(st) }),
    powerAllocation: () => Object.freeze({ ...powerAllocation(st) }),
    bookedPoints: () => Number(quote.bookedPoints(st)),
    suggestDevice: (level = 1) => {
      const g = devicePurchase(st, level);
      return Object.freeze({ intent: g.intent ? Object.freeze({ ...g.intent }) : null, busy: g.busy });
    },
  });
}

// 统一生成单轮策略报告（方案 8.2：回收率、轮长、点/小时、样本产量、质量去向分栏）
export function buildStrategyReport(st, { timedOut = false, scriptStats = null, label = 'script' } = {}) {
  const R = st.R;
  const r = st.receipt;
  const q0 = toQ(R, r.matter.Q0);
  const m = r.matter;
  const discarded =
    m.discardedFree +
    m.discardedStruct +
    (m.discardedStars ?? 0n) +
    (m.discardedGalaxy ?? 0n) +
    (m.discardedHorizon ?? 0n) +
    m.discardedEmbedded;
  const hours = Math.max(r.seconds / 3600, 1e-9);
  return Object.freeze({
    label,
    rulesVersion: r.rulesVersion,
    Q0: q0,
    K: st.K,
    supportTier: r.supportTier,
    augments: [...r.augments],
    challenge: r.challenge,
    seed: r.seed,
    seconds: r.seconds,
    recovery: r.recovery,
    recoveryPerHour: r.recovery / hours,
    points: r.points,
    pointsPerHour: Number(r.points) / hours,
    era: r.era,
    maturity: r.maturity,
    samples: r.samples,
    sampleName: r.sampleName,
    timedOut: Boolean(timedOut),
    matterShare: Object.freeze({
      settled: toQ(R, m.settled) / q0,
      blank: toQ(R, m.blank) / q0,
      loss: toQ(R, m.loss) / q0,
      discarded: toQ(R, discarded) / q0,
    }),
    counts: r.counts,
    scriptStats: scriptStats ? Object.freeze({ ...scriptStats }) : null,
  });
}

// 生成内置策略卡的真实可运行源码（带可调参数）
export function renderBuiltinSource(cardId, params = {}) {
  const card = strategyCardById(cardId);
  if (!card) throw new Error(`内置脚本不存在：${cardId}`);
  const p = { ...card.defaultParams, ...params };

  if (cardId === 'basic_assist') {
    const targetMaturity = Number(p.targetMaturity ?? 2);
    const strikeLevel = Number(p.strikeLevel ?? 1);
    return `// 内置脚本 · 基础托管（自动化核心自带）
const TARGET_MATURITY = ${targetMaturity};
const STRIKE_LEVEL = ${strikeLevel};

function onTick(snap, quotes) {
  const acts = [];
  const lv = Math.min(STRIKE_LEVEL, snap.maxCharge);
  if (snap.autoAvailable) {
    if (!snap.auto.on || snap.auto.level !== lv) acts.push({ type: 'setAuto', on: true, level: lv });
  } else if (snap.charge >= lv - 1e-9) {
    acts.push({ type: 'strike' });
  }
  const g = quotes.suggestDevice(lv);
  if (g.intent) acts.push(g.intent);
  if (g.busy) return acts;
  const need = quotes.matureTo(TARGET_MATURITY);
  if (need > 1 && snap.phi > 1) {
    acts.push({ type: 'mature', phi: Math.min(snap.phi * 0.999, need) });
  }
  return acts;
}`;
  }

  if (cardId === 'condense_cycle') {
    const law = String(p.law ?? 'resonate');
    const haloFrac = Number(p.haloFrac ?? 0.15);
    const matureX = Number(p.matureX ?? 4);
    const blankShare = Number(p.blankShare ?? 0.15);
    const sampleTier = p.sampleTier === null ? 'null' : Number(p.sampleTier ?? 0);
    return `// 内置脚本 · 凝聚循环（凝聚样本策略卡）
const LAW = ${JSON.stringify(law)};
const HALO_FRAC = ${haloFrac};
const TARGET_MATURITY = ${matureX};
const BLANK_SHARE = ${blankShare};
const SAMPLE_TIER = ${sampleTier};

function onTick(snap, quotes, mem) {
  const acts = [];
  if (snap.autoAvailable) {
    if (!snap.auto.on || snap.auto.level !== 1) acts.push({ type: 'setAuto', on: true, level: 1 });
  } else if (snap.charge >= 1 - 1e-9) {
    acts.push({ type: 'strike' });
  }
  if (snap.extracting) {
    if (snap.free <= 0) {
      if (snap.struct.halo > 0) acts.push({ type: 'dissolve', kind: 'halo', amount: snap.struct.halo });
      else acts.push({ type: 'settle', sampleTier: SAMPLE_TIER });
    } else if (snap.phi > 1) {
      acts.push({ type: 'mature', phi: snap.phi * 0.999 });
    }
    return acts;
  }
  if (snap.laws.length < 1 && snap.phiEra >= quotes.collapseNeed()) {
    acts.push({ type: 'collapse', law: LAW });
    return acts;
  }
  const g = quotes.suggestDevice(1);
  if (g.intent) acts.push(g.intent);
  if (g.busy) return acts;
  if (snap.era >= 1 && !mem.formed && HALO_FRAC > 0) {
    const amt = snap.Q0 * HALO_FRAC;
    if (snap.free > amt * 1.05 && snap.phi >= quotes.formPhi(amt)) {
      acts.push({ type: 'form', kind: 'halo', amount: amt });
      mem.formed = true;
    }
    return acts;
  }
  const need = quotes.matureTo(TARGET_MATURITY);
  if (need > 1) {
    if (snap.phi > 1) acts.push({ type: 'mature', phi: Math.min(snap.phi * 0.999, need) });
    return acts;
  }
  if (snap.era < 1) return acts;
  const want = Math.min(snap.free / 120, quotes.fluxCap());
  const miss = want - snap.thr;
  if (miss > want * 1e-3) {
    const amt = Math.min(miss, (snap.phi * 0.999) / 3000, (snap.free * 0.99) / quotes.fluxMatterPerUnit());
    if (amt > 0) acts.push({ type: 'buyFlux', amount: amt });
    return acts;
  }
  acts.push({ type: 'setExtract', on: true, blankShare: BLANK_SHARE });
  return acts;
}`;
  }

  if (cardId === 'stellar_cycle') {
    const starTier = String(p.starTier ?? 'main');
    const starFrac = Number(p.starFrac ?? 0.04);
    const matureX = Number(p.matureX ?? 14);
    const blankShare = Number(p.blankShare ?? 0.15);
    const sampleTier = p.sampleTier === null ? 'null' : Number(p.sampleTier ?? 1);
    return `// 内置脚本 · 恒星循环（恒星样本策略卡）
const LAWS = ['conserve', 'selfexc', 'crystal'];
const STAR_TIER = ${JSON.stringify(starTier)};
const STAR_FRAC = ${starFrac};
const TARGET_MATURITY = ${matureX};
const BLANK_SHARE = ${blankShare};
const SAMPLE_TIER = ${sampleTier};

function onTick(snap, quotes, mem) {
  const acts = [];
  if (snap.autoAvailable) {
    if (!snap.auto.on || snap.auto.level !== 1) acts.push({ type: 'setAuto', on: true, level: 1 });
  } else if (snap.charge >= 1 - 1e-9) {
    acts.push({ type: 'strike' });
  }
  if (snap.extracting) {
    if (snap.free <= 0) {
      if (snap.struct.nucleus > 0) acts.push({ type: 'dissolve', kind: 'nucleus', amount: snap.struct.nucleus });
      else if (snap.struct.halo > 0) acts.push({ type: 'dissolve', kind: 'halo', amount: snap.struct.halo });
      else if (snap.stars[STAR_TIER] > 0) acts.push({ type: 'quenchStar', tier: STAR_TIER, amount: snap.stars[STAR_TIER] });
      else acts.push({ type: 'settle', sampleTier: SAMPLE_TIER });
    } else if (snap.phi > 1) {
      acts.push({ type: 'mature', phi: snap.phi * 0.999 });
    }
    return acts;
  }
  if (snap.laws.length < LAWS.length && snap.phiEra >= quotes.collapseNeed()) {
    acts.push({ type: 'collapse', law: LAWS[snap.laws.length] });
    return acts;
  }
  if (snap.era === 1 && snap.laws.length >= LAWS.length) {
    const req = quotes.ascendNeed();
    if (req && snap.maturity + 1e-9 >= req.minMaturity && snap.phiEra >= req.phiEra) {
      acts.push({ type: 'ascend' });
      return acts;
    }
  }
  const g = quotes.suggestDevice(1);
  if (g.intent) acts.push(g.intent);
  if (g.busy) return acts;
  if (snap.era >= 1 && !mem.nuc) {
    const amt = snap.Q0 * 0.25;
    if (snap.phi >= quotes.formPhi(amt) && snap.free > amt * 1.1) {
      acts.push({ type: 'form', kind: 'nucleus', amount: amt });
      mem.nuc = true;
    }
    return acts;
  }
  if (snap.era >= 1 && !mem.halo) {
    const amt = snap.Q0 * 0.25;
    if (snap.phi >= quotes.formPhi(amt) && snap.free > amt * 1.1) {
      acts.push({ type: 'form', kind: 'halo', amount: amt });
      mem.halo = true;
    }
    return acts;
  }
  if (snap.era === 1) {
    const need = quotes.matureTo(4);
    if (need > 1 && snap.phi > 1) acts.push({ type: 'mature', phi: Math.min(snap.phi * 0.999, need) });
    return acts;
  }
  if (snap.era >= 2 && !mem.star) {
    const amt = snap.Q0 * STAR_FRAC;
    if (snap.phi >= quotes.starPhi(STAR_TIER, amt) && snap.free > amt * 1.1) {
      acts.push({ type: 'igniteStar', tier: STAR_TIER, amount: amt });
      mem.star = true;
    }
    return acts;
  }
  const need = quotes.matureTo(TARGET_MATURITY);
  if (need > 1) {
    if (snap.phi > 1) acts.push({ type: 'mature', phi: Math.min(snap.phi * 0.999, need) });
    return acts;
  }
  const want = Math.min(snap.free / 120, quotes.fluxCap());
  const miss = want - snap.thr;
  if (miss > want * 1e-3) {
    const amt = Math.min(miss, (snap.phi * 0.999) / 3000, (snap.free * 0.99) / quotes.fluxMatterPerUnit());
    if (amt > 0) acts.push({ type: 'buyFlux', amount: amt });
    return acts;
  }
  acts.push({ type: 'setExtract', on: true, blankShare: BLANK_SHARE });
  return acts;
}`;
  }

  if (cardId === 'galaxy_cycle') {
    const starFrac = Number(p.starFrac ?? 0.05);
    const nodeFrac = Number(p.nodeFrac ?? 0.05);
    const matureX = Number(p.matureX ?? 24);
    const blankShare = Number(p.blankShare ?? 0.15);
    const sampleTier = p.sampleTier === null ? 'null' : Number(p.sampleTier ?? 2);
    const repeatRuns = Number(p.repeatRuns ?? 2);
    return `// 内置脚本 · 星系循环（星系样本策略卡，含 planRun 轮间调度）
const LAWS = ['conserve', 'selfexc', 'crystal'];
const STAR_FRAC = ${starFrac};
const NODE_FRAC = ${nodeFrac};
const TARGET_MATURITY = ${matureX};
const BLANK_SHARE = ${blankShare};
const SAMPLE_TIER = ${sampleTier};
const MAX_RUNS = ${repeatRuns};

function planRun(econ, lastReport, mem) {
  const done = mem.completedRuns || 0;
  if (done >= MAX_RUNS) return null;
  if ((econ.samples['恒星样本'] || 0) < 120) return null;
  mem.completedRuns = done + 1;
  const augs = [];
  if ((econ.samples['凝聚样本'] || 0) >= 35) augs.push('primer');
  if ((econ.samples['恒星样本'] || 0) >= 165) augs.push('superconduct');
  return { label: '星系循环 #' + (done + 1), Q0: 2e9, supportTier: 2, augments: augs };
}

function onTick(snap, quotes, mem) {
  const acts = [];
  if (snap.autoAvailable) {
    if (!snap.auto.on || snap.auto.level !== 1) acts.push({ type: 'setAuto', on: true, level: 1 });
  } else if (snap.charge >= 1 - 1e-9) {
    acts.push({ type: 'strike' });
  }
  if (snap.extracting) {
    if (snap.free <= 0) {
      for (const k of ['cloud', 'nucleus', 'halo']) {
        if (snap.struct[k] > 0) return [{ type: 'dissolve', kind: k, amount: snap.struct[k] }];
      }
      for (const n of ['feeder', 'relay', 'anchor']) {
        if (snap.galaxy[n] > 0) return [{ type: 'dismantleNode', node: n, amount: snap.galaxy[n] }];
      }
      if (snap.stars.dwarf > 0) return [{ type: 'quenchStar', tier: 'dwarf', amount: snap.stars.dwarf }];
      return [{ type: 'settle', sampleTier: SAMPLE_TIER }];
    }
    if (snap.phi > 1) acts.push({ type: 'mature', phi: snap.phi * 0.999 });
    return acts;
  }
  if (snap.laws.length < LAWS.length && snap.phiEra >= quotes.collapseNeed()) {
    acts.push({ type: 'collapse', law: LAWS[snap.laws.length] });
    return acts;
  }
  if (snap.era < 3 && snap.laws.length >= LAWS.length) {
    const req = quotes.ascendNeed();
    const heavyOk = !req || !req.minHeavyFrac || snap.heavy / snap.Q0 + 1e-9 >= req.minHeavyFrac;
    if (req && snap.maturity + 1e-9 >= req.minMaturity && heavyOk && snap.phiEra >= req.phiEra) {
      acts.push({ type: 'ascend' });
      return acts;
    }
  }
  const g = quotes.suggestDevice(1);
  if (g.intent) acts.push(g.intent);
  if (g.busy) return acts;
  if (snap.era >= 1 && !mem.nuc) {
    const amt = snap.Q0 * 0.2;
    if (snap.phi >= quotes.formPhi(amt)) { acts.push({ type: 'form', kind: 'nucleus', amount: amt }); mem.nuc = true; }
    return acts;
  }
  if (snap.era >= 1 && !mem.halo) {
    const amt = snap.Q0 * 0.2;
    if (snap.phi >= quotes.formPhi(amt)) { acts.push({ type: 'form', kind: 'halo', amount: amt }); mem.halo = true; }
    return acts;
  }
  if (snap.era >= 2 && !mem.star) {
    const amt = snap.Q0 * STAR_FRAC;
    if (snap.phi >= quotes.starPhi('dwarf', amt)) { acts.push({ type: 'igniteStar', tier: 'dwarf', amount: amt }); mem.star = true; }
    return acts;
  }
  if (snap.era >= 3) {
    for (const node of ['anchor', 'feeder', 'relay']) {
      if (!mem['g_' + node]) {
        const amt = snap.Q0 * NODE_FRAC;
        if (snap.phi >= quotes.galaxyPhi(node, amt)) { acts.push({ type: 'buildNode', node, amount: amt }); mem['g_' + node] = true; }
        return acts;
      }
    }
  }
  const targetM = snap.era === 1 ? 4 : snap.era === 2 ? 8 : TARGET_MATURITY;
  const need = quotes.matureTo(targetM);
  if (need > 1) {
    if (snap.phi > 1) acts.push({ type: 'mature', phi: Math.min(snap.phi * 0.999, need) });
    return acts;
  }
  if (snap.era < 3) return acts;
  const want = Math.min(snap.free / 120, quotes.fluxCap());
  const miss = want - snap.thr;
  if (miss > want * 1e-3) {
    const amt = Math.min(miss, (snap.phi * 0.999) / 3000, (snap.free * 0.99) / quotes.fluxMatterPerUnit());
    if (amt > 0) acts.push({ type: 'buyFlux', amount: amt });
    return acts;
  }
  acts.push({ type: 'setExtract', on: true, blankShare: BLANK_SHARE });
  return acts;
}`;
  }

  // horizon_full
  const horizonMode = Number(p.horizonMode ?? 1);
  const matureX = Number(p.matureX ?? 28);
  const blankShare = Number(p.blankShare ?? 0.1);
  const sampleTier = p.sampleTier === null ? 'null' : Number(p.sampleTier ?? 3);
  const repeatRuns = Number(p.repeatRuns ?? 2);
  return `// 内置脚本 · 视界整轮托管（视界样本策略卡，含 planRun 轮间调度）
const LAWS = ['conserve', 'selfexc', 'crystal'];
const HORIZON_MODE = ${horizonMode};
const TARGET_MATURITY = ${matureX};
const BLANK_SHARE = ${blankShare};
const SAMPLE_TIER = ${sampleTier};
const MAX_RUNS = ${repeatRuns};

function planRun(econ, lastReport, mem) {
  const done = mem.completedRuns || 0;
  if (done >= MAX_RUNS) return null;
  if ((econ.samples['星系样本'] || 0) < 180) return null;
  mem.completedRuns = done + 1;
  const augs = [];
  if ((econ.samples['凝聚样本'] || 0) >= 35) augs.push('primer');
  if ((econ.samples['恒星样本'] || 0) >= 45) augs.push('superconduct');
  return { label: '视界托管 #' + (done + 1), Q0: 5e11, supportTier: 3, augments: augs };
}

function onTick(snap, quotes, mem) {
  if (mem.evaporated) return [{ type: 'settle', sampleTier: SAMPLE_TIER }];
  const acts = [];
  if (snap.autoAvailable) {
    if (!snap.auto.on || snap.auto.level !== 1) acts.push({ type: 'setAuto', on: true, level: 1 });
  } else if (snap.charge >= 1 - 1e-9) {
    acts.push({ type: 'strike' });
  }
  if (snap.horizonMode > 0) {
    if (snap.free <= 0) {
      const rem = snap.struct.cloud + snap.struct.nucleus + snap.struct.halo +
        snap.stars.dwarf + snap.stars.main + snap.stars.giant +
        snap.galaxy.feeder + snap.galaxy.relay + snap.galaxy.anchor;
      if (rem > 0) return [{ type: 'devour' }];
      if (snap.horizon > 0) {
        mem.evaporated = true;
        return [{ type: 'evaporateHorizon' }];
      }
      return [{ type: 'settle', sampleTier: SAMPLE_TIER }];
    }
    if (snap.phi > 1) acts.push({ type: 'mature', phi: snap.phi * 0.999 });
    return acts;
  }
  if (snap.laws.length < LAWS.length && snap.phiEra >= quotes.collapseNeed()) {
    acts.push({ type: 'collapse', law: LAWS[snap.laws.length] });
    return acts;
  }
  if (snap.era < 4 && snap.laws.length >= LAWS.length) {
    const req = quotes.ascendNeed();
    const heavyOk = !req || !req.minHeavyFrac || snap.heavy / snap.Q0 + 1e-9 >= req.minHeavyFrac;
    const cohOk = !req || !req.minCohesion || snap.cohesion + 1e-9 >= req.minCohesion;
    if (req && snap.maturity + 1e-9 >= req.minMaturity && heavyOk && cohOk && snap.phiEra >= req.phiEra) {
      acts.push({ type: 'ascend' });
      return acts;
    }
  }
  const g = quotes.suggestDevice(1);
  if (g.intent) acts.push(g.intent);
  if (g.busy) return acts;
  if (snap.era >= 1 && !mem.nuc) {
    const amt = snap.Q0 * 0.2;
    if (snap.phi >= quotes.formPhi(amt)) { acts.push({ type: 'form', kind: 'nucleus', amount: amt }); mem.nuc = true; }
    return acts;
  }
  if (snap.era >= 1 && !mem.halo) {
    const amt = snap.Q0 * 0.2;
    if (snap.phi >= quotes.formPhi(amt)) { acts.push({ type: 'form', kind: 'halo', amount: amt }); mem.halo = true; }
    return acts;
  }
  if (snap.era >= 2 && !mem.star) {
    const amt = snap.Q0 * 0.05;
    if (snap.phi >= quotes.starPhi('dwarf', amt)) { acts.push({ type: 'igniteStar', tier: 'dwarf', amount: amt }); mem.star = true; }
    return acts;
  }
  if (snap.era >= 3) {
    for (const node of ['anchor', 'feeder', 'relay']) {
      if (!mem['g_' + node]) {
        const amt = snap.Q0 * 0.05;
        if (snap.phi >= quotes.galaxyPhi(node, amt)) { acts.push({ type: 'buildNode', node, amount: amt }); mem['g_' + node] = true; }
        return acts;
      }
    }
  }
  if (snap.era >= 4 && snap.horizon <= 0) {
    const amt = snap.Q0 * 0.025;
    if (snap.phi >= quotes.horizonPhi(amt)) acts.push({ type: 'formHorizon', amount: amt });
    return acts;
  }
  const targetM = snap.era === 1 ? 4 : snap.era === 2 ? 8 : snap.era === 3 ? 16 : TARGET_MATURITY;
  const need = quotes.matureTo(targetM);
  if (need > 1) {
    if (snap.phi > 1) acts.push({ type: 'mature', phi: Math.min(snap.phi * 0.999, need) });
    return acts;
  }
  if (snap.era >= 4 && snap.horizon > 0) {
    acts.push({ type: 'setHorizon', mode: HORIZON_MODE, blankShare: BLANK_SHARE });
  }
  return acts;
}`;
}

export function isCardUnlocked(econ, cardId) {
  if (!econ || !econ.automationCore) return false;
  return Array.isArray(econ.strategyCards) && econ.strategyCards.includes(cardId);
}

// 列出全部内置脚本：未解锁的内置脚本不显示源码（source = null）
export function listBuiltinScripts(econ, paramOverrides = {}) {
  return STRATEGY_CARDS.map((card) => {
    const unlocked = isCardUnlocked(econ, card.id);
    return Object.freeze({
      id: card.id,
      tier: card.tier,
      name: card.name,
      cost: card.cost,
      requiresCoreOnly: card.requiresCoreOnly,
      summary: card.summary,
      defaultParams: card.defaultParams,
      unlocked,
      source: unlocked ? renderBuiltinSource(card.id, paramOverrides[card.id] ?? {}) : null,
    });
  });
}

// 获取已解锁内置脚本的源码（未解锁直接拒绝，确保不泄漏源码）
export function getBuiltinScriptSource(econ, cardId, params = {}) {
  const card = strategyCardById(cardId);
  if (!card) throw new Error(`策略卡不存在：${cardId}`);
  if (!econ?.automationCore) throw new Error('尚未安装自动化核心，无法读取内置脚本源码');
  if (!isCardUnlocked(econ, cardId)) throw new Error(`尚未解锁策略卡“${card.name}”，无法查看或运行其源码`);
  return renderBuiltinSource(cardId, params);
}

// 跨环境（含浏览器单文件模式）纯 JS 脚本编译器：屏蔽危险全局标识符并提取 onTick/decide 与 planRun
export function compileBrowserScript(code) {
  if (typeof code !== 'string' || !code.trim()) throw new Error('脚本源码不能为空');
  if (/\b(eval|importScripts)\s*\(|\bimport\s*\(/.test(code)) {
    throw new Error('受控沙盘禁止使用 eval / 动态 import');
  }
  const blocked = [
    'window',
    'document',
    'globalThis',
    'global',
    'self',
    'process',
    'require',
    'module',
    'exports',
    'fetch',
    'XMLHttpRequest',
    'localStorage',
    'sessionStorage',
    'Function',
  ];
  const body = `"use strict";\n${code}\nconst __tick = (typeof onTick === 'function') ? onTick : (typeof decide === 'function' ? decide : null);\nif (!__tick) throw new Error('脚本必须定义 onTick(snap, quotes, memory) 或 decide(snap, quotes, memory) 函数');\nconst __plan = (typeof planRun === 'function') ? planRun : null;\nreturn { onTick: __tick, planRun: __plan };`;
  const factory = new Function(...blocked, body);
  const compiled = factory(...blocked.map(() => undefined));
  return {
    invokeTick(snap, quotes, memory) {
      return compiled.onTick(snap, quotes, memory);
    },
    invokePlan: compiled.planRun
      ? (econSnap, lastReport, memory) => compiled.planRun(econSnap, lastReport, memory)
      : null,
  };
}

// 跨环境沙盘试跑（浏览器与 Node 均可直接调用；Node 端强隔离请使用 script-api.js 的 runPlayerScript）
export function runSandboxScript({
  code = null,
  onTick = null,
  decide = null,
  label = 'custom',
  Q0 = 1e6,
  K = null,
  supportTier = null,
  supportCount = 1,
  augments = [],
  challenge = null,
  seed = null,
  power = 1,
  powerPriorities = null,
  rules = RULES,
  maxSeconds = 4 * 3600,
  checkEvery = 2000,
  memoryLimitBytes = 64 * 1024,
  maxScriptErrors = 50,
  decideEveryTicks = 1,
  compiler = compileBrowserScript,
}) {
  const tickFn = onTick ?? decide;
  if (!code && typeof tickFn !== 'function') throw new Error('必须提供脚本源码或 onTick/decide 函数');
  const compiled = code ? compiler(code) : null;
  const st = createRun({ Q0, K, supportTier, supportCount, augments, challenge, seed, power, powerPriorities, rules });
  const maxTicks = Math.ceil(maxSeconds / rules.dt);
  let timedOut = false;
  let memoryJson = '{}';
  let memory = {};
  const stats = { calls: 0, errors: 0, rollbacks: 0, timedOutCalls: 0, lastError: null };

  while (!st.settled) {
    if (st.t >= maxTicks) {
      timedOut = true;
      step(st, [{ type: 'settle' }]);
      break;
    }
    let intents = [];
    if (st.t % decideEveryTicks === 0 && stats.errors < maxScriptErrors) {
      stats.calls += 1;
      const snap = createSnapshot(st);
      const qApi = createQuoteApi(st);
      try {
        const res = compiled ? compiled.invokeTick(snap, qApi, memory) : tickFn(snap, qApi, memory);
        const serialized = JSON.stringify(memory);
        if (serialized === undefined || utf8ByteLength(serialized) > memoryLimitBytes) {
          throw new Error(`脚本 memory 超出上限（${memoryLimitBytes} 字节）`);
        }
        memoryJson = serialized;
        if (Array.isArray(res)) intents = res.filter((x) => x && typeof x === 'object' && typeof x.type === 'string');
      } catch (err) {
        stats.errors += 1;
        stats.rollbacks += 1;
        if (/timed out/i.test(String(err?.message ?? ''))) stats.timedOutCalls += 1;
        stats.lastError = String(err?.message ?? err);
        memory = JSON.parse(memoryJson);
        intents = [];
      }
    }
    step(st, intents);
    if (st.t % checkEvery === 0) assertLedger(st);
  }
  assertLedger(st);

  const report = buildStrategyReport(st, { timedOut, scriptStats: stats, label });
  return {
    state: st,
    receipt: st.receipt,
    report,
    timedOut,
    scriptStats: Object.freeze({ ...stats }),
    summary: {
      Q0: report.Q0,
      K: report.K,
      seconds: report.seconds,
      recovery: report.recovery,
      era: report.era,
      maturity: report.maturity,
      samples: report.samples,
      sampleName: report.sampleName,
      lossShare: report.matterShare.loss,
      rejected: st.receipt.counts.rejected,
      recoveryPerHour: report.recoveryPerHour,
    },
  };
}
