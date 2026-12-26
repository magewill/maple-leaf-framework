package cn.maple.core.framework.config;

import cn.maple.core.framework.filter.GXXssFilter;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.core.Ordered;
import org.springframework.web.filter.CommonsRequestLoggingFilter;
import org.springframework.web.filter.RequestContextFilter;
import org.springframework.web.filter.ServletRequestPathFilter;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertNotNull;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GXFilterConfigContextTest {
    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(GXFilterConfig.class);

    @Test
    void onlyXssFilterIsRegisteredByDefault() {
        contextRunner.run(context -> {
            assertTrue(context.containsBean("xssFilterRegistration"));
            assertFalse(context.containsBean("requestContextFilter"));
            assertFalse(context.containsBean("requestContextFilterRegistration"));
            assertFalse(context.containsBean("servletRequestPathFilter"));
            assertFalse(context.containsBean("servletRequestPathFilterRegistration"));
            assertFalse(context.containsBean("commonsRequestLoggingFilter"));
        });
    }

    @Test
    void xssFilterEnabledFlagIsCaseInsensitivePropertySwitch() {
        contextRunner.withPropertyValues("maple.framework.web.filter.xss-filter.enabled=TRUE").run(context -> {
            FilterRegistrationBean<?> registration =
                    context.getBean("xssFilterRegistration", FilterRegistrationBean.class);

            assertEquals(Ordered.HIGHEST_PRECEDENCE + 10, registration.getOrder());
            assertTrue(registration.getFilter() instanceof GXXssFilter);
        });

        contextRunner.withPropertyValues("maple.framework.web.filter.xss-filter.enabled=false").run(context ->
                assertFalse(context.containsBean("xssFilterRegistration")));
    }

    @Test
    void optionalFiltersAreRegisteredWithExplicitOrderWhenEnabled() {
        contextRunner
                .withPropertyValues(
                        "maple.framework.web.filter.request-context-filter.enabled=true",
                        "maple.framework.web.filter.request-context-filter.thread-context-inheritable=false",
                        "maple.framework.web.filter.servlet-request-path-filter.enabled=true",
                        "maple.framework.web.filter.commons-request-logging-filter.enabled=true")
                .run(context -> {
                    RequestContextFilter requestContextFilter = context.getBean(RequestContextFilter.class);
                    ServletRequestPathFilter pathFilter = context.getBean(ServletRequestPathFilter.class);
                    FilterRegistrationBean<?> requestContextRegistration =
                            context.getBean("requestContextFilterRegistration", FilterRegistrationBean.class);
                    FilterRegistrationBean<?> pathRegistration =
                            context.getBean("servletRequestPathFilterRegistration", FilterRegistrationBean.class);

                    assertEquals(-105, requestContextRegistration.getOrder());
                    assertEquals("/*", requestContextRegistration.getUrlPatterns().iterator().next());
                    assertTrue(requestContextRegistration.isAsyncSupported());
                    assertEquals(Ordered.HIGHEST_PRECEDENCE + 20, pathRegistration.getOrder());
                    assertTrue(pathRegistration.isAsyncSupported());
                    assertFalse((boolean) org.springframework.test.util.ReflectionTestUtils
                            .getField(requestContextFilter, "threadContextInheritable"));
                    assertTrue(context.containsBean("commonsRequestLoggingFilter"));
                    assertNotNull(context.getBean(CommonsRequestLoggingFilter.class));
                    assertNotNull(pathFilter);
                });
    }

    @Test
    void optionalFiltersRemainDisabledWithoutProperties() {
        contextRunner.run(context -> {
            assertFalse(context.containsBean("requestContextFilter"));
            assertFalse(context.containsBean("servletRequestPathFilter"));
            assertFalse(context.containsBean("commonsRequestLoggingFilter"));
        });
    }
}
