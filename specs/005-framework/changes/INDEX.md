# 变更索引

| 编号 | 类型 | 状态 | 影响 | 标题 | 日期 |
| --- | --- | --- | --- | --- | --- |
| CR-20261125-009 | clarification | applied | `spec.md`（原 Clarifications） | 005-framework-module-audit 澄清会话归档 | 2026-10-22 |
| CR-20261125-010 | converge | applied | `tasks.md#T047` ~ `T069` | 005-framework-module-audit 收敛阶段归档 | 2026-11-25 |
| CR-20261126-050 | task | applied | `plan.md`；`quickstart.md`；`data-model.md`；`research.md`；`contracts/review-report-schema.md`；`checklists/report-checks.ps1` | 005-framework-module-audit 废弃报告契约与校验脚本并清理引用 | 2026-11-26 |
| CR-20261126-052 | task | applied | 无 spec 变更；`util/cglib/GXCglibUtils.java` | GXCglibUtils 补齐 Map 填充健壮性、批量拷贝语义与 API 文档 | 2026-11-26 |
| CR-20261126-053 | bugfix | applied | 无 spec 变更；`util/cglib/GXBeanCopierCache.java`；`audit/GXPerformanceBudgetAuditTest.java` | GXBeanCopierCache 改为 ClassValue 缓存，修复 F-16 缓存实际失效 | 2026-11-26 |
| CR-20261126-055 | bugfix | applied | 无 spec 变更；`util/GXCommonUtils.java` | GXCommonUtils 修复异常透传、静态方法与可变参数反射、map 字符串解析，并关闭 F-16 剩余项 | 2026-11-26 |
| CR-20261126-056 | bugfix | applied | 无 spec 变更；`util/GXCommonUtils.java`；`util/GXMethodCacheKeyUtils.java`；`util/cglib/GXCglibUtils.java`；`util/cglib/GXBeanCopierCache.java`；`leaf-base-rabbitmq/pom.xml` | 评审修复：撤回 fillBean 过度捕获、修复可变参数数组透传、校正文档与死条件 | 2026-11-26 |
| CR-20261126-057 | bugfix | applied | 无 spec 变更；`convert/GXCGLibDataConvert.java` | GXCGLibDataConvert 的 BeanCopier 缓存改为 ClassValue，修复与 F-16 同根因的缓存失效 | 2026-11-26 |
| CR-20261126-058 | bugfix | applied | 无 spec 变更；`util/GXCommonUtils.java`；`convert/GXCGLibDataConvert.java`；`util/cglib/GXBeanCopierCache.java`；`util/cglib/GXCglibUtils.java` | 第二轮评审修复：反射实参对齐、配置读取静默降级、两个弱键缓存改 ClassValue 与文档订正 | 2026-11-26 |
| CR-20261210-066 | bugfix | applied | 无 spec 变更；`properties/GXLocalAppEnvironmentProperties.java` | 修复空 prefix 注解阻塞框架 clean 构建（条件类值语义改动已回退） | 2026-12-10 |
| CR-20261214-067 | bugfix | applied | `spec.md#F-05`；`filter/GXHTMLFilter.java`；`util/GXCurrentRequestContextUtils.java` | 修复 XSS 消毒链路的字符丢失与转义错误 | 2026-12-14 |
| CR-20261214-068 | bugfix | applied | `spec.md#F-03/F-07`；`service/impl/GXSensitiveFieldDeEncryptServiceImpl.java`；`handler/GXExceptionHandler.java` | 敏感数据去除硬编码默认密钥、补齐失败可观测性并收敛异常响应文案 | 2026-12-14 |
| CR-20261214-069 | bugfix | applied | `spec.md#F-01/F-02/F-14/F-15`；`config/GXAsyncConfig.java` 等 6 个文件 | 修复上下文传播、MDC 清理、限流有界、上传无状态与生产 assert | 2026-12-14 |
| CR-20261214-070 | task | applied | `spec.md#F-04/F-21`；配置元数据；`docs/leaf-base-framework开发手册.md`；`AGENTS.md` | 配置元数据补登记与模块手册纠偏 | 2026-12-14 |
| CR-20261214-071 | bugfix | applied | `spec.md#F-05`（关联）；`filter/GXXssHttpServletRequestWrapper.java` | 修复 XSS 包装器的非法 JSON 回退与请求头过度转义 | 2026-12-14 |
| CR-20261214-072 | bugfix | applied | `spec.md#F-05`（关联）；`filter/GXXssHttpServletRequestWrapper.java`；`filter/GXXssFilter.java` | XSS 包装器的长度一致性、大报文内存边界与 ThreadLocal 生命周期 | 2026-12-14 |
| CR-20261219-075 | bugfix | applied | 无 spec 变更；`util/cglib/GXCglibUtils.java`；`converter/GXCGLibDataConvertTest.java` | 修复 fillBean 以属性名作为 Converter context 导致 set 前缀属性泛型转换失效，补充 API 边界 Javadoc | 2026-12-19 |
| CR-20261219-076 | bugfix | applied | 无 spec 变更；`util/GXCommonUtils.java`；`util/GXEventPublisherUtils.java`；`audit/GXEventContractAuditTest.java`；对应单测 | 修复 convertStrToTarget ReDoS、日志敏感值泄露、配置/转换边界一致性与事件注册弱身份缓存 | 2026-12-19 |
| CR-20261219-077 | bugfix | applied | 无 spec 变更；`util/GXSpELToolUtils.java`；`util/GXMdcThreadUtils.java`；对应单测 | 修复 SpEL 方法调用重载误分派/非法表达式异常/日志泄露/缓存键身份问题，加固 MDC 上下文快照与包装器一致性 | 2026-12-19 |
| CR-20261219-078 | bugfix | applied | 无 spec 变更；`util/GXSpringContextUtils.java`；`util/GXCurrentRequestContextUtils.java`；对应单测 | 修复关闭上下文异常语义与 getBeans 可变性，重写 filterXSS/isValidParameter 为线性实现、限流队列有界化、IP 校验去 DNS 与日志脱敏 | 2026-12-19 |
| CR-20261219-079 | bugfix | applied | 无 spec 变更；`wrapper/mdc/*`；对应单测；`leaf-base-framework/AGENTS.md` 边界第 3 条 | 补齐 ForkJoinPool invokeAny/构造器、消除 ThreadPoolExecutor 双重包装、移除冗余覆写与告警抑制并完善包装器测试 | 2026-12-19 |
| CR-20261219-080 | bugfix | applied | 无 spec 变更；`util/GXResultUtils.java`；`util/GXTokenManagerUtils.java`；`util/GXTraceIdContextUtils.java`；对应单测 | 修复错误响应透传异常消息与丢失业务 data、Token 校验 fail-open 与空载荷/日志问题、TraceId 控制字符校验与文档 | 2026-12-19 |
| CR-20261219-081 | bugfix | applied | 无 spec 变更；`wrapper/mdc/GXMdcWrapperForkJoinPool.java` | 修复 JDK 25 API 下 invokeAll(Collection) 受检异常导致的编译失败，补记 MDC 包装器代码删除清单 | 2026-12-19 |
| CR-20261219-082 | bugfix | applied | 无 spec 变更；`util/GXValidatorUtils.java`；`util/GXValidatorUtilsTest.java` | 校验错误消息移除敏感原值、修正 `{fieldName}` 与属性占位符插值、同字段多约束聚合、null groups 兼容与类级 key 统一 | 2026-12-19 |
| CR-20261219-083 | task | applied | 无 spec 变更；`leaf-base-framework/AGENTS.md` | 模块 AGENTS.md 边界章节收敛为「已知边界与取舍」，删除与手册/Javadoc 重复条目并修复重复编号 | 2026-12-19 |
| CR-20261219-084 | bugfix | applied | 无 spec 变更；`util/GXAuthCodeUtils.java`；`util/GXAuthCodeUtilsTest.java`；`leaf-base-framework/AGENTS.md` | 修复默认 locale 下无过期令牌失效与空参数返回不对称，加固签名比较与令牌字符集校验，补齐 Javadoc 并登记格式层安全边界 | 2026-12-19 |
| CR-20261219-085 | bugfix | applied | 无 spec 变更；`util/GXAuthCodeUtils.java` | 移除 GXAuthCodeUtils 的 SLF4J 静态日志依赖，修复独立运行类初始化失败 | 2026-12-19 |
| CR-20261219-086 | bugfix | applied | 无 spec 变更；`leaf-base-framework/pom.xml`；`leaf-base-datasource/pom.xml`；`leaf-base-rabbitmq/pom.xml`；`leaf-base-webclient/pom.xml`；`leaf-base-eureka-server/pom.xml` | 修复下游依赖树泄漏 spring-boot-starter-logging 导致的 logback/log4j-to-slf4j 日志桥接冲突 | 2026-12-19 |
| CR-20261219-087 | bugfix | applied | 无 spec 变更；`leaf-base-framework/pom.xml` | 补齐 spring-boot-starter-aspectj 的 spring-boot-starter-logging 排除，关闭下游日志桥接冲突路径 | 2026-12-19 |
| CR-20261219-088 | bugfix | applied | 无 spec 变更；`convert/GXCGLibDataConvert.java`；`convert/GXHutoolDataConvert.java`；`convert/GXDataConvertSupport.java`；对应单测 | 修复两转换器目标接口兼容、集合空值/不可比较元素、Optional 与继承泛型、GXDict 子类、Bean→Map 泛型及跨转换器规则分裂 | 2026-12-19 |
| CR-20261219-089 | bugfix | applied | 无 spec 变更；`convert/GXDataConvertSupport.java`；`convert/GXCGLibDataConvert.java`；`convert/GXHutoolDataConvert.java`；对应单测 | 转换器安全日志、全时间类型时间戳一致、Dict/JSONObject 归一化、嵌套 Map→Bean 校验异常、EnumSet/EnumMap 与队列边界、元数据优先级、枚举序号校验及 Javadoc | 2026-12-19 |
| CR-20261219-090 | bugfix | applied | 无 spec 变更；`util/GXCommonUtils.java`；`util/GXCommonUtilsTest.java` | 统一 convertSourceToTarget/convertStrToTarget 的时间戳与枚举转换规则，修复 map 风格字符串首尾空白检测 | 2026-12-19 |
| CR-20261225-091 | bugfix | applied | 无 spec 变更；`validator/GXValidateCallRemoteServiceValidator.java`；`annotation/GXValidateCRS.java`；`service/GXCallRemoteValidateService.java`；`validator/package-info.java`；`validator/group/package-info.java`；对应单测；模块 `AGENTS.md`；`docs/leaf-base-framework开发手册.md` | 远程服务校验器异常透传与消息脱敏、真实 Bean Validation 路径测试、Javadoc/手册纠偏与 `@NullMarked` 迁移 | 2026-12-25 |
| CR-20261225-092 | bugfix | applied | 无 spec 变更；`handler/GXExceptionHandler.java`；`validator/GXValidateCallRemoteServiceValidator.java`；`annotation/GXValidateCRS.java`；`service/GXCallRemoteValidateService.java`；对应单测；模块 `AGENTS.md`；`docs/leaf-base-framework开发手册.md` | CR-091 评审修复：HV 包装异常解包、初始化状态与诊断文案、测试/文档/空值契约闭环 | 2026-12-25 |
| CR-20261226-093 | bugfix | applied | 无 spec 变更；`aspect/GXBusinessLogAspect.java`；`listener/GXApplicationStartedListener.java`；`annotation/*`；对应单测；模块 `AGENTS.md`；`docs/leaf-base-framework开发手册.md` | annotation 包契约修复：代理注解解析、默认解密方法名、空白权限项过滤与注解 Javadoc/手册补齐 | 2026-12-26 |
| CR-20261226-094 | bugfix | applied | 无 spec 变更；`aspect/GXValidateRequestParamAspect.java`；对应单测；模块 `AGENTS.md`；`docs/leaf-base-framework开发手册.md` | GXValidateRequestParamAspect 复用容器 Validator、错误聚合对齐、目标解析与边界文档 | 2026-12-26 |
| CR-20261226-097 | bugfix | applied | 无 spec 变更；`constant/*`（6 个常量类与 `package-info.java`）；新增 `constant/GXDataSourceConstantTest.java`；模块 `AGENTS.md`；`docs/leaf-base-framework开发手册.md` | constant 包契约修复：条件映射只读化与数值精度、`@NullMarked` 迁移与常量 Javadoc 补齐 | 2026-12-26 |
| CR-20261226-098 | bugfix | applied | 无 spec 变更；`config/*`（5 个 package-info 与 9 个类型、新增 `support/GXCachingConfigurerAutoConfiguration.java`）；`AutoConfiguration.imports`；`annotation/GXEnableLeafFramework.java`；对应单测（新增 5 类、补充 2 类）；模块 `AGENTS.md`；`docs/leaf-base-framework开发手册.md` | config 包核对与修复：缓存配置器自动装配、校验器/JSON 条件解耦、CORS 与过滤器定序、启动任务加固及 `@NullMarked` 迁移 | 2026-12-26 |
| CR-20261226-099 | bugfix | applied | 无 spec 变更；`web/*`（advice/config/interceptor/support 共 14 个文件含 4 个 `package-info.java`）；对应单测（新增 3 类、补充 5 类）；模块 `AGENTS.md`；`docs/leaf-base-framework开发手册.md` | web 包核对与修复：请求体序列化容错、响应 Cookie 密钥边界、部署环境 403、容器化 Bean 获取与自定义参数解析器注册及 `@NullMarked` 迁移 | 2026-12-26 |
| CR-20261226-100 | bugfix | applied | 无 spec 变更；`wrapper/mdc/*`（3 个文件）；对应单测（3 类）；模块 `AGENTS.md` | wrapper/mdc 包核对修复：消除 TaskExecutor 双重包装、登记 JDK 21 基线及更高版本 ForkJoinPool 继承入口边界、补齐测试与 `@NullMarked` 迁移 | 2026-12-26 |
| CR-20261226-101 | bugfix | applied | 无 spec 变更；`util/*`（9 个工具类）、`util/manticore/*`（3 个文件）；对应单测（新增 6 类、补充 2 类）；模块 `AGENTS.md`；`docs/leaf-base-framework开发手册.md` | util 包核对修复：签名密钥日志脱敏、缓存键空配置容错、Cookie 控制字符与容器下发、Manticore 重试中断与 parseJson 修正、日志 Throwable 一致性及测试补强 | 2026-12-26 |
