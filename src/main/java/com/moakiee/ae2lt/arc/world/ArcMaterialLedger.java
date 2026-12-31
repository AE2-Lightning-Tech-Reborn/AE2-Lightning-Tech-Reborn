package com.moakiee.ae2lt.arc.world;

import com.moakiee.ae2lt.arc.blockentity.ArcStandBlockEntity;
import com.moakiee.ae2lt.arc.engine.*;
import com.moakiee.ae2lt.arc.engine.ArcMatchPlan.Assignment;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;

import java.util.*;
import java.util.function.BooleanSupplier;

/** Per-dimension snapshot. Only retained items can be shared by subsequent workpieces. */
final class ArcMaterialLedger {
    private record Stock(ArcStandBlockEntity stand, long revision, ItemStack stack, boolean finished) {}
    private final ServerLevel level;
    private final Map<Long, ArcRayResult> rays = new HashMap<>();
    private final Map<Long, Stock> stock = new HashMap<>();
    private final Map<Long, List<Long>> paths = new HashMap<>();
    private final Set<Long> used = new HashSet<>(), kept = new HashSet<>(), reserved = new HashSet<>();
    private final ArcMaterials snapshot = new ArcMaterials(paths, this::matches);
    private final Map<ArcProgram.Transition, ArcMaterials.Shortage> shortages = new IdentityHashMap<>();
    final ArcMatchPlan.Materials initial = (t, selected) -> {
        var allocation = snapshot.assign(t, selected);
        if (allocation == null) shortages.put(t, snapshot.shortage());
        return allocation;
    };

    ArcMaterials.Shortage shortage(ArcProgram.Transition t) { return shortages.get(t); }
    final ArcMaterials live = new ArcMaterials(paths, this::available);

    ArcMaterialLedger(ServerLevel level) { this.level = level; }

    void capture(long path, ArcRayResult ray) {
        rays.put(path, ray);
        var positions = new TreeSet<Long>();
        for (var step : ray.steps()) {
            var pos = new BlockPos(step.x(), step.y(), step.z());
            if (!level.isLoaded(pos) || !(level.getBlockEntity(pos) instanceof ArcStandBlockEntity stand)) continue;
            positions.add(pos.asLong());
            stock.computeIfAbsent(pos.asLong(), k -> new Stock(stand, stand.revision(), stand.getStackInSlot(0), stand.finished()));
        }
        if (!positions.isEmpty()) paths.put(path, List.copyOf(positions));
    }

    void watch(ArcHit hit, Map<Long, Set<Long>> watches) {
        var ray = rays.get(hit.path());
        java.util.function.LongConsumer watch = key -> watches.computeIfAbsent(key, k -> new HashSet<>()).add(hit.path());
        watch.accept(hit.circuitKey());
        watch.accept(BlockPos.asLong(ray.fromX(), ray.fromY(), ray.fromZ()));
        watch.accept(BlockPos.asLong(ray.toX(), ray.toY(), ray.toZ()));
        for (var s : ray.steps()) watch.accept(BlockPos.asLong(s.x(), s.y(), s.z()));
    }

    boolean active(ArcHit hit) {
        var pos = BlockPos.of(hit.circuitKey());
        var ray = rays.get(hit.path());
        if (!level.isLoaded(pos) || !(level.getBlockEntity(pos) instanceof
                com.moakiee.ae2lt.arc.blockentity.ArcDischargerBlockEntity be)
                || be.getLastStatus() != ArcRouteSelector.CircuitStatus.FIRING) return false;
        if (!level.isLoaded(new BlockPos(ray.fromX(), ray.fromY(), ray.fromZ()))
                || !level.isLoaded(new BlockPos(ray.toX(), ray.toY(), ray.toZ()))) return false;
        return switch (be.getRedstoneMode()) {
            case HIGH -> level.hasNeighborSignal(pos);
            case LOW -> !level.hasNeighborSignal(pos);
            default -> true;
        };
    }

    void lockWorkpiece(long key) {
        stock.remove(key);
    }

    private boolean matches(long key, ArcProgram.Column column) {
        var s = stock.get(key);
        return s != null && s.stack.getCount() == 1 && s.stack.is(BuiltInRegistries.ITEM.getValue(column.input()));
    }

    private boolean available(long key, ArcProgram.Column column) {
        if (used.contains(key) || reserved.contains(key) || !column.keep() && kept.contains(key) || !matches(key, column)) return false;
        var s = stock.get(key);
        var pos = s.stand.getBlockPos();
        return level.isLoaded(pos) && level.getBlockEntity(pos) == s.stand && !s.stand.isRemoved()
                && s.stand.revision() == s.revision && ItemStack.matches(s.stack, s.stand.getStackInSlot(0));
    }

    void reserve(List<Assignment> list) {
        for (var a : list) reserved.add(a.position());
    }

    void release() { reserved.clear(); }

    boolean commit(List<Assignment> list, boolean consume, BooleanSupplier writeWork) {
        for (var a : list) if (!available(a.position(), a.column())) return false;
        // Stage all changes without notifying neighbors. A failed block write releases the original stock.
        if (consume) for (var a : list) {
            if (a.column().keep()) continue;
            var output = a.column().output();
            var stack = output.equals(ArcProgram.AIR) ? ItemStack.EMPTY : new ItemStack(BuiltInRegistries.ITEM.getValue(output));
            stock.get(a.position()).stand.replace(stack, true);
        }
        boolean success = false;
        try {
            success = writeWork.getAsBoolean();
            return success;
        } finally {
            for (var a : list) {
                var s = stock.get(a.position());
                if (!consume || a.column().keep()) {
                    if (success) kept.add(a.position());
                } else if (success || s.stand.isRemoved()) {
                    used.add(a.position());
                    if (!s.stand.isRemoved()) s.stand.sync();
                } else {
                    s.stand.replace(s.stack, s.finished);
                    stock.put(a.position(), new Stock(s.stand, s.stand.revision(), s.stack, s.finished));
                }
            }
        }
    }
}
