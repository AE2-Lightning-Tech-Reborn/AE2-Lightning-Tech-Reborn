package com.moakiee.ae2lt.crafting.report;

import java.util.ArrayList;
import java.util.List;

import org.jetbrains.annotations.Nullable;

import net.minecraft.world.level.Level;

import appeng.api.crafting.IPatternDetails;
import appeng.api.crafting.PatternDetailsHelper;
import appeng.api.networking.IGrid;
import appeng.api.networking.crafting.ICraftingPlan;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.GenericStack;

import com.moakiee.ae2lt.logic.tianshu.loop.ClosedLoopDiscoveryService;
import com.moakiee.ae2lt.logic.tianshu.loop.ClosedLoopMemberPattern;
import com.moakiee.thunderbolt.core.crafting.loop.ClosedLoopPatternDetails;

/**
 * Explains missing report entries that Thunderbolt cannot plan because their recipes only form
 * a growing loop (for example a smithing template duplication). Such loops are executable once
 * encoded as a closed-loop pattern, which is exactly what the terminal's auto-fill would find.
 */
public final class UnencodedLoopDiagnostics {
    private UnencodedLoopDiagnostics() {
    }

    /** Runs on the server thread after planning; bounded by the discovery service's own limits. */
    public static UnencodedLoopSync diagnose(@Nullable IGrid grid, Level level, @Nullable ICraftingPlan plan) {
        if (grid == null || level == null || plan == null || plan.missingItems().isEmpty()) {
            return UnencodedLoopSync.none();
        }
        var crafting = grid.getCraftingService();
        var entries = new ArrayList<UnencodedLoopSync.Entry>();
        for (var missing : plan.missingItems()) {
            if (entries.size() >= UnencodedLoopSync.MAX_ENTRIES) break;
            AEKey key = missing.getKey();
            if (missing.getLongValue() <= 0 || !hasOnlyOrdinaryPatterns(crafting.getCraftingFor(key))) continue;
            var candidates = ClosedLoopDiscoveryService.discover(crafting, level, key);
            if (candidates.isEmpty()) continue;
            var loops = new ArrayList<UnencodedLoopSync.Loop>();
            for (var candidate : candidates) {
                if (loops.size() >= UnencodedLoopSync.MAX_LOOPS) break;
                var payload = candidate.payload();
                var members = describeMembers(payload.memberPatterns(), level);
                // Stop rather than skip, so a synced loop's index is still its discovery index.
                if (members.isEmpty()) break;
                loops.add(new UnencodedLoopSync.Loop(limit(payload.seeds()),
                        limit(payload.externalInputs()), limit(payload.netOutputs()), members));
            }
            if (!loops.isEmpty()) entries.add(new UnencodedLoopSync.Entry(key, candidates.size(), loops));
        }
        return entries.isEmpty() ? UnencodedLoopSync.none() : new UnencodedLoopSync(entries);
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
            var stack = member.pattern().toItemStack(level.registryAccess());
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
                    limit(inputs), limit(details.getOutputs())));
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
