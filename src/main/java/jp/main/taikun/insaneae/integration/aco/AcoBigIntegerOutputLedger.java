package jp.main.taikun.insaneae.integration.aco;

import appeng.api.stacks.AEKey;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.math.BigInteger;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;

/** Soft-reflection adapter over ACO API v5 {@code AcoOutputLedger<AEKey>}. */
final class AcoBigIntegerOutputLedger implements PendingOutputLedger {

    private final Object delegate;
    private final Method add;
    private final Method drain;
    private final Method snapshot;
    private final Method isEmpty;
    private final Method clear;

    private AcoBigIntegerOutputLedger(
            final Object delegate,
            final Method add,
            final Method drain,
            final Method snapshot,
            final Method isEmpty,
            final Method clear) {
        this.delegate = delegate;
        this.add = add;
        this.drain = drain;
        this.snapshot = snapshot;
        this.isEmpty = isEmpty;
        this.clear = clear;
    }

    static Optional<PendingOutputLedger> tryCreate() {
        final Optional<Object> raw = AcoV5Bridge.createOutputLedgerRaw();
        if (raw.isEmpty()) {
            return Optional.empty();
        }
        try {
            final Object ledger = raw.get();
            final Class<?> type = Class.forName(
                    "com.syaru.ae2craftingoptimizer.v3.api.v5.AcoOutputLedger",
                    false,
                    AcoBigIntegerOutputLedger.class.getClassLoader());
            return Optional.of(new AcoBigIntegerOutputLedger(
                    ledger,
                    type.getMethod("add", Object.class, BigInteger.class),
                    type.getMethod("drain", Object.class, long.class),
                    type.getMethod("snapshot"),
                    type.getMethod("isEmpty"),
                    type.getMethod("clear")));
        } catch (final ReflectiveOperationException | LinkageError failure) {
            return Optional.empty();
        }
    }

    @Override
    public void add(final AEKey key, final BigInteger amount) {
        if (key == null || amount == null || amount.signum() <= 0) {
            return;
        }
        invoke(this.add, key, amount);
    }

    @Override
    public long drain(final AEKey key, final long maximum) {
        if (key == null || maximum <= 0L) {
            return 0L;
        }
        return (Long) invoke(this.drain, key, maximum);
    }

    @Override
    public Map<AEKey, BigInteger> snapshot() {
        final Map<?, ?> raw = (Map<?, ?>) invoke(this.snapshot);
        final Map<AEKey, BigInteger> out = new LinkedHashMap<>();
        if (raw != null) {
            for (final Map.Entry<?, ?> entry : raw.entrySet()) {
                if (entry.getKey() instanceof AEKey key && entry.getValue() instanceof BigInteger amt) {
                    out.put(key, amt);
                }
            }
        }
        return out;
    }

    @Override
    public boolean isEmpty() {
        return (Boolean) invoke(this.isEmpty);
    }

    @Override
    public void clear() {
        invoke(this.clear);
    }

    private Object invoke(final Method method, final Object... args) {
        try {
            return method.invoke(this.delegate, args);
        } catch (final IllegalAccessException ex) {
            throw new IllegalStateException("ACO v5 ledger method inaccessible: " + method, ex);
        } catch (final InvocationTargetException ex) {
            throw new IllegalStateException("ACO v5 ledger method failed: " + method, ex.getCause());
        }
    }
}
