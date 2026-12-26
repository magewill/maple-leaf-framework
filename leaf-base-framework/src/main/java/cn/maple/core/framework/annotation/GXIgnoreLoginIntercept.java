package cn.maple.core.framework.annotation;

import java.lang.annotation.*;

/**
 * 标记方法或类型跳过登录拦截。
 *
 * <p>由引入的 SSO 模块在解析处理器方法时按合并注解查找并执行跳过逻辑；本注解本身不提供拦截逻辑。
 * 标注在方法上只跳过该方法，标注在类型上跳过该类型下全部接口。</p>
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface GXIgnoreLoginIntercept {
}
