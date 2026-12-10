# Maple Leaf Framework 项目宪法

> 本文件是项目规则的唯一事实源，承载**应然规范**（"必须/禁止"）与**已知偏差**（见「开发流程与质量门禁」§8）。`README.md`、`docs/`、模块 `AGENTS.md` 与工具规则只做细化，不构成独立规则来源；冲突处理与版本语义见 Governance。

## Core Principles

### I. 模块自治与按需装配（Library-First）

每个能力必须是一个可独立引入的 Maven 模块；模块边界即依赖边界与故障隔离边界，下游只引入真正用到的能力。

- 一个能力对应一个 `leaf-base-<能力>` 目录，注册进根 POM `<modules>`，目录名与 artifactId 一致。
- 依赖单向：公共契约集中在 `leaf-base-framework`，其余模块只依赖它或明确的上游模块；**禁止循环与反向依赖**。
- 模块间引用版本统一 `${project.parent.version}`；第三方版本只在根 POM `<properties>` 声明（模块自有第三方依赖除外）。
- 依赖作用域：可选集成依赖必须声明 `<optional>true</optional>` 或 `provided`，不得作为强制传递依赖压给下游；下游排除该依赖后模块必须仍可启动并禁用对应能力（或给出明确错误），排除方式与条件装配在 `AGENTS.md` 登记。核心必需依赖不得标 optional。
- 可选能力用 `ObjectProvider`/`@ConditionalOnClass`/`@ConditionalOnMissingClass`/`@ConditionalOnMissingBean` 降级或跳过；核心模块禁止硬编码下游强依赖。
- 模块装配方式必须二选一并登记：需要“引依赖即生效”的模块使用 `AutoConfiguration.imports`；依赖组件扫描的模块须在 `AGENTS.md` 说明扫描范围与下游启用方式（如 `@GXEnableLeafFramework`）。同一能力不得同时提供两套装配入口。
- `leaf-framework` 只做聚合门面，**不承载源码**。默认纳入除互斥实现、服务端/基础设施组件、纯可选能力之外的模块；每个排除项须在 `leaf-framework/pom.xml` 注释与根 `README.md` 模块表登记理由。互斥能力（如 `leaf-base-dubbo-nacos` 与 `leaf-base-dubbo-zk`）不得同处一条类路径。
- 新模块交付集（本条为唯一定义）：`pom.xml` + 按包源码 + 每包 `package-info.java` + `AGENTS.md` + `docs/<模块名>开发手册.md`。

### II. 稳定契约优先（NON-NEGOTIABLE）

框架被下游以依赖形式引用，任何"看起来无害"的改动都可能是跨项目破坏性变更。

- 默认视为公共契约：公开注解及属性、DTO/协议字段与泛型约束、公共方法签名、配置键、异常语义与错误码、序列化行为、自动装配顺序。
- 改动前必须确认旧行为的成功/失败路径、空值与边界输入；不得以"顺手重构"、"整理代码"改变默认行为、既有实现逻辑或代码组织。
- 必须改变既有实现逻辑或代码组织的，须在 PR 中给出变更理由：现状问题、影响范围、替代方案、回滚方式，并证明收益大于风险；理由不足不得合入。
- **等价性证明（本条为判定标准）**：将既有实现改写为"更简单/更统一"的形式前，必须逐项列出旧实现的**可观察行为清单**——返回值形态（引号、分隔符、百分号、空值占位符号等）、抛出的异常及触发条件、对入参/内部状态/共享缓存的副作用、以及对现有调用方的影响——并逐项说明新实现如何等价保持。任一项无法保持时，该改动**不是重构**，必须按"破坏性变更"或"功能删除"单独论证；不得以"语义收敛""统一取值""更直接"等表述合入。
- **禁止以"简化"为名删除既有安全与健壮性能力**：注入检测、转义（含 LIKE 通配符与转义符）、空值与边界校验、防护性截断、类型约束等属于既有实现的组成部分；删除或降级其任一项必须单独立项，并在 PR 中给出威胁模型与替代防护，未给出即按破坏性变更处理并回滚。
- **不得为绕开既有方法语义而新增并行 API**：当既有方法的返回语义不满足新调用点需求时，先判定是"调用方选错了方法"还是"该方法设计本身有缺陷"；不得新增与既有方法功能重叠的同义方法让两套语义并存（例如为一个方法补一个"返回更直接"的兄弟方法），除非能证明二者服务不同且不可合并的调用方，并按附加约束 §8 说明必要性。
- **改写分发/枚举/类型判断逻辑前，必须枚举全部实现的实际返回值**：按字符串或类型判断分派时，须逐个核对所有子类（含返回 `"="`、返回 `null`、返回空串、返回字段名等异常实现）并记录依据；不得按"看起来应该如此"假设某子类的行为。遗漏一个子类即构成新的回归。
- 配置键不得重命名或改语义；确需调整时保留旧键并给出迁移路径。
- 历史命名例外不得"顺手纠正"：包根 `cn.maple`（与坐标 `cn.maple.framework` 不一致）、`GX` 前缀、个别包名/后缀不统一，均为既定约定。
- 破坏性变更必须显式声明：按「开发流程与质量门禁」§7 升级版本 + 迁移说明 + 受影响模块清单 + 前后兼容策略。

### III. 统一响应与统一异常

对外输出只有一个形状，业务失败只有一种表达方式。

- HTTP 统一返回 `GXResultUtils<T>`（`code`/`msg`/`data`）；分页统一 `GXPaginationResDto<T>` 或 `GXPaginationResProtocol<T>`（`total`/`pages`/`pageSize`/`currentPage`/`records`）。禁止裸返回 `Map`/`String`/`Boolean` 或自定义包装。
- 只允许 `GXResultUtils.ok(...)`/`error(...)` 构造，禁止 `new` 后手工 set。
- 业务失败必须抛异常，不得用 `null`/`false`/空集合表达；Controller 禁止 try-catch 业务异常后自行拼装响应。
- 异常选型：`GXBusinessException`（带 `code` 与 `Dict data`）、`GXConciseBusinessException`（高频校验、无需完整堆栈）、`GXBeanValidateException`（参数绑定/校验失败）。
- 错误码必须来自实现 `GXResultStatusCode` 的枚举，禁止 magic number；`code` 默认复用标准 HTTP 状态码，业务语义码使用 `0x5xx`/`0x6xx`/`0x1000` 段位的十六进制字面量。
- 全局处理集中在 `GXExceptionHandler`，统一"记日志 → 触发异常通知 → 返回标准响应"；兜底 `Exception` 只暴露"系统内部错误"，**不得回显堆栈、SQL、内部路径或密钥**。
- 模块异常置于模块 `exception` 包并继承 `GXBusinessException` 以复用统一链路；命名见原则 VII 后缀表。

### IV. 显式配置与双配置源

配置必须类型安全、可默认、可观测、可开关，并同时支持本地与 Nacos。

- 配置项用 `@ConfigurationProperties(prefix)` 绑定 `GX<能力>Properties` 并给默认值；裸 `@Value` 只用于单点开关。
- 配置键登记：新增或改名的配置键必须登记 `additional-spring-configuration-metadata.json` 并在模块手册配置键表列出。
- 需外部化的能力提供两套实现并共享抽象基类，业务代码只面向基类：`properties/local/GXLocal<能力>Properties`（`@PropertySource`）与 `properties/nacos/GXNacos<能力>Properties`（`@NacosConfigurationProperties`）。
- 两套实现二选一互斥，**不允许"文档说支持两套、实际只有一套"**：
  - 使用类路径条件：local `@ConditionalOnMissingClass`、nacos `@ConditionalOnClass`。
  - 当模块编译期依赖 `leaf-base-nacos`（Nacos 注解恒在类路径）时，local 变体不可达；**不得新增配置源开关**，必须在模块 `AGENTS.md` 与手册说明常规部署只有 Nacos 变体生效，local 仅在不含 Nacos 注解的定制类路径下可达。
- 装配禁止静默降级：配置源机制未装配或加载失败时必须显式报错；配置文件缺失但基类提供默认值时可继续启动，但必须 WARN 并打印生效默认值，不得静默。
- 开关分层：影响多个模块或下游全局行为的开关置于 `maple.framework.enable.<feature>`，新增默认关闭；仅本模块装配内部使用的开关沿用模块既有前缀，不强制迁移。既有开关保持已发布默认值；默认开启须在模块手册登记理由、影响面与关闭方式，模块 `AGENTS.md` 只链接该条目。
- 敏感值只允许 `${ENV_VAR:default}` 注入。真实服务器信息（Host、IP、端口、Username、Password、Token、连接串等）不得写入任何可提交文件，包括源码、测试、`config/` 模板、文档、脚本与示例配置；外部提供的测试凭据只能通过环境变量或本地未跟踪文件注入，不得提交，测试结束后清除。

### V. 空值安全与上下文纪律

框架大量使用 `ThreadLocal`、MDC、异步线程池与反射，上下文正确性优先于代码简洁。

- 每个包提供 `package-info.java` 声明空值策略：新增包默认标注 `@org.jspecify.annotations.NullMarked`；历史包保留 `@org.jspecify.annotations.NullUnmarked` 的，须在模块 `AGENTS.md` 登记并在触碰时评估迁移，不得新增 `@NullUnmarked` 包；既有缺失包在触碰时补齐。公共 API 中可空的返回值/参数用 `org.jspecify.annotations.Nullable` 标注。
- `ThreadLocal` 上下文（动态数据源 `GXDynamicContextHolder`、数据权限、动态服务绑定等）必须成对 `push`/`poll`，切面在 `finally` 恢复，嵌套调用支持栈式恢复。
- 异步执行、线程池、事件分发必须使用既有 MDC/TraceId 包装能力（`GXMdcWrapper*`），不得绕过上下文传播。
- 事件载荷发布时快照化（`GXBaseEvent` 仅对 Map/Collection/Array/Date/Calendar 做防御性拷贝），不得依赖 Java 序列化或反射克隆任意对象；自定义可变对象须先转为不可变值。
- 持有资源的组件（引擎、监听器、连接、锁、线程池）必须有明确释放路径（`DisposableBean`/关闭钩子/`finally`），失败路径同样释放。

### VI. 测试与静态检查门槛

提交前必须通过编译期静态检查，并有与风险匹配的测试。

- 统一 **JUnit 5（Jupiter）**，类名 `GX<被测类型>Test`，Spring 集成测试 `GX<能力>SpringBootTest`；新用例方法名优先 `should<行为>When<条件>`。不得新增 `junit:junit` 依赖；存量 JUnit 4 模块必须在模块 `AGENTS.md` 登记，并在触碰时迁移，迁移前不得新增 JUnit 4 用例。
- Bug 修复必须附**旧代码失败、新代码通过**的回归测试。
- **测试不得为被改动的实现背书（NON-NEGOTIABLE）**：禁止在修改实现的同时修改断言以匹配新行为。若原断言失败，必须先判定"实现退化"还是"测试本身错误"；判为测试错误时，须在 PR 中写明错误原因与正确依据（旧行为文档、契约、调用方证据），不得直接改断言使其变绿。**"全部测试通过"在测试与实现同批改动时不是有效证据。**
- **断言必须能被反向验证**：对关键行为（取值语义、操作符映射、分支分派、集合展开、异常路径），必须确认"把实现改回旧行为 / 注入一个典型错误后，该断言会失败"。仅断言包含关系的子串匹配（例如用单词包含判断区分互斥谓词、用于断言列名的子串会命中更长的同名字段）不得作为该行为的唯一守护。无法说明失效条件时，须补充更精确的断言或说明为何不可测。
- **实现改动后必须复跑既有全部测试**，不得只跑新增用例；被删除的断言须在 PR 中逐条说明，删除本身按原则 II 的破坏性变更处理。
- **不得以"测试通过"替代真实环境验证**：涉及 SQL 生成/绑定、事务、拦截器、AOP 代理、配置装配的改动，除单元测试外必须至少有一次走真实执行路径的验证（真实数据库或等价的端到端执行），并在 PR 记录命令与结果；仅有 wrapper/参数表层面的断言不构成该验证。
- 涉及并发、`ThreadLocal`/MDC/TraceId、缓存、事件、AOP、反射、SpEL、Web advice/filter/interceptor、配置装配、SQL 拦截的改动，必须补充接近真实运行形态的 Spring Boot 测试或可执行冒烟验证；并发与性能改动还须评估线程安全、资源释放与性能影响，无法自动化时在提交说明写清压测命令、样本规模与观察指标。
- 依赖外部中间件（MySQL/Redis/RabbitMQ/Elasticsearch 等）的测试在环境缺失时必须可优雅跳过（`assumeTrue` 或条件注解），不得让流水线因环境缺失而失败。
- ErrorProne + NullAway 已启用（`AnnotatedPackages=cn.maple`、`JSpecifyMode=true`），**构建失败即不合格**；不得删除 `maven-compiler-plugin` 的编译参数或注解处理器来绕过检查。
- 公共 DTO/协议对象变更时，至少验证序列化、反序列化与核心字段兼容性。

### VII. 命名与包结构一致性

命名是检索与识别的基础，必须可预测。

- 包根为 `cn.maple`。模块 → 包前缀映射：`leaf-base-framework → cn.maple.core.framework`、`leaf-base-datasource → cn.maple.core.datasource`、`leaf-base-datasource-mongodb → cn.maple.mongodb.datasource`、`leaf-base-data-sync → cn.maple.canal`（历史例外）、`leaf-base-dubbo-nacos-sentinel → cn.maple.sentinel`（历史例外），其余 `leaf-base-X` 映射为 `cn.maple.<能力>`（连字符转为包分隔符，如 `leaf-base-dubbo-nacos → cn.maple.dubbo.nacos`）；新增例外必须在本条登记，不得默认成例。
- 类型统一 `GX` 前缀；新增类型必须沿用，历史无前缀类型不强制重命名。
- 后缀表（新增代码必须遵守）：

| 角色 | 命名规则 | 示例 |
| --- | --- | --- |
| 抽象基类 / 公共契约 | `GXBase<概念>` | `GXBaseController` |
| 接口实现 | `GX<概念>ServiceImpl` / `GX<概念>Impl` | `GXFileUploadServiceImpl` |
| 异常 / 状态码 | `GX<领域>Exception` / `GX<范围>StatusCode`（枚举，实现 `GXResultStatusCode`） | `GXBusinessException` |
| 枚举 | `GX<概念>Enums` | `GXUnionTypeEnums` |
| 常量 | `GX<范围>Constant`（私有构造、全大写；顺序/上限/标记类并入既有常量类） | `GXCommonConstant` |
| 配置 | `GX<能力>Properties`（外层 + `local`/`nacos` 子包）/ `GX<能力>Config` | `GXRedissonProperties` |
| 注解 / 切面 / 过滤器 / 拦截器 | `GX<动作>` + 同名 `Aspect` / `GX<用途>Filter` / `GX<用途>Interceptor` | `GXStopWatchAspect`、`GXXssFilter` |
| 工具类 / 校验器 | `GX<用途>Utils`（`*Util` 不再新增）/ `GX<概念>Validator`（无状态、可静态调用） | `GXCommonUtils`、`GXValidateDBExistsValidator` |
| DTO / 协议对象 | `GX<业务>Req|ResDto`、`GX<业务>Req|ResProtocol`、`GX<业务>InnerDto` | `GXPaginationResDto` |
| 数据库条件对象 | `GXCondition<操作符>` | `GXConditionEQ` |

- 分层固定：`controller`（协议适配、参数校验、DTO 转换）→ `service`（业务编排，接口与 `impl` 分包）→ `dao`/`repository`（数据访问）；`api` 层面向 RPC，独立使用 `api/dto/req|res`，不得反向依赖 Web 层。
- 数据访问方法名保持动词一致：`findByCondition`、`findOneByCondition`、`findById`、`updateOrCreate`、`updateFieldByCondition`、`deleteCondition`、`deleteSoftCondition`、`paginate`、`checkRecordIsExists`、`count`。
- 日志走 SLF4J（`@Slf4j`；`@Log4j2` 不再新增）；禁止 `System.out`/`printStackTrace`。内部日志与断言消息必须使用 ASCII；内部异常消息优先 ASCII，但不得为满足 ASCII 而丢失诊断信息；对外 HTTP 响应中文。模块契约可更严格，但不得与之冲突。

### VIII. 目录结构稳定（NON-NEGOTIABLE）

目录结构是对外可见的坐标契约，改动会破坏下游依赖坐标、构建脚本、文档索引与工具链配置，回滚成本远高于收益，因此**不得随意更改**；确需修改时必须给出足够理由并完成同步。本原则约束目录与代码组织；实现逻辑的变更约束见原则 II。

- 顶层骨架与根目录文件固定，不得擅自新增、重命名、移动或删除：根 `pom.xml`、`README.md`、`LICENSE`、`AGENTS.md`、`leaf-base-*` 模块目录、`leaf-framework`、`config/`、`docs/`、`specs/`、`src/`、`.github/`、`.specify/`、`.codebuddy/`、`.qoder/`。
- 模块内部布局固定：`pom.xml`、`AGENTS.md`、`src/main/java`（按包分层）、`src/main/resources`（含 `META-INF/`）、`src/test/java`、`src/test/resources`；禁止新增与 Maven 约定并列的源码目录。
- 新能力优先落入既有模块的既有分包；仅当满足原则 I 的"一能力一模块"边界时才新建模块目录。
- `docs/` 每模块一份 `<模块名>开发手册.md`，与模块目录名一一对应；`specs/<三位序号>-<主题>/` 骨架（`spec.md`/`plan.md`/`tasks.md`/`research.md`/`data-model.md`/`contracts/`/`quickstart.md`/`changes/`/`history/`）按 spec-layout 细则维护，该细则只能细化本文件，不得替代。缺失的手册或骨架在模块下次变更时补齐。
- 禁止以"整理整洁"、"看起来更规范"、个人偏好、"顺手对齐上游布局"为由重排目录或包路径；一次性试验产物不得留在顶层目录。
- 变更既有目录结构（顶层目录或模块布局的新增/改名/移动/拆分/合并/删除）必须同时满足：① PR 中给出必要性证明——现状问题、不改的后果、影响范围、迁移与回滚方案；② 同步更新根 POM、`docs/`、`AGENTS.md` 与相关 `specs/` 引用；③ 说明对下游依赖坐标的影响。缺任一项不得合入。
- **依赖升级不是重构许可**：外部依赖（JDK、Spring Boot/Spring Cloud、中间件客户端、构建插件）升级后，若既有目录结构、包路径与既有代码仍能满足需求，不得以"适配新版本"为由改动任何既有目录、包路径或文件结构；升级只覆盖编译/运行不通过处、官方废弃（deprecated/removed）API、安全修复与契约不兼容点，且改动面最小化、逐处可追溯。仅当既有结构确实无法满足新版本要求（如官方包路径或装配方式变更、所需能力无对应扩展点）时才允许调整，并按上一条三项要求给出证明；"新版本推荐写法"、"官方示例如此组织"均不构成理由。

### IX. 文档与规则维护

文档是交付物的一部分，规则只有一份。

- 规则本体只写在本文件；模块 `AGENTS.md`、`docs/` 手册与工具规则不得整段复制本文件通用条款，改用引用。存量重复块在该模块下次变更时收敛。
- 模块 `AGENTS.md` 只写模块特有内容：职责边界、关键行为契约、测试基线、能力边界表与文档路由；原则上不超过 200 行，超出时把领域细则拆到子目录文档并由 `AGENTS.md` 链接。
- 分工固定：模块 `AGENTS.md` 承载约束与红线，`docs/<模块名>开发手册.md` 承载用法、示例与配置键表。同一默认值只在一处维护，另一处引用，不得两处各写一份。
- 同步义务：根 `README.md` 的版本表与模块表必须与根 POM、实际模块目录一致；`docs/开发手册.md` 索引只允许指向实际存在的文件。版本或模块增减时，同一 PR 内同步。
- 规则变更：新增/修改规则写入本文件并升版本；`.codebuddy/rules/` 与 `.qoder/rules/` 的镜像正文必须逐字一致（除 frontmatter），由变更方自行校验。
- 注释与 Javadoc：删除复述签名的空泛注释；Javadoc 只保留语义、边界条件与异常约定，复杂公共扩展点必须写 Javadoc 与最小使用示例。

### X. 运行时与可观测性

框架承载并发、缓存、事务与上下文传播，运行时行为必须可预测、可观测、可回收。

- 线程与异步：复用既有线程池；线程池与虚拟线程都能满足需求时优先虚拟线程；线程池必须有界、命名、可关闭，禁止裸 `new Thread` 与无界队列；上下文传播按原则 V 执行。
- 事务与缓存：事务边界只在 `service`/`impl`（`@Transactional`），Controller 与 DAO 不得手工管理事务；缓存统一走既有 Cache 抽象，键必须带模块前缀，TTL 与失效策略必须显式配置并在手册登记；不得无 TTL 长期缓存，确需永久缓存的常量必须在该模块手册登记理由。
- 可观测性：新增跨模块能力必须在关键路径输出成功、失败、重试、丢弃等信号（计数或等价结构化日志），并登记到模块手册；上下文传播按原则 V 执行。
- 脱敏：日志、异常消息与指标标签不得包含密码、密钥、令牌、完整证件号或完整手机号。
- 上述运行时的默认值与语义属于公共契约，变更按原则 II 处理。

## 附加约束（技术栈与依赖治理）

1. 基线版本：JDK 21、Spring Boot 4.2.x、Spring Framework 7.x、Spring Cloud 2026.0.x、Spring Cloud Alibaba 2025.1.x；不得自行降级主版本。
2. 依赖版本只在根 POM `<properties>` 声明；冲突覆盖必须位于 `spring-boot-dependencies` 之前并附中文注释说明"解决哪两个组件的冲突"。**不得删除已有的冲突覆盖**，它们是踩坑后的沉淀。
3. 新增第三方依赖必须说明：用途、是否与现有依赖重叠、体积/传递依赖影响、能否用现有封装替代。
4. 禁止重复造轮子：不为已有能力再包一层抽象。抽取阈值只在本条定义：仅当逻辑被两处以上复用，或能显著降低复杂度时，才允许抽取新类型；评审按本节第 8 条复核。
5. 单一职责：一个类型不得同时承担 Web、缓存、并发、反射、转换、事件、上下文传播等多类职责。
6. Lombok 克制且一致：DTO/Properties 用 `@Data`，继承类必须 `@EqualsAndHashCode(callSuper = true)`；构造器注入优先于字段注入。
7. 安全底线：SQL 拼接必须走既有 `GXCondition`/参数化能力；批量更新/删除保留条件非空保护；不得关闭 Druid `wall` 过滤器与防全表更新拦截器等既有防护。
8. 反对过度设计与过度实现（YAGNI）：只覆盖当前明确需求，不得为"未来可能"预留投机性抽象、扩展点、配置开关或未被任何调用方使用的公共 API。评审必须重点复核：仅一处使用的抽象基类/接口、可被 JDK/Spring 既有工具替代的自研封装、重复的参数化与分支、冗余中间层，以及新增的抽象层、缓存、反射链路、生命周期钩子与并发模型；一经发现必须删除，或由作者在 PR 中给出必要性证明（必要性、替代方案、可回滚方式），否则不得合入。
9. 能力完备性对齐官方特性（不欠实现）：对中间件/组件的封装必须覆盖其官方核心能力；确不支持时，必须按固定三列表格（不支持能力 | 原因 | 替代方案）登记在模块 `AGENTS.md`，由手册引用。评审必须重点复核各 `leaf-base-<组件>` 模块是否缺失官方特性（如 `leaf-base-nacos`、`leaf-base-debezium`）。
10. 安全与合规：新增或升级依赖必须确认无已知高危 CVE，且许可证允许在项目 `LICENSE`（GPL-2.0）下分发；结论写入 PR。不得引入来源不明或已停止维护的依赖。
11. **禁止以偏代全的证据链**：任何"验证通过""已全部修复""行为一致"的结论，必须能指出**覆盖范围的边界**——列出未覆盖的实现/分支/输入，或说明为何可穷举。凡结论依赖"抽查若干个就推断整体"，须显式写为"未验证项清单"，不得表述为已确认。适用于：条件子类分派、错误码映射、配置键清单、模块能力边界、目录一致性核对。
12. **第三方库的语法/解析语义不得凭直觉假设**：涉及 SQL 解析、表达式树、序列化、反射匹配、注解处理的改动，必须先以最小可执行样例（如直接解析目标语句并打印节点类型与关键属性）确认真实行为，并把结论写入 PR；不得依据"类名/方法名看起来如此"或框架惯例推断。典型陷阱：否定语义被放在 `isXxx()` 而非操作符字符串中、重载方法按参数类型打分择优而非按名称唯一匹配。

## 开发流程与质量门禁

1. **分支**：按版本开发，分支名 `dev<版本号>`，版本号以根 POM `<version>` 为准（当前 `4.4.0-SNAPSHOT` → `dev4.4.0`）；PR 目标为当前版本分支，而非 `master`。
2. **提交信息**：`类型(范围): 简述`，类型取 `feat`/`fix`/`docs`/`refactor`/`test`/`chore`。
3. **PR 必须说明**：变动动机、影响范围、是否涉及接口或配置键变更、本地验证命令与结果、兼容性策略；破坏性变更另附原则 II 要求的迁移说明。
4. **提交前检查清单**：
   - `mvn clean install -DskipTests` 通过（ErrorProne + NullAway 无错误）；
   - 受影响模块测试通过（`mvn test -pl <module> -am`），覆盖与风险等级匹配（单元 / Spring Boot 集成 / 冒烟）；
   - 仅改目标模块；跨模块须说明原因与最小影响面；
   - **未被"顺手修改"波及**：`git diff` 逐文件核对，确认改动文件清单与预期一致；被回退/未纳入的文件确实无遗留 diff（用 `git diff --stat -- <path>` 验证为空）；
   - **实现与断言未同批漂移**：如本次同时改了实现与测试，逐条说明每个断言改动的理由；若无法说明，视为测试为缺陷背书，须回退断言并修复实现；
   - **关键断言已反向验证**：列出至少一处"改回旧实现即失败"的验证记录（变异测试、临时回退或明确的失效条件说明）；
   - **存在真实执行路径验证**：涉及 SQL/AOP/事务/配置装配的改动，已附真实执行命令与结果（见原则 VI）；
   - **外部库语义已实证**：涉及解析/反射/重载匹配的改动，已附最小样例的输出（见附加约束 §12）；
   - 已逐条核对原则 II（公共 API/配置键/异常语义未被无意改变；改写既有逻辑时已提供等价性证明）、IV（新增配置项已补 `additional-spring-configuration-metadata.json`）、IX（文档与规则未出现第二份事实源）、X（运行时默认值与可观测信号已登记）；
   - 已逐条核对附加约束 §8（无过度设计/过度实现）、§9（能力边界已按三列表格登记）、§10（依赖安全与许可证已确认）、§11（结论已标注未覆盖范围）；
   - 无真实服务器信息与凭据、无调试残留、无 `System.out`。
5. **新增模块检查清单**：目录与 artifactId 一致、已注册根 `<modules>`、包前缀符合 §VII 映射表、交付集与文档齐备（见原则 I）、聚合门面纳入或排除理由已登记（见原则 I）、依赖方向正确、可选集成依赖已标 `optional`/`provided`、装配方式已登记（见原则 I）。
6. **CI 门禁**：CI 必须在 `dev<版本号>` 分支运行与 §4 同构的检查（`mvn clean install -DskipTests` + 受影响模块测试）；CI 分支与参数不得与当前版本脱节，未通过的变更不得合入。
7. **发布与版本**：框架版本遵循语义化版本——MAJOR 破坏性变更、MINOR 新增能力、PATCH 修复；`SNAPSHOT` 只存在于版本开发分支。废弃 API 必须标注 `@Deprecated`、给出替代方案与计划移除版本，且至少保留一个 MINOR 周期。发布前必须同步根 `README.md` 版本表与 `docs/开发手册.md` 索引。
8. **已知偏差**：现状与上述规范不一致处集中登记如下；每条偏差在对应模块 `AGENTS.md` 登记（文档类偏差登记在根 `AGENTS.md` 或 `README.md`），**触碰相关代码时必须一并收敛，不得作为新代码的模仿对象**；新增偏差须在本表追加并说明原因。

| 编号 | 偏差 | 处置 |
| --- | --- | --- |
| D-1 | `leaf-base-statemachine` 残留 JUnit 4（`org.junit.Test`/`Assert`），存在用例被静默跳过的风险 | 触碰该模块时迁移到 JUnit 5，并在模块 `AGENTS.md` 登记迁移状态 |
| D-2 | `leaf-base-manticore` 仅有 `package-info.java`，无 `AGENTS.md` 与手册 | 触碰时按原则 I 交付集补齐；确需删除的，按原则 VIII 走必要性证明 |
| D-3 | `leaf-framework` 在 24 个 `leaf-base-*` 模块中只聚合 18 个，排除项未登记理由 | 按原则 I 为每个排除项补 POM 注释与 README 说明 |
| D-4 | 部分包缺少 `package-info.java`，空值策略与 NullAway `AnnotatedPackages=cn.maple` 表述不完全一致 | 触碰时按原则 V 补齐：新增包用 `@NullMarked`，保留 `@NullUnmarked` 的历史包在模块 `AGENTS.md` 登记 |
| D-5 | 根 `README.md` 版本表与模块表、`docs/开发手册.md` 索引存在与根 POM/实际目录不一致的内容（含指向不存在文件的链接），且缺 `leaf-base-nacos`、`leaf-base-dubbo-nacos-sentinel` 手册 | 触及这些文档时按原则 IX 同步版本、模块数与索引，删除失效链接并补齐缺失手册 |
| D-6 | `GXCondition` 子类的 `getFieldOriginalValue()` 承担注入检测 + `escapeSql`/`escapeSqlForLike` 转义 + 字面量渲染三件事；曾以"值语义统一"为名改为返回裸值，等价于删除安全能力（已回退） | 该方法的字面量语义为契约，改动按原则 II 等价性证明处理；`assemblyUpdateWrapper` 需要可绑定值时应改用 `getFieldValue()`，不得改上游语义 |
| D-7 | `GXConditionJsonEQ#getOp()` 返回 `"="` 但 `getFieldValue()` 返回带引号字面量，与其余 `=` 语义条件不一致；`GXConditionFuncJson{Contains,Overlaps,Search}#getOp()` 返回字段名而非谓词 | 按字符串操作符分派时必须显式排除这些实现（参考 `GXDBCommonUtils#assemblyUpdateWrapper`）；未来若收紧 `getOp()` 需按原则 II 处理 |
| D-8 | jsqlparser 5.4 将 `NOT LIKE` / `NOT SIMILAR TO` 的否定放在 `LikeExpression#isNot()`，`getStringExpression()` 恒为 `LIKE` | 遍历表达式树时必须读取 `isXxx()` 而非只看操作符字符串（见 `CR-20261211-068`）；新增谓词处理须附最小解析样例 |
| D-9 | `checklists/` 为只读门禁，但历史 `tasks.md` 曾遗留要求"更新清单条目数"的死任务，无法执行也无法完成 | 新增任务前先确认操作在规则内可行且目标存在；确认无效的任务按 `task` 类型 CR 归档为无效并清除，不得长期挂在 active 列表 |

## Governance

- 本宪法优先于其它开发约定；`docs/` 手册、模块 `AGENTS.md` 与工具规则是其细化，冲突以宪法为准，细化规则只能更严，不得更松。
- 根 `AGENTS.md` 只承载路由与常驻红线摘要，**不构成独立规则来源**：新增或修改规则一律写入本宪法，不得只写进 `AGENTS.md`；修订本宪法时须同步核对根 `AGENTS.md` 的红线是否仍然准确。
- 评审按原则与附加约束逐条校验，并在 PR 中记录结论，重点复核"稳定契约优先""统一响应与统一异常""测试与静态检查门槛""目录结构稳定""文档与规则维护"。
- **评审必须独立复核证据，不得采信实现者的结论**：一审"实现有没有删功能/改语义"（对照 `git diff` 逐项比对原则 II 的等价性证明），二审"测试有没有为改动背书"（检查实现与断言是否同批漂移、关键断言是否可失效），三审"结论的覆盖边界"（附加约束 §11）。三项任一无法回答即不得判定通过。
- **发现既有实现语义可疑时，先判定责任域**：若缺陷位于上游方法（如返回值不适合新调用点），正确修复点是**调用方选对方法**或**上游按等价性证明变更**；不得通过重写下游断言或放宽上游契约来"消除"问题。
- 修订流程：提出动机 → 影响面分析（模块、公共契约、下游兼容性、目录结构）→ 更新本文件与相关 `AGENTS.md`/手册 → 在 PR 中记录。
- 版本语义：**MAJOR** 移除或重定义原则、引入不兼容约束；**MINOR** 新增原则/章节或实质性扩展；**PATCH** 措辞澄清与非语义修正。
- 违规处置：违反本宪法且未在 PR 中按相应条款（附加约束 §8 或原则 VIII）给出必要性证明的变更一律回滚。
- 复杂度证明按附加约束 §8 执行。
- 运行时指导以根 `README.md`、`docs/` 手册与模块 `AGENTS.md` 为准；宪法只约束"什么不可妥协"。

## 修订记录

| 版本 | 日期 | 类型 | 变更 |
| --- | --- | --- | --- |
| 2.1.0 | 2026-12-11 | MINOR | 原则 II 增加等价性证明、禁止删除安全能力、禁止并行同义 API、分派前须枚举全部实现；原则 VI 增加"测试不得为改动背书""断言须可反向验证""须复跑既有测试""不得以单测替代真实执行路径"；附加约束新增 §11 证据覆盖边界、§12 第三方库语义须实证；提交前清单增加 5 项对应检查；Governance 增加三审制与责任域判定；新增偏差 D-6~D-9 |
| 2.0.0 | 2026-12-10 | MAJOR | 原则 IV 删除配置源显式开关方案及 D-5 偏差；双配置源统一按类路径条件互斥，编译期依赖 `leaf-base-nacos` 的模块须说明 local 变体不可达 |
| 1.10.0 | 2026-12-09 | MINOR | 原则 IV 扩展敏感信息范围：真实服务器信息与外部测试凭据不得写入可提交文件，只允许环境变量或本地未跟踪文件注入；流程检查项同步 |
| 1.9.0 | 2026-12-09 | MINOR | 原则 II 禁止以顺手重构改变既有实现逻辑与代码组织，确需变更须给出问题、影响、替代方案、回滚与收益论证；原则 VIII 明确结构变更与逻辑变更的适用边界 |
| 1.7.0–1.8.1 | 2026-12-09 | MINOR/PATCH | 新增原则 IX/X、附加约束 §10、CI 与发布、D-1~D-5；补依赖作用域、装配方式、配置键登记、`@NullMarked` 默认；VI/IX 补性能与注释规则；压缩重复表述与修订记录 |

更早版本（1.5.0–1.6.2，2026-12-01）的修订说明见 Git 历史，不再在正文展开。

**Version**: 2.1.0 | **Ratified**: 2026-10-21 | **Last Amended**: 2026-12-11
