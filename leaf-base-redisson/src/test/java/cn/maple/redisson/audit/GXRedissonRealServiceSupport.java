package cn.maple.redisson.audit;

import cn.maple.redisson.properties.GXRedissonStreamMQProperties;
import cn.maple.redisson.services.GXRedissonCacheService;
import cn.maple.redisson.stream.GXRedissonStreamMQManager;
import cn.maple.redisson.util.GXRedissonDelayMQUtils;
import cn.maple.redisson.util.GXRedissonMQUtils;
import cn.maple.redisson.util.GXRedissonUtils;
import org.redisson.api.RBlockingQueue;
import org.redisson.api.RedissonClient;
import org.redisson.client.codec.Codec;
import org.redisson.codec.JsonJacksonCodec;
import org.redisson.config.Config;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.context.ApplicationContext;

import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNotSame;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

/**
 * Shared assertions for the real-service local/nacos mode verification.
 * <p>
 * Both modes are expected to produce the same runtime behavior; only the configuration source
 * differs. Credentials are always read from the environment and never hard-coded.
 */
final class GXRedissonRealServiceSupport {

    static final String KEY_PREFIX = "audit:real:";
    static final String CONFIG_MAP_KEY = "singleServerConfig";
    static final long AWAIT_SECONDS = 15L;

    /**
     * Per-run cache name. A fixed name would delete a same-named cache that already exists in the
     * target database, so every run must own its cache exclusively. The name has to be known before
     * the context starts (it is written into the generated YAML), so it is derived from a run id
     * allocated once per test class.
     */
    static String cacheName(String runId) {
        return "audit-cache-" + runId;
    }

    static String newRunId() {
        return UUID.randomUUID().toString();
    }

    private GXRedissonRealServiceSupport() {
        throw new UnsupportedOperationException("Utility class must not be instantiated");
    }

    static String redisHost() {
        return requireEnv("AUDIT_REDIS_HOST");
    }

    static int redisPort() {
        return intEnv("AUDIT_REDIS_PORT", 6379);
    }

    static int redisDatabase() {
        return intEnv("AUDIT_REDIS_DATABASE", 0);
    }

    static String redisPassword() {
        return requireEnv("AUDIT_REDIS_PASSWORD");
    }

    static String redisUsername() {
        return optionalEnv("AUDIT_REDIS_USERNAME");
    }

    static String expectedRedisAddress() {
        return "redis://" + redisHost() + ":" + redisPort();
    }

    static String connectionYaml() {
        StringBuilder yaml = new StringBuilder();
        yaml.append("redisson:\n");
        yaml.append("  config:\n");
        yaml.append("    ").append(CONFIG_MAP_KEY).append(":\n");
        yaml.append("      address: \"").append(yamlEscape(expectedRedisAddress())).append("\"\n");
        String username = redisUsername();
        if (!username.isEmpty()) {
            yaml.append("      username: \"").append(yamlEscape(username)).append("\"\n");
        }
        yaml.append("      password: \"").append(yamlEscape(redisPassword())).append("\"\n");
        yaml.append("      database: ").append(redisDatabase()).append('\n');
        return yaml.toString();
    }

    /**
     * Cache config for the run. maxIdleTime is deliberately much larger than the assertion window:
     * a 1s idle timeout makes the entry expire between {@code cache.put} and
     * {@code remainTimeToLive} on a slow or GC-paused machine, which is flaky rather than wrong.
     */
    static String cacheYaml(String cacheName) {
        return """
                redisson:
                  config:
                    %s:
                      ttl: 600000
                      maxIdleTime: 30000
                      maxSize: 10000
                """.formatted(cacheName);
    }

    static String streamMqYaml() {
        return """
                redisson:
                  mq:
                    stream:
                      stream-prefix: "mq:stream:"
                      consumer-group: "default-group"
                      append-instance-id-to-consumer-name: true
                      blocking-timeout-millis: 300
                """;
    }

    static String mqYaml() {
        StringBuilder yaml = new StringBuilder();
        yaml.append("redisson:\n");
        yaml.append("  mq:\n");
        yaml.append("    config:\n");
        yaml.append("      ").append(CONFIG_MAP_KEY).append(":\n");
        yaml.append("        address: \"").append(yamlEscape(expectedRedisAddress())).append("\"\n");
        String username = redisUsername();
        if (!username.isEmpty()) {
            yaml.append("        username: \"").append(yamlEscape(username)).append("\"\n");
        }
        yaml.append("        password: \"").append(yamlEscape(redisPassword())).append("\"\n");
        yaml.append("        database: ").append(redisDatabase()).append('\n');
        return yaml.toString();
    }

    static void clearStaticCaches() {
        GXRedissonMQUtils.clearLocalCache();
        GXRedissonDelayMQUtils.clearDelayedQueueCache();
    }

    static Path testClassesRoot() {
        try {
            return Path.of(GXRedissonRealServiceSupport.class.getProtectionDomain()
                    .getCodeSource().getLocation().toURI());
        } catch (Exception e) {
            throw new IllegalStateException("Unable to resolve test classpath root", e);
        }
    }

    static void verifyBehaviors(ApplicationContext context, String runId) throws Exception {
        verifyConfigurationAssembly(context);
        String cacheName = cacheName(runId);
        RedissonClient client = context.getBean("redissonClient", RedissonClient.class);
        Throwable primary = null;
        try {
            verifyKeyValueAndCounter(context, runId);
            verifyDistributedLock(runId);
            verifySpringCacheManager(context, runId, cacheName);
            verifyCacheService(context, runId);
            verifyReliableTopic(runId);
            verifyDelayedQueue(context, runId);
            verifyStreamQueue(context, runId);
        } catch (Throwable t) {
            primary = t;
            throw t;
        } finally {
            // Cleanup must never mask the real assertion failure: attach it as suppressed instead.
            try {
                client.getMapCache(cacheName).delete();
                client.getKeys().deleteByPattern("*" + runId + "*");
            } catch (Throwable cleanupFailure) {
                if (primary != null) {
                    primary.addSuppressed(cleanupFailure);
                } else {
                    throw cleanupFailure;
                }
            }
        }
    }

    private static void verifyConfigurationAssembly(ApplicationContext context) {
        Config config = context.getBean("config", Config.class);
        assertFalse(config.isClusterConfig(), "expected single server configuration");
        assertEquals(expectedRedisAddress(), config.useSingleServer().getAddress());
        assertEquals(redisDatabase(), config.useSingleServer().getDatabase());
        Codec codec = config.getCodec();
        assertInstanceOf(JsonJacksonCodec.class, codec, "redissonClient must install JsonJacksonCodec");

        Config mqConfig = context.getBean("mqConfig", Config.class);
        assertEquals(expectedRedisAddress(), mqConfig.useSingleServer().getAddress());
        assertEquals(redisDatabase(), mqConfig.useSingleServer().getDatabase());

        RedissonClient client = context.getBean("redissonClient", RedissonClient.class);
        RedissonClient mqClient = context.getBean("redissonMQClient", RedissonClient.class);
        assertNotSame(client, mqClient, "redissonClient and redissonMQClient must be separate clients");
        // Connectivity probe: a real Redis command that fails fast when the server rejects the connection.
        assertTrue(client.getBucket(KEY_PREFIX + "probe").remainTimeToLive() <= 0L,
                "probe key must not exist before the verification starts");
    }

    private static void verifyKeyValueAndCounter(ApplicationContext context, String runId) {
        String bucketKey = KEY_PREFIX + runId + ":kv";
        String value = "value-" + runId;
        GXRedissonUtils.set(bucketKey, value, 30, TimeUnit.SECONDS);
        assertEquals(value, GXRedissonUtils.get(bucketKey));
        assertTrue(GXRedissonUtils.exists(bucketKey));
        assertTrue(GXRedissonUtils.delete(bucketKey));
        assertFalse(GXRedissonUtils.exists(bucketKey));

        String counterKey = KEY_PREFIX + runId + ":counter";
        RedissonClient client = context.getBean("redissonClient", RedissonClient.class);
        assertEquals(1L, GXRedissonUtils.incrementAndGet(counterKey, 5, TimeUnit.SECONDS));
        assertEquals(2L, GXRedissonUtils.incrementAndGet(counterKey, 5, TimeUnit.SECONDS));
        long ttl = client.getAtomicLong(counterKey).remainTimeToLive();
        assertTrue(ttl > 0L && ttl <= 5_000L, "unexpected counter ttl: " + ttl);
        assertEquals(2L, GXRedissonUtils.getCounterValue(counterKey));
        assertTrue(GXRedissonUtils.resetCounter(counterKey));
        assertFalse(GXRedissonUtils.counterExists(counterKey));
    }

    private static void verifyDistributedLock(String runId) throws Exception {
        String lockName = KEY_PREFIX + runId + ":lock";
        int workers = 3;
        AtomicInteger concurrent = new AtomicInteger();
        AtomicInteger maxConcurrent = new AtomicInteger();
        AtomicInteger executions = new AtomicInteger();
        CountDownLatch ready = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(workers);

        try {
            List<Future<?>> futures = new ArrayList<>(workers);
            for (int i = 0; i < workers; i++) {
                futures.add(pool.submit(() -> {
                    ready.await();
                    GXRedissonUtils.executeWithLock(lockName, () -> {
                        executions.incrementAndGet();
                        int current = concurrent.incrementAndGet();
                        maxConcurrent.accumulateAndGet(current, Math::max);
                        try {
                            Thread.sleep(150L);
                        } catch (InterruptedException e) {
                            Thread.currentThread().interrupt();
                        } finally {
                            concurrent.decrementAndGet();
                        }
                        return null;
                    });
                    return null;
                }));
            }
            ready.countDown();
            for (Future<?> future : futures) {
                future.get(AWAIT_SECONDS + 10L, TimeUnit.SECONDS);
            }
        } finally {
            pool.shutdownNow();
        }

        assertEquals(workers, executions.get(), "every operation must run under the lock");
        assertEquals(1, maxConcurrent.get(), "the lock allowed concurrent execution");
    }

    private static void verifySpringCacheManager(ApplicationContext context, String runId, String cacheName) {
        CacheManager cacheManager = context.getBean("redissonSpringCacheManager", CacheManager.class);
        Cache cache = cacheManager.getCache(cacheName);
        assertNotNull(cache, "cache [" + cacheName + "] must be created from redisson-cache-config.yml");

        String key = "entry-" + runId;
        String value = "cached-" + runId;
        cache.put(key, value);
        Cache.ValueWrapper wrapper = cache.get(key);
        assertNotNull(wrapper);
        assertEquals(value, wrapper.get());

        RedissonClient client = context.getBean("redissonClient", RedissonClient.class);
        long ttl = client.getMapCache(cacheName).remainTimeToLive(key);
        // RMapCache.remainTimeToLive returns min(ttl, maxIdleTime); the test config uses ttl=600000
        // and maxIdleTime=30000, so a value in (0, 30000] proves the entry inherits that config
        // without pinning the assertion to a window that GC can blow through.
        assertTrue(ttl > 0L && ttl <= 30_000L,
                "cache expiry was not applied from redisson-cache-config.yml: " + ttl);
        cache.evict(key);
        assertNull(cache.get(key));
    }

    private static void verifyCacheService(ApplicationContext context, String runId) {
        GXRedissonCacheService cacheService = context.getBean(GXRedissonCacheService.class);
        String bucket = "auditBucket-" + runId;
        String key = "key";
        String value = "cache-service-value";
        cacheService.setCache(bucket, key, value, 5, TimeUnit.SECONDS);
        assertEquals(value, cacheService.getCache(bucket, key));
        Long ttl = cacheService.getCacheRemainTimeToLive(bucket, key);
        assertNotNull(ttl);
        assertTrue(ttl > 0L && ttl <= 5_000L, "unexpected cache-service ttl: " + ttl);
        assertEquals(value, cacheService.deleteCache(bucket, key));
        cacheService.clear(bucket);

        // CONTRACT: count is a SCAN batch size, never a result limit (see spec.md F-15).
        String scanBucket = "auditScanBucket-" + runId;
        Map<Object, Object> data = new LinkedHashMap<>();
        for (int i = 0; i < 20; i++) {
            data.put("k" + i, "v" + i);
        }
        cacheService.setBucketAllData(scanBucket, data);
        assertEquals(20, cacheService.size(scanBucket));
        assertEquals(20, cacheService.getBucketAllData(scanBucket, 3).size(),
                "count must not truncate the result of getBucketAllData");
        assertEquals(20, cacheService.getBucketAllData(scanBucket, 5, null).size(),
                "count must not truncate the result of getBucketAllData(bucket, count, pattern)");

        // Non-blank pattern branch. NOTE: RMapCache keys are serialized by JsonJacksonCodec, so a String
// key "k1" is stored as the quoted form "\"k1\"" and the glob must include those quotes.
// k1, k10..k19 -> 11 entries; a dropped/swapped pattern argument would return all 20.
        Map<Object, Object> matched = cacheService.getBucketAllData(scanBucket, 3, "\"k1*\"");
        assertEquals(11, matched.size(), "pattern filter was not applied: " + matched.keySet());
        assertEquals(20, cacheService.getBucketAllData(scanBucket, 3, "").size(),
                "blank pattern must behave like no pattern");

        // Chunked write: 20 entries with batchSize 3 exercises the loop and the trailing batch flush.
        String chunkBucket = "auditChunkBucket-" + runId;
        Map<Object, Object> chunked = new LinkedHashMap<>();
        for (int i = 0; i < 20; i++) {
            chunked.put("b" + i, "bv" + i);
        }
        cacheService.setBucketAllData(chunkBucket, chunked, 3);
        assertEquals(20, cacheService.size(chunkBucket), "chunked setBucketAllData lost entries");
        assertEquals(chunked, cacheService.getBucketAllData(chunkBucket, 1000));

        // Validation boundaries.
        assertThrows(IllegalArgumentException.class, () -> cacheService.getBucketAllData(chunkBucket, 0));
        assertThrows(IllegalArgumentException.class, () -> cacheService.getBucketAllData(chunkBucket, 1001));
        assertThrows(IllegalArgumentException.class,
                () -> cacheService.setBucketAllData(chunkBucket, chunked, 0));
        assertThrows(IllegalArgumentException.class,
                () -> cacheService.setBucketAllData(chunkBucket, chunked, 2001));
        cacheService.setBucketAllData(chunkBucket, Map.of());

        // updateCacheExpiredTime: real path must actually extend the TTL and keep the value.
        // refreshThreshold is in seconds: the entry is only refreshed when its remaining TTL is
        // <= threshold, so use a short TTL (5s) and a large threshold (60s) to force the refresh.
        String refreshKey = "refresh-" + runId;
        cacheService.setCache(bucket, refreshKey, "keep-me", 5, TimeUnit.SECONDS);
        assertTrue(cacheService.updateCacheExpiredTime(bucket, refreshKey, 600, 60));
        Long refreshedTtl = cacheService.getCacheRemainTimeToLive(bucket, refreshKey);
        assertNotNull(refreshedTtl);
        assertTrue(refreshedTtl > 500_000L && refreshedTtl <= 600_000L,
                "updateCacheExpiredTime did not extend the ttl: " + refreshedTtl);
        assertEquals("keep-me", cacheService.getCache(bucket, refreshKey),
                "updateCacheExpiredTime must not rewrite the value");
        assertFalse(cacheService.updateCacheExpiredTime(bucket, "missing-" + runId, 600, 10),
                "a missing entry must return false");

        assertTrue(cacheService.deleteBucketAllData(scanBucket));
        assertTrue(cacheService.deleteBucketAllData(chunkBucket));
        cacheService.clear(bucket);
    }

    private static void verifyReliableTopic(String runId) throws InterruptedException {
        String topic = KEY_PREFIX + runId + ":topic";
        String payload = "payload-" + runId;
        CountDownLatch delivered = new CountDownLatch(1);
        AtomicReference<String> received = new AtomicReference<>();

        String listenerId = GXRedissonMQUtils.subscribe(topic, String.class, (channel, message) -> {
            received.set(message);
            delivered.countDown();
        });
        assertNotNull(listenerId);
        assertTrue(GXRedissonMQUtils.hasListener(topic, String.class));
        assertEquals(1L, GXRedissonMQUtils.publish(topic, payload));
        assertTrue(delivered.await(AWAIT_SECONDS, TimeUnit.SECONDS), "reliable topic message was not delivered");
        assertEquals(payload, received.get());

        GXRedissonMQUtils.unsubscribe(topic, listenerId);
        assertFalse(GXRedissonMQUtils.hasListener(topic, String.class));
        assertEquals(0L, GXRedissonMQUtils.publish(topic, "after-unsubscribe"));
    }

    private static void verifyDelayedQueue(ApplicationContext context, String runId) throws InterruptedException {
        RedissonClient mqClient = context.getBean("redissonMQClient", RedissonClient.class);
        String queue = KEY_PREFIX + runId + ":delay";
        String payload = "delayed-" + runId;
        RBlockingQueue<String> blockingQueue = mqClient.getBlockingQueue(queue);
        GXRedissonDelayMQUtils.sendDelayMessage(queue, payload, 500, TimeUnit.MILLISECONDS);

        // nanoTime is immune to wall-clock adjustments (NTP); the exact payload is asserted because
// GXRedissonDelayMQUtils returns a String message untouched, so a JSON-wrapping regression must fail.
        long start = System.nanoTime();
        String received = blockingQueue.poll(AWAIT_SECONDS, TimeUnit.SECONDS);
        long elapsedMillis = TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - start);
        assertNotNull(received, "delayed message did not reach the blocking queue");
        assertEquals(payload, received, "unexpected delayed payload");
        assertTrue(elapsedMillis >= 400L,
                "delayed message arrived before the delay elapsed: " + elapsedMillis + "ms");
        blockingQueue.delete();
    }

    private static void verifyStreamQueue(ApplicationContext context, String runId) throws InterruptedException {
        RedissonClient mqClient = context.getBean("redissonMQClient", RedissonClient.class);
        String topic = KEY_PREFIX + runId + ":stream";
        GXRedissonStreamMQProperties props = new GXRedissonStreamMQProperties();
        props.setConsumerGroup("audit-verify-" + runId);
        props.setConsumerName("audit-verify-consumer");
        props.setBlockingTimeoutMillis(300L);
        props.setPendingRecoveryInterval(600_000L);
        props.setDelayScanInterval(600_000L);
        props.setConsumerThreads(1);
        props.validate();

        GXRedissonStreamMQManager manager = new GXRedissonStreamMQManager(mqClient, props);
        CountDownLatch delivered = new CountDownLatch(1);
        try {
            manager.subscribe(topic, message -> delivered.countDown());
            manager.start();
            String messageId = manager.sendImmediate(topic, "stream-payload");
            assertNotNull(messageId);
            assertTrue(delivered.await(AWAIT_SECONDS, TimeUnit.SECONDS), "stream consumer did not receive the message");
        } finally {
            manager.stop();
        }
    }

    static String requireEnv(String name) {
        String value = System.getenv(name);
        if (value == null || value.isBlank()) {
            throw new IllegalStateException("Environment variable " + name + " must be set");
        }
        return value.trim();
    }

    static String optionalEnv(String name) {
        String value = System.getenv(name);
        return value == null ? "" : value.trim();
    }

    private static int intEnv(String name, int defaultValue) {
        String value = optionalEnv(name);
        return value.isEmpty() ? defaultValue : Integer.parseInt(value);
    }

    private static String yamlEscape(String value) {
        return value.replace("\\", "\\\\").replace("\"", "\\\"");
    }
}
