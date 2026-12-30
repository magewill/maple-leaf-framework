package cn.maple.extension.register;

import cn.hutool.http.HttpStatus;
import cn.maple.extension.GXBizScenario;
import cn.maple.extension.GXExtension;
import cn.maple.extension.GXExtensionCoordinate;
import cn.maple.extension.GXExtensionPoint;
import cn.maple.extension.GXExtensionRepository;
import cn.maple.extension.GXExtensions;
import cn.maple.extension.exception.GXExtensionException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.core.annotation.AliasFor;
import org.springframework.test.util.ReflectionTestUtils;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GXExtensionRegisterTest {
    private GXExtensionRepository extensionRepository;
    private GXExtensionRegister extensionRegister;

    @BeforeEach
    void setUp() {
        extensionRepository = new GXExtensionRepository();
        extensionRegister = new GXExtensionRegister();
        ReflectionTestUtils.setField(extensionRegister, "extensionRepository", extensionRepository);
    }

    @Test
    void registrationExtensionsWithValueDoesNotRegisterDefaultCartesianCoordinate() {
        extensionRegister.doRegistrationExtensions(new MultiValueExtension());

        assertEquals(2, extensionRepository.getExtensionRepo().size());
        assertRegistered(GXBizScenario.valueOf("bizA", "useCaseA", "scenarioA"));
        assertRegistered(GXBizScenario.valueOf("bizB", "useCaseB", "scenarioB"));
        assertFalse(extensionRepository.findExtension(coordinate(GXBizScenario.newDefault())).isPresent());
    }

    @Test
    void registrationExtensionsRegistersEveryCartesianCoordinate() {
        extensionRegister.doRegistrationExtensions(new CartesianExtension());

        assertEquals(8, extensionRepository.size());
        assertCartesianCoordinate("cartA", "useCaseA", "scenarioA");
        assertCartesianCoordinate("cartA", "useCaseA", "scenarioB");
        assertCartesianCoordinate("cartA", "useCaseB", "scenarioA");
        assertCartesianCoordinate("cartA", "useCaseB", "scenarioB");
        assertCartesianCoordinate("cartB", "useCaseA", "scenarioA");
        assertCartesianCoordinate("cartB", "useCaseA", "scenarioB");
        assertCartesianCoordinate("cartB", "useCaseB", "scenarioA");
        assertCartesianCoordinate("cartB", "useCaseB", "scenarioB");
    }

    @Test
    void duplicateRegistrationFailsFast() {
        FirstDuplicateExtension first = new FirstDuplicateExtension();

        extensionRegister.doRegistration(first);

        GXExtensionException failure = assertThrows(GXExtensionException.class,
                () -> extensionRegister.doRegistration(new SecondDuplicateExtension()));
        assertEquals(HttpStatus.HTTP_INTERNAL_ERROR, failure.getCode());
        assertTrue(failure.getMessage().contains("existing=" + FirstDuplicateExtension.class.getName()));
        assertTrue(failure.getMessage().contains("duplicate=" + SecondDuplicateExtension.class.getName()));
        assertSame(first, extensionRepository.findExtension(coordinate(GXBizScenario.valueOf("dup"))).orElseThrow());
    }

    @Test
    void directMarkerInterfaceIsNotTreatedAsExtensionPoint() {
        GXExtensionException failure = assertThrows(GXExtensionException.class,
                () -> extensionRegister.doRegistration(new MarkerOnlyExtension()));
        assertEquals(HttpStatus.HTTP_INTERNAL_ERROR, failure.getCode());
        assertTrue(failure.getMessage().contains("candidates="));
    }

    @Test
    void multipleExtensionPointInterfacesFailFast() {
        GXExtensionException failure = assertThrows(GXExtensionException.class,
                () -> extensionRegister.doRegistration(new MultiExtPointExtension()));
        assertEquals(HttpStatus.HTTP_INTERNAL_ERROR, failure.getCode());
    }

    @Test
    void composedAnnotationWithAliasForIsMergedCorrectly() {
        extensionRegister.doRegistration(new ComposedAliasExtension());

        assertSame(ComposedAliasExtension.class,
                extensionRepository.findExtension(coordinate(GXBizScenario.valueOf("aliasBiz"))).orElseThrow().getClass());
    }

    @Test
    void singleEntryRegistrationRegistersRepeatedCoordinates() {
        extensionRegister.doRegistration(new RepeatedAnnotationExtension());

        assertEquals(2, extensionRepository.size());
        assertSame(RepeatedAnnotationExtension.class,
                extensionRepository.findExtension(coordinate(GXBizScenario.valueOf("repeatA"))).orElseThrow().getClass());
        assertSame(RepeatedAnnotationExtension.class,
                extensionRepository.findExtension(coordinate(GXBizScenario.valueOf("repeatB"))).orElseThrow().getClass());
    }

    @Test
    void singleEntryRegistrationRegistersExplicitContainerCoordinates() {
        extensionRegister.doRegistration(new MultiValueExtension());

        assertEquals(2, extensionRepository.size());
        assertRegistered(GXBizScenario.valueOf("bizA", "useCaseA", "scenarioA"));
        assertRegistered(GXBizScenario.valueOf("bizB", "useCaseB", "scenarioB"));
    }

    @Test
    void singleEntryRegistrationRegistersCartesianProduct() {
        extensionRegister.doRegistration(new CartesianExtension());

        assertEquals(8, extensionRepository.size());
        assertCartesianCoordinate("cartA", "useCaseA", "scenarioA");
        assertCartesianCoordinate("cartB", "useCaseB", "scenarioB");
    }

    @Test
    void singleEntryRegistrationRegistersMixedDeclarations() {
        extensionRegister.doRegistration(new MixedDeclarationExtension());

        assertEquals(2, extensionRepository.size());
        assertSame(MixedDeclarationExtension.class, extensionRepository
                .findExtension(coordinate(GXBizScenario.valueOf("mixedA"))).orElseThrow().getClass());
        assertSame(MixedDeclarationExtension.class, extensionRepository
                .findExtension(coordinate(GXBizScenario.valueOf("mixedB"))).orElseThrow().getClass());
    }

    @Test
    void emptyContainerDeclarationFailsFastWithDeclarationContext() {
        GXExtensionException failure = assertThrows(GXExtensionException.class,
                () -> extensionRegister.doRegistration(new EmptyContainerExtension()));

        assertTrue(failure.getMessage().contains(EmptyContainerExtension.class.getName()));
        assertTrue(failure.getMessage().contains("GXExtensions"));
        assertEquals(0, extensionRepository.size());
    }

    @Test
    void parentAndChildDeclaringSameCoordinateFailFast() {
        extensionRegister.doRegistration(new ParentExtension());

        GXExtensionException failure = assertThrows(GXExtensionException.class,
                () -> extensionRegister.doRegistration(new ChildExtension()));

        assertEquals(HttpStatus.HTTP_INTERNAL_ERROR, failure.getCode());
        assertTrue(failure.getMessage().contains(ParentExtension.class.getName()));
        assertTrue(failure.getMessage().contains(ChildExtension.class.getName()));
    }

    @Test
    void blankSingleAnnotationAttributeFailsWithImplementationContext() {
        GXExtensionException failure = assertThrows(GXExtensionException.class,
                () -> extensionRegister.doRegistration(new BlankSingleAttributeExtension()));

        assertTrue(failure.getMessage().contains(BlankSingleAttributeExtension.class.getName()));
        assertTrue(failure.getMessage().contains("GXExtension"));
        assertTrue(failure.getMessage().contains("bizId"));
        assertTrue(isAscii(failure.getMessage()));
        assertEquals(0, extensionRepository.size());
    }

    @Test
    void blankContainerAttributeFailsWithImplementationContext() {
        GXExtensionException failure = assertThrows(GXExtensionException.class,
                () -> extensionRegister.doRegistration(new BlankCartesianAttributeExtension()));

        assertTrue(failure.getMessage().contains(BlankCartesianAttributeExtension.class.getName()));
        assertTrue(failure.getMessage().contains("GXExtensions(bizId="));
        assertTrue(failure.getMessage().contains("bizId"));
        assertTrue(isAscii(failure.getMessage()));
        assertEquals(0, extensionRepository.size());
    }

    @Test
    void nonAsciiAttributeValueIsEscapedInFailureMessage() {
        GXExtensionException failure = assertThrows(GXExtensionException.class,
                () -> extensionRegister.doRegistration(new NonAsciiAttributeExtension()));

        assertTrue(failure.getMessage().contains(NonAsciiAttributeExtension.class.getName()));
        assertTrue(failure.getMessage().contains("\\u"));
        assertTrue(isAscii(failure.getMessage()));
    }

    @Test
    void duplicateRegistrationMessageCarriesCoordinateAndBothImplementations() {
        extensionRegister.doRegistration(new FirstDuplicateExtension());

        GXExtensionException failure = assertThrows(GXExtensionException.class,
                () -> extensionRegister.doRegistration(new SecondDuplicateExtension()));

        assertEquals(HttpStatus.HTTP_INTERNAL_ERROR, failure.getCode());
        assertTrue(failure.getMessage().contains(GXBizScenario.valueOf("dup").getUniqueIdentity()));
        assertTrue(failure.getMessage().contains(FirstDuplicateExtension.class.getName()));
        assertTrue(failure.getMessage().contains(SecondDuplicateExtension.class.getName()));
        assertTrue(isAscii(failure.getMessage()));
    }

    @Test
    void nonAsciiCoordinateConflictMessageIsAsciiSafe() {
        extensionRegister.doRegistration(new NonAsciiFirstConflictExtension());

        GXExtensionException failure = assertThrows(GXExtensionException.class,
                () -> extensionRegister.doRegistration(new NonAsciiSecondConflictExtension()));

        assertEquals(HttpStatus.HTTP_INTERNAL_ERROR, failure.getCode());
        assertTrue(failure.getMessage().contains("\\u"));
        assertTrue(failure.getMessage().contains(NonAsciiFirstConflictExtension.class.getName()));
        assertTrue(failure.getMessage().contains(NonAsciiSecondConflictExtension.class.getName()));
        assertTrue(isAscii(failure.getMessage()));
    }

    @Test
    void multipleExtensionPointInterfacesMessageListsAllCandidates() {
        GXExtensionException failure = assertThrows(GXExtensionException.class,
                () -> extensionRegister.doRegistration(new MultiExtPointExtension()));

        assertEquals(HttpStatus.HTTP_INTERNAL_ERROR, failure.getCode());
        assertTrue(failure.getMessage().contains(MultiExtPointExtension.class.getName()));
        assertTrue(failure.getMessage().contains(RegisterTestExtPoint.class.getName()));
        assertTrue(failure.getMessage().contains(AnotherRegisterTestExtPoint.class.getName()));
        assertTrue(isAscii(failure.getMessage()));
    }

    @Test
    void namingViolationMessageCarriesImplementationAndConvention() {
        GXExtensionException failure = assertThrows(GXExtensionException.class,
                () -> extensionRegister.doRegistration(new MarkerOnlyExtension()));

        assertEquals(HttpStatus.HTTP_INTERNAL_ERROR, failure.getCode());
        assertTrue(failure.getMessage().contains(MarkerOnlyExtension.class.getName()));
        assertTrue(failure.getMessage().contains(GXExtensionRegister.EXTENSION_EXT_PT_NAMING));
        assertTrue(failure.getMessage().contains("candidates="));
        assertTrue(isAscii(failure.getMessage()));
    }

    @Test
    void multiCoordinateConflictLeavesNoPartialRegistration() {
        AtomicConflictExtension existing = new AtomicConflictExtension();
        extensionRepository.registerExtension(
                new GXExtensionCoordinate(RegisterTestExtPoint.class, GXBizScenario.valueOf("atomicB")), existing);

        GXExtensionException failure = assertThrows(GXExtensionException.class,
                () -> extensionRegister.doRegistration(new PartialConflictExtension()));

        assertEquals(HttpStatus.HTTP_INTERNAL_ERROR, failure.getCode());
        assertEquals(1, extensionRepository.size());
        assertFalse(extensionRepository.findExtension(coordinate(GXBizScenario.valueOf("atomicA"))).isPresent());
        assertSame(existing,
                extensionRepository.findExtension(coordinate(GXBizScenario.valueOf("atomicB"))).orElseThrow());
        assertTrue(failure.getMessage().contains("atomicB.#defaultUseCase#.#defaultScenario#"));
        assertTrue(failure.getMessage().contains(AtomicConflictExtension.class.getName()));
        assertTrue(failure.getMessage().contains(PartialConflictExtension.class.getName()));
    }

    @Test
    void duplicateCoordinateInSingleDeclarationLeavesNoPartialRegistration() {
        GXExtensionException failure = assertThrows(GXExtensionException.class,
                () -> extensionRegister.doRegistration(new SameBatchDuplicateExtension()));

        assertEquals(HttpStatus.HTTP_INTERNAL_ERROR, failure.getCode());
        assertEquals(0, extensionRepository.size());
        assertTrue(failure.getMessage().contains("sameBatch.#defaultUseCase#.scenarioA"));
        assertTrue(failure.getMessage().contains("within one registration batch"));
        assertTrue(failure.getMessage().contains("implementation=" + SameBatchDuplicateExtension.class.getName()));
        assertTrue(isAscii(failure.getMessage()));
    }

    @Test
    void invalidValueContainerDeclarationReportsValuesInFailureContext() {
        GXExtensionException failure = assertThrows(GXExtensionException.class,
                () -> extensionRegister.doRegistration(new BlankValueContainerExtension()));

        assertTrue(failure.getMessage().contains(BlankValueContainerExtension.class.getName()));
        assertTrue(failure.getMessage().contains("GXExtensions(value=["));
        assertTrue(failure.getMessage().contains("bizId=["));
        assertTrue(failure.getMessage().contains("bizId cannot be blank"));
        assertTrue(isAscii(failure.getMessage()));
        assertEquals(0, extensionRepository.size());
    }

    @Test
    void explicitValueTakesPrecedenceOverCartesianAttributesInOneContainer() {
        extensionRegister.doRegistration(new ValueAndCartesianContainerExtension());

        assertEquals(1, extensionRepository.size());
        assertSame(ValueAndCartesianContainerExtension.class, extensionRepository
                .findExtension(coordinate(GXBizScenario.valueOf("valueOnly"))).orElseThrow().getClass());
        assertFalse(extensionRepository.findExtension(coordinate(GXBizScenario.valueOf("cartOnly"))).isPresent());
    }

    @Test
    void mixedValidAndInvalidDeclarationsLeaveNoPartialRegistration() {
        GXExtensionException singleFailure = assertThrows(GXExtensionException.class,
                () -> extensionRegister.doRegistration(new MixedValidInvalidSingleExtension()));
        assertTrue(singleFailure.getMessage().contains(MixedValidInvalidSingleExtension.class.getName()));
        assertTrue(isAscii(singleFailure.getMessage()));
        assertEquals(0, extensionRepository.size());

        GXExtensionException cartesianFailure = assertThrows(GXExtensionException.class,
                () -> extensionRegister.doRegistration(new MixedValidInvalidCartesianExtension()));
        assertTrue(cartesianFailure.getMessage().contains(MixedValidInvalidCartesianExtension.class.getName()));
        assertTrue(isAscii(cartesianFailure.getMessage()));
        assertEquals(0, extensionRepository.size());
    }

    @Test
    void registrationIsNotBlockedByExternalRepositoryMonitor() throws InterruptedException {
        GXExtensionRegister register = new GXExtensionRegister();
        ReflectionTestUtils.setField(register, "extensionRepository", extensionRepository);
        CountDownLatch monitorHeld = new CountDownLatch(1);
        CountDownLatch releaseMonitor = new CountDownLatch(1);
        Thread holder = new Thread(() -> {
            synchronized (extensionRepository) {
                monitorHeld.countDown();
                try {
                    releaseMonitor.await(5, TimeUnit.SECONDS);
                } catch (InterruptedException interrupted) {
                    Thread.currentThread().interrupt();
                }
            }
        }, "repository-monitor-holder");
        holder.start();
        assertTrue(monitorHeld.await(5, TimeUnit.SECONDS));

        AtomicReference<Throwable> failure = new AtomicReference<>();
        CountDownLatch completed = new CountDownLatch(1);
        Thread registrar = new Thread(() -> {
            try {
                register.doRegistration(new LockCoordinateExtension());
            } catch (Throwable throwable) {
                failure.set(throwable);
            } finally {
                completed.countDown();
            }
        }, "registrar");
        registrar.start();
        boolean finished = completed.await(2, TimeUnit.SECONDS);
        releaseMonitor.countDown();
        holder.join(5000);
        registrar.join(5000);

        assertTrue(finished, "registration must not block on the external repository monitor");
        assertNull(failure.get());
        assertEquals(1, extensionRepository.size());
    }

    @Test
    void concurrentOverlappingRegistrationsLeaveOnlyCompleteWinner() throws InterruptedException {
        GXExtensionRegister register = new GXExtensionRegister();
        ReflectionTestUtils.setField(register, "extensionRepository", extensionRepository);
        CountDownLatch start = new CountDownLatch(1);
        AtomicReference<Throwable> firstFailure = new AtomicReference<>();
        AtomicReference<Throwable> secondFailure = new AtomicReference<>();
        Thread first = new Thread(() -> {
            try {
                start.await();
                register.doRegistration(new RaceAExtension());
            } catch (Throwable throwable) {
                firstFailure.set(throwable);
            }
        }, "race-a");
        Thread second = new Thread(() -> {
            try {
                start.await();
                register.doRegistration(new RaceBExtension());
            } catch (Throwable throwable) {
                secondFailure.set(throwable);
            }
        }, "race-b");
        first.start();
        second.start();
        start.countDown();
        first.join(5000);
        second.join(5000);

        assertFalse(first.isAlive());
        assertFalse(second.isAlive());
        int failures = (firstFailure.get() != null ? 1 : 0) + (secondFailure.get() != null ? 1 : 0);
        assertEquals(1, failures);
        Throwable failure = firstFailure.get() != null ? firstFailure.get() : secondFailure.get();
        assertInstanceOf(GXExtensionException.class, failure);
        assertEquals(HttpStatus.HTTP_INTERNAL_ERROR, ((GXExtensionException) failure).getCode());
        Class<?> winner = firstFailure.get() == null ? RaceAExtension.class : RaceBExtension.class;
        assertEquals(2, extensionRepository.size());
        assertTrue(extensionRepository.getExtensionRepo().values().stream().allMatch(winner::isInstance));
        assertTrue(extensionRepository.findExtension(coordinate(GXBizScenario.valueOf("raceShared"))).isPresent());
        GXExtensionCoordinate winnerCoordinate = coordinate(
                GXBizScenario.valueOf(winner == RaceAExtension.class ? "raceA" : "raceB"));
        GXExtensionCoordinate loserCoordinate = coordinate(
                GXBizScenario.valueOf(winner == RaceAExtension.class ? "raceB" : "raceA"));
        assertTrue(extensionRepository.findExtension(winnerCoordinate).isPresent());
        assertFalse(extensionRepository.findExtension(loserCoordinate).isPresent());
    }

    private boolean isAscii(String text) {
        return text.chars().allMatch(character -> character < 128);
    }

    private void assertRegistered(GXBizScenario bizScenario) {
        assertEquals(MultiValueExtension.class,
                extensionRepository.findExtension(coordinate(bizScenario)).orElseThrow().getClass());
    }

    private void assertCartesianCoordinate(String bizId, String useCase, String scenario) {
        assertEquals(CartesianExtension.class,
                extensionRepository.findExtension(coordinate(GXBizScenario.valueOf(bizId, useCase, scenario)))
                        .orElseThrow()
                        .getClass());
    }

    private GXExtensionCoordinate coordinate(GXBizScenario bizScenario) {
        return new GXExtensionCoordinate(RegisterTestExtPoint.class, bizScenario);
    }

    private interface RegisterTestExtPoint extends GXExtensionPoint {
    }

    private interface AnotherRegisterTestExtPoint extends GXExtensionPoint {
    }

    @GXExtensions(value = {
            @GXExtension(bizId = "bizA", useCase = "useCaseA", scenario = "scenarioA"),
            @GXExtension(bizId = "bizB", useCase = "useCaseB", scenario = "scenarioB")
    })
    private static class MultiValueExtension implements RegisterTestExtPoint {
    }

    @GXExtensions(
            bizId = {"cartA", "cartB"},
            useCase = {"useCaseA", "useCaseB"},
            scenario = {"scenarioA", "scenarioB"}
    )
    private static class CartesianExtension implements RegisterTestExtPoint {
    }

    @GXExtension(bizId = "dup")
    private static class FirstDuplicateExtension implements RegisterTestExtPoint {
    }

    @GXExtension(bizId = "dup")
    private static class SecondDuplicateExtension implements RegisterTestExtPoint {
    }

    @GXExtension(bizId = "repeatA")
    @GXExtension(bizId = "repeatB")
    private static class RepeatedAnnotationExtension implements RegisterTestExtPoint {
    }

    @GXExtension(bizId = "mixedA")
    @GXExtensions({@GXExtension(bizId = "mixedB")})
    private static class MixedDeclarationExtension implements RegisterTestExtPoint {
    }

    @GXExtensions(bizId = {})
    private static class EmptyContainerExtension implements RegisterTestExtPoint {
    }

    @GXExtension(bizId = " ")
    private static class BlankSingleAttributeExtension implements RegisterTestExtPoint {
    }

    @GXExtensions(bizId = {" "})
    private static class BlankCartesianAttributeExtension implements RegisterTestExtPoint {
    }

    @GXExtension(bizId = "订单.明细")
    private static class NonAsciiAttributeExtension implements RegisterTestExtPoint {
    }

    @GXExtension(bizId = "inherit")
    private static class ParentExtension implements RegisterTestExtPoint {
    }

    @GXExtension(bizId = "inherit")
    private static class ChildExtension extends ParentExtension {
    }

    @GXExtension(bizId = "marker")
    private static class MarkerOnlyExtension implements GXExtensionPoint {
    }

    @GXExtension(bizId = "multi")
    private static class MultiExtPointExtension implements RegisterTestExtPoint, AnotherRegisterTestExtPoint {
    }

    @Target(ElementType.TYPE)
    @Retention(RetentionPolicy.RUNTIME)
    @GXExtension
    private @interface AliasGXExtension {
        @AliasFor(annotation = GXExtension.class, attribute = "bizId")
        String bizId() default GXBizScenario.DEFAULT_BIZ_ID;
    }

    @AliasGXExtension(bizId = "aliasBiz")
    private static class ComposedAliasExtension implements RegisterTestExtPoint {
    }

    private static class AtomicConflictExtension implements RegisterTestExtPoint {
    }

    @GXExtension(bizId = "atomicA")
    @GXExtension(bizId = "atomicB")
    private static class PartialConflictExtension implements RegisterTestExtPoint {
    }

    @GXExtensions(bizId = {"sameBatch"}, scenario = {"scenarioA", "scenarioA"})
    private static class SameBatchDuplicateExtension implements RegisterTestExtPoint {
    }

    @GXExtensions(value = {@GXExtension(bizId = " ")})
    private static class BlankValueContainerExtension implements RegisterTestExtPoint {
    }

    @GXExtensions(value = {@GXExtension(bizId = "valueOnly")}, bizId = {"cartOnly"})
    private static class ValueAndCartesianContainerExtension implements RegisterTestExtPoint {
    }

    @GXExtension(bizId = "订单")
    private static class NonAsciiFirstConflictExtension implements RegisterTestExtPoint {
    }

    @GXExtension(bizId = "订单")
    private static class NonAsciiSecondConflictExtension implements RegisterTestExtPoint {
    }

    @GXExtension(bizId = "mixedValid")
    @GXExtension(bizId = " ")
    private static class MixedValidInvalidSingleExtension implements RegisterTestExtPoint {
    }

    @GXExtensions(bizId = {"okBiz", "a.b"})
    private static class MixedValidInvalidCartesianExtension implements RegisterTestExtPoint {
    }

    @GXExtension(bizId = "lockCoordinate")
    private static class LockCoordinateExtension implements RegisterTestExtPoint {
    }

    @GXExtension(bizId = "raceA")
    @GXExtension(bizId = "raceShared")
    private static class RaceAExtension implements RegisterTestExtPoint {
    }

    @GXExtension(bizId = "raceShared")
    @GXExtension(bizId = "raceB")
    private static class RaceBExtension implements RegisterTestExtPoint {
    }
}
