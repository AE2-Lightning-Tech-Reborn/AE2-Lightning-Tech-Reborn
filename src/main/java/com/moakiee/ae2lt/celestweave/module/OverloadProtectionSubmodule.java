package com.moakiee.ae2lt.celestweave.module;

public final class OverloadProtectionSubmodule extends ShieldSubmodule {

    public static final String ID = "overload_protection";
    public static final OverloadProtectionSubmodule INSTANCE = new OverloadProtectionSubmodule();

    private OverloadProtectionSubmodule() {
    }

    @Override
    public String id() {
        return ID;
    }

    @Override
    public String nameKey() {
        return "ae2lt.celestweave.feature.overload_protection.name";
    }

    @Override
    public String descriptionKey() {
        return "ae2lt.celestweave.feature.overload_protection.desc";
    }
}
