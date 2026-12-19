package cn.maple.core.framework.wrapper.mdc;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import static org.junit.jupiter.api.Assertions.*;

/**
 * GXMdcWrapperThreadPoolTaskExecutor 单元测试与性能测试
 * 验证MDC上下文在Spring线程池中的传递、清理及性能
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
    void shouldPropagateMdcForExecuteWithStartTimeout() throws Exception {
        CountDownLatch latch = new CountDownLatch(1);
        executor.execute(() -> {
            assertEquals(TRACE_ID_VALUE, MDC.get(TRACE_ID_KEY));
            latch.countDown();
        }, 0L);

        assertTrue(latch.await(2, TimeUnit.SECONDS));
    }

    @Test
    void shouldPropagateMdcForSubmitCompletableAndDependentCallback() throws Exception {
        assertEquals(TRACE_ID_VALUE, executor.submitCompletable(() -> MDC.get(TRACE_ID_KEY)).get());
        assertEquals(TRACE_ID_VALUE,
                executor.submitCompletable(() -> "value").thenApply(value -> MDC.get(TRACE_ID_KEY)).get());
        AtomicBoolean runnableExecuted = new AtomicBoolean(false);
        executor.submitCompletable(() -> runnableExecuted.set(TRACE_ID_VALUE.equals(MDC.get(TRACE_ID_KEY)))).get();
        assertTrue(runnableExecuted.get());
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
