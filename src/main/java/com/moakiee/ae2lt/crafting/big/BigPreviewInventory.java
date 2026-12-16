package com.moakiee.ae2lt.crafting.big;

import java.math.BigInteger;
import java.util.*;

import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import appeng.api.storage.MEStorage;

import com.moakiee.thunderbolt.api.storage.BigMEStorage;
import com.moakiee.thunderbolt.core.crafting.planner.PlanningCancellation;

/** Server-thread inventory view, discarded before handing immutable recipe data to a worker. */
final class BigPreviewInventory {
    private final Map<AEKey, List<AEKey>> variants = new HashMap<>();
    private final Map<AEKey, BigInteger> amounts;
    private final MEStorage storage;
    private final IActionSource source;
    private final KeyCounter advertised;

    BigPreviewInventory(Map<AEKey, BigInteger> snapshot) {
        amounts = snapshot;
        storage = null;
        source = null;
        advertised = null;
        for (var key : snapshot.keySet()) index(key);
    }

    private BigPreviewInventory(MEStorage storage, IActionSource source) {
        this.storage = storage;
        this.source = source;
        amounts = new HashMap<>();
        advertised = new KeyCounter();
        storage.getAvailableStacks(advertised);
        for (var entry : advertised) index(entry.getKey());
    }

    static BigPreviewInventory read(MEStorage storage, IActionSource source) {
        return storage instanceof BigMEStorage exact
                ? new BigPreviewInventory(exact.snapshotBig(source))
                : new BigPreviewInventory(storage, source);
    }

    void addCraftables(Set<AEKey> craftables) {
        for (var key : craftables) {
            PlanningCancellation.check();
            if (advertised == null ? !amounts.containsKey(key) : advertised.get(key) <= 0) index(key);
        }
    }

    private void index(AEKey key) {
        PlanningCancellation.check();
        variants.computeIfAbsent(key.dropSecondary(), ignored -> new ArrayList<>()).add(key);
    }

    List<AEKey> variants(AEKey key) {
        return variants.getOrDefault(key.dropSecondary(), List.of());
    }

    BigInteger amount(AEKey key) {
        if (advertised == null) return amounts.getOrDefault(key, BigInteger.ZERO);
        return amounts.computeIfAbsent(key, candidate -> {
            PlanningCancellation.check();
            long available = advertised.get(candidate);
            if (available <= 0) return BigInteger.ZERO;
            long extracted = storage.extract(candidate, available, Actionable.SIMULATE, source);
            return BigInteger.valueOf(Math.max(0L, extracted));
        });
    }

    Map<AEKey, BigInteger> reachableStock(Set<AEKey> seen) {
        var result = new HashMap<AEKey, BigInteger>();
        for (var key : seen) {
            PlanningCancellation.check();
            var count = amount(key);
            if (count.signum() > 0) result.put(key, count);
        }
        return Map.copyOf(result);
    }
}
