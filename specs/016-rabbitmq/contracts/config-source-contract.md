# 契约：RabbitMQ 配置来源

**Feature**: `016-rabbitmq-module-audit` | **Date**: 2026-10-25（2026-12-02 修订：移除 `config-source` 开关与模块内启动期拉取）

配置来源由 classpath 是否存在 Nacos 注解类
（`com.alibaba.nacos.api.config.annotation.NacosConfigurationProperties`）自动决定，不提供独立配置键；
模块不注册 `EnvironmentPostProcessor`，不做启动期拉取。

## 配置键

| 键 | 默认值 | 说明 | 状态 |
| --- | --- | --- | --- |
| `spring.rabbitmq.*` | Spring Boot 默认 | 连接、监听、模板配置；由 `GXRabbitMQProperties` 绑定 | 不变 |
| `maple.framework.mq.rabbitmq.enable` | `false` | 默认监听器启停 | 不变 |
| `maple.framework.mq.rabbitmq.default-queue-name` | 见下 | 默认监听队列名（最高优先级覆盖） | 不变 |
| `maple.framework.rabbitmq.thread-pool.core-size` | `CPU` | 异步声明执行器核心线程 | 不变 |
| `maple.framework.rabbitmq.thread-pool.max-size` | `CPU×2` | 最大线程（受队列容量约束） | 不变 |
| `maple.framework.rabbitmq.thread-pool.queue-capacity` | `1000` | `<=0` 时使用同步队列 | 不变（语义文档化） |

## 来源矩阵

| classpath | 生效 Bean | 实际加载 | 启动日志 |
| --- | --- | --- | --- |
| 存在 `NacosConfigurationProperties` | `GXNacosRabbitMQProperties` | `@NacosConfigurationProperties(dataId="rabbit.yml")` 声明来源，键从 `Environment` 绑定 | `RabbitMQ数据源配置使用NACOS配置` |
| 不存在该注解类 | `GXLocalRabbitMQProperties` | `classpath:/<profile>/rabbit.yml` | `RabbitMQ数据源配置使用LOCAL配置` |

- 两个变体共享 `@ConfigurationProperties(prefix="spring.rabbitmq")`，业务代码只面向 `GXRabbitMQProperties` 基类。
- 类路径判定本身即互斥，任一时刻只有一个变体 Bean，无需 `@Primary`。
- 本地变体的 `@PropertySource` 为 `ignoreResourceNotFound = false`：`spring.profiles.active` 必填，
  且 `classpath:/<profile>/rabbit.yml` 必须存在，否则启动失败（用于快速暴露缺失配置）。

## 优先级（从高到低）

```text
命令行参数 > application.yml / application-*.yml > classpath:/<profile>/rabbit.yml
```

- 本地 `@PropertySource` 遵循 Spring 规则（后加载覆盖先加载），只声明一个 `classpath:` 资源。
- Nacos 侧的加载时机与优先级由应用自身的配置中心接入（如 `spring.config.import`）决定，模块不干预。

## Nacos 侧边界

| 项 | 值 |
| --- | --- |
| 来源声明 | `@NacosConfigurationProperties(dataId = "rabbit.yml")` |
| 模块内拉取 | **无**；不注册 `EnvironmentPostProcessor`，启动期零网络调用 |
| 生效前提 | 应用已完成 Nacos 配置导入，或存在可用的注解处理器 |
| 失败语义 | 模块不感知；配置缺失时按 `GXRabbitMQProperties` 默认值运行 |

## 不得出现

- 日志或异常中出现 `password`、`secret`、完整地址列表。
- 新增"选择配置来源"的配置键；来源只由 classpath 判定。
- 两套 Properties 变体同时装配（类路径条件互斥，测试断言另一变体 Bean 不存在）。
- 自研启动期配置拉取逻辑（重复标准配置导入链路）。

## Metadata

`src/main/resources/META-INF/additional-spring-configuration-metadata.json` 登记 `confirm-timeout`、
`management.*`、三个 `thread-pool.*`、`maple.framework.mq.rabbitmq.*`，以及 `spring.rabbitmq.addresses` /
`spring.rabbitmq.virtual-host`；不登记来源开关。

## 验证要点

| 场景 | 断言 |
| --- | --- |
| 常规 classpath（含 Nacos 注解类） | `GXNacosRabbitMQProperties` 存在，`GXLocalRabbitMQProperties` 不存在 |
| 过滤掉 Nacos 注解类（`FilteredClassLoader`） | 反之；`classpath:/dev/rabbit.yml` 的键进入 Environment |
| 两个变体 | 任意 classpath 下仅一个 Bean 存在，且绑定前缀均为 `spring.rabbitmq` |
| 模块资源 | `META-INF/spring.factories` 不存在，无启动期后处理器注册 |
