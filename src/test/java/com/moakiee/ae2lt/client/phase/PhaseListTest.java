package com.moakiee.ae2lt.client.phase;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;

import java.util.List;
import java.util.Objects;

import org.junit.jupiter.api.Test;

import net.minecraft.network.chat.Component;

import com.moakiee.ae2lt.tiangong.PhasePackets.Button;
import com.moakiee.ae2lt.tiangong.PhasePackets.Input;
import com.moakiee.ae2lt.tiangong.PhasePackets.Page;
import com.moakiee.ae2lt.tiangong.PhasePackets.Row;

class PhaseListTest {
    private static Row effect(String section, String key, String title, int state, String name) {
        var page = section.equals("local") ? Page.ENCHANT : Page.MYTHIC;
        int check = section.equals("gems") || state < 0 ? -1 : state == 1 ? 1 : 0;
        var click = state < 0 ? null : new Button("", 42, Input.NONE, 0, false, false);
        return new Row(page, section, null, Component.literal(title), Component.empty(), state, check,
                click, -1, -1, List.of(), "", key, name == null ? null : Component.literal(name));
    }

    private static List<Row> shown(PhaseList list, List<Row> rows, String query) {
        return list.lines(rows, rows.get(0).page(), query, "zh_cn").stream()
                .map(PhaseList.Line::row).filter(Objects::nonNull).toList();
    }

    @Test
    void filterCyclesInBothDirectionsWithoutClearingSearchOrSort() {
        var list = new PhaseList(null);
        var paused = effect("local", "paused", "草", -1, null);
        var conflict = effect("local", "conflict", "波", 2, null);
        var active = effect("local", "on", "阿", 1, null);
        var rows = List.of(paused, conflict, active);
        list.cycle("sort:default", 1);
        assertEquals(List.of(active, conflict, paused), shown(list, rows, ""));
        list.cycle("filter:all", 1);
        assertEquals(List.of(active), shown(list, rows, ""));
        list.cycle("filter:on", 1);
        assertEquals(List.of(active), shown(list, rows, ""));
        assertEquals(List.of(), shown(list, rows, "波"));
        list.cycle("filter:available", 1);
        assertEquals(List.of(paused), shown(list, rows, ""));
        list.cycle("filter:paused", 1);
        assertEquals(List.of(conflict), shown(list, rows, ""));
        list.cycle("filter:conflict", 1);
        assertEquals(List.of(active, conflict, paused), shown(list, rows, ""));
        list.cycle("filter:all", -1);
        assertEquals(List.of(conflict), shown(list, rows, ""));
        assertFalse(list.cycle("socket:0", -1));
    }

    @Test
    void statusTracksTogglesButDefaultRestoresTheOriginalEnchantmentOrder() {
        var list = new PhaseList(null);
        var paused = effect("local", "silk", "Silk Touch", -1, null);
        var conflict = effect("local", "fortune", "Fortune", 2, null);
        var off = effect("local", "mending", "Mending", 0, null);
        var available = effect("local", "looting", "Looting", 0, null);
        var rows = List.of(paused, conflict, available, off);
        assertEquals(rows, shown(list, rows, ""));
        var on = effect("local", "mending", "Mending", 1, null);
        var updated = List.of(on, available, conflict, paused);
        assertEquals(List.of(paused, conflict, available, on), shown(list, updated, ""));
        list.cycle("sort:default", -1);
        assertEquals(updated, shown(list, updated, ""));
        list.cycle("sort:state", 1);
        assertEquals(List.of(paused, conflict, available, on), shown(list, updated, ""));
        list.leave();
        assertEquals(updated, shown(list, updated, ""));
    }

    @Test
    void mythicSortKeepsPuritiesTogetherAndAffixSummaryAboveEffects() {
        var list = new PhaseList(null);
        var group = effect("gems", "gem:z@4", "▾ Zinc (2)", 1, "Zinc");
        var high = effect("gems", "gem:z@4", "  A", -1, "A");
        var low = effect("gems", "gem:z@1", "  B", 0, "B");
        var single = effect("gems", "gem:c@3", "Copper", 0, "Copper");
        var summary = new Row(Page.MYTHIC, "affix", null, Component.literal("Slots"), Component.empty(),
                0, -1, null, -1, -1, List.of());
        var last = effect("affix", "affix/z", "A 0/2 · Zoom", 0, "Zoom");
        var first = effect("affix", "affix/b", "Z 1/1 · Blast", 1, "Blast");
        var rows = List.of(group, high, low, single, summary, last, first);
        list.cycle("sort:default", 1);
        assertEquals(List.of(single, group, high, low, summary, first, last), shown(list, rows, ""));
        list.cycle("sort:name", 1);
        assertEquals(List.of(group, high, low, single, summary, first, last), shown(list, rows, ""));
        list.cycle("filter:all", 1);
        assertEquals(List.of(first), shown(list, rows, ""));
    }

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
