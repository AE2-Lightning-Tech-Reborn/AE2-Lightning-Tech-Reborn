package com.moakiee.ae2lt.crafting.report;

import java.util.concurrent.*;
import com.moakiee.thunderbolt.api.crafting.*;
import net.minecraft.network.chat.Component;

/** Stable player text; exception messages and causes remain server diagnostics. */
public final class CraftingPlanningFailurePresentation {
    private CraftingPlanningFailurePresentation() {}

    public static Throwable unwrap(Throwable error) {
        while ((error instanceof ExecutionException || error instanceof CompletionException)
                && error.getCause() != null) error = error.getCause();
        return error;
    }

    public static PlanningOutcome failure(Throwable error) {
        error = unwrap(error);
        if (error instanceof PlanningFailureException typed) return typed.outcome();
        if (error instanceof PlanningExitException typed) return typed.outcome();
        if (error instanceof CancellationException)
            return outcome(PlanningOutcome.Status.CANCELLED, PlanningOutcome.Reason.USER_CANCELLED);
        if (error instanceof InterruptedException)
            return outcome(PlanningOutcome.Status.CANCELLED, PlanningOutcome.Reason.INTERRUPTED);
        return outcome(PlanningOutcome.Status.INTERNAL_ERROR, error instanceof StackOverflowError
                ? PlanningOutcome.Reason.STACK_OVERFLOW : PlanningOutcome.Reason.INTERNAL_EXCEPTION);
    }

    public static PlanningOutcome outcome(PlanningOutcome.Status status, PlanningOutcome.Reason reason) {
        return new PlanningOutcome(status, java.util.Set.of(reason));
    }

    public static Component message(PlanningOutcome outcome) {
        if (outcome == null) return Component.empty();
        String key = switch (outcome.status()) {
            case FEASIBLE -> outcome.reasons().isEmpty() ? "" : "feasible_limited";
            case PROVEN_INFEASIBLE -> outcome.reasons().contains(PlanningOutcome.Reason.PROVEN_RAW_SHORTAGE)
                    ? "proven_shortage" : "proven_infeasible";
            case CANCELLED -> "cancelled";
            case UNSUPPORTED -> "unsupported";
            case INTERNAL_ERROR -> "internal_error";
            case INCOMPLETE -> {
                var reasons = outcome.reasons();
                if (reasons.contains(PlanningOutcome.Reason.DEADLINE_EXHAUSTED)) yield "deadline";
                if (reasons.contains(PlanningOutcome.Reason.QUEUE_REJECTED)) yield "queue_rejected";
                if (reasons.contains(PlanningOutcome.Reason.LEGACY_UNCLASSIFIED)) yield "unclassified";
                yield "limited";
            }
        };
        return key.isEmpty() ? Component.empty()
                : Component.translatable("gui.ae2lt.crafting_report.planning." + key);
    }
}
