// 试玩界面：奇点里的宇宙。只通过规则核的动作（act / step）操作，和脚本、策略走同一条路。
// 渲染是纯函数（状态 → HTML 字符串），便于在 Node 里测试；最底下是很薄的一层 DOM 绑定。
//
// 首轮按“阶段”逐步放出面板：每个阶段只有一个目标，达成后才出现下一块内容。
// 阶段只是界面上的引导，不是游戏规则；脚本和策略不受它限制。

import {
  createRun,
  evaluateSupport,
  step,
  act,
  ledger,
  toQ,
  era,
  income,
  starIncome,
  totalIncome,
  maturity,
  grade,
  chargeRate,
  strikeAmount,
  decayTime,
  maxCharge,
  autoAvailable,
  steadyExcited,
  milestone,
  hasLaw,
  lawSlots,
  collapseNeed,
  ascendNeed,
  devicePrice,
  matureCostMult,
  heavyMatureFactor,
  cohesionMatureFactor,
  outputMult,
  fluxCap,
  structQ,
  starQ,
  totalStarNano,
  galaxyNodeQ,
  totalGalaxyNano,
  galaxyStatus,
  horizonRate,
  excitationCap,
  powerDemands,
  powerAllocation,
  quote,
} from '../src/core.js';
import { RULES, KINDS, STAR_TIERS, GALAXY_NODES, POWER_DOMAINS, lawById, starById, galaxyNodeById, augmentById, challengeById } from '../src/params.js';
import { devicePurchase } from '../src/advisor.js';
import { plan } from '../src/strategies.js';
import {
  AUTOMATION_CORE_RECIPE,
  STRATEGY_CARDS,
  createSnapshot,
  createQuoteApi,
  listBuiltinScripts,
  getBuiltinScriptSource,
  renderBuiltinSource,
  compileBrowserScript,
  runSandboxScript,
  utf8ByteLength,
} from '../src/automation.js';
import {
  SAMPLE_KEYS,
  CONVERTER_SOURCES,
  createEconomy,
  craftAutomationCore,
  craftStrategyCard,
  upgradeConverter,
  convertPoints,
  runCostRecipe,
  spendSamples,
  creditRunToEconomy,
  simulateFullProgression,
  runMultiRunSandbox,
} from '../src/economy.js';
import {
  createCluster,
  addReactor,
  getReactor,
  linkSupport,
  unlinkSupport,
  transferMatter,
  stepCluster,
  assertClusterLedger,
  compareDualReactorScenarios,
} from '../src/cluster.js';

const KIND_NAME = { cloud: '尘云', nucleus: '晶核', halo: '暗晕' };
const KIND_TEXT = {
  cloud: '不用击发就持续产生势，多次坍缩后立刻有收入',
  nucleus: '让成熟更便宜',
  halo: '放大常规势产出（激发态与尘云）',
};
function lawText(st, law) {
  if (law.id === 'resonate') return `常规势产出 ×${st.R.lawResonate}`;
  if (law.id === 'selfexc') return `结构质量的 ${pct(st.R.selfexcShare, 0)} 可被激发；自动击发不需要电容`;
  if (law.id === 'afterglow') return `过热每散失 1 Q 独立产生 ${fmt(st.R.afterglowYield)} ×（M* / Q0）势（不吃共振与暗晕）`;
  return law.text;
}
const ERA_NAME = ['原初时代', '凝聚时代', '恒星时代', '星系时代', '视界时代'];
const SPEEDS = [1, 5, 20, 100];
const Q0_CHOICES = [1e6, 1e7, 1e8, 1e9, 1e11];
const ETA_CHOICES = [1, 0.8, 0.5, 0.2];
const SEED_CHOICES = ['seed-1', 'alpha-42', 'nova-7', 'omega-99'];
const FIRST_MATURE = 4;

const DEFAULT_PLAYER_SCRIPT = `// 自定义玩家脚本模板：兼容 onTick / decide（轮内）与可选 planRun（轮间）
function planRun(econ, lastReport, mem) {
  const n = mem.runs || 0;
  if (n >= 2) return null;
  mem.runs = n + 1;
  return { label: '自定义自动轮 #' + (n + 1), Q0: 1e6, supportTier: 0 };
}

function onTick(snap, quotes, mem) {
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
  const need = quotes.matureTo(3.5);
  if (need > 1) {
    if (snap.phi > 1) acts.push({ type: 'mature', phi: Math.min(snap.phi * 0.999, need) });
    return acts;
  }
  if (snap.era < 1) return acts;
  const want = Math.min(snap.free / 120, quotes.fluxCap());
  const miss = want - snap.thr;
  if (miss > want * 1e-3) {
    const amt = Math.min(miss, (snap.phi * 0.999) / 3000, (snap.free * 0.99) / quotes.fluxMatterPerUnit());
    if (amt > 0) acts.push({ type: 'buyFlux', amount: amt });
    return acts;
  }
  acts.push({ type: 'setExtract', on: true, blankShare: 0.15 });
  return acts;
}`;

function escapeHtml(str) {
  return String(str ?? '')
    .replace(/&/g, '&amp;')
    .replace(/</g, '&lt;')
    .replace(/>/g, '&gt;')
    .replace(/"/g, '&quot;');
}

function fmtRecipe(recipe) {
  const entries = Object.entries(recipe ?? {}).filter(([, v]) => BigInt(v) > 0n);
  if (entries.length === 0) return '无样本消耗';
  return entries.map(([k, v]) => `${v} 份${k}`).join(' + ');
}

function createInitialCluster(budget = 4) {
  const c = createCluster({ totalPowerBudget: budget, basePowerPerReactor: 1 });
  addReactor(c, {
    id: 'slow',
    Q0: 1e7,
    K: 1.25,
    strategy: plan({ laws: ['conserve', 'resonate', 'crystal'], struct: { nucleus: 0.25, halo: 0.25 }, collapseWhen: 'first', matureX: 8 }),
  });
  addReactor(c, {
    id: 'fast',
    Q0: 1e7,
    K: 1.25,
    strategy: plan({ laws: ['resonate', 'crystal'], struct: { nucleus: 0.2 }, collapseWhen: 'first', matureX: 6 }),
  });
  return c;
}

// ———————————————————————— 格式化 ————————————————————————

export function fmt(n) {
  if (!Number.isFinite(n)) return '∞';
  const a = Math.abs(n);
  if (a >= 1e16) return n.toExponential(2);
  if (a >= 1e12) return `${(n / 1e12).toFixed(2)}万亿`;
  if (a >= 1e8) return `${(n / 1e8).toFixed(2)}亿`;
  if (a >= 1e4) return `${(n / 1e4).toFixed(1)}万`;
  if (a >= 100) return n.toFixed(0);
  return n.toFixed(a >= 10 ? 1 : 2);
}

export function fmtTime(sec) {
  const s = Math.floor(sec);
  const h = Math.floor(s / 3600);
  const m = Math.floor((s % 3600) / 60);
  const r = s % 60;
  const mm = String(m).padStart(2, '0');
  const ss = String(r).padStart(2, '0');
  return h > 0 ? `${h}:${mm}:${ss}` : `${mm}:${ss}`;
}

export function pct(x, digits = 1) {
  return `${(x * 100).toFixed(digits)}%`;
}

// ———————————————————————— 阶段与目标 ————————————————————————

function totalDevices(st) {
  return st.devices[0] + st.devices[1] + st.devices[2];
}

export const STAGES = [
  {
    id: 'ignite',
    title: '点火',
    intro: '奇点里是一团还没有动起来的原初物质。闪电在蓄能，蓄满后击发：被击中的物质进入激发态，激发态的物质会持续产生“势”。激发态会慢慢衰减，所以要不断击发。',
    done: (st) => st.counts.strikes >= 3,
  },
  {
    id: 'devices',
    title: '装置',
    intro: '用势造装置。三种装置各管一件事：击发线圈让每一击激发更多，电容让蓄能更快，约束环让激发态维持更久。三者相乘，决定有多少物质能保持在激发态。',
    done: (st) => totalDevices(st) >= 6,
  },
  {
    id: 'auto',
    title: '自动击发',
    intro: '电容造到 5 个，就能让它蓄满自动击发，不用再手动点。',
    done: (st) => autoAvailable(st),
  },
  {
    id: 'mature',
    title: '成熟',
    intro: '把势投入“成熟”，提高这个宇宙的成熟度。成熟度决定最后的提取率：同样的质量能换多少资源点。每高一级花费翻倍，提取率越来越接近上限，但到不了。成熟度在坍缩时保留。',
    done: (st) => maturity(st) >= 1 - 1e-9,
  },
  {
    id: 'collapse',
    title: '坍缩',
    intro: '累计的势够了，就可以让宇宙坍缩重启：装置、蓄能和势全部清空，一小部分质量散失，换来一条“规律”。规律在这一轮里一直有效，也让你进入凝聚时代。五条里最多选三条，选哪条决定这一轮的打法。',
    done: (st) => st.laws.length >= 1,
  },
  {
    id: 'structure',
    title: '凝聚',
    intro: '凝聚时代可以把弥散质量凝成结构：尘云、晶核、暗晕，各有用处。凝聚需要消耗势，且凝聚与溶解都会散失一部分质量。刚坍缩时可以先重建装置攒势，也可以先不凝聚。',
    done: (st, game) => game.seenStructure,
  },
  {
    id: 'extract',
    title: '抽取',
    intro: '最后是抽取：建抽取口，把弥散质量抽成资源点，按抽取那一刻的提取率记价。抽走的质量不再产生势。可以边抽边继续成熟，后抽的更值钱；也可以分一部分去凝成样本。',
    done: () => false,
  },
];

const STAGE_INDEX = Object.fromEntries(STAGES.map((s, i) => [s.id, i]));

function reached(game, id) {
  return game.showAll || game.stage >= STAGE_INDEX[id];
}

export function advanceStage(game) {
  const st = game.st;
  if (!st) return;
  while (game.stage < STAGES.length - 1 && STAGES[game.stage].done(st, game)) game.stage += 1;
}

export function currentGoal(game) {
  const st = game.st;
  const R = st.R;
  const stage = STAGES[game.stage].id;
  const is = (c) => (cmd) => cmd === c;
  switch (stage) {
    case 'ignite':
      return { text: '击发 3 次', value: st.counts.strikes, target: 3, focus: is('strike') };
    case 'devices':
      return { text: '造 6 个装置（任意种类）', value: totalDevices(st), target: 6, focus: is('device') };
    case 'auto':
      return { text: `把电容造到 ${R.milestones.auto.count} 个`, value: st.devices[0], target: R.milestones.auto.count, focus: (cmd, d) => cmd === 'device' && String(d.kind) === '0' };
    case 'mature':
      return { text: '把成熟度提到 1 级', value: maturity(st), target: 1, focus: is('mature') };
    case 'collapse':
      return { text: '累计够势，坍缩一次，选一条规律', value: Math.min(st.phiEra, collapseNeed(st)), target: collapseNeed(st), big: true, focus: is('collapse') };
    case 'structure':
      return { text: '看看三种结构，决定要不要凝聚', value: 0, target: 1, focus: (cmd) => cmd === 'form' || cmd === 'skipStructure' };
    default:
  }
  // 抽取阶段
  const F = toQ(R, st.free);
  if (st.free === 0n) {
    const left = KINDS.some((k) => st.struct[k] > 0n);
    if (left) return { text: '弥散质量抽完了：把结构溶解掉继续抽，或者直接结算', value: 0, target: 1, focus: (cmd) => cmd === 'dissolve' || cmd === 'settle' };
    return { text: '宇宙已经抽干，结算', value: 1, target: 1, focus: is('settle') };
  }
  if (st.extracting) {
    const q0 = toQ(R, st.Q0);
    return { text: '抽取中。可以继续成熟，后抽的更值钱', value: q0 - F, target: q0, big: true, focus: is('mature') };
  }
  const x = maturity(st);
  if (x < FIRST_MATURE - 1e-9) return { text: `把成熟度提到 ${FIRST_MATURE} 级（提取率约 73%）`, value: x, target: FIRST_MATURE, focus: is('mature') };
  const want = Math.min(F / 120, fluxCap(st));
  if (st.thr < want * 0.97) return { text: '建抽取口（2 分钟抽完）', value: st.thr, target: want, big: true, focus: (cmd, d) => cmd === 'flux' && String(d.seconds) === '120' };
  return { text: '开始抽取', value: 0, target: 1, focus: (cmd, d) => cmd === 'extract' && String(d.on) === '1' };
}

// ———————————————————————— 游戏对象 ————————————————————————

export function newGame() {
  return {
    tab: 'reactor', // 'reactor' | 'economy' | 'script' | 'cluster'
    economyMode: false, // false: 自由沙盒模式（首轮无障碍）；true: 外部经济账本模式（扣样本）
    econ: createEconomy({ converters: 1 }),
    st: null,
    setup: { Q0: 1e6, eta: 0.8, supportTier: null, augments: [], challenge: null, seed: 'seed-1' },
    speed: 1,
    paused: false,
    autoBuy: false,
    sink: null, // 持续投入成熟：{ level }
    stage: 0,
    seenStructure: false,
    showAll: false,
    runs: 0,
    message: '',
    messageOk: true,
    script: {
      code: DEFAULT_PLAYER_SCRIPT,
      selectedCard: 'basic_assist',
      cardParams: {},
      activeMount: null, // compiled browser script mounted to current run
      mountLabel: '',
      mountMemory: {},
      mountMemoryJson: '{}',
      mountErrors: 0,
      reports: [],
      sandboxQ0: 1e6,
      sandboxEta: 0.8,
      lastMsg: '',
      lastOk: true,
    },
    clusterView: {
      cluster: createInitialCluster(4),
      running: false,
      scenarios: null,
      lastMsg: '双堆集群就绪：堆 A（慢堆/高成熟）与堆 B（快堆）各 1000.0万 Q，总供电预算 4。',
      lastOk: true,
    },
  };
}

export function startGame(game) {
  const s = game.setup;
  const opts = {
    Q0: s.Q0,
    augments: s.augments,
    challenge: s.challenge,
    seed: s.seed,
  };
  let cost = {};
  if (game.economyMode) {
    const tier = s.supportTier ?? 0;
    opts.supportTier = tier;
    cost = runCostRecipe({ supportTier: tier, supportCount: 1, augments: s.augments });
    try {
      // 先验证支撑合法性再扣费，避免启动失败误扣样本
      createRun(opts);
      spendSamples(game.econ, cost);
    } catch (err) {
      say(game, false, `无法启动（外部经济模式）：${err.message}`);
      return;
    }
  } else {
    if (s.supportTier !== null) opts.supportTier = s.supportTier;
    else opts.K = 1 / s.eta;
  }
  try {
    game.st = createRun(opts);
    game.st._econCost = cost;
  } catch (err) {
    say(game, false, `无法启动：${err.message}`);
    return;
  }
  game.paused = false;
  game.autoBuy = false;
  game.sink = null;
  game.script.mountMemory = {};
  game.script.mountMemoryJson = '{}';
  game.script.mountErrors = 0;
  game.seenStructure = game.runs > 0;
  game.stage = game.runs > 0 ? STAGES.length - 1 : 0; // 打完过一轮之后不再逐步引导
  say(game, true, game.economyMode ? `奇点已封闭（已扣除外部样本：${fmtRecipe(cost)}）。` : '奇点已封闭。投入、约束场与开局配置已锁定。');
}

function say(game, ok, text) {
  game.message = text;
  game.messageOk = ok;
}

function doAct(game, intent, okText) {
  const res = act(game.st, intent);
  if (res.ok) say(game, true, typeof okText === 'function' ? okText(res) : okText);
  else say(game, false, `没有成功：${res.reason}`);
  return res;
}

function spendable(st) {
  return st.phi * (1 - 1e-9);
}

// 有任意一条规律后，可以让界面代买装置
function autoBuyAllowed(st) {
  return st.laws.length >= 1;
}

function sinkIntent(game) {
  const st = game.st;
  if (!game.sink) return null;
  const need = quote.matureTo(st, game.sink.level);
  if (need <= 1e-6) {
    say(game, true, `成熟度到 ${game.sink.level} 级了，提取率 ${pct(grade(st))}。`);
    game.sink = null;
    return null;
  }
  const spend = Math.min(spendable(st), need);
  return spend > 0 ? { type: 'mature', phi: spend } : null;
}

function creditSettledRun(game, st) {
  if (!st || !st.settled || st._econCredited) return;
  st._econCredited = true;
  game.runs += 1;
  creditRunToEconomy(game.econ, st.receipt, {
    label: `手玩/托管轮 #${game.runs}`,
    Q0: toQ(st.R, st.Q0),
    cost: st._econCost ?? {},
    timedOut: false,
  });
}

export function tick(game, n = 1) {
  if (game.clusterView?.running) {
    const c = game.clusterView.cluster;
    for (let i = 0; i < n; i++) {
      if (c.reactors.every((r) => r.st.settled)) {
        game.clusterView.running = false;
        break;
      }
      stepCluster(c);
    }
  }
  const st = game.st;
  if (!st || st.settled || game.paused) return;
  for (let i = 0; i < n && !st.settled; i++) {
    let intents = [];
    if (game.script?.activeMount && game.script.mountErrors < 20) {
      try {
        const snap = createSnapshot(st);
        const qApi = createQuoteApi(st);
        const res = game.script.activeMount.invokeTick(snap, qApi, game.script.mountMemory);
        const serialized = JSON.stringify(game.script.mountMemory);
        if (serialized === undefined || utf8ByteLength(serialized) > 64 * 1024) {
          throw new Error('脚本 memory 超出 64 KB 上限');
        }
        game.script.mountMemoryJson = serialized;
        if (Array.isArray(res)) intents = res.filter((x) => x && typeof x === 'object' && typeof x.type === 'string');
      } catch (err) {
        game.script.mountErrors += 1;
        game.script.mountMemory = JSON.parse(game.script.mountMemoryJson);
        game.script.lastOk = false;
        game.script.lastMsg = `挂载脚本运行出错（已回滚，累计 ${game.script.mountErrors} 次）：${err.message}`;
        intents = [];
      }
    } else {
      const s = sinkIntent(game);
      if (s) intents.push(s);
      else if (game.autoBuy && autoBuyAllowed(st)) {
        const g = devicePurchase(st, st.auto.on ? st.auto.level : 1);
        if (g.intent) intents.push(g.intent);
      }
    }
    step(st, intents);
    if (st.settled) creditSettledRun(game, st);
  }
  advanceStage(game);
}

// ———————————————————————— 命令 ————————————————————————

export function dispatch(game, cmd, arg = {}) {
  runCommand(game, cmd, arg);
  advanceStage(game);
}

function runCommand(game, cmd, arg) {
  const st = game.st;
  const R = RULES;
  switch (cmd) {
    case 'setTab':
      if (['reactor', 'economy', 'script', 'cluster'].includes(arg.tab)) game.tab = arg.tab;
      return;
    case 'setEconomyMode':
      game.economyMode = String(arg.on) === '1';
      if (game.economyMode && game.setup.supportTier === null) game.setup.supportTier = 0;
      say(game, true, game.economyMode ? '已切换至外部经济账本模式：启动将消耗分级支撑与增强件样本。' : '已切换至自由沙盒模式：启动不扣外部样本。');
      return;
    case 'craftCore':
      try {
        craftAutomationCore(game.econ);
        say(game, true, '已制作并安装自动化核心！玩家自写脚本全面开放，并自带“基础托管”策略卡。');
      } catch (err) {
        say(game, false, `制作自动化核心失败：${err.message}`);
      }
      return;
    case 'craftCard':
      try {
        const res = craftStrategyCard(game.econ, arg.id);
        say(game, true, `已解锁策略卡“${res.name}”，现在可在脚本与沙盘中查看源码与托管运行。`);
      } catch (err) {
        say(game, false, `制作策略卡失败：${err.message}`);
      }
      return;
    case 'upgradeConverter':
      try {
        const res = upgradeConverter(game.econ, 0, arg.source);
        say(game, true, `${CONVERTER_SOURCES[arg.source].name} 已升至 Lv ${res.level}，速率上限 ${res.rate} 个/秒（单价不变）。`);
      } catch (err) {
        say(game, false, `升级转化器失败：${err.message}`);
      }
      return;
    case 'convertPoints':
      try {
        const sec = Number(arg.seconds ?? 60);
        const res = convertPoints(game.econ, 0, arg.source, sec);
        say(game, true, `转化器运行 ${sec} 秒，兑换 ${res.count} 个${CONVERTER_SOURCES[arg.source].name}（消耗 ${res.spent} 点）。`);
      } catch (err) {
        say(game, false, `转化失败：${err.message}`);
      }
      return;
    case 'simulateProgression': {
      const sim = simulateFullProgression(RULES);
      game.econ = sim.econ;
      say(game, true, `已完成 T0→T4 全 9 轮 + 三类挑战 + 自动化核心/全策略卡 + 转化器 Lv4 自循环模拟，全部样本库存净正。`);
      return;
    }
    case 'selectCard':
      game.script.selectedCard = arg.id;
      return;
    case 'loadCardToEditor':
      try {
        const src = getBuiltinScriptSource(game.econ, arg.id, game.script.cardParams[arg.id] ?? {});
        game.script.code = src;
        game.script.lastOk = true;
        game.script.lastMsg = `已将已解锁内置脚本源码载入自定义编辑器，可自由修改。`;
      } catch (err) {
        game.script.lastOk = false;
        game.script.lastMsg = err.message;
      }
      return;
    case 'setScriptCode':
      game.script.code = String(arg.code ?? '');
      return;
    case 'setSandboxQ0':
      game.script.sandboxQ0 = Number(arg.value);
      return;
    case 'setSandboxEta':
      game.script.sandboxEta = Number(arg.value);
      return;
    case 'runSandbox':
      try {
        const out = runSandboxScript({
          code: game.script.code,
          label: '自定义脚本',
          Q0: game.script.sandboxQ0,
          K: 1 / game.script.sandboxEta,
          decideEveryTicks: 4,
        });
        game.script.reports = [out.report, ...game.script.reports].slice(0, 8);
        game.script.lastOk = true;
        game.script.lastMsg = `沙盘试跑完成：轮长 ${fmtTime(out.report.seconds)}，回收率 ${pct(out.report.recovery)}，${out.report.sampleName ? `${out.report.samples} 份${out.report.sampleName}` : '无样本'}。`;
      } catch (err) {
        game.script.lastOk = false;
        game.script.lastMsg = `沙盘试跑失败：${err.message}`;
      }
      return;
    case 'compareSandbox':
      try {
        const q0 = game.script.sandboxQ0;
        const k = 1 / game.script.sandboxEta;
        const rCustom = runSandboxScript({ code: game.script.code, label: '当前编辑器脚本', Q0: q0, K: k, decideEveryTicks: 4 }).report;
        const rFast = runSandboxScript({
          code: renderBuiltinSource('condense_cycle', { law: 'resonate', haloFrac: 0, matureX: 2.5, blankShare: 0, sampleTier: 0 }),
          label: '参考 · 速轮预设',
          Q0: q0,
          K: k,
          decideEveryTicks: 4,
        }).report;
        const rDeep = runSandboxScript({
          code: renderBuiltinSource('condense_cycle', { law: 'crystal', haloFrac: 0.2, matureX: 5.5, blankShare: 0.15, sampleTier: 0 }),
          label: '参考 · 均衡深榨',
          Q0: q0,
          K: k,
          decideEveryTicks: 4,
        }).report;
        game.script.reports = [rCustom, rFast, rDeep];
        game.script.lastOk = true;
        game.script.lastMsg = `已完成 3 组脚本无界面沙盘对照（投入 ${fmt(q0)} Q，利用率 ${pct(game.script.sandboxEta, 0)}）。`;
      } catch (err) {
        game.script.lastOk = false;
        game.script.lastMsg = `沙盘对比失败：${err.message}`;
      }
      return;
    case 'mountScript': {
      if (!game.econ.automationCore) {
        game.script.lastOk = false;
        game.script.lastMsg = '请先在“外部经济与转化器”页制作并安装自动化核心（40 份凝聚样本），再挂载脚本托管运行。';
        return;
      }
      try {
        let src = game.script.code;
        let label = '自定义玩家脚本';
        if (arg.cardId) {
          src = getBuiltinScriptSource(game.econ, arg.cardId, game.script.cardParams[arg.cardId] ?? {});
          label = `内置 · ${STRATEGY_CARDS.find((c) => c.id === arg.cardId)?.name ?? arg.cardId}`;
        }
        game.script.activeMount = compileBrowserScript(src);
        game.script.mountLabel = label;
        game.script.mountMemory = {};
        game.script.mountMemoryJson = '{}';
        game.script.mountErrors = 0;
        game.script.lastOk = true;
        game.script.lastMsg = `已挂载“${label}”托管当前运行堆，可切回“微型宇宙”页观察自动执行。`;
      } catch (err) {
        game.script.lastOk = false;
        game.script.lastMsg = `挂载脚本失败：${err.message}`;
      }
      return;
    }
    case 'unmountScript':
      game.script.activeMount = null;
      game.script.mountLabel = '';
      game.script.lastOk = true;
      game.script.lastMsg = '已关闭脚本托管，切回手动控制。';
      return;
    case 'runMultiSandbox':
      try {
        const res = runMultiRunSandbox({ econ: game.econ, code: game.script.code, maxRuns: 3, decideEveryTicks: 4 });
        game.script.reports = [...res.reports.reverse(), ...game.script.reports].slice(0, 8);
        game.script.lastOk = true;
        game.script.lastMsg = `planRun 连续自动调度结束：共完成 ${res.runsCompleted} 轮（原因：${res.stopReason}），资源点与样本已入账外部经济。`;
      } catch (err) {
        game.script.lastOk = false;
        game.script.lastMsg = `多轮自动调度失败：${err.message}`;
      }
      return;
    case 'clusterReset':
      game.clusterView.cluster = createInitialCluster(Number(arg.budget ?? game.clusterView.cluster.totalPowerBudget));
      game.clusterView.running = false;
      game.clusterView.lastOk = true;
      game.clusterView.lastMsg = '双堆集群已重置。';
      return;
    case 'clusterBudget':
      game.clusterView.cluster.totalPowerBudget = Number(arg.value);
      game.clusterView.lastOk = true;
      game.clusterView.lastMsg = `集群总供电预算已设为 ${arg.value}（当前同时运行 N 台需 N × 2^(N-1) 功率）。`;
      return;
    case 'clusterTogglePause': {
      const r = getReactor(game.clusterView.cluster, arg.id);
      if (!r) return;
      r.st.paused = !r.st.paused;
      game.clusterView.lastOk = true;
      game.clusterView.lastMsg = `${arg.id === 'slow' ? '堆 A（慢堆）' : '堆 B（快堆）'}已${r.st.paused ? '暂停（不再计入运行数 N）' : '恢复运行'}。`;
      return;
    }
    case 'clusterToggleSupport': {
      const c = game.clusterView.cluster;
      const exists = c.supportLinks.some((l) => l.fromId === 'slow' && l.toId === 'fast');
      if (exists) {
        unlinkSupport(c, 'slow', 'fast');
        game.clusterView.lastOk = true;
        game.clusterView.lastMsg = '已断开慢堆对快堆的付费实时支援。';
      } else {
        const res = linkSupport(c, 'slow', 'fast', 1);
        game.clusterView.lastOk = res.ok;
        game.clusterView.lastMsg = res.ok ? '已建立实时付费支援：堆 A（慢堆）消耗自身有限弥散质量支援堆 B（快堆）。' : `无法建立支援：${res.reason}`;
      }
      return;
    }
    case 'clusterTransfer': {
      const c = game.clusterView.cluster;
      const from = getReactor(c, arg.from);
      if (!from) return;
      const amountQ = toQ(RULES, from.st.Q0) * Number(arg.frac ?? 0.1);
      const res = transferMatter(c, arg.from, arg.to, amountQ);
      game.clusterView.lastOk = res.ok;
      game.clusterView.lastMsg = res.ok
        ? `跨堆传输成功：净转入 ${fmt(res.netQ)} Q，承担不可逆传输损耗 ${fmt(res.lostQ)} Q，全集群账本严格守恒。`
        : `跨堆传输被拒：${res.reason}`;
      return;
    }
    case 'clusterStep': {
      const ticks = Math.round(Number(arg.seconds ?? 10) / RULES.dt);
      const c = game.clusterView.cluster;
      for (let i = 0; i < ticks; i++) {
        if (c.reactors.every((r) => r.st.settled)) break;
        stepCluster(c);
      }
      assertClusterLedger(c);
      game.clusterView.lastOk = true;
      game.clusterView.lastMsg = `集群已推进 ${arg.seconds ?? 10} 秒，全集群质量守恒校验通过。`;
      return;
    }
    case 'clusterToggleAuto':
      game.clusterView.running = !game.clusterView.running;
      game.clusterView.lastOk = true;
      game.clusterView.lastMsg = game.clusterView.running ? '已开启集群实时自动推进。' : '已暂停集群自动推进。';
      return;
    case 'clusterCompare':
      game.clusterView.scenarios = compareDualReactorScenarios({ Q0: 1e6, K: 1.25, totalPowerBudget: 2 });
      game.clusterView.lastOk = true;
      game.clusterView.lastMsg = '已完成双堆五情景对照实验（总预算 2 单位 vs 4 单位，单堆 100.0万 Q）。';
      return;
    case 'setQ0':
      game.setup.Q0 = Number(arg.value);
      say(game, true, '');
      return;
    case 'setEta':
      game.setup.eta = Number(arg.value);
      game.setup.supportTier = null;
      say(game, true, '');
      return;
    case 'setSupport':
      game.setup.supportTier = arg.tier === '' ? null : Number(arg.tier);
      say(game, true, '');
      return;
    case 'toggleAugment': {
      const id = arg.id;
      const cur = game.setup.augments;
      if (cur.includes(id)) {
        game.setup.augments = cur.filter((x) => x !== id);
      } else if (cur.length < R.augmentSlots) {
        game.setup.augments = [...cur, id];
      } else {
        say(game, false, `最多只能装入 ${R.augmentSlots} 件增强件。`);
      }
      return;
    }
    case 'setChallenge':
      game.setup.challenge = arg.id === '' ? null : arg.id;
      return;
    case 'setSeed':
      game.setup.seed = arg.seed;
      return;
    case 'start':
      startGame(game);
      return;
    case 'restart':
      game.st = null;
      say(game, true, '');
      return;
    case 'speed':
      game.speed = Number(arg.value);
      game.paused = false;
      return;
    case 'pause':
      game.paused = !game.paused;
      return;
    case 'showAll':
      game.showAll = !game.showAll;
      return;
    default:
  }
  if (!st) return;

  switch (cmd) {
    case 'strike':
      doAct(game, { type: 'strike' }, (res) => {
        const hot = res.charge > 1 + 1e-9 ? ` 宇宙过热（${res.charge.toFixed(1)} 格）：势更多，但弥散质量在散失，下一次普通击发才会冷却。` : '';
        return `击发！${fmt(res.excited)} Q 物质进入激发态。${hot}`;
      });
      return;
    case 'device': {
      const kind = Number(arg.kind);
      const d = R.devices[kind];
      doAct(game, { type: 'buyDevice', kind, count: 1 }, () => {
        const n = st.devices[kind];
        const hit = Object.values(R.milestones).find((m) => m.kind === kind && m.count === n);
        return `${d.name} +1。${hit ? `解锁“${hit.name}”：${hit.text}。` : ''}`;
      });
      return;
    }
    case 'auto': {
      const level = Number(arg.level ?? st.auto.level);
      const on = arg.on === undefined ? !st.auto.on : String(arg.on) === '1';
      doAct(game, { type: 'setAuto', on, level }, on ? `自动击发已开启：蓄到 ${level} 格就击发。` : '自动击发已关闭。');
      return;
    }
    case 'autoBuy':
      if (!autoBuyAllowed(st)) return say(game, false, '完成第一次坍缩后才能让它代买装置。');
      game.autoBuy = !game.autoBuy;
      say(game, true, game.autoBuy ? '已开启代买装置：按最划算的顺序买，直到全部可激发质量都能保持激发。' : '已关闭代买装置。');
      return;
    case 'mature': {
      const level = Math.floor(maturity(st) + 1e-9) + 1;
      game.sink = { level };
      say(game, true, `开始向成熟度 ${level} 级持续投入势，够了自动停。想造装置先点“停止投入”。`);
      return;
    }
    case 'stopSink':
      game.sink = null;
      say(game, true, '已停止投入。');
      return;
    case 'collapse': {
      const law = lawById(R, arg.law);
      const res = doAct(game, { type: 'collapse', law: arg.law }, (r) => `宇宙坍缩重启，散失 ${fmt(r.scattered)} Q。取得规律“${law.name}”：${lawText(st, law)}。`);
      if (res.ok) game.sink = null;
      return;
    }
    case 'ascend': {
      const res = doAct(game, { type: 'ascend' }, (r) => `时代跃迁成功！进入${ERA_NAME[r.era]}，散失 ${fmt(r.scattered)} Q。`);
      if (res.ok) game.sink = null;
      return;
    }
    case 'igniteStar': {
      const s = starById(R, arg.tier);
      const amount = toQ(R, st.Q0) * Number(arg.frac);
      doAct(game, { type: 'igniteStar', tier: arg.tier, amount }, `点燃了 ${fmt(amount)} Q 的${s.name}。`);
      return;
    }
    case 'quenchStar': {
      const s = starById(R, arg.tier);
      const amount = starQ(st, arg.tier);
      doAct(game, { type: 'quenchStar', tier: arg.tier, amount }, `${s.name}已熄灭并回收剩余质量。`);
      return;
    }
    case 'buildNode': {
      const n = galaxyNodeById(R, arg.node);
      const amount = toQ(R, st.Q0) * Number(arg.frac);
      doAct(game, { type: 'buildNode', node: arg.node, amount }, `建造了 ${fmt(amount)} Q 的${n.name}。`);
      return;
    }
    case 'dismantleNode': {
      const n = galaxyNodeById(R, arg.node);
      const amount = galaxyNodeQ(st, arg.node);
      doAct(game, { type: 'dismantleNode', node: arg.node, amount }, `${n.name}已全部拆解回弥散质量。`);
      return;
    }
    case 'formHorizon': {
      const amount = toQ(R, st.Q0) * Number(arg.frac);
      doAct(game, { type: 'formHorizon', amount }, `凝成了 ${fmt(amount)} Q 的事件视界黑洞。`);
      return;
    }
    case 'setHorizon': {
      const mode = Number(arg.mode);
      doAct(game, { type: 'setHorizon', mode, blankShare: st.blankShare }, mode === 0 ? '已关闭黑洞吸积。' : `已开启黑洞 ${mode} 档吸积。`);
      return;
    }
    case 'devour':
      doAct(game, { type: 'devour' }, (r) => `终极吞噬完成，回收 ${fmt(r.reclaimed)} Q 至弥散质量。`);
      return;
    case 'evaporateHorizon':
      doAct(game, { type: 'evaporateHorizon' }, '事件视界已蒸发收束并计入最终产出。');
      return;
    case 'form': {
      const amount = toQ(R, st.Q0) * Number(arg.frac);
      const res = doAct(game, { type: 'form', kind: arg.kind, amount }, `凝聚了 ${fmt(amount)} Q 的${KIND_NAME[arg.kind]}。`);
      if (res.ok) game.seenStructure = true;
      return;
    }
    case 'skipStructure':
      game.seenStructure = true;
      say(game, true, '先不凝聚。结构面板一直可用。');
      return;
    case 'dissolve': {
      const amount = structQ(st, arg.kind);
      doAct(game, { type: 'dissolve', kind: arg.kind, amount }, `${KIND_NAME[arg.kind]}已全部溶解回弥散质量。`);
      return;
    }
    case 'flux': {
      const F = toQ(R, st.free);
      const target = Math.min(F / Number(arg.seconds), fluxCap(st));
      const missing = target - st.thr;
      if (missing <= target * 1e-6) return say(game, false, '抽取口已经够大了。');
      const amount = Math.min(missing, spendable(st) / R.pt);
      if (amount <= 0) return say(game, false, '势不足。');
      doAct(game, { type: 'buyFlux', amount }, `抽取通量 +${fmt(amount)} Q/秒。`);
      return;
    }
    case 'extract':
      doAct(
        game,
        { type: 'setExtract', on: String(arg.on) === '1', blankShare: st.blankShare },
        String(arg.on) === '1' ? '开始抽取。抽取不可逆，按此刻的提取率记价。' : '停止抽取。',
      );
      return;
    case 'blank':
      doAct(game, { type: 'setExtract', on: st.extracting, blankShare: Number(arg.share) }, `抽取通量的 ${pct(Number(arg.share), 0)} 用来凝成样本胚。`);
      return;
    case 'emergency':
      doAct(game, { type: 'setEmergency', on: !st.emergency }, st.emergency ? '兜底抽取已关闭。' : '兜底抽取已开启：很慢，提取率只有 5%。');
      return;
    case 'setPower':
      doAct(game, { type: 'setPower', power: Number(arg.value) }, `供电满足率已设为 ${pct(Number(arg.value), 0)}（供电不加速，0% 时内部冻结）。`);
      return;
    case 'setPriority':
      doAct(
        game,
        { type: 'setPriority', target: arg.target, priority: Number(arg.priority) },
        `已将“${RULES.powerDomains.find((d) => d.id === arg.target)?.name ?? arg.target}”供电优先级设为 ${arg.priority} 级。`,
      );
      return;
    case 'settle': {
      const sampleTier =
        arg.sample === undefined || arg.sample === ''
          ? null
          : arg.sample === 'special'
            ? 'special'
            : Number(arg.sample);
      const res = doAct(game, { type: 'settle', sampleTier }, '宇宙终结，已结算。');
      if (res.ok) creditSettledRun(game, st);
      return;
    }
    default:
      say(game, false, '未知操作。');
  }
}

// ———————————————————————— 渲染 ————————————————————————

let focusFn = () => false;

function btn(label, cmd, data = {}, opts = {}) {
  const attrs = Object.entries(data)
    .map(([k, v]) => ` data-${k}="${v}"`)
    .join('');
  const cls = ['btn'];
  if (opts.active) cls.push('active');
  if (opts.danger) cls.push('danger');
  if (opts.primary) cls.push('primary');
  if (opts.big) cls.push('big');
  if (opts.cant) cls.push('cant');
  if (focusFn(cmd, data) && !opts.cant) cls.push('hl');
  return `<button class="${cls.join(' ')}" data-cmd="${cmd}"${attrs}>${label}</button>`;
}

function progress(value, target, cls = '') {
  const share = target > 0 ? Math.max(0, Math.min(1, value / target)) : 0;
  return `<div class="progress ${cls}"><span style="width:${(share * 100).toFixed(2)}%"></span></div>`;
}

function badge(game, id) {
  return !game.showAll && STAGES[game.stage].id === id ? '<span class="new">新</span>' : '';
}

function renderSetup(game) {
  const s = game.setup;
  const q = Q0_CHOICES.map((v) => btn(`${fmt(v)} Q`, 'setQ0', { value: v }, { active: s.Q0 === v })).join('');
  const e = ETA_CHOICES.map((v) => btn(pct(v, 0), 'setEta', { value: v }, { active: s.supportTier === null && s.eta === v })).join('');
  const supBtns = [
    btn('自由利用率', 'setSupport', { tier: '' }, { active: s.supportTier === null }),
    ...RULES.supports.map((sp) => btn(`${sp.id} ${sp.name}`, 'setSupport', { tier: sp.tier }, { active: s.supportTier === sp.tier })),
  ].join('');
  let supInfo = null;
  if (s.supportTier !== null) supInfo = evaluateSupport(RULES, s.Q0, s.supportTier, 1);
  const canStart = !supInfo || supInfo.canStart;
  const kNote = supInfo
    ? `分级支撑 ${supInfo.id}（标称 ${fmt(supInfo.nominalQ)} Q）· 负载 ${(supInfo.load * 100).toFixed(0)}% · 利用率 ${pct(supInfo.eta, 1)}（K = ${supInfo.K.toFixed(2)}）${supInfo.canStart ? '' : ' · 低于 5% 启动阈值，无法启动'}`
    : `利用率越低，凝聚/点火/建网和建抽取口时多散失的质量越多（K = ${(1 / s.eta).toFixed(2)}）`;
  const augBtns = RULES.augments
    .map((a) => btn(`${a.name}（${a.kind}）`, 'toggleAugment', { id: a.id }, { active: s.augments.includes(a.id) }))
    .join('');
  const augNotes = s.augments.length > 0 ? s.augments.map((id) => `${augmentById(RULES, id).name}：${augmentById(RULES, id).text}`).join('；') : '裸装开局（不装一次性增强件）';
  const chBtns = [
    btn('普通宇宙', 'setChallenge', { id: '' }, { active: s.challenge === null }),
    ...RULES.challenges.map((c) => btn(c.name, 'setChallenge', { id: c.id }, { active: s.challenge === c.id })),
  ].join('');
  const chNote = s.challenge ? challengeById(RULES, s.challenge).text : '标准五时代演化（原初 → 凝聚 → 恒星 → 星系 → 视界）';
  const seedRow = s.augments.includes('chaos_module')
    ? `<div class="row wrap"><span class="label">混沌种子</span>${SEED_CHOICES.map((sd) => btn(sd, 'setSeed', { seed: sd }, { active: s.seed === sd })).join('')}<span class="note">同种子 100% 复现</span></div>`
    : '';
  const modeRow = `<div class="row wrap"><span class="label">启动口径</span>${btn('自由沙盒（不扣样本）', 'setEconomyMode', { on: 0 }, { active: !game.economyMode })}${btn('外部经济账本（实扣样本）', 'setEconomyMode', { on: 1 }, { active: game.economyMode })}${
    game.economyMode
      ? `<span class="note">本轮需消耗：${fmtRecipe(runCostRecipe({ supportTier: s.supportTier ?? 0, supportCount: 1, augments: s.augments }))}</span>`
      : '<span class="note">结算产出同样自动计入外部经济账本</span>'
  }</div>`;
  return `
  <section class="card">
    <h2>创生</h2>
    <p>把一批物质压成奇点，点燃成一个微型宇宙。推动它经过原初、凝聚、恒星、星系、视界五个时代，最后收割成资源点和样本。</p>
    <p>选好投入多少物质、约束场支撑、一次性增强件与宇宙架构。封闭之后全部锁定，总质量只减不增。</p>
    ${modeRow}
    <div class="row wrap"><span class="label">投入物质</span>${q}</div>
    <div class="row wrap"><span class="label">支撑档位</span>${supBtns}</div>
    ${s.supportTier === null ? `<div class="row wrap"><span class="label">利用率</span>${e}</div>` : ''}
    <p class="${canStart ? 'note' : 'warn'}">${kNote}</p>
    <div class="row wrap"><span class="label">增强件 (${s.augments.length}/${RULES.augmentSlots})</span>${augBtns}</div>
    <p class="note">${augNotes}</p>
    ${seedRow}
    <div class="row wrap"><span class="label">宇宙架构</span>${chBtns}</div>
    <p class="note">${chNote}</p>
    ${game.message ? `<p class="msg ${game.messageOk ? 'ok' : 'bad'}">${game.message}</p>` : ''}
    <div class="row">${btn('封闭并点火', 'start', {}, { primary: true, cant: !canStart })}</div>
    <p class="note">${
      game.runs === 0
        ? '第一轮建议用 100.0万 Q、80%、裸装普通宇宙。界面会一步一步放出内容，每一步只有一个目标，整轮十几分钟。'
        : '你已经打完过一轮，这次开局就显示全部面板。宇宙越大，越值得冲入恒星、星系与视界时代。'
    }</p>
  </section>`;
}

function renderGoal(game) {
  const st = game.st;
  const stage = STAGES[game.stage];
  const goal = currentGoal(game);
  const num = goal.big ? `${fmt(goal.value)} / ${fmt(goal.target)}` : `${Math.floor(goal.value * 100) / 100} / ${goal.target}`;
  return `
  <section class="card goal">
    <div class="row wrap"><span class="stagetag">第 ${game.stage + 1} / ${STAGES.length} 步 · ${stage.title}</span><b class="goaltext">目标：${goal.text}</b><span class="note">${num}</span></div>
    ${progress(goal.value, goal.target)}
    <p>${stage.intro}</p>
    <p class="msg ${game.messageOk ? 'ok' : 'bad'}">${game.message || '&nbsp;'}</p>
    <p class="note">${ERA_NAME[era(st)]} · 已运行 ${fmtTime(st.t * st.R.dt)}</p>
  </section>`;
}

// 宇宙：一条表示全部质量去向的长条，加上几个关键读数
function renderUniverse(game) {
  const st = game.st;
  const R = st.R;
  const l = ledger(st);
  const q0 = toQ(R, st.Q0);
  const F = toQ(R, st.free);
  const share = (q) => q / q0;
  const parts = [
    { name: '激发态（弥散）', cls: 'excited', q: st.excitedFree },
    { name: '弥散（未激发）', cls: 'free', q: Math.max(0, F - st.excitedFree) },
    { name: '尘云', cls: 'cloud', q: structQ(st, 'cloud') },
    { name: '晶核', cls: 'nucleus', q: structQ(st, 'nucleus') },
    { name: '暗晕', cls: 'halo', q: structQ(st, 'halo') },
    { name: '恒星', cls: 'stars', q: toQ(R, totalStarNano(st)) },
    { name: '星系网', cls: 'galaxy', q: toQ(R, totalGalaxyNano(st)) },
    { name: '黑洞', cls: 'horizon', q: toQ(R, st.horizon) },
    { name: '抽取口', cls: 'embedded', q: toQ(R, l.embedded) },
    { name: '已抽取', cls: 'settled', q: toQ(R, l.settled) },
    { name: '样本胚', cls: 'blank', q: toQ(R, l.blank) },
    { name: '散失', cls: 'loss', q: toQ(R, l.loss) },
  ];
  // 激发态的份额往往极小，给它一个看得见的最小宽度
  const bar = parts
    .filter((p) => p.q > 0)
    .map((p) => `<span class="seg ${p.cls}" style="flex:${Math.max(share(p.q), p.cls === 'excited' ? 0.004 : 0).toFixed(6)}" title="${p.name} ${fmt(p.q)} Q"></span>`)
    .join('');
  const legend = parts
    .filter((p) => p.q > 0)
    .map((p) => `<span><i class="seg ${p.cls}"></i>${p.name} ${p.q / q0 < 0.001 ? `${fmt(p.q)} Q` : pct(share(p.q))}</span>`)
    .join('');
  const sInc = starIncome(st);
  const stats = [
    `<div class="stat"><b>${fmt(st.phi)}</b><span>势（每秒 +${fmt(totalIncome(st))}${sInc > 0 ? `，含恒星 +${fmt(sInc)}` : ''}）</span></div>`,
    `<div class="stat"><b>${fmt(st.excited)} Q</b><span>激发态（弥散 ${fmt(st.excitedFree)} Q + 结构 ${fmt(st.excitedStruct)} Q）</span></div>`,
  ];
  if (reached(game, 'mature')) stats.push(`<div class="stat"><b>${maturity(st).toFixed(2)} 级</b><span>成熟度 · 提取率 ${pct(grade(st))}</span></div>`);
  if (reached(game, 'extract')) {
    const booked = Number(quote.bookedPoints(st)) / (R.P * q0);
    stats.push(`<div class="stat"><b>${pct(booked)}</b><span>已入账回收率（上限 ${pct(R.C, 0)}）</span></div>`);
  }
  const tags = [];
  if (st.challenge) tags.push(`<span class="chip">${challengeById(R, st.challenge).name}</span>`);
  for (const id of st.augments) tags.push(`<span class="chip">${augmentById(R, id).name}</span>`);
  if (st.seed) tags.push(`<span class="chip">种子 ${st.seed}</span>`);
  const tagRow = tags.length > 0 ? `<div class="row wrap"><span class="label">配置</span>${tags.join('')}</div>` : '';
  const laws = st.laws.length > 0 ? `<div class="row wrap"><span class="label">规律</span>${st.laws.map((id) => `<span class="chip own">${lawById(R, id).name} · ${lawText(st, lawById(R, id))}</span>`).join('')}</div>` : '';
  return `
  <section class="card universe ${st.heat > 1 ? 'hot' : ''}">
    <div class="row wrap">${stats.join('')}</div>
    <div class="bar">${bar}</div>
    <div class="legend">${legend}<span class="note">总质量 ${fmt(q0)} Q · 利用率 ${pct(1 / st.K, 0)} · ${ERA_NAME[era(st)]}</span></div>
    ${tagRow}${laws}
  </section>`;
}

function renderStrike(game) {
  const st = game.st;
  const R = st.R;
  const max = maxCharge(st);
  const ready = st.charge >= R.minStrike;
  const next = strikeAmount(st, Math.max(st.charge, R.minStrike));
  const hot = st.heat > 1 ? `<p class="warn">宇宙过热（${st.heat.toFixed(1)} 格）：普通势产出 ×${(1 + R.overGain * (st.heat - 1)).toFixed(2)}，弥散质量每分钟散失 ${pct(quote.burnRate(st) * 60, 2)}。${hasLaw(st, 'afterglow') ? `余辉按烧失质量独立产势（不乘共振、暗晕与过热倍率）。` : ''}下一次不超过 1 格的击发会让它冷却。</p>` : '';
  let auto = '';
  if (autoAvailable(st)) {
    const levels = max > 1 ? [1, 2, 3] : [1];
    const picks = levels.map((lv) => btn(`${lv} 格`, 'auto', { on: 1, level: lv }, { active: st.auto.on && st.auto.level === lv })).join('');
    auto = `<div class="row wrap"><span class="label">自动击发</span>${btn(st.auto.on ? '开' : '关', 'auto', {}, { active: st.auto.on })}<span class="note">蓄到</span>${picks}<span class="note">就击发${max > 1 ? '；2 格以上是超限，会让宇宙过热' : ''}</span></div>`;
  } else if (reached(game, 'auto')) {
    auto = `<p class="note">电容造到 ${R.milestones.auto.count} 个后可以自动击发。</p>`;
  }
  return `
  <section class="card strike">
    <h3>击发</h3>
    <div class="row wrap">
      ${btn(`击发（${st.charge.toFixed(2)} 格）`, 'strike', {}, { big: true, primary: ready, cant: !ready })}
      <div class="grow">
        ${progress(st.charge, max, st.charge > 1 ? 'over' : '')}
        <span class="note">蓄能 ${st.charge.toFixed(2)} / ${max} 格 · 每格 ${(1 / chargeRate(st)).toFixed(1)} 秒 · 现在击发会激发 ${fmt(next)} Q · 激发态维持 ${decayTime(st).toFixed(0)} 秒</span>
      </div>
    </div>
    ${hot}${auto}
  </section>`;
}

function renderDevices(game) {
  const st = game.st;
  const R = st.R;
  const phi = spendable(st);
  const now = [`每格 ${(1 / chargeRate(st)).toFixed(1)} 秒`, `每击 ${fmt(strikeAmount(st))} Q`, `维持 ${decayTime(st).toFixed(0)} 秒`];
  const rows = R.devices
    .map((d, j) => {
      const price = devicePrice(st, j, 1);
      const ms = Object.values(R.milestones).find((m) => m.kind === j);
      const got = st.devices[j] >= ms.count;
      return `
      <div class="item">
        <div class="row wrap"><b>${d.name} × ${st.devices[j]}</b><span class="note">${d.text} · 每个 ×${d.mult} · 现在${now[j]}</span></div>
        <div class="row wrap">${btn(`造 1 个 · ${fmt(price)} 势`, 'device', { kind: j }, { cant: price > phi })}
          <span class="${got ? 'chip own' : 'chip'}">${ms.count} 个：${ms.name}${got ? ' ✓' : ''}</span><span class="note">${ms.text}</span></div>
      </div>`;
    })
    .join('');
  const F = toQ(R, st.free);
  const cap = excitationCap(st);
  const steady = steadyExcited(st, st.auto.on ? st.auto.level : 1);
  const autoBuy = autoBuyAllowed(st) ? btn(game.autoBuy ? '代买装置：开' : '代买装置：关', 'autoBuy', {}, { active: game.autoBuy }) : '';
  return `
  <section class="card">
    <h3>装置 ${badge(game, 'devices')}<small>坍缩时清除</small></h3>
    <p class="note">按现在的装置连续击发，激发态大约能稳定在 <b>${fmt(Math.min(steady, cap))} Q</b>，目标可激发质量 ${fmt(cap)} Q（弥散 ${fmt(F)} Q）${steady >= cap ? '，已经覆盖全部可激发质量，再造装置没有用了' : ''}。</p>
    ${rows}
    <div class="row wrap">${autoBuy}</div>
  </section>`;
}

function renderMature(game) {
  const st = game.st;
  const x = maturity(st);
  const next = Math.floor(x + 1e-9) + 1;
  const cost = quote.matureTo(st, next);
  const nextGrade = (st.R.C * next) / (next + st.R.h);
  const action = game.sink
    ? btn(`正在投入 · 还差 ${fmt(quote.matureTo(st, game.sink.level))} 势 · 点这里停止`, 'stopSink', {}, { active: true })
    : btn(`成熟到 ${next} 级 · 需要 ${fmt(cost)} 势`, 'mature');
  const mult = matureCostMult(st);
  return `
  <section class="card">
    <h3>成熟 ${badge(game, 'mature')}<small>坍缩时保留</small></h3>
    <div class="row wrap"><b>${x.toFixed(2)} 级 · 提取率 ${pct(grade(st))}</b>${action}<span class="note">到 ${next} 级时提取率 ${pct(nextGrade)}${mult < 1 ? ` · 当前花费 ×${mult.toFixed(2)}` : ''}</span></div>
    ${progress(x - Math.floor(x + 1e-9), 1)}
  </section>`;
}

function renderCollapse(game) {
  const st = game.st;
  const R = st.R;
  const slots = lawSlots(st);
  const need = collapseNeed(st);
  const full = st.laws.length >= slots;
  const ready = st.phiEra >= need && !full && st.challenge !== 'singleShot';
  const keep = '装置清空';
  const laws = R.laws
    .map((l) => {
      if (hasLaw(st, l.id)) return `<div class="row wrap"><span class="chip own">已持有</span><b>${l.name}</b><span class="note">${lawText(st, l)}</span></div>`;
      return `<div class="row wrap">${btn(`坍缩，取得“${l.name}”`, 'collapse', { law: l.id }, { danger: true, cant: !ready })}<span class="note">${lawText(st, l)}</span></div>`;
    })
    .join('');
  const req = ascendNeed(st);
  let ascendBox = '';
  if (req) {
    const mOk = maturity(st) + 1e-9 >= req.minMaturity;
    const hOk = !req.minHeavyFrac || st.heavy / toQ(R, st.Q0) + 1e-9 >= req.minHeavyFrac;
    const cOk = !req.minCohesion || st.cohesion + 1e-9 >= req.minCohesion;
    const pOk = st.phiEra >= req.phiEra;
    const reqParts = [`成熟度 ≥ ${req.minMaturity} 级`, `本时代势 ≥ ${fmt(req.phiEra)}`];
    if (req.minHeavyFrac) reqParts.push(`星核素密度 ≥ ${(req.minHeavyFrac * 100).toFixed(1)}%`);
    if (req.minCohesion) reqParts.push(`星系协同度 ≥ ${req.minCohesion.toFixed(2)}`);
    ascendBox = `<hr><div class="row wrap">${btn(`时代跃迁 → ${ERA_NAME[req.targetEra]}`, 'ascend', {}, { primary: mOk && hOk && cOk && pOk, cant: !(mOk && hOk && cOk && pOk) })}<span class="note">需要：${reqParts.join(' · ')}（不占规律槽）</span></div>`;
  }
  return `
  <section class="card">
    <h3>坍缩与跃迁 ${badge(game, 'collapse')}<small>规律 ${st.laws.length} / ${slots}</small></h3>
    <p>${st.challenge === 'singleShot' ? '单次宇宙禁止坍缩重启（成熟度 2 级开放凝聚与抽取）。' : full ? '规律已满，不能再坍缩。' : `本时代累计的势 ${fmt(st.phiEra)} / ${fmt(need)}。`} 坍缩/跃迁时：${keep}，蓄能、激发态和势清空，弥散质量散失 ${pct(quote.collapseLoss(st), 2)}；成熟度、结构、恒星、星系与已抽取质量保留。</p>
    ${full || st.challenge === 'singleShot' ? '' : progress(st.phiEra, need)}
    ${st.challenge === 'singleShot' ? '' : laws}
    ${ascendBox}
  </section>`;
}

function renderStructures(game) {
  const st = game.st;
  const R = st.R;
  const q0 = toQ(R, st.Q0);
  const freeQ = toQ(R, st.free);
  const phi = spendable(st);
  const effect = {
    cloud: `每秒 +${fmt(R.cloudYield * structQ(st, 'cloud') * outputMult(st))} 势`,
    nucleus: `成熟花费 ÷${(1 + (R.nucleusK * structQ(st, 'nucleus')) / q0).toFixed(2)}`,
    halo: `常规势产出 ×${(1 + (R.haloK * structQ(st, 'halo')) / q0).toFixed(2)}`,
  };
  const rows = KINDS.map((k) => {
    const have = structQ(st, k);
    const forms = [0.1, 0.3]
      .map((f) => {
        const amt = q0 * f;
        const cost = quote.formPhi(st, amt);
        const cant = era(st) < 1 || cost > phi || amt > freeQ;
        return btn(`凝聚 ${pct(f, 0)} · ${fmt(cost)} 势`, 'form', { kind: k, frac: f }, { cant });
      })
      .join('');
    return `
    <div class="item">
      <div class="row wrap"><i class="seg ${k} dotbig"></i><b>${KIND_NAME[k]}</b><span class="note">${KIND_TEXT[k]}</span></div>
      <div class="row wrap"><span>${fmt(have)} Q（${pct(have / q0)}）· ${effect[k]}</span>${forms}${have > 0 ? btn('全部溶解', 'dissolve', { kind: k }) : ''}</div>
    </div>`;
  }).join('');
  const skip = !game.seenStructure ? btn('先不凝聚，继续', 'skipStructure') : '';
  return `
  <section class="card">
    <h3>结构 ${badge(game, 'structure')}<small>坍缩时保留</small></h3>
    <p class="note">按总质量的比例凝聚，需消耗势（成核起步 ${fmt(quote.formPhi(st, 0))} 势）；凝聚时散失 ${pct(quote.formLoss(st), 2)}，溶解时散失 ${pct(quote.dissolveLoss(st), 2)}。${hasLaw(st, 'selfexc') ? `持有“自激”时，结构质量的 ${pct(R.selfexcShare, 0)} 也可被激发；` : '结构里的质量不能被激发（持有“自激”时除外）；'}抽取前要先溶解。</p>
    ${rows}
    <div class="row wrap">${skip}</div>
  </section>`;
}

function renderStars(game) {
  const st = game.st;
  const R = st.R;
  const q0 = toQ(R, st.Q0);
  const freeQ = toQ(R, st.free);
  const phi = spendable(st);
  const locked = era(st) < 2 || st.challenge === 'starless';
  const rows = R.stars
    .map((s) => {
      const have = starQ(st, s.id);
      const ignites = [0.05, 0.15]
        .map((f) => {
          const amt = q0 * f;
          const cost = quote.starPhi(st, s.id, amt);
          const cant = locked || cost > phi || amt > freeQ;
          return btn(`点燃 ${pct(f, 0)} · ${fmt(cost)} 势`, 'igniteStar', { tier: s.id, frac: f }, { cant });
        })
        .join('');
      return `
      <div class="item">
        <div class="row wrap"><i class="seg stars dotbig"></i><b>${s.name}</b><span class="note">${s.text} · 燃速 ${(s.burnRate * 100).toFixed(2)}%/秒</span></div>
        <div class="row wrap"><span>${fmt(have)} Q（${pct(have / q0)}）</span>${ignites}${have > 0 ? btn('全部熄灭', 'quenchStar', { tier: s.id }) : ''}</div>
      </div>`;
    })
    .join('');
  return `
  <section class="card${locked ? ' locked' : ''}">
    <h3>恒星 <small>时代 2 · 星核素密度 ${pct(st.heavy / q0, 2)}（成熟花费 ÷${heavyMatureFactor(st).toFixed(1)}）</small></h3>
    <p class="note">${st.challenge === 'starless' ? '无星宇宙禁止点燃恒星。' : `点火散失 ${pct(quote.starIgniteLoss(st), 2)}，熄灭散失 ${pct(quote.starQuenchLoss(st), 2)}。核聚变烧失恒星质量换取高阶势与本轮保留的星核素。`}</p>
    ${rows}
  </section>`;
}

function renderGalaxy(game) {
  const st = game.st;
  const R = st.R;
  const q0 = toQ(R, st.Q0);
  const freeQ = toQ(R, st.free);
  const phi = spendable(st);
  const locked = era(st) < 3;
  const gs = galaxyStatus(st);
  const bnName = gs.bottleneck ? galaxyNodeById(R, gs.bottleneck).name : '无';
  const rows = R.galaxyNodes
    .map((n) => {
      const have = galaxyNodeQ(st, n.id);
      const builds = [0.05, 0.1]
        .map((f) => {
          const amt = q0 * f;
          const cost = quote.galaxyPhi(st, n.id, amt);
          const cant = locked || cost > phi || amt > freeQ;
          return btn(`建 ${pct(f, 0)} · ${fmt(cost)} 势`, 'buildNode', { node: n.id, frac: f }, { cant });
        })
        .join('');
      return `
      <div class="item">
        <div class="row wrap"><i class="seg galaxy dotbig"></i><b>${n.name}</b><span class="note">${n.text}</span></div>
        <div class="row wrap"><span>${fmt(have)} Q（${pct(have / q0)}）</span>${builds}${have > 0 ? btn('全部拆解', 'dismantleNode', { node: n.id }) : ''}</div>
      </div>`;
    })
    .join('');
  const warn = gs.overload > 0 ? `<p class="warn">引力过载！供给与共振超出引力锚承载，弥散质量正在缓慢烧蚀，请补足引力锚。</p>` : '';
  return `
  <section class="card${locked ? ' locked' : ''}">
    <h3>星系网络 <small>时代 3 · 协同度 ${st.cohesion.toFixed(3)}（成熟花费 ÷${cohesionMatureFactor(st).toFixed(1)}）</small></h3>
    <p class="note">有效连接 ${pct(gs.link, 1)}（瓶颈：${bnName}）· 恒星产率 ×${gs.boost.toFixed(2)} · 燃耗 ÷${gs.save.toFixed(2)}。建造散失 ${pct(quote.galaxyBuildLoss(st), 2)}，拆解散失 ${pct(quote.galaxyDismantleLoss(st), 2)}。</p>
    ${warn}${rows}
  </section>`;
}

function renderHorizon(game) {
  const st = game.st;
  const R = st.R;
  const q0 = toQ(R, st.Q0);
  const freeQ = toQ(R, st.free);
  const phi = spendable(st);
  const locked = era(st) < 4;
  const hQ = toQ(R, st.horizon);
  const seeds = [0.025, 0.05]
    .map((f) => {
      const amt = q0 * f;
      const cost = quote.horizonPhi(st, amt);
      const cant = locked || cost > phi || amt > freeQ;
      return btn(`凝成黑洞 ${pct(f, 1)} · ${fmt(cost)} 势`, 'formHorizon', { frac: f }, { cant });
    })
    .join('');
  const modes = [
    btn('停机', 'setHorizon', { mode: 0 }, { active: st.horizonMode === 0, cant: locked }),
    ...R.horizonModes.map((m) => btn(`${m.id} 档 · ${m.name}（${m.tau}s）`, 'setHorizon', { mode: m.id }, { active: st.horizonMode === m.id, cant: locked || st.horizon === 0n })),
  ].join('');
  const hasReclaim = st.struct.cloud + st.struct.nucleus + st.struct.halo + totalStarNano(st) + totalGalaxyNano(st) > 0n;
  return `
  <section class="card${locked ? ' locked' : ''}">
    <h3>事件视界 <small>时代 4 · 黑洞 ${fmt(hQ)} Q（${pct(hQ / q0, 1)}）</small></h3>
    <p class="note">黑洞吸积替代高占用抽取口，并释放霍金辐射反哺成熟度；终极吞噬散失仅 ${pct(quote.horizonDevourLoss(st), 2)}，蒸发收尾散失 ${pct(quote.horizonEvapLoss(st), 2)}。</p>
    <div class="row wrap">${seeds}</div>
    <div class="row wrap"><span class="label">动态吸积</span>${modes}<span class="note">当前速率 ${fmt(horizonRate(st))} Q/秒</span></div>
    <div class="row wrap">${btn('终极吞噬（结构/恒星/星系）', 'devour', {}, { danger: true, cant: locked || st.horizon === 0n || !hasReclaim })}${btn('蒸发黑洞收尾', 'evaporateHorizon', {}, { danger: true, cant: locked || st.horizon === 0n })}</div>
  </section>`;
}

function renderExtract(game) {
  const st = game.st;
  const R = st.R;
  const shares = [0, 0.1, 0.2, 0.5].map((s) => btn(pct(s, 0), 'blank', { share: s }, { active: st.blankShare === s })).join('');
  const points = quote.bookedPoints(st);
  const blankQ = toQ(R, st.blank);
  const samples = R.sampleRate.map((rate, i) => (era(st) >= i + 1 ? btn(`结算并带出 ${Math.floor(blankQ / rate)} 份${R.sampleNames[i]}`, 'settle', { sample: i }, { danger: true }) : '')).join('');
  const specialSample = st.challenge
    ? (() => {
        const ch = challengeById(R, st.challenge);
        return btn(`结算并带出 ${Math.floor(blankQ / ch.sampleRate)} 份${ch.sampleName}（特殊）`, 'settle', { sample: 'special' }, { danger: true });
      })()
    : '';
  const leftStruct = KINDS.reduce((s, k) => s + structQ(st, k), 0);
  const leftDeep = toQ(R, totalStarNano(st) + totalGalaxyNano(st) + st.horizon);
  return `
  <section class="card">
    <h3>抽取 ${badge(game, 'extract')}</h3>
    <div class="row wrap"><span class="label">抽取口</span><b>${fmt(st.thr)} / ${fmt(fluxCap(st))} Q/秒</b>
      ${btn('建到 10 分钟抽完', 'flux', { seconds: 600 })}${btn('5 分钟', 'flux', { seconds: 300 })}${btn('2 分钟', 'flux', { seconds: 120 })}
      <span class="note">每 1 Q/秒 ${R.pt} 势，并占用 ${fmt(quote.fluxMatterPerUnit(st))} Q 质量</span></div>
    <div class="row wrap"><span class="label">状态</span><b>${st.extracting ? '抽取中' : '未开始'}</b>
      ${st.extracting ? btn('停止抽取', 'extract', { on: 0 }) : btn('开始抽取', 'extract', { on: 1 }, { primary: true })}
      <span class="label">样本胚比例</span>${shares}</div>
    <hr>
    <p>现在结算可得 <b>${points}</b> 点。结算后宇宙终结：还没抽的 ${fmt(toQ(R, st.free))} Q 弥散质量${leftStruct > 0 ? `、${fmt(leftStruct)} Q 结构` : ''}${leftDeep > 0 ? `和 ${fmt(leftDeep)} Q 恒星/星系/黑洞` : ''}作废。</p>
    <p class="note">样本胚 ${fmt(blankQ)} Q。结算时只能带出一种样本，只能选这个宇宙到过的时代${st.challenge ? '或本挑战专属特殊样本' : ''}。</p>
    <div class="row wrap">${btn('结算（不带样本）', 'settle', {}, { danger: true })}${samples}${specialSample}</div>
    <div class="row wrap">${btn(st.emergency ? '关闭兜底抽取' : '开启兜底抽取', 'emergency', {}, { active: st.emergency })}
      <span class="note">兜底抽取不用建抽取口，12 小时抽完，提取率只有 5%</span></div>
  </section>`;
}

function renderTools(game) {
  const st = game.st;
  const speeds = SPEEDS.map((v) => btn(`${v}×`, 'speed', { value: v }, { active: !game.paused && game.speed === v })).join('');
  const powers = [1, 0.5, 0.25, 0]
    .map((p) => btn(`供电 ${pct(p, 0)}`, 'setPower', { value: p }, { active: Math.abs(st.power - p) < 1e-6 }))
    .join('');
  const showPriority = reached(game, 'extract') || game.showAll || st.power < 1;
  let prioHtml = '';
  if (showPriority) {
    const alloc = powerAllocation(st);
    const rows = RULES.powerDomains
      .map((dom) => {
        const cur = st.powerPriorities[dom.id] ?? 1;
        const dem = alloc.demands[dom.id] ?? 0;
        const pBtns = [1, 2, 3, 4, 5]
          .map((lv) => btn(`P${lv}`, 'setPriority', { target: dom.id, priority: lv }, { active: cur === lv }))
          .join('');
        const stateText = dem > 0 ? `需求 ${dem.toFixed(2)} · 实得 ${pct(alloc[dom.id], 0)}` : '待机（无耗电）';
        return `<div class="prio-row"><span class="prio-name">${dom.name}</span>${pBtns}<span class="note">${stateText}</span></div>`;
      })
      .join('');
    prioHtml = `<hr><div class="row wrap"><span class="label">供电优先级</span><span class="note">P1 最高 ~ P5 最低；满电不超速，欠压时高优吃满、同级等比、低优停工不退化（对手动与脚本同源开放）</span></div>${rows}`;
  }
  const mountBar = game.script?.activeMount
    ? `<hr><div class="row wrap"><span class="chip own">脚本托管中：${escapeHtml(game.script.mountLabel)}</span>${btn('关闭脚本托管', 'unmountScript', {}, { danger: true })}</div>`
    : '';
  return `
  <section class="card tools">
    <div class="row wrap"><span class="label">运行与试玩</span>
      ${btn(game.paused ? '继续' : '暂停', 'pause', {}, { active: game.paused })}${speeds}
      ${powers}
      ${btn(game.showAll ? '按步骤显示' : '显示全部面板', 'showAll', {}, { active: game.showAll })}
      <span class="note">快进和“显示全部面板”是原型工具；供电满足率（0%–100%）、分结构优先级与暂停为正式规则。</span></div>
    ${prioHtml}${mountBar}
  </section>`;
}

function renderReceipt(game) {
  const st = game.st;
  const R = st.R;
  const r = st.receipt;
  const q0 = toQ(R, r.matter.Q0);
  const share = (v) => pct(toQ(R, v) / q0);
  const discarded =
    r.matter.discardedFree +
    r.matter.discardedStruct +
    (r.matter.discardedStars ?? 0n) +
    (r.matter.discardedGalaxy ?? 0n) +
    (r.matter.discardedHorizon ?? 0n) +
    r.matter.discardedEmbedded;
  const metaParts = [];
  if (r.supportTier !== null) metaParts.push(`支撑 T${r.supportTier}`);
  if (r.augments?.length) metaParts.push(`增强件：${r.augments.map((id) => augmentById(R, id).name).join('、')}`);
  if (r.challenge) metaParts.push(`挑战：${challengeById(R, r.challenge).name}`);
  if (r.seed) metaParts.push(`混沌种子：${r.seed}`);
  return `
  <section class="card">
    <h2>宇宙终结 · 本轮结算</h2>
    <div class="row wrap">
      <div class="stat"><b>${r.points}</b><span>资源点</span></div>
      <div class="stat"><b>${pct(r.recovery)}</b><span>回收率</span></div>
      <div class="stat"><b>${fmtTime(r.seconds)}</b><span>轮长</span></div>
      <div class="stat"><b>${r.sampleName ? `${r.samples} 份${r.sampleName}` : '无'}</b><span>带出的样本</span></div>
      <div class="stat"><b>${ERA_NAME[r.era]} · ${r.maturity.toFixed(2)} 级</b><span>宇宙等级</span></div>
    </div>
    <p>规律：${r.laws.length > 0 ? r.laws.map((id) => lawById(R, id).name).join('、') : '无'} · 击发 ${r.counts.strikes} 次，其中超限 ${r.counts.overStrikes} 次${r.counts.ascends > 0 ? ` · 时代跃迁 ${r.counts.ascends} 次` : ''}</p>
    ${metaParts.length > 0 ? `<p class="note">${metaParts.join(' · ')}</p>` : ''}
    <p>质量去向：已抽取 ${share(r.matter.settled)} · 样本胚 ${share(r.matter.blank)} · 散失 ${share(r.matter.loss)} · 结算时作废 ${share(discarded)}</p>
    <p class="note">规则版本 ${r.rulesVersion}</p>
    <div class="row">${btn('再造一个宇宙', 'restart', {}, { primary: true })}</div>
  </section>`;
}

function renderTabs(game) {
  const tabs = [
    ['reactor', '微型宇宙'],
    ['economy', '外部经济与转化器'],
    ['script', '脚本与沙盘'],
    ['cluster', '双堆协同'],
  ];
  return `<nav class="tabs">${tabs
    .map(([id, label]) => btn(label, 'setTab', { tab: id }, { active: game.tab === id }))
    .join('')}</nav>`;
}

function renderEconomyView(game) {
  const econ = game.econ;
  const conv = econ.converters[0];
  const sampleCards = SAMPLE_KEYS.map(
    (k) => `<div class="pillcard"><b>${econ.samples[k] ?? 0n}</b><span>${k}</span></div>`,
  ).join('');

  const coreRow = econ.automationCore
    ? `<span class="chip own">自动化核心：已安装（永久保留 · 自写脚本无层级限制）</span>`
    : `${btn(`制作自动化核心（${fmtRecipe(AUTOMATION_CORE_RECIPE)}）`, 'craftCore', {}, { primary: true })}<span class="note">安装后永久保留，自带“基础托管”策略卡，且玩家自写脚本立即可用</span>`;

  const cardRows = STRATEGY_CARDS.map((card) => {
    const owned = econ.strategyCards.includes(card.id);
    const action = owned
      ? '<span class="chip own">已解锁 ✓</span>'
      : card.requiresCoreOnly
        ? '<span class="note">安装自动化核心自动附带</span>'
        : btn(`制作策略卡 · ${fmtRecipe(card.cost)}`, 'craftCard', { id: card.id }, { cant: !econ.automationCore });
    return `<div class="item"><div class="row wrap"><b>Lv ${card.tier} · ${card.name}</b>${action}<span class="note">${card.summary}</span></div></div>`;
  }).join('');

  const convRows = Object.values(CONVERTER_SOURCES)
    .map((src) => {
      const lv = src.rare ? (conv.levels[src.id] ?? 0) : 0;
      const rate = src.rates[lv];
      const nextCost = src.rare && lv < src.upgradeCosts.length ? src.upgradeCosts[lv] : null;
      const upBtn = src.rare
        ? nextCost
          ? btn(`升至 Lv ${lv + 1} · ${fmtRecipe(nextCost)}`, 'upgradeConverter', { source: src.id })
          : '<span class="chip own">已满级（硬上限）</span>'
        : '<span class="chip own">首轮直接开放</span>';
      const convBtns =
        rate > 0
          ? `${btn('兑换 60s', 'convertPoints', { source: src.id, seconds: 60 })}${btn('兑换 600s', 'convertPoints', { source: src.id, seconds: 600 })}`
          : '<span class="note">未装 1 级升级件，暂未开放</span>';
      return `<tr>
        <td><b>${src.name}</b></td>
        <td>${src.rare ? `Lv ${lv} / ${src.upgradeCosts.length}` : '普通来源'}</td>
        <td>${rate} 个/秒</td>
        <td>${src.unitPrice} 点/个</td>
        <td>${conv.produced[src.id] ?? 0n}</td>
        <td><div class="row wrap">${upBtn}${convBtns}</div></td>
      </tr>`;
    })
    .join('');

  const runRows =
    econ.runs.length === 0
      ? '<p class="note">暂无外部经济结算记录。完成任意一轮（或点击上方“模拟全链路自循环”）后自动入账。</p>'
      : `<table class="tbl"><thead><tr><th>周目</th><th>支撑</th><th>投入</th><th>轮长</th><th>回收率</th><th>时代</th><th>产出样本</th></tr></thead><tbody>${econ.runs
          .slice(-12)
          .reverse()
          .map(
            (r) =>
              `<tr><td>${escapeHtml(r.label)}</td><td>${r.supportTier !== null ? `T${r.supportTier}` : '自由'}</td><td>${fmt(r.Q0)} Q</td><td>${fmtTime(r.seconds)}</td><td>${pct(r.recovery)}</td><td>${ERA_NAME[r.era] ?? r.era}</td><td>${r.sampleName ? `${r.samplesGained} ${r.sampleName}` : '无'}</td></tr>`,
          )
          .join('')}</tbody></table>`;

  return `
  <section class="card">
    <h2>外部经济与样本库存</h2>
    <div class="row wrap">
      <div class="stat"><b>${econ.points}</b><span>累计资源点</span></div>
      <div class="stat"><b>${econ.runs.length}</b><span>累计已结算周目</span></div>
      <div class="stat"><b>${econ.strategyCards.length} / ${STRATEGY_CARDS.length}</b><span>已解锁策略卡</span></div>
      ${btn('模拟完整自循环（T0→T4 全 9 轮 + 三挑战 + 转化器满级）', 'simulateProgression', {}, { primary: true })}
    </div>
    ${game.message ? `<p class="msg ${game.messageOk ? 'ok' : 'bad'}">${game.message}</p>` : ''}
    <div class="pillgrid">${sampleCards}</div>
  </section>
  <section class="card">
    <h3>自动化核心与内置策略卡阶梯</h3>
    <div class="row wrap">${coreRow}</div>
    ${cardRows}
  </section>
  <section class="card">
    <h3>资源转化器 <small>单价恒定不变 · 稀有来源按台按类安装 1–4 级速率升级件</small></h3>
    <table class="tbl">
      <thead><tr><th>来源</th><th>等级</th><th>速率上限</th><th>固定单价</th><th>累计兑换</th><th>操作</th></tr></thead>
      <tbody>${convRows}</tbody>
    </table>
  </section>
  <section class="card">
    <h3>外部周目结算记录</h3>
    ${runRows}
  </section>`;
}

function renderScriptView(game) {
  const sc = game.script;
  const builtins = listBuiltinScripts(game.econ, sc.cardParams);
  const selected = builtins.find((b) => b.id === sc.selectedCard) ?? builtins[0];
  const cardTabs = builtins
    .map((b) => btn(`${b.name}${b.unlocked ? ' ✓' : ' 🔒'}`, 'selectCard', { id: b.id }, { active: b.id === selected.id }))
    .join('');

  const builtinDetail = selected.unlocked
    ? `<p class="note">${selected.summary}（已解锁，可查看完整源码、载入自定义编辑器或直接挂载托管）</p>
       <div class="row wrap">
         ${btn('载入源码到自定义编辑器', 'loadCardToEditor', { id: selected.id })}
         ${btn('挂载此内置脚本托管当前宇宙', 'mountScript', { cardId: selected.id }, { primary: true, cant: !game.econ.automationCore })}
       </div>
       <pre class="codeview">${escapeHtml(selected.source)}</pre>`
    : `<p class="warn">策略卡“${selected.name}”尚未解锁，按规则不显示其源码。</p>
       <p class="note">${selected.summary} · 需先在“外部经济与转化器”页安装自动化核心并制作该策略卡（${fmtRecipe(selected.cost)}）。会写脚本的玩家装上自动化核心后，可直接在下方自写脚本跳过此阶梯。</p>`;

  const sbQ = [1e6, 1e7, 1e8, 1e9]
    .map((v) => btn(`${fmt(v)} Q`, 'setSandboxQ0', { value: v }, { active: sc.sandboxQ0 === v }))
    .join('');
  const sbEta = [1, 0.8, 0.5]
    .map((v) => btn(pct(v, 0), 'setSandboxEta', { value: v }, { active: sc.sandboxEta === v }))
    .join('');

  const reportTable =
    sc.reports.length === 0
      ? '<p class="note">暂无沙盘报告。点击“沙盘试跑”或“三策略对比”无界面全速评估脚本表现。</p>'
      : `<table class="tbl"><thead><tr><th>标签</th><th>轮长</th><th>回收率</th><th>回收率/时</th><th>点/时</th><th>等级</th><th>样本</th><th>质量去向（抽/胚/损/废）</th><th>报错</th></tr></thead><tbody>${sc.reports
          .map(
            (r) =>
              `<tr><td>${escapeHtml(r.label)}</td><td>${fmtTime(r.seconds)}${r.timedOut ? '*' : ''}</td><td>${pct(r.recovery)}</td><td>${pct(r.recoveryPerHour)}</td><td>${fmt(r.pointsPerHour)}</td><td>${ERA_NAME[r.era]} · ${r.maturity.toFixed(1)}</td><td>${r.sampleName ? `${r.samples} ${r.sampleName}` : '无'}</td><td>${pct(r.matterShare.settled, 0)}/${pct(r.matterShare.blank, 0)}/${pct(r.matterShare.loss, 0)}/${pct(r.matterShare.discarded, 0)}</td><td>${r.scriptStats?.errors ?? 0}</td></tr>`,
          )
          .join('')}</tbody></table>`;

  return `
  <section class="card">
    <h2>脚本与沙盘工作台 <small>${game.econ.automationCore ? '自动化核心已安装：自写脚本无层级限制' : '未装自动化核心：可沙盘试跑，挂载托管与 planRun 需先安装核心'}</small></h2>
    ${sc.lastMsg ? `<p class="msg ${sc.lastOk ? 'ok' : 'bad'}">${escapeHtml(sc.lastMsg)}</p>` : ''}
    <h3>内置策略卡库 <small>未解锁隐藏源码</small></h3>
    <div class="row wrap">${cardTabs}</div>
    ${builtinDetail}
  </section>
  <section class="card">
    <h3>自定义玩家脚本编辑器 <small>支持 onTick / decide（轮内）与 planRun（轮间）</small></h3>
    <p class="note">只读快照 <code>snap</code>（含 <code>powerPriorities</code> / <code>powerAllocation</code>）与只读报价 <code>quotes</code> 与手动操作走同一校验，无任何生产特权。</p>
    <textarea class="codebox" data-input="scriptCode" spellcheck="false">${escapeHtml(sc.code)}</textarea>
    <div class="row wrap"><span class="label">沙盘投入</span>${sbQ}<span class="label">利用率</span>${sbEta}</div>
    <div class="row wrap">
      ${btn('沙盘试跑当前脚本', 'runSandbox', {}, { primary: true })}
      ${btn('三策略沙盘对比', 'compareSandbox')}
      ${btn('挂载托管当前运行堆', 'mountScript', {}, { cant: !game.econ.automationCore })}
      ${sc.activeMount ? btn('关闭当前托管', 'unmountScript', {}, { danger: true }) : ''}
      ${btn('用 planRun 连续调度外部经济（最多 3 轮）', 'runMultiSandbox', {}, { cant: !game.econ.automationCore })}
    </div>
  </section>
  <section class="card">
    <h3>策略报告与沙盘对比</h3>
    ${reportTable}
  </section>`;
}

function renderClusterView(game) {
  const cv = game.clusterView;
  const c = cv.cluster;
  const running = c.reactors.filter((r) => !r.st.settled && !r.st.paused);
  const N = running.length;
  const mult = N > 0 ? 2 ** (N - 1) : 0;
  const totalDemand = N * c.basePowerPerReactor * mult;
  const ratio = totalDemand > 0 ? Math.min(1, c.totalPowerBudget / totalDemand) : 1;
  const linked = c.supportLinks.some((l) => l.fromId === 'slow' && l.toId === 'fast');
  const check = assertClusterLedger(c);

  const budgetBtns = [1, 2, 4, 8]
    .map((b) => btn(`预算 ${b}`, 'clusterBudget', { value: b }, { active: c.totalPowerBudget === b }))
    .join('');

  const cards = c.reactors
    .map((r) => {
      const st = r.st;
      const title = r.id === 'slow' ? '堆 A · 慢堆（高成熟 / 支援方）' : '堆 B · 快堆（速转 / 接收方）';
      const remainQuota = toQ(RULES, st.maxTransferIn - st.transferredIn);
      const otherId = r.id === 'slow' ? 'fast' : 'slow';
      return `<div class="card">
        <h3>${title} <small>${st.settled ? '已结算' : st.paused ? '已暂停（不计入 N）' : '运行中'}</small></h3>
        <div class="row wrap">
          <div class="stat"><b>${ERA_NAME[era(st)]} · ${maturity(st).toFixed(2)}</b><span>等级 · 提取率 ${pct(grade(st))}</span></div>
          <div class="stat"><b>${fmt(toQ(RULES, st.free))} Q</b><span>弥散质量（总投入 ${fmt(toQ(RULES, st.Q0))} Q）</span></div>
          <div class="stat"><b>${pct(st.power, 0)}</b><span>实得供电 · 外部支援 +${pct(st.externalSupportBoost, 1)}</span></div>
        </div>
        <p class="note">已转入 ${fmt(toQ(RULES, st.transferredIn))} Q · 剩余锁定接收额度 ${fmt(remainQuota)} Q · 已转出 ${fmt(toQ(RULES, st.transferredOut))} Q · 散失 ${fmt(toQ(RULES, st.loss))} Q</p>
        <div class="row wrap">
          ${btn(st.paused ? '恢复运行' : '暂停（移出 N）', 'clusterTogglePause', { id: r.id }, { active: st.paused, cant: st.settled })}
          ${btn(`向另一堆传输 10% Q0（3%损耗）`, 'clusterTransfer', { from: r.id, to: otherId, frac: 0.1 }, { cant: st.settled || st.paused })}
        </div>
      </div>`;
    })
    .join('');

  const scenTable = cv.scenarios
    ? `<table class="tbl"><thead><tr><th>情景方案</th><th>墙钟总时长</th><th>综合回收率</th><th>综合回收率/时</th><th>累计耗能</th></tr></thead><tbody>${cv.scenarios
        .map(
          (s) =>
            `<tr><td>${escapeHtml(s.name)}</td><td>${fmtTime(s.wallSeconds)}</td><td>${pct(s.recovery)}</td><td>${pct(s.recoveryPerHour)}</td><td>${s.energyUsed.toFixed(0)}</td></tr>`,
        )
        .join('')}</tbody></table>`
    : '<p class="note">点击“运行双堆五情景对照”在同一总投入与限电条件下比较顺序、限电并发、满电并发、慢堆付费支援与跨堆传输。</p>';

  return `
  <section class="card">
    <h2>双堆协同调度台 <small>2^(N-1) 功耗 · 暂停不计 N · 付费实时支援 · 精确守恒物质传输</small></h2>
    <div class="row wrap">
      <div class="stat"><b>N = ${N}（×${mult}）</b><span>同时运行台数与功耗倍率</span></div>
      <div class="stat"><b>${totalDemand} / ${c.totalPowerBudget}</b><span>总耗电需求 / 供电预算（满足率 ${pct(ratio, 0)}）</span></div>
      <div class="stat"><b>${fmtTime(c.t * RULES.dt)}</b><span>集群墙钟 · 累计耗能 ${c.totalPowerUsed.toFixed(0)}</span></div>
      <div class="stat"><b>严格闭合 ✓</b><span>ΣQ0 = Σ物理质量（${fmt(toQ(RULES, check.sumQ0))} Q）</span></div>
    </div>
    ${cv.lastMsg ? `<p class="msg ${cv.lastOk ? 'ok' : 'bad'}">${escapeHtml(cv.lastMsg)}</p>` : ''}
    <div class="row wrap"><span class="label">总供电预算</span>${budgetBtns}</div>
    <div class="row wrap">
      ${btn(cv.running ? '暂停集群自动推进' : '开启集群自动推进', 'clusterToggleAuto', {}, { primary: !cv.running, active: cv.running })}
      ${btn('推进 10 秒', 'clusterStep', { seconds: 10 })}
      ${btn('推进 1 分钟', 'clusterStep', { seconds: 60 })}
      ${btn(linked ? '断开慢堆付费支援' : '建立慢堆付费支援（A → B）', 'clusterToggleSupport', {}, { active: linked })}
      ${btn('重置双堆集群', 'clusterReset')}
    </div>
  </section>
  <div class="grid">${cards}</div>
  <section class="card">
    <h3>双堆五情景对照实验</h3>
    <div class="row wrap">${btn('运行双堆五情景对照', 'clusterCompare', {}, { primary: true })}</div>
    ${scenTable}
  </section>`;
}

export function render(game) {
  const head = `<h1>奇点里的宇宙 <small>玩法原型 · v${RULES.version} 完整工作台</small></h1>${renderTabs(game)}`;
  focusFn = () => false;
  if (game.tab === 'economy') return head + renderEconomyView(game);
  if (game.tab === 'script') return head + renderScriptView(game);
  if (game.tab === 'cluster') return head + renderClusterView(game);

  if (!game.st) return head + renderSetup(game);
  const st = game.st;
  if (st.settled) return head + renderReceipt(game);

  focusFn = game.showAll ? () => false : currentGoal(game).focus;
  const left = [renderStrike(game)];
  if (reached(game, 'devices')) left.push(renderDevices(game));
  if (reached(game, 'mature')) left.push(renderMature(game));
  if (era(st) >= 2 || game.showAll) left.push(renderStars(game));
  if (era(st) >= 3 || game.showAll) left.push(renderGalaxy(game));
  const right = [];
  if (reached(game, 'collapse')) right.push(renderCollapse(game));
  if (reached(game, 'structure') && (era(st) >= 1 || game.showAll)) right.push(renderStructures(game));
  if (era(st) >= 4 || game.showAll) right.push(renderHorizon(game));
  if (reached(game, 'extract') && (era(st) >= 1 || game.showAll)) right.push(renderExtract(game));
  const html = `${head}${renderGoal(game)}${renderUniverse(game)}
  <div class="grid${right.length === 0 ? ' single' : ''}">
    <div>${left.join('')}</div>
    ${right.length > 0 ? `<div>${right.join('')}</div>` : ''}
  </div>
  ${renderTools(game)}`;
  focusFn = () => false;
  return html;
}

// ———————————————————————— DOM 绑定 ————————————————————————

export function boot(root, search = '') {
  const game = newGame();
  // 调试用：reactor.html?q=1e6&eta=0.8&all=1&speed=20 直接开一轮
  const params = new URLSearchParams(search);
  if (params.has('q')) {
    game.setup.Q0 = Number(params.get('q'));
    game.setup.eta = Number(params.get('eta') ?? 0.8);
    startGame(game);
    game.showAll = params.get('all') === '1';
    game.speed = Number(params.get('speed') ?? 1);
  }
  if (params.has('tab') && ['reactor', 'economy', 'script', 'cluster'].includes(params.get('tab'))) {
    game.tab = params.get('tab');
  }
  const paint = () => {
    root.innerHTML = render(game);
  };
  // 用 pointerdown 而不是 click：界面定时重绘，按下和抬起之间按钮可能已被替换。
  root.addEventListener('pointerdown', (ev) => {
    const el = ev.target.closest('[data-cmd]');
    if (!el) return;
    ev.preventDefault();
    dispatch(game, el.dataset.cmd, el.dataset);
    paint();
  });
  root.addEventListener('input', (ev) => {
    const el = ev.target?.closest?.('[data-input]');
    if (!el) return;
    if (el.dataset.input === 'scriptCode') {
      game.script.code = el.value;
    }
  });
  let frame = 0;
  setInterval(() => {
    tick(game, game.speed);
    frame += 1;
    if (frame % 2 === 0) {
      const shouldPaintReactor = game.tab === 'reactor' && game.st && !game.st.settled && !game.paused;
      const shouldPaintCluster = game.tab === 'cluster' && game.clusterView.running;
      if (shouldPaintReactor || shouldPaintCluster) paint();
    }
  }, RULES.dt * 1000);
  paint();
  return game;
}

if (typeof document !== 'undefined') {
  const root = document.getElementById('app');
  if (root) boot(root, typeof location !== 'undefined' ? location.search : '');
}
