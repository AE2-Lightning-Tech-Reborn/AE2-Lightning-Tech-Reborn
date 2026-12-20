package com.moakiee.ae2lt.grid;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.UUID;

import org.junit.jupiter.api.Test;

class FrequencySuperadminModeTest {

    @Test
    void enabledPlayerGetsOwnerAccessWithoutChangingOtherPlayersOrStoredMembership() {
        var mode = new FrequencySuperadminMode();
        var superadmin = UUID.randomUUID();
        var ordinaryPlayer = UUID.randomUUID();

        mode.setEnabled(superadmin, true);

        assertEquals(FrequencyAccessLevel.OWNER,
                mode.effectiveAccess(superadmin, FrequencyAccessLevel.BLOCKED));
        assertEquals(FrequencyAccessLevel.OWNER,
                mode.effectiveAccess(superadmin, FrequencyAccessLevel.USER));
        assertEquals(FrequencyAccessLevel.BLOCKED,
                mode.effectiveAccess(ordinaryPlayer, FrequencyAccessLevel.BLOCKED));
        assertTrue(mode.isEnabled(superadmin));
        assertFalse(mode.isEnabled(ordinaryPlayer));
    }

    @Test
    void disablingAndClearingRestoreStoredAccess() {
        var mode = new FrequencySuperadminMode();
        var player = UUID.randomUUID();
        mode.setEnabled(player, true);

        mode.setEnabled(player, false);
        assertEquals(FrequencyAccessLevel.BLOCKED,
                mode.effectiveAccess(player, FrequencyAccessLevel.BLOCKED));

        mode.setEnabled(player, true);
        mode.clear();
        assertFalse(mode.isEnabled(player));
        assertEquals(FrequencyAccessLevel.ADMIN,
                mode.effectiveAccess(player, FrequencyAccessLevel.ADMIN));
    }
}
