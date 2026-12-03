package com.moakiee.ae2lt.crafting.report;

import java.util.Arrays;
import java.util.Set;
import java.util.concurrent.Future;
import java.util.stream.Collectors;
import com.moakiee.thunderbolt.api.crafting.PlanningOutcome;

/** Server-thread state. A late result can only complete its original identity and revision. */
public final class CraftingPlanningReportState {
    private Future<?> job;
    private Object accepted;
    private PlanningOutcome outcome;
    private long revision;

    public void reset() {
        job = null;
        accepted = null;
        outcome = null;
        revision++;
    }

    public long observe(Future<?> next) {
        if (next != null && next != job) {
            reset();
            job = next;
        }
        return revision;
    }

    public boolean complete(Future<?> owner, long expectedRevision, Object result, PlanningOutcome terminal) {
        if (owner == null || owner != job || expectedRevision != revision || !owner.isDone()) return false;
        if (owner.isCancelled()) {
            outcome = CraftingPlanningFailurePresentation.outcome(PlanningOutcome.Status.CANCELLED,
                    PlanningOutcome.Reason.USER_CANCELLED);
            accepted = null;
        } else {
            outcome = terminal == null ? PlanningOutcome.unclassified() : terminal;
            accepted = result;
        }
        return true;
    }

    public boolean canStart(Object currentResult, Future<?> currentJob) {
        return accepted != null && accepted == currentResult && outcome != null
                && outcome.status() == PlanningOutcome.Status.FEASIBLE
                && (currentJob == null || currentJob == job) && job != null && !job.isCancelled();
    }

    public PlanningOutcome outcome() { return outcome; }
    public long revision() { return revision; }
    public String statusName() { return outcome == null ? "" : outcome.status().name(); }
    public String reasonNames() {
        return outcome == null ? "" : outcome.reasons().stream().map(Enum::name).sorted().collect(Collectors.joining(","));
    }

    /** Unknown names or invalid combinations must never enable Start. */
    public static PlanningOutcome decode(String status, String reasons) {
        if (status == null || status.isEmpty()) return null;
        try {
            Set<PlanningOutcome.Reason> parsed = reasons == null || reasons.isEmpty() ? Set.of()
                    : Arrays.stream(reasons.split(",", -1)).map(PlanningOutcome.Reason::valueOf).collect(Collectors.toSet());
            return new PlanningOutcome(PlanningOutcome.Status.valueOf(status), parsed);
        } catch (IllegalArgumentException error) { return PlanningOutcome.unclassified(); }
    }
}
