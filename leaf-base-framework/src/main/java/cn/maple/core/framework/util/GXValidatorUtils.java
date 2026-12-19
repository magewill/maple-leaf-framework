package cn.maple.core.framework.util;

import cn.hutool.core.lang.Dict;
import cn.hutool.core.text.CharSequenceUtil;
import cn.hutool.http.HttpStatus;
import cn.maple.core.framework.exception.GXBeanValidateException;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import lombok.extern.slf4j.Slf4j;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

import java.util.Set;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 基于 Jakarta Bean Validation 的对象校验工具。
 *
 * <p>失败时抛出 {@link GXBeanValidateException}（沿用框架既有约定 {@code code=500}），
 * {@code data} 以属性路径为 key 聚合该属性的全部校验消息（多约束以 {@code "; "} 拼接）；
 * 不回显 {@code getInvalidValue()}，避免敏感字段原值进入响应或日志。
 * 类级别约束无属性路径时，key 取 {@code jsonName}（未提供时为 {@code "class"}）。</p>
 */
@Slf4j
public class GXValidatorUtils {
    private static final Class<?>[] EMPTY_GROUPS = new Class<?>[0];

    private static final AtomicBoolean DEFAULT_VALIDATOR_WARNED = new AtomicBoolean(false);

    private static final String CLASS_LEVEL_FIELD_KEY = "class";

    private GXValidatorUtils() {
    }

    public static void validateEntity(Object object, Class<?>... groups) {
        validateEntityInternal(object, null, groups);
    }

    public static void validateEntity(Object object, String jsonName, Class<?>... groups) {
        validateEntityInternal(object, jsonName, groups);
    }

    private static void validateEntityInternal(Object object, String jsonName, Class<?>... groups) {
        if (object == null) {
            throw new IllegalArgumentException("Validation target must not be null");
        }
        final Class<?>[] effectiveGroups = groups == null ? EMPTY_GROUPS : groups;
        Set<ConstraintViolation<Object>> constraintViolations = getValidator().validate(object, effectiveGroups);
        if (!constraintViolations.isEmpty()) {
            final Dict dict = Dict.create();
            for (ConstraintViolation<Object> constraint : constraintViolations) {
                final String propertyPath = constraint.getPropertyPath().toString();
                final String currentFormName = resolveFieldName(propertyPath, jsonName);
                final String message = resolveMessage(constraint, currentFormName);
                dict.set(currentFormName, mergeMessage(dict.getStr(currentFormName), message));
            }
            throw new GXBeanValidateException("Data validation failed", HttpStatus.HTTP_INTERNAL_ERROR, dict);
        }
    }

    private static String resolveFieldName(String propertyPath, String jsonName) {
        if (CharSequenceUtil.isBlank(propertyPath)) {
            return CharSequenceUtil.isNotBlank(jsonName) ? jsonName : CLASS_LEVEL_FIELD_KEY;
        }
        if (CharSequenceUtil.isNotBlank(jsonName)) {
            return jsonName + "." + propertyPath;
        }
        return propertyPath;
    }

    private static String resolveMessage(ConstraintViolation<?> constraint, String fieldName) {
        final String message = constraint.getMessage();
        if (CharSequenceUtil.isEmpty(message)) {
            return "";
        }
        final String template = constraint.getMessageTemplate();
        if (template != null && template.contains("{fieldName}")) {
            // 使用已插值的 constraint.getMessage()，保留 {min}/{max} 等约束属性与本地化文本
            return message.replace("{fieldName}", fieldName);
        }
        return message;
    }

    private static String mergeMessage(String existingMessage, String message) {
        if (CharSequenceUtil.isBlank(existingMessage)) {
            return message;
        }
        if (existingMessage.equals(message)) {
            return existingMessage;
        }
        return existingMessage + "; " + message;
    }

    private static Validator getValidator() {
        Validator springValidator = GXSpringContextUtils.getBean(Validator.class);
        if (springValidator != null) {
            return springValidator;
        }
        if (DEFAULT_VALIDATOR_WARNED.compareAndSet(false, true)) {
            log.warn("Spring Validator bean is unavailable, falling back to default Bean Validation validator");
        }
        return DefaultValidatorHolder.VALIDATOR;
    }

    @SuppressWarnings("resource")
    private static final class DefaultValidatorHolder {
        private static final ValidatorFactory VALIDATOR_FACTORY = Validation.buildDefaultValidatorFactory();
        private static final Validator VALIDATOR = VALIDATOR_FACTORY.getValidator();

        static {
            Runtime.getRuntime().addShutdownHook(new Thread(VALIDATOR_FACTORY::close, "maple-validator-factory-shutdown"));
        }

        private DefaultValidatorHolder() {
        }
    }
}
