// 规则核：奇点里的宇宙。无界面、无时钟、无随机。同样的规则、输入和动作序列得到同样的结果。
//
// 两类量：
//   质量 —— BigInt，单位是 1/NQ 个 Q，全程精确对账。
//   势   —— Number。它不是质量，不参与对账。
//
// 质量的去处：
//   投入 = 弥散 + 结构（尘云、晶核、暗晕）+ 抽取口占用 + 已抽取 + 样本胚 + 散失
// “激发态”是可激发质量的一种状态（Number，不超过弥散质量；持有自激时额外计入部分结构质量），不是单独的账目。
//
// 每个 tick 的顺序：
//   1. 依次校验并执行本 tick 的意图。
//   2. 自动击发（如果已开启且蓄能达到设定档位）。
//   3. 冻结本 tick 的生产输入。
//   4. 抽取：弥散质量按通量变成已抽取质量或样本胚，按此刻的提取率记价。
//   5. 蓄能、激发态衰减。
//   6. 入账本 tick 产出的势。新产出的势下一 tick 才能花。

import {
  RULES,
  KINDS,
  STAR_TIERS,
  GALAXY_NODES,
  POWER_DOMAINS,
  lawById,
  starById,
  galaxyNodeById,
  supportByTier,
  augmentById,
  challengeById,
} from './params.js';

const LONG_MAX = 9223372036854775807n;

// 纯确定性字符串哈希 + Mulberry32 PRNG（仅供可选混沌模块使用，绝不调用 Math.random）
function hashSeed(str) {
  let h = 2166136261 >>> 0;
  for (let i = 0; i < str.length; i++) {
    h ^= str.charCodeAt(i);
    h = Math.imul(h, 16777619) >>> 0;
  }
  return h || 1;
}

function mulberry32(seedInt) {
  let a = seedInt >>> 0;
  return () => {
    a = (a + 0x6d2b79f5) >>> 0;
    let t = Math.imul(a ^ (a >>> 15), 1 | a);
    t = (t + Math.imul(t ^ (t >>> 7), 61 | t)) ^ t;
    return ((t ^ (t >>> 14)) >>> 0) / 4294967296;
  };
}

export function deriveChaos(seed) {
  const rng = mulberry32(hashSeed(String(seed ?? 'seed-1')));
  const span = (lo, hi) => Number((lo + (hi - lo) * rng()).toFixed(4));
  return Object.freeze({
    outputMult: span(0.85, 1.18),
    matureCostMult: span(0.85, 1.18),
    structLossMult: span(0.85, 1.18),
    starBurnMult: span(0.85, 1.18),
  });
}

// 分级支撑负载与利用率评估
export function evaluateSupport(R, Q0, supportTier, supportCount = 1) {
  const s = supportByTier(R, supportTier);
  if (!s) throw new Error(`支撑档位不存在：${supportTier}`);
  const q0Num = typeof Q0 === 'bigint' ? Number(Q0) : Number(Q0);
  if (!(q0Num > 0) || !Number.isFinite(q0Num)) throw new Error('Q0 必须为正');
  if (!(supportCount > 0) || !Number.isFinite(supportCount)) throw new Error('支撑数量必须为正');
  const cap = s.nominalQ * supportCount;
  const load = q0Num / cap;
  const eta = 1 / (1 + (load / R.supportLoadMid) ** R.supportLoadExp);
  const K = 1 / eta;
  return Object.freeze({
    tier: s.tier,
    id: s.id,
    name: s.name,
    sample: s.sample,
    nominalQ: cap,
    load,
    eta,
    K,
    canStart: eta >= R.minStartEta,
  });
}

export function createRun({
  Q0,
  K = null,
  supportTier = null,
  supportCount = 1,
  augments = [],
  challenge = null,
  seed = null,
  power = 1,
  powerPriorities = null,
  rules = RULES,
  runId = 'run-1',
}) {
  const R = rules;
  const q0 = toNano(R, Q0);
  if (q0 <= 0n) throw new Error('Q0 必须为正');
  if (!(power >= 0 && power <= 1)) throw new Error('供电满足率必须在 0 到 1 之间');

  const initPriorities = { strike: 1, extract: 1, stars: 1, galaxy: 1, horizon: 1 };
  if (powerPriorities && typeof powerPriorities === 'object') {
    for (const d of POWER_DOMAINS) {
      if (powerPriorities[d] !== undefined) {
        const p = powerPriorities[d];
        if (!Number.isInteger(p) || p < R.priorityMin || p > R.priorityMax) {
          throw new Error(`供电优先级必须是 ${R.priorityMin} 到 ${R.priorityMax} 的整数`);
        }
        initPriorities[d] = p;
      }
    }
  }

  let finalK = K ?? 1;
  let supportInfo = null;
  if (supportTier !== null) {
    supportInfo = evaluateSupport(R, Q0, supportTier, supportCount);
    if (!supportInfo.canStart) {
      throw new Error(`支撑承载不足：当前利用率 ${(supportInfo.eta * 100).toFixed(2)}% 低于启动阈值 ${(R.minStartEta * 100).toFixed(0)}%`);
    }
    finalK = supportInfo.K;
  }
  if (!(finalK >= 1) || !Number.isFinite(finalK)) throw new Error('K 必须是不小于 1 的有限数');

  const augList = Array.isArray(augments) ? [...augments] : [];
  if (augList.length > R.augmentSlots) throw new Error(`最多只能装入 ${R.augmentSlots} 件增强件`);
  if (new Set(augList).size !== augList.length) throw new Error('不能重复装入同一增强件');
  for (const id of augList) {
    if (!augmentById(R, id)) throw new Error(`增强件不存在：${id}`);
  }

  let challengeDef = null;
  if (challenge !== null && challenge !== '') {
    challengeDef = challengeById(R, challenge);
    if (!challengeDef) throw new Error(`挑战架构不存在：${challenge}`);
  }

  const hasChaos = augList.includes('chaos_module');
  const chaosSeed = hasChaos ? String(seed ?? 'seed-1') : null;
  const chaos = hasChaos ? deriveChaos(chaosSeed) : null;

  const initDevices = augList.includes('precharge') ? [8, 8, 4] : R.devices.map(() => 0);
  const initMatureR = 0;

  return {
    R,
    runId,
    Q0: q0,
    K: finalK,
    supportTier: supportInfo ? supportInfo.tier : null,
    supportCount: supportInfo ? supportCount : null,
    augments: Object.freeze(augList),
    challenge: challengeDef ? challengeDef.id : null,
    seed: chaosSeed,
    chaos,
    power,
    powerPriorities: initPriorities,
    paused: false,
    externalSupportBoost: 0,
    t: 0,
    settled: false,
    receipt: null,

    // —— 质量账（BigInt）——
    free: q0, // 弥散质量
    struct: { cloud: 0n, nucleus: 0n, halo: 0n },
    stars: { dwarf: 0n, main: 0n, giant: 0n }, // 恒星质量（时代 2）
    galaxy: { feeder: 0n, relay: 0n, anchor: 0n }, // 星系网络节点质量（时代 3）
    horizon: 0n, // 事件视界黑洞质量（时代 4）
    embedded: 0n, // 抽取口占用
    settledQ: 0n, // 已抽取
    blank: 0n, // 样本胚
    loss: 0n, // 散失
    transferredIn: 0n, // 跨堆接收累计质量（受 maxTransferIn 锁定上限约束）
    transferredOut: 0n, // 跨堆送出累计质量
    maxTransferIn: q0 / 2n, // 开局锁定的最大累计接收额度（不随消耗重发）
    value: 0n, // Σ 抽取量 × 提取率定点值

    // —— 势与宇宙状态（Number）——
    era: 0, // 0 原初，1 凝聚，2 恒星，3 星系，4 视界
    phi: 0,
    phiEra: 0, // 上次坍缩/时代跃迁以来累计产出的势
    charge: 0, // 蓄能，单位：格
    heat: 1, // 过热：上一击的格数，不小于 1
    excited: 0, // 激发态质量（弥散与自激结构的合计，Q）
    excitedFree: 0,
    excitedStruct: 0,
    devices: initDevices,
    auto: { on: false, level: 1 },
    matureR: initMatureR, // 累计成熟投入（已折算）
    laws: [],
    heavy: 0, // 恒星核聚变累计产出的星核素（Q 当量，本轮保留）
    cohesion: 0, // 星系互联累计协同度（无量纲，本轮保留）
    starBurnAcc: { dwarf: 0, main: 0, giant: 0 },

    // —— 抽取与黑洞收束 ——
    thr: 0, // 抽取通量（Q/秒）
    extracting: false,
    blankShare: 0,
    acc: 0,
    horizonMode: 0, // 0 关闭，1/2/3 吸积档位
    horizonAcc: 0,
    emergency: false,
    emergencyAcc: 0,

    counts: { collapse: 0, ascends: 0, ignitions: 0, strikes: 0, overStrikes: 0, rejected: 0 },
    lastRejection: null,
  };
}

// ———————————————————————— 派生量 ————————————————————————

export function toNano(R, q) {
  if (typeof q === 'bigint') return q * R.NQ;
  if (typeof q === 'string') q = Number(q);
  return BigInt(Math.floor(q)) * R.NQ + BigInt(Math.floor((q % 1) * Number(R.NQ)));
}

export function toQ(R, nano) {
  return Number(nano) / Number(R.NQ);
}

export function hasLaw(st, id) {
  return st.laws.includes(id);
}

export function hasAugment(st, id) {
  return st.augments?.includes(id) ?? false;
}

export function lawSlots(st) {
  if (st.challenge === 'singleShot') return 0;
  return st.R.lawSlots + (hasAugment(st, 'fourth_slot') ? 1 : 0);
}

// 时代：0 原初，1 凝聚，2 恒星，3 星系，4 视界。
export function era(st) {
  let e = Math.max(st.era ?? 0, st.laws.length >= 1 ? 1 : 0);
  if (st.challenge === 'singleShot' && e < 1 && maturity(st) + 1e-9 >= st.R.singleShotUnlockMaturity) {
    e = 1;
  }
  return e;
}

// 特征质量：成熟和坍缩的花费按它计
export function mstar(st) {
  const q0 = toQ(st.R, st.Q0);
  return q0 * (q0 / st.R.scaleRef) ** st.R.scaleExp;
}

export function collapseMstar(st) {
  const q0 = toQ(st.R, st.Q0);
  return q0 * (q0 / st.R.scaleRef) ** st.R.collapseExp;
}

export function milestone(st, key) {
  const m = st.R.milestones[key];
  return st.devices[m.kind] >= m.count;
}

export function lossMult(st) {
  return (hasLaw(st, 'conserve') ? st.R.lawConserve : 1) * (hasAugment(st, 'superconduct') ? 1.25 : 1);
}

// 每秒蓄多少格
export function chargeRate(st) {
  const R = st.R;
  return (1 / R.chargeTime) * R.devices[0].mult ** st.devices[0];
}

// 蓄到 c 格时一击激发的质量（Q），不考虑弥散质量的上限
export function strikeAmount(st, c = 1) {
  const R = st.R;
  return R.strikeBase * R.devices[1].mult ** st.devices[1] * (c <= 1 ? c : c ** R.overExp);
}

// 激发态的维持时间（秒）
export function decayTime(st) {
  const R = st.R;
  return (
    R.decayTime *
    R.devices[2].mult ** st.devices[2] *
    (milestone(st, 'steady') ? R.steadyMult : 1)
  );
}

export function maxCharge(st) {
  return milestone(st, 'over') ? st.R.overMax : 1;
}

export function autoAvailable(st) {
  return milestone(st, 'auto') || hasLaw(st, 'selfexc');
}

// 按 c 格一击、蓄满就击的节奏，激发态质量大致稳定在多少（不考虑弥散质量的上限）
export function steadyExcited(st, c = 1) {
  return ((strikeAmount(st, c) * chargeRate(st)) / c) * decayTime(st);
}

export function structQ(st, kind) {
  return toQ(st.R, st.struct[kind]);
}

function structFrac(st, kind) {
  return structQ(st, kind) / toQ(st.R, st.Q0);
}

export function starQ(st, tier) {
  return toQ(st.R, st.stars[tier]);
}

export function totalStarNano(st) {
  return st.stars.dwarf + st.stars.main + st.stars.giant;
}

export function galaxyNodeQ(st, nodeId) {
  return toQ(st.R, st.galaxy[nodeId]);
}

export function totalGalaxyNano(st) {
  return st.galaxy.feeder + st.galaxy.relay + st.galaxy.anchor;
}

export function galaxyStatus(st) {
  const R = st.R;
  const q0 = toQ(R, st.Q0);
  const fFeed = galaxyNodeQ(st, 'feeder') / q0;
  const fRel = galaxyNodeQ(st, 'relay') / q0;
  const fAnc = galaxyNodeQ(st, 'anchor') / q0;
  const link = Math.min(fFeed, fRel, fAnc);
  let bottleneck = null;
  if (fFeed + fRel + fAnc > 0) {
    if (fFeed <= fRel && fFeed <= fAnc) bottleneck = 'feeder';
    else if (fRel <= fFeed && fRel <= fAnc) bottleneck = 'relay';
    else bottleneck = 'anchor';
  }
  const overload = Math.max(0, fFeed + fRel - R.galaxyOverloadRatio * fAnc);
  return {
    link,
    bottleneck,
    overload,
    boost: 1 + R.galaxyLinkBoost * link,
    save: 1 + R.galaxyLinkSave * link,
  };
}

export function heavyMatureFactor(st) {
  const R = st.R;
  const h = st.heavy / toQ(R, st.Q0);
  if (!(h > 0)) return 1;
  return (1 + R.heavyMatureK * h) ** R.heavyMatureExp;
}

export function cohesionMatureFactor(st) {
  const R = st.R;
  if (!(st.cohesion > 0)) return 1;
  return (1 + R.cohesionMatureK * st.cohesion) ** R.cohesionMatureExp;
}

// 分结构相对供电需求：由当前已建/激活结构决定，未激活域需求为 0
export function powerDemands(st) {
  const R = st.R;
  const q0 = toQ(R, st.Q0);
  const devCount = st.devices[0] + st.devices[1] + st.devices[2];
  const structTotalQ = toQ(R, st.struct.cloud + st.struct.nucleus + st.struct.halo);
  const strike = 1 + 0.05 * devCount + 2 * (structTotalQ / q0);
  const extractActive = (st.extracting && st.thr > 0) || st.emergency;
  const extract = extractActive
    ? st.extracting && st.thr > 0
      ? 1.2 + 2.5 * (st.thr / Math.max(1e-9, fluxCap(st)))
      : 0.4
    : 0;
  const starQTotal = toQ(R, totalStarNano(st));
  const stars = starQTotal > 0 ? 1.5 + 8 * (starQTotal / q0) : 0;
  const galaxyQTotal = toQ(R, totalGalaxyNano(st));
  const galaxy = galaxyQTotal > 0 ? 1.2 + 6 * (galaxyQTotal / q0) : 0;
  const horizon = st.horizonMode > 0 && st.horizon > 0n ? 1.5 + 0.8 * st.horizonMode : 0;
  const total = strike + extract + stars + galaxy + horizon;
  return { strike, extract, stars, galaxy, horizon, total };
}

// 按结构优先级（1 最高 ~ 5 最低）分配供电：给够满速（上限 1），欠压时高优先级优先、同级等比、低级停工不退化
export function powerAllocation(st) {
  const R = st.R;
  const demands = powerDemands(st);
  const ratios = { strike: 0, extract: 0, stars: 0, galaxy: 0, horizon: 0 };
  if (st.power <= 0 || demands.total <= 0) {
    return { ...ratios, demands, totalDemand: demands.total, available: 0 };
  }
  if (st.power >= 1) {
    for (const d of POWER_DOMAINS) ratios[d] = demands[d] > 0 ? 1 : 0;
    return { ...ratios, demands, totalDemand: demands.total, available: demands.total };
  }
  let avail = st.power * demands.total;
  const prios = st.powerPriorities ?? { strike: 1, extract: 1, stars: 1, galaxy: 1, horizon: 1 };
  for (let p = R.priorityMin; p <= R.priorityMax; p++) {
    const group = POWER_DOMAINS.filter((d) => demands[d] > 0 && (prios[d] ?? 1) === p);
    if (group.length === 0) continue;
    const groupDemand = group.reduce((s, d) => s + demands[d], 0);
    if (avail >= groupDemand) {
      for (const d of group) ratios[d] = 1;
      avail -= groupDemand;
    } else if (avail > 0) {
      const share = avail / groupDemand;
      for (const d of group) ratios[d] = share;
      avail = 0;
    } else {
      for (const d of group) ratios[d] = 0;
    }
  }
  return { ...ratios, demands, totalDemand: demands.total, available: st.power * demands.total };
}

export function starIncome(st) {
  const R = st.R;
  const alloc = powerAllocation(st);
  const pStars = alloc.stars;
  if (pStars <= 0) return 0;
  const scale = mstar(st) / toQ(R, st.Q0);
  const gs = galaxyStatus(st);
  const effLink = gs.link * alloc.galaxy;
  const boost = 1 + R.galaxyLinkBoost * effLink;
  const augMult = (hasAugment(st, 'superconduct') ? 1.45 : 1) * (hasAugment(st, 'overclock_core') ? 1.8 : 1);
  const supMult = 1 + Math.max(0, st.externalSupportBoost ?? 0);
  let total = 0;
  for (const s of R.stars) {
    const q = starQ(st, s.id);
    if (q > 0) total += q * s.burnRate * s.phiYield * scale * boost * augMult * supMult * pStars;
  }
  return total;
}

export function outputMult(st) {
  return baseOutputMult(st) * (1 + st.R.overGain * (st.heat - 1));
}

function baseOutputMult(st) {
  const R = st.R;
  const augMult = (hasAugment(st, 'superconduct') ? 1.45 : 1) * (hasAugment(st, 'primer') ? 0.92 : 1);
  const chaosMult = st.chaos ? st.chaos.outputMult : 1;
  const supMult = 1 + Math.max(0, st.externalSupportBoost ?? 0);
  return (1 + R.haloK * structFrac(st, 'halo')) * (hasLaw(st, 'resonate') ? R.lawResonate : 1) * augMult * chaosMult * supMult;
}

// 每秒产出的常规势（激发态与尘云）
export function income(st) {
  const R = st.R;
  const pStrike = powerAllocation(st).strike;
  const legacyAfterglow = R.legacyU4 && hasLaw(st, 'afterglow') ? 0.5 * toQ(R, st.settledQ) : 0;
  return R.e0 * (st.excited + R.cloudYield * structQ(st, 'cloud') + legacyAfterglow) * outputMult(st) * pStrike;
}

// 每秒总势产出（常规势 + 恒星核聚变势）
export function totalIncome(st) {
  return income(st) + starIncome(st);
}

// 成熟度
export function maturity(st) {
  return Math.log2(1 + st.matureR / (st.R.r0 * mstar(st)));
}

// 成熟的花费倍率：投入 1 势，计入 1 ÷ 倍率 的成熟投入
export function matureCostMult(st) {
  const R = st.R;
  const chaosMult = st.chaos ? st.chaos.matureCostMult : 1;
  const primerMult = hasAugment(st, 'primer') ? 0.75 : 1;
  return (
    ((hasLaw(st, 'crystal') ? R.lawCrystal : 1) * primerMult * chaosMult) /
    ((1 + R.nucleusK * structFrac(st, 'nucleus')) * heavyMatureFactor(st) * cohesionMatureFactor(st))
  );
}

// 提取率，严格小于 C
export function grade(st) {
  const x = maturity(st);
  return (st.R.C * x) / (x + st.R.h);
}

function gradeInt(st) {
  const R = st.R;
  const scale = Number(R.GRADE_SCALE);
  // 提取率在数学上严格小于 C。下面的 min 只防浮点舍入恰好取到 C，不改变任何可达结果。
  return BigInt(Math.min(Math.floor(grade(st) * scale), Math.floor(R.C * scale) - 1));
}

// 当前可被激发的质量上限
export function excitationCap(st) {
  const free = toQ(st.R, st.free);
  if (!hasLaw(st, 'selfexc')) return free;
  const structure = st.struct.cloud + st.struct.nucleus + st.struct.halo;
  return free + st.R.selfexcShare * toQ(st.R, structure);
}

// 下一次坍缩需要本时代累计多少势
export function collapseNeed(st) {
  const R = st.R;
  const disc = (hasAugment(st, 'superconduct') ? 0.8 : 1) * (hasAugment(st, 'fourth_slot') && st.laws.length >= 2 ? 0.5 : 1);
  return R.collapseRef * collapseMstar(st) * R.collapseGrowth ** st.laws.length * disc;
}

// 时代跃迁需求（1→2 恒星；2→3 星系；3→4 视界）
export function ascendNeed(st) {
  const cur = era(st);
  const disc = hasAugment(st, 'superconduct') ? 0.8 : 1;
  if (cur === 1) {
    if (st.challenge === 'starless') return null;
    return { targetEra: 2, minMaturity: st.R.starAscendMaturity, phiEra: st.R.starAscendRef * collapseMstar(st) * disc };
  }
  if (cur === 2) {
    return {
      targetEra: 3,
      minMaturity: st.R.galaxyAscendMaturity,
      minHeavyFrac: st.R.galaxyAscendHeavyFrac,
      phiEra: st.R.galaxyAscendRef * collapseMstar(st) * disc,
    };
  }
  if (cur === 3) {
    return {
      targetEra: 4,
      minMaturity: st.R.horizonAscendMaturity,
      minCohesion: st.R.horizonAscendCohesion,
      phiEra: st.R.horizonAscendRef * collapseMstar(st) * disc,
    };
  }
  return null;
}

export function horizonPhiCost(st, amount) {
  const frac = amount / toQ(st.R, st.Q0);
  return (st.R.horizonPhiBase + st.R.horizonPhiRate * frac) * collapseMstar(st);
}

export function horizonRate(st, modeId = st.horizonMode) {
  if (!modeId || st.horizon <= 0n) return 0;
  const m = st.R.horizonModes.find((x) => x.id === modeId);
  if (!m) return 0;
  const q0 = toQ(st.R, st.Q0);
  const hFrac = toQ(st.R, st.horizon) / q0;
  const scale = Math.min(1, hFrac / st.R.horizonFullFrac);
  return (q0 / m.tau) * scale;
}

// 点燃指定档位恒星需要消耗的势
export function starPhiCost(st, tierId, amount) {
  const s = starById(st.R, tierId);
  if (!s) return Infinity;
  const frac = amount / toQ(st.R, st.Q0);
  return (s.phiBase + st.R.starPhiRate * frac) * collapseMstar(st);
}

// 建造星系节点需要消耗的势
export function galaxyPhiCost(st, nodeId, amount) {
  const n = galaxyNodeById(st.R, nodeId);
  if (!n) return Infinity;
  const frac = amount / toQ(st.R, st.Q0);
  return (n.phiBase + st.R.galaxyPhiRate * frac) * collapseMstar(st);
}

export function devicePrice(st, j, count = 1) {
  const d = st.R.devices[j];
  const first = d.base * d.growth ** st.devices[j];
  return (first * (d.growth ** count - 1)) / (d.growth - 1);
}

export function fluxCap(st) {
  return toQ(st.R, st.Q0) / st.R.tauMin;
}

// 凝聚 amount（Q）结构需要消耗的势：成核势垒 + 比例势耗，按坍缩特征质量缩放
export function formPhiCost(st, amount) {
  const base = st.R.formPhiBase ?? 0;
  const rate = st.R.formPhiRate ?? 0;
  if (base === 0 && rate === 0) return 0;
  const frac = amount / toQ(st.R, st.Q0);
  return (base + rate * frac) * collapseMstar(st);
}

function primerLossFactor(st) {
  return hasAugment(st, 'primer') ? 0.55 : 1;
}

function structLossFactor(st) {
  return primerLossFactor(st) * (st.chaos ? st.chaos.structLossMult : 1);
}

export const quote = {
  // 把成熟度提到 x 还要花多少势
  matureTo: (st, x) => Math.max(0, st.R.r0 * mstar(st) * (2 ** x - 1) - st.matureR) * matureCostMult(st),
  fluxMatterPerUnit: (st) => st.R.gamma * st.K,
  formPhi: (st, amount) => formPhiCost(st, amount),
  formLoss: (st) => Math.min(1, st.R.formLoss * st.K * lossMult(st) * structLossFactor(st)),
  dissolveLoss: (st) => Math.min(1, st.R.dissolveLoss * lossMult(st) * structLossFactor(st)),
  collapseLoss: (st) => {
    if (hasAugment(st, 'fourth_slot') && st.laws.length >= 2) return 0;
    return Math.min(1, st.R.collapseLoss * lossMult(st) * primerLossFactor(st));
  },
  starPhi: (st, tierId, amount) => starPhiCost(st, tierId, amount),
  starIgniteLoss: (st) => Math.min(1, st.R.starIgniteLoss * st.K * lossMult(st) * primerLossFactor(st)),
  starQuenchLoss: (st) => Math.min(1, st.R.starQuenchLoss * lossMult(st) * primerLossFactor(st)),
  galaxyPhi: (st, nodeId, amount) => galaxyPhiCost(st, nodeId, amount),
  galaxyBuildLoss: (st) => Math.min(1, st.R.galaxyBuildLoss * st.K * lossMult(st) * primerLossFactor(st)),
  galaxyDismantleLoss: (st) => Math.min(1, st.R.galaxyDismantleLoss * lossMult(st) * primerLossFactor(st)),
  horizonPhi: (st, amount) => horizonPhiCost(st, amount),
  horizonFormLoss: (st) => Math.min(1, st.R.horizonFormLoss * st.K * lossMult(st) * primerLossFactor(st)),
  horizonDevourLoss: (st) => Math.min(1, st.R.horizonDevourLoss * lossMult(st) * primerLossFactor(st)),
  horizonEvapLoss: (st) => Math.min(1, st.R.horizonEvapLoss * lossMult(st) * primerLossFactor(st)),
  // 过热时弥散质量每秒散失的比例
  burnRate: (st, h = st.heat) => (h > 1 ? st.R.overBurnRate * (h - 1) * lossMult(st) : 0),
  bookedPoints: (st) => (st.value * BigInt(st.R.P)) / (st.R.NQ * st.R.GRADE_SCALE),
};

// ———————————————————————— 动作 ————————————————————————

function reject(reason) {
  return { ok: false, reason };
}
const OK = { ok: true };

function clampExcited(st) {
  const free = toQ(st.R, st.free);
  const structCap = hasLaw(st, 'selfexc')
    ? st.R.selfexcShare * toQ(st.R, st.struct.cloud + st.struct.nucleus + st.struct.halo)
    : 0;
  st.excitedFree = Math.min(st.excitedFree, free);
  st.excitedStruct = Math.min(st.excitedStruct, structCap);
  st.excited = st.excitedFree + st.excitedStruct;
}

function nano(st, q) {
  return BigInt(Math.floor(q * Number(st.R.NQ)));
}

function doStrike(st) {
  const R = st.R;
  const c = st.charge;
  const freeRoom = Math.max(0, toQ(R, st.free) - st.excitedFree);
  const structure = st.struct.cloud + st.struct.nucleus + st.struct.halo;
  const structCap = hasLaw(st, 'selfexc') ? R.selfexcShare * toQ(R, structure) : 0;
  const structRoom = Math.max(0, structCap - st.excitedStruct);
  const added = Math.max(0, Math.min(strikeAmount(st, c), freeRoom + structRoom));
  const toFree = Math.min(added, freeRoom);
  st.excitedFree += toFree;
  st.excitedStruct += Math.min(added - toFree, structRoom);
  st.excited = st.excitedFree + st.excitedStruct;
  st.charge = 0;
  st.counts.strikes += 1;
  st.heat = Math.max(1, c);
  if (c > 1 + 1e-9) st.counts.overStrikes += 1;
  return { ok: true, excited: added, charge: c };
}

const handlers = {
  // 击发：把蓄的能打进宇宙，激发一部分弥散质量
  strike(st) {
    if (st.charge < st.R.minStrike) return reject('蓄能不足');
    return doStrike(st);
  },

  setAuto(st, { on, level = 1 }) {
    if (on && !autoAvailable(st)) return reject(`需要 ${st.R.milestones.auto.count} 个电容，或持有规律“自激”`);
    if (!(level >= st.R.minStrike) || level > maxCharge(st) + 1e-9) return reject('档位超出当前可蓄的范围');
    st.auto = { on: Boolean(on), level };
    return OK;
  },

  buyDevice(st, { kind: j, count = 1 }) {
    if (!Number.isInteger(j) || j < 0 || j >= st.R.devices.length) return reject('装置不存在');
    if (!Number.isInteger(count) || count < 1 || count > 1000) return reject('数量无效');
    const price = devicePrice(st, j, count);
    if (price > st.phi) return reject('势不足');
    st.phi -= price;
    st.devices[j] += count;
    return OK;
  },

  // 成熟：投入势，提高成熟度。坍缩时保留。
  mature(st, { phi }) {
    if (!(phi > 0) || !Number.isFinite(phi)) return reject('数量无效');
    if (phi > st.phi) return reject('势不足');
    st.phi -= phi;
    st.matureR += phi / matureCostMult(st);
    return OK;
  },

  // 坍缩重启：清掉装置、蓄能、激发态和势，换一条规律
  collapse(st, { law }) {
    const R = st.R;
    if (st.challenge === 'singleShot') return reject('单次宇宙禁止坍缩重启');
    if (!lawById(R, law)) return reject('规律不存在');
    if (hasLaw(st, law)) return reject('已经持有这条规律');
    if (st.laws.length >= lawSlots(st)) return reject('规律已满');
    if (st.phiEra < collapseNeed(st)) return reject('本时代累计的势不足');
    const scattered = nano(st, toQ(R, st.free) * quote.collapseLoss(st));
    st.free -= scattered;
    st.loss += scattered;
    if (!(R.legacyU4 && hasLaw(st, 'selfexc'))) {
      st.devices = hasAugment(st, 'precharge') ? [4, 4, 2] : R.devices.map(() => 0);
    }
    st.charge = 0;
    st.heat = 1;
    st.excited = 0;
    st.excitedFree = 0;
    st.excitedStruct = 0;
    st.phi = 0;
    st.phiEra = 0;
    st.laws.push(law);
    if (st.era < 1) st.era = 1;
    if (!autoAvailable(st)) st.auto.on = false;
    if (st.auto.level > maxCharge(st)) st.auto.level = 1;
    st.counts.collapse += 1;
    return { ok: true, scattered: toQ(R, scattered) };
  },

  // 时代跃迁（凝聚 → 恒星 → 星系 → 视界）
  ascend(st) {
    const R = st.R;
    if (st.challenge === 'starless' && era(st) >= 1) return reject('无星宇宙禁止进入恒星时代');
    const req = ascendNeed(st);
    if (!req) return reject(era(st) < 1 ? '要先进入凝聚时代' : '已经到达当前最高时代');
    if (maturity(st) + 1e-9 < req.minMaturity) return reject(`成熟度需达到 ${req.minMaturity} 级`);
    if (req.minHeavyFrac && st.heavy / toQ(R, st.Q0) + 1e-9 < req.minHeavyFrac) {
      return reject(`星核素密度需达到 ${(req.minHeavyFrac * 100).toFixed(1)}%`);
    }
    if (req.minCohesion && st.cohesion + 1e-9 < req.minCohesion) {
      return reject(`星系协同度需达到 ${req.minCohesion.toFixed(2)}`);
    }
    if (st.phiEra < req.phiEra) return reject('本时代累计的势不足');
    const scattered = nano(st, toQ(R, st.free) * quote.collapseLoss(st));
    st.free -= scattered;
    st.loss += scattered;
    st.devices = hasAugment(st, 'precharge') ? [4, 4, 2] : R.devices.map(() => 0);
    st.charge = 0;
    st.heat = 1;
    st.excited = 0;
    st.excitedFree = 0;
    st.excitedStruct = 0;
    st.phi = 0;
    st.phiEra = 0;
    st.era = req.targetEra;
    if (!autoAvailable(st)) st.auto.on = false;
    if (st.auto.level > maxCharge(st)) st.auto.level = 1;
    st.counts.ascends += 1;
    return { ok: true, era: st.era, scattered: toQ(R, scattered) };
  },

  // 点燃恒星：消耗弥散质量与势，按档位进入恒星核聚变池
  igniteStar(st, { tier, amount }) {
    if (st.challenge === 'starless') return reject('无星宇宙禁止点燃恒星');
    if (era(st) < 2) return reject('要先进入恒星时代');
    if (!STAR_TIERS.includes(tier)) return reject('恒星档位不存在');
    if (!(amount > 0) || !Number.isFinite(amount)) return reject('数量无效');
    const take = nano(st, amount);
    if (take > st.free) return reject('弥散质量不足');
    const phiCost = starPhiCost(st, tier, amount);
    if (phiCost > st.phi) return reject('势不足');
    const lost = nano(st, amount * quote.starIgniteLoss(st));
    st.phi -= phiCost;
    st.free -= take;
    st.stars[tier] += take - lost;
    st.loss += lost;
    st.counts.ignitions += 1;
    clampExcited(st);
    return OK;
  },

  // 熄灭恒星：将未烧完的恒星质量回收为弥散质量，承担强制熄灭散失
  quenchStar(st, { tier, amount }) {
    if (!STAR_TIERS.includes(tier)) return reject('恒星档位不存在');
    if (!(amount > 0) || !Number.isFinite(amount)) return reject('数量无效');
    let take = nano(st, amount);
    if (take > st.stars[tier]) {
      if (take - st.stars[tier] > st.R.NQ / 1000n) return reject('该档位恒星没有这么多质量');
      take = st.stars[tier];
    }
    if (take <= 0n) return reject('该档位没有运行中的恒星');
    const lost = nano(st, toQ(st.R, take) * quote.starQuenchLoss(st));
    st.stars[tier] -= take;
    st.free += take - lost;
    st.loss += lost;
    return OK;
  },

  // 建造星系网络节点（时代 3）
  buildNode(st, { node, amount }) {
    if (era(st) < 3) return reject('要先进入星系时代');
    if (!GALAXY_NODES.includes(node)) return reject('节点类型不存在');
    if (!(amount > 0) || !Number.isFinite(amount)) return reject('数量无效');
    const take = nano(st, amount);
    if (take > st.free) return reject('弥散质量不足');
    const phiCost = galaxyPhiCost(st, node, amount);
    if (phiCost > st.phi) return reject('势不足');
    const lost = nano(st, amount * quote.galaxyBuildLoss(st));
    st.phi -= phiCost;
    st.free -= take;
    st.galaxy[node] += take - lost;
    st.loss += lost;
    clampExcited(st);
    return OK;
  },

  // 拆解星系网络节点，回收为弥散质量
  dismantleNode(st, { node, amount }) {
    if (!GALAXY_NODES.includes(node)) return reject('节点类型不存在');
    if (!(amount > 0) || !Number.isFinite(amount)) return reject('数量无效');
    let take = nano(st, amount);
    if (take > st.galaxy[node]) {
      if (take - st.galaxy[node] > st.R.NQ / 1000n) return reject('该节点没有这么多质量');
      take = st.galaxy[node];
    }
    if (take <= 0n) return reject('该节点尚未建造');
    const lost = nano(st, toQ(st.R, take) * quote.galaxyDismantleLoss(st));
    st.galaxy[node] -= take;
    st.free += take - lost;
    st.loss += lost;
    return OK;
  },

  // 凝成黑洞事件视界种子（时代 4）
  formHorizon(st, { amount }) {
    if (era(st) < 4) return reject('要先进入视界时代');
    if (!(amount > 0) || !Number.isFinite(amount)) return reject('数量无效');
    const take = nano(st, amount);
    if (take > st.free) return reject('弥散质量不足');
    const phiCost = horizonPhiCost(st, amount);
    if (phiCost > st.phi) return reject('势不足');
    const lost = nano(st, amount * quote.horizonFormLoss(st));
    st.phi -= phiCost;
    st.free -= take;
    st.horizon += take - lost;
    st.loss += lost;
    clampExcited(st);
    return OK;
  },

  // 设置黑洞吸积档位（0 停止，1 温和 / 2 均衡 / 3 极速）
  setHorizon(st, { mode = 0, blankShare = st.blankShare }) {
    if (era(st) < 4) return reject('要先进入视界时代');
    if (mode !== 0 && st.horizon <= 0n) return reject('需要先凝成事件视界黑洞');
    if (![0, 1, 2, 3].includes(mode)) return reject('吸积档位无效');
    if (!(blankShare >= 0 && blankShare <= 1)) return reject('比例无效');
    st.horizonMode = mode;
    st.blankShare = blankShare;
    return OK;
  },

  // 终极吞噬：低损耗一键将剩余凝聚结构、恒星与星系节点转为可吸积的弥散质量
  devour(st) {
    if (era(st) < 4) return reject('要先进入视界时代');
    if (st.horizon <= 0n) return reject('需要先凝成事件视界黑洞');
    const totalStruct = st.struct.cloud + st.struct.nucleus + st.struct.halo;
    const totalStars = totalStarNano(st);
    const totalGalaxy = totalGalaxyNano(st);
    const total = totalStruct + totalStars + totalGalaxy;
    if (total <= 0n) return reject('没有可吞噬的结构、恒星或星系节点');
    const lost = nano(st, toQ(st.R, total) * quote.horizonDevourLoss(st));
    for (const k of KINDS) st.struct[k] = 0n;
    for (const t of STAR_TIERS) st.stars[t] = 0n;
    for (const n of GALAXY_NODES) st.galaxy[n] = 0n;
    st.free += total - lost;
    st.loss += lost;
    clampExcited(st);
    return { ok: true, reclaimed: toQ(st.R, total - lost) };
  },

  // 黑洞蒸发收尾：将事件视界核质量按当前提取率收束为最终产出
  evaporateHorizon(st) {
    if (era(st) < 4) return reject('要先进入视界时代');
    if (st.horizon <= 0n) return reject('没有可蒸发的事件视界黑洞');
    const total = st.horizon;
    const lost = nano(st, toQ(st.R, total) * quote.horizonEvapLoss(st));
    const usable = total - lost;
    const toBlank = (usable * BigInt(Math.round(st.blankShare * 1e6))) / 1000000n;
    const toSettle = usable - toBlank;
    st.horizon = 0n;
    st.horizonMode = 0;
    st.loss += lost;
    st.blank += toBlank;
    st.settledQ += toSettle;
    st.value += toSettle * gradeInt(st);
    return OK;
  },

  // 凝聚：把弥散质量变成结构
  form(st, { kind, amount }) {
    if (era(st) < 1) return reject('要先完成一次坍缩，进入凝聚时代');
    if (!KINDS.includes(kind)) return reject('结构不存在');
    if (!(amount > 0) || !Number.isFinite(amount)) return reject('数量无效');
    const take = nano(st, amount);
    if (take > st.free) return reject('弥散质量不足');
    const phiCost = formPhiCost(st, amount);
    if (phiCost > st.phi) return reject('势不足');
    const lost = nano(st, amount * quote.formLoss(st));
    st.phi -= phiCost;
    st.free -= take;
    st.struct[kind] += take - lost;
    st.loss += lost;
    clampExcited(st);
    return OK;
  },

  // 溶解：把结构变回弥散质量
  dissolve(st, { kind, amount }) {
    if (!KINDS.includes(kind)) return reject('结构不存在');
    if (!(amount > 0) || !Number.isFinite(amount)) return reject('数量无效');
    let take = nano(st, amount);
    // 允许“全部溶解”时有 1 个最小单位以内的舍入差
    if (take > st.struct[kind]) {
      if (take - st.struct[kind] > st.R.NQ / 1000n) return reject('这种结构没有这么多');
      take = st.struct[kind];
    }
    if (take <= 0n) return reject('这种结构没有质量');
    const lost = nano(st, toQ(st.R, take) * quote.dissolveLoss(st));
    st.struct[kind] -= take;
    st.free += take - lost;
    st.loss += lost;
    clampExcited(st);
    return OK;
  },

  // 扩建抽取口
  buyFlux(st, { amount }) {
    if (era(st) < 1) return reject('要先完成一次坍缩，进入凝聚时代');
    if (!(amount > 0) || !Number.isFinite(amount)) return reject('数量无效');
    if (amount > fluxCap(st) - st.thr + 1e-9) return reject('超过抽取通量上限');
    const price = st.R.pt * amount;
    if (price > st.phi) return reject('势不足');
    const embed = nano(st, st.R.gamma * amount);
    const cost = BigInt(Math.ceil(st.R.gamma * amount * st.K * Number(st.R.NQ)));
    if (cost > st.free) return reject('弥散质量不足');
    st.phi -= price;
    st.free -= cost;
    st.embedded += embed;
    st.loss += cost - embed;
    st.thr += amount;
    clampExcited(st);
    return OK;
  },

  setExtract(st, { on, blankShare = 0 }) {
    if (era(st) < 1) return reject('要先完成一次坍缩，进入凝聚时代');
    if (!(blankShare >= 0 && blankShare <= 1)) return reject('比例无效');
    st.extracting = Boolean(on);
    st.blankShare = blankShare;
    return OK;
  },

  setEmergency(st, { on }) {
    st.emergency = Boolean(on);
    return OK;
  },

  setPower(st, { power }) {
    if (!(power >= 0 && power <= 1) || !Number.isFinite(power)) return reject('供电满足率必须在 0 到 1 之间（供电不加速）');
    st.power = power;
    return OK;
  },

  setPriority(st, { target = null, priority = null, priorities = null }) {
    const R = st.R;
    const updates = [];
    if (priorities && typeof priorities === 'object') {
      for (const [k, v] of Object.entries(priorities)) updates.push([k, v]);
    } else {
      updates.push([target, priority]);
    }
    if (updates.length === 0) return reject('未指定供电优先级目标');
    for (const [k, v] of updates) {
      if (!POWER_DOMAINS.includes(k)) return reject(`供电域不存在：${k}`);
      if (!Number.isInteger(v) || v < R.priorityMin || v > R.priorityMax) {
        return reject(`供电优先级必须是 ${R.priorityMin} 到 ${R.priorityMax} 的整数`);
      }
    }
    for (const [k, v] of updates) st.powerPriorities[k] = v;
    return OK;
  },

  setPaused(st, { paused }) {
    st.paused = Boolean(paused);
    return OK;
  },

  settle(st, { sampleTier = null }) {
    return settle(st, sampleTier);
  },
};

// 最终结算：只发生一次。重复调用返回同一份收据。
function settle(st, sampleTier) {
  const R = st.R;
  if (st.settled) return { ok: true, receipt: st.receipt, repeated: true };
  const points = quote.bookedPoints(st);
  if (points > LONG_MAX) throw new Error('点数超出 long 范围：P 的标定与最大投料量不一致');
  const denomQ = toQ(R, st.Q0 + st.transferredIn);
  const recovery = Number(points) / (R.P * denomQ);

  let samples = 0n;
  let sampleName = null;
  if (sampleTier === 'special' || (typeof sampleTier === 'string' && sampleTier.length > 0)) {
    if (!st.challenge) return reject('普通宇宙无法带出特殊样本');
    const ch = challengeById(R, st.challenge);
    if (sampleTier !== 'special' && sampleTier !== ch.id) return reject('只能带出当前挑战架构的特殊样本');
    if (ch.id !== 'singleShot' && era(st) < 1) return reject('需先进入凝聚时代才可结算特殊样本');
    if (ch.minMaturity && maturity(st) + 1e-9 < ch.minMaturity) {
      return reject(`带出${ch.sampleName}需成熟度达到 ${ch.minMaturity} 级`);
    }
    if (ch.minRecovery && recovery + 1e-9 < ch.minRecovery) {
      return reject(`带出${ch.sampleName}需回收率达到 ${(ch.minRecovery * 100).toFixed(0)}%`);
    }
    samples = st.blank / (BigInt(Math.round(ch.sampleRate)) * R.NQ);
    sampleName = ch.sampleName;
  } else if (sampleTier !== null) {
    if (!Number.isInteger(sampleTier) || sampleTier < 0 || sampleTier >= R.sampleRate.length) {
      return reject('样本级别不存在');
    }
    if (era(st) < sampleTier + 1) return reject('这个宇宙没有到过这个时代');
    samples = st.blank / (BigInt(Math.round(R.sampleRate[sampleTier])) * R.NQ);
    sampleName = R.sampleNames[sampleTier];
  }

  const inStruct = st.struct.cloud + st.struct.nucleus + st.struct.halo;
  const inStars = totalStarNano(st);
  const inGalaxy = totalGalaxyNano(st);
  st.receipt = Object.freeze({
    runId: st.runId,
    rulesVersion: R.version,
    ticks: st.t,
    seconds: st.t * R.dt,
    points,
    sampleTier,
    sampleName,
    samples,
    recovery,
    era: era(st),
    maturity: maturity(st),
    heavy: st.heavy,
    cohesion: st.cohesion,
    supportTier: st.supportTier,
    augments: st.augments,
    challenge: st.challenge,
    seed: st.seed,
    chaos: st.chaos,
    laws: Object.freeze([...st.laws]),
    matter: Object.freeze({
      Q0: st.Q0,
      transferredIn: st.transferredIn,
      transferredOut: st.transferredOut,
      settled: st.settledQ,
      blank: st.blank,
      loss: st.loss,
      discardedFree: st.free,
      discardedStruct: inStruct,
      discardedStars: inStars,
      discardedGalaxy: inGalaxy,
      discardedHorizon: st.horizon,
      discardedEmbedded: st.embedded,
    }),
    counts: Object.freeze({ ...st.counts }),
  });
  st.settled = true;
  return { ok: true, receipt: st.receipt };
}

// ———————————————————————— 推进 ————————————————————————

export function act(st, intent) {
  if (st.settled && intent.type !== 'settle') return reject('本轮已结算');
  const handler = handlers[intent.type];
  if (!handler) return reject('未知动作');
  const result = handler(st, intent);
  if (!result.ok) {
    st.counts.rejected += 1;
    st.lastRejection = { t: st.t, intent, reason: result.reason };
  }
  return result;
}

export function step(st, intents = []) {
  const R = st.R;
  const results = [];
  const n = Math.min(intents.length, R.maxIntentsPerTick);
  for (let i = 0; i < n; i++) results.push(act(st, intents[i]));
  for (let i = n; i < intents.length; i++) {
    st.counts.rejected += 1;
    results.push(reject('超过每 tick 的动作上限'));
  }
  if (st.settled || st.paused) return results;
  // 断电（power === 0）：现实时间推进，但内部冻结不做功也不白烧料
  if (st.power <= 0) {
    st.t += 1;
    return results;
  }

  // 冻结本 tick 的分结构供电分配（高优先级先满速，同级等比，低级停工不退化）
  const alloc = powerAllocation(st);
  const pStrike = alloc.strike;
  const pExtract = alloc.extract;
  const pStars = alloc.stars;
  const pGalaxy = alloc.galaxy;
  const pHorizon = alloc.horizon;

  // 自动击发（击发域有电时才触发）
  if (pStrike > 0 && st.auto.on && autoAvailable(st) && st.charge >= Math.min(st.auto.level, maxCharge(st)) - 1e-9) doStrike(st);

  const nq = Number(R.NQ);
  const legacyAfterglow = R.legacyU4 && hasLaw(st, 'afterglow') ? 0.5 * toQ(R, st.settledQ) : 0;
  let produced = R.e0 * (st.excited + R.cloudYield * structQ(st, 'cloud') + legacyAfterglow) * outputMult(st) * pStrike * R.dt;

  // 抽取
  if (pExtract > 0 && st.extracting && st.thr > 0 && st.free > 0n) {
    st.acc += st.thr * R.dt * pExtract * nq;
    const whole = Math.floor(st.acc);
    if (whole >= 1) {
      st.acc -= whole;
      let amount = BigInt(whole);
      if (amount > st.free) amount = st.free;
      const toBlank = (amount * BigInt(Math.round(st.blankShare * 1e6))) / 1000000n;
      const toSettle = amount - toBlank;
      st.free -= amount;
      st.blank += toBlank;
      st.settledQ += toSettle;
      st.value += toSettle * gradeInt(st);
    }
  }
  if (pExtract > 0 && st.emergency && st.free > 0n) {
    st.emergencyAcc += (toQ(R, st.Q0) / R.emergencySeconds) * R.dt * pExtract * nq;
    const whole = Math.floor(st.emergencyAcc);
    if (whole >= 1) {
      st.emergencyAcc -= whole;
      let amount = BigInt(whole);
      if (amount > st.free) amount = st.free;
      st.free -= amount;
      st.settledQ += amount;
      st.value += amount * BigInt(Math.floor(R.emergencyGrade * Number(R.GRADE_SCALE)));
    }
  }
  // 视界时代：事件视界黑洞动态吸积与霍金辐射反哺
  if (pHorizon > 0 && st.horizonMode > 0 && st.horizon > 0n && st.free > 0n) {
    const mode = R.horizonModes.find((m) => m.id === st.horizonMode);
    const rate = horizonRate(st, st.horizonMode);
    if (mode && rate > 0) {
      st.horizonAcc += rate * R.dt * pHorizon * nq;
      const whole = Math.floor(st.horizonAcc);
      if (whole >= 1) {
        st.horizonAcc -= whole;
        let amount = BigInt(whole);
        if (amount > st.free) amount = st.free;
        const tidal = nano(st, toQ(R, amount) * mode.tidalLoss * lossMult(st));
        const usable = amount - tidal;
        const toBlank = (usable * BigInt(Math.round(st.blankShare * 1e6))) / 1000000n;
        const toSettle = usable - toBlank;
        st.free -= amount;
        st.loss += tidal;
        st.blank += toBlank;
        st.settledQ += toSettle;
        st.value += toSettle * gradeInt(st);
        const accretedQ = toQ(R, amount);
        produced += accretedQ * mode.hawkingYield * (mstar(st) / toQ(R, st.Q0));
      }
    }
  }

  // 过热：弥散质量持续散失（按击发域供电满足率缩放）；余辉只按这笔烧失量产势。
  if (pStrike > 0 && st.heat > 1 && st.free > 0n) {
    let burned = nano(st, toQ(R, st.free) * quote.burnRate(st) * pStrike * R.dt);
    if (burned > st.free) burned = st.free;
    st.free -= burned;
    st.loss += burned;
    if (!R.legacyU4 && burned > 0n && hasLaw(st, 'afterglow')) {
      const burnedQ = toQ(R, burned);
      const q0 = toQ(R, st.Q0);
      const mult = R.afterglowIndependent ? 1 : baseOutputMult(st);
      produced += burnedQ * R.afterglowYield * (mstar(st) / q0) * mult;
    }
  }

  // 高熵挑战宇宙：弥散质量持续自然散失（按整堆供电满足率缩放，不触发余辉）
  if (st.challenge === 'highEntropy' && st.free > 0n) {
    let entBurn = nano(st, toQ(R, st.free) * R.highEntropyBurnRate * lossMult(st) * st.power * R.dt);
    if (entBurn > st.free) entBurn = st.free;
    st.free -= entBurn;
    st.loss += entBurn;
  }

  // 恒星核聚变燃烧与星系互联协同：星系有效协同按星系域供电缩放，降低燃耗并放大产势/星核素，同时累积协同度
  const q0 = toQ(R, st.Q0);
  const starScale = mstar(st) / q0;
  const gStat = galaxyStatus(st);
  const effLink = gStat.link * pGalaxy;
  const effBoost = 1 + R.galaxyLinkBoost * effLink;
  const effSave = 1 + R.galaxyLinkSave * effLink;
  const starTotalQBefore = toQ(R, totalStarNano(st));
  const starBurnAug = (hasAugment(st, 'overclock_core') ? 2.2 : 1) * (st.chaos ? st.chaos.starBurnMult : 1);
  const starYieldAug =
    (hasAugment(st, 'superconduct') ? 1.45 : 1) *
    (hasAugment(st, 'overclock_core') ? 1.8 : 1) *
    (1 + Math.max(0, st.externalSupportBoost ?? 0));
  if (pStars > 0) {
    for (const s of R.stars) {
      const cur = st.stars[s.id];
      if (cur <= 0n) continue;
      st.starBurnAcc[s.id] += (toQ(R, cur) * s.burnRate * starBurnAug * R.dt * pStars * nq) / effSave;
      const whole = Math.floor(st.starBurnAcc[s.id]);
      if (whole >= 1) {
        st.starBurnAcc[s.id] -= whole;
        let burned = BigInt(whole);
        if (burned > cur) burned = cur;
        st.stars[s.id] -= burned;
        st.loss += burned;
        const burnedQ = toQ(R, burned);
        const effMult = (effSave * effBoost * starYieldAug) / starBurnAug;
        produced += burnedQ * s.phiYield * starScale * effMult;
        st.heavy += burnedQ * s.heavyYield * effMult;
      }
    }
  }
  if (pGalaxy > 0 && gStat.link > 0 && starTotalQBefore > 0) {
    st.cohesion += gStat.link * (starTotalQBefore / q0) * R.cohesionRate * R.dt * pGalaxy;
  }
  // 星系引力过载：供给+催化超出引力锚承载时缓慢烧蚀弥散质量（按星系域供电缩放，不触发余辉）
  if (pGalaxy > 0 && gStat.overload > 0 && st.free > 0n) {
    let ovBurn = nano(st, toQ(R, st.free) * R.galaxyOverloadBurn * gStat.overload * lossMult(st) * pGalaxy * R.dt);
    if (ovBurn > st.free) ovBurn = st.free;
    st.free -= ovBurn;
    st.loss += ovBurn;
  }

  // 蓄能与衰减（按击发域供电满足率缩放；击发域停工时停滞不退化不丢蓄能）
  if (pStrike > 0) {
    st.charge = Math.min(maxCharge(st), st.charge + chargeRate(st) * R.dt * pStrike);
    const decay = Math.exp((-R.dt * pStrike) / decayTime(st));
    st.excitedFree *= decay;
    st.excitedStruct *= decay;
    st.excited = st.excitedFree + st.excitedStruct;
  }
  clampExcited(st);

  // 入账：新产出的势下一 tick 才能花
  st.phi += produced;
  st.phiEra += produced;
  st.t += 1;
  return results;
}

// ———————————————————————— 对账 ————————————————————————

export function ledger(st) {
  const structure = st.struct.cloud + st.struct.nucleus + st.struct.halo;
  const stars = totalStarNano(st);
  const galaxy = totalGalaxyNano(st);
  const total =
    st.free + structure + stars + galaxy + st.horizon + st.embedded + st.settledQ + st.blank + st.loss + st.transferredOut;
  const expected = st.Q0 + st.transferredIn;
  return {
    Q0: st.Q0,
    transferredIn: st.transferredIn,
    transferredOut: st.transferredOut,
    free: st.free,
    structure,
    stars,
    galaxy,
    horizon: st.horizon,
    embedded: st.embedded,
    settled: st.settledQ,
    blank: st.blank,
    loss: st.loss,
    total,
    balanced: total === expected,
  };
}

export function assertLedger(st) {
  const l = ledger(st);
  if (!l.balanced) throw new Error(`质量账不平：投入+转入 ${st.Q0 + st.transferredIn}，合计 ${l.total}（tick ${st.t}）`);
  if (
    st.free < 0n ||
    st.loss < 0n ||
    st.horizon < 0n ||
    st.transferredIn < 0n ||
    st.transferredOut < 0n ||
    st.stars.dwarf < 0n ||
    st.stars.main < 0n ||
    st.stars.giant < 0n ||
    st.galaxy.feeder < 0n ||
    st.galaxy.relay < 0n ||
    st.galaxy.anchor < 0n
  ) {
    throw new Error('出现负余额');
  }
  if (st.excitedFree > toQ(st.R, st.free) + 1e-6) throw new Error('弥散激发态超过了弥散质量');
  const structCap = hasLaw(st, 'selfexc')
    ? st.R.selfexcShare * toQ(st.R, st.struct.cloud + st.struct.nucleus + st.struct.halo)
    : 0;
  if (st.excitedStruct > structCap + 1e-6) {
    throw new Error('结构激发态超过了自激上限');
  }
  if (st.excited > excitationCap(st) + 1e-6) throw new Error('激发态超过了可激发质量');
  return l;
}
