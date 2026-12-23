package com.moakiee.ae2lt.tiangong;

final class MythicRanks {
    static final int NORMAL = 10;
    static final int SUPREME = 11;
    static final int MALICE = 12;

    private MythicRanks() {}

    static int maximumRank(int level, boolean supremacy) {
        return supremacy ? SUPREME : (level + 1) * 2;
    }

    static int selectedRank(String selection, int maximum) {
        if ("malice".equals(selection)) return MALICE;
        if (selection == null) return maximum;
        if (selection.startsWith("rank:") && selection.substring(5).matches("[1-5]"))
            return 2 * Integer.parseInt(selection.substring(5));
        if (selection.startsWith("tenth:") && selection.substring(6).matches("[1-9]|10"))
            return Integer.parseInt(selection.substring(6));
        return maximum;
    }

    static float strength(int rank) {
        return switch (rank) {
            case SUPREME -> 1.5f;
            case MALICE -> 2f;
            default -> rank / (float) NORMAL;
        };
    }
}
