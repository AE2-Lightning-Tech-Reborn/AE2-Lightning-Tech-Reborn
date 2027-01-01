package com.moakiee.ae2lt.celestweave.module;

public final class MultidimensionalProtectionSubmodule extends ShieldSubmodule {
    public static final MultidimensionalProtectionSubmodule INSTANCE =
            new MultidimensionalProtectionSubmodule();
    public static final String ID = "multidimensional_protection";

    private MultidimensionalProtectionSubmodule() {
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String nameKey() {
        return "ae2lt.celestweave.feature.multidimensional_protection.name";
    }

    @Override
    public String descriptionKey() {
        return "ae2lt.celestweave.feature.multidimensional_protection.desc";
    }
}
