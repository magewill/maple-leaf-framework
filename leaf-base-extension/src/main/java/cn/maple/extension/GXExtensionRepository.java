package cn.maple.extension;

import cn.hutool.http.HttpStatus;
import cn.maple.extension.exception.GXExtensionException;
import org.jspecify.annotations.NullMarked;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;

/**
 * Thread-safe repository for extension point implementations.
 * <p>
 * Reads are lock-free over a volatile snapshot whose published maps are never mutated again;
 * writes run under a private lock and publish a fully built new snapshot only after the whole
 * batch passes validation, so readers never observe a partially registered batch. No monitor of
 * this repository instance is used as a lock.
 */
@Component
public class GXExtensionRepository {
    private final Object writeLock = new Object();
    private volatile ConcurrentHashMap<GXExtensionCoordinate, GXExtensionPoint> extensionRepo = new ConcurrentHashMap<>();

    public Map<GXExtensionCoordinate, GXExtensionPoint> getExtensionRepo() {
        return Map.copyOf(extensionRepo);
    }

    @NullMarked
    public Optional<GXExtensionPoint> findExtension(GXExtensionCoordinate coordinate) {
        Objects.requireNonNull(coordinate, "Extension coordinate cannot be null");
        return Optional.ofNullable(extensionRepo.get(coordinate));
    }

    @NullMarked
    public Optional<GXExtensionPoint> findExtension(String extensionPoint, String bizScenario) {
        return findExtension(GXExtensionCoordinate.valueOf(extensionPoint, bizScenario));
    }

    public void registerExtension(GXExtensionCoordinate coordinate, GXExtensionPoint extension) {
        Objects.requireNonNull(coordinate, "Extension coordinate cannot be null");
        Objects.requireNonNull(extension, "Extension implementation cannot be null");
        validateExtensionType(coordinate, extension);
        synchronized (writeLock) {
            ConcurrentHashMap<GXExtensionCoordinate, GXExtensionPoint> current = extensionRepo;
            GXExtensionPoint existing = current.get(coordinate);
            if (existing != null) {
                throw coordinateAlreadyExists(coordinate, existing, extension);
            }
            ConcurrentHashMap<GXExtensionCoordinate, GXExtensionPoint> updated = new ConcurrentHashMap<>(current);
            updated.put(coordinate, extension);
            extensionRepo = updated;
        }
    }

    @NullMarked
    public Optional<GXExtensionPoint> registerExtensionIfAbsent(GXExtensionCoordinate coordinate,
                                                                 GXExtensionPoint extension) {
        Objects.requireNonNull(coordinate, "Extension coordinate cannot be null");
        Objects.requireNonNull(extension, "Extension implementation cannot be null");
        validateExtensionType(coordinate, extension);
        synchronized (writeLock) {
            ConcurrentHashMap<GXExtensionCoordinate, GXExtensionPoint> current = extensionRepo;
            GXExtensionPoint existing = current.get(coordinate);
            if (existing != null) {
                return Optional.of(existing);
            }
            ConcurrentHashMap<GXExtensionCoordinate, GXExtensionPoint> updated = new ConcurrentHashMap<>(current);
            updated.put(coordinate, extension);
            extensionRepo = updated;
            return Optional.empty();
        }
    }

    /**
     * Atomically registers all coordinates for one extension implementation.
     * <p>
     * Either every coordinate is published together or none is; existing conflicts and duplicates
     * inside the batch fail without changing the published snapshot.
     *
     * @param coordinates coordinates to register, non-null elements
     * @param extension   implementation registered for all coordinates
     * @throws GXExtensionException when a coordinate already exists, duplicates another coordinate
     *                              in the batch, or does not match the coordinate's extension point type
     */
    public void registerExtensions(List<GXExtensionCoordinate> coordinates, GXExtensionPoint extension) {
        Objects.requireNonNull(coordinates, "Extension coordinates cannot be null");
        Objects.requireNonNull(extension, "Extension implementation cannot be null");
        List<GXExtensionCoordinate> requestedCoordinates = List.copyOf(coordinates);
        if (requestedCoordinates.isEmpty()) {
            return;
        }
        for (GXExtensionCoordinate coordinate : requestedCoordinates) {
            validateExtensionType(coordinate, extension);
        }
        synchronized (writeLock) {
            ConcurrentHashMap<GXExtensionCoordinate, GXExtensionPoint> current = extensionRepo;
            ConcurrentHashMap<GXExtensionCoordinate, GXExtensionPoint> updated = new ConcurrentHashMap<>(current);
            for (GXExtensionCoordinate coordinate : requestedCoordinates) {
                GXExtensionPoint existing = current.get(coordinate);
                if (existing != null) {
                    throw duplicateRegistrationFailure(coordinate, existing, extension);
                }
                if (updated.putIfAbsent(coordinate, extension) != null) {
                    throw duplicateRegistrationFailure(coordinate, extension, extension);
                }
            }
            extensionRepo = updated;
        }
    }

    public int size() {
        return extensionRepo.size();
    }

    private IllegalStateException coordinateAlreadyExists(GXExtensionCoordinate coordinate,
                                                          GXExtensionPoint existing,
                                                          GXExtensionPoint duplicate) {
        return new IllegalStateException("Extension coordinate already exists: "
                + GXBizScenario.asciiSafe(coordinate.toString()) + ", existing="
                + GXBizScenario.asciiSafe(existing.getClass().getName()) + ", duplicate="
                + GXBizScenario.asciiSafe(duplicate.getClass().getName()));
    }

    private GXExtensionException duplicateRegistrationFailure(GXExtensionCoordinate coordinate,
                                                              GXExtensionPoint existing,
                                                              GXExtensionPoint duplicate) {
        return new GXExtensionException("Duplicate extension registration for "
                + GXBizScenario.asciiSafe(coordinate.toString())
                + ", existing=" + GXBizScenario.asciiSafe(existing.getClass().getName())
                + ", duplicate=" + GXBizScenario.asciiSafe(duplicate.getClass().getName()),
                HttpStatus.HTTP_INTERNAL_ERROR);
    }

    private void validateExtensionType(GXExtensionCoordinate coordinate, GXExtensionPoint extension) {
        Class<?> extensionPointClass = coordinate.getExtensionPointClass();
        if (extensionPointClass != null && !extensionPointClass.isInstance(extension)) {
            throw new GXExtensionException("Extension implementation does not implement declared extension point: coordinate="
                    + GXBizScenario.asciiSafe(coordinate.toString()) + ", expected="
                    + GXBizScenario.asciiSafe(extensionPointClass.getName()) + ", actual="
                    + GXBizScenario.asciiSafe(extension.getClass().getName()), HttpStatus.HTTP_INTERNAL_ERROR);
        }
    }
}
