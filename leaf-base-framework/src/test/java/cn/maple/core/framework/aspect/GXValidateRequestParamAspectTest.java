package cn.maple.core.framework.aspect;

import cn.maple.core.framework.exception.GXBeanValidateException;
import cn.maple.core.framework.util.GXSpringContextUtils;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import jakarta.validation.ValidatorFactory;
import jakarta.validation.executable.ExecutableValidator;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.aspectj.lang.ProceedingJoinPoint;
import org.aspectj.lang.reflect.MethodSignature;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.springframework.aop.aspectj.annotation.AspectJProxyFactory;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.validation.beanvalidation.LocalValidatorFactoryBean;
import org.springframework.web.bind.annotation.GetMapping;

import java.lang.reflect.Method;
import java.util.Collections;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GXValidateRequestParamAspectTest {
    private final GXValidateRequestParamAspect aspect = new GXValidateRequestParamAspect();

    @AfterEach
    void tearDown() {
        aspect.closeValidatorFactory();
    }

    @Test
    void aroundRejectsInvalidGetMappingParameter() throws Throwable {
        ValidateTarget target = new ValidateTarget();
        Method method = ValidateTarget.class.getMethod("find", String.class);
        ProceedingJoinPoint point = point(target, method, new Object[]{""});

        try (MockedStatic<GXSpringContextUtils> springContext = Mockito.mockStatic(GXSpringContextUtils.class)) {
            springContext.when(() -> GXSpringContextUtils.getBean(Validator.class)).thenReturn(null);

            GXBeanValidateException exception = assertThrows(GXBeanValidateException.class, () -> aspect.around(point));

            assertEquals(500, exception.getCode());
            verify(point, Mockito.never()).proceed();
        }
    }

    @Test
    void aroundUsesJoinPointTargetWithoutLookingUpBeanByDeclaringClass() throws Throwable {
        ValidateTarget target = new ValidateTarget();
        Method method = ValidateTarget.class.getMethod("find", String.class);
        ProceedingJoinPoint point = point(target, method, new Object[]{"ok"});
        stubProceed(point, "value");

        try (MockedStatic<GXSpringContextUtils> springContext = Mockito.mockStatic(GXSpringContextUtils.class)) {
            springContext.when(() -> GXSpringContextUtils.getBean(Validator.class)).thenReturn(null);

            assertEquals("value", aspect.around(point));
            springContext.verify(() -> GXSpringContextUtils.getBean(ValidateTarget.class), never());
        }
    }

    @Test
    void aroundFallsBackToSpringBeanWhenJoinPointTargetIsUnavailable() throws Throwable {
        ValidateTarget target = new ValidateTarget();
        Method method = ValidateTarget.class.getMethod("find", String.class);
        ProceedingJoinPoint point = point(null, method, new Object[]{"ok"});
        stubProceed(point, "value");

        try (MockedStatic<GXSpringContextUtils> springContext = Mockito.mockStatic(GXSpringContextUtils.class)) {
            springContext.when(() -> GXSpringContextUtils.getBean(Validator.class)).thenReturn(null);
            springContext.when(() -> GXSpringContextUtils.getBean(ValidateTarget.class)).thenReturn(target);

            assertEquals("value", aspect.around(point));
        }
    }

    @Test
    void shouldUseSpringValidatorBeanWhenAvailable() throws Throwable {
        ValidateTarget target = new ValidateTarget();
        Method method = ValidateTarget.class.getMethod("find", String.class);
        ProceedingJoinPoint point = point(target, method, new Object[]{"ok"});
        stubProceed(point, "value");
        ExecutableValidator executableValidator = mock(ExecutableValidator.class);
        Validator springValidator = mock(Validator.class);
        when(springValidator.forExecutables()).thenReturn(executableValidator);
        when(executableValidator.validateParameters(any(), any(Method.class), any(Object[].class)))
                .thenReturn(Collections.emptySet());

        try (MockedStatic<GXSpringContextUtils> springContext = Mockito.mockStatic(GXSpringContextUtils.class)) {
            springContext.when(() -> GXSpringContextUtils.getBean(Validator.class)).thenReturn(springValidator);

            assertEquals("value", aspect.around(point));
        }

        verify(executableValidator).validateParameters(eq(target), eq(method), eq(new Object[]{"ok"}));
        assertNull(ReflectionTestUtils.getField(aspect, "ownedValidatorFactory"));
    }

    @Test
    void shouldMergeSameParameterViolationsAndReplaceFieldNamePlaceholder() throws Throwable {
        ValidateTarget target = new ValidateTarget();
        Method method = ValidateTarget.class.getMethod("multi", String.class);
        ProceedingJoinPoint point = point(target, method, new Object[]{""});

        try (MockedStatic<GXSpringContextUtils> springContext = Mockito.mockStatic(GXSpringContextUtils.class);
             ValidatorFactory factory = Validation.buildDefaultValidatorFactory()) {
            springContext.when(() -> GXSpringContextUtils.getBean(Validator.class)).thenReturn(factory.getValidator());

            GXBeanValidateException exception = assertThrows(GXBeanValidateException.class, () -> aspect.around(point));

            Map<?, ?> data = exception.getData();
            assertEquals(1, data.size());
            String fieldName = String.valueOf(data.keySet().iterator().next());
            String message = String.valueOf(data.get(fieldName));
            assertTrue(message.contains(fieldName + " first"), message);
            assertTrue(message.contains("; "), message);
            assertTrue(message.contains(fieldName + " second"), message);
        }
    }

    @Test
    void shouldValidateThroughSpringAopProxy() {
        ValidateTarget target = new ValidateTarget();
        GXValidateRequestParamAspect localAspect = new GXValidateRequestParamAspect();
        AspectJProxyFactory proxyFactory = new AspectJProxyFactory(target);
        proxyFactory.addAspect(localAspect);
        ValidateTarget proxy = proxyFactory.getProxy();

        try (MockedStatic<GXSpringContextUtils> springContext = Mockito.mockStatic(GXSpringContextUtils.class)) {
            springContext.when(() -> GXSpringContextUtils.getBean(Validator.class)).thenReturn(null);

            GXBeanValidateException exception = assertThrows(GXBeanValidateException.class, () -> proxy.find(""));
            assertEquals(500, exception.getCode());
            assertEquals("ok", proxy.find("ok"));
        } finally {
            localAspect.closeValidatorFactory();
        }
    }

    @Test
    void closeValidatorFactoryIsIdempotentForOwnedFactory() throws Throwable {
        GXValidateRequestParamAspect localAspect = new GXValidateRequestParamAspect();
        ValidateTarget target = new ValidateTarget();
        Method method = ValidateTarget.class.getMethod("find", String.class);
        ProceedingJoinPoint point = point(target, method, new Object[]{"ok"});
        stubProceed(point, "value");

        try (MockedStatic<GXSpringContextUtils> springContext = Mockito.mockStatic(GXSpringContextUtils.class)) {
            springContext.when(() -> GXSpringContextUtils.getBean(Validator.class)).thenReturn(null);
            assertEquals("value", localAspect.around(point));
        }

        assertNotNull(ReflectionTestUtils.getField(localAspect, "ownedValidatorFactory"));
        localAspect.closeValidatorFactory();
        assertNull(ReflectionTestUtils.getField(localAspect, "ownedValidatorFactory"));
        localAspect.closeValidatorFactory();
    }

    @Test
    void closeValidatorFactoryDoesNotCloseSpringValidatorBean() throws Throwable {
        ValidateTarget target = new ValidateTarget();
        Method method = ValidateTarget.class.getMethod("find", String.class);
        ProceedingJoinPoint point = point(target, method, new Object[]{"ok"});
        stubProceed(point, "value");
        ExecutableValidator executableValidator = mock(ExecutableValidator.class);
        LocalValidatorFactoryBean springValidator = mock(LocalValidatorFactoryBean.class);
        when(springValidator.forExecutables()).thenReturn(executableValidator);
        when(executableValidator.validateParameters(any(), any(Method.class), any(Object[].class)))
                .thenReturn(Collections.emptySet());

        try (MockedStatic<GXSpringContextUtils> springContext = Mockito.mockStatic(GXSpringContextUtils.class)) {
            springContext.when(() -> GXSpringContextUtils.getBean(Validator.class)).thenReturn(springValidator);
            assertEquals("value", aspect.around(point));
        }

        aspect.closeValidatorFactory();
        verify(springValidator, never()).close();
    }

    private void stubProceed(ProceedingJoinPoint point, Object result) throws Throwable {
        when(point.proceed()).thenReturn(result);
        when(point.proceed(any(Object[].class))).thenReturn(result);
    }

    private ProceedingJoinPoint point(Object target, Method method, Object[] args) {
        ProceedingJoinPoint point = mock(ProceedingJoinPoint.class);
        MethodSignature signature = mock(MethodSignature.class);
        when(point.getSignature()).thenReturn(signature);
        when(point.getTarget()).thenReturn(target);
        when(point.getArgs()).thenReturn(args);
        when(signature.getMethod()).thenReturn(method);
        return point;
    }

    static class ValidateTarget {
        @GetMapping("/find")
        public String find(@NotBlank String name) {
            return name;
        }

        @GetMapping("/multi")
        public String multi(@NotBlank(message = "{fieldName} first")
                            @Size(min = 5, message = "{fieldName} second") String name) {
            return name;
        }
    }
}
