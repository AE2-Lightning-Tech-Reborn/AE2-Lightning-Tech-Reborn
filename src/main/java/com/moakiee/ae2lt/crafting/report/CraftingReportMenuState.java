package com.moakiee.ae2lt.crafting.report;

/** Client-synchronized diagnostics for AE2LT's crafting confirmation report. */
public interface CraftingReportMenuState {
    boolean ae2lt$shouldShowReport();

    long ae2lt$getCalculationNanos();

    UnencodedLoopSync ae2lt$getUnencodedLoops();

    MissingSeedSync ae2lt$getMissingSeeds();

    AutoLoopSummary ae2lt$getAutoLoop();

    boolean ae2lt$reachedLoopSearchLimit();

    void ae2lt$encodeUnencodedLoop(net.minecraft.server.level.ServerPlayer player,
            com.moakiee.ae2lt.network.tianshu.EncodeUnencodedLoopPacket request);
}
