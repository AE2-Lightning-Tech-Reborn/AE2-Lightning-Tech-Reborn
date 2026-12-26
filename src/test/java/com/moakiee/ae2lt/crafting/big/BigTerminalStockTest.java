package com.moakiee.ae2lt.crafting.big;

import static org.junit.jupiter.api.Assertions.*;

import appeng.api.config.Actionable;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEItemKey;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import appeng.api.storage.MEStorage;
import com.moakiee.thunderbolt.api.storage.BigMEStorage;
import net.minecraft.network.chat.Component;
import java.math.BigInteger;
import java.util.List;
import java.util.Map;
import net.minecraft.SharedConstants;
import net.minecraft.server.Bootstrap;
import net.minecraft.world.item.Items;
import net.minecraftforge.fml.loading.LoadingModList;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;

class BigTerminalStockTest {
    @BeforeAll
    static void bootstrapMinecraft() {
        if (LoadingModList.get() == null) {
            LoadingModList.of(List.of(), List.of(),
                    new net.minecraftforge.fml.loading.EarlyLoadingException("test", null, List.of()));
        }
        SharedConstants.tryDetectVersion();
        Bootstrap.bootStrap();
    }

    @Test
    void ordinaryAndHiddenKeysSkipNetworkAccess() {
        var visible = AEItemKey.of(Items.IRON_INGOT);
        var available = new KeyCounter();
        available.add(visible, Long.MAX_VALUE - 1);
        available.add(AEItemKey.of(Items.GOLD_INGOT), Long.MAX_VALUE);
        assertTrue(BigTerminalStock.visibleStock(() -> fail("Unexpected network query"),
                IActionSource.empty(), available, visible::equals).isEmpty());
    }

    @Test
    void exactStockOnlySupplementsVisibleOverflowAndClearsStaleEntries() {
        var visible = AEItemKey.of(Items.IRON_INGOT);
        var hidden = AEItemKey.of(Items.GOLD_INGOT);
        var limit = AEItemKey.of(Items.DIAMOND);
        var available = new KeyCounter();
        available.add(visible, Long.MAX_VALUE);
        available.add(hidden, Long.MAX_VALUE);
        available.add(limit, Long.MAX_VALUE);
        var huge = BigInteger.ONE.shiftLeft(100);
        var storage = new Storage(Map.of(visible, huge, hidden, huge, limit, BigInteger.valueOf(Long.MAX_VALUE)));
        var stock = BigTerminalStock.visibleStock(() -> storage, IActionSource.empty(), available, k -> !hidden.equals(k));
        assertEquals(Map.of(visible, huge), stock);
        var cache = new BigTerminalStock();
        cache.apply(cache.changes(stock));
        assertTrue(cache.changes(stock).isEmpty());
        var removed = cache.changes(Map.of());
        assertEquals(Map.of(visible, BigInteger.ZERO), removed);
        cache.apply(removed);
        assertNull(cache.get(visible));
    }

    private record Storage(Map<AEKey, BigInteger> amounts) implements MEStorage, BigMEStorage {
        @Override public Component getDescription() { return Component.empty(); }
        @Override public Map<AEKey, BigInteger> snapshotBig(IActionSource source) { return amounts; }
        @Override public BigInteger insertBig(AEKey key, BigInteger amount, Actionable mode, IActionSource source) {
            throw new AssertionError();
        }
        @Override public BigInteger extractBig(AEKey key, BigInteger amount, Actionable mode, IActionSource source) {
            throw new AssertionError();
        }
    }
}
