# 历史索引

本目录只做索引；实际任务、执行记录与验证结论写入 `tasks-YYYY-MM-DD.md`。

| 文件 | 日期 | 内容 |
| --- | --- | --- |
| [tasks-2026-11-25.md](./tasks-2026-11-25.md) | 2026-11-25 | 已完成任务归档（69 条） |
| [tasks-2026-12-10.md](./tasks-2026-12-10.md) | 2026-12-10 | CR-20261210-066 GXCondition 子类契约与值语义修复；含 clean 构建验证 |
| [tasks-2026-12-14.md](./tasks-2026-12-14.md) | 2026-12-14 | CR-067~070 优先级修复批次（XSS、敏感数据/异常、上下文与资源、元数据与手册）；含反向验证记录 |
| [tasks-2026-12-19.md](./tasks-2026-12-19.md) | 2026-12-19 | CR-20261219-075~090：GXCglibUtils、GXCommonUtils、GXEventPublisherUtils、GXSpELToolUtils、GXMdcThreadUtils、GXSpringContextUtils、GXCurrentRequestContextUtils、wrapper/mdc（含跨 JDK 编译修复）、GXResultUtils、GXTokenManagerUtils、GXTraceIdContextUtils、GXValidatorUtils 评审修复，AGENTS.md 边界章节收敛，GXAuthCodeUtils 修复加固（含移除 SLF4J 静态日志依赖）、POM 日志桥接排除修复与 spring-boot-starter-aspectj 的 logging 排除（CR-087）、GXCGLibDataConvert/GXHutoolDataConvert 转换一致性/泛型/目标类型修复（CR-088）及安全日志/时间类型一致性/嵌套 Bean 异常语义完善（CR-089）、GXCommonUtils 时间/枚举统一转换规则与 map 风格空白修复（CR-090）；含反向验证记录 |
| [tasks-2026-12-25.md](./tasks-2026-12-25.md) | 2026-12-25 | CR-20261225-091/092 validator 包异常脱敏/透传与评审修复（HV 包装解包、初始化状态、空值契约、测试与文档闭环）；含反向验证记录 |
| [tasks-2026-12-26.md](./tasks-2026-12-26.md) | 2026-12-26 | CR-20261226-093 annotation 包契约修复（代理注解解析、默认解密方法名、空白权限过滤、注解元数据/Javadoc 与手册纠偏）、CR-20261226-094 GXValidateRequestParamAspect 修复（容器 Validator 复用、错误聚合、目标解析与边界文档）、CR-20261226-097 constant 包契约修复（条件映射只读化与小数精度、`@NullMarked` 迁移、常量 Javadoc 与边界登记）、CR-20261226-098 config 包核对与修复（缓存配置器自动装配、校验器/JSON 解耦、CORS/过滤器定序、启动任务加固、`@NullMarked` 迁移与手册重写）、CR-20261226-099 web 包核对与修复（请求体序列化容错、响应 Cookie 密钥边界、部署环境 403、容器化拦截器/参数解析器获取、`@NullMarked` 迁移与手册新增 3.9）、CR-20261226-100 wrapper/mdc 包核对修复（TaskExecutor 双重包装消除、JDK 21 基线及更高版本 ForkJoinPool 继承入口边界登记、测试补强与 `@NullMarked` 迁移，JDK 21 基线复测）、CR-20261226-101 util 包核对修复（签名密钥日志脱敏、缓存键空配置容错、Cookie 控制字符与容器下发、Manticore 重试中断与 parseJson 修正、日志 Throwable 一致性与测试补强）、CR-20261226-102 api 包核对修复（反射/转换异常透传、单条与分页转换路径统一、字段列表元素转换、分页结果与内部默认值加固、静态绑定键防冲突与 `@NullMarked` 迁移）、CR-20261226-103 code 包核对修复（SMS_SEND_FAILURE 改独立错误码 0x590、状态码契约 Javadoc/段位与业务码边界登记、GXResultUtils 通用 GXResultStatusCode 重载、测试补强与 `@NullMarked` 迁移）、CR-20261226-104 ddd 包核对修复（契约 Javadoc/边界登记、`@GXDomainEntity` 补 `@Documented` 与装配语义、`GXDomainEventPublisher` 默认消息 ASCII 化、`publisher` `@NullMarked` 迁移、ddd 测试补强）；含反向验证记录 |
