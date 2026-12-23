import { test } from 'node:test';
import assert from 'node:assert/strict';

import {
  createRun,
  evaluateSupport,
  deriveChaos,
  step,
  act,
  ledger,
  assertLedger,
  grade,
  maturity,
  toQ,
  era,
  lawSlots,
  income,
  totalIncome,
  starIncome,
  heavyMatureFactor,
  cohesionMatureFactor,
  galaxyStatus,
  horizonRate,
  ascendNeed,
  chargeRate,
  strikeAmount,
  decayTime,
  maxCharge,
  autoAvailable,
  collapseNeed,
  devicePrice,
  matureCostMult,
  mstar,
  collapseMstar,
  excitationCap,
  powerDemands,
  powerAllocation,
  quote,
} from '../src/core.js';
import { RULES } from '../src/params.js';
import { runStrategy } from '../src/runner.js';
import { STRATEGIES, plan } from '../src/strategies.js';

function snapshot(st) {
  return JSON.stringify(st, (key, v) => (key === 'R' ? undefined : typeof v === 'bigint' ? `${v}n` : v));
}

function wait(st, seconds) {
  for (let i = 0; i < Math.round(seconds / RULES.dt); i++) step(st, []);
}

// 直接给一条规律，用来测试凝聚时代的规则
function withLaw(st, law) {
  st.phiEra = collapseNeed(st);
  assert.equal(act(st, { type: 'collapse', law }).ok, true);
}

test('开局账本闭合，没有势，也没有激发态', () => {
  const st = createRun({ Q0: 2e6, K: 1.25 });
  assert.equal(ledger(st).balanced, true);
  assert.equal(st.phi, 0);
  assert.equal(st.excited, 0);
  assert.equal(income(st), 0);
  assert.equal(era(st), 0);
});

test('蓄能、击发、衰减', () => {
  const st = createRun({ Q0: 1e6 });
  assert.equal(act(st, { type: 'strike' }).ok, false); // 还没蓄能
  wait(st, RULES.chargeTime);
  assert.ok(Math.abs(st.charge - 1) < 1e-9);
  wait(st, 5);
  assert.ok(Math.abs(st.charge - 1) < 1e-9); // 没解锁超限时最多蓄一格
  const res = act(st, { type: 'strike' });
  assert.equal(res.ok, true);
  assert.equal(res.excited, RULES.strikeBase);
  assert.equal(st.charge, 0);
  assert.equal(income(st), RULES.strikeBase);
  // 过一个维持时间，激发态衰减到 1/e
  wait(st, RULES.decayTime);
  assert.ok(Math.abs(st.excited / RULES.strikeBase - Math.exp(-1)) < 1e-6);
  assert.ok(st.phi > 0);
  assertLedger(st);
});

test('半格也能击发，激发量按比例', () => {
  const st = createRun({ Q0: 1e6 });
  wait(st, RULES.chargeTime / 2);
  const res = act(st, { type: 'strike' });
  assert.ok(Math.abs(res.excited - RULES.strikeBase / 2) < 1e-6);
});

test('激发态不超过弥散质量', () => {
  const st = createRun({ Q0: 100 });
  st.devices[1] = 40;
  wait(st, RULES.chargeTime);
  const res = act(st, { type: 'strike' });
  assert.equal(res.excited, 100);
  assert.equal(st.excited, 100);
  assertLedger(st);
});

test('三种装置各管一个量，逐个涨价', () => {
  const st = createRun({ Q0: 1e6 });
  st.phi = 1e12;
  const base = [chargeRate(st), strikeAmount(st), decayTime(st)];
  const p0 = devicePrice(st, 0, 1);
  assert.equal(act(st, { type: 'buyDevice', kind: 0, count: 1 }).ok, true);
  assert.ok(Math.abs(devicePrice(st, 0, 1) / p0 - RULES.devices[0].growth) < 1e-9);
  act(st, { type: 'buyDevice', kind: 1, count: 2 });
  act(st, { type: 'buyDevice', kind: 2, count: 3 });
  assert.ok(Math.abs(chargeRate(st) / base[0] - RULES.devices[0].mult) < 1e-9);
  assert.ok(Math.abs(strikeAmount(st) / base[1] - RULES.devices[1].mult ** 2) < 1e-9);
  assert.ok(Math.abs(decayTime(st) / base[2] - RULES.devices[2].mult ** 3) < 1e-9);
  assert.equal(act(st, { type: 'buyDevice', kind: 7, count: 1 }).ok, false);
});

test('装置数量解锁能力：自动击发、超限蓄能、稳态约束', () => {
  const st = createRun({ Q0: 1e6 });
  st.phi = 1e15;
  assert.equal(act(st, { type: 'setAuto', on: true, level: 1 }).ok, false);
  act(st, { type: 'buyDevice', kind: 0, count: RULES.milestones.auto.count });
  assert.equal(autoAvailable(st), true);
  assert.equal(act(st, { type: 'setAuto', on: true, level: 1 }).ok, true);
  assert.equal(act(st, { type: 'setAuto', on: true, level: 3 }).ok, false); // 还没解锁超限
  assert.equal(maxCharge(st), 1);
  act(st, { type: 'buyDevice', kind: 1, count: RULES.milestones.over.count });
  assert.equal(maxCharge(st), RULES.overMax);
  assert.equal(act(st, { type: 'setAuto', on: true, level: 3 }).ok, true);
  const before = decayTime(st);
  act(st, { type: 'buyDevice', kind: 2, count: RULES.milestones.steady.count });
  assert.ok(Math.abs(decayTime(st) / before - RULES.devices[2].mult ** 10 * RULES.steadyMult) < 1e-6);
  // 自动击发真的会击
  const strikes = st.counts.strikes;
  wait(st, 30);
  assert.ok(st.counts.strikes > strikes);
});

test('超限一击让宇宙过热：势更多，弥散质量持续散失，直到下一次普通击发', () => {
  const st = createRun({ Q0: 1e6 });
  st.devices[1] = RULES.milestones.over.count;
  wait(st, RULES.chargeTime * 3);
  assert.ok(Math.abs(st.charge - 3) < 1e-9);
  const res = act(st, { type: 'strike' });
  // 3 格一击的激发量是 1 格的 3^1.6 倍，比连击三次（3 倍）多
  assert.ok(Math.abs(res.excited / strikeAmount(st, 1) - 3 ** RULES.overExp) < 1e-6);
  assert.equal(st.heat, 3);
  assert.ok(Math.abs(income(st) / st.excited - (1 + RULES.overGain * 2)) < 1e-9);
  const loss = st.loss;
  wait(st, 2);
  assert.ok(st.loss > loss);
  assertLedger(st);
  // 一次不超过一格的击发让它冷却
  act(st, { type: 'strike' });
  assert.equal(st.heat, 1);
  const cooled = st.loss;
  wait(st, 2);
  assert.equal(st.loss, cooled);
});

test('成熟度随投入对数增长，提取率严格小于 C', () => {
  const st = createRun({ Q0: 1e6 });
  st.phi = 1e300;
  const unit = RULES.r0 * mstar(st);
  act(st, { type: 'mature', phi: unit });
  assert.ok(Math.abs(maturity(st) - 1) < 1e-9);
  act(st, { type: 'mature', phi: unit * 2 });
  assert.ok(Math.abs(maturity(st) - 2) < 1e-9);
  assert.ok(Math.abs(quote.matureTo(st, 3) - unit * 4) < 1e-3);
  act(st, { type: 'mature', phi: 1e299 });
  assert.ok(grade(st) < RULES.C);
});

test('成熟特征质量保持原指数，坍缩门槛改用独立规模指数', () => {
  const a = createRun({ Q0: 1e6 });
  const b = createRun({ Q0: 1e10 });
  assert.equal(mstar(a), 1e6);
  assert.ok(Math.abs(mstar(b) / 1e10 - 10) < 1e-9);
  assert.equal(collapseMstar(a), 1e6);
  assert.ok(Math.abs(collapseMstar(b) / 1e10 - (1e4 ** RULES.collapseExp)) < 1e-9);
  assert.ok(collapseNeed(b) < RULES.collapseRef * mstar(b));
});

test('坍缩：清掉装置、蓄能、激发态和势，保留成熟度与质量，换一条规律', () => {
  const st = createRun({ Q0: 1e6 });
  st.phi = 1e12;
  act(st, { type: 'buyDevice', kind: 0, count: 6 });
  act(st, { type: 'mature', phi: 1e8 });
  const x = maturity(st);
  wait(st, 4);
  act(st, { type: 'strike' });
  assert.match(act(st, { type: 'collapse', law: 'resonate' }).reason, /累计的势不足/);
  assert.equal(act(st, { type: 'collapse', law: 'nope' }).ok, false);
  st.phiEra = collapseNeed(st);
  const free = st.free;
  const res = act(st, { type: 'collapse', law: 'resonate' });
  assert.equal(res.ok, true);
  assert.deepEqual(st.devices, [0, 0, 0]);
  assert.equal(st.phi, 0);
  assert.equal(st.excited, 0);
  assert.equal(st.charge, 0);
  assert.equal(maturity(st), x);
  assert.equal(era(st), 1);
  assert.equal(free - st.free, BigInt(Math.floor(1e6 * RULES.collapseLoss * Number(RULES.NQ))));
  assert.equal(act(st, { type: 'collapse', law: 'resonate' }).reason, '已经持有这条规律');
  // 下一次坍缩更贵
  assert.ok(Math.abs(collapseNeed(st) / (RULES.collapseRef * mstar(st)) - RULES.collapseGrowth) < 1e-9);
  assertLedger(st);
});

test('规律各自的效果', () => {
  // 共振：产出翻倍多
  let st = createRun({ Q0: 1e6 });
  withLaw(st, 'resonate');
  wait(st, 4);
  act(st, { type: 'strike' });
  assert.ok(Math.abs(income(st) / st.excited - RULES.lawResonate) < 1e-9);

  // 自激：结构质量按份额可激发，自动击发不需要电容，坍缩仍会清空装置
  st = createRun({ Q0: 1e6 });
  st.devices = [2, 3, 4];
  withLaw(st, 'selfexc');
  assert.deepEqual(st.devices, [0, 0, 0]);
  assert.equal(autoAvailable(st), true);
  st.phi = quote.formPhi(st, 4e5);
  assert.equal(act(st, { type: 'form', kind: 'cloud', amount: 4e5 }).ok, true);
  st.devices[1] = 60;
  wait(st, 4);
  const excited = act(st, { type: 'strike' }).excited;
  assert.ok(st.excitedStruct > 0);
  assert.ok(Math.abs(st.excited - excitationCap(st)) < 1e-6);
  assert.ok(Math.abs(excited - st.excited) < 1e-6);
  assert.ok(Math.abs(income(st) - (st.excited + RULES.cloudYield * toQ(RULES, st.struct.cloud))) < 1e-6);
  st.phiEra = collapseNeed(st);
  act(st, { type: 'collapse', law: 'resonate' });
  assert.deepEqual(st.devices, [0, 0, 0]);
  assert.equal(st.excited, 0);

  // 结晶：成熟花费降到四分之一
  st = createRun({ Q0: 1e6 });
  withLaw(st, 'crystal');
  assert.equal(matureCostMult(st), RULES.lawCrystal);

  // 守恒：散失降到四分之一
  st = createRun({ Q0: 1e6 });
  withLaw(st, 'conserve');
  assert.ok(Math.abs(quote.dissolveLoss(st) - RULES.dissolveLoss * RULES.lawConserve) < 1e-12);

  // 余辉：只有本tick的过热散失产势，不重复乘过热倍率
  st = createRun({ Q0: 1e6 });
  withLaw(st, 'afterglow');
  st.free -= 10n * RULES.NQ;
  st.settledQ = 10n * RULES.NQ;
  assert.equal(income(st), 0);
  wait(st, 1);
  assert.equal(st.phi, 0);
  st.heat = 3;
  const burnedBefore = st.loss;
  const phiBefore = st.phi;
  wait(st, RULES.dt);
  const burnedQ = toQ(RULES, st.loss - burnedBefore);
  assert.ok(burnedQ > 0);
  assert.ok(Math.abs((st.phi - phiBefore) / burnedQ - RULES.afterglowYield) < 1e-6);
  assert.equal(st.phi, st.phiEra);

  st = createRun({ Q0: 1e6 });
  withLaw(st, 'afterglow');
  withLaw(st, 'resonate');
  st.heat = 3;
  const resonantLoss = st.loss;
  const resonantPhi = st.phi;
  wait(st, RULES.dt);
  const resonantBurned = toQ(RULES, st.loss - resonantLoss);
  assert.ok(Math.abs((st.phi - resonantPhi) / resonantBurned - RULES.afterglowYield) < 1e-6);

  // 最多三条
  st = createRun({ Q0: 1e6 });
  for (const law of ['resonate', 'crystal', 'conserve']) withLaw(st, law);
  st.phiEra = collapseNeed(st);
  assert.equal(act(st, { type: 'collapse', law: 'selfexc' }).reason, '规律已满');
});

test('凝聚和溶解：结构不能被激发，也不能直接抽取', () => {
  const st = createRun({ Q0: 1e6, K: 2 });
  assert.match(act(st, { type: 'form', kind: 'halo', amount: 1e5 }).reason, /凝聚时代/);
  withLaw(st, 'resonate');
  // 势不足时拒绝凝聚，不改变任何状态
  assert.equal(act(st, { type: 'form', kind: 'halo', amount: 3e5 }).reason, '势不足');
  assert.equal(st.struct.halo, 0n);
  const free = toQ(RULES, st.free);
  const phiNeed = quote.formPhi(st, 3e5);
  st.phi = phiNeed;
  assert.equal(act(st, { type: 'form', kind: 'halo', amount: 3e5 }).ok, true);
  assert.equal(st.phi, 0);
  // 凝聚的散失 = 数量 × formLoss × K
  const lost = 3e5 * RULES.formLoss * 2;
  assert.ok(Math.abs(toQ(RULES, st.struct.halo) - (3e5 - lost)) < 1e-3);
  assert.ok(Math.abs(toQ(RULES, st.free) - (free - 3e5)) < 1e-3);
  assertLedger(st);
  // 激发态被弥散质量封顶
  st.devices[1] = 60;
  wait(st, 4);
  act(st, { type: 'strike' });
  assert.ok(st.excited <= toQ(RULES, st.free) + 1e-6);
  // 溶解回来要再损失一点
  const halo = toQ(RULES, st.struct.halo);
  assert.equal(act(st, { type: 'dissolve', kind: 'halo', amount: halo }).ok, true);
  assert.equal(st.struct.halo, 0n);
  assert.equal(act(st, { type: 'dissolve', kind: 'halo', amount: 1 }).ok, false);
  assertLedger(st);
});

test('三种结构各自的作用', () => {
  const make = (kind) => {
    const st = createRun({ Q0: 1e6 });
    withLaw(st, 'conserve');
    st.phi = quote.formPhi(st, 4e5);
    assert.equal(act(st, { type: 'form', kind, amount: 4e5 }).ok, true);
    return st;
  };
  // 尘云：不用击发就有收入
  const cloud = make('cloud');
  assert.ok(Math.abs(income(cloud) - RULES.cloudYield * toQ(RULES, cloud.struct.cloud)) < 1e-6);
  // 晶核：成熟更便宜
  const nucleus = make('nucleus');
  assert.ok(matureCostMult(nucleus) < 1 / (1 + RULES.nucleusK * 0.38));
  // 暗晕：放大激发态的产出
  const halo = make('halo');
  wait(halo, 4);
  act(halo, { type: 'strike' });
  assert.ok(income(halo) / halo.excited > 1 + RULES.haloK * 0.38);
});

test('抽取按此刻的提取率记价，后抽的更值钱', () => {
  const st = createRun({ Q0: 1e6 });
  withLaw(st, 'resonate');
  st.phi = 1e12;
  act(st, { type: 'mature', phi: RULES.r0 * mstar(st) }); // 成熟度 1
  act(st, { type: 'buyFlux', amount: 1000 });
  act(st, { type: 'setExtract', on: true });
  wait(st, 10);
  const q1 = st.settledQ;
  const v1 = st.value;
  act(st, { type: 'mature', phi: RULES.r0 * mstar(st) * 6 }); // 成熟度 3
  wait(st, 10);
  const perQ1 = Number(v1) / Number(q1);
  const perQ2 = Number(st.value - v1) / Number(st.settledQ - q1);
  assert.ok(Math.abs(perQ1 / 1e9 - 0.4) < 1e-6);
  assert.ok(Math.abs(perQ2 / 1e9 - 3 / 4.5) < 1e-6);
  assertLedger(st);
});

test('点数严格小于 P × Q0 × C', () => {
  const st = createRun({ Q0: 1e6 });
  withLaw(st, 'resonate');
  st.phi = 1e300;
  act(st, { type: 'mature', phi: 1e299 });
  act(st, { type: 'buyFlux', amount: 1e6 / RULES.tauMin });
  act(st, { type: 'setExtract', on: true });
  while (st.free > 0n) step(st, []);
  const { receipt } = act(st, { type: 'settle' });
  assert.ok(receipt.points < BigInt(Math.floor(RULES.P * 1e6 * RULES.C)));
  assert.ok(receipt.recovery < RULES.C);
});

test('样本只能选这个宇宙到过的时代', () => {
  const st = createRun({ Q0: 1e6 });
  assert.match(act(st, { type: 'settle', sampleTier: 0 }).reason, /没有到过/);
  withLaw(st, 'resonate');
  st.phi = 1e12;
  act(st, { type: 'buyFlux', amount: 1000 });
  act(st, { type: 'setExtract', on: true, blankShare: 0.5 });
  wait(st, 10);
  assert.ok(st.blank > 0n);
  const { receipt } = act(st, { type: 'settle', sampleTier: 0 });
  assert.equal(receipt.samples, st.blank / (1000n * RULES.NQ));
  assert.equal(receipt.sampleName, '凝聚样本');
});

test('被拒的动作不改变状态', () => {
  const st = createRun({ Q0: 2e6 });
  step(st, []);
  const before = JSON.parse(snapshot(st));
  const tries = [
    { type: 'strike' },
    { type: 'buyDevice', kind: 0, count: 1 },
    { type: 'buyDevice', kind: 0, count: 0 },
    { type: 'mature', phi: 1e30 },
    { type: 'mature', phi: -1 },
    { type: 'collapse', law: 'resonate' },
    { type: 'form', kind: 'cloud', amount: 10 },
    { type: 'dissolve', kind: 'cloud', amount: 10 },
    { type: 'buyFlux', amount: 1 },
    { type: 'setExtract', on: true },
    { type: 'setAuto', on: true, level: 1 },
    { type: 'settle', sampleTier: 0 },
    { type: 'nonsense' },
  ];
  for (const intent of tries) assert.equal(act(st, intent).ok, false, intent.type);
  st.counts.rejected = 0;
  st.lastRejection = null;
  before.counts.rejected = 0;
  before.lastRejection = null;
  assert.equal(snapshot(st), JSON.stringify(before));
});

test('结算只发生一次，之后的动作全部拒绝', () => {
  const st = createRun({ Q0: 1e6 });
  const first = act(st, { type: 'settle' });
  const again = act(st, { type: 'settle' });
  assert.equal(again.repeated, true);
  assert.equal(again.receipt, first.receipt);
  assert.equal(act(st, { type: 'strike' }).ok, false);
  const t = st.t;
  step(st, []);
  assert.equal(st.t, t);
});

test('每 tick 的动作数有上限', () => {
  const st = createRun({ Q0: 1e6 });
  const intents = Array.from({ length: RULES.maxIntentsPerTick + 3 }, () => ({ type: 'setEmergency', on: true }));
  const results = step(st, intents);
  assert.equal(results.filter((r) => r.ok).length, RULES.maxIntentsPerTick);
  assert.equal(results.filter((r) => !r.ok).length, 3);
});

test('同样的输入得到同样的结果', () => {
  const a = runStrategy({ Q0: 3e6, K: 1.25, strategy: STRATEGIES.balanced() });
  const b = runStrategy({ Q0: 3e6, K: 1.25, strategy: STRATEGIES.balanced() });
  assert.equal(a.receipt.points, b.receipt.points);
  assert.equal(a.receipt.ticks, b.receipt.ticks);
  assert.equal(snapshot(a.state), snapshot(b.state));
});

test('各策略全程账本闭合，且没有被拒动作', () => {
  for (const name of Object.keys(STRATEGIES)) {
    const out = runStrategy({ Q0: 1e6, K: 1.25, strategy: STRATEGIES[name](), checkEvery: 200 });
    assert.equal(out.timedOut, false, name);
    assert.equal(out.summary.rejected, 0, name);
    const m = out.receipt.matter;
    assert.equal(
      m.settled + m.blank + m.loss + m.discardedFree + m.discardedStruct + m.discardedEmbedded,
      m.Q0,
      name,
    );
    assert.ok(out.receipt.recovery > 0 && out.receipt.recovery < RULES.C, name);
    if (name === 'tutorial') assert.ok(out.summary.seconds < 12 * 60, `教学策略用时 ${out.summary.seconds} 秒`);
  }
});

test('兜底抽取随时可用，按固定低提取率记价', () => {
  const out = runStrategy({ Q0: 5e6, strategy: STRATEGIES.emergency() });
  assert.ok(Math.abs(out.receipt.recovery - RULES.emergencyGrade) < 1e-6);
  assert.ok(Math.abs(out.receipt.seconds - RULES.emergencySeconds) < 1);
});

test('超限是用回收率换时间', () => {
  const calm = runStrategy({ Q0: 1e6, K: 1.25, strategy: plan({ laws: ['resonate', 'crystal'], matureX: 6, over: 1 }) });
  const hot = runStrategy({ Q0: 1e6, K: 1.25, strategy: plan({ laws: ['resonate', 'crystal'], matureX: 6, over: 3 }) });
  assert.ok(hot.receipt.seconds < calm.receipt.seconds);
  assert.ok(hot.receipt.recovery < calm.receipt.recovery);
});

test('K 越大回收率越低', () => {
  let last = Infinity;
  for (const K of [1, 2, 5, 10]) {
    const r = runStrategy({ Q0: 1e6, K, strategy: plan({ laws: ['resonate'], struct: { halo: 0.3 }, matureX: 4 }) }).receipt.recovery;
    assert.ok(r < last, `K=${K}`);
    last = r;
  }
});

test('精确处理超过 2^53 的质量', () => {
  const st = createRun({ Q0: 16384000000000n });
  assert.equal(st.Q0, 16384000000000n * RULES.NQ);
  withLaw(st, 'resonate');
  st.phi = 1e30;
  act(st, { type: 'buyFlux', amount: 3000 });
  act(st, { type: 'setExtract', on: true });
  wait(st, 5);
  assertLedger(st);
});

test('U5 自激：溶解立即钳制结构激发态，且与尘云被动产出叠加', () => {
  const st = createRun({ Q0: 1e6, K: 1 });
  withLaw(st, 'selfexc');
  st.phi = quote.formPhi(st, 3e5) * 2;
  assert.equal(act(st, { type: 'form', kind: 'cloud', amount: 3e5 }).ok, true);
  assert.equal(act(st, { type: 'form', kind: 'halo', amount: 3e5 }).ok, true);
  st.devices[1] = 60;
  wait(st, RULES.chargeTime);
  act(st, { type: 'strike' });
  assert.ok(st.excitedStruct > 0);
  assertLedger(st);
  // 溶解全部暗晕后，无需等下一 tick，excitedStruct 立即回落到剩余结构上限
  const haloQ = toQ(RULES, st.struct.halo);
  assert.equal(act(st, { type: 'dissolve', kind: 'halo', amount: haloQ }).ok, true);
  assertLedger(st);
  const expectedCap = RULES.selfexcShare * toQ(RULES, st.struct.cloud);
  assert.ok(st.excitedStruct <= expectedCap + 1e-6);
  // 全部溶解后结构激发态归零
  const cloudQ = toQ(RULES, st.struct.cloud);
  assert.equal(act(st, { type: 'dissolve', kind: 'cloud', amount: cloudQ }).ok, true);
  assert.equal(st.excitedStruct, 0);
  assertLedger(st);
});

test('U6 余辉：非过热散失不产势；过热产势独立于共振、暗晕与过热倍率，仅受规模、守恒和供电影响', () => {
  // 1) 坍缩、凝聚、溶解、建抽取口造成的散失都不触发余辉
  const st = createRun({ Q0: 1e6, K: 2 });
  withLaw(st, 'afterglow');
  assert.equal(st.phi, 0);
  st.phi = quote.formPhi(st, 2e5);
  assert.equal(act(st, { type: 'form', kind: 'halo', amount: 2e5 }).ok, true);
  assert.equal(st.phi, 0);
  assert.equal(act(st, { type: 'dissolve', kind: 'halo', amount: 1e5 }).ok, true);
  assert.equal(st.phi, 0);
  st.phi = RULES.pt * 100;
  assert.equal(act(st, { type: 'buyFlux', amount: 100 }).ok, true);
  assert.equal(st.phi, 0);
  st.phiEra = collapseNeed(st);
  assert.equal(act(st, { type: 'collapse', law: 'resonate' }).ok, true);
  assert.equal(st.phi, 0);
  assertLedger(st);

  // 2) 大规模 + 共振 + 暗晕 + 过热（power=0.5）：烧失量本身已按 power 缩放，产势按 burnedQ * afterglowYield * (M*/Q0) 结算，不乘共振、暗晕和 overGain
  const big = createRun({ Q0: 1e10, K: 1, power: 0.5 });
  withLaw(big, 'afterglow');
  withLaw(big, 'resonate');
  big.phi = quote.formPhi(big, 2e9);
  assert.equal(act(big, { type: 'form', kind: 'halo', amount: 2e9 }).ok, true);
  assert.equal(big.phi, 0);
  big.heat = 3;
  const lossBefore = big.loss;
  wait(big, RULES.dt);
  const burnedQ = toQ(RULES, big.loss - lossBefore);
  const expectedPhi = burnedQ * RULES.afterglowYield * (mstar(big) / 1e10);
  assert.ok(Math.abs(big.phi - expectedPhi) / expectedPhi < 1e-6);
  assert.ok(Math.abs(big.phiEra - expectedPhi) / expectedPhi < 1e-6);

  // 3) 配守恒后，过热烧失和余辉产势同步降到四分之一
  const cons = createRun({ Q0: 1e10, K: 1, power: 0.5 });
  withLaw(cons, 'afterglow');
  withLaw(cons, 'resonate');
  withLaw(cons, 'conserve');
  cons.phi = quote.formPhi(cons, 2e9);
  assert.equal(act(cons, { type: 'form', kind: 'halo', amount: 2e9 }).ok, true);
  cons.heat = 3;
  const cLossBefore = cons.loss;
  wait(cons, RULES.dt);
  const cBurnedQ = toQ(RULES, cons.loss - cLossBefore);
  assert.ok(Math.abs(cBurnedQ / burnedQ - RULES.lawConserve) < 0.02);
  assert.ok(Math.abs(cons.phi / big.phi - RULES.lawConserve) < 0.02);
  assertLedger(cons);
});

test('U6 凝聚势耗：成核势垒按规模缩放且不可通过拆单绕过', () => {
  const small = createRun({ Q0: 1e6, K: 1.25 });
  withLaw(small, 'resonate');
  const tinyCost = quote.formPhi(small, 1e3); // 0.1%
  const singleCost = quote.formPhi(small, 5e4); // 5%
  // 拆成 50 次 0.1% 比一次 5% 贵得多，无法拆单绕过成核势垒
  assert.ok(tinyCost * 50 > singleCost * 10);
  // 势不足时拒绝且不改状态
  small.phi = tinyCost * 0.99;
  const beforeFree = small.free;
  assert.equal(act(small, { type: 'form', kind: 'cloud', amount: 1e3 }).reason, '势不足');
  assert.equal(small.free, beforeFree);
  assert.equal(small.phi, tinyCost * 0.99);
  // 大规模按 collapseMstar 缩放
  const big = createRun({ Q0: 1e9, K: 1.25 });
  withLaw(big, 'resonate');
  const scaleRatio = quote.formPhi(big, 5e7) / singleCost;
  const expectedRatio = 1000 * 1000 ** RULES.collapseExp;
  assert.ok(Math.abs(scaleRatio - expectedRatio) / expectedRatio < 1e-9);
});

test('U7 恒星时代：跃迁门槛、三档点火/燃烧/星核素催化、熄灭回收与恒星样本', () => {
  const st = createRun({ Q0: 1e6, K: 1.25 });
  // 原初时代不能跃迁也不能点火
  assert.match(act(st, { type: 'ascend' }).reason, /凝聚时代/);
  assert.match(act(st, { type: 'igniteStar', tier: 'dwarf', amount: 5e4 }).reason, /恒星时代/);
  withLaw(st, 'resonate');
  // 成熟度不足不能跃迁
  st.phiEra = ascendNeed(st).phiEra;
  assert.match(act(st, { type: 'ascend' }).reason, /成熟度/);
  // 补足成熟度后成功跃迁进入时代 2
  st.phi = quote.matureTo(st, RULES.starAscendMaturity) * 1.01;
  assert.equal(act(st, { type: 'mature', phi: st.phi }).ok, true);
  assert.equal(act(st, { type: 'ascend' }).ok, true);
  assert.equal(era(st), 2);
  assert.equal(st.phi, 0);
  assert.deepEqual(st.devices, [0, 0, 0]);
  assertLedger(st);

  // 点火势不足拒绝且不改状态
  assert.equal(act(st, { type: 'igniteStar', tier: 'dwarf', amount: 5e4 }).reason, '势不足');
  assert.equal(st.stars.dwarf, 0n);

  // 点燃红矮星与蓝巨星：核聚变烧料产势与星核素，巨星每秒产势高于矮星但单位质量效率低
  st.phi = quote.starPhi(st, 'dwarf', 5e4) + quote.starPhi(st, 'giant', 5e4);
  assert.equal(act(st, { type: 'igniteStar', tier: 'dwarf', amount: 5e4 }).ok, true);
  assert.equal(act(st, { type: 'igniteStar', tier: 'giant', amount: 5e4 }).ok, true);
  assert.ok(starIncome(st) > 0);
  assert.equal(totalIncome(st), income(st) + starIncome(st));
  assertLedger(st);

  const multBefore = matureCostMult(st);
  const lossBefore = st.loss;
  wait(st, 10);
  assert.ok(st.loss > lossBefore);
  assert.ok(st.heavy > 0);
  assert.ok(heavyMatureFactor(st) > 1);
  assert.ok(matureCostMult(st) < multBefore);
  assertLedger(st);

  // 熄灭回收剩余恒星质量并承担熄灭散失，且不凭空产势或星核素
  const phiBeforeQuench = st.phi;
  const heavyBeforeQuench = st.heavy;
  const remGiant = toQ(RULES, st.stars.giant);
  assert.equal(act(st, { type: 'quenchStar', tier: 'giant', amount: remGiant }).ok, true);
  assert.equal(st.stars.giant, 0n);
  assert.equal(st.phi, phiBeforeQuench);
  assert.equal(st.heavy, heavyBeforeQuench);
  assertLedger(st);

  // 结算可带出二级样本（恒星样本）
  st.phi = 1e12;
  act(st, { type: 'buyFlux', amount: 5000 });
  act(st, { type: 'setExtract', on: true, blankShare: 0.5 });
  wait(st, 30);
  const { ok, receipt } = act(st, { type: 'settle', sampleTier: 1 });
  assert.equal(ok, true);
  assert.equal(receipt.era, 2);
  assert.equal(receipt.sampleName, '恒星样本');
  assert.ok(receipt.samples > 0n);
  assert.ok(receipt.recovery < RULES.C);
  assertLedger(st);
});

test('U8 星系时代：跃迁门槛、木桶瓶颈、引力过载、恒星互联协同与星系样本', () => {
  const st = createRun({ Q0: 1e7, K: 1.25 });
  withLaw(st, 'conserve');
  withLaw(st, 'crystal');
  // 升入恒星时代
  st.phi = quote.matureTo(st, RULES.starAscendMaturity) * 1.01;
  act(st, { type: 'mature', phi: st.phi });
  st.phiEra = ascendNeed(st).phiEra;
  assert.equal(act(st, { type: 'ascend' }).ok, true);
  assert.equal(era(st), 2);
  // 星系节点在恒星时代不能建造
  assert.match(act(st, { type: 'buildNode', node: 'feeder', amount: 1e5 }).reason, /星系时代/);
  // 星核素不足不能跃迁到星系时代
  st.phi = quote.matureTo(st, RULES.galaxyAscendMaturity) * 1.01;
  act(st, { type: 'mature', phi: st.phi });
  st.phiEra = ascendNeed(st).phiEra;
  assert.match(act(st, { type: 'ascend' }).reason, /星核素/);

  // 补足星核素并跃迁至星系时代
  st.heavy = 1e7 * RULES.galaxyAscendHeavyFrac * 1.2;
  assert.equal(act(st, { type: 'ascend' }).ok, true);
  assert.equal(era(st), 3);
  assertLedger(st);

  // 只建燃料网不建共振桥与引力锚：断路（link = 0）且触发引力过载
  st.phi = quote.galaxyPhi(st, 'feeder', 5e5) * 4;
  assert.equal(act(st, { type: 'buildNode', node: 'feeder', amount: 5e5 }).ok, true);
  let gs = galaxyStatus(st);
  assert.equal(gs.link, 0);
  assert.ok(gs.overload > 0);
  const lossBeforeOv = st.loss;
  wait(st, 5);
  assert.ok(st.loss > lossBeforeOv);
  assertLedger(st);

  // 补齐三类节点并点燃红矮星：过载消除，产生有效协同与协同度累积
  assert.equal(act(st, { type: 'buildNode', node: 'relay', amount: 5e5 }).ok, true);
  assert.equal(act(st, { type: 'buildNode', node: 'anchor', amount: 5e5 }).ok, true);
  gs = galaxyStatus(st);
  assert.ok(gs.link > 0.04);
  assert.equal(gs.overload, 0);
  assert.ok(gs.boost > 1 && gs.save > 1);

  st.phi = quote.starPhi(st, 'dwarf', 5e5);
  assert.equal(act(st, { type: 'igniteStar', tier: 'dwarf', amount: 5e5 }).ok, true);
  const multBefore = matureCostMult(st);
  wait(st, 20);
  assert.ok(st.cohesion > 0);
  assert.ok(cohesionMatureFactor(st) > 1);
  assert.ok(matureCostMult(st) < multBefore);
  assertLedger(st);

  // 拆解节点正常回收质量且账本闭合
  const feedQ = toQ(RULES, st.galaxy.feeder);
  assert.equal(act(st, { type: 'dismantleNode', node: 'feeder', amount: feedQ }).ok, true);
  assert.equal(st.galaxy.feeder, 0n);
  assertLedger(st);

  // 结算带出三级样本（星系样本）
  st.phi = 1e14;
  act(st, { type: 'buyFlux', amount: 20000 });
  act(st, { type: 'setExtract', on: true, blankShare: 0.4 });
  wait(st, 20);
  const { ok, receipt } = act(st, { type: 'settle', sampleTier: 2 });
  assert.equal(ok, true);
  assert.equal(receipt.era, 3);
  assert.equal(receipt.sampleName, '星系样本');
  assert.ok(receipt.samples > 0n);
  assert.ok(receipt.recovery < RULES.C);
  assertLedger(st);
});

test('U9 视界时代：黑洞种子、三档吸积与霍金辐射、终极吞噬、蒸发收尾与视界样本', () => {
  const st = createRun({ Q0: 1e8, K: 1.25 });
  withLaw(st, 'conserve');
  withLaw(st, 'crystal');
  // 升入时代 2 → 时代 3
  st.phi = quote.matureTo(st, RULES.starAscendMaturity) * 1.01;
  act(st, { type: 'mature', phi: st.phi });
  st.phiEra = ascendNeed(st).phiEra;
  assert.equal(act(st, { type: 'ascend' }).ok, true);
  st.phi = quote.matureTo(st, RULES.galaxyAscendMaturity) * 1.01;
  act(st, { type: 'mature', phi: st.phi });
  st.heavy = 1e8 * RULES.galaxyAscendHeavyFrac * 1.2;
  st.phiEra = ascendNeed(st).phiEra;
  assert.equal(act(st, { type: 'ascend' }).ok, true);
  assert.equal(era(st), 3);

  // 协同度不足不能进入视界时代
  st.phi = quote.matureTo(st, RULES.horizonAscendMaturity) * 1.01;
  act(st, { type: 'mature', phi: st.phi });
  st.phiEra = ascendNeed(st).phiEra;
  assert.match(act(st, { type: 'ascend' }).reason, /星系协同度/);

  // 补足协同度进入视界时代
  st.cohesion = RULES.horizonAscendCohesion * 1.1;
  assert.equal(act(st, { type: 'ascend' }).ok, true);
  assert.equal(era(st), 4);
  assert.equal(ascendNeed(st), null);
  assert.match(act(st, { type: 'setHorizon', mode: 1 }).reason, /事件视界黑洞/);

  // 预留一点凝聚结构用于测试终极吞噬
  st.phi = quote.formPhi(st, 1e7) + quote.horizonPhi(st, 3e6);
  assert.equal(act(st, { type: 'form', kind: 'nucleus', amount: 1e7 }).ok, true);
  assert.equal(act(st, { type: 'formHorizon', amount: 3e6 }).ok, true);
  assert.ok(st.horizon > 0n);
  assert.ok(horizonRate(st, 3) > horizonRate(st, 2) && horizonRate(st, 2) > horizonRate(st, 1));
  assertLedger(st);

  // 开启 2 档吸积：弥散质量转入已抽取与样本胚，且霍金辐射产出势
  assert.equal(act(st, { type: 'setHorizon', mode: 2, blankShare: 0.2 }).ok, true);
  const phiBefore = st.phi;
  wait(st, 5);
  assert.ok(st.settledQ > 0n && st.blank > 0n);
  assert.ok(st.phi > phiBefore);
  assertLedger(st);

  // 终极吞噬把剩余凝聚结构低损耗转为弥散质量
  assert.equal(act(st, { type: 'devour' }).ok, true);
  assert.equal(st.struct.nucleus, 0n);
  assertLedger(st);

  // 吸干弥散并蒸发黑洞核，结算带出四级样本（视界样本）
  assert.equal(act(st, { type: 'setHorizon', mode: 3, blankShare: 0.2 }).ok, true);
  wait(st, 40);
  assert.equal(st.free, 0n);
  assert.equal(act(st, { type: 'evaporateHorizon' }).ok, true);
  assert.equal(st.horizon, 0n);
  assertLedger(st);

  const { ok, receipt } = act(st, { type: 'settle', sampleTier: 3 });
  assert.equal(ok, true);
  assert.equal(receipt.era, 4);
  assert.equal(receipt.sampleName, '视界样本');
  assert.ok(receipt.samples > 0n);
  assert.ok(receipt.recovery < RULES.C);
});

test('U10 分级支撑：负载曲线计算 η/K，超载低于 5% 禁止启动', () => {
  const half = evaluateSupport(RULES, 1e6, 0); // T0 标称 2e6，半载
  const full = evaluateSupport(RULES, 2e6, 0); // 满载
  const over = evaluateSupport(RULES, 1e8, 0); // 严重超载
  assert.ok(half.canStart && half.eta > full.eta);
  assert.equal(over.canStart, false);
  assert.throws(() => createRun({ Q0: 1e8, supportTier: 0 }), /启动阈值/);
  const st = createRun({ Q0: 1e6, supportTier: 0 });
  assert.ok(Math.abs(st.K - half.K) < 1e-9);
  assert.equal(st.supportTier, 0);
  // T4 可承载 1.6e13 Q 且不溢出 long
  const t4 = evaluateSupport(RULES, 1.6e13, 4);
  assert.equal(t4.canStart, true);
});

test('U10 一次性增强件：槽位上限、防重复、各件真实生效且不突破上限 C', () => {
  assert.throws(() => createRun({ Q0: 1e6, augments: ['precharge', 'precharge'] }), /重复/);
  assert.throws(() => createRun({ Q0: 1e6, augments: ['precharge', 'superconduct', 'primer', 'fourth_slot'] }), /最多只能装入/);

  const st = createRun({ Q0: 1e6, K: 1.25, augments: ['precharge', 'primer', 'fourth_slot'] });
  assert.deepEqual(st.devices, [8, 8, 4]);
  assert.equal(autoAvailable(st), true);
  assert.ok(Math.abs(matureCostMult(st) - 0.75) < 1e-6);
  assert.equal(lawSlots(st), 4);
  // 装入 4 条规律均成功，且坍缩后保留预充电容阵的一半装置
  for (const law of ['resonate', 'crystal', 'conserve', 'selfexc']) withLaw(st, law);
  assert.equal(st.laws.length, 4);
  assert.deepEqual(st.devices, [4, 4, 2]);
  assertLedger(st);

  // 对比裸装 vs 起步+效率+精炼配装：显著加速且仍严格 < C
  const bare = runStrategy({ Q0: 1e6, K: 1.25, strategy: STRATEGIES.balanced() });
  const boosted = runStrategy({ Q0: 1e6, K: 1.25, augments: ['precharge', 'superconduct', 'primer'], strategy: STRATEGIES.balanced() });
  assert.ok(boosted.summary.seconds < bare.summary.seconds * 0.85, `boosted=${boosted.summary.seconds}, bare=${bare.summary.seconds}`);
  assert.ok(boosted.summary.recovery < RULES.C);
  assert.deepEqual(boosted.receipt.augments, ['precharge', 'superconduct', 'primer']);
});

test('U10 挑战宇宙：无星/高熵/单次规则改写与专属特殊样本', () => {
  // 1) 无星宇宙：禁止进入恒星时代与点燃恒星，成熟度 ≥ 6 可带出寂灭样本
  const sl = createRun({ Q0: 1e6, K: 1.25, challenge: 'starless' });
  withLaw(sl, 'resonate');
  sl.phi = quote.matureTo(sl, 6.5) * 1.01;
  act(sl, { type: 'mature', phi: sl.phi });
  sl.phiEra = 1e12;
  assert.match(act(sl, { type: 'ascend' }).reason, /无星宇宙/);
  assert.match(act(sl, { type: 'igniteStar', tier: 'dwarf', amount: 1e4 }).reason, /无星宇宙/);
  sl.phi = 1e12;
  act(sl, { type: 'buyFlux', amount: 5000 });
  act(sl, { type: 'setExtract', on: true, blankShare: 0.3 });
  wait(sl, 20);
  const slRes = act(sl, { type: 'settle', sampleTier: 'special' });
  assert.equal(slRes.ok, true);
  assert.equal(slRes.receipt.sampleName, '寂灭样本');
  assert.ok(slRes.receipt.samples > 0n);

  // 2) 高熵宇宙：弥散质量持续自然散失且不触发余辉
  const he = createRun({ Q0: 1e6, K: 1.25, challenge: 'highEntropy' });
  withLaw(he, 'afterglow');
  const lossBefore = he.loss;
  wait(he, 10);
  assert.ok(he.loss > lossBefore);
  assert.equal(he.phi, 0);
  assertLedger(he);

  // 3) 单次宇宙：禁止坍缩重启，成熟度 2 级自动解锁凝聚与抽取，成熟度 ≥ 5 可带出孤态样本
  const ss = createRun({ Q0: 1e6, K: 1.25, challenge: 'singleShot' });
  ss.phiEra = 1e12;
  assert.match(act(ss, { type: 'collapse', law: 'resonate' }).reason, /单次宇宙/);
  assert.equal(era(ss), 0);
  ss.phi = quote.matureTo(ss, 2.1) * 1.01;
  act(ss, { type: 'mature', phi: ss.phi });
  assert.equal(era(ss), 1); // 无需坍缩即可凝聚和抽取
  ss.phi = quote.matureTo(ss, 5.2) * 1.01 + quote.formPhi(ss, 1e5) + 1e10;
  act(ss, { type: 'mature', phi: quote.matureTo(ss, 5.2) * 1.01 });
  assert.equal(act(ss, { type: 'form', kind: 'nucleus', amount: 1e5 }).ok, true);
  act(ss, { type: 'buyFlux', amount: 5000 });
  act(ss, { type: 'setExtract', on: true, blankShare: 0.3 });
  wait(ss, 20);
  const ssRes = act(ss, { type: 'settle', sampleTier: 'special' });
  assert.equal(ssRes.ok, true);
  assert.equal(ssRes.receipt.sampleName, '孤态样本');
  assert.ok(ssRes.receipt.samples > 0n);
  assertLedger(ss);
});

test('U10 混沌模块：不装完全确定性，装入后同种子 100% 复现、不同种子有差异', () => {
  const c1 = deriveChaos('alpha-42');
  const c2 = deriveChaos('alpha-42');
  const c3 = deriveChaos('beta-99');
  assert.deepEqual(c1, c2);
  assert.notDeepEqual(c1, c3);

  const r1 = runStrategy({ Q0: 1e6, K: 1.25, augments: ['chaos_module'], seed: 'alpha-42', strategy: STRATEGIES.quick() });
  const r2 = runStrategy({ Q0: 1e6, K: 1.25, augments: ['chaos_module'], seed: 'alpha-42', strategy: STRATEGIES.quick() });
  const r3 = runStrategy({ Q0: 1e6, K: 1.25, augments: ['chaos_module'], seed: 'beta-99', strategy: STRATEGIES.quick() });
  assert.equal(r1.receipt.points, r2.receipt.points);
  assert.equal(r1.receipt.ticks, r2.receipt.ticks);
  assert.equal(r1.receipt.seed, 'alpha-42');
  assert.ok(r1.receipt.ticks !== r3.receipt.ticks || r1.receipt.points !== r3.receipt.points);
  assert.ok(r1.receipt.recovery < RULES.C && r3.receipt.recovery < RULES.C);
});

test('U11 分结构供电优先级：满电不超速，同级等比降速，欠压高优优先且低优停工不退化', () => {
  const st = createRun({ Q0: 1e6, K: 1.25 });
  withLaw(st, 'resonate');
  st.phi = 1e12;
  act(st, { type: 'buyFlux', amount: 4000 });
  act(st, { type: 'setExtract', on: true, blankShare: 0 });
  st.charge = 0.5;
  st.excitedFree = 1000;
  st.excited = 1000;
  st.heat = 2.5;

  // 1) 参数校验：非法域或越界优先级拒绝
  assert.match(act(st, { type: 'setPriority', target: 'unknown', priority: 1 }).reason, /不存在/);
  assert.match(act(st, { type: 'setPriority', target: 'strike', priority: 0 }).reason, /整数/);
  assert.match(act(st, { type: 'setPriority', target: 'strike', priority: 6 }).reason, /整数/);

  // 2) 满电（power = 1）时无论优先级怎么设，激活域满足率严格等于 1（不超速）
  assert.equal(act(st, { type: 'setPriority', priorities: { extract: 1, strike: 4 } }).ok, true);
  let alloc = powerAllocation(st);
  assert.equal(alloc.extract, 1);
  assert.equal(alloc.strike, 1);
  assert.equal(alloc.stars, 0);

  // 3) 默认同优先级欠压（power = 0.4）时所有激活域等比降速至 0.4
  assert.equal(act(st, { type: 'setPriority', priorities: { extract: 1, strike: 1 } }).ok, true);
  assert.equal(act(st, { type: 'setPower', power: 0.4 }).ok, true);
  alloc = powerAllocation(st);
  assert.ok(Math.abs(alloc.extract - 0.4) < 1e-9);
  assert.ok(Math.abs(alloc.strike - 0.4) < 1e-9);

  // 4) 欠压（power = 0.55）时把抽取设为 1、击发设为 4：抽取先吃满 100%，击发拿剩余功率或停工
  const d = powerDemands(st);
  const exactExtractPower = d.extract / d.total;
  assert.equal(act(st, { type: 'setPriority', priorities: { extract: 1, strike: 4 } }).ok, true);
  assert.equal(act(st, { type: 'setPower', power: exactExtractPower }).ok, true);
  alloc = powerAllocation(st);
  assert.ok(Math.abs(alloc.extract - 1) < 1e-9);
  assert.ok(alloc.strike < 1e-9);

  // 击发域停工时：抽取以 100% 满速推进，但击发蓄能、激发态与过热质量完全停滞不退化不丢进度
  const charge0 = st.charge;
  const excited0 = st.excitedFree;
  const loss0 = st.loss;
  const settled0 = st.settledQ;
  wait(st, 2);
  assert.equal(st.charge, charge0);
  assert.equal(st.excitedFree, excited0);
  assert.equal(st.loss, loss0); // 过热也不会白烧料
  assert.ok(st.settledQ > settled0); // 抽取满速推进
  assertLedger(st);

  // 5) 星系与恒星欠压分层：把 stars 设高优、galaxy 设低优停工时，已有 cohesion 不丢失，协同增益暂退为 1
  const gSt = createRun({ Q0: 1e7, K: 1.25 });
  withLaw(gSt, 'conserve');
  gSt.era = 3;
  gSt.heavy = 1e7 * 0.05;
  gSt.cohesion = 0.2;
  gSt.phi = 1e14;
  act(gSt, { type: 'buildNode', node: 'anchor', amount: 5e5 });
  act(gSt, { type: 'buildNode', node: 'feeder', amount: 5e5 });
  act(gSt, { type: 'buildNode', node: 'relay', amount: 5e5 });
  act(gSt, { type: 'igniteStar', tier: 'dwarf', amount: 5e5 });
  const incFull = starIncome(gSt);
  const gd = powerDemands(gSt);
  act(gSt, { type: 'setPriority', priorities: { stars: 1, strike: 2, galaxy: 5 } });
  act(gSt, { type: 'setPower', power: gd.stars / gd.total });
  const gAlloc = powerAllocation(gSt);
  assert.ok(Math.abs(gAlloc.stars - 1) < 1e-9);
  assert.ok(gAlloc.galaxy < 1e-9);
  const incNoGal = starIncome(gSt);
  assert.ok(incNoGal > 0 && incNoGal < incFull);
  wait(gSt, 5);
  assert.equal(gSt.cohesion, 0.2); // 已有协同度不退化
  assertLedger(gSt);
});

