package com.moakiee.ae2lt.client.phase;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

import java.util.List;

import org.junit.jupiter.api.Test;

import net.minecraft.network.chat.Component;

import com.moakiee.ae2lt.tiangong.PhasePackets.Page;
import com.moakiee.ae2lt.tiangong.PhasePackets.Row;

final class PhaseModuleGroupsTest {
    private static Row row(String module, String key, String title) {
        return new Row(Page.MODULES, "modules", null, Component.literal(title), Component.empty(), 0, 0,
                null, -1, -1, List.of(), module, key, null);
    }

    @Test
    void allOptionGroupsStartClosedAndSearchingDoesNotRewriteFoldsOrSwitches() {
        var groups = new PhaseModuleGroups();
        var shield = row("CHEST:@protection", "", "Shield");
        var feedback = row(shield.moduleId(), "hit_feedback", "Feedback");
        var flight = row("LEGS:@flight", "", "Flight");
        var speed = row(flight.moduleId(), "speed", "Speed");
        var inertia = row(flight.moduleId(), "flight_inertia", "Inertia");
        var lock = row("CHEST:@phase_lock", "", "Lock");
        var armor = row(lock.moduleId(), "armor", "Armor");
        var forces = row(lock.moduleId(), "forces", "External forces");
        var rows = List.of(feedback, shield, flight, lock, forces, speed, armor, inertia);
        var initial = groups.filter(rows, "");
        assertTrue(initial.stream().noneMatch(PhaseModuleGroups.Group::expanded));
        assertTrue(initial.stream().allMatch(group -> group.visible().isEmpty()));

        groups.toggle(shield.moduleId());
        groups.toggle(flight.moduleId());
        assertEquals(List.of(feedback), groups.filter(rows, "").getFirst().visible());
        assertEquals(List.of(speed, inertia), groups.filter(rows, "").get(1).visible());
        groups.toggle(flight.moduleId());
        var found = groups.filter(rows, "inertia");
        assertEquals(1, found.size());
        assertEquals(flight, found.getFirst().header());
        assertEquals(List.of(inertia), found.getFirst().visible());
        assertEquals(2, found.getFirst().count());
        assertEquals(List.of(forces, armor), groups.filter(rows, "lock").getFirst().visible());
        assertTrue(groups.filter(rows, "absent").isEmpty());
        var restored = groups.filter(rows, "");
        assertEquals(List.of(feedback), restored.getFirst().visible());
        assertTrue(restored.get(1).visible().isEmpty());
        assertFalse(restored.getLast().expanded());
        groups.toggle(shield.moduleId());
        assertEquals(List.of(feedback), groups.filter(rows, "feedback").getFirst().visible());
        assertFalse(groups.filter(rows, "").getFirst().expanded());
        assertTrue(rows.stream().allMatch(option -> option.check() == 0));
    }

    @Test
    void foldsFollowTheGearAndFamilyAcrossNewRowsAndIdenticalTranslatedNames() {
        var groups = new PhaseModuleGroups();
        var first = row("LEGS:@flight", "", "Flight");
        var second = row("CHEST:@other", "", "Flight");
        var speed = row(first.moduleId(), "speed", "Speed");
        var glide = row(first.moduleId(), "elytra", "Glide");
        var bare = row("FEET:@dash", "", "Dash");
        groups.filter(List.of(first, speed, glide), "");
        groups.toggle(first.moduleId());
        var other = groups.filter(List.of(second, row(second.moduleId(), "speed", "Speed"),
                row(second.moduleId(), "lock", "Lock")), "");
        assertFalse(other.getFirst().expanded());
        var upgrade = row(first.moduleId(), "", "Phase flight");
        var current = groups.filter(List.of(bare, upgrade, glide, speed, row(first.moduleId(), "mode", "Mode")), "");
        assertEquals(0, current.getFirst().count());
        assertFalse(current.getFirst().expanded());
        assertTrue(current.getLast().expanded());
        assertEquals(3, current.getLast().count());
    }
}
