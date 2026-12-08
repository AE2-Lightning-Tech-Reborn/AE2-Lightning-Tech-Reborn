// 多堆集群调度与双堆协同模块：
// - 多台同时运行耗电倍率 2^(N-1)（暂停或已结算堆不计入 N）
// - 实时付费工作支援：来源堆消耗自身有限弥散质量（记入 loss），为运行中的目标堆提供渐近上限产势加成（绝不直接乘提取率/点数）
// - 内部物质传输：严格单持有者精确 BigInt 守恒、承担不可逆传输损耗（防循环互传）、受开局锁定累计接收上限约束（防低 K 刷接收）

import { createRun, step, act, assertLedger, ledger, toQ, era } from './core.js';
import { RULES } from './params.js';
import { plan } from './strategies.js';

export function createCluster({
  totalPowerBudget = 4,
  basePowerPerReactor = 1,
  transferLoss = 0.03,
  supportBurnRate = 2e-4,
  supportMaxBoost = 0.8,
  rules = RULES,
} = {}) {
  return {
    R: rules,
    t: 0,
    totalPowerBudget,
    basePowerPerReactor,
    transferLoss,
    supportBurnRate,
    supportMaxBoost,
    reactors: [],
    supportLinks: [], // { fromId, toId, intensity }
    totalPowerUsed: 0, // 累计消耗功率-秒（用于能源成本比较）
    transferLog: [],
  };
}

export function addReactor(cluster, { id, Q0, K = null, supportTier = null, supportCount = 1, augments = [], challenge = null, seed = null, paused = false, strategy = null }) {
  if (cluster.reactors.some((r) => r.id === id)) throw new Error(`堆 ID 重复：${id}`);
  const st = createRun({ Q0, K, supportTier, supportCount, augments, challenge, seed, rules: cluster.R, runId: id });
  st.paused = Boolean(paused);
  const entry = { id, st, strategy, supportBurnAcc: 0 };
  cluster.reactors.push(entry);
  return entry;
}

export function getReactor(cluster, id) {
  return cluster.reactors.find((r) => r.id === id) ?? null;
}

// 建立实时付费工作支援链路（要求来源堆已达凝聚时代解锁通讯接口）
export function linkSupport(cluster, fromId, toId, intensity = 1) {
  if (fromId === toId) return { ok: false, reason: '不能自己支援自己' };
  const from = getReactor(cluster, fromId);
  const to = getReactor(cluster, toId);
  if (!from || !to) return { ok: false, reason: '目标堆不存在' };
  if (era(from.st) < 1) return { ok: false, reason: '来源堆尚未进入凝聚时代，未解锁通讯接口' };
  if (!(intensity > 0 && intensity <= 1)) return { ok: false, reason: '支援强度必须在 (0, 1] 之间' };
  cluster.supportLinks = cluster.supportLinks.filter((l) => !(l.fromId === fromId && l.toId === toId));
  cluster.supportLinks.push({ fromId, toId, intensity });
  return { ok: true };
}

export function unlinkSupport(cluster, fromId, toId) {
  cluster.supportLinks = cluster.supportLinks.filter((l) => !(l.fromId === fromId && l.toId === toId));
}

// 内部物质传输：每份物质只有一个持有者，不可逆传输损耗防循环互传，累计接收上限开局锁定不重发
export function transferMatter(cluster, fromId, toId, amountQ) {
  if (fromId === toId) return { ok: false, reason: '不能向自身传输物质' };
  const from = getReactor(cluster, fromId);
  const to = getReactor(cluster, toId);
  if (!from || !to) return { ok: false, reason: '反应堆不存在' };
  if (from.st.settled || to.st.settled) return { ok: false, reason: '已结算的反应堆不能传输物质' };
  if (from.st.paused || to.st.paused) return { ok: false, reason: '暂停中的反应堆不能传输物质' };
  if (era(from.st) < 1 || era(to.st) < 1) return { ok: false, reason: '双方均须进入凝聚时代解锁通讯接口' };
  if (!(amountQ > 0) || !Number.isFinite(amountQ)) return { ok: false, reason: '传输数量无效' };

  const R = cluster.R;
  const nq = Number(R.NQ);
  const take = BigInt(Math.floor(amountQ * nq));
  if (take <= 0n) return { ok: false, reason: '传输数量过小' };
  if (take > from.st.free) return { ok: false, reason: '来源堆弥散质量不足' };

  const lost = BigInt(Math.floor(amountQ * cluster.transferLoss * nq));
  const net = take - lost;
  if (net <= 0n) return { ok: false, reason: '扣除传输损耗后净转入量为零' };
  const remainQuota = to.st.maxTransferIn - to.st.transferredIn;
  if (net > remainQuota) {
    return { ok: false, reason: `超出目标堆开局锁定的累计接收额度（剩余 ${toQ(R, remainQuota).toFixed(0)} Q）` };
  }

  from.st.free -= take;
  from.st.loss += lost;
  from.st.transferredOut += net;
  to.st.free += net;
  to.st.transferredIn += net;

  // 立即钳制来源堆弥散激发态
  const freeFromQ = toQ(R, from.st.free);
  if (from.st.excitedFree > freeFromQ) {
    from.st.excitedFree = freeFromQ;
    from.st.excited = from.st.excitedFree + from.st.excitedStruct;
  }

  assertLedger(from.st);
  assertLedger(to.st);
  assertClusterLedger(cluster);
  cluster.transferLog.push({ t: cluster.t, fromId, toId, sentQ: amountQ, netQ: toQ(R, net), lostQ: toQ(R, lost) });
  return { ok: true, netQ: toQ(R, net), lostQ: toQ(R, lost) };
}

// 校验单堆与全集群总质量守恒：ΣQ0 === Σ(free + struct + stars + galaxy + horizon + embedded + settled + blank + loss)
export function assertClusterLedger(cluster) {
  let sumQ0 = 0n;
  let sumPhys = 0n;
  let sumIn = 0n;
  let sumOut = 0n;
  for (const r of cluster.reactors) {
    assertLedger(r.st);
    const l = ledger(r.st);
    sumQ0 += l.Q0;
    sumPhys += l.free + l.structure + l.stars + l.galaxy + l.horizon + l.embedded + l.settled + l.blank + l.loss;
    sumIn += l.transferredIn;
    sumOut += l.transferredOut;
  }
  if (sumIn !== sumOut) throw new Error(`跨堆传输账不平：总转入 ${sumIn} !== 总转出 ${sumOut}`);
  if (sumPhys !== sumQ0) throw new Error(`集群总质量账不平：ΣQ0=${sumQ0}，物理合计=${sumPhys}`);
  return { sumQ0, sumPhys, sumIn, sumOut };
}

// 推进集群 1 tick：按同时运行数量 N 分配 2^(N-1) 耗电倍率、结算付费实时支援、驱动各堆推进
export function stepCluster(cluster, customIntents = {}) {
  const R = cluster.R;
  const running = cluster.reactors.filter((r) => !r.st.settled && !r.st.paused);
  const N = running.length;
  const mult = N > 0 ? 2 ** (N - 1) : 0;
  const totalDemand = N * cluster.basePowerPerReactor * mult;
  const ratio = totalDemand > 0 ? Math.min(1, cluster.totalPowerBudget / totalDemand) : 1;
  const actualPower = Math.min(cluster.totalPowerBudget, totalDemand);
  cluster.totalPowerUsed += actualPower * R.dt;

  // 清空所有堆的瞬时外部支援加成，再根据有效链路实时付费计算
  for (const r of cluster.reactors) {
    r.st.externalSupportBoost = 0;
    if (!r.st.settled && !r.st.paused) r.st.power = ratio;
  }

  // 实时付费工作支援：仅当来源堆与目标堆均运行、供电 > 0 且来源堆已解锁通讯接口时扣减来源堆有限弥散质量
  const boostSum = new Map();
  const nq = Number(R.NQ);
  for (const link of cluster.supportLinks) {
    const from = getReactor(cluster, link.fromId);
    const to = getReactor(cluster, link.toId);
    if (!from || !to) continue;
    if (from.st.settled || from.st.paused || to.st.settled || to.st.paused) continue;
    if (era(from.st) < 1 || from.st.power <= 0 || to.st.power <= 0 || from.st.free <= 0n) continue;
    const burnRate = toQ(R, from.st.free) * cluster.supportBurnRate * link.intensity * from.st.power;
    from.supportBurnAcc += burnRate * R.dt * nq;
    const whole = Math.floor(from.supportBurnAcc);
    if (whole >= 1) {
      from.supportBurnAcc -= whole;
      let burned = BigInt(whole);
      if (burned > from.st.free) burned = from.st.free;
      from.st.free -= burned;
      from.st.loss += burned;
      const freeFromQ = toQ(R, from.st.free);
      if (from.st.excitedFree > freeFromQ) {
        from.st.excitedFree = freeFromQ;
        from.st.excited = from.st.excitedFree + from.st.excitedStruct;
      }
    }
    // 支援强度按来源堆剩余弥散占比与供电缩放（停机/耗尽则归零）
    const work = (toQ(R, from.st.free) / toQ(R, from.st.Q0)) * link.intensity * from.st.power;
    boostSum.set(to.id, (boostSum.get(to.id) ?? 0) + work);
  }
  for (const [id, w] of boostSum.entries()) {
    const to = getReactor(cluster, id);
    if (to) to.st.externalSupportBoost = (cluster.supportMaxBoost * w) / (w + 0.5);
  }

  for (const r of cluster.reactors) {
    if (r.st.settled) continue;
    let intents = customIntents[r.id] ?? [];
    if (!r.st.paused && r.strategy && intents.length === 0) intents = r.strategy(r.st);
    step(r.st, intents);
  }
  cluster.t += 1;
  return { N, powerRatio: ratio, actualPower };
}

// 相同总外部投入（2 × 1e7 Q）与相同总供电预算（2 单位）下的五种双堆对照实验
export function compareDualReactorScenarios({ Q0 = 1e7, K = 1.25, totalPowerBudget = 2, maxSeconds = 4 * 3600 } = {}) {
  const maxTicks = Math.ceil(maxSeconds / RULES.dt);
  const makeStrat = () => plan({ laws: ['resonate', 'crystal'], struct: { nucleus: 0.2 }, collapseWhen: 'first', matureX: 6 });

  const summarize = (name, cluster) => {
    assertClusterLedger(cluster);
    let points = 0n;
    let totalQ0 = 0n;
    for (const r of cluster.reactors) {
      if (!r.st.settled) act(r.st, { type: 'settle' });
      points += r.st.receipt.points;
      totalQ0 += r.st.Q0;
    }
    const recovery = Number(points) / (RULES.P * toQ(RULES, totalQ0));
    const wallSeconds = cluster.t * RULES.dt;
    return {
      name,
      wallSeconds,
      recovery,
      points,
      recoveryPerHour: recovery / (wallSeconds / 3600),
      energyUsed: cluster.totalPowerUsed,
    };
  };

  // 1. 单堆连续两轮（顺序无并发，N 恒为 1，满速）
  const cSeq = createCluster({ totalPowerBudget });
  addReactor(cSeq, { id: 'r1', Q0, K, strategy: makeStrat() });
  addReactor(cSeq, { id: 'r2', Q0, K, paused: true, strategy: makeStrat() });
  for (let i = 0; i < maxTicks && (!cSeq.reactors[0].st.settled || !cSeq.reactors[1].st.settled); i++) {
    if (cSeq.reactors[0].st.settled && cSeq.reactors[1].st.paused) cSeq.reactors[1].st.paused = false;
    stepCluster(cSeq);
  }
  const s1 = summarize('1. 两堆顺序运行（N=1 满速）', cSeq);

  // 2. 两堆同时独立运行（N=2，受 2^(2-1) 耗电倍率约束，总需求 4 > 预算 2 → 每台 50% 供电）
  const cPar = createCluster({ totalPowerBudget });
  addReactor(cPar, { id: 'r1', Q0, K, strategy: makeStrat() });
  addReactor(cPar, { id: 'r2', Q0, K, strategy: makeStrat() });
  for (let i = 0; i < maxTicks && (!cPar.reactors[0].st.settled || !cPar.reactors[1].st.settled); i++) {
    stepCluster(cPar);
  }
  const s2 = summarize('2. 两堆并发独立（N=2 限电）', cPar);

  // 3. 供电充裕（budget=4）两堆并发独立
  const cParFull = createCluster({ totalPowerBudget: 4 });
  addReactor(cParFull, { id: 'r1', Q0, K, strategy: makeStrat() });
  addReactor(cParFull, { id: 'r2', Q0, K, strategy: makeStrat() });
  for (let i = 0; i < maxTicks && (!cParFull.reactors[0].st.settled || !cParFull.reactors[1].st.settled); i++) {
    stepCluster(cParFull);
  }
  const s3 = summarize('3. 充裕供电并发（budget=4）', cParFull);

  // 4. 慢堆实时支援快堆 + 交接（预算 4 下慢堆先建通讯支援快堆，快堆结算后慢堆收尾）
  const cSup = createCluster({ totalPowerBudget: 4 });
  addReactor(cSup, { id: 'slow', Q0, K, strategy: plan({ laws: ['conserve', 'resonate', 'crystal'], struct: { nucleus: 0.25, halo: 0.25 }, collapseWhen: 'first', matureX: 8 }) });
  addReactor(cSup, { id: 'fast', Q0, K, strategy: makeStrat() });
  let linked = false;
  for (let i = 0; i < maxTicks && (!cSup.reactors[0].st.settled || !cSup.reactors[1].st.settled); i++) {
    if (!linked && era(cSup.reactors[0].st) >= 1 && !cSup.reactors[1].st.settled) {
      linkSupport(cSup, 'slow', 'fast', 1);
      linked = true;
    }
    if (linked && cSup.reactors[1].st.settled) unlinkSupport(cSup, 'slow', 'fast');
    stepCluster(cSup);
  }
  const s4 = summarize('4. 慢堆付费支援快堆（budget=4）', cSup);

  // 5. 物质传输交接（预算 4 下 r1 向低 K/高成熟度 r2 转移 30% 质量并各自结算）
  const cTr = createCluster({ totalPowerBudget: 4 });
  addReactor(cTr, { id: 'donor', Q0, K, strategy: plan({ laws: ['resonate'], matureX: 4 }) });
  addReactor(cTr, { id: 'recv', Q0, K, strategy: plan({ laws: ['conserve', 'resonate', 'crystal'], struct: { nucleus: 0.3, halo: 0.3 }, collapseWhen: 'first', matureX: 8 }) });
  let transferred = false;
  for (let i = 0; i < maxTicks && (!cTr.reactors[0].st.settled || !cTr.reactors[1].st.settled); i++) {
    if (!transferred && era(cTr.reactors[0].st) >= 1 && era(cTr.reactors[1].st) >= 1 && toQ(RULES, cTr.reactors[0].st.free) > Q0 * 0.4) {
      const r = transferMatter(cTr, 'donor', 'recv', Q0 * 0.35);
      if (r.ok) transferred = true;
    }
    stepCluster(cTr);
  }
  const s5 = summarize('5. 双堆物质传输交接（budget=4）', cTr);

  return [s1, s2, s3, s4, s5];
}
