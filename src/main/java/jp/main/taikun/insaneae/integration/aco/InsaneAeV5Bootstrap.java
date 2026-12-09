package jp.main.taikun.insaneae.integration.aco;

import appeng.api.crafting.IPatternDetails;
import appeng.api.stacks.GenericStack;
import appeng.api.stacks.KeyCounter;
import com.mojang.logging.LogUtils;
import java.lang.reflect.Constructor;
import java.lang.reflect.InvocationHandler;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import java.math.BigInteger;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import jp.main.taikun.insaneae.crafting.IBigCraftingCapacity;
import jp.main.taikun.insaneae.quantum.IBulkCraftingProvider;
import org.slf4j.Logger;

/**
 * Registers InsaneAE's {@link IBigCraftingCapacity} (Contract 2) and {@link IBulkCraftingProvider}
 * (Contract 3) with ACO API v5 via pure JDK dynamic proxy (zero compile-time ACO dependency).
 * Call {@link #initialize()} once from {@code InsaneAE#commonSetup}.
 */
public final class InsaneAeV5Bootstrap {

    private static final Logger LOGGER = LogUtils.getLogger();

    private InsaneAeV5Bootstrap() {
    }

    public static void initialize() {
        final AcoV5Bridge.Handle handle = AcoV5Bridge.handle();
        if (handle == null) {
            return;
        }
        final boolean capOk = AcoV5Bridge.registerCapacityProvider(cpu ->
                cpu instanceof IBigCraftingCapacity cap ? cap.insaneae$exactStorageCapacity() : null);
        final boolean bulkOk = registerBulkSpiProxy(handle);
        LOGGER.info("InsaneAE: ACO API v5 bridge active (capacity={}, bulkSpi={})", capOk, bulkOk);
    }

    private static boolean registerBulkSpiProxy(final AcoV5Bridge.Handle handle) {
        try {
            final ClassLoader loader = InsaneAeV5Bootstrap.class.getClassLoader();
            final Class<?> modeEnum = Class.forName(
                    "com.syaru.ae2craftingoptimizer.v3.api.v5.AcoBatchAccountingMode", false, loader);
            final Class<?> prepClass = Class.forName(
                    "com.syaru.ae2craftingoptimizer.v3.api.v5.AcoBatchPreparation", false, loader);
            final Class<?> receiptClass = Class.forName(
                    "com.syaru.ae2craftingoptimizer.v3.api.v5.AcoBatchReceipt", false, loader);
            final Class<?> stateEnum = Class.forName(
                    "com.syaru.ae2craftingoptimizer.v3.api.v5.AcoBatchReceipt$State", false, loader);

            final Object modePerLogical = Enum.valueOf(modeEnum.asSubclass(Enum.class), "PER_LOGICAL_EXECUTION");
            final Object stateReady = Enum.valueOf(stateEnum.asSubclass(Enum.class), "READY");
            final Object stateCancelled = Enum.valueOf(stateEnum.asSubclass(Enum.class), "CANCELLED");

            final Constructor<?> prepCtor = prepClass.getConstructor(
                    UUID.class, BigInteger.class, String.class, Map.class, Map.class, Object.class);
            final Constructor<?> receiptCtor = receiptClass.getConstructor(
                    UUID.class, String.class, stateEnum, Map.class, String.class);

            final InvocationHandler handler = (proxy, method, args) -> switch (method.getName()) {
                case "equals" -> proxy == args[0];
                case "hashCode" -> System.identityHashCode(proxy);
                case "toString" -> "insaneae:bulk_provider";
                default -> dispatch(method, args, modePerLogical, prepCtor, receiptCtor, stateReady, stateCancelled);
            };
            final Object spiProxy = Proxy.newProxyInstance(
                    loader, new Class<?>[] {handle.batchTargetSpiType()}, handler);
            handle.registerBatchTarget().invoke(null, spiProxy);
            return true;
        } catch (final ReflectiveOperationException | RuntimeException failure) {
            LOGGER.warn("InsaneAE: failed to register IBulkCraftingProvider with ACO v5", failure);
            return false;
        }
    }

    private static Object dispatch(
            final Method method,
            final Object[] args,
            final Object modePerLogical,
            final Constructor<?> prepCtor,
            final Constructor<?> receiptCtor,
            final Object stateReady,
            final Object stateCancelled) throws ReflectiveOperationException {
        return switch (method.getName()) {
            case "id" -> "insaneae:bulk_provider";
            case "priority" -> 80;
            case "accountingMode" -> modePerLogical;
            case "resolveProviderOwnedTarget" -> Optional.empty();
            case "supports" -> args[0] instanceof IBulkCraftingProvider
                    && args[1] instanceof IPatternDetails;
            case "limitExecutions" -> {
                final Object req = args[0];
                final Object provider = req.getClass().getMethod("provider").invoke(req);
                final Object pattern = req.getClass().getMethod("pattern").invoke(req);
                final BigInteger offered = (BigInteger) req.getClass().getMethod("offeredExecutions").invoke(req);
                if (provider instanceof IBulkCraftingProvider bulk && pattern instanceof IPatternDetails details) {
                    final long cap = Math.max(0L, bulk.getBulkCapacity(details));
                    yield offered.min(BigInteger.valueOf(cap));
                }
                yield BigInteger.ZERO;
            }
            case "prepare" -> {
                final Object req = args[0];
                final Object provider = req.getClass().getMethod("provider").invoke(req);
                final Object pattern = req.getClass().getMethod("pattern").invoke(req);
                final UUID txId = (UUID) req.getClass().getMethod("transactionId").invoke(req);
                final BigInteger offered = (BigInteger) req.getClass().getMethod("offeredExecutions").invoke(req);
                if (!(provider instanceof IBulkCraftingProvider bulk) || !(pattern instanceof IPatternDetails details)) {
                    yield Optional.empty();
                }
                final long cap = Math.min(bulk.getBulkCapacity(details),
                        offered.min(BigInteger.valueOf(Long.MAX_VALUE)).longValueExact());
                if (cap <= 0L) {
                    yield Optional.empty();
                }
                final BigInteger count = BigInteger.valueOf(cap);
                final Map<Object, BigInteger> inputs = new LinkedHashMap<>();
                for (final IPatternDetails.IInput in : details.getInputs()) {
                    if (in != null && in.getPossibleInputs().length > 0) {
                        final GenericStack gs = in.getPossibleInputs()[0];
                        inputs.merge(gs.what(), BigInteger.valueOf(gs.amount())
                                .multiply(BigInteger.valueOf(in.getMultiplier())).multiply(count), BigInteger::add);
                    }
                }
                final Map<Object, BigInteger> outputs = new LinkedHashMap<>();
                for (final GenericStack out : details.getOutputs()) {
                    if (out != null) {
                        outputs.merge(out.what(), BigInteger.valueOf(out.amount()).multiply(count), BigInteger::add);
                    }
                }
                yield Optional.of(prepCtor.newInstance(
                        txId, count, "insaneae:" + details.getDefinition() + ":" + cap, inputs, outputs, null));
            }
            case "commit" -> {
                final Object req = args[0];
                final Object prep = args[1];
                final IBulkCraftingProvider bulk =
                        (IBulkCraftingProvider) req.getClass().getMethod("provider").invoke(req);
                final IPatternDetails details =
                        (IPatternDetails) req.getClass().getMethod("pattern").invoke(req);
                final UUID txId = (UUID) prep.getClass().getMethod("transactionId").invoke(prep);
                final String digest = (String) prep.getClass().getMethod("payloadDigest").invoke(prep);
                final long times = ((BigInteger) prep.getClass().getMethod("acceptedExecutions").invoke(prep))
                        .longValueExact();
                final IPatternDetails.IInput[] slots = details.getInputs();
                final KeyCounter[] holders = new KeyCounter[slots.length];
                for (int i = 0; i < slots.length; i++) {
                    holders[i] = new KeyCounter();
                    if (slots[i] != null && slots[i].getPossibleInputs().length > 0) {
                        final GenericStack gs = slots[i].getPossibleInputs()[0];
                        holders[i].add(gs.what(), Math.multiplyExact(gs.amount() * slots[i].getMultiplier(), times));
                    }
                }
                final long done = bulk.pushPatternBulk(details, holders, times);
                final Map<?, ?> expected =
                        (Map<?, ?>) prep.getClass().getMethod("aggregateExpectedOutputs").invoke(prep);
                yield receiptCtor.newInstance(
                        txId,
                        digest,
                        done == times ? stateReady : stateCancelled,
                        done == times ? expected : Map.of(),
                        "insaneae:bulk:" + done + "/" + times);
            }
            case "queryReceipt" -> Optional.empty();
            case "acknowledgeReceipt" -> true;
            case "cancelTransaction" -> false;
            default -> null;
        };
    }
}
