package com.moakiee.ae2lt.client.widgets;

import com.moakiee.thunderbolt.core.storage.big.BigAmounts;
import java.math.BigDecimal;
import java.math.BigInteger;
import java.math.RoundingMode;

/** Numeric conversions shared by native and LDLib quantity inputs, independent of their page limits. */
public final class AmountInputValues {
    private static final int MAX_INTEGER_DIGITS = 4933;
    private static final int MAX_SCALE = 5000;

    private AmountInputValues() {
    }

    public static BigInteger toStorage(BigDecimal value, long amountPerUnit, RoundingMode rounding) {
        var units = value.multiply(BigDecimal.valueOf(amountPerUnit));
        if (units.precision() - (long) units.scale() > MAX_INTEGER_DIGITS || units.scale() > MAX_SCALE) {
            throw new ArithmeticException("Amount exceeds decimal input bounds");
        }
        return units.setScale(0, rounding).toBigIntegerExact();
    }

    public static BigDecimal toDisplay(BigInteger amount, long amountPerUnit) {
        // AE2 key units are powers of ten, so this conversion is exact.
        return new BigDecimal(amount).divide(BigDecimal.valueOf(amountPerUnit));
    }

    public static boolean withinBitLimit(BigInteger amount) {
        return amount.bitLength() <= BigAmounts.MAX_BITS;
    }
}
