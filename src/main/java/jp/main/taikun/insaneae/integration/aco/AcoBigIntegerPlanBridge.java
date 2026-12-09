package jp.main.taikun.insaneae.integration.aco;

import appeng.api.crafting.IPatternDetails;
import appeng.api.networking.IGrid;
import appeng.api.networking.crafting.ICraftingPlan;
import appeng.api.networking.crafting.ICraftingProvider;
import appeng.blockentity.crafting.IMolecularAssemblerSupportedPattern;
import appeng.me.service.CraftingService;
import java.lang.reflect.Method;
import java.math.BigInteger;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.atomic.AtomicReference;
import jp.main.taikun.insaneae.quantum.IBulkCraftingProvider;

/** Reads ACO API v5 {@code AcoPlanView} via soft reflection without compile-time dependency. */
public final class AcoBigIntegerPlanBridge {

    private static final AtomicReference<ViewMethods> METHODS = new AtomicReference<>();
    private static final ViewMethods UNAVAILABLE = new ViewMethods(null, null, null);

    private AcoBigIntegerPlanBridge() {
    }

    public static Optional<Plan> inspect(final ICraftingPlan plan) {
        if (plan == null) {
            return Optional.empty();
        }
        final Optional<Object> rawView = AcoV5Bridge.inspectPlanRaw(plan);
        if (rawView.isEmpty()) {
            return Optional.empty();
        }
        final ViewMethods methods = viewMethods(rawView.get().getClass());
        if (methods.exactBytes() == null) {
            return Optional.empty();
        }
        try {
            final Object view = rawView.get();
            final BigInteger exactBytes = (BigInteger) methods.exactBytes().invoke(view);
            final boolean simulation = (boolean) methods.simulation().invoke(view);
            final Map<?, ?> rawMap = (Map<?, ?>) methods.patternTimes().invoke(view);
            final Map<IPatternDetails, BigInteger> patternTimes = new LinkedHashMap<>();
            if (rawMap != null) {
                for (final Map.Entry<?, ?> entry : rawMap.entrySet()) {
                    if (entry.getKey() instanceof IPatternDetails p && entry.getValue() instanceof BigInteger n) {
                        patternTimes.put(p, n);
                    }
                }
            }
            return Optional.of(new Plan(exactBytes, simulation, patternTimes));
        } catch (final ReflectiveOperationException | RuntimeException failure) {
            return Optional.empty();
        }
    }

    public static boolean supportsQuantumCpu(final Plan plan) {
        if (plan == null || plan.simulation() || plan.patternTimes().isEmpty()) {
            return false;
        }
        for (final Map.Entry<IPatternDetails, BigInteger> entry : plan.patternTimes().entrySet()) {
            final BigInteger amount = entry.getValue();
            if (entry.getKey() == null || amount == null || amount.signum() <= 0
                    || !(entry.getKey() instanceof IMolecularAssemblerSupportedPattern)) {
                return false;
            }
        }
        return true;
    }

    public static boolean supportsQuantumCpu(final Plan plan, final IGrid grid) {
        if (!supportsQuantumCpu(plan) || grid == null
                || !(grid.getCraftingService() instanceof CraftingService service)) {
            return false;
        }
        for (final IPatternDetails details : plan.patternTimes().keySet()) {
            boolean hasBulkProvider = false;
            for (final ICraftingProvider provider : service.getProviders(details)) {
                if (provider instanceof IBulkCraftingProvider) {
                    hasBulkProvider = true;
                    break;
                }
            }
            if (!hasBulkProvider) {
                return false;
            }
        }
        return true;
    }

    private static ViewMethods viewMethods(final Class<?> viewClass) {
        final ViewMethods cached = METHODS.get();
        if (cached != null) {
            return cached;
        }
        ViewMethods resolved;
        try {
            resolved = new ViewMethods(
                    viewClass.getMethod("exactBytes"),
                    viewClass.getMethod("patternTimes"),
                    viewClass.getMethod("simulation"));
        } catch (final ReflectiveOperationException failure) {
            resolved = UNAVAILABLE;
        }
        METHODS.compareAndSet(null, resolved);
        return resolved;
    }

    public record Plan(
            BigInteger exactBytes,
            boolean simulation,
            Map<IPatternDetails, BigInteger> patternTimes) {
        public Plan {
            if (exactBytes == null || exactBytes.signum() < 0) {
                throw new IllegalArgumentException("exactBytes must not be negative");
            }
            patternTimes = Map.copyOf(patternTimes);
        }
    }

    private record ViewMethods(Method exactBytes, Method patternTimes, Method simulation) {
    }
}
