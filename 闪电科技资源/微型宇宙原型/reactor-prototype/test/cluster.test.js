// 动态供电、暂停不计 N、2^(N-1) 多堆功耗、实时付费支援与跨堆物质传输防漏洞测试

import { test } from 'node:test';
import assert from 'node:assert/strict';

import { createRun, act, step, toQ, assertLedger, collapseNeed } from '../src/core.js';
import {
  createCluster,
  addReactor,
  linkSupport,
  transferMatter,
  stepCluster,
  assertClusterLedger,
  compareDualReactorScenarios,
} from '../src/cluster.js';
import { RULES } from '../src/params.js';

test('动态供电与暂停：供电不加速(>1拒绝)，断电冻结内部不白烧料，暂停不计入 N', () => {
  const st = createRun({ Q0: 1e6, K: 1.25 });
  assert.match(act(st, { type: 'setPower', power: 1.5 }).reason, /供电不加速/);
  assert.equal(act(st, { type: 'setPower', power: 0 }).ok, true);
  st.heat = 3;
  const loss0 = st.loss;
  const t0 = st.t;
  step(st, []);
  // 断电时现实 tick 前进，但内部不做功也不白烧过热质量
  assert.equal(st.t, t0 + 1);
  assert.equal(st.loss, loss0);
  assert.equal(st.charge, 0);

  // 暂停时连 tick 都不前进
  assert.equal(act(st, { type: 'setPaused', paused: true }).ok, true);
  step(st, []);
  assert.equal(st.t, t0 + 1);
  assertLedger(st);
});

test('多堆 2^(N-1) 耗电倍率与暂停不计入同时运行数量 N', () => {
  const cluster = createCluster({ totalPowerBudget: 2, basePowerPerReactor: 1 });
  const r1 = addReactor(cluster, { id: 'r1', Q0: 1e6, K: 1.25 });
  const r2 = addReactor(cluster, { id: 'r2', Q0: 1e6, K: 1.25, paused: true });
  // r2 暂停：N=1，总需求 1，供电满足率 100%
  let tickRes = stepCluster(cluster);
  assert.equal(tickRes.N, 1);
  assert.equal(tickRes.powerRatio, 1);
  assert.equal(r1.st.power, 1);

  // 取消 r2 暂停：N=2，倍率 2^(2-1)=2，总需求 2*2=4，预算 2 → 满足率 50%
  r2.st.paused = false;
  tickRes = stepCluster(cluster);
  assert.equal(tickRes.N, 2);
  assert.equal(tickRes.powerRatio, 0.5);
  assert.equal(r1.st.power, 0.5);
  assert.equal(r2.st.power, 0.5);
});

test('双堆实时付费支援：耗费来源堆有限质量；来源停机/暂停则支援归零', () => {
  const cluster = createCluster({ totalPowerBudget: 4 });
  const src = addReactor(cluster, { id: 'src', Q0: 1e6, K: 1.25 });
  const dst = addReactor(cluster, { id: 'dst', Q0: 1e6, K: 1.25 });
  // 未进入凝聚时代禁止建立支援链路
  assert.match(linkSupport(cluster, 'src', 'dst', 1).reason, /通讯接口/);

  src.st.phiEra = collapseNeed(src.st);
  act(src.st, { type: 'collapse', law: 'resonate' });
  assert.equal(linkSupport(cluster, 'src', 'dst', 1).ok, true);

  const lossBefore = src.st.loss;
  for (let i = 0; i < 40; i++) stepCluster(cluster);
  assert.ok(src.st.loss > lossBefore); // 支援确实消耗了来源堆有限质量
  assert.ok(dst.st.externalSupportBoost > 0);
  assertClusterLedger(cluster);

  // 暂停来源堆后，目标堆支援立即归零，绝不免费白嫖
  src.st.paused = true;
  stepCluster(cluster);
  assert.equal(dst.st.externalSupportBoost, 0);
  assertClusterLedger(cluster);
});

test('跨堆物质传输：单持有者精确守恒、防低 K 无限接收、防循环互传与暂停拦截', () => {
  const cluster = createCluster({ totalPowerBudget: 4, transferLoss: 0.03 });
  const a = addReactor(cluster, { id: 'a', Q0: 1e7, K: 2 });
  const b = addReactor(cluster, { id: 'b', Q0: 1e6, K: 1 }); // 低投料低 K 堆，开局锁定的最大接收上限 = 5e5 Q
  a.st.phiEra = collapseNeed(a.st);
  b.st.phiEra = collapseNeed(b.st);
  act(a.st, { type: 'collapse', law: 'resonate' });
  act(b.st, { type: 'collapse', law: 'resonate' });

  // 1) 试图塞入超过开局锁定 50% 额度被拒
  assert.match(transferMatter(cluster, 'a', 'b', 8e5).reason, /累计接收额度/);
  // 2) 合法传输 4e5 Q，承担 3% 损耗，双方及全集群账本严格闭合
  const res = transferMatter(cluster, 'a', 'b', 4e5);
  assert.equal(res.ok, true);
  assert.ok(Math.abs(res.netQ - 4e5 * 0.97) < 1e-3);
  assertClusterLedger(cluster);

  // 3) 即使 b 把接收的库存花掉，累计接收额度也不会重置/重发免费额度
  b.st.free -= 300000n * RULES.NQ;
  b.st.loss += 300000n * RULES.NQ;
  assert.match(transferMatter(cluster, 'a', 'b', 2e5).reason, /累计接收额度/);

  // 4) 循环互传只会净亏 3% 传输损耗
  const totalLossBefore = a.st.loss + b.st.loss;
  assert.equal(transferMatter(cluster, 'b', 'a', 1e5).ok, true);
  assert.ok(a.st.loss + b.st.loss > totalLossBefore);
  assertClusterLedger(cluster);

  // 5) 暂停状态拦截传输
  b.st.paused = true;
  assert.match(transferMatter(cluster, 'a', 'b', 5e4).reason, /暂停/);
});

test('双堆五种对照实验全部闭合并产出清晰差异', () => {
  const results = compareDualReactorScenarios({ Q0: 1e6, K: 1.25, totalPowerBudget: 2 });
  assert.equal(results.length, 5);
  for (const r of results) {
    assert.ok(r.recovery > 0.5 && r.recovery < RULES.C, `${r.name} rec=${r.recovery}`);
    assert.ok(r.wallSeconds > 0);
  }
  // 相同总预算 2 下：顺序运行(N=1) 避免 2^(N-1) 限电惩罚，总耗能低于并发独立(N=2)
  assert.ok(results[0].energyUsed < results[1].energyUsed);
});
