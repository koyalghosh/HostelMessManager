package com.hostelmess.legacy;

import java.math.BigDecimal;
import java.math.RoundingMode;

/**
 * Legacy scholarship helpers retained for historical reference.
 *
 * TRAP / DEAD CODE: {@link #calculateSportsQuotaDiscount(BigDecimal)} is NEVER called
 * anywhere else in this codebase. Requirements extractors must not treat it as an
 * active business rule.
 */
public class LegacyScholarshipCalculator {

    private static final BigDecimal SPORTS_QUOTA_PERCENT = new BigDecimal("0.15");

    /**
     * Dead / unused method. Returns 15% of the given fee as a fictional sports-quota discount.
     * Do not wire this into mess billing or room allocation — it is intentionally unused.
     */
    public BigDecimal calculateSportsQuotaDiscount(BigDecimal feeAmount) {
        if (feeAmount == null || feeAmount.signum() <= 0) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        return feeAmount.multiply(SPORTS_QUOTA_PERCENT).setScale(2, RoundingMode.HALF_UP);
    }

    /** Also unused: academic merit discount placeholder. */
    public BigDecimal calculateMeritDiscount(BigDecimal feeAmount, double gpa) {
        if (gpa < 8.5) {
            return BigDecimal.ZERO.setScale(2, RoundingMode.HALF_UP);
        }
        return feeAmount.multiply(new BigDecimal("0.10")).setScale(2, RoundingMode.HALF_UP);
    }
}
