package cn.maple.core.framework.web.advice;

import cn.maple.core.framework.service.GXResponseBodyAdviceService;
import cn.maple.core.framework.util.GXCommonUtils;
import cn.maple.core.framework.util.GXResultUtils;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.core.MethodParameter;
import org.springframework.http.HttpHeaders;
import org.springframework.http.server.ServerHttpResponse;

import java.lang.reflect.Method;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GXResponseBodyAdviceTest {

    @Test
    void supportsUsesResultTypeAssignableDirection() throws Exception {
        GXResponseBodyAdvice advice = new GXResponseBodyAdvice(provider(null));

        assertTrue(advice.supports(returnType("result"), null));
        assertTrue(advice.supports(returnType("specialResult"), null));
        assertFalse(advice.supports(returnType("object"), null));
    }

    @Test
    void delegatesSupportsAndBeforeBodyWriteToRegisteredService() {
        GXResponseBodyAdviceService service = mock(GXResponseBodyAdviceService.class);
        MethodParameter returnType = returnTypeUnchecked();
        when(service.supports(returnType, null)).thenReturn(true);
        when(service.buildCookies()).thenReturn(java.util.List.of("custom=1"));
        when(service.beforeBodyWrite(Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any(), Mockito.any()))
                .thenReturn("handled");
        GXResponseBodyAdvice advice = new GXResponseBodyAdvice(provider(service));
        ServerHttpResponse response = response();
        HttpHeaders headers = response.getHeaders();

        try (MockedStatic<GXCommonUtils> commonUtils = Mockito.mockStatic(GXCommonUtils.class)) {
            commonUtils.when(() -> GXCommonUtils.getEnvironmentValue("cors.allow.credentials", boolean.class, false)).thenReturn(true);

            assertTrue(advice.supports(returnType, null));
            Object result = advice.beforeBodyWrite("body", null, null, null, null, response);

            assertEquals("handled", result);
        }
        assertEquals("custom=1", headers.getFirst(HttpHeaders.SET_COOKIE));
        verify(service).supports(returnType, null);
        verify(service).buildCookies();
    }

    @Test
    void issuesUserDataCookieWhenCredentialsVirusIdAndSecretAreConfigured() {
        GXResponseBodyAdvice advice = new GXResponseBodyAdvice(provider(null));
        ServerHttpResponse response = response();

        try (MockedStatic<GXCommonUtils> commonUtils = Mockito.mockStatic(GXCommonUtils.class)) {
            commonUtils.when(() -> GXCommonUtils.getEnvironmentValue("cors.allow.credentials", boolean.class, false)).thenReturn(true);
            commonUtils.when(() -> GXCommonUtils.getEnvironmentValue("cors.cookie.secure", boolean.class, false)).thenReturn(true);
            commonUtils.when(() -> GXCommonUtils.getEnvironmentValue("cors.cookie.secret", String.class)).thenReturn("test-secret");
            commonUtils.when(() -> GXCommonUtils.getEnvironmentValue("cors.cookie.duration", Integer.class, 300)).thenReturn(300);
            commonUtils.when(() -> GXCommonUtils.getEnvironmentValue("cors.cookie.virusId", String.class)).thenReturn("virus-1");

            Object result = advice.beforeBodyWrite("body", null, null, null, null, response);

            assertEquals("body", result);
        }

        String setCookie = response.getHeaders().getFirst(HttpHeaders.SET_COOKIE);
        assertNotNull(setCookie);
        assertTrue(setCookie.startsWith("UserData="), setCookie);
        assertTrue(setCookie.contains("HttpOnly"), setCookie);
        assertTrue(setCookie.contains("Secure"), setCookie);
        assertTrue(setCookie.contains("SameSite=Lax"), setCookie);
    }

    @Test
    void skipsUserDataCookieWhenCredentialsAreNotAllowed() {
        GXResponseBodyAdvice advice = new GXResponseBodyAdvice(provider(null));
        ServerHttpResponse response = response();

        try (MockedStatic<GXCommonUtils> commonUtils = Mockito.mockStatic(GXCommonUtils.class)) {
            commonUtils.when(() -> GXCommonUtils.getEnvironmentValue("cors.allow.credentials", boolean.class, false)).thenReturn(false);

            advice.beforeBodyWrite("body", null, null, null, null, response);
        }
        assertNull(response.getHeaders().getFirst(HttpHeaders.SET_COOKIE));
    }

    @Test
    void skipsUserDataCookieWhenVirusIdIsBlank() {
        GXResponseBodyAdvice advice = new GXResponseBodyAdvice(provider(null));
        ServerHttpResponse response = response();

        try (MockedStatic<GXCommonUtils> commonUtils = Mockito.mockStatic(GXCommonUtils.class)) {
            commonUtils.when(() -> GXCommonUtils.getEnvironmentValue("cors.allow.credentials", boolean.class, false)).thenReturn(true);
            commonUtils.when(() -> GXCommonUtils.getEnvironmentValue("cors.cookie.virusId", String.class)).thenReturn("  ");

            advice.beforeBodyWrite("body", null, null, null, null, response);
        }
        assertNull(response.getHeaders().getFirst(HttpHeaders.SET_COOKIE));
    }

    @Test
    void skipsUserDataCookieWhenSecretIsMissingInsteadOfUsingHardcodedDefault() {
        GXResponseBodyAdvice advice = new GXResponseBodyAdvice(provider(null));
        ServerHttpResponse response = response();

        try (MockedStatic<GXCommonUtils> commonUtils = Mockito.mockStatic(GXCommonUtils.class)) {
            commonUtils.when(() -> GXCommonUtils.getEnvironmentValue("cors.allow.credentials", boolean.class, false)).thenReturn(true);
            commonUtils.when(() -> GXCommonUtils.getEnvironmentValue("cors.cookie.secure", boolean.class, false)).thenReturn(false);
            commonUtils.when(() -> GXCommonUtils.getEnvironmentValue("cors.cookie.secret", String.class)).thenReturn("");
            commonUtils.when(() -> GXCommonUtils.getEnvironmentValue("cors.cookie.duration", Integer.class, 300)).thenReturn(300);
            commonUtils.when(() -> GXCommonUtils.getEnvironmentValue("cors.cookie.virusId", String.class)).thenReturn("virus-1");

            advice.beforeBodyWrite("body", null, null, null, null, response);
        }
        assertNull(response.getHeaders().getFirst(HttpHeaders.SET_COOKIE));
    }

    private static MethodParameter returnType(String methodName) throws NoSuchMethodException {
        Method method = Controller.class.getDeclaredMethod(methodName);
        return new MethodParameter(method, -1);
    }

    private static MethodParameter returnTypeUnchecked() {
        try {
            return returnType("result");
        } catch (NoSuchMethodException e) {
            throw new AssertionError(e);
        }
    }

    private static ServerHttpResponse response() {
        ServerHttpResponse response = mock(ServerHttpResponse.class);
        HttpHeaders headers = new HttpHeaders();
        when(response.getHeaders()).thenReturn(headers);
        return response;
    }

    private static ObjectProvider<GXResponseBodyAdviceService> provider(GXResponseBodyAdviceService service) {
        @SuppressWarnings("unchecked")
        ObjectProvider<GXResponseBodyAdviceService> provider = mock(ObjectProvider.class);
        when(provider.getIfUnique()).thenReturn(service);
        return provider;
    }

    static class Controller {
        GXResultUtils<String> result() {
            return GXResultUtils.ok();
        }

        SpecialResult specialResult() {
            return new SpecialResult();
        }

        Object object() {
            return new Object();
        }
    }

    static class SpecialResult extends GXResultUtils<String> {
    }
}
