package cn.maple.core.datasource.cache;

import lombok.extern.slf4j.Slf4j;
import org.apache.ibatis.cache.decorators.LoggingCache;
import org.jspecify.annotations.Nullable;

import java.util.concurrent.locks.ReadWriteLock;

@Slf4j
public class GXLoggingRedisCache extends LoggingCache {
    private final GXMybatisPlusRedissonCache delegate;

    public GXLoggingRedisCache(String id) {
        this(new GXMybatisPlusRedissonCache(id));
    }

    private GXLoggingRedisCache(GXMybatisPlusRedissonCache delegate) {
        super(delegate);
        this.delegate = delegate;
        log.debug("Initialized MyBatis logging Redis cache: id={}", delegate.getId());
    }

    @Override
    public @Nullable ReadWriteLock getReadWriteLock() {
        return delegate.getReadWriteLock();
    }
}
