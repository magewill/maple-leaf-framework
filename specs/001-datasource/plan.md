# Implementation Plan: MyBatis-Plus 操作监听切面的正确性、线程安全与性能加固

**Branch**: `001-mybatis-listener-audit` | **Date**: 2026-10-21 | **Spec**: [spec.md](./spec.md)

**Input**: Feature specification from `/specs/001-mybatis-listener-audit/spec.md`

**Note**: 本计划只覆盖 `leaf-base-datasource` 模块内的写操作监听链路；不改变数据源切换、数据权限与 SQL 构建的既有行为。

## Summary

现有监听链路（6 个写操作切面 + 同步/异步两个分发器 + 异步执行器）整体可用，但审查发现三类问题：**同一写入可能重复投递**、**同步回调在事务未提交时执行且异常会波及已成功写入**、**监听器之间无故障隔离**；此外无监听声明时仍有事件对象分配与注解反射开销，执行器在虚拟线程模式下容量语义不一致，且缺少投递计数与整体开关。

技术方案：在不改变注解与回调接口契约的前提下，把"配置解析 / 事件构造 / 投递去重 / 计数"收敛到一个内部发布组件，把监听声明解析结果做有界缓存，用"空声明快速短路"消除无监听时的开销，用逐监听器隔离消除异常扩散，并把异步执行器配置迁移到类型安全属性类、补齐虚拟线程与开关语义。

## Technical Context

**Language/Version**: Java 21（根 POM `maven.compiler.release=21`，启用 ErrorProne + NullAway）

**Primary Dependencies**: Spring Boot 4.1.1、Spring Framework 7.0.9、MyBatis-Plus 3.5.17、Hutool 5.8.47、Caffeine 3.3.0、JSqlParser（经 `mybatis-plus-jsqlparser`）、Guava（Table 条件表达式）；测试：JUnit 5、Mockito、AssertJ

**Storage**: N/A（纯内存事件投递，不引入持久化、消息队列或发件箱）

**Testing**: JUnit 5（Jupiter）+ Mockito + `ApplicationContextRunner`；模块级命令 `mvn -pl leaf-base-datasource -am test`；微基准以手写预热 + 多次采样的测试夹具实现，不引入 JMH

**Target Platform**: JVM 21 服务端类库（被下游 Spring Boot 应用以依赖形式引入）

**Project Type**: library（Maven Reactor 中的 `leaf-base-datasource` 模块）

**Performance Goals**: 无监听声明的写操作额外耗时 ≤ 2%（P95）且事件对象分配为 0；有监听声明的单条写操作监听引入开销 ≤ 1 ms（P95，不含业务回调耗时）；1 万条批量载荷峰值内存 ≤ 实体数据大小的 2 倍

**Constraints**: 保持 `@GXMyBatisListener` 与 `GXMybatisListenerService` 的二进制兼容（只增不改）；不新增运行时第三方依赖；不得破坏既有同步/异步默认语义；所有变更须通过 `mvn -pl leaf-base-datasource -am test` 与全量编译；单模块内完成，跨模块改动需显式说明

**Scale/Scope**: 6 个写操作切面、2 个分发器、14 个事件类型、8 个事件载体、1 个执行器配置；目标并发验证强度 200 线程 × 7 类写操作

## Constitution Check

*GATE: Must pass before Phase 0 research. Re-check after Phase 1 design.*

| 原则 | 本计划的约束动作 | 结论 |
| --- | --- | --- |
| I. 模块自治与按需装配 | 改动限定在 `leaf-base-datasource`；不新增模块、不改变依赖方向；新增类型均放在本模块既有包内 | PASS |
| II. 稳定契约优先 | 注解只新增带默认值的属性；回调接口只新增 `default` 方法；配置键只新增不重命名；`publishEvent`/`publishEventAfterCommit` 语义保持不变 | PASS（附带迁移说明，见 Complexity Tracking） |
| III. 统一响应与统一异常 | 本能力无 HTTP 输出；内部失败继续使用 `GXBusinessException` 语义，不新增异常层级；错误码沿用现有状态码枚举 | PASS |
| IV. 显式配置与双配置源 | 执行器由 `@Value` 迁移为 `@ConfigurationProperties`（键名不变）；新增开关与容量项写入 `additional-spring-configuration-metadata.json`；不引入 Nacos 专属配置（本能力非外部化敏感配置） | PASS |
| V. 空值安全与上下文纪律 | 新增包的 `package-info.java` 标注与模块一致；缓存使用有界 Caffeine；异步上下文包装保留 `finally` 恢复 | PASS |
| VI. 测试与静态检查门槛 | 每个缺陷配可复现的回归测试；并发场景补 Spring Boot 集成测试；性能断言以可重复夹具验证；不使用 JUnit 4 | PASS |
| VII. 命名与包结构一致性 | 新增类型遵循 `GX<能力><角色>`：`GXMyBatisListenerConfigResolver`、`GXMyBatisListenerEventPublisher`、`GXMyBatisListenerMetrics`、`GXMyBatisListenerProperties` | PASS |

**初判**：无违反项。唯一需要显式声明的行为变化是"同步回调异常默认不再向业务调用方传播"——这属于缺陷修复（FR-006），将通过开关保留旧行为，记入 Complexity Tracking 并在迁移说明中公示。

## Project Structure

### Documentation (this feature)

```text
specs/001-mybatis-listener-audit/
├── plan.md              # 本文件
├── research.md          # Phase 0：12 项技术决策与备选方案
├── data-model.md        # Phase 1：事件、声明、载荷、投递结果、指标快照
├── quickstart.md        # Phase 1：可执行的验证场景与预期结果
├── contracts/           # Phase 1：公共 API 与配置契约
│   ├── listener-annotation.md
│   ├── listener-callback.md
│   ├── event-payload.md
│   └── configuration.md
└── tasks.md             # Phase 2（/speckit.tasks 生成，本命令不产出）
```

### Source Code (repository root)

```text
leaf-base-datasource/src/main/java/cn/maple/core/datasource/
├── annotation/
│   └── GXMyBatisListener.java                     # 新增可选属性（默认值保持旧行为）
├── aspect/mybatis/
│   ├── GXMyBatisPlusSaveEntityAspect.java         # 改为委托统一发布组件
│   ├── GXMyBatisPlusUpdateEntityAspect.java       # 保留条件解析与缓存，补降级原因
│   ├── GXMyBatisPlusUpdateFieldAspect.java
│   ├── GXMyBatisPlusDeleteSoftAspect.java         # 修正泛型转换签名
│   ├── GXMyBatisPlusDeleteAspect.java
│   ├── GXMyBatisPlusSaveBatchEntityAspect.java
│   └── support/                                   # 新增：内部支撑（package-info 同步补齐）
│       ├── GXMyBatisListenerConfigResolver.java   # 声明解析 + 有界缓存 + 空声明短路
│       ├── GXMyBatisListenerEventPublisher.java    # 去重、分模式投递、计数、日志
│       ├── GXReadOnlyPayloadUtils.java            # 多监听方共享只读载荷（同一集合只复制一次）
│       └── GXMyBatisListenerPayloadUtils.java     # 条件/更新字段渲染与快照探针（三切面单一口径）
├── listener/
│   ├── GXMyBatisBaseListener.java                 # 逐监听器隔离与降级记录
│   ├── GXMyBatisSyncListener.java
│   └── GXMyBatisAsyncListener.java
├── config/
│   ├── GXMyBatisListenerProperties.java           # 新增：类型安全配置
│   └── GXMyBatisAsyncListenerExecutorConfig.java   # 迁移配置读取，统一池化/虚拟线程语义
├── enums/
│   └── GXMyBatisListenerDegradeReasonEnums.java   # 新增：降级/拒绝原因
├── service/
│   └── GXMyBatisListenerMetricsService.java       # 新增：只读计数快照
└── util/
    └── GXMyBatisListenerAnnotationUtils.java      # 复用，不改签名

leaf-base-datasource/src/main/resources/META-INF/
└── additional-spring-configuration-metadata.json   # 新增配置项提示

leaf-base-datasource/src/test/java/cn/maple/core/datasource/
├── aspect/mybatis/
│   ├── GXMyBatisListenerAspectRegressionTest.java  # 扩展现有用例
│   ├── GXMyBatisListenerDeduplicationTest.java     # 新增：重复声明/多接口去重
│   └── GXMyBatisListenerConcurrencyTest.java       # 新增：200 并发 + 上下文隔离
├── config/
│   └── GXMyBatisAsyncListenerExecutorConfigTest.java # 补虚拟线程/开关/停机用例
└── perf/
    └── GXMyBatisListenerOverheadTest.java          # 新增：无声明短路与开销上限
```

**Structure Decision**: 采用"单模块内增量改造"。不新建模块、不移动既有类，只在 `aspect/mybatis` 下新增 `support` 子包承载去重与发布职责，避免 6 个切面继续复制同一段发布逻辑；其余改动均为既有类的内部调整。

## Phase 0 研究结论（详见 research.md）

12 项决策已全部收敛，无 NEEDS CLARIFICATION 遗留。关键取舍：

1. 去重键 = "监听器类型 + 事件种类"，按接口名排序保证确定性（替代"只取第一个声明"会丢监听器）。
2. 同步回调异常默认隔离并计数，提供开关恢复旧传播行为（替代"直接改为提交后投递"会破坏既有语义）。
3. 事务边界保持现状：同步=事务内、异步=提交后；新增可选 `sync-after-commit` 开关。
4. 声明解析结果做有界缓存并缓存"无声明"结论，实现无监听零分配。
5. 执行器配置迁移到 `@ConfigurationProperties`，虚拟线程并发上限显式化，校验执行器尊重同一开关。
6. 可观测性用模块内 `LongAdder` 计数 + 结构化日志，不引入 Micrometer 强依赖。

## Phase 1 设计产出

- **data-model.md**：6 类实体（写操作事件、监听声明、回调载荷、投递任务、投递结果、指标快照）及其字段、校验规则与状态流转。
- **contracts/**：4 份契约（注解、回调接口、事件载荷、配置），明确"可新增不可修改"的兼容边界与线程/异常语义。
- **quickstart.md**：8 个可执行验证场景，覆盖回滚、重复声明、条件降级、并发上下文、队列饱和、优雅停机、开关回退、开销门禁。

## Phase 1 后宪法复核

| 原则 | 复核结果 |
| --- | --- |
| I | 依然单模块；新增 6 个类型（2 个支撑类、1 个属性类、1 个枚举、1 个只读服务接口、1 个指标实现），均在本模块包内，无新依赖 → PASS |
| II | 注解新增属性全部带默认值；回调接口仅新增 default 方法；事件类型枚举只追加。发现一处需公示的行为修正（同步异常默认隔离）→ PASS + 迁移说明 |
| III | 未新增异常层级；降级/拒绝通过枚举原因 + 计数表达 → PASS |
| IV | 配置迁移保持键名不变；新增键全部登记元数据 → PASS |
| V | 新增包补 `package-info.java`；缓存有界；上下文恢复路径不变 → PASS |
| VI | 每个缺陷均映射到回归用例；性能断言可重复执行 → PASS |
| VII | 命名与包结构与既有约定一致 → PASS |

## Complexity Tracking

| Violation | Why Needed | Simpler Alternative Rejected Because |
| --- | --- | --- |
| 同步回调异常默认由"传播"改为"隔离" | 现有行为会让已成功的写操作因监听方异常被连带回滚（FR-006）；隔离才能满足"监听不改变业务结果" | 保持传播：缺陷保留，业务成功率受监听质量影响；改为提交后投递：改变同步语义，下游可能依赖事务内回调 |
| 新增 6 个内部类型（解析器、发布器、配置属性、降级原因枚举、指标服务接口及其实现） | 6 个切面各自复制发布逻辑，无法统一去重、计数与降级；配置散落 `@Value` 违反宪法 IV | 只在各切面内打补丁：去重与计数会重复实现 6 份，后续必然漂移；合并进单个巨型工具类：违反单一职责 |
| 手写微基准而非引入 JMH | 宪法要求新增依赖需说明理由；本特性只需"相对基线不劣化"的门禁，不需要统计级基准 | 引入 JMH：新增测试依赖与维护成本，收益与目标不匹配 |

---

# 增量计划：单条 upsert 事件（CR-20261211-070）

**Spec**: [spec.md](./spec.md) `FR-021` ~ `FR-026`
**Date**: 2026-12-11
**范围**: 仅追加 upsert 覆盖；不改变既有 14 个事件标识、既有回调签名与既有切点。

## 1. 技术背景与实测依据

`BaseMapper.insertOrUpdate(T)` 是 MyBatis-Plus 3.5.19 的**接口默认方法**，方法体在内部自行完成"读主键 → `selectById` 探测 → `insert` 或 `updateById`"的判定：

```java
default boolean insertOrUpdate(T entity) {
    Object idVal = tableInfo.getPropertyValue(entity, keyProperty);
    return StringUtils.checkValNull(idVal) || Objects.isNull(selectById((Serializable) idVal))
            ? insert(entity) > 0
            : updateById(entity) > 0;
}
```

两层代理实测（`ProxyFactory` + 接口级 JDK 代理，复刻 MyBatis `MapperProxy` 在内、Spring AOP 在外的真实结构）：

```text
outer class=$Proxy1 jdkProxy=true
inner class=$Proxy0
  [default body] this.class=$Proxy0     # 默认方法体执行在 MyBatis 代理内部
intercepted=[insertOrUpdate]            # 外层切面只看到 insertOrUpdate 一次
sql=[insert]                            # insert 属同一代理内自调用，不产生第二次拦截
```

真实容器实测（`leaf-base-datasource` 集成上下文）：

```text
injected mapper          -> AopProxy=true | JDK=true
service.getBaseMapper()  -> AopProxy=true | JDK=true | same instance? false
```

**结论**：新增切面拦截 `insertOrUpdate` 既能覆盖 `IService.saveOrUpdate(T)` 委托路径，又不会与既有 `insert`/`updateById` 切点重复投递。

**切点匹配矩阵实测**（真实 `GXBaseMapper` 与 `ListenerUserMapper`，表达式 `target(cn.maple.core.datasource.mapper.GXBaseMapper) && execution(* insertOrUpdate(Object))`）：

```text
insertOrUpdate/1 param=Object     -> matches=true    # 目标签名
insertOrUpdate/1 param=Collection -> matches=false   # 官方批量，不误拦
insertOrUpdate/2 param=Collection -> matches=false
insertOrUpdate/3 param=Collection -> matches=false
insert/1   param=Object           -> matches=false   # 已由 SaveEntityAspect 覆盖
insert/1   param=Collection       -> matches=false
updateById/1 param=Object         -> matches=false   # 已由 UpdateEntityAspect 覆盖
updateById/1 param=Collection     -> matches=false
```

## 2. 设计决策

| 编号 | 决策 | 依据 |
| --- | --- | --- |
| D1 | 新增独立切面 `GXMyBatisPlusUpsertEntityAspect`，切点 `target(cn.maple.core.datasource.mapper.GXBaseMapper) && execution(* com.baomidou.mybatisplus.core.mapper.BaseMapper.insertOrUpdate(Object))` | 与既有 6 个切面同构：一个写语义一个切面，禁止在既有切面里堆叠 upsert 分支（AGENTS.md 原则 2）；限定声明类型避免用户同名方法误匹配 |
| D2 | 复用 `GXMyBatisListenerAspectSupport.publishIfDeclared(...)` 与 `isSuccessfulResult(...)` | 生效判定、空声明短路、载荷构建失败隔离、计数均已在支撑类中统一（AGENTS.md 关键行为 9），不得复制 |
| D3 | 载荷为扁平实体快照，不含 `operation` / `entityData` 包装与动作标记 | FR-023：不判定插入/更新；`Convert.convert(Dict.class, args[0])` 与 `SaveEntityAspect` 同一口径，写方法名只进事件 `param.operationId` |
| D4 | 新增 `GXMyBatisModelUpsertEntityEvent` 事件类，追加 `SYNC_UPSERT_ENTITY` / `ASYNC_UPSERT_ENTITY` 枚举 | FR-022：不复用 save/update 事件，避免监听方误判动作 |
| D5 | `createEvent` 的 `switch` 增加 upsert 分支，走 `GXMyBatisModelUpsertEntityEvent`（非 snapshot 子类，因单条载荷由 `GXBaseEvent` 正常快照） | 既有 `switch` 已按命名枚举全覆盖，新增分支由编译器强制补全 |
| D6 | `GXMybatisListenerService` 追加 `default void upsertEntityListener(T data) {}`，**空实现、不委托** | FR-024：委托会让监听方把 upsert 误当 save 或 update |
| D7 | `GXMyBatisBaseListener` 追加 `listenerUpsertEntity`，并在 `GXMyBatisSyncListener` / `GXMyBatisAsyncListener` 各加一个 `@EventListener` | 与既有 7 个回调同构；条件表达式复用 `GXModelEventNamingEnums` 的枚举引用写法 |
| D8 | 不改 `GXMyBatisBaseService#updateOrCreate` | FR-026：它已能投递精确的 save/update，是精确语义入口 |

## 3. 变更清单

### 3.1 主源码

| 文件 | 变更 | 说明 |
| --- | --- | --- |
| `enums/GXModelEventNamingEnums.java` | 追加 2 个枚举值 | `("sync_upsert_entity", "syncUpsertEntity", "同步单条upsert")`、`("async_upsert_entity", "asyncUpsertEntity", "异步单条upsert")`；位置紧跟 `SYNC_UPDATE_ENTITY` / `ASYNC_UPDATE_ENTITY` 之后，保持同步/异步成对 |
| `event/GXMyBatisModelUpsertEntityEvent.java` | 新增 | 与 `GXMyBatisModelSaveEntityEvent` 同构：4 个构造器，继承 `GXBaseEvent<M extends Dict>` |
| `service/GXMybatisListenerService.java` | 追加 1 个 `default` 方法 | `upsertEntityListener(T data)`，空实现；不得委托 |
| `listener/GXMyBatisBaseListener.java` | 追加 `listenerUpsertEntity(...)` | 复用 `dispatch("upsertEntity", ...)` 与 `convertEntityPayload(...)`；`source` 即实体快照，无 `entityData` 包装层 |
| `listener/GXMyBatisSyncListener.java` | 追加 1 个 `@EventListener` | 条件：`SYNC_UPSERT_ENTITY.getEventType().equals(#root.event.eventType)` |
| `listener/GXMyBatisAsyncListener.java` | 追加 1 个 `@EventListener` | 条件同上，取 `ASYNC_UPSERT_ENTITY` |
| `aspect/mybatis/GXMyBatisPlusUpsertEntityAspect.java` | 新增 | `@Around` + `isSuccessfulResult(proceed)` + `publishIfDeclared(...)`；`handlePointArgs` 返回 `Convert.convert(Dict.class, args[0])` 的扁平实体快照 |
| `aspect/mybatis/support/GXMyBatisListenerEventPublisher.java` | `createEvent` 增加 2 个 `case` | `SYNC_UPSERT_ENTITY, ASYNC_UPSERT_ENTITY -> new GXMyBatisModelUpsertEntityEvent<>(...)` |

### 3.2 测试

| 文件 | 变更 |
| --- | --- |
| `GXMyBatisListenerAspectRegressionTest.java` | 新增：切点匹配 `GXBaseMapper.insertOrUpdate(Object)`；返回 `true` 投递一次且事件类型为 `sync_upsert_entity`；返回 `false` 不投递；载荷为实体字段快照（精确键集合），不含 `operation` / `entityData` 与插入/更新标记；新增用例断言 `upsertEntityListener` 未被 `saveEntityListener`/`updateEntityListener` 顶替 |
| `GXMyBatisListenerIsolationTest.java` | 新增：upsert 回调异常仍按既有隔离语义处理（默认隔离并计数，`propagate-exception=true` 时同步传播） |
| `MyBatisListenerIT.java` | **替换** `singleUpsertHelpersBypassTheListenerChain`：改为断言 `insertOrUpdate` 产生 1 次 upsert 回调、`saveOrUpdate` 同样 1 次、且 `UserChangeRecorder.SAVE_EVENTS`/`UPDATE_EVENTS` 均为空 |
| `it/listener/UserChangeRecorder.java` | 追加 `UPSERT_EVENTS` 列表与 `upsertEntityListener` 重写（用于真实库断言） |
| `it/mapper/ListenerUserMapper.java` 等夹具 | 无需改动：类型级声明已存在，`insertOrUpdate` 继承自 `GXBaseMapper` 即被候选类型覆盖 |

### 3.3 文档

| 文件 | 变更 |
| --- | --- |
| `docs/leaf-base-datasource开发手册.md` §3.3.3.x | 监听器实现表追加 `upsertEntityListener` 行（触发操作、载荷要点、"不判定插入/更新"的限制） |
| 同上 §3.3.5 能力覆盖边界 | 把 `CR-20261211-069` 写入的"单条 upsert 不产生事件"行改为"是，独立 upsert 事件"，并保留"无法区分插入/更新，需精确语义时用 `updateOrCreate`"的说明 |
| `specs/001-datasource/contracts/*.md` | 已在 clarify 阶段更新，无需再改 |

## 4. 关键风险与验证

| 风险 | 验证方式 |
| --- | --- |
| R1：`insertOrUpdate` 的默认方法体在 CGLIB Mapper（非接口代理）下可能绕过外层切面 | 已用双层代理实测：默认方法体执行在**内层** MyBatis 代理上，外层 Spring AOP 代理的 `invoke` 在进入默认方法体之前触发，因此无论内层是 JDK 还是 CGLIB，外层都能拦截一次。真实容器另需 IT 断言 |
| R2：`execution(boolean insertOrUpdate(Object))` 的返回类型可能与 MP 版本耦合 | 实测 MP 3.5.19 签名为 `default boolean insertOrUpdate(T entity)`；切点用 `*` 通配返回类型以降低耦合（`execution(* insertOrUpdate(Object))`），与既有 `execution(* updateFieldByCondition(..))` 风格一致。已用真实 `GXBaseMapper`/`ListenerUserMapper` 验证匹配矩阵，结果见下 |
| R2-a：切点可能误拦官方批量重载 | 已实测：`insertOrUpdate(Object)` 匹配，`insertOrUpdate(Collection)`、`insertOrUpdate(Collection,int)`、`insertOrUpdate(Collection,int,BiPredicate)`、`insert(Collection)`、`updateById(Collection)`、`updateById(Object)` 全部 **不匹配** |
| R3：真实库中 `insertOrUpdate` 内部调用的 `selectById` 触发行数虽为 1，但整体返回 `true` | IT 断言：新行插入返回 `true` 且投递 1 次；已有行更新返回 `true` 且仍只投递 1 次（不重复） |
| R4：`IService.saveOrUpdate` 与 `BaseMapper.insertOrUpdate` 在同一调用链中被拦截两次 | 实测 `saveOrUpdate` 只委托 `getBaseMapper().insertOrUpdate(entity)`，外层只有一次 `insertOrUpdate` 拦截；IT 断言投递次数为 1 |
| R5：upsert 载荷与既有 save 事件字段口径不一致 | 复用 `Convert.convert(Dict.class, args[0])`，与 `GXMyBatisPlusSaveEntityAspect#handlePointArgs` 完全一致；真实库 IT 已断言载荷为扁平实体快照 |

## 5. 分阶段实施

| 阶段 | 内容 | 完成判据 |
| --- | --- | --- |
| P1 | 枚举 + 事件类 + 回调 default 方法 | `mvn -pl leaf-base-datasource -am compile` 通过 |
| P2 | 分发层（BaseListener + Sync/Async Listener） | 单测：手工构造 upsert 事件投递到 `upsertEntityListener`，且不被 save/update 回调接收 |
| P3 | 切面 + `createEvent` 分支 | 单测：切点匹配、`true`/`false` 分支、载荷键与类型 |
| P4 | 真实库 IT + 既有 IT 修正 | `MyBatisListenerIT` 全绿；`saveOrUpdate` 与 `insertOrUpdate` 各 1 次 |
| P5 | 手册与 CR 收尾 + 全量回归 | 272+ 单测全绿；`clean install -DskipTests` 无 ErrorProne/NullAway 错误 |

## 6. 宪法复核（增量）

| 原则 | 复核结果 |
| --- | --- |
| I | 仍限 `leaf-base-datasource` 单模块，无新依赖 → PASS |
| II | 事件枚举只追加；回调接口只加 `default`；既有 14 个事件标识与全部切点不变；`updateOrCreate` 行为不变 → PASS |
| III | 未新增异常层级；upsert 失败沿用既有 `dispatch` 的隔离与计数 → PASS |
| IV | 未新增配置键；沿用 `maple.framework.enable.mybatis-listener*` 与 `maple.framework.mybatis.listener.*` → PASS |
| V | 新增类置于既有 `aspect/mybatis`、`event` 包，包级空值策略随既有 `package-info.java`；载荷仍由 `GXBaseEvent` 快照 → PASS |
| VI | 每个新行为配可反向失效的断言；IT 覆盖真实执行路径（非 wrapper 层）→ PASS |
| VII | 命名为 `GXMyBatisPlusUpsertEntityAspect`、`GXMyBatisModelUpsertEntityEvent`，与既有 `GX<能力><角色>` 一致 → PASS |

**无违反项，无需 Complexity Tracking 追加。**
