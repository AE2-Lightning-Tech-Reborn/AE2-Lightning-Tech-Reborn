package com.moakiee.ae2lt.logic.tianshu;

import com.moakiee.ae2lt.logic.tianshu.terminal.TianshuTerminalEndpoint;
import net.minecraft.core.BlockPos;

/** Identifies the CPU which owns a closed loop, independently of any port publishing it. */
public interface TianshuCraftingCpuHost extends TianshuTerminalEndpoint {
    boolean isCpuActive();

    @Override default BlockPos getControllerPos() { return getBlockPos(); }
    @Override default boolean isLinkActive() { return isFormed() && isCpuActive(); }
}
