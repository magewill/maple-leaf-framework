package cn.maple.core.framework.annotation;

import java.lang.annotation.*;

/**
 * 声明方法或类型纳入业务操作日志切面（{@code GXBusinessLogAspect}）。
 *
 * <p>标注在方法上时仅拦截该方法；标注在类型上时拦截该类型声明的全部方法，类型级
 * {@link #name()} 与 {@link #description()} 同时作为方法级属性留空时的默认值。
 * 方法级注解优先于类型级注解，解析时支持接口/实现方法、父类与组合注解。</p>
 *
 * <p>日志保存依赖容器中的 {@code GXBusinessLogService} Bean，缺失时跳过记录并输出 WARN。
 * 切面会把方法全部入参序列化为 JSON 写入业务日志，入参可能包含口令、令牌、证件号或手机号等
 * 敏感信息，标注前须评估日志脱敏；框架不会自动过滤字段。</p>
 *
 * @see cn.maple.core.framework.aspect.GXBusinessLogAspect
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
@Inherited
public @interface GXBusinessLog {
    /**
     * 业务名称；留空时回退到类型级注解，类型级仍为空则保持空串。
     */
    String name() default "";

    /**
     * 业务描述；留空时回退到类型级注解，类型级仍为空则保持空串。
     */
    String description() default "";
}
