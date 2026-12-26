# Leaf-Base-Framework 模块开发手册

## 1. 模块简介

leaf-base-framework 是 Maple Leaf Framework 框架的基础核心模块，提供了框架运行所需的通用工具、注解、配置等基础设施，为其他模块提供支持。该模块包含了丰富的工具类、通用注解、异常处理、事件机制等功能，简化了开发人员的日常开发工作。

## 2. 主要依赖

模块主要依赖以下组件：

- Spring Boot：`3.4.x`
- Spring Framework：`6.2.x`
- Caffeine：本地缓存
- Jackson：JSON处理
- Validation API：参数验证

## 3. 核心功能

### 3.1 工具类

#### 3.1.1 常用工具类

- `GXCommonUtils`：通用工具类，提供各种常用的工具方法
- `GXResultUtils`：统一返回结果工具类，用于构建API返回结果
- `GXSpringContextUtils`：Spring上下文工具类，用于获取Bean等操作
- `GXValidatorUtils`：参数验证工具类，基于Hibernate Validator实现，提供手动验证对象的功能，支持分组验证。验证失败时会抛出 `GXBeanValidateException` 异常。
- `GXCglibUtils`：基于Cglib的Bean复制工具类。它提供了高效的Bean属性拷贝、集合拷贝以及Bean与Map之间的相互转换功能。内部使用 `GXBeanCopierCache` 缓存 `BeanCopier` 实例以提升性能，并可配合 `GXCGLibDataConvert` 实现复杂对象的深度拷贝和类型转换。
- `GXBeanCopierCache`：Bean复制器缓存，用于缓存 `BeanCopier` 实例，显著提高Bean复制操作的性能，特别是在高并发和大数据量场景下。

#### 3.1.2 缓存工具类

- `GXCacheKeysUtils`：缓存键工具类，用于统一管理系统中使用的缓存键。它通过从配置文件 (`cache-key.yml`) 加载缓存键前缀，实现了缓存键的集中管理和动态配置，有效避免了缓存键冲突和硬编码问题。内部使用 `ConcurrentHashMap` 缓存已解析的前缀以提高性能；`cache-key.keys` 缺失、为空或含 `null` 配置项时统一回退 `maple:default:<key>`（空白 key 为 `maple:default:key`）。
- `GXCaffeineCacheUtils`：基于Caffeine的本地缓存工具类，封装了对Caffeine缓存的常用操作，如获取、设置、删除缓存等。

#### 3.1.3 上下文工具类

- `GXSpringContextUtils`：Spring上下文工具类，它提供了在非Spring管理的类中访问Spring `ApplicationContext` 的能力。通过此类，可以方便地获取Spring Bean、判断Bean的特性（如是否存在、是否单例）、获取环境配置以及动态注册单例Bean等。
- `GXCurrentRequestContextUtils`：当前请求上下文工具类，用于获取请求信息。它封装了对 `HttpServletRequest` 和 `HttpServletResponse` 对象的常用操作，使得在业务代码中获取请求信息、响应信息以及进行一些安全处理变得更加便捷。主要功能包括：获取请求/响应对象、请求参数、请求头/Cookie、客户端IP，处理Token，提供XSS/SQL注入防护，请求频率限制，IP地址校验与类型判断，以及判断HTTP/RPC调用等。
- `GXTraceIdContextUtils`：链路追踪ID上下文工具类。专注于分布式链路追踪场景，核心功能是生成、管理和传递 TraceId。通过与日志框架（如SLF4J MDC）集成，可以将TraceId自动打印到日志中。支持TraceId的跨线程传递，并在RPC/HTTP调用时传递TraceId，从而串联整个调用链，方便问题排查和系统监控。
- `GXMdcThreadUtils`：MDC（Mapped Diagnostic Context）线程工具类。它主要用于在多线程环境下，特别是使用线程池异步执行任务时，能够安全、正确地传递和管理SLF4J MDC中的上下文信息（如TraceId）。通过包装 `Runnable`、`Callable`、`Supplier` 等任务，确保子线程能够继承父线程的MDC上下文，并在任务执行完毕后清理，防止上下文信息在线程复用时发生错乱或内存泄漏。这对于保持分布式链路追踪的连续性和日志的准确性至关重要。

#### 3.1.4 安全工具类

- `GXSignatureUtils`：签名工具类，用于生成请求签名（字段按字典序拼接为 `k=v&...&maple_sign_key=<key>` 后取 MD5 大写十六进制，`sign` 字段与空白值不参与，值去除首尾空白而 `key` 按原值参与）；日志只输出字段数量，不打印签名原文或密钥。
- `GXAuthCodeUtils`：认证码工具类
- `GXTokenManagerUtils`：Token管理工具类
- `GXDBStringEscapeUtils`：数据库字符串转义工具类，防止SQL注入

#### 3.1.5 其他工具类

- `GXEventPublisherUtils`：事件发布工具类，用于发布应用事件
- `GXLoggerUtils`：日志工具类，提供统一的日志记录方法；INFO/DEBUG/WARN/ERROR 四个级别均将末尾 `Throwable` 参数按异常堆栈输出，不占用 `detail` 占位符。
- `GXCookieHelperUtil`：Cookie辅助工具类。HttpOnly Cookie 通过容器 `addCookie` 下发，拒绝 `name/value/domain/path` 含 CR/LF/NUL 控制字符；不带 `domain/path` 的 `clearCookieByName(response, cookieName)` 仅对未限定 domain/path 的 Cookie 生效，自定义 path/domain 的 Cookie 需使用带 domain/path 的重载。
- `GXSpELToolUtils`：Spring表达式语言工具类
- `GXConcurrentToolsUtils`：并发工具类

#### 3.1.6 常量类

- `GXBuilderConstant`：SQL 条件操作符片段（同时作为表查询条件的键，精确匹配、区分大小写）、JOIN 类型、逻辑删除标记与 JSON 查询模板。
- `GXCommonConstant`：分页默认值（页码从 1 开始、默认 20、上限 10000）、数字校验正则、运行环境标识、数据源连接串解密参数（系统属性 `maple.ds.secret` / 环境变量 `DS_SECRET_KEY`）、请求头与请求属性名；`COMMON_ENCRYPT_KEY` 为 `GXCommonUtils` 编解码拼接键，不构成安全密钥。
- `GXDataSourceConstant`：表条件操作符到 `GXCondition` 工厂的只读映射；`getFunction(op)` 未命中返回 `null`，`GXCommonUtils.convertTableConditionToConditionExp` 对未注册操作符抛 `GXBusinessException`。`EQ`/`NOT_EQ`/`LT`/`LE`/`GT`/`GE` 保留小数精度，可无损表示为 `Long` 的整数值统一归一化为 `Long`。
- `GXTokenConstant`：Token 请求头名、载荷字段名、缓存桶名、过期/续期阈值（单位秒）与默认密钥；默认密钥仅用于开发或兼容，生产须显式覆盖，边界见模块 `AGENTS.md`。
- `GXEventNameConstant`：实体生命周期事件名称（`*ING` 前置、`*ED` 后置）。
- `GXHttpInvokerConstant`：`@GXHttpInvokerAuthToken` 的调用端取值 `feign`/`webClient`（忽略大小写匹配，其他值不触发令牌校验）。

### 3.2 注解

#### 3.2.7 缓存配置类

- `GXCaffeineCacheConfig`：Caffeine 缓存配置类。负责初始化和配置 `CaffeineCacheManager`：先注册 `GXCaffeineCacheManagerProperties` 中的自定义缓存，再补齐 5 个默认缓存名；管理器固定为静态模式（不动态创建未预定义缓存），`refreshAfterWrite`/`maximumWeight` 不被支持，详见 3.8.7。
- `GXCaffeineCacheManagerProperties`：Caffeine 缓存管理器配置属性类。通过 `@ConfigurationProperties(prefix = "caffeine")` 从配置文件（如 `caffeine-cache-config.yml`）中加载所有命名缓存的配置。其内部维护一个 `Map<String, GXCaffeineCacheProperties>` 结构，其中键是缓存名称，值是对应缓存的详细配置。
- `GXCaffeineCacheProperties`：单个 Caffeine 缓存配置属性类。定义了单个缓存实例的具体配置参数，例如：
    - `initialCapacity`：初始缓存空间大小
    - `maximumSize`：缓存的最大条目数
    - `expireAfterAccess`：最后一次访问后经过固定时间过期（秒）
    - `expireAfterWrite`：最后一次写入后经过固定时间过期（秒）
    - `refreshAfterWrite`：写入后固定时间间隔刷新缓存（秒）；当前配置类不支持（需要 LoadingCache），配置即启动失败
    - `maximumWeight`：最大权重；当前配置类不支持（需要 weigher），配置即启动失败
    - `weakKeys`：是否使用弱引用键
    - `weakValues`：是否使用弱引用值（与 `softValues` 互斥）
    - `softValues`：是否使用软引用值
    - `recordStats`：是否开启统计功能

#### 3.2.1 框架注解

- `@GXEnableLeafFramework`：在 Spring Boot 应用主配置类上启用框架组件扫描的注解。其本质等价于 `@ComponentScan("cn.maple")`（排除 Spring Boot 自动配置类），扫描根固定为 `cn.maple`，不提供自定义包属性；自动配置类（`GXFrameworkConfig`、`GXCachingConfigurerAutoConfiguration`）通过 `AutoConfiguration.imports` 自动装配，不由本注解导入，本注解也不设置加载优先级。

#### 3.2.2 缓存注解

- 本模块不提供缓存注解，仅提供 `CaffeineCacheManager` 装配与 `GXCaffeineCacheUtils` 工具；缓存注解（`@Cacheable` 等）由下游应用自行开启，见 4.4。

#### 3.2.3 安全注解

- `@GXPermission`：方法级权限项元数据；`permissionName`/`permissionCode` 必填且不可为空白，`moduleCode`/`moduleName` 留空时回退到类型上的 `@GXPermissionCtl`，空白权限项在采集阶段被跳过并记录 WARN。
- `@GXPermissionCtl`：类型级权限模块元数据；`moduleName`/`moduleCode` 必填且不可为空白，仅在该类被 `dev`/`local`/`test` Profile 下的权限采集监听器扫描时生效。
- `@GXIgnoreLoginIntercept`：忽略登录拦截注解，用于跳过登录验证；方法级只跳过该方法，类型级跳过该类型下全部接口。

#### 3.2.4 日志注解

- `@GXBusinessLog`：业务日志注解，属性为 `name`、`description`；可标注方法或类型，方法级优先，类型级作为留空时的默认值。
- `@GXStopWatch`：计时注解，用于方法或类型内方法执行时间统计；无属性。

#### 3.2.5 数据处理注解

- `@GXSensitiveData`：标记需要敏感字段加解密处理的数据类型，配合 `@GXSensitiveField` 使用。
- `@GXSensitiveField`：标记需要加解密的 `String` 字段；`serviceClazz` 默认 `GXSensitiveFieldDeEncryptService`，`encryptAlgorithm`/`decryAlgorithm` 为服务 Bean 方法名（默认 `encryptAlgorithm`/`decryptAlgorithm`），`deEncryptKey` 留空时读取 `common.sensitive.data.key`。
- `@GXFeignHeader` 位于 `leaf-base-feign` 模块的 `cn.maple.feign.annotation` 包，不属于本模块注解包，用法见 4.11。

#### 3.2.6 微服务注解

#### 3.2.7 校验注解

- `@GXValidateCRS`：远程服务校验注解，按 `service` 指定 Spring Bean 调用 `GXCallRemoteValidateService` 完成校验，详见 3.7.4

### 3.3 异常处理

#### 3.3.1 异常类

- 框架定义了一系列业务异常类，用于规范化异常处理
- 提供了全局异常处理机制，统一处理和响应异常

### 3.4 事件机制

#### 3.4.1 事件类

- 框架定义了一系列应用事件，用于解耦业务逻辑
- 提供了事件发布和监听机制，支持同步和异步事件处理

### 3.5 DDD支持

`cn.maple.core.framework.ddd` 提供 DDD 公共契约，框架不提供业务实现：

- **`@GXDomainEntity`**（`ddd.annotation`）：领域实体/聚合标记，元标注 `@Component` 与 `@Scope("prototype")`（并带 `@Documented`、`@Inherited`）。位于组件扫描范围（主类 `@GXEnableLeafFramework` 扫描 `cn.maple`，或应用自定义 `@ComponentScan` 覆盖其包）内的标注类会注册为原型 Bean；注入单例时通过 `ObjectProvider` 获取，直接 `new` 的实例不经过容器。
- **`GXBaseRepository<T, ID>`**（`ddd.repository`）：仓储基础契约，包含 `updateOrCreate`、`findByCondition`、`findOneByCondition`、`findOneById`、`paginate`、`deleteSoftCondition`、`deleteCondition`、`checkRecordIsExists`、`updateFieldByCondition` 与 Bean Validation 适配 `validateExists`；`getTableName()`/`getPrimaryKeyName()` 绑定当前仓储表/集合与主键。默认方法绑定 `getTableName()`，带 `tableName` 参数的重载直接使用入参。
    - 默认方法对 `condition`/`id`/`entity`/`updateFieldList` 等入参做非空断言（`IllegalArgumentException`），但 `paginate(Integer, Integer, List, Set)` 与 `paginate(Integer, Integer, List)` 两个默认重载不校验 `condition`（是否接受 `null` 由实现决定）。带 `tableName` 参数的重载不在接口层校验：MyBatis 要求 `condition` 非空，MongoDB 将 `null`/空条件视为无附加条件（删除/更新/检查返回 `0`/`false`），Elasticsearch 各方法校验不一致（见下条）；调用方应始终传入非空 `condition`。
    - union 查询重载（带 `unionQueryParamInnerDtoLst`、`GXUnionTypeEnums` 的 `findByCondition`/`findOneByCondition`/`paginate`）为可选能力，默认抛 `GXBusinessException`，当前仅 `GXMyBatisRepository` 实现。
    - 未命中返回不统一：`GXMongoRepository` 返回空 `Dict`，`GXElasticsearchRepository` 返回 `null`，`GXMyBatisRepository` 透传 DAO；调用方需兼容两种形态。
    - 批量删除/更新的空条件保护由实现决定：`GXMyBatisRepository` 的删除方法与 `updateFieldByCondition` 空列表抛 `GXBusinessException`（后者 `null` 条件抛 `IllegalArgumentException`），`GXMongoRepository` 返回 `0`/`false`，`GXElasticsearchRepository` 的 `deleteCondition` 抛 `GXBusinessException`、`updateFieldByCondition` 对 `null` 条件抛 `IllegalArgumentException` 且空列表返回 `0`、`deleteSoftCondition` 无更新字段且无 `extraData` 时直接返回 `0`；调用前应确保条件非空。
    - `columns`、`extraData` 可为 `null`（空时按默认列/忽略额外更新字段处理）；`validateExists` 的 `ConstraintValidatorContext` 被所有实现忽略，可为 `null`（`GXValidateDBExistsService` 异步路径显式传 `null`）。
    - 本包为 `@NullUnmarked`；迁移 `@NullMarked` 需跨 `leaf-base-datasource`/`leaf-base-datasource-mongodb`/`leaf-base-elasticsearch` 对齐可空参数与返回值。
- **`GXDomainEventPublisher`**（`ddd.publisher`）：领域事件发布器 SPI，框架不提供默认 Bean、不自动注册；下游覆写 `publish(Object)` 并声明为 Spring Bean（可桥接 Spring `ApplicationEventPublisher` 或消息中间件）。未覆写时接口默认方法抛 `GXBusinessException("Please implement publish")`；接口只有 default 方法，不能作为函数式接口或方法引用使用。
- **`GXBaseGateway`**（`ddd.gateway`）、**`GXBasePresenter`**（`ddd.presenter`）、**`GXBaseDomainObjectFactory`**（`ddd.factory`）：空标记 SPI，分别用于外部系统访问边界、展现层转换与领域对象重建；框架不提供实现也不自动注册 Bean。

使用示例：

```java
@GXDomainEntity
public class OrderEntity {
    // 领域状态与行为
}

@Component
public class SpringDomainEventPublisher implements GXDomainEventPublisher {
    private final ApplicationEventPublisher publisher;

    public SpringDomainEventPublisher(ApplicationEventPublisher publisher) {
        this.publisher = publisher;
    }

    @Override
    public void publish(Object event) {
        publisher.publishEvent(event);
    }
}
```

### 3.6 API层定义

### 3.8 配置类

本章节将详细介绍 `leaf-base-framework` 框架中 `config` 包下的核心配置类及其功能。

#### 3.8.1 `GXAsyncConfig`

- **功能**: `@Async` 默认执行器配置。
- **描述**: 实现 `AsyncConfigurer` 接口，返回一个启用虚拟线程的 `SimpleAsyncTaskExecutor`（线程名前缀 `maple-async-vt-`）；执行器实例在配置类构造时创建并复用。
- **主要特性**:
    - 虚拟线程执行任务，不占用平台线程数。
    - 通过 `TaskDecorator` 复用 `GXMdcThreadUtils`，把提交线程的 MDC/TraceId 传播到异步任务，任务结束恢复原上下文。
    - 异步未捕获异常优先委派给容器中的 `GXAsyncExceptionHandler`；容器中不存在该 Bean 时回退到 Spring 的 `SimpleAsyncUncaughtExceptionHandler`（记录方法与参数信息）。
- **未提供的能力与边界**: 固定并发上限、队列长度配置、线程池预热与动态扩缩容。`SimpleAsyncTaskExecutor` 不设并发上限，批量提交 `@Async` 任务时并发度随提交量增长，需要限流的场景请自行使用 `GXMdcWrapperThreadPoolTaskExecutor` 或 `GXConcurrentToolsUtils`。Spring 只允许容器中存在一个 `AsyncConfigurer`；下游自定义 `AsyncConfigurer` 会与 `GXAsyncConfig` 冲突（抛 `Only one AsyncConfigurer may exist`），需替换或关闭框架默认配置。
- **使用方法**: 通过 `@EnableAsync` 注解启用异步支持，在需要异步执行的方法上添加 `@Async` 注解即可；无 `maple.framework.async.*` 配置项。

#### 3.8.2 `GXCORSConfig`

- **功能**: 跨域资源共享(CORS)配置。
- **配置项**:
    - `cors.allow.credentials`（默认 `false`）：是否允许携带凭证。
    - `cors.allow.origins`（默认 `*`）：允许的源，逗号分隔；按精确源匹配或使用 `*`，不支持通配子域名模式。
    - `cors.allow.methods`（默认 `*`）：允许的 HTTP 方法，逗号分隔。
    - `cors.allow.headers`（默认 `*`）：允许的请求头，逗号分隔。
    - `cors.max.age`（默认 `3600`）：预检结果缓存秒数。
- **主要行为**:
    - 逗号分隔的源/方法/请求头会去除首尾空白并过滤空白段（`cors.allow.origins=https://a.example.com, https://b.example.com` 可直接使用）。
    - 当 `cors.allow.credentials=true` 且 `cors.allow.origins` 包含 `*` 时，在启动期抛出 `GXCorsConfigException`（`code=500`）。
    - 响应始终暴露 `Access-Control-Allow-Headers`、`Access-Control-Expose-Headers`、`Access-Control-Allow-Origin`；开启凭证时追加 `Access-Control-Allow-Credentials`。
    - `CorsFilter` 通过 `FilterRegistrationBean` 以顺序 `Ordered.HIGHEST_PRECEDENCE + 6` 注册：位于请求日志/TraceId 过滤器（+5）之后、XSS 请求包装过滤器（+10）之前，被拒绝的跨域请求在读取请求体前结束。
    - MVC 配置：`web/config/GXWebMvcConfigurer#addCorsMappings` 同样读取 `cors.allow.origins/methods/headers`、`cors.allow.credentials` 与 `cors.max.age`（逗号分隔去空白、过滤空段；凭证 + `*` 时抛 `GXCorsConfigException`），不再硬编码 `*`；实际跨域响应头由本 `CorsFilter` 统一处理（MVC CORS 处理检测到响应已存在 `Access-Control-Allow-Origin` 时跳过）。

#### 3.8.3 `GXCommandLineRunner`

- **功能**: 应用启动后任务执行器。
- **描述**: 实现 Spring Boot 的 `CommandLineRunner` 接口，收集所有 `GXCommandLineRunnerService` Bean，并在独立虚拟线程中**并行**执行其 `run()` 方法（不保证执行顺序或 Bean 顺序）。
- **失败与超时语义**:
    - 单个任务抛出的异常（含 `Error`）会被捕获并计入失败数，输出 ERROR 日志后继续等待其他任务；全部结束后若存在失败仅输出 WARN 日志，**不会阻止应用启动**。
    - 等待上限为 10 分钟；超时会尝试中断尚未完成的任务并抛出 `GXBusinessException` 使启动失败，不响应中断的任务仍可能在后台继续执行。无 `maple.framework.command-line.*` 配置项。
    - 通过 `@Order(Integer.MAX_VALUE)` 在其余 `CommandLineRunner` 之后执行。
- **使用方法**: 创建自定义的启动任务类并实现 `GXCommandLineRunnerService` 接口，框架会自动执行。

#### 3.8.4 `GXFilterConfig`

- **功能**: Web过滤器配置。
- **描述**: 负责注册和配置应用中使用的各种Servlet过滤器，主要包括XSS防护过滤器、RequestContextFilter、ServletRequestPathFilter 和 CommonsRequestLoggingFilter。开关均使用 `@ConditionalOnProperty`（`enabled` 值按布尔文本大小写不敏感匹配）。
- **过滤器与顺序**:

| 过滤器 | 配置键（`maple.framework.web.filter.` 前缀） | 默认 | 顺序 | 说明 |
| --- | --- | --- | --- | --- |
| `GXXssFilter` | `xss-filter.enabled` | 开启 | `HIGHEST_PRECEDENCE + 10` | `/*`，仅 `DispatcherType.REQUEST`，异步支持 |
| `RequestContextFilter` | `request-context-filter.enabled` | 关闭 | `-105` | 与 Spring Boot 默认 `OrderedRequestContextFilter` 一致；`request-context-filter.thread-context-inheritable` 默认 `true` |
| `ServletRequestPathFilter` | `servlet-request-path-filter.enabled` | 关闭 | `HIGHEST_PRECEDENCE + 20` | 解析并缓存请求路径，异步支持 |
| `CommonsRequestLoggingFilter` | `commons-request-logging-filter.enabled` | 关闭 | Spring Boot 默认 | 记录查询串与全部请求头（DEBUG 级别；可能含认证/会话头，开启前需评估日志脱敏） |

- **XSS 报文边界**:
    - `maple.framework.web.filter.xss-filter.max-filtered-body-size`（默认 2097152，即 2MB）：声明长度不超过该值的 JSON 报文才会被整包缓存并逐值消毒；超过该值但未超过 `max-request-size` 的报文直接透传、不做消毒，避免内存放大。
    - `maple.framework.web.filter.xss-filter.max-request-size`（默认 52428800，即 50MB）：硬上限，超过直接返回 413。
    - 改写后 `Content-Length` 头与 `getContentLength()` 保持一致；原始请求无该头（chunked）时继续无头。
- **使用方法**: XSS 过滤器默认启用；其余过滤器默认关闭，通过配置文件 `maple.framework.web.filter.*.enabled=true` 显式开启。

#### 3.8.5 `GXFrameworkConfig`

- **功能**: 框架核心自动配置。
- **装配方式**: 本模块通过 `AutoConfiguration.imports` 注册 `GXFrameworkConfig` 与 `config.support.GXCachingConfigurerAutoConfiguration` 两个自动配置类；`config` 包下其余 `@Configuration`/`@Component` 类需由下游工程的组件扫描覆盖 `cn.maple` 后才生效。
- **JSON 定制**:
    - 基础定制器 `jsonMapperBuilderCustomizer` 无条件生效：关闭 `FAIL_ON_EMPTY_BEANS` 与 `FAIL_ON_UNKNOWN_PROPERTIES`；对 `null` 的 `CharSequence` 输出 `""`、集合/数组输出 `[]`、`Map` 输出 `{}`。
    - `maple.framework.jackson.null_number_convertor_zero=true` 时 `null` 的 Number 输出 `0`；`maple.framework.jackson.null_number_convertor_false=true` 时 `null` 的 Boolean 输出 `false`（均为 `false` 时保持 `null`）。两项开关由配置类注入后传入 `GXValueSerializerModifier`，不依赖静态上下文初始化时机；`GXValueSerializerModifier` 的无参构造器保留并继续从当前环境读取开关。
    - Guava 模块由独立的 `guavaJsonMapperBuilderCustomizer` 注册，仅当 `tools.jackson.datatype.guava.GuavaModule` 存在时生效；缺少 Guava 时基础定制仍然生效。
- **Bean Validation**:
    - 仅当容器中不存在 `jakarta.validation.Validator` Bean 时注册 `LocalValidatorFactoryBean`（Bean 名 `localValidatorFactoryBean`，`ROLE_INFRASTRUCTURE`）。
    - 支持 `maple.framework.validator.fail-fast`（默认 `true`）：发现第一个校验错误后停止。
    - 保留 Spring Boot 行为：应用容器中的 `ValidationConfigurationCustomizer` Bean，以及基于容器 `MessageSource` 的消息插值（`MessageInterpolatorFactory`）。
    - 下游自定义 `Validator` Bean（任意实现）时框架配置自动退让，`fail-fast` 由该自定义校验器自行决定。

#### 3.8.6 `aware` 包

- **`GXApplicationContextAware`**: Spring应用上下文感知类。实现 `ApplicationContextAware` 接口，在Spring容器启动时自动获取 `ApplicationContext` 并设置到 `GXApplicationContextSingleton` 单例中；监听 `ContextClosedEvent` 清除同一上下文引用。通过 `@Order(Ordered.HIGHEST_PRECEDENCE)` 设置为最高优先级。
- **`GXApplicationContextSingleton`**: Spring应用上下文单例持有类。使用枚举实现单例模式，用于在应用的任何位置获取Spring的 `ApplicationContext` 对象。线程安全：已有活动上下文时保留先注册的上下文并忽略后注册上下文；当前上下文不活动（非 `ConfigurableApplicationContext` 或已关闭）时允许替换；清理时仅清除与入参相同的上下文。

#### 3.8.7 `cache` 包

- **`GXCaffeineCacheConfig`**: Caffeine缓存配置类。提供基于Caffeine的本地缓存管理器配置，Caffeine缓存本身是线程安全的；构造器允许注入属性为 `null`（此时仅注册默认缓存）。
    - **配置来源**: 通过注入 `GXCaffeineCacheManagerProperties` 加载 `caffeine.config` 下的自定义缓存配置；与默认缓存同名时自定义配置优先。
    - **默认缓存**: 固定注册 5 个默认缓存 `FRAMEWORK-CACHE`、`__DEFAULT__`、`UNIVERSAL-CACHE`、`BIZ-BACKEND-APP-CACHE`、`BIZ-FRONTEND-APP-CACHE`，默认参数为 `initialCapacity=50`、`expireAfterAccess=86400` 秒、`maximumSize=10000`、`softValues`、`recordStats`。
    - **静态模式**: 通过 `setCacheNames(emptyList)` 关闭动态创建（`dynamic=false`），未注册的缓存名 `getCache(name)` 返回 `null`，避免缓存泄漏和内存溢出风险。
    - **配置校验**: 缓存名为空白、属性为 `null`、`initialCapacity`/`maximumSize`/过期时间负数、`softValues` 与 `weakValues` 同时为 `true` 时抛 `IllegalStateException`（包装 `IllegalArgumentException`）；`refreshAfterWrite` 需要 LoadingCache、`maximumWeight` 需要 weigher，当前均不支持并启动失败。
- **相关属性类 (位于 `properties` 包)**:
    - **`GXCaffeineCacheManagerProperties`**: Caffeine缓存管理器属性配置类。通过 `@PropertySource` 加载 `caffeine-cache-config.yml` 配置文件，并使用 `@ConfigurationProperties(prefix = "caffeine")` 绑定属性。包含一个 `Map<String, GXCaffeineCacheProperties>` 用于存储各个缓存的配置。
    - **`GXCaffeineCacheProperties`**: 单个Caffeine缓存配置属性类。包含初始容量、最大条数、过期策略（访问后过期、写入后过期）、刷新策略、引用类型（弱引用、软引用）和统计功能开关等配置项；其中 `refreshAfterWrite`/`maximumWeight` 由配置类拒绝。

#### 3.8.8 `support` 包

- **`GXCachingConfigurerAutoConfiguration`**: 自动配置类（通过 `AutoConfiguration.imports` 注册），在以下条件同时满足时注册 `GXCachingConfigurerSupport` Bean：容器中不存在其他 `CachingConfigurer` Bean（类实现或 `@Bean` 方法声明均可识别）、存在框架缓存配置 `GXCaffeineCacheConfig` Bean，且存在名为 `caffeineCacheManager` 的 `CaffeineCacheManager` Bean。未启用框架缓存配置（未扫描 `cn.maple`）但外部恰好定义了同名 `caffeineCacheManager` Bean 时不会注册。
- **`GXCachingConfigurerSupport`**: 实现 `CachingConfigurer` 接口，提供默认 `CacheManager`（即 `caffeineCacheManager`）与 `LoggingCacheErrorHandler`。
    - **自定义错误处理器**: `LoggingCacheErrorHandler` 记录缓存获取、写入、驱逐、清空异常（含缓存名与 key，key 可能包含业务敏感信息），只记录不重抛，缓存异常不会传播到调用方，方法会继续执行。
    - **前置条件**: 本模块不声明 `@EnableCaching`，Spring 的缓存注解拦截由下游应用开启；未开启时 `CaffeineCacheManager` 与错误处理器均不参与方法调用。下游自定义 `CachingConfigurer` 时框架自动退让；缺少 `caffeineCacheManager` Bean 时不注册该配置器。

#### 3.8.9 `web` 包

- **`GXBaseWebConfig`**: Web基础配置类，无条件注册 `GXBaseRequestLoggingFilter`，顺序为 `Ordered.HIGHEST_PRECEDENCE + 5`（早于 CORS 与 XSS 过滤器）。
    - **`GXBaseRequestLoggingFilter`**: 继承 `AbstractRequestLoggingFilter`，`beforeRequest`/`afterRequest` 为空实现，**不记录** URL、请求头、参数或请求体；实际职责是解析/下发 `X-B3-TraceId` 并在请求结束时把 MDC 恢复到请求开始前的快照。

### 3.7 切面编程 (AOP)

#### 3.7.1 业务日志切面 (`GXBusinessLogAspect`)

- **功能**：拦截标记了 `@GXBusinessLog` 注解的方法，自动记录业务操作日志。
- **特点**：
    - 线程安全。
    - 记录信息包括：业务名称、描述、方法名、请求参数、客户端IP、执行时间、请求时间、用户名。
    - 支持在类级别和方法级别使用注解，方法级别注解会覆盖类级别；注解解析兼容 JDK/CGLIB 代理及组合注解。
    - 目标方法抛出的异常会被记录并继续向上抛出。
    - 日志记录过程中的异常会被捕获并记录，不影响主业务流程。
    - **敏感信息提示**：切面会把全部入参序列化为 JSON 写入业务日志，不会自动过滤口令、令牌、证件号等字段，含敏感入参的方法不应直接标注或需先自行脱敏。
- **依赖**：需要 `GXBusinessLogService` 的实现来获取用户名和保存日志。

#### 3.7.2 方法耗时监控切面 (`GXStopWatchAspect`)

- **功能**：拦截标记了 `@GXStopWatch` 注解的方法或类中的所有方法，监控其执行时间。
- **特点**：
    - 记录方法的调用参数、返回结果和执行耗时：入参在 INFO 级别输出，返回结果与耗时在 DEBUG 级别输出。
    - 集成 `GXTraceIdContextUtils`，日志输出会包含分布式追踪ID。
    - 通过 `@Order(Ordered.HIGHEST_PRECEDENCE)` 确保切面最先执行，以准确测量方法耗时。
    - 目标方法异常不会被吞噬。
    - **敏感信息提示**：入参与返回值 JSON 不会被自动脱敏；含口令、令牌等敏感参数的类或方法不应直接标注，或需先对参数/返回值脱敏。

#### 3.7.3 请求参数验证切面 (`GXValidateRequestParamAspect`)

- **功能**：拦截方法上直接标注 `@GetMapping` 的 Bean 方法，自动对请求参数进行 JSR 303/JSR 380 (Bean Validation) 验证。
- **校验器来源**：优先复用容器中的 `jakarta.validation.Validator` Bean（继承 Spring Boot 与 `GXFrameworkConfig` 的 `fail-fast`、自定义约束校验器配置）；容器中不存在 `Validator` Bean 时回退默认 Bean Validation 工厂并输出一次 WARN，`@PreDestroy` 仅关闭自建工厂。
- **特点**：
    - 线程安全，使用标准的 `jakarta.validation.Validator`。
    - 验证失败时抛出 `GXBeanValidateException`（沿用既有 `code=500` 约定），`data` 以属性路径为 key；同一属性路径的多条约束消息以 `"; "` 拼接，消息模板中的 `{fieldName}` 替换为属性路径；debug 日志只记录属性路径与消息模板。
    - 默认优先级较高 (`Ordered.HIGHEST_PRECEDENCE + 100`)，确保在业务逻辑执行前进行参数验证。
    - 目标 Bean 优先取 join point 的 target，仅 target 为空时按方法声明类型从容器回退查找。
- **覆盖边界**：仅匹配 `@GetMapping`，不拦截 `@PostMapping`/`@PutMapping`/`@DeleteMapping`/`@PatchMapping`/`@RequestMapping`，不校验返回值，不限制目标 Bean 是否为 Controller；仅校验默认分组，不读取 `@Validated` 声明的分组。

#### 3.7.4 远程服务校验 (`@GXValidateCRS`)

- **功能**：字段或方法返回值标记 `@GXValidateCRS(service = XxxService.class)` 后，由 `GXCallRemoteValidateService` 的 Spring Bean 执行校验；`service` Bean 无法解析时在 HV 首次校验初始化阶段失败（HV 以 `ValidationException` 包装，cause 为固定消息 `Remote validate service is unavailable` 的 `GXBusinessException`，缺失类型仅记录服务端 ERROR 日志）；未调用 `initialize` 直接调用 `isValid` 时抛 `Remote validate service is not initialized`。
- **空值语义**：被校验值为 `null` 时直接通过；拒绝空值需叠加 `@NotNull` 等标准约束。
- **自定义违规消息**：远端服务返回 `false` 时生成注解默认消息；如需自定义消息，应在服务实现内先调用 `disableDefaultConstraintViolation()`，再通过 `ConstraintValidatorContext` 添加违规，否则默认消息与自定义违规并存。
- **异常语义**：远端抛出的 `GXBusinessException`、`GXConciseBusinessException`、`GXBeanValidateException` 在校验器内不二次包装、直接重抛；经 HV 校验路径时 HV 将其包装为 `ValidationException`（cause 保留原异常），`GXExceptionHandler` 会从 cause 链解包并交由对应处理器返回原 `code/msg/data`；上述三类异常的 `msg/data` 会返回客户端，服务实现不得写入内部细节。其他异常（含其他框架异常）在服务端记录日志（模板只含 `valueType`/`errorType`，堆栈保留原始异常信息），并包装为固定 ASCII 消息 `Remote validate service failed` 的 `GXBusinessException`（保留 cause）。

#### 3.6.1 API接口

- `GXBaseServeApi`：通用数据 API 接口，定义条件查询、分页、更新、删除、字段更新和条件表转换等操作。
- `GXBaseServeApiImpl`：`GXBaseServeApi` 默认实现，通过反射把操作分派给绑定服务类（`getTableName`/`findByCondition`/`paginate`/`updateOrCreate` 等）。
    - 绑定方式：`staticBindServeServiceClass(Class)` 按当前实例的二进制类名（`Class#getName()`）注册静态绑定；`callBindTargetServeSericeClass(Class)` 设置线程级动态绑定，仅对随后一次 API 操作生效，操作结束（含抛异常）后自动清理；传入 `null` 不改变当前绑定。
    - 失败语义：服务类未绑定、Spring Bean 缺失或方法不存在时，查询返回空列表/`null`，写操作返回 `null`/0；服务方法真实执行失败（`GXBusinessException`、`GXBeanValidateException` 等）与结果转换失败（`GXConvertException`）向上抛出，不再被吞掉。
    - 转换语义：`findByCondition`、`findOneByCondition` 与 `paginate`（未指定 `CopyOptions` 时）以及 `sourceToTarget(reqDto, targetClass)` 沿用框架默认转换策略（源为 `GXBaseData` 子类时走 CGLIB 转换，支持枚举 `toString()` 等字段转换）；`paginate` 始终返回新分页对象并保留 `total/pages/pageSize/currentPage`，内部查询参数显式通过构建器生成（保留 `paginateCount=true` 与非空 `paramMap` 默认值），`copyOptions` 仅作用于结果记录转换。
    - 条件转换：`convertTableConditionToConditionExp(Table)` 使用绑定服务表名，表名不可得时条件表别名可为 `null`；`convertTableConditionToConditionExp(String, Table)` 仍要求别名非 `null`（否则抛 `NullPointerException`）。
    - 边界：`findSingleFieldByCondition` 拒绝空白字段名（`IllegalArgumentException`）；`findById` 拒绝空主键（`NullPointerException`）；`sourceToTarget` 源对象为 `null` 返回 `null`；`callMethod` 方法不存在返回 `null`；静态绑定映射为 JVM 级共享状态，同名类重复绑定以最后一次为准。

#### 3.6.2 API数据传输对象 (DTO)

- `GXBaseApiReqDto`：基础的API请求DTO，继承自 `GXBaseReqDto`，作为所有API请求DTO的基类。
- `GXBaseApiResDto`：基础的API响应DTO，继承自 `GXBaseResDto`，作为所有API响应DTO的基类。
- `GXHttpQueryParamApiReqDto`：HTTP 查询/更新请求 DTO，字段均可为 `null`：
    - `tableName`：目标表名。
    - `conditionLst`：条件表（Guava `HashBasedTable`，行=字段名、列=操作符、值=条件值）。
    - `updateFieldLst`：字段更新项列表（`GXUpdateFieldRequest`）。
    - `columns`：查询列集合；`column`：单字段查询列名。
- `GXRpcQueryParamApiReqDto`：RPC 查询请求 DTO，字段语义与内部查询参数 `GXBaseQueryParamInnerDto` 对齐：
    - `tableName` 和 `tableNameAlias`：主表名及其别名，用于JOIN查询。
    - `page` 和 `pageSize`：分页参数，默认沿用 `GXCommonConstant` 的默认页码与每页条数。
    - `condition`：查询条件列表，使用 `GXCondition` 对象定义复杂的过滤逻辑。
    - `columns`：需要查询的数据列集合，为空时查询全部列。
    - `orderByField`：排序字段，一个Map，键为字段名，值为排序方向（asc/desc）。
    - `groupByField`：分组字段集合。
    - `methodName`：`GXBaseData` 及其子类中的方法名，用于在查询后自动调用额外处理逻辑。
    - `having`：SQL中的HAVING条件集合。
    - `copyOptions`：Hutool `CopyOptions`，用于对象复制时的额外配置。
    - `limit`：限制查询结果的条数。
    - `joins`：JOIN连接信息列表，使用 `GXJoinDto` 定义连接表、类型和条件。
    - `extraData`：额外参数，配合 `methodName` 使用。
    - `rawSQL`：原始SQL语句，如果提供此字段，框架将直接执行此SQL，不再自动拼接。
    - `ignoreDataFilter`：是否忽略数据权限，默认为 `false`。
- `GXUpdateFieldRequest`：字段更新请求记录（`tableName`/`fieldName`/`className`/`value`），由 `GXCommonUtils#convertUpdateFieldRequestLst` 解析 `className` 为 `GXUpdateField` 子类并实例化；`value` 可为 `null`。
- `GXHttpInvokerApiErrorResDto`：HTTP 调用方认证失败响应 DTO，包含 `timestamp`/`status`/`code`/`message`/`path`，由 `GXExceptionHandler` 在 WebClient/Feign Token 异常时构造。

### 3.9 Web 拦截与增强 (`cn.maple.core.framework.web` 包)

- **`GXRequestBodyAdvice`** (`web/advice`): 委托 `GXRequestBodyAdviceService`（容器无该 Bean 时执行默认的 `beforeRepair`/`verify`/`afterRepair`）。`afterBodyRead` 把已反序列化请求体序列化为 JSON 写入请求属性 `JSON_REQUEST_BODY`（仅在属性不存在时写入，供 `GXCurrentRequestContextUtils#getHttpParam` 读取）；序列化失败（含循环引用导致的 `StackOverflowError`）时跳过写入，不阻断请求。`maple.framework.web.advice.capture-all-request-bodies=true`（默认 `false`）时对所有请求体生效，否则仅对 `supports` 命中的请求生效；属性内容不做敏感字段脱敏，也不在请求结束时清理。
- **`GXResponseBodyAdvice`** (`web/advice`): 委托 `GXResponseBodyAdviceService`（无该 Bean 时仅对 `GXResultUtils` 返回值生效并原样返回响应体）。`cors.allow.credentials=true` 时下发 Cookie：存在自定义 `GXResponseBodyAdviceService` 时由其 `buildCookies()` 完全接管；否则在 `cors.cookie.virusId` 非空时使用 `cors.cookie.secret`（无默认值，缺失/空白时跳过并 WARN 一次）编码生成会话级 `UserData` Cookie（`HttpOnly`、`SameSite=Lax`，`cors.cookie.secure` 控制 `Secure`，`cors.cookie.duration` 默认 300 秒仅写入编码载荷的过期时间，Cookie 的 `Max-Age` 固定为 `-1`）。
- **`GXWebMvcConfigurer`** (`web/config`): 启用 `@EnableSpringDataWebSupport`；CORS 映射与 `GXCORSConfig` 共用 `cors.allow.*`/`cors.max.age`；收集容器全部 `GXAuthorizationInterceptor` Bean，按 `@Order`/`Ordered` 升序注册（同序按 Bean 名称排序，同一实例经多个 Bean 名暴露只注册一次）；未提供 include/exclude 路径配置。
- **`GXHandlerMethodArgumentResolverConfigurer`** (`web/config`): 收集全部 `GXCustomerHandlerMethodArgumentResolver` Bean，按 `@Order`/`Ordered`/Bean 名称排序去重后注册到 `RequestMappingHandlerAdapter` 现有解析器列表最前面（先于 Spring 内置解析器）；无自定义 Bean 时不替换现有列表；缺少 `RequestMappingHandlerAdapter` Bean 的应用上下文启动失败。
- **`web/interceptor` 拦截器**: `GXAuthorizationInterceptor` 默认放行，`GXBaseSSOPermissionInterceptor` 为抽象标记基类；`GXTraceIdInterceptor` 把请求属性 `X-B3-TraceId`（缺省取 MDC）写入同名响应头，MDC 初始化/清理由 `GXBaseRequestLoggingFilter` 负责；`GXVerifyDeployEnvironmentInterceptor` 仅在 `verify.deploy.environment=true` 时校验请求头 `DEPLOY_REQUEST_ENV`、系统属性 `DEPLOY_ENV` 与当前激活 Profile 一致，不一致返回 HTTP 403、`Content-Type: application/json;charset=UTF-8` 与 `{"code":403,"msg":"Deploy environment mismatch","data":null}`；`GXRenewalTokenInterceptor` 在唯一 `GXRenewalTokenService` 的 `renewalToken()` 返回 `true` 时写入 `Renewal-Token` 响应头（值为空白时写 `renew`）。

### 3.10 结果状态码 (`cn.maple.core.framework.code` 包)

- **`GXResultStatusCode`**: 结果状态码契约，`getCode()` 返回原样数值（不做 HTTP 协议语义映射），`getMsg()` 返回非空白展示消息，`getExtraData()` 默认每次返回新的空 `Dict`（异常构造器通过 `putAll` 复制到 `data`）。
- **`GXDefaultResultStatusCode`**: `OK`/`SMS_SEND_SUCCESS` 为 200 成功别名，`INTERNAL_SYSTEM_ERROR` 为 500；自定义段 `0x500`–`0x590`、`0x600`–`0x670`、`0x1000`。`SMS_SEND_FAILURE` 使用独立错误码 `0x590`（不再复用 200）；`TOKEN_TIMEOUT_EXIT` 的 `EXIT` 为历史拼写保留；短信、验证码、账号等业务域常量属历史遗留，冻结新增。
- **`GXBusinessResultStatusCode`**: 实体/流程状态码（`0x0`–`0x60`），`desc` 经 `getDesc()` 暴露但不属于 `GXResultStatusCode` 接口契约；不宜作为通用错误响应码目录，新业务状态放扩展模块。
- **`GXResultUtils`**: `ok`/`error` 均提供 `GXDefaultResultStatusCode` 与通用 `GXResultStatusCode` 重载，传入 `null` 时回退默认结果。

## 4. 使用方法

### 4.1 启用框架

在Spring Boot应用的主类上添加 `@GXEnableLeafFramework` 注解即可启用 Maple Leaf Framework 的组件扫描。该注解本质是 `@ComponentScan("cn.maple")`（排除自动配置类），扫描根固定为 `cn.maple`；自动配置类（`GXFrameworkConfig`、`GXCachingConfigurerAutoConfiguration`）由 `AutoConfiguration.imports` 自动装配，不依赖本注解导入，也不设置加载优先级。

**示例：**

```java
@SpringBootApplication
@GXEnableLeafFramework
public class Application {
    public static void main(String[] args) {
        SpringApplication.run(Application.class, args);
    }
}
```

### 4.2 使用工具类

**GXCacheKeysUtils 示例：**

首先，在 `src/main/resources/dev/cache-key.yml` (或其他对应环境的) 文件中配置缓存键：

```yaml
cache-key:
  keys:
    - sys.config: "maple:framework:config"
    - sys.captcha: "maple:framework:captcha"
    - user.info: "maple:biz:user:info"
```

然后，在代码中使用 `GXCacheKeysUtils`：

```java
// 注入 GXCacheKeysUtils (通常由Spring自动注入)
@Autowired
private GXCacheKeysUtils cacheKeysUtils;

// 获取系统配置相关的缓存键
String configCacheKey = cacheKeysUtils.getSysConfigKey("siteName"); // 生成: maple:framework:config:siteName

// 获取用户模块相关的缓存键 (假设配置文件中定义了 user.info)
String userInfoKey = cacheKeysUtils.getCacheKey("user.info", userId.toString()); // 生成: maple:biz:user:info:123

// 如果配置名未在 cache-key.yml 中找到，会使用默认前缀
String defaultKey = cacheKeysUtils.getCacheKey("unknown.config", "someValue"); // 生成: maple:default:someValue (如果 unknown.config 未配置)
```

**GXCaffeineCacheUtils 示例（独立于 Spring 缓存抽象，可直接按配置名获取缓存实例）：**

```java
// 假设 GXCaffeineCacheUtils 已经通过 Spring 注入
@Autowired
private GXCaffeineCacheUtils caffeineCacheUtils; // 注意：实际框架中可能不直接提供此类，而是通过 CacheManager 操作

// 假设有一个 CacheManager bean
@Autowired
private CacheManager cacheManager;

public void manageCacheExplicitly() {
    Cache userCache = cacheManager.getCache("userCacheName"); // 获取名为 userCacheName 的缓存实例
    
    // 存入缓存
    userCache.put("user:1", new User("John"));
    
    // 获取缓存
    User user = userCache.get("user:1", User.class);
    
    // 清除缓存
    userCache.evict("user:1");
}
```

```java
// 使用通用工具类
String uuid = GXCommonUtils.getUUID();

// 使用结果工具类构建API返回结果
GXResultUtils.ok(data);
GXResultUtils.error("操作失败");

// 使用Spring上下文工具类获取Bean
UserService userService = GXSpringContextUtils.getBean(UserService.class);

// 使用验证工具类验证参数
// GXValidatorUtils.validateEntity(object, groups...) 会在验证失败时直接抛出 GXBeanValidateException
// 如果需要获取详细的验证结果，可以自行捕获异常或使用标准的 Validator API
GXValidatorUtils.validateEntity(userDTO); // 验证所有约束
GXValidatorUtils.validateEntity(userDTO, GXAddGroup.class); // 仅验证 AddGroup 分组的约束
GXValidatorUtils.validateEntity(userDTO, "userData"); // 验证并指定JSON名称，用于错误信息展示

// 使用Bean复制工具类 (GXCglibUtils)
// 1. 简单的Bean拷贝
// 假设有 UserEntity 和 UserDTO 两个类
UserEntity userEntity = new UserEntity();
userEntity.setId(1L);
userEntity.setUsername("testUser");

UserDTO userDTO = GXCglibUtils.copy(userEntity, UserDTO.class);
System.out.println(userDTO.getUsername()); // 输出: testUser

// 2. 拷贝到已存在的对象
UserDTO existingUserDTO = new UserDTO();
GXCglibUtils.copy(userEntity, existingUserDTO);

// 3. 集合拷贝
List<UserEntity> userEntityList = Arrays.asList(userEntity);
List<UserDTO> userDTOList = GXCglibUtils.copyList(userEntityList, UserDTO::new);

// 4. 集合拷贝并使用回调进行额外处理
List<UserDTO> userDTOListWithCallback = GXCglibUtils.copyList(userEntityList, UserDTO::new, (sourceObj, targetObj) -> {
    // 可以在这里对拷贝后的 targetObj 进行额外处理
    // targetObj.setAdditionalProperty("processed"); // 假设UserDTO有additionalProperty字段
});

// 5. Bean 转 Map
Map<String, Object> beanMap = GXCglibUtils.toMap(userEntity);
System.out.println(beanMap.get("username")); // 输出: testUser

// 6. Map 转 Bean
Map<String, Object> map = new HashMap<>();
map.put("id", 2L);
map.put("username", "anotherUser");
UserEntity newUserEntity = GXCglibUtils.toBean(map, UserEntity.class);
System.out.println(newUserEntity.getUsername()); // 输出: anotherUser

// GXCglibUtils 在进行复杂类型拷贝时，会利用 GXCGLibDataConvert (如果 useConverter 为 true 时创建 BeanCopier)。
// GXCGLibDataConvert 是一个强大的 Converter，支持深度拷贝和各种类型转换，通常不需要用户显式操作。
```

**使用 `GXSpringContextUtils` 获取Bean和环境配置：**

```java
// 1. 获取指定类型的Bean
UserService userService = GXSpringContextUtils.getBean(UserService.class);
if (userService != null) {
    userService.doSomething();
}

// 2. 获取指定名称和类型的Bean
DataSource dataSource = GXSpringContextUtils.getBean("masterDataSource", DataSource.class);

// 3. 判断Bean是否存在
if (GXSpringContextUtils.containsBean("orderService")) {
    OrderService orderService = GXSpringContextUtils.getBean("orderService", OrderService.class);
    // ...
}

// 4. 获取环境配置
Environment env = GXSpringContextUtils.getEnvironment();
String serverPort = env.getProperty("server.port");

// 5. 注册单例Bean
MyCustomService customService = new MyCustomService();
GXSpringContextUtils.registerSingleton("myCustomService", customService);

// 6. 获取指定类型的所有Bean
Map<String, NotificationService> notificationServices = GXSpringContextUtils.getBeans(NotificationService.class);
notificationServices.forEach((name, service) -> {
    System.out.println("Bean名称: " + name);
    service.sendNotification("Hello");
});
```

**使用 `GXCurrentRequestContextUtils` 获取请求信息和进行安全处理：**

```java
// 获取当前 HttpServletRequest 对象
HttpServletRequest request = GXCurrentRequestContextUtils.getHttpServletRequest();

// 获取请求参数 (String 类型)
String username = GXCurrentRequestContextUtils.getHttpParam("username", String.class);

// 获取请求头
String userAgent = GXCurrentRequestContextUtils.getHeader("User-Agent");

// 获取客户端 IP 地址
String clientIp = GXCurrentRequestContextUtils.getClientIP();
System.out.println("Client IP: " + clientIp);

// 获取登录用户的ID (假设 Token 中存储了 userId)
// GXTokenConstant.TOKEN_NAME 是配置的token名, "userId"是token中存放用户id的字段名
Long userId = GXCurrentRequestContextUtils.getLoginFieldFromToken(GXTokenConstant.TOKEN_NAME, "userId", Long.class);
if (userId != null) {
    System.out.println("Logged in User ID: " + userId);
}

// XSS 过滤示例
String potentiallyMaliciousInput = "<script>alert('XSS')</script>Some safe text";
String safeInput = GXCurrentRequestContextUtils.filterXSS(potentiallyMaliciousInput);
System.out.println("Safe input: " + safeInput); // 输出: Some safe text

// 获取安全的请求参数 (自动进行 XSS 过滤和 SQL 注入检查)
try {
    String safeUsername = GXCurrentRequestContextUtils.getSafeHttpParam("username", String.class);
    System.out.println("Safe username: " + safeUsername);
} catch (GXBusinessException e) {
    System.err.println("Parameter validation failed: " + e.getMessage());
}

// 判断是否是 HTTP 调用
if (GXCurrentRequestContextUtils.isHTTP()) {
    System.out.println("Current context is HTTP request.");
}

// 检查请求频率 (示例：限制 clientId 为 "user123" 的用户每分钟最多请求 MAX_REQUESTS_PER_MINUTE 次)
String currentClientId = "user123"; // 实际应用中应获取真实客户端标识
if (GXCurrentRequestContextUtils.isRateLimited(currentClientId)) {
    System.out.println("Request rate limit exceeded for client: " + currentClientId);
    // 返回错误响应或执行相应处理
} else {
    System.out.println("Request accepted for client: " + currentClientId);
}

// 获取 IP 地址类型
String ipType = GXCurrentRequestContextUtils.getIPAddressType(clientIp);
System.out.println("IP Address Type: " + ipType);
```

**使用 `GXTraceIdContextUtils` 进行链路追踪：**

```java
// 在请求开始时 (例如在 Filter 或 Interceptor 中)
GXTraceIdContextUtils.setTraceId(); // 如果没有外部传入的 TraceId，则生成一个新的
// 或者，如果从上游服务接收到 TraceId (例如从请求头 X-Trace-Id)
// String upstreamTraceId = request.getHeader("X-Trace-Id");
// if (CharSequenceUtil.isNotBlank(upstreamTraceId)) {
//     GXTraceIdContextUtils.setTraceId(upstreamTraceId);
// } else {
//     GXTraceIdContextUtils.setTraceId();
// }

System.out.println("Current TraceId: " + GXTraceIdContextUtils.getTraceId());

// 业务逻辑代码...
// log.info("Processing user request..."); // 日志输出会自动带上 TraceId (如果日志框架配置了 MDC)

// 模拟异步操作
ExecutorService executorService = Executors.newSingleThreadExecutor();
Runnable task = () -> {
    // 在新线程中，需要手动传递 TraceId
    String parentTraceId = GXTraceIdContextUtils.getTraceId(); // 获取父线程的 TraceId
    GXTraceIdContextUtils.setTraceId(parentTraceId); // 设置到子线程
    try {
        System.out.println("Async task TraceId: " + GXTraceIdContextUtils.getTraceId());
        // log.info("Async task processing...");
    } finally {
        GXTraceIdContextUtils.removeTraceId(); // 清理子线程的 TraceId
    }
};
executorService.submit(task);
executorService.shutdown();

// 在请求结束时 (例如在 Filter 或 Interceptor 的 finally 块中)
GXTraceIdContextUtils.removeTraceId();
```

**使用 `GXMdcThreadUtils` 在异步任务中传递MDC上下文：**

```java
import org.slf4j.MDC;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.function.Supplier;

// ... (假设 GXTraceIdContextUtils 和 GXMdcThreadUtils 已正确配置和注入)

public class MdcAsyncExample {

    private static final ExecutorService executor = Executors.newFixedThreadPool(2);

    public void processRequestWithMdc() {
        // 1. 在主线程设置 TraceId (或其他MDC信息)
        GXTraceIdContextUtils.setTraceId(); // 生成或设置一个TraceId
        MDC.put("customKey", "customValue");
        System.out.println("Main thread TraceId: " + GXTraceIdContextUtils.getTraceId() + ", CustomKey: " + MDC.get("customKey"));

        // 2. 使用 GXMdcThreadUtils 包装 Runnable
        Runnable mdcRunnable = GXMdcThreadUtils.wrap(() -> {
            System.out.println("Runnable - Current thread TraceId: " + GXTraceIdContextUtils.getTraceId() + ", CustomKey: " + MDC.get("customKey"));
            // 业务逻辑...
        });
        executor.submit(mdcRunnable);

        // 3. 使用 GXMdcThreadUtils 包装 Callable
        Future<String> futureResult = executor.submit(GXMdcThreadUtils.wrap(() -> {
            System.out.println("Callable - Current thread TraceId: " + GXTraceIdContextUtils.getTraceId() + ", CustomKey: " + MDC.get("customKey"));
            return "Callable Result with MDC";
        }));

        try {
            System.out.println(futureResult.get());
        } catch (Exception e) {
            e.printStackTrace();
        }

        // 4. 使用 GXMdcThreadUtils 包装 Supplier (常用于 CompletableFuture)
        Supplier<String> mdcSupplier = GXMdcThreadUtils.wrapSupplier(() -> {
            System.out.println("Supplier - Current thread TraceId: " + GXTraceIdContextUtils.getTraceId() + ", CustomKey: " + MDC.get("customKey"));
            return "Supplier Result with MDC";
        });
        CompletableFuture.supplyAsync(mdcSupplier, executor)
                         .thenAccept(result -> System.out.println("CompletableFuture result: " + result));
        
        // 5. 使用 GXMdcThreadUtils 提供的便捷方法 runAsync 和 supplyAsync
        GXMdcThreadUtils.runAsync(() -> {
            System.out.println("runAsync - Current thread TraceId: " + GXTraceIdContextUtils.getTraceId() + ", CustomKey: " + MDC.get("customKey"));
        }, executor);

        GXMdcThreadUtils.supplyAsync(() -> {
            System.out.println("supplyAsync - Current thread TraceId: " + GXTraceIdContextUtils.getTraceId() + ", CustomKey: " + MDC.get("customKey"));
            return "supplyAsync Result";
        }, executor).thenAccept(System.out::println);

        // 清理主线程的MDC信息 (通常在请求结束时)
        GXTraceIdContextUtils.removeTraceId();
        MDC.remove("customKey");
        MDC.clear(); 

        // 关闭线程池 (在应用关闭时)
        // executor.shutdown();
    }
}
```

### 4.3 使用 Spring 上下文工具（GXSpringContextUtils）

```java
// 1. 获取指定类型的Bean
UserService userService = GXSpringContextUtils.getBean(UserService.class);
if (userService != null) {
    userService.doSomething();
}

// 2. 获取指定名称和类型的Bean
DataSource dataSource = GXSpringContextUtils.getBean("masterDataSource", DataSource.class);

// 3. 判断Bean是否存在
if (GXSpringContextUtils.containsBean("orderService")) {
    OrderService orderService = GXSpringContextUtils.getBean("orderService", OrderService.class);
    // ...
}

// 4. 获取环境配置
Environment env = GXSpringContextUtils.getEnvironment();
String serverPort = env.getProperty("server.port");

// 5. 注册单例Bean
MyCustomService customService = new MyCustomService();
GXSpringContextUtils.registerSingleton("myCustomService", customService);

// 6. 获取指定类型的所有Bean
Map<String, NotificationService> notificationServices = GXSpringContextUtils.getBeans(NotificationService.class);
notificationServices.forEach((name, service) -> {
    System.out.println("Bean名称: " + name);
    service.sendNotification("Hello");
});
```

### 4.4 使用缓存（Caffeine）

本模块只装配 `CaffeineCacheManager` 与 Caffeine 工具类，**不提供** `@GXCacheable` / `@GXCacheEvict` 注解，也不声明 `@EnableCaching`。

```java
// 1. 直接使用 Caffeine 工具（无需开启缓存注解）
Cache<String, Object> cache = GXCaffeineCacheUtils.getCaffeineCache("biz-cache-spec");
cache.put("user:1", user);

// 2. 使用 Spring 缓存注解：由下游应用自行声明 @EnableCaching 与 KeyGenerator
@Configuration
@EnableCaching
public class CacheConfig {
    @Bean
    public KeyGenerator businessKeyGenerator() {
        return (target, method, params) -> method.getDeclaringClass().getName() + ":" + method.getName() + ":" + Arrays.toString(params);
    }
}

// 3. 缓存名必须在 caffeine-cache-config.yml 中预注册，或使用 5 个默认缓存名之一
//    （FRAMEWORK-CACHE、__DEFAULT__、UNIVERSAL-CACHE、BIZ-BACKEND-APP-CACHE、BIZ-FRONTEND-APP-CACHE）；
//    管理器固定为静态模式，未注册缓存名 getCache 直接返回 null。
```

### 4.5 使用权限注解

```java
@RestController
@RequestMapping("/api/users")
@GXPermissionCtl(moduleCode = "sys", moduleName = "系统管理")
public class UserController implements GXBaseController{
    
    @GetMapping("/list")
    @GXPermission(permissionCode = "user:list", permissionName = "用户列表")
    public GXResultUtils<List<UserVO>> list() {
        // 权限码 user:list，模块 sys
        return GXResultUtils.ok(userService.list());
    }
    
    @PostMapping("/save")
    @GXPermission(permissionCode = "user:save", permissionName = "保存用户")
    public GXResultUtils<Boolean> save(@RequestBody UserDTO userDTO) {
        // 权限码 user:save，模块 sys
        return GXResultUtils.ok(userService.save(userDTO));
    }
    
    @GetMapping("/public/info")
    @GXIgnoreLoginIntercept
    public GXResultUtils<UserVO> publicInfo() {
        // 不需要登录即可访问
        return GXResultUtils.ok(userService.getPublicInfo());
    }
}
```

### 4.6 使用业务日志注解

```java
@Service
public class UserServiceImpl implements UserService {
    
    @Override
    @GXBusinessLog(name = "创建用户", description = "创建用户")
    public boolean createUser(UserDTO userDTO) {
        UserEntity entity = convertToEntity(userDTO);
        return userMapper.insert(entity) > 0;
    }
    
    @Override
    @GXBusinessLog(name = "更新用户", description = "更新用户")
    public boolean updateUser(UserDTO userDTO) {
        UserEntity entity = convertToEntity(userDTO);
        return userMapper.updateById(entity) > 0;
    }
}
```

### 4.7 使用计时注解

```java
@Service
public class ComplexServiceImpl implements ComplexService {
    
    @Override
    @GXStopWatch
    public Result complexOperation() {
        // 执行耗时操作
        return result;
    }
}
```

### 4.8 使用敏感数据注解

```java
@Data
@GXSensitiveData
public class UserDTO {
    private Long id;
    private String username;
    
    @GXSensitiveField
    private String phone;
    
    @GXSensitiveField
    private String email;
    
    @GXSensitiveField
    private String idCard;
}
```

`@GXSensitiveField` 默认调用 `GXSensitiveFieldDeEncryptService` 的 `encryptAlgorithm`/`decryptAlgorithm` 方法；密钥可在字段上通过 `deEncryptKey` 指定，留空时读取配置项 `common.sensitive.data.key`（未配置时抛出 `GXBusinessException`）。

### 4.9 使用事件机制

```java
// 发布事件
UserCreatedEvent event = new UserCreatedEvent(this, user);
GXEventPublisherUtils.publishEvent(event);

// 监听事件
@Component
public class UserEventListener {
    
    @EventListener
    public void handleUserCreatedEvent(UserCreatedEvent event) {
        UserEntity user = event.getUser();
        // 处理用户创建事件
    }
}
```

### 4.10 使用忽略登录拦截注解

`@GXIgnoreLoginIntercept` 注解可以用于方法或类级别，标记后该接口或该控制器下的所有接口将跳过登录验证。

**使用场景：**

- 登录、注册、找回密码等身份认证相关接口
- 公开的API接口（如获取公共配置、公开内容等）
- 健康检查、监控接口
- 静态资源访问
- 第三方回调接口

**示例：**

```java
// 在方法上使用
@RestController
@RequestMapping("/api/user")
public class UserController implements GXBaseController{
    
    @PostMapping("/login")
    @GXIgnoreLoginIntercept
    public Result login(@RequestBody LoginDTO loginDTO) {
        // 登录逻辑
        return Result.success();
    }
}

// 在类上使用
@RestController
@RequestMapping("/api/public")
@GXIgnoreLoginIntercept
public class PublicController implements GXBaseController {
    
    @GetMapping("/config")
    public Result getPublicConfig() {
        // 获取公共配置
        return Result.success();
    }
}
```

### 4.11 使用Feign请求头注解

`@GXFeignHeader` 注解用于 Feign 客户端接口的方法上，可以指定需要从当前请求透传到目标服务的 HTTP 请求头。

**使用场景：**

- 传递认证令牌（如JWT Token）
- 传递租户标识（多租户系统）
- 传递请求追踪ID（分布式追踪）
- 传递语言偏好、时区等用户上下文

**参数说明：**

- `names`：String[] 类型，指定需要透传的请求头名称数组。如果为空，则不透传任何请求头。

**示例：**

```java
@FeignClient(name = "user-service", url = "${service.user.url}")
public interface UserFeignClient {
    
    // 透传Authorization和X-Tenant-Id两个请求头
    @GetMapping("/api/users/{id}")
    @GXFeignHeader(names = {"Authorization", "X-Tenant-Id"})
    UserVO getUserById(@PathVariable("id") Long id);
    
    // 透传所有追踪相关的请求头
    @PostMapping("/api/users")
    @GXFeignHeader(names = {"X-Request-ID", "X-Trace-ID"})
    Result createUser(@RequestBody UserDTO userDTO);
}
```

在实际使用中，通常需要配合一个 `RequestInterceptor` 来实现请求头的获取和设置逻辑。

## 5. 最佳实践

### 5.1 统一返回结果

使用`GXResultUtils`构建统一的API返回结果：

```java
@RestController
@RequestMapping("/api/users")
public class UserController implements GXBaseController {
    
    @GetMapping("/{id}")
    public GXResultUtils<UserVO> getById(@PathVariable Long id) {
        UserVO user = userService.getById(id);
        if (user == null) {
            return GXResultUtils.error("用户不存在");
        }
        return GXResultUtils.ok(user);
    }
    
    @PostMapping
    public GXResultUtils<Boolean> save(@RequestBody @Valid UserDTO userDTO) {
        boolean result = userService.save(userDTO);
        return result ? GXResultUtils.ok() : GXResultUtils.error("保存失败");
    }
}
```

### 5.2 异常处理

使用框架提供的异常类和全局异常处理机制：

```java
// 业务逻辑中抛出业务异常
public UserEntity getByUsername(String username) {
    UserEntity user = userMapper.selectByUsername(username);
    if (user == null) {
        throw new GXBusinessException("用户不存在");
    }
    return user;
}

// 全局异常处理器
@RestControllerAdvice
public class GlobalExceptionHandler {
    
    @ExceptionHandler(GXBusinessException.class)
    public GXResultUtils<Object> handleBusinessException(GXBusinessException e) {
        return GXResultUtils.error(e.getMessage());
    }
    
    @ExceptionHandler(Exception.class)
    public GXResultUtils<Object> handleException(Exception e) {
        log.error("系统异常", e);
        return GXResultUtils.error("系统异常，请联系管理员");
    }
}
```

### 5.3 参数验证

结合框架的验证工具和Spring Validation进行参数验证：

```java
@Data
public class UserDTO {
    @NotBlank(message = "用户名不能为空")
    private String username;
    
    @NotBlank(message = "密码不能为空")
    @Length(min = 6, max = 20, message = "密码长度必须在6-20之间")
    private String password;
    
    @NotBlank(message = "手机号不能为空")
    @Pattern(regexp = "^1[3-9]\\d{9}$", message = "手机号格式不正确")
    private String phone;
    
    @Email(message = "邮箱格式不正确")
    private String email;
}

@RestController
@RequestMapping("/api/users")
public class UserController implements GXBaseController {
    
    @PostMapping
    public GXResultUtils<Boolean> save(@RequestBody @Valid UserDTO userDTO, BindingResult bindingResult) {
        if (bindingResult.hasErrors()) {
            return GXResultUtils.error(bindingResult.getFieldError().getDefaultMessage());
        }
        return GXResultUtils.ok(userService.save(userDTO));
    }
}
```

## 6. 常见问题

### 6.1 Spring上下文获取问题

**问题**：在某些非Spring管理的类中无法使用`GXSpringContextUtils`获取Bean。

**解决方案**：确保在应用启动时已经初始化了Spring上下文，可以在启动类中添加以下代码：

```java
@SpringBootApplication
@GXEnableLeafFramework
public class Application implements ApplicationContextAware {
    
    @Override
    public void setApplicationContext(ApplicationContext applicationContext) throws BeansException {
        GXSpringContextUtils.setApplicationContext(applicationContext);
    }
    
    public static void main(String[] args) {
        SpringApplication.run(Application.class, args);
    }
}
```

### 6.2 缓存不生效

**问题**：使用 Spring `@Cacheable` 但缓存不生效，或 `cacheManager.getCache("xxx")` 返回 `null`。

**解决方案**：
1. 本模块不声明 `@EnableCaching`，需下游应用自行开启缓存注解拦截
2. 缓存名必须在 `caffeine-cache-config.yml` 中预注册，或使用内置默认缓存名（5 个默认缓存名见 3.8.7）；管理器固定为静态模式，未注册的名字会返回 `null`；`refreshAfterWrite`/`maximumWeight` 配置会导致启动失败
3. 未配置 `KeyGenerator` 时同一缓存名下不同方法、相同参数会共用同一个 key，建议按业务自定义 `KeyGenerator`
4. 确保方法是通过 Spring 代理调用的，而不是内部调用
5. 开启 `@EnableCaching` 且未自定义 `CachingConfigurer` 时，框架的 `LoggingCacheErrorHandler` 会记录并吞掉缓存操作异常（方法继续执行）；需要缓存异常向上抛出时请自行提供 `CachingConfigurer`

### 6.3 权限注解不生效

**问题**：使用`@GXPermission`和`@GXPermissionCtl`注解但权限控制不生效。

**解决方案**：
1. 确保实现了权限检查的拦截器或切面
2. 检查权限标识是否正确设置：`permissionName`/`permissionCode` 以及 `moduleName`/`moduleCode` 均不可为空白，空白项会在采集阶段被跳过并记录 WARN
3. `@GXPermission` 所在类型必须标注 `@GXPermissionCtl`，且权限采集监听器仅在 `dev`/`local`/`test` Profile 下生效
4. 确保方法是通过Spring代理调用的，而不是内部调用

## 7. 参考资料

- [Spring Framework 官方文档](https://docs.spring.io/spring-framework/docs/current/reference/html/)
- [Spring Boot 官方文档](https://docs.spring.io/spring-boot/docs/current/reference/html/)
- [Caffeine 官方文档](https://github.com/ben-manes/caffeine/wiki)
- [Jackson 官方文档](https://github.com/FasterXML/jackson-docs)