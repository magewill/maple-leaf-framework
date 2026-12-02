# 契约：配置来源（类路径判定）

**范围**：`cn.maple.rocketmq.properties.local` / `properties.nacos` 的装配语义。**兼容性**：不提供 `rocketmq.config-source` 开关，装配结果由类路径决定（2026-12-02 修订，见 `CR-20261202-061`）。

## 1. 两态矩阵

| 类路径含 `com.alibaba.nacos.api.config.annotation.NacosConfigurationProperties` | 实际装配 | 启动日志 |
| --- | --- | --- |
| 是 | 仅 `GXNacosRocketMQConfigProperties` | `RocketMQ数据源的配置使用的是NACOS配置` |
| 否 | 仅 `GXLocalRocketMQConfigProperties` | `RocketMQ config source: local.` |

**不变量**：

- 同一上下文最多一个变体生效；两个条件互斥（`@ConditionalOnClass` / `@ConditionalOnMissingClass`）。
- 不存在 `rocketmq.config-source` 键：写入任意值既不改变装配结果，也不触发启动失败。
- 本模块硬依赖 `leaf-base-nacos`，常规部署类路径恒含该注解类，因此实际恒为 Nacos 变体、本地 yml 不装配（F-01 形态）；该后果已在手册与本文档披露。

## 2. 本地源契约

- 激活条件：类路径不存在上述注解类（`@ConditionalOnMissingClass`）。
- 资源路径：`classpath:/${spring.profiles.active}/rocket-mq.yml`，工厂 `GXYamlPropertySourceFactory`；占位符无默认值，未设置 `spring.profiles.active` 时无法解析；`ignoreResourceNotFound = true` 只覆盖"路径可解析但文件不存在"。
- 绑定前缀：`rocketmq.*`，由 `rocketmq-spring-boot-starter` 的 `RocketMQProperties` 完成字段绑定；本模块的 `GX*Properties` 不新增字段（避免双绑定歧义）。
- 日志：构造器输出 `RocketMQ config source: local.`。

## 3. Nacos 源契约

- 激活条件：类路径存在上述注解类（`@ConditionalOnClass`）。
- 保留 `@NacosConfigurationProperties(dataId = "rocket-mq.yml", groupId = ...)` 元信息；本模块依赖树没有该注解的处理器，注解不构成"配置已加载"的保证。
- 配置值来源：Spring `Environment`，例如下游 `spring.config.import=nacos:rocket-mq.yml`（`NacosConfigDataLocationResolver`）或本地 `application.yml`。
- 不做启动期校验：`rocketmq.name-server` / `rocketmq.producer.group` 缺失不在本模块 fail-fast，由 RocketMQ 客户端在初始化时报告。
- 日志：构造器输出 `RocketMQ数据源的配置使用的是NACOS配置`。

## 4. 装配缺失提示

当前实现**不输出**扫描提示，只有上述来源日志一行。未启用 `@GXEnableLeafFramework` 或未扫描 `cn.maple.rocketmq` 时，本模块 Bean 不装配，需按手册"核心逻辑"与 `AGENTS.md` 处理。

## 5. 回归断言点

1. 类路径含注解类 → `GXNacosRocketMQConfigProperties` 存在、`GXLocalRocketMQConfigProperties` 不存在。
2. 类路径不含注解类（`FilteredClassLoader` 隐藏）→ `GXLocalRocketMQConfigProperties` 存在、`GXNacosRocketMQConfigProperties` 不存在、`rocketmq.test-marker=local-source` 可读。
3. 写入 `rocketmq.config-source=local` → 装配结果不变（仍为 Nacos 变体），启动不失败。
