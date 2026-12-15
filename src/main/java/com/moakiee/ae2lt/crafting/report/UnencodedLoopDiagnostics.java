package com.moakiee.ae2lt.crafting.report;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;

import org.jetbrains.annotations.Nullable;

import net.minecraft.world.level.Level;

import appeng.api.crafting.IPatternDetails;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.networking.IGrid;
import appeng.api.networking.crafting.ICraftingPlan;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;

import com.moakiee.ae2lt.blockentity.TianshuSupercomputerPortBlockEntity;
import com.moakiee.ae2lt.logic.tianshu.loop.Ae2ClosedLoopPatternDetails;
import com.moakiee.ae2lt.logic.tianshu.loop.ClosedLoopDiscoveryService;
import com.moakiee.ae2lt.logic.tianshu.loop.ClosedLoopMemberPattern;
import com.moakiee.ae2lt.logic.tianshu.loop.ClosedLoopPatternPayload;
import com.moakiee.ae2lt.logic.tianshu.terminal.TianshuTerminalHost;
import com.moakiee.thunderbolt.ae2.crafting.ExactPlanReports;
import com.moakiee.thunderbolt.core.crafting.loop.ClosedLoopPatternDetails;

/**
 * Explains missing report entries that Thunderbolt cannot plan because their recipes only form
 * a growing loop (for example a smithing template duplication). Such loops are executable once
 * encoded as a closed-loop pattern, which is exactly what the terminal's auto-fill would find.
 */
public final class UnencodedLoopDiagnostics {
    private static final AtomicLong NEXT_REVISION = new AtomicLong();

    public record Diagnosis(UnencodedLoopSync sync, Map<AEKey, List<ClosedLoopPatternPayload>> candidates) {
        public static final Diagnosis EMPTY = new Diagnosis(UnencodedLoopSync.none(), Map.of());

        public @Nullable ClosedLoopPatternPayload resolve(AEKey key, long revision, int index) {
            var entry = sync.find(key);
            if (entry == null || entry.revision() != revision || index < 0 || index >= entry.loops().size()) {
                return null;
            }
            return candidates.get(key).get(index);
        }
    }

    private UnencodedLoopDiagnostics() {
    }

    /** Runs on the server thread after planning; bounded by the discovery service's own limits. */
    public static Diagnosis diagnose(@Nullable IGrid grid, Level level, @Nullable ICraftingPlan plan) {
        if (grid == null || level == null || plan == null || plan.missingItems().isEmpty()) {
            return Diagnosis.EMPTY;
        }
        var crafting = grid.getCraftingService();
        // Virtual patterns are absent from the grid's ordinary recipe index.
        var automatic = new LinkedHashSet<AEKey>();
        for (var pattern : ExactPlanReports.patterns(plan)) {
            if (pattern instanceof Ae2ClosedLoopPatternDetails loop && loop.automatic()) {
                automatic.addAll(loop.reusableSeedCycleKeys());
                for (var output : loop.getOutputs()) automatic.add(output.what());
            }
        }
        var entries = new ArrayList<UnencodedLoopSync.Entry>();
        var cached = new LinkedHashMap<AEKey, List<ClosedLoopPatternPayload>>();
        for (var missing : plan.missingItems()) {
            if (entries.size() >= UnencodedLoopSync.MAX_ENTRIES) break;
            AEKey key = missing.getKey();
            if (missing.getLongValue() <= 0 || automatic.contains(key)
                    || !hasOnlyOrdinaryPatterns(crafting.getCraftingFor(key))) continue;
            var candidates = ClosedLoopDiscoveryService.discover(crafting, level, key);
            if (candidates.isEmpty()) continue;
            var loops = new ArrayList<UnencodedLoopSync.Loop>(candidates.size());
            for (var candidate : candidates) {
                var payload = candidate.payload();
                var members = describeMembers(payload.memberPatterns(), level);
                // Stop rather than skip, so a synced loop's index is still its discovery index.
                if (members.isEmpty()) break;
                loops.add(new UnencodedLoopSync.Loop(limit(payload.seeds()),
                        limit(payload.externalInputs()), limit(payload.netOutputs()), members));
            }
            if (!loops.isEmpty()) {
                entries.add(new UnencodedLoopSync.Entry(key, NEXT_REVISION.incrementAndGet(), loops));
                cached.put(key, candidates.stream().limit(loops.size()).map(candidate -> candidate.payload()).toList());
            }
        }
        if (entries.isEmpty()) return Diagnosis.EMPTY;

        var snapshot = diagnoseSeedStocks(grid, entries);
        return new Diagnosis(new UnencodedLoopSync(entries, snapshot.tianshuTargets(), snapshot.seedStocks()),
                Map.copyOf(cached));
    }

    private record SeedSnapshot(
            List<UnencodedLoopSync.TianshuTarget> tianshuTargets,
            List<UnencodedLoopSync.SeedStock> seedStocks) {
    }

    private static SeedSnapshot diagnoseSeedStocks(IGrid grid, List<UnencodedLoopSync.Entry> entries) {
        var ports = TianshuTerminalHost.availableTianshu(grid);
        int portCount = Math.min(ports.size(), UnencodedLoopSync.MAX_TIANSHU);
        int uploadTargetIndex = -1;
        for (int i = 0; i < portCount; i++) {
            if (canEncodeClosedLoop(ports.get(i))) {
                uploadTargetIndex = i;
                break;
            }
        }
        var tianshuTargets = new ArrayList<UnencodedLoopSync.TianshuTarget>(portCount);
        var seedSnapshots = new ArrayList<@Nullable KeyCounter>(portCount);
        for (int i = 0; i < portCount; i++) {
            var port = ports.get(i);
            boolean formed = port.isFormed();
            var profile = port.getFunctionProfile();
            boolean supportsSeeds = formed && profile.supportsClosedLoopSeeds();
            var controller = port.getController();
            var pos = controller != null ? controller.getBlockPos() : port.getBlockPos();
            var dim = port.getLevel() != null ? port.getLevel().dimension().location().toString() : "";
            tianshuTargets.add(new UnencodedLoopSync.TianshuTarget(pos, dim, supportsSeeds, i == uploadTargetIndex));
            seedSnapshots.add(supportsSeeds && controller != null ? controller.reusableSeedSnapshot() : null);
        }

        var seedKeys = new LinkedHashSet<AEKey>();
        var seedBases = new LinkedHashSet<AEKey>();
        for (var entry : entries) {
            for (var loop : entry.loops()) {
                for (var seed : loop.seeds()) {
                    if (seedKeys.size() >= UnencodedLoopSync.MAX_SEED_STOCKS) break;
                    seedKeys.add(seed.what());
                    seedBases.add(seed.what().dropSecondary());
                }
                for (var external : loop.externalInputs()) {
                    if (seedKeys.size() >= UnencodedLoopSync.MAX_SEED_STOCKS) break;
                    seedKeys.add(external.what());
                }
            }
        }

        var networkInventory = grid.getStorageService().getCachedInventory();
        var variantsByBase = new LinkedHashMap<AEKey, Set<AEKey>>();
        collectMatchingVariants(networkInventory, seedBases, variantsByBase);
        for (var snap : seedSnapshots) {
            if (snap != null) collectMatchingVariants(snap, seedBases, variantsByBase);
        }

        var stocks = new ArrayList<UnencodedLoopSync.SeedStock>(seedKeys.size());
        for (var seedKey : seedKeys) {
            long networkAmount = Math.max(0L, networkInventory.get(seedKey));
            var tianshuStored = collectTianshuAmounts(seedSnapshots, seedKey);
            var variants = new ArrayList<UnencodedLoopSync.VariantStock>();
            for (var variantKey : variantsByBase.getOrDefault(seedKey.dropSecondary(), Set.of())) {
                if (variants.size() >= UnencodedLoopSync.MAX_VARIANTS) break;
                if (variantKey.equals(seedKey)) continue;
                long vNetwork = Math.max(0L, networkInventory.get(variantKey));
                var vTianshu = collectTianshuAmounts(seedSnapshots, variantKey);
                if (vNetwork > 0L || hasPositive(vTianshu)) {
                    variants.add(new UnencodedLoopSync.VariantStock(variantKey, vNetwork, vTianshu));
                }
            }
            stocks.add(new UnencodedLoopSync.SeedStock(seedKey, networkAmount, tianshuStored, variants));
        }
        return new SeedSnapshot(tianshuTargets, stocks);
    }

    private static boolean canEncodeClosedLoop(TianshuSupercomputerPortBlockEntity port) {
        if (!port.isFormed()) return false;
        var profile = port.getFunctionProfile();
        return profile.closedLoopPatternCapacity() > 0 && profile.supportsClosedLoopSeeds();
    }

    private static void collectMatchingVariants(
            KeyCounter counter, Set<AEKey> seedBases, Map<AEKey, Set<AEKey>> variantsByBase) {
        for (var entry : counter) {
            if (entry.getLongValue() <= 0L) continue;
            var key = entry.getKey();
            var base = key.dropSecondary();
            if (seedBases.contains(base)) {
                variantsByBase.computeIfAbsent(base, ignored -> new LinkedHashSet<>()).add(key);
            }
        }
    }

    private static List<Long> collectTianshuAmounts(List<@Nullable KeyCounter> snapshots, AEKey key) {
        var result = new ArrayList<Long>(snapshots.size());
        for (var snap : snapshots) {
            result.add(snap == null ? 0L : Math.max(0L, snap.get(key)));
        }
        return result;
    }

    private static boolean hasPositive(List<Long> values) {
        for (long value : values) {
            if (value > 0L) return true;
        }
        return false;
    }

    /** An existing closed-loop pattern means the shortage is seeds or inputs, not encoding. */
    private static boolean hasOnlyOrdinaryPatterns(Iterable<IPatternDetails> patterns) {
        boolean any = false;
        for (var pattern : patterns) {
            if (pattern instanceof ClosedLoopPatternDetails) return false;
            any = true;
        }
        return any;
    }

    private static List<UnencodedLoopSync.Member> describeMembers(
            List<ClosedLoopMemberPattern> members, Level level) {
        var result = new ArrayList<UnencodedLoopSync.Member>(members.size());
        for (var member : members) {
            if (result.size() >= UnencodedLoopSync.MAX_MEMBERS) break;
            var stack = member.pattern().toItemStack();
            var definition = AEItemKey.of(stack);
            var details = definition == null ? null : PatternDetailsHelper.decodePattern(definition, level);
            if (details == null) continue;
            var inputs = new ArrayList<GenericStack>();
            for (var input : details.getInputs()) {
                var possible = input.getPossibleInputs();
                if (possible.length == 0 || possible[0] == null) continue;
                inputs.add(new GenericStack(possible[0].what(), possible[0].amount() * input.getMultiplier()));
            }
            result.add(new UnencodedLoopSync.Member(member.copiesPerCycle(),
                    limit(inputs), limit(java.util.Arrays.asList(details.getOutputs()))));
        }
        return result;
    }

    private static List<GenericStack> limit(List<GenericStack> stacks) {
        var result = new ArrayList<GenericStack>(Math.min(stacks.size(), UnencodedLoopSync.MAX_STACKS));
        for (var stack : stacks) {
            if (result.size() >= UnencodedLoopSync.MAX_STACKS) break;
            if (stack != null) result.add(stack);
        }
        return result;
    }
}
