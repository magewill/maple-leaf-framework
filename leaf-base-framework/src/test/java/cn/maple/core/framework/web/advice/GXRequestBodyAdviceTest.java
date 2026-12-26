package cn.maple.core.framework.web.advice;

import cn.maple.core.framework.dto.protocol.req.GXBaseReqProtocol;
import cn.maple.core.framework.exception.GXBeanValidateException;
import cn.maple.core.framework.service.GXRequestBodyAdviceService;
import cn.maple.core.framework.util.GXCommonUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.AnnotationConfigApplicationContext;
import org.springframework.core.MethodParameter;
import org.springframework.core.env.MapPropertySource;
import org.springframework.http.converter.StringHttpMessageConverter;
import org.springframework.http.server.ServletServerHttpRequest;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.lang.reflect.Method;
import java.util.HashMap;
import java.util.Map;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.when;

class GXRequestBodyAdviceTest {
    private static final String JSON_REQUEST_BODY = "JSON_REQUEST_BODY";

    private static <T> ObjectProvider<T> provider(T service) {
        @SuppressWarnings("unchecked")
        ObjectProvider<T> provider = mock(ObjectProvider.class);
        when(provider.getIfUnique()).thenReturn(service);
        when(provider.getIfAvailable()).thenReturn(service);
        return provider;
    }

    @AfterEach
    void tearDown() {
        RequestContextHolder.resetRequestAttributes();
    }

    @Test
    void supportsUsesDefaultProtocolScopeWhenServiceUnavailable() {
        GXRequestBodyAdvice advice = new GXRequestBodyAdvice(provider(null), false);

        assertTrue(advice.supports(null, ValidRequest.class, null));
        assertFalse(advice.supports(null, String.class, null));
    }

    @Test
    void supportsAllRequestBodiesWhenConfigured() {
        GXRequestBodyAdvice advice = new GXRequestBodyAdvice(provider(null), true);

        assertTrue(advice.supports(null, String.class, null));
    }

    @Test
    void supportsCachesCaptureAllRequestBodiesFlag() {
        try (MockedStatic<GXCommonUtils> commonUtils = Mockito.mockStatic(GXCommonUtils.class)) {
            commonUtils.when(() -> GXCommonUtils.getEnvironmentValue(
                    "maple.framework.web.advice.capture-all-request-bodies", boolean.class, false
            )).thenReturn(true);

            GXRequestBodyAdvice advice = new GXRequestBodyAdvice(provider(null));

            assertTrue(advice.supports(null, String.class, null));
            assertTrue(advice.supports(null, ValidRequest.class, null));
            commonUtils.verify(() -> GXCommonUtils.getEnvironmentValue(
                    "maple.framework.web.advice.capture-all-request-bodies", boolean.class, false
            ), times(1));
        }
    }

    @Test
    void captureAllRequestBodiesPropertyIsInjectedFromSpringEnvironment() {
        try (AnnotationConfigApplicationContext context = new AnnotationConfigApplicationContext()) {
            context.getEnvironment().getPropertySources().addFirst(new MapPropertySource("test", Map.of(
                    "maple.framework.web.advice.capture-all-request-bodies", "true")));
            context.register(GXRequestBodyAdvice.class);
            context.refresh();

            GXRequestBodyAdvice advice = context.getBean(GXRequestBodyAdvice.class);

            assertTrue(advice.supports(null, String.class, null));
        }
    }

    @Test
    void afterBodyReadDoesNotRequireRequestContext() {
        GXRequestBodyAdvice advice = new GXRequestBodyAdvice(provider(null));

        assertDoesNotThrow(() -> advice.afterBodyRead(new ValidRequest(), null, null, ValidRequest.class, null));
    }

    @Test
    void afterBodyReadStoresSerializedJsonBodyWithoutOverwritingExistingAttribute() {
        GXRequestBodyAdvice advice = new GXRequestBodyAdvice(provider(null), true);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/body");
        ServletServerHttpRequest inputMessage = new ServletServerHttpRequest(request);
        Map<String, Object> body = Map.of("name", "maple");
        MethodParameter parameter = bodyParameter();

        advice.afterBodyRead(body, inputMessage, parameter, Map.class, StringHttpMessageConverter.class);

        Object stored = request.getAttribute(JSON_REQUEST_BODY);
        assertNotNull(stored);
        assertTrue(stored.toString().contains("\"name\":\"maple\""), stored.toString());

        advice.afterBodyRead(Map.of("name", "other"), inputMessage, parameter, Map.class, StringHttpMessageConverter.class);
        assertEquals(stored, request.getAttribute(JSON_REQUEST_BODY));
    }

    @Test
    void afterBodyReadStoresJsonBodyIntoCurrentContextRequestWhenDifferent() {
        GXRequestBodyAdvice advice = new GXRequestBodyAdvice(provider(null), true);
        MockHttpServletRequest inputRequest = new MockHttpServletRequest("POST", "/input");
        MockHttpServletRequest contextRequest = new MockHttpServletRequest("POST", "/context");
        RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(contextRequest));
        ServletServerHttpRequest inputMessage = new ServletServerHttpRequest(inputRequest);

        advice.afterBodyRead(Map.of("name", "maple"), inputMessage, bodyParameter(), Map.class, StringHttpMessageConverter.class);

        assertNotNull(inputRequest.getAttribute(JSON_REQUEST_BODY));
        assertEquals(inputRequest.getAttribute(JSON_REQUEST_BODY), contextRequest.getAttribute(JSON_REQUEST_BODY));
    }

    @Test
    void afterBodyReadSkipsStoringBodyWhenJsonSerializationFails() {
        GXRequestBodyAdvice advice = new GXRequestBodyAdvice(provider(null), true);
        MockHttpServletRequest request = new MockHttpServletRequest("POST", "/body");
        ServletServerHttpRequest inputMessage = new ServletServerHttpRequest(request);
        Map<String, Object> cyclic = new HashMap<>();
        cyclic.put("self", cyclic);

        assertDoesNotThrow(() -> advice.afterBodyRead(cyclic, inputMessage, bodyParameter(), Map.class, StringHttpMessageConverter.class));
        assertNull(request.getAttribute(JSON_REQUEST_BODY));
    }

    @Test
    void defaultServicePropagatesValidationFailure() {
        GXRequestBodyAdviceService service = new GXRequestBodyAdviceService() {
        };

        assertThrows(GXBeanValidateException.class,
                () -> service.afterBodyRead(new InvalidRequest(), null, null, InvalidRequest.class, null));
    }

    private static MethodParameter bodyParameter() {
        try {
            Method method = PayloadTarget.class.getDeclaredMethod("handle", Map.class);
            return new MethodParameter(method, 0);
        } catch (NoSuchMethodException e) {
            throw new AssertionError(e);
        }
    }

    static class PayloadTarget {
        @SuppressWarnings("unused")
        void handle(Map<String, Object> body) {
        }
    }

    static class ValidRequest extends GXBaseReqProtocol {
        protected void verify() {
        }
    }

    static class InvalidRequest extends GXBaseReqProtocol {
        protected void verify() {
            throw new GXBeanValidateException("invalid");
        }
    }
}
