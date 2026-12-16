package com.moakiee.ae2lt.logic.provider;

import java.util.ArrayList;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;

/** Runtime scheduling owner for the provider's adjacent physical targets. */
final class ProviderNormalDispatch {
    private static final Direction[] DIRECTIONS = Direction.values();
    private final ProviderTarget[] targetsByDir = new ProviderTarget[DIRECTIONS.length];
    private int cursor;

    ProviderTarget target(
            ServerLevel level,
            BlockPos providerPos,
            Direction pushDirection) {
        int dirIdx = pushDirection.ordinal();
        int tx = providerPos.getX() + pushDirection.getStepX();
        int ty = providerPos.getY() + pushDirection.getStepY();
        int tz = providerPos.getZ() + pushDirection.getStepZ();
        var targetFace = pushDirection.getOpposite();
        var current = targetsByDir[dirIdx];
        if (current != null
                && current.dimension() == level.dimension()
                && current.boundFace() == targetFace) {
            var pos = current.pos();
            if (pos.getX() == tx && pos.getY() == ty && pos.getZ() == tz) {
                return current;
            }
        }
        var created = new ProviderTarget(
                level.dimension(), new BlockPos(tx, ty, tz), targetFace);
        targetsByDir[dirIdx] = created;
        return created;
    }

    void restore(Direction pushDirection, ProviderTarget target) {
        targetsByDir[pushDirection.ordinal()] = target;
    }

    Map<Direction, ProviderTarget> targets() {
        var result = new EnumMap<Direction, ProviderTarget>(Direction.class);
        for (int i = 0; i < DIRECTIONS.length; i++) {
            if (targetsByDir[i] != null) {
                result.put(DIRECTIONS[i], targetsByDir[i]);
            }
        }
        return Map.copyOf(result);
    }

    List<Direction> dispatchOrder(List<Direction> directions) {
        int size = directions.size();
        if (size == 0) {
            return List.of();
        }
        if (size == 1) {
            cursor = 0;
            return directions;
        }
        int start = Math.floorMod(cursor, size);
        var ordered = new ArrayList<Direction>(size);
        for (int i = 0; i < size; i++) {
            ordered.add(directions.get((start + i) % size));
        }
        cursor = (cursor + 1) % size;
        return ordered;
    }

    long dispatchBatch(
            java.util.Collection<ProviderTarget> currentTargets,
            long maxCopies,
            BatchAttempt attempt) {
        return dispatchBatch(currentTargets, maxCopies, attempt, null);
    }

    long dispatchBatch(
            java.util.Collection<ProviderTarget> currentTargets,
            long maxCopies,
            BatchAttempt attempt,
            Predicate<ProviderTarget> orderedFallback) {
        int targetsRemaining = currentTargets.size();
        if (targetsRemaining == 0 || maxCopies <= 0L) {
            return maxCopies;
        }
        long remaining = maxCopies;
        for (var target : currentTargets) {
            if (remaining <= 0L) {
                break;
            }
            long share = ceilingDivide(remaining, targetsRemaining--);
            var result = attempt.push(target, share);
            if (result.ownedCopies > 0L) {
                remaining -= Math.min(remaining, result.ownedCopies);
            }
            if (result.stop || result.globalAbort) {
                return remaining;
            }
        }
        // Prefer a target that can take all inputs. Only start a sequential
        // transfer if every normal attempt rejected this job.
        if (remaining == maxCopies && orderedFallback != null) {
            for (var target : currentTargets) {
                if (orderedFallback.test(target)) return remaining - 1;
            }
        }
        return remaining;
    }

    void patternsChanged() {
        for (var target : targetsByDir) {
            if (target != null) {
                target.clearBatchHistory();
            }
        }
    }

    void clearRuntimeState() {
        for (var target : targetsByDir) {
            if (target != null) {
                target.clearRuntimeState();
            }
        }
        patternsChanged();
    }

    void clear() {
        clearRuntimeState();
        java.util.Arrays.fill(targetsByDir, null);
        cursor = 0;
    }

    private static long ceilingDivide(long amount, int divisor) {
        return amount <= 0L || divisor <= 0
                ? 0L
                : 1L + (amount - 1L) / divisor;
    }

    @FunctionalInterface
    interface BatchAttempt {
        BatchAttemptResult push(ProviderTarget target, long maxCopies);
    }

    record BatchAttemptResult(
            long ownedCopies, boolean globalAbort, boolean stop) {
    }
}
