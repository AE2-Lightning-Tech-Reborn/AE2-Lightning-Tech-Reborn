package com.moakiee.ae2lt.celestweave.module;

public final class ResistanceSubmodule extends ShieldSubmodule {

    public static final ResistanceSubmodule T1 = new ResistanceSubmodule(
            "matrix_shield",
            "ae2lt.celestweave.feature.matrix_shield.name",
            "ae2lt.celestweave.feature.matrix_shield.desc");
    public static final ResistanceSubmodule T2 = new ResistanceSubmodule(
            "phase_shield",
            "ae2lt.celestweave.feature.phase_shield.name",
            "ae2lt.celestweave.feature.phase_shield.desc");


    private final String id;
    private final String nameKey;
    private final String descriptionKey;

    private ResistanceSubmodule(String id, String nameKey, String descriptionKey) {
        this.id = id;
        this.nameKey = nameKey;
        this.descriptionKey = descriptionKey;
    }

    @Override
    public String id() {
        return id;
    }

    @Override
    public String nameKey() {
        return nameKey;
    }

    @Override
    public String descriptionKey() {
        return descriptionKey;
    }
}
