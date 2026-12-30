package com.moakiee.ae2lt.client.gui;

import com.moakiee.ae2lt.menu.FrequencyPage;

/** Shared fixed frame geometry and navigation icon mapping for frequency and network pages. */
public final class FrequencyNavigation {
    public static final int WIDTH = 240, HEIGHT = 208, TAB_TOP = -24;
    private FrequencyNavigation() {}

    public static String tabTexture(FrequencyPage page) {
        return switch (page) {
            case TAB_HOME -> "menu";
            case TAB_SELECTION -> "frequency_select";
            case TAB_MEMBER -> "frequency_member";
            case TAB_DEVICES -> "network_management";
            default -> null;
        };
    }
}
