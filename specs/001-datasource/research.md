# Phase 0 研究：MyBatis-Plus 操作监听切面加固

**输入**：`spec.md` 与现有实现（6 个写操作切面、2 个分发器、异步执行器配置、条件解析缓存）
**结论**：12 项决策全部收敛，无 `NEEDS CLARIFICATION` 遗留。

---

## R1. 重复投递的判定与去重键

**Decision**: 一次写操作按"监听器类型 + 事件种类"去重；同一监听器在同一操作中最多投递一次。接口扫描先按接口全限定名排序，保证命中顺序确定。

**Rationale**: 现实现遍历目标对象的每个直接接口各发布一次；当多个接口继承同一监听声明时，同一监听器会收到多次回调。按监听器类型去重既消除重复，又保留"不同接口声明不同监听器"的合法用法。

**Alternatives considered**:
- 只取第一个命中声明：会丢弃其它接口上真正需要的监听器。
- 按声明去重（保留每个注解各一次）：同一注解被两个接口继承时仍会重复，无法解决核心问题。
- 直接禁止多接口声明：破坏既有可用能力，且注解不可控。

---

## R2. 同步回调异常策略

**Decision**: 默认隔离——捕获单个监听器异常，记录事件类型、监听器、异常摘要，计入失败计数，然后继续后续监听器；业务写操作结果不变。提供 `maple.framework.mybatis.listener.propagate-exception`（默认 `false`）恢复旧的传播行为。

**Rationale**: 现实现中异常会从 `@Around` 抛出，导致已成功落库的事务被标记回滚，且后续监听器被跳过。FR-006/FR-015 要求"监听不改变业务结果"与"监听器互相隔离"。

**Alternatives considered**:
- 保持传播：缺陷保留，且业务成功率取决于监听器质量。
- 统一改为提交后执行：改变已发布的同步语义，依赖事务内回调的下游会失效。
- 全局吞掉且不记录：会造成静默丢事件，违反可观测性要求。

---

## R3. 事务边界

**Decision**: 保持现状语义——同步模式在业务线程、事务未结束时投递；异步模式在事务提交后投递；无活动事务时异步退化为立即投递。新增可选开关 `sync-after-commit`（默认 `false`）让使用方自行选择同步回调也延后到提交后。

**Rationale**: 宪法要求"已发布语义不得随手改变"。同步回调的既有价值是"能在同一事务内读到未提交数据并参与业务判断"，直接改动风险大于收益；用开关覆盖需要强一致性的场景。

**Alternatives considered**:
- 同步默认改为提交后：语义破坏，且回调里读不到本事务未提交数据。
- 强制要求所有回调都提交后执行：等价于取消同步模式。

---

## R4. 监听声明解析的性能与缓存

**Decision**: 以"数据访问接口 + 方法签名 + 目标类型"为键缓存解析结果，命中值可为"无声明"；缓存使用 Caffeine，`maximumSize=2048`、`expireAfterAccess=1h`。缓存未命中时才做反射与注解查找。

**Rationale**: 现实现每次写操作都要遍历接口、`getMethod`、读注解，且在循环内重复执行；这是无监听场景下的主要固定开销。缓存"无声明"结论才能让 FR-018 的"零分配短路"成立。

**Alternatives considered**:
- 启动期扫描全部 Mapper 预注册：需要额外的扫描器与生命周期钩子，且动态代理场景易漏；复杂度高于收益。
- 无界 `ConcurrentHashMap`：热部署与多租户场景下键会无界增长，违反资源约束。

---

## R5. 无监听时的快速短路

**Decision**: 在写操作返回后、构造事件前，先查询声明缓存；无声明直接返回，不构造事件、不解析条件、不进入发布流程。短路判断只做一次缓存查找。

**Rationale**: FR-018 与 SC-003 要求"无监听 ≈ 无成本"。当前无条件解析 `args[0]` 为 `Dict` 并深拷贝，是主要浪费点。

**Alternatives considered**:
- 保留现状：每次写操作至少一次 `Convert` + 一次 `Dict` 复制，无法通过 2% 门禁。
- 用编译期注解处理器生成判定代码：超出本模块构建体系，收益不匹配。

---

## R6. 载荷快照与可变对象逃逸

**Decision**: 保留事件基类现有的快照能力；对无法克隆的引用类型，不强行复制，改为在契约中声明"监听方必须视为只读"，并在 `strict-snapshot=true` 时对不可快照值记降级日志与降级计数。条件取值继续使用 `cloneIfPossible`，但降级时标记 `valueSnapshot=false`。

**Rationale**: 宪法明确禁止依赖 Java 序列化做防御性拷贝；强行反射克隆任意对象会引入构造器/不可变字段等隐患。显式契约 + 可观测降级是成本最低且可验证的方案。

**Alternatives considered**:
- 统一序列化为 JSON 再反序列化：破坏类型信息（`Date`、枚举、自定义类型），性能更差。
- 深拷贝失败即抛异常：会让监听能力变成写路径的故障源。

---

## R7. 异步执行器容量语义

**Decision**: 配置迁移到 `GXMyBatisListenerProperties`（键名保持不变）；虚拟线程模式下并发上限默认沿用"最大池化线程数"，并允许显式设为 `-1` 表示不限制；校验用执行器不再恒为虚拟线程，而是与 `virtual.enabled` 保持一致，否则使用独立的池化执行器（核心/最大=1，队列沿用配置）。队列容量为 0 时保持"直接交给线程池"的语义。

**Rationale**: 现实现中校验执行器无视开关恒为虚拟线程，且虚拟线程并发上限等于 CPU 核数——与"虚拟线程用于高并发 IO"的预期相反。统一语义后可预测、可配置、可解释。

**Alternatives considered**:
- 虚拟线程默认不限制并发：失去背压，队列与拒绝策略形同虚设，无法满足 FR-016。
- 移除虚拟线程支持：破坏已有配置键与能力。

---

## R8. 可观测性实现

**Decision**: 在模块内提供 `LongAdder` 计数（投递成功、投递失败、拒绝、降级、监听器异常）与只读快照服务 `GXMyBatisListenerMetricsService`；关键事件输出结构化日志（事件类型、运行模式、监听器、原因、耗时）。不引入 Micrometer 依赖。

**Rationale**: FR-020 要求四类计数可区分；模块不应强制下游引入监控栈。下游若使用 Micrometer，可自行把快照服务接入，保持模块自治。

**Alternatives considered**:
- 直接依赖 Micrometer：新增运行时依赖，且与宪法"能不加就不加"冲突。
- 仅日志：无法满足"计数可查询"的验收项。

---

## R9. 批量路径的覆盖边界

**Decision**: 维持现有拦截范围（通用服务层的 `saveBatch` / `saveOrUpdateBatch`），不扩大到自定义批量或原生批量；在启动日志与 `docs/leaf-base-datasource开发手册.md` 中显式声明未覆盖路径。

**Rationale**: 扩大拦截会引入自调用、嵌套事务与性能抖动风险；FR-012 只要求"边界显式可见"，不要求全量覆盖。

**Alternatives considered**:
- 拦截所有 `insert` 的集合重载：会与单条插入事件重复，且无法区分调用来源。
- 拦截 BaseMapper 的批量语法：MyBatis 层无统一批量语义，无法可靠识别。

---

## R10. 物理删除的覆盖边界

**Decision**: 保持"仅按条件删除产生物理删除事件"，不拦截按主键删除；在文档与事件契约中说明原因（按主键删除可能被配置为逻辑删除，无法判定真实语义）。

**Rationale**: 现有代码注释已表达该设计意图；强行拦截会产生错误语义的事件，比不产生事件更危险。

**Alternatives considered**:
- 依据全局逻辑删除配置动态判定：配置可在运行期变化，且多数据源下不一致，判定不可靠。
- 统一发出"删除意图"事件：语义模糊，下游无法区分软删与物理删。

---

## R11. 更新/删除条件还原策略

**Decision**: 保留"SQL 片段解析 + Caffeine 缓存"路径；新增显式降级原因枚举（`OR_EXPRESSION`、`NON_COLUMN_LEFT`、`DUPLICATE_FIELD`、`PARAM_MISMATCH`、`PARSE_ERROR`、`NON_ABSTRACT_WRAPPER`），降级时附带原始条件文本并计数；参数与字段的配对严格按占位符出现顺序 + 数量校验，不匹配即降级，不做猜测。

**Rationale**: 现有实现已具备"无法无损还原则降级"的正确骨架，缺的是可观测性与显式原因；直接读取 Wrapper 内部结构（`MergeSegments`）与版本强耦合，脆弱且难测试。

**Alternatives considered**:
- 反射读取 Wrapper 的内部表达式树：依赖 MyBatis-Plus 内部结构，升级即碎。
- 由使用方自行传入条件结构：改变公共契约，且要求改业务代码。

---

## R12. 测试与性能验证方式

**Decision**: 单测 + 并发测试 + `ApplicationContextRunner` 集成测试；性能门禁用手写夹具（预热 ≥ 1 万次、采样 ≥ 5 轮、取 P95），断言"相对基线的比值"与"事件分配为 0"，不引入 JMH。

**Rationale**: 宪法要求新增依赖需说明理由；本特性需要的是回归门禁而非统计级基准。断言比值可降低 CI 机器差异带来的抖动。

**Alternatives considered**:
- 引入 JMH：测试依赖与维护成本高，且 CI 中难以稳定通过。
- 只做人工压测：无法形成持续门禁，缺陷容易回归。

---

## R13. 单条 upsert 的覆盖方式与事件类型（增量，CR-20261211-070）

**Decision**: 新增独立切面拦截 `GXBaseMapper.insertOrUpdate(Object)`（`execution(* insertOrUpdate(Object))`），投递独立的 `sync_upsert_entity` / `async_upsert_entity` 事件，回调为 `upsertEntityListener(T data)` 且默认空实现、不委托给 save/update。

**Rationale**:

- `BaseMapper.insertOrUpdate(T)` 是 MyBatis-Plus 3.5.19 的接口默认方法，方法体内部的 `insert`/`updateById` 属同一代理内自调用，外层 AOP 切面只能观测到 `insertOrUpdate` 本身一次。双层代理实测证据：

  ```text
  outer class=$Proxy1 jdkProxy=true
    [default body] this.class=$Proxy0
  intercepted=[insertOrUpdate]
  sql=[insert]
  ```

  因此"覆盖它"与"不重复投递"可以同时成立，无需改动 MyBatis-Plus。
- 真实容器中 `getBaseMapper()` 返回的是 AOP 代理（`AopProxy=true`，JDK 动态代理），所以 `IService.saveOrUpdate(T)` 的委托路径同样被覆盖，无需额外拦截服务层。
- 该方法只返回 `boolean`，框架无法在不增加主键查询的前提下判定本次是插入还是更新。复用 save/update 事件必然误标动作类型，违反"宁降级不伪造"的既定原则（FR-009/FR-010 的同一取舍），因此新增独立事件类型。
- 默认空实现不委托：委托会让只实现 `saveEntityListener` 的监听器把 upsert 误当插入处理，属于伪造语义。

**Alternatives considered**:

- 在切面内复制 MP 的判定逻辑（ID 为空 → save，否则 `selectById` → update）：多一次数据库往返，且与 MP 内部实现重复，版本升级易漂移。
- 近似判定（ID 为空 → save，否则 update）：ID 预置但行不存在时会误报为更新。
- 一律投递 save：更新场景被标成新增，审计污染。
- 新增服务层切面拦截 `IService.saveOrUpdate`：与 Mapper 层切点重叠，需要额外的跨层去重机制；且无法覆盖直接调用 `baseMapper.insertOrUpdate` 的场景。

---

## R14. upsert 事件在分发层的接入点（增量）

**Decision**: 复用既有 `dispatch(...)` 与 `convertEntityPayload(...)`，不新增分发路径；`GXMyBatisListenerEventPublisher#createEvent` 的 `switch` 增加 upsert 分支，指向新增的 `GXMyBatisModelUpsertEntityEvent`。

**Rationale**: `dispatch` 已承载递归深度计数、异常隔离、`propagate-exception` 处置与 `failed` 计数（AGENTS.md 关键行为 10、13、15）。在 upsert 路径复制这些逻辑会与既有语义漂移，且新增事件类与 `SaveEntityEvent` 同构，`createEvent` 的枚举 `switch` 由编译器强制补全分支。

**Alternatives considered**:

- 在 `GXMyBatisBaseListener` 内单独写一套 upsert 分发：复制异常隔离与深度计数，违反 AGENTS.md 关键行为 9。
- 让 upsert 复用 `listenerSaveEntity`：载荷键不同（save 事件无 `operation` 键），且事件类型无法区分。
