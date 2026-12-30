package cn.maple.extension;

import cn.hutool.http.HttpStatus;
import cn.maple.extension.exception.GXExtensionException;
import cn.maple.extension.register.GXAbstractComponentExecutor;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.stereotype.Component;

import java.util.Objects;

/**
 * Executes extension point implementations by business scenario.
 * <p>
 * Lookup order: full scenario, default scenario, default use case, then global default. Both entry
 * points (extension point type and extension point name) share the same order.
 */
@Component
@Slf4j
public class GXExtensionExecutor extends GXAbstractComponentExecutor {
    private static final String DEFAULT_BIZ_SCENARIO_IDENTITY = GXBizScenario.newDefault().getUniqueIdentity();

    @SuppressWarnings("NullAway.Init")
    @Resource
    private GXExtensionRepository extensionRepository;

    @Override
    protected <C> C locateComponent(Class<C> targetClz, GXBizScenario bizScenario) {
        Objects.requireNonNull(targetClz, "targetClz cannot be null");
        C extension = locateExtension(targetClz, bizScenario);
        if (!targetClz.isInstance(extension)) {
            throw new GXExtensionException("Extension implementation does not implement requested extension point: "
                    + GXBizScenario.asciiSafe(targetClz.getName()) + ", actual="
                    + GXBizScenario.asciiSafe(extension.getClass().getName()) + ", bizScenario="
                    + GXBizScenario.asciiSafe(bizScenario.getUniqueIdentity()), HttpStatus.HTTP_INTERNAL_ERROR);
        }
        logLocated(extension);
        return extension;
    }

    @Override
    protected <C> C locateComponent(String extensionPointName, String bizScenarioUniqueIdentity) {
        Objects.requireNonNull(extensionPointName, "extensionPointName cannot be null");
        Objects.requireNonNull(bizScenarioUniqueIdentity, "bizScenarioUniqueIdentity cannot be null");
        C extension = locateExtensionByName(extensionPointName,
                GXBizScenario.fromUniqueIdentity(bizScenarioUniqueIdentity));
        logLocated(extension);
        return extension;
    }

    /**
     * Locates an extension by applying the scenario fallback order.
     *
     * @param targetClz   extension point interface
     * @param bizScenario requested business scenario
     * @return matching implementation, never {@code null}
     * @throws GXExtensionException when no coordinate matches
     */
    protected <E> E locateExtension(Class<E> targetClz, GXBizScenario bizScenario) {
        Objects.requireNonNull(targetClz, "targetClz cannot be null");
        Objects.requireNonNull(bizScenario, "bizScenario cannot be null");
        return locateExtensionByName(targetClz.getName(), bizScenario);
    }

    private <E> E locateExtensionByName(String extensionPointName, GXBizScenario bizScenario) {
        String exactIdentity = bizScenario.getUniqueIdentity();
        GXExtensionPoint extension = locate(extensionPointName, exactIdentity);
        if (extension != null) {
            return cast(extension);
        }
        String defaultScenarioIdentity = bizScenario.getIdentityWithDefaultScenario();
        if (!defaultScenarioIdentity.equals(exactIdentity)) {
            extension = locate(extensionPointName, defaultScenarioIdentity);
            if (extension != null) {
                return cast(extension);
            }
        }
        String defaultUseCaseIdentity = bizScenario.getIdentityWithDefaultUseCase();
        if (!defaultUseCaseIdentity.equals(exactIdentity)
                && !defaultUseCaseIdentity.equals(defaultScenarioIdentity)) {
            extension = locate(extensionPointName, defaultUseCaseIdentity);
            if (extension != null) {
                return cast(extension);
            }
        }
        if (!DEFAULT_BIZ_SCENARIO_IDENTITY.equals(exactIdentity)
                && !DEFAULT_BIZ_SCENARIO_IDENTITY.equals(defaultScenarioIdentity)
                && !DEFAULT_BIZ_SCENARIO_IDENTITY.equals(defaultUseCaseIdentity)) {
            extension = locate(extensionPointName, DEFAULT_BIZ_SCENARIO_IDENTITY);
            if (extension != null) {
                return cast(extension);
            }
        }
        throw new GXExtensionException("Can not find extension with ExtensionPoint: "
                + GXBizScenario.asciiSafe(extensionPointName) + " BizScenario:"
                + GXBizScenario.asciiSafe(exactIdentity), HttpStatus.HTTP_NOT_FOUND);
    }

    private @Nullable GXExtensionPoint locate(String extensionPointName, String uniqueIdentity) {
        return extensionRepository.findExtension(extensionPointName, uniqueIdentity).orElse(null);
    }

    @SuppressWarnings("unchecked")
    private <E> E cast(GXExtensionPoint extension) {
        return (E) extension;
    }

    private void logLocated(Object extension) {
        if (log.isDebugEnabled()) {
            log.debug("[Located Extension]: {}", extension.getClass().getSimpleName());
        }
    }
}
