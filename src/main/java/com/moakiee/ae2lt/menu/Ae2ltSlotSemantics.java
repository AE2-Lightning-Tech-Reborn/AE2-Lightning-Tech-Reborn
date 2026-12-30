package com.moakiee.ae2lt.menu;

import appeng.menu.SlotSemantic;
import appeng.menu.SlotSemantics;

public final class Ae2ltSlotSemantics {
    // Tianshu closed-loop authoring. These slots are positioned only by the
    // closed-loop editor sub-screen; the terminal screen keeps them hidden.
    public static final SlotSemantic TIANSHU_CLOSED_LOOP_MEMBER =
            SlotSemantics.register("AE2LT_TIANSHU_CLOSED_LOOP_MEMBER", false);
    public static final SlotSemantic TIANSHU_CLOSED_LOOP_OUTPUT_MARK =
            SlotSemantics.register("AE2LT_TIANSHU_CLOSED_LOOP_OUTPUT_MARK", false);
    // Ephemeral AE2 fake slot used by the global-reserve screen. Keeping this as a
    // real menu slot lets AE2's JEI/EMI ghost-ingredient handlers discover it.
    public static final SlotSemantic TIANSHU_GLOBAL_RESERVE_MARK =
            SlotSemantics.register("AE2LT_TIANSHU_GLOBAL_RESERVE_MARK", false);
    public static final SlotSemantic TIANSHU_OMNIVERSAL_INPUTS =
            SlotSemantics.register("AE2LT_TIANSHU_OMNIVERSAL_INPUTS", false);
    public static final SlotSemantic TIANSHU_OMNIVERSAL_OUTPUTS =
            SlotSemantics.register("AE2LT_TIANSHU_OMNIVERSAL_OUTPUTS", false);
    public static final SlotSemantic TIANSHU_OMNIVERSAL_MOLDS =
            SlotSemantics.register("AE2LT_TIANSHU_OMNIVERSAL_MOLDS", false);

    // Overload Device Workbench
    public static final SlotSemantic OVERLOAD_DEVICE_WORKBENCH_DEVICE =
            SlotSemantics.register("AE2LT_OVERLOAD_DEVICE_WORKBENCH_DEVICE", false);
    public static final SlotSemantic OVERLOAD_DEVICE_WORKBENCH_CORE =
            SlotSemantics.register("AE2LT_OVERLOAD_DEVICE_WORKBENCH_CORE", false);
    public static final SlotSemantic OVERLOAD_DEVICE_WORKBENCH_GRID =
            SlotSemantics.register("AE2LT_OVERLOAD_DEVICE_WORKBENCH_GRID", false);
    public static final SlotSemantic OVERLOAD_DEVICE_WORKBENCH_MODULE =
            SlotSemantics.register("AE2LT_OVERLOAD_DEVICE_WORKBENCH_MODULE", false);
    public static final SlotSemantic OVERLOAD_DEVICE_WORKBENCH_ARMOR =
            SlotSemantics.register("AE2LT_OVERLOAD_DEVICE_WORKBENCH_ARMOR", true);

    public static final SlotSemantic TIANSHU_SMITHING = SlotSemantics.register("AE2LT_TIANSHU_SMITHING", false);
    public static final SlotSemantic TIANSHU_ANVIL = SlotSemantics.register("AE2LT_TIANSHU_ANVIL", false);
    public static final SlotSemantic TIANSHU_STONECUTTING = SlotSemantics.register("AE2LT_TIANSHU_STONECUTTING", false);
    public static final SlotSemantic TIANSHU_CELL = SlotSemantics.register("AE2LT_TIANSHU_CELL", false);
    public static final SlotSemantic TIANSHU_CELL_UPGRADE = SlotSemantics.register("AE2LT_TIANSHU_CELL_UPGRADE", false);
    public static final SlotSemantic TIANSHU_CELL_CONFIG = SlotSemantics.register("AE2LT_TIANSHU_CELL_CONFIG", false);

    private Ae2ltSlotSemantics() {
    }
}
