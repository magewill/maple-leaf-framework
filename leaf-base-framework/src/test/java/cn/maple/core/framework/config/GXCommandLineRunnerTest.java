package cn.maple.core.framework.config;

import cn.maple.core.framework.config.aware.GXApplicationContextSingleton;
import cn.maple.core.framework.service.GXCommandLineRunnerService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.context.ApplicationContext;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GXCommandLineRunnerTest {
    private ApplicationContext originalApplicationContext;
    private AnnotationConfigApplicationContext context;

    @BeforeEach
    void setUp() {
        originalApplicationContext = GXApplicationContextSingleton.INSTANCE.getApplicationContext();
        GXApplicationContextSingleton.INSTANCE.clearApplicationContext();
    }

    @AfterEach
    void tearDown() {
        if (context != null) {
            context.close();
        }
        GXApplicationContextSingleton.INSTANCE.clearApplicationContext();
        if (originalApplicationContext != null) {
            GXApplicationContextSingleton.INSTANCE.setApplicationContext(originalApplicationContext);
        }
    }

    @Test
    void executesStartupServicesWhenContextAvailable() throws Exception {
        AtomicBoolean firstInvoked = new AtomicBoolean(false);
        AtomicBoolean secondInvoked = new AtomicBoolean(false);
        context = new AnnotationConfigApplicationContext();
        context.registerBean("firstService", GXCommandLineRunnerService.class, () -> () -> firstInvoked.set(true));
        context.registerBean("secondService", GXCommandLineRunnerService.class, () -> () -> secondInvoked.set(true));
        context.refresh();
        GXApplicationContextSingleton.INSTANCE.setApplicationContext(context);

        new GXCommandLineRunner().run();

        assertTrue(firstInvoked.get());
        assertTrue(secondInvoked.get());
    }

    @Test
    void runsStartupServicesInParallelOnVirtualThreads() throws Exception {
        CountDownLatch bothStarted = new CountDownLatch(2);
        AtomicInteger active = new AtomicInteger(0);
        AtomicInteger peakConcurrency = new AtomicInteger(0);
        AtomicBoolean allVirtual = new AtomicBoolean(true);
        GXCommandLineRunnerService service = () -> {
            int current = active.incrementAndGet();
            peakConcurrency.accumulateAndGet(current, Math::max);
            if (!Thread.currentThread().isVirtual()) {
                allVirtual.set(false);
            }
            bothStarted.countDown();
            try {
                if (!bothStarted.await(5, TimeUnit.SECONDS)) {
                    throw new IllegalStateException("startup services did not run in parallel");
                }
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } finally {
                active.decrementAndGet();
            }
        };
        context = new AnnotationConfigApplicationContext();
        context.registerBean("firstService", GXCommandLineRunnerService.class, () -> service);
        context.registerBean("secondService", GXCommandLineRunnerService.class, () -> service);
        context.refresh();
        GXApplicationContextSingleton.INSTANCE.setApplicationContext(context);

        new GXCommandLineRunner().run();

        assertTrue(allVirtual.get());
        assertEquals(2, peakConcurrency.get());
    }

    @Test
    void failureInOneServiceDoesNotPreventOtherServicesOrFailStartup() throws Exception {
        AtomicBoolean healthyServiceInvoked = new AtomicBoolean(false);
        context = new AnnotationConfigApplicationContext();
        context.registerBean("failingService", GXCommandLineRunnerService.class, () -> () -> {
            throw new IllegalStateException("startup boom");
        });
        context.registerBean("healthyService", GXCommandLineRunnerService.class, () -> () -> healthyServiceInvoked.set(true));
        context.refresh();
        GXApplicationContextSingleton.INSTANCE.setApplicationContext(context);

        assertDoesNotThrow(() -> new GXCommandLineRunner().run());
        assertTrue(healthyServiceInvoked.get());
    }

    @Test
    void skipsExecutionWhenNoServiceBeanExists() {
        context = new AnnotationConfigApplicationContext();
        context.refresh();
        GXApplicationContextSingleton.INSTANCE.setApplicationContext(context);

        assertDoesNotThrow(() -> new GXCommandLineRunner().run());
    }

    @Test
    void skipsExecutionWhenApplicationContextIsNotRegistered() {
        assertDoesNotThrow(() -> new GXCommandLineRunner().run());
    }
}
