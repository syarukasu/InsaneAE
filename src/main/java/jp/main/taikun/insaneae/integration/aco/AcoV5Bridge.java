package jp.main.taikun.insaneae.integration.aco;

import com.mojang.logging.LogUtils;
import java.lang.reflect.Method;
import java.math.BigInteger;
import java.util.Optional;
import java.util.function.Function;
import net.minecraftforge.fml.ModList;
import org.slf4j.Logger;

/**
 * Reflection-only holder for ACO 3.x API v5 ({@code com.syaru.ae2craftingoptimizer.unified.AcoV5}).
 * Keeps ACO strictly optional with zero compile-time dependency and clean fallback when absent.
 */
public final class AcoV5Bridge {

    private static final Logger LOGGER = LogUtils.getLogger();
    private static final String ACO_MOD_ID = "ae2_crafting_optimizer";
    private static final String ACO_V5_CLASS = "com.syaru.ae2craftingoptimizer.unified.AcoV5";
    private static final int MIN_API_VERSION = 5;

    private static volatile Handle cached;

    private AcoV5Bridge() {
    }

    public static boolean isAvailable() {
        return handle() != null;
    }

    public static boolean isUnifiedEngineActive() {
        final Handle h = handle();
        if (h == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(h.isEnabled().invoke(null));
        } catch (final ReflectiveOperationException | RuntimeException failure) {
            return false;
        }
    }

    public static boolean ownsExactCalculation() {
        final Handle h = handle();
        if (h == null) {
            return false;
        }
        try {
            return Boolean.TRUE.equals(h.ownsExactCalculation().invoke(null));
        } catch (final ReflectiveOperationException | RuntimeException failure) {
            return false;
        }
    }

    public static Optional<BigInteger> maximumSupportedAmount() {
        final Handle h = handle();
        if (h == null || !isUnifiedEngineActive()) {
            return Optional.empty();
        }
        try {
            final Object value = h.maximumSupportedAmount().invoke(null);
            if (value instanceof BigInteger big && big.signum() > 0) {
                return Optional.of(big);
            }
            return Optional.empty();
        } catch (final ReflectiveOperationException | RuntimeException failure) {
            return Optional.empty();
        }
    }

    public static Optional<Object> inspectPlanRaw(final Object craftingPlan) {
        final Handle h = handle();
        if (h == null || craftingPlan == null) {
            return Optional.empty();
        }
        try {
            final Object raw = h.inspectPlan().invoke(null, craftingPlan);
            if (raw instanceof Optional<?> opt && opt.isPresent()) {
                return Optional.of(opt.get());
            }
            return Optional.empty();
        } catch (final ReflectiveOperationException | RuntimeException failure) {
            return Optional.empty();
        }
    }

    public static Optional<Object> createOutputLedgerRaw() {
        final Handle h = handle();
        if (h == null || !isUnifiedEngineActive()) {
            return Optional.empty();
        }
        try {
            return Optional.ofNullable(h.createOutputLedger().invoke(null));
        } catch (final ReflectiveOperationException | RuntimeException failure) {
            return Optional.empty();
        }
    }

    public static boolean registerCapacityProvider(final Function<Object, BigInteger> provider) {
        final Handle h = handle();
        if (h == null || provider == null) {
            return false;
        }
        try {
            h.registerCapacityProvider().invoke(null, provider);
            return true;
        } catch (final ReflectiveOperationException | RuntimeException failure) {
            LOGGER.warn("InsaneAE: failed to register IBigCraftingCapacity with ACO v5", failure);
            return false;
        }
    }

    static Handle handle() {
        Handle h = cached;
        if (h != null) {
            return h.available() ? h : null;
        }
        synchronized (AcoV5Bridge.class) {
            if (cached != null) {
                return cached.available() ? cached : null;
            }
            cached = resolve();
            return cached.available() ? cached : null;
        }
    }

    private static Handle resolve() {
        if (!ModList.get().isLoaded(ACO_MOD_ID)) {
            return Handle.UNAVAILABLE;
        }
        try {
            final ClassLoader loader = AcoV5Bridge.class.getClassLoader();
            final Class<?> api = Class.forName(ACO_V5_CLASS, false, loader);
            final int version = api.getField("API_VERSION").getInt(null);
            if (version < MIN_API_VERSION) {
                LOGGER.info("InsaneAE: ACO API v{} is older than v{}; keeping local fallback", version, MIN_API_VERSION);
                return Handle.UNAVAILABLE;
            }
            final Class<?> spiType = Class.forName(
                    "com.syaru.ae2craftingoptimizer.v3.api.v5.AcoBatchTargetSpi", false, loader);
            return new Handle(
                    true,
                    api.getMethod("isEnabled"),
                    api.getMethod("ownsExactCalculation"),
                    api.getMethod("maximumSupportedAmount"),
                    api.getMethod("inspectPlan", Object.class),
                    api.getMethod("createOutputLedger"),
                    api.getMethod("registerCapacityProvider", Function.class),
                    api.getMethod("registerBatchTarget", spiType),
                    spiType);
        } catch (final ReflectiveOperationException | LinkageError unavailable) {
            LOGGER.debug("InsaneAE: ACO API v5 unavailable; using local implementation");
            return Handle.UNAVAILABLE;
        }
    }

    record Handle(
            boolean available,
            Method isEnabled,
            Method ownsExactCalculation,
            Method maximumSupportedAmount,
            Method inspectPlan,
            Method createOutputLedger,
            Method registerCapacityProvider,
            Method registerBatchTarget,
            Class<?> batchTargetSpiType) {
        static final Handle UNAVAILABLE = new Handle(false, null, null, null, null, null, null, null, null);
    }
}
