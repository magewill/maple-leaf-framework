package cn.maple.core.framework.wrapper.mdc;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import java.util.concurrent.Callable;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/**
 * GXMdcWrapperThreadPoolTaskExecutor 单元测试与并发冒烟测试
 * 验证MDC上下文在Spring线程池中的传递、清理及并发批量执行
 */
class GXMdcWrapperThreadPoolTaskExecutorTest {
    private static final String TRACE_ID_KEY = "traceId";
    private static final String TRACE_ID_VALUE = "spring-trace-id";
    private GXMdcWrapperThreadPoolTaskExecutor executor;

    @BeforeEach
    void setUp() {
        MDC.clear();
        MDC.put(TRACE_ID_KEY, TRACE_ID_VALUE);
        executor = new GXMdcWrapperThreadPoolTaskExecutor();
        executor.setCorePoolSize(8);
        executor.setMaxPoolSize(16);
        executor.setQueueCapacity(1000);
        executor.initialize();
    }

    @AfterEach
    void tearDown() {
        executor.shutdown();
        MDC.clear();
    }

    @Test
    void testExecuteMdcPropagation() throws Exception {
        CountDownLatch latch = new CountDownLatch(1);
        executor.execute(() -> {
            assertEquals(TRACE_ID_VALUE, MDC.get(TRACE_ID_KEY));
            latch.countDown();
        });
        assertTrue(latch.await(2, TimeUnit.SECONDS));
    }

    @Test
    void testSubmitMdcPropagation() throws Exception {
        Future<String> future = executor.submit(() -> MDC.get(TRACE_ID_KEY));
        assertEquals(TRACE_ID_VALUE, future.get());
    }

    @Test
    void shouldPropagateMdcForSubmitRunnable() throws Exception {
        AtomicReference<String> captured = new AtomicReference<>();
        Future<?> future = executor.submit((Runnable) () -> captured.set(MDC.get(TRACE_ID_KEY)));

        future.get(5, TimeUnit.SECONDS);
        assertEquals(TRACE_ID_VALUE, captured.get());
    }

    @Test
    @SuppressWarnings("deprecation")
    void shouldPropagateMdcForExecuteWithStartTimeout() throws Exception {
        CountDownLatch latch = new CountDownLatch(1);
        executor.execute(() -> {
            assertEquals(TRACE_ID_VALUE, MDC.get(TRACE_ID_KEY));
            latch.countDown();
        }, 0L);

        assertTrue(latch.await(5, TimeUnit.SECONDS));
    }

    @Test
    void shouldPropagateMdcForSubmitCompletableCallableAndRunnable() throws Exception {
        assertEquals(TRACE_ID_VALUE, executor.submitCompletable(() -> MDC.get(TRACE_ID_KEY)).get(5, TimeUnit.SECONDS));

        AtomicReference<String> captured = new AtomicReference<>();
        Runnable runnable = () -> captured.set(MDC.get(TRACE_ID_KEY));
        executor.submitCompletable(runnable).get(5, TimeUnit.SECONDS);
        assertEquals(TRACE_ID_VALUE, captured.get());
    }

    @Test
    void shouldPropagateMdcToDependentCallbackOnWorkerThread() throws Exception {
        CountDownLatch started = new CountDownLatch(1);
        CountDownLatch release = new CountDownLatch(1);
        AtomicReference<String> callbackThread = new AtomicReference<>();
        CompletableFuture<String> base = executor.submitCompletable((Callable<String>) () -> {
            started.countDown();
            assertTrue(release.await(5, TimeUnit.SECONDS));
            return "value";
        });
        CompletableFuture<String> chained = base.thenApply(value -> {
            callbackThread.set(Thread.currentThread().getName());
            return MDC.get(TRACE_ID_KEY);
        });

        assertTrue(started.await(5, TimeUnit.SECONDS));
        release.countDown();
        assertEquals(TRACE_ID_VALUE, chained.get(5, TimeUnit.SECONDS));
        assertNotEquals(Thread.currentThread().getName(), callbackThread.get());
    }

    @Test
    void shouldNotOverrideExecuteWithStartTimeout() {
        assertThrows(NoSuchMethodException.class,
                () -> GXMdcWrapperThreadPoolTaskExecutor.class.getDeclaredMethod(
                        "execute", Runnable.class, long.class));
    }

    @Test
    @SuppressWarnings("deprecation")
    void shouldPreserveNullTaskValidationSemantics() {
        assertEquals("Runnable cannot be null",
                assertThrows(NullPointerException.class, () -> executor.execute((Runnable) null)).getMessage());
        assertEquals("Runnable cannot be null",
                assertThrows(NullPointerException.class, () -> executor.execute((Runnable) null, 0L)).getMessage());
        assertEquals("Runnable cannot be null",
                assertThrows(NullPointerException.class, () -> executor.submit((Runnable) null)).getMessage());
        assertEquals("Callable cannot be null",
                assertThrows(NullPointerException.class, () -> executor.submit((Callable<Object>) null)).getMessage());
        assertEquals("Runnable cannot be null",
                assertThrows(NullPointerException.class, () -> executor.submitCompletable((Runnable) null)).getMessage());
        assertEquals("Callable cannot be null",
                assertThrows(NullPointerException.class, () -> executor.submitCompletable((Callable<Object>) null)).getMessage());
    }

    @Test
    void testMdcContextCleanup() throws Exception {
        Future<?> future = executor.submit(() -> {
        });
        future.get();
        MDC.clear();
        assertNull(executor.submit(() -> MDC.get(TRACE_ID_KEY)).get());
    }

    @Test
    void shouldPropagateMdcForBulkExecute() throws Exception {
        int taskCount = 1000;
        CountDownLatch latch = new CountDownLatch(taskCount);
        for (int i = 0; i < taskCount; i++) {
            executor.execute(() -> {
                assertEquals(TRACE_ID_VALUE, MDC.get(TRACE_ID_KEY));
                latch.countDown();
            });
        }

        assertTrue(latch.await(10, TimeUnit.SECONDS));
    }
}
