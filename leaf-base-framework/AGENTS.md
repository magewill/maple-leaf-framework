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

### 当前实现边界（2026-12-14 更新）

以下为审查确认的现状。新增代码不得假设相反的行为；修复落地后必须同步本节，并在 `../specs/005-framework` 记录。

1. `@Async` 使用 `GXAsyncConfig#getAsyncExecutor` 返回的 `SimpleAsyncTaskExecutor`（虚拟线程），已通过 `TaskDecorator` 复用 `GXMdcThreadUtils` 传播 MDC/TraceId；**未设置并发上限**，批量提交时并发度随提交量增长，需要限流请改用 `GXMdcWrapperThreadPoolTaskExecutor` 或 `GXConcurrentToolsUtils`。
2. `GXBaseRequestLoggingFilter` 在请求进入时快照整个 MDC，请求结束时 `MDC.clear()` 后按快照恢复；请求内写入的其它 MDC 键会随请求一起清理。
3. `GXMdcWrapperForkJoinPool` 仅包装 `execute` / `submit(Runnable|Callable)` / `invokeAll`；`submit(ForkJoinTask)` 与 `invoke(ForkJoinTask)` 不传播上下文。三个 `GXMdcWrapper*` 在模块内仍无 Bean 装配点，需下游显式使用。
4. `GXDynamicCallMethodServiceImpl#call(String, ...)` 不校验类名前缀，白名单只在 `GXParseDynamicCallParamServiceImpl` 一侧生效。
5. 事件载荷快照仅覆盖 `Map` / `Collection` / `Set` / 数组 / `Date` / `Calendar`；自定义对象按引用传递，订阅方需自行保证不可变。
6. XSS 消毒（`GXHTMLFilter`）：白名单内标签保留（属性按白名单过滤、协议做白名单校验），白名单外标签与不构成标签的 `<...>` 片段**转义保留**而非删除，文本不再丢失；JSON 明文值会被实体化，下游按字面匹配历史数据时需兼容实体形态。无法解析的 JSON 报文原样透传（不做字符串级改写），请求头仅在含 `<`/`>` 时转义。
7. 敏感字段加解密失败时**原样返回入参**并输出 ERROR 日志（用于兼容历史明文数据）；`common.sensitive.data.key` 无默认值，未配置时抛 `GXBusinessException`。
8. 上传服务无实例状态：`getStoragePath()` 返回配置的存储根目录，`deleteFile` 以根目录为基准解析（子目录文件需传入 `dir/name` 形式的相对路径）。
9. 缓存：模块装配 `CaffeineCacheManager` 但**不声明** `@EnableCaching`、不提供 `KeyGenerator`；未注册的缓存名在关闭动态创建的前提下 `getCache` 返回 `null`。
10. `GXXssHttpServletRequestWrapper`：声明长度 ≤ `xss-filter.max-filtered-body-size`（默认 2MB）的 JSON 报文才整包缓存并逐值消毒，超过阈值直接透传、不缓存；`chunked`（长度未知）不受阈值保护，仅由 `max-request-size` 约束。改写后 `Content-Length` 头与 `getContentLength()` 一致（原请求无该头则仍无头）。JSON 字段名不做过滤，数字会被重新渲染（`1e2`→`100`），转义非幂等。`HTML_FILTER` 为 `ThreadLocal`，由 `GXXssFilter` 在请求结束（含异常路径）回收。
10. 限流结构为 Caffeine 缓存（`expireAfterAccess=60s`、`maximumSize=100000`），不再是无界静态 Map。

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
