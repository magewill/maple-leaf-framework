package cn.maple.core.datasource.cache;

import cn.hutool.core.annotation.AnnotationUtil;
import cn.hutool.core.text.CharSequenceUtil;
import cn.maple.core.datasource.config.GXDynamicContextHolder;
import cn.maple.core.framework.util.GXSpringContextUtils;
import cn.maple.redisson.services.GXRedissonCacheService;
import lombok.extern.slf4j.Slf4j;
import org.apache.ibatis.annotations.CacheNamespace;
import org.apache.ibatis.cache.Cache;
import org.apache.ibatis.cache.CacheException;
import org.jspecify.annotations.Nullable;
import org.springframework.context.ApplicationContext;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.locks.ReadWriteLock;

/**
 * MyBatis second-level cache backed by Redisson.
 *
 * <p>Cache keys are scoped by application name and current dynamic datasource, then encoded as a
 * prefixed raw key (short keys) or a prefixed SHA-256 hash (long keys) to prevent raw/hash key
 * collisions. Read/put failures fail open to the database, while cache invalidation failures fail
 * closed with a {@link CacheException} and leave a local pending invalidation that is retried before
 * the next read or put.</p>
 */
@Slf4j
public class GXMybatisPlusRedissonCache implements Cache {
    private static final int MAX_RAW_KEY_LENGTH = 64;
    private static final String RAW_KEY_PREFIX = "k:";
    private static final String HASHED_KEY_PREFIX = "h:";
    private static final String APPLICATION_NAME_PROPERTY = "spring.application.name";
    private static final long SERVICE_RETRY_INTERVAL_NANOS = TimeUnit.SECONDS.toNanos(5);
    private static final String LOCK_NAME_PREFIX = "mybatis:cache:lock:";

    private final String id;
    private final long flushIntervalMillis;
    private final Object serviceLock = new Object();

    private volatile @Nullable GXRedissonCacheService redissonCacheService;
    private volatile @Nullable String applicationPrefix;
    private volatile long nextServiceResolveNanos;
    private volatile boolean serviceUnavailableLogged;
    private volatile boolean invalidationPending;

    public GXMybatisPlusRedissonCache(String id) {
        if (CharSequenceUtil.isBlank(id)) {
            throw new IllegalArgumentException("Cache instances require a non-blank ID");
        }
        this.id = id;
        this.flushIntervalMillis = resolveFlushIntervalMillis(id);
        log.debug("Initialized MyBatis Redisson cache: id={}, ttlMillis={}", id, flushIntervalMillis);
    }

    private @Nullable GXRedissonCacheService getRedissonCacheService() {
        GXRedissonCacheService service = redissonCacheService;
        if (service != null) {
            return service;
        }
        if (System.nanoTime() < nextServiceResolveNanos) {
            return null;
        }
        synchronized (serviceLock) {
            service = redissonCacheService;
            if (service != null) {
                return service;
            }
            long now = System.nanoTime();
            if (now < nextServiceResolveNanos) {
                return null;
            }
            try {
                service = GXSpringContextUtils.getBean(GXRedissonCacheService.class);
            } catch (RuntimeException e) {
                log.debug("Failed to resolve GXRedissonCacheService for MyBatis cache", e);
                service = null;
            }
            if (isUsable(service)) {
                redissonCacheService = service;
                serviceUnavailableLogged = false;
                nextServiceResolveNanos = 0L;
                return service;
            }
            // The Spring context may not be ready during early mapper initialization; do not cache
            // a negative result or log a warning until a context actually exists.
            if (GXSpringContextUtils.getApplicationContext() == null) {
                return null;
            }
            nextServiceResolveNanos = now + SERVICE_RETRY_INTERVAL_NANOS;
            logServiceUnavailableOnce();
            return null;
        }
    }

    private static boolean isUsable(@Nullable GXRedissonCacheService cacheService) {
        if (cacheService == null) {
            return false;
        }
        try {
            var client = cacheService.getRedissonClient();
            return client != null && !client.isShutdown() && !client.isShuttingDown();
        } catch (RuntimeException e) {
            return false;
        }
    }

    private void handleServiceFailure(GXRedissonCacheService service) {
        if (redissonCacheService != service) {
            return;
        }
        if (!isUsable(service)) {
            redissonCacheService = null;
            nextServiceResolveNanos = System.nanoTime() + SERVICE_RETRY_INTERVAL_NANOS;
        }
    }

    private void logServiceUnavailableOnce() {
        if (!serviceUnavailableLogged) {
            serviceUnavailableLogged = true;
            log.warn("GXRedissonCacheService is unavailable; MyBatis cache falls back to database reads: id={}", id);
        }
    }

    private static long resolveFlushIntervalMillis(String id) {
        try {
            Class<?> mapperClass = loadMapperClass(id);
            CacheNamespace cacheNamespace = AnnotationUtil.getAnnotation(mapperClass, CacheNamespace.class);
            if (cacheNamespace == null || cacheNamespace.flushInterval() <= 0) {
                return 0L;
            }
            return cacheNamespace.flushInterval();
        } catch (ClassNotFoundException e) {
            log.debug("Cache id is not a loadable mapper class, use non-expiring cache entries: id={}", id);
            return 0L;
        } catch (LinkageError e) {
            log.warn("Failed to link MyBatis cache class, use non-expiring cache entries: id={}", id, e);
            return 0L;
        } catch (RuntimeException e) {
            log.warn("Failed to resolve MyBatis cache flushInterval, use non-expiring cache entries: id={}", id, e);
            return 0L;
        }
    }

    /**
     * Loads the mapper class without running its static initializer and prefers the thread context
     * classloader, falling back to the cache class's own loader.
     */
    private static Class<?> loadMapperClass(String id) throws ClassNotFoundException {
        ClassLoader contextLoader = Thread.currentThread().getContextClassLoader();
        ClassLoader fallbackLoader = GXMybatisPlusRedissonCache.class.getClassLoader();
        ClassLoader primaryLoader = contextLoader != null ? contextLoader : fallbackLoader;
        try {
            return Class.forName(id, false, primaryLoader);
        } catch (ClassNotFoundException e) {
            if (primaryLoader != fallbackLoader && fallbackLoader != null) {
                return Class.forName(id, false, fallbackLoader);
            }
            throw e;
        }
    }

    private String generateStoreKey(Object key) {
        String keyText = Objects.toString(key, "null");
        String prefix = applicationPrefix();
        String dataSource = GXDynamicContextHolder.peek();
        StringBuilder scopedKey = new StringBuilder(keyText.length() + 64);
        if (!prefix.isEmpty()) {
            scopedKey.append("app:").append(prefix).append(':');
        }
        if (CharSequenceUtil.isNotBlank(dataSource)) {
            scopedKey.append("ds:").append(dataSource).append(':');
        }
        scopedKey.append(keyText);
        return generateCacheKey(scopedKey.toString());
    }

    private static String generateCacheKey(String keyText) {
        if (keyText.length() <= MAX_RAW_KEY_LENGTH) {
            return RAW_KEY_PREFIX + keyText;
        }
        return HASHED_KEY_PREFIX + sha256Hex(keyText);
    }

    private static String sha256Hex(String keyText) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(keyText.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException e) {
            throw new IllegalStateException("SHA-256 algorithm is unavailable", e);
        }
    }

    private String applicationPrefix() {
        String prefix = applicationPrefix;
        if (prefix != null) {
            return prefix;
        }
        ApplicationContext context = GXSpringContextUtils.getApplicationContext();
        if (context == null) {
            return "";
        }
        String applicationName;
        try {
            applicationName = context.getEnvironment().getProperty(APPLICATION_NAME_PROPERTY);
        } catch (RuntimeException e) {
            log.debug("Failed to read application name for MyBatis cache key scope", e);
            applicationName = null;
        }
        String normalized = applicationName == null || applicationName.isBlank() ? "" : applicationName.trim();
        applicationPrefix = normalized;
        return normalized;
    }

    private static String describeKey(String storeKey) {
        if (storeKey.startsWith(HASHED_KEY_PREFIX)) {
            return storeKey;
        }
        return RAW_KEY_PREFIX + "<len=" + (storeKey.length() - RAW_KEY_PREFIX.length()) + ">";
    }

    private void putWithTtl(GXRedissonCacheService cacheService, String storeKey, Object value) {
        if (flushIntervalMillis <= 0L) {
            cacheService.setCache(id, storeKey, value);
            return;
        }
        if (flushIntervalMillis <= Integer.MAX_VALUE) {
            cacheService.setCache(id, storeKey, value, (int) flushIntervalMillis, TimeUnit.MILLISECONDS);
            return;
        }
        long ttlSeconds = flushIntervalMillis / 1_000L + (flushIntervalMillis % 1_000L == 0L ? 0L : 1L);
        if (ttlSeconds <= Integer.MAX_VALUE) {
            cacheService.setCache(id, storeKey, value, (int) ttlSeconds, TimeUnit.SECONDS);
            return;
        }
        log.warn("MyBatis cache flushInterval [{}] ms exceeds supported max, cap to {} seconds",
                flushIntervalMillis, Integer.MAX_VALUE);
        cacheService.setCache(id, storeKey, value, Integer.MAX_VALUE, TimeUnit.SECONDS);
    }

    /**
     * Retries a previously failed invalidation before the next read/put. While the retry fails the
     * cache refuses to read or write entries, preventing stale data from being served locally.
     */
    private boolean retryPendingInvalidation() {
        GXRedissonCacheService cacheService = getRedissonCacheService();
        if (cacheService == null) {
            return false;
        }
        try {
            cacheService.clear(id);
            invalidationPending = false;
            log.debug("Retried pending MyBatis cache invalidation successfully: id={}", id);
            return true;
        } catch (RuntimeException e) {
            handleServiceFailure(cacheService);
            log.debug("Retry of pending MyBatis cache invalidation failed: id={}", id, e);
            return false;
        }
    }

    @Override
    public String getId() {
        return id;
    }

    @Override
    public void putObject(Object key, Object value) {
        if (value == null) {
            return;
        }
        if (invalidationPending && !retryPendingInvalidation()) {
            return;
        }
        GXRedissonCacheService cacheService = getRedissonCacheService();
        if (cacheService == null) {
            return;
        }
        String storeKey;
        try {
            storeKey = generateStoreKey(key);
        } catch (RuntimeException e) {
            log.warn("Failed to build MyBatis cache key for put: id={}", id, e);
            return;
        }
        try {
            putWithTtl(cacheService, storeKey, value);
            log.trace("MyBatis cache put: id={}, key={}", id, describeKey(storeKey));
        } catch (RuntimeException e) {
            handleServiceFailure(cacheService);
            log.warn("Failed to put MyBatis cache entry: id={}, key={}", id, describeKey(storeKey), e);
        }
    }

    @Override
    public @Nullable Object getObject(Object key) {
        if (invalidationPending && !retryPendingInvalidation()) {
            return null;
        }
        GXRedissonCacheService cacheService = getRedissonCacheService();
        if (cacheService == null) {
            return null;
        }
        String storeKey;
        try {
            storeKey = generateStoreKey(key);
        } catch (RuntimeException e) {
            log.warn("Failed to build MyBatis cache key for get: id={}", id, e);
            return null;
        }
        try {
            Object value = cacheService.getCache(id, storeKey);
            log.trace("MyBatis cache get: id={}, key={}, hit={}", id, describeKey(storeKey), value != null);
            return value;
        } catch (RuntimeException e) {
            handleServiceFailure(cacheService);
            log.warn("Failed to get MyBatis cache entry: id={}, key={}", id, describeKey(storeKey), e);
            return null;
        }
    }

    @Override
    public @Nullable Object removeObject(Object key) {
        GXRedissonCacheService cacheService = getRedissonCacheService();
        if (cacheService == null) {
            invalidationPending = true;
            log.error("Failed to remove MyBatis cache entry because GXRedissonCacheService is unavailable: id={}", id);
            throw new CacheException("GXRedissonCacheService is unavailable for MyBatis cache: " + id);
        }
        String storeKey;
        try {
            storeKey = generateStoreKey(key);
        } catch (RuntimeException e) {
            invalidationPending = true;
            log.error("Failed to build MyBatis cache key for removal: id={}", id, e);
            throw new CacheException("Failed to build MyBatis cache key for removal: id=" + id, e);
        }
        try {
            Object removed = cacheService.deleteCache(id, storeKey);
            log.trace("MyBatis cache remove: id={}, key={}, removed={}", id, describeKey(storeKey), removed != null);
            return removed;
        } catch (RuntimeException e) {
            invalidationPending = true;
            handleServiceFailure(cacheService);
            log.error("Failed to remove MyBatis cache entry: id={}, key={}", id, describeKey(storeKey), e);
            throw new CacheException("Failed to remove MyBatis cache entry: id=" + id, e);
        }
    }

    @Override
    public void clear() {
        GXRedissonCacheService cacheService = getRedissonCacheService();
        if (cacheService == null) {
            invalidationPending = true;
            log.error("Failed to clear MyBatis cache because GXRedissonCacheService is unavailable: id={}", id);
            throw new CacheException("GXRedissonCacheService is unavailable for MyBatis cache: " + id);
        }
        try {
            cacheService.clear(id);
            invalidationPending = false;
            log.debug("MyBatis cache cleared: id={}", id);
        } catch (RuntimeException e) {
            invalidationPending = true;
            handleServiceFailure(cacheService);
            log.error("Failed to clear MyBatis cache: id={}", id, e);
            throw new CacheException("Failed to clear MyBatis cache: id=" + id, e);
        }
    }

    @Override
    public int getSize() {
        GXRedissonCacheService cacheService = getRedissonCacheService();
        if (cacheService == null) {
            return 0;
        }
        try {
            Integer size = cacheService.size(id);
            return size == null ? 0 : size;
        } catch (RuntimeException e) {
            handleServiceFailure(cacheService);
            log.warn("Failed to get MyBatis cache size: id={}", id, e);
            return 0;
        }
    }

    @Override
    public @Nullable ReadWriteLock getReadWriteLock() {
        GXRedissonCacheService cacheService = getRedissonCacheService();
        if (cacheService == null) {
            return null;
        }
        try {
            return cacheService.getReadWriteLock(LOCK_NAME_PREFIX + generateCacheKey(id));
        } catch (RuntimeException e) {
            handleServiceFailure(cacheService);
            log.warn("Failed to get MyBatis cache lock: id={}", id, e);
            return null;
        }
    }

    @Override
    public boolean equals(Object other) {
        if (this == other) {
            return true;
        }
        if (!(other instanceof Cache otherCache)) {
            return false;
        }
        return id.equals(otherCache.getId());
    }

    @Override
    public int hashCode() {
        return id.hashCode();
    }
}
