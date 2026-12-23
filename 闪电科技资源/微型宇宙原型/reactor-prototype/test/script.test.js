// 玩家脚本协议与受控沙箱测试

import { test } from 'node:test';
import assert from 'node:assert/strict';

import { createRun } from '../src/core.js';
import { RULES } from '../src/params.js';
import { createEconomy, craftAutomationCore } from '../src/economy.js';
import {
  createSnapshot,
  createQuoteApi,
  runPlayerScript,
  runMultiRunScript,
  compareScripts,
  renderBuiltinSource,
} from '../src/script-api.js';

test('只读快照深度冻结且无法反向篡改规则核内部状态', () => {
  const st = createRun({ Q0: 1e6, K: 1.25 });
  const snap = createSnapshot(st);
  const q = createQuoteApi(st);
  assert.equal(snap.era, 0);
  assert.equal(snap.Q0, 1e6);
  assert.throws(() => {
    snap.phi = 999999;
  }, TypeError);
  assert.throws(() => {
    snap.struct.cloud = 123;
  }, TypeError);
  assert.equal(st.phi, 0);
  assert.ok(q.collapseNeed() > 0);
});

test('玩家脚本在隔离 VM 中完整打通一轮并正常结算', () => {
  const code = `
    function decide(snap, quotes, mem) {
      const acts = [];
      if (snap.autoAvailable) {
        if (!snap.auto.on) acts.push({ type: 'setAuto', on: true, level: 1 });
      } else if (snap.charge >= 1 - 1e-9) {
        acts.push({ type: 'strike' });
      }
      if (snap.extracting) {
        if (snap.free <= 0) acts.push({ type: 'settle', sampleTier: 0 });
        else if (snap.phi > 1) acts.push({ type: 'mature', phi: snap.phi * 0.999 });
        return acts;
      }
      if (snap.laws.length < 1 && snap.phiEra >= quotes.collapseNeed()) {
        acts.push({ type: 'collapse', law: 'resonate' });
        return acts;
      }
      const g = quotes.suggestDevice(1);
      if (g.intent) acts.push(g.intent);
      if (g.busy) return acts;
      const need = quotes.matureTo(3);
      if (need > 1) {
        if (snap.phi > 1) acts.push({ type: 'mature', phi: Math.min(snap.phi * 0.999, need) });
        return acts;
      }
      if (snap.laws.length < 1) return acts;
      const want = Math.min(snap.free / 120, quotes.fluxCap());
      const miss = want - snap.thr;
      if (miss > want * 1e-3) {
        const amt = Math.min(miss, (snap.phi * 0.999) / 3000, (snap.free * 0.99) / quotes.fluxMatterPerUnit());
        if (amt > 0) acts.push({ type: 'buyFlux', amount: amt });
        return acts;
      }
      mem.started = true;
      acts.push({ type: 'setExtract', on: true, blankShare: 0.1 });
      return acts;
    }
  `;
  const res = runPlayerScript({ code, Q0: 1e6, K: 1.25 });
  assert.equal(res.timedOut, false);
  assert.equal(res.scriptStats.errors, 0);
  assert.equal(res.receipt.sampleName, '凝聚样本');
  assert.ok(res.receipt.samples > 0n);
  assert.ok(res.receipt.recovery > 0.5 && res.receipt.recovery < RULES.C);
});

test('隔离沙箱阻止宿主逃逸、超时死循环与 memory 超限并自动回滚', () => {
  // 1) 沙箱内无 process / require
  const probeCode = `
    function decide(snap, quotes, mem) {
      if (typeof process !== 'undefined' || typeof require !== 'undefined') throw new Error('LEAK');
      mem.ok = true;
      return [{ type: 'settle' }];
    }
  `;
  const r0 = runPlayerScript({ code: probeCode, Q0: 1e6, K: 1.25 });
  assert.equal(r0.scriptStats.errors, 0);

  // 2) 死循环触发超时并回滚 memory
  const loopCode = `
    function decide(snap, quotes, mem) {
      if (!mem.step) { mem.step = 1; return []; }
      mem.step = 999;
      while (true) {}
    }
  `;
  const r1 = runPlayerScript({ code: loopCode, Q0: 1e6, K: 1.25, maxSeconds: 2, timeoutMs: 15, maxScriptErrors: 3 });
  assert.ok(r1.scriptStats.timedOutCalls >= 1);
  assert.ok(r1.scriptStats.rollbacks >= 1);

  // 3) memory 超出字节上限触发报错并回滚
  const memCode = `
    function decide(snap, quotes, mem) {
      mem.big = 'x'.repeat(5000);
      return [];
    }
  `;
  const r2 = runPlayerScript({ code: memCode, Q0: 1e6, K: 1.25, maxSeconds: 2, memoryLimitBytes: 1024, maxScriptErrors: 3 });
  assert.ok(r2.scriptStats.errors >= 1);
  assert.ok(r2.scriptStats.rollbacks >= 1);
  assert.match(r2.scriptStats.lastError, /memory 超出上限/);
});

test('onTick 回调、供电优先级脚本控制、标准策略报告与内置脚本源码实跑', () => {
  const condenseSrc = renderBuiltinSource('condense_cycle', { law: 'resonate', haloFrac: 0.15, matureX: 4, blankShare: 0.2, sampleTier: 0 });
  const r = runPlayerScript({ code: condenseSrc, label: '凝聚循环', Q0: 1e6, K: 1.25 });
  assert.equal(r.timedOut, false);
  assert.equal(r.scriptStats.errors, 0);
  assert.equal(r.report.label, '凝聚循环');
  assert.equal(r.report.sampleName, '凝聚样本');
  assert.ok(r.report.samples > 0n);
  assert.ok(r.report.pointsPerHour > 0);
  assert.ok(Math.abs(r.report.matterShare.settled + r.report.matterShare.blank + r.report.matterShare.loss + r.report.matterShare.discarded - 1) < 1e-6);

  // 脚本在欠压时动态调整供电优先级（保抽取）
  const brownoutCode = `
    function onTick(snap, quotes) {
      if (snap.t === 0) return [{ type: 'setPriority', priorities: { extract: 1, strike: 4 } }];
      if (snap.t === 2) return [{ type: 'settle' }];
      return [];
    }
  `;
  const rb = runPlayerScript({ code: brownoutCode, Q0: 1e6, K: 1.25, power: 0.5 });
  assert.equal(rb.scriptStats.errors, 0);
  assert.deepEqual(rb.state.powerPriorities, { strike: 4, extract: 1, stars: 1, galaxy: 1, horizon: 1 });
});

test('planRun + onTick 连续多轮自动调度：需安装自动化核心，自写脚本不受策略卡限制，真实扣入外部样本', () => {
  const econ = createEconomy();
  const autoCode = `
    function planRun(econ, lastReport, mem) {
      const n = mem.runs || 0;
      if (n >= 2) return null;
      mem.runs = n + 1;
      if (n === 0) return { label: '首轮T0', Q0: 1e6, supportTier: 0 };
      const augs = (econ.samples['凝聚样本'] || 0) >= 85 ? ['precharge'] : [];
      return { label: '二轮T1', Q0: 1e7, supportTier: 1, augments: augs };
    }
    ${renderBuiltinSource('condense_cycle', { law: 'resonate', haloFrac: 0.1, matureX: 3.5, blankShare: 0.2, sampleTier: 0 })}
  `;
  // 未装自动化核心时拒绝运行
  assert.throws(() => runMultiRunScript({ econ, code: autoCode }), /自动化核心/);

  // 装上核心后，即使没买 condense_cycle 策略卡，自写脚本也不受层级限制直接跑满 2 轮
  econ.samples['凝聚样本'] = 40n;
  craftAutomationCore(econ);
  const res = runMultiRunScript({ econ, code: autoCode, maxRuns: 5 });
  assert.equal(res.runsCompleted, 2);
  assert.equal(res.stopReason, '脚本主动停止');
  assert.equal(res.reports[0].supportTier, 0);
  assert.equal(res.reports[1].supportTier, 1);
  assert.deepEqual(res.reports[1].augments, ['precharge']);
  assert.ok(econ.points > 0n);
  assert.ok(econ.samples['凝聚样本'] > 1000n);
});

test('无界面沙盘批量对比：同一条件下不同脚本产出清晰对比报告', () => {
  const fastCode = renderBuiltinSource('condense_cycle', { law: 'resonate', haloFrac: 0, matureX: 2.5, blankShare: 0, sampleTier: 0 });
  const deepCode = renderBuiltinSource('condense_cycle', { law: 'crystal', haloFrac: 0.2, matureX: 6, blankShare: 0, sampleTier: 0 });
  const reports = compareScripts({
    Q0: 1e6,
    K: 1.25,
    scripts: [
      { label: '速轮脚本', code: fastCode },
      { label: '深榨脚本', code: deepCode },
    ],
  });
  assert.equal(reports.length, 2);
  assert.ok(reports[0].seconds < reports[1].seconds);
  assert.ok(reports[1].recovery > reports[0].recovery);
  assert.ok(reports[0].recovery < RULES.C && reports[1].recovery < RULES.C);
});

test('高阶内置策略卡（恒星/星系/视界）源码均可在隔离沙箱中完整通关', () => {
  const stellar = runPlayerScript({ code: renderBuiltinSource('stellar_cycle'), Q0: 5e7, K: 1.25, decideEveryTicks: 4 });
  assert.equal(stellar.timedOut, false);
  assert.equal(stellar.scriptStats.errors, 0);
  assert.equal(stellar.report.era, 2);
  assert.equal(stellar.report.sampleName, '恒星样本');
  assert.ok(stellar.report.samples > 0n);

  const galaxy = runPlayerScript({ code: renderBuiltinSource('galaxy_cycle'), Q0: 1e8, K: 1.25, augments: ['superconduct', 'primer'], decideEveryTicks: 4 });
  assert.equal(galaxy.timedOut, false);
  assert.equal(galaxy.scriptStats.errors, 0);
  assert.equal(galaxy.report.era, 3);
  assert.equal(galaxy.report.sampleName, '星系样本');
  assert.ok(galaxy.report.samples > 0n);

  const horizon = runPlayerScript({ code: renderBuiltinSource('horizon_full'), Q0: 1e9, K: 1.25, augments: ['superconduct', 'primer'], decideEveryTicks: 4 });
  assert.equal(horizon.timedOut, false);
  assert.equal(horizon.scriptStats.errors, 0);
  assert.equal(horizon.report.era, 4);
  assert.equal(horizon.report.sampleName, '视界样本');
  assert.ok(horizon.report.samples > 0n);
});

