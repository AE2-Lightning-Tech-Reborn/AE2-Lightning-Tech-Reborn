package com.moakiee.ae2lt.client.ldlib;

import static org.junit.jupiter.api.Assertions.assertEquals;

import org.junit.jupiter.api.Test;

/** Pins the left button column to the numbers of AE2's {@code VerticalButtonBar} and {@code common.json}. */
class LeftToolbarLayoutTest {
    @Test
    void stacksVisibleButtonsLikeAe2WithItsStyleAnchor() {
        // common.json: verticalToolbar { left: 3, top: 1 }; MARGIN 2, VERTICAL_SPACING 6, buttons 16px.
        var layout = LeftToolbar.layout(3, 1, new boolean[] {true, true, true});

        assertEquals(-15, layout.x()[0]);
        assertEquals(3, layout.y()[0]);
        assertEquals(25, layout.y()[1]);
        assertEquals(47, layout.y()[2]);
        // AE2: bounds = (anchorX - width - 2 * margin, anchorY, width + 2 * margin, currentY - anchorY)
        assertEquals(-17, layout.bounds().getX());
        assertEquals(1, layout.bounds().getY());
        assertEquals(20, layout.bounds().getWidth());
        assertEquals(2 + 3 * 22, layout.bounds().getHeight());
    }

    @Test
    void hiddenButtonsTakeNoSpaceAndLaterOnesMoveUp() {
        var layout = LeftToolbar.layout(3, 1, new boolean[] {true, false, true});

        assertEquals(3, layout.y()[0]);
        assertEquals(25, layout.y()[2]);
        assertEquals(2 + 2 * 22, layout.bounds().getHeight());
    }

    @Test
    void anEmptyColumnReportsNoExclusionZone() {
        var layout = LeftToolbar.layout(3, 1, new boolean[] {false, false});

        assertEquals(0, layout.bounds().getWidth());
        assertEquals(0, layout.bounds().getHeight());
    }
}
