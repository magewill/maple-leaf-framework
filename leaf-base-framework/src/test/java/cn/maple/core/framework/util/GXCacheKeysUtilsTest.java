package cn.maple.core.framework.util;

import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;

class GXCacheKeysUtilsTest {

    private final GXCacheKeysUtils cacheKeysUtils = new GXCacheKeysUtils();

    @Test
    void blankConfigNameFallsBackToDefaultPrefix() {
        String key = uniqueKey();

        assertEquals("maple:default:" + key, cacheKeysUtils.getCacheKey(null, key));
        assertEquals("maple:default:" + key, cacheKeysUtils.getCacheKey(" ", key));
        assertEquals("maple:default:key", cacheKeysUtils.getCacheKey(null, " "));
    }

    @Test
    void missingPropertiesFallsBackToDefaultPrefix() {
        String key = uniqueKey();
        try (MockedStatic<GXSpringContextUtils> spring = Mockito.mockStatic(GXSpringContextUtils.class)) {
            spring.when(() -> GXSpringContextUtils.getBean(GXCacheKeysUtils.CacheKeysProperties.class))
                    .thenReturn(null);

            assertEquals("maple:default:" + key, cacheKeysUtils.getCacheKey("biz-" + key, key));
        }
    }

    @Test
    void missingKeyListFallsBackToDefaultPrefixWithoutNpe() {
        String key = uniqueKey();
        GXCacheKeysUtils.CacheKeysProperties properties = new GXCacheKeysUtils.CacheKeysProperties();
        properties.setKeys(null);
        try (MockedStatic<GXSpringContextUtils> spring = Mockito.mockStatic(GXSpringContextUtils.class)) {
            spring.when(() -> GXSpringContextUtils.getBean(GXCacheKeysUtils.CacheKeysProperties.class))
                    .thenReturn(properties);

            assertEquals("maple:default:" + key, cacheKeysUtils.getCacheKey("biz-" + key, key));
            assertEquals("maple:default:" + key, cacheKeysUtils.getCacheKey("biz-" + key, key));
        }
    }

    @Test
    void emptyKeyListAndNullEntriesFallBackToDefaultPrefix() {
        String key = uniqueKey();
        GXCacheKeysUtils.CacheKeysProperties properties = new GXCacheKeysUtils.CacheKeysProperties();
        properties.setKeys(List.of());
        try (MockedStatic<GXSpringContextUtils> spring = Mockito.mockStatic(GXSpringContextUtils.class)) {
            spring.when(() -> GXSpringContextUtils.getBean(GXCacheKeysUtils.CacheKeysProperties.class))
                    .thenReturn(properties);
            assertEquals("maple:default:" + key, cacheKeysUtils.getCacheKey("empty-" + key, key));

            properties.setKeys(Arrays.asList(null, Map.of("biz-" + key, "maple:biz")));
            spring.when(() -> GXSpringContextUtils.getBean(GXCacheKeysUtils.CacheKeysProperties.class))
                    .thenReturn(properties);
            assertEquals("maple:biz:" + key, cacheKeysUtils.getCacheKey("biz-" + key, key));
        }
    }

    @Test
    void configuredPrefixIsUsedAndBlankKeyFallsBackToKeyLiteral() {
        String key = uniqueKey();
        String configName = "biz-" + key;
        GXCacheKeysUtils.CacheKeysProperties properties = new GXCacheKeysUtils.CacheKeysProperties();
        properties.setKeys(List.of(Map.of(configName, "maple:" + key)));
        try (MockedStatic<GXSpringContextUtils> spring = Mockito.mockStatic(GXSpringContextUtils.class)) {
            spring.when(() -> GXSpringContextUtils.getBean(GXCacheKeysUtils.CacheKeysProperties.class))
                    .thenReturn(properties);

            assertEquals("maple:" + key + ":item", cacheKeysUtils.getCacheKey(configName, "item"));
            assertEquals("maple:" + key + ":key", cacheKeysUtils.getCacheKey(configName, " "));
            assertEquals("maple:default:item", cacheKeysUtils.getCacheKey("unknown-" + key, "item"));
        }
    }

    private static String uniqueKey() {
        return UUID.randomUUID().toString();
    }
}
