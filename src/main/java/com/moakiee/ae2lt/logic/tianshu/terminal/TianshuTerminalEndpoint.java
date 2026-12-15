package com.moakiee.ae2lt.logic.tianshu.terminal;

import appeng.api.config.Actionable;
import appeng.api.networking.IGrid;
import appeng.api.networking.security.IActionSource;
import appeng.api.stacks.AEKey;
import appeng.api.stacks.KeyCounter;
import com.moakiee.ae2lt.logic.tianshu.TianshuFunctionProfile;
import com.moakiee.ae2lt.logic.tianshu.loop.ClosedLoopPatternRepository;
import com.moakiee.ae2lt.logic.tianshu.maintenance.TianshuInventoryMaintenanceService;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.Level;
import org.jetbrains.annotations.Nullable;

/** Functional target shared by a linked multiblock port and a self-contained CPU. */
public interface TianshuTerminalEndpoint {
    UUID getTianshuId();
    BlockPos getBlockPos();
    @Nullable BlockPos getControllerPos();
    @Nullable Level getLevel();
    @Nullable IGrid getGrid();
    IActionSource getActionSource();
    boolean isFormed();
    boolean isLinkActive();
    Component getDisplayName();
    TianshuFunctionProfile getFunctionProfile();
    @Nullable ClosedLoopPatternRepository getClosedLoopPatternRepository();
    @Nullable TianshuInventoryMaintenanceService getInventoryMaintenance();
    void closedLoopPatternsChanged();
    long insertReusableSeed(AEKey key, long amount, Actionable mode);
    long extractReusableSeed(AEKey key, long amount, Actionable mode);
    KeyCounter reusableSeedSnapshot();
}
