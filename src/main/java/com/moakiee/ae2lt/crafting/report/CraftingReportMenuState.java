package com.moakiee.ae2lt.crafting.report;

/** Client-synchronized diagnostics for AE2LT's crafting confirmation report. */
public interface CraftingReportMenuState {
    boolean ae2lt$shouldShowReport();

    long ae2lt$getCalculationNanos();

    UnencodedLoopSync ae2lt$getUnencodedLoops();

    MissingSeedSync ae2lt$getMissingSeeds();

    /** Server only: encodes a diagnosed loop candidate, uploads it and replans once it is live. */
    void ae2lt$encodeUnencodedLoop(net.minecraft.server.level.ServerPlayer player,
            appeng.api.stacks.AEKey what, int candidate,
            int executionSeedMultiplier, int storedTaskMultiplier);

    default com.moakiee.thunderbolt.api.crafting.PlanningOutcome ae2lt$getPlanningOutcome() { return null; }

    default long ae2lt$getPlanningRevision() { return 0; }

    default boolean ae2lt$isPlanningManaged() { return false; }
}
