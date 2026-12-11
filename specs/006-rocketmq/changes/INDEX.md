# 变更索引

| 编号 | 类型 | 状态 | 影响 | 标题 | 日期 |
| --- | --- | --- | --- | --- | --- |
| CR-20261125-011 | clarification | applied | `spec.md`（原 Clarifications） | 006-rocketmq-module-audit 澄清会话归档 | 2026-10-22 |
| CR-20261125-012 | converge | applied | `tasks.md#T046` ~ `T056` | 006-rocketmq-module-audit 收敛阶段归档 | 2026-11-25 |
| CR-20261126-039 | task | applied | `review-report.md` | 006-rocketmq-module-audit 废弃审查报告产物 | 2026-11-26 |
| CR-20261202-061 | task | applied | `spec.md#FR-017`；`plan.md`；`research.md#D-01`~`D-03`；`contracts/config-source-contract.md`；`quickstart.md`；`leaf-base-rocketmq` 的 `properties/**`、`GXRocketMQConfigPropertiesTest`、`AGENTS.md`；`docs/leaf-base-rocketmq开发手册.md` | 删除配置源显式开关死代码并同步文档 | 2026-12-02 |
| CR-20261202-062 | task | applied | `leaf-base-rocketmq` 的 `GXRocketMQLocalConfigSourceIT`、`GXRocketMQNacosConfigSourceIT`、`src/test/resources/it/rocket-mq.yml` | 新增 local / nacos 配置源的真实服务集成测试 | 2026-12-02 |
| CR-20261211-069 | task | applied | `tasks.md`（清除死任务 T045） | 归档 006-rocketmq 的死任务 T045 | 2026-12-11 |
| CR-20261211-072 | bugfix | applied | `leaf-base-rocketmq` 的 `src/test/resources/it/rocket-mq.yml`、`GXRocketMQLocalConfigSourceIT`、`GXRocketMQNacosConfigSourceIT`；`docs/leaf-base-rocketmq开发手册.md` §2.1、§2.2 | 真实环境核查 local/nacos 配置源：补 ACL 凭据注入、修正手册配置键层级 | 2026-12-11 |
| CR-20261211-073 | bugfix | applied | `leaf-base-rocketmq` 的 `GXCdcEvent`、`GXCdcEventTest`、`GXRocketMQRealCdcIT`、`pom.xml`；`contracts/cdc-dispatch-contract.md` | 修复 CDC 事件可变性与契约矛盾，CDC 集成测试改为真实数据库自驱动 | 2026-12-11 |
