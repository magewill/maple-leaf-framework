# leaf-base-seata 开发手册

## 1. 引言

`leaf-base-seata` 模块是 `maple-leaf-framework` 框架中用于集成 Seata 分布式事务解决方案的核心模块。它旨在为开发者提供一种简便的方式，在微服务架构下实现高效、可靠的分布式事务管理，并特别增强了对动态数据源的支持。

### 1.1 功能概览

- **无缝集成 Seata**：自动配置 Seata 客户端，简化与 Seata Server 的交互。
- **集成动态数据源**：通过 `GXSeataDynamicDataSourceConfig` 实现 Seata 与框架内动态数据源 (`cn.maple.core.datasource.config.GXDynamicDataSource`) 的无缝整合，允许在分布式事务环境中使用多数据源。
- **支持多种事务模式**：根据业务需求选择 AT、TCC、Saga 或 XA 事务模式（具体支持情况依赖于 Seata 版本和配置）。
- **灵活的配置加载**：支持从本地 `seata.yml` 文件或 Nacos 配置中心加载 Seata 相关配置。
- **与 Spring Cloud 整合**：良好支持 Spring Cloud Alibaba 生态，易于在微服务环境中使用。
- **集成 MyBatis-Plus**：优化了与 MyBatis-Plus 的集成，确保在 Seata 代理数据源的情况下，MyBatis-Plus 的各项功能（如分页插件、自动填充）依然可用。

### 1.2 依赖关系

本模块依赖于以下组件：

- leaf-base-datasource：提供动态数据源支持
- seata-spring-boot-starter：提供 Seata 分布式事务支持

## 2. 配置说明

### 2.1 Maven 依赖

在项目中使用 leaf-base-seata 模块，需要添加以下依赖：

```xml
<dependency>
    <groupId>cn.maple.framework</groupId>
    <artifactId>leaf-base-seata</artifactId>
    <version>${maple.leaf.framework.version}</version>
</dependency>
```

### 2.2 Seata 配置文件

模块通过 `GXLocalSeataProperties` 和 `GXNacosSeataProperties` 提供两种配置入口，按类路径条件互斥装配：

- `GXLocalSeataProperties`：`@ConditionalOnMissingClass("com.alibaba.cloud.nacos.NacosConfigManager")`，加载 `classpath:/${spring.profiles.active}/seata.yml`。
- `GXNacosSeataProperties`：`@ConditionalOnClass(NacosConfigManager, NacosConfigurationProperties)`，配置值由 Spring `Environment` 提供（推荐 `spring.config.import=nacos:seata.yml`）。

`leaf-base-seata` 通过依赖链始终包含 Nacos 类，因此常规部署只有 Nacos 入口生效，local 入口仅在使用方排除 Nacos 类的定制类路径下可达。

> **Seata 2.7.0 启动前置**：`seata-spring-boot-starter` 的 `SeataPropertiesLoader` 在 Spring 容器创建前执行，必须能解析到 `config.type` 与 `config.file.name`。仅提供本模块的 `<profile>/seata.yml`（通过 `@PropertySource` 加载）不足以保证这一阶段成功。请在 classpath 提供最小 `registry.conf` 与 `file.conf`（示例见 `leaf-base-datasource/src/test/resources/`），或在 `application.yml` / 系统属性中显式配置 `seata.config.type=file` 与 `seata.config.file.name=file.conf`。否则启动阶段会看到 `NotSupportYetException: config type can not be null` 或 `IllegalArgumentException: name can't be null`。

#### 2.2.1 本地配置文件加载 (通过 `GXLocalSeataProperties`)

当类路径不存在 `com.alibaba.cloud.nacos.NacosConfigManager` 时，会通过 `GXLocalSeataProperties` 从类路径加载 `seata.yml`。

- **文件路径**: `classpath:/${spring.profiles.active}/seata.yml`
  - `${spring.profiles.active}` 指的是当前 Spring Boot 激活的配置文件环境，例如 `dev`, `test`, `prod`。
  - 你需要在 `src/main/resources` 目录下创建对应环境的子目录，并将 `seata.yml` 放入其中。
- **加载工厂**: `cn.maple.core.framework.factory.GXYamlPropertySourceFactory` 用于解析 YAML 文件。

**本地 `seata.yml` 示例内容：**

```yaml
seata:
  enabled: true
  # Seata 应用编号，建议结合应用名和环境
  application-id: ${spring.application.name}-${spring.profiles.active}
  # Seata 事务服务组，需要与 Seata Server 端配置一致，建议结合应用名和环境
  tx-service-group: ${spring.application.name}-${spring.profiles.active}-group
  # 禁用 Seata 默认的自动数据源代理，物理数据源由框架 GXDynamicDataSourceConfig 统一包装
  enable-auto-data-source-proxy: false
  # Seata 服务端配置
  service:
    # 虚拟事务组到物理 Seata Server 集群的映射
    # Key (vgroup) 通常与 tx-service-group 一致或按约定规则映射
    vgroup-mapping:
      ${seata.tx-service-group}: default # "default" 是Seata Server集群名
    # Seata Server 集群列表
    grouplist:
      default: ${SEATA_ADDR:127.0.0.1:8091} # Seata Server 地址，可通过环境变量 SEATA_ADDR 覆盖
  # 访问 Seata Server 的 accessKey 和 secretKey (如果Seata Server开启了鉴权)
  access-key: ${SEATA_ACCESS_KEY:}
  secret-key: ${SEATA_SECRET_KEY:}
  # 客户端配置 (更多详细配置请参考Seata官方文档)
  client:
    rm:
      # 分支事务异步提交的缓冲队列大小
      async-commit-buffer-limit: 10000
      # 分支事务注册/提交/回滚失败时的重试次数
      report-retry-count: 5
      # 是否检查表元数据，生产环境建议关闭以提升性能
      table-meta-check-enable: false
      # 分支事务成功后是否上报TC
      report-success-enable: true
    tm:
      # 全局事务提交失败时的重试次数
      commit-retry-count: 5
      # 全局事务回滚失败时的重试次数
      rollback-retry-count: 5
    undo:
      # 是否进行数据校验
      data-validation: true
      # undo log 序列化方式，可选: jackson, fastjson, protobuf 等
      log-serialization: jackson
      # undo_log 表名
      log-table: undo_log
  # 传输层配置
  transport:
    # 网络通信协议类型，可选: TCP, UNIX_DOMAIN_SOCKET
    type: TCP
    # 服务端网络IO模型，可选: NIO, NATIVE (epoll for Linux)
    server: NIO
    # 是否开启心跳检测
    heartbeat: true
    # 序列化方式，需要与Seata Server端一致
    serialization: seata
    # 压缩方式，可选: none, gzip, zip, bzip2, lz4
    compressor: none
    # 是否批量发送客户端请求
    enable-client-batch-send-request: true
```


```yaml
# Seata 配置项
seata:
  # Seata 应用编号，默认为 ${spring.application.name}
  application-id: ${spring.application.name}-${spring.profiles.active}
  # Seata 事务组编号，用于 TC 集群名
  tx-service-group: ${spring.application.name}-${spring.profiles.active}-group
  # 禁用自动数据源代理，由框架统一管理
  enable-auto-data-source-proxy: false
  # 服务配置项
  service:
    # 虚拟组和分组的映射
    vgroup-mapping:
      # 格式是 tx-service-group: xxxx  xxxx一般为default
      ${seata.tx-service-group}: default
    # 分组和 Seata 服务的映射
    grouplist:
      default: ${SEATA_ADDR:127.0.0.1:8091}
  access-key: ${SEATA_ACCESS_KEY:}
```

#### 2.2.2 Nacos 配置中心加载 (通过 `GXNacosSeataProperties`)

当类路径存在 `com.alibaba.cloud.nacos.NacosConfigManager` 与 `NacosConfigurationProperties` 时，`GXNacosSeataProperties` 装配，`GXLocalSeataProperties` 不装配，保证两条入口二选一。

- **配置值来源**：Seata 配置值最终由 Spring `Environment` 提供。推荐使用 Spring Cloud Alibaba 的 Config Data 导入：
  ```yaml
  spring:
    config:
      import: nacos:seata.yml?group=DEFAULT_GROUP&refreshEnabled=false
  ```
  导入后，`seata.yml` 中的 `seata.*` 会进入 `Environment`，Seata 客户端与 `GXSeataDynamicDataSourceConfig` 均可读取。
- **注解契约**：`GXNacosSeataProperties` 上的 `@NacosConfigurationProperties(dataId = "seata.yml", autoRefreshed = true)` 保留 `dataId`、`groupId`、`serverAddr`、`namespace`、`username`、`password` 等契约。本项目当前依赖组合未引入 `nacos-spring-context`，实际拉取与刷新由上述 `spring.config.import` 的 Config Data 机制完成；若下游自行引入 `nacos-spring-context`，注解入口同样可用。
- **Nacos 连接信息**：`groupId` 占位符依次取 `spring.cloud.nacos.config.group`、`nacos.config.group`，均未配置时为空串；`serverAddr`、`namespace` 取 `spring.cloud.nacos.config.*` 或 `nacos.config.*`；`username`、`password` 取 `spring.cloud.nacos.username` / `spring.cloud.nacos.password` 或 `nacos.config.username` / `nacos.config.password`。凭据只应通过环境变量或本地未跟踪文件提供。当前依赖组合下实际由 `spring.config.import` 的 `group` 参数控制（未指定时 Nacos ConfigData 默认使用 `DEFAULT_GROUP`）。

**Nacos 中的 `seata.yml` 文件内容示例与本地配置章节中的示例相同。**

### 2.3 配置源集成验证

模块提供两个测试：

- `GXSeataPropertiesSpringBootTest`：验证类路径互斥装配、默认 Nacos、profile/资源缺失；local 变体通过隐藏 Nacos 注解类模拟本地类路径。
- `GXSeataNacosConfigSourceSpringBootTest`：连接真实 Nacos，验证 `spring.config.import=nacos:seata.yml` 的值进入 `Environment`，且本地入口不装配；缺少 `NACOS_PASSWORD` / `NACOS_NAMESPACE` 时自动跳过。

执行方式（Nacos 凭据只从环境变量读取）：

```bash
NACOS_PASSWORD=<password> \
NACOS_NAMESPACE=<namespace> \
mvn -pl leaf-base-seata test -Dtest=GXSeataNacosConfigSourceSpringBootTest
```

可选环境变量：`NACOS_SERVER_ADDR`（默认 `127.0.0.1:8848`）、`NACOS_USERNAME`（默认 `nacos`）、`NACOS_GROUP`（默认 `DEFAULT_GROUP`）。目标命名空间需预先存在 `seata.yml`，内容至少包含 `seata.it-marker: nacos-source` 与 `seata.application-id: maple-leaf-nacos-it`，否则 Nacos 用例会因配置缺失失败。

### 2.4 严格模式与可观测性

| 开关 | 默认 | 行为 |
| --- | --- | --- |
| `maple.framework.enable.seata-strict` | `false` | `true` 时：启动期发现任一物理数据源未被 Seata 代理则启动失败；`false` 时：输出 WARN 并继续启动 |

启动日志（全部 ASCII，前缀 `[Seata]`）：

- 全部已代理：`[Seata] enabled=true, config-source=local|nacos, datasources=[...], proxied=[...]`
- 存在未代理：`[Seata] datasource '<name>' is NOT wrapped by Seata; branches on it will not join global transactions`
- 无动态数据源 bean：`[Seata] GXDynamicDataSource is absent, skip MyBatis-Plus datasource customization`
- 手工同时注册两个入口（正常类路径不会出现）：额外 WARN，并按 `nacos` 记录 `config-source=nacos`

注意：仅引入 `leaf-base-datasource`、类路径没有 Seata 时属正常形态，数据源侧只记录 DEBUG，不会产生告警。

## 3. 核心组件

本章节将详细介绍 `leaf-base-seata` 模块中的核心组件及其作用。

### 3.1 GXSeataDynamicDataSourceConfig

`cn.maple.seata.config.GXSeataDynamicDataSourceConfig` 是本模块的核心配置类，主要负责整合 Seata 分布式事务与框架的动态数据源功能。其主要职责和特性包括：

- **条件化加载**：通过 `@ConditionalOnClass(value = {DruidDataSource.class, GXDynamicDataSourceConfig.class}, name = "org.apache.seata.rm.datasource.SeataDataSourceProxy")` 注解，确保只有在项目中同时存在 Druid 数据源、框架动态数据源配置以及 **Seata 2.6.0 起新命名空间（当前基线 2.7.0）**的代理接口时才生效。禁止回退到已弃用的 `io.seata.*` 兼容类。
- **MyBatis-Plus 集成**：注册一个 `SqlSessionFactoryBeanCustomizer`，把 `GXDynamicDataSource` 注入 MyBatis-Plus 的 `SqlSessionFactory` 构建流程。数据源通过 `ObjectProvider` 惰性解析：容器中没有 `GXDynamicDataSource` 时只输出 WARN 并跳过注入，不会导致启动失败。
- **启动期代理校验**：注册 `SmartInitializingSingleton`，在全部单例创建后遍历 `GXDynamicDataSource#getResolvedDataSources()`，逐个判断目标数据源是否实现了 `SeataDataSourceProxy`：
    - 全部已代理：输出单条 INFO `[Seata] enabled=true, config-source=..., datasources=[...], proxied=[...]`；
    - 存在未代理：逐个输出 WARN（含数据源名称），启动继续；
    - 严格模式下：抛 `GXBusinessException`，启动失败。
- **不重复代理**：物理数据源由 `GXDynamicDataSourceConfig` 在创建时包装，本类**不会**再对路由数据源包装 `DataSourceProxy`。

### 3.2 Seata 属性配置类

为了灵活加载 Seata 的配置参数，模块提供了两个属性配置类：

- **`cn.maple.seata.properties.GXLocalSeataProperties`**：
    - 通过 `@ConditionalOnMissingClass("com.alibaba.cloud.nacos.NacosConfigManager")` 注解，当项目中**未接入 Spring Cloud Alibaba Nacos 配置中心**时此类生效。
    - 使用 `@PropertySource(value = "classpath:/${spring.profiles.active}/seata.yml", factory = GXYamlPropertySourceFactory.class, ignoreResourceNotFound = false)` 从类路径下当前激活环境对应的 `seata.yml` 文件加载配置。
    - **路径约定**：文件必须位于类路径的 `<profile>/seata.yml`（通常放在 `src/main/resources/<profile>/seata.yml`）。仓库根目录的 `config/<profile>/seata.yml` 只有在被加入类路径（例如通过 `spring.config.additional-location` 或构建时打包）时才会生效。
    - **与 Seata 启动前置的关系**：该 `@PropertySource` 在容器刷新阶段才被解析，晚于 `SeataPropertiesLoader` 的早期初始化；因此仍需按 2.2 节的“启动前置”提供 `registry.conf` / `file.conf` 或显式配置 `seata.config.type` 与 `seata.config.file.name`。
    - **失败语义**：`spring.profiles.active` 未设置，或该 profile 下文件缺失时，启动直接失败，错误信息包含未解析占位符或缺失的资源路径。这是刻意保留的显式保护，不会自动跳过 Seata。
    - 这是一个标记类，实际的 Seata 配置属性由 Seata 自身的 `@ConfigurationProperties` 机制处理。

- **`cn.maple.seata.properties.GXNacosSeataProperties`**：
    - 通过 `@ConditionalOnClass(name = {"com.alibaba.cloud.nacos.NacosConfigManager", "com.alibaba.nacos.api.config.annotation.NacosConfigurationProperties"})` 注解，当项目已接入 Spring Cloud Alibaba Nacos 配置中心时此类生效；此时本地入口不装配。
    - 配置值最终由 Spring `Environment` 提供（推荐 `spring.config.import=nacos:seata.yml`）；类上的 `@NacosConfigurationProperties` 保留连接契约：
        - `dataId`: 默认为 `seata.yml`。
        - `groupId`: 默认为 `${spring.cloud.nacos.config.group:${nacos.config.group:}}`。
        - `serverAddr`, `namespace`, `username`, `password` 等 Nacos 连接信息会从 Spring Cloud Nacos Config 或标准 Nacos 客户端配置中获取。
        - `autoRefreshed`: 设置为 `true`，供下游引入 `nacos-spring-context` 时生效。
    - 当前依赖组合未引入 `nacos-spring-context`，实际拉取与刷新由上述 Config Data 机制完成；若下游自行引入，注解入口同样可用。

这两个类的设计使得 Seata 的配置可以根据项目的部署环境（是否使用 Nacos）自动切换加载方式。

### 3.3 Seata 核心组件（由 Seata 自身提供和管理）

`leaf-base-seata` 模块主要关注于 Seata 与框架其他部分的整合，Seata 自身的核心组件如 `GlobalTransactionScanner`、`DataSourceProxy` 等由 Seata Starter 自动配置和管理。

- **`DataSourceProxy`**：由 `GXDynamicDataSourceConfig` 在创建每个**物理数据源**时包装成 `org.apache.seata.rm.datasource.DataSourceProxy`（新命名空间），从而让 SQL 进入 Seata 的 AT 管理。注意两点：①代理构造器会立即获取连接并校验 `undo_log` 表，业务库缺少回滚日志表时启动即失败；②路由数据源 `GXDynamicDataSource` 本身不会被包装，每个物理数据源最多一层代理。
- **`GlobalTransactionScanner`**：用于扫描带有 `@GlobalTransactional`（全局事务发起者）和 `@Transactional`（分支事务参与者，在 Seata 环境下通常与 `@GlobalTransactional` 配合使用，或用于本地事务）注解的方法，并为这些方法创建事务代理，从而启动或加入全局事务。

## 4. 使用指南

### 4.1 启用分布式事务 (AT 模式示例)

在正确配置了 Seata 客户端并确保 Seata Server 可用之后，可以通过 `@GlobalTransactional` 注解来启用分布式事务。

```java
package com.example.service;

import lombok.extern.slf4j.Slf4j;
import org.apache.seata.core.context.RootContext;
import org.apache.seata.spring.annotation.GlobalTransactional;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Autowired;
// 假设存在 OrderMapper, InventoryServiceFeignClient, AccountServiceFeignClient
// OrderMapper: 操作本地订单数据库的MyBatis Mapper接口
// InventoryServiceFeignClient: 调用远程库存服务的Feign客户端
// AccountServiceFeignClient: 调用远程账户服务的Feign客户端

@Slf4j
@Service
public class OrderService {

    @Autowired
    private OrderMapper orderMapper;

    @Autowired
    private InventoryServiceFeignClient inventoryService;

    @Autowired
    private AccountServiceFeignClient accountService;

    /**
     * 创建订单的业务方法，作为全局事务的发起方。
     *
     * @param orderRequest 包含订单信息的请求对象
     * @GlobalTransactional 参数说明:
     *   - name: 全局事务的名称，建议具有业务含义且唯一，便于追踪和监控。
     *           默认为该方法的方法签名。
     *   - timeoutMills: 全局事务的超时时间（毫秒）。如果事务在此时间内未完成，
     *                   Seata会尝试回滚。默认60000ms (1分钟)。
     *   - rollbackFor: 指定哪些类型的异常会触发事务回滚。默认为 RuntimeException 和 Error。
     *   - noRollbackFor: 指定哪些类型的异常不会触发事务回滚。
     *   - propagation: 事务传播行为（Seata的GlobalTransactional主要关注发起新事务，
     *                  对于参与者，通常由RPC框架的Seata拦截器处理）。
     */
    @GlobalTransactional(name = "create-order-tx", timeoutMills = 300000)
    public void createOrder(OrderRequest orderRequest) {
        log.info("[create-order-tx] start, xid={}", RootContext.getXID());

        // 1. 本地数据库操作：创建订单记录 (分支事务1)
        Order newOrder = new Order();
        // ... 从 orderRequest 填充 newOrder 的属性 ...
        orderMapper.insert(newOrder); // 由 GXDynamicDataSourceConfig 包装的物理数据源代理拦截
        log.info("[create-order-tx] order inserted, id={}", newOrder.getId());

        // 2. 远程RPC调用：扣减库存 (分支事务2)
        // 假设 InventoryService 的对应方法也正确处理了Seata事务上下文（通常由Feign/Dubbo的Seata拦截器完成）
        inventoryService.decreaseStock(orderRequest.getProductId(), orderRequest.getQuantity());
        log.info("[create-order-tx] stock decreased, productId={}, quantity={}",
                orderRequest.getProductId(), orderRequest.getQuantity());

        // 3. 远程RPC调用：扣减账户余额 (分支事务3)
        accountService.debit(orderRequest.getUserId(), orderRequest.getAmount());
        log.info("[create-order-tx] account debited, userId={}, amount={}",
                orderRequest.getUserId(), orderRequest.getAmount());

        // 模拟业务异常，测试回滚
        // if (orderRequest.getAmount() > 1000) {
        //     throw new RuntimeException("订单金额过大，触发回滚测试!");
        // }

        log.info("[create-order-tx] completed");
    }
}
```

**关键点**：
- **`@GlobalTransactional`**: 标记事务发起点。
- **本地事务**: `orderMapper.insert(newOrder)` 会经 `GXDynamicDataSource` 路由到由 `GXDynamicDataSourceConfig` 包装的 Seata `DataSourceProxy` 执行，自动成为一个分支事务。
- **远程事务**: 对 `inventoryService` 和 `accountService` 的调用，如果这些远程服务也集成了 Seata 客户端，并且其 RPC 框架（如 Feign、Dubbo）配置了 Seata 拦截器，则事务上下文会通过 RPC 调用传递，远程服务中的数据库操作也会作为分支事务加入到当前全局事务中。
- **回滚**: 如果任何一个分支事务失败，或者 `createOrder` 方法自身抛出需要回滚的异常，Seata TC（Transaction Coordinator）会通知所有 RM（Resource Manager）回滚各自的分支事务。

### 4.2 动态数据源与 Seata 结合使用

`leaf-base-seata` 模块的核心优势之一就是无缝整合了 Seata 与框架的动态数据源能力。这意味着在 `@GlobalTransactional` 方法内部及其调用链中，你仍然可以使用 `@GXDataSource` 来切换数据源，所有操作都会被纳入当前的 Seata 全局事务。

```java
package com.example.service;

import cn.maple.core.datasource.annotation.GXDataSource;
import lombok.extern.slf4j.Slf4j;
import org.apache.seata.core.context.RootContext;
import org.apache.seata.spring.annotation.GlobalTransactional;
import org.springframework.stereotype.Service;
import org.springframework.beans.factory.annotation.Autowired;
// 假设有 MasterDbMapper 和 SlaveDbMapper

@Slf4j
@Service
public class MultiDataSourceService {

    @Autowired
    private MasterDbMapper masterMapper;

    @Autowired
    private SlaveDbMapper slaveMapper;

    @GlobalTransactional(name = "multi-ds-operation-tx")
    public void processWithMultipleDataSources(BusinessObject data) {
        log.info("[multi-ds-operation-tx] start, xid={}", RootContext.getXID());

        // 1. 在主数据源 (master) 上执行写操作
        performWriteOnMaster(data);

        // 2. 切换到从数据源 (slave) 执行读操作 (或写操作，如果slave也配置了undo_log)
        // 注意：如果slave只读，通常不建议将其纳入写事务，但技术上可行
        performOperationOnSlave(data.getId());

        // 3. 再次切换回主数据源 (master) 执行更新操作
        updateDataOnMaster(data);

        log.info("[multi-ds-operation-tx] completed");
    }

    @GXDataSource("master") // 切换到名为 "master" 的数据源 (此数据源也应被Seata代理)
    public void performWriteOnMaster(BusinessObject data) {
        // masterMapper.insert(data); ...
        log.info("[multi-ds-operation-tx] write on master, id={}", data.getId());
    }

    @GXDataSource("slave")  // 切换到名为 "slave" 的数据源 (此数据源也应被Seata代理)
    public void performOperationOnSlave(String id) {
        // slaveMapper.selectById(id); ... 或 slaveMapper.updateSomething(id); ...
        log.info("[multi-ds-operation-tx] operate on slave, id={}", id);
    }

    @GXDataSource("master") // 再次确保操作在 master 数据源
    public void updateDataOnMaster(BusinessObject data) {
        // masterMapper.update(data); ...
        log.info("[multi-ds-operation-tx] update on master, id={}", data.getId());
    }
}
```

**重要提示**:
- **`undo_log` 表**: 所有参与 Seata AT 模式分布式事务且有数据修改操作的数据库（无论是主库、从库或其他业务库），都**必须**创建 `undo_log` 表。Seata RM 依赖此表记录 SQL 执行前后的数据镜像，用于事务回滚。
- **数据源代理**: 每个物理数据源由 `GXDynamicDataSourceConfig` 在创建时包装为 Seata `DataSourceProxy`，`GXSeataDynamicDataSourceConfig` 负责启动期校验并注入 MyBatis-Plus；因此通过 `@GXDataSource` 切换的每个目标数据源都能被 Seata 事务管理器识别和控制。
- **MyBatis-Plus 功能兼容**: `GXSeataDynamicDataSourceConfig` 通过 `SqlSessionFactoryBeanCustomizer` 确保 MyBatis-Plus 使用 `GXDynamicDataSource`；分页、租户、防全表更新拦截器与自动填充由 `GXMyBatisPlusConfig` 配置，在 Seata 环境下继续生效。

## 5. 注意事项

1.  **`undo_log` 表的重要性**: 对于 AT 模式，所有参与分布式事务且涉及数据修改的数据库实例中，都**必须**创建 `undo_log` 表。这是 Seata 实现事务回滚的基础。请参考 Seata 官方文档获取 `undo_log` 表的创建脚本。
2.  **数据源代理**: 每个物理数据源由 `GXDynamicDataSourceConfig` 在创建时包装为 Seata `DataSourceProxy`，`GXSeataDynamicDataSourceConfig` 负责启动期校验；因此务必在 Seata 配置文件 (`seata.yml`) 中设置 `seata.enable-auto-data-source-proxy=false`，避免应用内其它 `DataSource` bean 出现自动代理与手工代理并存的混合状态。
3.  **Seata Server 连接**: 确保应用程序能够正确连接到 Seata Server。检查 `seata.yml` 中的 `service.vgroup-mapping` 和 `service.grouplist` 配置是否正确，以及网络是否通畅。
4.  **事务传播**: `@GlobalTransactional` 注解通常用于事务的发起方。参与方（如被 RPC 调用的服务）通常不需要此注解，其事务参与由 RPC 框架的 Seata 拦截器自动处理。确保远程调用的服务也正确集成了 Seata 客户端。
5.  **性能考量**: 分布式事务（尤其是 AT 模式）会引入额外的网络开销和锁竞争，可能对系统性能产生影响。请仔细评估业务场景对数据一致性的要求，并在必要时进行性能测试和优化。对于读多写少的场景，可以考虑其他柔性事务方案。
6.  **长事务**: 避免在 `@GlobalTransactional` 方法中执行耗时过长的操作，这可能导致事务超时或长时间占用数据库锁。Seata 的 `timeoutMills` 参数可以设置全局事务的超时时间。
7.  **异常处理**: `@GlobalTransactional` 的 `rollbackFor` 和 `noRollbackFor` 属性用于控制哪些异常会触发回滚。默认情况下，`RuntimeException` 和 `Error` 会触发回滚。请根据业务需求仔细配置。
8.  **幂等性设计**: 参与分布式事务的服务接口，尤其是 RM 侧，应考虑幂等性设计，以防止因网络重试等原因导致操作被重复执行。
9.  **Seata 版本兼容性**: 确保 `leaf-base-seata` 模块依赖的 Seata 客户端版本与您部署的 Seata Server 版本兼容。
10. **MyBatis-Plus 与 Seata**: 本模块已处理 MyBatis-Plus 与 Seata 的集成，包括 `SqlSessionFactory` 的配置。通常情况下，MyBatis-Plus 的功能（如分页、自动填充）在 Seata 环境下可以正常工作。

## 6. 常见问题

### 6.1 Seata Server 连接失败或事务注册失败

**问题描述**：
- 应用启动时日志显示无法连接到 Seata TC (Transaction Coordinator)。
- 调用 `@GlobalTransactional` 方法时报错，提示注册全局事务或分支事务失败。

**可能原因与解决方案**：
- **Seata Server 未启动或不可达**: 
    - 确认 Seata Server 进程是否正在运行。
    - 检查应用配置文件 (`seata.yml`) 中的 `seata.service.vgroup-mapping.${seata.tx-service-group}` 和 `seata.service.grouplist.default` (或对应的集群名) 配置的 Seata Server 地址和端口是否正确，并且应用服务器可以访问该地址和端口（检查防火墙、网络策略）。
- **事务组配置不匹配**: 
    - 确保 `seata.tx-service-group` 的值与 Seata Server 端配置的事务组名称一致。`vgroup-mapping` 中的 key 通常就是 `tx-service-group` 的值。
- **Nacos/Consul 等注册配置中心问题** (如果 Seata Server 使用注册中心):
    - 检查 Seata Server 是否已成功注册到配置的注册中心。
    - 检查客户端应用是否能从注册中心正确拉取到 Seata Server 的地址信息。
- **客户端配置错误**: 
    - 仔细核对 `seata.yml` 中的各项配置，特别是 `application-id` 和 `tx-service-group`。
- **网络问题**: 
    - 使用 `ping` 或 `telnet` 等工具测试应用服务器到 Seata Server 的网络连通性。

### 6.2 `@GlobalTransactional` 注解未生效，分布式事务未开启

**问题描述**：
- 调用了标记 `@GlobalTransactional` 的方法，但实际上没有发起全局事务（例如，通过 `RootContext.getXID()` 获取不到 XID，或者某个分支事务失败后没有发生回滚）。

**可能原因与解决方案**：
- **Spring AOP代理问题**: 
    - `@GlobalTransactional` 依赖 Spring AOP 实现。确保该注解标记的方法是通过 Spring 代理对象调用的。最常见的问题是**类内部方法调用**，例如 `this.methodWithAnnotation()`，这种调用不会经过代理，导致注解失效。需要通过注入的 Bean 实例来调用。
    - 确保 `@GlobalTransactional` 标记的方法是 `public` 的。
    - 检查是否有其他 AOP 配置与 Seata 的 AOP 拦截器冲突。
- **Seata 自动配置未生效**: 
    - 确认 `leaf-base-seata` 依赖已正确添加到项目中。
    - 检查 Spring Boot 是否正确加载了 Seata 的自动配置类（如 `SeataAutoConfiguration`）以及本模块的 `GXSeataDynamicDataSourceConfig`。查看启动日志中是否有 `[Seata] enabled=true, ...` 输出。
    - 确保 `seata.enabled=true` (虽然默认为 true)。
- **数据源未被 Seata 代理**: 
    - 虽然 `GXDynamicDataSourceConfig` 会为框架管理的每个物理数据源包装 `DataSourceProxy`，但如果存在自定义的、未被框架管理的数据源 Bean，它们可能没有被 Seata 代理（启动期校验会输出 WARN，严格模式下会启动失败）。所有参与分布式事务的数据源都必须是 `DataSourceProxy` 的实例。
    - 确认 `seata.enable-auto-data-source-proxy=false` 已配置，避免 Seata 自身的自动代理与本模块的代理机制冲突。
- **RPC 调用未传递事务上下文**: 
    - 如果问题出在远程调用未加入全局事务，检查 RPC 框架 (如 Feign, Dubbo) 是否正确集成了 Seata 拦截器，并且这些拦截器已启用，能够传递 `XID`。
- **`GlobalTransactionScanner` 未正确初始化**: 
    - `GlobalTransactionScanner` 负责扫描 `@GlobalTransactional` 注解并创建代理。检查其是否被正确初始化，`application-id` 和 `tx-service-group` 是否正确传递给它。

### 6.3 `undo_log` 表相关错误

**问题描述**：
- 事务回滚时报错，提示找不到 `undo_log` 表，或 `undo_log` 表操作失败。
- 分支事务提交时，插入 `undo_log` 失败。

**可能原因与解决方案**：
- **`undo_log` 表未创建**: 
    - 在所有参与 AT 模式事务且有数据修改的数据库实例中，都必须创建 `undo_log` 表。请使用 Seata 官方提供的对应数据库类型的 DDL 脚本创建该表。
- **`undo_log` 表名配置错误**: 
    - Seata 客户端默认的 `undo_log` 表名是 `undo_log`。如果你的表名不同，需要在 `seata.yml` 中通过 `client.undo.log-table` 配置指定正确的表名。
- **数据库用户权限不足**: 
    - 确保应用连接数据库的用户具有对 `undo_log` 表的 `SELECT`, `INSERT`, `DELETE` 权限。
- **`undo_log` 序列化问题**: 
    - `client.undo.log-serialization` 配置了 Seata 不支持或 classpath 中缺少对应依赖的序列化方式。默认通常是 `jackson` 或 `fastjson`，确保相关依赖存在。

### 6.4 数据源代理冲突或重复代理

**问题描述**：
- 应用启动时报错，提示数据源已经被代理，或者出现与数据源代理相关的奇怪行为。

**可能原因与解决方案**：
- **`seata.enable-auto-data-source-proxy` 配置错误**: 
    - 物理数据源由 `GXDynamicDataSourceConfig` 统一包装为 Seata `DataSourceProxy`，`GXSeataDynamicDataSourceConfig` 负责启动期校验。因此，必须在 `seata.yml` 中设置 `seata.enable-auto-data-source-proxy=false`，以禁用 Seata 自身的自动数据源代理功能，避免应用内其它 `DataSource` bean 出现自动代理与手工代理并存的混合状态。
- **项目中存在其他手动代理数据源的代码**: 
    - 检查项目中是否还有其他地方手动创建了 `DataSourceProxy` 实例，这可能导致重复代理。框架管理的物理数据源应统一由 `GXDynamicDataSourceConfig` 包装。

### 6.5 分支事务超时或全局事务超时

**问题描述**：
- 日志中出现分支事务超时或全局事务超时的错误。

**可能原因与解决方案**：
- **业务逻辑执行时间过长**: 
    - 某个分支事务（本地数据库操作或远程 RPC 调用）执行时间超过了 Seata 配置的超时时间。
    - 优化业务逻辑，减少单个事务内的操作耗时。
- **Seata 超时配置不合理**: 
    - `@GlobalTransactional(timeoutMills = ...)`: 全局事务超时时间。
    - Seata Server 端和客户端都有相关的超时配置，如 RM 分支注册/提交的超时。检查这些配置是否适合你的业务场景。
- **网络延迟或抖动**: 
    - 应用与 Seata Server 之间、或应用与远程服务之间的网络延迟可能导致超时。
- **数据库锁竞争**: 
    - 长时间持有数据库锁可能导致其他事务等待，最终引发超时。优化 SQL，减少锁的粒度和持有时间。

## 7. 参考资料

- [Seata 官方文档](https://seata.io/zh-cn/docs/overview/what-is-seata.html)
- [Spring Boot 整合 Seata](https://seata.io/zh-cn/docs/user/quickstart.html)
- [Seata 分布式事务模式](https://seata.io/zh-cn/docs/dev/mode/at-mode.html)