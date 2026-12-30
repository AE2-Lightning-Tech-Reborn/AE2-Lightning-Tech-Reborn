package com.moakiee.ae2lt.integration.emi;

import static org.junit.jupiter.api.Assertions.assertEquals;

import com.moakiee.ae2lt.integration.jei.category.LargeOverloadFactoryCategory;
import org.junit.jupiter.api.Test;

class EmiLargeOverloadFactoryLayoutTest {
    @Test
    void baseRecipesKeepExactStandardHeight() {
        assertEquals(3, EmiLargeOverloadFactoryRecipe.inputGridRows(1));
        assertEquals(3, EmiLargeOverloadFactoryRecipe.inputGridRows(9));
        assertEquals(1, EmiLargeOverloadFactoryRecipe.outputGridRows(1));
        assertEquals(2, EmiLargeOverloadFactoryRecipe.outputGridRows(4));
        assertEquals(LargeOverloadFactoryCategory.HEIGHT, EmiLargeOverloadFactoryRecipe.computeHeight(1, 1));
        assertEquals(LargeOverloadFactoryCategory.HEIGHT, EmiLargeOverloadFactoryRecipe.computeHeight(9, 4));
    }

    @Test
    void extendedRecipesGrowDirectlyBySlotRows() {
        assertEquals(4, EmiLargeOverloadFactoryRecipe.inputGridRows(10));
        assertEquals(4, EmiLargeOverloadFactoryRecipe.inputGridRows(12));
        assertEquals(5, EmiLargeOverloadFactoryRecipe.inputGridRows(13));
        assertEquals(3, EmiLargeOverloadFactoryRecipe.outputGridRows(6));
        assertEquals(4, EmiLargeOverloadFactoryRecipe.outputGridRows(8));

        // 12 inputs (4 rows) + 6 outputs (3 rows) -> 1 extra row (+18px).
        assertEquals(LargeOverloadFactoryCategory.HEIGHT + 18,
                EmiLargeOverloadFactoryRecipe.computeHeight(12, 6));
        // 9 inputs (3 rows) + 8 outputs (4 rows) -> 1 extra row (+18px).
        assertEquals(LargeOverloadFactoryCategory.HEIGHT + 18,
                EmiLargeOverloadFactoryRecipe.computeHeight(9, 8));
        // 15 inputs (5 rows) + 8 outputs (4 rows) -> 2 extra rows (+36px).
        assertEquals(LargeOverloadFactoryCategory.HEIGHT + 36,
                EmiLargeOverloadFactoryRecipe.computeHeight(15, 8));
    }
}
