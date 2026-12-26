package cn.maple.core.framework.config;

import cn.maple.core.framework.handler.GXAsyncExceptionHandler;
import cn.maple.core.framework.util.GXTraceIdContextUtils;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.aop.interceptor.AsyncUncaughtExceptionHandler;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.scheduling.annotation.Async;

import java.lang.reflect.Method;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.Executor;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GXAsyncConfigTest {
    @Test
    void getAsyncExecutorUsesVirtualThreads() throws Exception {
        GXAsyncConfig config = new GXAsyncConfig(mock(ObjectProvider.class));
        Executor executor = config.getAsyncExecutor();
        CompletableFuture<Boolean> future = new CompletableFuture<>();

        executor.execute(() -> future.complete(Thread.currentThread().isVirtual()));

        assertTrue(future.get(5, TimeUnit.SECONDS));
    }

    @Test
    void asyncExecutorPropagatesMdcContextToWorkerThread() throws Exception {
        GXAsyncConfig config = new GXAsyncConfig(mock(ObjectProvider.class));
        Executor executor = config.getAsyncExecutor();
        CompletableFuture<String> observed = new CompletableFuture<>();

        MDC.put("biz-user", "alice");
        try {
            executor.execute(() -> observed.complete(MDC.get("biz-user")));
        } finally {
            MDC.clear();
        }

        assertEquals("alice", observed.get(5, TimeUnit.SECONDS));
        assertNull(MDC.get("biz-user"));
    }

    @Test
    void asyncProxyPropagatesTraceIdToAnnotatedMethod() throws Exception {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.register(GXAsyncConfig.class, AsyncTarget.class);
            context.refresh();
            AsyncTarget target = context.getBean(AsyncTarget.class);

            GXTraceIdContextUtils.putTraceId("proxy-trace");
            try {
                target.runAndCapture();

                assertEquals("proxy-trace", target.awaitTraceId(5, TimeUnit.SECONDS));
            } finally {
                GXTraceIdContextUtils.clearTraceId();
            }
        }
    }

    @Test
    void getAsyncExecutorReturnsSharedExecutorInstance() {
        GXAsyncConfig config = new GXAsyncConfig(mock(ObjectProvider.class));

        assertSame(config.getAsyncExecutor(), config.getAsyncExecutor());
    }

    @Test
    void asyncExceptionHandlerFallsBackWhenCustomHandlerUnavailable() throws Exception {
        ObjectProvider<GXAsyncExceptionHandler> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(null);
        GXAsyncConfig config = new GXAsyncConfig(provider);
        AsyncUncaughtExceptionHandler handler = config.getAsyncUncaughtExceptionHandler();
        Method method = GXAsyncConfigTest.class.getDeclaredMethod("sampleMethod", String.class);

        assertDoesNotThrow(() -> handler.handleUncaughtException(new RuntimeException("async"), method, "value"));
    }

    @Test
    void asyncExceptionHandlerDelegatesToCustomHandlerWhenAvailable() throws Exception {
        GXAsyncExceptionHandler customHandler = mock(GXAsyncExceptionHandler.class);
        ObjectProvider<GXAsyncExceptionHandler> provider = mock(ObjectProvider.class);
        when(provider.getIfAvailable()).thenReturn(customHandler);
        GXAsyncConfig config = new GXAsyncConfig(provider);
        AsyncUncaughtExceptionHandler handler = config.getAsyncUncaughtExceptionHandler();
        RuntimeException exception = new RuntimeException("async");
        Method method = GXAsyncConfigTest.class.getDeclaredMethod("sampleMethod", String.class);

        handler.handleUncaughtException(exception, method, "value");

        verify(customHandler).handleUncaughtException(exception, method, new Object[]{"value"});
    }

    @SuppressWarnings("unused")
    private void sampleMethod(String value) {
    }

    static class AsyncTarget {
        private final CompletableFuture<String> capturedTraceId = new CompletableFuture<>();

        @Async
        public void runAndCapture() {
            capturedTraceId.complete(GXTraceIdContextUtils.getNullableTraceId());
        }

        String awaitTraceId(long timeout, TimeUnit unit) throws Exception {
            return capturedTraceId.get(timeout, unit);
        }
    }
}
