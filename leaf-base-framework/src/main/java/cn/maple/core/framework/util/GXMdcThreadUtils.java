package cn.maple.core.framework.util;

import org.slf4j.MDC;

import java.util.Collections;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.ThreadFactory;
import java.util.function.BiConsumer;
import java.util.function.BiFunction;
import java.util.function.Consumer;
import java.util.function.Function;
import java.util.function.Supplier;

/**
 * MDC 上下文传播工具。
 *
 * <p>包装器会在创建时快照传入的上下文（不影响调用方后续修改），执行时设置 MDC 并在缺失 traceId 时生成，
 * 结束后在 {@code finally} 中清理并恢复执行线程原上下文（异常路径同样恢复）。
 * 传入的上下文为 {@code null} 时，任务执行期间会清空 MDC。</p>
 */
@SuppressWarnings("unused")
public class GXMdcThreadUtils {
    private static final ThreadFactory DEFAULT_VIRTUAL_THREAD_FACTORY = Thread.ofVirtual().name("mdc-context-vt-", 0).factory();

    private static final Executor DEFAULT_ASYNC_EXECUTOR = runnable -> {
        Thread thread = DEFAULT_VIRTUAL_THREAD_FACTORY.newThread(runnable);
        thread.start();
    };

    private GXMdcThreadUtils() {
        throw new AssertionError("Utility class, cannot be instantiated");
    }

    public static void setTraceIdIfAbsent() {
        GXTraceIdContextUtils.setTraceIdIfAbsent();
    }

    /**
     * 获取当前 MDC 的不可变快照。
     *
     * @return 不可变快照；当前 MDC 为空时返回 {@code null}
     */
    public static Map<String, String> getMdcContext() {
        Map<String, String> context = MDC.getCopyOfContextMap();
        if (context == null || context.isEmpty()) {
            return null;
        }
        return Map.copyOf(context);
    }

    /**
     * 包装可抛异常的 {@link Callable}。
     *
     * @param callable 目标任务，不可为 null
     * @param context  MDC 上下文快照；为 {@code null} 时任务执行期间清空 MDC
     */
    public static <T> Callable<T> wrap(final Callable<T> callable, final Map<String, String> context) {
        Objects.requireNonNull(callable, "Callable cannot be null");
        final Map<String, String> contextSnapshot = snapshotContext(context);
        return () -> {
            final Map<String, String> originalContext = MDC.getCopyOfContextMap();
            try {
                applyContext(contextSnapshot);
                return callable.call();
            } finally {
                restoreOriginalContext(originalContext);
            }
        };
    }

    /**
     * 包装 {@link Runnable}。
     *
     * @param runnable 目标任务，不可为 null
     * @param context  MDC 上下文快照；为 {@code null} 时任务执行期间清空 MDC
     */
    public static Runnable wrap(final Runnable runnable, final Map<String, String> context) {
        Objects.requireNonNull(runnable, "Runnable cannot be null");
        final Map<String, String> contextSnapshot = snapshotContext(context);
        return () -> executeWithContext(contextSnapshot, () -> {
            runnable.run();
            return null;
        });
    }

    /**
     * 使用给定上下文替换当前 MDC；{@code null} 表示清空。
     */
    public static void restoreMdcContext(Map<String, String> context) {
        if (context == null) {
            MDC.clear();
        } else {
            MDC.setContextMap(context);
        }
    }

    /**
     * 包装 {@link Supplier}。
     */
    public static <T> Supplier<T> wrapSupplier(final Supplier<T> supplier, final Map<String, String> context) {
        Objects.requireNonNull(supplier, "Supplier cannot be null");
        final Map<String, String> contextSnapshot = snapshotContext(context);
        return () -> executeWithContext(contextSnapshot, supplier);
    }

    public static <T> CompletableFuture<T> supplyAsync(Supplier<T> supplier) {
        Map<String, String> context = getMdcContext();
        return CompletableFuture.supplyAsync(wrapSupplier(supplier, context), DEFAULT_ASYNC_EXECUTOR);
    }

    public static <T> CompletableFuture<T> supplyAsync(Supplier<T> supplier, Executor executor) {
        Map<String, String> context = getMdcContext();
        return CompletableFuture.supplyAsync(wrapSupplier(supplier, context), executor);
    }

    public static CompletableFuture<Void> runAsync(Runnable runnable) {
        Map<String, String> context = getMdcContext();
        return CompletableFuture.runAsync(wrap(runnable, context), DEFAULT_ASYNC_EXECUTOR);
    }

    public static CompletableFuture<Void> runAsync(Runnable runnable, Executor executor) {
        Map<String, String> context = getMdcContext();
        return CompletableFuture.runAsync(wrap(runnable, context), executor);
    }

    public static <T, R> Function<T, R> contextWrapper(Function<T, R> function) {
        Objects.requireNonNull(function, "Function cannot be null");
        Map<String, String> context = getMdcContext();
        return contextWrapper(function, context);
    }

    public static <T, R> Function<T, R> contextWrapper(Function<T, R> function, Map<String, String> context) {
        Objects.requireNonNull(function, "Function cannot be null");
        final Map<String, String> contextSnapshot = snapshotContext(context);
        return input -> executeWithContext(contextSnapshot, () -> function.apply(input));
    }

    public static <T> Consumer<T> consumerWrapper(Consumer<T> consumer) {
        Objects.requireNonNull(consumer, "Consumer cannot be null");
        Map<String, String> context = getMdcContext();
        return consumerWrapper(consumer, context);
    }

    public static <T> Consumer<T> consumerWrapper(Consumer<T> consumer, Map<String, String> context) {
        Objects.requireNonNull(consumer, "Consumer cannot be null");
        final Map<String, String> contextSnapshot = snapshotContext(context);
        return input -> executeWithContext(contextSnapshot, () -> {
            consumer.accept(input);
            return null;
        });
    }

    public static <T, U, R> BiFunction<T, U, R> biFunctionWrapper(BiFunction<T, U, R> function) {
        Objects.requireNonNull(function, "BiFunction cannot be null");
        return biFunctionWrapper(function, getMdcContext());
    }

    public static <T, U, R> BiFunction<T, U, R> biFunctionWrapper(BiFunction<T, U, R> function, Map<String, String> context) {
        Objects.requireNonNull(function, "BiFunction cannot be null");
        final Map<String, String> contextSnapshot = snapshotContext(context);
        return (left, right) -> executeWithContext(contextSnapshot, () -> function.apply(left, right));
    }

    public static <T, U> BiConsumer<T, U> biConsumerWrapper(BiConsumer<T, U> consumer) {
        Objects.requireNonNull(consumer, "BiConsumer cannot be null");
        return biConsumerWrapper(consumer, getMdcContext());
    }

    public static <T, U> BiConsumer<T, U> biConsumerWrapper(BiConsumer<T, U> consumer, Map<String, String> context) {
        Objects.requireNonNull(consumer, "BiConsumer cannot be null");
        final Map<String, String> contextSnapshot = snapshotContext(context);
        return (left, right) -> executeWithContext(contextSnapshot, () -> {
            consumer.accept(left, right);
            return null;
        });
    }

    private static Map<String, String> snapshotContext(final Map<String, String> context) {
        if (context == null) {
            return null;
        }
        return Collections.unmodifiableMap(new HashMap<>(context));
    }

    private static void applyContext(final Map<String, String> context) {
        if (context == null) {
            MDC.clear();
        } else {
            MDC.setContextMap(context);
        }
        setTraceIdIfAbsent();
    }

    private static void restoreOriginalContext(final Map<String, String> originalContext) {
        MDC.clear();
        if (originalContext != null) {
            MDC.setContextMap(originalContext);
        }
    }

    private static <T> T executeWithContext(final Map<String, String> context, final Supplier<T> action) {
        final Map<String, String> originalContext = MDC.getCopyOfContextMap();
        try {
            applyContext(context);
            return action.get();
        } finally {
            restoreOriginalContext(originalContext);
        }
    }
}
