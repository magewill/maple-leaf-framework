package cn.maple.core.framework.service;

import cn.hutool.core.lang.Dict;
import jakarta.validation.ConstraintValidatorContext;
import org.jspecify.annotations.NullMarked;

/**
 * 远程校验服务扩展点，供
 * {@link cn.maple.core.framework.annotation.GXValidateCRS} 校验器调用。
 *
 * <p>实现类需注册为 Spring Bean；校验器只对非 {@code null} 的入参调用本接口，直接调用方同样不得传入
 * {@code null}。实现抛出的 {@link cn.maple.core.framework.exception.GXBusinessException}、
 * {@link cn.maple.core.framework.exception.GXConciseBusinessException}、
 * {@link cn.maple.core.framework.exception.GXBeanValidateException} 在校验器内不二次包装，直接重抛；
 * 经 HV 校验路径时由 HV 包装为 {@code ValidationException}（cause 保留原异常），再由
 * {@code GXExceptionHandler} 解包并交由对应处理器返回原 {@code code/msg/data}。上述三类异常的
 * {@code msg/data} 会返回调用方，不得写入内部路径、SQL、连接串、凭据等敏感信息。</p>
 *
 * <p>其他异常仅在服务端记录日志（日志模板只记录 {@code valueType}/{@code errorType}，堆栈保留原始异常信息），
 * 对外包装为固定消息 {@code Remote validate service failed} 的
 * {@link cn.maple.core.framework.exception.GXBusinessException}，并保留原异常为 cause。</p>
 */
@NullMarked
public interface GXCallRemoteValidateService {
    /**
     * 校验入参值。
     *
     * @param value                      待校验值，不可为 {@code null}
     * @param constraintValidatorContext 校验上下文；如需自定义违规消息，先调用
     *                                   {@code disableDefaultConstraintViolation()}，
     *                                   否则默认消息与自定义违规并存
     * @param param                      扩展参数，当前校验器固定传入空 {@code Dict}
     * @return {@code true} 校验通过；{@code false} 校验失败
     * @throws UnsupportedOperationException 实现不支持该值/场景时抛出；该异常会被包装为固定消息的
     *                                       {@link cn.maple.core.framework.exception.GXBusinessException}（cause 保留）
     */
    boolean callRemoteValidateService(Object value, ConstraintValidatorContext constraintValidatorContext, Dict param) throws UnsupportedOperationException;
}
