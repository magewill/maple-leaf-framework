package cn.maple.core.datasource.cache;

import cn.maple.core.datasource.config.GXDynamicContextHolder;
import cn.maple.core.datasource.config.GXLogCapture;
import cn.maple.core.framework.util.GXSpringContextUtils;
import cn.maple.redisson.services.GXRedissonCacheService;
import org.apache.ibatis.annotations.CacheNamespace;
import org.apache.ibatis.cache.CacheException;
import org.apache.logging.log4j.Level;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.redisson.api.RReadWriteLock;
import org.redisson.api.RedissonClient;
import org.springframework.context.ApplicationContext;
import org.springframework.core.env.Environment;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReadWriteLock;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;

class GXMybatisPlusRedissonCacheTest {
    @AfterEach
    void clearDynamicDataSourceContext() {
        GXDynamicContextHolder.clear();
    }

    @Test
    void rejectsBlankCacheId() {
        assertThrows(IllegalArgumentException.class, () -> new GXMybatisPlusRedissonCache(" "));
        assertThrows(IllegalArgumentException.class, () -> new GXMybatisPlusRedissonCache(null));
    }

    @Test
    void putGetRemoveClearAndSizeDelegateToCacheService() {
        GXRedissonCacheService service = usableService();
        try (MockedStatic<GXSpringContextUtils> ignored = interceptService(service)) {
            GXMybatisPlusRedissonCache cache = new GXMybatisPlusRedissonCache("com.example.mapper.UserMapper");

            cache.putObject("key", "value");
            Mockito.verify(service).setCache("com.example.mapper.UserMapper", "k:key", (Object) "value");

            Mockito.when(service.getCache("com.example.mapper.UserMapper", "k:key")).thenReturn("value");
            assertEquals("value", cache.getObject("key"));

            Mockito.when(service.deleteCache("com.example.mapper.UserMapper", "k:key")).thenReturn("value");
            assertEquals("value", cache.removeObject("key"));

            cache.clear();
            Mockito.verify(service).clear("com.example.mapper.UserMapper");

            Mockito.when(service.size("com.example.mapper.UserMapper")).thenReturn(3);
            assertEquals(3, cache.getSize());
        }
    }

    @Test
    void longKeysUsePrefixedSha256AndCannotCollideWithRawKeys() throws Exception {
        GXRedissonCacheService service = usableService();
        try (MockedStatic<GXSpringContextUtils> ignored = interceptService(service)) {
            GXMybatisPlusRedissonCache cache = new GXMybatisPlusRedissonCache("com.example.mapper.KeyMapper");
            String rawMd5LikeKey = "d41d8cd98f00b204e9800998ecf8427e";
            String longKey = "x".repeat(200);

            cache.putObject(rawMd5LikeKey, "raw");
            cache.putObject(longKey, "long");

            ArgumentCaptor<String> keys = ArgumentCaptor.forClass(String.class);
            Mockito.verify(service, Mockito.times(2))
                    .setCache(eq("com.example.mapper.KeyMapper"), keys.capture(), any(Object.class));
            assertEquals("k:" + rawMd5LikeKey, keys.getAllValues().get(0));
            String expectedHash = HexFormat.of().formatHex(
                    MessageDigest.getInstance("SHA-256").digest(longKey.getBytes(StandardCharsets.UTF_8)));
            assertEquals("h:" + expectedHash, keys.getAllValues().get(1));
            assertEquals(66, keys.getAllValues().get(1).length());
        }
    }

    @Test
    void scopesKeysByApplicationNameAndDynamicDataSource() {
        GXRedissonCacheService service = usableService();
        ApplicationContext context = Mockito.mock(ApplicationContext.class);
        Environment environment = Mockito.mock(Environment.class);
        Mockito.when(context.getEnvironment()).thenReturn(environment);
        Mockito.when(environment.getProperty("spring.application.name")).thenReturn("demo-app");

        try (MockedStatic<GXSpringContextUtils> springContext = interceptService(service)) {
            springContext.when(GXSpringContextUtils::getApplicationContext).thenReturn(context);
            GXMybatisPlusRedissonCache cache = new GXMybatisPlusRedissonCache("com.example.mapper.ScopedMapper");

            GXDynamicContextHolder.push("slave");
            try {
                cache.putObject("short", "onSlave");
            } finally {
                GXDynamicContextHolder.poll();
            }
            cache.putObject("short", "onDefault");

            Mockito.verify(service).setCache("com.example.mapper.ScopedMapper",
                    "k:app:demo-app:ds:slave:short", (Object) "onSlave");
            Mockito.verify(service).setCache("com.example.mapper.ScopedMapper",
                    "k:app:demo-app:short", (Object) "onDefault");
        }
    }

    @Test
    void resolvesTtlWithoutInitializingMapperClassAndSupportsLongIntervals() {
        GXRedissonCacheService service = usableService();
        try (MockedStatic<GXSpringContextUtils> ignored = interceptService(service)) {
            String annotatedId = AnnotatedMapper.class.getName();
            GXMybatisPlusRedissonCache annotatedCache = new GXMybatisPlusRedissonCache(annotatedId);
            annotatedCache.putObject("key", "value");
            Mockito.verify(service).setCache(annotatedId, "k:key", (Object) "value",
                    300_000, TimeUnit.MILLISECONDS);

            String longTtlId = LongTtlMapper.class.getName();
            GXMybatisPlusRedissonCache longTtlCache = new GXMybatisPlusRedissonCache(longTtlId);
            longTtlCache.putObject("key", "value");
            Mockito.verify(service).setCache(longTtlId, "k:key", (Object) "value",
                    3_000_000, TimeUnit.SECONDS);
        }
    }

    @Test
    void nonClassCacheIdUsesNonExpiringEntries() {
        GXRedissonCacheService service = usableService();
        try (MockedStatic<GXSpringContextUtils> ignored = interceptService(service)) {
            String xmlNamespace = "xml.mapper.UserMapper";
            GXMybatisPlusRedissonCache cache = new GXMybatisPlusRedissonCache(xmlNamespace);
            cache.putObject("key", "value");

            Mockito.verify(service).setCache(xmlNamespace, "k:key", (Object) "value");
            Mockito.verify(service, Mockito.never())
                    .setCache(anyString(), anyString(), any(Object.class), anyInt(), any(TimeUnit.class));
        }
    }

    @Test
    void clearFailureFailsClosedAndRetriesBeforeReadingStaleEntry() {
        GXRedissonCacheService service = usableService();
        String id = "com.example.mapper.FailingMapper";
        Mockito.doThrow(new IllegalStateException("redis down")).when(service).clear(id);
        Mockito.when(service.getCache(id, "k:key")).thenReturn("stale");

        try (MockedStatic<GXSpringContextUtils> ignored = interceptService(service)) {
            GXMybatisPlusRedissonCache cache = new GXMybatisPlusRedissonCache(id);

            assertThrows(CacheException.class, cache::clear);
            assertNull(cache.getObject("key"),
                    "A pending invalidation must prevent serving stale Redis entries");
            Mockito.verify(service, Mockito.never()).getCache(anyString(), anyString());

            Mockito.doNothing().when(service).clear(id);
            Mockito.when(service.getCache(id, "k:key")).thenReturn("fresh");
            assertEquals("fresh", cache.getObject("key"));
            assertEquals("fresh", cache.getObject("key"));

            Mockito.verify(service, Mockito.times(3)).clear(id);
            Mockito.verify(service, Mockito.times(2)).getCache(id, "k:key");
        }
    }

    @Test
    void removeFailureFailsClosedAndMarksInvalidationPending() {
        GXRedissonCacheService service = usableService();
        String id = "com.example.mapper.RemoveFailureMapper";
        Mockito.when(service.deleteCache(id, "k:key")).thenThrow(new IllegalStateException("redis down"));

        try (MockedStatic<GXSpringContextUtils> ignored = interceptService(service)) {
            GXMybatisPlusRedissonCache cache = new GXMybatisPlusRedissonCache(id);

            assertThrows(CacheException.class, () -> cache.removeObject("key"));

            cache.getObject("key");
            Mockito.verify(service).clear(id);
        }
    }

    @Test
    void unavailableServiceDegradesReadsAndFailsClosedForInvalidation() {
        ApplicationContext context = Mockito.mock(ApplicationContext.class);
        try (MockedStatic<GXSpringContextUtils> springContext = Mockito.mockStatic(GXSpringContextUtils.class)) {
            springContext.when(GXSpringContextUtils::getApplicationContext).thenReturn(context);
            GXLogCapture capture = GXLogCapture.attach(GXMybatisPlusRedissonCache.class);
            try {
                GXMybatisPlusRedissonCache cache = new GXMybatisPlusRedissonCache("com.example.mapper.NoRedisMapper");

                assertNull(cache.getObject("key"));
                assertDoesNotThrow(() -> cache.putObject("key", "value"));
                assertThrows(CacheException.class, cache::clear);
                assertThrows(CacheException.class, () -> cache.removeObject("key"));
                assertNull(cache.getReadWriteLock());
                assertEquals(0, cache.getSize());
                assertTrue(capture.hasEvent(Level.WARN, "GXRedissonCacheService is unavailable"));
            } finally {
                capture.detach();
            }
        }
    }

    @Test
    void readLockDelegatesThroughLoggingCacheAndEqualsUsesId() {
        GXRedissonCacheService service = usableService();
        RReadWriteLock lock = Mockito.mock(RReadWriteLock.class);
        Mockito.when(service.getReadWriteLock(anyString())).thenReturn(lock);
        String id = "lock-mapper";

        try (MockedStatic<GXSpringContextUtils> ignored = interceptService(service)) {
            GXMybatisPlusRedissonCache baseCache = new GXMybatisPlusRedissonCache(id);
            GXLoggingRedisCache loggingCache = new GXLoggingRedisCache(id);

            ReadWriteLock baseLock = baseCache.getReadWriteLock();
            assertSame(lock, baseLock);
            assertSame(lock, loggingCache.getReadWriteLock());

            assertEquals(baseCache, loggingCache);
            assertEquals(baseCache.hashCode(), loggingCache.hashCode());
            GXMybatisPlusRedissonCache otherCache = new GXMybatisPlusRedissonCache("other-mapper");
            assertFalse(baseCache.equals(otherCache));
        }
    }

    private static GXRedissonCacheService usableService() {
        GXRedissonCacheService service = Mockito.mock(GXRedissonCacheService.class);
        RedissonClient client = Mockito.mock(RedissonClient.class);
        Mockito.when(service.getRedissonClient()).thenReturn(client);
        Mockito.when(client.isShutdown()).thenReturn(false);
        Mockito.when(client.isShuttingDown()).thenReturn(false);
        return service;
    }

    private static MockedStatic<GXSpringContextUtils> interceptService(GXRedissonCacheService service) {
        MockedStatic<GXSpringContextUtils> springContext = Mockito.mockStatic(GXSpringContextUtils.class);
        springContext.when(() -> GXSpringContextUtils.getBean(GXRedissonCacheService.class)).thenReturn(service);
        return springContext;
    }

    @CacheNamespace(implementation = GXMybatisPlusRedissonCache.class, flushInterval = 300_000L)
    private static class AnnotatedMapper {
        static {
            failIfInitialized();
        }

        private static void failIfInitialized() {
            throw new IllegalStateException("mapper static initializer must not run");
        }
    }

    @CacheNamespace(implementation = GXMybatisPlusRedissonCache.class, flushInterval = 3_000_000_000L)
    private static class LongTtlMapper {
    }
}
