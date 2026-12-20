package com.moakiee.ae2lt.item;

import static com.moakiee.ae2lt.item.ManualConnectionMode.State.*;
import static org.junit.jupiter.api.Assertions.*;

import com.moakiee.ae2lt.item.FrequencyCardCandidateSelector.AutoFrequencies;
import com.moakiee.ae2lt.item.FrequencyCardCandidateSelector.Source;
import com.moakiee.ae2lt.item.ManualConnectionMode.Plan;
import java.util.UUID;
import org.junit.jupiter.api.Test;

class FrequencyCardPolicyTest {
    private final UUID owner = UUID.randomUUID();
    private final OverloadedFrequencyCardData card = OverloadedFrequencyCardData.empty()
            .bindFrequency(10, "minecraft:overworld", 0, owner);

    @Test
    void combinedClickFillsGapsBeforeDisconnecting() {
        var both = ManualConnectionMode.BOTH;
        assertEquals(new Plan(true, true), both.plan(MISSING, MISSING));
        assertEquals(new Plan(false, true), both.plan(LINKED, MISSING));
        assertEquals(new Plan(true, false), both.plan(MISSING, LINKED));
        assertEquals(new Plan(true, true), both.plan(LINKED, LINKED));
        assertEquals(new Plan(false, true), both.plan(UNSUPPORTED, LINKED));
        assertEquals(new Plan(true, false), both.plan(LINKED, UNSUPPORTED));
        assertEquals(new Plan(false, false), both.plan(UNSUPPORTED, UNSUPPORTED));
    }

    @Test
    void singleModeNeverTouchesTheOtherChannel() {
        for (var me : ManualConnectionMode.State.values()) {
            for (var fe : ManualConnectionMode.State.values()) {
                assertEquals(new Plan(me != UNSUPPORTED, false), ManualConnectionMode.ME.plan(me, fe));
                assertEquals(new Plan(false, fe != UNSUPPORTED), ManualConnectionMode.FE.plan(me, fe));
            }
        }
    }

    @Test
    void onlyAnFeOnlyCardNeedsToCycleWithoutAppliedFlux() {
        assertTrue(ManualConnectionMode.FE.canCycle(false));
        assertFalse(ManualConnectionMode.ME.canCycle(false));
        assertFalse(ManualConnectionMode.BOTH.canCycle(false));
        for (var mode : ManualConnectionMode.values()) assertTrue(mode.canCycle(true));
    }

    @Test
    void modeSurvivesBothTogglesAndRebinding() {
        assertEquals(ManualConnectionMode.BOTH, ManualConnectionMode.fromTag("unknown"));
        for (var mode : ManualConnectionMode.values()) {
            assertEquals(mode, mode.cycle(true).cycle(false));
            assertEquals(mode, mode.cycle(true).cycle(true).cycle(true));
            var updated = card.withManualMode(mode).toggleAutoConnect().toggleAutoConnectEnergy()
                    .clearFrequency().bindFrequency(11, "minecraft:the_end", 1, owner);
            assertTrue(updated.autoConnect() && updated.autoConnectEnergy());
            assertEquals(mode, updated.manualMode());
        }
    }

    @Test
    void eachChannelResolvesOnlyItsOwnTiesAndPriority() {
        var cards = new FrequencyCardCandidateSelector<String>(owner);
        var me = card.withManualMode(ManualConnectionMode.FE).withAutoConnect(true);
        var fe = card.bindFrequency(20, "minecraft:overworld", 2, owner)
                .withManualMode(ManualConnectionMode.ME).withAutoConnectEnergy(true);
        cards.add(Source.MAIN_HAND, "foreign", me.bindFrequency(90, "other", 3, UUID.randomUUID()));
        cards.add(Source.OFF_HAND, "unbound", fe.clearFrequency());
        cards.add(Source.HOTBAR, "network", me);
        cards.add(Source.HOTBAR, "power", fe);
        assertEquals(new AutoFrequencies(10, 20), cards.automatic(true));
        assertEquals(new AutoFrequencies(10, -1), cards.automatic(false));
        cards.add(Source.HOTBAR, "other", me.bindFrequency(30, "other", 4, owner));
        assertEquals(new AutoFrequencies(-1, 20), cards.automatic(true));
        cards.add(Source.CURIOS, "preferred", me.bindFrequency(40, "other", 5, owner));
        assertEquals(new AutoFrequencies(40, 20), cards.automatic(true));
    }
}
