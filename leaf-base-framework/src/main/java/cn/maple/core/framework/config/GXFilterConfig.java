package cn.maple.core.framework.config;

import cn.maple.core.framework.filter.GXXssFilter;
import jakarta.servlet.DispatcherType;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.web.filter.CommonsRequestLoggingFilter;
import org.springframework.web.filter.RequestContextFilter;
import org.springframework.web.filter.ServletRequestPathFilter;

/**
 * Servlet 过滤器配置。
 *
 * <p>默认仅注册 XSS 防护过滤器（顺序 {@link Ordered#HIGHEST_PRECEDENCE} + 10）；
 * 其余过滤器按 {@code maple.framework.web.filter.*.enabled} 显式开启。</p>
 *
 * <p>开启后的注册顺序：{@link ServletRequestPathFilter} 为
 * {@link Ordered#HIGHEST_PRECEDENCE} + 20，{@link RequestContextFilter} 与 Spring Boot
 * 默认的 {@code OrderedRequestContextFilter} 保持一致为 -105；
 * {@link CommonsRequestLoggingFilter} 启用了请求头与查询串记录（DEBUG 级别，可能包含
 * 认证或会话头，生产开启前需评估日志脱敏）。</p>
 */
@Configuration(proxyBeanMethods = false)
@Slf4j
public class GXFilterConfig {
    private static final int REQUEST_CONTEXT_FILTER_ORDER = -105;
    private static final int SERVLET_REQUEST_PATH_FILTER_ORDER = Ordered.HIGHEST_PRECEDENCE + 20;

    @Value("${maple.framework.web.filter.request-context-filter.thread-context-inheritable:true}")
    private boolean threadContextInheritable;

    @Bean
    @ConditionalOnProperty(prefix = "maple.framework.web.filter.xss-filter", name = "enabled",
            havingValue = "true", matchIfMissing = true)
    public FilterRegistrationBean<GXXssFilter> xssFilterRegistration() {
        FilterRegistrationBean<GXXssFilter> registration = new FilterRegistrationBean<>();
        registration.setDispatcherTypes(DispatcherType.REQUEST);
        registration.setFilter(new GXXssFilter());
        registration.addUrlPatterns("/*");
        registration.setName("xssFilter");
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 10);
        registration.setAsyncSupported(true);

        log.info("XSS filter configured for all request paths");
        return registration;
    }

    @Bean
    @ConditionalOnProperty(prefix = "maple.framework.web.filter.request-context-filter", name = "enabled",
            havingValue = "true")
    RequestContextFilter requestContextFilter() {
        RequestContextFilter filter = new RequestContextFilter();
        filter.setThreadContextInheritable(threadContextInheritable);
        log.info("RequestContextFilter configured: threadContextInheritable={}", threadContextInheritable);
        return filter;
    }

    @Bean
    @ConditionalOnProperty(prefix = "maple.framework.web.filter.request-context-filter", name = "enabled",
            havingValue = "true")
    FilterRegistrationBean<RequestContextFilter> requestContextFilterRegistration(RequestContextFilter requestContextFilter) {
        FilterRegistrationBean<RequestContextFilter> registration = new FilterRegistrationBean<>();
        registration.setFilter(requestContextFilter);
        registration.setName("requestContextFilter");
        registration.addUrlPatterns("/*");
        registration.setOrder(REQUEST_CONTEXT_FILTER_ORDER);
        registration.setAsyncSupported(true);
        return registration;
    }

    @Bean
    @ConditionalOnProperty(prefix = "maple.framework.web.filter.servlet-request-path-filter", name = "enabled",
            havingValue = "true")
    ServletRequestPathFilter servletRequestPathFilter() {
        log.info("ServletRequestPathFilter configured");
        return new ServletRequestPathFilter();
    }

    @Bean
    @ConditionalOnProperty(prefix = "maple.framework.web.filter.servlet-request-path-filter", name = "enabled",
            havingValue = "true")
    FilterRegistrationBean<ServletRequestPathFilter> servletRequestPathFilterRegistration(ServletRequestPathFilter servletRequestPathFilter) {
        FilterRegistrationBean<ServletRequestPathFilter> registration = new FilterRegistrationBean<>();
        registration.setFilter(servletRequestPathFilter);
        registration.setName("servletRequestPathFilter");
        registration.addUrlPatterns("/*");
        registration.setOrder(SERVLET_REQUEST_PATH_FILTER_ORDER);
        registration.setAsyncSupported(true);
        return registration;
    }

    @Bean
    @ConditionalOnProperty(prefix = "maple.framework.web.filter.commons-request-logging-filter", name = "enabled",
            havingValue = "true")
    CommonsRequestLoggingFilter commonsRequestLoggingFilter() {
        log.info("CommonsRequestLoggingFilter configured");
        CommonsRequestLoggingFilter filter = new CommonsRequestLoggingFilter();
        filter.setIncludeQueryString(true);
        filter.setIncludeHeaders(true);
        return filter;
    }
}
