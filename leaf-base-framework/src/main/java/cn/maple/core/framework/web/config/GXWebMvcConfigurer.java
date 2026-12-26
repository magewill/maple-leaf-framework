package cn.maple.core.framework.web.config;

import cn.hutool.http.HttpStatus;
import cn.maple.core.framework.exception.GXCorsConfigException;
import cn.maple.core.framework.web.interceptor.GXAuthorizationInterceptor;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.AnnotationAwareOrderComparator;
import org.springframework.data.web.config.EnableSpringDataWebSupport;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * Spring MVC 基础配置。
 *
 * <p>CORS 映射读取 {@code cors.allow.*}/{@code cors.max.age}，与
 * {@link cn.maple.core.framework.config.GXCORSConfig} 共用同一组配置键；
 * 所有 {@link GXAuthorizationInterceptor} Bean 按 {@code @Order}/{@link org.springframework.core.Ordered}
 * 排序后注册（未标注者按 Bean 名称排序）。拦截器 Bean 通过容器 {@link ApplicationContext} 获取，
 * 不依赖静态上下文单例。</p>
 */
@Configuration
@EnableSpringDataWebSupport
@Slf4j
public class GXWebMvcConfigurer implements WebMvcConfigurer, ApplicationContextAware {
    private static final String CREDENTIALS_WILDCARD_ERROR =
            "CORS configuration error: cors.allow.origins must not be '*' when cors.allow.credentials is true";

    @Value("${cors.allow.credentials:false}")
    private boolean allowCredentials = false;

    @Value("${cors.allow.origins:*}")
    private String allowOrigins = "*";

    @Value("${cors.allow.methods:*}")
    private String allowMethods = "*";

    @Value("${cors.allow.headers:*}")
    private String allowHeaders = "*";

    @Value("${cors.max.age:3600}")
    private long maxAge = 3600L;

    private @Nullable ApplicationContext applicationContext;

    @Override
    public void setApplicationContext(ApplicationContext applicationContext) {
        this.applicationContext = applicationContext;
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        List<String> origins = splitValues(allowOrigins);
        if (allowCredentials && origins.contains("*")) {
            throw new GXCorsConfigException(CREDENTIALS_WILDCARD_ERROR, HttpStatus.HTTP_INTERNAL_ERROR);
        }
        registry
                .addMapping("/**")
                .allowedOrigins(origins.toArray(String[]::new))
                .allowCredentials(allowCredentials)
                .allowedMethods(splitValues(allowMethods).toArray(String[]::new))
                .allowedHeaders(splitValues(allowHeaders).toArray(String[]::new))
                .maxAge(maxAge);
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        Map<String, GXAuthorizationInterceptor> authorizationInterceptors = resolveAuthorizationInterceptors();
        if (authorizationInterceptors.isEmpty()) {
            log.debug("No GXAuthorizationInterceptor beans found");
            return;
        }

        Set<GXAuthorizationInterceptor> registeredInterceptors =
                Collections.newSetFromMap(new IdentityHashMap<>());
        authorizationInterceptors.entrySet().stream()
                .sorted(Comparator
                        .<Map.Entry<String, GXAuthorizationInterceptor>>comparingInt(
                                entry -> resolveOrder(entry.getValue()))
                        .thenComparing(Map.Entry::getKey))
                .forEach(entry -> {
                    GXAuthorizationInterceptor interceptor = entry.getValue();
                    if (interceptor != null && registeredInterceptors.add(interceptor)) {
                        registry.addInterceptor(interceptor);
                    }
                });
    }

    private Map<String, GXAuthorizationInterceptor> resolveAuthorizationInterceptors() {
        ApplicationContext context = applicationContext;
        if (context == null) {
            log.debug("ApplicationContext is unavailable, skip interceptor registration");
            return Map.of();
        }
        return context.getBeansOfType(GXAuthorizationInterceptor.class);
    }

    /**
     * Resolve the order of one interceptor.
     *
     * <p>{@code @Order} and the {@link org.springframework.core.Ordered} contract are both honoured;
     * interceptors without either fall back to {@link org.springframework.core.Ordered#LOWEST_PRECEDENCE},
     * which keeps the historical bean name order as the tie breaker instead of throwing on a
     * {@code null} order.</p>
     *
     * @param interceptor interceptor instance, may be {@code null}
     * @return order value; {@link org.springframework.core.Ordered#LOWEST_PRECEDENCE} when no order is declared
     */
    private static int resolveOrder(@Nullable Object interceptor) {
        return AnnotationAwareOrderComparator.INSTANCE.getOrder(interceptor, null);
    }

    private static List<String> splitValues(@Nullable String rawValue) {
        if (rawValue == null) {
            return List.of();
        }
        List<String> values = new ArrayList<>(Arrays.asList(rawValue.split(",")));
        values.replaceAll(String::trim);
        values.removeIf(String::isEmpty);
        return List.copyOf(values);
    }
}
