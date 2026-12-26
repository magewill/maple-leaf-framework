package cn.maple.core.framework.web.interceptor;

import cn.maple.core.framework.util.GXTraceIdContextUtils;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GXTraceIdInterceptorTest {
    private final GXTraceIdInterceptor interceptor = new GXTraceIdInterceptor();

    @AfterEach
    void tearDown() {
        GXTraceIdContextUtils.removeTraceId();
    }

    @Test
    void preHandleWritesRequestAttributeTraceIdToResponseHeader() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setAttribute(GXTraceIdContextUtils.TRACE_ID_KEY, "trace-from-attribute");
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertTrue(interceptor.preHandle(request, response, new Object()));
        assertEquals("trace-from-attribute", response.getHeader(GXTraceIdContextUtils.TRACE_ID_KEY));
    }

    @Test
    void preHandleFallsBackToCurrentMdcTraceId() throws Exception {
        GXTraceIdContextUtils.putTraceId("trace-from-mdc");
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertTrue(interceptor.preHandle(request, response, new Object()));
        assertEquals("trace-from-mdc", response.getHeader(GXTraceIdContextUtils.TRACE_ID_KEY));
    }

    @Test
    void preHandleWritesEmptyHeaderWhenNoTraceIdIsAvailable() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest();
        MockHttpServletResponse response = new MockHttpServletResponse();

        assertTrue(interceptor.preHandle(request, response, new Object()));
        assertEquals("", response.getHeader(GXTraceIdContextUtils.TRACE_ID_KEY));
    }
}
