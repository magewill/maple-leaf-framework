# 变更索引

| 编号 | 类型 | 状态 | 影响 | 标题 | 日期 |
| --- | --- | --- | --- | --- | --- |
| CR-20261125-032 | clarification | applied | `spec.md`（原 Clarifications） | 016-rabbitmq-module-audit 澄清会话归档 | 2026-10-25 |
| CR-20261125-033 | converge | applied | `tasks.md#T070` ~ `T090` | 016-rabbitmq-module-audit 收敛阶段归档 | 2026-11-25 |
| CR-20261125-034 | task | applied | `tasks.md#T001` ~ `T069` | 016-rabbitmq-module-audit 执行记录与实施期新增修复归档 | 2026-11-25 |
| CR-20261126-051 | task | applied | `plan.md`；`quickstart.md` | 016-rabbitmq-module-audit 清理报告引用 | 2026-11-26 |
| CR-20261126-054 | bugfix | applied | 无 spec 变更；`pom.xml`；`properties/GXRabbitMQProperties.java`；`config/GXRabbitMQConfig.java`；`service/impl/GXQueueDeclarationConcurrencyTest.java` | 适配 Spring Boot 4.2 的 AMQP 模块拆分，恢复 leaf-base-rabbitmq 编译并稳定并发用例 | 2026-11-26 |
| CR-20261127-055 | task | applied | `leaf-base-rabbitmq` 全部代码与测试；`pom.xml`；`AGENTS.md`；`docs/leaf-base-rabbitmq开发手册.md` | leaf-base-rabbitmq 迁移到 AMQP 1.0 协议（Spring Boot 4.2 + ProtonJ2 + 管理 API 拓扑） | 2026-11-27 |
| CR-20261202-059 | task | applied | `plan.md`；`contracts/config-source-contract.md`；`data-model.md`；`quickstart.md`；`research.md`；`leaf-base-rabbitmq` 配置来源实现与测试 | 移除 `maple.framework.rabbitmq.config-source`，恢复类路径判定配置来源 | 2026-12-02 |
| CR-20261202-060 | task | applied | `plan.md`；`contracts/config-source-contract.md`；`data-model.md`；`quickstart.md`；`research.md`；`leaf-base-rabbitmq` 删除启动期后处理器 | 删除 `GXRabbitMQEnvironmentPostProcessor` 及其注册与测试 | 2026-12-02 |
