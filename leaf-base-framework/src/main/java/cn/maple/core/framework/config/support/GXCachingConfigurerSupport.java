package cn.maple.core.framework.config.support;

import org.jspecify.annotations.Nullable;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.CachingConfigurer;
import org.springframework.cache.caffeine.CaffeineCacheManager;
import org.springframework.cache.interceptor.CacheErrorHandler;
import org.springframework.cache.interceptor.SimpleCacheErrorHandler;

/**
 * 框架默认的 Spring 缓存配置器，提供主 {@code caffeineCacheManager} 与只记录不重抛的
 * {@link CacheErrorHandler}。
 *
 * <p>由 {@link GXCachingConfigurerAutoConfiguration} 在容器中不存在其他
 * {@link CachingConfigurer} 且存在 {@code caffeineCacheManager} Bean 时自动注册；
 * 不再通过组件扫描注册，避免与其他 {@link CachingConfigurer} Bean 冲突。</p>
 */
public class GXCachingConfigurerSupport implements CachingConfigurer {
    private final CaffeineCacheManager caffeineCacheManager;
    private final CacheErrorHandler cacheErrorHandler = new LoggingCacheErrorHandler();

    public GXCachingConfigurerSupport(@Qualifier("caffeineCacheManager") CaffeineCacheManager caffeineCacheManager) {
        this.caffeineCacheManager = caffeineCacheManager;
    }

    @Override
    public CacheManager cacheManager() {
        return caffeineCacheManager;
    }

    @Override
    public CacheErrorHandler errorHandler() {
        return cacheErrorHandler;
    }

    static class LoggingCacheErrorHandler extends SimpleCacheErrorHandler {
        private static final Logger log = LoggerFactory.getLogger(LoggingCacheErrorHandler.class);

        @Override
        public void handleCacheGetError(RuntimeException exception, Cache cache, Object key) {
            log.error("Cache get failed: cacheName={}, key={}", getCacheName(cache), key, exception);
        }

        @Override
        public void handleCachePutError(RuntimeException exception, Cache cache, Object key, @Nullable Object value) {
            log.error("Cache put failed: cacheName={}, key={}", getCacheName(cache), key, exception);
        }

        @Override
        public void handleCacheEvictError(RuntimeException exception, Cache cache, Object key) {
            log.error("Cache evict failed: cacheName={}, key={}", getCacheName(cache), key, exception);
        }

        @Override
        public void handleCacheClearError(RuntimeException exception, Cache cache) {
            log.error("Cache clear failed: cacheName={}", getCacheName(cache), exception);
        }

        private String getCacheName(Cache cache) {
            return cache == null ? "unknown" : cache.getName();
        }
    }
}
