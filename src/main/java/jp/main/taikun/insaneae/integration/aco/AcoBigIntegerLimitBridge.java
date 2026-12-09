package jp.main.taikun.insaneae.integration.aco;

import java.math.BigInteger;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;

/** Queries ACO API v5 for the exact 10^1024 crafting limit without compile-time dependency. */
public final class AcoBigIntegerLimitBridge {

    private static final int SCIENTIFIC_SIGNIFICANT_DIGITS = 4;
    private static final AtomicReference<Optional<BigInteger>> CACHED_LIMIT = new AtomicReference<>();

    private AcoBigIntegerLimitBridge() {
    }

    public static Optional<BigInteger> maximumSupportedAmount() {
        final Optional<BigInteger> cached = CACHED_LIMIT.get();
        if (cached != null) {
            return cached;
        }
        final Optional<BigInteger> resolved = AcoV5Bridge.maximumSupportedAmount();
        CACHED_LIMIT.compareAndSet(null, resolved);
        return CACHED_LIMIT.get();
    }

    public static Optional<String> theoreticalMaximumDisplay() {
        final Optional<BigInteger> maximum = maximumSupportedAmount();
        return maximum.map(AcoBigIntegerLimitBridge::formatTheoreticalMaximum);
    }

    static String formatTheoreticalMaximum(final BigInteger maximum) {
        if (maximum == null || maximum.signum() <= 0) {
            throw new IllegalArgumentException("maximum must be positive");
        }
        final String decimal = maximum.toString();
        boolean allNines = true;
        for (int index = 0; index < decimal.length(); index++) {
            if (decimal.charAt(index) != '9') {
                allNines = false;
                break;
            }
        }
        if (allNines) {
            return "10^" + decimal.length() + " - 1 B";
        }
        final int significantDigits = Math.min(SCIENTIFIC_SIGNIFICANT_DIGITS, decimal.length());
        String fraction = decimal.substring(1, significantDigits);
        while (fraction.endsWith("0")) {
            fraction = fraction.substring(0, fraction.length() - 1);
        }
        final String mantissa = fraction.isEmpty()
                ? decimal.substring(0, 1)
                : decimal.substring(0, 1) + "." + fraction;
        return mantissa + " × 10^" + (decimal.length() - 1) + " B";
    }
}
