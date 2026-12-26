package cn.maple.core.framework.web.config;

import cn.maple.core.framework.exception.GXCorsConfigException;
import cn.maple.core.framework.web.interceptor.GXAuthorizationInterceptor;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.Ordered;
import org.springframework.core.annotation.Order;
import org.springframework.web.servlet.config.annotation.CorsRegistration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GXWebMvcConfigurerTest {
    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(GXWebMvcConfigurer.class);

    @Test
    void addInterceptorsRegistersUniqueInterceptorInstancesByBeanNameOrder() {
        GXAuthorizationInterceptor first = mock(GXAuthorizationInterceptor.class);
        GXAuthorizationInterceptor second = mock(GXAuthorizationInterceptor.class);
        InterceptorRegistry registry = mock(InterceptorRegistry.class);

        contextRunner
                .withBean("bSecond", GXAuthorizationInterceptor.class, () -> second)
                .withBean("aFirst", GXAuthorizationInterceptor.class, () -> first)
                .withBean("cAliasOfFirst", GXAuthorizationInterceptor.class, () -> first)
                .run(context -> {
                    context.getBean(GXWebMvcConfigurer.class).addInterceptors(registry);

                    var inOrder = org.mockito.Mockito.inOrder(registry);
                    inOrder.verify(registry).addInterceptor(first);
                    inOrder.verify(registry).addInterceptor(second);
                    verify(registry, times(2)).addInterceptor(org.mockito.Mockito.any(GXAuthorizationInterceptor.class));
                });
    }

    @Test
    void addInterceptorsHonoursOrderAnnotationAndOrderedContractBeforeBeanNameOrder() {
        GXAuthorizationInterceptor plain = new PlainInterceptor();
        GXAuthorizationInterceptor annotated = new OrderedInterceptor();
        GXAuthorizationInterceptor programmatic = new ProgrammaticOrderedInterceptor();
        InterceptorRegistry registry = mock(InterceptorRegistry.class);

        contextRunner
                .withBean("aPlain", GXAuthorizationInterceptor.class, () -> plain)
                .withBean("zAnnotated", GXAuthorizationInterceptor.class, () -> annotated)
                .withBean("mProgrammatic", GXAuthorizationInterceptor.class, () -> programmatic)
                .run(context -> {
                    context.getBean(GXWebMvcConfigurer.class).addInterceptors(registry);

                    var inOrder = org.mockito.Mockito.inOrder(registry);
                    inOrder.verify(registry).addInterceptor(programmatic);
                    inOrder.verify(registry).addInterceptor(annotated);
                    inOrder.verify(registry).addInterceptor(plain);
                });
    }

    @Test
    void addInterceptorsDoesNothingWhenNoInterceptorBeanExists() {
        InterceptorRegistry registry = mock(InterceptorRegistry.class);

        contextRunner.run(context -> {
            context.getBean(GXWebMvcConfigurer.class).addInterceptors(registry);

            verify(registry, never()).addInterceptor(org.mockito.Mockito.any(GXAuthorizationInterceptor.class));
        });
    }

    @Test
    void addInterceptorsDoesNothingWhenApplicationContextIsUnavailable() {
        InterceptorRegistry registry = mock(InterceptorRegistry.class);

        new GXWebMvcConfigurer().addInterceptors(registry);

        verify(registry, never()).addInterceptor(org.mockito.Mockito.any(GXAuthorizationInterceptor.class));
    }

    @Test
    void addCorsMappingsRegistersDefaultPolicyUsingCorsAllowDefaults() {
        CorsRegistry registry = mock(CorsRegistry.class);
        CorsRegistration registration = mock(CorsRegistration.class);
        when(registry.addMapping("/**")).thenReturn(registration);
        when(registration.allowedOrigins("*")).thenReturn(registration);
        when(registration.allowCredentials(false)).thenReturn(registration);
        when(registration.allowedMethods("*")).thenReturn(registration);
        when(registration.allowedHeaders("*")).thenReturn(registration);
        when(registration.maxAge(3600L)).thenReturn(registration);

        new GXWebMvcConfigurer().addCorsMappings(registry);

        verify(registry).addMapping("/**");
        verify(registration).allowedOrigins("*");
        verify(registration).allowCredentials(false);
        verify(registration).allowedMethods("*");
        verify(registration).allowedHeaders("*");
        verify(registration).maxAge(3600L);
    }

    @Test
    void addCorsMappingsUsesConfiguredCorsAllowValuesWithTrimAndBlankFiltering() {
        CorsRegistry registry = mock(CorsRegistry.class);
        CorsRegistration registration = mock(CorsRegistration.class);
        when(registry.addMapping("/**")).thenReturn(registration);
        when(registration.allowedOrigins("https://a.example.com", "https://b.example.com")).thenReturn(registration);
        when(registration.allowCredentials(true)).thenReturn(registration);
        when(registration.allowedMethods("GET", "POST")).thenReturn(registration);
        when(registration.allowedHeaders("X-Token", "Content-Type")).thenReturn(registration);
        when(registration.maxAge(7200L)).thenReturn(registration);

        contextRunner
                .withPropertyValues(
                        "cors.allow.origins=https://a.example.com, https://b.example.com",
                        "cors.allow.credentials=true",
                        "cors.allow.methods=GET, , POST",
                        "cors.allow.headers=X-Token, Content-Type",
                        "cors.max.age=7200")
                .run(context -> {
                    context.getBean(GXWebMvcConfigurer.class).addCorsMappings(registry);

                    verify(registration).allowedOrigins("https://a.example.com", "https://b.example.com");
                    verify(registration).allowCredentials(true);
                    verify(registration).allowedMethods("GET", "POST");
                    verify(registration).allowedHeaders("X-Token", "Content-Type");
                    verify(registration).maxAge(7200L);
                });
    }

    @Test
    void addCorsMappingsRejectsWildcardOriginWhenCredentialsAreAllowed() {
        CorsRegistry registry = mock(CorsRegistry.class);

        contextRunner
                .withPropertyValues("cors.allow.credentials=true", "cors.allow.origins= * ")
                .run(context -> assertThrows(GXCorsConfigException.class,
                        () -> context.getBean(GXWebMvcConfigurer.class).addCorsMappings(registry)));
    }

    @Order(100)
    private static class OrderedInterceptor extends GXAuthorizationInterceptor {
    }

    private static class PlainInterceptor extends GXAuthorizationInterceptor {
    }

    private static class ProgrammaticOrderedInterceptor extends GXAuthorizationInterceptor implements Ordered {
        @Override
        public int getOrder() {
            return 10;
        }
    }
}
