package cn.maple.redisson.services;

import cn.maple.core.framework.service.GXBaseCacheService;
import org.redisson.api.RLock;
import org.redisson.api.RReadWriteLock;
import org.redisson.api.RedissonClient;

import java.util.Map;

public interface GXRedissonCacheService extends GXBaseCacheService {
    /**
     * 获取RedissonClient客户端实例
     *
     * @return RedissonClient
     */
    RedissonClient getRedissonClient();

    RLock getLock(String lockName);

    RReadWriteLock getReadWriteLock(String lockName);

    RLock getReadLock(String lockName);

    RLock getWriteLock(String lockName);

    /**
     * 获取指定桶中的所有数据
     *
     * @param bucketName 桶名字
     * @return 桶中所有的数据
     */
    Map<Object, Object> getBucketAllData(String bucketName);

    /**
     * 获取指定桶中的数据。
     * <p>
     * {@code count} 是 Redisson SCAN 的批大小（1..1000），<b>不是</b>返回条数上限：
     * 该方法会物化所有匹配的键与值，桶很大时不应用于热路径。
     *
     * @param bucketName 桶名字
     * @param count      SCAN 批大小，取值 1..1000
     * @return 匹配到的全部数据
     */
    Map<Object, Object> getBucketAllData(String bucketName, int count);

    /**
     * 获取指定桶中匹配 {@code pattern} 的数据。
     * <p>
     * {@code count} 是 Redisson SCAN 的批大小（1..1000），<b>不是</b>返回条数上限。
     *
     * @param bucketName 桶名字
     * @param count      SCAN 批大小，取值 1..1000
     * @param pattern    redis key pattern，为空时等价于不带 pattern 的重载
     * @return 匹配到的全部数据
     */
    Map<Object, Object> getBucketAllData(String bucketName, int count, String pattern);

    /**
     * 批量设置缓存数据
     *
     * @param bucketName 存储桶的名字
     * @param data       存储的数据
     */
    void setBucketAllData(String bucketName, Map<Object, Object> data);

    /**
     * 批量设置缓存数据
     *
     * @param bucketName 存储桶的名字
     * @param data       存储的数据
     * @param batchSize  每批 putAll 的切片大小，取值 1..2000；所有条目都会被写入，不是条数上限
     */
    void setBucketAllData(String bucketName, Map<Object, Object> data, int batchSize);

    /**
     * 删除指定Bucket中的数据
     *
     * @param bucketName 存储桶的名字
     */
    boolean deleteBucketAllData(String bucketName);
}
