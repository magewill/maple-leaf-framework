package cn.maple.redisson.properties.local;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.context.annotation.PropertySource;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.core.env.StandardEnvironment;

import java.util.Arrays;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Regression guard: every local redisson properties bean must fall back to the {@code dev} profile
 * folder when {@code spring.profiles.active} is not set.
 * <p>
 * Before the fix the location was {@code classpath:/<placeholder>/...} with no default. With no
 * active profile the placeholder stayed unresolved, {@code ignoreResourceNotFound = true} swallowed
 * the failure, and the module started with an empty configuration instead of reading {@code dev}.
 * Sibling modules ({@code datasource}: {@code :dev}, {@code elasticsearch}: {@code :default})
 * already use a default, so this test keeps redisson aligned.
 * <p>
 * Scope note: this only proves the resolved path is the expected one. It does not prove that the
 * file exists on the classpath, which is why {@code stale/missing default} still needs the real
 * service tests.
 */
@DisplayName("local redisson @PropertySource profile fallback")
class GXLocalRedissonPropertySourceTest {

    private static final String PLACEHOLDER_OPEN = "$" + "{";

    @Test
    @DisplayName("every local properties class resolves to classpath:/dev/<file>")
    void localPropertySourcesResolveToDevWithoutActiveProfile() {
        StandardEnvironment environment = new StandardEnvironment();
        environment.getPropertySources().remove(StandardEnvironment.SYSTEM_PROPERTIES_PROPERTY_SOURCE_NAME);
        environment.getPropertySources().remove(StandardEnvironment.SYSTEM_ENVIRONMENT_PROPERTY_SOURCE_NAME);

        assertResolvable(environment, GXLocalRedissonProperties.class, "redisson.yml");
        assertResolvable(environment, GXLocalRedissonMQProperties.class, "redisson-mq.yml");
        assertResolvable(environment, GXLocalRedissonCacheManagerProperties.class, "redisson-cache-config.yml");
        assertResolvable(environment, GXLocalRedissonStreamMQProperties.class, "redisson-stream-mq.yml");
    }

    private static void assertResolvable(StandardEnvironment environment,
                                         Class<?> type,
                                         String expectedFileName) {
        PropertySource propertySource = AnnotatedElementUtils
                .findMergedAnnotation(type, PropertySource.class);
        assertTrue(propertySource != null, type.getSimpleName() + " must declare @PropertySource");

        String[] locations = propertySource.value();
        assertTrue(locations.length == 1,
                type.getSimpleName() + " must declare exactly one @PropertySource location, actual="
                        + Arrays.toString(locations));
        assertTrue(locations[0].contains(PLACEHOLDER_OPEN),
                type.getSimpleName() + " must keep the profile placeholder, actual=" + locations[0]);

        String resolved = environment.resolveRequiredPlaceholders(locations[0]);
        // Pin the whole path. Asserting only "some profile segment exists" would still accept
        // classpath:/default/... which does not exist in this repository, silently restoring the
        // empty-configuration behaviour this fix is meant to remove.
        assertEquals("classpath:/dev/" + expectedFileName, resolved,
                type.getSimpleName() + " must fall back to the dev profile directory");
    }
}