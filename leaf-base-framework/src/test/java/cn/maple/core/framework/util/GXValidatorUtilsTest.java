package cn.maple.core.framework.util;

import cn.maple.core.framework.exception.GXBeanValidateException;
import jakarta.validation.Constraint;
import jakarta.validation.ConstraintValidator;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.Payload;
import jakarta.validation.Validator;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;
import java.util.Collections;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.mockStatic;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GXValidatorUtilsTest {
    @Test
    void validateEntityRejectsNullTarget() {
        IllegalArgumentException exception = assertThrows(IllegalArgumentException.class,
                () -> GXValidatorUtils.validateEntity(null));

        assertEquals("Validation target must not be null", exception.getMessage());
    }

    @Test
    void validateEntityUsesDefaultValidatorWhenSpringValidatorUnavailable() {
        try (MockedStatic<GXSpringContextUtils> springContextUtils = mockStatic(GXSpringContextUtils.class)) {
            springContextUtils.when(() -> GXSpringContextUtils.getBean(Validator.class)).thenReturn(null);

            GXBeanValidateException exception = assertThrows(GXBeanValidateException.class,
                    () -> GXValidatorUtils.validateEntity(new SampleBean("")));

            assertEquals("Data validation failed", exception.getMsg());
            assertEquals("must not be blank", exception.getData().getStr("name"));
        }
    }

    @Test
    void validateEntityWithJsonNameFormatsFieldNamePlaceholder() {
        try (MockedStatic<GXSpringContextUtils> springContextUtils = mockStatic(GXSpringContextUtils.class)) {
            springContextUtils.when(() -> GXSpringContextUtils.getBean(Validator.class)).thenReturn(null);

            GXBeanValidateException exception = assertThrows(GXBeanValidateException.class,
                    () -> GXValidatorUtils.validateEntity(new PlaceholderBean(""), "payload"));

            assertEquals("Data validation failed", exception.getMsg());
            assertEquals("payload.name is required", exception.getData().getStr("payload.name"));
        }
    }

    @Test
    void validateEntityPrefersSpringValidatorWhenAvailable() {
        Validator springValidator = mock(Validator.class);
        when(springValidator.validate(any(), any(Class[].class))).thenReturn(Collections.emptySet());

        try (MockedStatic<GXSpringContextUtils> springContextUtils = mockStatic(GXSpringContextUtils.class)) {
            springContextUtils.when(() -> GXSpringContextUtils.getBean(Validator.class)).thenReturn(springValidator);

            assertDoesNotThrow(() -> GXValidatorUtils.validateEntity(new SampleBean("")));
        }

        verify(springValidator).validate(any(), any(Class[].class));
    }

    @Test
    void validateEntityPreservesResolvedConstraintAttributesWhenReplacingFieldName() {
        try (MockedStatic<GXSpringContextUtils> springContextUtils = mockStatic(GXSpringContextUtils.class)) {
            springContextUtils.when(() -> GXSpringContextUtils.getBean(Validator.class)).thenReturn(null);

            GXBeanValidateException exception = assertThrows(GXBeanValidateException.class,
                    () -> GXValidatorUtils.validateEntity(new SizePlaceholderBean("x"), "payload"));

            assertEquals("payload.name must be 2-5", exception.getData().getStr("payload.name"));
        }
    }

    @Test
    void validateEntityDoesNotExposeInvalidValue() {
        try (MockedStatic<GXSpringContextUtils> springContextUtils = mockStatic(GXSpringContextUtils.class)) {
            springContextUtils.when(() -> GXSpringContextUtils.getBean(Validator.class)).thenReturn(null);

            GXBeanValidateException exception = assertThrows(GXBeanValidateException.class,
                    () -> GXValidatorUtils.validateEntity(new SecretBean("s3cr3t-value")));

            assertEquals("invalid", exception.getData().getStr("password"));
            assertFalse(exception.getData().toString().contains("s3cr3t-value"));
            assertFalse(exception.getMessage().contains("s3cr3t-value"));
        }
    }

    @Test
    void validateEntityAggregatesMultipleViolationsForSameProperty() {
        try (MockedStatic<GXSpringContextUtils> springContextUtils = mockStatic(GXSpringContextUtils.class)) {
            springContextUtils.when(() -> GXSpringContextUtils.getBean(Validator.class)).thenReturn(null);

            GXBeanValidateException exception = assertThrows(GXBeanValidateException.class,
                    () -> GXValidatorUtils.validateEntity(new MultiConstraintBean("")));

            String message = exception.getData().getStr("name");
            assertTrue(message.contains("first"));
            assertTrue(message.contains("second"));
            assertTrue(message.contains("; "));
        }
    }

    @Test
    void validateEntityTreatsNullGroupsAsDefaultGroup() {
        try (MockedStatic<GXSpringContextUtils> springContextUtils = mockStatic(GXSpringContextUtils.class)) {
            springContextUtils.when(() -> GXSpringContextUtils.getBean(Validator.class)).thenReturn(null);

            GXBeanValidateException exception = assertThrows(GXBeanValidateException.class,
                    () -> GXValidatorUtils.validateEntity(new SampleBean(""), (Class<?>[]) null));

            assertEquals("must not be blank", exception.getData().getStr("name"));
        }
    }

    @Test
    void validateEntityUsesJsonNameOrClassKeyForClassLevelConstraint() {
        try (MockedStatic<GXSpringContextUtils> springContextUtils = mockStatic(GXSpringContextUtils.class)) {
            springContextUtils.when(() -> GXSpringContextUtils.getBean(Validator.class)).thenReturn(null);

            GXBeanValidateException withJsonName = assertThrows(GXBeanValidateException.class,
                    () -> GXValidatorUtils.validateEntity(new ClassLevelInvalidBean(), "payload"));
            assertEquals("invalid type", withJsonName.getData().getStr("payload"));

            GXBeanValidateException withoutJsonName = assertThrows(GXBeanValidateException.class,
                    () -> GXValidatorUtils.validateEntity(new ClassLevelInvalidBean()));
            assertEquals("invalid type", withoutJsonName.getData().getStr("class"));
        }
    }

    static class SampleBean {
        @NotBlank(message = "must not be blank")
        private final String name;

        SampleBean(String name) {
            this.name = name;
        }
    }

    static class PlaceholderBean {
        @NotBlank(message = "{fieldName} is required")
        private final String name;

        PlaceholderBean(String name) {
            this.name = name;
        }
    }

    static class SizePlaceholderBean {
        @Size(min = 2, max = 5, message = "{fieldName} must be {min}-{max}")
        private final String name;

        SizePlaceholderBean(String name) {
            this.name = name;
        }
    }

    static class SecretBean {
        @Size(min = 20, message = "invalid")
        private final String password;

        SecretBean(String password) {
            this.password = password;
        }
    }

    static class MultiConstraintBean {
        @NotBlank(message = "first")
        @Size(min = 2, max = 5, message = "second")
        private final String name;

        MultiConstraintBean(String name) {
            this.name = name;
        }
    }

    @Target(ElementType.TYPE)
    @Retention(RetentionPolicy.RUNTIME)
    @Constraint(validatedBy = InvalidTypeValidator.class)
    public @interface InvalidType {
        String message() default "invalid type";

        Class<?>[] groups() default {};

        Class<? extends Payload>[] payload() default {};
    }

    public static class InvalidTypeValidator implements ConstraintValidator<InvalidType, Object> {
        @Override
        public boolean isValid(Object value, ConstraintValidatorContext context) {
            return false;
        }
    }

    @InvalidType
    static class ClassLevelInvalidBean {
    }
}
