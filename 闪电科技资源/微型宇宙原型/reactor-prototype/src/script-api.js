// 玩家脚本协议与受控沙箱执行器：
// - 只向脚本暴露深度冻结的只读快照（createSnapshot）和只读报价接口（createQuoteApi）
// - 脚本通过返回普通动作数组驱动规则核（与手动界面、内置策略共用 act/step）
// - 字符串脚本通过 node:vm 在无 process/require/fs/网络 的隔离上下文中执行，带单次调用超时与 memory 字节上限回滚

import vm from 'node:vm';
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

function deepFreeze(obj) {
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

// 将玩家脚本源码在受控隔离 VM 上下文中编译为 decide(snap, quotes, memory) 函数
export function compilePlayerScript(code, { timeoutMs = 20 } = {}) {
  if (typeof code !== 'string' || !code.trim()) throw new Error('脚本源码不能为空');
  const sandbox = Object.create(null);
  sandbox.Math = Math;
  sandbox.Number = Number;
  sandbox.Object = Object;
  sandbox.Array = Array;
  sandbox.String = String;
  sandbox.Boolean = Boolean;
  sandbox.JSON = JSON;
  const ctx = vm.createContext(sandbox, { codeGeneration: { strings: false, wasm: false } });
  const wrapped = `(function(){\n"use strict";\n${code}\nif (typeof decide !== 'function') throw new Error('脚本必须定义 decide(snap, quotes, memory) 函数');\nreturn decide;\n})()`;
  const fn = vm.runInContext(wrapped, ctx, { timeout: timeoutMs, filename: 'player-script.js' });
  return {
    ctx,
    invoke(snap, quotes, memory) {
      sandbox.__snap = snap;
      sandbox.__quotes = quotes;
      sandbox.__mem = memory;
      sandbox.__fn = fn;
      try {
        return vm.runInContext('__fn(__snap, __quotes, __mem)', ctx, { timeout: timeoutMs, filename: 'player-tick.js' });
      } finally {
        delete sandbox.__snap;
        delete sandbox.__quotes;
        delete sandbox.__mem;
        delete sandbox.__fn;
      }
    },
  };
}

// 在规则核上运行玩家脚本（支持字符串源码或函数），带 memory 体积上限与异常回滚
export function runPlayerScript({
  code = null,
  decide = null,
  Q0,
  K = null,
  supportTier = null,
  supportCount = 1,
  augments = [],
  challenge = null,
  seed = null,
  power = 1,
  rules = RULES,
  maxSeconds = 4 * 3600,
  checkEvery = 2000,
  timeoutMs = 20,
  memoryLimitBytes = 64 * 1024,
  maxScriptErrors = 50,
  decideEveryTicks = 1,
}) {
  if (!code && typeof decide !== 'function') throw new Error('必须提供 code 或 decide 函数');
  const compiled = code ? compilePlayerScript(code, { timeoutMs }) : null;
  const st = createRun({ Q0, K, supportTier, supportCount, augments, challenge, seed, power, rules });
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
        const res = compiled ? compiled.invoke(snap, qApi, memory) : decide(snap, qApi, memory);
        const serialized = JSON.stringify(memory);
        if (serialized === undefined || Buffer.byteLength(serialized, 'utf8') > memoryLimitBytes) {
          throw new Error(`脚本 memory 超出上限（${memoryLimitBytes} 字节）`);
        }
        memoryJson = serialized;
        if (Array.isArray(res)) intents = res.filter((x) => x && typeof x === 'object' && typeof x.type === 'string');
      } catch (err) {
        stats.errors += 1;
        stats.rollbacks += 1;
        if (/timed out/i.test(String(err?.message ?? ''))) stats.timedOutCalls += 1;
        stats.lastError = String(err?.message ?? err);
        memory = JSON.parse(memoryJson); // 失败后显式回滚 memory 到上次合法快照
        intents = [];
      }
    }
    step(st, intents);
    if (st.t % checkEvery === 0) assertLedger(st);
  }
  assertLedger(st);

  const r = st.receipt;
  const q0 = toQ(rules, st.Q0);
  const m = r.matter;
  return {
    state: st,
    receipt: r,
    timedOut,
    scriptStats: Object.freeze({ ...stats }),
    summary: {
      Q0: q0,
      K: st.K,
      seconds: r.seconds,
      recovery: r.recovery,
      era: r.era,
      maturity: r.maturity,
      samples: r.samples,
      sampleName: r.sampleName,
      lossShare: toQ(rules, m.loss) / q0,
      rejected: r.counts.rejected,
      recoveryPerHour: r.recovery / (r.seconds / 3600),
    },
  };
}
