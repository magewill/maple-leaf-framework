package cn.maple.core.framework.wrapper.mdc;

import cn.maple.core.framework.util.GXMdcThreadUtils;
import org.slf4j.MDC;

import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.CancellationException;
import java.util.concurrent.CompletionException;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ForkJoinPool;
import java.util.concurrent.ForkJoinTask;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.function.Predicate;

/**
 * 在提交入口为任务包装 MDC 上下文的 {@link ForkJoinPool}。
 *
 * <p>已传播 MDC 的入口：{@link #execute(Runnable)}、{@link #submit(Runnable)}、
 * {@link #submit(Runnable, Object)}、{@link #submit(Callable)}、{@link #invokeAll(Collection)}、
 * {@link #invokeAll(Collection, long, TimeUnit)}、{@link #invokeAny(Collection)}、
 * {@link #invokeAny(Collection, long, TimeUnit)}。</p>
 *
 * <p>未传播 MDC 的继承入口：{@link #execute(ForkJoinTask)}、{@link #submit(ForkJoinTask)}、
 * {@link #invoke(ForkJoinTask)}；调用方应改用 Runnable/Callable 提交入口，
 * 或显式通过 {@link GXMdcThreadUtils#wrap(Callable, Map)} / {@link GXMdcThreadUtils#wrap(Runnable, Map)}
 * 包装任务后再提交。</p>
 */
public class GXMdcWrapperForkJoinPool extends ForkJoinPool {
    public GXMdcWrapperForkJoinPool() {
        super();
    }

    public GXMdcWrapperForkJoinPool(int parallelism) {
        super(parallelism);
    }

    public GXMdcWrapperForkJoinPool(int parallelism, ForkJoinWorkerThreadFactory factory,
                                    Thread.UncaughtExceptionHandler handler, boolean asyncMode) {
        super(parallelism, factory, handler, asyncMode);
    }

    public GXMdcWrapperForkJoinPool(int parallelism, ForkJoinWorkerThreadFactory factory,
                                    Thread.UncaughtExceptionHandler handler, boolean asyncMode,
                                    int corePoolSize, int maximumPoolSize, int minimumRunnable,
                                    Predicate<? super ForkJoinPool> saturate, long keepAliveTime, TimeUnit unit) {
        super(parallelism, factory, handler, asyncMode, corePoolSize, maximumPoolSize, minimumRunnable,
                saturate, keepAliveTime, unit);
    }

    @Override
    public void execute(Runnable task) {
        super.execute(GXMdcThreadUtils.wrap(task, MDC.getCopyOfContextMap()));
    }

    @Override
    public <T> ForkJoinTask<T> submit(Runnable task, T result) {
        return super.submit(GXMdcThreadUtils.wrap(task, MDC.getCopyOfContextMap()), result);
    }

    @Override
    public <T> ForkJoinTask<T> submit(Callable<T> task) {
        return super.submit(GXMdcThreadUtils.wrap(task, MDC.getCopyOfContextMap()));
    }

    @Override
    public ForkJoinTask<?> submit(Runnable task) {
        return super.submit(GXMdcThreadUtils.wrap(task, MDC.getCopyOfContextMap()));
    }

    @Override
    public <T> List<Future<T>> invokeAll(Collection<? extends Callable<T>> tasks) {
        Objects.requireNonNull(tasks, "Tasks collection cannot be null");
        try {
            return super.invokeAll(wrapTasks(tasks, MDC.getCopyOfContextMap()));
        } catch (Exception e) {
            // JDK 21 的 ForkJoinPool.invokeAll(Collection) 不声明受检异常，JDK 25 起声明 InterruptedException；
            // 使用 Exception 统一捕获以同时兼容两套 JDK API（release 21 下 catch InterruptedException 会编译失败）。
            if (e instanceof RuntimeException runtimeException) {
                throw runtimeException;
            }
            if (e instanceof InterruptedException interruptedException) {
                Thread.currentThread().interrupt();
                final CancellationException cancellationException = new CancellationException("Interrupted while invoking all tasks");
                cancellationException.initCause(interruptedException);
                throw cancellationException;
            }
            throw new CompletionException(e);
        }
    }

    @Override
    public <T> List<Future<T>> invokeAll(Collection<? extends Callable<T>> tasks, long timeout, TimeUnit unit)
            throws InterruptedException {
        Objects.requireNonNull(tasks, "Tasks collection cannot be null");
        Objects.requireNonNull(unit, "TimeUnit cannot be null");
        return super.invokeAll(wrapTasks(tasks, MDC.getCopyOfContextMap()), timeout, unit);
    }

    @Override
    public <T> T invokeAny(Collection<? extends Callable<T>> tasks) throws InterruptedException, ExecutionException {
        Objects.requireNonNull(tasks, "Tasks collection cannot be null");
        return super.invokeAny(wrapTasks(tasks, MDC.getCopyOfContextMap()));
    }

    @Override
    public <T> T invokeAny(Collection<? extends Callable<T>> tasks, long timeout, TimeUnit unit)
            throws InterruptedException, ExecutionException, TimeoutException {
        Objects.requireNonNull(tasks, "Tasks collection cannot be null");
        Objects.requireNonNull(unit, "TimeUnit cannot be null");
        return super.invokeAny(wrapTasks(tasks, MDC.getCopyOfContextMap()), timeout, unit);
    }

    private static <T> List<Callable<T>> wrapTasks(Collection<? extends Callable<T>> tasks, Map<String, String> context) {
        return tasks.stream()
                .map(task -> GXMdcThreadUtils.wrap(task, context))
                .toList();
    }
}
