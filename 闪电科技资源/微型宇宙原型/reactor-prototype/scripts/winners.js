// 分阶段打法扫描器：U4 / U5 / U6 共用，单进程运行并逐轮写入检查点。
// 用法：
//   node scripts/winners.js U4|U5|U6 [--out <dir>] [--rules '<json>'] [--q 1e6] [--k 1.25] [--summary-only]

import { appendFileSync, existsSync, mkdirSync, readFileSync, writeFileSync } from 'node:fs';
import { resolve } from 'node:path';
import { runStrategy } from '../src/runner.js';
import { plan } from '../src/strategies.js';
import { RULES, KINDS } from '../src/params.js';

const args = process.argv.slice(2);
const phase = String(args[0] ?? 'U6').toUpperCase();
if (!['U4', 'U5', 'U6'].includes(phase)) throw new Error('阶段只能是 U4、U5 或 U6');

function flagValue(name) {
  const idx = args.indexOf(name);
  return idx >= 0 && idx + 1 < args.length ? args[idx + 1] : null;
}

const defaultDir = decodeURIComponent(new URL('../reports/', import.meta.url).pathname.replace(/^\//, '').replace(/\/$/, ''));
const dir = flagValue('--out') ? resolve(flagValue('--out')) : defaultDir;
mkdirSync(dir, { recursive: true });

const customRules = flagValue('--rules') ? JSON.parse(flagValue('--rules')) : {};
const activeRules =
  phase === 'U4'
    ? Object.freeze({
        ...RULES,
        version: '0.4.0-U4',
        collapseExp: RULES.scaleExp,
        lawResonate: 2.5,
        selfexcShare: 0,
        afterglowYield: 0,
        afterglowIndependent: false,
        cloudYield: 0.6,
        nucleusK: 8,
        haloK: 6,
        formPhiBase: 0,
        formPhiRate: 0,
        formLoss: 0.01,
        dissolveLoss: 0.02,
        legacyU4: true,
        ...customRules,
      })
    : phase === 'U5'
      ? Object.freeze({
          ...RULES,
          version: '0.5.0-U5',
          collapseExp: 0.10,
          lawResonate: 2.5,
          selfexcShare: 0.7,
          afterglowYield: 2500,
          afterglowIndependent: false,
          cloudYield: 0.4,
          nucleusK: 8,
          haloK: 8,
          formPhiBase: 0,
          formPhiRate: 0,
          formLoss: 0.01,
          dissolveLoss: 0.02,
          ...customRules,
        })
      : Object.freeze({ ...RULES, ...customRules });

const lawIds = activeRules.laws.map((law) => law.id);
const lawSequences = [];
function addLawSequences(prefix, remaining) {
  if (prefix.length > 0) lawSequences.push(prefix);
  if (prefix.length === activeRules.lawSlots) return;
  for (const law of remaining) addLawSequences([...prefix, law], remaining.filter((id) => id !== law));
}
addLawSequences([], lawIds);

const shares = [0, 0.05, 0.15, 0.3, 0.45];
const structures = [];
for (const cloud of shares) {
  for (const nucleus of shares) {
    for (const halo of shares) {
      if (cloud + nucleus + halo <= 0.9 + 1e-9) {
        const s = {};
        if (cloud > 0) s.cloud = cloud;
        if (nucleus > 0) s.nucleus = nucleus;
        if (halo > 0) s.halo = halo;
        structures.push(s);
      }
    }
  }
}

function canonStruct(s = {}) {
  const out = {};
  for (const k of KINDS) if ((s[k] ?? 0) > 0) out[k] = s[k];
  return out;
}

function normalizeOptions(options) {
  const struct = canonStruct(options.struct ?? {});
  const hasStruct = Object.keys(struct).length > 0;
  const laws = options.laws;
  return {
    laws,
    over: options.over ?? 1,
    struct,
    collapseWhen: !hasStruct || laws.length <= 1 ? 'all' : (options.collapseWhen ?? 'all'),
    matureX: options.matureX ?? 5,
    dissolveTiming: !hasStruct ? 'after' : (options.dissolveTiming ?? 'after'),
    tau: options.tau ?? 120,
  };
}

const rowKey = (row) => JSON.stringify(row.options);
const fileName = (Q0, K) => `${phase}-${Q0.toExponential(0)}-K${K}.jsonl`;
const qFilter = flagValue('--q') ? flagValue('--q').split(',').map(Number) : null;
const kFilter = flagValue('--k') ? flagValue('--k').split(',').map(Number) : null;
const qValues = qFilter ?? [1e6, 1e7, 1e8, 1e9];
const kValues = kFilter ?? [1.25, 5];
const summaryOnly = args.includes('--summary-only');
const time = (sec) => (sec < 3600 ? `${(sec / 60).toFixed(1)}分` : `${(sec / 3600).toFixed(2)}时`);

function readRows(path) {
  if (!existsSync(path)) return [];
  const out = [];
  for (const line of readFileSync(path, 'utf8').split(/\r?\n/)) {
    if (!line.trim()) continue;
    try { out.push(JSON.parse(line)); } catch { /* skip partial trailing line */ }
  }
  return out;
}

function uniqueRows(rows) {
  const seen = new Set();
  return rows.filter((row) => {
    const key = rowKey(row);
    if (seen.has(key)) return false;
    seen.add(key);
    return true;
  });
}

function summarizeCondition(rows) {
  const completed = rows.filter((row) => !row.timedOut && Number.isFinite(row.seconds) && row.seconds > 0);
  const by = (arr, fn) => [...arr].sort(fn);
  const acceptableFast = by(
    completed.filter((row) => row.recovery >= 0.5),
    (a, b) => a.seconds - b.seconds || b.recovery - a.recovery,
  );
  const fastest = acceptableFast[0] ?? by(completed, (a, b) => a.seconds - b.seconds)[0];
  const recoveryLimit = fastest ? fastest.seconds * 4 : Infinity;
  const recoveryEligible = by(
    completed.filter((row) => row.seconds <= recoveryLimit),
    (a, b) => b.recovery - a.recovery || a.seconds - b.seconds,
  );
  const bestRecovery = recoveryEligible[0] ?? by(completed, (a, b) => b.recovery - a.recovery)[0];
  const byRate = by(completed, (a, b) => b.recoveryPerHour - a.recoveryPerHour || b.recovery - a.recovery);
  const bestRate = byRate[0];

  const lawGaps = {};
  for (const law of lawIds) {
    const sub = completed.filter((row) => row.options.laws.includes(law));
    const subRec = by(
      sub.filter((row) => row.seconds <= recoveryLimit),
      (a, b) => b.recovery - a.recovery || a.seconds - b.seconds,
    )[0];
    const subRate = by(sub, (a, b) => b.recoveryPerHour - a.recoveryPerHour)[0];
    const subFast = by(
      sub.filter((row) => row.recovery >= 0.5),
      (a, b) => a.seconds - b.seconds || b.recovery - a.recovery,
    )[0];
    lawGaps[law] = {
      recovery: subRec ? { row: subRec, gapPct: ((bestRecovery.recovery - subRec.recovery) / bestRecovery.recovery) * 100 } : null,
      rate: subRate ? { row: subRate, gapPct: ((bestRate.recoveryPerHour - subRate.recoveryPerHour) / bestRate.recoveryPerHour) * 100 } : null,
      fast: subFast && fastest ? { row: subFast, gapPct: ((subFast.seconds - fastest.seconds) / fastest.seconds) * 100 } : null,
    };
  }

  const structPreds = {
    none: (row) => Object.keys(row.options.struct).length === 0,
    cloud: (row) => (row.options.struct.cloud ?? 0) > 0,
    nucleus: (row) => (row.options.struct.nucleus ?? 0) > 0,
    halo: (row) => (row.options.struct.halo ?? 0) > 0,
  };
  const structGaps = {};
  for (const [name, pred] of Object.entries(structPreds)) {
    const sub = completed.filter(pred);
    const subRec = by(
      sub.filter((row) => row.seconds <= recoveryLimit),
      (a, b) => b.recovery - a.recovery || a.seconds - b.seconds,
    )[0];
    const subRate = by(sub, (a, b) => b.recoveryPerHour - a.recoveryPerHour)[0];
    const subFast = by(
      sub.filter((row) => row.recovery >= 0.5),
      (a, b) => a.seconds - b.seconds || b.recovery - a.recovery,
    )[0];
    structGaps[name] = {
      recovery: subRec ? { row: subRec, gapPct: ((bestRecovery.recovery - subRec.recovery) / bestRecovery.recovery) * 100 } : null,
      rate: subRate ? { row: subRate, gapPct: ((bestRate.recoveryPerHour - subRate.recoveryPerHour) / bestRate.recoveryPerHour) * 100 } : null,
      fast: subFast && fastest ? { row: subFast, gapPct: ((subFast.seconds - fastest.seconds) / fastest.seconds) * 100 } : null,
    };
  }

  return { completed, fastest, bestRecovery, bestRate, recoveryEligible, byRate, acceptableFast, lawGaps, structGaps };
}

function fmtOpts(o) {
  const s = Object.keys(o.struct).length === 0 ? '无结构' : Object.entries(o.struct).map(([k, v]) => `${k}${Math.round(v * 100)}%`).join('+');
  return `${o.laws.join('>')} | ${s} | ${o.over}格 | x${o.matureX} | ${o.collapseWhen}/${o.dissolveTiming}`;
}

function showRow(row) {
  if (!row) return '无';
  return `${fmtOpts(row.options)}（${time(row.seconds)}，${(row.recovery * 100).toFixed(2)}%，${(row.recoveryPerHour * 100).toFixed(1)}%/时）`;
}

const summaryAll = [];

for (const Q0 of qValues) {
  for (const K of kValues) {
    const path = `${dir}/${fileName(Q0, K)}`;
    const saved = readRows(path);
    const seen = new Set(saved.map(rowKey));
    const rows = [...saved];
    let count = 0;

    const run = (options, stage) => {
      const normalized = normalizeOptions(options);
      const key = JSON.stringify(normalized);
      if (seen.has(key)) return;
      const out = runStrategy({ Q0, K, rules: activeRules, strategy: plan(normalized), maxSeconds: 8 * 3600 });
      const record = {
        stage,
        options: normalized,
        timedOut: out.timedOut,
        seconds: out.summary.seconds,
        recovery: out.summary.recovery,
        recoveryPerHour: out.summary.recoveryPerHour,
        lossShare: out.summary.lossShare,
        collapse: out.summary.collapse,
        maturity: out.summary.maturity,
        rejected: out.summary.rejected,
      };
      appendFileSync(path, `${JSON.stringify(record)}\n`);
      rows.push(record);
      seen.add(key);
      count += 1;
    };

    if (!summaryOnly) {
    // Stage A: 多场景初筛全部 85 种有序规律序列，避免冷门前提埋没自激、余辉、尘云与守恒
    const archetypes = [
      { name: 'bare-mid', over: 1, struct: {}, collapseWhen: 'all', matureX: 5, dissolveTiming: 'after' },
      { name: 'calm-squeeze', over: 1, struct: { nucleus: 0.3 }, collapseWhen: 'all', matureX: 7, dissolveTiming: 'after' },
      { name: 'deep-squeeze', over: 1, struct: { cloud: 0.05, nucleus: 0.3, halo: 0.3 }, collapseWhen: 'first', matureX: 9, dissolveTiming: 'after' },
      { name: 'fast-hot', over: 3, struct: {}, collapseWhen: 'all', matureX: 3, dissolveTiming: 'after' },
      { name: 'heavy-struct', over: 1, struct: { nucleus: 0.3, halo: 0.3 }, collapseWhen: 'first', matureX: 7, dissolveTiming: 'after' },
      { name: 'cloud-first', over: 2, struct: { cloud: 0.15, halo: 0.15 }, collapseWhen: 'first', matureX: 5, dissolveTiming: 'after' },
    ];
    for (const arch of archetypes) {
      for (const laws of lawSequences) run({ ...arch, laws }, `A-${arch.name}`);
    }

    // Stage B: 选取各指标前沿 + 每条规律在三个指标上的最好序列，扫描全部 112 个合法结构配比
    const sA = summarizeCondition(uniqueRows(rows));
    const seedMapB = new Map();
    const addSeedB = (row) => {
      if (!row) return;
      const key = JSON.stringify({ laws: row.options.laws, over: row.options.over, matureX: row.options.matureX });
      if (!seedMapB.has(key)) seedMapB.set(key, row.options);
    };
    for (const row of [...sA.recoveryEligible.slice(0, 3), ...sA.byRate.slice(0, 3), ...sA.acceptableFast.slice(0, 3)]) addSeedB(row);
    for (const law of lawIds) {
      addSeedB(sA.lawGaps[law].recovery?.row);
      addSeedB(sA.lawGaps[law].rate?.row);
      addSeedB(sA.lawGaps[law].fast?.row);
    }
    for (const base of seedMapB.values()) {
      for (const struct of structures) {
        run({ ...base, struct, collapseWhen: 'all', dissolveTiming: 'after' }, 'B-struct');
        if (base.laws.length >= 2 && (struct.cloud ?? 0) > 0) {
          run({ ...base, struct, collapseWhen: 'first', dissolveTiming: 'after' }, 'B-struct-first');
        }
      }
    }

    // Stage C: 联合精修与反向重扫（两轮收敛）
    for (let pass = 1; pass <= 2; pass++) {
      const sC = summarizeCondition(uniqueRows(rows));
      const frontier = new Map();
      const addF = (row) => { if (row) frontier.set(rowKey(row), row.options); };
      for (const row of [...sC.recoveryEligible.slice(0, 3), ...sC.byRate.slice(0, 3), ...sC.acceptableFast.slice(0, 3)]) addF(row);
      for (const law of lawIds) {
        addF(sC.lawGaps[law].recovery?.row);
        addF(sC.lawGaps[law].rate?.row);
        addF(sC.lawGaps[law].fast?.row);
      }
      for (const stName of ['none', 'cloud', 'nucleus', 'halo']) {
        addF(sC.structGaps[stName].recovery?.row);
        addF(sC.structGaps[stName].rate?.row);
        addF(sC.structGaps[stName].fast?.row);
      }

      // C1: 联合枚举 over × matureX × collapseWhen × dissolveTiming
      for (const base of frontier.values()) {
        const hasStruct = Object.keys(base.struct).length > 0;
        const cWhens = hasStruct && base.laws.length >= 2 ? ['first', 'all'] : ['all'];
        const dTimings = hasStruct ? ['before', 'after'] : ['after'];
        for (const over of [1, 2, 3]) {
          for (const matureX of [3, 5, 7, 9]) {
            for (const collapseWhen of cWhens) {
              for (const dissolveTiming of dTimings) {
                run({ ...base, over, matureX, collapseWhen, dissolveTiming }, `C${pass}-joint`);
              }
            }
          }
        }
      }

      // C2: 在当前三大赢家的非规律配置上反向全扫 85 条规律序列，并在其非结构配置上全扫 112 个结构向量
      const sMid = summarizeCondition(uniqueRows(rows));
      const winners = [sMid.bestRecovery, sMid.bestRate, sMid.fastest].filter(Boolean);
      const revLawContexts = new Map();
      const revStructContexts = new Map();
      for (const w of winners) {
        const o = w.options;
        revLawContexts.set(JSON.stringify({ over: o.over, struct: o.struct, collapseWhen: o.collapseWhen, matureX: o.matureX, dissolveTiming: o.dissolveTiming }), o);
        revStructContexts.set(JSON.stringify({ laws: o.laws, over: o.over, collapseWhen: o.collapseWhen, matureX: o.matureX, dissolveTiming: o.dissolveTiming }), o);
      }
      for (const ctx of revLawContexts.values()) {
        for (const laws of lawSequences) run({ ...ctx, laws }, `C${pass}-rev-laws`);
      }
      for (const ctx of revStructContexts.values()) {
        for (const struct of structures) {
          run({ ...ctx, struct }, `C${pass}-rev-struct`);
          if (ctx.laws.length >= 2 && (struct.cloud ?? 0) > 0 && ctx.collapseWhen !== 'first') {
            run({ ...ctx, struct, collapseWhen: 'first' }, `C${pass}-rev-struct-first`);
          }
        }
      }
    }
    }

    const finalRows = uniqueRows(rows);
    const state = summarizeCondition(finalRows);
    console.log(`\n${phase} ${Q0.toExponential(0)} Q K=${K}: ${finalRows.length} configs (${count} new)`);
    console.log(`  回收率赢家（≤4×最快）：${showRow(state.bestRecovery)}`);
    console.log(`  回收率/小时赢家：       ${showRow(state.bestRate)}`);
    console.log(`  最快（回收率≥50%）：    ${showRow(state.fastest)}`);
    console.log(
      '  规律差距（最接近指标）：' +
        lawIds
          .map((id) => {
            const g = state.lawGaps[id];
            const best = Math.min(g.recovery?.gapPct ?? 999, g.rate?.gapPct ?? 999, g.fast?.gapPct ?? 999);
            return `${id}:${best.toFixed(2)}%`;
          })
          .join('  '),
    );
    console.log(
      '  结构差距（最接近指标）：' +
        ['none', 'cloud', 'nucleus', 'halo']
          .map((id) => {
            const g = state.structGaps[id];
            const best = Math.min(g.recovery?.gapPct ?? 999, g.rate?.gapPct ?? 999, g.fast?.gapPct ?? 999);
            return `${id}:${best.toFixed(2)}%`;
          })
          .join('  '),
    );

    summaryAll.push({
      phase,
      rulesVersion: activeRules.version,
      Q0,
      K,
      totalConfigs: finalRows.length,
      bestRecovery: state.bestRecovery,
      bestRate: state.bestRate,
      fastest: state.fastest,
      lawGaps: state.lawGaps,
      structGaps: state.structGaps,
    });
  }
}

if (!qFilter && !kFilter) {
  const serialize = (obj) => JSON.stringify(obj, (_, v) => (typeof v === 'bigint' ? `${v}n` : v), 2);
  writeFileSync(`${dir}/${phase}-summary.json`, serialize({ phase, rules: activeRules, conditions: summaryAll }), 'utf8');
  console.log(`\n扫描结束：规则 ${activeRules.version}；摘要已写入 ${dir}/${phase}-summary.json`);
} else {
  console.log(`\n子集扫描结束：规则 ${activeRules.version}；已保存检查点到 ${dir}`);
}
