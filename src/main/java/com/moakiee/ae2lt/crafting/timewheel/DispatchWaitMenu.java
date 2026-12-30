package com.moakiee.ae2lt.crafting.timewheel;

public interface DispatchWaitMenu {
    record Request(int cpu, long serial, int index, int revision) {}
    String ae2lt$waits();
    int ae2lt$revision();
    String ae2lt$location();
    void ae2lt$locate(long serial, int index);
}
