// 玩家脚本协议与受控隔离沙箱执行器（Node 端）：
// - 只向脚本暴露深度冻结的只读快照（createSnapshot）与只读报价接口（createQuoteApi）
// - 兼容轮内 onTick(snap, quotes, memory) / decide(snap, quotes, memory) 与轮间 planRun(econ, lastReport, memory) 两级回调
// - 字符串脚本通过 node:vm 在无 process/require/fs/网络 的隔离上下文中执行，带单次调用超时与 memory 字节上限回滚
// - 提供 runMultiRunScript（对接外部经济账本的连续多轮自动调度）与 compareScripts（无界面沙盘批量对比）

import vm from 'node:vm';
import { createRun, step, assertLedger } from './core.js';
import { RULES } from './params.js';
import {
  createSnapshot,
  createQuoteApi,
  buildStrategyReport,
  utf8ByteLength,
  STRATEGY_CARDS,
  listBuiltinScripts,
  getBuiltinScriptSource,
  renderBuiltinSource,
} from './automation.js';
import { runCostRecipe, spendSamples, canAfford, createEconomySnapshot, creditRunToEconomy } from './economy.js';

export {
  createSnapshot,
  createQuoteApi,
  buildStrategyReport,
  STRATEGY_CARDS,
  listBuiltinScripts,
  getBuiltinScriptSource,
  renderBuiltinSource,
};

// 将玩家脚本源码在受控隔离 VM 上下文中编译为 { invokeTick, invokePlan }
export function compilePlayerScript(code, { timeoutMs = 20 } = {}) {
  if (typeof code !== 'string' || !code.trim()) throw new Error('脚本源码不能为空');
  const sandbox = Object.create(null);
  sandbox.Math = Math;
  sandbox.Number = Number;
  sandbox.Object = Object;
  sandbox.Array = Array;
  sandbox.String = String;
  sandbox.Boolean = Boolean;
  sandbox.JSON = JSON;
  const ctx = vm.createContext(sandbox, { codeGeneration: { strings: false, wasm: false } });
  const wrapped = `(function(){\n"use strict";\n${code}\nconst __tick = (typeof onTick === 'function') ? onTick : (typeof decide === 'function' ? decide : null);\nif (!__tick) throw new Error('脚本必须定义 onTick(snap, quotes, memory) 或 decide(snap, quotes, memory) 函数');\nconst __plan = (typeof planRun === 'function') ? planRun : null;\nreturn { onTick: __tick, planRun: __plan };\n})()`;
  const pair = vm.runInContext(wrapped, ctx, { timeout: timeoutMs, filename: 'player-script.js' });
  const invokeTick = (snap, quotes, memory) => {
    sandbox.__snap = snap;
    sandbox.__quotes = quotes;
    sandbox.__mem = memory;
    sandbox.__fn = pair.onTick;
    try {
      return vm.runInContext('__fn(__snap, __quotes, __mem)', ctx, { timeout: timeoutMs, filename: 'player-tick.js' });
    } finally {
      delete sandbox.__snap;
      delete sandbox.__quotes;
      delete sandbox.__mem;
      delete sandbox.__fn;
    }
  };
  const invokePlan = pair.planRun
    ? (econSnap, lastReport, memory) => {
        sandbox.__econ = econSnap;
        sandbox.__rep = lastReport;
        sandbox.__mem = memory;
        sandbox.__fn = pair.planRun;
        try {
          return vm.runInContext('__fn(__econ, __rep, __mem)', ctx, { timeout: timeoutMs, filename: 'player-plan.js' });
        } finally {
          delete sandbox.__econ;
          delete sandbox.__rep;
          delete sandbox.__mem;
          delete sandbox.__fn;
        }
      }
    : null;
  return {
    ctx,
    hasPlanRun: Boolean(invokePlan),
    invoke: invokeTick,
    invokeTick,
    invokePlan,
  };
}

// 在规则核上运行单轮玩家脚本（支持字符串源码或函数，兼容 onTick / decide），输出标准策略报告
export function runPlayerScript({
  code = null,
  onTick = null,
  decide = null,
  label = 'player-script',
  Q0,
  K = null,
  supportTier = null,
  supportCount = 1,
  augments = [],
  challenge = null,
  seed = null,
  power = 1,
  powerPriorities = null,
  rules = RULES,
  maxSeconds = 4 * 3600,
  checkEvery = 2000,
  timeoutMs = 20,
  memoryLimitBytes = 64 * 1024,
  maxScriptErrors = 50,
  decideEveryTicks = 1,
  compiled = null,
}) {
  const tickFn = onTick ?? decide;
  if (!compiled && !code && typeof tickFn !== 'function') throw new Error('必须提供 code、onTick 或 decide 函数');
  const runner = compiled ?? (code ? compilePlayerScript(code, { timeoutMs }) : null);
  const st = createRun({ Q0, K, supportTier, supportCount, augments, challenge, seed, power, powerPriorities, rules });
  const maxTicks = Math.ceil(maxSeconds / rules.dt);
  let timedOut = false;
  let memoryJson = '{}';
  let memory = {};
  const stats = { calls: 0, errors: 0, rollbacks: 0, timedOutCalls: 0, lastError: null };

  while (!st.settled) {
    if (st.t >= maxTicks) {
      timedOut = true;
      step(st, [{ type: 'settle' }]);
      break;
    }
    let intents = [];
    if (st.t % decideEveryTicks === 0 && stats.errors < maxScriptErrors) {
      stats.calls += 1;
      const snap = createSnapshot(st);
      const qApi = createQuoteApi(st);
      try {
        const res = runner ? runner.invokeTick(snap, qApi, memory) : tickFn(snap, qApi, memory);
        const serialized = JSON.stringify(memory);
        if (serialized === undefined || utf8ByteLength(serialized) > memoryLimitBytes) {
          throw new Error(`脚本 memory 超出上限（${memoryLimitBytes} 字节）`);
        }
        memoryJson = serialized;
        if (Array.isArray(res)) intents = res.filter((x) => x && typeof x === 'object' && typeof x.type === 'string');
      } catch (err) {
        stats.errors += 1;
        stats.rollbacks += 1;
        if (/timed out/i.test(String(err?.message ?? ''))) stats.timedOutCalls += 1;
        stats.lastError = String(err?.message ?? err);
        memory = JSON.parse(memoryJson); // 失败后显式回滚 memory 到上次合法快照
        intents = [];
      }
    }
    step(st, intents);
    if (st.t % checkEvery === 0) assertLedger(st);
  }
  assertLedger(st);

  const r = st.receipt;
  const report = buildStrategyReport(st, { timedOut, scriptStats: stats, label });
  return {
    state: st,
    receipt: r,
    report,
    timedOut,
    scriptStats: Object.freeze({ ...stats }),
    summary: {
      Q0: report.Q0,
      K: report.K,
      seconds: report.seconds,
      recovery: report.recovery,
      era: report.era,
      maturity: report.maturity,
      samples: report.samples,
      sampleName: report.sampleName,
      lossShare: report.matterShare.loss,
      rejected: r.counts.rejected,
      recoveryPerHour: report.recoveryPerHour,
    },
  };
}

// 连续多轮脚本调度器（方案 8.2：planRun 决定每轮备料、支撑、增强件与是否重开，onTick 执行轮内操作）
export function runMultiRunScript({
  econ,
  code = null,
  onTick = null,
  decide = null,
  planRun = null,
  bypassCoreCheck = false,
  maxRuns = 10,
  maxSecondsPerRun = 6 * 3600,
  timeoutMs = 20,
  memoryLimitBytes = 64 * 1024,
  rules = RULES,
}) {
  if (!econ) throw new Error('必须提供外部经济状态 econ');
  if (!bypassCoreCheck && !econ.automationCore) {
    throw new Error('尚未安装自动化核心，无法运行连续自动脚本');
  }
  const compiled = code ? compilePlayerScript(code, { timeoutMs }) : null;
  const planFn = compiled ? compiled.invokePlan : planRun;
  if (typeof planFn !== 'function') throw new Error('多轮调度脚本必须定义 planRun(econ, lastReport, memory) 函数');

  const reports = [];
  let planMemoryJson = '{}';
  let planMemory = {};
  let lastReport = null;
  let stopReason = 'maxRuns';

  for (let i = 0; i < maxRuns; i++) {
    const econSnap = createEconomySnapshot(econ);
    // 将上次报告转成纯 JSON 友好的只读对象（BigInt 转为 Number+字符串），确保 VM 沙箱可读
    const safeReport = lastReport
      ? Object.freeze({
          ...lastReport,
          points: Number(lastReport.points),
          pointsExact: lastReport.points.toString(),
          samples: Number(lastReport.samples),
        })
      : null;

    let planCfg = null;
    try {
      planCfg = planFn(econSnap, safeReport, planMemory);
      const serialized = JSON.stringify(planMemory);
      if (serialized === undefined || utf8ByteLength(serialized) > memoryLimitBytes) {
        throw new Error(`planRun memory 超出上限（${memoryLimitBytes} 字节）`);
      }
      planMemoryJson = serialized;
    } catch (err) {
      planMemory = JSON.parse(planMemoryJson);
      stopReason = `planRun 异常：${err?.message ?? err}`;
      break;
    }

    if (!planCfg || planCfg === false || planCfg.stop === true) {
      stopReason = '脚本主动停止';
      break;
    }

    const supportTier = planCfg.supportTier ?? 0;
    const supportCount = planCfg.supportCount ?? 1;
    const augments = Array.isArray(planCfg.augments) ? [...planCfg.augments] : [];
    const cost = runCostRecipe({ supportTier, supportCount, augments });
    if (!canAfford(econ, cost)) {
      stopReason = '外部样本不足，自动停机';
      break;
    }
    spendSamples(econ, cost);

    const out = runPlayerScript({
      compiled,
      onTick,
      decide,
      label: planCfg.label ?? `auto-run-${i + 1}`,
      Q0: planCfg.Q0 ?? 1e6,
      K: planCfg.K ?? null,
      supportTier,
      supportCount,
      augments,
      challenge: planCfg.challenge ?? null,
      seed: planCfg.seed ?? null,
      power: planCfg.power ?? 1,
      powerPriorities: planCfg.powerPriorities ?? null,
      rules,
      maxSeconds: planCfg.maxSeconds ?? maxSecondsPerRun,
      timeoutMs,
      memoryLimitBytes,
    });
    creditRunToEconomy(econ, out.receipt, {
      label: out.report.label,
      Q0: out.report.Q0,
      cost,
      timedOut: out.timedOut,
    });
    reports.push(out.report);
    lastReport = out.report;
  }

  return {
    econ,
    reports,
    runsCompleted: reports.length,
    stopReason,
  };
}

// 无界面沙盘对比：在同一条件下并排跑多份脚本并按策略报告输出对比结果
export function compareScripts({
  scripts,
  Q0 = 1e6,
  K = 1.25,
  supportTier = null,
  augments = [],
  challenge = null,
  seed = null,
  power = 1,
  powerPriorities = null,
  maxSeconds = 4 * 3600,
  rules = RULES,
}) {
  if (!Array.isArray(scripts) || scripts.length === 0) throw new Error('至少需要一份待对比脚本');
  return scripts.map((item) => {
    const out = runPlayerScript({
      label: item.label ?? 'script',
      code: item.code ?? null,
      onTick: item.onTick ?? null,
      decide: item.decide ?? null,
      Q0: item.Q0 ?? Q0,
      K: item.supportTier !== undefined || supportTier !== null ? null : (item.K ?? K),
      supportTier: item.supportTier ?? supportTier,
      augments: item.augments ?? augments,
      challenge: item.challenge ?? challenge,
      seed: item.seed ?? seed,
      power: item.power ?? power,
      powerPriorities: item.powerPriorities ?? powerPriorities,
      maxSeconds,
      rules,
    });
    return out.report;
  });
}
