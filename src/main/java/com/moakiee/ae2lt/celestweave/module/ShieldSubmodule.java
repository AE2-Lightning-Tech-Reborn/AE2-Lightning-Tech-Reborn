package com.moakiee.ae2lt.celestweave.module;

import java.util.List;

import net.minecraft.world.item.ItemStack;

public abstract class ShieldSubmodule extends AbstractCelestweaveArmorSubmodule {
    public static final String INSTALL_GROUP = "mitigation";
    public static final String HIT_FEEDBACK_CONFIG_KEY = "hit_feedback";
    public static final String REFLECT = "reflect";

    @Override public boolean defaultEnabled() { return true; }
    @Override public int getMaxInstallAmount() { return 1; }
    @Override public String installGroupId() { return INSTALL_GROUP; }

    @Override
    public List<CelestweaveArmorSubmoduleConfig> getConfigs(ItemStack armor) {
        return List.of(toggle(armor, HIT_FEEDBACK_CONFIG_KEY), toggle(armor, REFLECT));
    }

    public boolean reflects(ItemStack armor) {
        return enabled(armor, REFLECT);
    }

    public boolean hitFeedback(ItemStack armor) {
        return enabled(armor, HIT_FEEDBACK_CONFIG_KEY);
    }

    public static ShieldSubmodule forStage(String stage) {
        return switch (stage) {
            case "phase_shield" -> ResistanceSubmodule.T2;
            case OverloadProtectionSubmodule.ID -> OverloadProtectionSubmodule.INSTANCE;
            case MultidimensionalProtectionSubmodule.ID -> MultidimensionalProtectionSubmodule.INSTANCE;
            default -> ResistanceSubmodule.T1;
        };
    }
}
