package com.moakiee.ae2lt.crafting.timewheel;

import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.api.stacks.KeyCounter;
import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class DispatchWaitTest {
    private static ICraftingProvider stubProvider() {
        return new ICraftingProvider() {
            @Override public List<IPatternDetails> getAvailablePatterns() { return List.of(); }
            @Override public boolean pushPattern(IPatternDetails patternDetails, KeyCounter[] inputHolder) { return false; }
            @Override public boolean isBusy() { return false; }
        };
    }

    @Test
    void rejectedDeduplicatesCapsAt128AndIgnoresNull() {
        var p1 = stubProvider();
        var p2 = stubProvider();
        assertNull(DispatchWait.rejected(null, null));

        var w1 = DispatchWait.rejected(null, p1);
        assertEquals(List.of(p1), w1.providers());
        assertSame(w1, DispatchWait.rejected(w1, p1));
        assertSame(w1, DispatchWait.rejected(w1, null));

        var w2 = DispatchWait.rejected(w1, p2);
        assertEquals(List.of(p1, p2), w2.providers());
        assertNull(w2.location(-1, null));
        assertNull(w2.location(2, null));

        DispatchWait capped = null;
        for (int i = 0; i < 140; i++) {
            capped = DispatchWait.rejected(capped, stubProvider());
        }
        assertEquals(128, capped.providers().size());
    }
}
