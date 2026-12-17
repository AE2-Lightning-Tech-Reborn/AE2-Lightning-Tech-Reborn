// 规则参数表：奇点里的宇宙（原初、凝聚两个时代）。所有数值都是候选，改动时提升 version。

export const KINDS = ['cloud', 'nucleus', 'halo']; // 尘云 / 晶核 / 暗晕
export const STAR_TIERS = ['dwarf', 'main', 'giant']; // 红矮星 / 主序星 / 蓝巨星
export const GALAXY_NODES = ['feeder', 'relay', 'anchor']; // 旋臂燃料网 / 旋臂共振桥 / 引力锚
export const POWER_DOMAINS = ['strike', 'extract', 'stars', 'galaxy', 'horizon']; // 击发循环 / 抽取口 / 恒星 / 星系网络 / 事件视界

export const RULES = Object.freeze({
  version: '1.4.0',

  // —— 供电优先级（1 最高 ~ 5 最低；默认全部为 1，欠压时等比降速）——
  priorityMin: 1,
  priorityMax: 5,
  powerDomains: Object.freeze([
    Object.freeze({ id: 'strike', name: '击发与循环', text: '闪电蓄能、激发态维持、常规产势与过热散热' }),
    Object.freeze({ id: 'extract', name: '抽取口', text: '常规抽取口与兜底抽取' }),
    Object.freeze({ id: 'stars', name: '恒星核聚变', text: '恒星燃烧产势与星核素积累' }),
    Object.freeze({ id: 'galaxy', name: '星系互联', text: '旋臂网络协同放大与协同度积累' }),
    Object.freeze({ id: 'horizon', name: '事件视界', text: '黑洞动态吸积与霍金辐射反哺' }),
  ]),

  // —— 时间与精度 ——
  dt: 0.05, // 一个真实 tick 的秒数（20 TPS）
  NQ: 10n ** 9n, // 质量账本精度：每 Q 的最小单位数
  GRADE_SCALE: 10n ** 9n, // 提取率的定点精度
  maxIntentsPerTick: 16,

  // —— 抽取与结算 ——
  C: 1.0, // 提取率上限（渐近线）
  h: 1.5, // 成熟度 x = h 时提取率为 C/2
  P: 562949, // 每 Q 在提取率 1 时的资源点

  // —— 规模 ——
  // 成熟花费按 M* = Q0 × (Q0 / scaleRef)^scaleExp 计；坍缩门槛使用独立的 collapseExp。
  scaleRef: 1e6,
  scaleExp: 0.25,
  collapseExp: 0.10,

  // —— 原初时代：击发 ——
  e0: 1, // 每 Q 激发态质量每秒产生的势
  chargeTime: 4, // 蓄满一格需要的秒数
  strikeBase: 30, // 满格一击激发的质量（Q）
  decayTime: 20, // 激发态的维持时间（秒），按指数衰减回弥散态
  minStrike: 0.25, // 至少蓄到多少格才能击发
  overMax: 3, // 超限蓄能的上限（格）
  overExp: 1.6, // 超限一击激发的质量 = 满格的 c^overExp 倍
  // 超限一击会让宇宙过热，直到下一次击发：过热 h = 这一击的格数。
  //   势的产出 ×(1 + overGain × (h − 1))；弥散质量每秒散失 overBurnRate × (h − 1)
  overGain: 0.5,
  overBurnRate: 1e-4,

  // 三种装置，效果相乘：稳定时的激发质量 ≈ 每击激发量 × 蓄能速度 × 维持时间
  devices: Object.freeze([
    Object.freeze({ id: 'cap', name: '电容', text: '蓄能速度', mult: 1.12, base: 120, growth: 1.5 }),
    Object.freeze({ id: 'coil', name: '击发线圈', text: '每击激发的质量', mult: 1.25, base: 60, growth: 1.5 }),
    Object.freeze({ id: 'ring', name: '约束环', text: '激发态的维持时间', mult: 1.1, base: 300, growth: 1.6 }),
  ]),
  // 装置数量达到后解锁的能力（坍缩会清掉装置，能力随之失效，重建后恢复）
  milestones: Object.freeze({
    auto: Object.freeze({ kind: 0, count: 5, name: '自动击发', text: '蓄满一格时自动击发' }),
    over: Object.freeze({ kind: 1, count: 10, name: '超限蓄能', text: '可以蓄到 3 格再击发：宇宙过热，势更多，但弥散质量持续散失' }),
    steady: Object.freeze({ kind: 2, count: 10, name: '稳态约束', text: '激发态的维持时间 ×2' }),
  }),
  steadyMult: 2,

  // —— 成熟度 ——
  // x = log2(1 + 累计成熟投入 ÷ (r0 × M*))，坍缩时保留
  r0: 20,

  // —— 坍缩与规律 ——
  collapseRef: 60, // 第一次坍缩需要本时代累计产出 collapseRef × M* 的势
  collapseGrowth: 1.5, // 每多持有一条规律，下一次的需求 ×1.5
  lawSlots: 3,
  collapseLoss: 0.01, // 坍缩时散失的弥散质量比例
  laws: Object.freeze([
    Object.freeze({ id: 'resonate', name: '共振', text: '常规势产出 ×2.2' }),
    Object.freeze({ id: 'selfexc', name: '自激', text: '部分结构质量也能被激发，自动击发不需要电容' }),
    Object.freeze({ id: 'afterglow', name: '余辉', text: '过热散失的质量独立放出势（不吃共振与暗晕）' }),
    Object.freeze({ id: 'conserve', name: '守恒', text: '一切质量散失降到四分之一（过热、坍缩、凝聚、溶解）' }),
    Object.freeze({ id: 'crystal', name: '结晶', text: '成熟的花费降到四分之一' }),
  ]),
  lawResonate: 2.2,
  lawConserve: 0.25,
  lawCrystal: 0.25,
  afterglowYield: 3000, // 每损失 1 Q 产生的基础势，按 M* / Q0 缩放
  afterglowIndependent: true, // U6：余辉作为独立烧料产势，不吃共振、暗晕与过热倍率
  selfexcShare: 0.7, // 自激允许计入激发态的结构质量比例

  // —— 凝聚时代：把弥散质量分给结构 ——
  // 结构里的质量不能被激发，也不能直接抽取；要先溶解回弥散态。
  cloudYield: 0.55, // 尘云：每 Q 每秒被动产生的势（相对激发态的 1），不用击发、不衰减；多次坍缩后立刻有收入
  nucleusK: 8, // 晶核：成熟花费 ÷ (1 + nucleusK × 晶核质量占比)
  haloK: 6, // 暗晕：常规势产出 × (1 + haloK × 暗晕质量占比)
  formPhiBase: 4, // 成核势垒（乘 collapseMstar），防止坍缩后零成本/拆单绕过冷启动
  formPhiRate: 30, // 比例凝聚势耗（乘 amount/Q0 × collapseMstar）
  formLoss: 0.05, // 凝聚时损失的比例，再乘 K
  dissolveLoss: 0.05, // 溶解时损失的比例

  // —— 恒星时代（时代 2）：点燃分档恒星，烧质量换高阶势与星核素 ——
  starAscendMaturity: 4, // 进入恒星时代要求的最低成熟度
  starAscendRef: 120, // 进入恒星时代需要本时代累计产出 starAscendRef × collapseMstar 的势
  starPhiRate: 25, // 点火比例势耗（乘 amount/Q0 × collapseMstar）
  starIgniteLoss: 0.03, // 点火封装散失（再乘 K 与守恒）
  starQuenchLoss: 0.10, // 强制熄灭散失（再乘守恒）
  heavyMatureK: 120, // 星核素对成熟花费的催化系数：÷ (1 + heavyMatureK × heavyFrac)^3
  heavyMatureExp: 3,
  stars: Object.freeze([
    Object.freeze({ id: 'dwarf', name: '红矮星', burnRate: 0.0008, phiYield: 24000, heavyYield: 1.5, phiBase: 6, text: '慢烧省料，单位燃料产势与星核素最高' }),
    Object.freeze({ id: 'main', name: '主序星', burnRate: 0.0035, phiYield: 16000, heavyYield: 1.0, phiBase: 10, text: '燃速与效率均衡' }),
    Object.freeze({ id: 'giant', name: '蓝巨星', burnRate: 0.015, phiYield: 9000, heavyYield: 0.55, phiBase: 16, text: '极速爆发产势与星核素，但烧失沉重' }),
  ]),

  // —— 星系时代（时代 3）：恒星互联网络与瓶颈协同 ——
  galaxyAscendMaturity: 8, // 进入星系时代要求的最低成熟度
  galaxyAscendHeavyFrac: 0.025, // 进入星系时代要求的最低星核素密度（heavy / Q0）
  galaxyAscendRef: 360, // 进入星系时代需要本时代累计产出 galaxyAscendRef × collapseMstar 的势
  galaxyPhiRate: 35, // 建网比例势耗
  galaxyBuildLoss: 0.04, // 建网损耗（再乘 K 与守恒）
  galaxyDismantleLoss: 0.06, // 拆网损耗（再乘守恒）
  galaxyLinkBoost: 30, // 有效协同对恒星产势与星核素的放大系数：×(1 + 30 × link)
  galaxyLinkSave: 12, // 有效协同对恒星燃耗的折减系数：÷(1 + 12 × link)
  galaxyOverloadRatio: 2.5, // (feeder + relay) / anchor 超过此值则过载
  galaxyOverloadBurn: 2e-4, // 过载时每秒对弥散质量的额外烧蚀系数
  cohesionRate: 0.5, // 每秒协同度累积系数（乘 link × starFrac）
  cohesionMatureK: 60, // 协同度对成熟花费的额外减免：÷(1 + 60 × cohesion)^2
  cohesionMatureExp: 2,
  galaxyNodes: Object.freeze([
    Object.freeze({ id: 'feeder', name: '旋臂燃料网', phiBase: 12, text: '连通恒星燃料供给通路（三类节点短板决定有效协同）' }),
    Object.freeze({ id: 'relay', name: '旋臂共振桥', phiBase: 12, text: '串联辐射与星核素放大（三类节点短板决定有效协同）' }),
    Object.freeze({ id: 'anchor', name: '引力锚', phiBase: 12, text: '稳定星系势阱，防止供给与共振过载烧蚀' }),
  ]),

  // —— 视界时代（时代 4）：事件视界黑洞吸积与终极收束 ——
  horizonAscendMaturity: 16, // 进入视界时代要求的最低成熟度
  horizonAscendCohesion: 0.15, // 进入视界时代要求的最低星系协同度
  horizonAscendRef: 1200, // 进入视界时代需要本时代累计产出 horizonAscendRef × collapseMstar 的势
  horizonPhiBase: 20, // 形成黑洞种子的起步势垒
  horizonPhiRate: 40, // 比例势耗
  horizonFormLoss: 0.01, // 形成黑洞种子的初始散失（再乘 K 与守恒）
  horizonFullFrac: 0.02, // 黑洞质量达到总质量 2% 时即可满速吸积
  horizonDevourLoss: 0.015, // 终极吞噬结构/恒星/星系节点的散失（再乘守恒）
  horizonEvapLoss: 0.02, // 黑洞蒸发收尾的散失（再乘守恒）
  horizonModes: Object.freeze([
    Object.freeze({ id: 1, name: '温和吸积', tau: 120, tidalLoss: 0, hawkingYield: 1500, text: '零潮汐损耗，温和霍金辐射推高成熟度' }),
    Object.freeze({ id: 2, name: '均衡吸积', tau: 60, tidalLoss: 0.008, hawkingYield: 3000, text: '吞吐翻倍，霍金辐射增强，轻微潮汐损耗' }),
    Object.freeze({ id: 3, name: '极速吞噬', tau: 30, tidalLoss: 0.025, hawkingYield: 5500, text: '30 秒极速收束并爆发霍金势，潮汐损耗较高' }),
  ]),

  // —— 抽取口（时代 1–3 可建；时代 4 可由黑洞事件视界高速无占用收束）——
  pt: 3000, // 每 (Q/秒) 抽取通量的势价
  tauMin: 120, // 抽取通量上限 = Q0 / tauMin
  gamma: 3, // 每 (Q/秒) 抽取通量占用的质量（Q），实付再乘 K

  // —— 兜底抽取 ——
  emergencySeconds: 43200, // 12 小时抽完全部投入
  emergencyGrade: 0.05,

  // —— 分级支撑（T0–T4）：承载上限与启动阈值 ——
  minStartEta: 0.05, // 利用率低于 5%（K > 20）禁止启动
  supportLoadMid: 0.8, // 负载比 0.8 时利用率约 50%
  supportLoadExp: 2.2,
  supports: Object.freeze([
    Object.freeze({ tier: 0, id: 'T0', name: '基础约束支撑', sample: null, nominalQ: 2e6 }),
    Object.freeze({ tier: 1, id: 'T1', name: '凝聚约束支撑', sample: '凝聚样本', nominalQ: 2e8 }),
    Object.freeze({ tier: 2, id: 'T2', name: '恒星约束支撑', sample: '恒星样本', nominalQ: 2e10 }),
    Object.freeze({ tier: 3, id: 'T3', name: '星系约束支撑', sample: '星系样本', nominalQ: 2e12 }),
    Object.freeze({ tier: 4, id: 'T4', name: '视界约束支撑', sample: '视界样本', nominalQ: 1.6e13 }),
  ]),

  // —— 一次性增强件（最多 3 槽，开局装入、结算清空）——
  augmentSlots: 3,
  augments: Object.freeze([
    Object.freeze({ id: 'precharge', name: '预充电容阵', kind: '起步件', sample: '凝聚样本', text: '开局自带 8 电容、8 线圈、4 约束环，坍缩/跃迁后保留 [4, 4, 2]' }),
    Object.freeze({ id: 'superconduct', name: '超导约束芯', kind: '效率件', sample: '恒星样本', text: '常规与恒星势产出 ×1.45、坍缩/跃迁门槛 −20%，但质量散失 ×1.25' }),
    Object.freeze({ id: 'fourth_slot', name: '额外规律槽', kind: '路线件', sample: '星系样本', text: '规律槽位上限 3 → 4，且第 3/4 次坍缩门槛减半并免坍缩散失' }),
    Object.freeze({ id: 'primer', name: '精炼引晶', kind: '精炼件', sample: '凝聚样本', text: '成熟花费 ×0.75、建造/坍缩/拆解损耗 ×0.55，但常规势产出 ×0.92' }),
    Object.freeze({ id: 'overclock_core', name: '裂变催化核', kind: '变异件', sample: '恒星样本', text: '恒星每秒产势与星核素 ×1.8，但恒星燃速 ×2.2（更快也更烧料）' }),
    Object.freeze({ id: 'chaos_module', name: '混沌奇点模组', kind: '随机模块', sample: '特殊样本', text: '按显式种子启用确定性随机宇宙扰动（同种子可复现）' }),
  ]),

  // —— 挑战宇宙与特殊样本 ——
  highEntropyBurnRate: 3e-4, // 高熵宇宙弥散质量每秒自然散失 0.03%
  singleShotUnlockMaturity: 2, // 单次宇宙成熟度达到 2 级自动解锁凝聚与抽取
  challenges: Object.freeze([
    Object.freeze({
      id: 'starless',
      name: '无星宇宙',
      sampleName: '寂灭样本',
      sampleRate: 1e4,
      minMaturity: 6,
      text: '禁止跃迁恒星时代与点燃恒星，仅靠原初与凝聚走到底（结算寂灭样本需凝聚时代且成熟度 ≥ 6）',
    }),
    Object.freeze({
      id: 'highEntropy',
      name: '高熵宇宙',
      sampleName: '余烬样本',
      sampleRate: 1e4,
      minRecovery: 0.4,
      text: '弥散质量每秒自然散失 0.03%（不触发余辉），逼出速战决策（结算余烬样本需凝聚时代且回收率 ≥ 40%）',
    }),
    Object.freeze({
      id: 'singleShot',
      name: '单次宇宙',
      sampleName: '孤态样本',
      sampleRate: 1e4,
      minMaturity: 5,
      text: '禁止坍缩重启（无规律可用），成熟度 2 级开放凝聚与抽取（结算孤态样本需成熟度 ≥ 5）',
    }),
  ]),

  // —— 样本（按 T0–T4 承载量级正式标定）——
  sampleNames: ['凝聚样本', '恒星样本', '星系样本', '视界样本'],
  sampleRate: [1e3, 1e4, 1e5, 1e7], // 多少 Q 的样本胚换一份该级样本
});

export function lawById(R, id) {
  return R.laws.find((l) => l.id === id);
}

export function starById(R, id) {
  return R.stars.find((s) => s.id === id);
}

export function galaxyNodeById(R, id) {
  return R.galaxyNodes.find((n) => n.id === id);
}

export function supportByTier(R, tier) {
  return R.supports.find((s) => s.tier === tier);
}

export function augmentById(R, id) {
  return R.augments.find((a) => a.id === id);
}

export function challengeById(R, id) {
  return R.challenges.find((c) => c.id === id);
}
