package cn.maple.extension;

import cn.hutool.http.HttpStatus;
import cn.maple.extension.exception.GXExtensionException;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GXExtensionRepositoryTest {
    @Test
    void getExtensionRepoReturnsReadOnlySnapshot() {
        GXExtensionRepository repository = new GXExtensionRepository();
        GXExtensionCoordinate coordinate = coordinate("biz");
        GXExtensionCoordinate laterCoordinate = coordinate("later");

        assertThrows(UnsupportedOperationException.class,
                () -> repository.getExtensionRepo().put(coordinate, new RepositoryTestExtension()));

        repository.registerExtension(coordinate, new RepositoryTestExtension());
        var snapshot = repository.getExtensionRepo();
        repository.registerExtension(laterCoordinate, new RepositoryTestExtension());

        assertTrue(snapshot.containsKey(coordinate));
        assertFalse(snapshot.containsKey(laterCoordinate));
        assertTrue(repository.findExtension(laterCoordinate).isPresent());
    }

    @Test
    void registerExtensionDoesNotOverwriteExistingExtension() {
        GXExtensionRepository repository = new GXExtensionRepository();
        GXExtensionCoordinate coordinate = coordinate("biz");
        RepositoryTestExtension first = new RepositoryTestExtension();
        AnotherRepositoryTestExtension second = new AnotherRepositoryTestExtension();

        repository.registerExtension(coordinate, first);

        GXExtensionException failure = assertThrows(GXExtensionException.class,
                () -> repository.registerExtension(coordinate, second));
        assertEquals(HttpStatus.HTTP_INTERNAL_ERROR, failure.getCode());
        assertTrue(failure.getMessage().contains(coordinate.toString()));
        assertTrue(failure.getMessage().contains("existing=" + RepositoryTestExtension.class.getName()));
        assertTrue(failure.getMessage().contains("duplicate=" + AnotherRepositoryTestExtension.class.getName()));
        assertTrue(failure.getMessage().chars().allMatch(character -> character < 128));
        assertSame(first, repository.findExtension(coordinate).orElseThrow());
    }

    @Test
    void registerRejectsImplementationThatDoesNotImplementCoordinateExtensionPoint() {
        GXExtensionRepository repository = new GXExtensionRepository();
        GXExtensionCoordinate coordinate = coordinate("biz");

        GXExtensionException failure = assertThrows(GXExtensionException.class,
                () -> repository.registerExtension(coordinate, new OtherRepositoryExtension()));

        assertEquals(HttpStatus.HTTP_INTERNAL_ERROR, failure.getCode());
        assertTrue(failure.getMessage().contains(RepositoryTestExtPoint.class.getName()));
        assertTrue(failure.getMessage().contains(OtherRepositoryExtension.class.getName()));
        assertTrue(failure.getMessage().chars().allMatch(character -> character < 128));
        assertEquals(0, repository.size());

        assertThrows(GXExtensionException.class,
                () -> repository.registerExtensionIfAbsent(coordinate, new OtherRepositoryExtension()));
        assertEquals(0, repository.size());
    }

    @Test
    void registerExtensionRejectsNulls() {
        GXExtensionRepository repository = new GXExtensionRepository();
        GXExtensionCoordinate coordinate = coordinate("biz");

        assertThrows(NullPointerException.class, () -> repository.registerExtension(null, new RepositoryTestExtension()));
        assertThrows(NullPointerException.class, () -> repository.registerExtension(coordinate, null));
        assertFalse(repository.findExtension(coordinate).isPresent());
    }

    @Test
    void registerIfAbsentKeepsExistingExtension() {
        GXExtensionRepository repository = new GXExtensionRepository();
        GXExtensionCoordinate coordinate = coordinate("biz");
        RepositoryTestExtension first = new RepositoryTestExtension();
        RepositoryTestExtension second = new RepositoryTestExtension();

        assertFalse(repository.registerExtensionIfAbsent(coordinate, first).isPresent());
        assertTrue(repository.registerExtensionIfAbsent(coordinate, second).isPresent());

        assertSame(first, repository.findExtension(coordinate).orElseThrow());
    }

    @Test
    void registerExtensionsLeavesRepositoryUnchangedWhenConflictOccurs() {
        GXExtensionRepository repository = new GXExtensionRepository();
        GXExtensionCoordinate first = coordinate("batchFirst");
        GXExtensionCoordinate conflict = coordinate("batchConflict");
        RepositoryTestExtension existing = new RepositoryTestExtension();
        repository.registerExtension(conflict, existing);

        GXExtensionException failure = assertThrows(GXExtensionException.class,
                () -> repository.registerExtensions(List.of(first, conflict), new AnotherRepositoryTestExtension()));

        assertEquals(HttpStatus.HTTP_INTERNAL_ERROR, failure.getCode());
        assertEquals(1, repository.size());
        assertFalse(repository.findExtension(first).isPresent());
        assertSame(existing, repository.findExtension(conflict).orElseThrow());
        assertTrue(failure.getMessage().contains(GXBizScenario.valueOf("batchConflict").getUniqueIdentity()));
        assertTrue(failure.getMessage().contains("existing=" + RepositoryTestExtension.class.getName()));
        assertTrue(failure.getMessage().contains("duplicate=" + AnotherRepositoryTestExtension.class.getName()));
    }

    @Test
    void registerExtensionsRejectsDuplicateCoordinatesWithinBatchWithoutPublishing() {
        GXExtensionRepository repository = new GXExtensionRepository();
        GXExtensionCoordinate duplicate = coordinate("batchDuplicate");

        GXExtensionException failure = assertThrows(GXExtensionException.class,
                () -> repository.registerExtensions(List.of(duplicate, duplicate), new RepositoryTestExtension()));

        assertEquals(HttpStatus.HTTP_INTERNAL_ERROR, failure.getCode());
        assertEquals(0, repository.size());
        assertFalse(repository.findExtension(duplicate).isPresent());
        assertTrue(failure.getMessage().contains(GXBizScenario.valueOf("batchDuplicate").getUniqueIdentity()));
        assertTrue(failure.getMessage().contains("within one registration batch"));
        assertTrue(failure.getMessage().contains("implementation=" + RepositoryTestExtension.class.getName()));
        assertTrue(failure.getMessage().chars().allMatch(character -> character < 128));
    }

    @Test
    void getExtensionRepoReturnsSameImmutableSnapshotUntilNextWrite() {
        GXExtensionRepository repository = new GXExtensionRepository();
        GXExtensionCoordinate first = coordinate("snapshotFirst");
        GXExtensionCoordinate second = coordinate("snapshotSecond");

        assertSame(repository.getExtensionRepo(), repository.getExtensionRepo());
        repository.registerExtension(first, new RepositoryTestExtension());
        Map<GXExtensionCoordinate, GXExtensionPoint> beforeSecondWrite = repository.getExtensionRepo();
        assertSame(beforeSecondWrite, repository.getExtensionRepo());
        repository.registerExtension(second, new RepositoryTestExtension());
        Map<GXExtensionCoordinate, GXExtensionPoint> afterSecondWrite = repository.getExtensionRepo();

        assertNotSame(beforeSecondWrite, afterSecondWrite);
        assertTrue(beforeSecondWrite.containsKey(first));
        assertFalse(beforeSecondWrite.containsKey(second));
        assertTrue(afterSecondWrite.containsKey(first));
        assertTrue(afterSecondWrite.containsKey(second));
        assertThrows(UnsupportedOperationException.class,
                () -> afterSecondWrite.put(coordinate("snapshotMutation"), new RepositoryTestExtension()));
    }

    @Test
    void registerExtensionsRejectsMismatchedTypeWithoutPublishing() {
        GXExtensionRepository repository = new GXExtensionRepository();
        GXExtensionCoordinate coordinate = coordinate("batchWrongType");

        GXExtensionException failure = assertThrows(GXExtensionException.class,
                () -> repository.registerExtensions(List.of(coordinate), new OtherRepositoryExtension()));

        assertEquals(HttpStatus.HTTP_INTERNAL_ERROR, failure.getCode());
        assertEquals(0, repository.size());
        assertFalse(repository.findExtension(coordinate).isPresent());
    }

    @Test
    void registerExtensionsRejectsNullArguments() {
        GXExtensionRepository repository = new GXExtensionRepository();

        assertThrows(NullPointerException.class, () -> repository.registerExtensions(null, new RepositoryTestExtension()));
        assertThrows(NullPointerException.class, () -> repository.registerExtensions(List.of(coordinate("nullBatch")), null));
        assertThrows(NullPointerException.class,
                () -> repository.registerExtensions(java.util.Arrays.asList((GXExtensionCoordinate) null),
                        new RepositoryTestExtension()));
        assertEquals(0, repository.size());
    }

    private GXExtensionCoordinate coordinate(String bizId) {
        return GXExtensionCoordinate.valueOf(RepositoryTestExtPoint.class, GXBizScenario.valueOf(bizId));
    }

    private interface RepositoryTestExtPoint extends GXExtensionPoint {
    }

    private static class RepositoryTestExtension implements RepositoryTestExtPoint {
    }

    private static class AnotherRepositoryTestExtension implements RepositoryTestExtPoint {
    }

    private interface OtherRepositoryExtPoint extends GXExtensionPoint {
    }

    private static class OtherRepositoryExtension implements OtherRepositoryExtPoint {
    }
}
