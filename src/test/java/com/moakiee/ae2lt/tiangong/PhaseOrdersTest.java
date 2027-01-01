package com.moakiee.ae2lt.tiangong;

import static org.junit.jupiter.api.Assertions.*;

import java.util.List;
import java.util.Map;
import java.util.Set;

import org.junit.jupiter.api.Test;

import com.moakiee.ae2lt.tiangong.OrderData.Candidate;
import com.moakiee.ae2lt.tiangong.OrderData.Counts;
import com.moakiee.ae2lt.tiangong.OrderData.Source;
import com.moakiee.ae2lt.tiangong.PhaseProfile.Preset;
import com.moakiee.ae2lt.tiangong.PhaseProfile.Setup;

final class PhaseOrdersTest {
    @Test
    void scopeNeverGuessesANamedPresetOrChangesTheActiveSetup() {
        var profile = new PhaseProfile();
        var named = new Preset("Mine", Gear.TOOL, Map.of(Gear.TOOL, Setup.DEFAULT), false);
        profile.presets.add(named);
        profile.selected = named.name();
        assertTrue(OrderDemand.scope(profile, true, Set.of()).isEmpty());
        profile.custom.put(Gear.HEAD, Setup.DEFAULT);
        var selected = OrderDemand.scope(profile, true, Set.of("Mine", "Deleted"));
        assertEquals(2, selected.size());
        assertEquals(profile.custom, selected.get(0).targets());
        assertSame(named, selected.get(selected.size() - 1));
        assertFalse(selected.get(selected.size() - 1).includeForm());
        assertTrue(OrderDemand.scope(profile, false, Set.of()).isEmpty());
        assertEquals("Mine", profile.selected);
        assertTrue(profile.current.isEmpty());
        profile.custom.clear();
        assertTrue(selected.get(0).targets().containsKey(Gear.HEAD));
    }

    @Test
    void sharedOriginalsCoverTheLargestSingleTarget() {
        int needed = List.of(2, 2, 1, 1, 1).stream().reduce(0, Math::max);
        for (int bank = 0; bank <= needed; bank++) {
            assertEquals(2 - bank, PhaseOrders.remaining(needed, bank, 0, 0));
        }
    }

    @Test
    void stockClosesTheGapWithoutCompletingAssembly() {
        for (var stock : List.of(new Counts(1, 0, 1, 0, 0, 0), new Counts(1, 0, 0, 1, 0, 0))) {
            assertEquals(0, stock.amount());
            assertEquals(OrderData.STOCK, stock.section(""));
            assertFalse(stock.craftable(""));
            assertTrue(OrderData.needsAction(stock.section("")));
        }
        var ready = new Counts(1, 1, 1, 2, 0, 0);
        assertEquals(OrderData.READY, ready.section(""));
        assertFalse(OrderData.needsAction(ready.section("")));
        assertFalse(ready.craftable(""));
    }

    @Test
    void partialCoverageKeepsOneActionButCannotAppendToTheSameJob() {
        var partial = new Counts(4, 1, 1, 0, 0, 1);
        assertEquals(1, partial.amount());
        assertEquals(OrderData.STOCK, partial.section(""));
        assertFalse(partial.craftable(""));
        var canceled = new Counts(4, 1, 1, 0, 0, 0);
        assertEquals(2, canceled.amount());
        assertTrue(canceled.craftable(""));
        for (var job : List.of(new Counts(2, 0, 0, 0, 1, 0), new Counts(2, 0, 0, 0, 0, 2))) {
            assertEquals(OrderData.PROGRESS, job.section(""));
            assertFalse(job.craftable(""));
            assertFalse(OrderData.needsAction(job.section("")));
        }
    }

    @Test
    void unknownNetworkIsNotZeroStockAndFailuresAreNeverOrderable() {
        var offline = new Counts(3, 1, 1, -1, 0, 0);
        assertEquals(-1, offline.network());
        assertEquals(1, offline.available());
        assertFalse(offline.craftable(""));
        assertEquals(OrderData.STOCK, offline.section("offline"));
        var online = new Counts(1, 0, 0, 0, 0, 0);
        assertEquals(OrderData.CRAFT, online.section(""));
        for (var failure : List.of("pattern", "ingredients", "cpu", "permission", "stale", "verify", "foreign", "conflict", "remove_store")) {
            assertFalse(online.craftable(failure));
            assertEquals(OrderData.BLOCKED, online.section(failure));
            assertTrue(OrderData.needsAction(online.section(failure)));
        }
        assertEquals(0, new Counts(6, 1, 1, Integer.MAX_VALUE, 0, 1).amount());
    }

    @Test
    void gearAccessoriesFollowOneBodyAndNeverAnotherOfTheSameKind() {
        var bag = new Candidate(Source.BAG, true, false, "");
        var network = new Candidate(Source.ME, false, true, "");
        var slot = new Candidate(Source.SLOT, false, false, "");
        assertNull(Candidate.choose(List.of()));
        assertSame(bag, Candidate.choose(List.of(bag)));
        var core = new OrderStock.Supply();
        core.accessory(bag, bag.core());
        assertEquals(1, core.bag);
        assertEquals(1, core.attached);
        assertEquals(0, core.installed);
        assertSame(slot, Candidate.choose(List.of(bag, network, slot)));
        var ambiguous = Candidate.choose(List.of(bag, network));
        assertEquals("verify", ambiguous.issue());
        assertFalse(ambiguous.core());
        assertFalse(ambiguous.phase());
        var phase = new OrderStock.Supply();
        phase.accessory(ambiguous, ambiguous.phase());
        assertEquals("verify", phase.issue);
        assertEquals(0, phase.installed + phase.bag + phase.network);
    }

    @Test
    void changedSupplyOrJobInvalidatesTheExactQuotedLineEvenAtTheSameQuantity() {
        var original = new PhaseOrders.Line(null, new Counts(4, 1, 0, 1, 0, 0), false, 0, "");
        assertTrue(original.canSubmitAs(original));
        assertFalse(original.canSubmitAs(null));
        for (var changed : List.of(new Counts(4, 1, 0, 0, 0, 0), new Counts(4, 1, 0, 2, 0, 0),
                new Counts(4, 1, 1, 0, 0, 0), new Counts(4, 1, 0, 0, 1, 0), new Counts(4, 1, 0, 0, 0, 1))) {
            assertFalse(original.canSubmitAs(new PhaseOrders.Line(null, changed, false, 0, "")));
        }
        assertFalse(original.canSubmitAs(new PhaseOrders.Line(null, original.counts(), false, 0, "cpu")));
    }

    @Test
    void preservingFormDoesNotRequireTheRecordedUnlockOrTheCurrentlyHeldForm() {
        var targets = Map.of(Gear.TOOL, Setup.DEFAULT.tool(ToolSettings.DEFAULT.withForm(Form.TRIDENT)));
        var keep = new Preset("Keep", Gear.TOOL, targets, false);
        var restore = new Preset("Restore", Gear.TOOL, targets, true);
        assertFalse(OrderDemand.needsForm(keep, Gear.TOOL, targets.get(Gear.TOOL).tool()));
        assertFalse(OrderDemand.needsForm(keep, Gear.TOOL, keep.resolvedTargets(Form.RAILGUN).get(Gear.TOOL).tool()));
        assertTrue(OrderDemand.needsForm(restore, Gear.TOOL, targets.get(Gear.TOOL).tool()));
    }
}
