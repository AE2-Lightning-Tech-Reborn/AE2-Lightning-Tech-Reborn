package com.moakiee.ae2lt.crafting.report;

import static org.junit.jupiter.api.Assertions.*;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import com.moakiee.thunderbolt.api.crafting.PlanningOutcome;
import org.junit.jupiter.api.Test;

class CraftingPlanningReportStateTest {
    private static final PlanningOutcome SUCCESS = new PlanningOutcome(PlanningOutcome.Status.FEASIBLE, Set.of());

    @Test void oldSuccessAndOldErrorCannotReplaceRecalculatedResult() {
        var state = new CraftingPlanningReportState();
        var old = new CompletableFuture<>();
        long first = state.observe(old);
        var next = new CompletableFuture<>();
        long second = state.observe(next);
        assertTrue(second > first);
        assertNull(state.outcome());
        next.complete("new");
        assertTrue(state.complete(next, second, "new", SUCCESS));
        old.complete("old");
        assertFalse(state.complete(old, first, "old", SUCCESS));
        assertFalse(state.complete(old, second, null, PlanningOutcome.unclassified()));
        assertTrue(state.canStart("new", null));
        assertFalse(state.canStart("old", null));
        assertFalse(state.canStart("new", old));
        assertSame(SUCCESS, state.outcome());
    }

    @Test void cancelClosePendingAndWrongRevisionCannotStart() {
        var state = new CraftingPlanningReportState();
        var job = new CompletableFuture<>();
        long revision = state.observe(job);
        assertFalse(state.complete(job, revision, "success", SUCCESS));
        assertFalse(state.canStart("success", job));
        job.cancel(true);
        assertTrue(state.complete(job, revision, "success", SUCCESS));
        assertEquals(PlanningOutcome.Status.CANCELLED, state.outcome().status());
        assertFalse(state.canStart("success", job));
        state.reset();
        assertFalse(state.complete(job, revision, "success", SUCCESS));
        assertNull(state.outcome());
    }

    @Test void failureThenRecalculationRecoversAndSerializesByNames() {
        var state = new CraftingPlanningReportState();
        var failed = CompletableFuture.completedFuture("failed");
        long revision = state.observe(failed);
        state.complete(failed, revision, null, PlanningOutcome.unclassified());
        assertFalse(state.canStart(null, null));
        var succeeded = CompletableFuture.completedFuture("success");
        revision = state.observe(succeeded);
        var limited = new PlanningOutcome(PlanningOutcome.Status.FEASIBLE,
                Set.of(PlanningOutcome.Reason.STRUCTURAL_LIMIT, PlanningOutcome.Reason.DEADLINE_EXHAUSTED));
        assertTrue(state.complete(succeeded, revision, "success", limited));
        assertTrue(state.canStart("success", null));
        assertEquals("DEADLINE_EXHAUSTED,STRUCTURAL_LIMIT", state.reasonNames());
        assertEquals(limited, CraftingPlanningReportState.decode(state.statusName(), state.reasonNames()));
    }

    @Test void unknownOrInvalidWireNamesNeverPermitStart() {
        for (String[] input : new String[][] {{"NEW_SUCCESS", ""}, {"FEASIBLE", "NEW_REASON"},
                {"FEASIBLE", "PROVEN_RAW_SHORTAGE"}, {"INCOMPLETE", ""}, {"FEASIBLE", "DEADLINE_EXHAUSTED,"}}) {
            var outcome = CraftingPlanningReportState.decode(input[0], input[1]);
            assertEquals(PlanningOutcome.unclassified(), outcome);
            assertFalse(CraftingReportStartState.permitsOutcome(true, outcome));
        }
        assertNull(CraftingPlanningReportState.decode("", ""));
        assertFalse(CraftingReportStartState.permitsOutcome(true, null));
        assertTrue(CraftingReportStartState.permitsOutcome(false, null));
    }

    @Test void messagesSeparateUnknownBudgetCancellationProofAndInternalFailure() {
        assertKey("deadline", PlanningOutcome.Status.INCOMPLETE, PlanningOutcome.Reason.DEADLINE_EXHAUSTED);
        assertKey("limited", PlanningOutcome.Status.INCOMPLETE, PlanningOutcome.Reason.GRAPH_WORK_LIMIT);
        assertKey("unclassified", PlanningOutcome.Status.INCOMPLETE, PlanningOutcome.Reason.LEGACY_UNCLASSIFIED);
        assertKey("cancelled", PlanningOutcome.Status.CANCELLED, PlanningOutcome.Reason.USER_CANCELLED);
        assertKey("unsupported", PlanningOutcome.Status.UNSUPPORTED, PlanningOutcome.Reason.NUMERIC_RANGE_UNSUPPORTED);
        assertKey("proven_shortage", PlanningOutcome.Status.PROVEN_INFEASIBLE, PlanningOutcome.Reason.PROVEN_RAW_SHORTAGE);
        assertKey("internal_error", PlanningOutcome.Status.INTERNAL_ERROR, PlanningOutcome.Reason.STACK_OVERFLOW);
    }

    private static void assertKey(String key, PlanningOutcome.Status status, PlanningOutcome.Reason reason) {
        var text = CraftingPlanningFailurePresentation.message(CraftingPlanningFailurePresentation.outcome(status, reason));
        assertEquals("gui.ae2lt.crafting_report.planning." + key,
                ((net.minecraft.network.chat.contents.TranslatableContents) text.getContents()).getKey());
    }
}
