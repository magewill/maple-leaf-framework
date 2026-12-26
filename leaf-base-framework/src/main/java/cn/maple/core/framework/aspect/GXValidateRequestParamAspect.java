package cn.maple.core.framework.aspect;

import cn.hutool.core.lang.Dict;
import cn.hutool.core.text.CharSequenceUtil;
import cn.hutool.http.HttpStatus;
import cn.maple.core.framework.exception.GXBeanValidateException;
import cn.maple.core.framework.util.GXSpringContextUtils;
import jakarta.annotation.PreDestroy;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import lombok.extern.slf4j.Slf4j;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.annotation.Around;
import org.aspectj.lang.annotation.Aspect;
import org.aspectj.lang.annotation.Pointcut;
import org.aspectj.lang.reflect.MethodSignature;
import org.springframework.aop.support.AopUtils;
import org.springframework.core.Ordered;
import org.springframework.stereotype.Component;

import java.lang.reflect.Method;
import java.util.Set;

/**
 * 匹配方法上直接标注 {@link org.springframework.web.bind.annotation.GetMapping} 的切面，执行方法参数 Bean Validation 校验。
 *
 * <p>仅覆盖方法上的 {@code @GetMapping}：不拦截 {@code @PostMapping}/{@code @PutMapping}/{@code @DeleteMapping}/
 * {@code @PatchMapping}/{@code @RequestMapping}，不校验返回值，也不限制目标 Bean 是否为 Controller；仅校验默认分组，
 * 不读取 {@code @Validated} 声明的分组。</p>
 *
 * <p>优先复用容器中的 {@link Validator} Bean（继承 Spring Boot 与框架的 fail-fast、自定义约束校验器配置），仅在缺失时
 * 回退到默认 Bean Validation 工厂并记录 WARN；{@link #closeValidatorFactory()} 只关闭自建工厂。校验失败抛出
 * {@link GXBeanValidateException}（沿用既有 {@code code=500} 约定），{@code data} 以属性路径为 key，同一路径的多条约束
 * 消息以 {@code "; "} 拼接并替换模板中的 {@code {fieldName}}，debug 日志只记录属性路径与消息模板。目标 Bean 优先取
 * join point 的 target，仅 target 为空时按方法声明类型从容器回退查找。</p>
 */
@Aspect
@Component
@Slf4j
public class GXValidateRequestParamAspect implements Ordered {
    private volatile Validator validator;

    private volatile ValidatorFactory ownedValidatorFactory;

    @Pointcut("@annotation(org.springframework.web.bind.annotation.GetMapping)")
    public void requestParamValidate() {
    }

    @Around("requestParamValidate()")
    public Object around(ProceedingJoinPoint point) throws Throwable {
        MethodSignature signature = (MethodSignature) point.getSignature();
        Method method = signature.getMethod();

        Object targetBean = resolveTargetBean(point, method);
        if (targetBean == null) {
            log.warn("Target bean is unavailable for request parameter validation: {}", method.getDeclaringClass().getName());
            return point.proceed();
        }
        Class<?> targetClass = AopUtils.getTargetClass(targetBean);
        Method validateMethod = AopUtils.getMostSpecificMethod(method, targetClass == null ? targetBean.getClass() : targetClass);

        log.debug("Validating request parameters: {}.{}", validateMethod.getDeclaringClass().getSimpleName(), validateMethod.getName());
        Set<? extends ConstraintViolation<Object>> constraintViolations =
                resolveValidator().forExecutables().validateParameters(targetBean, validateMethod, point.getArgs());

        if (!constraintViolations.isEmpty()) {
            final Dict dict = buildValidationErrors(constraintViolations);
            throw new GXBeanValidateException("Request parameter validation failed", HttpStatus.HTTP_INTERNAL_ERROR, dict);
        }

        return point.proceed();
    }

    @Override
    public int getOrder() {
        return Ordered.HIGHEST_PRECEDENCE + 100;
    }

    @PreDestroy
    public synchronized void closeValidatorFactory() {
        ValidatorFactory factory = ownedValidatorFactory;
        ownedValidatorFactory = null;
        if (factory != null) {
            factory.close();
            validator = null;
        }
    }

    private Object resolveTargetBean(ProceedingJoinPoint point, Method method) {
        Object targetBean = point.getTarget();
        if (targetBean != null) {
            return targetBean;
        }
        return GXSpringContextUtils.getBean(method.getDeclaringClass());
    }

    private Validator resolveValidator() {
        Validator current = validator;
        if (current != null) {
            return current;
        }
        synchronized (this) {
            if (validator == null) {
                Validator springValidator = GXSpringContextUtils.getBean(Validator.class);
                if (springValidator != null) {
                    validator = springValidator;
                } else {
                    log.warn("Spring Validator bean is unavailable, falling back to default Bean Validation validator");
                    ValidatorFactory factory = Validation.buildDefaultValidatorFactory();
                    ownedValidatorFactory = factory;
                    validator = factory.getValidator();
                }
            }
            return validator;
        }
    }

    private Dict buildValidationErrors(Set<? extends ConstraintViolation<Object>> constraintViolations) {
        final Dict dict = Dict.create();
        for (ConstraintViolation<Object> constraint : constraintViolations) {
            final String fieldName = constraint.getPropertyPath().toString();
            final String message = resolveMessage(constraint, fieldName);
            dict.set(fieldName, mergeMessage(dict.getStr(fieldName), message));
            if (log.isDebugEnabled()) {
                log.debug("Request parameter validation failed: {} - {}", fieldName, constraint.getMessageTemplate());
            }
        }
        return dict;
    }

    private String resolveMessage(ConstraintViolation<?> constraint, String fieldName) {
        final String message = constraint.getMessage();
        if (CharSequenceUtil.isEmpty(message)) {
            return "";
        }
        final String template = constraint.getMessageTemplate();
        if (template != null && template.contains("{fieldName}")) {
            return message.replace("{fieldName}", fieldName);
        }
        return message;
    }

    private String mergeMessage(String existingMessage, String message) {
        if (CharSequenceUtil.isBlank(existingMessage)) {
            return message;
        }
        if (existingMessage.equals(message)) {
            return existingMessage;
        }
        return existingMessage + "; " + message;
    }
}
