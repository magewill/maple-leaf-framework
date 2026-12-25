package cn.maple.extension;

import cn.hutool.http.HttpStatus;
import cn.maple.extension.exception.GXExtensionException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GXExtensionExecutorTest {
    private GXExtensionRepository extensionRepository;
    private GXExtensionExecutor extensionExecutor;

    @BeforeEach
    void setUp() {
        extensionRepository = new GXExtensionRepository();
        extensionExecutor = new GXExtensionExecutor();
        ReflectionTestUtils.setField(extensionExecutor, "extensionRepository", extensionRepository);
    }

    @Test
    void executeFallsBackToGlobalDefaultExtension() {
        register(GXBizScenario.newDefault(), new TestDefaultExtension("global-default"));

        String result = extensionExecutor.execute(TestDefaultExtPoint.class,
                GXBizScenario.valueOf("bizA", "useCaseA", "scenarioA"),
                TestDefaultExtPoint::name);

        assertEquals("global-default", result);
    }

    @Test
    void executePrefersExactScenarioExtension() {
        register(GXBizScenario.newDefault(), new TestDefaultExtension("global-default"));
        register(GXBizScenario.valueOf("bizA", "useCaseA"), new TestDefaultExtension("default-scenario"));
        register(GXBizScenario.valueOf("bizA", "useCaseA", "scenarioA"), new TestDefaultExtension("exact"));

        String result = extensionExecutor.execute(TestDefaultExtPoint.class,
                GXBizScenario.valueOf("bizA", "useCaseA", "scenarioA"),
                TestDefaultExtPoint::name);

        assertEquals("exact", result);
    }

    @Test
    void executeFallsBackToDefaultScenarioBeforeOtherDefaults() {
        register(GXBizScenario.newDefault(), new TestDefaultExtension("global-default"));
        register(GXBizScenario.valueOf("bizA"), new TestDefaultExtension("biz-default"));
        register(GXBizScenario.valueOf("bizA", "useCaseA"), new TestDefaultExtension("default-scenario"));

        String result = extensionExecutor.execute(TestDefaultExtPoint.class,
                GXBizScenario.valueOf("bizA", "useCaseA", "scenarioA"),
                TestDefaultExtPoint::name);

        assertEquals("default-scenario", result);
    }

    @Test
    void executePrefersBizDefaultExtensionBeforeGlobalDefaultExtension() {
        register(GXBizScenario.newDefault(), new TestDefaultExtension("global-default"));
        register(GXBizScenario.valueOf("bizA"), new TestDefaultExtension("biz-default"));

        String result = extensionExecutor.execute(TestDefaultExtPoint.class,
                GXBizScenario.valueOf("bizA", "useCaseA", "scenarioA"),
                TestDefaultExtPoint::name);

        assertEquals("biz-default", result);
    }

    @Test
    void executeSupportsStringCoordinate() {
        GXBizScenario bizScenario = GXBizScenario.valueOf("bizA", "useCaseA", "scenarioA");
        register(bizScenario, new TestDefaultExtension("string-coordinate"));

        GXExtensionCoordinate coordinate = GXExtensionCoordinate.valueOf(
                TestDefaultExtPoint.class.getName(), bizScenario.getUniqueIdentity());
        String result = extensionExecutor.execute(coordinate, (TestDefaultExtPoint extension) -> extension.name());

        assertEquals("string-coordinate", result);
    }

    @Test
    void executeVoidSupportsStringCoordinate() {
        GXBizScenario bizScenario = GXBizScenario.valueOf("bizA", "useCaseA", "scenarioA");
        register(bizScenario, new TestDefaultExtension("string-coordinate-void"));

        GXExtensionCoordinate coordinate = GXExtensionCoordinate.valueOf(
                TestDefaultExtPoint.class.getName(), bizScenario.getUniqueIdentity());
        StringBuilder result = new StringBuilder();
        extensionExecutor.executeVoid(coordinate, (TestDefaultExtPoint extension) -> result.append(extension.name()));

        assertEquals("string-coordinate-void", result.toString());
    }

    @Test
    void stringCoordinateFallsBackToGlobalDefault() {
        register(GXBizScenario.newDefault(), new TestDefaultExtension("global-default"));

        String result = extensionExecutor.execute(stringCoordinate("bizA", "useCaseA", "scenarioA"),
                (TestDefaultExtPoint extension) -> extension.name());

        assertEquals("global-default", result);
    }

    @Test
    void stringCoordinateFallsBackToDefaultScenario() {
        register(GXBizScenario.newDefault(), new TestDefaultExtension("global-default"));
        register(GXBizScenario.valueOf("bizA", "useCaseA"), new TestDefaultExtension("default-scenario"));

        String result = extensionExecutor.execute(stringCoordinate("bizA", "useCaseA", "scenarioA"),
                (TestDefaultExtPoint extension) -> extension.name());

        assertEquals("default-scenario", result);
    }

    @Test
    void stringCoordinateFallsBackToDefaultUseCase() {
        register(GXBizScenario.newDefault(), new TestDefaultExtension("global-default"));
        register(GXBizScenario.valueOf("bizA"), new TestDefaultExtension("biz-default"));

        StringBuilder result = new StringBuilder();
        extensionExecutor.executeVoid(stringCoordinate("bizA", "useCaseA", "scenarioA"),
                (TestDefaultExtPoint extension) -> result.append(extension.name()));

        assertEquals("biz-default", result.toString());
    }

    @Test
    void stringCoordinatePrefersExactScenarioOverFallbacks() {
        register(GXBizScenario.newDefault(), new TestDefaultExtension("global-default"));
        register(GXBizScenario.valueOf("bizA", "useCaseA"), new TestDefaultExtension("default-scenario"));
        register(GXBizScenario.valueOf("bizA"), new TestDefaultExtension("biz-default"));
        register(GXBizScenario.valueOf("bizA", "useCaseA", "scenarioA"), new TestDefaultExtension("exact"));

        String result = extensionExecutor.execute(stringCoordinate("bizA", "useCaseA", "scenarioA"),
                (TestDefaultExtPoint extension) -> extension.name());

        assertEquals("exact", result);
    }

    @Test
    void defaultScenarioRequestResolvesGlobalDefaultWithSingleLookup() {
        CountingRepository countingRepository = new CountingRepository();
        countingRepository.registerExtension(
                new GXExtensionCoordinate(TestDefaultExtPoint.class, GXBizScenario.newDefault()),
                new TestDefaultExtension("global-default"));
        ReflectionTestUtils.setField(extensionExecutor, "extensionRepository", countingRepository);

        String result = extensionExecutor.execute(TestDefaultExtPoint.class, GXBizScenario.newDefault(),
                TestDefaultExtPoint::name);

        assertEquals("global-default", result);
        assertEquals(1, countingRepository.lookups());
    }

    @Test
    void defaultPlaceholderRequestsSkipDuplicateFallbackLookups() {
        CountingRepository countingRepository = new CountingRepository();
        ReflectionTestUtils.setField(extensionExecutor, "extensionRepository", countingRepository);
        String globalIdentity = GXBizScenario.newDefault().getUniqueIdentity();

        assertThrows(GXExtensionException.class, () -> extensionExecutor.execute(TestDefaultExtPoint.class,
                GXBizScenario.newDefault(), TestDefaultExtPoint::name));
        assertEquals(1, countingRepository.lookups());
        assertEquals(List.of(globalIdentity), countingRepository.identities());

        countingRepository.resetLookups();
        GXBizScenario onlyBiz = GXBizScenario.valueOf("bizA");
        GXExtensionException bizFailure = assertThrows(GXExtensionException.class, () -> extensionExecutor.execute(
                TestDefaultExtPoint.class, onlyBiz, TestDefaultExtPoint::name));
        assertEquals(2, countingRepository.lookups());
        assertEquals(List.of(onlyBiz.getUniqueIdentity(), globalIdentity), countingRepository.identities());
        assertTrue(bizFailure.getMessage().contains(onlyBiz.getUniqueIdentity()));

        countingRepository.resetLookups();
        GXBizScenario bizAndUseCase = GXBizScenario.valueOf("bizA", "useCaseA");
        assertThrows(GXExtensionException.class, () -> extensionExecutor.execute(TestDefaultExtPoint.class,
                bizAndUseCase, TestDefaultExtPoint::name));
        assertEquals(3, countingRepository.lookups());
        assertEquals(List.of(bizAndUseCase.getUniqueIdentity(), bizAndUseCase.getIdentityWithDefaultUseCase(),
                globalIdentity), countingRepository.identities());

        countingRepository.resetLookups();
        GXBizScenario fullScenario = GXBizScenario.valueOf("bizA", "useCaseA", "scenarioA");
        assertThrows(GXExtensionException.class, () -> extensionExecutor.execute(TestDefaultExtPoint.class,
                fullScenario, TestDefaultExtPoint::name));
        assertEquals(4, countingRepository.lookups());
        assertEquals(List.of(fullScenario.getUniqueIdentity(), fullScenario.getIdentityWithDefaultScenario(),
                fullScenario.getIdentityWithDefaultUseCase(), globalIdentity), countingRepository.identities());
    }

    @Test
    void defaultPlaceholderRequestHitsFallbackWithExpectedLookups() {
        CountingRepository countingRepository = new CountingRepository();
        ReflectionTestUtils.setField(extensionExecutor, "extensionRepository", countingRepository);
        String globalIdentity = GXBizScenario.newDefault().getUniqueIdentity();
        countingRepository.registerExtension(
                new GXExtensionCoordinate(TestDefaultExtPoint.class, GXBizScenario.newDefault()),
                new TestDefaultExtension("global-default"));

        String globalResult = extensionExecutor.execute(TestDefaultExtPoint.class, GXBizScenario.valueOf("bizA"),
                TestDefaultExtPoint::name);
        assertEquals("global-default", globalResult);
        assertEquals(List.of(GXBizScenario.valueOf("bizA").getUniqueIdentity(), globalIdentity),
                countingRepository.identities());

        countingRepository.resetLookups();
        countingRepository.registerExtension(
                new GXExtensionCoordinate(TestDefaultExtPoint.class, GXBizScenario.valueOf("bizA")),
                new TestDefaultExtension("biz-default"));
        String bizResult = extensionExecutor.execute(TestDefaultExtPoint.class,
                GXBizScenario.valueOf("bizA", "useCaseA"), TestDefaultExtPoint::name);
        assertEquals("biz-default", bizResult);
        assertEquals(List.of(GXBizScenario.valueOf("bizA", "useCaseA").getUniqueIdentity(),
                GXBizScenario.valueOf("bizA").getUniqueIdentity()), countingRepository.identities());
    }

    @Test
    void typedAndStringEntriesResolveSameImplementationForSameData() {
        register(GXBizScenario.newDefault(), new TestDefaultExtension("global-default"));
        register(GXBizScenario.valueOf("bizA"), new TestDefaultExtension("biz-default"));
        register(GXBizScenario.valueOf("bizA", "useCaseA"), new TestDefaultExtension("default-scenario"));
        register(GXBizScenario.valueOf("bizA", "useCaseA", "scenarioA"), new TestDefaultExtension("exact"));

        for (GXBizScenario requested : List.of(GXBizScenario.newDefault(),
                GXBizScenario.valueOf("bizA", "useCaseA", "scenarioA"),
                GXBizScenario.valueOf("bizA", "useCaseA"),
                GXBizScenario.valueOf("bizA"),
                GXBizScenario.valueOf("otherBiz", "useCase", "scenario"))) {
            String typedResult = extensionExecutor.execute(TestDefaultExtPoint.class, requested, TestDefaultExtPoint::name);
            String stringResult = extensionExecutor.execute(stringCoordinateOf(requested),
                    (TestDefaultExtPoint extension) -> extension.name());
            assertEquals(typedResult, stringResult);
        }

        GXBizScenario missing = GXBizScenario.valueOf("missingBiz", "useCase", "scenario");
        GXExtensionExecutor emptyExecutor = new GXExtensionExecutor();
        ReflectionTestUtils.setField(emptyExecutor, "extensionRepository", new GXExtensionRepository());
        assertThrows(GXExtensionException.class,
                () -> emptyExecutor.execute(TestDefaultExtPoint.class, missing, TestDefaultExtPoint::name));
        assertThrows(GXExtensionException.class, () -> emptyExecutor.execute(stringCoordinateOf(missing),
                (TestDefaultExtPoint extension) -> extension.name()));
    }

    @Test
    void missingExtensionMessageEscapesNonAsciiInputs() {
        GXBizScenario requested = GXBizScenario.valueOf("订单", "用例", "场景");
        GXExtensionException typedFailure = assertThrows(GXExtensionException.class,
                () -> extensionExecutor.execute(TestDefaultExtPoint.class, requested, TestDefaultExtPoint::name));

        assertTrue(typedFailure.getMessage().contains("\\u"));
        assertTrue(typedFailure.getMessage().chars().allMatch(character -> character < 128));

        GXExtensionCoordinate coordinate = GXExtensionCoordinate.valueOf("订单扩展", requested.getUniqueIdentity());
        GXExtensionException namedFailure = assertThrows(GXExtensionException.class,
                () -> extensionExecutor.execute(coordinate, (TestDefaultExtPoint extension) -> extension.name()));
        assertTrue(namedFailure.getMessage().contains("\\u"));
        assertTrue(namedFailure.getMessage().chars().allMatch(character -> character < 128));
    }

    @Test
    void typeEntryRejectsImplementationThatDoesNotImplementRequestedExtensionPoint() {
        GXBizScenario requested = GXBizScenario.valueOf("wrong", "useCase", "scenario");
        extensionRepository.registerExtension(
                GXExtensionCoordinate.valueOf(TestDefaultExtPoint.class.getName(), requested.getUniqueIdentity()),
                new WrongExtension());

        GXExtensionException failure = assertThrows(GXExtensionException.class,
                () -> extensionExecutor.execute(TestDefaultExtPoint.class, requested, TestDefaultExtPoint::name));

        assertEquals(HttpStatus.HTTP_INTERNAL_ERROR, failure.getCode());
        assertTrue(failure.getMessage().contains(TestDefaultExtPoint.class.getName()));
        assertTrue(failure.getMessage().contains(WrongExtension.class.getName()));
        assertTrue(failure.getMessage().chars().allMatch(character -> character < 128));
    }

    @Test
    void missingExtensionFailsWithNotFoundCodeAndRequestContext() {
        GXBizScenario requested = GXBizScenario.valueOf("bizA", "useCaseA", "scenarioA");

        GXExtensionException failure = assertThrows(GXExtensionException.class,
                () -> extensionExecutor.execute(TestDefaultExtPoint.class, requested, TestDefaultExtPoint::name));

        assertEquals(HttpStatus.HTTP_NOT_FOUND, failure.getCode());
        assertTrue(failure.getMessage().contains(TestDefaultExtPoint.class.getName()));
        assertTrue(failure.getMessage().contains(requested.getUniqueIdentity()));
        assertTrue(failure.getMessage().chars().allMatch(character -> character < 128));
    }

    @Test
    void missingExtensionFailsWithNotFoundCodeFromStringEntry() {
        GXExtensionCoordinate coordinate = stringCoordinate("bizA", "useCaseA", "scenarioA");

        GXExtensionException failure = assertThrows(GXExtensionException.class,
                () -> extensionExecutor.execute(coordinate, (TestDefaultExtPoint extension) -> extension.name()));

        assertEquals(HttpStatus.HTTP_NOT_FOUND, failure.getCode());
        assertTrue(failure.getMessage().contains(TestDefaultExtPoint.class.getName()));
        assertTrue(failure.getMessage().contains("bizA.useCaseA.scenarioA"));
    }

    @Test
    void nullArgumentsFailBeforeTouchingRepository() {
        CountingRepository countingRepository = new CountingRepository();
        ReflectionTestUtils.setField(extensionExecutor, "extensionRepository", countingRepository);
        GXBizScenario bizScenario = GXBizScenario.valueOf("bizA", "useCaseA", "scenarioA");

        assertThrows(NullPointerException.class,
                () -> extensionExecutor.execute(null, bizScenario, TestDefaultExtPoint::name));
        assertThrows(NullPointerException.class,
                () -> extensionExecutor.execute(TestDefaultExtPoint.class, null, TestDefaultExtPoint::name));
        assertThrows(NullPointerException.class,
                () -> extensionExecutor.executeVoid(TestDefaultExtPoint.class, null, extension -> {
                }));
        assertThrows(NullPointerException.class,
                () -> extensionExecutor.locateExtension(TestDefaultExtPoint.class, null));

        assertEquals(0, countingRepository.lookups());
    }

    @Test
    void customRepositoryLookupOverridesAreHonoredByResolution() {
        GXBizScenario requested = GXBizScenario.valueOf("bizA", "useCaseA", "scenarioA");
        OverridingStringLookupRepository stringOverrides = new OverridingStringLookupRepository();
        ReflectionTestUtils.setField(extensionExecutor, "extensionRepository", stringOverrides);

        assertEquals("custom-string-lookup",
                extensionExecutor.execute(TestDefaultExtPoint.class, requested, TestDefaultExtPoint::name));

        OverridingCoordinateLookupRepository coordinateOverrides = new OverridingCoordinateLookupRepository();
        ReflectionTestUtils.setField(extensionExecutor, "extensionRepository", coordinateOverrides);

        assertEquals("custom-coordinate-lookup",
                extensionExecutor.execute(stringCoordinate("bizA", "useCaseA", "scenarioA"),
                        (TestDefaultExtPoint extension) -> extension.name()));
    }

    private GXExtensionCoordinate stringCoordinate(String bizId, String useCase, String scenario) {
        return GXExtensionCoordinate.valueOf(TestDefaultExtPoint.class.getName(),
                GXBizScenario.valueOf(bizId, useCase, scenario).getUniqueIdentity());
    }

    private GXExtensionCoordinate stringCoordinateOf(GXBizScenario scenario) {
        return GXExtensionCoordinate.valueOf(TestDefaultExtPoint.class.getName(), scenario.getUniqueIdentity());
    }

    private void register(GXBizScenario bizScenario, TestDefaultExtPoint extension) {
        extensionRepository.registerExtension(new GXExtensionCoordinate(TestDefaultExtPoint.class, bizScenario), extension);
    }

    private interface TestDefaultExtPoint extends GXExtensionPoint {
        String name();
    }

    private record TestDefaultExtension(String name) implements TestDefaultExtPoint {
    }

    private static class WrongExtension implements GXExtensionPoint {
    }

    private static class CountingRepository extends GXExtensionRepository {
        private final List<String> identities = new ArrayList<>();

        @Override
        public Optional<GXExtensionPoint> findExtension(String extensionPoint, String bizScenario) {
            identities.add(bizScenario);
            return super.findExtension(extensionPoint, bizScenario);
        }

        private int lookups() {
            return identities.size();
        }

        private List<String> identities() {
            return List.copyOf(identities);
        }

        private void resetLookups() {
            identities.clear();
        }
    }

    private static class OverridingStringLookupRepository extends GXExtensionRepository {
        @Override
        public Optional<GXExtensionPoint> findExtension(String extensionPoint, String bizScenario) {
            return Optional.of(new TestDefaultExtension("custom-string-lookup"));
        }
    }

    private static class OverridingCoordinateLookupRepository extends GXExtensionRepository {
        @Override
        public Optional<GXExtensionPoint> findExtension(GXExtensionCoordinate coordinate) {
            return Optional.of(new TestDefaultExtension("custom-coordinate-lookup"));
        }
    }
}
