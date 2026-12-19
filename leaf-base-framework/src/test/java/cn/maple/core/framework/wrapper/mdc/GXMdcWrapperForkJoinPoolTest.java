package cn.maple.core.framework.wrapper.mdc;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * GXMdcWrapperForkJoinPool 单元测试与性能测试
 * 验证MDC上下文在ForkJoinPool中的传递、清理及性能
 */
class GXMdcWrapperForkJoinPoolTest {
    private static final String TRACE_ID_KEY = "traceId";
    private static final String TRACE_ID_VALUE = "forkjoin-trace-id";
    private GXMdcWrapperForkJoinPool pool;

    @BeforeEach
    void setUp() {
        MDC.clear();
        MDC.put(TRACE_ID_KEY, TRACE_ID_VALUE);
        pool = new GXMdcWrapperForkJoinPool(4);
    }

    @AfterEach
    void tearDown() {
        pool.shutdown();
        MDC.clear();
    }

    @Test
    void testExecuteMdcPropagation() throws Exception {
        CountDownLatch latch = new CountDownLatch(1);
        pool.execute(() -> {
            assertEquals(TRACE_ID_VALUE, MDC.get(TRACE_ID_KEY));
            latch.countDown();
        });
        assertTrue(latch.await(2, TimeUnit.SECONDS));
    }

    @Test
    void testSubmitMdcPropagation() throws Exception {
        Future<String> future = pool.submit(() -> MDC.get(TRACE_ID_KEY));
        assertEquals(TRACE_ID_VALUE, future.get());
    }

    @Test
    void testInvokeAllMdcPropagation() throws Exception {
        List<Callable<String>> tasks = List.of(
                () -> MDC.get(TRACE_ID_KEY),
                () -> MDC.get(TRACE_ID_KEY)
        );

        List<Future<String>> futures = pool.invokeAll(tasks);

        for (Future<String> future : futures) {
            assertEquals(TRACE_ID_VALUE, future.get());
        }
    }

    @Test
    void shouldPropagateMdcForInvokeAny() throws Exception {
        List<Callable<String>> tasks = List.of(() -> MDC.get(TRACE_ID_KEY));

        assertEquals(TRACE_ID_VALUE, pool.invokeAny(tasks));
        assertEquals(TRACE_ID_VALUE, pool.invokeAny(tasks, 2, TimeUnit.SECONDS));
    }

    @Test
    void shouldSupportAdvancedConstructorAndPropagateMdc() throws Exception {
        try (GXMdcWrapperForkJoinPool advancedPool = new GXMdcWrapperForkJoinPool(
                2, GXMdcWrapperForkJoinPool.defaultForkJoinWorkerThreadFactory, null, false,
                1, 4, 1, null, 60, TimeUnit.SECONDS)) {
            assertEquals(TRACE_ID_VALUE, advancedPool.submit(() -> MDC.get(TRACE_ID_KEY)).get());
        }
    }

    @Test
    void testMdcContextCleanup() throws Exception {
        Future<?> future = pool.submit(() -> {
        });
        future.get();
        MDC.clear();
        assertNull(pool.submit(() -> MDC.get(TRACE_ID_KEY)).get());
    }

    @Test
    void shouldPropagateMdcForBulkExecute() throws Exception {
        int taskCount = 1000;
        CountDownLatch latch = new CountDownLatch(taskCount);
        for (int i = 0; i < taskCount; i++) {
            pool.execute(() -> {
                assertEquals(TRACE_ID_VALUE, MDC.get(TRACE_ID_KEY));
                latch.countDown();
            });
        }

        assertTrue(latch.await(10, TimeUnit.SECONDS));
    }
}
