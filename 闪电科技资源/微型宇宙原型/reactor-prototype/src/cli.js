#!/usr/bin/env node
// 命令行入口：
//   node src/cli.js run --q 1e9 --k 1.25 --strategy horizon [--support 2] [--augments precharge,superconduct] [--challenge starless] [--seed s1]
//   node src/cli.js sweep [--k 1.25] [--q 1e6,1e7,1e8,1e9] [--strategies a,b]
//   node src/cli.js script --file <path> [--q 1e6] [--k 1.25]
//   node src/cli.js compare-eras [--q 1e9] [--k 1.25]

import { readFileSync } from 'node:fs';
import { runStrategy } from './runner.js';
import { runPlayerScript, runMultiRunScript, compareScripts, renderBuiltinSource } from './script-api.js';
import { createEconomy, craftAutomationCore, simulateFullProgression } from './economy.js';
import { compareDualReactorScenarios } from './cluster.js';
import { STRATEGIES, plan } from './strategies.js';
import { RULES } from './params.js';

function parseArgs(argv) {
  const args = { _: [] };
  for (let i = 0; i < argv.length; i++) {
    const a = argv[i];
    if (a.startsWith('--')) {
      args[a.slice(2)] = argv[i + 1];
      i += 1;
    } else {
      args._.push(a);
    }
  }
  return args;
}

function fmtTime(sec) {
  if (sec < 60) return `${sec.toFixed(0)}秒`;
  if (sec < 3600) return `${(sec / 60).toFixed(1)}分`;
  return `${(sec / 3600).toFixed(2)}时`;
}

function pct(x) {
  return `${(x * 100).toFixed(1)}%`;
}

function pad(s, n) {
  s = String(s);
  let w = 0;
  for (const ch of s) w += ch.charCodeAt(0) > 0x2e7f ? 2 : 1;
  return s + ' '.repeat(Math.max(0, n - w));
}

function parseCommon(args) {
  const Q0 = Number(args.q ?? 2e6);
  const supportTier = args.support !== undefined ? Number(args.support) : null;
  const K = supportTier === null ? Number(args.k ?? 1.25) : null;
  const augments = args.augments ? args.augments.split(',').filter(Boolean) : [];
  const challenge = args.challenge ?? null;
  const seed = args.seed ?? null;
  return { Q0, K, supportTier, augments, challenge, seed };
}

function cmdRun(args) {
  const common = parseCommon(args);
  const name = args.strategy ?? 'balanced';
  if (!STRATEGIES[name]) throw new Error(`未知策略 ${name}，可选：${Object.keys(STRATEGIES).join(', ')}`);
  const out = runStrategy({ ...common, strategy: STRATEGIES[name]() });
  console.log(
    `规则 ${RULES.version}  投入 ${common.Q0.toExponential(2)} Q  K=${out.summary.K.toFixed(2)}  策略 ${name}` +
      (common.augments.length ? `  增强件 [${common.augments.join(',')}]` : '') +
      (common.challenge ? `  挑战 ${common.challenge}` : ''),
  );
  for (const e of out.events) console.log(`  ${pad(fmtTime(e.sec), 9)} ${e.text}`);
  const s = out.summary;
  console.log(`轮长 ${fmtTime(s.seconds)}${out.timedOut ? '（超时强制结算）' : ''}`);
  console.log(`回收率 ${pct(s.recovery)}   点数 ${out.receipt.points}`);
  console.log(
    `质量去向：已抽取 ${pct(s.settledShare)}  散失 ${pct(s.lossShare)}  样本胚 ${pct(s.blankShare)}  结算时作废 ${pct(s.discardedShare)}`,
  );
  console.log(
    `时代 ${s.era}  坍缩 ${s.collapse} 次  成熟度 ${s.maturity.toFixed(2)}  样本 ${out.receipt.samples}${out.receipt.sampleName ? `(${out.receipt.sampleName})` : ''}  被拒动作 ${s.rejected} 个`,
  );
}

function cmdScript(args) {
  if (!args.file) throw new Error('请使用 --file 指定玩家脚本文件路径');
  const code = readFileSync(args.file, 'utf8');
  if (args.multi !== undefined) {
    const econ = createEconomy();
    econ.samples['凝聚样本'] = 40n;
    craftAutomationCore(econ);
    const maxRuns = Number(args.runs ?? 3);
    const res = runMultiRunScript({ econ, code, maxRuns, decideEveryTicks: 4 });
    console.log(`多轮脚本 ${args.file}  规则 ${RULES.version}  完成 ${res.runsCompleted} 轮（原因：${res.stopReason}）`);
    for (const r of res.reports) {
      console.log(`  ${pad(r.label, 16)} ${pad(fmtTime(r.seconds), 8)} rec=${pad(pct(r.recovery), 6)} 点/时=${r.pointsPerHour.toExponential(2)} 样本=${r.samples}${r.sampleName ?? ''}`);
    }
    return;
  }
  const common = parseCommon(args);
  const out = runPlayerScript({ ...common, code });
  const r = out.report;
  console.log(`脚本 ${args.file}  规则 ${RULES.version}  投入 ${common.Q0.toExponential(2)} Q  K=${r.K.toFixed(2)}`);
  console.log(`轮长 ${fmtTime(r.seconds)}${r.timedOut ? '（超时）' : ''}  回收率 ${pct(r.recovery)}  回收率/时 ${pct(r.recoveryPerHour)}  点/时 ${r.pointsPerHour.toExponential(2)}  时代 ${r.era}  成熟度 ${r.maturity.toFixed(2)}`);
  console.log(`质量去向：已抽取 ${pct(r.matterShare.settled)}  样本胚 ${pct(r.matterShare.blank)}  散失 ${pct(r.matterShare.loss)}  作废 ${pct(r.matterShare.discarded)}`);
  console.log(`脚本统计：调用 ${out.scriptStats.calls} 次  报错 ${out.scriptStats.errors} 次  回滚 ${out.scriptStats.rollbacks} 次`);
}

function cmdSandbox(args) {
  const Q0 = Number(args.q ?? 1e6);
  const K = Number(args.k ?? 1.25);
  const scripts = [
    { label: '凝聚·速轮', code: renderBuiltinSource('condense_cycle', { law: 'resonate', haloFrac: 0, matureX: 2.5, blankShare: 0, sampleTier: 0 }) },
    { label: '凝聚·均衡', code: renderBuiltinSource('condense_cycle', { law: 'resonate', haloFrac: 0.15, matureX: 4, blankShare: 0.15, sampleTier: 0 }) },
    { label: '凝聚·深榨', code: renderBuiltinSource('condense_cycle', { law: 'crystal', haloFrac: 0.2, matureX: 6, blankShare: 0.15, sampleTier: 0 }) },
    { label: '恒星·主序', code: renderBuiltinSource('stellar_cycle', { starTier: 'main', starFrac: 0.04, matureX: 14, blankShare: 0.15, sampleTier: 1 }) },
  ];
  const reports = compareScripts({ scripts, Q0, K });
  console.log(`规则 ${RULES.version}  无界面沙盘策略对照（Q0=${Q0.toExponential(0)}, K=${K}）`);
  console.log([pad('脚本', 14), pad('时代', 5), pad('轮长', 9), pad('回收率', 8), pad('回收率/时', 10), pad('散失', 7), '样本'].join(' '));
  for (const r of reports) {
    console.log([
      pad(r.label, 14),
      pad(r.era, 5),
      pad(fmtTime(r.seconds), 9),
      pad(pct(r.recovery), 8),
      pad(pct(r.recoveryPerHour), 10),
      pad(pct(r.matterShare.loss), 7),
      `${r.samples}${r.sampleName ? `(${r.sampleName})` : ''}`,
    ].join(' '));
  }
}

function cmdCompareEras(args) {
  const Q0 = Number(args.q ?? 1e9);
  const K = Number(args.k ?? 1.25);
  const cases = [
    ['时代1 凝聚', plan({ laws: ['conserve', 'resonate', 'crystal'], struct: { cloud: 0.15, nucleus: 0.3, halo: 0.3 }, collapseWhen: 'first', targetEra: 1, matureX: 7 })],
    ['时代2 恒星(主序)', plan({ laws: ['conserve', 'selfexc', 'crystal'], struct: { cloud: 0.05, nucleus: 0.3, halo: 0.3 }, collapseWhen: 'first', targetEra: 2, stars: { main: 0.04 }, matureX: 15 })],
    ['时代3 星系(矮星)', plan({ laws: ['conserve', 'selfexc', 'crystal'], struct: { cloud: 0.05, nucleus: 0.2, halo: 0.2 }, collapseWhen: 'first', targetEra: 3, stars: { dwarf: 0.05 }, galaxy: { feeder: 0.05, relay: 0.05, anchor: 0.05 }, matureX: 25 })],
    ['时代4 视界(1档)', plan({ laws: ['conserve', 'selfexc', 'crystal'], struct: { cloud: 0.05, nucleus: 0.2, halo: 0.2 }, collapseWhen: 'first', targetEra: 4, stars: { dwarf: 0.05 }, galaxy: { feeder: 0.05, relay: 0.05, anchor: 0.05 }, horizonSeed: 0.025, horizonMode: 1, matureX: 28 })],
    ['时代4 视界(3档)', plan({ laws: ['conserve', 'selfexc', 'crystal'], struct: { cloud: 0.05, nucleus: 0.2, halo: 0.2 }, collapseWhen: 'first', targetEra: 4, stars: { dwarf: 0.05 }, galaxy: { feeder: 0.05, relay: 0.05, anchor: 0.05 }, horizonSeed: 0.025, horizonMode: 3, matureX: 28 })],
  ];
  console.log(`规则 ${RULES.version}  全五时代对照（Q0=${Q0.toExponential(0)}, K=${K}）`);
  console.log([pad('路线', 18), pad('时代', 5), pad('轮长', 9), pad('回收率', 8), pad('散失', 7), pad('成熟度', 7), '回收率/小时'].join(' '));
  for (const [label, strategy] of cases) {
    const out = runStrategy({ Q0, K, strategy, maxSeconds: 4 * 3600 });
    const s = out.summary;
    console.log([pad(label, 18), pad(s.era, 5), pad(fmtTime(s.seconds), 9), pad(pct(s.recovery), 8), pad(pct(s.lossShare), 7), pad(s.maturity.toFixed(1), 7), pct(s.recoveryPerHour)].join(' '));
  }
}

function cmdSweep(args) {
  const qs = (args.q ?? '1e6,1e7,1e8,1e9').split(',').map(Number);
  const ks = (args.k ?? '1.25').split(',').map(Number);
  const names = args.strategies ? args.strategies.split(',') : Object.keys(STRATEGIES);
  console.log(`规则 ${RULES.version}`);
  for (const K of ks) {
    console.log(`\nK = ${K}`);
    console.log(
      [pad('策略', 13), pad('投入', 8), pad('时代', 5), pad('轮长', 9), pad('回收率', 8), pad('散失', 7), pad('成熟度', 7), '回收率/小时'].join(' '),
    );
    for (const name of names) {
      for (const Q0 of qs) {
        const out = runStrategy({ Q0, K, strategy: STRATEGIES[name]() });
        const s = out.summary;
        console.log(
          [
            pad(name, 13),
            pad(Q0.toExponential(0), 8),
            pad(s.era, 5),
            pad(fmtTime(s.seconds) + (out.timedOut ? '*' : ''), 9),
            pad(pct(s.recovery), 8),
            pad(pct(s.lossShare), 7),
            pad(s.maturity.toFixed(1), 7),
            pct(s.recoveryPerHour),
          ].join(' '),
        );
      }
    }
  }
  console.log('\n* 表示超时后强制结算');
}

function cmdEconomy() {
  const { econ, steps, convOut } = simulateFullProgression();
  console.log(`规则 ${RULES.version}  外部多轮自循环（T0 首轮 → T4 终局 + 三类挑战 + 转化器满级）`);
  for (const s of steps) {
    console.log(
      `  ${pad(s.label, 20)} T${s.supportTier} Q0=${pad(s.Q0.toExponential(1), 8)} ${pad(fmtTime(s.seconds), 8)} rec=${pad(pct(s.recovery), 6)} 产出 ${s.samplesGained} ${s.sampleName ?? ''}`,
    );
  }
  console.log(`自动化核心：${econ.automationCore ? '已安装' : '未安装'}  已解锁策略卡：${econ.strategyCards.length} 张（${econ.strategyCards.join(', ')}）`);
  console.log(`转化器稀有合金 Lv${econ.converters[0].levels.rare_alloy}（600s 产出 ${convOut.count} 个）`);
  console.log('剩余样本库存：', Object.entries(econ.samples).map(([k, v]) => `${k}:${v}`).join('  '));
}

function cmdCluster(args) {
  const Q0 = Number(args.q ?? 1e7);
  const K = Number(args.k ?? 1.25);
  const budget = Number(args.budget ?? 2);
  const rows = compareDualReactorScenarios({ Q0, K, totalPowerBudget: budget });
  console.log(`规则 ${RULES.version}  双堆五情景对照（每台 Q0=${Q0.toExponential(0)}, K=${K}, 限电预算=${budget}）`);
  for (const r of rows) {
    console.log(
      `  ${pad(r.name, 32)} ${pad(fmtTime(r.wallSeconds), 8)} rec=${pad(pct(r.recovery), 6)} rate=${pad(pct(r.recoveryPerHour), 8)} energy=${r.energyUsed.toFixed(0)}`,
    );
  }
}

const args = parseArgs(process.argv.slice(2));
const cmd = args._[0] ?? 'sweep';
if (cmd === 'run') cmdRun(args);
else if (cmd === 'sweep') cmdSweep(args);
else if (cmd === 'script') cmdScript(args);
else if (cmd === 'sandbox') cmdSandbox(args);
else if (cmd === 'compare-eras') cmdCompareEras(args);
else if (cmd === 'economy') cmdEconomy();
else if (cmd === 'cluster') cmdCluster(args);
else {
  console.log('用法：node src/cli.js run|sweep|script|sandbox|compare-eras|economy|cluster [选项]');
  process.exitCode = 1;
}
