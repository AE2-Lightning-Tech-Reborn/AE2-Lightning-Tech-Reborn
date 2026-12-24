package com.moakiee.ae2lt.arc.engine;

import org.jetbrains.annotations.Nullable;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Deterministic 3D board simulator mirroring arc-lab.html simulate() phase-by-phase:
 * Phase 0a (Pistons) -> 0b (Collectors) -> 0c (Feeders)
 * -> Phase 0.5 (6-neighbor conductivity BFS + SHORT protection + Matrix bonus + T3 Catalyst aura)
 * -> Phase 1 (3D Raycast)
 * -> Phase 2 (Resistance routing + all-or-nothing payment via ArcRouteSelector)
 * -> Phase 3 (Recipe state transitions via ArcRecipeEvaluator)
 * -> Phase 4 (Atomic writeback + generator recharge)
 *
 * Used for exhaustive unit/adversarial verification and performance benchmarking without MC runtime overhead.
 */
public final class ArcBoardSimulator {

    public enum BlockType {
        GENERATOR,
        WIRE,
        WALL,
        POS,
        PROG_POS,
        NEG,
        PRISM,
        BALLAST,
        DEFLECTOR,
        MATRIX,
        PISTON,
        BLANK
    }

    public record StaticBlock(
            BlockType type,
            int circuitId,
            @Nullable ArcDirection dir,
            @Nullable ArcPrismKind prismKind,
            @Nullable ArcSchedule schedule,
            @Nullable ArcRecipeRule blankRule,
            boolean pistonWallHead
    ) {
        public static StaticBlock generator(int circuitId) {
            return new StaticBlock(BlockType.GENERATOR, circuitId, null, null, null, null, false);
        }

        public static StaticBlock wire() {
            return new StaticBlock(BlockType.WIRE, -1, null, null, null, null, false);
        }

        public static StaticBlock wall() {
            return new StaticBlock(BlockType.WALL, -1, null, null, null, null, false);
        }

        public static StaticBlock pos(ArcDirection dir) {
            return new StaticBlock(BlockType.POS, -1, dir, null, null, null, false);
        }

        public static StaticBlock progPos(ArcDirection dir, ArcSchedule schedule) {
            return new StaticBlock(BlockType.PROG_POS, -1, dir, null, schedule, null, false);
        }

        public static StaticBlock neg(ArcDirection dir) {
            return new StaticBlock(BlockType.NEG, -1, dir, null, null, null, false);
        }

        public static StaticBlock prism(ArcPrismKind kind) {
            return new StaticBlock(BlockType.PRISM, -1, null, kind, null, null, false);
        }

        public static StaticBlock ballast() {
            return new StaticBlock(BlockType.BALLAST, -1, null, null, null, null, false);
        }

        public static StaticBlock deflector(ArcPrismKind mirror, ArcSchedule schedule) {
            return new StaticBlock(BlockType.DEFLECTOR, -1, null, mirror, schedule, null, false);
        }

        public static StaticBlock matrix() {
            return new StaticBlock(BlockType.MATRIX, -1, null, null, null, null, false);
        }

        public static StaticBlock pistonWall(ArcDirection dir, ArcSchedule schedule) {
            return new StaticBlock(BlockType.PISTON, -1, dir, null, schedule, null, true);
        }

        public static StaticBlock pistonPrism(ArcDirection dir, ArcPrismKind head, ArcSchedule schedule) {
            return new StaticBlock(BlockType.PISTON, -1, dir, head, schedule, null, false);
        }

        public static StaticBlock blank(ArcRecipeRule rule) {
            return new StaticBlock(BlockType.BLANK, -1, null, null, null, rule, false);
        }
    }

    public record Feeder(ArcRecipeRule rule, ArcSchedule schedule) {
    }

    public record Collector(ArcSchedule schedule) {
    }

    public record CircuitConfig(int id, boolean enabled, int maxEnergy, int chargeRate, int maxPower, ArcSchedule schedule) {
    }

    public enum ItemKind {
        BLANK,
        PRODUCT,
        SCORCHED
    }

    public record DynamicItem(
            ItemKind kind,
            ArcRecipeRule rule,
            ArcBlankState blankState,
            @Nullable ArcPrismKind productPrismKind
    ) {
        public static DynamicItem blank(ArcRecipeRule rule) {
            return new DynamicItem(ItemKind.BLANK, rule, ArcBlankState.COLD, null);
        }

        public static DynamicItem product(ArcRecipeRule rule, @Nullable ArcPrismKind prismKind) {
            return new DynamicItem(ItemKind.PRODUCT, rule, ArcBlankState.COLD, prismKind);
        }

        public static DynamicItem scorched(ArcRecipeRule rule) {
            return new DynamicItem(ItemKind.SCORCHED, rule, ArcBlankState.COLD, null);
        }
    }

    public static final class Board {
        public final int layers;
        public final int width;
        public final int height;
        public final StaticBlock[][][] blocks;
        public final Feeder[][][] feeders;
        public final Collector[][][] collectors;
        public final Map<Integer, CircuitConfig> circuits = new LinkedHashMap<>();

        public Board(int layers, int width, int height) {
            this.layers = layers;
            this.width = width;
            this.height = height;
            this.blocks = new StaticBlock[layers][height][width];
            this.feeders = new Feeder[layers][height][width];
            this.collectors = new Collector[layers][height][width];
        }

        public Board addCircuit(int id, int maxEnergy, int chargeRate, int maxPower, ArcSchedule schedule) {
            circuits.put(id, new CircuitConfig(id, true, maxEnergy, chargeRate, maxPower, schedule));
            return this;
        }

        public Board setBlock(int x, int y, int z, StaticBlock block) {
            blocks[y][z][x] = block;
            return this;
        }

        public Board setFeeder(int x, int y, int z, ArcRecipeRule rule, ArcSchedule schedule) {
            feeders[y][z][x] = new Feeder(rule, schedule);
            return this;
        }

        public Board setCollector(int x, int y, int z, ArcSchedule schedule) {
            collectors[y][z][x] = new Collector(schedule);
            return this;
        }

        public Board wirePath(int[]... pts) {
            for (int i = 0; i < pts.length - 1; i++) {
                int x1 = pts[i][0], y1 = pts[i][1], z1 = pts[i][2];
                int x2 = pts[i + 1][0], y2 = pts[i + 1][1], z2 = pts[i + 1][2];
                while (x1 != x2 || y1 != y2 || z1 != z2) {
                    if (blocks[y1][z1][x1] == null) {
                        blocks[y1][z1][x1] = StaticBlock.wire();
                    }
                    if (x1 != x2) x1 += Integer.signum(x2 - x1);
                    else if (y1 != y2) y1 += Integer.signum(y2 - y1);
                    else z1 += Integer.signum(z2 - z1);
                }
                if (blocks[y2][z2][x2] == null) {
                    blocks[y2][z2][x2] = StaticBlock.wire();
                }
            }
            return this;
        }

        public boolean inBounds(int x, int y, int z) {
            return x >= 0 && y >= 0 && z >= 0 && x < width && y < layers && z < height;
        }
    }

    public record ConnectivityResult(
            int[][][] owner, // -1 = unowned, -2 = SHORT, >= 0 = circuitId
            Set<Integer> shortedCircuits,
            Map<Integer, Integer> matrixCounts
    ) {
        public static final int UNOWNED = -1;
        public static final int SHORT = -2;
    }

    public record Frame(
            int tick,
            DynamicItem[][][] items,
            Map<Integer, ArcRouteSelector.SelectionResult> circuitResults,
            List<ArcRayResult> firedPaths,
            Set<Integer> shortedCircuits,
            Map<ArcRecipeRule, Integer> harvested,
            Map<ArcRecipeRule, Integer> onGrid,
            int tickPower,
            int totalEnergySpent,
            int peakPower,
            int totalScorched,
            int blockedPistons
    ) {
        public int totalOutput(ArcRecipeRule rule) {
            return harvested.getOrDefault(rule, 0) + onGrid.getOrDefault(rule, 0);
        }
    }

    public record SimulationResult(
            List<Frame> frames,
            int totalEnergySpent,
            int peakPower,
            int totalScorched,
            Map<ArcRecipeRule, Integer> harvested
    ) {
        public Frame lastFrame() {
            return frames.get(frames.size() - 1);
        }
    }

    private static final class CircuitRuntime {
        final CircuitConfig config;
        int energy;
        boolean active;
        long ignitionTick = -1L;

        CircuitRuntime(CircuitConfig config, int initialEnergy) {
            this.config = config;
            this.energy = initialEnergy;
        }
    }

    private ArcBoardSimulator() {
    }

    public static ConnectivityResult solveConnectivity(Board board, DynamicItem[][][] items) {
        int L = board.layers, H = board.height, W = board.width;
        int[][][] owner = new int[L][H][W];
        for (int y = 0; y < L; y++) {
            for (int z = 0; z < H; z++) {
                Arrays.fill(owner[y][z], ConnectivityResult.UNOWNED);
            }
        }
        boolean[][][] visited = new boolean[L][H][W];
        Set<Integer> shortedCircuits = new HashSet<>();
        Map<Integer, Integer> matrixCounts = new HashMap<>();
        ArrayDeque<int[]> queue = new ArrayDeque<>();
        List<int[]> comp = new ArrayList<>();
        Set<Integer> genIds = new HashSet<>();

        for (int y = 0; y < L; y++) {
            for (int z = 0; z < H; z++) {
                for (int x = 0; x < W; x++) {
                    if (visited[y][z][x] || !isConductive(board, items, x, y, z)) {
                        continue;
                    }
                    visited[y][z][x] = true;
                    queue.clear();
                    comp.clear();
                    genIds.clear();
                    queue.add(new int[]{x, y, z});

                    while (!queue.isEmpty()) {
                        int[] cur = queue.poll();
                        int cx = cur[0], cy = cur[1], cz = cur[2];
                        comp.add(cur);
                        StaticBlock blk = board.blocks[cy][cz][cx];
                        if (blk != null && blk.type() == BlockType.GENERATOR) {
                            CircuitConfig cfg = board.circuits.get(blk.circuitId());
                            if (cfg != null && cfg.enabled()) {
                                genIds.add(blk.circuitId());
                            }
                        }
                        for (ArcDirection d : ArcDirection.VALUES) {
                            int nx = cx + d.dx(), ny = cy + d.dy(), nz = cz + d.dz();
                            if (board.inBounds(nx, ny, nz) && !visited[ny][nz][nx] && isConductive(board, items, nx, ny, nz)) {
                                visited[ny][nz][nx] = true;
                                queue.add(new int[]{nx, ny, nz});
                            }
                        }
                    }

                    if (genIds.size() > 1) {
                        shortedCircuits.addAll(genIds);
                        for (int[] c : comp) {
                            owner[c[1]][c[2]][c[0]] = ConnectivityResult.SHORT;
                        }
                    } else if (genIds.size() == 1) {
                        int cid = genIds.iterator().next();
                        for (int[] c : comp) {
                            owner[c[1]][c[2]][c[0]] = cid;
                            StaticBlock blk = board.blocks[c[1]][c[2]][c[0]];
                            if (blk != null && blk.type() == BlockType.MATRIX) {
                                matrixCounts.merge(cid, 1, Integer::sum);
                            }
                        }
                    }
                }
            }
        }

        return new ConnectivityResult(owner, shortedCircuits, matrixCounts);
    }

    private static boolean isConductive(Board board, DynamicItem[][][] items, int x, int y, int z) {
        StaticBlock blk = board.blocks[y][z][x];
        if (blk != null) {
            BlockType t = blk.type();
            if (t == BlockType.GENERATOR || t == BlockType.WIRE || t == BlockType.POS
                    || t == BlockType.PROG_POS || t == BlockType.NEG || t == BlockType.MATRIX) {
                return true;
            }
        }
        DynamicItem it = items[y][z][x];
        return it != null && it.kind() == ItemKind.PRODUCT && it.rule().productBehavior() == ArcProductBehavior.CONDUCTOR_BRIDGE;
    }

    public static ArcRayResult traceRay3D(
            Board board,
            int sx, int sy, int sz,
            ArcDirection startDir,
            int cid,
            DynamicItem[][][] items,
            boolean[][][] ionized,
            @Nullable Object[][][] pistonHeadGrid, // Boolean.TRUE for wall, ArcPrismKind for prism
            int[][][] ownerGrid,
            long curTick
    ) {
        return traceRay3D(board, sx, sy, sz, startDir, cid, items, ionized, pistonHeadGrid, ownerGrid, curTick,
                new int[ArcConstants.MAX_RAY_STEPS], new byte[ArcConstants.MAX_RAY_STEPS]);
    }

    private static ArcRayResult traceRay3D(
            Board board,
            int sx, int sy, int sz,
            ArcDirection startDir,
            int cid,
            DynamicItem[][][] items,
            boolean[][][] ionized,
            @Nullable Object[][][] pistonHeadGrid,
            int[][][] ownerGrid,
            long curTick,
            int[] visitedCells,
            byte[] visitedMasks
    ) {
        int cx = sx, cy = sy, cz = sz;
        ArcDirection dir = startDir;
        int bounces = 0;
        List<ArcRayStep> steps = new ArrayList<>(16);
        int visitedCount = 0;

        for (int stepIdx = 0; stepIdx < ArcConstants.MAX_RAY_STEPS; stepIdx++) {
            cx += dir.dx();
            cy += dir.dy();
            cz += dir.dz();

            if (!board.inBounds(cx, cy, cz)) {
                return ArcRayResult.blocked(cid, sx, sy, sz, startDir, steps,
                        cx - dir.dx(), cy - dir.dy(), cz - dir.dz(), ArcBlockReason.OUT_OF_BOUNDS);
            }

            Object pHead = pistonHeadGrid[cy][cz][cx];
            if (pHead == Boolean.TRUE) {
                return ArcRayResult.blocked(cid, sx, sy, sz, startDir, steps, cx, cy, cz, ArcBlockReason.PISTON_WALL_HEAD);
            }
            if (pHead instanceof ArcPrismKind pk) {
                if (bounces >= ArcConstants.MAX_PRISM_BOUNCES) {
                    return ArcRayResult.blocked(cid, sx, sy, sz, startDir, steps, cx, cy, cz, ArcBlockReason.MAX_PRISM_BOUNCES);
                }
                ArcDirection outDir = pk.reflect(dir);
                if (outDir == null) {
                    return ArcRayResult.blocked(cid, sx, sy, sz, startDir, steps, cx, cy, cz, ArcBlockReason.PRISM_SIDE_BLOCKED);
                }
                steps.add(new ArcRayStep(cx, cy, cz, dir, outDir, dir.axis(), ArcRayStep.StepKind.PRISM, pk, false,
                        ArcConstants.RESISTANCE_COLD, 1));
                dir = outDir;
                bounces++;
                continue;
            }

            DynamicItem item = items[cy][cz][cx];
            if (item != null && item.kind() == ItemKind.SCORCHED) {
                return ArcRayResult.blocked(cid, sx, sy, sz, startDir, steps, cx, cy, cz, ArcBlockReason.SCORCHED_BLOCK);
            }
            if (item != null && item.kind() == ItemKind.PRODUCT) {
                ArcProductBehavior behavior = item.rule().productBehavior();
                if (behavior == ArcProductBehavior.INSULATOR) {
                    return ArcRayResult.blocked(cid, sx, sy, sz, startDir, steps, cx, cy, cz, ArcBlockReason.PRODUCT_INSULATOR);
                }
                if (behavior == ArcProductBehavior.RESONANT_PRISM) {
                    ArcPrismKind pk = item.productPrismKind() != null ? item.productPrismKind() : ArcPrismKind.SLASH;
                    if (bounces >= ArcConstants.MAX_PRISM_BOUNCES) {
                        return ArcRayResult.blocked(cid, sx, sy, sz, startDir, steps, cx, cy, cz, ArcBlockReason.MAX_PRISM_BOUNCES);
                    }
                    ArcDirection outDir = pk.reflect(dir);
                    if (outDir == null) {
                        return ArcRayResult.blocked(cid, sx, sy, sz, startDir, steps, cx, cy, cz, ArcBlockReason.RESONANT_PRISM_SIDE_BLOCKED);
                    }
                    steps.add(new ArcRayStep(cx, cy, cz, dir, outDir, dir.axis(), ArcRayStep.StepKind.RESONANT_PRISM, pk, false,
                            ArcConstants.RESISTANCE_COLD, 1));
                    dir = outDir;
                    bounces++;
                    continue;
                }
                int flatIdx = (cy * board.height + cz) * board.width + cx;
                byte axisBit = (byte) dir.axis().bit();
                int vIdx = findVisitedCell(visitedCells, visitedCount, flatIdx);
                if (vIdx >= 0) {
                    if ((visitedMasks[vIdx] & axisBit) != 0) {
                        return ArcRayResult.blocked(cid, sx, sy, sz, startDir, steps, cx, cy, cz, ArcBlockReason.COAXIAL_SELF_LOOP);
                    }
                    visitedMasks[vIdx] |= axisBit;
                } else {
                    visitedCells[visitedCount] = flatIdx;
                    visitedMasks[visitedCount] = axisBit;
                    visitedCount++;
                }

                if (behavior == ArcProductBehavior.CONDUCTOR_BRIDGE) {
                    boolean isIon = ionized[cy][cz][cx];
                    steps.add(new ArcRayStep(cx, cy, cz, dir, dir, dir.axis(), ArcRayStep.StepKind.ALLOY_BRIDGE, null, isIon,
                            ArcConstants.RESISTANCE_IONIZED, isIon ? 0 : 1));
                    continue;
                }
                if (behavior == ArcProductBehavior.IONIZING_CATALYST) {
                    steps.add(new ArcRayStep(cx, cy, cz, dir, dir, dir.axis(), ArcRayStep.StepKind.CORE_CATALYST, null, true,
                            ArcConstants.RESISTANCE_IONIZED, 0));
                    continue;
                }
            }

            StaticBlock blk = board.blocks[cy][cz][cx];
            if (blk != null) {
                switch (blk.type()) {
                    case WALL, PISTON, WIRE, GENERATOR, MATRIX -> {
                        return ArcRayResult.blocked(cid, sx, sy, sz, startDir, steps, cx, cy, cz, ArcBlockReason.SOLID_OR_FLUID_BLOCK);
                    }
                    case POS, PROG_POS -> {
                        return ArcRayResult.blocked(cid, sx, sy, sz, startDir, steps, cx, cy, cz, ArcBlockReason.HIT_POSITIVE_ELECTRODE);
                    }
                    case NEG -> {
                        int negOwner = ownerGrid[cy][cz][cx];
                        if (negOwner == cid && blk.dir() == dir.opposite() && !steps.isEmpty()) {
                            return ArcRayResult.open(cid, sx, sy, sz, startDir, cx, cy, cz, blk.dir(), steps);
                        }
                        ArcBlockReason reason = negOwner == ConnectivityResult.UNOWNED ? ArcBlockReason.NEG_UNPOWERED
                                : negOwner == ConnectivityResult.SHORT ? ArcBlockReason.NEG_SHORTED
                                : negOwner != cid ? ArcBlockReason.NEG_OTHER_CIRCUIT
                                : blk.dir() != dir.opposite() ? ArcBlockReason.NEG_WRONG_FACING
                                : ArcBlockReason.ZERO_LENGTH_GAP;
                        return ArcRayResult.blocked(cid, sx, sy, sz, startDir, steps, cx, cy, cz, reason);
                    }
                    case PRISM -> {
                        if (bounces >= ArcConstants.MAX_PRISM_BOUNCES) {
                            return ArcRayResult.blocked(cid, sx, sy, sz, startDir, steps, cx, cy, cz, ArcBlockReason.MAX_PRISM_BOUNCES);
                        }
                        ArcPrismKind pk = blk.prismKind();
                        ArcDirection outDir = pk != null ? pk.reflect(dir) : null;
                        if (outDir == null) {
                            return ArcRayResult.blocked(cid, sx, sy, sz, startDir, steps, cx, cy, cz, ArcBlockReason.PRISM_SIDE_BLOCKED);
                        }
                        steps.add(new ArcRayStep(cx, cy, cz, dir, outDir, dir.axis(), ArcRayStep.StepKind.PRISM, pk, false,
                                ArcConstants.RESISTANCE_COLD, 1));
                        dir = outDir;
                        bounces++;
                        continue;
                    }
                    case BALLAST -> {
                        int flatIdx = (cy * board.height + cz) * board.width + cx;
                        byte axisBit = (byte) dir.axis().bit();
                        int vIdx = findVisitedCell(visitedCells, visitedCount, flatIdx);
                        if (vIdx >= 0) {
                            if ((visitedMasks[vIdx] & axisBit) != 0) {
                                return ArcRayResult.blocked(cid, sx, sy, sz, startDir, steps, cx, cy, cz, ArcBlockReason.COAXIAL_SELF_LOOP);
                            }
                            visitedMasks[vIdx] |= axisBit;
                        } else {
                            visitedCells[visitedCount] = flatIdx;
                            visitedMasks[visitedCount] = axisBit;
                            visitedCount++;
                        }
                        steps.add(new ArcRayStep(cx, cy, cz, dir, dir, dir.axis(), ArcRayStep.StepKind.BALLAST, null, false,
                                ArcConstants.RESISTANCE_BALLAST, 1));
                        continue;
                    }
                    case DEFLECTOR -> {
                        int flatIdx = (cy * board.height + cz) * board.width + cx;
                        byte axisBit = (byte) dir.axis().bit();
                        int vIdx = findVisitedCell(visitedCells, visitedCount, flatIdx);
                        if (vIdx >= 0) {
                            if ((visitedMasks[vIdx] & axisBit) != 0) {
                                return ArcRayResult.blocked(cid, sx, sy, sz, startDir, steps, cx, cy, cz, ArcBlockReason.COAXIAL_SELF_LOOP);
                            }
                            visitedMasks[vIdx] |= axisBit;
                        } else {
                            visitedCells[visitedCount] = flatIdx;
                            visitedMasks[visitedCount] = axisBit;
                            visitedCount++;
                        }
                        ArcPrismKind mirror = blk.schedule() == null || blk.schedule().isActive(curTick)
                                ? blk.prismKind() : null;
                        if (mirror != null && ++bounces > ArcConstants.MAX_PRISM_BOUNCES) {
                            return ArcRayResult.blocked(cid, sx, sy, sz, startDir, steps, cx, cy, cz, ArcBlockReason.MAX_PRISM_BOUNCES);
                        }
                        ArcRayStep step = ArcRayStep.deflector(cx, cy, cz, dir, mirror, ionized[cy][cz][cx]);
                        if (step == null) {
                            return ArcRayResult.blocked(cid, sx, sy, sz, startDir, steps, cx, cy, cz, ArcBlockReason.DEFLECTOR_SIDE_BLOCKED);
                        }
                        steps.add(step);
                        dir = step.dirOut();
                        continue;
                    }
                    case BLANK -> {
                        // Fall through to blank/air handling below
                    }
                }
            }

            // Air or Blank
            int flatIdx = (cy * board.height + cz) * board.width + cx;
            byte axisBit = (byte) dir.axis().bit();
            int vIdx = findVisitedCell(visitedCells, visitedCount, flatIdx);
            if (vIdx >= 0) {
                if ((visitedMasks[vIdx] & axisBit) != 0) {
                    return ArcRayResult.blocked(cid, sx, sy, sz, startDir, steps, cx, cy, cz, ArcBlockReason.COAXIAL_SELF_LOOP);
                }
                visitedMasks[vIdx] |= axisBit;
            } else {
                visitedCells[visitedCount] = flatIdx;
                visitedMasks[visitedCount] = axisBit;
                visitedCount++;
            }
            boolean isIon = ionized[cy][cz][cx];
            boolean coldExempt = item != null && item.kind() == ItemKind.BLANK && item.rule().coldGapExempt();
            steps.add(new ArcRayStep(cx, cy, cz, dir, dir, dir.axis(),
                    item != null ? ArcRayStep.StepKind.BLANK : ArcRayStep.StepKind.AIR,
                    null, isIon,
                    isIon ? ArcConstants.RESISTANCE_IONIZED : ArcConstants.RESISTANCE_COLD,
                    (isIon || coldExempt) ? 0 : 1));
        }

        return ArcRayResult.blocked(cid, sx, sy, sz, startDir, steps, cx, cy, cz, ArcBlockReason.MAX_RAY_STEPS);
    }

    public static SimulationResult simulate(Board board, int maxTicks) {
        int L = board.layers, H = board.height, W = board.width;
        int maxAxes = L > 1 ? 3 : 2;
        DynamicItem[][][] items = new DynamicItem[L][H][W];
        for (int y = 0; y < L; y++) {
            for (int z = 0; z < H; z++) {
                for (int x = 0; x < W; x++) {
                    StaticBlock b = board.blocks[y][z][x];
                    if (b != null && b.type() == BlockType.BLANK && b.blankRule() != null) {
                        items[y][z][x] = DynamicItem.blank(b.blankRule());
                    }
                }
            }
        }

        boolean[][][] arcIonized = new boolean[L][H][W];
        ConnectivityResult initConn = solveConnectivity(board, items);
        Map<Integer, CircuitRuntime> runtimes = new LinkedHashMap<>();
        for (CircuitConfig cfg : board.circuits.values()) {
            int bonusE = initConn.matrixCounts().getOrDefault(cfg.id(), 0) * ArcConstants.MATRIX_BONUS_ENERGY;
            runtimes.put(cfg.id(), new CircuitRuntime(cfg, cfg.maxEnergy() + bonusE));
        }

        Map<ArcRecipeRule, Integer> harvested = new HashMap<>();
        List<Frame> frames = new ArrayList<>(maxTicks + 1);
        int totalEnergySpent = 0;
        int peakPower = 0;
        int totalScorched = 0;

        for (int t = 0; t <= maxTicks; t++) {
            Object[][][] pistonHeadGrid = new Object[L][H][W];
            int blockedPistons = 0;

            // Phase 0a: Pistons
            for (int y = 0; y < L; y++) {
                for (int z = 0; z < H; z++) {
                    for (int x = 0; x < W; x++) {
                        StaticBlock blk = board.blocks[y][z][x];
                        if (blk == null || blk.type() != BlockType.PISTON) continue;
                        if (blk.schedule() != null && !blk.schedule().isActive(t)) continue;
                        ArcDirection d = blk.dir();
                        if (d == null) continue;
                        int tx = x + d.dx(), ty = y + d.dy(), tz = z + d.dz();
                        if (!board.inBounds(tx, ty, tz)) continue;
                        StaticBlock targetBlk = board.blocks[ty][tz][tx];
                        boolean occupied = (targetBlk != null && targetBlk.type() != BlockType.BLANK)
                                || items[ty][tz][tx] != null
                                || pistonHeadGrid[ty][tz][tx] != null;
                        if (occupied) {
                            blockedPistons++;
                        } else {
                            pistonHeadGrid[ty][tz][tx] = blk.pistonWallHead() ? Boolean.TRUE : blk.prismKind();
                        }
                    }
                }
            }

            // Phase 0b: Collectors
            for (int y = 0; y < L; y++) {
                for (int z = 0; z < H; z++) {
                    for (int x = 0; x < W; x++) {
                        Collector col = board.collectors[y][z][x];
                        if (col == null || !col.schedule().isActive(t)) continue;
                        DynamicItem it = items[y][z][x];
                        if (it != null && it.kind() == ItemKind.PRODUCT && pistonHeadGrid[y][z][x] == null) {
                            harvested.merge(it.rule(), 1, Integer::sum);
                            items[y][z][x] = null;
                        }
                    }
                }
            }

            // Phase 0c: Feeders
            for (int y = 0; y < L; y++) {
                for (int z = 0; z < H; z++) {
                    for (int x = 0; x < W; x++) {
                        Feeder fdr = board.feeders[y][z][x];
                        if (fdr == null || !fdr.schedule().isActive(t)) continue;
                        StaticBlock blk = board.blocks[y][z][x];
                        boolean isSolid = blk != null && blk.type() != BlockType.BLANK;
                        if (!isSolid && items[y][z][x] == null && pistonHeadGrid[y][z][x] == null) {
                            items[y][z][x] = DynamicItem.blank(fdr.rule());
                        }
                    }
                }
            }

            // Phase 0.5: Conductivity & T3 Ionizing Catalyst aura
            ConnectivityResult conn = solveConnectivity(board, items);
            boolean[][][] effectiveIonized = new boolean[L][H][W];
            for (int y = 0; y < L; y++) {
                for (int z = 0; z < H; z++) {
                    System.arraycopy(arcIonized[y][z], 0, effectiveIonized[y][z], 0, W);
                }
            }
            for (int y = 0; y < L; y++) {
                for (int z = 0; z < H; z++) {
                    for (int x = 0; x < W; x++) {
                        DynamicItem it = items[y][z][x];
                        if (it != null && it.kind() == ItemKind.PRODUCT
                                && it.rule().productBehavior() == ArcProductBehavior.IONIZING_CATALYST) {
                            effectiveIonized[y][z][x] = true;
                            for (ArcDirection d : ArcDirection.VALUES) {
                                int nx = x + d.dx(), ny = y + d.dy(), nz = z + d.dz();
                                if (board.inBounds(nx, ny, nz)) {
                                    effectiveIonized[ny][nz][nx] = true;
                                }
                            }
                        }
                    }
                }
            }

            // Phase 1: Raycast from all powered positive electrodes
            Map<Integer, List<ArcRayResult>> openByCircuit = new HashMap<>();
            Map<Integer, Integer> totalElectrodeByCircuit = new HashMap<>();
            for (int y = 0; y < L; y++) {
                for (int z = 0; z < H; z++) {
                    for (int x = 0; x < W; x++) {
                        StaticBlock blk = board.blocks[y][z][x];
                        if (blk == null || (blk.type() != BlockType.POS && blk.type() != BlockType.PROG_POS)) continue;
                        if (blk.type() == BlockType.PROG_POS && blk.schedule() != null && !blk.schedule().isActive(t)) continue;
                        int cid = conn.owner()[y][z][x];
                        if (cid < 0) continue;
                        CircuitRuntime rt = runtimes.get(cid);
                        if (rt == null || !rt.config.enabled()) continue;
                        totalElectrodeByCircuit.merge(cid, 1, Integer::sum);
                        ArcRayResult res = traceRay3D(board, x, y, z, blk.dir(), cid, items, effectiveIonized, pistonHeadGrid, conn.owner(), t);
                        if (res.valid()) {
                            openByCircuit.computeIfAbsent(cid, k -> new ArrayList<>()).add(res);
                        }
                    }
                }
            }

            // Phase 2: Route & Pay
            @SuppressWarnings("unchecked")
            List<ArcHit>[][][] cellHits = new List[L][H][W];
            boolean[][][] nextArcIonized = new boolean[L][H][W];
            List<ArcRayResult> firedPaths = new ArrayList<>();
            Map<Integer, ArcRouteSelector.SelectionResult> circuitResults = new LinkedHashMap<>();
            int tickPower = 0;

            for (CircuitRuntime rt : runtimes.values()) {
                if (!rt.config.enabled()) continue;
                int cid = rt.config.id();
                int matCount = conn.matrixCounts().getOrDefault(cid, 0);
                int effMaxPower = rt.config.maxPower() + matCount * ArcConstants.MATRIX_BONUS_POWER;
                int effMaxEnergy = rt.config.maxEnergy() + matCount * ArcConstants.MATRIX_BONUS_ENERGY;
                if (rt.energy > effMaxEnergy) {
                    rt.energy = effMaxEnergy;
                }

                List<ArcRayResult> open = openByCircuit.getOrDefault(cid, Collections.emptyList());
                boolean hasAnyElectrode = totalElectrodeByCircuit.getOrDefault(cid, 0) > 0;
                ArcRouteSelector.SelectionResult sel = ArcRouteSelector.selectAndPay(
                        conn.shortedCircuits().contains(cid),
                        rt.config.schedule().isActive(t),
                        hasAnyElectrode,
                        open,
                        rt.active,
                        rt.ignitionTick,
                        t,
                        rt.energy,
                        effMaxPower
                );

                rt.active = sel.nextActive();
                rt.ignitionTick = sel.nextIgnitionTick();
                circuitResults.put(cid, sel);

                if (sel.status() == ArcRouteSelector.CircuitStatus.FIRING) {
                    rt.energy -= sel.totalCost();
                    totalEnergySpent += sel.totalCost();
                    tickPower += sel.totalCost();
                    for (ArcRayResult p : sel.firedPaths()) {
                        firedPaths.add(p);
                        for (ArcRayStep s : p.steps()) {
                            if (s.ionizesAndHits()) {
                                List<ArcHit> list = cellHits[s.y()][s.z()][s.x()];
                                if (list == null) {
                                    list = new ArrayList<>(2);
                                    cellHits[s.y()][s.z()][s.x()] = list;
                                }
                                list.add(new ArcHit(cid, s.axis(), p.length(), sel.age(), sel.surge(), t));
                                nextArcIonized[s.y()][s.z()][s.x()] = true;
                            }
                        }
                    }
                }
            }

            if (tickPower > peakPower) {
                peakPower = tickPower;
            }

            // Phase 3: Evaluate Blanks
            DynamicItem[][][] nextItems = new DynamicItem[L][H][W];
            for (int y = 0; y < L; y++) {
                for (int z = 0; z < H; z++) {
                    for (int x = 0; x < W; x++) {
                        DynamicItem it = items[y][z][x];
                        if (it == null) continue;
                        if (it.kind() != ItemKind.BLANK) {
                            nextItems[y][z][x] = it;
                            continue;
                        }
                        List<ArcHit> hits = cellHits[y][z][x];
                        if (hits == null) hits = Collections.emptyList();
                        ArcTransitionOutcome out = ArcRecipeEvaluator.evaluate(it.rule(), it.blankState(), hits, maxAxes);
                        switch (out.kind()) {
                            case FORMED_PRODUCT -> nextItems[y][z][x] = DynamicItem.product(it.rule(), out.resonantPrismKind());
                            case SCORCHED -> {
                                nextItems[y][z][x] = DynamicItem.scorched(it.rule());
                                totalScorched++;
                            }
                            default -> nextItems[y][z][x] = new DynamicItem(ItemKind.BLANK, it.rule(), out.nextState(), null);
                        }
                    }
                }
            }

            // Phase 4: Atomic writeback & recharge
            items = nextItems;
            arcIonized = nextArcIonized;
            for (CircuitRuntime rt : runtimes.values()) {
                if (!rt.config.enabled()) continue;
                if (rt.config.chargeRate() > 0) {
                    int matCount = conn.matrixCounts().getOrDefault(rt.config.id(), 0);
                    int effMaxEnergy = rt.config.maxEnergy() + matCount * ArcConstants.MATRIX_BONUS_ENERGY;
                    rt.energy = Math.min(effMaxEnergy, rt.energy + rt.config.chargeRate());
                }
            }

            Map<ArcRecipeRule, Integer> onGrid = new HashMap<>();
            DynamicItem[][][] snapshot = new DynamicItem[L][H][W];
            for (int y = 0; y < L; y++) {
                for (int z = 0; z < H; z++) {
                    for (int x = 0; x < W; x++) {
                        DynamicItem it = items[y][z][x];
                        snapshot[y][z][x] = it;
                        if (it != null && it.kind() == ItemKind.PRODUCT) {
                            onGrid.merge(it.rule(), 1, Integer::sum);
                        }
                    }
                }
            }

            frames.add(new Frame(
                    t,
                    snapshot,
                    circuitResults,
                    firedPaths,
                    conn.shortedCircuits(),
                    new HashMap<>(harvested),
                    onGrid,
                    tickPower,
                    totalEnergySpent,
                    peakPower,
                    totalScorched,
                    blockedPistons
            ));
        }

        return new SimulationResult(frames, totalEnergySpent, peakPower, totalScorched, harvested);
    }

    private static int findVisitedCell(int[] visitedCells, int count, int flatIdx) {
        for (int i = 0; i < count; i++) {
            if (visitedCells[i] == flatIdx) {
                return i;
            }
        }
        return -1;
    }

    /**
     * Event-driven, low-allocation steady-state stepper mirroring WorldArcTickManager's
     * cached-topology production execution (no historical Frame retention) for stress & GC benchmarks.
     */
    public static final class SteadyStateStepper {
        private final Board board;
        private final int L, H, W, maxAxes;
        private final DynamicItem[][][] items;
        private boolean[][][] arcIonized;
        private boolean[][][] nextArcIonized;
        private final boolean[][][] effectiveIonized;
        private final Object[][][] pistonHeadGrid;
        private final List<int[]> pistonPositions = new ArrayList<>();
        private final List<int[]> collectorPositions = new ArrayList<>();
        private final List<int[]> feederPositions = new ArrayList<>();
        private final List<int[]> posElectrodePositions = new ArrayList<>();
        private final int[] activeBlankFlat;
        private int activeBlankCount;
        private final boolean[] isTrackedBlank;
        private final int[] catalystFlat;
        private int catalystCount;
        private final boolean[] isTrackedCatalyst;
        private final int[] dirtyIonizedFlat;
        private int dirtyIonizedCount;
        private final int[] nextDirtyIonizedFlat;
        private int nextDirtyIonizedCount;
        private final int[] scratchVisitedCells = new int[ArcConstants.MAX_RAY_STEPS];
        private final byte[] scratchVisitedMasks = new byte[ArcConstants.MAX_RAY_STEPS];
        @SuppressWarnings("unchecked")
        private final List<ArcHit>[] cellHitsFlat;
        private final int[] dirtyHitCells;
        private int dirtyHitCount;
        private final CircuitRuntime[] circuitRuntimes;
        private final int[] circuitIdToSlot;
        private final List<ArcRayResult>[] openBySlot;
        private final int[] totalElectrodesBySlot;
        private ConnectivityResult cachedConn;
        private boolean connectivityDirty = false;
        private long totalHarvested;
        private long totalFiredArcs;
        private long totalEnergySpent;
        private long totalBfsRebuilds;
        private int tick;

        @SuppressWarnings("unchecked")
        public SteadyStateStepper(Board board) {
            this.board = board;
            this.L = board.layers;
            this.H = board.height;
            this.W = board.width;
            this.maxAxes = L > 1 ? 3 : 2;
            int totalCells = L * H * W;
            this.items = new DynamicItem[L][H][W];
            this.arcIonized = new boolean[L][H][W];
            this.nextArcIonized = new boolean[L][H][W];
            this.effectiveIonized = new boolean[L][H][W];
            this.pistonHeadGrid = new Object[L][H][W];
            this.activeBlankFlat = new int[totalCells];
            this.isTrackedBlank = new boolean[totalCells];
            this.catalystFlat = new int[totalCells];
            this.isTrackedCatalyst = new boolean[totalCells];
            this.dirtyIonizedFlat = new int[totalCells];
            this.nextDirtyIonizedFlat = new int[totalCells];
            this.cellHitsFlat = new List[totalCells];
            this.dirtyHitCells = new int[totalCells];

            for (int y = 0; y < L; y++) {
                for (int z = 0; z < H; z++) {
                    for (int x = 0; x < W; x++) {
                        StaticBlock b = board.blocks[y][z][x];
                        if (b != null) {
                            if (b.type() == BlockType.BLANK && b.blankRule() != null) {
                                items[y][z][x] = DynamicItem.blank(b.blankRule());
                                trackBlank((y * H + z) * W + x);
                            } else if (b.type() == BlockType.PISTON) {
                                pistonPositions.add(new int[]{x, y, z});
                            } else if (b.type() == BlockType.POS || b.type() == BlockType.PROG_POS) {
                                posElectrodePositions.add(new int[]{x, y, z});
                            }
                        }
                        if (board.collectors[y][z][x] != null) collectorPositions.add(new int[]{x, y, z});
                        if (board.feeders[y][z][x] != null) feederPositions.add(new int[]{x, y, z});
                    }
                }
            }

            this.cachedConn = solveConnectivity(board, items);
            this.totalBfsRebuilds = 1;
            int maxCid = 0;
            for (CircuitConfig cfg : board.circuits.values()) {
                if (cfg.id() > maxCid) maxCid = cfg.id();
            }
            this.circuitIdToSlot = new int[maxCid + 1];
            Arrays.fill(this.circuitIdToSlot, -1);
            this.circuitRuntimes = new CircuitRuntime[board.circuits.size()];
            this.openBySlot = new List[board.circuits.size()];
            this.totalElectrodesBySlot = new int[board.circuits.size()];
            int slot = 0;
            for (CircuitConfig cfg : board.circuits.values()) {
                int bonusE = cachedConn.matrixCounts().getOrDefault(cfg.id(), 0) * ArcConstants.MATRIX_BONUS_ENERGY;
                this.circuitRuntimes[slot] = new CircuitRuntime(cfg, cfg.maxEnergy() + bonusE);
                this.openBySlot[slot] = new ArrayList<>(8);
                this.circuitIdToSlot[cfg.id()] = slot;
                slot++;
            }
        }

        private void trackBlank(int flat) {
            if (!isTrackedBlank[flat]) {
                isTrackedBlank[flat] = true;
                activeBlankFlat[activeBlankCount++] = flat;
            }
        }

        private void trackCatalyst(int flat) {
            if (!isTrackedCatalyst[flat]) {
                isTrackedCatalyst[flat] = true;
                catalystFlat[catalystCount++] = flat;
            }
        }

        public record StepStats(int firedArcs, int harvestedThisTick, int formedThisTick, int tickPower) {
        }

        public StepStats step() {
            int t = this.tick++;
            // Clear piston heads only where pistons could extend
            for (int i = 0; i < pistonPositions.size(); i++) {
                int[] p = pistonPositions.get(i);
                StaticBlock blk = board.blocks[p[1]][p[2]][p[0]];
                ArcDirection d = blk.dir();
                if (d != null) {
                    int tx = p[0] + d.dx(), ty = p[1] + d.dy(), tz = p[2] + d.dz();
                    if (board.inBounds(tx, ty, tz)) {
                        pistonHeadGrid[ty][tz][tx] = null;
                    }
                }
            }

            // Phase 0a: Pistons
            for (int i = 0; i < pistonPositions.size(); i++) {
                int[] p = pistonPositions.get(i);
                StaticBlock blk = board.blocks[p[1]][p[2]][p[0]];
                if (blk.schedule() != null && !blk.schedule().isActive(t)) continue;
                ArcDirection d = blk.dir();
                if (d == null) continue;
                int tx = p[0] + d.dx(), ty = p[1] + d.dy(), tz = p[2] + d.dz();
                if (!board.inBounds(tx, ty, tz)) continue;
                StaticBlock targetBlk = board.blocks[ty][tz][tx];
                boolean occupied = (targetBlk != null && targetBlk.type() != BlockType.BLANK)
                        || items[ty][tz][tx] != null
                        || pistonHeadGrid[ty][tz][tx] != null;
                if (!occupied) {
                    pistonHeadGrid[ty][tz][tx] = blk.pistonWallHead() ? Boolean.TRUE : blk.prismKind();
                }
            }

            // Phase 0b: Collectors
            int harvestedNow = 0;
            for (int i = 0; i < collectorPositions.size(); i++) {
                int[] p = collectorPositions.get(i);
                Collector col = board.collectors[p[1]][p[2]][p[0]];
                if (!col.schedule().isActive(t)) continue;
                DynamicItem it = items[p[1]][p[2]][p[0]];
                if (it != null && it.kind() == ItemKind.PRODUCT && pistonHeadGrid[p[1]][p[2]][p[0]] == null) {
                    if (it.rule().productBehavior() == ArcProductBehavior.CONDUCTOR_BRIDGE) {
                        connectivityDirty = true;
                    }
                    items[p[1]][p[2]][p[0]] = null;
                    harvestedNow++;
                    totalHarvested++;
                }
            }

            // Phase 0c: Feeders
            for (int i = 0; i < feederPositions.size(); i++) {
                int[] p = feederPositions.get(i);
                Feeder fdr = board.feeders[p[1]][p[2]][p[0]];
                if (!fdr.schedule().isActive(t)) continue;
                StaticBlock blk = board.blocks[p[1]][p[2]][p[0]];
                boolean isSolid = blk != null && blk.type() != BlockType.BLANK;
                if (!isSolid && items[p[1]][p[2]][p[0]] == null && pistonHeadGrid[p[1]][p[2]][p[0]] == null) {
                    items[p[1]][p[2]][p[0]] = DynamicItem.blank(fdr.rule());
                    trackBlank((p[1] * H + p[2]) * W + p[0]);
                }
            }

            // Phase 0.5: Event-driven topology cache + sparse ionization field
            if (connectivityDirty) {
                cachedConn = solveConnectivity(board, items);
                connectivityDirty = false;
                totalBfsRebuilds++;
            }
            for (int i = 0; i < dirtyIonizedCount; i++) {
                int flat = dirtyIonizedFlat[i];
                int x = flat % W;
                int rem = flat / W;
                int z = rem % H;
                int y = rem / H;
                effectiveIonized[y][z][x] = arcIonized[y][z][x];
            }
            // Apply live catalyst aura and prune harvested catalysts
            int writeCat = 0;
            for (int i = 0; i < catalystCount; i++) {
                int flat = catalystFlat[i];
                int x = flat % W;
                int rem = flat / W;
                int z = rem % H;
                int y = rem / H;
                DynamicItem it = items[y][z][x];
                if (it != null && it.kind() == ItemKind.PRODUCT
                        && it.rule().productBehavior() == ArcProductBehavior.IONIZING_CATALYST) {
                    catalystFlat[writeCat++] = flat;
                    effectiveIonized[y][z][x] = true;
                    for (ArcDirection d : ArcDirection.VALUES) {
                        int nx = x + d.dx(), ny = y + d.dy(), nz = z + d.dz();
                        if (board.inBounds(nx, ny, nz)) {
                            effectiveIonized[ny][nz][nx] = true;
                        }
                    }
                } else {
                    isTrackedCatalyst[flat] = false;
                    effectiveIonized[y][z][x] = arcIonized[y][z][x];
                    for (ArcDirection d : ArcDirection.VALUES) {
                        int nx = x + d.dx(), ny = y + d.dy(), nz = z + d.dz();
                        if (board.inBounds(nx, ny, nz)) {
                            effectiveIonized[ny][nz][nx] = arcIonized[ny][nz][nx];
                        }
                    }
                }
            }
            catalystCount = writeCat;

            // Phase 1: Raycast from cached electrode coordinates
            for (int s = 0; s < circuitRuntimes.length; s++) {
                openBySlot[s].clear();
                totalElectrodesBySlot[s] = 0;
            }
            int[][][] ownerGrid = cachedConn.owner();
            for (int i = 0, n = posElectrodePositions.size(); i < n; i++) {
                int[] p = posElectrodePositions.get(i);
                int x = p[0], y = p[1], z = p[2];
                StaticBlock blk = board.blocks[y][z][x];
                if (blk.type() == BlockType.PROG_POS && blk.schedule() != null && !blk.schedule().isActive(t)) continue;
                int cid = ownerGrid[y][z][x];
                if (cid < 0 || cid >= circuitIdToSlot.length) continue;
                int slot = circuitIdToSlot[cid];
                if (slot < 0) continue;
                CircuitRuntime rt = circuitRuntimes[slot];
                if (!rt.config.enabled()) continue;
                totalElectrodesBySlot[slot]++;
                ArcRayResult res = traceRay3D(board, x, y, z, blk.dir(), cid, items, effectiveIonized,
                        pistonHeadGrid, ownerGrid, t, scratchVisitedCells, scratchVisitedMasks);
                if (res.valid()) {
                    openBySlot[slot].add(res);
                }
            }

            // Phase 2: Route & Pay
            int firedNow = 0;
            int tickPower = 0;
            nextDirtyIonizedCount = 0;
            for (int slot = 0; slot < circuitRuntimes.length; slot++) {
                CircuitRuntime rt = circuitRuntimes[slot];
                if (!rt.config.enabled()) continue;
                int cid = rt.config.id();
                int matCount = cachedConn.matrixCounts().getOrDefault(cid, 0);
                int effMaxEnergy = rt.config.maxEnergy() + matCount * ArcConstants.MATRIX_BONUS_ENERGY;
                int effMaxPower = rt.config.maxPower() + matCount * ArcConstants.MATRIX_BONUS_POWER;
                if (rt.energy > effMaxEnergy) rt.energy = effMaxEnergy;

                ArcRouteSelector.SelectionResult sel = ArcRouteSelector.selectAndPay(
                        cachedConn.shortedCircuits().contains(cid),
                        rt.config.schedule().isActive(t),
                        totalElectrodesBySlot[slot] > 0,
                        openBySlot[slot],
                        rt.active,
                        rt.ignitionTick,
                        t,
                        rt.energy,
                        effMaxPower
                );
                rt.active = sel.nextActive();
                rt.ignitionTick = sel.nextIgnitionTick();
                if (sel.status() == ArcRouteSelector.CircuitStatus.FIRING) {
                    rt.energy -= sel.totalCost();
                    totalEnergySpent += sel.totalCost();
                    tickPower += sel.totalCost();
                    List<ArcRayResult> fired = sel.firedPaths();
                    for (int fi = 0, fn = fired.size(); fi < fn; fi++) {
                        ArcRayResult p = fired.get(fi);
                        firedNow++;
                        totalFiredArcs++;
                        List<ArcRayStep> steps = p.steps();
                        for (int si = 0, sn = steps.size(); si < sn; si++) {
                            ArcRayStep s = steps.get(si);
                            if (s.ionizesAndHits()) {
                                int flatKey = (s.y() * H + s.z()) * W + s.x();
                                List<ArcHit> list = cellHitsFlat[flatKey];
                                if (list == null) {
                                    list = new ArrayList<>(2);
                                    cellHitsFlat[flatKey] = list;
                                }
                                if (list.isEmpty()) {
                                    dirtyHitCells[dirtyHitCount++] = flatKey;
                                }
                                list.add(new ArcHit(cid, s.axis(), p.length(), sel.age(), sel.surge(), t));
                                if (!nextArcIonized[s.y()][s.z()][s.x()]) {
                                    nextArcIonized[s.y()][s.z()][s.x()] = true;
                                    nextDirtyIonizedFlat[nextDirtyIonizedCount++] = flatKey;
                                }
                            }
                        }
                    }
                }
            }

            // Phase 3 & 4: Evaluate ONLY tracked blank cells (O(activeBlanks), zero world scan)
            int formedNow = 0;
            int writeBlank = 0;
            for (int i = 0; i < activeBlankCount; i++) {
                int flatKey = activeBlankFlat[i];
                int x = flatKey % W;
                int rem = flatKey / W;
                int z = rem % H;
                int y = rem / H;
                DynamicItem it = items[y][z][x];
                if (it == null || it.kind() != ItemKind.BLANK) {
                    isTrackedBlank[flatKey] = false;
                    continue;
                }
                List<ArcHit> hits = cellHitsFlat[flatKey];
                if (hits == null) hits = Collections.emptyList();
                ArcTransitionOutcome out = ArcRecipeEvaluator.evaluate(it.rule(), it.blankState(), hits, maxAxes);
                switch (out.kind()) {
                    case FORMED_PRODUCT -> {
                        items[y][z][x] = DynamicItem.product(it.rule(), out.resonantPrismKind());
                        isTrackedBlank[flatKey] = false;
                        if (it.rule().productBehavior() == ArcProductBehavior.CONDUCTOR_BRIDGE) {
                            connectivityDirty = true;
                        } else if (it.rule().productBehavior() == ArcProductBehavior.IONIZING_CATALYST) {
                            trackCatalyst(flatKey);
                        }
                        formedNow++;
                    }
                    case SCORCHED -> {
                        items[y][z][x] = DynamicItem.scorched(it.rule());
                        isTrackedBlank[flatKey] = false;
                    }
                    default -> {
                        activeBlankFlat[writeBlank++] = flatKey;
                        if (!out.nextState().equals(it.blankState())) {
                            items[y][z][x] = new DynamicItem(ItemKind.BLANK, it.rule(), out.nextState(), null);
                        }
                    }
                }
            }
            activeBlankCount = writeBlank;

            // Clear dirty hit lists without reallocating
            for (int i = 0; i < dirtyHitCount; i++) {
                cellHitsFlat[dirtyHitCells[i]].clear();
            }
            dirtyHitCount = 0;

            // Clear previous arcIonized & effectiveIonized sparsely, then swap buffers
            for (int i = 0; i < dirtyIonizedCount; i++) {
                int flat = dirtyIonizedFlat[i];
                int x = flat % W;
                int rem = flat / W;
                int z = rem % H;
                int y = rem / H;
                arcIonized[y][z][x] = false;
                effectiveIonized[y][z][x] = false;
            }
            boolean[][][] tmpIon = arcIonized;
            arcIonized = nextArcIonized;
            nextArcIonized = tmpIon;
            System.arraycopy(nextDirtyIonizedFlat, 0, dirtyIonizedFlat, 0, nextDirtyIonizedCount);
            dirtyIonizedCount = nextDirtyIonizedCount;

            // Recharge
            for (int slot = 0; slot < circuitRuntimes.length; slot++) {
                CircuitRuntime rt = circuitRuntimes[slot];
                if (!rt.config.enabled() || rt.config.chargeRate() <= 0) continue;
                int matCount = cachedConn.matrixCounts().getOrDefault(rt.config.id(), 0);
                int effMaxEnergy = rt.config.maxEnergy() + matCount * ArcConstants.MATRIX_BONUS_ENERGY;
                rt.energy = Math.min(effMaxEnergy, rt.energy + rt.config.chargeRate());
            }

            return new StepStats(firedNow, harvestedNow, formedNow, tickPower);
        }

        public long totalHarvested() {
            return totalHarvested;
        }

        public long totalFiredArcs() {
            return totalFiredArcs;
        }

        public long totalEnergySpent() {
            return totalEnergySpent;
        }

        public long totalBfsRebuilds() {
            return totalBfsRebuilds;
        }
    }
}
