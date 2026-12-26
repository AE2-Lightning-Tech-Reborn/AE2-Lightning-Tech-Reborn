package com.moakiee.ae2lt.logic.tianshu.terminal;

import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class ExperienceBalanceTest {
    @Test void boundariesAndRemainders() {
        long total = 0;
        for (int i = 0; i <= ExperienceBalance.MAX_LEVEL; i++) {
            int cost = i < 15 ? 7+2*i : i < 30 ? 37+5*(i-15) : 112+9*(i-30);
            assertEquals(total,ExperienceBalance.start(i));
            assertEquals(cost,ExperienceBalance.capacity(i));
            assertEquals(i,ExperienceBalance.level(total));
            assertEquals(i,ExperienceBalance.level(total+cost-1));
            assertEquals(total+cost-1,ExperienceBalance.points(i,(cost-1f)/cost));
            total+=cost;
        }
        assertEquals(ExperienceBalance.MAX_LEVEL,ExperienceBalance.level(Integer.MAX_VALUE));
        assertEquals(1395,ExperienceBalance.start(30));
        assertEquals(30970,ExperienceBalance.start(100));
        assertEquals(1524720,ExperienceBalance.start(600));
        float progress=50f/107;
        long old=ExperienceBalance.points(29,progress);
        assertEquals(57,ExperienceBalance.target(29,progress,"top",30)-old);
        assertEquals(107,ExperienceBalance.target(29,progress,"out1",0)-old);
        assertEquals(old,ExperienceBalance.target(29,progress,"to",29));
        assertEquals(6,ExperienceBalance.target(10,0.99f,"in10",0));
    }

    @Test void modifiersScaleLevelsInBothDirections() {
        int[] keys = {ExperienceBalance.modifiers(false, false), ExperienceBalance.modifiers(true, false),
                ExperienceBalance.modifiers(false, true), ExperienceBalance.modifiers(true, true)};
        int[] factors = {1, 5, 10, 50};
        float progress = 25f / ExperienceBalance.capacity(600);
        for (int i = 0; i < keys.length; i++) {
            for (int base : new int[]{1, 10}) {
                for (int sign : new int[]{-1, 1}) {
                    String op = (sign < 0 ? "in" : "out") + base;
                    int delta = base * sign * factors[i];
                    assertEquals(delta, ExperienceBalance.levelDelta(op, keys[i]));
                    assertEquals(ExperienceBalance.start(600 + delta) + 25,
                            ExperienceBalance.target(600, progress, op, -1, keys[i]));
                }
            }
        }
    }

    @Test void boostedStepsRespectLimitsAndLeaveAbsoluteTargetsAlone() {
        int both = ExperienceBalance.modifiers(true, true);
        assertEquals(6, ExperienceBalance.target(29, 50f/107, "in10", 20, both));
        assertEquals(ExperienceBalance.start(ExperienceBalance.MAX_LEVEL),
                ExperienceBalance.target(ExperienceBalance.MAX_LEVEL - 1, 0, "out10", 0, both));
        assertEquals(ExperienceBalance.start(30), ExperienceBalance.target(30, 0, "out10", 0, 4));
        for (String op : new String[]{"allIn", "allOut", "top", "to"}) {
            assertEquals(0, ExperienceBalance.levelDelta(op, both));
            assertEquals(ExperienceBalance.target(29, 0, op, 30), ExperienceBalance.target(29, 0, op, 30, both));
        }
    }

    @Test void outOfRangeLevelsNeverProduceNegativeRemaindersOrTargets() {
        int above = ExperienceBalance.MAX_LEVEL + 500;
        long down = ExperienceBalance.target(above, 0.5f, "in10", 0);
        assertEquals(ExperienceBalance.start(ExperienceBalance.MAX_LEVEL), down);
        long downFar = ExperienceBalance.target(above, 0.5f, "in10", 0, ExperienceBalance.modifiers(true, true));
        assertTrue(downFar >= 0 && downFar <= Integer.MAX_VALUE);
        assertEquals(ExperienceBalance.start(ExperienceBalance.MAX_LEVEL), downFar);
        assertEquals(0, ExperienceBalance.target(-5, 0.5f, "in1", 0));
        assertEquals(ExperienceBalance.start(1), ExperienceBalance.target(0, 0f, "out1", 0));
    }

    @Test void floatProgressRoundTripsExactlyAtHighAndMaxLevels() {
        for (int level : new int[]{0, 15, 16, 30, 31, 600, 10000, ExperienceBalance.MAX_LEVEL}) {
            int cap = ExperienceBalance.capacity(level);
            for (int pt : new int[]{0, 1, cap / 3, cap / 2, cap - 1}) {
                float progress = (float) pt / (float) cap;
                assertEquals(ExperienceBalance.start(level) + pt, ExperienceBalance.points(level, progress),
                        "level=" + level + " pt=" + pt);
            }
        }
    }
}
