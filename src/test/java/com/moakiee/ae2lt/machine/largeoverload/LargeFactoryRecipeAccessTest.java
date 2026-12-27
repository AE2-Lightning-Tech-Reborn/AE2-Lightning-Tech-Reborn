package com.moakiee.ae2lt.machine.largeoverload;

import static org.junit.jupiter.api.Assertions.*;
import static com.moakiee.ae2lt.machine.largeoverload.LargeFactoryRecipeAccess.Process.*;

import java.util.EnumSet;
import java.util.Set;
import net.minecraft.resources.ResourceLocation;
import org.junit.jupiter.api.Test;

class LargeFactoryRecipeAccessTest {
    @Test
    void processCoresFollowLoadedMods() {
        for (int mask = 0; mask < 8; mask++) {
            var mods = new java.util.HashSet<String>();
            var expected = EnumSet.of(SIMULATION, ASSEMBLY, CATALYZER);
            if ((mask & 1) != 0) {
                mods.add("neoecoae");
                expected.add(INTEGRATED_WORKSTATION);
            }
            if ((mask & 2) != 0) {
                mods.add("ae2cs");
                expected.addAll(EnumSet.of(CRYSTAL_AGGREGATOR, CRYSTAL_PULVERIZER,
                        CRYSTAL_INFUSER, PULSE_CENTRIFUGE, RESONATING_AGGREGATOR_FACTORY));
            }
            if ((mask & 4) != 0) {
                mods.add("extendedae");
            }
            var actual = EnumSet.noneOf(LargeFactoryRecipeAccess.Process.class);
            for (var process : LargeFactoryRecipeAccess.Process.values()) {
                if (process.hasProcessCore() && process.enabled(mods::contains)) actual.add(process);
            }
            assertEquals(expected, actual, mods.toString());
        }
    }

    @Test
    void ordinaryBaseTypesNeedNoProcessCore() {
        for (var core : new LargeFactoryComponent[]{LargeFactoryComponent.CORE_T1, LargeFactoryComponent.CORE_T2,
                LargeFactoryComponent.CORE_T3, LargeFactoryComponent.CORE_T4}) {
            var access = new LargeFactoryRecipeAccess(core, Set.of());
            assertTrue(access.allows(OVERLOAD));
            assertTrue(access.allows(REACTION));
            assertFalse(access.allows(CATALYZER));
            assertFalse(access.allows(FIRMAMENT));
        }
    }

    @Test
    void unlockingOneCrystalProcessDoesNotUnlockOtherProcessesFromTheSameMod() {
        var processes = EnumSet.of(CRYSTAL_AGGREGATOR, CRYSTAL_PULVERIZER,
                CRYSTAL_INFUSER, PULSE_CENTRIFUGE, RESONATING_AGGREGATOR_FACTORY);
        for (var unlocked : processes) {
            var access = new LargeFactoryRecipeAccess(LargeFactoryComponent.CORE_T2, Set.of(unlocked));
            for (var candidate : processes) assertEquals(unlocked == candidate && candidate.enabled(), access.allows(candidate.type()));
            assertFalse(access.allows(new ResourceLocation("ae2cs:unknown_recipe")));
        }
    }

    @Test
    void crystalScienceProvidesFiveIndependentProcesses() {
        var processes = EnumSet.allOf(LargeFactoryRecipeAccess.Process.class);
        processes.removeIf(process -> !process.type().getNamespace().equals("ae2cs"));
        assertEquals(EnumSet.of(CRYSTAL_AGGREGATOR, CRYSTAL_PULVERIZER,
                CRYSTAL_INFUSER, PULSE_CENTRIFUGE, RESONATING_AGGREGATOR_FACTORY), processes);
    }

    @Test
    void addonProcessCoresRequireTheirAddonMod() {
        assertTrue(SIMULATION.enabled(mod -> false));
        assertTrue(ASSEMBLY.enabled(mod -> false));
        assertTrue(CATALYZER.enabled(mod -> false));
        assertFalse(INTEGRATED_WORKSTATION.enabled(mod -> false));
        assertTrue(INTEGRATED_WORKSTATION.enabled("neoecoae"::equals));
        assertFalse(CRYSTAL_AGGREGATOR.enabled(mod -> false));
        assertTrue(CRYSTAL_AGGREGATOR.enabled("ae2cs"::equals));
        assertFalse(CRYSTAL_PULVERIZER.enabled(mod -> false));
        assertTrue(CRYSTAL_PULVERIZER.enabled("ae2cs"::equals));
        assertTrue(OVERLOAD.enabled(mod -> false));
        assertTrue(FIRMAMENT.enabled(mod -> false));
    }

    @Test
    void firmamentCoreIgnoresEveryProcessUnlockIncludingOrdinaryBaseTypes() {
        var access = new LargeFactoryRecipeAccess(LargeFactoryComponent.FIRMAMENT_CORE,
                EnumSet.allOf(LargeFactoryRecipeAccess.Process.class));
        for (var process : LargeFactoryRecipeAccess.Process.values()) {
            assertEquals(process == FIRMAMENT, access.allows(process), process.name());
        }
        assertFalse(new LargeFactoryRecipeAccess(LargeFactoryComponent.CORE_T4, Set.of(FIRMAMENT))
                .allows(FIRMAMENT));
    }

    @Test
    void accessSnapshotIsImmutableAndRejectsNonCoreComponents() {
        var mutable = EnumSet.of(SIMULATION);
        var access = new LargeFactoryRecipeAccess(LargeFactoryComponent.CORE_T1, mutable);
        mutable.add(ASSEMBLY);
        assertFalse(access.allows(ASSEMBLY));
        assertThrows(UnsupportedOperationException.class, () -> access.unlocked().clear());
        assertThrows(IllegalArgumentException.class,
                () -> new LargeFactoryRecipeAccess(LargeFactoryComponent.PROCESS_CORE_HATCH, Set.of()));
    }
}
