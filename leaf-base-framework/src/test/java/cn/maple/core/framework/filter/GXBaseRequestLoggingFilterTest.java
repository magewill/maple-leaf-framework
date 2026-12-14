package cn.maple.core.framework.filter;

import cn.maple.core.framework.util.GXTraceIdContextUtils;
import jakarta.servlet.http.HttpServlet;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.slf4j.MDC;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertNull;
import static org.junit.jupiter.api.Assertions.assertNotNull;

@DisplayName("GXBaseRequestLoggingFilter")
class GXBaseRequestLoggingFilterTest {
    private static final String CUSTOM_MDC_KEY = "test-user-id";

    private final GXBaseRequestLoggingFilter filter = new GXBaseRequestLoggingFilter();

    @AfterEach
    void clearMdc() {
        MDC.clear();
    }

    @Test
    @DisplayName("restores the caller MDC after the request")
    void shouldRestoreCallerMdcWhenRequestWritesCustomKeys() throws Exception {
        MDC.put(CUSTOM_MDC_KEY, "outer");
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/test");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain(new HttpServlet() {
            @Override
            protected void service(HttpServletRequest req, HttpServletResponse res) {
                MDC.put(CUSTOM_MDC_KEY, "inner");
                MDC.put("request-scoped", "value");
            }
        });

        filter.doFilter(request, response, chain);

        assertEquals("outer", MDC.get(CUSTOM_MDC_KEY));
        assertNull(MDC.get("request-scoped"));
    }

    @Test
    @DisplayName("drops every request scoped MDC key when the thread had no context")
    void shouldClearRequestScopedMdcWhenNoCallerContextExists() throws Exception {
        MDC.clear();
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/test");
        MockHttpServletResponse response = new MockHttpServletResponse();
        MockFilterChain chain = new MockFilterChain(new HttpServlet() {
            @Override
            protected void service(HttpServletRequest req, HttpServletResponse res) {
                MDC.put(CUSTOM_MDC_KEY, "inner");
            }
        });

        filter.doFilter(request, response, chain);

        assertNull(MDC.get(CUSTOM_MDC_KEY));
        assertNull(MDC.get(GXTraceIdContextUtils.TRACE_ID_KEY));
    }

    @Test
    @DisplayName("reuses the incoming trace id and exposes it on the response")
    void shouldReuseIncomingTraceIdWhenHeaderIsPresent() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/test");
        request.addHeader(GXTraceIdContextUtils.TRACE_ID_KEY, "incoming-trace");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertEquals("incoming-trace", response.getHeader(GXTraceIdContextUtils.TRACE_ID_KEY));
        assertNull(MDC.get(GXTraceIdContextUtils.TRACE_ID_KEY));
    }

    @Test
    @DisplayName("generates a trace id when the request carries none")
    void shouldGenerateTraceIdWhenHeaderIsAbsent() throws Exception {
        MockHttpServletRequest request = new MockHttpServletRequest("GET", "/test");
        MockHttpServletResponse response = new MockHttpServletResponse();

        filter.doFilter(request, response, new MockFilterChain());

        assertNotNull(response.getHeader(GXTraceIdContextUtils.TRACE_ID_KEY));
    }
}
