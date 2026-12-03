package com.moakiee.ae2lt.crafting.report;

/** Client-synchronized diagnostics for AE2LT's crafting confirmation report. */
public interface CraftingReportMenuState {
    boolean ae2lt$shouldShowReport();

    long ae2lt$getCalculationNanos();

    default com.moakiee.thunderbolt.api.crafting.PlanningOutcome ae2lt$getPlanningOutcome() { return null; }

    default long ae2lt$getPlanningRevision() { return 0; }

    default boolean ae2lt$isPlanningManaged() { return false; }
}
