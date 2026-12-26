package cn.maple.core.framework.validator;

import cn.hutool.core.lang.Dict;
import cn.maple.core.framework.annotation.GXValidateCRS;
import cn.maple.core.framework.exception.GXBeanValidateException;
import cn.maple.core.framework.exception.GXBusinessException;
import cn.maple.core.framework.exception.GXConciseBusinessException;
import cn.maple.core.framework.service.GXCallRemoteValidateService;
import cn.maple.core.framework.util.GXSpringContextUtils;
import cn.maple.core.framework.validator.group.GXAddGroup;
import jakarta.validation.ConstraintValidatorContext;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.ValidationException;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import org.jspecify.annotations.Nullable;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Objects;
import java.util.Set;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GXValidateCallRemoteServiceValidatorTest {
    @GXValidateCRS(service = TestRemoteValidateService.class)
    private String annotatedField;

    @Test
    void initializeLoadsRemoteValidateServiceAndValidatesValue() throws Exception {
        GXValidateCallRemoteServiceValidator validator = new GXValidateCallRemoteServiceValidator();
        TestRemoteValidateService service = new TestRemoteValidateService();
        GXValidateCRS annotation = getAnnotation("annotatedField");
        ConstraintValidatorContext context = Mockito.mock(ConstraintValidatorContext.class);

        try (MockedStatic<GXSpringContextUtils> springContext = Mockito.mockStatic(GXSpringContextUtils.class)) {
            springContext.when(() -> GXSpringContextUtils.getBean(TestRemoteValidateService.class)).thenReturn(service);

            validator.initialize(annotation);

            assertTrue(validator.isValid("ok", context));
            assertEquals("ok", service.lastValue);
        }
    }

    @Test
    void nullValueIsValidAndDoesNotCallRemoteService() throws Exception {
        GXValidateCallRemoteServiceValidator validator = new GXValidateCallRemoteServiceValidator();
        TestRemoteValidateService service = Mockito.spy(new TestRemoteValidateService());
        GXValidateCRS annotation = getAnnotation("annotatedField");

        try (MockedStatic<GXSpringContextUtils> springContext = Mockito.mockStatic(GXSpringContextUtils.class)) {
            springContext.when(() -> GXSpringContextUtils.getBean(TestRemoteValidateService.class)).thenReturn(service);
            validator.initialize(annotation);

            assertTrue(validator.isValid(null, Mockito.mock(ConstraintValidatorContext.class)));
            Mockito.verify(service, Mockito.never())
                    .callRemoteValidateService(Mockito.any(), Mockito.any(), Mockito.any());
        }
    }

    @Test
    void missingServiceFailsFast() throws Exception {
        GXValidateCallRemoteServiceValidator validator = new GXValidateCallRemoteServiceValidator();
        GXValidateCRS annotation = getAnnotation("annotatedField");

        try (MockedStatic<GXSpringContextUtils> springContext = Mockito.mockStatic(GXSpringContextUtils.class)) {
            springContext.when(() -> GXSpringContextUtils.getBean(TestRemoteValidateService.class)).thenReturn(null);

            GXBusinessException exception = assertThrows(GXBusinessException.class,
                    () -> validator.initialize(annotation));

            assertEquals("Remote validate service is unavailable", exception.getMessage());
        }
    }

    @Test
    void shouldRejectNullAnnotationWhenInitializeCalled() {
        GXValidateCallRemoteServiceValidator validator = new GXValidateCallRemoteServiceValidator();

        GXBusinessException exception = assertThrows(GXBusinessException.class, () -> validator.initialize(null));

        assertEquals("GXValidateCRS annotation must not be null", exception.getMessage());
    }

    @Test
    void shouldRejectValidationWhenServiceIsNotInitialized() {
        GXValidateCallRemoteServiceValidator validator = new GXValidateCallRemoteServiceValidator();

        GXBusinessException exception = assertThrows(GXBusinessException.class,
                () -> validator.isValid("ok", Mockito.mock(ConstraintValidatorContext.class)));

        assertEquals("Remote validate service is not initialized", exception.getMessage());
    }

    @Test
    void shouldPassContextEmptyParamsAndValueWhenRemoteServiceCalled() throws Exception {
        GXValidateCallRemoteServiceValidator validator = new GXValidateCallRemoteServiceValidator();
        TestRemoteValidateService service = new TestRemoteValidateService();
        GXValidateCRS annotation = getAnnotation("annotatedField");
        ConstraintValidatorContext context = Mockito.mock(ConstraintValidatorContext.class);

        try (MockedStatic<GXSpringContextUtils> springContext = Mockito.mockStatic(GXSpringContextUtils.class)) {
            springContext.when(() -> GXSpringContextUtils.getBean(TestRemoteValidateService.class)).thenReturn(service);
            validator.initialize(annotation);

            assertTrue(validator.isValid("ok", context));
            assertEquals("ok", service.lastValue);
            assertSame(context, service.lastContext);
            assertNotNull(service.lastParam);
            assertTrue(service.lastParam.isEmpty());
        }
    }

    @Test
    void shouldNotLeakOriginalMessageWhenRemoteServiceThrows() throws Exception {
        GXValidateCallRemoteServiceValidator validator = new GXValidateCallRemoteServiceValidator();
        GXValidateCRS annotation = getAnnotation("annotatedField");
        TestRemoteValidateService service = new TestRemoteValidateService();
        service.throwException = true;

        try (MockedStatic<GXSpringContextUtils> springContext = Mockito.mockStatic(GXSpringContextUtils.class)) {
            springContext.when(() -> GXSpringContextUtils.getBean(TestRemoteValidateService.class)).thenReturn(service);
            validator.initialize(annotation);

            GXBusinessException exception = assertThrows(GXBusinessException.class,
                    () -> validator.isValid("ok", Mockito.mock(ConstraintValidatorContext.class)));

            assertEquals("Remote validate service failed", exception.getMessage());
            assertInstanceOf(IllegalStateException.class, exception.getCause());
            assertEquals("remote failed", exception.getCause().getMessage());
        }
    }

    @Test
    void shouldWrapUnsupportedOperationExceptionWhenRemoteServiceThrows() throws Exception {
        GXValidateCallRemoteServiceValidator validator = new GXValidateCallRemoteServiceValidator();
        GXValidateCRS annotation = getAnnotation("annotatedField");
        TestRemoteValidateService service = new TestRemoteValidateService();
        service.failure = new UnsupportedOperationException("unsupported");

        try (MockedStatic<GXSpringContextUtils> springContext = Mockito.mockStatic(GXSpringContextUtils.class)) {
            springContext.when(() -> GXSpringContextUtils.getBean(TestRemoteValidateService.class)).thenReturn(service);
            validator.initialize(annotation);

            GXBusinessException exception = assertThrows(GXBusinessException.class,
                    () -> validator.isValid("ok", Mockito.mock(ConstraintValidatorContext.class)));

            assertEquals("Remote validate service failed", exception.getMessage());
            assertSame(service.failure, exception.getCause());
        }
    }

    @Test
    void shouldRethrowBusinessExceptionWhenRemoteServiceThrows() throws Exception {
        assertFrameworkExceptionRethrown(new GXBusinessException("business failed"));
    }

    @Test
    void shouldRethrowConciseBusinessExceptionWhenRemoteServiceThrows() throws Exception {
        assertFrameworkExceptionRethrown(new GXConciseBusinessException("concise failed", 400));
    }

    @Test
    void shouldRethrowBeanValidateExceptionWhenRemoteServiceThrows() throws Exception {
        assertFrameworkExceptionRethrown(new GXBeanValidateException("bean validate failed", 400, Dict.create()));
    }

    @Test
    void shouldClearPreviousServiceWhenReinitializeMissingBean() throws Exception {
        GXValidateCallRemoteServiceValidator validator = new GXValidateCallRemoteServiceValidator();
        TestRemoteValidateService service = new TestRemoteValidateService();
        GXValidateCRS annotation = getAnnotation("annotatedField");
        ConstraintValidatorContext context = Mockito.mock(ConstraintValidatorContext.class);

        try (MockedStatic<GXSpringContextUtils> springContext = Mockito.mockStatic(GXSpringContextUtils.class)) {
            springContext.when(() -> GXSpringContextUtils.getBean(TestRemoteValidateService.class))
                    .thenReturn(service, (TestRemoteValidateService) null);

            validator.initialize(annotation);
            assertTrue(validator.isValid("ok", context));

            assertThrows(GXBusinessException.class, () -> validator.initialize(annotation));
            GXBusinessException exception = assertThrows(GXBusinessException.class,
                    () -> validator.isValid("ok", context));

            assertEquals("Remote validate service is not initialized", exception.getMessage());
        }
    }

    @Test
    void shouldReportDefaultMessageWhenBeanValidationFails() {
        TestRemoteValidateService service = new TestRemoteValidateService();

        try (MockedStatic<GXSpringContextUtils> springContext = Mockito.mockStatic(GXSpringContextUtils.class);
             ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            springContext.when(() -> GXSpringContextUtils.getBean(TestRemoteValidateService.class)).thenReturn(service);

            Set<ConstraintViolation<AnnotatedBean>> violations = factory.getValidator()
                    .validate(new AnnotatedBean("bad"));

            assertEquals(1, violations.size());
            ConstraintViolation<AnnotatedBean> violation = violations.iterator().next();
            assertEquals("annotatedField", violation.getPropertyPath().toString());
            assertEquals("Validation failed", violation.getMessage());
        }
    }

    @Test
    void shouldApplyRemoteCustomViolationWhenBeanValidationFails() {
        CustomMessageRemoteValidateService service = new CustomMessageRemoteValidateService();

        try (MockedStatic<GXSpringContextUtils> springContext = Mockito.mockStatic(GXSpringContextUtils.class);
             ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            springContext.when(() -> GXSpringContextUtils.getBean(CustomMessageRemoteValidateService.class))
                    .thenReturn(service);

            Set<ConstraintViolation<CustomMessageBean>> violations = factory.getValidator()
                    .validate(new CustomMessageBean("bad"));

            assertEquals(1, violations.size());
            ConstraintViolation<CustomMessageBean> violation = violations.iterator().next();
            assertEquals("customMessageField", violation.getPropertyPath().toString());
            assertEquals("remote rejected the value", violation.getMessage());
        }
    }

    @Test
    void shouldApplyAnnotationMessageWhenBeanValidationFails() {
        TestRemoteValidateService service = new TestRemoteValidateService();

        try (MockedStatic<GXSpringContextUtils> springContext = Mockito.mockStatic(GXSpringContextUtils.class);
             ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            springContext.when(() -> GXSpringContextUtils.getBean(TestRemoteValidateService.class)).thenReturn(service);

            Set<ConstraintViolation<CustomAnnotationMessageBean>> violations = factory.getValidator()
                    .validate(new CustomAnnotationMessageBean("bad"));

            assertEquals(1, violations.size());
            ConstraintViolation<CustomAnnotationMessageBean> violation = violations.iterator().next();
            assertEquals("customMessageAnnotationField", violation.getPropertyPath().toString());
            assertEquals("custom annotation failure", violation.getMessage());
        }
    }

    @Test
    void shouldPassWhenRemoteServiceAcceptsValueThroughBeanValidation() {
        TestRemoteValidateService service = new TestRemoteValidateService();

        try (MockedStatic<GXSpringContextUtils> springContext = Mockito.mockStatic(GXSpringContextUtils.class);
             ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            springContext.when(() -> GXSpringContextUtils.getBean(TestRemoteValidateService.class)).thenReturn(service);

            Set<ConstraintViolation<AnnotatedBean>> violations = factory.getValidator()
                    .validate(new AnnotatedBean("ok"));

            assertTrue(violations.isEmpty());
            assertEquals("ok", service.lastValue);
        }
    }

    @Test
    void shouldSkipRemoteServiceWhenValueIsNullThroughBeanValidation() {
        TestRemoteValidateService service = Mockito.spy(new TestRemoteValidateService());

        try (MockedStatic<GXSpringContextUtils> springContext = Mockito.mockStatic(GXSpringContextUtils.class);
             ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            springContext.when(() -> GXSpringContextUtils.getBean(TestRemoteValidateService.class)).thenReturn(service);

            Set<ConstraintViolation<AnnotatedBean>> violations = factory.getValidator()
                    .validate(new AnnotatedBean(null));

            assertTrue(violations.isEmpty());
            Mockito.verify(service, Mockito.never())
                    .callRemoteValidateService(Mockito.any(), Mockito.any(), Mockito.any());
        }
    }

    @Test
    void shouldRespectGroupsWhenValidatingThroughBeanValidation() {
        TestRemoteValidateService service = new TestRemoteValidateService();
        GroupedBean bean = new GroupedBean("bad");

        try (MockedStatic<GXSpringContextUtils> springContext = Mockito.mockStatic(GXSpringContextUtils.class);
             ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            springContext.when(() -> GXSpringContextUtils.getBean(TestRemoteValidateService.class)).thenReturn(service);

            Validator validator = factory.getValidator();
            assertTrue(validator.validate(bean).isEmpty());

            Set<ConstraintViolation<GroupedBean>> groupedViolations = validator.validate(bean, GXAddGroup.class);
            assertEquals(1, groupedViolations.size());
            ConstraintViolation<GroupedBean> violation = groupedViolations.iterator().next();
            assertEquals("groupedField", violation.getPropertyPath().toString());
            assertEquals("Validation failed", violation.getMessage());
        }
    }

    @Test
    void shouldValidateMethodReturnValueWhenConstraintOnMethod() throws Exception {
        TestRemoteValidateService service = new TestRemoteValidateService();
        Method method = MethodReturnBean.class.getMethod("validatedReturn", String.class);

        try (MockedStatic<GXSpringContextUtils> springContext = Mockito.mockStatic(GXSpringContextUtils.class);
             ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            springContext.when(() -> GXSpringContextUtils.getBean(TestRemoteValidateService.class)).thenReturn(service);

            Set<ConstraintViolation<MethodReturnBean>> violations = factory.getValidator().forExecutables()
                    .validateReturnValue(new MethodReturnBean(), method, "bad");

            assertEquals(1, violations.size());
            ConstraintViolation<MethodReturnBean> violation = violations.iterator().next();
            assertTrue(violation.getPropertyPath().toString().contains("validatedReturn"));
            assertEquals("Validation failed", violation.getMessage());
        }
    }

    @Test
    void shouldWrapFrameworkExceptionCauseWhenBeanValidationFails() {
        List<RuntimeException> frameworkExceptions = List.of(
                new GXBusinessException("business failed"),
                new GXConciseBusinessException("concise failed", 400),
                new GXBeanValidateException("bean validate failed", 400, Dict.create()));

        for (RuntimeException failure : frameworkExceptions) {
            TestRemoteValidateService service = new TestRemoteValidateService();
            service.failure = failure;
            try (MockedStatic<GXSpringContextUtils> springContext = Mockito.mockStatic(GXSpringContextUtils.class);
                 ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
                springContext.when(() -> GXSpringContextUtils.getBean(TestRemoteValidateService.class))
                        .thenReturn(service);

                ValidationException exception = assertThrows(ValidationException.class,
                        () -> factory.getValidator().validate(new AnnotatedBean("bad")));

                assertSame(failure, exception.getCause());
            }
        }
    }

    @Test
    void shouldWrapMissingServiceBeanAsValidationExceptionWhenBeanValidationFails() {
        try (MockedStatic<GXSpringContextUtils> springContext = Mockito.mockStatic(GXSpringContextUtils.class);
             ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            springContext.when(() -> GXSpringContextUtils.getBean(MissingRemoteValidateService.class))
                    .thenReturn(null);

            Validator validator = assertDoesNotThrow(factory::getValidator);
            ValidationException exception = assertThrows(ValidationException.class,
                    () -> validator.validate(new MissingServiceBean("value")));

            assertInstanceOf(GXBusinessException.class, exception.getCause());
            assertEquals("Remote validate service is unavailable", exception.getCause().getMessage());
        }
    }

    @Test
    void annotationMessageIsAscii() throws Exception {
        GXValidateCRS annotation = getAnnotation("annotatedField");
        assertTrue(annotation.message().chars().allMatch(ch -> ch <= 127));
    }

    private void assertFrameworkExceptionRethrown(RuntimeException expected) throws Exception {
        GXValidateCallRemoteServiceValidator validator = new GXValidateCallRemoteServiceValidator();
        GXValidateCRS annotation = getAnnotation("annotatedField");
        TestRemoteValidateService service = new TestRemoteValidateService();
        service.failure = expected;

        try (MockedStatic<GXSpringContextUtils> springContext = Mockito.mockStatic(GXSpringContextUtils.class)) {
            springContext.when(() -> GXSpringContextUtils.getBean(TestRemoteValidateService.class)).thenReturn(service);
            validator.initialize(annotation);

            RuntimeException thrown = assertThrows(expected.getClass(),
                    () -> validator.isValid("ok", Mockito.mock(ConstraintValidatorContext.class)));

            assertSame(expected, thrown);
        }
    }

    private GXValidateCRS getAnnotation(String fieldName) throws NoSuchFieldException {
        Field field = GXValidateCallRemoteServiceValidatorTest.class.getDeclaredField(fieldName);
        return Objects.requireNonNull(field.getAnnotation(GXValidateCRS.class));
    }

    public static class TestRemoteValidateService implements GXCallRemoteValidateService {
        private RuntimeException failure;

        private boolean throwException;

        private Object lastValue;

        private @Nullable ConstraintValidatorContext lastContext;

        private @Nullable Dict lastParam;

        @Override
        public boolean callRemoteValidateService(Object value, ConstraintValidatorContext constraintValidatorContext, Dict param) {
            lastValue = value;
            lastContext = constraintValidatorContext;
            lastParam = param;
            if (failure != null) {
                throw failure;
            }
            if (throwException) {
                throw new IllegalStateException("remote failed");
            }
            return "ok".equals(value);
        }
    }

    public static class CustomMessageRemoteValidateService implements GXCallRemoteValidateService {
        @Override
        public boolean callRemoteValidateService(Object value, ConstraintValidatorContext constraintValidatorContext, Dict param) {
            if ("bad".equals(value)) {
                constraintValidatorContext.disableDefaultConstraintViolation();
                constraintValidatorContext.buildConstraintViolationWithTemplate("remote rejected the value")
                        .addConstraintViolation();
                return false;
            }
            return true;
        }
    }

    public static class MissingRemoteValidateService implements GXCallRemoteValidateService {
        @Override
        public boolean callRemoteValidateService(Object value, ConstraintValidatorContext constraintValidatorContext, Dict param) {
            return true;
        }
    }

    private static class AnnotatedBean {
        @GXValidateCRS(service = TestRemoteValidateService.class)
        private final String annotatedField;

        private AnnotatedBean(String annotatedField) {
            this.annotatedField = annotatedField;
        }
    }

    private static class CustomMessageBean {
        @GXValidateCRS(service = CustomMessageRemoteValidateService.class)
        private final String customMessageField;

        private CustomMessageBean(String customMessageField) {
            this.customMessageField = customMessageField;
        }
    }

    private static class CustomAnnotationMessageBean {
        @GXValidateCRS(service = TestRemoteValidateService.class, message = "custom annotation failure")
        private final String customMessageAnnotationField;

        private CustomAnnotationMessageBean(String customMessageAnnotationField) {
            this.customMessageAnnotationField = customMessageAnnotationField;
        }
    }

    private static class MissingServiceBean {
        @GXValidateCRS(service = MissingRemoteValidateService.class)
        private final String missingServiceField;

        private MissingServiceBean(String missingServiceField) {
            this.missingServiceField = missingServiceField;
        }
    }

    private static class GroupedBean {
        @GXValidateCRS(service = TestRemoteValidateService.class, groups = GXAddGroup.class)
        private final String groupedField;

        private GroupedBean(String groupedField) {
            this.groupedField = groupedField;
        }
    }

    public static class MethodReturnBean {
        @GXValidateCRS(service = TestRemoteValidateService.class)
        public String validatedReturn(String value) {
            return value;
        }
    }
}
