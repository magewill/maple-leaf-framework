package cn.maple.core.framework.wrapper.mdc;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import java.util.Collection;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Future;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;

import static org.junit.jupiter.api.Assertions.*;

/**
 * GXMdcWrapperThreadPoolExecutor 单元测试与并发冒烟测试
 * 验证MDC上下文在线程池中的传递、清理及并发批量执行
 */
class GXMdcWrapperThreadPoolExecutorTest {
    private static final String TRACE_ID_KEY = "traceId";
    private static final String TRACE_ID_VALUE = "pool-trace-id";
    private GXMdcWrapperThreadPoolExecutor executor;

    @BeforeEach
    void setUp() {
        MDC.clear();
        MDC.put(TRACE_ID_KEY, TRACE_ID_VALUE);
        executor = new GXMdcWrapperThreadPoolExecutor(2, 4, 60, TimeUnit.SECONDS, new LinkedBlockingQueue<>());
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
        String result = future.get();
        assertEquals(TRACE_ID_VALUE, result);
    }

    @Test
    void shouldPropagateMdcForSubmitInvokeAllAndInvokeAny() throws Exception {
        assertEquals(TRACE_ID_VALUE, executor.submit(() -> MDC.get(TRACE_ID_KEY)).get());
        executor.submit((Runnable) () -> assertEquals(TRACE_ID_VALUE, MDC.get(TRACE_ID_KEY))).get();

        List<Callable<String>> tasks = List.of(
                () -> MDC.get(TRACE_ID_KEY),
                () -> MDC.get(TRACE_ID_KEY)
        );
        for (Future<String> future : executor.invokeAll(tasks)) {
            assertEquals(TRACE_ID_VALUE, future.get());
        }
        assertEquals(TRACE_ID_VALUE, executor.invokeAny(tasks));
        assertEquals(TRACE_ID_VALUE, executor.invokeAny(tasks, 2, TimeUnit.SECONDS));
    }

    @Test
    void shouldNotOverrideSubmitAndInvokeMethodsThatRouteThroughExecute() {
        assertThrows(NoSuchMethodException.class,
                () -> GXMdcWrapperThreadPoolExecutor.class.getDeclaredMethod("submit", Callable.class));
        assertThrows(NoSuchMethodException.class,
                () -> GXMdcWrapperThreadPoolExecutor.class.getDeclaredMethod("submit", Runnable.class));
        assertThrows(NoSuchMethodException.class,
                () -> GXMdcWrapperThreadPoolExecutor.class.getDeclaredMethod("invokeAll", Collection.class));
        assertThrows(NoSuchMethodException.class,
                () -> GXMdcWrapperThreadPoolExecutor.class.getDeclaredMethod("invokeAny", Collection.class));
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
