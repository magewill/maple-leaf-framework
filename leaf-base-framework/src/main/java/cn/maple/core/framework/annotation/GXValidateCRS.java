package cn.maple.core.framework.annotation;

import cn.maple.core.framework.exception.GXBeanValidateException;
import cn.maple.core.framework.exception.GXBusinessException;
import cn.maple.core.framework.exception.GXConciseBusinessException;
import cn.maple.core.framework.service.GXCallRemoteValidateService;
import cn.maple.core.framework.validator.GXValidateCallRemoteServiceValidator;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.Target;

import static java.lang.annotation.RetentionPolicy.RUNTIME;

/**
 * 声明字段或方法返回值由指定远程校验服务完成 Bean Validation 校验。
 *
 * <p>校验器按 {@link #service()} 指定的类型从 Spring 容器获取 {@link GXCallRemoteValidateService} Bean，
 * 无法解析时在首次校验初始化阶段失败（HV 校验路径下以 {@code ValidationException} 包装）。被校验值为
 * {@code null} 时直接视为通过；需要拒绝空值时应叠加 {@code @NotNull} 等约束。远端服务返回 {@code false} 时
 * 由默认 {@link #message()} 生成违规；如需自定义违规消息，应在服务实现中调用
 * {@link ConstraintValidatorContext#disableDefaultConstraintViolation()} 再通过
 * {@link ConstraintValidatorContext#buildConstraintViolationWithTemplate(String)} 添加违规，
 * 否则自定义消息与默认消息会同时出现。</p>
 *
 * <p>远端服务抛出的 {@link GXBusinessException}、{@link GXConciseBusinessException}、
 * {@link GXBeanValidateException} 在校验器内不二次包装，直接重抛；经 HV 校验路径时会被 HV 包装为
 * {@code ValidationException}（cause 保留原异常），随后由 {@code GXExceptionHandler} 从 cause 链解包并返回
 * 原 {@code code/msg/data}。其他异常在服务端记录日志后包装为固定 ASCII 消息
 * {@code Remote validate service failed} 的 {@link GXBusinessException}（保留 cause），不回显原始异常消息。</p>
 *
 * <p>{@code @Target} 包含 {@link ElementType#ANNOTATION_TYPE} 以支持组合注解声明；将本注解作为元注解
 * 使用时，组合注解是否成为生效约束取决于其自身的 {@code @Constraint} 声明以及
 * {@code service}、{@code message}、{@code groups}、{@code payload} 属性转发。</p>
 */
@Target({ElementType.METHOD, ElementType.FIELD, ElementType.ANNOTATION_TYPE})
@Retention(RUNTIME)
@Constraint(validatedBy = GXValidateCallRemoteServiceValidator.class)
@Documented
public @interface GXValidateCRS {
    /**
     * 执行远程校验的 Spring Bean 类型。
     */
    Class<? extends GXCallRemoteValidateService> service();

    /**
     * 校验失败时的默认消息。
     */
    String message() default "Validation failed";

    Class<?>[] groups() default {};

    Class<? extends Payload>[] payload() default {};
}
