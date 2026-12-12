package com.moakiee.ae2lt.logic.transfer;

import appeng.api.config.Actionable;
import appeng.api.networking.energy.IEnergySource;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEKey;
import appeng.api.storage.MEStorage;
import appeng.api.storage.StorageHelper;

/** One native storage batch. Work never scales with the number of items or buckets. */
public final class OverloadedIOTransfer {
    private OverloadedIOTransfer() {}

    public record Result(long inserted, long remainder, boolean powerBlocked) {}
    private static final Result NONE = new Result(0, 0, false);
    private static final Result NO_POWER = new Result(0, 0, true);

    public static Result move(MEStorage source, MEStorage destination, AEKey key,
                              IActionSource actionSource, IEnergySource energy) {
        return move(source, destination, key, actionSource, energy, Long.MAX_VALUE);
    }

    public static Result move(MEStorage source, MEStorage destination, AEKey key,
                              IActionSource actionSource, IEnergySource energy, long cap) {
        if (cap <= 0) return NONE;
        long available = source.extract(key, cap, Actionable.SIMULATE, actionSource);
        if (available <= 0) return NONE;
        long accepted = destination.insert(key, available, Actionable.SIMULATE, actionSource);
        if (accepted <= 0) return NONE;
        return transfer(source, destination, key, actionSource, energy, Math.min(available, accepted));
    }

    public static Result fill(MEStorage network, MEStorage cell, AEKey key, IActionSource actionSource,
                              IEnergySource energy, long cap) {
        // Reject incompatible keys locally before querying network storage providers.
        if (cap <= 0) return NONE;
        long accepted = cell.insert(key, cap, Actionable.SIMULATE, actionSource);
        if (accepted <= 0) return NONE;
        long available = network.extract(key, accepted, Actionable.SIMULATE, actionSource);
        if (available <= 0) return NONE;
        return transfer(network, cell, key, actionSource, energy, available);
    }

    private static Result transfer(MEStorage source, MEStorage destination, AEKey key,
                                   IActionSource actionSource, IEnergySource energy, long amount) {
        // Match ExtendedAE's inherited AE2 IO-port pricing, including partial power and rounding.
        long affordable = StorageHelper.poweredInsert(energy, destination, key, amount,
                actionSource, Actionable.SIMULATE);
        if (affordable <= 0) return NO_POWER;
        long extracted = source.extract(key, affordable, Actionable.MODULATE, actionSource);
        if (extracted <= 0) return NONE;
        long inserted = StorageHelper.poweredInsert(energy, destination, key, extracted, actionSource);
        long remainder = extracted - inserted;
        if (remainder > 0) remainder -= source.insert(key, remainder, Actionable.MODULATE, actionSource);
        return new Result(inserted, remainder, false);
    }
}
