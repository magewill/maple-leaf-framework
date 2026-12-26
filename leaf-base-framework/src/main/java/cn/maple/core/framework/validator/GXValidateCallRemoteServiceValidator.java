package cn.maple.core.framework.validator;

import cn.hutool.core.lang.Dict;
import cn.maple.core.framework.annotation.GXValidateCRS;
import cn.maple.core.framework.exception.GXBeanValidateException;
import cn.maple.core.framework.exception.GXBusinessException;
import cn.maple.core.framework.exception.GXConciseBusinessException;
import cn.maple.core.framework.service.GXCallRemoteValidateService;
import cn.maple.core.framework.util.GXSpringContextUtils;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;

/**
 * 基于 Spring Bean 调用远程校验服务的 {@link GXValidateCRS} 校验器。
 *
 * <p>服务 Bean 在 Hibernate Validator 懒初始化校验器时按注解 {@code service} 类型从
 * {@link GXSpringContextUtils} 解析；解析不到时清除已缓存的 service 并以
 * {@link GXBusinessException} 失败（经 HV 校验路径时 HV 会包装为
 * {@link jakarta.validation.ValidationException}），不是启动期检查。被校验值为 {@code null} 时直接通过，
 * 空值约束交由 {@code @NotNull} 等标准注解处理。</p>
 *
 * <p>远端服务抛出的 {@link GXBusinessException}、{@link GXConciseBusinessException}、
 * {@link GXBeanValidateException} 在校验器内不二次包装，直接重抛；经 HV 校验路径时 HV 会将 {@code isValid}
 * 抛出的运行时异常包装为 {@link jakarta.validation.ValidationException}（cause 保留原框架异常），
 * {@code GXExceptionHandler} 会从 cause 链解包并交由对应框架异常处理器返回原 {@code code/msg/data}。
 * 其他异常只在服务端记录日志（模板不包含原始异常消息，堆栈保留原始异常信息），对外统一包装为固定
 * ASCII 消息 {@code Remote validate service failed} 的 {@link GXBusinessException}，并保留原异常为 cause。</p>
 */
@Slf4j
public class GXValidateCallRemoteServiceValidator implements ConstraintValidator<GXValidateCRS, Object> {
    private volatile @Nullable GXCallRemoteValidateService service;

    @Override
    public void initialize(@Nullable GXValidateCRS annotation) {
        if (annotation == null) {
            throw new GXBusinessException("GXValidateCRS annotation must not be null");
        }
        Class<? extends GXCallRemoteValidateService> clazz = annotation.service();
        GXCallRemoteValidateService resolvedService = GXSpringContextUtils.getBean(clazz);
        service = resolvedService;
        if (resolvedService == null) {
            String typeName = clazz.getName();
            log.error("Remote validate service bean unavailable: type={}", typeName);
            throw new GXBusinessException("Remote validate service is unavailable");
        }
    }

    @Override
    public boolean isValid(@Nullable Object value, ConstraintValidatorContext constraintValidatorContext) {
        if (value == null) {
            return true;
        }
        GXCallRemoteValidateService validateService = service;
        if (validateService == null) {
            throw new GXBusinessException("Remote validate service is not initialized");
        }
        try {
            return validateService.callRemoteValidateService(value, constraintValidatorContext, Dict.create());
        } catch (GXBusinessException | GXConciseBusinessException | GXBeanValidateException e) {
            throw e;
        } catch (Exception e) {
            log.error("Remote validate service failed: valueType={}, errorType={}",
                    value.getClass().getName(), e.getClass().getName(), e);
            throw new GXBusinessException("Remote validate service failed", e);
        }
    }
}
