package com.moakiee.ae2lt.logic.provider;

import appeng.core.sync.packets.PatternAccessTerminalPacket;
import java.util.List;

public interface PatternUpdateBatches {
    List<PatternAccessTerminalPacket> ae2lt$additionalUpdates();
    void ae2lt$setAdditionalUpdates(List<PatternAccessTerminalPacket> packets);
}
