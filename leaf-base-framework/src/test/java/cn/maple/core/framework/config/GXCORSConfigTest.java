package cn.maple.core.framework.config;

import cn.maple.core.framework.exception.GXCorsConfigException;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.core.Ordered;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.web.filter.CorsFilter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertInstanceOf;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertSame;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GXCORSConfigTest {
    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(GXCORSConfig.class);

    @Test
    void allowedOriginsAreTrimmedBeforeMatching() {
        contextRunner
                .withPropertyValues("cors.allow.origins=https://a.example.com, https://b.example.com")
                .run(context -> {
                    CorsFilter corsFilter = context.getBean(CorsFilter.class);
                    MockHttpServletRequest request = new MockHttpServletRequest("GET", "/api/test");
                    request.addHeader("Origin", "https://b.example.com");
                    MockHttpServletResponse response = new MockHttpServletResponse();

                    corsFilter.doFilter(request, response, new MockFilterChain());

                    assertEquals("https://b.example.com", response.getHeader("Access-Control-Allow-Origin"));
                    assertEquals(200, response.getStatus());
                });
    }

    @Test
    void credentialsWithWildcardOriginFailsFastOnStartup() {
        contextRunner
                .withPropertyValues("cors.allow.credentials=true", "cors.allow.origins= * ")
                .run(context -> {
                    assertNotNull(context.getStartupFailure());
                    Throwable cause = context.getStartupFailure();
                    while (cause != null && !(cause instanceof GXCorsConfigException)) {
                        cause = cause.getCause();
                    }
                    assertInstanceOf(GXCorsConfigException.class, cause);
                });
    }

    @Test
    void blankSegmentsInAllowedMethodsAreIgnored() throws Exception {
        contextRunner
                .withPropertyValues("cors.allow.methods=GET, , POST")
                .run(context -> {
                    CorsFilter corsFilter = context.getBean(CorsFilter.class);
                    MockHttpServletRequest request = new MockHttpServletRequest("OPTIONS", "/api/test");
                    request.addHeader("Origin", "https://a.example.com");
                    request.addHeader("Access-Control-Request-Method", "POST");
                    MockHttpServletResponse response = new MockHttpServletResponse();

                    corsFilter.doFilter(request, response, new MockFilterChain());

                    assertEquals(200, response.getStatus());
                    String allowedMethods = response.getHeader("Access-Control-Allow-Methods");
                    assertNotNull(allowedMethods);
                    assertTrue(allowedMethods.contains("POST"), allowedMethods);
                    assertTrue(java.util.Arrays.stream(allowedMethods.split(",")).noneMatch(String::isBlank), allowedMethods);
                });
    }

    @Test
    void corsFilterRegistrationRunsAfterTraceAndBeforeXssFilters() {
        contextRunner.run(context -> {
            FilterRegistrationBean<?> registration = context.getBean("corsFilterRegistration", FilterRegistrationBean.class);
            CorsFilter filter = context.getBean(CorsFilter.class);

            assertEquals("corsFilter", registration.getFilterName());
            assertEquals("/*", registration.getUrlPatterns().iterator().next());
            assertEquals(Ordered.HIGHEST_PRECEDENCE + 6, registration.getOrder());
            assertTrue(registration.isAsyncSupported());
            assertSame(filter, registration.getFilter());
            assertTrue(registration.getOrder() < Ordered.HIGHEST_PRECEDENCE + 10);
        });
    }
}
