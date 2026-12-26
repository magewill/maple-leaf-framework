package cn.maple.core.framework.web.config;

import cn.maple.core.framework.web.support.GXCustomerHandlerMethodArgumentResolver;
import jakarta.annotation.Resource;
import lombok.extern.slf4j.Slf4j;
import org.jspecify.annotations.Nullable;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.context.ApplicationContext;
import org.springframework.context.ApplicationContextAware;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.annotation.AnnotationAwareOrderComparator;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerAdapter;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.IdentityHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/**
 * 将容器中的 {@link GXCustomerHandlerMethodArgumentResolver} Bean 注册到
 * {@link RequestMappingHandlerAdapter}。
 *
 * <p>自定义解析器被放到现有解析器列表的最前面（先于 Spring 内置解析器），并按
 * {@code @Order}/{@link org.springframework.core.Ordered} 排序（未标注者按 Bean 名称排序）。
 * 解析器 Bean 通过容器 {@link ApplicationContext} 获取，不依赖静态上下文单例。</p>
 */
@Slf4j
@Configuration
public class GXHandlerMethodArgumentResolverConfigurer implements InitializingBean, ApplicationContextAware {
    @Resource
    private @Nullable RequestMappingHandlerAdapter requestMappingHandlerAdapter;

    private @Nullable ApplicationContext applicationContext;

    @Override
    public void setApplicationContext(ApplicationContext applicationContext) {
        this.applicationContext = applicationContext;
    }

    @Override
    public void afterPropertiesSet() {
        RequestMappingHandlerAdapter adapter = Objects.requireNonNull(
                requestMappingHandlerAdapter, "RequestMappingHandlerAdapter must not be null");
        List<HandlerMethodArgumentResolver> defaultArgumentResolvers = adapter.getArgumentResolvers();
        Objects.requireNonNull(defaultArgumentResolvers, "Default argument resolvers must not be null");

        List<HandlerMethodArgumentResolver> customArgumentResolvers = resolveCustomArgumentResolvers(defaultArgumentResolvers);
        if (customArgumentResolvers.isEmpty()) {
            return;
        }

        List<HandlerMethodArgumentResolver> mergedArgumentResolvers =
                new ArrayList<>(customArgumentResolvers.size() + defaultArgumentResolvers.size());
        mergedArgumentResolvers.addAll(customArgumentResolvers);
        mergedArgumentResolvers.addAll(defaultArgumentResolvers);
        adapter.setArgumentResolvers(mergedArgumentResolvers);
    }

    private List<HandlerMethodArgumentResolver> resolveCustomArgumentResolvers(
            List<HandlerMethodArgumentResolver> existingArgumentResolvers) {
        ApplicationContext context = applicationContext;
        if (context == null) {
            log.debug("ApplicationContext is unavailable, skip custom argument resolver registration");
            return List.of();
        }

        Map<String, GXCustomerHandlerMethodArgumentResolver> beans =
                context.getBeansOfType(GXCustomerHandlerMethodArgumentResolver.class);
        if (beans.isEmpty()) {
            return List.of();
        }

        Set<HandlerMethodArgumentResolver> existing = Collections.newSetFromMap(new IdentityHashMap<>());
        existing.addAll(existingArgumentResolvers);
        Set<HandlerMethodArgumentResolver> registered = Collections.newSetFromMap(new IdentityHashMap<>());
        return beans.entrySet().stream()
                .sorted(Comparator
                        .<Map.Entry<String, GXCustomerHandlerMethodArgumentResolver>>comparingInt(
                                entry -> resolveOrder(entry.getValue()))
                        .thenComparing(Map.Entry::getKey))
                .map(Map.Entry::getValue)
                .filter(Objects::nonNull)
                .filter(registered::add)
                .filter(resolver -> !existing.contains(resolver))
                .map(HandlerMethodArgumentResolver.class::cast)
                .toList();
    }

    private static int resolveOrder(@Nullable Object resolver) {
        return AnnotationAwareOrderComparator.INSTANCE.getOrder(resolver, null);
    }
}
