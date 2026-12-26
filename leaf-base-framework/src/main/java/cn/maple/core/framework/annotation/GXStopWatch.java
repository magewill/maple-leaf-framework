package cn.maple.core.framework.annotation;

import java.lang.annotation.*;

/**
 * 声明方法或类型纳入耗时监控切面（{@code GXStopWatchAspect}）。
 *
 * <p>标注在方法上时仅拦截该方法，标注在类型上时拦截该类型声明的全部方法。切面在 INFO 级别
 * 输出入参 JSON，在 DEBUG 级别输出返回值 JSON 与耗时；入参/返回值可能包含口令、令牌等敏感
 * 信息，标注前须评估日志脱敏，框架不会自动过滤字段。目标方法抛出的异常会原样重抛。</p>
 *
 * @see cn.maple.core.framework.aspect.GXStopWatchAspect
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface GXStopWatch {
}
