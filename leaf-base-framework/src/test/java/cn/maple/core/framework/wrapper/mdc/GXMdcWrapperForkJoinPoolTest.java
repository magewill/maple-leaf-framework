package cn.maple.core.framework.wrapper.mdc;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;

import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.*;

/**
 * GXMdcWrapperForkJoinPool 单元测试与并发冒烟测试
 * 验证MDC上下文在ForkJoinPool中的传递、清理及并发批量执行
 */
class GXMdcWrapperForkJoinPoolTest {
    private static final String TRACE_ID_KEY = "traceId";
    private static final String CUSTOM_MDC_KEY = "customKey";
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
    void shouldPropagateMdcForSubmitRunnableAndResult() throws Exception {
        AtomicReference<String> captured = new AtomicReference<>();
        pool.submit((Runnable) () -> captured.set(MDC.get(TRACE_ID_KEY))).get(5, TimeUnit.SECONDS);
        assertEquals(TRACE_ID_VALUE, captured.get());

        AtomicReference<String> capturedWithResult = new AtomicReference<>();
        String result = pool.submit((Runnable) () -> capturedWithResult.set(MDC.get(TRACE_ID_KEY)), "ok")
                .get(5, TimeUnit.SECONDS);
        assertEquals("ok", result);
        assertEquals(TRACE_ID_VALUE, capturedWithResult.get());
    }

    @Test
    void shouldPropagateMdcForTimedInvokeAll() throws Exception {
        List<Callable<String>> tasks = List.of(
                () -> MDC.get(TRACE_ID_KEY),
                () -> MDC.get(TRACE_ID_KEY)
        );

        for (Future<String> future : pool.invokeAll(tasks, 5, TimeUnit.SECONDS)) {
            assertEquals(TRACE_ID_VALUE, future.get(5, TimeUnit.SECONDS));
        }
    }

    @Test
    void shouldPreserveEmptyAndNullArgumentSemantics() {
        List<Callable<String>> tasks = List.of(() -> TRACE_ID_VALUE);
        List<Callable<String>> nullElementTasks = Collections.singletonList(null);

        assertTrue(pool.invokeAll(List.of()).isEmpty());
        assertThrows(IllegalArgumentException.class, () -> pool.invokeAny(List.of()));
        assertThrows(NullPointerException.class,
                () -> pool.invokeAll((Collection<? extends Callable<String>>) null));
        assertThrows(NullPointerException.class, () -> pool.invokeAll(tasks, 5, null));
        assertThrows(NullPointerException.class, () -> pool.invokeAll(nullElementTasks));
        assertThrows(NullPointerException.class,
                () -> pool.invokeAny((Collection<? extends Callable<String>>) null));
        assertThrows(NullPointerException.class, () -> pool.invokeAny(tasks, 5, null));
    }

    @Test
    void shouldSnapshotMdcAtSubmissionTime() throws Exception {
        MDC.put(CUSTOM_MDC_KEY, "submitted");
        CountDownLatch blockerStarted = new CountDownLatch(1);
        CountDownLatch releaseBlocker = new CountDownLatch(1);
        try (GXMdcWrapperForkJoinPool singlePool = new GXMdcWrapperForkJoinPool(1)) {
            Future<String> blocker = singlePool.submit(() -> {
                blockerStarted.countDown();
                assertTrue(releaseBlocker.await(5, TimeUnit.SECONDS));
                return MDC.get(CUSTOM_MDC_KEY);
            });
            assertTrue(blockerStarted.await(5, TimeUnit.SECONDS));
            Future<String> submitted = singlePool.submit(() -> MDC.get(CUSTOM_MDC_KEY));
            MDC.put(CUSTOM_MDC_KEY, "changed");
            releaseBlocker.countDown();

            assertEquals("submitted", blocker.get(5, TimeUnit.SECONDS));
            assertEquals("submitted", submitted.get(5, TimeUnit.SECONDS));
        } finally {
            MDC.remove(CUSTOM_MDC_KEY);
        }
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
