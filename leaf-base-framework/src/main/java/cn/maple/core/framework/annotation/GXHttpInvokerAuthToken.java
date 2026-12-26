package cn.maple.core.framework.annotation;

import cn.maple.core.framework.constant.GXHttpInvokerConstant;

import java.lang.annotation.*;

/**
 * 声明方法或类型需要执行 HTTP 调用方令牌校验。
 *
 * <p>{@link #value()} 选择生效的调用端校验切面：
 * {@link GXHttpInvokerConstant#FEIGN_INVOKER}（默认值 {@code "feign"}）由 Feign 校验切面处理，
 * {@link GXHttpInvokerConstant#WEB_CLIENT_INVOKER}（{@code "webClient"}）由 WebClient 校验切面处理。
 * 除上述两个常量值（忽略大小写）外的值不会被两个切面识别，等于跳过令牌校验，须显式使用常量值。
 * 方法级声明优先于类型级声明。</p>
 */
@Target({ElementType.METHOD, ElementType.TYPE})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface GXHttpInvokerAuthToken {
    /**
     * 调用端类型标识，取值见 {@link GXHttpInvokerConstant}。
     */
    String value() default GXHttpInvokerConstant.FEIGN_INVOKER;
}
