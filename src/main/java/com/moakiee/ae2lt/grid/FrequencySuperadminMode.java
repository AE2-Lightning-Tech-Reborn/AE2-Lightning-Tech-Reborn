package com.moakiee.ae2lt.grid;

import java.util.HashSet;
import java.util.Set;
import java.util.UUID;

/** Server-session overrides that grant effective owner access without changing saved membership. */
final class FrequencySuperadminMode {

    private final Set<UUID> enabledPlayers = new HashSet<>();

    void setEnabled(UUID playerId, boolean enabled) {
        if (enabled) {
            enabledPlayers.add(playerId);
        } else {
            enabledPlayers.remove(playerId);
        }
    }

    boolean isEnabled(UUID playerId) {
        return enabledPlayers.contains(playerId);
    }

    FrequencyAccessLevel effectiveAccess(UUID playerId, FrequencyAccessLevel storedAccess) {
        return isEnabled(playerId) ? FrequencyAccessLevel.OWNER : storedAccess;
    }

    void clear() {
        enabledPlayers.clear();
    }
}
