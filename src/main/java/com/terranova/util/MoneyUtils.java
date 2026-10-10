package com.terranova.util;

import java.math.BigDecimal;
import java.math.RoundingMode;

/** Rounding helpers for money and other 2-decimal values. */
public final class MoneyUtils {

    private MoneyUtils() {
    }

    public static double round2(double value) {
        return BigDecimal.valueOf(value).setScale(2, RoundingMode.HALF_UP).doubleValue();
    }

    public static double round1(double value) {
        return BigDecimal.valueOf(value).setScale(1, RoundingMode.HALF_UP).doubleValue();
    }
}
