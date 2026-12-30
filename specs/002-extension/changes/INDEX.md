# 变更索引

| 编号 | 类型 | 状态 | 影响 | 标题 | 日期 |
| --- | --- | --- | --- | --- | --- |
| CR-20261125-001 | clarification | applied | `spec.md#FR-001` ~ `FR-018` | 002 澄清会话归档 | 2026-10-21 |
| CR-20261125-002 | converge | applied | `tasks.md#T031` ~ `tasks.md#T038` | 002 收敛阶段归档 | 2026-11-25 |
| CR-20261225-092 | bugfix | applied | `spec.md#FR-003`、`FR-020`、`SC-009`、Edge Cases；`contracts/coordinate.md` §1/§3.2；`contracts/executor-api.md` §2 | 扩展坐标空白段校验、注册原子预检与兜底查找去重 | 2026-12-25 |
| CR-20261225-093 | task | applied | CR-20261225-092 评审发现项；`spec.md#FR-010`、`FR-011`、`FR-020`；`contracts/coordinate.md` §1/§3.2；`contracts/executor-api.md` §2/§4.1；`contracts/autoconfiguration.md` §3/§4 | Review Follow-up：并发锁、ASCII 诊断、文档与测试补强 | 2026-12-25 |
| CR-20261225-094 | task | applied | CR-20261225-093 锁设计复审；`spec.md#FR-011`、`FR-013`、`FR-014`、`FR-019`；`contracts/coordinate.md` §3.3；`contracts/autoconfiguration.md` §2/§3 | 扩展仓库锁收口、批量原子发布与读取快照隔离 | 2026-12-25 |
| CR-20261225-095 | task | applied | CR-20261225-094 后续残留项；`spec.md#FR-011`、`FR-017`；`contracts/coordinate.md` §4；`contracts/autoconfiguration.md` §3 | 引导注册幂等并发保护、值对象序列化加固与手册残留修正 | 2026-12-25 |
| CR-20270102-105 | task | applied | `spec.md#FR-002`、`FR-003`、`FR-010`、`FR-013`、`FR-014`、`FR-018`；`contracts/executor-api.md` §4.1；`contracts/extension-annotation.md` §3；`contracts/coordinate.md` §3/§4；模块 AGENTS 与手册 | 诊断信息、注册冲突一致性与仓库快照完善，空值标注迁移与模块手册重写 | 2027-01-02 |
