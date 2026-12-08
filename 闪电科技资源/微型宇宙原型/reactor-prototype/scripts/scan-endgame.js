// 高时代与一次性增强件全组合无偏扫描器：
// 覆盖 4 规模 × 2 K × 7 条跨时代代表路线 × 全部 26 种 0–3 槽确定性增强件配装，
// 检验每件增强件的净胜场景、反面场景以及在 4 个目标（回收率、回收率/小时、最快、单位时间样本）下是否存在通吃件或陷阱件。
// 用法：node scripts/scan-endgame.js [--out <jsonPath>]

import { writeFileSync } from 'node:fs';
import { runStrategy } from '../src/runner.js';
import { plan } from '../src/strategies.js';
import { RULES } from '../src/params.js';

const detAugs = ['precharge', 'superconduct', 'fourth_slot', 'primer', 'overclock_core'];

// 生成全部 0..3 槽确定性增强件组合（26 种）
const combos = [[]];
for (let i = 0; i < detAugs.length; i++) {
  combos.push([detAugs[i]]);
  for (let j = i + 1; j < detAugs.length; j++) {
    combos.push([detAugs[i], detAugs[j]]);
    for (let k = j + 1; k < detAugs.length; k++) {
      combos.push([detAugs[i], detAugs[j], detAugs[k]]);
    }
  }
}

// 7 条覆盖时代 1–4 的代表路线（装 fourth_slot 时自动补第 4 条最优规律）
const routes = [
  {
    id: 'e1-fast',
    name: '凝聚快轮',
    era: 1,
    make: (has4) =>
      plan({
        laws: has4 ? ['resonate', 'afterglow', 'crystal', 'conserve'] : ['resonate'],
        over: 3,
        struct: { nucleus: 0.15 },
        targetEra: 1,
        matureX: 3,
        dissolveTiming: 'before',
      }),
  },
  {
    id: 'e1-ag',
    name: '余辉快轮',
    era: 1,
    make: (has4) =>
      plan({
        laws: has4 ? ['afterglow', 'crystal', 'resonate', 'conserve'] : ['afterglow', 'crystal'],
        over: 3,
        struct: { cloud: 0.05 },
        collapseWhen: 'first',
        targetEra: 1,
        matureX: 3,
        dissolveTiming: 'before',
      }),
  },
  {
    id: 'e1-squeeze',
    name: '凝聚榨取',
    era: 1,
    make: (has4) =>
      plan({
        laws: has4 ? ['conserve', 'selfexc', 'crystal', 'resonate'] : ['conserve', 'selfexc', 'crystal'],
        struct: { cloud: 0.05, nucleus: 0.3, halo: 0.3 },
        collapseWhen: 'first',
        targetEra: 1,
        matureX: 9,
      }),
  },
  {
    id: 'e2-main',
    name: '恒星主序',
    era: 2,
    make: (has4) =>
      plan({
        laws: has4 ? ['conserve', 'selfexc', 'crystal', 'resonate'] : ['conserve', 'selfexc', 'crystal'],
        struct: { cloud: 0.05, nucleus: 0.3, halo: 0.3 },
        collapseWhen: 'first',
        targetEra: 2,
        stars: { main: 0.04 },
        matureX: 15,
      }),
  },
  {
    id: 'e2-dwarf',
    name: '恒星红矮',
    era: 2,
    make: (has4) =>
      plan({
        laws: has4 ? ['conserve', 'selfexc', 'crystal', 'resonate'] : ['conserve', 'selfexc', 'crystal'],
        struct: { cloud: 0.05, nucleus: 0.3, halo: 0.3 },
        collapseWhen: 'first',
        targetEra: 2,
        stars: { dwarf: 0.03 },
        matureX: 14,
      }),
  },
  {
    id: 'e3-galaxy',
    name: '星系矮星',
    era: 3,
    make: (has4) =>
      plan({
        laws: has4 ? ['conserve', 'selfexc', 'crystal', 'resonate'] : ['conserve', 'selfexc', 'crystal'],
        struct: { cloud: 0.05, nucleus: 0.2, halo: 0.2 },
        collapseWhen: 'first',
        targetEra: 3,
        stars: { dwarf: 0.05 },
        galaxy: { feeder: 0.05, relay: 0.05, anchor: 0.05 },
        matureX: 25,
      }),
  },
  {
    id: 'e4-horizon',
    name: '视界1档',
    era: 4,
    make: (has4) =>
      plan({
        laws: has4 ? ['conserve', 'selfexc', 'crystal', 'resonate'] : ['conserve', 'selfexc', 'crystal'],
        struct: { cloud: 0.05, nucleus: 0.2, halo: 0.2 },
        collapseWhen: 'first',
        targetEra: 4,
        stars: { dwarf: 0.05 },
        galaxy: { feeder: 0.05, relay: 0.05, anchor: 0.05 },
        horizonSeed: 0.025,
        horizonMode: 1,
        matureX: 28,
      }),
  },
];

// 扫描条件：4 规模 × 2 K = 8 条件，每条件 7 路线 × 26 配装 = 182 组，总计 1,456 组
const conditions = [
  [1e6, 1.25],
  [1e6, 5],
  [1e8, 1.25],
  [1e8, 5],
  [1e10, 1.25],
  [1e10, 5],
  [1e12, 1.25],
  [1e12, 5],
];

// 注意：按槽位数分别统计（1 槽单件对决 + 3 槽满配对决），才能看清单件定位与满配取舍
const augWinCount3 = Object.fromEntries(detAugs.map((a) => [a, 0]));
const augWinCount1 = Object.fromEntries(detAugs.map((a) => [a, 0]));
const eraWinCount = { 1: 0, 2: 0, 3: 0, 4: 0 };
const allCondResults = [];

for (const [Q0, K] of conditions) {
  const rows = [];
  for (const rt of routes) {
    for (const augs of combos) {
      // 快轮路线不配 fourth_slot 强塞 4 规律导致变慢的失真情况：保持 has4 仅对 3 规律路线生效
      const use4 = augs.includes('fourth_slot') && rt.id !== 'e1-fast' && rt.id !== 'e1-ag';
      const out = runStrategy({ Q0, K, augments: augs, strategy: rt.make(use4), maxSeconds: 4 * 3600 });
      if (out.timedOut) continue;
      rows.push({
        route: rt.id,
        era: rt.era,
        augments: augs,
        slots: augs.length,
        seconds: out.summary.seconds,
        recovery: out.summary.recovery,
        rate: out.summary.recoveryPerHour,
        loss: out.summary.lossShare,
        maturity: out.summary.maturity,
      });
    }
  }

  const pickWinners = (subset) => {
    const fast = [...subset].filter((r) => r.recovery >= 0.5).sort((a, b) => a.seconds - b.seconds)[0];
    const rate = [...subset].sort((a, b) => b.rate - a.rate)[0];
    const rec = [...subset].sort((a, b) => b.recovery - a.recovery || a.seconds - b.seconds)[0];
    const deepFast = [...subset].filter((r) => r.era === 4 && r.recovery >= 0.5).sort((a, b) => a.seconds - b.seconds)[0];
    return { fast, rate, rec, deepFast };
  };

  const wAll = pickWinners(rows);
  const w1 = pickWinners(rows.filter((r) => r.slots === 1));
  const wBare = pickWinners(rows.filter((r) => r.slots === 0));

  for (const w of [wAll.fast, wAll.rate, wAll.rec, wAll.deepFast].filter(Boolean)) {
    eraWinCount[w.era] += 1;
    for (const a of w.augments) augWinCount3[a] += 1;
  }
  for (const w of [w1.fast, w1.rate, w1.rec, w1.deepFast].filter(Boolean)) {
    for (const a of w.augments) augWinCount1[a] += 1;
  }

  const fmtW = (r) => (r ? `${r.route}[${r.augments.join('+') || '裸'}] ${(r.seconds / 60).toFixed(1)}m/${(r.recovery * 100).toFixed(2)}%/${(r.rate * 100).toFixed(0)}%/h` : '无');
  console.log(`\nQ0=${Q0.toExponential(0)} K=${K} (${rows.length} 完成)`);
  console.log(`  满配回收: ${fmtW(wAll.rec)}`);
  console.log(`  满配效率: ${fmtW(wAll.rate)}`);
  console.log(`  满配最快: ${fmtW(wAll.fast)}`);
  console.log(`  满配冲视界: ${fmtW(wAll.deepFast)}`);
  console.log(`  单件(1槽): 回收=${fmtW(w1.rec)} | 效率=${fmtW(w1.rate)} | 最快=${fmtW(w1.fast)} | 冲视界=${fmtW(w1.deepFast)}`);
  console.log(`  裸装基线:  回收=${fmtW(wBare.rec)} | 效率=${fmtW(wBare.rate)} | 最快=${fmtW(wBare.fast)}`);
  allCondResults.push({ Q0, K, completed: rows.length, wAll, w1, wBare });
}

console.log('\n=== 汇总：满配（/32）增强件出场次数 ===');
console.log(augWinCount3);
console.log('=== 汇总：单件对决（/32）增强件胜场 ===');
console.log(augWinCount1);
console.log('=== 汇总：满配（/32）各时代胜场 ===');
console.log(eraWinCount);

const outIdx = process.argv.indexOf('--out');
if (outIdx >= 0 && process.argv[outIdx + 1]) {
  writeFileSync(
    process.argv[outIdx + 1],
    JSON.stringify({ rulesVersion: RULES.version, augWinCount3, augWinCount1, eraWinCount, conditions: allCondResults }, null, 2),
    'utf8',
  );
}
