package com.moakiee.ae2lt.item;

import java.util.List;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.*;

class SmartFilterPathTest {
    @Test
    void validPathsParseEscapesAndListIndices() {
        assertEquals(List.of("foo"), SmartFilterItem.path("foo"));
        assertEquals(List.of("a.b", 0, "n"), SmartFilterItem.path("a\\.b[0].n"));
        assertEquals(List.of("a[0]", 2, 3, "x\\y"), SmartFilterItem.path("a\\[0][2][3].x\\\\y"));
        assertEquals(List.of("a", "b", "c", "d", "e", "f", "g", "h", "i", "j", "k", "l"),
                SmartFilterItem.path("a.b.c.d.e.f.g.h.i.j.k.l"));
    }

    @Test
    void malformedPathsThrowIllegalArgumentException() {
        for (String bad : List.of(
                "",
                ".a",
                "a.",
                "a..b",
                "a\\",
                "a.b\\",
                "a[0",
                "a[]",
                "a[-1]",
                "a[x]",
                "[0]",
                "a[0]b",
                "a.b.c.d.e.f.g.h.i.j.k.l.m"
        )) {
            assertThrows(IllegalArgumentException.class, () -> SmartFilterItem.path(bad),
                    "Expected IllegalArgumentException for path: " + bad);
        }
    }
}
