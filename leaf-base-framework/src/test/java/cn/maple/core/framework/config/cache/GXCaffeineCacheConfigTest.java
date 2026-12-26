package cn.maple.core.framework.config.cache;

import cn.maple.core.framework.properties.GXCaffeineCacheManagerProperties;
import cn.maple.core.framework.properties.GXCaffeineCacheProperties;
import org.junit.jupiter.api.Test;
import org.springframework.cache.caffeine.CaffeineCacheManager;

import com.github.benmanes.caffeine.cache.Cache;
import com.github.benmanes.caffeine.cache.Policy;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GXCaffeineCacheConfigTest {
    @Test
    void caffeineCacheManagerRegistersDefaultCachesWhenConfigIsEmpty() {
        GXCaffeineCacheManagerProperties properties = new GXCaffeineCacheManagerProperties();
        GXCaffeineCacheConfig config = new GXCaffeineCacheConfig(properties);

        CaffeineCacheManager cacheManager = config.caffeineCacheManager();

        assertNotNull(cacheManager.getCache("FRAMEWORK-CACHE"));
        assertNotNull(cacheManager.getCache("__DEFAULT__"));
    }

    @Test
    void caffeineCacheManagerRegistersCustomCaches() {
        GXCaffeineCacheManagerProperties properties = new GXCaffeineCacheManagerProperties();
        GXCaffeineCacheProperties cacheProperties = new GXCaffeineCacheProperties();
        cacheProperties.setInitialCapacity(8);
        cacheProperties.setMaximumSize(16L);
        cacheProperties.setExpireAfterWrite(60);
        cacheProperties.setRecordStats(true);
        Map<String, GXCaffeineCacheProperties> cacheConfig = new LinkedHashMap<>();
        cacheConfig.put("custom", cacheProperties);
        properties.setConfig(cacheConfig);
        GXCaffeineCacheConfig config = new GXCaffeineCacheConfig(properties);

        CaffeineCacheManager cacheManager = config.caffeineCacheManager();
        org.springframework.cache.Cache customCache = cacheManager.getCache("custom");

        assertNotNull(customCache);
        assertTrue(cacheManager.getCacheNames().contains("custom"));
    }

    @Test
    void caffeineCacheManagerRejectsUnsupportedRefreshAfterWrite() {
        GXCaffeineCacheManagerProperties properties = new GXCaffeineCacheManagerProperties();
        GXCaffeineCacheProperties cacheProperties = new GXCaffeineCacheProperties();
        cacheProperties.setRefreshAfterWrite(60);
        properties.setConfig(Map.of("custom", cacheProperties));
        GXCaffeineCacheConfig config = new GXCaffeineCacheConfig(properties);

        assertThrows(IllegalStateException.class, config::caffeineCacheManager);
    }

    @Test
    void caffeineCacheManagerRegistersAllDefaultCachesAndDisablesDynamicCreation() {
        GXCaffeineCacheConfig config = new GXCaffeineCacheConfig(new GXCaffeineCacheManagerProperties());

        CaffeineCacheManager cacheManager = config.caffeineCacheManager();

        List<String> expectedDefaultCaches = List.of(
                "FRAMEWORK-CACHE", "__DEFAULT__", "UNIVERSAL-CACHE",
                "BIZ-BACKEND-APP-CACHE", "BIZ-FRONTEND-APP-CACHE");
        assertEquals(Set.copyOf(expectedDefaultCaches), Set.copyOf(cacheManager.getCacheNames()));
        assertEquals(expectedDefaultCaches.size(), cacheManager.getCacheNames().size());
        assertNull(cacheManager.getCache("unregistered-cache"));
    }

    @Test
    void customCacheConfigOverridesDefaultCacheSettings() {
        GXCaffeineCacheManagerProperties properties = new GXCaffeineCacheManagerProperties();
        GXCaffeineCacheProperties cacheProperties = new GXCaffeineCacheProperties();
        cacheProperties.setMaximumSize(16L);
        properties.setConfig(Map.of("FRAMEWORK-CACHE", cacheProperties));

        CaffeineCacheManager cacheManager = new GXCaffeineCacheConfig(properties).caffeineCacheManager();
        org.springframework.cache.Cache springCache = cacheManager.getCache("FRAMEWORK-CACHE");
        assertNotNull(springCache);
        Cache<?, ?> nativeCache = (Cache<?, ?>) springCache.getNativeCache();
        Policy.Eviction<?, ?> eviction = nativeCache.policy().eviction().orElseThrow();
        assertEquals(16L, eviction.getMaximum());
    }

    @Test
    void caffeineCacheManagerRejectsBlankCacheNameAndNullProperties() {
        GXCaffeineCacheManagerProperties blankNameProperties = new GXCaffeineCacheManagerProperties();
        Map<String, GXCaffeineCacheProperties> config = new LinkedHashMap<>();
        config.put(" ", new GXCaffeineCacheProperties());
        blankNameProperties.setConfig(config);
        assertThrows(IllegalStateException.class, () -> new GXCaffeineCacheConfig(blankNameProperties).caffeineCacheManager());

        GXCaffeineCacheManagerProperties nullProperties = new GXCaffeineCacheManagerProperties();
        Map<String, GXCaffeineCacheProperties> nullValueConfig = new LinkedHashMap<>();
        nullValueConfig.put("custom", null);
        nullProperties.setConfig(nullValueConfig);
        assertThrows(IllegalStateException.class, () -> new GXCaffeineCacheConfig(nullProperties).caffeineCacheManager());
    }

    @Test
    void caffeineCacheManagerRejectsInvalidCacheSettings() {
        GXCaffeineCacheProperties cacheProperties = new GXCaffeineCacheProperties();
        cacheProperties.setMaximumSize(-1L);
        GXCaffeineCacheManagerProperties properties = new GXCaffeineCacheManagerProperties();
        properties.setConfig(Map.of("custom", cacheProperties));

        assertThrows(IllegalStateException.class, () -> new GXCaffeineCacheConfig(properties).caffeineCacheManager());
    }
}
