package com.moakiee.ae2lt.logic.craft.migration;

import cn.dancingsnow.neoecoae.grid.pattern.PatternMigrationCoordinator;
import net.minecraftforge.fml.ModList;

import java.util.function.BooleanSupplier;

/** The same grid lease protects both terminals during a pattern migration. */
record EcoMigrationLease(BooleanSupplier current, Runnable release) implements AutoCloseable {
    static EcoMigrationLease acquire(Object grid, Object owner) {
        if (!ModList.get().isLoaded("neoecoae")) {
            return new EcoMigrationLease(() -> true, () -> {});
        }
        return Loaded.acquire(grid, owner);
    }

    boolean owned() {
        return current.getAsBoolean();
    }

    @Override
    public void close() {
        release.run();
    }

    private static final class Loaded {
        static EcoMigrationLease acquire(Object grid, Object owner) {
            var coordinator = PatternMigrationCoordinator.forGrid(grid);
            if (!coordinator.tryAcquire(owner)) {
                return null;
            }
            return new EcoMigrationLease(() -> coordinator.isOwner(owner), () -> coordinator.release(owner));
        }
    }
}
