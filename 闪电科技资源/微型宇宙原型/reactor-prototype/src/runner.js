// 运行器：把一个策略接到规则核上，跑到结算或超时，并记录关键事件。

import { createRun, step, assertLedger, toQ, grade, maturity } from './core.js';
import { RULES, lawById } from './params.js';

export function runStrategy({
  Q0,
  K = null,
  supportTier = null,
  supportCount = 1,
  augments = [],
  challenge = null,
  seed = null,
  power = 1,
  strategy,
  rules = RULES,
  maxSeconds = 24 * 3600,
  checkEvery = 2000,
}) {
  const st = createRun({ Q0, K, supportTier, supportCount, augments, challenge, seed, power, rules });
  const events = [];
  const maxTicks = Math.ceil(maxSeconds / rules.dt);
  let timedOut = false;

  while (!st.settled) {
    if (st.t >= maxTicks) {
      timedOut = true;
      step(st, [{ type: 'settle' }]);
      break;
    }
    const intents = strategy(st);
    const results = step(st, intents);
    for (let i = 0; i < intents.length; i++) {
      const it = intents[i];
      const res = results[i];
      if (!res || !res.ok) continue;
      const sec = st.t * rules.dt;
      if (it.type === 'collapse') {
        events.push({ sec, text: `坍缩，取得规律“${lawById(rules, it.law).name}”（成熟度 ${maturity(st).toFixed(2)}）` });
      } else if (it.type === 'ascend') {
        events.push({ sec, text: `时代跃迁 → 时代 ${res.era}（成熟度 ${maturity(st).toFixed(2)}）` });
      } else if (it.type === 'form') {
        events.push({ sec, text: `凝聚 ${it.kind} ${((it.amount / toQ(rules, st.Q0)) * 100).toFixed(0)}%` });
      } else if (it.type === 'igniteStar') {
        events.push({ sec, text: `点燃恒星 ${it.tier} ${((it.amount / toQ(rules, st.Q0)) * 100).toFixed(0)}%` });
      } else if (it.type === 'buildNode') {
        events.push({ sec, text: `建星系节点 ${it.node} ${((it.amount / toQ(rules, st.Q0)) * 100).toFixed(0)}%` });
      } else if (it.type === 'setExtract' && it.on) {
        events.push({ sec, text: `开始抽取，成熟度 ${maturity(st).toFixed(2)}，提取率 ${(grade(st) * 100).toFixed(1)}%` });
      } else if (it.type === 'setHorizon' && it.mode > 0) {
        events.push({ sec, text: `开启黑洞 ${it.mode} 档吸积，成熟度 ${maturity(st).toFixed(2)}，提取率 ${(grade(st) * 100).toFixed(1)}%` });
      } else if (it.type === 'devour') {
        events.push({ sec, text: `黑洞终极吞噬（成熟度 ${maturity(st).toFixed(2)}）` });
      } else if (it.type === 'dissolve') {
        events.push({ sec, text: `溶解 ${it.kind}` });
      } else if (it.type === 'settle') {
        events.push({ sec, text: `结算，成熟度 ${maturity(st).toFixed(2)}` });
      }
    }
    if (st.t % checkEvery === 0) assertLedger(st);
  }
  assertLedger(st);

  const r = st.receipt;
  const q0 = toQ(rules, st.Q0);
  const m = r.matter;
  const discarded =
    m.discardedFree +
    m.discardedStruct +
    (m.discardedStars ?? 0n) +
    (m.discardedGalaxy ?? 0n) +
    (m.discardedHorizon ?? 0n) +
    m.discardedEmbedded;
  return {
    state: st,
    receipt: r,
    events,
    timedOut,
    summary: {
      Q0: q0,
      K: st.K,
      seconds: r.seconds,
      recovery: r.recovery,
      settledShare: toQ(rules, m.settled) / q0,
      lossShare: toQ(rules, m.loss) / q0,
      discardedShare: toQ(rules, discarded) / q0,
      blankShare: toQ(rules, m.blank) / q0,
      collapse: r.counts.collapse,
      era: r.era,
      maturity: r.maturity,
      rejected: r.counts.rejected,
      recoveryPerHour: r.recovery / (r.seconds / 3600),
    },
  };
}
