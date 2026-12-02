# Phase 0 研究：leaf-base-rocketmq 审查后的技术决策

**Feature**: `006-rocketmq-module-audit` | **Date**: 2026-10-22

本文件只回答"怎么改"的关键岔路，不重复 spec 的发现描述（F-xx / E-xx 见 [spec.md](./spec.md)）。

## D-01 配置来源判定（2026-12-02 修订）

**Decision**: 保持 `@ConditionalOnMissingClass("com.alibaba.nacos.api.config.annotation.NacosConfigurationProperties")`（本地变体）与 `@ConditionalOnClass(...)`（Nacos 变体）的类路径判定，两者互斥；**不引入** `rocketmq.config-source` 开关，也不保留三态条件类。

**Rationale**: 三态方案（`AnyNestedCondition` + 显式键 + `GXRocketMQConfigSourceValidator`）实现后于提交 `68b0e08f`（还原 properties 配置）回退，相关条件类、校验器与常量类成为无引用死代码并被删除（`CR-20261202-061`）。现行判定即模块既有形态，文档与契约以它为准。

**Known consequence**: 本模块硬依赖 `leaf-base-nacos`，类路径恒含该注解类，因此 Nacos 变体恒生效、本地 `config/<profile>/rocket-mq.yml` 不装配（F-01 形态）。该后果在手册与 `contracts/config-source-contract.md` 中显式披露，不再以"文档承诺"方式掩盖。

**Superseded**: 原决策（三态：`local` / `nacos` / 未配置）、备选方案与"三态各一例"的验证口径均已失效。

**Verification**: `GXRocketMQConfigPropertiesTest` 覆盖有/无注解类两态装配，并断言写入 `rocketmq.config-source` 不改变装配结果。

## D-02 本地 yml 的占位符（2026-12-02 修订）

**Decision**: 保持 `@PropertySource(value = "classpath:/${spring.profiles.active}/rocket-mq.yml", factory = GXYamlPropertySourceFactory.class, ignoreResourceNotFound = true)` 原样，不补 `:default` 默认值。

**Rationale**: `${spring.profiles.active:default}` 方案随提交 `68b0e08f` 一并回退（`CR-20261202-061`）。现行写法在未设置 `spring.profiles.active` 时占位符不可解析；由于本地变体在默认依赖下不装配（见 D-01），该限制当前不影响常规部署，但 MUST 在手册中如实说明。

**Superseded**: 原"补默认值"决策与"未设 profile 不抛占位符异常"的验证口径失效。

**Verification**: 手册 §2.1 的描述与 `@PropertySource` 注解逐字一致；本地变体仅在 `FilteredClassLoader` 隐藏 Nacos 注解类且设置 `spring.profiles.active=default` 的测试上下文中装配成功。

## D-03 Nacos 分支的落地方式（2026-12-02 修订）

**Decision**: Nacos 变体保留 `@NacosConfigurationProperties(dataId = "rocket-mq.yml", properties = @NacosProperties(...))` 元信息与来源日志，不做启动期校验（不校验 `rocketmq.name-server` / `rocketmq.producer.group`，不 fail-fast）；配置值由 Spring `Environment` 提供，下游可用 `spring.config.import=nacos:rocket-mq.yml` 加载。

**Rationale**: 依赖树中仍无 `nacos-spring-boot`（`nacos-spring-context`）处理器，注解依旧惰性；但"模块只负责开关与校验"的收敛方案已随 `68b0e08f` 回退（`CR-20261202-061`）。模块不再承担校验职责，缺失关键属性由 RocketMQ 客户端在初始化生产者时报告。

**Superseded**: 原"`config-source=nacos` 且 `name-server` 缺失 → fail-fast"与"`producer.group` 缺失 → warn"的决策和验证口径失效。

**Verification**: 手册 §2.2 与 `contracts/config-source-contract.md` 描述与注解、构造器日志一致；装配行为由 `GXRocketMQConfigPropertiesTest` 覆盖。

## D-04 异步发送失败扩展点

**Decision**: 新增函数式接口 `GXRocketMQAsyncSendFailureHandler#onFailure(GXRocketMQAsyncSendFailureContext context)`，实现类以 `ObjectProvider` 注入；无实现时只记 error 日志。`GXRocketMQAsyncSendFailureContext` 为不可变 `record`，字段：`topic`、`tag`、`messageKey`、`msgId`（可空）、`sendStatus`（可空）、`cause`（可空）。回调内部 try-catch 包裹，业务实现抛异常只记 error，不影响生产者回调线程。

**Rationale**: FR-020 要求"可补偿但不动契约"。`ObjectProvider` 避免扩展点成为强依赖；record 保证跨线程传递的是快照（与发送路径的不可变快照风格一致）。回调线程属于生产者共享池，必须隔离业务异常，否则一个坏实现会污染其他消息的回调（宪法 V"异步执行必须可控"）。

**Alternatives considered**:

- 让业务传入 `SendCallback`：与现有"业务方无法提供回调"的文档契约冲突，且会暴露 RocketMQ 原生类型。
- `sendAsync` 返回 `CompletableFuture`：破坏性变更，需主版本。
- 发布 Spring 事件：与模块现有风格不一致（本模块无事件发布体系），且难以区分同步/异步失败。

**Impact**: 新增 1 个接口 + 1 个 record + 1 个注入点；`GXSendRocketMQServiceImpl` 构造器参数变化（Spring 注入，不影响调用方）。
**Verification**: 无实现时失败只打日志；有实现时在错误 secret 场景能收到 `sendStatus=null`、`cause` 非空的上下文。

## D-05 CDC 分层失败处置

**Decision**:

- 解析失败 / payload 为空 / op 未知：`log.warn`（含 `bizType`、失败分类、原始消息长度，不打印完整 body）+ `GXCdcDispatchStatistics` 的 `LongAdder` 计数 + 若配置了 `maple.framework.cdc.dead-letter-topic` 则转发后返回，否则直接返回。
- 监听器异常：逐个 `try-catch`，保证遍历不中断；全部执行完后若有异常，抛 `GXCdcDispatchException extends GXBusinessException`，把各监听器异常 `addSuppressed`，消息体中保留事件 `bizType`/`op`/`tsMs` 便于排障。

**Rationale**: 毒消息重试不可能成功，抛给消费方只会阻塞队列；监听器异常代表业务未成功，必须让消费方重试（至少一次），但不能因第一个监听器失败导致其余监听器永远收不到（F-08）。

**Alternatives considered**:

- 全部外抛：畸形消息无限重试，毒化队列。
- 全部吞掉：可靠性最低，等于"尽力投递"。
- 每个监听器独立线程：引入并发模型与顺序语义变化，超出审查范围。

**Impact**: `dispatcher/impl` 改动 + 新增 `exception`、统计类；`GXCdcMessageDispatcher#dispatch` 签名不变（异常从"可能抛"变为"汇总抛"，语义兼容）。
**Verification**: 毒消息 → 返回正常且计数 +1；两监听器前者抛错 → 后者仍执行，最终抛 `GXCdcDispatchException` 且 `getSuppressed()` 含原始异常。

## D-06 指标暴露方式

**Decision**: `GXCdcDispatchStatistics` 内部用 `LongAdder` 计数（成功、解析失败、未知 op、监听器失败、死信转发），并通过 `ObjectProvider<MeterRegistry>` 在存在时注册为 Counter/Gauge，不存在时仅保留本地计数与日志。

**Rationale**: `micrometer-metrics` 已由 `leaf-base-framework` 经 `actuator` 传递引入，用可选注入即可，无需新增依赖（宪法"能用现有封装替代就不引入新库"）。`LongAdder` 在高并发消费下优于 `AtomicLong`。

**Alternatives considered**:

- 直接依赖 `MeterRegistry`：不是所有下游都开 actuator，会造成启动失败。
- 引入 `spring-boot-starter-actuator`：本模块不应决定下游是否启用监控。

**Impact**: 新增 1 个统计类；`dispatcher` 构造参数增加一个可选提供者。
**Verification**: 无 `MeterRegistry` 环境下启动正常；有 `MeterRegistry` 时指标名可查（`rocketmq.cdc.dispatch.*`）。

## D-07 自动装配注册

**Decision**: 不新增 `AutoConfiguration.imports`；改为在 `GXSendRocketMQServiceImpl` / `GXCdcMessageDispatcherImpl` 缺失装配的场景不可自动感知的前提下，于模块文档与手册中明确"必须启用 `@GXEnableLeafFramework` 或扫描 `cn.maple.rocketmq`"，并在本地配置源装配日志中附带一行扫描提示。

**Rationale**: 自动装配会改变下游现有扫描语义（可能造成重复注册或提前初始化），属于宪法 II 的契约变更；本模块 4 个组件类目前依赖下游显式扫描，这是既定形态。审查阶段只要求"缺少装配可观测"（F-18），用文档 + 日志满足，成本最低。

**Alternatives considered**:

- 新增 `AutoConfiguration.imports` 注册 4 个类：需要处理与下游重复扫描的冲突，且会让 `rocketmq-spring-boot-starter` 的装配顺序变得不确定。
- 用 `@Import` 从框架配置强制引入：跨模块改动，超出"只改本模块"的约束。

**Impact**: 文档 + 日志；无代码结构性改动。
**Verification**: 未启用扫描的应用启动后无本模块 Bean，且手册已说明；启用后 4 个 Bean 齐备。

## D-08 发送路径日志与校验开销

**Decision**:

- 成功路径 5 处 `log.info` 统一降为 `log.debug`，失败路径保持 `error`；`sendAsync` 的成功回调降为 `debug`。
- 校验补齐为"不触达 Broker 的前置拒绝"：`topic` 匹配 `^[%a-zA-Z0-9_-]{1,127}$`、`tag` 长度 ≤128 且不含 `:`、`messageKey` ≤255、`body` UTF-8 字节数 ≤ `rocketmq.producer.max-message-size`（默认 4MB）。
- `GXRocketMQMessageReqDto` 的 `Object` 构造器对 `null` 直接抛 `GXBusinessException`，不再产出字面量 `"null"`；`(String, Object)` 与 `(Object)` 的歧义在 javadoc 中明确，不新增构造器（避免 API 面扩大）。

**Rationale**: FR-007 的验收口径是"成功路径 info 日志 0 条"，把日志降级比引入异步日志或采样更简单可靠；校验前置可避免无效 RTT，也让错误信息比 Broker 抛错更可读。构造器歧义属文档级修复，改重载集合会破坏既有调用方编译。

**Alternatives considered**:

- 保留 info 并改为采样输出：需要引入采样器，收益与复杂度不成比例。
- 通过 `@Valid` + Bean Validation：模块已排除 `starter-validation` 依赖，补齐依赖属于新增第三方依赖，且 DTO 是内部传输对象。
- 拆分 `GXRocketMQMessageReqDto` 构造器：破坏性变更。

**Impact**: `service/impl` 与 `dto/inner` 改动；需同步手册第 271/306 行等描述。
**Verification**: 结构指标复核（每消息往返 1 次、info 0 条）；非法 topic / 超长 tag / `null` body 均在前置校验抛出且无 Broker 交互。
