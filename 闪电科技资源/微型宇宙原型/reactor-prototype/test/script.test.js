// 玩家脚本协议与受控沙箱测试

import { test } from 'node:test';
import assert from 'node:assert/strict';

import { createRun } from '../src/core.js';
import { RULES } from '../src/params.js';
import { createSnapshot, createQuoteApi, runPlayerScript } from '../src/script-api.js';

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
