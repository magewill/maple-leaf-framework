package cn.maple.core.framework.config;

import cn.maple.core.framework.exception.GXBusinessException;
import cn.maple.core.framework.service.GXCommandLineRunnerService;
import cn.maple.core.framework.util.GXSpringContextUtils;
import lombok.extern.log4j.Log4j2;
import org.springframework.boot.CommandLineRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 应用启动完成后执行 {@link GXCommandLineRunnerService} 实现的启动任务。
 *
 * <p>所有启动任务在独立的虚拟线程中<b>并行</b>执行，不保证执行顺序，也不保证按 Bean
 * 顺序启动；单个任务抛出的异常（含 {@link Error}）会被捕获并计入失败数，仅输出 ERROR/WARN
 * 日志，不阻止应用启动。等待所有任务最多 {@value #TIMEOUT_MINUTES} 分钟，超时会尝试
 * 中断未完成任务并抛出 {@link GXBusinessException} 使启动失败；不响应中断的任务仍可能在
 * 后台继续执行。</p>
 *
 * <p>本类通过 {@code @Order(Integer.MAX_VALUE)} 在其余 {@link CommandLineRunner} 之后执行。</p>
 */
@Component
@Log4j2
@Order(Integer.MAX_VALUE)
public class GXCommandLineRunner implements CommandLineRunner {
    private static final long TIMEOUT_MINUTES = 10;

    @Override
    public void run(String... args) throws Exception {
        Map<String, GXCommandLineRunnerService> commandLineRunnerServiceBeans =
                GXSpringContextUtils.getBeans(GXCommandLineRunnerService.class);

        if (commandLineRunnerServiceBeans.isEmpty()) {
            log.info("No GXCommandLineRunnerService bean found, skip startup tasks");
            return;
        }

        log.info("Starting {} startup task(s)", commandLineRunnerServiceBeans.size());
        AtomicInteger successCount = new AtomicInteger(0);
        AtomicInteger failCount = new AtomicInteger(0);
        CountDownLatch latch = new CountDownLatch(commandLineRunnerServiceBeans.size());
        List<Thread> taskThreads = new ArrayList<>(commandLineRunnerServiceBeans.size());

        commandLineRunnerServiceBeans.forEach((beanName, service) -> {
            try {
                Thread taskThread = Thread.ofVirtual().name("maple-startup-task-" + beanName).start(() -> {
                    try {
                        log.debug("Executing startup task: {}", beanName);
                        service.run();
                        successCount.incrementAndGet();
                        log.debug("Startup task succeeded: {}", beanName);
                    } catch (Throwable e) {
                        failCount.incrementAndGet();
                        log.error("Startup task failed: {}, error: {}", beanName, e.getMessage(), e);
                    } finally {
                        latch.countDown();
                    }
                });
                taskThreads.add(taskThread);
            } catch (RuntimeException e) {
                failCount.incrementAndGet();
                latch.countDown();
                log.error("Failed to start startup task: {}, error: {}", beanName, e.getMessage(), e);
            }
        });

        try {
            if (!latch.await(TIMEOUT_MINUTES, TimeUnit.MINUTES)) {
                taskThreads.forEach(Thread::interrupt);
                log.error("Startup tasks timed out after {} minute(s), {} task(s) may not be completed",
                        TIMEOUT_MINUTES, taskThreads.size());
                throw new GXBusinessException("Startup tasks timed out after " + TIMEOUT_MINUTES + " minute(s)");
            }
        } catch (InterruptedException e) {
            taskThreads.forEach(Thread::interrupt);
            Thread.currentThread().interrupt();
            throw new GXBusinessException("Startup task execution interrupted", e);
        }

        log.info("Startup tasks completed: success={}, failed={}", successCount.get(), failCount.get());
        if (failCount.get() > 0) {
            log.warn("{} startup task(s) failed, check logs", failCount.get());
        }
    }
}
