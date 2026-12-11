# Leaf-Base-Redisson 模块开发手册

> 本手册以 `leaf-base-redisson` 当前源码为准逐条核对，所有类型名、方法签名、配置键均可直接对照源码。
> 若手册与源码冲突，以源码为准。Redisson 版本见 `leaf-base-redisson/pom.xml`（当前 `4.8.0`）。

## 1. 模块概述

`leaf-base-redisson` 在 Redisson 之上封装了五类能力：

| 能力 | 主要类型 | 底层客户端 |
| --- | --- | --- |
| 分布式缓存服务 | `GXRedissonCacheService` / `GXRedissonCacheServiceImpl` | `redissonClient` |
| 基础工具（KV、计数器、锁、限流） | `GXRedissonUtils` | `redissonClient` |
| 可靠主题 | `GXRedissonMQUtils` | `redissonMQClient` |
| 延迟队列 | `GXRedissonDelayMQUtils` | `redissonMQClient` |
| Redis Streams 消息队列 | `GXRedissonStreamMQManager` / `GXRedissonStreamMQUtils` | `redissonMQClient` |

模块依赖 `leaf-base-framework`；`leaf-base-nacos` 用于 Nacos 配置模式。

**两个客户端**：`redissonClient`（标准操作）与 `redissonMQClient`（消息队列专用）是**两个独立实例**，
可指向不同 Redis 实例或不同 database。多数工具类会优先按名字取 bean，取不到再按类型回退
（`GXRedissonUtils` 有类型回退，`GXRedissonMQUtils` / `GXRedissonDelayMQUtils` / `GXRedissonStreamMQUtils` 只按名字取）。

**装配方式**：本模块不提供 `AutoConfiguration.imports` 入口，依赖下游 `@GXEnableLeafFramework` 的
`cn.maple` 组件扫描。

**功能开关**（默认全部关闭）：

| 配置键 | 作用 |
| --- | --- |
| `maple.framework.mq.redisson.enable` | 开启可靠主题 / 延迟队列（`GXRedissonMQConfig`、`GXRedissonMQPostProcessor`、`GXRedissonDelayMQPostProcessor`） |
| `maple.framework.mq.stream.redisson.enable` | 与上一项**同时为 true** 时才开启 Redis Streams（`GXRedissonStreamMQConfig`、`GXRedissonStreamMQPostProcessor`） |

## 2. 快速开始

### 2.1 添加 Maven 依赖

```xml
<dependency>
    <groupId>cn.maple.framework</groupId>
    <artifactId>leaf-base-redisson</artifactId>
    <version>${leaf.framework.version}</version>
</dependency>
```

### 2.2 配置 Redis 连接

配置根键是 `redisson.config`，**不是** `leaf.redisson.*`。`config` 是 `Map<String, GXRedissonConnectProperties>`，
key 只是 Map 里的条目名，`singleServerConfig`、`master`、`node1` 等都等价，仅用于日志与集群判定。

```yaml
redisson:
  config:
    singleServerConfig:            # 条目名任意
      address: "redis://127.0.0.1:6379"
      password: "your-password"     # 可选
      database: 0                   # 可选，默认 0
      connection-minimum-idle-size: 2
      threads: 2
      netty-threads: 4
```

消息队列客户端单独配置在 `redisson.mq.config`（结构相同）：

```yaml
redisson:
  mq:
    config:
      singleServerConfig:
        address: "redis://127.0.0.1:6379"
        password: "your-password"
        database: 0
```

**集群模式**：`address` 用逗号分隔多个节点，**或**条目名包含 `cluster`（不区分大小写）即按集群处理。
配置里的 `connection-minimum-idle-size` 只在单机模式生效；集群模式生效的是 `slave-connection-minimum-idle-size`。

**配置来源**：本地 YAML 与 Nacos 二选一，由类路径上是否存在
`com.alibaba.nacos.api.config.annotation.NacosConfigurationProperties` 决定，详见第 3 章。

### 2.3 最小可用示例

```java
@Service
public class MyService {
    @Resource
    private GXRedissonCacheService cacheService;

    private static final String BUCKET = "my_app_cache";

    public void demo(String key, String value) {
        // 写入，10 分钟过期
        cacheService.setCache(BUCKET, key, value, 10, TimeUnit.MINUTES);
        // 读取返回 Object，需要自行转型
        Object cached = cacheService.getCache(BUCKET, key);
        // 存在性与剩余 TTL
        boolean exists = cacheService.exists(BUCKET, key);
        Long ttl = cacheService.getCacheRemainTimeToLive(BUCKET, key);
        // 删除单个条目
        cacheService.deleteCache(BUCKET, key);
    }
}
```

注意 `getCache` 返回 `Object`，没有 `getCache(bucket, key, Class)` 重载。

## 3. 配置说明

### 3.1 装配组件

| Bean | 来源 | 说明 |
| --- | --- | --- |
| `config` | `GXRedissonSpringDataConfig#config()` | 由 `redisson.config` 构建的 `org.redisson.config.Config` |
| `redissonClient` | `GXRedissonSpringDataConfig#redissonClient(config)` | 标准客户端，`destroyMethod = shutdown`，codec 强制 `JsonJacksonCodec` |
| `redissonSpringCacheManager` | `GXRedissonSpringDataConfig#redissonSpringCacheManager(redissonClient)` | Spring `CacheManager`，缓存名配置来自 `redisson-cache-config.yml` |
| `mqConfig` | `GXRedissonMQConfig#mqConfig()` | 由 `redisson.mq.config` 构建，需开启 `maple.framework.mq.redisson.enable` |
| `redissonMQClient` | `GXRedissonMQConfig#redissonMQClient(mqConfig)` | MQ 专用客户端，独立实例 |
| `redissonStreamMessageQueueManager` | `GXRedissonStreamMQConfig` | 需两个开关同时开启 |

`config()` 在配置为空或没有任何有效 address 时抛 `IllegalStateException`（`Redisson config must not be empty`）。
遍历 `config` 的条目，**第一个 address 非空的条目生效，其余被忽略**。

### 3.2 连接属性：`GXRedissonConnectProperties`

| 属性 | 类型 | 默认值 | 说明 |
| --- | --- | --- | --- |
| `address` | String | 无 | `redis://host:port`；多地址用逗号分隔走集群；支持 `${ENV:default}` 占位（内部会 `decodeConnectStr`） |
| `password` | String | 无 | 支持占位符解码 |
| `database` | Integer | 0 | 仅单机模式 |
| `username` | String | 无 | Redis 6+ ACL，支持占位符解码 |
| `connectionMinimumIdleSize` | Integer | 2 | 单机模式连接池最小空闲连接 |
| `slaveConnectionMinimumIdleSize` | Integer | 2 | 集群模式从节点连接池最小空闲连接 |
| `threads` | Integer | 2 | Redisson 工作线程数 |
| `nettyThreads` | Integer | 4 | Netty 线程数 |

`threads` / `nettyThreads` 的取值方式是：遍历 `config` 的所有条目，取**第一个非 null 的值**，全部为空时用默认值。

### 3.3 配置类与数据源

| 抽象基类 | 本地实现（无 Nacos 时生效） | Nacos 实现（有 Nacos 时生效） | 前缀 | 对应 dataId / 本地文件 |
| --- | --- | --- | --- | --- |
| `GXRedissonProperties` | `GXLocalRedissonProperties` | `GXNacosRedissonProperties` | `redisson` | `redisson.yml` |
| `GXRedissonMQProperties` | `GXLocalRedissonMQProperties` | `GXNacosRedissonMQProperties` | `redisson.mq` | `redisson-mq.yml` |
| `GXRedissonCacheManagerProperties` | `GXLocalRedissonCacheManagerProperties` | `GXNacosRedissonCacheManagerProperties` | `redisson` | `redisson-cache-config.yml` |
| `GXRedissonStreamMQProperties` | `GXLocalRedissonStreamMQProperties` | `GXNacosRedissonStreamMQProperties` | `redisson.mq.stream` | `redisson-stream-mq.yml` |

本地实现的路径是 `classpath:/${spring.profiles.active:dev}/<文件名>`：**未指定 profile 时回退到 `dev` 目录**。

本地文件全部是 `ignoreResourceNotFound = true`，文件缺失时不会因"读不到文件"而报错，但**后果不同**：

| 缺失的文件 | 后果 |
| --- | --- |
| `redisson.yml` | `config()` 抛 `Redisson config must not be empty`，启动失败 |
| `redisson-mq.yml` | 开启 `maple.framework.mq.redisson.enable` 时 `mqConfig()` 抛 `Redisson MQ config must not be empty`，启动失败 |
| `redisson-cache-config.yml` | 不报错，所有缓存退化为永不过期、无容量上限 |
| `redisson-stream-mq.yml` | 不报错，全部字段回退到内置默认值（多实例会共用 `default-group`） |

另外注意 `${spring.profiles.active}` 是整体字符串替换：`spring.profiles.active=dev,local` 会被解析成
`classpath:/dev,local/redisson-cache-config.yml` 这种并不存在的路径，四个文件全部静默失效。
多 profile 场景下请显式提供目标目录。

Nacos 实现上的 `@NacosConfigurationProperties` **本身不产生任何装配效果**：项目依赖里没有引用该注解的
`BeanPostProcessor`。真正让 Nacos 配置生效的是 `spring.config.import`，见 3.4。

### 3.4 Nacos 配置

在 `application.yml` 中显式导入需要的 dataId：

```yaml
spring:
  cloud:
    nacos:
      config:
        server-addr: ${NACOS_SERVER_ADDR:127.0.0.1:8848}
        namespace: ${NACOS_NAMESPACE}
        group: ${NACOS_GROUP:DEFAULT_GROUP}
        username: ${NACOS_USERNAME:nacos}
        password: ${NACOS_PASSWORD}
  config:
    import:
      - optional:nacos:redisson.yml
      - optional:nacos:redisson-cache-config.yml   # Spring Cache 的 TTL/容量，缺失不报错但会退化
      - optional:nacos:redisson-mq.yml             # 开启 MQ 时必需
      - optional:nacos:redisson-stream-mq.yml      # 开启 Stream 时按需
```

**必须注意**：仓库自带的 `config/application-4.0-dev.yml` 已包含上述四项导入。
如果你的项目自建 import 列表，漏掉 `redisson-mq.yml` 时：开启 `maple.framework.mq.redisson.enable=true` 会因
`mqConfig()` 配置为空直接抛 `Redisson MQ config must not be empty` 启动失败；
漏掉 `redisson-cache-config.yml` 时 `CacheManager` 退化为默认配置（永不过期、无容量上限），且**不会报错**。

### 3.5 缓存管理器配置

`redisson-cache-config.yml`（本地或 Nacos）的结构由 Redisson 的 `CacheConfig` 决定，**不是**自定义属性类：

```yaml
redisson:
  config:
    userCache:              # 缓存名，对应 @Cacheable(value = "userCache")
      ttl: 600000           # 条目存活毫秒数
      maxIdleTime: 1000     # 最大空闲毫秒数
      maxSize: 1000         # 条目数上限
    productCache:
      ttl: 300000
      maxIdleTime: 2000
      maxSize: 500
```

**每个缓存名必须单独列出**。Redisson 4.8.0 的 `RedissonSpringCacheManager#getCache` 按名字精确查找
`configMap`，未命中就 `createDefaultConfig()` 返回全 0 的 `CacheConfig`（`ttl=0`、`maxIdleTime=0`、`maxSize=0`，
即永不过期、无容量上限）。源码中**不存在** `__DEFAULT__` 之类的约定名——写 `__DEFAULT__` 只会创建一个名字
就叫 `__DEFAULT__` 的缓存，对其他缓存名没有任何兜底作用。

`redisson-cache-config.yml` 与 `redisson.yml` 共用 `redisson.config` 前缀：
前者绑定成 `Map<String, CacheConfig>`，后者绑定成 `Map<String, GXRedissonConnectProperties>`。
二者处理的是同一层级的**不同 key**，实测同时导入不会互相污染（连接条目仍解析为地址，缓存条目仍解析为 TTL）。
但两边必须使用互不相同的条目名：若都叫 `singleServerConfig`，该条目会被两种类型同时尝试绑定，结果不可预期。

### 3.6 Stream 配置：`GXRedissonStreamMQProperties`

前缀 `redisson.mq.stream`，全部字段与默认值如下：

| 属性 | 默认值 | 含义 |
| --- | --- | --- |
| `streamPrefix` | `mq:stream:` | 业务 topic 到 Redis Stream key 的前缀 |
| `delayZsetPrefix` | `mq:delay:` | 延迟消息 zset 前缀 |
| `dlqPrefix` | `mq:dlq:` | 死信 stream 前缀 |
| `processedMessagePrefix` | `mq:stream:processed:` | 已处理消息去重表前缀 |
| `delayTransferPrefix` | `mq:delay:transfer:` | 延迟转移中集合前缀 |
| `consumerGroup` | `default-group` | 消费组名 |
| `consumerName` | `consumer-1` | 消费者名前缀 |
| `consumerInstanceId` | 空 | 留空则每次启动生成 UUID |
| `appendInstanceIdToConsumerName` | `true` | 消费者名是否追加实例 ID |
| `maxPendingMillis` | 30000 | pending 消息空闲多久才允许认领 |
| `pendingRecoveryInterval` | 10000 | pending 恢复扫描间隔 |
| `delayScanInterval` | 1000 | 延迟消息扫描间隔 |
| `delayTransferRecoveryMillis` | 60000 | 转移超时后允许回收的时间 |
| `processedMessageTtlMillis` | 86400000 | 去重记录保留时长 |
| `batchSize` | 10 | 单次 `XREADGROUP` 条数 |
| `streamMaxLen` | 10000 | stream 近似裁剪长度 |
| `blockingTimeoutMillis` | 2000 | 阻塞读超时；**0 表示永久阻塞** |
| `consumerThreads` | 2 | 每个 topic 的消费线程数 |

`validate()` 会校验除 `consumerInstanceId` 外的全部字段；`streamMaxLen` 必须能安全转成 `int`。
`blockingTimeoutMillis = 0` 是合法值但会导致 `stop()` 只能等超时，生产环境不要配 0。

## 4. 缓存服务

### 4.1 实现模型

所有 `GXRedissonCacheService` 方法都基于 **`RMapCache`**，不是 `RBucket` / `RList` / `RSet` / `RScoredSortedSet`。

- `bucketName` 是 **`RMapCache` 的名称**（Redis 里的一个 Hash key）；
- `key` 是该 Hash 中的 **field**；
- `value` 是 field 的值；
- 过期时间作用在**单个 field** 上，不是整个 bucket。

因此删除整个 bucket 用 `deleteBucketAllData`（`RMapCache.delete()`），清空但保留结构用 `clear`。

### 4.2 方法清单

```java
// 写入。expired > 0 时按 timeUnit 设置 field 过期；expired = 0 表示永不过期
Object setCache(String bucketName, String key, Object value, int expired, TimeUnit timeUnit);
Object setCache(String bucketName, String key, Object value);
Object setCache(String bucketName, String key, String value, int expired, TimeUnit timeUnit);
Object setCache(String bucketName, String key, String value);

// 读取。返回 Object，空值返回 null，不做类型转换
Object getCache(String bucketName, String key);

// 删除单个 field，返回被删除的旧值
Object deleteCache(String bucketName, String key);

// 剩余 TTL：-2 = field 不存在，-1 = 永不过期，>0 = 毫秒
// 注意：同时配置 ttl 与 maxIdleTime 时返回两者较小值
Long getCacheRemainTimeToLive(String bucketName, String keyName);

// 条件续期，返回 false 表示 field 已不存在
// expired 单位固定为秒；refreshThreshold 也是秒，TTL 大于它时不动
boolean updateCacheExpiredTime(String bucketName, String keyName, Integer expired, Integer refreshThreshold);

// bucket 整体操作
void clear(String bucketName);                 // 清空所有 field
Integer size(String bucketName);               // field 数量
boolean exists(String bucketName, String key); // field 是否存在
boolean deleteBucketAllData(String bucketName); // 删除整个 bucket

// 批量读写
void setBucketAllData(String bucketName, Map<Object, Object> data);
void setBucketAllData(String bucketName, Map<Object, Object> data, int batchSize);
Map<Object, Object> getBucketAllData(String bucketName);
Map<Object, Object> getBucketAllData(String bucketName, int count);
Map<Object, Object> getBucketAllData(String bucketName, int count, String pattern);

// 锁对象
RLock getLock(String lockName);
RReadWriteLock getReadWriteLock(String lockName);
RLock getReadLock(String lockName);
RLock getWriteLock(String lockName);
RedissonClient getRedissonClient();
```

参数约束（违反抛 `IllegalArgumentException`）：

- `bucketName`、`key` 不能为空白；`bucketName` 超过 64 字符只打 warn；
- `setCache` 的 `value` 不能为 null；`expired` 不能为负；`expired > 0` 时 `timeUnit` 不能为 null 且折算后至少 1 毫秒；
- `updateCacheExpiredTime` 的 `expired` 必须 > 0，`refreshThreshold` 不能为负；
- `batchSize` 取值 1..2000；`count` 取值 1..1000。

### 4.3 `getBucketAllData` 的三个易踩点

1. **`count` 不是返回条数上限**，而是 Redisson SCAN（HSCAN）的迭代批大小。传 `count = 3` 拿到的可能是全部 20 条。
   语义已被 `RedissonUtilityRegressionTest` 锁定，改成上限属行为变更。
2. **该方法会把所有匹配的键值物化到内存**，桶很大时不要用在热路径。
3. **`pattern` 匹配的是序列化后的 key**。默认 `JsonJacksonCodec` 会把字符串 key `k1` 存成带引号的 `"k1"`，
   所以 `pattern = "k1*"` 匹配不到任何东西，必须写成 `"\"k1*\""`。这是实测结论，排查时很容易误判为方法失效。

批量写入按 `batchSize` 切片调用 `putAll`，`data` 为空时直接返回不报错。

### 4.4 Spring Cache 集成

`redissonSpringCacheManager` 是一个标准 `CacheManager`，可直接使用 Spring Cache 注解：

```java
@Service
public class UserService {
    @Cacheable(value = "userCache", key = "#userId")
    public User getUser(String userId) {
        return loadFromDb(userId);
    }

    @CachePut(value = "userCache", key = "#user.id")
    public User updateUser(User user) {
        return saveToDb(user);
    }

    @CacheEvict(value = "userCache", key = "#userId")
    public void deleteUser(String userId) {
        deleteFromDb(userId);
    }
}
```

缓存的 TTL / maxIdleTime / maxSize 来自 3.5 的 `redisson-cache-config.yml`。
未配置时 Redisson 使用默认 `CacheConfig`（`ttl = 0`、`maxIdleTime = 0`、`maxSize = 0`，即永不过期、无上限）。

## 5. 工具类

四个工具类都是 `final` + 私有构造器，全部为静态方法，从 Spring 上下文按 bean 名取客户端。

### 5.1 `GXRedissonUtils`（标准客户端）

KV 操作：

```java
void set(String key, Object value, int expire, TimeUnit timeUnit);  // expire <= 0 表示永不过期
void set(String key, Object value);
<R> R get(String key, Class<R> clazz);   // 用 Hutool Convert 转换类型
String get(String key);
boolean exists(String key);              // 异常时返回 false
boolean delete(String key);              // 异常时返回 false
```

计数器（`RAtomicLong` / Lua 保证自增与过期原子）：

```java
long incrementAndGet(String key, long expire, TimeUnit timeUnit);  // 每次自增都会重置 TTL
long incrementAndGet(String key);
long decrementAndGet(String key, long expire, TimeUnit timeUnit);
long decrementAndGet(String key);
long getCounterValue(String key);        // 异常时返回 0
boolean counterExists(String key);       // 异常时返回 false
void setCounterValue(String key, long value, long expire, TimeUnit timeUnit);
boolean resetCounter(String key);        // 删除计数器，异常时返回 false
```

锁：

```java
RLock getLock(String lockName);                        // 实际 key 为 "lock:" + lockName
RLock getLock(String lockPrefix, String lockName);     // 实际 key 为 prefix + ":" + name
<T> T executeWithLock(String lockName, Supplier<T> operation);
<T> T executeWithLock(String lockName, long waitTime, long leaseTime, TimeUnit timeUnit, Supplier<T> operation);
<T> T tryExecuteWithLock(String lockName, Supplier<T> operation);
<T> T tryExecuteWithLock(String lockName, long waitTime, long leaseTime, TimeUnit timeUnit, Supplier<T> operation);
```

`executeWithLock` 默认等待 10 秒、租约 `-1`（看门狗续期）；`tryExecuteWithLock` 默认等待 0 秒。
**两者在获取锁超时或未获取时都返回 `null`**，无法与"操作本身返回 null"区分，调用方需要自行约定。
它没有暴露裸的 `lock` / `unlock` / `tryLock`，需要精细控制时用 `getLock(name)` 自己管理。

限流（`RRateLimiter`）：

```java
boolean throttling(String name, int rate, int rateInterval, TimeUnit timeUnit); // 配置速率，固定 RateType.OVERALL
boolean tryAcquire(String name);
boolean tryAcquire(String name, int permits);
void acquire(String name);
void acquire(String name, int permits);
```

`throttling` 只负责 `trySetRate`，返回 false 表示配置失败（异常被吞）；`tryAcquire` 异常时返回 false；
`acquire` 异常时抛 `GXBusinessException`。

### 5.2 `GXRedissonDelayMQUtils`（MQ 客户端，延迟队列）

```java
void sendDelayMessage(String queueName, Object message, long delayTime, TimeUnit timeUnit);
CompletableFuture<Void> sendAsyncDelayMessage(String queueName, Object message, long delayTime, TimeUnit timeUnit);
RDelayedQueue<String> getDelayedQueue(String queueName);
boolean removeDelayMessage(String queueName, Object message);
int removeDelayMessages(String queueName, List<Object> messages);
int clearDelayQueue(String queueName);       // 返回被清空前的条数
int getDelayQueueSize(String queueName);
void clearDelayedQueueCache();               // 销毁并清空本地持有的延迟队列
```

要点：

- 消息统一序列化为 **String**：`String` 原样，基础类型用 `Convert`，其余用 `JSONUtil.toJsonStr`；
- `RDelayedQueue` 实例按队列名缓存在静态 Map 中，重复调用复用同一实例；
- `delayTime` 必须 > 0，`timeUnit` 不能为 null；
- **该链路基于 `RDelayedQueue`，Redisson 4.8.0 已在首次构造时打印 error 级弃用提示**。
  上游推荐的替代 `RReliableQueue` 在 OSS 版是 PRO 专属功能（`Redisson#getReliableQueue` 直接抛
  `UnsupportedOperationException`），当前依赖下不可用，迁移需先评估许可证；
- 延迟队列本身不做重试与死信，需要可靠转发请配合第 6.2 节的 `@GXRedissonDelayMQToTopic`。

### 5.3 `GXRedissonMQUtils`（MQ 客户端，可靠主题）

发布与批量：

```java
long publish(String topicName, Object message);                 // 返回订阅者数量
CompletableFuture<Long> publishAsync(String topicName, Object message);
int publishBatch(String topicName, List<Object> messages);      // 返回成功条数，单条失败只记日志
```

订阅（同一进程内同 topic + 同 messageClass **只订阅一次**）：

```java
<T> String subscribe(String topicName, Class<T> messageClass, MessageListener<T> listener);  // 返回 listenerId
<T> String forceSubscribe(String topicName, Class<T> messageClass, MessageListener<T> listener); // 强制新增，可能重复投递
void unsubscribe(String topicName, String... listenerIds);
void unsubscribeByCacheKey(String cacheKey);
void removeSubscriber(String topicName, String... listenerIds);  // unsubscribe 的兼容别名
```

本地态查询：

```java
int countSubscribers(String topicName);                    // 查 Redis 消费组数量
Map<String, String> getAllLocalListeners();                // cacheKey -> listenerId
Map<String, String> getLocalListenersByTopic(String topicName); // messageClassName -> listenerId
boolean hasListener(String topicName, Class<?> messageClass);
boolean isSubscribed(String topicName, Class<?> messageClass);
String getCachedListenerId(String topicName, Class<?> messageClass);
String getTopicNameByCacheKey(String cacheKey);
List<String> getAllSubscribedTopics();
String getInstanceId();
RReliableTopic getReliableTopic(String topicName);
void clearTopicCache(String topicName);   // 传空串则清理全部并移除监听
void clearLocalCache();                   // 只清本地缓存，不动 Redis
```

设计约束：

- `subscribe` 用 `computeIfAbsent` 缓存 `listenerId`，**同一实例重复调用直接返回旧 id，不会新增监听器**；
- 缓存 key 含实例 ID，跨进程互不影响；
- 业务监听器抛出的异常会被 `wrapListener` 捕获并只记 error 日志，Redisson 视为消费成功，
  即**可靠主题的"至少一次"在业务异常时退化为"至多一次"**；
- 退订最后一个监听器时 Redisson 会销毁消费组，且会在自己的 netty 线程打印一条
  `Unable to update subscriber status / ERR Invalid stream ID ...` 的 ERROR 日志，属上游已知无害噪声，见第 8 章第 8 条。

### 5.4 `GXRedissonStreamMQUtils`（MQ 客户端，Redis Streams）

```java
void subscribe(String topic, GXRedissonStreamMessageHandler handler);
<T> String sendImmediate(String topic, T payload);              // 默认 maxRetry = 3
<T> String sendImmediate(String topic, T payload, int maxRetry);
String sendImmediate(GXRedissonStreamMessageDto message);
<T> String sendDelayed(String topic, T payload, long delayTime, TimeUnit timeUnit);
<T> String sendDelayed(String topic, T payload, long delayTime, TimeUnit timeUnit, int maxRetry);
String sendDelayed(GXRedissonStreamMessageDto message);
boolean cancelDelay(String topic, String messageId);            // 返回是否真的删掉了
boolean isStarted();
GXRedissonStreamMQProperties getProperties();
GXRedissonStreamMQManager getMessageQueueManager();
void start();   // @Deprecated，生命周期由 SmartLifecycle 管理
void stop();    // @Deprecated
```

两者返回值**不是同一种 ID**：

- `sendImmediate(...)` 返回 Redis Stream 的 messageId（消息已写入 Stream）；
- `sendDelayed(...)` 返回延迟消息的 `messageId`（UUID，消息还在 zset 中，未进 Stream）。
  这个值就是 `cancelDelay(topic, messageId)` 需要的参数；消息真正转移进 Stream 后会产生新的 Stream ID。

`maxRetry` 不能为负。

## 6. 消息监听

### 6.1 可靠主题监听：`GXRedissonMQListener`

接口**只有一个方法**，没有 `getTopicName()` / `onMessage()`：

```java
public interface GXRedissonMQListener extends DisposableBean {
    void registerRedissonListener();
    @Override
    default void destroy() { /* no-op */ }
}
```

订阅动作由实现类在 `registerRedissonListener()` 里自己完成，`GXRedissonMQPostProcessor` 只负责调用它、
并在容器关闭时统一退订：

```java
@Service
public class OrderTimeoutTopicListener implements GXRedissonMQListener {
    private static final Logger logger = LoggerFactory.getLogger(OrderTimeoutTopicListener.class);
    private static final String TOPIC = "order_timeout_event_topic";

    @Override
    public void registerRedissonListener() {
        GXRedissonMQUtils.subscribe(TOPIC, String.class, (channel, message) ->
                logger.info("Received from {}: {}", channel, message));
    }
}
```

生效条件：`maple.framework.mq.redisson.enable=true` 且 `redissonMQClient` 存在。
`GXRedissonMQPostProcessor` 会记录每个 bean 新增的 listener，`destroy()` 时逐个退订，
仅当本地缓存完全清空才调用 `clearLocalCache()`，否则打 warn 保留。

### 6.2 延迟队列转可靠主题：`@GXRedissonDelayMQToTopic`

```java
@Target(ElementType.TYPE)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface GXRedissonDelayMQToTopic {
    String delayQueueName();   // 源 RBlockingQueue 名称
    String topicName();        // 目标可靠主题名称
    int timeout() default 1800; // 轮询超时（秒），<= 0 时回退为 30 秒
}
```

处理的 Bean 必须实现 `GXRedissonDelayMQListener`，否则 `postProcessAfterInitialization` 直接抛
`IllegalStateException`：

```java
public interface GXRedissonDelayMQListener {
    default CompletableFuture<Boolean> execute(String topicName, String message);
    default boolean executeSync(String topicName, String message, long timeout, TimeUnit unit);
    default boolean executeSync(String topicName, String message);  // 30 秒超时
}
```

默认 `execute` 用 `GXRedissonMQUtils.publishAsync` 把消息发到 `topicName`，返回 `true`/`false`，不抛异常。

链路行为：

1. `GXRedissonDelayMQPostProcessor` 为每个被注解的 bean 启动抓取任务与本地消费者（虚拟线程）；
   同一 `delayQueueName` 重复注册会被跳过（`listenerConfigs.putIfAbsent`）；
2. 抓取任务用 `drainTo` 批量取（每批最多 20 条），写入容量 5000 的有界本地队列，同时记入 in-flight 表；
3. 本地消费者调用 `execute(topicName, message)`，单次执行 `orTimeout(30, SECONDS)`；
4. 失败（返回 false / 抛异常 / 超时）最多执行 3 次（含首次，即重试 2 次），
   重试间隔 `1000ms × attempt`（1s、2s，线性无抖动，无指数退避）；
5. 重试耗尽后消息回退到原延迟队列；容器关闭时 in-flight 消息也回退；
6. in-flight 无独立上限，只受"超时 × 消费速率"间接约束，handler 变慢时内存会线性增长。

消息体是 **String**（`GXRedissonDelayMQUtils` 入队时已序列化），不是反序列化后的业务对象。

```java
@Service
@GXRedissonDelayMQToTopic(
        delayQueueName = "order_timeout_delay_q",
        topicName = "order_timeout_event_topic",
        timeout = 10)
public class OrderTimeoutDelayForwarder implements GXRedissonDelayMQListener {
    private static final Logger logger = LoggerFactory.getLogger(OrderTimeoutDelayForwarder.class);

    @Override
    public CompletableFuture<Boolean> execute(String topicName, String message) {
        logger.info("Forwarding expired delay message to {}: {}", topicName, message);
        return GXRedissonDelayMQListener.super.execute(topicName, message);
    }
}
```

### 6.3 Redis Streams 监听：`GXRedissonStreamMQListener`

```java
public interface GXRedissonStreamMQListener extends DisposableBean {
    void registerRedissonStreamListener();
    @Override
    default void destroy() { /* no-op */ }
}

@FunctionalInterface
public interface GXRedissonStreamMessageHandler {
    void handle(GXRedissonStreamMessageDto message) throws Exception;
}
```

消费者语义：

- `handle` 正常返回 → `ack` 并写入去重表；
- `handle` 抛异常 → 若 `retryCount < maxRetry` 则重新发布一条 `retryCount + 1` 的消息，否则写入 DLQ；
  两种情况都 `ack` 原消息。**不抛异常即视为成功，没有返回值可用于表示失败**；
- 无 handler 的 topic 直接 `ack` 丢弃并打 warn；
- 消息体解析失败进 DLQ；DLQ 写入失败时**不 ack**，消息留在 pending，靠 pending 恢复重投；
- 去重是 check-then-act（先查 `isProcessed` 再 `markProcessed`），存在并发窗口；`markProcessed` 失败仍会 ack。

```java
@Service
public class OrderEventStreamListener implements GXRedissonStreamMQListener {
    @Override
    public void registerRedissonStreamListener() {
        GXRedissonStreamMQUtils.subscribe("order-events", message -> {
            String payload = message.getPayload();
            // 抛异常会触发重试直至 maxRetry，然后进 DLQ
            handleOrderEvent(payload);
        });
    }

    private void handleOrderEvent(String payload) { /* ... */ }
}
```

生效条件：`maple.framework.mq.redisson.enable` 与 `maple.framework.mq.stream.redisson.enable` **同时为 true**。
`GXRedissonStreamMQPostProcessor` 在注册失败时会移除已记录的 bean 名并抛 `IllegalStateException`。
`GXRedissonStreamMQManager` 实现 `SmartLifecycle`，容器启动/关闭时自动 `start()` / `stop()`。

### 6.4 Debezium 适配器：`GXRedissonDebeziumReliableTopic`

这是对 `RReliableTopic` 的**薄委托**，不是 `RedissonReliableTopic` 的子类，也**不做 Base64 解码或格式转换**：

```java
GXRedissonDebeziumReliableTopic(String name);                                   // StringCodec + redissonMQClient
GXRedissonDebeziumReliableTopic(Codec codec, String name);
GXRedissonDebeziumReliableTopic(RedissonClient client, Codec codec, String name);
```

它把 `publish` / `publishAsync` / `addListener` / `addListenerAsync` / `removeListener` / `removeAllListeners` /
`size` / `countListeners` / `countSubscribers` / `delete` / `expire` / `expireAt` / `clearExpire` / `sizeInMemory`
原样转发给内部的 `RReliableTopic`，额外做参数校验与异常包装（`GXBusinessException`）。
另外提供 `static <R> CompletableFuture<R> toCompletableFuture(RFuture<R>)` 便于与 `CompletableFuture` 互操作。

**没有自动注册**：`GXRedissonMQPostProcessor` 只处理 `GXRedissonMQListener`，不会创建该适配器实例。
需要使用时就地手动构造并自行管理监听器：

```java
@Configuration
public class DebeziumTopicConfig {
    @Bean(destroyMethod = "removeAllListeners")
    public GXRedissonDebeziumReliableTopic<Map> userChangesTopic(RedissonClient redissonMQClient) {
        GXRedissonDebeziumReliableTopic<Map> topic =
                new GXRedissonDebeziumReliableTopic<>(redissonMQClient, StringCodec.INSTANCE, "myserver.public.users");
        topic.addListener(Map.class, (channel, msg) -> handle((Map<?, ?>) msg));
        return topic;
    }

    private void handle(Map<?, ?> change) { /* 按 Debezium 原始结构自行解析 */ }
}
```

Debezium 消息的实际字段结构由 Debezium Server 的 Sink 配置决定，本适配器不做任何假设。
## 7. 使用示例

### 7.1 缓存服务

#### 7.1.1 对象缓存

```java
@Service
public class UserService {
    private static final Logger logger = LoggerFactory.getLogger(UserService.class);
    private static final String USER_BUCKET = "user_info";

    @Resource
    private GXRedissonCacheService cacheService;

    public void saveUser(User user) {
        // field 级过期：1 小时
        cacheService.setCache(USER_BUCKET, "id:" + user.getId(), user, 1, TimeUnit.HOURS);
    }

    public User getUserById(Long userId) {
        String key = "id:" + userId;
        // getCache 返回 Object，需要显式转型
        User user = (User) cacheService.getCache(USER_BUCKET, key);
        if (user == null) {
            user = loadFromDb(userId);
            if (user != null) {
                cacheService.setCache(USER_BUCKET, key, user, 1, TimeUnit.HOURS);
            }
        }
        return user;
    }

    private User loadFromDb(Long userId) {
        return new User(userId, "UserFromDB_" + userId);
    }
}
```

#### 7.1.2 同一 bucket 下多字段与整体操作

```java
@Service
public class ProductService {
    private static final String PRODUCT_BUCKET = "product_details";

    @Resource
    private GXRedissonCacheService cacheService;

    public void updatePrice(String productCode, double price) {
        // 不设置过期，永不过期
        cacheService.setCache(PRODUCT_BUCKET, productCode + ":price", price);
        cacheService.setCache(PRODUCT_BUCKET, productCode + ":updatedAt", System.currentTimeMillis());
    }

    public Double getPrice(String productCode) {
        Object value = cacheService.getCache(PRODUCT_BUCKET, productCode + ":price");
        return value == null ? null : ((Number) value).doubleValue();
    }

    public Map<Object, Object> snapshot(int limit) {
        // 注意：limit 是 SCAN 批大小，不是返回条数上限
        return cacheService.getBucketAllData(PRODUCT_BUCKET, limit);
    }

    public void dropAll() {
        cacheService.deleteBucketAllData(PRODUCT_BUCKET);
    }
}
```

#### 7.1.3 批量灌入

```java
Map<Object, Object> data = new HashMap<>();
for (int i = 0; i < 5000; i++) {
    data.put("k" + i, "v" + i);
}
// batchSize 取值 1..2000，内部会按此切片调用 putAll
cacheService.setBucketAllData("bulk_bucket", data, 500);
```

### 7.2 分布式锁

```java
@Service
public class PaymentService {
    private static final Logger logger = LoggerFactory.getLogger(PaymentService.class);

    public boolean processPayment(Order order) {
        String lockKey = "payment_lock:user:" + order.getUserId() + ":order:" + order.getId();
        // 拿不到锁返回 null，用 Boolean 包装区分"未执行"
        Boolean done = GXRedissonUtils.tryExecuteWithLock(lockKey, 5, 30, TimeUnit.SECONDS, () -> {
            doProcess(order);
            return Boolean.TRUE;
        });
        if (!Boolean.TRUE.equals(done)) {
            logger.warn("Failed to acquire lock for payment: {}", lockKey);
            return false;
        }
        return true;
    }

    private void doProcess(Order order) { /* 幂等支付逻辑 */ }
}
```

需要手动控制粒度时：

```java
RLock lock = GXRedissonUtils.getLock("order", "12345"); // 实际 key = "order:12345"
if (lock.tryLock(3, TimeUnit.SECONDS)) {
    try {
        // 临界区
    } finally {
        if (lock.isHeldByCurrentThread()) {
            lock.unlock();
        }
    }
}
```

### 7.3 计数器

```java
// 自增并重置为 60 秒过期，可用于简易滑动窗口计数
long count = GXRedissonUtils.incrementAndGet("api:call:user:1001", 60, TimeUnit.SECONDS);

// 只读取当前值；key 不存在返回 0
long current = GXRedissonUtils.getCounterValue("api:call:user:1001");

// 显式重置
GXRedissonUtils.resetCounter("api:call:user:1001");
```

### 7.4 限流

```java
@RestController
public class ProductApiController {
    private static final String LIMITER = "api:list:products";

    // 首次调用或配置变更时设置速率：整体每秒 10 个许可
    private void ensureRate() {
        GXRedissonUtils.throttling(LIMITER, 10, 1, TimeUnit.SECONDS);
    }

    @GetMapping("/api/products")
    public ResponseEntity<List<Product>> list() {
        ensureRate();
        if (!GXRedissonUtils.tryAcquire(LIMITER)) {
            return ResponseEntity.status(HttpStatus.TOO_MANY_REQUESTS).build();
        }
        return ResponseEntity.ok(queryProducts());
    }

    private List<Product> queryProducts() { return List.of(); }
}
```

注意 `throttling` 内部固定使用 `RateType.OVERALL`，不能指定 `PER_CLIENT`。

### 7.5 延迟消息 + 转发到可靠主题

```java
@Service
public class OrderCreationService {
    public static final String ORDER_TIMEOUT_QUEUE = "order_timeout_delay_q";

    public void createOrder(Order order) {
        createInDb(order);
        // 30 分钟后触发超时检查
        GXRedissonDelayMQUtils.sendDelayMessage(
                ORDER_TIMEOUT_QUEUE, order.getId(), 30, TimeUnit.MINUTES);
    }

    private void createInDb(Order order) { /* ... */ }
}
```

```java
@Service
@GXRedissonDelayMQToTopic(
        delayQueueName = OrderCreationService.ORDER_TIMEOUT_QUEUE,
        topicName = "order_timeout_event_topic",
        timeout = 10)
public class OrderTimeoutForwarder implements GXRedissonDelayMQListener {
    private static final Logger logger = LoggerFactory.getLogger(OrderTimeoutForwarder.class);

    @Override
    public CompletableFuture<Boolean> execute(String topicName, String message) {
        logger.info("Order timeout message -> {}: {}", topicName, message);
        return GXRedissonDelayMQListener.super.execute(topicName, message);
    }
}
```

```java
@Service
public class OrderTimeoutListener implements GXRedissonMQListener {
    private static final Logger logger = LoggerFactory.getLogger(OrderTimeoutListener.class);

    @Override
    public void registerRedissonListener() {
        GXRedissonMQUtils.subscribe("order_timeout_event_topic", String.class,
                (channel, message) -> logger.info("Timeout event: {}", message));
    }
}
```

### 7.6 Redis Streams

```java
@Service
public class OrderEventStreamListener implements GXRedissonStreamMQListener {
    @Override
    public void registerRedissonStreamListener() {
        GXRedissonStreamMQUtils.subscribe("order-events", message -> {
            // 抛异常 -> 按 maxRetry 重投 -> 耗尽后进 DLQ
            process(message.getPayload());
        });
    }

    private void process(String payload) { /* ... */ }
}

// 发送
String msgId = GXRedissonStreamMQUtils.sendImmediate("order-events", new OrderEvent(1L));
// 延迟 5 分钟
String delayedId = GXRedissonStreamMQUtils.sendDelayed("order-events", new OrderEvent(2L), 5, TimeUnit.MINUTES);
// 撤销延迟（返回是否真的删除成功）
boolean cancelled = GXRedissonStreamMQUtils.cancelDelay("order-events", delayedId);
```

启用前提：

```yaml
maple:
  framework:
    mq:
      redisson:
        enable: true
      stream:
        redisson:
          enable: true
```

## 8. 注意事项

1. **两个客户端是独立实例**：`redissonClient` 与 `redissonMQClient` 各自持有连接池，
   二者可指向不同 Redis；但都必须在容器中存在，否则相应工具类抛 `GXBusinessException`。

2. **功能开关默认关闭**：不设 `maple.framework.mq.redisson.enable=true`，
   `GXRedissonMQConfig` / `GXRedissonMQPostProcessor` / `GXRedissonDelayMQPostProcessor` 都不会创建；
   Stream 还需要 `maple.framework.mq.stream.redisson.enable=true`。

3. **锁必须成对**：优先用 `executeWithLock` / `tryExecuteWithLock`；
   自行调用 `getLock` 时必须在 `finally` 里判断 `isHeldByCurrentThread()` 再 `unlock()`。
   `executeWithLock` 获取超时返回 `null`，不要当作"操作成功并返回 null"。

4. **缓存过期是 field 级**：`setCache` 的 `expired` 只作用于当前 field，
   不会让整个 `bucketName` 过期。需要整体过期请对 bucket 设置 TTL 或建新 bucket。

5. **`getBucketAllData` 的两个坑**：`count` 是 SCAN 批大小而非结果上限，
   且会把全部匹配键值物化到内存（见 4.3）。

6. **`getCacheRemainTimeToLive` 可能小于配置的 ttl**：同时配置了 `ttl` 与 `maxIdleTime` 时，
   Redisson 返回两者较小值。用 TTL 做断言时要考虑这一点。

7. **配置模式由类路径决定**：`GXLocal*Properties` 使用 `@ConditionalOnMissingClass`、
   `GXNacos*Properties` 使用 `@ConditionalOnClass`，判据都是
   `com.alibaba.nacos.api.config.annotation.NacosConfigurationProperties`。
   本模块以 compile 作用域依赖 `leaf-base-nacos`，所以**默认只启用 Nacos 配置模式**；
   只有下游不引入 `nacos-client` 时，local 配置文件模式才会生效。
   本地路径为 `classpath:/${spring.profiles.active:dev}/...`，未指定 profile 时读 `dev` 目录。
   需在不改生产依赖的前提下验证 local 模式，见 9.5。

8. **可靠主题退订时的 ERROR 日志属上游已知行为**：Redisson 4.8.0 移除某 topic 最后一个监听器时，
   先取消 `XREADGROUP` 再销毁消费组；被取消的读请求随后执行清理脚本，服务端返回
   `ERR Invalid stream ID specified as stream command argument`，Redisson 以
   `Unable to update subscriber status` 的 ERROR 级别记录。该异常发生在 Redisson 自己的 netty 线程，
   模块层无法捕获；此时消费组与订阅均已移除，属无害噪声，排查日志时不要当作业务故障。

9. **可靠主题的业务异常会被吞**：`wrapListener` 捕获业务监听器异常后只记日志，
   Redisson 视为消费成功。对"失败必须重投"的场景，应改用 Stream（见 6.3）或在业务侧自行补偿。

10. **延迟队列链路基于弃用 API**：`RDelayedQueue` 在 Redisson 4.8.0 已标记弃用，
    首次构造会打印 error 级提示。上游推荐的 `RReliableQueue` 属 PRO 专属功能，
    OSS 版调用 `Redisson#getReliableQueue` 会抛 `UnsupportedOperationException`，迁移前需先评估许可证。

11. **Stream 去重是 check-then-act**：先 `isProcessed` 再 `markProcessed`，存在并发窗口；
    且 `markProcessed` 失败仍会 `ack`。业务处理需要幂等。

12. **`blockingTimeoutMillis` 不要配 0**：0 在 Redis `XREADGROUP` 中表示永久阻塞，
    会让 `stop()` 只能等超时返回。

## 9. 常见问题

### 9.1 启动报 `Redisson config must not be empty`

`redisson.config` 下没有任何条目，或条目都缺少 `address`。
先确认配置来源是否真的生效：Nacos 模式需要 `spring.config.import` 导入 `redisson.yml`（见 3.4）；
local 模式需要 `classpath:/<profile>/redisson.yml` 存在（未指定 profile 时是 `dev`）。

### 9.2 启动报 `Redisson MQ config must not be empty`

开启了 `maple.framework.mq.redisson.enable=true`，但 `redisson.mq.config` 为空。
通常是漏了 `redisson-mq.yml` 的导入或文件。仓库自带 `config/application-4.0-dev.yml` 已导入该项；
如果项目自建 import 列表，需要自行补上。

### 9.3 Spring Cache 的 TTL 配置没生效

三种常见原因：

1. 没有导入/提供 `redisson-cache-config.yml`（此时不报错，退化为永不过期）；
2. 缓存名与 `redisson.config` 下的 key 不一致（注意 `__DEFAULT__` 是默认项）；
3. `redisson-cache-config.yml` 里的条目名与 `redisson.yml` 的连接条目名重名，导致同一 key 被两种类型同时绑定。

用 `cacheManager.getCache("name").get(...)` 与 `getCacheRemainTimeToLive` 核对实际 TTL，
并记得 TTL 可能被 `maxIdleTime` 压低（见第 8 章第 6 条）。

### 9.4 订阅成功但收不到消息

按顺序排查：

1. `GXRedissonMQUtils.hasListener(topic, Class)` 是否为 true——`subscribe` 对同 topic + 同类型只注册一次；
2. 发布方与订阅方是否连的同一个 Redis / 同一个 database；
3. 之前是否退订失败导致本地缓存残留旧 `listenerId`（此时用 `clearTopicCache(topic)` 重置）；
4. 消息类型是否与订阅时的 `messageClass` 一致，`RReliableTopic` 按类型过滤。

### 9.5 分布式锁返回 null

`executeWithLock` / `tryExecuteWithLock` 都可能在**未获取到锁**时返回 `null`，
与"操作本身返回 null"无法区分。需要区分时改用 `getLock(name).tryLock(...)` 自行判断返回值。

### 9.6 local 配置模式测试

**问题**：`GXLocal*Properties` 的 `@ConditionalOnMissingClass` 恒不成立，local 模式看不到效果。

**原因**：模块默认 compile 依赖 `leaf-base-nacos`，会传递 `nacos-client`。

**解决方案**：用 `local-config-mode` profile 临时把该依赖降为 `optional`，并从 surefire 类路径移除
`nacos-client`；该 profile 同时排除 Nacos 模式用例（类路径已无 Nacos 类型，无法加载）。

```bash
# 仅验证 local 模式
mvn -o -pl leaf-base-redisson -Plocal-config-mode test -Dtest=GXRedissonLocalModeRealServiceTest

# profile 下跑全部用例（Nacos 模式用例被排除）
mvn -o -pl leaf-base-redisson -Plocal-config-mode test
```

该 profile **只能用于单模块构建**。默认 `mvn clean install` 行为不变，
但不能把 `-Plocal-config-mode` 与 `-am` 或根 reactor 构建组合：optional 会切断
`leaf-base-nacos` 到 `leaf-base-datasource`、`leaf-base-seata` 等模块的传递依赖，
这些模块编译期直接使用 Nacos 类型，`clean compile` 会因找不到
`com.alibaba.nacos.api.*` 而失败（已实测）。
不设 `AUDIT_REDIS_HOST` / `AUDIT_REDIS_PASSWORD` 时，真实服务用例自动跳过。
