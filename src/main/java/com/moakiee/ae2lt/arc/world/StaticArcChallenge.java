package com.moakiee.ae2lt.arc.world;

import com.moakiee.ae2lt.arc.ArcRegistration;
import com.moakiee.ae2lt.arc.block.ArcElectrodeBlock;
import com.moakiee.ae2lt.arc.block.ArcTopologyBlock;
import com.moakiee.ae2lt.arc.blockentity.ArcDischargerBlockEntity;
import com.moakiee.ae2lt.arc.engine.ArcBlockReason;
import com.moakiee.ae2lt.arc.engine.ArcHit;
import com.moakiee.ae2lt.arc.engine.ArcRayResult;
import com.moakiee.ae2lt.arc.engine.ArcRouteSelector;
import com.moakiee.ae2lt.arc.engine.ArcTransitionOutcome;
import com.moakiee.ae2lt.logic.advancement.ProgressionAdvancementService;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jetbrains.annotations.Nullable;

import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

/** Tracks the circuits that supplied a path, afterglow or material transition during this cold start. */
final class StaticArcChallenge {
    record Failure(long tick, String reason, long position) {}

    private static final class Participant {
        final long start;
        final long source;
        final @Nullable UUID owner;
        @Nullable Failure failure;

        Participant(long start, long source, @Nullable UUID owner) {
            this.start = start;
            this.source = source;
            this.owner = owner;
        }

        void fail(long tick, String reason, long pos) {
            if (failure == null) failure = new Failure(tick, reason, pos);
        }
    }

    // Share participant records so a later intervention on a cooperating circuit stays visible.
    static final class History {
        private final Set<Participant> participants = new HashSet<>();
        private final Set<UUID> operators = new HashSet<>();
        private long start = Long.MAX_VALUE;
        private @Nullable Failure failure;

        void include(@Nullable History other) {
            if (other == null || other == this) return;
            start = Math.min(start, other.start);
            participants.addAll(other.participants);
            remember(other.failure);
        }

        void remember(@Nullable Failure cause) {
            if (cause != null && (failure == null || cause.tick < failure.tick)) failure = cause;
        }

        @Nullable Failure firstFailure() {
            for (Participant part : participants) {
                remember(part.failure);
                if (part.start != start) remember(new Failure(part.start, "timing", part.source));
            }
            return failure;
        }

        int elapsed(long tick) {
            return (int) Math.max(0, tick - start);
        }

        void award(ServerLevel level) {
            if (participants.isEmpty() || firstFailure() != null) return;
            for (UUID id : operators) {
                var player = level.getPlayerByUUID(id) instanceof ServerPlayer local
                        ? local : level.getServer().getPlayerList().getPlayer(id);
                if (player != null) ProgressionAdvancementService.awardStaticArc(player);
            }
        }
    }

    private static final class Run {
        final Participant self;
        final History history = new History();
        History lastGlow;
        final LongOpenHashSet path = new LongOpenHashSet();
        final ArcDischargerBlockEntity.RedstoneMode mode;
        LongOpenHashSet nodes;
        boolean firing;

        Run(ArcDischargerBlockEntity be, long tick, LongOpenHashSet nodes) {
            self = new Participant(tick, be.getBlockPos().asLong(), be.getPlacedBy());
            history.start = tick;
            history.participants.add(self);
            mode = be.getRedstoneMode();
            this.nodes = nodes;
        }
    }

    private record Product(long tick, History history, boolean catalyst) {}

    private final Long2ObjectOpenHashMap<Run> runs = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectOpenHashMap<Block> watchedBlocks = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectOpenHashMap<History> blanks = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectOpenHashMap<Product> products = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectOpenHashMap<History> glow = new Long2ObjectOpenHashMap<>();
    private final Long2ObjectOpenHashMap<History> catalysts = new Long2ObjectOpenHashMap<>();
    private boolean pruneWatches;
    private long tick;
    private long writing = Long.MIN_VALUE;

    @Nullable History target(long pos) {
        return blanks.get(pos);
    }

    @Nullable History preview(long pos) {
        History current = blanks.get(pos);
        if (current != null) return current;
        // The starter may be the only path paid before the first preheat hit.
        History candidate = null;
        for (Run run : runs.values()) {
            if (!run.firing || !run.path.contains(pos)) continue;
            if (candidate == null) candidate = new History();
            candidate.include(run.history);
        }
        return candidate;
    }

    void controlChanged(long pos) {
        Run run = runs.get(pos);
        if (run != null) run.self.fail(tick + 1, "timing", pos);
    }

    void blockReplaced(long pos) {
        // Piston movement can replace and restore a watched gap before any neighbor notification.
        if (watchedBlocks.containsKey(pos)) changed(pos);
    }

    void neighborUpdate(long pos, BlockState state) {
        // Ignore notifications from unchanged blocks and visual/redstone state updates.
        Block watched = watchedBlocks.get(pos);
        if (watched != null && !state.is(watched)) changed(pos);
    }

    void topologyChanged(BlockPos pos, BlockState state) {
        if (writing == pos.asLong()) return;
        changed(pos.asLong());
        boolean matrix = state.is(ArcRegistration.INSTANT_DISCHARGE_MATRIX.get());
        boolean breakdown = state.is(ArcRegistration.BREAKDOWN_ARC_ELECTRODE.get());
        if (!matrix && !(state.getBlock() instanceof ArcElectrodeBlock)
                && !state.is(ArcRegistration.ARC_CONDUCTOR.get()) && !state.is(ArcRegistration.IONIZED_ALLOY_BLOCK.get())
                && !state.is(ArcRegistration.ARC_DISCHARGER.get())) return;
        String reason = matrix ? "matrix" : breakdown ? "breakdown" : "edited";
        // Record a connection even if it is removed again between two settlements.
        for (Direction dir : Direction.values()) {
            long neighbor = pos.relative(dir).asLong();
            for (Run run : runs.values()) {
                if (run.nodes.contains(neighbor)) run.self.fail(tick + 1, reason, pos.asLong());
            }
        }
    }

    void catalystChanged(BlockPos pos) {
        if (writing == pos.asLong()) return;
        for (Direction dir : Direction.values()) {
            long neighbor = pos.relative(dir).asLong();
            for (Run run : runs.values()) {
                if (run.path.contains(neighbor)) run.self.fail(tick + 1, "edited", pos.asLong());
            }
        }
    }

    private void changed(long pos) {
        if (writing == pos) return;
        blanks.remove(pos);
        products.remove(pos);
        for (Run run : runs.values()) {
            if (run.nodes.contains(pos) || run.path.contains(pos)) run.self.fail(tick + 1, "edited", pos);
        }
    }

    void unloaded(long pos) {
        Run run = runs.remove(pos);
        if (run != null) {
            run.self.fail(tick + 1, "interrupted", pos);
            pruneWatches = true;
        }
    }

    void circuit(ServerLevel level, long now, ArcDischargerBlockEntity be, boolean enabled,
                 LongOpenHashSet nodes, @Nullable BlockPos enhancement, List<ArcRayResult> rays,
                 ArcRouteSelector.SelectionResult selection) {
        tick = now;
        long key = be.getBlockPos().asLong();
        Run run = runs.get(key);
        if (run == null) {
            if (!selection.nextActive()) return;
            run = new Run(be, now, nodes);
            runs.put(key, run);
            if (be.isArcActive()) run.self.fail(now, "interrupted", key);
        }
        run.firing = selection.nextActive();
        if (!enabled || run.mode != be.getRedstoneMode()) run.self.fail(now, "timing", key);
        if (enhancement != null) {
            String reason = level.getBlockState(enhancement).is(ArcRegistration.INSTANT_DISCHARGE_MATRIX.get())
                    ? "matrix" : "breakdown";
            run.self.fail(now, reason, enhancement.asLong());
        }
        if (run.nodes != nodes) {
            for (long node : nodes) {
                if (run.nodes.contains(node)) continue;
                Product product = products.get(node);
                // A newly formed T1 bridge can connect an entire pre-built section.
                if (product != null && product.tick >= run.self.start) run.history.include(product.history);
            }
            run.nodes = nodes;
        }
        for (var ray : rays) {
            for (var step : ray.steps()) {
                observe(level, run, BlockPos.asLong(step.x(), step.y(), step.z()));
            }
            if (!ray.valid() && ray.blockReason() != ArcBlockReason.UNLOADED_CHUNK
                    && ray.blockReason() != ArcBlockReason.OUT_OF_BOUNDS) {
                long blocked = BlockPos.asLong(ray.blockedX(), ray.blockedY(), ray.blockedZ());
                if (ray.blockReason() == ArcBlockReason.FOREIGN_OBSTRUCTION) run.self.fail(now, "edited", blocked);
                observe(level, run, blocked);
            }
        }
    }

    private void observe(ServerLevel level, Run run, long pos) {
        if (run.path.add(pos)) {
            BlockState state = level.getBlockState(BlockPos.of(pos));
            if (!(state.getBlock() instanceof ArcTopologyBlock)) watchedBlocks.put(pos, state.getBlock());
            if (state.is(ArcRegistration.ARC_BREAKER.get()) || state.is(ArcRegistration.ARC_DEFLECTOR.get())) {
                run.self.fail(tick, "control", pos);
            }
        }
        History previous = glow.get(pos);
        if (previous != run.lastGlow) run.history.include(previous);
        run.history.include(catalysts.get(pos));
        Product product = products.get(pos);
        if (product != null && product.tick >= run.self.start) run.history.include(product.history);
    }

    void trackHits(Long2ObjectOpenHashMap<List<ArcHit>> hits) {
        glow.clear();
        // Freeze membership before any circuit processes the next beat. Failures remain shared.
        for (Run run : runs.values()) {
            if (!run.firing) continue;
            run.lastGlow = new History();
            run.lastGlow.include(run.history);
        }
        for (var entry : hits.long2ObjectEntrySet()) {
            History source = null;
            for (ArcHit hit : entry.getValue()) {
                Run run = runs.get(hit.circuitKey());
                if (run == null || source == run.lastGlow) continue;
                if (source == null) {
                    source = run.lastGlow;
                } else {
                    History shared = new History();
                    shared.include(source);
                    shared.include(run.lastGlow);
                    source = shared;
                }
            }
            if (source != null) glow.put(entry.getLongKey(), source);
        }
    }

    void evaluate(long pos, boolean cold, List<ArcHit> hits, ArcTransitionOutcome outcome) {
        if (outcome.kind() != ArcTransitionOutcome.Kind.FORMED_PRODUCT
                && outcome.kind() != ArcTransitionOutcome.Kind.SCORCHED && outcome.nextState().isCold()) {
            blanks.remove(pos);
            return;
        }
        History history = blanks.get(pos);
        if (history == null) {
            history = new History();
            blanks.put(pos, history);
            if (!cold) history.remember(new Failure(tick, "interrupted", pos));
        }
        history.include(glow.get(pos));
        for (ArcHit hit : hits) {
            Run run = runs.get(hit.circuitKey());
            if (run != null && run.self.owner != null) history.operators.add(run.self.owner);
        }
    }

    boolean transform(ServerLevel level, BlockPos pos, BlockState result, boolean catalyst) {
        writing = pos.asLong();
        try {
            if (!level.setBlock(pos, result, Block.UPDATE_ALL)) return false;
            History history = blanks.remove(writing);
            if (history != null) {
                products.put(writing, new Product(tick, history, catalyst));
            }
            return true;
        } finally {
            writing = Long.MIN_VALUE;
        }
    }

    void clear() {
        runs.clear();
        watchedBlocks.clear();
        pruneWatches = false;
        blanks.clear();
        products.clear();
        catalysts.clear();
        glow.clear();
    }

    void finish() {
        Set<Participant> live = new HashSet<>();
        for (Run run : runs.values()) {
            if (run.firing) live.addAll(run.history.participants);
        }
        for (History blank : blanks.values()) live.addAll(blank.participants);
        if (runs.values().removeIf(run -> !live.contains(run.self)) || pruneWatches) {
            pruneWatches = false;
            watchedBlocks.keySet().removeIf((long pos) -> {
                for (Run run : runs.values()) if (run.path.contains(pos)) return false;
                return true;
            });
        }
        products.values().removeIf(product -> java.util.Collections.disjoint(live, product.history.participants));
        catalysts.clear();
        for (var entry : products.long2ObjectEntrySet()) {
            if (!entry.getValue().catalyst) continue;
            BlockPos pos = BlockPos.of(entry.getLongKey());
            for (Direction dir : Direction.values()) {
                long affected = pos.relative(dir).asLong();
                catalysts.computeIfAbsent(affected, key -> new History()).include(entry.getValue().history);
            }
        }
    }
}
