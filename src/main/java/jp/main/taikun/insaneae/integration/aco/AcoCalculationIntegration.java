package jp.main.taikun.insaneae.integration.aco;

/** Queries ACO API v5 to avoid layering redundant calculation batching when ACO owns exact planning. */
public final class AcoCalculationIntegration {

    private AcoCalculationIntegration() {
    }

    public static boolean shouldDeferCalculationBatch() {
        return AcoV5Bridge.ownsExactCalculation();
    }
}
