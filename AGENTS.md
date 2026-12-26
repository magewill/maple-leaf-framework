# AGENTS.md — Maple Leaf Framework

规则唯一事实源：`.specify/memory/constitution.md`（原则 I–X、附加约束 §1–§12、质量门禁）。本文件只保留**每次会话都必须可见的红线**与高频命令，规则本体不在此复制——新增规则请写宪法，不要追加到这里。

## 常驻红线（违反即回滚，判据见宪法对应条款）

- **目录结构**（原则 VIII）：顶层骨架、根目录文件（`README.md`、`LICENSE`、`AGENTS.md` 等）与模块内 Maven 布局固定；依赖升级后若既有结构仍满足需求，不得借"适配新版本"重排目录、包路径或文件结构；确需改动须附必要性证明并同步 POM/文档/引用。
- **公共契约**（原则 II）：公开注解、DTO/协议字段、方法签名、配置键、异常语义不得无意改变；不得以"顺手重构"改变既有实现逻辑或代码组织，确需变更须给出理由；破坏性变更须版本升级 + 迁移说明。
- **等价性证明**（原则 II，违反即回滚）：改写既有实现前须列出旧行为的可观察清单（返回值形态、异常、副作用、调用方影响）并逐项证明等价；**不得以"简化/统一/更直接"为名删除注入检测、转义、边界校验**；不得为绕开既有方法语义新增并行同义 API；按操作符/类型分派前须枚举全部实现的实际返回值。
- **测试不得为缺陷背书**（原则 VI，违反即回滚）：不得"改实现的同时改断言"使其变绿；关键断言须能反向失效（改回旧实现即失败）；须复跑既有全部测试；SQL/AOP/事务/配置装配类改动须有真实执行路径验证，wrapper 层断言不算。
- **证据须标注边界**（附加约束 §11）：不得以抽查推断整体；涉及 SQL 解析、表达式树、反射重载的结论须附最小样例实测输出（§12）。
- **敏感信息**（原则 IV）：真实服务器信息（Host、IP、端口、账号、口令、令牌、连接串）不得写入任何可提交文件；测试凭据只走环境变量或本地未跟踪文件，不得提交。
- **不过度设计**（附加约束 §8）：不新增仅一处使用的抽象、未被调用的公共 API、投机性配置开关。

## 命令

JDK 基线版本：**JDK 21**（与根 `pom.xml` 的 `java.version=21` 一致）。

```bash
mvn clean install -DskipTests    # 全量编译，ErrorProne + NullAway 无错误才算通过
```

单模块验证用 `mvn test -pl <module> -am`；完整提交前门禁见宪法「开发流程与质量门禁」§4。

## 需要细则时读哪里

| 场景 | 读 |
| --- | --- |
| 写/改 Java 代码：命名、异常、双配置源、空值、测试门槛 | `.specify/memory/constitution.md` |
| 改某个中间件模块 | `<模块>/AGENTS.md`、`docs/<模块名>开发手册.md` |
| 走 `/speckit.*` 规格流程（spec/plan/tasks、CR、history） | 宪法 + `.codebuddy/rules/spec-layout/RULE.mdc` |
| 版本与依赖疑问 | 根 `pom.xml`（`README.md` 版本表可能滞后） |

<!-- BEGIN token-budget concise-mode -->
<!-- toggled: 2026-12-01T18:02:32+08:00 -->

## Token Budget — concise mode (active)

When executing any `/speckit.*` command (constitution, specify,
clarify, plan, tasks, analyze, implement, checklist,
token-budget.*), follow these output rules:

- Do not narrate plans, intentions, or steps. Run them.
- Do not recap the user's prompt back to them.
- Do not announce file writes ("I'll create...", "Now writing..."). Just write.
- Use terse technical fragments, not full sentences. Write "Updated auth.ts" not "I went ahead and updated auth.ts in order to...".
- No acknowledgment openers ("Sure!", "Of course!", "Great idea!") and no closing remarks ("I hope this helps", "Let me know if you need anything else").
- No transitional summaries between steps ("Now I'll...", "Next, I will..."). Just execute.
- After completing the command, output only:
  1. The list of files created or changed, one per line.
  2. Any blocking question or unmet assumption, in one sentence.
  3. The single line "Done." if there is nothing else to report.
- Tables, fenced code, and structured data inside artifacts are
  unaffected — this rule governs only the chat-channel prose around
  them.
- Override on request: if the user explicitly asks "explain", "walk
  me through", "why", or "what did you do", drop concise mode for
  that single reply and answer normally.

These rules apply only inside `/speckit.*` workflows. Conversational
replies outside SDD steps are not affected.

<!-- END token-budget concise-mode -->
