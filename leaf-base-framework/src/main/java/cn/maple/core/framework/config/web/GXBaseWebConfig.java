package cn.maple.core.framework.config.web;

import cn.maple.core.framework.filter.GXBaseRequestLoggingFilter;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.core.Ordered;

/**
 * Web 基础过滤器配置。
 *
 * <p>无条件注册 {@link GXBaseRequestLoggingFilter}，顺序为
 * {@link Ordered#HIGHEST_PRECEDENCE} + 5：在 XSS 请求包装（+10）与 CORS（+6）之前解析并下发
 * TraceId、初始化 MDC，请求结束后恢复请求前的 MDC 快照。</p>
 */
@Configuration(proxyBeanMethods = false)
public class GXBaseWebConfig {
    @Bean
    public GXBaseRequestLoggingFilter requestLoggingFilter() {
        return new GXBaseRequestLoggingFilter();
    }

    @Bean
    public FilterRegistrationBean<GXBaseRequestLoggingFilter> requestLoggingFilterRegistration(GXBaseRequestLoggingFilter requestLoggingFilter) {
        FilterRegistrationBean<GXBaseRequestLoggingFilter> registration = new FilterRegistrationBean<>();
        registration.setFilter(requestLoggingFilter);
        registration.setName("requestLoggingFilter");
        registration.addUrlPatterns("/*");
        registration.setOrder(Ordered.HIGHEST_PRECEDENCE + 5);
        registration.setAsyncSupported(true);
        return registration;
    }
}
