# AGENTS.md - leaf-base-framework

本文用于指导 `leaf-base-framework` 模块维护。该模块是 Maple Leaf Framework 的基础核心，修改时必须优先保持公共契约、默认行为和跨模块兼容性稳定。

## 规范基线

- 规则来源：`.specify/memory/constitution.md`（版本以该文件末尾 `Version` 为准）；本文件只写模块特有约束，通用规则引用宪法，不在此复制。
- 装配方式：`AutoConfiguration.imports` 自动装配，下游引入依赖即生效。
- 空值策略：新增包使用 `@NullMarked`；本模块历史 `@NullUnmarked` 包保留，触碰时评估迁移，不得新增 `@NullUnmarked` 包。

## 模块职责

`leaf-base-framework` 负责：

1. 通用注解、AOP、Web 横切、过滤器、拦截器和统一异常处理。
2. 基础 DTO、统一返回结构、异常模型、校验、转换和通用工具。
3. 缓存配置、事件机制、MDC/TraceId、上下文传播和并发工具。
4. DDD 基础接口、文件上传、动态方法调用和框架公共支撑能力。

本模块不承载具体业务域规则、业务流程编排、业务常量或业务协议适配。

## 实现原则

1. 不要随意复杂化任何逻辑实现。优先复用 Spring Boot、Spring Framework、JDK 和本模块既有工具；不要重复造框架原生能力。
2. 遵循单一职责原则。禁止一个类型同时包揽 Web、缓存、并发、反射、转换、事件、上下文传播等多类职责；公共工具也必须保持边界清晰。
3. 不要随意改变公开注解、DTO 字段、公共方法签名、默认行为、异常语义、序列化协议和配置键。
4. 修改既有逻辑前，先确认旧行为的成功路径、失败路径、空值、边界输入和兼容语义。修复缺陷时，必须补回归测试。
5. 只有逻辑确实被两个以上位置复用，或能明显降低重复复杂度时，才抽取新方法或新类。
6. 日志、异常消息和断言消息优先使用 ASCII 文本，避免运行环境、终端编码或日志采集链路出现乱码。

## 关键行为

1. 涉及公共 DTO、返回结构、异常模型、注解和工具 API 的改动，默认视为跨模块兼容性变更。
2. 涉及 `ThreadLocal`、MDC、TraceId、异步执行和事件分发时，必须有清理、恢复和异常传播路径。
3. 公共并发工具必须明确超时、取消、中断恢复、空集合、集合内空元素和异常聚合语义。
4. SpEL 表达式缓存 key 应保持稳定，不要把用户实参直接拼进表达式文本。
5. 配置类应保持可读、可覆盖、可观测，避免硬编码环境值。
6. 禁止提交真实密钥、令牌、生产地址或密码。

### 已知边界与取舍（2026-12-26 更新）

以下为不易从代码或手册直接看出、且容易踩坑的现状与刻意取舍；一般行为与配置以 `docs/leaf-base-framework开发手册.md` 为准。新增代码不得假设相反的行为；修复或变更落地后须同步本节，并在 `../specs/005-framework` 记录。

1. `GXMdcWrapperForkJoinPool` 的 `execute(ForkJoinTask)`、`submit(ForkJoinTask)`、`invoke(ForkJoinTask)`、`externalSubmit`、`lazySubmit` 不传播 MDC（`execute(Runnable)`、`submit(Runnable|Callable)`、`invokeAll`、`invokeAny` 已传播；前五者均为 JDK 21 基线的 ForkJoinTask 入口，为保持任务实例与返回契约不强改）；Java 21 之后版本 JDK 新增的继承入口也不传播（JDK 24/25 已验证的 `invokeAllUninterruptibly`、`schedule` / `scheduleAtFixedRate` / `scheduleWithFixedDelay`、`submitWithTimeout`，JDK 25 的 `ForkJoinPool` 还实现 `ScheduledExecutorService`；Java 21 编译基线无法覆写这些方法）；需要上下文时改用 Runnable/Callable 入口或显式包装。
2. `GXDynamicCallMethodServiceImpl#call(String, ...)` 不校验类名前缀，白名单只在 `GXParseDynamicCallParamServiceImpl` 一侧生效。
3. 事件载荷快照仅覆盖 `Map` / `Collection` / `Set` / 数组 / `Date` / `Calendar`；自定义对象按引用传递，订阅方需自行保证不可变。
4. XSS 消毒（`GXHTMLFilter`）：白名单内标签保留（属性按白名单过滤、协议做白名单校验），白名单外标签与不构成标签的 `<...>` 片段**转义保留**而非删除，文本不再丢失；JSON 明文值会被实体化，下游按字面匹配历史数据时需兼容实体形态；无法解析的 JSON 报文原样透传（不做字符串级改写），请求头仅在含 `<`/`>` 时转义；JSON 字段名不做过滤，数字会被重新渲染（`1e2`→`100`），转义非幂等。报文阈值与 `Content-Length` 行为见 `docs/leaf-base-framework开发手册.md`。
5. 敏感字段加解密失败时**原样返回入参**并输出 ERROR 日志（用于兼容历史明文数据）；`common.sensitive.data.key` 无默认值，未配置时抛 `GXBusinessException`。
6. 上传服务无实例状态：`getStoragePath()` 返回配置的存储根目录，`deleteFile` 以根目录为基准解析（子目录文件需传入 `dir/name` 形式的相对路径）。
7. `GXAuthCodeUtils` 为 Discuz authcode 风格 RC4 + MD5 对称编码：过期时间不参与签名（RC4 可延展，过期令牌可被续期），`keyC` 仅 4 位且高频签发存在密钥流复用风险；无状态令牌不得仅依赖其内嵌过期时间，需服务端存储（如 SSO 缓存 TTL）兜底；换算法或格式须版本化迁移（见 `../specs/013-sso/research.md` D-01）。
8. `GXValidateCallRemoteServiceValidator` 在 Hibernate Validator 首次校验时懒初始化并解析 `service` Bean；Bean 无法解析时在首次校验抛 `ValidationException`（cause 为固定消息 `Remote validate service is unavailable` 的 `GXBusinessException`），缺失类型仅记服务端 ERROR 日志；`isValid` 抛出的三类框架异常同样会被 HV 包装为 `ValidationException`，由 `GXExceptionHandler` 从 cause 链解包并返回原 `code/msg/data`；其他异常包装为固定消息 `Remote validate service failed`；被校验值为 `null` 时直接通过，拒绝空值需叠加 `@NotNull` 等约束。
9. 注解行为边界：`GXBusinessLogAspect` 从最具体目标方法解析注解（支持 JDK/CGLIB 代理与组合注解）；`GXApplicationStartedListener` 跳过权限码/权限名称为空白，或回退后模块编码/模块名称为空白的权限项并记录 WARN；`GXSensitiveField.decryAlgorithm()` 默认值为 `decryptAlgorithm`（与 `GXSensitiveFieldDeEncryptService` 方法名一致）；`@GXBusinessLog`/`@GXStopWatch` 日志不会自动脱敏入参或返回值。
10. `GXValidateRequestParamAspect` 仅拦截方法上的 `@GetMapping`（不区分目标类型、不覆盖其他映射注解、不校验返回值、仅默认分组）；优先复用容器 `Validator` Bean，缺失时回退默认 Bean Validation 工厂并 WARN，关闭时只关闭自建工厂；校验失败的 `data` 对同一属性路径多条消息以 `"; "` 拼接并替换 `{fieldName}`，debug 日志只记录消息模板，但响应消息仍来自约束模板（模板使用 `${validatedValue}` 时仍可能回显入参）。
11. `GXDataSourceConstant.CONDITION_FUNCTION` 仅暴露类加载时构建的只读映射，`put`/`clear` 等修改抛 `UnsupportedOperationException`，不支持运行时注册自定义操作符；`getFunction(op)` 未命中返回 `null`，`GXCommonUtils.convertTableConditionToConditionExp` 对未注册操作符抛 `GXBusinessException`。数值比较操作符（`EQ`/`NOT_EQ`/`LT`/`LE`/`GT`/`GE`）保留小数精度（不再截断小数部分），可无损表示为 `Long` 的整数值（含整数值的 `Double`/`Float`/`BigDecimal`）统一归一化为 `Long`。
12. 源码默认密钥仅用于开发/兼容：`GXTokenConstant.TOKEN_SECRET_KEY` 在 `prod` profile 未覆盖时由 SSO 启动校验拒绝，`USER_TOKEN_SECRET_KEY` 仍是 `GXCurrentRequestContextUtils.getLoginFieldFromToken` 的缺省回退；`GXCommonUtils.encryptedData`/`decryptedData` 将调用方 key 与 `GXCommonConstant.COMMON_ENCRYPT_KEY` 拼接后交给 `GXAuthCodeUtils`，`GXBusinessServiceImpl.encryptedPhoneNumber` 使用 `expiry=0`（永不过期），二者只能视为混淆而非安全加密，存量密文迁移需版本化方案。
13. `config.support` 缓存配置：`GXCachingConfigurerAutoConfiguration` 通过 `AutoConfiguration.imports` 注册，仅当容器无其他 `CachingConfigurer`（含 `@Bean` 声明）、存在框架 `GXCaffeineCacheConfig` Bean 且存在 `caffeineCacheManager` Bean 时注册 `GXCachingConfigurerSupport`（仅外部同名管理器 Bean 不会触发）；其 `LoggingCacheErrorHandler` 只记录 ERROR 并吞掉缓存 get/put/evict/clear 异常（日志含缓存名与 key）。`config.cache.GXCaffeineCacheConfig` 固定为静态模式（未注册缓存名 `getCache` 返回 `null`），默认注册 5 个缓存名（`initialCapacity=50`、`expireAfterAccess=86400s`、`maximumSize=10000`、`softValues`、`recordStats`），拒绝 `refreshAfterWrite`/`maximumWeight`，`softValues` 与 `weakValues` 互斥。
14. `config.GXFrameworkConfig`：JSON 基础定制（null 字符串/集合/数组/Map 空值序列化与未知属性忽略）不再依赖 Guava 存在，`guavaJsonMapperBuilderCustomizer` 独立按 `GuavaModule` 条件注册；`maple.framework.jackson.null_number_convertor_zero/_false` 由配置注入到 `GXValueSerializerModifier`（无参构造器仅兼容旧用法，构造时读当前环境）。`LocalValidatorFactoryBean`（Bean 名 `localValidatorFactoryBean`）仅在容器无 `jakarta.validation.Validator` Bean 时注册，应用容器中的 `ValidationConfigurationCustomizer` 与基于 `MessageSource` 的消息插值，`maple.framework.validator.fail-fast` 默认 `true`；下游自定义 `Validator` 时框架退让。
15. `config.GXCORSConfig`：`cors.allow.origins/methods/headers` 逗号分隔并去首尾空白、过滤空白段；`cors.allow.credentials=true` 且 origins 含 `*` 时启动抛 `GXCorsConfigException`；`CorsFilter` 以 `HIGHEST_PRECEDENCE + 6` 注册（TraceId 日志过滤器 +5 之后、XSS 包装过滤器 +10 之前）。`web.config.GXWebMvcConfigurer#addCorsMappings` 读取同一组 `cors.allow.*`/`cors.max.age` 配置并同样校验凭证 + `*`；实际响应头仍由 `CorsFilter` 统一处理。
16. `config.GXFilterConfig`：过滤器开关为 `@ConditionalOnProperty`（`enabled` 值大小写不敏感），默认仅 XSS 过滤器（`HIGHEST_PRECEDENCE + 10`，仅 `REQUEST`）；开启后 `RequestContextFilter` 顺序 `-105`（对齐 Boot 默认）、`ServletRequestPathFilter` 顺序 `HIGHEST_PRECEDENCE + 20`、`CommonsRequestLoggingFilter` 记录查询串与全部请求头（DEBUG，可能含敏感头）。`config.web.GXBaseWebConfig` 无条件以 `HIGHEST_PRECEDENCE + 5` 注册 `GXBaseRequestLoggingFilter`（不记录请求内容）。
17. `config.GXCommandLineRunner`：所有 `GXCommandLineRunnerService` 在独立虚拟线程中并行、无顺序保证执行；单任务异常（含 `Error`）被捕获并计入失败，全部结束后仅 WARN 不阻断启动；等待超过 10 分钟会尝试中断未完成任务并抛 `GXBusinessException`，不响应中断的任务可能继续运行。
18. `config.GXAsyncConfig`：容器只允许一个 `AsyncConfigurer`（下游自定义会冲突）；`SimpleAsyncTaskExecutor` 虚拟线程执行器无并发上限；异步异常优先委派 `GXAsyncExceptionHandler`，缺失时回退 Spring `SimpleAsyncUncaughtExceptionHandler`。
19. `web.advice.GXRequestBodyAdvice`：`capture-all-request-bodies` 默认 `false`（仅 `supports` 命中的请求体写入 `JSON_REQUEST_BODY`），开启后对所有请求体生效，由 Spring `Environment` 构造注入（无参容器装配不再依赖静态上下文初始化时机，1 参构造器仅兼容直接实例化并读静态环境）；请求体序列化失败（含循环引用 `StackOverflowError`）跳过写入不阻断请求；写入的 JSON 含敏感字段且请求结束不清理。
20. `web.advice.GXResponseBodyAdvice`：`cors.cookie.secret` 无默认值且缺失/空白时不下发 `UserData` Cookie（仅 WARN 一次）；仅 `cors.allow.credentials=true` 且 `cors.cookie.virusId` 非空时下发；`cors.cookie.duration`（默认 300 秒）只写入编码载荷过期时间，Cookie 为会话级 `Max-Age=-1`；存在自定义 `GXResponseBodyAdviceService` 时其 `buildCookies()` 完全接管 Cookie 构造（接口默认返回空列表，不回落默认实现）。
21. `web.config.GXWebMvcConfigurer`：拦截器通过容器 `ApplicationContext` 获取 Bean（不依赖 `GXApplicationContextAware`/静态单例）；未标注 `@Order`/`Ordered` 的拦截器按 Bean 名称排在已标注者之后，同一实例多 Bean 名只注册一次；拦截器不支持 include/exclude 路径配置。
22. `web.config.GXHandlerMethodArgumentResolverConfigurer`：自定义 `GXCustomerHandlerMethodArgumentResolver` 注册到 `RequestMappingHandlerAdapter` 现有解析器列表最前面（先于 Spring 内置解析器），按 `@Order`/`Ordered`/Bean 名称排序并按实例去重；无自定义 Bean 时不替换现有列表；缺少 `RequestMappingHandlerAdapter` Bean 时启动失败。
23. `web.interceptor`：`GXTraceIdInterceptor` 只写响应头（TraceId 请求属性优先，缺省取 MDC，缺失时写空串），MDC 初始化与清理由 `GXBaseRequestLoggingFilter` 负责；`GXVerifyDeployEnvironmentInterceptor` 开启后环境不一致返回 HTTP 403 与固定 ASCII 消息 `Deploy environment mismatch` 的 JSON 错误体（不再写 `Allow` 头）；未标注 `@Order` 的拦截器排在 `@Order` 拦截器之后。
24. `util` 工具边界（2026-12-26）：`GXSignatureUtils` 日志只记参与签名字段数，不输出签名原文/密钥；`key` 按原值参与签名（仅空白校验时 trim），`value` 去首尾空白，MD5 仅兼容既有协议；`GXCacheKeysUtils` 在 `cache-key.keys` 缺失/为空/含 `null` 项（或含 `null` 前缀项）时回退 `maple:default:<key>`；`GXCookieHelperUtil` 通过容器 `addCookie` 下发 HttpOnly Cookie，拒绝 `name/value/domain/path` 含 CR/LF/NUL，`clearCookieByName(response, cookieName)` 仅对未限定 domain/path 的 Cookie 生效；`GXManticoreClient` 非 2xx 响应仍原样返回响应体（既有契约，有测试断言），连接/IO 传输错误（`IORuntimeException`）按重试策略重试，重试等待前已中断或退避休眠被中断时终止重试并抛 `GXManticoreException`；`GXManticoreUtils.parseJson` 仅当 `Content-Type` 含 json 且响应体为合法 JSON 对象时解析，否则返回 `null`；`GXLoggerUtils` 四个级别统一将末尾 `Throwable` 作为异常堆栈输出；`GXValidatorUtils` 每次校验实时查找容器 `Validator` Bean（不缓存）；`util`/`cglib`/`manticore` 三个 `package-info` 仍为 `@NullUnmarked`（`@NullMarked` 迁移待专项批次）。
25. `api` 包边界（2026-12-26，`api` 及两个 DTO 子包已迁移 `@NullMarked`）：`GXBaseServeApiImpl` 反射分派仅在服务未绑定、Spring Bean 缺失或方法不存在时返回 `null`/空结果（写操作折算 0），服务方法执行失败与结果转换失败按 `GXBusinessException`/`GXBeanValidateException`/`GXConvertException` 向上抛出（不再 `warn` 后吞掉）；静态绑定按当前实例二进制类名 `Class#getName()` 存 JVM 级映射且同名校验最后一次生效，动态绑定为一次性 `ThreadLocal`，在随后一次 API 操作结束时清理（含异常路径；仅调用 `callBindTargetServeSericeClass` 不做操作会保留到该线程下一次 API 操作，传 `null` 不改变现有绑定）；`findByCondition(条件表, 排序, 类型)` 与其它查询一样允许服务表名不可得（条件别名 `null`），仅公开的 `convertTableConditionToConditionExp(String, Table)` 仍拒绝 `null` 别名；`findOneByCondition`/`findByCondition`/`paginate` 在未传 `CopyOptions` 时共用框架默认转换（`GXBaseData` 源走 CGLIB，支持枚举 `toString()` 等转换），`sourceToTarget(reqDto, targetClass)` 两参重载同样使用 `copyOptions=null` 的默认转换，`paginate` 以 `GXQueryParamReqProtocol` 显式构建内部查询参数保留 `paginateCount=true`/非空 `paramMap` 默认值、返回新 `GXPaginationResDto` 且 `copyOptions` 只作用于结果记录转换；`findFieldByCondition` 丢弃非集合返回值与 `null` 元素并对每个元素按目标类型转换（不再透传原始元素）；`findSingleFieldByCondition` 拒绝空白字段名；`GXBaseServeApi`/`GXBaseServeApiImpl` 原方法名拼写（`Serve`/`Serice`）保持兼容不改。
26. `code` 包边界（2026-12-26，`package-info` 已迁移 `@NullMarked`）：`GXDefaultResultStatusCode.SMS_SEND_FAILURE` 由误用的 HTTP 200 改为独立错误码 `0x590`（`OK`/`SMS_SEND_SUCCESS` 仍为 200 成功别名）；失败场景不得复用 200。`GXDefaultResultStatusCode`（HTTP 200/500 与 `0x500`–`0x590`、`0x600`–`0x670`、`0x1000` 段）与 `GXBusinessResultStatusCode`（`0x0`–`0x60` 实体/流程状态）中的短信、验证码、商品、订单等业务域常量属历史遗留，为兼容保留，不再新增具体业务常量，新业务码放扩展模块。`GXBusinessResultStatusCode` 的 `desc` 仅经具体枚举 `getDesc()` 暴露，不属于 `GXResultStatusCode` 接口契约，也不应作为通用错误响应码目录。`GXResultStatusCode#getExtraData()` 每次调用返回新的空 `Dict`（异常构造器以 `putAll` 复制）；`GXResultUtils` 保留 `GXDefaultResultStatusCode` 重载并新增任意 `GXResultStatusCode` 重载；`TOKEN_TIMEOUT_EXIT` 的 `EXIT` 为历史拼写保留不改。
27. `ddd` 包边界（2026-12-26，`publisher` 已迁移 `@NullMarked`，`repository` 仍为 `@NullUnmarked`）：`@GXDomainEntity` 元标注 `@Component` + `@Scope("prototype")`（补 `@Documented`），仅在组件扫描范围内注册为原型 Bean，直接 `new` 不经过容器；`GXBaseRepository` 默认方法对 `condition`/`id`/`entity`/`updateFieldList` 等入参做非空断言，但 `paginate(Integer, Integer, List, Set)` 与 `paginate(Integer, Integer, List)` 两个默认重载不校验 `condition`；带 `tableName` 参数的重载不在接口层校验；union 查询重载默认抛 `GXBusinessException`，仅 `GXMyBatisRepository` 实现；三实现边界未统一——空条件保护 MyBatis 删除方法与 `updateFieldByCondition` 空列表抛 `GXBusinessException`（后者 `null` 条件抛 `IllegalArgumentException`）、MongoDB 返回 `0`/`false`、Elasticsearch `deleteCondition` 抛 `GXBusinessException`/`updateFieldByCondition` 对 `null` 条件抛 `IllegalArgumentException` 且空列表返回 `0`/`deleteSoftCondition` 无更新字段且无 `extraData` 返回 `0`；未命中 `findOneByCondition`/`findOneById` MongoDB 返回空 `Dict`、Elasticsearch 返回 `null`、MyBatis 透传 DAO；`validateExists` 的 `ConstraintValidatorContext` 被所有实现忽略且异步路径传 `null`；`GXDomainEventPublisher` 无框架实现与自动注册，未覆写时接口默认 `publish` 抛 ASCII 消息 `Please implement publish` 的 `GXBusinessException`，接口无抽象方法不能作函数式接口；`GXBaseGateway`/`GXBasePresenter`/`GXBaseDomainObjectFactory` 为空标记 SPI 且无框架实现；`ddd/repository` 迁移 `@NullMarked` 需跨 datasource/mongodb/elasticsearch 对齐 `@Nullable`，暂缓。

## 测试要求

1. 需要完整的单元测试。涉及行为变更时，测试必须覆盖成功、失败、异常、空值、边界和回归场景。
2. 涉及线程并发、`ThreadLocal`、MDC/TraceId、缓存、事件、AOP、反射、转换、SpEL、Web advice/filter/interceptor 等关键功能点时，必须补充冒烟测试或集成测试。
3. 涉及性能关键节点时，至少要有可执行的冒烟验证，覆盖重复执行、批量输入、空输入和异常输入；无法自动化时，在交付说明中写清手工验证命令、样本规模和观察指标。
4. 依赖 Spring Boot 容器、自动配置、AOP、Web、异步或事件机制的功能，必须使用接近真实运行形态的 Spring Boot 测试。
5. 修改公共 DTO 或协议对象时，至少验证序列化、反序列化或核心字段兼容性。

## 变更检查

提交或交付前确认：

1. 是否只修改了 `leaf-base-framework` 模块；确需跨模块时，先说明原因和最小影响范围。
2. 是否影响公开注解、DTO、异常、Web advice/filter/interceptor、缓存、事件、MDC 或并发工具语义。
3. 是否引入了不必要的复杂分支、抽象层、缓存、反射或跨职责类型。
4. 是否评估了性能、线程安全、资源释放和上下文清理。
5. 是否补充并运行了与风险相匹配的单元测试、冒烟测试或集成测试。

## 推荐命令

```powershell
mvn -pl leaf-base-framework test
```
