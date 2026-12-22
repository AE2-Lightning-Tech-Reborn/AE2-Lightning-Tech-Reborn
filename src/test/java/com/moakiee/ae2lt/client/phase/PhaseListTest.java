package com.moakiee.ae2lt.client.phase;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.List;

import org.junit.jupiter.api.Test;

import net.minecraft.network.chat.Component;

import com.moakiee.ae2lt.tiangong.PhasePackets.Page;
import com.moakiee.ae2lt.tiangong.PhasePackets.Row;

class PhaseListTest {
    private static Row row(Component hint) {
        return new Row(Page.MYTHIC, "sockets", null, Component.literal("1 · Earth"), hint,
                1, -1, null, -1, -1, List.of());
    }

    @Test
    void onlyClippedTitlesNeedASecondCopy() {
        var row = row(Component.empty());
        assertNull(PhaseList.rowTip(row, false));
        assertSame(row.title(), PhaseList.rowTip(row, true));
    }

    @Test
    void clippedNameAndBonusKeepSeparateStyles() {
        var bonus = Component.literal("+4 Sharpness").withStyle(style -> style.withColor(0x55ff55));
        var row = row(bonus);
        assertSame(bonus, PhaseList.rowTip(row, false));
        var tip = PhaseList.rowTip(row, true);
        assertEquals("1 · Earth\n+4 Sharpness", tip.getString());
        assertEquals(bonus.getStyle(), tip.getSiblings().get(tip.getSiblings().size() - 1).getStyle());
        assertEquals("1 · Earth", row.title().getString());
    }
}
