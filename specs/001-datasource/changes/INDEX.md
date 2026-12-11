# 变更索引

| 编号 | 类型 | 状态 | 影响 | 标题 | 日期 |
| --- | --- | --- | --- | --- | --- |
| CR-20261125-003 | converge | applied | `tasks.md#T046` ~ `T128` | 001 收敛阶段归档 | 2026-10-29 |
| CR-20261125-004 | task | applied | `tasks.md#T129` ~ `T132` | 001 Architecture Guard Apply 归档 | 2026-10-29 |
| CR-20261210-065 | bugfix | applied | `contracts/listener-callback.md`、`contracts/event-payload.md` | 修复监听条件载荷与隔离边界 | 2026-12-10 |
| CR-20261210-067 | bugfix | applied | `util/GXDBCommonUtils.java`（`assemblyUpdateWrapper`）；`it/`（新增双配置源条件 IT） | 修复 update-wrapper 条件绑定并补 local/Nacos 条件 IT | 2026-12-10 |
| CR-20261211-068 | bugfix | applied | `aspect/mybatis/GXMyBatisPlusUpdateEntityAspect.java` | 修复 NOT LIKE 被发布为 LIKE 的操作符反转 | 2026-12-11 |
| CR-20261211-069 | bugfix | applied | `listener/GXMyBatisBaseListener.java`、`aspect/mybatis/support/GXReadOnlyPayloadUtils.java`、`docs/leaf-base-datasource开发手册.md#3.3.5`、`it/MyBatisListenerIT.java` | 修复只读载荷在回调入口被复制为可变 Dict，并声明 upsert 能力边界 | 2026-12-11 |
| CR-20261211-070 | clarification | applied | `spec.md#FR-021` ~ `FR-026`、`contracts/event-payload.md`、`contracts/listener-callback.md` | 澄清单条 upsert 事件的覆盖范围与语义 | 2026-12-11 |
| CR-20261211-071 | task | applied | `spec.md#Acceptance Scenarios 7`、`plan.md#2/3/4/6`、`changes/CR-20261211-070.md`、`history/tasks-2026-12-11.md` | 评审修正后的设计文档与记录订正 | 2026-12-11 |
