// 固定策略。它们只通过和界面相同的动作操作规则核，没有任何特权。
// 这些策略用来验证规则、比较打法，不是最优解。

import { toQ, maturity, maxCharge, autoAvailable, collapseNeed, ascendNeed, era, fluxCap, quote } from './core.js';
import { KINDS, STAR_TIERS, GALAXY_NODES } from './params.js';
import { devicePurchase } from './advisor.js';

// 通用规划器。按策略参数推进：击发并买装置、坍缩取得规律、凝聚结构、跃迁恒星/星系时代、成熟、抽取、拆解、结算。
export function plan(options = {}) {
  const o = {
    laws: ['resonate'], // 依次通过坍缩取得的规律
    over: 1, // 按几格一击；大于 1 是超限蓄能
    coolExtract: true, // 开始抽取时改回 1 格，避免抽取期间继续散失
    struct: {}, // 结构占投入质量的比例，如 { halo: 0.3 }
    collapseWhen: 'all', // 'first'：首次坍缩后凝聚；'all'：拿齐规律后凝聚
    targetEra: 1, // 目标时代：1 凝聚，2 恒星，3 星系，4 视界
    stars: {}, // 进入恒星时代后点燃的各档恒星质量比例，如 { dwarf: 0.05 }
    galaxy: {}, // 进入星系时代后建造的节点比例，如 { feeder: 0.05, relay: 0.05, anchor: 0.05 }
    horizonSeed: 0.025, // 视界时代凝成的黑洞种子占比（≥2% 即可满速吸积）
    horizonMode: 1, // 视界时代黑洞吸积档位（1 温和 / 2 均衡 / 3 极速）
    quenchOnExtract: true, // 开始抽取并抽完弥散后，是否熄灭未烧完的恒星回收质量
    dismantleOnExtract: true, // 开始抽取并抽完弥散后，是否拆解星系节点回收质量
    matureX: 4, // 开始抽取前要达到的成熟度
    tau: 120, // 目标抽取时长（秒）
    blankShare: 0, // 抽取通量中转成样本胚的比例
    sampleTier: null,
    dissolve: true,
    dissolveTiming: 'after', // 'before'：开始抽取时先全部溶解；'after'：弥散质量抽完后溶解
    passiveAfterFirst: false, // 退化路线测试：首坍缩后不再击发或购买装置
    ...options,
  };
  const pendingStruct = KINDS.filter((k) => (o.struct[k] ?? 0) > 0);
  const pendingStars = STAR_TIERS.filter((t) => (o.stars[t] ?? 0) > 0);
  const pendingGalaxy = GALAXY_NODES.filter((n) => (o.galaxy[n] ?? 0) > 0);
  // 若目标包含 anchor，优先建 anchor 避免建网瞬间过载
  pendingGalaxy.sort((a, b) => (a === 'anchor' ? -1 : b === 'anchor' ? 1 : 0));
  let formedIdx = 0;
  let starIdx = 0;
  let galaxyIdx = 0;
  let dissolvedBefore = false;
  let extracting = false;

  return function strategy(st) {
    const R = st.R;
    const acts = [];
    const spend = () => st.phi * (1 - 1e-9);

    // 击发
    const passive = o.passiveAfterFirst && st.laws.length >= 1;
    const level = Math.min(extracting && o.coolExtract ? 1 : o.over, maxCharge(st));
    if (!passive) {
      if (autoAvailable(st)) {
        if (!st.auto.on || st.auto.level !== level) acts.push({ type: 'setAuto', on: true, level });
      } else if (st.charge >= level - 1e-9) {
        acts.push({ type: 'strike' });
      }
    }

    if (extracting) {
      if (era(st) >= 4 && st.horizon > 0n) {
        const q0 = toQ(R, st.Q0);
        const hNeed = q0 * Math.max(o.horizonSeed, R.horizonFullFrac * 1.05) - toQ(R, st.horizon);
        if (hNeed > q0 * 0.002 && toQ(R, st.free) > hNeed * 1.05) {
          if (st.phi >= quote.horizonPhi(st, hNeed)) acts.push({ type: 'formHorizon', amount: hNeed });
          return acts;
        }
      }
      if (st.free === 0n) {
        const left = KINDS.filter((k) => st.struct[k] > 0n);
        const leftStars = STAR_TIERS.filter((t) => st.stars[t] > 0n);
        const leftGalaxy = GALAXY_NODES.filter((n) => st.galaxy[n] > 0n);
        if (era(st) >= 4 && st.horizon > 0n && (left.length > 0 || leftStars.length > 0 || leftGalaxy.length > 0)) {
          acts.push({ type: 'devour' });
        } else if (o.dissolve && left.length > 0) {
          for (const k of left) acts.push({ type: 'dissolve', kind: k, amount: toQ(R, st.struct[k]) });
        } else if (o.dismantleOnExtract && leftGalaxy.length > 0) {
          // 先拆 feeder/relay，最后拆 anchor，避免拆解过程短暂过载
          const ordered = [...leftGalaxy].sort((a, b) => (a === 'anchor' ? 1 : b === 'anchor' ? -1 : 0));
          for (const n of ordered) acts.push({ type: 'dismantleNode', node: n, amount: toQ(R, st.galaxy[n]) });
        } else if (o.quenchOnExtract && leftStars.length > 0) {
          for (const t of leftStars) acts.push({ type: 'quenchStar', tier: t, amount: toQ(R, st.stars[t]) });
        } else if (era(st) >= 4 && st.horizon > 0n) {
          acts.push({ type: 'evaporateHorizon' });
        } else {
          acts.push({ type: 'settle', sampleTier: o.sampleTier });
        }
      } else if (spend() > 0) {
        // 抽取期间没有别的开销，势全部用来继续成熟：后抽的质量提取率更高
        acts.push({ type: 'mature', phi: spend() });
      }
      return acts;
    }

    const shouldForm = o.collapseWhen === 'first' ? st.laws.length >= 1 : st.laws.length >= o.laws.length;
    const hasFormPhi = (R.formPhiBase ?? 0) > 0 || (R.formPhiRate ?? 0) > 0;
    // 无势耗（U4/U5 基线）时在达到凝聚时机后立刻一次性凝聚
    if (!hasFormPhi && formedIdx < pendingStruct.length && era(st) >= 1 && shouldForm) {
      const q0 = toQ(R, st.Q0);
      const totalShare = pendingStruct.reduce((s, k) => s + o.struct[k], 0);
      const avail = toQ(R, st.free) * (1 - 1e-6);
      const scale = Math.min(1, avail / (q0 * totalShare));
      for (const k of pendingStruct) {
        acts.push({ type: 'form', kind: k, amount: q0 * o.struct[k] * scale });
      }
      formedIdx = pendingStruct.length;
      return acts;
    }

    // 已经满足坍缩条件时立即坍缩，避免在坍缩前白造会被清空的装置
    if (st.laws.length < o.laws.length && st.phiEra >= collapseNeed(st)) {
      acts.push({ type: 'collapse', law: o.laws[st.laws.length] });
      return acts;
    }

    // 已经满足时代跃迁条件时立即跃迁（需要拿齐规律）
    if (era(st) < o.targetEra && st.laws.length >= o.laws.length) {
      const req = ascendNeed(st);
      const heavyOk = !req?.minHeavyFrac || st.heavy / toQ(R, st.Q0) + 1e-9 >= req.minHeavyFrac;
      const cohOk = !req?.minCohesion || st.cohesion + 1e-9 >= req.minCohesion;
      if (req && maturity(st) + 1e-9 >= req.minMaturity && heavyOk && cohOk && st.phiEra >= req.phiEra) {
        acts.push({ type: 'ascend' });
        return acts;
      }
    }

    // 买装置，直到激发态覆盖全部可激发质量
    const g = passive ? { intent: null, busy: false } : devicePurchase(st, level);
    if (g.intent) acts.push(g.intent);
    if (g.busy) return acts;

    // 有势耗（U6）：装置重建完成后，依次攒够势凝聚各目标结构
    if (hasFormPhi && formedIdx < pendingStruct.length && era(st) >= 1 && shouldForm) {
      const k = pendingStruct[formedIdx];
      const q0 = toQ(R, st.Q0);
      const totalRemain = pendingStruct.slice(formedIdx).reduce((s, kk) => s + o.struct[kk], 0);
      const avail = toQ(R, st.free) * (1 - 1e-6);
      const scale = Math.min(1, avail / (q0 * totalRemain));
      const amount = q0 * o.struct[k] * scale;
      if (amount <= 0) {
        formedIdx += 1;
      } else if (st.phi >= quote.formPhi(st, amount)) {
        acts.push({ type: 'form', kind: k, amount });
        formedIdx += 1;
      }
      return acts;
    }

    // 进入恒星时代后，依次点燃目标恒星
    if (era(st) >= 2 && starIdx < pendingStars.length) {
      const t = pendingStars[starIdx];
      const q0 = toQ(R, st.Q0);
      const totalRemain = pendingStars.slice(starIdx).reduce((s, tt) => s + o.stars[tt], 0);
      const avail = toQ(R, st.free) * (1 - 1e-6);
      const scale = Math.min(1, avail / (q0 * totalRemain));
      const amount = q0 * o.stars[t] * scale;
      if (amount <= 0) {
        starIdx += 1;
      } else if (st.phi >= quote.starPhi(st, t, amount)) {
        acts.push({ type: 'igniteStar', tier: t, amount });
        starIdx += 1;
      }
      return acts;
    }

    // 进入星系时代后，依次建造目标星系网络节点
    if (era(st) >= 3 && galaxyIdx < pendingGalaxy.length) {
      const n = pendingGalaxy[galaxyIdx];
      const q0 = toQ(R, st.Q0);
      const totalRemain = pendingGalaxy.slice(galaxyIdx).reduce((s, nn) => s + o.galaxy[nn], 0);
      const avail = toQ(R, st.free) * (1 - 1e-6);
      const scale = Math.min(1, avail / (q0 * totalRemain));
      const amount = q0 * o.galaxy[n] * scale;
      if (amount <= 0) {
        galaxyIdx += 1;
      } else if (st.phi >= quote.galaxyPhi(st, n, amount)) {
        acts.push({ type: 'buildNode', node: n, amount });
        galaxyIdx += 1;
      }
      return acts;
    }

    // 若准备跃迁下一时代但成熟度不足，先补足跃迁所需成熟度
    if (era(st) < o.targetEra && st.laws.length >= o.laws.length) {
      const req = ascendNeed(st);
      if (req) {
        const needAscendM = quote.matureTo(st, req.minMaturity);
        if (needAscendM > 1e-6) {
          const phi = Math.min(spend(), needAscendM);
          if (phi > 0) acts.push({ type: 'mature', phi });
          return acts;
        }
        return acts; // 成熟度够了，继续等星核素或本时代累计势够跃迁
      }
    }

    const need = quote.matureTo(st, o.matureX);
    if (need > 1e-6) {
      const phi = Math.min(spend(), need);
      if (phi > 0) acts.push({ type: 'mature', phi });
      return acts;
    }
    if (st.laws.length < o.laws.length || era(st) < o.targetEra) return acts; // 成熟度够了，继续等坍缩或跃迁

    if (o.dissolve && o.dissolveTiming === 'before' && !dissolvedBefore) {
      dissolvedBefore = true;
      const left = KINDS.filter((k) => st.struct[k] > 0n);
      if (left.length > 0) {
        for (const k of left) acts.push({ type: 'dissolve', kind: k, amount: toQ(R, st.struct[k]) });
        return acts;
      }
    }

    // 视界时代：使用事件视界黑洞替代传统高占用抽取口
    if (era(st) >= 4) {
      if (st.horizon === 0n) {
        const seedAmt = Math.min(toQ(R, st.Q0) * o.horizonSeed, toQ(R, st.free) * 0.99);
        if (seedAmt > 0 && st.phi >= quote.horizonPhi(st, seedAmt)) {
          acts.push({ type: 'formHorizon', amount: seedAmt });
        }
        return acts;
      }
      acts.push({ type: 'setHorizon', mode: o.horizonMode, blankShare: o.blankShare });
      extracting = true;
      return acts;
    }

    // 常规抽取（时代 1–3）
    const want = Math.min(toQ(R, st.free) / o.tau, fluxCap(st));
    const missing = want - st.thr;
    if (missing > want * 1e-3) {
      const maxByMatter = (toQ(R, st.free) * 0.999) / (R.gamma * st.K);
      const amount = Math.min(missing, spend() / R.pt, maxByMatter);
      if (amount > 0) acts.push({ type: 'buyFlux', amount });
      return acts;
    }
    acts.push({ type: 'setExtract', on: true, blankShare: o.blankShare });
    extracting = true;
    return acts;
  };
}

// 只开兜底抽取，什么都不做。用作下限对照。
export function emergencyOnly() {
  let started = false;
  return function strategy(st) {
    if (!started) {
      started = true;
      return [{ type: 'setEmergency', on: true }];
    }
    return st.free === 0n ? [{ type: 'settle' }] : [];
  };
}

export const STRATEGIES = {
  // 首轮教学：坍缩一次拿“共振”，两成质量转样本胚，带出凝聚样本
  tutorial: () => plan({ laws: ['resonate'], matureX: 4, blankShare: 0.2, sampleTier: 0 }),
  // 快：一条规律，成熟度低
  quick: () => plan({ laws: ['resonate'], matureX: 3 }),
  // 快而费料：超限蓄能
  overQuick: () => plan({ laws: ['resonate'], over: 3, matureX: 3 }),
  // 均衡：两条规律
  balanced: () => plan({ laws: ['resonate', 'crystal'], matureX: 6 }),
  // 榨：三条规律加晶核，高成熟度
  squeeze: () => plan({ laws: ['resonate', 'crystal', 'afterglow'], struct: { nucleus: 0.3 }, matureX: 9, tau: 300 }),
  // 暗晕：牺牲可激发的质量换总产出
  halo: () => plan({ laws: ['resonate', 'crystal'], struct: { halo: 0.3 }, matureX: 6 }),
  // 尘云：被动产出，抽取期间仍有收入
  cloud: () => plan({ laws: ['resonate', 'crystal'], struct: { cloud: 0.3 }, matureX: 6 }),
  // 恒星时代 · 红矮星榨取：低烧失高转化冲高成熟度并可带出恒星样本
  stellarDwarf: () =>
    plan({
      laws: ['conserve', 'selfexc', 'crystal'],
      struct: { cloud: 0.05, nucleus: 0.3, halo: 0.3 },
      collapseWhen: 'first',
      targetEra: 2,
      stars: { dwarf: 0.06 },
      matureX: 11,
      blankShare: 0.1,
      sampleTier: 1,
    }),
  // 恒星时代 · 蓝巨星爆发：快速冲刺恒星时代并烧料爆势
  stellarGiant: () =>
    plan({
      laws: ['resonate', 'crystal'],
      struct: { cloud: 0.05, nucleus: 0.15 },
      collapseWhen: 'first',
      targetEra: 2,
      stars: { giant: 0.08 },
      matureX: 9,
      blankShare: 0.1,
      sampleTier: 1,
    }),
  // 星系时代 · 均衡旋臂网：点燃主序星跃迁星系后建三类均衡节点，带出星系样本
  galactic: () =>
    plan({
      laws: ['conserve', 'selfexc', 'crystal'],
      struct: { cloud: 0.05, nucleus: 0.25, halo: 0.25 },
      collapseWhen: 'first',
      targetEra: 3,
      stars: { main: 0.05 },
      galaxy: { feeder: 0.05, relay: 0.05, anchor: 0.05 },
      matureX: 20,
      blankShare: 0.1,
      sampleTier: 2,
    }),
  // 视界时代 · 黑洞终极收束：穿越五个时代并用温和黑洞吸积+终极吞噬+蒸发收尾，带出视界样本
  horizon: () =>
    plan({
      laws: ['conserve', 'selfexc', 'crystal'],
      struct: { cloud: 0.05, nucleus: 0.2, halo: 0.2 },
      collapseWhen: 'first',
      targetEra: 4,
      stars: { dwarf: 0.05 },
      galaxy: { feeder: 0.05, relay: 0.05, anchor: 0.05 },
      horizonSeed: 0.025,
      horizonMode: 1,
      matureX: 28,
      blankShare: 0.1,
      sampleTier: 3,
    }),
  emergency: () => emergencyOnly(),
};

export { maturity };
