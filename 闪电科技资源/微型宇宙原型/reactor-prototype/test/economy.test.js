// 外部多轮经济循环、转化器稀有来源速率升级与样本配方测试

import { test } from 'node:test';
import assert from 'node:assert/strict';

import {
  createEconomy,
  craftAutomationCore,
  craftStrategyCard,
  upgradeConverter,
  convertPoints,
  executeEconomicRun,
  simulateFullProgression,
  CONVERTER_SOURCES,
} from '../src/economy.js';
import { listBuiltinScripts, getBuiltinScriptSource, STRATEGY_CARDS } from '../src/automation.js';
import { STRATEGIES } from '../src/strategies.js';

test('转化器：普通来源首轮开放；稀有来源未升级禁开放，升级后提高速率上限且单价不变', () => {
  const econ = createEconomy({ converters: 2 });
  econ.points = 50_000_000n;
  // 普通来源 0 级即可兑换
  const c0 = convertPoints(econ, 0, 'common_ore', 10);
  assert.equal(c0.count, 640n);
  assert.equal(c0.unitPrice, CONVERTER_SOURCES.common_ore.unitPrice);

  // 稀有来源未装升级件被拒绝
  assert.throws(() => convertPoints(econ, 0, 'rare_alloy', 10), /尚未安装/);

  // 只升级第 0 台转化器，第 1 台仍未开放（按台按类独立）
  econ.samples['凝聚样本'] = 80n;
  const u1 = upgradeConverter(econ, 0, 'rare_alloy');
  assert.equal(u1.level, 1);
  assert.equal(u1.rate, 0.5);
  assert.throws(() => convertPoints(econ, 1, 'rare_alloy', 10), /尚未安装/);

  // 升到 Lv1 与 Lv2 比较：单价恒定，速率上限严格按等级提升
  const r1 = convertPoints(econ, 0, 'rare_alloy', 100);
  assert.equal(r1.count, 50n); // 0.5/s * 100s
  assert.equal(r1.unitPrice, CONVERTER_SOURCES.rare_alloy.unitPrice);

  econ.samples['恒星样本'] = 100n;
  upgradeConverter(econ, 0, 'rare_alloy');
  const r2 = convertPoints(econ, 0, 'rare_alloy', 100);
  assert.equal(r2.count, 200n); // 2/s * 100s
  assert.equal(r2.unitPrice, CONVERTER_SOURCES.rare_alloy.unitPrice);
});

test('支撑与增强件样本不足时禁止启动经济周目', () => {
  const econ = createEconomy();
  assert.throws(
    () => executeEconomicRun(econ, { Q0: 1e7, supportTier: 1, strategy: STRATEGIES.quick() }),
    /样本不足/,
  );
  // T0 裸装无需样本，首轮可顺利启动并带出凝聚样本
  const rec = executeEconomicRun(econ, { Q0: 1e6, supportTier: 0, strategy: STRATEGIES.tutorial() });
  assert.equal(rec.sampleName, '凝聚样本');
  assert.ok(rec.samplesGained >= 150n);
  assert.equal(econ.samples['凝聚样本'], rec.samplesGained);
});

test('自动化核心与策略卡逐级解锁：未解锁不显示源码，解锁后可查看并带参数生成', () => {
  const econ = createEconomy();
  // 未装核心前全部内置脚本不暴露源码
  assert.equal(listBuiltinScripts(econ).every((x) => !x.unlocked && x.source === null), true);
  assert.throws(() => getBuiltinScriptSource(econ, 'basic_assist'), /自动化核心/);
  assert.throws(() => craftStrategyCard(econ, 'condense_cycle'), /自动化核心/);
  assert.throws(() => craftAutomationCore(econ), /样本不足/);

  // 凑够凝聚样本安装自动化核心：自动解锁 basic_assist，其余仍锁定隐藏源码
  econ.samples['凝聚样本'] = 120n;
  const coreRes = craftAutomationCore(econ);
  assert.equal(coreRes.installed, true);
  assert.equal(econ.automationCore, true);
  assert.equal(econ.samples['凝聚样本'], 80n);

  const list1 = listBuiltinScripts(econ);
  assert.equal(list1.find((x) => x.id === 'basic_assist').unlocked, true);
  assert.ok(list1.find((x) => x.id === 'basic_assist').source.includes('function onTick'));
  assert.equal(list1.find((x) => x.id === 'condense_cycle').unlocked, false);
  assert.equal(list1.find((x) => x.id === 'condense_cycle').source, null);
  assert.throws(() => getBuiltinScriptSource(econ, 'condense_cycle'), /尚未解锁策略卡/);

  // 制作凝聚循环策略卡后即可读取源码并支持自定义参数
  craftStrategyCard(econ, 'condense_cycle');
  assert.equal(econ.samples['凝聚样本'], 20n);
  const src = getBuiltinScriptSource(econ, 'condense_cycle', { law: 'crystal', matureX: 5 });
  assert.match(src, /const LAW = "crystal"/);
  assert.match(src, /const TARGET_MATURITY = 5/);
});

test('全链路多轮自循环：T0 首轮 → T1–T3 跃迁 → 三类挑战 → 混沌模组 T4 终局 → 自动化核心/全策略卡 → 转化器满级', () => {
  const { econ, steps, convOut } = simulateFullProgression();
  assert.equal(steps.length, 9);
  for (const s of steps) {
    assert.equal(s.timedOut, false, `${s.label} 超时`);
    assert.ok(s.samplesGained > 0n, `${s.label} 未带出样本`);
  }
  assert.equal(econ.automationCore, true);
  assert.equal(econ.strategyCards.length, STRATEGY_CARDS.length);
  assert.equal(econ.converters[0].levels.rare_alloy, 4);
  assert.equal(convOut.count, 24n * 600n);
  // 全部样本余额均非负
  for (const [k, v] of Object.entries(econ.samples)) {
    assert.ok(v >= 0n, `${k} 余额为负`);
  }
});
