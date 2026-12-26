package cn.maple.core.framework.config;

import cn.hutool.core.collection.CollUtil;
import cn.hutool.http.HttpStatus;
import cn.maple.core.framework.exception.GXCorsConfigException;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.web.servlet.FilterRegistrationBean;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.Ordered;
import org.springframework.web.cors.CorsConfiguration;
import org.springframework.web.cors.UrlBasedCorsConfigurationSource;
import org.springframework.web.filter.CorsFilter;

import java.util.Arrays;
import java.util.List;

/**
 * CORS 过滤器配置。
 *
 * <p>通过 {@code cors.allow.*} 配置允许的源、方法、请求头、是否允许携带凭证与预检缓存时间；
 * 逗号分隔的配置项会去除首尾空白并过滤空白段。当 {@code cors.allow.credentials=true} 且
 * {@code cors.allow.origins} 为 {@code *} 时在启动期抛出 {@link GXCorsConfigException}。</p>
 *
 * <p>CORS 过滤器注册顺序为 {@link Ordered#HIGHEST_PRECEDENCE} + 6：位于请求日志/TraceId
 * 过滤器之后、XSS 请求包装过滤器之前，使被拒绝的跨域请求在读取请求体之前结束。</p>
 */
@Configuration(proxyBeanMethods = false)
@Slf4j
public class GXCORSConfig {
    private static final int CORS_FILTER_ORDER = Ordered.HIGHEST_PRECEDENCE + 6;

    @Value("${cors.allow.credentials:false}")
    private boolean allowCredentials;

    @Value("${cors.allow.origins:*}")
    private String allowOrigins;

    @Value("${cors.allow.methods:*}")
    private String allowMethods;

    @Value("${cors.allow.headers:*}")
    private String allowHeaders;

    @Value("${cors.max.age:3600}")
    private long maxAge;

    private CorsConfiguration buildConfig() {
        CorsConfiguration corsConfiguration = new CorsConfiguration();
        List<String> origins = splitValues(allowOrigins, "cors.allow.origins");
        if (allowCredentials && origins.contains("*")) {
            String errorMsg = "CORS configuration error: cors.allow.origins must not be '*' when cors.allow.credentials is true";
            log.error(errorMsg);
            throw new GXCorsConfigException(errorMsg, HttpStatus.HTTP_INTERNAL_ERROR);
        }

        corsConfiguration.setAllowCredentials(allowCredentials);
        corsConfiguration.setAllowedOrigins(origins);
        corsConfiguration.setAllowedMethods(splitValues(allowMethods, "cors.allow.methods"));
        corsConfiguration.setAllowedHeaders(splitValues(allowHeaders, "cors.allow.headers"));
        corsConfiguration.setMaxAge(maxAge);

        List<String> exposedHeaders = CollUtil.newArrayList(
                "Access-Control-Allow-Headers",
                "Access-Control-Expose-Headers",
                "Access-Control-Allow-Origin"
        );
        if (allowCredentials) {
            exposedHeaders.add("Access-Control-Allow-Credentials");
        }
        corsConfiguration.setExposedHeaders(exposedHeaders);
        return corsConfiguration;
    }

    private List<String> splitValues(String rawValue, String propertyName) {
        if (rawValue == null) {
            return List.of();
        }
        List<String> values = Arrays.stream(rawValue.split(","))
                .map(String::trim)
                .filter(value -> !value.isEmpty())
                .toList();
        if (values.isEmpty()) {
            log.warn("CORS property {} is blank; no value will be accepted", propertyName);
        }
        return values;
    }

    @Bean
    public CorsFilter corsFilter() {
        log.info("Initializing CORS filter, allowCredentials={}, allowOrigins={}", allowCredentials, allowOrigins);
        UrlBasedCorsConfigurationSource source = new UrlBasedCorsConfigurationSource();
        source.registerCorsConfiguration("/**", buildConfig());
        return new CorsFilter(source);
    }

    @Bean
    public FilterRegistrationBean<CorsFilter> corsFilterRegistration(CorsFilter corsFilter) {
        FilterRegistrationBean<CorsFilter> registration = new FilterRegistrationBean<>();
        registration.setFilter(corsFilter);
        registration.setName("corsFilter");
        registration.addUrlPatterns("/*");
        registration.setOrder(CORS_FILTER_ORDER);
        registration.setAsyncSupported(true);
        return registration;
    }
}
