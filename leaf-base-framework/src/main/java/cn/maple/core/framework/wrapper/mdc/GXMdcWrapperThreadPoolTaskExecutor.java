package cn.maple.core.framework.wrapper.mdc;

import cn.maple.core.framework.util.GXMdcThreadUtils;
import org.slf4j.MDC;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.Objects;
import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Future;

/**
 * 在提交入口为任务包装 MDC 上下文的 Spring {@link ThreadPoolTaskExecutor}。
 *
 * <p>仅覆写 {@link #execute(Runnable)} 以及 Spring 7 中不经过 {@code execute(Runnable)} 的
 * {@link #submit(Runnable)}、{@link #submit(Callable)} 作为 MDC 包装入口。
 * {@code execute(Runnable, long)} 与两个 {@code submitCompletable} 的接口默认实现均委托回
 * {@link #execute(Runnable)}，由该入口统一包装一次；两个 {@code submitCompletable} 仅保留
 * 空值校验覆写，不再重复包装。</p>
 *
 * <p>通过 {@link #getThreadPoolExecutor()} 直接访问底层执行器提交任务会绕过本包装器，
 * 此类调用需自行通过 {@link GXMdcThreadUtils} 包装。</p>
 */
public class GXMdcWrapperThreadPoolTaskExecutor extends ThreadPoolTaskExecutor {
    @Override
    public void execute(Runnable task) {
        super.execute(GXMdcThreadUtils.wrap(task, MDC.getCopyOfContextMap()));
    }

    @Override
    public <T> Future<T> submit(Callable<T> task) {
        return super.submit(GXMdcThreadUtils.wrap(task, MDC.getCopyOfContextMap()));
    }

    @Override
    public Future<?> submit(Runnable task) {
        return super.submit(GXMdcThreadUtils.wrap(task, MDC.getCopyOfContextMap()));
    }

    @Override
    public CompletableFuture<Void> submitCompletable(Runnable task) {
        Objects.requireNonNull(task, "Runnable cannot be null");
        return super.submitCompletable(task);
    }

    @Override
    public <T> CompletableFuture<T> submitCompletable(Callable<T> task) {
        Objects.requireNonNull(task, "Callable cannot be null");
        return super.submitCompletable(task);
    }
}
