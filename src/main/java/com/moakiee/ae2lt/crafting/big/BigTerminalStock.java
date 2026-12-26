package com.moakiee.ae2lt.crafting.big;

import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import appeng.api.storage.MEStorage;
import appeng.menu.me.common.MEStorageMenu;

import com.moakiee.ae2lt.network.tianshu.BigStockPacket;
import com.moakiee.thunderbolt.core.storage.big.BigAmounts;
import com.moakiee.thunderbolt.core.storage.big.BigStorageOps;

import net.minecraft.server.level.ServerPlayer;
import net.neoforged.neoforge.network.PacketDistributor;

import java.lang.invoke.MethodHandle;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.math.BigInteger;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.Map;
import java.util.Set;
import java.util.function.Predicate;
import java.util.function.Supplier;

/** Per-container exact display cache, synchronized as bounded deltas on the native terminal. */
public final class BigTerminalStock {
    private static final MethodHandle SELECTED_SNAPSHOT = findSelectedSnapshot();
    private final Map<AEKey, BigInteger> bigStock = new LinkedHashMap<>();
    private long nextBigStockSync;

    // Core 2.1.0-alpha.3 only has the full snapshot overload.
    private static MethodHandle findSelectedSnapshot() {
        try {
            return MethodHandles.lookup().findStatic(BigStorageOps.class, "snapshot",
                    MethodType.methodType(Map.class, MEStorage.class, IActionSource.class, Set.class));
        } catch (NoSuchMethodException | IllegalAccessException unavailable) {
            return null;
        }
    }

    @SuppressWarnings("unchecked")
    private static Map<AEKey, BigInteger> snapshot(
            MEStorage network, IActionSource source, Set<AEKey> candidates) {
        if (SELECTED_SNAPSHOT == null) return BigStorageOps.snapshot(network, source);
        try {
            return (Map<AEKey, BigInteger>) SELECTED_SNAPSHOT.invokeExact(network, source, candidates);
        } catch (RuntimeException | Error e) {
            throw e;
        } catch (Throwable e) {
            throw new IllegalStateException("Cannot query exact terminal quantities", e);
        }
    }

    static Map<AEKey, BigInteger> visibleStock(Supplier<MEStorage> network, IActionSource source,
            KeyCounter available, Predicate<AEKey> visible) {
        var candidates = new LinkedHashSet<AEKey>();
        for (var entry : available) {
            if (entry.getLongValue() == Long.MAX_VALUE && visible.test(entry.getKey()))
                candidates.add(entry.getKey());
        }
        if (candidates.isEmpty()) return Map.of();
        var amounts = snapshot(network.get(), source, candidates);
        var result = new LinkedHashMap<AEKey, BigInteger>();
        for (var key : candidates) {
            var amount = amounts.get(key);
            if (amount != null && amount.compareTo(BigAmounts.LONG_MAX) > 0)
                result.put(key, amount);
        }
        return result;
    }

    public BigInteger get(AEKey key) {
        return bigStock.get(key);
    }

    public void apply(Map<AEKey, BigInteger> changes) {
        changes.forEach(
                (k, n) -> {
                    if (n.signum() == 0) bigStock.remove(k);
                    else bigStock.put(k, n);
                });
    }

    Map<AEKey, BigInteger> changes(Map<AEKey, BigInteger> snapshot) {
        var delta = new LinkedHashMap<AEKey, BigInteger>();
        snapshot.forEach(
                (k, n) -> {
                    if (!n.equals(bigStock.get(k))) delta.put(k, n);
                });
        for (var key : bigStock.keySet()) {
            if (!snapshot.containsKey(key)) delta.put(key, BigInteger.ZERO);
        }
        return delta;
    }

    public void sync(MEStorageMenu menu, KeyCounter available) {
        if (!(menu.getPlayer() instanceof ServerPlayer player)) return;
        long now = player.level().getGameTime();
        if (now < nextBigStockSync) return;
        nextBigStockSync = now + 20;
        var node = menu.getGridNode();
        // Only supplement entries already sent by the native menu. A restricted/portable view
        // must not reveal other grid stock, and ordinary long-only grids need no extra scan.
        var snapshot =
                node == null || available == null
                        ? Map.<AEKey, BigInteger>of()
                        : visibleStock(() -> node.getGrid().getStorageService().getInventory(),
                                menu.getActionSource(), available, menu::isKeyVisible);
        var delta = changes(snapshot);
        var page = new LinkedHashMap<AEKey, BigInteger>();
        for (var e : delta.entrySet()) {
            page.put(e.getKey(), e.getValue());
            if (page.size() == 64) {
                PacketDistributor.sendToPlayer(
                        player, new BigStockPacket(menu.containerId, Map.copyOf(page)));
                page.clear();
            }
        }
        if (!page.isEmpty())
            PacketDistributor.sendToPlayer(
                    player, new BigStockPacket(menu.containerId, Map.copyOf(page)));
        bigStock.clear();
        bigStock.putAll(snapshot);
    }
}
