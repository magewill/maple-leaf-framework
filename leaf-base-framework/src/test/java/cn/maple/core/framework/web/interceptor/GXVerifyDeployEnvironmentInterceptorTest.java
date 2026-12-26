package cn.maple.core.framework.web.interceptor;

import cn.hutool.json.JSONNull;
import cn.hutool.json.JSONObject;
import cn.hutool.json.JSONUtil;
import cn.maple.core.framework.constant.GXCommonConstant;
import cn.maple.core.framework.util.GXCommonUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.mockito.MockedStatic;
import org.mockito.Mockito;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GXVerifyDeployEnvironmentInterceptorTest {
    private static final String VERIFY_PROPERTY = "verify.deploy.environment";
    private static final String DEPLOY_ENV = "DEPLOY_ENV";
    private final GXVerifyDeployEnvironmentInterceptor interceptor = new GXVerifyDeployEnvironmentInterceptor();
    private String originalDeployEnv;

    @AfterEach
    void restoreSystemProperty() {
        if (originalDeployEnv == null) {
            System.clearProperty(DEPLOY_ENV);
        } else {
            System.setProperty(DEPLOY_ENV, originalDeployEnv);
        }
    }

    @Test
    void allowsRequestWhenVerificationIsDisabled() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        try (MockedStatic<GXCommonUtils> commonUtils = Mockito.mockStatic(GXCommonUtils.class)) {
            commonUtils.when(() -> GXCommonUtils.getEnvironmentValue(VERIFY_PROPERTY, boolean.class, false)).thenReturn(false);

            assertTrue(interceptor.preHandle(request, response, new Object()));
        }
        assertEquals(200, response.getStatus());
    }

    @Test
    void allowsRequestWhenRequestHeaderSystemPropertyAndProfileMatch() throws Exception {
        setDeployEnv("prod");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(GXCommonConstant.DEPLOY_REQUEST_ENV_HEADER_NAME, "prod");
        MockHttpServletResponse response = new MockHttpServletResponse();

        try (MockedStatic<GXCommonUtils> commonUtils = Mockito.mockStatic(GXCommonUtils.class)) {
            commonUtils.when(() -> GXCommonUtils.getEnvironmentValue(VERIFY_PROPERTY, boolean.class, false)).thenReturn(true);
            commonUtils.when(GXCommonUtils::getActiveProfile).thenReturn("prod");

            assertTrue(interceptor.preHandle(request, response, new Object()));
        }
        assertEquals(200, response.getStatus());
    }

    @Test
    void rejectsRequestWithForbiddenStatusAndJsonBodyWhenEnvironmentMismatches() throws Exception {
        setDeployEnv("prod");
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.addHeader(GXCommonConstant.DEPLOY_REQUEST_ENV_HEADER_NAME, "dev");
        MockHttpServletResponse response = new MockHttpServletResponse();

        try (MockedStatic<GXCommonUtils> commonUtils = Mockito.mockStatic(GXCommonUtils.class)) {
            commonUtils.when(() -> GXCommonUtils.getEnvironmentValue(VERIFY_PROPERTY, boolean.class, false)).thenReturn(true);
            commonUtils.when(GXCommonUtils::getActiveProfile).thenReturn("prod");

            assertFalse(interceptor.preHandle(request, response, new Object()));
        }

        assertEquals(403, response.getStatus());
        assertNull(response.getHeader("Allow"));
        assertTrue(response.getContentType().startsWith("application/json"));
        JSONObject body = JSONUtil.parseObj(response.getContentAsString());
        assertEquals(403, body.getInt("code"));
        assertEquals("Deploy environment mismatch", body.getStr("msg"));
        assertTrue(body.containsKey("data"));
        assertTrue(body.get("data") instanceof JSONNull);
    }

    @Test
    void rejectsRequestWhenRequestHeaderIsMissing() throws Exception {
        setDeployEnv("prod");
        MockHttpServletResponse response = new MockHttpServletResponse();

        try (MockedStatic<GXCommonUtils> commonUtils = Mockito.mockStatic(GXCommonUtils.class)) {
            commonUtils.when(() -> GXCommonUtils.getEnvironmentValue(VERIFY_PROPERTY, boolean.class, false)).thenReturn(true);
            commonUtils.when(GXCommonUtils::getActiveProfile).thenReturn("prod");

            assertFalse(interceptor.preHandle(new MockHttpServletRequest(), response, new Object()));
        }
        assertEquals(403, response.getStatus());
    }

    private void setDeployEnv(String value) {
        originalDeployEnv = System.getProperty(DEPLOY_ENV);
        System.setProperty(DEPLOY_ENV, value);
    }
}
