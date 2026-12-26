package cn.maple.core.framework.web.config;

import cn.maple.core.framework.web.support.GXCustomerHandlerMethodArgumentResolver;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.MethodParameter;
import org.springframework.core.annotation.Order;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerAdapter;

import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class GXHandlerMethodArgumentResolverConfigurerTest {
    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(GXHandlerMethodArgumentResolverConfigurer.class);

    @Test
    void registersCustomResolversBeforeExistingResolversOrderedByAnnotationThenBeanName() {
        RequestMappingHandlerAdapter adapter = mock(RequestMappingHandlerAdapter.class);
        HandlerMethodArgumentResolver existing = mock(HandlerMethodArgumentResolver.class);
        when(adapter.getArgumentResolvers()).thenReturn(List.of(existing));
        GXCustomerHandlerMethodArgumentResolver plain = new PlainResolver();
        GXCustomerHandlerMethodArgumentResolver ordered = new OrderedResolver();

        contextRunner
                .withBean(RequestMappingHandlerAdapter.class, () -> adapter)
                .withBean("aPlain", GXCustomerHandlerMethodArgumentResolver.class, () -> plain)
                .withBean("zOrdered", GXCustomerHandlerMethodArgumentResolver.class, () -> ordered)
                .run(context -> {
                    @SuppressWarnings("unchecked")
                    ArgumentCaptor<List<HandlerMethodArgumentResolver>> captor = ArgumentCaptor.forClass(List.class);

                    verify(adapter).setArgumentResolvers(captor.capture());

                    List<HandlerMethodArgumentResolver> merged = captor.getValue();
                    assertEquals(3, merged.size());
                    assertEquals(ordered, merged.get(0));
                    assertEquals(plain, merged.get(1));
                    assertEquals(existing, merged.get(2));
                });
    }

    @Test
    void registersAliasBeanOnlyOnce() {
        RequestMappingHandlerAdapter adapter = mock(RequestMappingHandlerAdapter.class);
        when(adapter.getArgumentResolvers()).thenReturn(List.of());
        GXCustomerHandlerMethodArgumentResolver resolver = new PlainResolver();

        contextRunner
                .withBean(RequestMappingHandlerAdapter.class, () -> adapter)
                .withBean("aResolver", GXCustomerHandlerMethodArgumentResolver.class, () -> resolver)
                .withBean("bResolverAlias", GXCustomerHandlerMethodArgumentResolver.class, () -> resolver)
                .run(context -> {
                    @SuppressWarnings("unchecked")
                    ArgumentCaptor<List<HandlerMethodArgumentResolver>> captor = ArgumentCaptor.forClass(List.class);

                    verify(adapter).setArgumentResolvers(captor.capture());

                    assertEquals(List.of(resolver), captor.getValue());
                });
    }

    @Test
    void doesNotRegisterResolverAlreadyPresentInAdapter() {
        RequestMappingHandlerAdapter adapter = mock(RequestMappingHandlerAdapter.class);
        GXCustomerHandlerMethodArgumentResolver resolver = new PlainResolver();
        when(adapter.getArgumentResolvers()).thenReturn(List.of(resolver));

        contextRunner
                .withBean(RequestMappingHandlerAdapter.class, () -> adapter)
                .withBean("aResolver", GXCustomerHandlerMethodArgumentResolver.class, () -> resolver)
                .run(context -> verify(adapter, never()).setArgumentResolvers(any()));
    }

    @Test
    void doesNotReplaceResolversWhenNoCustomResolverBeanExists() {
        RequestMappingHandlerAdapter adapter = mock(RequestMappingHandlerAdapter.class);
        when(adapter.getArgumentResolvers()).thenReturn(List.of(mock(HandlerMethodArgumentResolver.class)));

        contextRunner
                .withBean(RequestMappingHandlerAdapter.class, () -> adapter)
                .run(context -> verify(adapter, never()).setArgumentResolvers(any()));
    }

    @Order(100)
    private static class OrderedResolver extends AbstractResolver {
    }

    private static class PlainResolver extends AbstractResolver {
    }

    private abstract static class AbstractResolver implements GXCustomerHandlerMethodArgumentResolver {
        @Override
        public boolean supportsParameter(MethodParameter parameter) {
            return false;
        }

        @Override
        public Object resolveArgument(MethodParameter parameter, ModelAndViewContainer mavContainer,
                                      NativeWebRequest webRequest, WebDataBinderFactory binderFactory) {
            return null;
        }
    }
}
