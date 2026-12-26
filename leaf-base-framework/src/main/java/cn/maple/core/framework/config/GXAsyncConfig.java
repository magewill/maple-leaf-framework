package cn.maple.core.framework.config;

import cn.maple.core.framework.handler.GXAsyncExceptionHandler;
import cn.maple.core.framework.util.GXMdcThreadUtils;
import lombok.extern.log4j.Log4j2;
import org.slf4j.MDC;
import org.springframework.aop.interceptor.AsyncUncaughtExceptionHandler;
import org.springframework.aop.interceptor.SimpleAsyncUncaughtExceptionHandler;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.SimpleAsyncTaskExecutor;
import org.springframework.scheduling.annotation.AsyncConfigurer;
import org.springframework.scheduling.annotation.EnableAsync;

import java.util.concurrent.Executor;

/**
 * {@code @Async} 默认执行器配置。
 *
 * <p>执行器基于虚拟线程的 {@link SimpleAsyncTaskExecutor}，不限制并发度；每次提交任务时
 * 通过 {@link GXMdcThreadUtils} 传播提交线程的 MDC/TraceId，任务结束后恢复原上下文。
 * 异步未捕获异常优先委派给容器中的 {@link GXAsyncExceptionHandler}，缺失时回退到 Spring 的
 * {@link SimpleAsyncUncaughtExceptionHandler}。</p>
 *
 * <p>注意：Spring 只允许容器中存在一个 {@link AsyncConfigurer}；下游自定义
 * {@code AsyncConfigurer} 会与本配置冲突，需自行替换或关闭本配置。</p>
 */
@Log4j2
@Configuration(proxyBeanMethods = false)
@EnableAsync
public class GXAsyncConfig implements AsyncConfigurer {
    private static final AsyncUncaughtExceptionHandler FALLBACK_HANDLER = new SimpleAsyncUncaughtExceptionHandler();

    private final ObjectProvider<GXAsyncExceptionHandler> exceptionHandlerProvider;
    private final Executor asyncExecutor;

    public GXAsyncConfig(ObjectProvider<GXAsyncExceptionHandler> exceptionHandlerProvider) {
        this.exceptionHandlerProvider = exceptionHandlerProvider;
        this.asyncExecutor = createAsyncExecutor();
    }

    private static Executor createAsyncExecutor() {
        SimpleAsyncTaskExecutor executor = new SimpleAsyncTaskExecutor("maple-async-vt-");
        executor.setVirtualThreads(true);
        executor.setTaskDecorator(runnable -> GXMdcThreadUtils.wrap(runnable, MDC.getCopyOfContextMap()));
        return executor;
    }

    @Override
    public Executor getAsyncExecutor() {
        return asyncExecutor;
    }

    @Override
    public AsyncUncaughtExceptionHandler getAsyncUncaughtExceptionHandler() {
        return (ex, method, params) -> {
            AsyncUncaughtExceptionHandler handler = exceptionHandlerProvider.getIfAvailable();
            if (handler == null) {
                handler = FALLBACK_HANDLER;
            }
            handler.handleUncaughtException(ex, method, params);
        };
    }
}
