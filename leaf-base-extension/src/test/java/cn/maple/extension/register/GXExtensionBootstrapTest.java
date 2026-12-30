package cn.maple.extension.register;

import cn.hutool.http.HttpStatus;
import cn.maple.extension.GXBizScenario;
import cn.maple.extension.GXExtension;
import cn.maple.extension.GXExtensionExecutor;
import cn.maple.extension.GXExtensionPoint;
import cn.maple.extension.GXExtensionRepository;
import cn.maple.extension.GXExtensions;
import cn.maple.extension.autoconfigure.GXExtensionAutoConfiguration;
import cn.maple.extension.exception.GXExtensionException;
import org.junit.jupiter.api.Test;
import org.springframework.boot.autoconfigure.AutoConfigurations;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Lazy;
import org.springframework.core.annotation.AliasFor;
import org.springframework.test.util.ReflectionTestUtils;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.Objects;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class GXExtensionBootstrapTest {
    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withConfiguration(AutoConfigurations.of(GXExtensionAutoConfiguration.class));

    @Test
    void duplicateExtensionCoordinateFailsDuringSpringBootStartup() {
        contextRunner.withUserConfiguration(DuplicateExtensionConfig.class)
                .run(context -> assertThat(context).hasFailed());
    }

    @Test
    void repeatableExtensionAnnotationsRegisterOncePerCoordinate() {
        contextRunner.withUserConfiguration(RepeatableExtensionConfig.class)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    GXExtensionExecutor executor = context.getBean(GXExtensionExecutor.class);
                    assertThat(executor.execute(RepeatableStartupExtPoint.class,
                            GXBizScenario.valueOf("repeatA"),
                            RepeatableStartupExtPoint::name)).isEqualTo("repeatable");
                    assertThat(executor.execute(RepeatableStartupExtPoint.class,
                            GXBizScenario.valueOf("repeatB"),
                            RepeatableStartupExtPoint::name)).isEqualTo("repeatable");
                });
    }

    @Test
    void composedExtensionAnnotationIsDiscoveredDuringStartup() {
        contextRunner.withUserConfiguration(ComposedExtensionConfig.class)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    GXExtensionExecutor executor = context.getBean(GXExtensionExecutor.class);
                    assertThat(executor.execute(ComposedStartupExtPoint.class,
                            GXBizScenario.valueOf("composedStartup"),
                            ComposedStartupExtPoint::name)).isEqualTo("composed");
                });
    }

    @Test
    void mixedAnnotationsRegisterEveryDeclaredCoordinate() {
        contextRunner.withUserConfiguration(MixedDeclarationConfig.class)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    GXExtensionExecutor executor = context.getBean(GXExtensionExecutor.class);
                    assertThat(executor.execute(MixedStartupExtPoint.class,
                            GXBizScenario.valueOf("startupMixedA"), MixedStartupExtPoint::name)).isEqualTo("mixed");
                    assertThat(executor.execute(MixedStartupExtPoint.class,
                            GXBizScenario.valueOf("startupMixedB"), MixedStartupExtPoint::name)).isEqualTo("mixed");
                });
    }

    @Test
    void cartesianOnlyAnnotationRegistersEveryCoordinate() {
        contextRunner.withUserConfiguration(CartesianOnlyConfig.class)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    GXExtensionExecutor executor = context.getBean(GXExtensionExecutor.class);
                    assertThat(executor.execute(CartesianStartupExtPoint.class,
                            GXBizScenario.valueOf("startupCartA"), CartesianStartupExtPoint::name)).isEqualTo("cartesian");
                    assertThat(executor.execute(CartesianStartupExtPoint.class,
                            GXBizScenario.valueOf("startupCartB"), CartesianStartupExtPoint::name)).isEqualTo("cartesian");
                });
    }

    @Test
    void lazyExtensionBeanIsRegisteredAndExecutable() {
        contextRunner.withUserConfiguration(LazyExtensionConfig.class)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    assertThat(context.getBeanFactory().getBeanDefinition("lazyStartupExtension").isLazyInit()).isTrue();
                    GXExtensionExecutor executor = context.getBean(GXExtensionExecutor.class);
                    assertThat(executor.execute(LazyStartupExtPoint.class,
                            GXBizScenario.valueOf("lazyStartup"), LazyStartupExtPoint::name)).isEqualTo("lazy");
                });
    }

    @Test
    void conflictReportKeepsExistingAndDuplicateRolesAcrossRestarts() {
        String firstStartup = startupFailureMessage();
        String secondStartup = startupFailureMessage();

        assertThat(firstStartup).isEqualTo(secondStartup);
        assertThat(firstStartup).contains("existing=" + FirstDuplicateStartupExtension.class.getName());
        assertThat(firstStartup).contains("duplicate=" + SecondDuplicateStartupExtension.class.getName());
    }

    @Test
    void repeatedInitIsIdempotent() {
        contextRunner.withUserConfiguration(RepeatableExtensionConfig.class)
                .run(context -> {
                    assertThat(context).hasNotFailed();
                    GXExtensionBootstrap bootstrap = context.getBean(GXExtensionBootstrap.class);
                    GXExtensionRepository repository = context.getBean(GXExtensionRepository.class);
                    int registered = repository.size();

                    bootstrap.init();
                    bootstrap.init();

                    assertThat(repository.size()).isEqualTo(registered);
                    assertThat(context.getBean(GXExtensionExecutor.class).execute(RepeatableStartupExtPoint.class,
                            GXBizScenario.valueOf("repeatA"), RepeatableStartupExtPoint::name)).isEqualTo("repeatable");
                });
    }

    @Test
    void concurrentInitRegistersEveryAnnotatedBeanOnce() throws InterruptedException {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext(
                ConcurrentInitConfig.class)) {
            GXExtensionRepository repository = new GXExtensionRepository();
            GXExtensionRegister register = new GXExtensionRegister();
            ReflectionTestUtils.setField(register, "extensionRepository", repository);
            GXExtensionBootstrap bootstrap = new GXExtensionBootstrap();
            ReflectionTestUtils.setField(bootstrap, "extensionRegister", register);
            ReflectionTestUtils.setField(bootstrap, "applicationContext", context);
            CountDownLatch start = new CountDownLatch(1);
            AtomicReference<Throwable> failure = new AtomicReference<>();

            Thread first = new Thread(() -> {
                try {
                    start.await();
                    bootstrap.init();
                } catch (Throwable throwable) {
                    failure.compareAndSet(null, throwable);
                }
            }, "init-one");
            Thread second = new Thread(() -> {
                try {
                    start.await();
                    bootstrap.init();
                } catch (Throwable throwable) {
                    failure.compareAndSet(null, throwable);
                }
            }, "init-two");
            first.start();
            second.start();
            start.countDown();
            first.join(5000);
            second.join(5000);

            assertThat(first.isAlive()).isFalse();
            assertThat(second.isAlive()).isFalse();
            assertThat(failure.get()).isNull();
            assertThat(repository.size()).isEqualTo(4);
        }
    }

    @Test
    void initValidatesAllAnnotatedBeansBeforeRegisteringAny() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext(
                MixedInvalidInitConfig.class)) {
            GXExtensionRepository repository = new GXExtensionRepository();
            GXExtensionRegister register = new GXExtensionRegister();
            ReflectionTestUtils.setField(register, "extensionRepository", repository);
            GXExtensionBootstrap bootstrap = new GXExtensionBootstrap();
            ReflectionTestUtils.setField(bootstrap, "extensionRegister", register);
            ReflectionTestUtils.setField(bootstrap, "applicationContext", context);

            assertThatThrownBy(bootstrap::init)
                    .isInstanceOf(GXExtensionException.class)
                    .hasMessageContaining("zInvalidStartupBean")
                    .hasMessageContaining(NotExtensionPointBean.class.getName());
            assertThat(repository.size()).isZero();
        }
    }

    @Test
    void annotatedBeanNotImplementingExtensionPointFailsWithExtensionException() {
        contextRunner.withUserConfiguration(NotExtensionPointConfig.class)
                .run(context -> {
                    assertThat(context).hasFailed();
                    GXExtensionException failure = findCause(Objects.requireNonNull(context.getStartupFailure()),
                            GXExtensionException.class);
                    assertThat(failure).isNotNull();
                    assertThat(failure.getCode()).isEqualTo(HttpStatus.HTTP_INTERNAL_ERROR);
                    assertThat(failure.getMessage())
                            .contains("notExtensionPointBean")
                            .contains(NotExtensionPointBean.class.getName())
                            .contains("candidates=");
                    assertThat(failure.getMessage().chars().allMatch(character -> character < 128)).isTrue();
                });
    }

    private <T extends Throwable> T findCause(Throwable failure, Class<T> type) {
        Throwable current = failure;
        while (current != null) {
            if (type.isInstance(current)) {
                return type.cast(current);
            }
            current = current.getCause();
        }
        return null;
    }

    private String startupFailureMessage() {
        AtomicReference<String> capture = new AtomicReference<>();
        contextRunner.withUserConfiguration(DuplicateExtensionConfig.class)
                .run(context -> {
                    assertThat(context).hasFailed();
                    Throwable failure = context.getStartupFailure();
                    assertThat(failure).isNotNull();
                    capture.set(rootCauseMessage(Objects.requireNonNull(failure)));
                });
        return Objects.requireNonNull(capture.get());
    }

    private String rootCauseMessage(Throwable failure) {
        Throwable cause = failure;
        while (cause.getCause() != null) {
            cause = cause.getCause();
        }
        return String.valueOf(cause.getMessage());
    }

    interface LazyStartupExtPoint extends GXExtensionPoint {
        String name();
    }

    @GXExtension(bizId = "lazyStartup")
    static class LazyStartupExtension implements LazyStartupExtPoint {
        @Override
        public String name() {
            return "lazy";
        }
    }

    @Configuration
    static class LazyExtensionConfig {
        @Bean
        @Lazy
        LazyStartupExtension lazyStartupExtension() {
            return new LazyStartupExtension();
        }
    }

    interface MixedStartupExtPoint extends GXExtensionPoint {
        String name();
    }

    @GXExtension(bizId = "startupMixedA")
    @GXExtensions({@GXExtension(bizId = "startupMixedB")})
    static class MixedStartupExtension implements MixedStartupExtPoint {
        @Override
        public String name() {
            return "mixed";
        }
    }

    @Configuration
    @Import(MixedStartupExtension.class)
    static class MixedDeclarationConfig {
    }

    interface CartesianStartupExtPoint extends GXExtensionPoint {
        String name();
    }

    @GXExtensions(bizId = {"startupCartA", "startupCartB"})
    static class CartesianStartupExtension implements CartesianStartupExtPoint {
        @Override
        public String name() {
            return "cartesian";
        }
    }

    @Configuration
    @Import(CartesianStartupExtension.class)
    static class CartesianOnlyConfig {
    }

    interface DuplicateStartupExtPoint extends GXExtensionPoint {
    }

    @GXExtension(bizId = "duplicateStartup")
    static class FirstDuplicateStartupExtension implements DuplicateStartupExtPoint {
    }

    @GXExtension(bizId = "duplicateStartup")
    static class SecondDuplicateStartupExtension implements DuplicateStartupExtPoint {
    }

    @Configuration
    @Import({FirstDuplicateStartupExtension.class, SecondDuplicateStartupExtension.class})
    static class DuplicateExtensionConfig {
    }

    interface RepeatableStartupExtPoint extends GXExtensionPoint {
        String name();
    }

    @GXExtension(bizId = "repeatA")
    @GXExtension(bizId = "repeatB")
    static class RepeatableStartupExtension implements RepeatableStartupExtPoint {
        @Override
        public String name() {
            return "repeatable";
        }
    }

    @Configuration
    @Import(RepeatableStartupExtension.class)
    static class RepeatableExtensionConfig {
    }

    interface ComposedStartupExtPoint extends GXExtensionPoint {
        String name();
    }

    @Target(ElementType.TYPE)
    @Retention(RetentionPolicy.RUNTIME)
    @GXExtension
    @interface ComposedGXExtension {
        @AliasFor(annotation = GXExtension.class, attribute = "bizId")
        String value() default GXBizScenario.DEFAULT_BIZ_ID;
    }

    @ComposedGXExtension("composedStartup")
    static class ComposedStartupExtension implements ComposedStartupExtPoint {
        @Override
        public String name() {
            return "composed";
        }
    }

    @Configuration
    @Import(ComposedStartupExtension.class)
    static class ComposedExtensionConfig {
    }

    @GXExtension(bizId = "notExtensionPoint")
    static class NotExtensionPointBean {
    }

    @Configuration
    static class NotExtensionPointConfig {
        @Bean("notExtensionPointBean")
        NotExtensionPointBean notExtensionPointBean() {
            return new NotExtensionPointBean();
        }
    }

    @Configuration
    static class ConcurrentInitConfig {
        @Bean
        RepeatableStartupExtension repeatableForInit() {
            return new RepeatableStartupExtension();
        }

        @Bean
        CartesianStartupExtension cartesianForInit() {
            return new CartesianStartupExtension();
        }
    }

    @Configuration
    static class MixedInvalidInitConfig {
        @Bean("aValidStartupExtension")
        RepeatableStartupExtension aValidStartupExtension() {
            return new RepeatableStartupExtension();
        }

        @Bean("zInvalidStartupBean")
        NotExtensionPointBean zInvalidStartupBean() {
            return new NotExtensionPointBean();
        }
    }
}
