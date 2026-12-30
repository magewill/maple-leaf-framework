# Leaf-Base-Extension 模块开发手册

## 1. 模块概述

`leaf-base-extension` 是 Maple Leaf Framework 的扩展点基础模块：通过接口定义业务契约，以 `bizId.useCase.scenario` 三元场景选择实现，在 Spring Boot 启动期自动注册扩展实现，并在调用期按固定兜底顺序解析。

核心类型（包 `cn.maple.extension`）：

| 类型 | 职责 |
| --- | --- |
| `GXExtensionPoint` | 扩展点标记接口，业务契约在其子接口中声明 |
| `GXExtension` / `GXExtensions` | 扩展实现的场景声明注解（可重复 / 容器） |
| `GXBizScenario` | 不可变业务场景值对象，唯一标识 `bizId.useCase.scenario` |
| `GXExtensionCoordinate` | 扩展坐标（扩展点标识 + 场景标识），仓库键 |
| `GXExtensionRepository` | 线程安全扩展仓库：注册期可写、运行期只读快照 |
| `GXExtensionRegister` | 将实现类上的场景声明解析为坐标并注册 |
| `GXAbstractComponentExecutor` | 执行模板基类（`execute` / `executeVoid`） |
| `GXExtensionExecutor` | 按兜底顺序解析扩展并执行 |
| `GXExtensionBootstrap` | Spring 启动期自动扫描并注册带 `@GXExtension`/`@GXExtensions` 的 Bean |
| `GXExtensionAutoConfiguration` | Spring Boot 自动装配入口 |
| `GXExtensionException` | 扩展异常（继承 `GXBusinessException`） |

## 2. 快速入门

### 2.1 引入依赖

```xml
<dependency>
    <groupId>cn.maple.framework</groupId>
    <artifactId>leaf-base-extension</artifactId>
    <version>${maple-leaf-framework.version}</version>
</dependency>
```

### 2.2 定义扩展点接口

扩展点接口必须：

1. 继承 `GXExtensionPoint`（不能直接使用 `GXExtensionPoint` 本身）；
2. 简单名包含约定片段 `ExtPoint`；
3. 一个实现类只能对应一个扩展点接口（实现多个会启动失败）。

```java
public interface PaymentExtPoint extends GXExtensionPoint {
    void pay(String orderNo);
}
```

### 2.3 实现扩展点并声明场景

```java
@GXExtension(bizId = "order", useCase = "pay", scenario = "ali")
public class AliPaymentExtension implements PaymentExtPoint {
    @Override
    public void pay(String orderNo) {
    }
}
```

`@GXExtension` 带 `@Component` 元注解，被 Spring 扫描到的实现类会在 `SmartInitializingSingleton` 阶段自动注册。`@GXExtensions` 声明形式：

```java
// 显式坐标列表（value 非空时忽略笛卡尔积属性）
@GXExtensions(value = {
        @GXExtension(bizId = "order", useCase = "pay", scenario = "ali"),
        @GXExtension(bizId = "order", useCase = "pay", scenario = "wx")
})
public class MultiScenarioPaymentExtension implements PaymentExtPoint {
}

// 笛卡尔积（bizId × useCase × scenario）
@GXExtensions(bizId = {"order", "refund"}, useCase = {"pay"}, scenario = {"ali", "wx"})
public class CartesianPaymentExtension implements PaymentExtPoint {
}
```

约定：

- `@GXExtension` 可重复标注；可与 `@GXExtensions` 同时使用，两处声明的坐标都会注册；
- `@Inherited` 语义保留：子类未声明时继承父类声明；父子各自声明并落到同一坐标按冲突失败；
- 支持 `@AliasFor` 组合注解覆盖 `@GXExtension` 属性；
- 仅标注 `@Component` 的类不属于扩展，不会被注册；
- `@Lazy` 扩展 Bean 会在注册阶段取实例并注册。

### 2.4 执行扩展

```java
@Service
public class PayService {
    @Resource
    private GXExtensionExecutor extensionExecutor;

    public void pay(String orderNo) {
        GXBizScenario scenario = GXBizScenario.valueOf("order", "pay", "ali");
        extensionExecutor.executeVoid(PaymentExtPoint.class, scenario,
                extension -> extension.pay(orderNo));
    }

    public String queryInfo(String orderNo) {
        return extensionExecutor.execute(PaymentExtPoint.class,
                GXBizScenario.valueOf("order", "pay", "ali"),
                extension -> extension.toString());
    }
}
```

跨进程/配置化场景可使用坐标入口（字符串坐标构造时校验 `bizId.useCase.scenario` 三段格式）：

```java
GXExtensionCoordinate coordinate = GXExtensionCoordinate.valueOf(
        PaymentExtPoint.class.getName(), "order.pay.ali");
extensionExecutor.executeVoid(coordinate, extension -> extension.pay(orderNo));
```

## 3. 场景与坐标

### 3.1 `GXBizScenario`

工厂与常量：

| 方法 / 常量 | 说明 |
| --- | --- |
| `valueOf(bizId, useCase, scenario)` | 完整三段，任一段为空/空白/含 `.` 抛 `IllegalArgumentException` |
| `valueOf(bizId, useCase)` | `scenario` 取 `#defaultScenario#` |
| `valueOf(bizId)` | `useCase`、`scenario` 取默认占位符 |
| `newDefault()` | `#defaultBizId#.#defaultUseCase#.#defaultScenario#` |
| `fromUniqueIdentity(identity)` | 由唯一标识还原；必须恰好三段点分且每段非空 |
| `DEFAULT_BIZ_ID` / `DEFAULT_USE_CASE` / `DEFAULT_SCENARIO` | 对外默认占位符常量 |

`getUniqueIdentity()` 返回 `bizId.useCase.scenario`，`getIdentityWithDefaultScenario()` 返回 `bizId.useCase.#defaultScenario#`，`getIdentityWithDefaultUseCase()` 返回 `bizId.#defaultUseCase#.#defaultScenario#`。对象实现 `Serializable`，反序列化经 `readResolve` 重新校验。

### 3.2 `GXExtensionCoordinate`

- `new GXExtensionCoordinate(Class<?> extPtClass, GXBizScenario bizScenario)`：类型坐标，要求扩展点类为 `GXExtensionPoint` 子接口且非标记接口本身；
- `new GXExtensionCoordinate(String extensionPoint, String bizScenario)` / `valueOf(...)`：字符串坐标，要求两者非空非空白且场景标识为合法三段；
- `equals`/`hashCode` 只依赖 `extensionPointName + bizScenarioUniqueIdentity`，类型坐标与字符串坐标可混用作键；
- 字符串坐标的 `getExtensionPointClass()`、`getBizScenario()` 返回 `null`（已标注 `@Nullable`）；
- 实现 `Serializable`，`readResolve` 校验字段成对存在并重新构造。

## 4. 扩展注册

### 4.1 Spring 启动期自动注册

- `GXExtensionBootstrap` 实现 `SmartInitializingSingleton`，在所有单例实例化完成后执行一次注册；
- 扫描 `@GXExtension` 与 `@GXExtensions` 的 Bean 名称，去重合并后按 Bean 名排序注册，因此重复声明冲突时 `existing`/`duplicate` 角色在多次启动间稳定；
- `init()` 幂等且并发安全（私有锁 + 完成标志）；注册前先校验所有注解 Bean 均实现 `GXExtensionPoint`，不满足时不写入任何扩展；
- 任一声明非法、坐标冲突、扩展点接口非法都会抛 `GXExtensionException`（code 500），容器刷新中止即启动失败。

### 4.2 手动注册

```java
@Resource
private GXExtensionRegister extensionRegister;

extensionRegister.doRegistration(extensionObject);          // 与 doRegistrationExtensions 等价
extensionRegister.doRegistrationExtensions(extensionObject);
```

- 注册器通过 AOP 代理判断目标类（`AopUtils.isAopProxy` → `AopUtils.getTargetClass`），解析扩展点接口与场景坐标，但缓存并调用代理对象本身；
- 声明解析支持单注解、重复注解、容器 `value`、容器笛卡尔积及混用；解析不到任何坐标时抛 `GXExtensionException` 500，信息含实现类与声明形式（`value` 列表或笛卡尔积属性数组）。

### 4.3 扩展仓库

`GXExtensionRepository` 方法：

| 方法 | 说明 |
| --- | --- |
| `registerExtension(coordinate, extension)` | 单坐标注册；坐标已存在抛 `GXExtensionException`（500） |
| `registerExtensions(coordinates, extension)` | 批量原子注册：全成功或全部不发布；已有冲突或批内重复均抛 `GXExtensionException`（500） |
| `registerExtensionIfAbsent(coordinate, extension)` | 已存在时返回已有实现的 `Optional`，未存在时注册并返回 `Optional.empty()` |
| `findExtension(coordinate)` | 按坐标查询，返回 `Optional`；字符串重载先构造坐标（含三段校验） |
| `getExtensionRepo()` | 返回当前只读不可变快照（同一快照对象复用，写入后替换） |
| `size()` | 当前已注册坐标数量 |

线程与生命周期语义：

- 读路径无锁，读取 `volatile` 发布的不可变快照；写路径在私有锁内复制并发布新快照，读者看不到半批注册结果；
- 不使用仓库实例监视器作为锁；
- 定位为“注册期可写、运行期只读”：启动完成后不要再调用注册入口，也不提供注销/刷新入口；
- 仓库对带类型坐标校验实现是否实现声明的扩展点接口，不匹配抛 `GXExtensionException`（500）。

## 5. 执行与兜底

`GXExtensionExecutor` 的四个公开入口（继承自 `GXAbstractComponentExecutor`）在解析失败时均抛 `GXExtensionException`（404），入参为 `null` 抛 `NullPointerException`：

```java
<R, T> R execute(Class<T> targetClz, GXBizScenario bizScenario, Function<T, R> exeFunction);
<R, T> R execute(GXExtensionCoordinate extensionCoordinate, Function<T, R> exeFunction);
<T> void executeVoid(Class<T> targetClz, GXBizScenario context, Consumer<T> exeFunction);
<T> void executeVoid(GXExtensionCoordinate extensionCoordinate, Consumer<T> exeFunction);
```

类型入口与字符串坐标入口共用同一兜底流程（字符串坐标先还原为场景对象）：

| 顺序 | 查找键 |
| --- | --- |
| 1 | `bizId.useCase.scenario` |
| 2 | `bizId.useCase.#defaultScenario#` |
| 3 | `bizId.#defaultUseCase#.#defaultScenario#` |
| 4 | `#defaultBizId#.#defaultUseCase#.#defaultScenario#` |

- 命中即返回；与前面候选相同的标识会跳过，因此请求本身就是默认占位符时查找次数少于 4；
- 单次解析触达仓库查找次数恒 ≤ 4，与已注册扩展数量无关；
- 全部未命中抛 `GXExtensionException` 404，信息包含扩展点标识与请求场景标识；
- 类型入口还会校验解析出的实现是否为请求接口实例，不匹配抛 `GXExtensionException` 500；
- 业务回调自身抛出的异常原样向上抛出，不包装、不吞掉；
- debug 日志在关闭时不产生参数求值开销。

约定：`GXAbstractComponentExecutor.locateComponent(String, String)` 默认实现抛 `UnsupportedOperationException`，`GXExtensionExecutor` 已覆盖为与类型入口一致的兜底行为。

## 6. Spring Boot 自动装配

`META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports` 声明：

```
cn.maple.extension.autoconfigure.GXExtensionAutoConfiguration
```

默认 Bean（全部带 `@ConditionalOnMissingBean`）：

| Bean 名称 | 类型 |
| --- | --- |
| `extensionBootstrap` | `GXExtensionBootstrap` |
| `extensionRepository` | `GXExtensionRepository` |
| `extensionExecutor` | `GXExtensionExecutor` |
| `extensionRegister` | `GXExtensionRegister` |

- 四个类型同时带 `@Component`；应用扫描 `cn.maple.extension` 包时由扫描注册、自动装配让位，不会出现重复 Bean；
- 下游声明同类型 Bean 即可覆盖默认实现，注册器与执行器共享被覆盖后的仓库；
- 不提供配置开关或配置键，无需 `additional-spring-configuration-metadata.json`。

## 7. 异常与诊断

| 场景 | 异常 | 错误码 / 说明 |
| --- | --- | --- |
| 四层兜底未命中 | `GXExtensionException` | 404，含扩展点标识与请求场景标识 |
| 注册冲突（已有坐标 / 批内重复） | `GXExtensionException` | 500；已有冲突含坐标 + `existing=` + `duplicate=`；批内重复含坐标 + `implementation=` |
| 声明非法 / 无可用坐标 / 扩展点接口非法 / 类型不匹配 | `GXExtensionException` | 500，含实现类名、声明形式或候选接口列表 |
| 场景或字符串坐标格式非法 | `IllegalArgumentException` | 含实际段数、`segment[n]` 或字段名 |
| 入参为 `null` | `NullPointerException` | 仓库/执行器在触达内部状态前校验 |
| 类坐标的扩展点类非法 | `IllegalArgumentException` | 必须是 `GXExtensionPoint` 子接口 |
| 业务回调异常 | 原异常 | 原样透传 |

所有异常与日志信息中携带的外部文本经 ASCII 转义（非 ASCII 字符输出为 `\uXXXX`），日志文案仅使用 ASCII。

## 8. 并发、性能与空值约束

- 执行器与仓库可被任意线程并发调用；读路径零锁、不修改共享状态；
- 解析路径不做反射、不做字符串拼接、不做全量拷贝；场景标识空白校验按索引扫描，不产生子串分配；
- 性能门禁由 `GXExtensionExecutorBenchmarkTest` 守护：单次解析中位数 ≤ 6 × 裸映射查找中位数且 ≤ 1 μs（兜底路径按 4 次查找放宽），1 vs 100 规模耗时比值 ≤ 1.2，查找次数 ≤ 4；
- 并发原子性由 `GXExtensionConcurrencyTest` 守护；
- 本模块全部包均标注 `@org.jspecify.annotations.NullMarked`（JSpecify），需要可空语义的位置显式使用 `@Nullable`；Spring `@Resource` 注入字段用 `@SuppressWarnings("NullAway.Init")` 声明由容器初始化。

## 9. 测试与验证命令

```bash
mvn -pl leaf-base-extension -am test            # 模块及依赖全量测试
mvn -pl leaf-base-extension test                # 仅模块测试
mvn -pl leaf-base-extension clean test-compile  # ErrorProne + NullAway 编译检查
```

测试覆盖：场景与坐标校验、注册声明各形态与失败路径、执行兜底顺序与查找次数、并发注册/解析、Spring 上下文自动装配与启动注册、端到端客户域示例。

## 10. 已知边界与约定

- 不提供运行期动态注册/注销/刷新、扩展优先级排序、多实现组合执行；
- 一个扩展点坐标对应唯一实现，冲突在启动期或注册时快速失败；
- 扩展点接口识别约定为“继承 `GXExtensionPoint` 且简单名包含 `ExtPoint`”，且一个实现类只能对应一个扩展点接口；
- 字符串坐标入口与类型入口解析结果一致，但字符串入口无法在执行前校验实现接口类型（类型不匹配会在回调处暴露），需要类型安全时优先使用类型入口；
- 重复调用 `GXExtensionBootstrap.init()` 幂等，成功后直接返回。
